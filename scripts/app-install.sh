#!/usr/bin/env bash
# Builds the debug APK and installs it on the EMULATOR only, then launches it.
# Never targets a real device: host adb reaches the user's real phone.
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
SERIAL="${ANDROID_SERIAL:-emulator-5554}"
case "$SERIAL" in emulator-*) ;; *) die "refusing to install on $SERIAL: emulator only" ;; esac
export ANDROID_SERIAL="$SERIAL"
cd /workspace
./gradlew -q :app:assembleDebug
adb -s "$SERIAL" install -r -g app/build/outputs/apk/debug/app-debug.apk
[ "${NO_LAUNCH:-0}" = 1 ] || adb -s "$SERIAL" shell am start -W -n dev.readaloud/.MainActivity >/dev/null
log "installed on $SERIAL"
