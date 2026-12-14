#!/usr/bin/env bash
# Creates the AVD "pixel_8a" (hardware profile pixel_8a: 1080x2400 @ 430 dpi), if missing.
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"

if avdmanager list avd -c 2>/dev/null | grep -qx "$AVD_NAME"; then
  log "AVD $AVD_NAME already exists"; exit 0
fi
log "creating AVD $AVD_NAME from $SYSTEM_IMAGE"
echo no | avdmanager create avd -n "$AVD_NAME" -k "$SYSTEM_IMAGE" -d pixel_8a >/dev/null
cfg="$ANDROID_AVD_HOME/$AVD_NAME.avd/config.ini"
# Pixel 8a has 8 GB; 4 GB is plenty for the emulator. The back camera uses the
# virtual scene so the camera preview shows something; the app's tests feed
# images directly (T12).
cat >> "$cfg" <<CFG
hw.ramSize=4096
disk.dataPartition.size=6G
hw.camera.back=virtualscene
hw.camera.front=none
hw.audioInput=no
hw.keyboard=yes
CFG
log "created $cfg"
