#!/usr/bin/env bash
# End-to-end check on the EMULATOR (T12):
#   1. starts the Pixel 8a emulator if needed
#   2. unit tests, ktlint, instrumented tests (UI with accessibility checks, OCR, TTS, documents)
#   3. installs the app and reads each OCR test image through the real app (debug image
#      override instead of the camera); checks the log for the expected words
#   4. screenshots of every screen at font scale 1.0 and 2.0 into docs/screenshots/e2e/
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
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  scripts/emu-tap.sh "Settings" >/dev/null; sleep 2; shot "settings-$tag"
  scripts/emu-tap.sh "Voice and text" >/dev/null; sleep 2; shot "settings-voice-$tag"
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  "${A[@]}" shell input keyevent KEYCODE_BACK; sleep 1
  scripts/emu-tap.sh "Read text" >/dev/null; sleep 3; shot "reader-$tag"
  expect_read medicine "AMOXICILLIN 500 MG" "Do not take with alcohol."; sleep 3; shot "reading-$tag"
done
"${A[@]}" shell settings put system font_scale 1.0

expect_read letter "Dear Ms. Taylor" "Riverside Clinic team"
expect_read menu "Pancakes 8.50" "Coffee 2.50"
expect_read columns "City Garden Opens" "plant the first trees. Volunteers will water"
expect_read sign "PLATFORM 2" "Trains to Downtown"

[ $fail -eq 0 ] && log "PASSED; screenshots in $OUT" || die "FAILED"
