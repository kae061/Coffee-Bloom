from datetime import UTC, datetime, timedelta
from functools import cache
import json
import sqlite3
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, HTTPException, Path
from fastapi.responses import FileResponse
from pydantic import BaseModel, StrictBool

from app import ROOT, Db, Input, require_staff, utc_text, write


CATALOG_PATH = ROOT.parent / "app" / "src" / "main" / "assets" / "bishkek-cafes.geojson"
CONFIRMATION_LIFETIME = timedelta(days=30)

VENUE_SCHEMA = """
CREATE TABLE IF NOT EXISTS venue_attributes (
    id TEXT PRIMARY KEY,
    wifi INTEGER CHECK (wifi IN (0, 1)),
    outlets INTEGER CHECK (outlets IN (0, 1)),
    quiet INTEGER CHECK (quiet IN (0, 1)),
    verified_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS venue_attributes_by_verification ON venue_attributes (verified_at);
"""

router = APIRouter()
staff = APIRouter(prefix="/v1/staff/venue-attributes", dependencies=[Depends(require_staff)])
OsmType = Literal["node", "way", "relation"]
OsmId = Annotated[str, Path(pattern=r"^[1-9][0-9]{0,19}$")]


class VenueInput(Input):
    wifi: StrictBool | None
    outlets: StrictBool | None
    quiet: StrictBool | None


class VenueAttributes(VenueInput):
    id: str
    verified_at: str


class VenueData(BaseModel):
    items: list[VenueAttributes]


class VenueCatalogEntry(BaseModel):
    id: str
    name: str
    address: str | None = None


class StaffVenue(VenueCatalogEntry):
    attributes: VenueAttributes | None


class StaffVenueCatalog(BaseModel):
    items: list[StaffVenue]


@cache
def venue_catalog() -> dict[str, VenueCatalogEntry]:
    try:
        features = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))["features"]
        venues = [VenueCatalogEntry.model_validate(feature["properties"]) for feature in features]
    except (OSError, ValueError, TypeError, KeyError) as exc:
        raise HTTPException(503, "venue_catalog_unavailable") from exc
    return {venue.id: venue for venue in venues}


def attributes_from_row(row: sqlite3.Row) -> VenueAttributes:
    attributes = {key: None if row[key] is None else bool(row[key]) for key in ("wifi", "outlets", "quiet")}
    return VenueAttributes(
        id=row["id"],
        verified_at=utc_text(datetime.fromtimestamp(row["verified_at"], UTC)),
        **attributes,
    )


@router.get("/venue-data", include_in_schema=False)
def venue_data_page() -> FileResponse:
    return FileResponse(ROOT / "venue-data.html")


@router.get("/v1/venue-attributes")
def public_venue_attributes(db: Db) -> VenueData:
    cutoff = (datetime.now(UTC) - CONFIRMATION_LIFETIME).timestamp()
    rows = db.execute("SELECT * FROM venue_attributes WHERE verified_at >= ? ORDER BY id", (cutoff,))
    return VenueData(items=[attributes_from_row(row) for row in rows])


@staff.get("")
def staff_venue_catalog(db: Db) -> StaffVenueCatalog:
    confirmed = {row["id"]: attributes_from_row(row) for row in db.execute("SELECT * FROM venue_attributes")}
    return StaffVenueCatalog(items=[
        StaffVenue(**venue.model_dump(), attributes=confirmed.get(venue.id)) for venue in venue_catalog().values()
    ])


@staff.put("/{osm_type}/{osm_id}")
def confirm_venue(osm_type: OsmType, osm_id: OsmId, payload: VenueInput, db: Db) -> VenueAttributes:
    venue_id = f"{osm_type}/{osm_id}"
    if venue_id not in venue_catalog():
        raise HTTPException(404, "venue_not_found")
    with write(db):
        verified_at = int(datetime.now(UTC).timestamp())
        db.execute(
            """INSERT INTO venue_attributes (id, wifi, outlets, quiet, verified_at) VALUES (?, ?, ?, ?, ?)
               ON CONFLICT (id) DO UPDATE SET wifi = excluded.wifi, outlets = excluded.outlets,
                                             quiet = excluded.quiet, verified_at = excluded.verified_at""",
            (venue_id, payload.wifi, payload.outlets, payload.quiet, verified_at),
        )
    return VenueAttributes(id=venue_id, verified_at=utc_text(datetime.fromtimestamp(verified_at, UTC)), **payload.model_dump())


router.include_router(staff)
