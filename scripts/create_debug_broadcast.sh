#!/bin/sh
# Self-authored motion fixtures from the two debug VOD generators. Never read the
# network, transcode or repackage any third-party stream.
set -eu
cd "$(dirname "$0")/.."
base=app/src/debug/assets
out=${1:-"$base/airlab"}
test ! -e "$out"
mkdir -p "$out"
for c in a b; do
  case "$c" in
    a) input="$base/signal/second.mp4";;
    b) input="$base/fixture-island-e2-360.mp4";;
  esac
  ffmpeg -nostdin -hide_banner -loglevel error -protocol_whitelist file -i "$input" -t 24 \
    -map 0:v:0 -map 0:a:0 -c copy -f hls -hls_time 4 -hls_flags independent_segments \
    -hls_segment_options mpegts_flags=+initial_discontinuity \
    -hls_playlist_type vod -hls_segment_filename "$out/$c%02d.ts" "$out/$c.m3u8"
  test "$(grep -Fc '#EXTINF:4.000000,' "$out/$c.m3u8")" = 6
  test "$(grep -Ec "^$c[0][0-5]\\.ts$" "$out/$c.m3u8")" = 6
  ffprobe -v error -protocol_whitelist file,crypto -select_streams v:0 \
    -show_entries stream=codec_name,width,height,r_frame_rate -show_entries format=duration -of compact "$out/$c.m3u8"
  # Only the Java window is the in-app playlist. The static list was for ffprobe.
  rm -- "$out/$c.m3u8"
done
