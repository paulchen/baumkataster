#!/usr/bin/env python3
"""Exercise the actual optimized APK through Android accessibility on the API 36 tablet."""

import re
import subprocess
import sys
import time
from xml.etree import ElementTree


def shell(*args):
    return subprocess.check_output(["adb", "shell", *args], timeout=45, text=True)


def find(label, attribute="content-desc"):
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        dump = shell("uiautomator", "dump", "/sdcard/registry-ui.xml")
        if "dumped" in dump:
            root = ElementTree.fromstring(shell("cat", "/sdcard/registry-ui.xml"))
            for node in root.iter("node"):
                if label in node.get(attribute, ""):
                    return node
        time.sleep(1)
    sys.exit(f"Timed out waiting for {label}")


def tap(node):
    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))


# The CI emulator uses English. Select a non-default background before updating.
if sys.argv[1] == "1":
    tap(find("Map style and legend · OpenStreetMap"))
    tap(find("basemap.at · Streets", "text"))
find("Map style and legend · basemap.at · Streets")
tap(find("Choose a municipality"))
# Reaching this list exercises the R8-optimized Retrofit and serialization path.
for city in ("Graz", "Innsbruck", "Linz", "Wien"):
    find(city, "text")
print("Map preference and all four production municipalities verified")
