#!/usr/bin/env bash
# T13 benchmark: voice variants (full / fp16 / int8) x threads (1, 2, 4), plus OCR timings.
# Runs on the EMULATOR only for now; the real Pixel 8a run waits for the user's go-ahead (T16).
#   scripts/bench.sh            -> results in docs/perf-results/<serial>.txt and WAV samples
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
export ANDROID_SERIAL="${ANDROID_SERIAL:-emulator-5554}"
case "$ANDROID_SERIAL" in emulator-*) ;; *) die "refusing to run on $ANDROID_SERIAL: emulator only" ;; esac
cd /workspace

VOICE=vits-piper-en_US-lessac-medium
declare -A SUMS=(
  [int8]=f1c6d0295cf16087b05f80fdca5b44daca5cd78e2c425d419a42ba34929805f9
  [fp16]=b49fb8387258902fa1bc9dfa226bcc11dd5d06b0ffedb1d2130beae9f6c3f6a7
)
DL=third_party/downloads
BENCH=third_party/bench
mkdir -p "$DL" "$BENCH"
scripts/fetch-models.sh >/dev/null

for v in int8 fp16; do
  tarball="$DL/$VOICE-$v.tar.bz2"
  if ! { [ -f "$tarball" ] && echo "${SUMS[$v]}  $tarball" | sha256sum -c --status -; }; then
    log "downloading $VOICE-$v"
    curl -fL --retry 3 -o "$tarball.part" \
      "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$VOICE-$v.tar.bz2"
    echo "${SUMS[$v]}  $tarball.part" | sha256sum -c - >/dev/null || die "checksum mismatch for $v"
    mv "$tarball.part" "$tarball"
  fi
  if [ ! -f "$BENCH/$v.onnx" ]; then
    tar -xjf "$tarball" -C "$BENCH" --wildcards '*.onnx'
    mv "$BENCH/$VOICE-$v"/*.onnx "$BENCH/$v.onnx" && rm -rf "${BENCH:?}/$VOICE-$v"
  fi
done
cp -n "app/src/main/assets/tts/$VOICE/en_US-lessac-medium.onnx" "$BENCH/full.onnx"

DEV=/data/local/tmp/readaloud-bench
adb shell mkdir -p "$DEV"
for v in full fp16 int8; do adb push "$BENCH/$v.onnx" "$DEV/$v.onnx" >/dev/null; done

adb logcat -c
./gradlew --console=plain :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.bench=true \
  -Pandroid.testInstrumentationRunnerArguments.package=dev.readaloud.bench \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true

OUT=docs/perf-results
mkdir -p "$OUT/$ANDROID_SERIAL"
{
  echo "# $(adb shell getprop ro.product.model | tr -d '\r') / Android $(adb shell getprop ro.build.version.release | tr -d '\r') / $(date -u +%F)"
  adb logcat -d -s ReadAloud.Bench:I -v raw | grep -v '^-----'
} > "$OUT/$ANDROID_SERIAL.txt"
for v in full fp16 int8; do
  adb exec-out run-as dev.readaloud cat "cache/bench-$v.wav" > "$OUT/$ANDROID_SERIAL/$v.wav"
  [ "$(stat -c %s "$OUT/$ANDROID_SERIAL/$v.wav")" -gt 1000 ] || rm "$OUT/$ANDROID_SERIAL/$v.wav"  # didn't load
done
adb shell rm -rf "$DEV"
log "results: $OUT/$ANDROID_SERIAL.txt"
cat "$OUT/$ANDROID_SERIAL.txt"
