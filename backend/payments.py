from datetime import UTC, datetime
from decimal import Decimal
from hashlib import md5
from hmac import compare_digest
import os
import re
import secrets
from urllib.error import URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, Request as GatewayRequest, build_opener
from xml.etree import ElementTree

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from starlette.concurrency import run_in_threadpool

from app import Db, Guest, order_row, require_staff, utc_text, write


router = APIRouter()
GATEWAY = "https://api.freedompay.kg/"
RESULT_PATH = "/v1/payments/freedompay/result.php"
PAYMENT_SCHEMA = """
CREATE TABLE IF NOT EXISTS bloom_test_payments (
    order_id TEXT PRIMARY KEY REFERENCES orders(id),
    amount INTEGER NOT NULL CHECK (amount > 0),
    state TEXT NOT NULL,
    provider_id TEXT UNIQUE,
    redirect_url TEXT,
    updated_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS bloom_test_payment_events (
    provider_id TEXT NOT NULL,
    result TEXT NOT NULL,
    order_id TEXT NOT NULL REFERENCES orders(id),
    created_at TEXT NOT NULL,
    PRIMARY KEY (provider_id, result)
);
CREATE TABLE IF NOT EXISTS bloom_test_refunds (
    order_id TEXT PRIMARY KEY REFERENCES orders(id),
    provider_key TEXT NOT NULL UNIQUE,
    state TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);
"""


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def config() -> tuple[str, str, str]:
    merchant = os.getenv("BLOOM_FREEDOMPAY_TEST_MERCHANT", "")
    secret = os.getenv("BLOOM_FREEDOMPAY_TEST_SECRET", "")
    origin = os.getenv("BLOOM_PUBLIC_ORIGIN", "").rstrip("/")
    parsed = urlsplit(origin)
    if (not merchant.isascii() or not merchant.isdigit() or not secret or parsed.scheme != "https"
            or not parsed.hostname or parsed.username or parsed.password or parsed.path or parsed.query or parsed.fragment):
        raise HTTPException(503, "payment_sandbox_not_configured")
    return merchant, secret, origin


def signature(script: str, fields: dict[str, str], secret: str) -> str:
    # The Freedom Pay Merchant API defines this digest for its signed protocol.
    parts = [script, *(fields[key] for key in sorted(fields) if key != "pg_sig"), secret]
    return md5(";".join(parts).encode(), usedforsecurity=False).hexdigest()


def signed(script: str, fields: dict[str, str], secret: str) -> bool:
    received = fields.get("pg_sig", "").lower()
    return bool(re.fullmatch(r"[0-9a-f]{32}", received)) and compare_digest(received, signature(script, fields, secret))


def send_gateway_form(script: str, fields: dict[str, str], secret: str) -> dict[str, str]:
    signed_fields = {**fields, "pg_sig": signature(script, fields, secret)}
    request = GatewayRequest(GATEWAY + script, data=urlencode(signed_fields).encode(), method="POST")
    with build_opener(NoRedirect()).open(request, timeout=12) as result:
        raw = result.read(65537)
    if len(raw) > 65536 or b"<!DOCTYPE" in raw.upper() or b"<!ENTITY" in raw.upper():
        raise ValueError("invalid payment response")
    root = ElementTree.fromstring(raw)
    values = {node.tag: (node.text or "") for node in root}
    if len(values) != len(root) or any(len(node) for node in root) or not signed(script, values, secret):
        raise ValueError("unverified payment response")
    return values


def send_payment_form(fields: dict[str, str], secret: str) -> tuple[str, str]:
    values = send_gateway_form("init_payment.php", fields, secret)
    identifier = values.get("pg_payment_id", "")
    redirect = values.get("pg_redirect_url", "")
    url = urlsplit(redirect)
    if (values.get("pg_status") != "ok" or not re.fullmatch(r"[0-9]{1,64}", identifier)
            or url.scheme != "https" or url.username or url.password
            or not (url.hostname == "freedompay.kg" or (url.hostname or "").endswith(".freedompay.kg"))):
        raise ValueError("payment link unavailable")
    return identifier, redirect


@router.get("/v1/payments/freedompay/availability")
def payment_available() -> dict[str, bool]:
    try:
        config()
    except HTTPException:
        return {"sandbox": False}
    return {"sandbox": True}


