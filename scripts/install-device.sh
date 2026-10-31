#!/usr/bin/env bash
# Build and install debug APK on a connected device (USB or wireless adb).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

pick_device() {
  if [[ -n "${ANDROID_SERIAL:-}" ]]; then
    echo "$ANDROID_SERIAL"
    return
  fi
  # Prefer phone/tablet over TV (Pishkener targets phones).
  adb devices | awk '
    /^[^ ]+[[:space:]]+device$/ {
      id = $1
      if (id !~ /^emulator-/) print id
    }
  ' | while read -r id; do
    model="$(adb -s "$id" shell getprop ro.product.model 2>/dev/null | tr -d '\r' || true)"
    if [[ "$model" != *MiTV* && "$model" != *TV* ]]; then
      echo "$id"
      exit 0
    fi
  done
  adb devices | awk '/^[^ ]+[[:space:]]+device$/{print $1; exit}'
}

DEVICE="$(pick_device || true)"
if [[ -z "$DEVICE" ]]; then
  echo "No adb device. On Samsung: Developer options → Wireless debugging → Pair device with pairing code, then:" >&2
  echo "  adb pair IP:PAIR_PORT" >&2
  echo "  adb connect IP:DEBUG_PORT" >&2
  echo "Or plug USB, enable USB debugging, then rerun this script." >&2
  exit 1
fi

MODEL="$(adb -s "$DEVICE" shell getprop ro.product.model 2>/dev/null | tr -d '\r' || true)"
if [[ "$MODEL" == *MiTV* || "$MODEL" == *TV* ]]; then
  echo "Only Android TV connected ($DEVICE / $MODEL). Connect Samsung phone (USB or wireless adb), not the TV." >&2
  exit 1
fi

echo "Target device: $DEVICE"
adb -s "$DEVICE" uninstall com.pishkener.app >/dev/null 2>&1 || true

./gradlew installRelease
adb -s "$DEVICE" shell am start -n com.pishkener.app/.MainActivity
echo "Installed and launched on $DEVICE"
