from datetime import UTC, datetime, timedelta
from hmac import compare_digest
import secrets
import sqlite3
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, Header, HTTPException, Response
from fastapi.responses import FileResponse
from pydantic import AwareDatetime, BaseModel, Field

from app import (
    ROOT,
    Db,
    Guest,
    GuestOrder,
    IdempotencyKey,
    Input,
    LineRequest,
    OrderRequest,
    guest_order,
    order_row,
    persist_order,
    price_line,
    require_staff,
    token_hash,
    utc_text,
    write,
)


LINK_LIFETIME = timedelta(hours=24)
MAX_GROUP_LINES = 30
SECRET_PATTERN = r"^[A-Za-z0-9_-]{43}$"

SOCIAL_SCHEMA = """
CREATE TABLE IF NOT EXISTS group_carts (
    id TEXT PRIMARY KEY,
    creator_hash TEXT NOT NULL REFERENCES guest_sessions(token_hash),
    invite_hash TEXT,
    expires_at INTEGER NOT NULL,
    version INTEGER NOT NULL DEFAULT 1,
    status TEXT NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'sealed', 'ordered')),
    order_id TEXT UNIQUE REFERENCES orders(id),
    checkout_key TEXT,
    checkout_version INTEGER,
    checkout_pickup TEXT
);
CREATE TABLE IF NOT EXISTS group_cart_lines (
    id TEXT PRIMARY KEY,
    cart_id TEXT NOT NULL REFERENCES group_carts(id),
    member_hash TEXT NOT NULL REFERENCES guest_sessions(token_hash),
    product_id TEXT NOT NULL REFERENCES menu(id),
    line_json TEXT NOT NULL,
    name TEXT NOT NULL,
    unit_price INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS group_cart_lines_by_cart ON group_cart_lines (cart_id);
CREATE TABLE IF NOT EXISTS gift_recipients (
    owner_hash TEXT PRIMARY KEY REFERENCES guest_sessions(token_hash),
    code TEXT UNIQUE NOT NULL
);
CREATE TABLE IF NOT EXISTS gifts (
    id TEXT PRIMARY KEY,
    share_token TEXT NOT NULL,
    share_hash TEXT UNIQUE NOT NULL,
    issuer_key TEXT UNIQUE NOT NULL,
    recipient_hash TEXT NOT NULL REFERENCES guest_sessions(token_hash),
    product_id TEXT NOT NULL REFERENCES menu(id),
    expires_at INTEGER NOT NULL,
    claimed_at INTEGER,
    order_id TEXT UNIQUE REFERENCES orders(id),
    redeem_key TEXT,
    redeem_pickup TEXT
);
"""


router = APIRouter()
Invitation = Annotated[str | None, Header(alias="X-Group-Invitation", pattern=SECRET_PATTERN)]
GiftLink = Annotated[str, Header(alias="X-Gift-Link", pattern=SECRET_PATTERN)]


class GroupLine(BaseModel):
    id: str
    line: LineRequest
    name: str
    unit_price: int
    available: bool
    mine: bool


class GroupCart(BaseModel):
    id: str
    role: Literal["creator", "member"]
    status: Literal["open", "sealed", "ordered", "expired"]
    version: int
    expires_at: str
    lines: list[GroupLine]
    order_id: str | None = None


class GroupInvitation(BaseModel):
    cart: GroupCart
    invitation: str


class GroupVersion(Input):
    version: int = Field(ge=1, strict=True)


class GroupCheckout(GroupVersion):
    pickup_at: AwareDatetime


class RecipientCode(BaseModel):
    code: str
    expires_at: str


class IssueGift(Input):
    product_id: str = Field(min_length=1, max_length=50)
    recipient_code: str = Field(pattern=SECRET_PATTERN)


class GiftInvitation(BaseModel):
    gift_id: str
    gift_token: str
    expires_at: str


class GiftDetails(BaseModel):
    id: str
    product_name: str
    status: Literal["offered", "claimed", "redeemed", "expired"]
    expires_at: str
    order_id: str | None = None


