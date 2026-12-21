#!/usr/bin/env bash
set -euo pipefail
D="$(mktemp -d)"; trap 'rm -rf "$D"' EXIT
FFMPEG="${FFMPEG:-ffmpeg}"; FFPROBE="${FFPROBE:-ffprobe}"
"$FFMPEG" -v error -y -f lavfi -i testsrc2=size=320x240:rate=10 -f lavfi -i sine=frequency=440:sample_rate=48000 -t 2 -c:v libx264 -pix_fmt yuv420p -c:a aac "$D/source.mp4"
original="$(sha256sum "$D/source.mp4" | cut -d' ' -f1)"
"$FFPROBE" -v warning -select_streams v:0 -show_frames -show_entries frame=key_frame,best_effort_timestamp_time,pts_time,pkt_dts_time,pkt_pos,pict_type -of compact=p=0:nk=0 "$D/source.mp4" > "$D/frames.txt"
[[ "$(grep -c 'key_frame=' "$D/frames.txt")" == 20 ]]
"$FFMPEG" -v error -y -threads 3 -fflags +genpts -i "$D/source.mp4" -map 0:v:0 -an -vf 'select=eq(n\,5)' -frames:v 1 -fps_mode passthrough -c:v png -pix_fmt rgb24 -threads 1 -f image2 -update 1 "$D/original.png"
"$FFMPEG" -v error -y -threads 3 -fflags +genpts -i "$D/source.mp4" -map 0:v:0 -an -vf 'bwdif=mode=send_frame:parity=auto:deint=all,eq=brightness=0.030000:contrast=1.200000:gamma=1.200000,normalize=smoothing=0:independence=0:strength=1,hqdn3d=1.120000:0.750000:0:0,unsharp=5:5:1.300000:5:5:0,format=gray,drawbox=x=iw*0.100000:y=ih*0.100000:w=max(1\,iw*0.200000):h=max(1\,ih*0.200000):color=black:t=fill,crop=w=max(2\,trunc(iw*0.800000/2)*2):h=max(2\,trunc(ih*0.800000/2)*2):x=trunc(iw*0.100000/2)*2:y=trunc(ih*0.100000/2)*2,transpose=clock,select=eq(n\,5)' -frames:v 1 -fps_mode passthrough -c:v png -pix_fmt rgb24 -threads 1 -f image2 -update 1 "$D/derived.png"
"$FFMPEG" -v error -y -threads 3 -fflags +genpts -i "$D/source.mp4" -map 0:v:0 -vf 'eq=brightness=0.030000:contrast=1.200000:gamma=1.200000,scale=w=min(1920\,iw):h=min(1080\,ih):force_original_aspect_ratio=decrease:force_divisible_by=2,pad=ceil(iw/2)*2:ceil(ih/2)*2,trim=start_frame=2:end_frame=12,setpts=PTS-STARTPTS' -fps_mode passthrough -c:v libx264 -bf 0 -preset veryfast -crf 18 -pix_fmt yuv420p -threads 3 -map '0:a:0?' -af 'atrim=start=0.200000:end=1.200000,asetpts=PTS-0.200000/TB' -c:a aac -b:a 160k -map_metadata 0 -map_chapters -1 -use_editlist 0 -movflags +faststart -f mp4 "$D/processed.mp4"
[[ "$(sha256sum "$D/source.mp4" | cut -d' ' -f1)" == "$original" ]]
[[ -s "$D/original.png" && -s "$D/derived.png" && -s "$D/processed.mp4" ]]
"$FFPROBE" -v error -select_streams v:0 -count_frames -show_entries stream=codec_name,nb_read_frames -of csv=p=0 "$D/processed.mp4" | grep -E '^h264,10([,[:space:]]|$)'
# Live preview from the cached original, with multiple filters applied at once.
"$FFMPEG" -v error -y -f image2 -i "$D/original.png" -map 0:v:0 -an -vf 'eq=brightness=0.050000:contrast=1.180000:gamma=1.100000,hqdn3d=1.120000:0.750000:0:0,unsharp=5:5:1.300000:5:5:0' -frames:v 1 -c:v png -pix_fmt rgb24 -threads 1 -f image2 -update 1 "$D/live.png"
test -s "$D/live.png"
! cmp -s "$D/original.png" "$D/live.png"
# Filtered playback/export: preserve all decoded frames, adjust video and audio tempo.
"$FFMPEG" -v error -y -threads 3 -fflags +genpts -i "$D/source.mp4" -map 0:v:0 -vf 'eq=brightness=0.050000:contrast=1.180000:gamma=1.100000,hqdn3d=1.120000:0.750000:0:0,unsharp=5:5:1.300000:5:5:0,pad=ceil(iw/2)*2:ceil(ih/2)*2,trim=start_frame=0:end_frame=20,setpts=(PTS-STARTPTS)/0.500000' -fps_mode passthrough -c:v libx264 -bf 0 -preset veryfast -crf 18 -pix_fmt yuv420p -threads 3 -map '0:a:0?' -af 'atrim=start=0.000000:end=2.000000,asetpts=PTS-0.000000/TB,atempo=0.500000' -c:a aac -b:a 160k -use_editlist 0 -movflags +faststart -f mp4 "$D/slow.mp4"
"$FFPROBE" -v error -count_frames -show_streams -of json "$D/slow.mp4" > "$D/slow.json"
python3 - "$D/slow.json" <<'CHECK'
import json,sys
streams=json.load(open(sys.argv[1]))["streams"]
v=next(s for s in streams if s["codec_type"]=="video")
a=next(s for s in streams if s["codec_type"]=="audio")
assert v["codec_name"]=="h264" and int(v["nb_read_frames"])==20
assert a["codec_name"]=="aac"
assert 3.7<float(v["duration"])<4.3 and 3.7<float(a["duration"])<4.3
assert abs(float(v["duration"])-float(a["duration"]))<0.25
print("PASS: live PNG preview, multi-filter MP4, all 20 frames, half speed video/audio.")
CHECK
[[ "$(sha256sum "$D/source.mp4" | cut -d' ' -f1)" == "$original" ]]
# Exercise common input families with generated sources (host FFmpeg, not Android runtime).
"$FFMPEG" -v error -y -i "$D/source.mp4" -an -c:v copy "$D/test.mkv"
"$FFMPEG" -v error -y -i "$D/source.mp4" -an -c:v copy -bsf:v h264_mp4toannexb -f h264 "$D/test.264"
"$FFMPEG" -v error -y -i "$D/source.mp4" -an -c:v mpeg4 "$D/test.avi"
"$FFMPEG" -v error -y -i "$D/source.mp4" -an -c:v wmv2 -f asf "$D/test.asf"
"$FFMPEG" -v error -y -i "$D/source.mp4" -an -c:v mjpeg -f mjpeg "$D/test.mjpeg"
"$FFMPEG" -v error -y -i "$D/source.mp4" -an -c:v mpeg2video -f mpeg "$D/test.mpeg"
for f in "$D"/test.*; do "$FFMPEG" -v error -y -i "$f" -map 0:v:0 -an -frames:v 1 -c:v png -pix_fmt rgb24 -threads 1 -f image2 -update 1 "$D/check.png"; test -s "$D/check.png"; echo "PASS: $(basename "$f")"; done
echo "PASS: MP4, frame index, extraction/filter graph, masked presentation, clipped H.264/AAC output, immutable input hash."
