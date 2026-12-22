#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu
mkdir -p "$D/classes"
SOURCES=(tests/android/graphics/RectF.java tests/android/graphics/Bitmap.java tests/host-stubs/org/json/*.java "$SRC/TemporalFusion.java" "$SRC/Restoration.java" "$SRC/ComputeBackend.java" "$SRC/TargetTrack.java" "$SRC/SuperResolution.java" "$SRC/Recipe.java" "$SRC/Perspective.java" "$SRC/DetailMode.java" "$SRC/AutoTune.java" "$SRC/FrameFilters.java" "$SRC/PlaybackTiming.java" "$SRC/SourceAnalysis.java" "$SRC/PlateSearch.java" "$SRC/FrameRanking.java" tests/com/olgunteknoloji/netgoruntu/FrameRankingTest.java tests/com/olgunteknoloji/netgoruntu/UpgradeTest.java)
if command -v javac >/dev/null; then javac -d "$D/classes" "${SOURCES[@]}"
else java -m jdk.compiler/com.sun.tools.javac.Main -d "$D/classes" "${SOURCES[@]}"; fi
java -cp "$D/classes" com.olgunteknoloji.netgoruntu.UpgradeTest
java -cp "$D/classes" com.olgunteknoloji.netgoruntu.FrameRankingTest
FF="${FFMPEG:-ffmpeg}"; FP="${FFPROBE:-ffprobe}"
"$FF" -v error -y -f lavfi -i testsrc2=size=160x80:rate=10 -frames:v 20 -c:v libx264 -pix_fmt yuv420p "$D/in.mp4"
hash="$(sha256sum "$D/in.mp4")"
for mode in perspective compare; do
  graph="$(java -cp "$D/classes" com.olgunteknoloji.netgoruntu.UpgradeTest "$mode")"
  if [[ "$mode" == compare ]]; then
    "$FF" -v error -y -filter_complex_threads 1 -i "$D/in.mp4" -filter_complex "$graph" -map '[comparison]' -c:v libx264 -pix_fmt yuv420p "$D/out.mp4"
    want=256,64,20
  else
    "$FF" -v error -y -filter_threads 1 -i "$D/in.mp4" -vf "$graph" -c:v libx264 -pix_fmt yuv420p "$D/out.mp4"
    want=128,64,20
  fi
  "$FP" -v error -select_streams v:0 -count_frames -show_entries stream=width,height,nb_read_frames -of csv=p=0 "$D/out.mp4" | grep -Fx "$want"
done
[[ "$(sha256sum "$D/in.mp4")" == "$hash" ]]
echo 'PASS fixed perspective and independent original comparison with all frames and unchanged source.'

