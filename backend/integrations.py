from datetime import UTC, datetime, timedelta
from functools import lru_cache
import json
import logging
import os
import re
import secrets

from fastapi import APIRouter, HTTPException, Response
from pydantic import Field

from app import Db, Guest, GuestSession, Input, token_hash, utc_text, write


log = logging.getLogger(__name__)
router = APIRouter()
PROVIDER_SCHEMA = """
CREATE TABLE IF NOT EXISTS bloom_verified_profiles (
    owner_hash TEXT PRIMARY KEY REFERENCES guest_sessions(token_hash)
);
CREATE TABLE IF NOT EXISTS bloom_loyalty_ledger (
    order_id TEXT PRIMARY KEY REFERENCES orders(id),
    owner_hash TEXT NOT NULL REFERENCES bloom_verified_profiles(owner_hash),
    points INTEGER NOT NULL CHECK (points > 0),
    created_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS bloom_push_devices (
    token TEXT PRIMARY KEY,
    owner_hash TEXT NOT NULL REFERENCES guest_sessions(token_hash),
    refreshed_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS bloom_push_outbox (
    order_id TEXT NOT NULL REFERENCES orders(id),
    token TEXT NOT NULL,
    owner_hash TEXT NOT NULL REFERENCES guest_sessions(token_hash),
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt INTEGER NOT NULL,
    delivered INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (order_id, token)
);
"""


class FirebaseExchange(Input):
    id_token: str = Field(min_length=32, max_length=8192)


class PushDevice(Input):
    token: str = Field(min_length=24, max_length=4096, pattern=r"^[!-~]+$")


def firebase_enabled() -> bool:
    return bool(os.getenv("BLOOM_FIREBASE_PROJECT"))


@lru_cache(maxsize=1)
def firebase_app():
    project = os.getenv("BLOOM_FIREBASE_PROJECT")
    if not project:
        raise HTTPException(503, "firebase_not_configured")
    try:
        import firebase_admin
    except ImportError as exc:
        raise HTTPException(503, "firebase_dependencies_missing") from exc
    try:
        return firebase_admin.get_app("coffee-bloom")
    except ValueError:
        return firebase_admin.initialize_app(options={"projectId": project}, name="coffee-bloom")


@router.post("/v1/auth/firebase", response_model=GuestSession, status_code=201)
def exchange_firebase(payload: FirebaseExchange, db: Db) -> GuestSession:
    instance = firebase_app()
    from firebase_admin import auth

    try:
        claims = auth.verify_id_token(payload.id_token, app=instance, check_revoked=True)
    except (auth.InvalidIdTokenError, auth.ExpiredIdTokenError, auth.RevokedIdTokenError, auth.UserDisabledError, ValueError) as exc:
        raise HTTPException(401, "invalid_firebase_identity") from exc
    except Exception as exc:
        log.warning("Firebase verification unavailable")
        raise HTTPException(503, "firebase_unavailable") from exc
    if claims.get("firebase", {}).get("sign_in_provider") != "phone" or not claims.get("phone_number"):
        raise HTTPException(403, "verified_phone_required")
    owner = token_hash("firebase:" + instance.project_id + ":" + claims["uid"])
    token = secrets.token_urlsafe(32)
    expiry = min(int(claims["exp"]), int((datetime.now(UTC) + timedelta(hours=1)).timestamp()))
    with write(db):
        db.execute("INSERT OR IGNORE INTO guest_sessions (token_hash, expires_at) VALUES (?, 0)", (owner,))
        db.execute("INSERT OR IGNORE INTO bloom_verified_profiles VALUES (?)", (owner,))
        db.execute("INSERT INTO guest_sessions (token_hash, expires_at, owner_hash) VALUES (?, ?, ?)",
                   (token_hash(token), expiry, owner))
    return GuestSession(token=token, expires_at=utc_text(datetime.fromtimestamp(expiry, UTC)))


@router.put("/v1/push/device", status_code=204)
def register_push(payload: PushDevice, db: Db, owner: Guest) -> Response:
    if not firebase_enabled():
        raise HTTPException(503, "firebase_not_configured")
    db.execute(
        """INSERT INTO bloom_push_devices VALUES (?, ?, ?)
           ON CONFLICT(token) DO UPDATE SET owner_hash = excluded.owner_hash, refreshed_at = excluded.refreshed_at""",
        (payload.token, owner, int(datetime.now(UTC).timestamp())),
    )
    return Response(status_code=204)


@router.delete("/v1/push/device", status_code=204)
def unregister_push(payload: PushDevice, db: Db, owner: Guest) -> Response:
    db.execute("DELETE FROM bloom_push_devices WHERE token = ? AND owner_hash = ?", (payload.token, owner))
    return Response(status_code=204)


def enqueue_ready(db, order_id: str, owner: str) -> None:
    if not firebase_enabled():
        return
    now = int(datetime.now(UTC).timestamp())
    db.execute(
        """INSERT OR IGNORE INTO bloom_push_outbox (order_id, token, owner_hash, next_attempt)
           SELECT ?, token, owner_hash, ? FROM bloom_push_devices
           WHERE owner_hash = ? AND refreshed_at > ?""",
        (order_id, now, owner, now - 30 * 86400),
    )


