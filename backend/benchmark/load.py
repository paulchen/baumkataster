"""Exercise the local benchmark stack with independent persistent HTTP connections."""
import argparse
import gzip
import json
import math
import os
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from http.client import HTTPConnection
from pathlib import Path
from time import perf_counter

WORKERS = 4
SAMPLES = 25
WARMUP = 5


def validate_body(route, status, encoding, body):
    if status == 304:
        if body:
            raise ValueError("Revalidation returned a body")
        return
    data = json.loads(gzip.decompress(body) if encoding == "gzip" else body)
    if status == 422:
        valid = data.get("status") == 422 and data.get("detail")
    elif route == "trees":
        trees = data.get("trees")
        valid = isinstance(trees, list) and 0 < len(trees) <= 5000 and all(
            tree.get("id") and tree.get("municipalityId") == "WIEN"
            and "latitude" in tree and "longitude" in tree for tree in trees
        )
    elif route == "trees/1":
        valid = data.get("id") == 1 and data.get("scientificName") == "Acer"
    elif route == "municipalities":
        valid = [city["id"] for city in data["municipalities"]] == ["GRAZ", "INNSBRUCK", "LINZ", "WIEN"]
    else:
        valid = route == "municipalities/WIEN" and data.get("id") == "WIEN" and data.get("extent")
    if not valid:
        raise ValueError(f"Unexpected or missing data for {route} (HTTP {status})")


def run_case(port, label, path, status=200):
    def worker(worker_id):
        client = HTTPConnection("127.0.0.1", port, timeout=20)
        samples = []
        headers = {"Accept-Encoding": "gzip"}
        try:
            for i in range(-WARMUP, SAMPLES):
                url = path(i * WORKERS + worker_id) if callable(path) else path
                expected = 200 if status == 304 and i == -WARMUP else status
                start = perf_counter()
                client.request("GET", "/api/v1/" + url, headers=headers)
                response = client.getresponse()
                body = response.read()
                elapsed = (perf_counter() - start) * 1000
                if response.status != expected:
                    raise RuntimeError(f"{label} expected HTTP {expected}, received {response.status}")
                if status == 304:
                    tag = response.getheader("ETag")
                    if not tag or (expected == 304 and tag != headers["If-None-Match"]):
                        raise ValueError("Missing or changed ETag during revalidation")
                    headers["If-None-Match"] = tag
                samples.append((elapsed, url.partition("?")[0], expected, response.getheader("Content-Encoding"), body))
        finally:
            client.close()
        return samples

    with ThreadPoolExecutor(max_workers=WORKERS) as pool:
        batches = list(pool.map(worker, range(WORKERS)))

    # Validate each distinct payload after timing, including the warm-up responses.
    for payload in {sample[1:] for batch in batches for sample in batch}:
        validate_body(*payload)
    measured = [sample for batch in batches for sample in batch[WARMUP:]]
    times = sorted(sample[0] for sample in measured)
    p50, p95 = (times[math.ceil(len(times) * p) - 1] for p in (0.5, 0.95))
    size = sum(len(sample[-1]) for sample in measured) / len(measured)
    print(f"{label:16} {p50:8.2f} {p95:8.2f} {size:12.0f}", flush=True)
    return {
        "scenario": label, "status": status, "requests": len(measured),
        "p50_ms": round(p50, 2), "p95_ms": round(p95, 2), "mean_body_bytes": round(size, 2),
    }


def pan(i):
    west = 16.30 + i * 0.0005
    return f"trees?bbox={west:.4f},48.207,{west + 0.008:.4f},48.211"


def benchmark(port):
    print(f"{WORKERS} clients, {WORKERS * SAMPLES} measured requests per case")
    print("Case               p50 ms   p95 ms   body bytes")
    dense = "trees?bbox=16.350,48.180,16.380,48.210"
    results = [
        run_case(port, "Pan", pan),
        run_case(port, "Repeat", "trees?bbox=16.369,48.207,16.377,48.211"),
        run_case(port, "Dense", dense),
        run_case(port, "Over limit", "trees?bbox=16,48,17,49", 422),
        run_case(port, "Tree", "trees/1"),
        run_case(port, "Municipalities", "municipalities"),
        run_case(port, "Municipality", "municipalities/WIEN"),
        run_case(port, "Over limit pan", lambda i: f"trees?bbox={16 + i * 0.001:.3f},48,17,49", 422),
        run_case(port, "Revalidate", dense, 304),
    ]
    return {
        "schema_version": 1,
        "completed_at": datetime.now(timezone.utc).isoformat(),
        "commit_sha": os.getenv("GITHUB_SHA"),
        "ref": os.getenv("GITHUB_REF"),
        "run_id": os.getenv("GITHUB_RUN_ID"),
        "run_attempt": os.getenv("GITHUB_RUN_ATTEMPT"),
        "trees": 300000,
        "clients": WORKERS,
        "warmup_per_client": WARMUP,
        "samples_per_client": SAMPLES,
        "results": results,
    }


def write_reports(report, json_path, summary_path):
    if json_path:
        json_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    if summary_path:
        with summary_path.open("a", encoding="utf-8") as summary:
            print("## Backend benchmark\n", file=summary)
            requests = report["clients"] * report["samples_per_client"]
            print(f"{report['trees']:,} synthetic trees, {report['clients']} clients, "
                  f"{requests} measured requests per scenario.\n", file=summary)
            print("| Scenario | HTTP | Median (ms) | P95 (ms) | Mean body (bytes) |", file=summary)
            print("| --- | ---: | ---: | ---: | ---: |", file=summary)
            for row in report["results"]:
                print(f"| {row['scenario']} | {row['status']} | {row['p50_ms']:.2f} | "
                      f"{row['p95_ms']:.2f} | {row['mean_body_bytes']:,.0f} |", file=summary)
            print("\nAll functional checks passed. Timings are informational.", file=summary)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("port", type=int)
    parser.add_argument("--json", type=Path, help="write the machine-readable report")
    parser.add_argument("--summary", type=Path, help="append a Markdown summary")
    args = parser.parse_args()
    write_reports(benchmark(args.port), args.json, args.summary)


if __name__ == "__main__":
    main()
