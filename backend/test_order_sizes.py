import sqlite3
import unittest
import json
from datetime import UTC, datetime

from fastapi import HTTPException
from app import CATALOG, SCHEMA, DrinkOptions, LineRequest, OrderRequest, price_line, persist_order, candidate_slots, utc_text, token_hash


class OrderSizeTests(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.db.row_factory = sqlite3.Row
        self.db.executescript(SCHEMA)
        self.db.executemany(
            "INSERT INTO menu(id, name, price, volume, large_volume, has_milk, allows_beans) VALUES (?, ?, ?, ?, ?, ?, ?)",
            CATALOG,
        )

    def tearDown(self):
        self.db.close()

    def test_sizes_match_android_prices_and_volumes(self):
        for options, price, volume in (
            (DrinkOptions(), 22000, "250 мл"),
            (DrinkOptions(medium=True), 24000, "300 мл"),
            (DrinkOptions(large=True), 26000, "350 мл"),
        ):
            with self.subTest(volume=volume):
                line = price_line(self.db, LineRequest(product_id="cappuccino", quantity=2, options=options))
                self.assertEqual(price, line.unit_price)
                self.assertIn(volume, line.modifiers)

    def test_conflicting_size_flags_are_rejected(self):
        with self.assertRaises(HTTPException) as error:
            price_line(self.db, LineRequest(product_id="latte", quantity=1, options=DrinkOptions(large=True, medium=True)))
        self.assertEqual(422, error.exception.status_code)

    def test_dessert_cannot_be_given_drink_size(self):
        with self.assertRaises(HTTPException):
            price_line(self.db, LineRequest(product_id="croissant", quantity=1, options=DrinkOptions(medium=True)))

    def test_medium_price_includes_addons_once(self):
        line = price_line(self.db, LineRequest(product_id="cappuccino", quantity=3,
            options=DrinkOptions(medium=True, milk="Oat", syrup="Caramel")))
        self.assertEqual(31500, line.unit_price)

    def test_legacy_idempotency_hash_is_preserved(self):
        slot = next(candidate_slots(datetime.now(UTC)))
        payload = OrderRequest(pickup_at=slot, lines=[LineRequest(product_id="cappuccino", quantity=1)])
        contents = payload.model_dump(mode="json")
        contents["pickup_at"] = utc_text(slot)
        contents["lines"][0]["options"].pop("medium")
        legacy_hash = token_hash(json.dumps(contents, sort_keys=True, separators=(",", ":")))
        self.db.execute("INSERT INTO guest_sessions(token_hash, expires_at) VALUES ('owner', 9999999999)")
        first, created = persist_order(self.db, payload, "owner", "same-key")
        stored_hash = self.db.execute("SELECT request_hash FROM orders").fetchone()[0]
        self.assertEqual(legacy_hash, stored_hash)
        again, created_again = persist_order(self.db, payload, "owner", "same-key")
        self.assertTrue(created)
        self.assertFalse(created_again)
        self.assertEqual(first.id, again.id)


if __name__ == "__main__":
    unittest.main()
