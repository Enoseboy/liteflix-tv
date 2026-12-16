#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
out='app/assets/fixture-sample.mp4'
test ! -e "$out"
ffmpeg -nostdin -hide_banner -loglevel error -f lavfi -i 'testsrc2=size=960x540:rate=24:duration=35' \
  -f lavfi -i 'sine=frequency=437:sample_rate=44100:duration=35' -map 0:v:0 -map 1:a:0 \
  -af 'volume=0.10' -c:a aac -b:a 32k -c:v libx264 -profile:v baseline -level 3.1 \
  -pix_fmt yuv420p -preset medium -crf 30 -g 48 -movflags +faststart -shortest "$out"
ffprobe -v error -show_entries stream=codec_name,codec_type,width,height -show_entries format=duration,size -of json "$out"
