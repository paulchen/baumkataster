#!/usr/bin/env python3
"""Exercise the actual optimized APK through Android accessibility on the API 36 tablet."""

import re
import subprocess
import sys
import time
from pathlib import Path
from xml.etree import ElementTree


def shell(*args):
    return subprocess.check_output(["adb", "shell", *args], timeout=45, text=True)


def find_any(*selectors):
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        dump = shell("uiautomator", "dump", "/sdcard/registry-ui.xml")
        if "dumped" in dump:
            root = ElementTree.fromstring(shell("cat", "/sdcard/registry-ui.xml"))
            for label, attribute in selectors:
                for node in root.iter("node"):
                    if label in node.get(attribute, ""):
                        return label, node
        time.sleep(1)
    sys.exit("Timed out waiting for " + " or ".join(label for label, _ in selectors))


def find(label, attribute="content-desc"):
    return find_any((label, attribute))[1]


def tap(node):
    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))


def zoom_to_tree_list():
    # The tablet's first tree-level viewport can exceed the server's marker limit.
    # The footer offers the same zoom action again on HTTP 422.
    max_zooms = 3
    for attempt in range(max_zooms + 1):
        label, node = find_any(("Show list", "text"), ("Zoom in to see trees", "content-desc"))
        if label == "Show list":
            return
        if attempt == max_zooms:
            sys.exit(f"Map still requests a closer view after {max_zooms} zooms")
        print(f"Zooming in to load trees (attempt {attempt + 1})")
        tap(node)
        time.sleep(2)  # Let the camera settle before checking the footer again.


def verify(code):
    # The CI emulator uses English. Select a non-default background before updating.
    if code == "1":
        tap(find("Map style and legend · OpenStreetMap"))
        tap(find("basemap.at · Streets", "text"))
    find("Map style and legend · basemap.at · Streets")
    tap(find("Choose a municipality"))
    for city in ("Graz", "Innsbruck", "Linz", "Wien"):
        find(city, "text")
    print("Map preference and all four production municipalities verified")


def screenshots(directory):
    # upgrade.sh leaves the disposable emulator in the municipality picker.
    directory.mkdir(parents=True, exist_ok=True)

    def capture(name):
        time.sleep(2)  # Allow the map tiles and sheet animation to settle.
        foreground = shell("dumpsys", "activity", "activities")
        if not any("ResumedActivity" in line and "at.rueckgr.android.baumkataster/" in line
                   for line in foreground.splitlines()):
            sys.exit("Refusing to capture another app")
        png = subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=30)
        if not png.startswith(b"\x89PNG\r\n\x1a\n") or not png.endswith(b"IEND\xaeB`\x82"):
            sys.exit("Invalid screenshot")
        (directory / f"{name}.png").write_bytes(png)

    find("Graz", "text")
    capture("01-municipalities")
    tap(find("Graz", "text"))
    zoom_to_tree_list()
    find("Grundkarte: basemap.at", "text")
    capture("02-map")
    tap(find("Show list", "text"))
    find(" · Height ", "text")
    capture("03-list")
    tap(find(" · Height ", "text"))
    find("Tree ID ", "text")
    capture("04-tree")


if __name__ == "__main__":
    if sys.argv[1] == "screenshots":
        screenshots(Path(sys.argv[2]))
    else:
        verify(sys.argv[1])
