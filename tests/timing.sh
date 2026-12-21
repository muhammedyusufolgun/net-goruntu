#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
SRC=app/src/main/java/com/olgunteknoloji/netgoruntu/PlaybackTiming.java
TEST=tests/com/olgunteknoloji/netgoruntu/PlaybackTimingTest.java
mkdir -p "$D/classes"
if command -v javac >/dev/null; then javac -d "$D/classes" "$SRC" "$TEST"
elif [[ -n "${ECJ_JAR:-}" ]]; then java -jar "$ECJ_JAR" -1.8 -d "$D/classes" "$SRC" "$TEST"
else java -m jdk.compiler/com.sun.tools.javac.Main -d "$D/classes" "$SRC" "$TEST"; fi
java -cp "$D/classes" com.olgunteknoloji.netgoruntu.PlaybackTimingTest > "$D/settings.tsv"
python3 - "$D" <<'PY'
import hashlib,json,os,pathlib,subprocess,sys
d=pathlib.Path(sys.argv[1]); ff=os.environ.get("FFMPEG","ffmpeg"); fp=os.environ.get("FFPROBE","ffprobe")
def run(args): return subprocess.check_output(args,stderr=subprocess.STDOUT)
src=d/"source.mp4"; out=d/"output.mp4"
run([ff,"-v","error","-y","-f","lavfi","-i","testsrc2=size=96x64:rate=10","-f","lavfi","-i","sine=frequency=440:sample_rate=48000","-t","2","-c:v","libx264","-pix_fmt","yuv420p","-c:a","aac",str(src)])
source_hash=hashlib.sha256(src.read_bytes()).hexdigest()
def frames(p):
    return [s.split(",")[-1].strip() for s in run([ff,"-v","error","-i",str(p),"-map","0:v:0","-fps_mode","passthrough","-f","framemd5","-"]).decode().splitlines() if s and not s.startswith("#")]
original=frames(src);assert len(original)==20
for row in (d/"settings.tsv").read_text().splitlines():
    base,speed,graph,video,audio=row.split("\t")
    base=int(base);speed=float(speed);expected=20/((base or 10)*speed)
    run([ff,"-v","error","-y","-i",str(src),"-map","0:v:0","-vf",graph,*video.split("|"),"-c:v","libx264","-bf","0","-preset","ultrafast","-crf","0","-pix_fmt","yuv420p","-threads","2","-map","0:a:0","-af",audio,"-c:a","aac","-use_editlist","0",str(out)])
    streams=json.loads(run([fp,"-v","error","-count_frames","-show_streams","-of","json",str(out)]))["streams"]
    v=next(s for s in streams if s["codec_type"]=="video");a=next(s for s in streams if s["codec_type"]=="audio")
    assert int(v["nb_read_frames"])==20,(base,speed,v["nb_read_frames"])
    assert frames(out)==original,(base,speed,"source frame sequence changed")
    assert abs(float(v["duration"])-expected)<.12,(base,speed,v["duration"],expected)
    assert abs(float(a["duration"])-expected)<max(.20,expected*.12),(base,speed,a["duration"],expected)
    print(f"PASS rate={base or 'source'}, speed={speed:.2f}: all 20 original frames in order; video {float(v['duration']):.3f}s / audio {float(a['duration']):.3f}s",flush=True)
assert hashlib.sha256(src.read_bytes()).hexdigest()==source_hash
print("PASS: all 48 timing combinations, exact original-frame sequence and source hash.")
PY
