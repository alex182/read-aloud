# Read Aloud

A dark-mode Android app that reads printed text aloud for people who are blind or have low vision. It speaks for itself (no TalkBack needed), and OCR and speech run on the phone with local models. The internet is used for one thing, which can be turned off: looking up product barcodes in [Open Food Facts](https://world.openfoodfacts.org).

Target phone: Pixel 8a. See [TICKETS.md](TICKETS.md) for the plan.

## Develop

Everything runs in the dev container; nothing is installed on the host.

```bash
scripts/host-check.sh                                  # once: checks KVM/Docker, writes docker/.env
docker compose -f docker/docker-compose.yml build dev  # once
scripts/fetch-models.sh                                # once: TTS engine + voice (checksummed)
scripts/emu-start.sh                                   # headless Pixel 8a emulator
scripts/app-install.sh                                 # build, install on the emulator, launch
scripts/emu-screenshot.sh > shot.png
scripts/e2e.sh                                         # lint, unit + device tests, scripted run-through
VARIANT=release scripts/app-install.sh                 # the R8 build, on the emulator
scripts/bench.sh                                       # voice/OCR timings -> docs/perf.md
scripts/make-keystore.sh                               # once: release signing key (git-ignored; back it up)
scripts/release.sh                                     # phone APK (arm64, R8, release key); builds only
scripts/release-smoke.sh                               # the R8 release build, exercised on the emulator
```

Every merge to `main` publishes a signed phone APK as a GitHub release (`.github/workflows/release.yml`). The signing key is `signing/release.p12`, encrypted with the `RELEASE_KEY_PASSWORD` repository secret. **Keep a copy of that password:** GitHub never shows it again, and without it no update can be installed over the app.

Scripts re-run themselves inside the container when started on the host.

**Host `adb` talks to real phones.** Use the scripts (container adb) for the emulator.
