#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/tmp/netg-sdk}}"
JAR="$SDK/platforms/android-35/android.jar"
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu
mkdir -p "$D/classes"
SOURCES=(tests/android/graphics/RectF.java tests/android/graphics/Bitmap.java "$SRC/Recipe.java" "$SRC/PlaybackTiming.java" "$SRC/DetailMode.java" "$SRC/AutoTune.java" "$SRC/FrameFilters.java" tests/com/olgunteknoloji/netgoruntu/TextPlateRecipeTest.java)
if [[ -f "$JAR" ]]; then CP="$JAR"; else CP="$D/classes"; SOURCES+=(tests/host-stubs/org/json/*.java); fi
if command -v javac >/dev/null; then javac -cp "$CP" -d "$D/classes" "${SOURCES[@]}"
elif [[ -n "${ECJ_JAR:-}" ]]; then java -jar "$ECJ_JAR" -1.8 -cp "$CP" -d "$D/classes" "${SOURCES[@]}"
else java -m jdk.compiler/com.sun.tools.javac.Main -cp "$CP" -d "$D/classes" "${SOURCES[@]}"; fi
FFMPEG="${FFMPEG:-ffmpeg}"; FFPROBE="${FFPROBE:-ffprobe}"
python3 - "$D" <<'PY'
import pathlib,sys
d=pathlib.Path(sys.argv[1]); w,h=160,80
# Synthetic plate glyph shapes, not a real vehicle or identifier. Strong background
# range is intentionally much wider than the low-contrast text region.
glyphs=["01110 10001 10001 11111 10001 10001 10001","010 110 010 010 010 010 111","11110 10001 10001 11110 10001 10001 11110","01110 10001 00001 00010 00100 01000 11111","01110 10001 10001 01110 10001 10001 01110"]
truth=[0]*(96*32)
x=7
for glyph in glyphs:
 rows=glyph.split()
 for j,row in enumerate(rows):
  for i,v in enumerate(row):
   if v=="1":
    for dy in range(3):
     for dx in range(3): truth[(5+j*3+dy)*96+x+i*3+dx]=1
 x+=len(rows[0])*3+3
def value(x,y):
 if 32<=x<128 and 24<=y<56: return 158-42*truth[(y-24)*96+x-32]
 return 15 if x<32 else 235
# Five-tap horizontal blur; limited range, deterministic, no ground-truth text provided to filters.
data=bytes(round(sum(a*value(max(0,min(w-1,x+o)),y) for o,a in zip(range(-2,3),[1,2,3,2,1]))/9) for y in range(h) for x in range(w))
(d/"source.pgm").write_bytes(f"P5\n{w} {h}\n255\n".encode()+data)
(d/"truth.bin").write_bytes(bytes(truth))
PY
source_hash="$(sha256sum "$D/source.pgm" | cut -d' ' -f1)"
graph(){ java -cp "$D/classes:$CP" com.olgunteknoloji.netgoruntu.TextPlateRecipeTest "$1"; }
for mode in raw text horizontal vertical both; do
  "$FFMPEG" -v error -y -filter_threads 2 -i "$D/source.pgm" -vf "$(graph "$mode")" -frames:v 1 -pix_fmt gray -f rawvideo "$D/$mode.gray"
done
python3 - "$D" <<'PY'
import pathlib,sys
d=pathlib.Path(sys.argv[1]); t=(d/"truth.bin").read_bytes()
def contrast(p):
 a=[v for v,m in zip(p,t) if m==1];b=[v for v,m in zip(p,t) if m==0]
 return sum(b)/len(b)-sum(a)/len(a)
raw=(d/"raw.gray").read_bytes(); assert len(raw)==len(t)
baseline=contrast(raw)
for mode in ("text","horizontal","vertical","both"):
 out=(d/(mode+".gray")).read_bytes(); assert len(out)==len(t),(mode,len(out),len(t))
 gain=contrast(out); assert gain>baseline*1.3,(mode,gain,baseline)
 print(f"PASS {mode}: synthetic glyph foreground/background contrast {baseline:.1f} -> {gain:.1f} (not a plate-recognition accuracy test).")
PY
"$FFMPEG" -v error -y -loop 1 -framerate 10 -i "$D/source.pgm" -frames:v 20 -c:v libx264 -bf 0 -pix_fmt yuv420p -use_editlist 0 "$D/source.mp4"
"$FFMPEG" -v error -y -filter_threads 2 -i "$D/source.mp4" -vf "$(graph video)" -fps_mode passthrough -an -c:v libx264 -bf 0 -pix_fmt yuv420p -use_editlist 0 "$D/output.mp4"
"$FFPROBE" -v error -select_streams v:0 -count_frames -show_entries stream=width,height,nb_read_frames -of csv=p=0 "$D/output.mp4" | tee /dev/stderr | grep -qx '96,32,20'
"$FFMPEG" -v error -y -filter_complex_threads 2 -i "$D/source.mp4" -filter_complex "$(graph compare)" -map '[comparison]' -fps_mode passthrough -an -c:v libx264 -bf 0 -pix_fmt yuv420p -use_editlist 0 "$D/compare.mp4"
"$FFPROBE" -v error -select_streams v:0 -count_frames -show_entries stream=width,height,nb_read_frames -of csv=p=0 "$D/compare.mp4" | tee /dev/stderr | grep -qx '192,32,20'
[[ "$(sha256sum "$D/source.pgm" | cut -d' ' -f1)" == "$source_hash" ]]
echo 'PASS text/plate preview, cropped MP4, source/processed comparison, all 20 frames and unchanged source hash.'
