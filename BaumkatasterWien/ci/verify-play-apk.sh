#!/usr/bin/env bash
# Verify Play's signed universal APK before attaching it to a public release.
set -euo pipefail
apk=${1:?Usage: verify-play-apk.sh universal.apk output-metadata.json}
metadata=${2:?Supply the APK metadata from the matching tag build}
tools="$ANDROID_HOME/build-tools/36.0.0"
expected=${PLAY_SIGNING_SHA256:?Set Play Console app signing SHA-256 fingerprint}
expected=${expected//:/}
[[ $expected =~ ^[0-9a-fA-F]{64}$ ]] || { echo "Invalid certificate fingerprint" >&2; exit 1; }
certs=$("$tools/apksigner" verify --print-certs "$apk")
actual=$(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' <<<"$certs")
[[ ${actual,,} == ${expected,,} ]] || { echo "Unexpected Play signing certificate" >&2; exit 1; }
"$tools/zipalign" -c -P 16 4 "$apk"
python3 - "$tools/aapt" "$apk" "$metadata" <<'PY'
import json
import subprocess
import sys

aapt, apk, metadata = sys.argv[1:]
with open(metadata) as file:
    build = json.load(file)
version, = build["elements"]
app = "at.rueckgr.android.baumkataster"
expected = f"package: name='{app}' versionCode='{version['versionCode']}' versionName='{version['versionName']}'"
badging = subprocess.check_output([aapt, "dump", "badging", apk], text=True)
if build["applicationId"] != app or not badging.startswith(expected) or "application-debuggable" in badging:
    sys.exit("APK identity or version differs from the release build")
print(expected)
PY