@router.get("/v1/orders/{order_id}/payment-test")
def payment_status(order_id: str, db: Db, owner: Guest) -> dict[str, str | None]:
    order_row(db, order_id, owner)
    payment = db.execute("SELECT state, redirect_url FROM bloom_test_payments WHERE order_id = ?", (order_id,)).fetchone()
    if payment is None:
        return {"state": "not_started", "url": None}
    return {"state": payment["state"], "url": payment["redirect_url"] if payment["state"] == "awaiting" else None}


@router.post("/v1/orders/{order_id}/payment-test")
def start_payment(order_id: str, db: Db, owner: Guest) -> dict[str, str | None]:
    merchant, secret, origin = config()
    with write(db):
        order = order_row(db, order_id, owner)
        existing = db.execute("SELECT state, redirect_url FROM bloom_test_payments WHERE order_id = ?", (order_id,)).fetchone()
        if existing:
            if order["status"] != "pending" or existing["state"] not in {"awaiting", "paid"}:
                raise HTTPException(409, "payment_reconciliation_required")
            return {"state": existing["state"], "url": existing["redirect_url"] if existing["state"] == "awaiting" else None}
        if order["status"] != "pending" or order["payment"] != "at_counter" or order["total"] <= 0:
            raise HTTPException(409, "order_not_payable")
        amount = order["total"]
        db.execute("INSERT INTO bloom_test_payments (order_id, amount, state, updated_at) VALUES (?, ?, 'initiating', ?)",
                   (order_id, amount, utc_text(datetime.now(UTC))))
        db.execute("UPDATE orders SET payment = 'freedompay_test' WHERE id = ?", (order_id,))
    fields = {
        "pg_merchant_id": merchant, "pg_order_id": order_id, "pg_amount": f"{Decimal(amount) / 100:.2f}",
        "pg_currency": "KGS", "pg_description": "Coffee Bloom test order", "pg_salt": secrets.token_hex(12),
        "pg_testing_mode": "1", "pg_result_url": origin + RESULT_PATH, "pg_request_method": "POST",
        "pg_success_url": origin + "/order", "pg_failure_url": origin + "/order",
    }
    try:
        provider_id, url = send_payment_form(fields, secret)
    except (URLError, OSError, ValueError, ElementTree.ParseError) as exc:
        db.execute("UPDATE bloom_test_payments SET state = 'unknown', updated_at = ? WHERE order_id = ? AND state = 'initiating'",
                   (utc_text(datetime.now(UTC)), order_id))
        raise HTTPException(502, "payment_reconciliation_required") from exc
    with write(db):
        stored = db.execute("SELECT state, provider_id FROM bloom_test_payments WHERE order_id = ?", (order_id,)).fetchone()
        if stored["provider_id"] not in (None, provider_id):
            raise HTTPException(409, "payment_reference_mismatch")
        if stored["state"] == "initiating":
            db.execute("UPDATE bloom_test_payments SET provider_id = ?, redirect_url = ?, state = 'awaiting', updated_at = ? WHERE order_id = ?",
                       (provider_id, url, utc_text(datetime.now(UTC)), order_id))
            return {"state": "awaiting", "url": url}
        return {"state": stored["state"], "url": None}


def persist_result(db, fields: dict[str, str]) -> None:
    order_id = fields.get("pg_order_id", "")
    provider_id = fields.get("pg_payment_id", "")
    result = fields.get("pg_result", "")
    if result not in {"0", "1", "2"} or not re.fullmatch(r"[0-9]{1,64}", provider_id):
        raise HTTPException(422, "invalid_payment_result")
    raw_amount = fields.get("pg_amount", "")
    if not re.fullmatch(r"[0-9]{1,12}(?:\.[0-9]{1,2})?", raw_amount):
        raise HTTPException(422, "invalid_payment_amount")
    amount = Decimal(raw_amount) * 100
    with write(db):
        payment = db.execute("SELECT p.*, o.status AS order_status FROM bloom_test_payments p JOIN orders o ON o.id = p.order_id WHERE p.order_id = ?",
                             (order_id,)).fetchone()
        if (payment is None or amount != payment["amount"] or fields.get("pg_currency") != "KGS"
                or payment["provider_id"] not in (None, provider_id)):
            raise HTTPException(409, "payment_reference_mismatch")
        other = db.execute("SELECT order_id FROM bloom_test_payments WHERE provider_id = ?", (provider_id,)).fetchone()
        if other is not None and other["order_id"] != order_id:
            raise HTTPException(409, "payment_reference_mismatch")
        now = utc_text(datetime.now(UTC))
        event = db.execute("INSERT OR IGNORE INTO bloom_test_payment_events VALUES (?, ?, ?, ?)", (provider_id, result, order_id, now))
        if event.rowcount == 0 or payment["state"] in {"paid", "paid_after_cancel"}:
            return
        state = payment["state"]
        if result == "1":
            state = "paid_after_cancel" if payment["order_status"] in {"cancelled", "rejected"} else "paid"
        elif result == "0":
            state = "failed"
        db.execute("UPDATE bloom_test_payments SET provider_id = ?, state = ?, updated_at = ? WHERE order_id = ?",
                   (provider_id, state, now, order_id))


