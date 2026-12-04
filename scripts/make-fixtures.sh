#!/usr/bin/env bash
# Generates small synthetic test media (no third-party content) into the directory given as $1.
set -euo pipefail
out="$1"
mkdir -p "$out"
cat > "$out/sample.srt" <<'SRT'
1
00:00:00,500 --> 00:00:20,000
PLYRA EMBEDDED SUBTITLE
SRT
printf '1\n00:00:00,500 --> 00:00:30,000\nPLYRA EXTERNAL SUBTITLE\n' > "$out/external.srt"
v='testsrc2=size=640x360:rate=24:duration=40'
a1='sine=frequency=440:duration=40'
a2='sine=frequency=880:duration=40'
# H.264 in MKV with two audio tracks and an embedded subtitle.
ffmpeg -loglevel error -y -f lavfi -i "$v" -f lavfi -i "$a1" -f lavfi -i "$a2" -i "$out/sample.srt" \
  -map 0 -map 1 -map 2 -map 3 -c:v libx264 -pix_fmt yuv420p -c:a aac -c:s srt \
  -metadata:s:a:0 language=eng -metadata:s:a:1 language=tam -metadata:s:s:0 language=eng "$out/plyra_multi.mkv"
ffmpeg -loglevel error -y -f lavfi -i "$v" -f lavfi -i "$a1" -c:v libx265 -tag:v hvc1 -pix_fmt yuv420p -c:a aac "$out/plyra_hevc.mp4"
ffmpeg -loglevel error -y -f lavfi -i "$v" -f lavfi -i "$a1" -c:v libvpx-vp9 -deadline realtime -c:a libopus "$out/plyra_vp9.webm"
ffmpeg -loglevel error -y -f lavfi -i "$a2" -c:a libmp3lame "$out/plyra_external.mp3"
head -c 200000 /dev/urandom > "$out/plyra_corrupt.mp4"
ls -l "$out"
