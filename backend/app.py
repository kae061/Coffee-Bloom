import asyncio
from collections.abc import Iterator
from contextlib import asynccontextmanager, closing, contextmanager
from datetime import UTC, datetime, time, timedelta
from hashlib import sha256
from hmac import compare_digest
import json
import logging
import os
from pathlib import Path
import secrets
import sqlite3
from typing import Annotated, Literal
from zoneinfo import ZoneInfo

import qrcode
from qrcode.image.svg import SvgPathFillImage

from fastapi import Query, APIRouter, Depends, FastAPI, Header, HTTPException, Request, Response
from fastapi.responses import FileResponse
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import AwareDatetime, BaseModel, ConfigDict, Field


ROOT = Path(__file__).resolve().parent
log = logging.getLogger(__name__)
SHOP_ZONE = ZoneInfo("Asia/Bishkek")
SLOT_STEP = timedelta(minutes=10)
MINIMUM_LEAD = timedelta(minutes=5)
SLOT_CAPACITY = 3
SESSION_LIFETIME = timedelta(hours=72)
PICKUP_CODE_LIFETIME = timedelta(hours=2)

# Prices are in tyiyn. The local seed uses the Android catalog IDs and prices.
CATALOG = (
    ("cappuccino", "Капучино", 22000, 250, 350, True, True),
    ("cortado", "Кортадо", 19000, 120, 220, True, True),
    ("tonic", "Эспрессо-тоник", 26000, 300, 400, False, False),
    ("flat_white", "Флэт уайт", 24000, 200, 300, True, True),
    ("matcha", "Матча со льдом", 28000, 300, 400, True, False),
    ("croissant", "Круассан", 17000, 0, 0, False, False),
    ("brownie", "Брауни", 21000, 0, 0, False, False),
    ("lemon_cake", "Лимонный кекс", 18500, 0, 0, False, False),
    ("espresso", "Эспрессо", 11500, 30, 60, False, True),
    ("americano", "Американо", 16500, 200, 300, False, True),
    ("latte", "Латте", 25500, 300, 400, True, True),
    ("filter_coffee", "Фильтр-кофе", 20500, 250, 350, False, True),
    ("cold_brew", "Колд брю", 25000, 300, 400, False, False),
    ("iced_latte", "Айс-латте", 27500, 300, 400, True, False),
    ("carrot_cake", "Морковный торт", 27500, 0, 0, False, False),
    ("cinnamon_bun", "Булочка с корицей", 19000, 0, 0, False, False),
    ("cheesecake", "Чизкейк", 29000, 0, 0, False, False),
)

MILK = {"Regular": "Коровье молоко", "Oat": "Овсяное молоко", "Coconut": "Кокосовое молоко"}
SYRUP = {"None": "Без сиропа", "Vanilla": "Ванильный сироп", "Caramel": "Карамельный сироп"}
BEANS = {"House": "Бленд Bloom", "Brazil": "Бразилия", "Ethiopia": "Эфиопия"}
FOAM = {"Regular": "Классическая пенка", "Light": "Лёгкая пенка", "Extra": "Пышная пенка"}

Status = Literal["pending", "accepted", "preparing", "ready", "issued", "rejected", "cancelled"]
StaffTransition = Literal["accepted", "preparing", "ready", "rejected", "cancelled"]
TRANSITIONS: dict[str, frozenset[str]] = {
    "pending": frozenset(("accepted", "rejected", "cancelled")),
    "accepted": frozenset(("preparing", "cancelled")),
    "preparing": frozenset(("ready", "cancelled")),
    "ready": frozenset(("cancelled",)),
}
ACTIVE = frozenset(TRANSITIONS)

