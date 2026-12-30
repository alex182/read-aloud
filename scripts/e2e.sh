#!/usr/bin/env bash
# End-to-end check on the EMULATOR (T12):
#   1. starts the Pixel 8a emulator if needed
#   2. unit tests, ktlint, instrumented tests (UI with accessibility checks, OCR, TTS, documents)
#   3. installs the app and reads each OCR test image through the real app (debug image
#      override instead of the camera); checks the log for the expected words
#   4. live reading: walks the emulator's virtual camera up to a picture on the wall, then swaps it
#   5. a barcode on the same wall, looked up in the real product list (needs internet)
#   6. screenshots of every screen at font scale 1.0 and 2.0 into docs/screenshots/e2e/
# Usage: scripts/e2e.sh [--skip-tests]
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
cd /workspace
export ANDROID_SERIAL=emulator-5554
A=(adb -s "$ANDROID_SERIAL")
OUT=docs/screenshots/e2e
mkdir -p "$OUT"
fail=0

scripts/emu-start.sh
# A release build (other signing key) left by release-smoke.sh would block installing.
"${A[@]}" uninstall dev.readaloud >/dev/null 2>&1 || true
if [ "${1:-}" != "--skip-tests" ]; then
  log "unit tests + ktlint"
  ./gradlew -q --console=plain ktlintCheck testDebugUnitTest
  log "instrumented tests"
  ./gradlew -q --console=plain :app:connectedDebugAndroidTest
fi
NO_LAUNCH=1 scripts/app-install.sh
"${A[@]}" shell pm clear dev.readaloud >/dev/null   # default settings
"${A[@]}" shell pm grant dev.readaloud android.permission.CAMERA

shot() { "${A[@]}" exec-out screencap -p > "$OUT/$1.png"; }

expect_read() {  # image  word...
  local img=$1; shift
  "${A[@]}" logcat -c
  scripts/emu-read-image.sh "app/src/androidTest/assets/ocr/$img.png" >/dev/null 2>&1
  local line=""
  for _ in $(seq 1 30); do
    line=$("${A[@]}" logcat -d -s ReadAloud.Reader:I | grep "reading:" | tail -1 || true)
    [ -n "$line" ] && break
    sleep 0.5
  done
  for w in "$@"; do
    if ! grep -qF -- "$w" <<<"$line"; then
      log "FAIL $img: expected '$w' in: ${line:-<nothing read>}"; fail=1
    fi
  done
  [ $fail -eq 0 ] && log "ok   $img"
}

for scale in 1.0 2.0; do
  "${A[@]}" shell settings put system font_scale "$scale"
  tag=${scale/./}
  "${A[@]}" shell am force-stop dev.readaloud
  "${A[@]}" shell am start -W -n dev.readaloud/.MainActivity >/dev/null; sleep 3
  shot "home-$tag"
  scripts/emu-tap.sh "Read a photo" >/dev/null; sleep 2; shot "photo-$tag"
  scripts/emu-tap.sh "Other apps" >/dev/null; sleep 2; shot "other-apps-$tag"
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  scripts/emu-tap.sh "Settings" >/dev/null; sleep 2; shot "settings-$tag"
  scripts/emu-tap.sh "Voice and text" >/dev/null; sleep 2; shot "settings-voice-$tag"
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  scripts/emu-tap.sh "Camera" >/dev/null; sleep 2; shot "settings-camera-$tag"
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  scripts/emu-tap.sh "Magnifier" >/dev/null; sleep 3; shot "magnifier-$tag"
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  scripts/emu-tap.sh "Read text" >/dev/null; sleep 3; shot "reader-$tag"
  expect_read medicine "AMOXICILLIN 500 MG" "Do not take with alcohol."; sleep 3; shot "reading-$tag"
done
"${A[@]}" shell settings put system font_scale 1.0

expect_read letter "Dear Ms. Taylor" "Riverside Clinic team"
expect_read menu "Pancakes 8.50" "Coffee 2.50"
expect_read columns "City Garden Opens" "plant the first trees. Volunteers will water"
expect_read prescription "Prescription label. METFORMIN HCL 500 MG TABLETS TAKE 1 TABLET BY MOUTH TWICE DAILY WITH MEALS"
expect_read sign "PLATFORM 2" "Trains to Downtown"

# Copying: the screens (the clipboard itself is checked by ReaderContentTest).
expect_read letter "Dear Ms. Taylor"; sleep 2
scripts/emu-tap.sh "More" >/dev/null; sleep 1; shot "more"
scripts/emu-tap.sh "Copy" >/dev/null; sleep 1
scripts/emu-tap.sh "Dear Ms. Taylor," >/dev/null; sleep 1; shot "copy"

