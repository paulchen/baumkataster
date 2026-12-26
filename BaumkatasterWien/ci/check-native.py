#!/usr/bin/env python3
"""Check APK packaging and the native payload shared with the Play bundle."""

import os
import subprocess
import sys
import tempfile
from pathlib import Path
from zipfile import ZipFile

apk_path, bundle_path = sys.argv[1:]
zipalign = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0/zipalign"
subprocess.run([zipalign, "-c", "-P", "16", "4", apk_path], check=True)

with ZipFile(apk_path) as apk, ZipFile(bundle_path) as bundle:
    libs = {name for name in apk.namelist() if name.endswith(".so")}
    if libs != {name.removeprefix("base/") for name in bundle.namelist() if name.endswith(".so")}:
        sys.exit("APK and AAB have different native libraries")
    for abi in ("arm64-v8a", "armeabi-v7a", "x86", "x86_64"):
        if f"lib/{abi}/libmaplibre.so" not in libs:
            sys.exit(f"Missing MapLibre for {abi}")
    for name in sorted(libs):
        data = apk.read(name)
        if data != bundle.read("base/" + name):
            sys.exit(f"APK and AAB differ for {name}")
        # Android's 16 KiB page-size check applies to 64-bit ABIs.
        if name.split("/")[1] in ("arm64-v8a", "x86_64"):
            with tempfile.NamedTemporaryFile() as library:
                library.write(data)
                library.flush()
                headers = subprocess.check_output(["readelf", "-lW", library.name], text=True)
            sizes = [int(line.split()[-1], 16) for line in headers.splitlines() if line.strip().startswith("LOAD")]
            if not sizes or min(sizes) < 16384:
                sys.exit(f"Invalid LOAD alignment for {name}: {sizes}")
        print(f"Verified {name}")
