import sqlite3
import unittest
from contextlib import closing

from app import SCHEMA, get_menu


class MenuContractTests(unittest.TestCase):
    def test_search_matches_cyrillic_without_case_and_keeps_image_urls(self):
        with closing(sqlite3.connect(":memory:")) as db:
            db.row_factory = sqlite3.Row
            db.executescript(SCHEMA)
            db.executemany(
                """INSERT INTO menu
                   (id, name, price, volume, large_volume, has_milk, allows_beans, image_url)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                [
                    ("latte", "Латте", 25500, 300, 400, 1, 1, "https://example.com/latte.jpg"),
                    ("espresso", "Эспрессо", 11500, 30, 60, 0, 1, None),
                ],
            )
            result = get_menu(db, q="  ЛАТ  ")
            self.assertEqual(result.currency, "KGS")
            self.assertEqual([item.id for item in result.items], ["latte"])
            self.assertEqual(result.items[0].price, 25500)
            self.assertEqual(result.items[0].image_url, "https://example.com/latte.jpg")
            self.assertEqual(get_menu(db, q="чай").items, [])
            self.assertIsNone(get_menu(db, q=None).items[1].image_url)


if __name__ == "__main__":
    unittest.main()