SCHEMA = """
CREATE TABLE IF NOT EXISTS menu (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    price INTEGER NOT NULL CHECK (price >= 0),
    volume INTEGER NOT NULL,
    large_volume INTEGER NOT NULL,
    has_milk INTEGER NOT NULL,
    allows_beans INTEGER NOT NULL,
    available INTEGER NOT NULL DEFAULT 1 CHECK (available IN (0, 1)),
    image_url TEXT
);
CREATE TABLE IF NOT EXISTS guest_sessions (
    token_hash TEXT PRIMARY KEY,
    expires_at INTEGER NOT NULL,
    owner_hash TEXT REFERENCES guest_sessions(token_hash)
);
CREATE TABLE IF NOT EXISTS orders (
    id TEXT PRIMARY KEY,
    owner_hash TEXT NOT NULL REFERENCES guest_sessions(token_hash),
    idempotency_key TEXT NOT NULL,
    request_hash TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'pending' CHECK (
        status IN ('pending', 'accepted', 'preparing', 'ready', 'issued', 'rejected', 'cancelled')
    ),
    pickup_at TEXT NOT NULL,
    total INTEGER NOT NULL CHECK (total >= 0),
    payment TEXT NOT NULL DEFAULT 'at_counter',
    comment TEXT NOT NULL,
    created_at TEXT NOT NULL,
    arrival_minutes INTEGER,
    arrival_reported_at TEXT,
    pickup_code TEXT UNIQUE,
    pickup_code_expires_at INTEGER,
    UNIQUE (owner_hash, idempotency_key)
);
CREATE INDEX IF NOT EXISTS orders_by_slot ON orders (pickup_at, status);
CREATE TABLE IF NOT EXISTS order_lines (
    order_id TEXT NOT NULL REFERENCES orders(id),
    position INTEGER NOT NULL,
    product_id TEXT NOT NULL,
    name TEXT NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_price INTEGER NOT NULL CHECK (unit_price >= 0),
    options_json TEXT NOT NULL,
    modifiers_json TEXT NOT NULL,
    PRIMARY KEY (order_id, position)
);
"""


class Input(BaseModel):
    model_config = ConfigDict(extra="forbid")


class DrinkOptions(Input):
    large: bool = Field(default=False, strict=True)
    medium: bool = Field(default=False, strict=True)
    milk: Literal["Regular", "Oat", "Coconut"] = "Regular"
    syrup: Literal["None", "Vanilla", "Caramel"] = "None"
    sugar: int = Field(default=0, ge=0, le=3, strict=True)
    beans: Literal["House", "Brazil", "Ethiopia"] = "House"
    foam: Literal["Regular", "Light", "Extra"] = "Regular"


class LineRequest(Input):
    product_id: str = Field(min_length=1, max_length=50)
    quantity: int = Field(ge=1, le=99, strict=True)
    options: DrinkOptions = Field(default_factory=DrinkOptions)


class OrderRequest(Input):
    pickup_at: AwareDatetime
    lines: list[LineRequest] = Field(min_length=1, max_length=30)
    comment: str = Field(default="", max_length=250)


class ArrivalRequest(Input):
    minutes: int = Field(ge=1, le=120, strict=True)


class TransitionRequest(Input):
    status: StaffTransition


class RedeemRequest(Input):
    code: str = Field(min_length=1, max_length=64)


class AvailabilityRequest(Input):
    available: bool = Field(strict=True)


class GuestSession(BaseModel):
    token: str
    expires_at: str


class MenuItem(BaseModel):
    id: str
    name: str
    price: int
    available: bool
    volume: int
    large_volume: int
    has_milk: bool
    allows_beans: bool
    image_url: str | None = None


class MenuResponse(BaseModel):
    items: list[MenuItem]
    currency: Literal["KGS"] = "KGS"


class Slot(BaseModel):
    pickup_at: str
    local_pickup_at: str
    capacity: int
    remaining: int


class SlotResponse(BaseModel):
    timezone: str
    slots: list[Slot]


class OrderLine(BaseModel):
    product_id: str
    name: str
    quantity: int
    unit_price: int
    options: DrinkOptions
    modifiers: list[str]


