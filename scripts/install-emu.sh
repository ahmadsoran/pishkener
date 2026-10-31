#!/usr/bin/env bash
# Build, install debug APK on running emulator, and launch Pishkener.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

DEVICE="${ANDROID_SERIAL:-}"
if [[ -z "$DEVICE" ]]; then
  DEVICE="$(adb devices | awk '/^emulator-[0-9]+[[:space:]]+device/{print $1; exit}')"
fi
if [[ -z "$DEVICE" ]]; then
  echo "No emulator device found. Start an AVD first." >&2
  exit 1
fi

adb -s "$DEVICE" uninstall com.pishkener.app >/dev/null 2>&1 || true
adb -s "$DEVICE" shell pm trim-caches 500M >/dev/null 2>&1 || true

./gradlew installDebug
adb -s "$DEVICE" shell am start -n com.pishkener.app/.MainActivity
echo "Installed and launched on $DEVICE"
