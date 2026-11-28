#!/usr/bin/env bash
set -euo pipefail

pkg=app.dayline.calendar
apk=distribution/Dayline.apk
if adb shell pm list packages "$pkg" | grep -Fq "package:$pkg"; then
  echo "Expected a fresh emulator" >&2
  exit 1
fi

adb install --no-streaming "$apk"
adb shell am start -W -n "$pkg/.MainActivity"

wait_for_text() {
  for attempt in {1..15}; do
    adb shell uiautomator dump /sdcard/dayline-ui.xml >/dev/null 2>&1 || true
    xml=$(adb shell cat /sdcard/dayline-ui.xml 2>/dev/null || true)
    if grep -Fq "$1" <<< "$xml"; then return 0; fi
    sleep 1
  done
  echo "Expected screen missing: $1" >&2
  adb logcat -b crash -d
  exit 1
}

wait_for_text 'Connect call history'
adb shell pm grant "$pkg" android.permission.READ_CALL_LOG
adb shell pm grant "$pkg" android.permission.READ_CONTACTS
adb shell am force-stop "$pkg"
adb shell am start -W -n "$pkg/.MainActivity"
wait_for_text 'Call calendar'
python3 .github/scripts/check-realtime.py
