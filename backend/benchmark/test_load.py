import gzip
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import load


def response(status, body, tag=None):
    reply = Mock(status=status)
    reply.read.return_value = body
    reply.getheader.side_effect = {"ETag": tag}.get
    return reply


class BenchmarkTest(unittest.TestCase):
    def revalidate(self, *replies):
        with patch.multiple(load, WORKERS=1, WARMUP=1, SAMPLES=len(replies) - 1), \
                patch.object(load, "HTTPConnection") as connection:
            connection.return_value.getresponse.side_effect = replies
            return load.run_case(8080, "Revalidate", "trees/1", 304)

    def test_bad_payloads_fail_even_when_status_is_correct(self):
        for body in (b"not JSON", b'{"trees":[]}', b'{"trees":[{"id":1}]}'):
            with self.subTest(body=body), self.assertRaises(ValueError):
                load.validate_body("trees", 200, "gzip", gzip.compress(body))
        with self.assertRaises(ValueError):
            load.validate_body("trees", 422, None, b'{"status":400,"detail":"Invalid bbox"}')

    def test_revalidation_requires_a_successful_warmup_and_matching_tag(self):
        body = b'{"id":1,"scientificName":"Acer"}'
        with self.assertRaises(RuntimeError):
            self.revalidate(response(500, b"error"), response(304, b"", "a"))
        with self.assertRaises(ValueError):
            self.revalidate(response(200, body), response(304, b"", "a"))
        with self.assertRaises(ValueError):
            self.revalidate(response(200, body, "a"), response(304, b"", "b"))
        with self.assertRaises(ValueError):
            self.revalidate(response(200, body, "a"), response(304, b"unexpected", "a"))

    def test_reports_use_measured_samples_only_and_do_not_gate_latency(self):
        with patch.object(load, "perf_counter", side_effect=[0, 100, 100, 101, 101, 104]):
            row = self.revalidate(
                response(200, b'{"id":1,"scientificName":"Acer"}', "a"),
                response(304, b"", "a"),
                response(304, b"", "a"),
            )
        self.assertEqual(row["requests"], 2)
        self.assertEqual(row["p50_ms"], 1000)
        self.assertEqual(row["p95_ms"], 3000)
        self.assertEqual(row["mean_body_bytes"], 0)

        report = {"trees": 300000, "clients": 1, "samples_per_client": 2, "results": [row]}
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "report.json"
            summary = Path(directory) / "summary.md"
            summary.write_text("Existing summary\n", encoding="utf-8")
            load.write_reports(report, output, summary)
            self.assertEqual(json.loads(output.read_text(encoding="utf-8")), report)
            markdown = summary.read_text(encoding="utf-8")
            self.assertTrue(markdown.startswith("Existing summary\n"))
            self.assertIn("| Revalidate | 304 | 1000.00 | 3000.00 | 0 |", markdown)