class GiftRedemption(Input):
    pickup_at: AwareDatetime


def epoch_now() -> int:
    return int(datetime.now(UTC).timestamp())


def expiry_text(value: int) -> str:
    return utc_text(datetime.fromtimestamp(value, UTC))


def session_expiry(db: sqlite3.Connection, owner: str) -> int:
    if db.execute("SELECT 1 FROM bloom_verified_profiles WHERE owner_hash = ?", (owner,)).fetchone() is not None:
        return int((datetime.now(UTC) + LINK_LIFETIME).timestamp())
    expiry = db.execute("SELECT expires_at FROM guest_sessions WHERE token_hash = ?", (owner,)).fetchone()
    if expiry is None or expiry[0] <= epoch_now():
        raise HTTPException(401, "invalid_session", headers={"WWW-Authenticate": "Bearer"})
    return expiry[0]


def new_link_expiry(owner_expires_at: int) -> int:
    return min(owner_expires_at, int((datetime.now(UTC) + LINK_LIFETIME).timestamp()))


@router.get("/group", include_in_schema=False)
def group_page() -> FileResponse:
    return FileResponse(ROOT / "group.html", headers={"Referrer-Policy": "no-referrer"})


@router.get("/gift", include_in_schema=False)
def gift_page() -> FileResponse:
    return FileResponse(ROOT / "gifts.html", headers={"Referrer-Policy": "no-referrer"})


def cart_row(
    db: sqlite3.Connection, cart_id: str, actor: str, invite: str | None = None
) -> sqlite3.Row:
    row = db.execute("SELECT * FROM group_carts WHERE id = ?", (cart_id,)).fetchone()
    if row is not None:
        if row["creator_hash"] == actor:
            return row
        if (
            invite and row["invite_hash"] and row["expires_at"] > epoch_now()
            and compare_digest(token_hash(invite), row["invite_hash"])
        ):
            return row
    raise HTTPException(404, "group_not_found")


def cart_view(db: sqlite3.Connection, row: sqlite3.Row, actor: str) -> GroupCart:
    creator = actor == row["creator_hash"]
    status = row["status"]
    if status != "ordered" and row["expires_at"] <= epoch_now():
        status = "expired"
    lines = db.execute(
        """SELECT l.*, m.available FROM group_cart_lines AS l
           JOIN menu AS m ON m.id = l.product_id
           WHERE l.cart_id = ? ORDER BY l.rowid""",
        (row["id"],),
    )
    return GroupCart(
        id=row["id"], role="creator" if creator else "member", status=status,
        version=row["version"], expires_at=expiry_text(row["expires_at"]),
        order_id=row["order_id"] if creator else None,
        lines=[
            GroupLine(
                id=line["id"], line=LineRequest.model_validate_json(line["line_json"]),
                name=line["name"], unit_price=line["unit_price"],
                available=bool(line["available"]), mine=actor == line["member_hash"],
            )
            for line in lines
        ],
    )


def expect_cart_status(row: sqlite3.Row, status: str) -> None:
    if row["expires_at"] <= epoch_now():
        raise HTTPException(409, "group_expired")
    if row["status"] != status:
        raise HTTPException(409, "group_state_conflict")


def expect_version(row: sqlite3.Row, version: int) -> None:
    if row["version"] != version:
        raise HTTPException(409, "group_version_conflict")


@router.post("/v1/groups", status_code=201, response_model_exclude_none=True)
def create_group(db: Db, actor: Guest) -> GroupInvitation:
    cart_id = secrets.token_urlsafe(18)
    invitation = secrets.token_urlsafe(32)
    with write(db):
        expires_at = new_link_expiry(session_expiry(db, actor))
        db.execute(
            """INSERT INTO group_carts (id, creator_hash, invite_hash, expires_at)
               VALUES (?, ?, ?, ?)""",
            (cart_id, actor, token_hash(invitation), expires_at),
        )
        return GroupInvitation(cart=cart_view(db, cart_row(db, cart_id, actor), actor), invitation=invitation)


