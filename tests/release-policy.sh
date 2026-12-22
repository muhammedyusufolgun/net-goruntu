#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp); trap 'rm -f "$out"' EXIT
if env -u SIGNING_KEYSTORE -u SIGNING_ALIAS -u SIGNING_PASSWORD -u SIGNING_CERT_SHA256 REQUIRE_RELEASE_SIGNING=1 bash build-apk.sh >"$out" 2>&1; then
    echo "FAIL: missing release signing credentials accepted"; exit 1
fi
grep -q 'Production signing requires' "$out"
echo 'PASS production build refuses absent persistent signing key and certificate pin'