class OrderSummary(BaseModel):
    id: str
    status: Status
    pickup_at: str
    total: int
    lines: list[OrderLine]
    currency: Literal["KGS"] = "KGS"
    payment: Literal["at_counter", "gift", "freedompay_test"] = "at_counter"
    payment_state: str | None = None
    refund_state: str | None = None
    comment: str
    arrival_minutes: int | None = None
    arrival_reported_at: str | None = None


class GuestOrder(OrderSummary):
    pickup_code: str | None = None
    pickup_code_expires_at: str | None = None


class StaffOrders(BaseModel):
    orders: list[OrderSummary]


def utc_text(value: datetime) -> str:
    return value.astimezone(UTC).isoformat().replace("+00:00", "Z")


def token_hash(value: str) -> str:
    return sha256(value.encode()).hexdigest()


def connect(path: Path) -> sqlite3.Connection:
    db = sqlite3.connect(path, timeout=5, isolation_level=None, check_same_thread=False)
    db.row_factory = sqlite3.Row
    db.execute("PRAGMA foreign_keys = ON")
    return db


@contextmanager
def write(db: sqlite3.Connection) -> Iterator[None]:
    db.execute("BEGIN IMMEDIATE")
    try:
        yield
        db.commit()
    except BaseException:
        db.rollback()
        raise


async def push_worker(path: Path) -> None:
    def deliver() -> None:
        with closing(connect(path)) as db:
            drain_push(db)

    while True:
        try:
            await asyncio.to_thread(deliver)
        except Exception:
            log.warning("Coffee Bloom notification worker unavailable")
        await asyncio.sleep(20)


@asynccontextmanager
async def lifespan(app: FastAPI):
    staff_token = os.environ.get("BLOOM_STAFF_TOKEN", "")
    if not 32 <= len(staff_token) <= 256 or not all("!" <= char <= "~" for char in staff_token):
        raise RuntimeError("BLOOM_STAFF_TOKEN must have 32–256 visible ASCII characters")
    db_path = Path(os.environ.get("BLOOM_DB_PATH", ROOT / "pilot.sqlite3")).expanduser().resolve()
    db_path.parent.mkdir(parents=True, exist_ok=True)
    with closing(connect(db_path)) as db:
        db.execute("PRAGMA journal_mode = WAL")
        db.executescript(SCHEMA)
        with write(db):
            menu_columns = {row["name"] for row in db.execute("PRAGMA table_info(menu)")}
            if "image_url" not in menu_columns:
                db.execute("ALTER TABLE menu ADD COLUMN image_url TEXT")
            columns = {row["name"] for row in db.execute("PRAGMA table_info(orders)")}
            if "payment" not in columns:
                db.execute("ALTER TABLE orders ADD COLUMN payment TEXT NOT NULL DEFAULT 'at_counter'")
            session_columns = {row["name"] for row in db.execute("PRAGMA table_info(guest_sessions)")}
            if "owner_hash" not in session_columns:
                db.execute("ALTER TABLE guest_sessions ADD COLUMN owner_hash TEXT REFERENCES guest_sessions(token_hash)")
        db.executescript(PROVIDER_SCHEMA)
        db.executescript(PAYMENT_SCHEMA)
        db.executescript(SOCIAL_SCHEMA)
        db.executescript(VENUE_SCHEMA)
        with write(db):
            db.executemany(
                """INSERT OR IGNORE INTO menu
                   (id, name, price, volume, large_volume, has_milk, allows_beans)
                   VALUES (?, ?, ?, ?, ?, ?, ?)""",
                CATALOG,
            )
    app.state.db_path = db_path
    app.state.staff_token = staff_token.encode("ascii")
    task = asyncio.create_task(push_worker(db_path)) if firebase_enabled() else None
    try:
        yield
    finally:
        if task is not None:
            task.cancel()
            try:
                await task
            except asyncio.CancelledError:
                pass