@router.get("/v1/groups/{cart_id}", response_model_exclude_none=True)
def load_group(cart_id: str, db: Db, actor: Guest, invite: Invitation = None) -> GroupCart:
    with db:
        db.execute("BEGIN")
        return cart_view(db, cart_row(db, cart_id, actor, invite), actor)


@router.post("/v1/groups/{cart_id}/invitation", response_model_exclude_none=True)
def rotate_group_invitation(cart_id: str, db: Db, actor: Guest) -> GroupInvitation:
    invitation = secrets.token_urlsafe(32)
    with write(db):
        row = cart_row(db, cart_id, actor)
        expect_cart_status(row, "open")
        db.execute("UPDATE group_carts SET invite_hash = ? WHERE id = ?", (token_hash(invitation), cart_id))
        return GroupInvitation(cart=cart_view(db, cart_row(db, cart_id, actor), actor), invitation=invitation)


@router.delete("/v1/groups/{cart_id}/invitation", status_code=204)
def revoke_group_invitation(cart_id: str, db: Db, actor: Guest) -> Response:
    with write(db):
        cart_row(db, cart_id, actor)
        db.execute("UPDATE group_carts SET invite_hash = NULL WHERE id = ?", (cart_id,))
    return Response(status_code=204)


def group_line_update(
    db: sqlite3.Connection, cart_id: str, actor: str, invite: str | None,
    line_id: str | None, payload: LineRequest | None,
) -> GroupCart:
    with write(db):
        row = cart_row(db, cart_id, actor, invite)
        expect_cart_status(row, "open")
        if line_id is None:
            count = db.execute("SELECT COUNT(*) FROM group_cart_lines WHERE cart_id = ?", (cart_id,)).fetchone()[0]
            if count >= MAX_GROUP_LINES:
                raise HTTPException(409, "group_line_limit")
            snapshot = price_line(db, payload)
            db.execute(
                """INSERT INTO group_cart_lines (id, cart_id, member_hash, product_id, line_json, name, unit_price)
                   VALUES (?, ?, ?, ?, ?, ?, ?)""",
                (secrets.token_urlsafe(12), cart_id, actor, payload.product_id,
                 payload.model_dump_json(), snapshot.name, snapshot.unit_price),
            )
        else:
            entry = db.execute(
                "SELECT id FROM group_cart_lines WHERE id = ? AND cart_id = ? AND member_hash = ?",
                (line_id, cart_id, actor),
            ).fetchone()
            if entry is None:
                raise HTTPException(404, "group_line_not_found")
            if payload is None:
                db.execute("DELETE FROM group_cart_lines WHERE id = ?", (line_id,))
            else:
                snapshot = price_line(db, payload)
                db.execute(
                    """UPDATE group_cart_lines SET product_id = ?, line_json = ?, name = ?, unit_price = ?
                       WHERE id = ?""",
                    (payload.product_id, payload.model_dump_json(), snapshot.name, snapshot.unit_price, line_id),
                )
        db.execute("UPDATE group_carts SET version = version + 1 WHERE id = ?", (cart_id,))
        return cart_view(db, cart_row(db, cart_id, actor, invite), actor)


@router.post("/v1/groups/{cart_id}/lines", status_code=201, response_model_exclude_none=True)
def add_group_line(cart_id: str, payload: LineRequest, db: Db, actor: Guest, invite: Invitation = None) -> GroupCart:
    return group_line_update(db, cart_id, actor, invite, None, payload)


@router.put("/v1/groups/{cart_id}/lines/{line_id}", response_model_exclude_none=True)
def change_group_line(
    cart_id: str, line_id: str, payload: LineRequest, db: Db, actor: Guest, invite: Invitation = None,
) -> GroupCart:
    return group_line_update(db, cart_id, actor, invite, line_id, payload)


@router.delete("/v1/groups/{cart_id}/lines/{line_id}", response_model_exclude_none=True)
def delete_group_line(cart_id: str, line_id: str, db: Db, actor: Guest, invite: Invitation = None) -> GroupCart:
    return group_line_update(db, cart_id, actor, invite, line_id, None)


