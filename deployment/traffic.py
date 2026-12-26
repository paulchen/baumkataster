#!/usr/bin/env python3
"""Summarize the last 15 minutes of the optional Apache timing log on stdin."""

import math
import sys
import time


def summarize(lines, now):
    durations = []
    errors = limited = 0
    for line in lines:
        timestamp, status, micros = map(int, line.split())
        if not 100 <= status <= 599 or micros < 0:
            raise ValueError("Invalid status or duration")
        if now - 900 < timestamp <= now:
            durations.append(micros)
            errors += status >= 500
            limited += status == 429
    count = len(durations)
    if not count:
        return 3, "UNKNOWN - no API requests in the last 15 minutes"
    p95 = sorted(durations)[math.ceil(count * 0.95) - 1] / 1000
    if count >= 100 and (errors * 100 >= count or p95 > 3000):
        state = 2
    elif limited or errors or p95 > 3000:
        state = 1
    else:
        state = 0
    label = ("OK", "WARNING", "CRITICAL")[state]
    return state, f"{label} - 15 min, {count} requests, {errors} HTTP 5xx, {limited} HTTP 429, p95 {p95:.1f} ms"


if __name__ == "__main__":
    try:
        code, message = summarize(sys.stdin, int(time.time()))
    except (ValueError, OSError, OverflowError):
        code, message = 3, "UNKNOWN - expected Apache API timing log on stdin"
    print(message)
    sys.exit(code)