app = FastAPI(title="Coffee Bloom local pickup pilot", lifespan=lifespan)


@app.middleware("http")
async def disable_response_cache(request: Request, call_next):
    response = await call_next(request)
    response.headers["Cache-Control"] = "no-store"
    return response


def database(request: Request) -> Iterator[sqlite3.Connection]:
    with closing(connect(request.app.state.db_path)) as db:
        yield db


Db = Annotated[sqlite3.Connection, Depends(database)]
Bearer = Annotated[HTTPAuthorizationCredentials | None, Depends(HTTPBearer(auto_error=False))]
IdempotencyKey = Annotated[str, Header(pattern=r"^[!-~]{1,128}$")]


def unauthorized() -> HTTPException:
    return HTTPException(401, "invalid_session", headers={"WWW-Authenticate": "Bearer"})


def require_staff(request: Request, auth: Bearer) -> None:
    if auth is None or not compare_digest(auth.credentials.encode(), request.app.state.staff_token):
        raise unauthorized()


def guest_identity(db: Db, auth: Bearer) -> str:
    if auth is None:
        raise unauthorized()
    owner = token_hash(auth.credentials)
    session = db.execute(
        "SELECT coalesce(owner_hash, token_hash) FROM guest_sessions WHERE token_hash = ? AND expires_at > ?",
        (owner, int(datetime.now(UTC).timestamp())),
    ).fetchone()
    if session is None:
        raise unauthorized()
    return session[0]


Guest = Annotated[str, Depends(guest_identity)]
staff_api = APIRouter(prefix="/v1/staff", dependencies=[Depends(require_staff)])


def candidate_slots(now: datetime) -> Iterator[datetime]:
    day = now.astimezone(SHOP_ZONE).date()
    for service_date in (day, day + timedelta(days=1)):
        start = datetime.combine(service_date, time(8), SHOP_ZONE)
        close = datetime.combine(service_date, time(20), SHOP_ZONE)
        while start < close:
            if start.astimezone(UTC) >= now + MINIMUM_LEAD:
                yield start
            start += SLOT_STEP


def order_row(db: sqlite3.Connection, order_id: str, owner: str | None = None) -> sqlite3.Row:
    if owner is None:
        order = db.execute("SELECT * FROM orders WHERE id = ?", (order_id,)).fetchone()
    else:
        order = db.execute(
            "SELECT * FROM orders WHERE id = ? AND owner_hash = ?", (order_id, owner)
        ).fetchone()
    if order is None:
        raise HTTPException(404, "order_not_found")
    return order


def order_summary(db: sqlite3.Connection, order: sqlite3.Row) -> OrderSummary:
    lines = db.execute(
        "SELECT * FROM order_lines WHERE order_id = ? ORDER BY position", (order["id"],)
    )
    payment = db.execute("SELECT state FROM bloom_test_payments WHERE order_id = ?", (order["id"],)).fetchone() \
        if order["payment"] == "freedompay_test" else None
    refund = db.execute("SELECT state FROM bloom_test_refunds WHERE order_id = ?", (order["id"],)).fetchone() if payment else None
    return OrderSummary(
        id=order["id"],
        status=order["status"],
        pickup_at=order["pickup_at"],
        total=order["total"],
        payment=order["payment"],
        payment_state=payment["state"] if payment else None,
        refund_state=refund["state"] if refund else None,
        comment=order["comment"],
        arrival_minutes=order["arrival_minutes"],
        arrival_reported_at=order["arrival_reported_at"],
        lines=[
            OrderLine(
                product_id=line["product_id"],
                name=line["name"],
                quantity=line["quantity"],
                unit_price=line["unit_price"],
                options=DrinkOptions.model_validate_json(line["options_json"]),
                modifiers=json.loads(line["modifiers_json"]),
            )
            for line in lines
        ],
    )


