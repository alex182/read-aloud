#!/usr/bin/env bash
# Makes the release signing key once: keystore/release.jks + keystore.properties (git-ignored).
# Back both up somewhere safe: an update signed with a different key can't be installed over
# the app; it would have to be uninstalled first, losing its settings.
set -euo pipefail
. "$(dirname "$0")/lib.sh"; in_dev "$@"
cd /workspace
[ -e keystore.properties ] && die "keystore.properties already exists; not overwriting the release key"
mkdir -p keystore
pass="$(openssl rand -base64 24 | tr -d '/+=')"
keytool -genkeypair -keystore keystore/release.jks -storetype PKCS12 -alias readaloud \
  -keyalg RSA -keysize 3072 -validity 10000 -storepass "$pass" -keypass "$pass" \
  -dname "CN=Read Aloud" >/dev/null
cat > keystore.properties <<PROPS
storeFile=keystore/release.jks
storePassword=$pass
keyAlias=readaloud
keyPassword=$pass
PROPS
chmod 600 keystore.properties keystore/release.jks
log "made keystore/release.jks and keystore.properties - back them up, they are not in git"