@router.post("/v1/groups/{cart_id}/seal", response_model_exclude_none=True)
def seal_group(cart_id: str, payload: GroupVersion, db: Db, actor: Guest) -> GroupCart:
    with write(db):
        row = cart_row(db, cart_id, actor)
        expect_cart_status(row, "open")
        expect_version(row, payload.version)
        if db.execute("SELECT 1 FROM group_cart_lines WHERE cart_id = ? LIMIT 1", (cart_id,)).fetchone() is None:
            raise HTTPException(409, "group_empty")
        db.execute("UPDATE group_carts SET status = 'sealed', version = version + 1 WHERE id = ?", (cart_id,))
        return cart_view(db, cart_row(db, cart_id, actor), actor)


@router.post("/v1/groups/{cart_id}/reopen", response_model_exclude_none=True)
def reopen_group(cart_id: str, payload: GroupVersion, db: Db, actor: Guest) -> GroupCart:
    with write(db):
        row = cart_row(db, cart_id, actor)
        expect_cart_status(row, "sealed")
        expect_version(row, payload.version)
        db.execute("UPDATE group_carts SET status = 'open', version = version + 1 WHERE id = ?", (cart_id,))
        return cart_view(db, cart_row(db, cart_id, actor), actor)


@router.post("/v1/groups/{cart_id}/checkout", status_code=201, response_model_exclude_none=True)
def checkout_group(
    cart_id: str, payload: GroupCheckout, idempotency_key: IdempotencyKey,
    db: Db, actor: Guest, response: Response,
) -> GuestOrder:
    pickup_at = utc_text(payload.pickup_at)
    with write(db):
        row = cart_row(db, cart_id, actor)
        if row["order_id"]:
            if (
                row["checkout_key"] != idempotency_key or row["checkout_version"] != payload.version
                or row["checkout_pickup"] != pickup_at
            ):
                raise HTTPException(409, "group_already_ordered")
            response.status_code = 200
            return guest_order(db, order_row(db, row["order_id"], actor))

        expect_cart_status(row, "sealed")
        expect_version(row, payload.version)
        lines = db.execute("SELECT line_json FROM group_cart_lines WHERE cart_id = ? ORDER BY rowid", (cart_id,))
        order_payload = OrderRequest(
            pickup_at=payload.pickup_at,
            lines=[LineRequest.model_validate_json(line["line_json"]) for line in lines],
        )
        order, _ = persist_order(db, order_payload, actor, secrets.token_urlsafe(32))
        db.execute(
            """UPDATE group_carts SET status = 'ordered', version = version + 1, order_id = ?,
               checkout_key = ?, checkout_version = ?, checkout_pickup = ? WHERE id = ?""",
            (order.id, idempotency_key, payload.version, pickup_at, cart_id),
        )
        return order


@router.post("/v1/gift-recipient")
def recipient_code(db: Db, actor: Guest) -> RecipientCode:
    with write(db):
        expires_at = session_expiry(db, actor)
        db.execute(
            "INSERT OR IGNORE INTO gift_recipients (owner_hash, code) VALUES (?, ?)",
            (actor, secrets.token_urlsafe(32)),
        )
        row = db.execute("SELECT code FROM gift_recipients WHERE owner_hash = ?", (actor,)).fetchone()
        return RecipientCode(code=row["code"], expires_at=expiry_text(expires_at))


