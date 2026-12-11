#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
KEYSTORE="$ROOT/.signing/cloudstream-gentv-release.jks"
PASSWORD_FILE="$ROOT/.signing/password"
UNSIGNED_APK="$ROOT/app/build/outputs/apk/stable/release/app-stable-release-unsigned.apk"
OUTPUT_DIR="$ROOT/release"
OUTPUT_APK="$OUTPUT_DIR/CloudStream-4.9.1-GenTV.2-universal.apk"

if [[ ! -f "$KEYSTORE" || ! -f "$PASSWORD_FILE" ]]; then
    printf 'Missing the fixed release key or password in %s/.signing\n' "$ROOT" >&2
    exit 1
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_ROOT" && -f "$ROOT/local.properties" ]]; then
    SDK_ROOT="$(sed -n 's/^sdk.dir=//p' "$ROOT/local.properties" | tail -n 1)"
fi
if [[ -z "$SDK_ROOT" || ! -d "$SDK_ROOT/build-tools" ]]; then
    printf 'Android SDK build-tools not found\n' >&2
    exit 1
fi

APKSIGNER="$(find "$SDK_ROOT/build-tools" -type f -name apksigner | sort -V | tail -n 1)"
if [[ -z "$APKSIGNER" ]]; then
    printf 'apksigner not found\n' >&2
    exit 1
fi

cd "$ROOT"
./gradlew :app:assembleStableRelease --no-daemon
mkdir -p "$OUTPUT_DIR"

CLOUDSTREAM_SIGNING_PASS="$(<"$PASSWORD_FILE")"
export CLOUDSTREAM_SIGNING_PASS
"$APKSIGNER" sign \
    --v4-signing-enabled false \
    --ks "$KEYSTORE" \
    --ks-key-alias cloudstream-gentv \
    --ks-pass env:CLOUDSTREAM_SIGNING_PASS \
    --key-pass env:CLOUDSTREAM_SIGNING_PASS \
    --out "$OUTPUT_APK" \
    "$UNSIGNED_APK"
unset CLOUDSTREAM_SIGNING_PASS

"$APKSIGNER" verify --verbose --print-certs "$OUTPUT_APK"
shasum -a 256 "$OUTPUT_APK"
