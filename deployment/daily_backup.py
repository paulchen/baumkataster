#!/usr/bin/env python3
"""Run the Compose backup on a mounted volume and rotate completed dumps."""

import fcntl
import os
import re
import subprocess
from datetime import datetime, timedelta
from pathlib import Path

NAME = "baumkataster-%Y%m%dT%H%M%SZ.dump"


def expired(directory, newest):
    """Keep seven distinct UTC days and a snapshot from each prior calendar period."""
    today = datetime.strptime(newest.name, NAME).date()
    week = today - timedelta(days=today.weekday())
    month = today.replace(day=1)
    year = today.replace(month=1, day=1)
    periods = [
        (week - timedelta(days=7), week),
        ((month - timedelta(days=1)).replace(day=1), month),
        (year.replace(year=year.year - 1), year),
    ]
    completed = {}
    for path in sorted(directory.iterdir(), reverse=True):
        if path.is_symlink() or not path.is_file() or path.name > newest.name:
            continue
        if not re.fullmatch(r"baumkataster-[0-9]{8}T[0-9]{6}Z\.dump", path.name):
            continue
        try:
            completed[path] = datetime.strptime(path.name, NAME).date()
        except ValueError:
            continue

    daily = {}
    for path, day in completed.items():
        daily.setdefault(day, path)
    keep = set(list(daily.values())[:7])
    for start, end in periods:
        # Prefer an additional recovery point when the tiers overlap.
        for day, path in daily.items():
            if start <= day < end and path not in keep:
                keep.add(path)
                break
    return completed.keys() - keep


def run(directory):
    if not directory.is_absolute() or directory == Path("/"):
        raise ValueError("Expected a dedicated absolute backup mount")
    subprocess.run(["mountpoint", "-q", "--", directory], check=True)
    with (directory / ".baumkataster.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        script = Path(__file__).resolve().with_name("backup.sh")
        archive = Path(subprocess.check_output([script, directory], text=True).strip())
        if archive.parent != directory or not archive.stat().st_size:
            raise RuntimeError("Backup missing or empty")
        print(f"Created {archive}")
        for path in expired(directory, archive):
            path.unlink()
            print(f"Expired {path}")


if __name__ == "__main__":
    os.umask(0o077)
    run(Path(os.getenv("BACKUP_MOUNT", "/mnt/backup/baumkataster")))
