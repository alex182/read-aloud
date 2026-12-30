# Read Aloud: tickets

A dark-mode Android app for people who are blind or have low vision. Point the phone at text, and the app reads it aloud.
It speaks for itself; it does not need TalkBack. OCR and speech run entirely on the phone, using local models.

- **Target device:** Pixel 8a (Tensor G3, arm64, 1080×2400 @ 430 dpi, Android 14+).
- **Development:** done inside a Docker dev container. The Pixel 8a is emulated by an Android emulator running in the container.
- **Status keys:** `[ ]` todo · `[~]` in progress · `[x]` done.

---

## 0. Ground rules (apply to every ticket)

### 0.1 Local models; the network is only for barcodes
- Pictures, text and speech never leave the phone. The one thing that uses the internet is the barcode lookup (T21, the user's choice on 2026-12-23): it sends the barcode number to Open Food Facts. Settings, Camera, "Notice" turns it off.
- `OpenFoodFacts` is the only code that connects. `network_security_config.xml` trusts no certificate for any other site, and the build (`check*NetworkUse`) fails if that file, or the removal of ML Kit's usage-data uploader, is lost. Native code would not be held back by that file; today none of it connects.
- **OCR:** Google ML Kit Text Recognition v2, *bundled* variant (`com.google.mlkit:text-recognition`). The model ships inside the APK and does not use Play Services downloads. It sits behind an `OcrEngine` interface so an open model can replace it later (T17).
- **TTS:** [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) running a Piper VITS voice, bundled in the APK. It is pinned to 1.13.8, the last 1.x release: 2.0 removed the built-in espeak-ng phonemizer that Piper voices need ([#4055](https://github.com/k2-fsa/sherpa-onnx/pull/4055)). espeak-ng is GPL-3.0, which is fine for personal use but must be revisited before distributing the app. The system `TextToSpeech` service is never used, because it may use the network and its voice varies by device.

### 0.2 The app speaks for itself (no TalkBack)
- Every screen announces itself when it opens, for example "Reader. Tap anywhere to read text."
- Every control speaks its name when touched, and gives a haptic tick.
- **Default activation, "Tap to act":** one tap does the action and speaks what happened. Long-press speaks help for that control.
- **Optional activation, "Touch to hear, double-tap to act":** this is a setting.
- Few controls on any screen, each a large block: at most 4, or 5 on Home, "Read a photo", the camera screens and in Settings. Gestures work anywhere on the screen, so the user never has to find a small target.
- **Hardware keys:** while the app is speaking, Volume Down stops speech and Volume Up repeats it. This is a setting.
- If TalkBack *is* running, the app stops speaking for itself and leaves speech to TalkBack (T15). Content descriptions stay correct either way.

### 0.3 Low-vision visual design
- Dark theme only: true black `#000000` background. Text and icons use light colors with **contrast of at least 7:1**, matching the WCAG AAA standard.
- Body text is at least **24sp**, buttons at least **28sp**, and all text scales with the system font size. Layouts are checked at font scale 2.0.
- Touch targets are at least **72dp**; most are much larger.
- Color is never the only signal: every state is also given as text, a sound and a haptic.
- Animations are off or reduced.

### 0.4 Settings
- Every user-facing behavior has a setting.
- The settings screen speaks for itself in the same way, and each setting reads out its current value.

### 0.5 Engineering
- Builds, tests and the emulator all run in the container, through `scripts/*.sh` (these re-run themselves in the container when started on the host).
- **⚠ Host `adb` reaches the user's real Pixel 8a.** Use only the container's adb for the emulator. Nothing is installed on the real phone without the user's go-ahead (T16).
- Each finished ticket gets one local commit.
- Each UI ticket ends with emulator screenshots at font scale 1.0 and 2.0.

---

## Tickets

### T1 [x] Repo and dev container
- `docker/Dockerfile`: Ubuntu 24.04, JDK 21, Android cmdline-tools, platform 37.2, build-tools 37.0.0, emulator, API 37 x86_64 system image.
- `docker/docker-compose.yml`: a `dev` service with `/dev/kvm` and the host's kvm group id, the repo mounted at `/workspace`, and named volumes for the Gradle cache and AVDs.
- `scripts/host-check.sh` checks KVM, Docker and disk space, and writes `docker/.env` with the host ids.
- `scripts/lib.sh` provides `in_dev`, which re-runs a script inside the container when it is started on the host.
- **Done when:** `docker compose build dev` succeeds, and `emulator -accel-check` in the container reports KVM.

### T2 [x] Pixel 8a emulator
- `scripts/emu-create.sh` creates the AVD `pixel_8a`, using the `pixel_8a` hardware profile if the SDK has one. Otherwise it sets 1080×2400 at 430 dpi by hand.
- `scripts/emu-start.sh` runs it headless, waits for boot and turns animations off. `scripts/emu-stop.sh` shuts it down.
- `scripts/emu-screenshot.sh` writes a PNG to stdout.
- `scripts/app-install.sh` builds and installs the app on the emulator only; it refuses any serial that isn't `emulator-*`.
- **Done when:** the emulator boots in the container and a home-screen screenshot is saved.

### T3 [x] Android project skeleton
- Gradle wrapper; AGP 9.x; Kotlin 2.5; Compose BOM; version catalog; ktlint.
- Package `dev.readaloud`, `minSdk 31`, `targetSdk 37`, arm64-v8a and x86_64 ABIs only.
- `AndroidManifest.xml` has **no `INTERNET` permission**, and a unit test fails the build if one is ever added. *(Changed by T21; see 0.1.)*
- Dark theme tokens in `ui/theme`, each color pair with a contrast unit test (≥ 7:1).
- One Activity, Compose Navigation, and a placeholder Home screen.
- **Done when:** `./gradlew assembleDebug testDebugUnitTest ktlintCheck` passes, the app runs on the emulator, and a screenshot is saved.

### T4 [x] Local TTS engine (sherpa-onnx and Piper)
- `scripts/fetch-models.sh` downloads the pinned sherpa-onnx AAR and the default Piper voice, checks their SHA-256 sums, and unpacks them into `app/src/main/assets/tts/`. These files are git-ignored.
- A `Speaker` interface with `speak(text, interrupt)`, `stop()`, `isSpeaking` as a StateFlow, and speech rate. The `PiperSpeaker` implementation:
  - copies the voice files out of the APK's assets on first run;
  - loads `OfflineTts` on a background thread;
  - splits text into sentences and generates the next sentence while the current one plays, so playback starts quickly;
  - plays through `AudioTrack` with `USAGE_ASSISTANCE_ACCESSIBILITY`.
- Instrumented test: synthesize "Hello" and check for non-empty audio.
- **Done when:** the app speaks a welcome line on the emulator. Log the model load time and time to first audio.

### T5 [x] Self-voicing UI kit
- `VoiceButton`: a big block that speaks its label when touched (with a haptic tick), acts according to the activation mode in §0.2, and speaks help on long-press.
- `ScreenAnnouncer`: speaks a screen's title and hint when the screen opens.
- `Earcons`: short local tones for "captured", "working", "done" and "error". These are generated with `ToneGenerator`, so no asset files are needed.
- Correct `contentDescription` and `Role` on every control, so TalkBack still works if it is on.
- Compose UI tests for touch-speaks, the activation modes and long-press help, using a fake `Speaker`.
- **Done when:** the Home screen uses the kit, the tests pass, and a screenshot is saved.

### T6 [x] Camera
- CameraX `Preview` and `ImageCapture`, with the back camera filling the screen.
- **Permission flow, spoken:** explain why the camera is needed, request it, and if it is denied, speak how to allow it in Settings and offer a large button that opens the system settings.
- Flashlight toggle (spoken "Light on" / "Light off").
- **Done when:** the camera preview shows on the emulator (virtual scene) and a screenshot is saved.

### T7 [x] OCR engine
- An `OcrEngine` interface: `recognize(bitmap, rotation) → OcrResult(blocks, lines, text)`. `MlKitOcrEngine` uses the bundled Latin recognizer.
- **Reading order:** sort blocks top to bottom, then left to right; merge column fragments; drop lines that are only noise.
- Measure each run and log the time.
- Instrumented tests on bundled test images (a menu, a letter, a medicine label, a sign) checking a minimum text match against known text.
- **Done when:** the tests pass on the emulator.

### T8 [x] Read flow: tap to read
- **Reader screen:**
  - A tap anywhere captures, plays the "working" earcon, runs OCR and speaks the text.
  - If no text is found, it says "No text found. Try holding the phone further away", or another hint suited to what went wrong.
- **Gestures while reading:**
  - Swipe left / right: previous / next sentence.
  - Swipe down: stop.
  - Swipe up: repeat from the start.
  - Two-finger tap: pause / resume.
- A big text view of what is being read, with the current sentence highlighted; it can also be used as a magnifier.
- **Done when:** on the emulator, reading a test image speaks the expected text (asserted through a fake speaker in tests), and screenshots of each state are saved.

### T9 [x] Live aiming help
- `ImageAnalysis` runs fast OCR on low-resolution frames. It speaks or beeps guidance: "No text", "Text at top, tilt up", "Move closer", "Hold still".
- **Optional:** when the text is steady and fully in view, capture automatically (a setting, off by default).
- A beep that rises in pitch as more text fills the frame (a setting).
- Measure the frame rate and battery use on a real device. *(Moved to T13: the emulator's virtual camera can't be aimed at text, so live frames were only tested as "No text"; the advice was tested on real OCR of cropped and shrunk images.)*

### T10 [x] Read from photos, files and share
- Open an image from the system picker, or accept `ACTION_SEND` / `ACTION_VIEW` for `image/*` (screenshots, photos from other apps).
- Read PDFs page by page using `PdfRenderer` and OCR.
- **Done when:** sharing a test image into the app on the emulator reads it.
- *Done:* "Read a photo" offers **Newest screenshot** and **Newest photo** (so no picker is needed) plus **Choose a file** (Android's picker, which does not speak). PDFs use their text layer on Android 15+ and OCR otherwise. Tested on the emulator via "Open with" (`ACTION_VIEW`). `ACTION_SEND` can't be fully tested from adb, because the shell can't grant ClipData access; real share sheets do.

### T11 [x] Settings screen
- **Speech settings:** speech rate, voice (from the bundled voices), pitch.
- **Interaction settings:** activation mode, gesture help, volume key control, haptics, earcons.
- **Display settings:** text size, high-contrast colors (yellow on black / white on black), highlight style.
- **Reading settings:** auto-capture, aiming beeps, speak punctuation.
- Saved with DataStore; every value is spoken when it changes.
- **Done when:** UI tests cover every setting, and screenshots at font scale 1.0 and 2.0 are saved.
- *Done, with changes:* Settings → three sections of three settings each (Voice and text, Buttons and sounds, Camera). Each setting is one button that says its value and moves to the next value on tap. **Voice** choice moved to T18 (only one voice is bundled). **Pitch** dropped: Piper has no pitch control. **Speak punctuation** dropped. **Volume keys** come with T14.

### T12 [x] Emulator test harness
- `scripts/e2e.sh` starts the emulator, installs the app, runs the instrumented tests and saves screenshots to `docs/screenshots/`.
- **Feeding images to the "camera":**
  - debug builds get an `ImageSource` override that takes test images through an intent extra;
  - the emulator's virtual scene camera is used for preview screenshots. `adb emu virtualscene-image wall|table <png>` puts an image into the scene; aiming the scene's camera at it (through the rotation sensors) is still to be worked out.
- Compose accessibility checks (`enableAccessibilityChecks`) in UI tests.
- *Done:* `scripts/e2e.sh` runs ktlint, the unit tests and the 30 instrumented tests. It then reads the five test images through the real app, checking the logged text, and screenshots every screen at font scale 1.0 and 2.0. Helpers: `scripts/emu-tap.sh "<label>"` and `scripts/emu-read-image.sh <png>`. The font-scale-2.0 pass found clipped bottom buttons, now fixed with `ButtonRow`, which grows with the text.

### T13 [~] Performance on the Pixel 8a
- **Targets:** cold start < 1.5 s; TTS model ready < 2 s; tap to first spoken word < 2.5 s for a page of text.
- Try the sherpa-onnx thread count settings and the XNNPACK provider; choose a voice size (int8 / fp16 / full) for the best quality within the targets.
- A baseline profile for startup.
- **Done on the emulator (2026-12-14), see docs/perf.md:**
  - `scripts/bench.sh` measures voice variants × threads and OCR timings.
  - fp16 doesn't load in sherpa-onnx 1.13.8. int8 is 3–5× slower on x86. XNNPACK makes no difference.
  - Release build: R8 and arm64-only, via `scripts/release.sh`; 225 MB down to 112 MB.
  - The espeak-ng data is pruned to English (19 MB down to 1.9 MB on the device).
  - The recognised text is logged in debug builds only.
- **Left for the phone (blocked on T16):**
  - run bench.sh on the Pixel 8a;
  - choose full or int8 and 2 or 4 threads;
  - measure cold start and tap-to-speech;
  - a baseline profile only if start time is near the target.

### T14 [x] Hardware keys and headset controls
- Volume keys while speaking (§0.2). The headset play/pause button pauses and resumes speech through a `MediaSession`.
- Each can be turned off in Settings.
- *Done, with changes:*
  - **Volume keys:** while speaking, Volume Down **pauses** (so reading can resume) rather than stopping, and Volume Up repeats the current sentence.
    - **Holding** either key changes the volume, so the user can still adjust it mid-sentence.
    - When the app is quiet, the keys work as normal and control speech/media volume, not the ringer.
    - During screen announcements, Volume Down stops and Volume Up is plain volume.
  - **Headset:** play/pause toggles reading. Next/previous (e.g. a double-press on the headset) move by sentence. Shown on the emulator via `cmd media_session dispatch`.
  - **Settings:** to keep three per section, Vibration and Sounds became one "Feedback" button, and "Keys" has four values (volume and headset / volume only / headset only / off). The section is now "Buttons and keys".
  - Logic in `controls/HardwareKeys.kt`, unit-tested.

### T15 [x] Coexisting with TalkBack
- Detect touch exploration or TalkBack through `AccessibilityManager`. While it is on, stop self-voicing and use live regions for results.
- Test with TalkBack turned on in the emulator.
- *Done:*
  - `ScreenReaderMonitor` watches touch exploration. While it is on:
    - screens set `paneTitle` (TalkBack announces them) instead of speaking;
    - the screen-level touch handler steps aside;
    - every interface message (help, setting values, aiming hints, "Paused.", errors) goes through `InterfaceVoice` to a polite live region.
  - **The recognised text is still read by the app's own Piper voice.** That is the point of the app, and reading long text through TalkBack is clumsy. Volume keys and headset work as before.
  - The reader's swipes are TalkBack custom actions on the text: next, previous, repeat sentence, start again, stop.
  - Tested:
    - `ScreenReaderModeTest`;
    - with real TalkBack on the emulator: no app speech on screens, focus starts on the first button, and a shared photo is read by Piper.
  - Double-tap gestures through TalkBack can't be injected from adb. That check is left for the phone (T16).

### T16 [ ] Release build and install on the Pixel 8a
- A release signing config with a local keystore (git-ignored), R8, and a size check on the APK.
- Install on the user's real Pixel 8a **only after the user says so**.
- *Build side done (2026-12-14):*
  - `scripts/make-keystore.sh` makes the release key: `keystore/release.jks` and `keystore.properties`, both git-ignored. **Back them up.**
  - Release builds check APK size against a budget: 125 MB for the phone build, currently 112 MB.
  - `scripts/release-smoke.sh` checks the real R8 build on the emulator:
    - it caught a crash on start: R8 stripped ML Kit's reflective constructors (now kept in proguard-rules.pro);
    - it also showed that `in_dev` dropped env vars like `VARIANT`, so the earlier "release" checks had really run the debug build. Fixed in lib.sh.
- **Left:** install on the phone, run bench.sh there, and check TalkBack double-tap. The user installs with host `adb install`.

### T17 [x] Open OCR model
- *Done, with PP-OCRv6 small instead of v5:* `PaddleOcrEngine` (detector + recognizer) on ONNX Runtime, sharing sherpa-onnx's `libonnxruntime.so` (`tools/match_ort_version.py`).
- It is the default; Settings, Camera, "Text reader" changes that. A button on the reading screens swaps models for that visit and reads the same picture again.
- If it fails to load or run, ML Kit takes over. Aiming still uses ML Kit.
- 36 computer-made hard images (small print, blur, tilt, curves, dim, glare), on the emulator, 2026-12-15:

| | Nutrition facts exactly right | Ingredients | Mail | Prescriptions | Median |
|---|---|---|---|---|---|
| PP-OCRv6 small | 96.3% | 100% | 98.6% | 99.5% | 404 ms |
| ML Kit | 80.2% | 93.9% | 88.9% | 97.0% | 348 ms |

- The models add 31 MB; the APK budget went from 125 to 155 MB. Not yet measured on real packages.

### T18 [ ] More voices and languages (optional)
- A voice-pack screen; extra Piper voices installed by sideloading a file, since the network is only for barcodes (0.1).
- A Kokoro int8 voice as a "high quality" choice, if T13 shows it is fast enough on the 8a.

### T19 [x] Quick start and nutrients first
- "Read text" app shortcut (long-press the icon, drag to the home screen) and Quick Settings tile (`ReadTextTile`): both open the camera, as does the resizable home screen widget (`ReadTextWidget`). A locked phone asks to be unlocked first.
- Settings, "Nutrition labels": up to three facts read first, after the serving size. A chosen fact that isn't on the label, or couldn't be read, is said to be "not found".
- Next ideas agreed with the user: live reading (T20), find a word, medicine labels, saved readings, copy and share.

### T20 [x] Live reading
- Settings, Camera, "Camera reads": when I tap / by itself / live. Live reads what the camera sees, with no picture taken; tapping still takes one.
- `LiveReader` (plain Kotlin, unit-tested) decides what to say from ML Kit's reading of camera frames, three a second:
  - a line counts once two frames agree; a line already read isn't repeated until it has been out of view for 8 s;
  - pointing at something new drops the old text once it has been gone 1.5 s; with nothing new, it is finished;
  - a line is never skipped inside a paragraph or a table row, because that can change the meaning;
  - a nutrition label is named ("Tap to read it"), not read: small numbers are too often wrong in a frame.
- `FrameText` levels tilted text and joins lines that ML Kit split.
- Volume Down or the headset button: quiet until there is something new. With the voice off, the text is only shown. The screen stays on.
- Aiming advice is only given when there is text that can't be read (too small, cut off).
- Checked on the emulator's virtual camera (`e2e.sh`). **Not yet tried on a real phone or real signs.** Print under about 14 pixels tall is left out, and letters just above that size are sometimes misread.

### T21 [x] Barcodes
- The camera screen says what a product is when it sees its UPC or EAN barcode; there is no mode or button. Tapping still reads the package.
- `BarcodeFinder` (ML Kit, model in the APK) looks in the same camera frames as aiming. `ProductReading` says a product once two frames agree, and not again until the barcode has been out of view for 5 s. Aiming advice, taking a picture by itself, and live reading wait for it.
- `OpenFoodFacts` looks up food, cosmetics, pet food and other products. The list is written by volunteers: many non-food products are missing, and names can be odd.
- **Not yet tried on a real phone or real packages.**

### T22 [x] Medicine labels
- `MedicineLabel` puts the medicine, directions, refills, quantity and expiry of a prescription label first, and the directions of a "Drug Facts" panel before its warnings. The rest follows as printed. Settings, Food and medicine, "Medicine" turns this off.
- It only moves lines: no word is corrected, guessed or left out. An unclear or missing medicine or directions is said to be so, with the advice to take another picture or ask a pharmacist.
- Only for full pictures. Live reading reads these labels like any other text.
- **Tried only on computer-made labels.** Real bottles are curved, and a picture shows only part of the label. A misread that the model is sure of can't be noticed.

### T23 [x] Magnifier
- A Home button. Zoom 1 to 8 (pinch to 10), four color modes, the light, and tap to hold the picture still and drag it around. It opens with the zoom and colors last used.
- The camera zooms as far as it can; the screen does the rest.
- "Find" looks for a typed word as in T24 and draws a yellow box around it, in the moving picture and in a held one, which moves to show it. "Stop" ends it. With it, this screen has one control more than 0.2 allows.
- **Not yet tried on a real phone.**

### T24 [x] Find a word
- A "Find" button on the camera screen, in place of the model button (which is under More while reading). Type a word, number or phrase; `WordFinder` says where it is in the camera picture, and beeps and ticks come faster near the middle.
- Numbers and words under 5 letters must match exactly; longer words may be misread a little. Two frames must agree.
- The app says each letter as it is typed, but the Android keyboard itself doesn't speak. Asking by voice needs a speech model on the phone; not done.

### T25 [x] Expiry dates
- `ExpiryDate` finds best by, use by, sell by and similar dates, in camera frames (three must agree) and in pictures (said first), and says how far off they are. Settings, Camera, "Notice".
- Only dates with such words beside or above them: a bare date may be when it was made. 03/04/27 is taken as March 4 and said to be "probably" so; "MAR 27" is read as printed, with a warning.
- **Dot-printed dates on real packages not yet tried;** they are the hard case.

### T26 [x] Several pages
- "Next page" after reading adds another picture to the text and carries on from there; swiping back reaches the pages before. "Back to text" changes one's mind. "New picture" starts over.
- To make room, the reading screen's Back button is now under More, as "Main screen". Android's own Back still leaves at once.

### T27 [x] Copy
- "More", beside the Voice button with text on screen, has Copy: tap a line to copy it, or "Copy all". Lines are as printed. Holding a finger on the text while reading copies the sentence under it (instead of giving help). It works for camera pictures, photos and PDFs, not for live reading.
- More also has the model swap, which used to have its own button there, and "Main screen".

### T28 [x] Read my screen (other apps)
- `ReadScreenService`, an accessibility service. Its button or shortcut takes one picture of the screen, and the app opens with the text: read, paused and copied like a file. Back returns to the other app.
- It gets no events, and looks at the screen only when pressed. *(Since T30 it can also read window contents, to find selected text; the user's choice on 2026-12-29.)* The picture stays in memory and is dropped when the text is closed.
- Set up under Read a photo, "Other apps". Only the user can turn it on. Since the app isn't from a store, Android first wants "Allow restricted settings" in App info.
- Apps that forbid screenshots show up black, and no text is found.
- **Not yet tried on a real phone.**

### T29 [x] Read selected text (other apps)
- Select text in any app and choose "Speak" in Android's selection menu. It is read at once, and the other app stays in front: `ReadSelectionActivity` draws nothing and hands the text to `SelectionService`.
- Android's media player (notifications, lock screen) and headset buttons pause, resume, step by sentence and stop. Selecting other text replaces it, and opening Read Aloud ends it. It pauses for phone calls and other players. Paused for 10 minutes, it closes.
- It speaks even with the voice turned off: the user asked for it. The player doesn't show the text.
- No setup. The text stays in memory. No OCR model is loaded.
- Android, or the app showing the menu, decides the order of the menu. An app can't move its entry; Android puts these after its own (Copy, Share, Select all), so it is often behind the three dots. The name is short to fit more often, and isn't "Read aloud" because Google's Select to Speak has an entry with that name.
- Apps that draw their own selection menu may not offer it; "Read my screen" (T28) still works there.
- **Not yet tried on a real phone.**

### T30 [x] The button reads selected text
- With text selected, the button of T28 reads that, as in T29, and the other app stays in front. This saves opening the three dots in Android's selection menu.
- `SelectedText` presses "Speak" in that menu, which gives the exact text, also in web pages. The menu is a small window known by Android's own words (Copy, More options), so no button of the app is pressed. Android 17 draws it in another process, so its views must be gone through one by one; a search by view name finds nothing (v0.1.0-6 read the screen instead). In apps with a menu of their own, it uses the selection the app reports, never from a password field.
- Pressed again while that is being read, it stops. With nothing selected it says so and stays in the other app; only another press within 10 seconds takes a picture and opens Read Aloud.
- **Not yet tried on a real phone.**

### T31 [x] The button's side
- Settings, Buttons and keys, "Floating button": Android's (the default), or the app's own on the right or left side. An app can't move Android's button; the user can, by holding and dragging it.
- `FloatingButton` is drawn by the accessibility service, which needs no other permission. 72dp, halfway down, above the keyboard. It is hidden in Read Aloud itself and in the picture of the screen.
- With the app's own button, Android's shortcut for Read my screen should be turned off, or both show. The app can't do that.
- **Not yet tried on a real phone.**
