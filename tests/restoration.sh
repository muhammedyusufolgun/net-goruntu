#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu
mkdir -p "$D/classes"
SOURCES=(tests/android/graphics/RectF.java tests/host-stubs/org/json/*.java tests/temporal-stubs/android/content/Context.java tests/temporal-stubs/android/content/pm/ApplicationInfo.java tests/temporal-stubs/com/olgunteknoloji/netgoruntu/EvidenceCase.java "$SRC/TemporalFusion.java" "$SRC/Restoration.java" "$SRC/ComputeBackend.java" "$SRC/TargetTrack.java" "$SRC/SuperResolution.java" "$SRC/TemporalMatroska.java" "$SRC/Recipe.java" "$SRC/Perspective.java" "$SRC/DetailMode.java" "$SRC/PlaybackTiming.java" "$SRC/FfEngine.java" tests/com/olgunteknoloji/netgoruntu/RestorationTest.java tests/com/olgunteknoloji/netgoruntu/FastSeekTest.java)
if command -v javac >/dev/null; then javac -d "$D/classes" "${SOURCES[@]}"
else java -m jdk.compiler/com.sun.tools.javac.Main -d "$D/classes" "${SOURCES[@]}"; fi
FF="$(command -v "${FFMPEG:-ffmpeg}")"; FP="$(command -v "${FFPROBE:-ffprobe}")"
if ! java -cp "$D/classes" com.olgunteknoloji.netgoruntu.RestorationTest "$D" "$FF" "$FP"; then cat "$D/restore.log" 2>/dev/null || true; exit 1; fi
mkdir -p "$D/fast-seek"
"$FF" -hide_banner -loglevel error -y -f lavfi -i testsrc2=size=320x180:rate=15 -frames:v 240 -c:v libx264 -g 30 -bf 3 -pix_fmt yuv420p -threads 2 "$D/fast-seek/long.mp4"
if ! java -cp "$D/classes" com.olgunteknoloji.netgoruntu.FastSeekTest "$D/fast-seek" "$FF" "$FP"; then cat "$D/fast-seek/seek.log" 2>/dev/null || true; exit 1; fi
python3 - "$D" "$FP" <<'PY'
import json,pathlib,subprocess,sys
d=pathlib.Path(sys.argv[1]);fp=sys.argv[2]
for name in ['wiener','rl','auto','wiener-compare','rl-compare','auto-compare','auto-multiframe','auto-multiframe-compare','strict','strict-compare']:
    p=json.loads(subprocess.check_output([fp,'-v','error','-select_streams','v:0','-show_streams','-show_frames','-of','json',str(d/(name+'.mp4'))]))
    assert len(p['frames'])==12
    assert max(abs(float(f['pts_time'])-i*.1) for i,f in enumerate(p['frames']))<.001
    v=p['streams'][0]
    scale=2 if 'multiframe' in name else 1
    assert v['codec_name']=='h264' and (v['width'],v['height'])==(112*scale*(2 if 'compare' in name else 1),56*scale),(name,v['width'],v['height'])
    print('PASS',name,'12 indexed frames, geometry and MP4 timestamps')
for name in ['large-rl','large-rl-compare']:
    p=json.loads(subprocess.check_output([fp,'-v','error','-select_streams','v:0','-show_streams','-show_frames','-of','json',str(d/(name+'.mp4'))]))
    v=p['streams'][0]
    assert len(p['frames'])==3 and v['codec_name']=='h264' and (v['width'],v['height'])==(960*(2 if 'compare' in name else 1),540),name
    print('PASS',name,'unchanged 2x geometry / all 3 source frames / H.264')
for name,ww in [('local',168),('local-compare',336),('tracked-local',336)]:
    p=json.loads(subprocess.check_output([fp,'-v','error','-select_streams','v:0','-show_streams','-show_frames','-of','json',str(d/(name+'.mp4'))]))
    v=p['streams'][0]
    assert len(p['frames'])==4 and (v['width'],v['height'])==(ww,132) and v['codec_name']=='h264',name
    assert max(abs(float(f['pts_time'])-i*.1) for i,f in enumerate(p['frames']))<.001
    print('PASS',name,'4 source frames, cropped 2x dimensions and timing')
for a,b in [('auto','strict'),('auto-compare','strict-compare')]:
    def frames(name):
        return subprocess.check_output(['ffmpeg','-v','error','-i',str(d/(name+'.mp4')),'-map','0:v:0','-f','rawvideo','-pix_fmt','yuv420p','-'])
    assert frames(a)==frames(b),(a,b)
    print('PASS',a,b,'decoded frames bit identical')
PY
