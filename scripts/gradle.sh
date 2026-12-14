#!/usr/bin/env bash
# Runs ./gradlew in the dev container:  scripts/gradle.sh assembleDebug
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
cd /workspace && exec ./gradlew "$@"