# Live reading. The virtual camera shows a room with a picture on one wall.
PICTURES=/workspace/app/src/androidTest/assets/ocr
wall() { "${A[@]}" emu virtualscene-image wall "$PICTURES/$1.png" >/dev/null; }
expect_live() {  # picture  text (the whole of what is said, on one line)
  "${A[@]}" logcat -c; wall "$1"
  local said=""
  for _ in $(seq 1 60); do
    said=$("${A[@]}" logcat -d -v raw -s ReadAloud.Live:I | sed -n 's/^live: //p' | tr -d '\r' || true)
    [ -n "$said" ] && break
    sleep 0.5
  done
  sleep 6   # it must not be read twice
  said=$("${A[@]}" logcat -d -v raw -s ReadAloud.Live:I | sed -n 's/^live: //p' | tr -d '\r' || true)
  if [ "$said" = "$2" ]; then log "ok   live $1"; else log "FAIL live $1: said '${said:-<nothing>}'"; fail=1; fi
}
"${A[@]}" shell am force-stop dev.readaloud
"${A[@]}" shell am start -W -n dev.readaloud/.MainActivity >/dev/null; sleep 3
scripts/emu-tap.sh "Settings" >/dev/null; sleep 1
scripts/emu-tap.sh "Camera" >/dev/null; sleep 1
scripts/emu-tap.sh "Camera reads: When I tap" >/dev/null; sleep 1
scripts/emu-tap.sh "Camera reads: By itself" >/dev/null; sleep 1
"${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
"${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
wall menu
scripts/emu-tap.sh "Read text" >/dev/null; sleep 2
"${A[@]}" emu automation play "$ANDROID_HOME/emulator/resources/macros/Walk_to_image_room" >/dev/null; sleep 20
expect_live medicine "AMOXICILLIN 500 MG Take one capsule by mouth three times a day until finished. Do not take with alcohol. Qty: 30 Refills: 0"
expect_live sign "PLATFORM 2 Trains to Downtown"; shot "live"
expect_live nutrition "Nutrition label. Tap to read it."

"${A[@]}" logcat -c
"${A[@]}" emu virtualscene-image wall /workspace/app/src/androidTest/assets/barcode/upc_a.png >/dev/null
said=""
for _ in $(seq 1 60); do
  said=$("${A[@]}" logcat -d -v raw -s ReadAloud.Barcode:I | sed -n 's/^product: //p' | tr -d '\r' || true)
  [ -n "$said" ] && break
  sleep 0.5
done
shot "barcode"
# The list is edited by the public: only check for the brand.
if grep -qi "coca" <<<"$said"; then log "ok   barcode"; else log "FAIL barcode: said '${said:-<nothing>}'"; fail=1; fi

# An expiry date and Find, on the same wall. The date in the picture is far in the past or future.
said_in() {  # tag prefix pattern
  local said=""
  for _ in $(seq 1 60); do
    said=$("${A[@]}" logcat -d -v raw -s "$1:I" | sed -n "s/^$2: //p" | tr -d '\r' || true)
    grep -qE "$3" <<<"$said" && { log "ok   $2: $(grep -E "$3" <<<"$said" | head -1)"; return; }
    sleep 0.5
  done
  log "FAIL $2: said '${said:-<nothing>}'"; fail=1
}
"${A[@]}" logcat -c; wall best_by
said_in ReadAloud.Barcode date "^Best by March 3, 2030\\."; shot "date"
wall sign
"${A[@]}" shell am force-stop dev.readaloud
"${A[@]}" shell am start -W -n dev.readaloud/.MainActivity >/dev/null; sleep 3
scripts/emu-tap.sh "Read text" >/dev/null; sleep 2
scripts/emu-tap.sh "Find" >/dev/null; sleep 2
"${A[@]}" shell input text "platform%s2"; sleep 1; shot "find-entry"
"${A[@]}" logcat -c
"${A[@]}" shell input keyevent KEYCODE_ENTER
said_in ReadAloud.Find find "^Found\\. PLATFORM 2"; sleep 1; shot "find"

# Read my screen: another app (Android's settings), with the accessibility button.
SERVICE=dev.readaloud/dev.readaloud.ReadScreenService
"${A[@]}" shell settings put secure enabled_accessibility_services "$SERVICE"
"${A[@]}" shell settings put secure accessibility_button_targets "$SERVICE"
"${A[@]}" shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 4
"${A[@]}" logcat -c
shot "other-app-button"
"${A[@]}" shell input tap 1017 1675   # Android's floating accessibility button
said_in ReadAloud.Screen pressed "^nothing$"; sleep 2
"${A[@]}" shell input tap 1017 1675   # again: the whole screen
said_in ReadAloud.Reader reading "Battery|Network|Connected"; sleep 1; shot "other-app"
"${A[@]}" shell input keyevent KEYCODE_BACK; sleep 2
if "${A[@]}" shell dumpsys activity activities | grep -m1 "ResumedActivity" | grep -q "com.android.settings"; then
  log "ok   back to the other app"; else log "FAIL other app: Back did not return to it"; fail=1; fi
