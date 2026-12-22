#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/tmp/netg-sdk}}"
JAR="$SDK/platforms/android-35/android.jar"
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu/Recipe.java
VIEW=app/src/main/java/com/olgunteknoloji/netgoruntu/Viewport.java
TEST=tests/com/olgunteknoloji/netgoruntu/ComparisonRecipeTest.java
mkdir -p "$D/classes"
TIMING=app/src/main/java/com/olgunteknoloji/netgoruntu/PlaybackTiming.java
DETAIL=app/src/main/java/com/olgunteknoloji/netgoruntu/DetailMode.java
SOURCES=(tests/android/graphics/RectF.java "$SRC" app/src/main/java/com/olgunteknoloji/netgoruntu/Perspective.java "$VIEW" "$TIMING" "$DETAIL" app/src/main/java/com/olgunteknoloji/netgoruntu/TemporalFusion.java app/src/main/java/com/olgunteknoloji/netgoruntu/Restoration.java app/src/main/java/com/olgunteknoloji/netgoruntu/ComputeBackend.java app/src/main/java/com/olgunteknoloji/netgoruntu/TargetTrack.java app/src/main/java/com/olgunteknoloji/netgoruntu/SuperResolution.java "$TEST")
if [[ -f "$JAR" ]]; then CP="$JAR"; else CP="$D/classes"; SOURCES+=(tests/host-stubs/org/json/*.java); fi
if command -v javac >/dev/null; then javac -cp "$CP" -d "$D/classes" "${SOURCES[@]}"
elif [[ -n "${ECJ_JAR:-}" ]]; then java -jar "$ECJ_JAR" -1.8 -cp "$CP" -d "$D/classes" "${SOURCES[@]}"
else java -m jdk.compiler/com.sun.tools.javac.Main -cp "$CP" -d "$D/classes" "${SOURCES[@]}"; fi
FFMPEG="${FFMPEG:-ffmpeg}"; FFPROBE="${FFPROBE:-ffprobe}"
"$FFMPEG" -v error -y -f lavfi -i testsrc2=size=320x240:rate=10 -f lavfi -i sine=frequency=440:sample_rate=48000 -t 2 -c:v libx264 -pix_fmt yuv420p -c:a aac "$D/source.mp4"
source_hash="$(sha256sum "$D/source.mp4" | cut -d' ' -f1)"
for mode in normal slow; do
    graph="$(java -cp "$D/classes:$CP" com.olgunteknoloji.netgoruntu.ComparisonRecipeTest "$mode")"
    audio="atrim=start=0.000000:end=2.000000,asetpts=PTS-0.000000/TB"; if [[ "$mode" == slow ]]; then audio="$audio,atempo=0.5"; fi
    "$FFMPEG" -v error -y -filter_complex_threads 2 -i "$D/source.mp4" -filter_complex "$graph" -map '[comparison]' -fps_mode passthrough -c:v libx264 -bf 0 -preset veryfast -crf 18 -pix_fmt yuv420p -threads 3 -map 0:a:0 -af "$audio" -c:a aac -b:a 160k -map_metadata 0 -map_chapters -1 -use_editlist 0 -movflags +faststart "$D/$mode.mp4"
    "$FFPROBE" -v error -count_frames -show_streams -of json "$D/$mode.mp4" > "$D/$mode.json"
    "$FFMPEG" -v error -y -i "$D/$mode.mp4" -frames:v 1 -pix_fmt gray -f rawvideo "$D/$mode.gray"
    python3 - "$D/$mode.json" "$D/$mode.gray" "$mode" <<'CHECK'
import json,sys
from pathlib import Path
streams=json.loads(Path(sys.argv[1]).read_text())["streams"]
v=next(s for s in streams if s["codec_type"]=="video")
a=next(s for s in streams if s["codec_type"]=="audio")
w,h=v["width"],v["height"]
assert (w,h)==((360,240) if sys.argv[3]=="slow" else (640,240)),(w,h)
assert int(v["nb_read_frames"])==20 and v["codec_name"]=="h264",(v["nb_read_frames"],v["codec_name"],v["duration"])
assert a["codec_name"]=="aac"
duration=4 if sys.argv[3]=="slow" else 2
assert abs(float(v["duration"])-duration)<.3 and abs(float(a["duration"])-duration)<.3
pixels=Path(sys.argv[2]).read_bytes()
assert len(pixels)==w*h
half=w//2
diff=sum(abs(pixels[y*w+x]-pixels[y*w+half+x]) for y in range(h) for x in range(half))/(half*h)
assert diff>5,diff
print(f"PASS {sys.argv[3]}: {w}x{h}, all 20 frames, synchronized source/filtered halves, pixel difference {diff:.1f}, A/V durations checked")
CHECK
done
# CCTV/silent recordings must also preserve every frame.
graph="$(java -cp "$D/classes:$CP" com.olgunteknoloji.netgoruntu.ComparisonRecipeTest normal)"
"$FFMPEG" -v error -y -filter_complex_threads 2 -i "$D/source.mp4" -filter_complex "$graph" -map '[comparison]' -fps_mode passthrough -c:v libx264 -bf 0 -preset veryfast -crf 18 -pix_fmt yuv420p -threads 3 -an -use_editlist 0 -movflags +faststart "$D/silent.mp4"
"$FFPROBE" -v error -select_streams v:0 -count_frames -show_entries stream=nb_read_frames -of csv=p=0 "$D/silent.mp4" | grep -qx 20
echo "PASS silent comparison: all 20 frames."
# Save the actual zoomed/panned visible region as a single processed clip.
graph="$(java -cp "$D/classes:$CP" com.olgunteknoloji.netgoruntu.ComparisonRecipeTest zoom)"
"$FFMPEG" -v error -y -i "$D/source.mp4" -vf "$graph" -map 0:v:0 -an -fps_mode passthrough -c:v libx264 -bf 0 -preset veryfast -crf 16 -pix_fmt yuv420p -use_editlist 0 -movflags +faststart "$D/zoom.mp4"
"$FFPROBE" -v error -select_streams v:0 -count_frames -show_entries stream=width,height,nb_read_frames -of csv=p=0 "$D/zoom.mp4" | grep -qx '160,120,20'
echo "PASS: normalized zoom is preserved on orientation-size change; zoomed export crops the selected 160x120 region and retains 20 frames."
[[ "$(sha256sum "$D/source.mp4" | cut -d' ' -f1)" == "$source_hash" ]]
