#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
GRADLE_VERSION="8.13"
GRADLE_SHA256="20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78"
OUTPUT_DIR="$PROJECT_DIR/app/build/outputs/apk/release"
FINAL_APK="$OUTPUT_DIR/PlainPlayer-v3.5.0-rc.1.apk"

if [[ -z "${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}" ]]; then
    echo "Set ANDROID_SDK_ROOT or ANDROID_HOME to an Android SDK containing API 36."
    exit 1
fi

if ! command -v javac >/dev/null 2>&1; then
    echo "Install JDK 17 or newer so javac is available."
    exit 1
fi

TEMP_DIR="$(mktemp -d)"
trap 'rm -rf -- "$TEMP_DIR"' EXIT

if command -v gradle >/dev/null 2>&1; then
    GRADLE_COMMAND="$(command -v gradle)"
else
    if ! command -v curl >/dev/null 2>&1 || ! command -v unzip >/dev/null 2>&1; then
        echo "Install Gradle 8.13, or install curl and unzip so this script can fetch it."
        exit 1
    fi
    curl -fsSL --retry 2 \
        -o "$TEMP_DIR/gradle.zip" \
        "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip"
    if command -v sha256sum >/dev/null 2>&1; then
        actual="$(sha256sum "$TEMP_DIR/gradle.zip")"
    elif command -v shasum >/dev/null 2>&1; then
        actual="$(shasum -a 256 "$TEMP_DIR/gradle.zip")"
    else
        echo "Install sha256sum or shasum to verify the Gradle download."
        exit 1
    fi
    [[ "${actual%% *}" == "$GRADLE_SHA256" ]] || { echo "Gradle checksum mismatch."; exit 1; }
    unzip -q "$TEMP_DIR/gradle.zip" -d "$TEMP_DIR"
    GRADLE_COMMAND="$TEMP_DIR/gradle-${GRADLE_VERSION}/bin/gradle"
fi

"$GRADLE_COMMAND" --no-daemon -p "$PROJECT_DIR" :app:assembleRelease
if [[ -n "${PLAINPLAYER_KEYSTORE_FILE:-}" ]]; then
    install -m 0644 "$OUTPUT_DIR/app-release.apk" "$FINAL_APK"
else
    FINAL_APK="$OUTPUT_DIR/PlainPlayer-v3.5.0-rc.1-unsigned.apk"
    install -m 0644 "$OUTPUT_DIR/app-release-unsigned.apk" "$FINAL_APK"
fi

echo "Built: $FINAL_APK"
