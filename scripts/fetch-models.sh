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
# ONNX Runtime's Java bindings, for the PaddleOCR models. They use the libonnxruntime.so inside
# sherpa-onnx (ORT_IN_SHERPA), so that only one copy ships; see tools/match_ort_version.py.
ORT_VERSION=1.28.0
ORT_IN_SHERPA=1.28.2
ORT_SHA256=f351a0638696f54b35184290dbc001d66daae17281ad0b548d2c70347d53b8a9
# PP-OCRv6 small (Apache-2.0), ONNX conversions from RapidOCR; digests from its default_models.yaml.
OCR_URL=https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.10.0/onnx/PP-OCRv6
OCR_DET_SHA256=090f04abcd9d9a7498bc4ebf677e4cb9bdce1fe4197ddb7e529f1ef44e1ff94f
OCR_REC_SHA256=6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884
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

ORT_AAR="$DL/onnxruntime-android-$ORT_VERSION.aar"
fetch "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$ORT_VERSION/onnxruntime-android-$ORT_VERSION.aar" \
  "$ORT_AAR" "$ORT_SHA256"
unzip -p "$ORT_AAR" classes.jar > app/libs/onnxruntime-java.jar
for abi in arm64-v8a x86_64; do
  mkdir -p "app/src/main/jniLibs/$abi"
  unzip -p "$ORT_AAR" "jni/$abi/libonnxruntime4j_jni.so" > "$DL/onnxruntime4j-$abi.so"
  python3 tools/match_ort_version.py "$DL/onnxruntime4j-$abi.so" \
    "app/src/main/jniLibs/$abi/libonnxruntime4j_jni.so" "$ORT_VERSION" "$ORT_IN_SHERPA"
done

mkdir -p app/src/main/assets/ocr
fetch "$OCR_URL/det/PP-OCRv6_det_small.onnx" "$DL/PP-OCRv6_det_small.onnx" "$OCR_DET_SHA256"
fetch "$OCR_URL/rec/PP-OCRv6_rec_small.onnx" "$DL/PP-OCRv6_rec_small.onnx" "$OCR_REC_SHA256"
cp "$DL/PP-OCRv6_det_small.onnx" app/src/main/assets/ocr/det.onnx
cp "$DL/PP-OCRv6_rec_small.onnx" app/src/main/assets/ocr/rec.onnx
log "ready: app/libs/sherpa-onnx.aar, app/src/main/assets/tts/$VOICE"
