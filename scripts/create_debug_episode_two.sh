#!/bin/sh
# Original abstract motion + tone; each encoding is derived from the same frame timeline.
set -eu
cd "$(dirname "$0")/.."
a='app/src/debug/assets/fixture-island-e2-720.mp4'
b='app/src/debug/assets/fixture-island-e2-360.mp4'
test ! -e "$a"; test ! -e "$b"
ffmpeg -nostdin -hide_banner -loglevel error \
  -f lavfi -i 'color=c=0x113455:s=1280x720:r=24:d=24' \
  -f lavfi -i 'color=c=0x83ecdb:s=400x270:r=24:d=24' \
  -f lavfi -i 'sine=frequency=283:sample_rate=44100:duration=24' \
  -filter_complex "[0:v]drawgrid=w=64:h=64:t=1:c=0x215279[base];[base][1:v]overlay=x='440+410*sin(t)':y='225-180*cos(t*1.8)',drawbox=x=80:y=608:w=1120:h=6:c=0xffd07e:t=fill,drawbox=x=80:y=75:w=30:h=90:c=0xffd07e:t=fill,drawbox=x=136:y=75:w=30:h=90:c=0xffd07e:t=fill,format=yuv420p[out]" \
  -map '[out]' -map 2:a:0 -af 'volume=0.08' -c:a aac -b:a 32k -c:v libx264 -profile:v baseline -level 3.1 \
  -pix_fmt yuv420p -threads 2 -preset medium -crf 25 -g 48 -movflags +faststart -shortest "$a"
ffmpeg -nostdin -hide_banner -loglevel error -i "$a" -vf 'scale=640:360' -map 0:v:0 -map 0:a:0 \
  -c:a copy -c:v libx264 -profile:v baseline -level 3.1 -pix_fmt yuv420p -threads 2 -preset medium -crf 28 \
  -g 48 -movflags +faststart "$b"
for s in "$a" "$b"; do
  ffprobe -v error -select_streams v -show_entries stream=codec_name,width,height,nb_frames,duration -of compact "$s"
  sha256sum "$s"
done