def guest_order(db: sqlite3.Connection, order: sqlite3.Row) -> GuestOrder:
    summary = order_summary(db, order).model_dump()
    expires_at = order["pickup_code_expires_at"]
    if order["status"] == "ready" and expires_at > datetime.now(UTC).timestamp():
        summary["pickup_code"] = order["pickup_code"]
        summary["pickup_code_expires_at"] = utc_text(datetime.fromtimestamp(expires_at, UTC))
    return GuestOrder(**summary)


def price_line(db: sqlite3.Connection, line: LineRequest) -> OrderLine:
    item = db.execute("SELECT * FROM menu WHERE id = ?", (line.product_id,)).fetchone()
    if item is None or not item["available"]:
        raise HTTPException(409, "product_unavailable")
    options = line.options
    if (
        (options.large and options.medium)
        or (not item["volume"] and options != DrinkOptions())
        or (not item["has_milk"] and (options.milk != "Regular" or options.foam != "Regular"))
        or (not item["allows_beans"] and options.beans != "House")
    ):
        raise HTTPException(422, "unsupported_drink_options")

    price = item["price"]
    if options.large:
        price += 4000
    elif options.medium:
        price += 2000
    if options.milk != "Regular":
        price += 4500
    if options.syrup != "None":
        price += 3000

    modifiers = []
    if item["volume"]:
        volume = item["large_volume"] if options.large else (
            (item["volume"] + item["large_volume"]) // 2 if options.medium else item["volume"]
        )
        modifiers.append(f"{volume} мл")
        if item["has_milk"]:
            modifiers.extend((MILK[options.milk], FOAM[options.foam]))
        if item["allows_beans"]:
            modifiers.append(BEANS[options.beans])
        modifiers.append(SYRUP[options.syrup])
        modifiers.append(f"Сахар × {options.sugar}" if options.sugar else "Без сахара")
    return OrderLine(
        product_id=line.product_id,
        name=item["name"],
        quantity=line.quantity,
        unit_price=price,
        options=options,
        modifiers=modifiers,
    )


@app.get("/staff", include_in_schema=False)
def staff_panel() -> FileResponse:
    return FileResponse(ROOT / "staff.html")


@app.get("/order", include_in_schema=False)
def customer_page() -> FileResponse:
    return FileResponse(ROOT / "customer.html")


@app.get("/v1/menu")
def get_menu(db: Db, q: str | None = Query(default=None, max_length=80)) -> MenuResponse:
    term = (q or "").strip().casefold()
    rows = db.execute("SELECT * FROM menu ORDER BY rowid")
    return MenuResponse(items=[
        MenuItem(**dict(row)) for row in rows
        if not term or term in row["name"].casefold()
    ])


@app.get("/v1/slots")
def get_slots(db: Db) -> SlotResponse:
    slots = list(candidate_slots(datetime.now(UTC)))
    reservations = db.execute(
        """SELECT pickup_at, COUNT(*) AS count FROM orders
           WHERE pickup_at >= ? AND status NOT IN ('rejected', 'cancelled')
           GROUP BY pickup_at""",
        (utc_text(slots[0]),),
    )
    counts = {row["pickup_at"]: row["count"] for row in reservations}
    return SlotResponse(
        timezone=SHOP_ZONE.key,
        slots=[
            Slot(
                pickup_at=utc_text(slot),
                local_pickup_at=slot.isoformat(),
                capacity=SLOT_CAPACITY,
                remaining=max(0, SLOT_CAPACITY - counts.get(utc_text(slot), 0)),
            )
            for slot in slots
        ],
    )


@app.post("/v1/guest-sessions", status_code=201)
def create_guest_session(db: Db) -> GuestSession:
    token = secrets.token_urlsafe(32)
    expires_at = int((datetime.now(UTC) + SESSION_LIFETIME).timestamp())
    db.execute("INSERT INTO guest_sessions (token_hash, expires_at) VALUES (?, ?)", (token_hash(token), expires_at))
    return GuestSession(token=token, expires_at=utc_text(datetime.fromtimestamp(expires_at, UTC)))


