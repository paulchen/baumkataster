#!/usr/bin/env python3
"""Check API availability and scheduled imports independently of Actuator."""

import argparse
import gzip
import json
import sys
import time
from datetime import datetime, timedelta, timezone
from http.client import HTTPConnection, HTTPSConnection, HTTPException
from urllib.parse import urlsplit
from zoneinfo import ZoneInfo

CITIES = {"GRAZ", "INNSBRUCK", "LINZ", "WIEN"}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def check_imports(cities, now):
    # Allow one day for the job scheduled on the fourth at 10:09 local time.
    vienna = now.astimezone(ZoneInfo("Europe/Vienna"))
    due = vienna.replace(day=4, hour=10, minute=9, second=0, microsecond=0)
    if vienna < due + timedelta(days=1):
        due = (due - timedelta(days=5)).replace(day=4)
    require({c["id"] for c in cities} == CITIES, "Unexpected municipality coverage")
    stale = []
    for city in cities:
        stamp = city["lastSuccessfulImportAt"]
        imported = datetime.fromisoformat(stamp.replace("Z", "+00:00")) if stamp else None
        if not imported or not city["extent"] or not due <= imported <= now:
            stale.append(city["id"])
    require(not stale, f"Missing coverage or no valid import since {due.isoformat()} for {stale}")


def check_api(base, smoke):
    url = urlsplit(base)
    require(url.path.endswith("/api/v1/") and not url.query and not url.fragment, "Expected base ending /api/v1/")
    require(url.scheme == "https" or (url.scheme == "http" and url.hostname == "127.0.0.1"),
            "HTTPS required outside loopback")
    connection = HTTPSConnection if url.scheme == "https" else HTTPConnection

    def get(route, expected=200, **headers):
        client = connection(url.hostname, url.port, timeout=10)
        try:
            start = time.monotonic()
            client.request("GET", url.path + route, headers=headers)
            response = client.getresponse()
            data = response.read()
            print(f"{route} HTTP {response.status} {(time.monotonic() - start) * 1000:.0f} ms")
            require(response.status == expected, f"Expected HTTP {expected} for {route}")
            if response.getheader("Content-Encoding") == "gzip":
                data = gzip.decompress(data)
            return response.headers, json.loads(data) if data else None
        finally:
            client.close()

    _, body = get("municipalities")
    check_imports(body["municipalities"], datetime.now(timezone.utc))
    if smoke:
        route = "trees?bbox=16.369,48.207,16.377,48.211"
        headers = {"Accept-Encoding": "gzip"}
        result, markers = get(route, **headers)
        require(markers["trees"], "Empty Vienna viewport")
        require(result.get("Content-Encoding") == "gzip", "Expected gzip")
        require(result.get("ETag") and "no-cache" in result.get("Cache-Control", ""), "Missing cache headers")
        get(route, 304, **headers, **{"If-None-Match": result["ETag"]})
        get("trees?bbox=16,48,17,49", 422)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base")
    parser.add_argument("--smoke", action="store_true", help="also test gzip, cache revalidation and marker limit")
    args = parser.parse_args()
    try:
        check_api(args.base, args.smoke)
    except (OSError, HTTPException, ValueError, TypeError, KeyError) as error:
        sys.exit(f"Registry check failed: {error}")
