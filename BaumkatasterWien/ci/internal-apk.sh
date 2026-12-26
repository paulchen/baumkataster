#!/usr/bin/env bash
# Sign a local release build for private testing only. Never use a release key here.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export ANDROID_KEYSTORE="$work/test.p12" ANDROID_KEY_ALIAS=test
ANDROID_STORE_PASSWORD=$(openssl rand -hex 24)
export ANDROID_STORE_PASSWORD ANDROID_KEY_PASSWORD="$ANDROID_STORE_PASSWORD"
keytool -genkeypair -keystore "$ANDROID_KEYSTORE" -storepass:env ANDROID_STORE_PASSWORD \
    -keyalg RSA -keysize 2048 -validity 30 -alias test -dname "CN=Baumkataster private test only"
ci/sign.sh "$work"
mkdir -p build/internal
apk=build/internal/baumkataster-test-only.apk
mv "$work/baumkataster.apk" "$apk"
sha256sum "$apk"
