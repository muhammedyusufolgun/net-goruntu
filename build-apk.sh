#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/tmp/netg-sdk}}"
TOOLS="${ANDROID_BUILD_TOOLS:-$SDK/build-tools/35.0.0}"
[[ -d "$TOOLS" ]] || TOOLS="$SDK/build-tools/android-15"
JAR="$SDK/platforms/android-35/android.jar"
OUTPUT="${1:-$PWD/Net-Goruntu.apk}"
rm -rf build/classes build/dex build/gen build/native
mkdir -p build/classes build/dex build/gen build/native/lib build/native/assets/licenses
rm -f build/classes.zip build/unsigned.apk build/aligned.apk build/resources.zip
"$TOOLS/aapt2" compile --dir app/src/main/res -o build/resources.zip
"$TOOLS/aapt2" link -I "$JAR" --manifest app/src/main/AndroidManifest.xml --java build/gen --version-code 28 --version-name 4.5.0 -o build/unsigned.apk build/resources.zip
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
if [[ -z "${SIGNING_KEYSTORE:-}" ]]; then
  SIGNING_KEYSTORE="$PWD/build/test-signing.jks"
  SIGNING_ALIAS="androiddebugkey"
  SIGNING_PASSWORD="android"
  if [[ ! -f "$SIGNING_KEYSTORE" ]]; then
    keytool -genkeypair -keystore "$SIGNING_KEYSTORE" -storepass "$SIGNING_PASSWORD" -keypass "$SIGNING_PASSWORD" -alias "$SIGNING_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Net Goruntu Test, O=Olgun, C=TR'
  fi
fi
: "${SIGNING_ALIAS:?Provide signing alias}" "${SIGNING_PASSWORD:?Provide signing password}"
"$TOOLS/apksigner" sign --v2-signing-enabled true --v3-signing-enabled true --ks "$SIGNING_KEYSTORE" --ks-key-alias "$SIGNING_ALIAS" --ks-pass "pass:$SIGNING_PASSWORD" --key-pass "pass:$SIGNING_PASSWORD" --out "$OUTPUT" build/aligned.apk
"$TOOLS/apksigner" verify --verbose --print-certs "$OUTPUT"
"$TOOLS/aapt2" dump badging "$OUTPUT" | sed -n '1,22p'

