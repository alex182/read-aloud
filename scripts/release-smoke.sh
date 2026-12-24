#!/usr/bin/env bash
# Smoke test of the RELEASE build (R8-shrunk, release key) on the EMULATOR: R8 can break
# things the debug tests never see (reflection, JNI). Walks every screen, opens an image
# through a VIEW intent, uses the keys and headset, and fails on any crash.
#   scripts/release-smoke.sh
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
cd /workspace
export ANDROID_SERIAL=emulator-5554
A=(adb -s "$ANDROID_SERIAL")
fail=0
check() { if eval "$2"; then log "ok   $1"; else log "FAIL $1"; fail=1; fi; }
state() { "${A[@]}" shell dumpsys media_session | grep -A12 "ReadAloud/" | grep -oE "\{state=[A-Z]+" | tr -d "{" | head -1; }
alive() { "${A[@]}" shell pidof dev.readaloud >/dev/null; }

scripts/emu-start.sh
VARIANT=release NO_LAUNCH=1 scripts/app-install.sh
"${A[@]}" shell pm clear dev.readaloud >/dev/null
"${A[@]}" shell pm grant dev.readaloud android.permission.CAMERA
"${A[@]}" logcat -c

"${A[@]}" shell am start -W -n dev.readaloud/.MainActivity >/dev/null; sleep 3
check "voice loads" '"${A[@]}" logcat -d -s ReadAloud.TTS:I | grep -q "loaded in"'
scripts/emu-tap.sh "Read text" >/dev/null; sleep 4
check "camera screen" 'alive'
"${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
scripts/emu-tap.sh "Magnifier" >/dev/null; sleep 4
check "magnifier" 'alive'
"${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
scripts/emu-tap.sh "Read a photo" >/dev/null; sleep 2
"${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
scripts/emu-tap.sh "Settings" >/dev/null; sleep 2
for section in "Voice and text" "Buttons and keys" "Camera"; do
  scripts/emu-tap.sh "$section" >/dev/null; sleep 2
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
done
scripts/emu-tap.sh "Voice and text" >/dev/null; sleep 2
scripts/emu-tap.sh "Text size: Large" >/dev/null; sleep 2   # a setting change is saved
"${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
"${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
check "screens and settings" 'alive'

"${A[@]}" shell am start -W -a dev.readaloud.READ_TEXT -n dev.readaloud/.MainActivity >/dev/null; sleep 3
check "shortcut opens the camera" '"${A[@]}" shell "uiautomator dump /sdcard/ui.xml >/dev/null; cat /sdcard/ui.xml" | grep -q "Light off"'

# A picture opened with the app (the camera can't see text on the emulator).
"${A[@]}" push app/src/androidTest/assets/ocr/medicine.png /sdcard/Download/smoke-medicine.png >/dev/null
"${A[@]}" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE \
  -d file:///sdcard/Download/smoke-medicine.png >/dev/null; sleep 2
id=$("${A[@]}" shell content query --uri content://media/external/images/media --projection _id \
  --where "_display_name=\'smoke-medicine.png\'" | grep -oE "_id=[0-9]+" | tail -1 | cut -d= -f2)
"${A[@]}" logcat -c
"${A[@]}" shell am start -W -a android.intent.action.VIEW -t image/png --grant-read-uri-permission \
  -d "content://media/external/images/media/$id" -n dev.readaloud/.MainActivity >/dev/null; sleep 6
check "OCR on a shared image" '"${A[@]}" logcat -d -s ReadAloud.OCR:I | grep -qE "PaddleOCR .*: 5 lines"'
check "reads it aloud" '"${A[@]}" logcat -d -s ReadAloud.TTS:I | grep -q "first audio"'
check "text stays out of the log" '! "${A[@]}" logcat -d | grep -q AMOXICILLIN'
check "playing" '[ "$(state)" = state=PLAYING ]'
"${A[@]}" shell input keyevent KEYCODE_VOLUME_DOWN; sleep 1.5
check "volume down pauses" '[ "$(state)" = state=PAUSED ]'
"${A[@]}" shell cmd media_session dispatch play-pause; sleep 1.5
check "headset resumes" '[ "$(state)" = state=PLAYING ]'

check "no crash" '! "${A[@]}" logcat -d -b crash | grep -q dev.readaloud && alive'
"${A[@]}" shell rm -f /sdcard/Download/smoke-medicine.png
[ $fail -eq 0 ] && log "PASSED" || die "FAILED"
