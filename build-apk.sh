#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
# A production release must be pinned to the intended, persistent certificate.
if [[ "${REQUIRE_RELEASE_SIGNING:-0}" == 1 ]]; then
  [[ -n "${SIGNING_KEYSTORE:-}" && -f "$SIGNING_KEYSTORE" && -n "${SIGNING_ALIAS:-}" && -n "${SIGNING_PASSWORD:-}" && "${SIGNING_CERT_SHA256:-}" =~ ^[a-fA-F0-9]{64}$ ]] || { echo "Production signing requires a persistent keystore, alias, password and SHA-256 certificate pin." >&2; exit 1; }
fi
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/tmp/netg-sdk}}"
TOOLS="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
[[ -d "$TOOLS" ]] || TOOLS="$SDK/build-tools/android-15"
JAR="$SDK/platforms/android-35/android.jar"
OUTPUT="${1:-$PWD/Net-Goruntu.apk}"
rm -rf build/classes build/dex build/gen build/native
mkdir -p build/classes build/dex build/gen build/native/lib build/native/assets/licenses
rm -f build/classes.zip build/unsigned.apk build/aligned.apk build/resources.zip
"$TOOLS/aapt2" compile --dir app/src/main/res -o build/resources.zip
"$TOOLS/aapt2" link -I "$JAR" --manifest app/src/main/AndroidManifest.xml --java build/gen --version-code 30 --version-name 5.0.1 -o build/unsigned.apk build/resources.zip
if command -v javac >/dev/null; then
  javac -encoding UTF-8 -source 8 -target 8 -classpath "$JAR" -d build/classes $(find app/src/main/java build/gen -name '*.java')
else
  java -jar "${ECJ_JAR:?Set ECJ_JAR if javac is unavailable}" -encoding UTF-8 -source 1.8 -target 1.8 -proc:none -classpath "$JAR" -d build/classes $(find app/src/main/java build/gen -name '*.java')
fi
"$TOOLS/d8" --lib "$JAR" --min-api 28 --output build/dex $(find build/classes -name '*.class')
zip -q -j build/unsigned.apk build/dex/classes.dex
for abi in arm64-v8a x86_64; do
  if [[ -s "app/src/main/jniLibs/$abi/libffmpeg.so" && -s "app/src/main/jniLibs/$abi/libffprobe.so" ]]; then mkdir -p "build/native/lib/$abi"; cp "app/src/main/jniLibs/$abi/"*.so "build/native/lib/$abi/"; fi
done
[[ -s build/native/lib/arm64-v8a/libffmpeg.so ]] || { echo "Compile native video engine first."; exit 1; }
cp native/notices/*.txt build/native/assets/licenses/
(cd build/native && zip -q -0 -r ../unsigned.apk lib assets)
"$TOOLS/zipalign" -f -P 16 4 build/unsigned.apk build/aligned.apk
signing_mode=configured-unpinned
if [[ -z "${SIGNING_KEYSTORE:-}" ]]; then
  signing_mode=test-ephemeral
  SIGNING_KEYSTORE="$PWD/build/test-signing.jks"
  SIGNING_ALIAS="androiddebugkey"
  SIGNING_PASSWORD="android"
  export SIGNING_PASSWORD
  if [[ ! -f "$SIGNING_KEYSTORE" ]]; then
    keytool -genkeypair -keystore "$SIGNING_KEYSTORE" -storepass:env SIGNING_PASSWORD -keypass:env SIGNING_PASSWORD -alias "$SIGNING_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Net Goruntu Test, O=Olgun, C=TR'
  fi
fi
: "${SIGNING_ALIAS:?Provide signing alias}" "${SIGNING_PASSWORD:?Provide signing password}"
export SIGNING_PASSWORD
"$TOOLS/apksigner" sign --v2-signing-enabled true --v3-signing-enabled true --ks "$SIGNING_KEYSTORE" --ks-key-alias "$SIGNING_ALIAS" --ks-pass env:SIGNING_PASSWORD --key-pass env:SIGNING_PASSWORD --out "$OUTPUT" build/aligned.apk
verification=$("$TOOLS/apksigner" verify --verbose --print-certs "$OUTPUT")
printf '%s\n' "$verification"
cert=$(printf '%s\n' "$verification" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
[[ "$cert" =~ ^[a-fA-F0-9]{64}$ ]] || { echo "No valid signer fingerprint" >&2; exit 1; }
if [[ -n "${SIGNING_CERT_SHA256:-}" ]]; then
  [[ "$signing_mode" != test-ephemeral && "${cert,,}" == "${SIGNING_CERT_SHA256,,}" ]] || { rm -f "$OUTPUT"; echo "Unexpected signing certificate; release rejected." >&2; exit 1; }
  signing_mode=production-pinned
fi
printf 'version=5.0.1\nversion_code=30\nsigning_mode=%s\ncertificate_sha256=%s\napk_sha256=%s\nsource_commit=%s\n' "$signing_mode" "$cert" "$(sha256sum "$OUTPUT" | cut -d' ' -f1)" "${GITHUB_SHA:-local}" > "$(dirname "$OUTPUT")/BUILD-INFO.txt"
"$TOOLS/aapt2" dump badging "$OUTPUT" | sed -n '1,22p'

