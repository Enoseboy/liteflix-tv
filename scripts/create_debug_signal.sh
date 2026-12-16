#!/bin/sh
# Generated, original geometric signal. No network, no third-party media.
set -eu
cd "$(dirname "$0")/.."
root=app/src/debug/assets
out="$root/signal"
test ! -e "$out"
mkdir -p "$out"
ffmpeg -nostdin -hide_banner -loglevel error \
  -f lavfi -i 'color=c=0x0B2342:s=1920x1080:r=12:d=48' \
  -f lavfi -i 'color=c=0x89E4D0:s=280x280:r=12:d=48' \
  -f lavfi -i 'sine=frequency=200:sample_rate=48000:duration=48' \
  -filter_complex "[0:v]drawgrid=w=120:h=120:t=1:c=0x12375D[a];[a][1:v]overlay=x='820+630*sin(t*0.68)':y='400-245*cos(t*1.25)',drawbox=x=120:y=900:w=1680:h=8:c=0xFECF88:t=fill,drawbox=x=120:y=108:w=48:h=96:c=0xFECF88:t=fill,format=yuv420p[v]" \
  -map '[v]' -map 2:a:0 -af 'volume=0.04' -c:a aac -b:a 32k -c:v libx264 -profile:v baseline -level 4.0 -pix_fmt yuv420p -threads 2 -preset fast -crf 25 -g 48 -sc_threshold 0 -shortest \
  -f hls -hls_time 4 -hls_playlist_type vod -hls_flags independent_segments -hls_segment_filename "$out/part%02d.ts" "$out/main.m3u8"
ffmpeg -nostdin -hide_banner -loglevel error -i "$out/main.m3u8" -vf scale=640:360 \
  -map 0:v:0 -map 0:a:0 -c:a copy -c:v libx264 -profile:v baseline -level 3.1 -threads 2 -crf 28 -g 48 -pix_fmt yuv420p -movflags +faststart "$out/second.mp4"
for f in "$out/main.m3u8" "$out/second.mp4"; do
  ffprobe -v error -select_streams v -show_entries stream=codec_name,width,height,duration -show_entries format=duration -of compact "$f"
done
printf 'WEBVTT\n\n' > "$out/subtitles.vtt"
for n in $(seq 0 11); do
  printf '00:00:%02d.000 --> 00:00:%02d.900\n信号 %02d  /  LITEFLIX TV\n\n' "$((4*n))" "$((4*n+3))" "$((n+1))" >> "$out/subtitles.vtt"
done
du -sh "$out"
