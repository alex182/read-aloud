#!/usr/bin/env bash
# Runs instrumented tests on the EMULATOR only:  scripts/android-test.sh [gradle args]
#   e.g. scripts/android-test.sh -Pandroid.testInstrumentationRunnerArguments.class=dev.readaloud.speech.PiperSpeakerTest
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
export ANDROID_SERIAL="${ANDROID_SERIAL:-emulator-5554}"
case "$ANDROID_SERIAL" in emulator-*) ;; *) die "refusing to test on $ANDROID_SERIAL: emulator only" ;; esac
cd /workspace && exec ./gradlew --console=plain :app:connectedDebugAndroidTest "$@"