def persist_order(
    db: sqlite3.Connection, payload: OrderRequest, owner: str, idempotency_key: str,
    *, complimentary: bool = False,
) -> tuple[GuestOrder, bool]:
    pickup_at = utc_text(payload.pickup_at)
    contents = payload.model_dump(mode="json")
    # Keep idempotency hashes compatible with clients created before size M.
    for line in contents["lines"]:
        if not line["options"]["medium"]:
            line["options"].pop("medium")
    contents["pickup_at"] = pickup_at
    contents["comment"] = payload.comment.strip()
    if complimentary:
        contents["payment"] = "gift"
    request_hash = token_hash(json.dumps(contents, sort_keys=True, separators=(",", ":")))

    order = db.execute(
        "SELECT * FROM orders WHERE owner_hash = ? AND idempotency_key = ?",
        (owner, idempotency_key),
    ).fetchone()
    if order is not None:
        if order["request_hash"] != request_hash:
            raise HTTPException(409, "idempotency_conflict")
        return guest_order(db, order), False

    now = datetime.now(UTC)
    if not any(utc_text(slot) == pickup_at for slot in candidate_slots(now)):
        raise HTTPException(409, "slot_unavailable")
    count = db.execute(
        """SELECT COUNT(*) FROM orders
           WHERE pickup_at = ? AND status NOT IN ('rejected', 'cancelled')""",
        (pickup_at,),
    ).fetchone()[0]
    if count >= SLOT_CAPACITY:
        raise HTTPException(409, "slot_full")

    lines = [price_line(db, line) for line in payload.lines]
    if complimentary:
        lines = [line.model_copy(update={"unit_price": 0}) for line in lines]
    order_id = secrets.token_urlsafe(18)
    total = sum(line.unit_price * line.quantity for line in lines)
    db.execute(
        """INSERT INTO orders
           (id, owner_hash, idempotency_key, request_hash, pickup_at, total, comment, created_at, payment)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
        (order_id, owner, idempotency_key, request_hash, pickup_at, total, contents["comment"], utc_text(now),
         "gift" if complimentary else "at_counter"),
    )
    db.executemany(
        """INSERT INTO order_lines
           (order_id, position, product_id, name, quantity, unit_price, options_json, modifiers_json)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
        [
            (
                order_id, position, line.product_id, line.name, line.quantity, line.unit_price,
                line.options.model_dump_json(), json.dumps(line.modifiers, ensure_ascii=False),
            )
            for position, line in enumerate(lines)
        ],
    )
    return guest_order(db, order_row(db, order_id, owner)), True


@app.post("/v1/orders", status_code=201, response_model_exclude_none=True)
def create_order(
    payload: OrderRequest, idempotency_key: IdempotencyKey, db: Db, owner: Guest, response: Response
) -> GuestOrder:
    with write(db):
        order, created = persist_order(db, payload, owner, idempotency_key)
    if not created:
        response.status_code = 200
    return order


@app.get("/v1/orders/{order_id}", response_model_exclude_none=True)
def get_order(order_id: str, db: Db, owner: Guest) -> GuestOrder:
    return guest_order(db, order_row(db, order_id, owner))


@app.get("/v1/orders/{order_id}/pickup-qr", response_class=Response)
def get_pickup_qr(order_id: str, db: Db, owner: Guest) -> Response:
    order = guest_order(db, order_row(db, order_id, owner))
    if order.pickup_code is None:
        raise HTTPException(409, "pickup_code_inactive")
    image = qrcode.make(order.pickup_code, image_factory=SvgPathFillImage)
    return Response(content=image.to_string(), media_type="image/svg+xml")


