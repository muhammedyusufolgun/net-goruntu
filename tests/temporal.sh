#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu
mkdir -p "$D/classes"
SOURCES=(tests/android/graphics/RectF.java tests/host-stubs/org/json/*.java tests/temporal-stubs/android/content/Context.java tests/temporal-stubs/android/content/pm/ApplicationInfo.java tests/temporal-stubs/com/olgunteknoloji/netgoruntu/EvidenceCase.java "$SRC/TemporalFusion.java" "$SRC/Restoration.java" "$SRC/ComputeBackend.java" "$SRC/TargetTrack.java" "$SRC/SuperResolution.java" "$SRC/TemporalMatroska.java" "$SRC/Recipe.java" "$SRC/Perspective.java" "$SRC/DetailMode.java" "$SRC/PlaybackTiming.java" "$SRC/FfEngine.java" tests/com/olgunteknoloji/netgoruntu/TemporalTest.java tests/com/olgunteknoloji/netgoruntu/SRTest.java)
if command -v javac >/dev/null; then javac -d "$D/classes" "${SOURCES[@]}"
else java -m jdk.compiler/com.sun.tools.javac.Main -d "$D/classes" "${SOURCES[@]}"; fi
java -cp "$D/classes" com.olgunteknoloji.netgoruntu.SRTest
FF="$(command -v "${FFMPEG:-ffmpeg}")"; FP="$(command -v "${FFPROBE:-ffprobe}")"
if ! java -cp "$D/classes" com.olgunteknoloji.netgoruntu.TemporalTest "$D" "$FF" "$FP"; then cat "$D/engine.log" 2>/dev/null || true; exit 1; fi
source_hash="$(sha256sum "$D/source.mkv" | cut -d' ' -f1)"
"$FF" -v error -y -i "$D/source.mkv" -f lavfi -i sine=frequency=440:sample_rate=48000 -t 1.2 -map 0:v:0 -map 1:a:0 -c:v copy -c:a pcm_s16le "$D/source-audio.mkv"
if ! java -cp "$D/classes" com.olgunteknoloji.netgoruntu.TemporalTest "$D" "$FF" "$FP" audio; then cat "$D/engine.log"; exit 1; fi
[[ "$(sha256sum "$D/source.mkv" | cut -d' ' -f1)" == "$source_hash" ]]
python3 - "$D" "$FP" <<'PY'
import pathlib,sys,subprocess,json
d=pathlib.Path(sys.argv[1]);fp=sys.argv[2]
def probe(p):
    return json.loads(subprocess.check_output([fp,'-v','error','-select_streams','v:0','-show_frames','-show_streams','-of','json',str(p)]))
src=probe(d/'source.mkv'); ts=[float(f['pts_time']) for f in src['frames']]
assert len(ts)==12
for name in ['processed','compare','slow','audio','deint','sr','srcompare','wide','tracked','trackedcompare','trackedreference','trackedlost','trackedrestored']:
    p=probe(d/(name+'.mp4')); frames=p['frames']; v=p['streams'][0]
    assert len(frames)==12 and v['codec_name']=='h264', (name,len(frames))
    assert (v['width'],v['height'])==((280,88) if name=="srcompare" else (140,88) if name=="sr" else (140,44) if name in ("compare","deint","trackedcompare") else (70,44)),(name,v['width'],v['height'])
    desired=[i*.1 for i in range(12)] if name=='slow' else ts
    actual=[float(f['pts_time']) for f in frames]
    assert max(abs(a-b) for a,b in zip(actual,desired))<.001,(name,actual,desired)
    assert len((d/(name+'.tsv')).read_text().splitlines())==13
    print(f'PASS {name}: all 12 frames, timestamps within 1 ms, per-frame fusion log.')
assert (d/'preview.png').stat().st_size>0
streams=json.loads(subprocess.check_output([fp,'-v','error','-show_streams','-of','json',str(d/'audio.mp4')]))['streams']
a=next(s for s in streams if s['codec_type']=='audio')
v=next(s for s in streams if s['codec_type']=='video')
assert a['codec_name']=='aac' and abs(float(a['duration'])-float(v['duration']))<.12,(a['duration'],v['duration'])
print('PASS source audio retained with duration agreement.')
PY
