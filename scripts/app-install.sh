#!/usr/bin/env bash
# Builds the debug APK (VARIANT=release for the R8 build) and installs it on the EMULATOR
# only, then launches it.
# Never targets a real device: host adb reaches the user's real phone.
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
SERIAL="${ANDROID_SERIAL:-emulator-5554}"
case "$SERIAL" in emulator-*) ;; *) die "refusing to install on $SERIAL: emulator only" ;; esac
export ANDROID_SERIAL="$SERIAL"
cd /workspace
VARIANT="${VARIANT:-debug}"
case "$VARIANT" in debug) TASK=assembleDebug ;; release) TASK=assembleRelease ;; *) die "VARIANT must be debug or release" ;; esac
./gradlew -q ":app:$TASK"
APK="app/build/outputs/apk/$VARIANT/app-$VARIANT.apk"
# Debug and release are signed with different keys: switching between them on the emulator
# needs an uninstall first.
if ! out=$(adb -s "$SERIAL" install -r -g "$APK" 2>&1); then
  case "$out" in
    *INSTALL_FAILED_UPDATE_INCOMPATIBLE*)
      log "signing key changed: uninstalling the old build from the emulator"
      adb -s "$SERIAL" uninstall dev.readaloud >/dev/null
      adb -s "$SERIAL" install -g "$APK" ;;
    *) echo "$out" >&2; exit 1 ;;
  esac
fi
[ "${NO_LAUNCH:-0}" = 1 ] || adb -s "$SERIAL" shell am start -W -n dev.readaloud/.MainActivity >/dev/null
log "installed on $SERIAL"