@router.post("/v1/staff/orders/{order_id}/refund-test", dependencies=[Depends(require_staff)])
def refund_test_payment(order_id: str, db: Db) -> dict[str, str]:
    merchant, secret, _ = config()
    now = int(datetime.now(UTC).timestamp())
    with write(db):
        order = order_row(db, order_id)
        payment = db.execute("SELECT * FROM bloom_test_payments WHERE order_id = ?", (order_id,)).fetchone()
        if (order["status"] not in {"rejected", "cancelled"} or not payment or not payment["provider_id"]
                or payment["state"] not in {"paid", "paid_after_cancel"}):
            raise HTTPException(409, "test_payment_not_refundable")
        refund = db.execute("SELECT * FROM bloom_test_refunds WHERE order_id = ?", (order_id,)).fetchone()
        if refund and refund["state"] == "refunded":
            return {"state": "refunded"}
        if refund and refund["state"] == "initiating" and refund["updated_at"] > now - 120:
            raise HTTPException(409, "test_refund_in_progress")
        provider_key = refund["provider_key"] if refund else secrets.token_hex(16)
        db.execute(
            """INSERT INTO bloom_test_refunds VALUES (?, ?, 'initiating', ?)
               ON CONFLICT(order_id) DO UPDATE SET state = 'initiating', updated_at = excluded.updated_at""",
            (order_id, provider_key, now),
        )
    try:
        values = send_gateway_form("revoke.php", {
            "pg_merchant_id": merchant, "pg_payment_id": payment["provider_id"],
            "pg_salt": secrets.token_hex(12), "pg_idempotency_key": provider_key,
        }, secret)
        state = "refunded" if values.get("pg_status") == "ok" else "refund_reconciliation_required"
    except (URLError, OSError, ValueError, ElementTree.ParseError):
        state = "refund_reconciliation_required"
    db.execute("UPDATE bloom_test_refunds SET state = ?, updated_at = ? WHERE order_id = ?",
               (state, int(datetime.now(UTC).timestamp()), order_id))
    return {"state": state}


@router.post(RESULT_PATH, include_in_schema=False)
async def receive_result(request: Request, db: Db) -> Response:
    merchant, secret, _ = config()
    size = request.headers.get("content-length", "")
    if not size.isdigit() or not 0 < int(size) <= 16384:
        raise HTTPException(413, "invalid_callback_size")
    async with request.form(max_files=0, max_fields=48, max_part_size=4096) as form:
        pairs = form.multi_items()
        fields = dict(pairs)
        if len(fields) != len(pairs) or any(not isinstance(value, str) or len(value) > 4096 for value in fields.values()):
            raise HTTPException(422, "invalid_callback_fields")
    if not fields.get("pg_salt") or not signed("result.php", fields, secret) or fields.get("pg_merchant_id", merchant) != merchant:
        raise HTTPException(401, "invalid_provider_signature")
    await run_in_threadpool(persist_result, db, fields)
    answer = {"pg_status": "ok", "pg_salt": fields["pg_salt"]}
    answer["pg_sig"] = signature("result.php", answer, secret)
    root = ElementTree.Element("response")
    for name, value in answer.items():
        ElementTree.SubElement(root, name).text = value
    return Response(ElementTree.tostring(root, encoding="utf-8", xml_declaration=True), media_type="application/xml")
