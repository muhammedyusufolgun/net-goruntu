#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)";trap 'rm -rf "$D"' EXIT
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu
if command -v javac >/dev/null;then javac -d "$D" "$SRC/LinkSource.java" "$SRC/YoutubeLink.java" tests/com/olgunteknoloji/netgoruntu/LinkSourceTest.java tests/com/olgunteknoloji/netgoruntu/YoutubeLinkTest.java
else java -m jdk.compiler/com.sun.tools.javac.Main -d "$D" "$SRC/LinkSource.java" "$SRC/YoutubeLink.java" tests/com/olgunteknoloji/netgoruntu/LinkSourceTest.java tests/com/olgunteknoloji/netgoruntu/YoutubeLinkTest.java;fi
java -cp "$D" com.olgunteknoloji.netgoruntu.YoutubeLinkTest
ffmpeg -v error -y -f lavfi -i testsrc2=size=480x270:rate=15 -frames:v 30 -c:v libx264 -pix_fmt yuv420p "$D/source.mp4"
keytool -genkeypair -alias fixture -keyalg RSA -keysize 2048 -validity 2 -storetype PKCS12 -keystore "$D/fixture.p12" -storepass fixturepass -keypass fixturepass -dname 'CN=127.0.0.1' -ext SAN=IP:127.0.0.1 >/dev/null 2>&1
java -cp "$D" com.olgunteknoloji.netgoruntu.LinkSourceTest "$D/source.mp4" "$D/download.mp4" "$D/fixture.p12"
cmp "$D/source.mp4" "$D/download.mp4"
ffmpeg -v error -y -i "$D/download.mp4" -vf 'unsharp=5:5:0.8:5:5:0' -c:v libx264 -pix_fmt yuv420p "$D/edited.mp4"
ffprobe -v error -select_streams v:0 -count_frames -show_entries stream=codec_name,width,height,nb_read_frames -of csv=p=0 "$D/edited.mp4" | grep -Fx h264,480,270,30
echo 'PASS acquired video decodes, filters and exports standard H.264 MP4 with all 30 frames.'