"${A[@]}" shell settings delete secure enabled_accessibility_services >/dev/null
"${A[@]}" shell settings delete secure accessibility_button_targets >/dev/null
"${A[@]}" shell am force-stop com.android.settings

# Text selected in another app, as Android's selection menu sends it. That app stays in front.
"${A[@]}" shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 3
"${A[@]}" logcat -c
"${A[@]}" shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain \
  --es android.intent.extra.PROCESS_TEXT 'The library opens at nine.' -n dev.readaloud/.ReadSelectionActivity" >/dev/null
said_in ReadAloud.Reader reading "^The library opens at nine\\.$"
if "${A[@]}" shell dumpsys activity activities | grep -m1 "ResumedActivity" | grep -q "com.android.settings"; then
  log "ok   the other app stays in front"; else log "FAIL selected text: the other app is not in front"; fail=1; fi

# The accessibility button, with text selected: read while the other app stays in front.
"${A[@]}" shell settings put secure enabled_accessibility_services "$SERVICE"
"${A[@]}" shell settings put secure accessibility_button_targets "$SERVICE"
"${A[@]}" shell settings put secure accessibility_shortcut_target_service "$SERVICE"
"${A[@]}" shell settings put secure accessibility_shortcut_dialog_shown 1
"${A[@]}" shell am start -W -a android.settings.APP_SEARCH_SETTINGS >/dev/null; sleep 4
"${A[@]}" shell input text "library"; sleep 3
"${A[@]}" shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_A; sleep 1   # select all of it
"${A[@]}" logcat -c
"${A[@]}" shell input keycombination -t 3500 KEYCODE_VOLUME_UP KEYCODE_VOLUME_DOWN   # the button's shortcut
said_in ReadAloud.Reader reading "^library$"
said_in ReadAloud.Screen pressed "^selection$"
"${A[@]}" shell settings delete secure enabled_accessibility_services >/dev/null
"${A[@]}" shell settings delete secure accessibility_button_targets >/dev/null
"${A[@]}" shell settings delete secure accessibility_shortcut_target_service >/dev/null
"${A[@]}" shell am force-stop com.android.settings

# The magnifier: real preview, colors and a held picture.
showing() {  # name: a screenshot without the camera picture is under 100 kB
  if [ "$(stat -c %s "$OUT/$1.png")" -gt 150000 ]; then log "ok   $1"; else log "FAIL $1: the picture is black"; fail=1; fi
}
"${A[@]}" shell am force-stop dev.readaloud
wall medicine
"${A[@]}" shell am start -W -n dev.readaloud/.MainActivity >/dev/null; sleep 3
scripts/emu-tap.sh "Magnifier" >/dev/null; sleep 12   # the emulator's camera is slow to start
shot "magnifier-live"; showing "magnifier-live"
for c in "Natural colors" "Black on white" "White on black"; do scripts/emu-tap.sh "$c" >/dev/null; sleep 1; done
shot "magnifier-yellow"; showing "magnifier-yellow"
scripts/emu-tap.sh "Hold still" >/dev/null; sleep 4
scripts/emu-tap.sh "Zoom 2" >/dev/null; sleep 1; shot "magnifier-held"; showing "magnifier-held"
if "${A[@]}" shell "uiautomator dump /sdcard/ui.xml >/dev/null; cat /sdcard/ui.xml" | grep -q "Move again"; then
  log "ok   magnifier"; else log "FAIL magnifier: the picture was not held"; fail=1; fi

# Find in the magnifier: in the held picture, then in the moving one.
find_in_magnifier() {  # word
  scripts/emu-tap.sh "Find" >/dev/null; sleep 2
  "${A[@]}" shell input text "$1"; sleep 1
  "${A[@]}" logcat -c
  "${A[@]}" shell input keyevent KEYCODE_ENTER
}
find_in_magnifier "alcohol"
said_in ReadAloud.Find find "^Found\\. .*alcohol.*box around it"; sleep 1; shot "magnifier-find-held"
"${A[@]}" logcat -c
scripts/emu-tap.sh "Move again" >/dev/null
said_in ReadAloud.Find find "^Found\\. .*alcohol"; shot "magnifier-find-live"

[ $fail -eq 0 ] && log "PASSED; screenshots in $OUT" || die "FAILED"
