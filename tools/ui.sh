#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

DEVICE="${BL_DEVICE:-127.0.0.1:16384}"
SHOT="${1:-}"
PKG=com.bunnyloader

GRADLE="${BL_GRADLE:-./gradlew}"

APK=app/build/outputs/apk/debug/app-debug.apk
if [[ -f "$APK" ]] && [[ $(stat -c %s "$APK") -gt 41943040 ]]; then
    echo "==> APK inchado; refazendo o zip do zero"
    rm -rf app/build/intermediates/apk app/build/outputs/apk
fi

echo "==> build + install ($DEVICE)"
ANDROID_SERIAL="$DEVICE" "$GRADLE" :app:installDebug -Pbl.uiOnly=true --console=plain -q

echo "==> abrindo"
adb -s "$DEVICE" shell am force-stop "$PKG"
adb -s "$DEVICE" shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 5

if [[ -n "$SHOT" ]]; then
    adb -s "$DEVICE" exec-out screencap -p > "$SHOT"
    echo "==> print em $SHOT"
fi