def drain_push(db) -> None:
    instance = firebase_app()
    from firebase_admin import messaging

    now = int(datetime.now(UTC).timestamp())
    with write(db):
        rows = db.execute(
            """SELECT p.* FROM bloom_push_outbox p JOIN bloom_push_devices d USING (token)
               JOIN orders o ON o.id = p.order_id
               WHERE p.owner_hash = d.owner_hash AND o.status = 'ready'
               AND p.delivered = 0 AND p.attempts < 5 AND p.next_attempt <= ? LIMIT 25""",
            (now,),
        ).fetchall()
        db.executemany(
            "UPDATE bloom_push_outbox SET attempts = attempts + 1, next_attempt = ? WHERE order_id = ? AND token = ?",
            [(now + 60 * 2 ** row["attempts"], row["order_id"], row["token"]) for row in rows],
        )
    for row in rows:
        try:
            messaging.send(messaging.Message(
                token=row["token"],
                notification=messaging.Notification(title="Заказ готов", body="Coffee Bloom ждёт тебя на стойке"),
                data={"bloom_order": row["order_id"]},
            ), app=instance)
        except messaging.UnregisteredError:
            db.execute("DELETE FROM bloom_push_devices WHERE token = ? AND owner_hash = ?", (row["token"], row["owner_hash"]))
        except Exception:
            log.warning("Coffee Bloom ready push was not sent")
        else:
            db.execute("UPDATE bloom_push_outbox SET delivered = 1 WHERE order_id = ? AND token = ?",
                       (row["order_id"], row["token"]))


def record_loyalty(db, order) -> None:
    if order["payment"] == "at_counter" and order["total"] >= 2000:
        db.execute(
            """INSERT OR IGNORE INTO bloom_loyalty_ledger
               SELECT ?, owner_hash, ?, ? FROM bloom_verified_profiles WHERE owner_hash = ?""",
            (order["id"], order["total"] // 2000, utc_text(datetime.now(UTC)), order["owner_hash"]),
        )


@router.get("/v1/loyalty")
def loyalty_balance(db: Db, owner: Guest) -> dict[str, int]:
    if db.execute("SELECT 1 FROM bloom_verified_profiles WHERE owner_hash = ?", (owner,)).fetchone() is None:
        raise HTTPException(403, "verified_phone_required")
    points = db.execute("SELECT coalesce(sum(points), 0) FROM bloom_loyalty_ledger WHERE owner_hash = ?",
                        (owner,)).fetchone()[0]
    return {"points": points}


@lru_cache(maxsize=1)
def wallet_configuration():
    class_id = os.getenv("BLOOM_WALLET_CLASS_ID", "")
    key_path = os.getenv("BLOOM_WALLET_SERVICE_ACCOUNT", "")
    if not re.fullmatch(r"[0-9]+\.[a-zA-Z0-9._-]+", class_id) or not key_path:
        raise HTTPException(503, "wallet_not_configured")
    try:
        from google.auth.crypt import RSASigner
        with open(key_path, encoding="utf-8") as key:
            account = json.load(key)
        return class_id, account["client_email"], RSASigner.from_service_account_info(account)
    except (ImportError, OSError, KeyError, ValueError) as exc:
        raise HTTPException(503, "wallet_credentials_unavailable") from exc


@router.get("/v1/wallet/pass")
def loyalty_pass(db: Db, owner: Guest) -> dict[str, str]:
    if db.execute("SELECT 1 FROM bloom_verified_profiles WHERE owner_hash = ?", (owner,)).fetchone() is None:
        raise HTTPException(403, "verified_phone_required")
    class_id, email, signer = wallet_configuration()
    from google.auth import jwt

    issuer = class_id.partition(".")[0]
    member_id = owner[:16].upper()
    claims = {
        "iss": email,
        "aud": "google",
        "typ": "savetowallet",
        "iat": int(datetime.now(UTC).timestamp()),
        "origins": [os.environ["BLOOM_PUBLIC_ORIGIN"]] if os.getenv("BLOOM_PUBLIC_ORIGIN") else [],
        "payload": {"loyaltyObjects": [{
            "id": issuer + ".bloom_" + owner,
            "classId": class_id,
            "state": "ACTIVE",
            "accountId": member_id,
            "barcode": {"type": "QR_CODE", "value": "BLOOM-MEMBER:" + member_id},
        }]},
    }
    token = jwt.encode(signer, claims).decode("ascii")
    return {"url": "https://pay.google.com/gp/v/save/" + token}


@router.get("/.well-known/assetlinks.json", include_in_schema=False)
def android_asset_links() -> list[dict]:
    fingerprints = [
        value.strip().upper() for value in os.getenv("BLOOM_APP_SIGNING_SHA256", "").split(",")
        if value.strip()
    ]
    if not fingerprints or any(not re.fullmatch(r"(?:[A-F0-9]{2}:){31}[A-F0-9]{2}", value) for value in fingerprints):
        raise HTTPException(404, "app_links_not_configured")
    return [{
        "relation": ["delegate_permission/common.handle_all_urls"],
        "target": {
            "namespace": "android_app",
            "package_name": "kg.coffeebloom.app",
            "sha256_cert_fingerprints": fingerprints,
        },
    }]
