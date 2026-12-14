#!/usr/bin/env bash
# Taps the on-screen control whose accessibility label (content-desc or text) is exactly $1,
# on the EMULATOR. Self-voicing controls expose the same labels to accessibility.
#   scripts/emu-tap.sh "Read a photo"
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
[ $# -eq 1 ] || die "usage: $0 <label>"
A=(adb -s emulator-5554)
"${A[@]}" shell uiautomator dump /sdcard/ui.xml >/dev/null
# Let uiautomator disconnect first: a tap while it is still attached can be lost.
sleep 1
xml=$("${A[@]}" shell cat /sdcard/ui.xml)
bounds=$(python3 - "$1" "$xml" <<'PY'
import re, sys
label, xml = sys.argv[1], sys.argv[2]
for node in re.findall(r"<node [^>]*>", xml):
    attrs = dict(re.findall(r'([\w-]+)="([^"]*)"', node))
    if label in (attrs.get("content-desc"), attrs.get("text")):
        print(attrs["bounds"]); break
PY
)
[ -n "$bounds" ] || die "no control labelled '$1' on screen"
# "[42,316][1038,780]" -> "42 316 1038 780"
read -r x1 y1 x2 y2 < <(echo "$bounds" | sed 's/\]\[/,/' | tr -d '[]' | tr ',' ' ')
"${A[@]}" shell input tap $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))
log "tapped '$1' at $(( (x1 + x2) / 2 )),$(( (y1 + y2) / 2 ))"
