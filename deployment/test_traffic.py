import unittest

from traffic import summarize


class TrafficTest(unittest.TestCase):
    def test_window_and_units(self):
        code, report = summarize(["100 500 8000000", "101 200 12000", "1001 429 800"], 1000)
        self.assertEqual(code, 0)
        self.assertIn("p95 12.0 ms", report)
        self.assertEqual(summarize([], 1000)[0], 3)
        with self.assertRaises(ValueError):
            summarize(["not a timing log"], 1000)

    def test_low_volume_and_rate_limit_warn(self):
        for status in (429, 503):
            self.assertEqual(summarize([f"1000 {status} 1000"], 1000)[0], 1)

    def test_pause_thresholds(self):
        fast = ["1000 200 1000"]
        slow = ["1000 200 3000001"]
        self.assertEqual(summarize(fast * 99 + ["1000 500 1000"], 1000)[0], 2)
        self.assertEqual(summarize(fast * 95 + slow * 5, 1000)[0], 0)
        self.assertEqual(summarize(fast * 94 + slow * 6, 1000)[0], 2)
