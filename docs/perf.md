# Performance (T13)

Targets from TICKETS.md: cold start < 1.5 s, voice ready < 2 s, tap to first spoken word < 2.5 s.

Run `scripts/bench.sh` to repeat the measurements. Raw output goes to `docs/perf-results/<serial>.txt`.
WAV samples of each voice go next to it but aren't committed.

## Emulator (x86_64, host CPU), 2026-12-14

These numbers come from the emulator on the dev PC, **not the phone**. They show which way the
trade-offs lean. The decisions below wait for a Pixel 8a run (T16, which needs the user's go-ahead).

### Voice: lessac-medium, 4-sentence paragraph

RTF is synthesis time divided by audio length; lower is faster. "First" is the time to synthesize
the first sentence, which is roughly when speech can start.

| Voice | Size | Threads | Load | First | RTF |
|---|---|---|---|---|---|
| full (fp32) | 63.1 MB | 1 | 394 ms | 188 ms | 0.076 |
| full (fp32) | | 2 | 392 ms | 124 ms | 0.050 |
| full (fp32) | | 4 | 407 ms | 84 ms | 0.033 |
| int8 | 18.6 MB | 1 | 786 ms | 531 ms | 0.202 |
| int8 | | 2 | 849 ms | 475 ms | 0.184 |
| int8 | | 4 | 812 ms | 426 ms | 0.160 |
| fp16 | 31.8 MB | – | fails to load | | |

- **fp16** doesn't work with the onnxruntime in sherpa-onnx 1.13.8 (float16 Cast type error). Dropped.
- **int8** is a third of the size but 3–5× slower here. x86 emulation may lack a fast int8 path;
  arm64 on the Tensor G3 might not. To be decided from the phone run.
- **XNNPACK** (`provider = "xnnpack"`) gave the same numbers as `cpu`. It most likely falls back
  to CPU in this build. Not pursued.
- In the app, with the full voice and 2 threads: voice ready in ~0.6 s (this includes copying the
  espeak data on first run), and first audio ~50–120 ms after asking to speak.

### OCR: ML Kit Latin, median of 6 runs

| Image | Size | Median | Min |
|---|---|---|---|
| letter | 1284×1682 | 470 ms | 456 ms |
| medicine | 1428×850 | 240 ms | 232 ms |
| sign | 1236×762 | 108 ms | 104 ms |
| menu | 1224×1322 | 206 ms | 197 ms |
| columns | 1618×1324 | 371 ms | 368 ms |

### App start

Cold start (`am start -W`, TotalTime) is ~440 ms. A baseline profile isn't worth the extra
macrobenchmark module unless the phone comes in near the 1.5 s target.

## APK size

| Build | Size |
|---|---|
| debug, arm64 + x86_64 | 225 MB |
| **release, R8, arm64 only** (`scripts/release.sh`) | **112 MB** |

What changed:

- `fetch-models.sh` keeps only `en_dict` of the voice's espeak-ng dictionaries. These compress
  well, so the APK barely shrinks, but the data the app copies into its storage on first run goes
  from 19 MB to 1.9 MB.
- Release builds use R8 with resource shrinking. `proguard-rules.pro` keeps sherpa-onnx's JNI classes.
- `-Preadaloud.abis=arm64-v8a` drops the emulator's x86_64 native libraries (~48 MB).
- Native libraries and the .onnx voice are stored uncompressed on purpose: Android maps them
  straight from the APK instead of unpacking a second copy.

What's left is mostly the voice (63 MB, 18.6 MB as int8), onnxruntime (22 MB) and ML Kit's OCR
pipeline (11 MB).

## Still to do on the phone (T16)

Run `scripts/bench.sh` against the Pixel 8a, then choose:

- **Voice:** full or int8. Listen to both WAVs too.
- **Thread count:** 2 or 4. The G3 has 1 X3, 4 A715 and 4 A510 cores; 4 threads may land on the slow cores.
- **Measurements:** cold start and tap-to-speech on the device itself.