@app.post("/v1/orders/{order_id}/arrival", response_model_exclude_none=True)
def report_arrival(order_id: str, payload: ArrivalRequest, db: Db, owner: Guest) -> GuestOrder:
    with write(db):
        order = order_row(db, order_id, owner)
        if order["status"] not in ACTIVE:
            raise HTTPException(409, "order_not_active")
        db.execute(
            "UPDATE orders SET arrival_minutes = ?, arrival_reported_at = ? WHERE id = ?",
            (payload.minutes, utc_text(datetime.now(UTC)), order_id),
        )
        return guest_order(db, order_row(db, order_id, owner))


@staff_api.get("/orders", response_model_exclude_none=True)
def staff_orders(db: Db) -> StaffOrders:
    orders = db.execute("SELECT * FROM orders ORDER BY pickup_at, created_at")
    return StaffOrders(orders=[order_summary(db, order) for order in orders])


@staff_api.patch("/menu/{product_id}")
def set_availability(product_id: str, payload: AvailabilityRequest, db: Db) -> MenuItem:
    with write(db):
        update = db.execute("UPDATE menu SET available = ? WHERE id = ?", (payload.available, product_id))
        if update.rowcount == 0:
            raise HTTPException(404, "product_not_found")
        row = db.execute("SELECT * FROM menu WHERE id = ?", (product_id,)).fetchone()
        return MenuItem(**dict(row))


@staff_api.post("/orders/{order_id}/transition", response_model_exclude_none=True)
def transition_order(order_id: str, payload: TransitionRequest, db: Db) -> OrderSummary:
    with write(db):
        order = order_row(db, order_id)
        if order["status"] == payload.status:
            return order_summary(db, order)
        if payload.status not in TRANSITIONS.get(order["status"], ()):
            raise HTTPException(409, "invalid_transition")
        if payload.status == "accepted" and order["payment"] == "freedompay_test":
            payment = db.execute("SELECT state FROM bloom_test_payments WHERE order_id = ?", (order_id,)).fetchone()
            if payment is None or payment["state"] != "paid":
                raise HTTPException(409, "test_payment_not_confirmed")

        if payload.status == "ready":
            code = secrets.token_hex(6).upper()
            expires_at = int((datetime.now(UTC) + PICKUP_CODE_LIFETIME).timestamp())
            db.execute(
                """UPDATE orders SET status = 'ready', pickup_code = ?, pickup_code_expires_at = ?
                   WHERE id = ?""",
                (code, expires_at, order_id),
            )
            enqueue_ready(db, order_id, order["owner_hash"])
        else:
            db.execute("UPDATE orders SET status = ? WHERE id = ?", (payload.status, order_id))
        return order_summary(db, order_row(db, order_id))


@staff_api.post("/redeem", response_model_exclude_none=True)
def redeem_order(payload: RedeemRequest, db: Db) -> OrderSummary:
    code = payload.code.strip().upper()
    with write(db):
        order = db.execute("SELECT * FROM orders WHERE pickup_code = ?", (code,)).fetchone()
        if order is None:
            raise HTTPException(404, "invalid_pickup_code")
        if order["status"] == "issued":
            raise HTTPException(409, "already_issued")
        if order["status"] != "ready" or order["pickup_code_expires_at"] <= datetime.now(UTC).timestamp():
            raise HTTPException(409, "pickup_code_inactive")
        db.execute("UPDATE orders SET status = 'issued' WHERE id = ?", (order["id"],))
        record_loyalty(db, order)
        return order_summary(db, order_row(db, order["id"]))


from integrations import PROVIDER_SCHEMA, drain_push, enqueue_ready, firebase_enabled, record_loyalty, router as integrations_router
from payments import PAYMENT_SCHEMA, router as payments_router
from social import SOCIAL_SCHEMA, router as social_router
from venues import VENUE_SCHEMA, router as venues_router

app.include_router(staff_api)
app.include_router(integrations_router)
app.include_router(payments_router)
app.include_router(social_router)
app.include_router(venues_router)