@router.post("/v1/staff/gifts", status_code=201, dependencies=[Depends(require_staff)])
def issue_gift(payload: IssueGift, idempotency_key: IdempotencyKey, db: Db, response: Response) -> GiftInvitation:
    with write(db):
        recipient = db.execute(
            "SELECT owner_hash FROM gift_recipients WHERE code = ?", (payload.recipient_code,)
        ).fetchone()
        if recipient is None:
            raise HTTPException(404, "gift_recipient_not_found")
        owner = recipient["owner_hash"]
        existing = db.execute("SELECT * FROM gifts WHERE issuer_key = ?", (idempotency_key,)).fetchone()
        if existing is not None:
            if existing["product_id"] != payload.product_id or existing["recipient_hash"] != owner:
                raise HTTPException(409, "idempotency_conflict")
            response.status_code = 200
            return GiftInvitation(
                gift_id=existing["id"], gift_token=existing["share_token"],
                expires_at=expiry_text(existing["expires_at"]),
            )

        expires_at = new_link_expiry(session_expiry(db, owner))
        price_line(db, LineRequest(product_id=payload.product_id, quantity=1))
        gift_id = secrets.token_urlsafe(18)
        gift_token = secrets.token_urlsafe(32)
        db.execute(
            """INSERT INTO gifts (id, share_token, share_hash, issuer_key, recipient_hash, product_id, expires_at)
               VALUES (?, ?, ?, ?, ?, ?, ?)""",
            (gift_id, gift_token, token_hash(gift_token), idempotency_key, owner, payload.product_id, expires_at),
        )
        return GiftInvitation(gift_id=gift_id, gift_token=gift_token, expires_at=expiry_text(expires_at))


def gift_row(db: sqlite3.Connection, actor: str, link: str) -> sqlite3.Row:
    gift = db.execute(
        """SELECT g.*, m.name AS product_name FROM gifts AS g JOIN menu AS m ON m.id = g.product_id
           WHERE g.share_hash = ? AND g.recipient_hash = ?""",
        (token_hash(link), actor),
    ).fetchone()
    if gift is None:
        raise HTTPException(404, "gift_not_found")
    return gift


def gift_view(row: sqlite3.Row) -> GiftDetails:
    status = "offered"
    if row["order_id"]:
        status = "redeemed"
    elif row["expires_at"] <= epoch_now():
        status = "expired"
    elif row["claimed_at"] is not None:
        status = "claimed"
    return GiftDetails(
        id=row["id"], product_name=row["product_name"], status=status,
        expires_at=expiry_text(row["expires_at"]), order_id=row["order_id"],
    )


@router.get("/v1/gifts/offer", response_model_exclude_none=True)
def get_gift(db: Db, actor: Guest, gift_link: GiftLink) -> GiftDetails:
    return gift_view(gift_row(db, actor, gift_link))


@router.post("/v1/gifts/claim", response_model_exclude_none=True)
def claim_gift(db: Db, actor: Guest, gift_link: GiftLink) -> GiftDetails:
    with write(db):
        row = gift_row(db, actor, gift_link)
        gift = gift_view(row)
        if gift.status == "expired":
            raise HTTPException(409, "gift_expired")
        if gift.status == "offered":
            db.execute("UPDATE gifts SET claimed_at = ? WHERE id = ?", (epoch_now(), row["id"]))
            return gift_view(gift_row(db, actor, gift_link))
        return gift


@router.post("/v1/gifts/redeem", status_code=201, response_model_exclude_none=True)
def redeem_gift(
    payload: GiftRedemption, idempotency_key: IdempotencyKey, db: Db,
    actor: Guest, gift_link: GiftLink, response: Response,
) -> GuestOrder:
    pickup_at = utc_text(payload.pickup_at)
    with write(db):
        row = gift_row(db, actor, gift_link)
        gift = gift_view(row)
        if gift.status == "redeemed":
            if row["redeem_key"] != idempotency_key or row["redeem_pickup"] != pickup_at:
                raise HTTPException(409, "gift_already_redeemed")
            response.status_code = 200
            return guest_order(db, order_row(db, row["order_id"], actor))
        if gift.status != "claimed":
            raise HTTPException(409, "gift_expired" if gift.status == "expired" else "gift_claim_required")

        order_payload = OrderRequest(
            pickup_at=payload.pickup_at,
            lines=[LineRequest(product_id=row["product_id"], quantity=1)],
        )
        order, _ = persist_order(db, order_payload, actor, secrets.token_urlsafe(32), complimentary=True)
        db.execute(
            "UPDATE gifts SET order_id = ?, redeem_key = ?, redeem_pickup = ? WHERE id = ?",
            (order.id, idempotency_key, pickup_at, row["id"]),
        )
        return order
