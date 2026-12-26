import unittest
from datetime import datetime

from check import CITIES, check_imports


class ImportCheckTest(unittest.TestCase):
    def setUp(self):
        self.cities = [dict(id=city, extent={"west": 15}, lastSuccessfulImportAt="2026-12-04T09:10:00Z")
                       for city in sorted(CITIES)]

    def test_january_deadline(self):
        check_imports(self.cities, datetime.fromisoformat("2027-01-05T09:08:59+00:00"))
        with self.assertRaisesRegex(ValueError, "WIEN"):
            check_imports(self.cities, datetime.fromisoformat("2027-01-05T09:09:00+00:00"))

    def test_summer_time(self):
        for city in self.cities:
            city["lastSuccessfulImportAt"] = "2027-04-04T08:09:01Z"
        now = datetime.fromisoformat("2027-04-05T08:09:00+00:00")
        check_imports(self.cities, now)
        self.cities[0]["lastSuccessfulImportAt"] = "2027-04-04T08:08:59Z"
        with self.assertRaisesRegex(ValueError, "GRAZ"):
            check_imports(self.cities, now)

    def test_missing_city_or_import(self):
        now = datetime.fromisoformat("2026-12-15T12:00:00+00:00")
        with self.assertRaises(ValueError):
            check_imports(self.cities[1:], now)
        self.cities[1]["lastSuccessfulImportAt"] = None
        with self.assertRaisesRegex(ValueError, "INNSBRUCK"):
            check_imports(self.cities, now)
