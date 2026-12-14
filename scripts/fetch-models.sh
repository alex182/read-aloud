#!/usr/bin/env bash
# Downloads the pinned on-device TTS engine (sherpa-onnx AAR) and Piper voice, checks
# SHA-256, and unpacks them where the build expects them. Re-running is a no-op.
# Digests are the ones GitHub publishes for the release assets (checked 2026-12-14).
#
# sherpa-onnx is pinned to 1.13.8, the last 1.x: 2.0.0 removed the built-in espeak-ng
# phonemizer (k2-fsa/sherpa-onnx#4055), which Piper voices need for arbitrary text.
# 1.x bundles espeak-ng (GPL-3.0): fine for personal use; revisit before distributing.
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
cd /workspace

SHERPA_VERSION=1.13.8
SHERPA_SHA256=633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96
VOICE=vits-piper-en_US-lessac-medium
VOICE_SHA256=9e3febfacf0abf4270172d2958bcec246032b7e88efc2720840cc80c93de334e

DL=third_party/downloads
mkdir -p "$DL" app/libs app/src/main/assets/tts

fetch() {  # url file sha256
  local url=$1 out=$2 sum=$3
  if [ -f "$out" ] && echo "$sum  $out" | sha256sum -c --status -; then return; fi
  log "downloading $url"
  curl -fL --retry 3 -o "$out.part" "$url"
  echo "$sum  $out.part" | sha256sum -c - >/dev/null || die "checksum mismatch for $url"
  mv "$out.part" "$out"
}

fetch "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$SHERPA_VERSION/sherpa-onnx-$SHERPA_VERSION.aar" \
  "$DL/sherpa-onnx-$SHERPA_VERSION.aar" "$SHERPA_SHA256"
cp "$DL/sherpa-onnx-$SHERPA_VERSION.aar" app/libs/sherpa-onnx.aar

fetch "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$VOICE.tar.bz2" \
  "$DL/$VOICE.tar.bz2" "$VOICE_SHA256"
if [ ! -f "app/src/main/assets/tts/$VOICE/tokens.txt" ]; then
  log "unpacking $VOICE"
  tar -xjf "$DL/$VOICE.tar.bz2" -C app/src/main/assets/tts
fi
# The voice ships espeak-ng dictionaries for ~100 languages (17 MB); an en_US voice
# only loads en_dict. phondata, lang/ and voices/ are shared and stay.
find "app/src/main/assets/tts/$VOICE/espeak-ng-data" -maxdepth 1 -name '*_dict' ! -name en_dict -delete
log "ready: app/libs/sherpa-onnx.aar, app/src/main/assets/tts/$VOICE"
