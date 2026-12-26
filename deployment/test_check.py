import unittest
from datetime import datetime
from unittest.mock import patch

from check import CITIES, check_api, check_imports, check_sample


class SampleCheckTest(unittest.TestCase):
    marker = dict(municipalityId="LINZ", id=51, longitude=14.29, latitude=48.303)

    def test_detail_by_marker_id(self):
        def get(route):
            self.assertEqual(route, "trees/51")
            return {}, self.marker
        check_sample("LINZ", [self.marker], get)

    def test_missing_city_or_mismatched_response(self):
        with self.assertRaisesRegex(ValueError, "GRAZ"):
            check_sample("GRAZ", [self.marker], None)
        for field in self.marker:
            with self.subTest(field=field), self.assertRaisesRegex(ValueError, field):
                check_sample("LINZ", [self.marker], lambda route: ({}, {**self.marker, field: None}))

    @patch("check.HTTPSConnection")
    def test_slow_or_failed_responses_raise_and_close(self, connection):
        response = connection.return_value.getresponse.return_value
        response.read.return_value = b"{}"
        for status, problem in [(200, "exceeded"), (503, "Expected HTTP 200")]:
            response.status = status
            with self.subTest(status=status), patch("check.time.monotonic", side_effect=[1, 5]):
                with self.assertRaisesRegex(ValueError, problem):
                    check_api("https://example.org/api/v1/", smoke=False, max_ms=3000)
                connection.return_value.close.assert_called_once()
                connection.reset_mock()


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
