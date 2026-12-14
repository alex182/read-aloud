#!/usr/bin/env bash
# Writes a PNG of the emulator screen to stdout:  scripts/emu-screenshot.sh > shot.png
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
adb -s emulator-5554 exec-out screencap -p
