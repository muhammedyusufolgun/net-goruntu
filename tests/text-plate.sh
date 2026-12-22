#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/tmp/netg-sdk}}"
JAR="$SDK/platforms/android-35/android.jar"
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu
mkdir -p "$D/classes"
SOURCES=(tests/android/graphics/RectF.java tests/android/graphics/Bitmap.java "$SRC/Recipe.java" "$SRC/Perspective.java" "$SRC/TemporalFusion.java" "$SRC/Restoration.java" "$SRC/ComputeBackend.java" "$SRC/TargetTrack.java" "$SRC/SuperResolution.java" "$SRC/PlaybackTiming.java" "$SRC/DetailMode.java" "$SRC/AutoTune.java" "$SRC/AnalysisPreset.java" "$SRC/FrameFilters.java" tests/com/olgunteknoloji/netgoruntu/TextPlateRecipeTest.java tests/com/olgunteknoloji/netgoruntu/AnalysisPresetTest.java)
if [[ -f "$JAR" ]]; then CP="$JAR"; else CP="$D/classes"; SOURCES+=(tests/host-stubs/org/json/*.java); fi
if command -v javac >/dev/null; then javac -cp "$CP" -d "$D/classes" "${SOURCES[@]}"
elif [[ -n "${ECJ_JAR:-}" ]]; then java -jar "$ECJ_JAR" -1.8 -cp "$CP" -d "$D/classes" "${SOURCES[@]}"
else java -m jdk.compiler/com.sun.tools.javac.Main -cp "$CP" -d "$D/classes" "${SOURCES[@]}"; fi
java -cp "$D/classes:$CP" com.olgunteknoloji.netgoruntu.AnalysisPresetTest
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
graph(){ java -cp "$D/classes:$CP" com.olgunteknoloji.netgoruntu.TextPlateRecipeTest "$1" "$D/source.pgm"; }
for mode in raw text horizontal vertical both horizontal5 horizontal7 all all5; do
  "$FFMPEG" -v error -y -filter_threads 2 -i "$D/source.pgm" -vf "$(graph "$mode")" -frames:v 1 -pix_fmt gray -f rawvideo "$D/$mode.gray"
done
# Narrow ROI regression: a constant field cannot legitimately acquire black tiles.
# Exercise horizontal/vertical/square kernels and single/multi-thread scheduling.
for mode in tileH tileV tileBoth tileMask; do graph "$mode" > "$D/$mode.graph"; done
python3 - "$D" "$FFMPEG" <<'PYTEST'
import pathlib,sys,subprocess
d=pathlib.Path(sys.argv[1]); ff=sys.argv[2]
def render(w,h,mode,threads):
    pgm=d/"tile.pgm"; pgm.write_bytes(f"P5\n{w} {h}\n255\n".encode()+bytes([128])*(w*h))
    graph=(d/(mode+".graph")).read_text().strip()
    output=subprocess.check_output([ff,"-v","error","-filter_threads",str(threads),"-i",str(pgm),"-vf",graph,"-frames:v","1","-pix_fmt","gray","-f","rawvideo","-threads","1","pipe:1"])
    assert len(output)==w*h,(w,h,mode,threads,len(output))
    return output
for w,h in [(8,8),(12,18),(18,18),(24,24),(30,30),(44,44),(58,58),(32,48),(96,32),(122,74)]:
    for mode in ["tileH","tileV","tileBoth"]:
        for threads in [1,4,16]:
            a=render(w,h,mode,threads)
            assert min(a)>=120 and max(a)<=136,(mode,w,h,threads,min(a),max(a))
a=render(58,58,"tileMask",1)
assert min(a)<=5 and max(a)>=120,"Explicit presentation masking must still work"
print("PASS 90 small/narrow ROI runs: no black tiles, constant-field preservation, explicit mask isolation.")
PYTEST
for mode in detail auto; do
  "$FFMPEG" -v error -y -filter_threads 1 -i "$D/source.pgm" -vf "$(graph "$mode")" -frames:v 1 -pix_fmt gray -f rawvideo "$D/$mode.gray"
done
# Regression for the screenshot's previous all-buttons-on chain (no forced deinterlace here).
"$FFMPEG" -v error -y -filter_threads 2 -i "$D/source.pgm" -vf "crop=96:32:32:24,format=yuv444p,hqdn3d=1.642857:2.705882:0.000001:0.000001,normalize=smoothing=0:independence=0:strength=1,format=yuv444p,eq=brightness=0.01:contrast=1.283:gamma=1.141,unsharp=7:7:0.728:7:7:0,convolution=0m=0 -1 0 -1 12 -1 0 -1 0:0rdiv=0.125,convolution=0m=-1 -1 8 -1 -1:0rdiv=0.25:0mode=row,convolution=0m=-1 -1 8 -1 -1:0rdiv=0.25:0mode=column,cas=strength=0.637:planes=1,unsharp=3:3:0.637:3:3:0" -frames:v 1 -pix_fmt gray -f rawvideo "$D/oldall.gray"
python3 - "$D" <<'PY'
import pathlib,sys,math
d=pathlib.Path(sys.argv[1]); t=(d/"truth.bin").read_bytes()
def contrast(p):
 a=[v for v,m in zip(p,t) if m==1];b=[v for v,m in zip(p,t) if m==0]
 return sum(b)/len(b)-sum(a)/len(a)
raw=(d/"raw.gray").read_bytes(); assert len(raw)==len(t)
baseline=contrast(raw)
for mode in ("detail","auto"):
    out=(d/(mode+".gray")).read_bytes()
    assert len(out)==len(t) and contrast(out)>baseline*1.03,(mode,contrast(out),baseline)
    print(f"PASS {mode} independent detail: synthetic contrast {baseline:.1f} -> {contrast(out):.1f}")
for mode in ("text","horizontal","vertical","both","horizontal5","horizontal7","all","all5"):
 out=(d/(mode+".gray")).read_bytes(); assert len(out)==len(t),(mode,len(out),len(t))
 gain=contrast(out); assert gain>baseline*1.3,(mode,gain,baseline)
 print(f"PASS {mode}: synthetic glyph foreground/background contrast {baseline:.1f} -> {gain:.1f} (not a plate-recognition accuracy test).")
def correlation(p):
    mean=sum(p)/len(p); tm=sum(t)/len(t); cov=sum((mean-v)*(m-tm) for v,m in zip(p,t))
    den=math.sqrt(sum((v-mean)**2 for v in p)*sum((m-tm)**2 for m in t))
    return cov/den
old=(d/"oldall.gray").read_bytes(); new=(d/"all.gray").read_bytes()
print("Stroke-shape correlation raw/old-all/new-all:",round(correlation(raw),4),round(correlation(old),4),round(correlation(new),4))
def saturated(p): return sum(v<=2 or v>=253 for v in p)/len(p)
print("Clipped samples previous/new:",round(saturated(old),4),round(saturated(new),4))
assert saturated(new)<saturated(old), (saturated(old),saturated(new))
assert correlation(new)>=correlation(raw)-.005, (correlation(new),correlation(raw))
assert correlation((d/"horizontal5.gray").read_bytes())>=correlation(raw)-.005, (correlation((d/"horizontal5.gray").read_bytes()),correlation(raw))
PY
"$FFMPEG" -v error -y -loop 1 -framerate 10 -i "$D/source.pgm" -frames:v 20 -c:v libx264 -bf 0 -pix_fmt yuv420p -use_editlist 0 "$D/source.mp4"
"$FFMPEG" -v error -y -filter_threads 2 -i "$D/source.mp4" -vf "$(graph allvideo)" -fps_mode passthrough -an -c:v libx264 -bf 0 -pix_fmt yuv420p -use_editlist 0 "$D/output.mp4"
"$FFPROBE" -v error -select_streams v:0 -count_frames -show_entries stream=width,height,nb_read_frames -of csv=p=0 "$D/output.mp4" | tee /dev/stderr | grep -qx '96,32,20'
"$FFMPEG" -v error -y -filter_complex_threads 2 -i "$D/source.mp4" -filter_complex "$(graph compare)" -map '[comparison]' -fps_mode passthrough -an -c:v libx264 -bf 0 -pix_fmt yuv420p -use_editlist 0 "$D/compare.mp4"
"$FFPROBE" -v error -select_streams v:0 -count_frames -show_entries stream=width,height,nb_read_frames -of csv=p=0 "$D/compare.mp4" | tee /dev/stderr | grep -qx '192,32,20'
mkdir "$D/range"
"$FFMPEG" -v error -y -filter_threads 2 -i "$D/source.mp4" -map 0:v:0 -an -vf "select=between(n\\,4\\,14),crop=96:32:32:24" -frames:v 11 -fps_mode passthrough -c:v png -pix_fmt rgb24 -threads 1 -start_number 0 -f image2 "$D/range/frame-%03d.png"
test "$(find "$D/range" -name 'frame-*.png' | wc -l)" -eq 11
"$FFMPEG" -v error -i "$D/source.mp4" -vf "bwdif=mode=send_frame:parity=auto:deint=interlaced" -fps_mode passthrough -f framemd5 "$D/deint.md5"
"$FFMPEG" -v error -i "$D/source.mp4" -fps_mode passthrough -f framemd5 "$D/raw.md5"
python3 - "$D" <<'PY'
import pathlib,sys
d=pathlib.Path(sys.argv[1])
def ids(name): return [l.split(",")[-1].strip() for l in (d/name).read_text().splitlines() if not l.startswith("#")]
assert ids("raw.md5")==ids("deint.md5")
print("PASS progressive input unchanged by deinterlace; one-pass frame search retains exact count.")
PY
[[ "$(sha256sum "$D/source.pgm" | cut -d' ' -f1)" == "$source_hash" ]]
echo 'PASS text/plate preview, cropped MP4, source/processed comparison, all 20 frames and unchanged source hash.'
