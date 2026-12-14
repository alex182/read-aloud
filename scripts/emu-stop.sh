#!/usr/bin/env bash
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
adb -s emulator-5554 emu kill 2>/dev/null || true
log "stopped"
