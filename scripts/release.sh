#!/usr/bin/env bash
# Builds the phone APK: release, R8-shrunk, arm64 only. It is signed with the debug key until
# T16 sets up a real one. Builds only, never installs (installing on the real phone is T16).
#   scripts/release.sh   -> app/build/outputs/apk/release/app-release.apk
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
cd /workspace
scripts/fetch-models.sh >/dev/null
./gradlew --console=plain -Preadaloud.abis=arm64-v8a :app:assembleRelease "$@"
apk=app/build/outputs/apk/release/app-release.apk
log "built $apk ($(du -h "$apk" | cut -f1))"
