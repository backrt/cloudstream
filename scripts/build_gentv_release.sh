#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SIGNED_APK="$ROOT/app/build/outputs/apk/stable/release/app-stable-release.apk"
OUTPUT_DIR="$ROOT/release"
OUTPUT_APK="$OUTPUT_DIR/CloudStream-4.9.1-GenTV.3-universal.apk"

: "${BACKRT_STORE_PASSWORD:?Set BACKRT_STORE_PASSWORD to the Backrt keystore password}"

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
./gradlew :app:assembleStableRelease --no-daemon --no-configuration-cache
"$APKSIGNER" verify --verbose --print-certs "$SIGNED_APK"
mkdir -p "$OUTPUT_DIR"
cp "$SIGNED_APK" "$OUTPUT_APK"
shasum -a 256 "$OUTPUT_APK"
