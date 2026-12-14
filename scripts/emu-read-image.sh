#!/usr/bin/env bash
# Debug builds only: opens the Reader on the EMULATOR with an image file standing in for the
# camera, and taps Read.   scripts/emu-read-image.sh app/src/androidTest/assets/ocr/menu.png
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
[ $# -eq 1 ] || die "usage: $0 <image.png>"
A=(adb -s emulator-5554)
dest=/data/user/0/dev.readaloud/files/test-image.png
"${A[@]}" shell "run-as dev.readaloud sh -c 'mkdir -p files && cat > files/test-image.png'" < "$1"
"${A[@]}" shell am force-stop dev.readaloud
"${A[@]}" shell am start -W -n dev.readaloud/.MainActivity --es test_image "$dest" >/dev/null
sleep 2
"${A[@]}" shell input tap 540 650   # Home: Read text
sleep 2
"${A[@]}" shell input tap 540 900   # Reader: tap the preview to read
log "reading $1"
