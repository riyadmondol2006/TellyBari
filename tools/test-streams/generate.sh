#!/usr/bin/env bash
# Generates small, deterministic local stream fixtures for TellyBari playback testing.
#
#   tools/test-streams/generate.sh                 -> tools/test-streams/out/   (for serve.py; git-ignored)
#   tools/test-streams/generate.sh --unit-fixtures -> core/playback/src/test/resources/streams/ (tiny, committed)
#
# Content: SMPTE-style test pattern (testsrc2) with a burnt-in running clock + a 1 kHz sine tone.
# H.264 Constrained Baseline + AAC-LC, the most widely decodable combination on cheap Android TV boxes.
# Requires ffmpeg (tested with /usr/bin/ffmpeg 9.0.2). Writes files only; starts no processes that keep running.
set -euo pipefail

FFMPEG="${FFMPEG:-ffmpeg}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"

common_video() { # $1 = size, $2 = rate
  echo "-c:v libx264 -profile:v baseline -level 3.0 -pix_fmt yuv420p -preset veryfast -tune zerolatency" \
       "-g $2 -keyint_min $2 -sc_threshold 0 -b:v 300k -maxrate 300k -bufsize 600k"
}
common_audio() { echo "-c:a aac -b:a 64k -ac 2 -ar 48000"; }

# $1 = out dir, $2 = seconds, $3 = size, $4 = fps, $5 = segment seconds
make_hls_vod() {
  local out="$1" secs="$2" size="$3" fps="$4" seg="$5"
  mkdir -p "$out"
  # shellcheck disable=SC2046
  "$FFMPEG" -hide_banner -loglevel error -y \
    -f lavfi -i "testsrc2=size=${size}:rate=${fps}" -f lavfi -i "sine=frequency=1000:sample_rate=48000" \
    -t "$secs" $(common_video "$size" $((fps * seg))) $(common_audio) \
    -f hls -hls_time "$seg" -hls_playlist_type vod -hls_segment_filename "$out/segment%03d.ts" "$out/index.m3u8"
}

make_hls_audio_only() { # $1 = out dir, $2 = seconds, $3 = segment seconds
  local out="$1" secs="$2" seg="$3"
  mkdir -p "$out"
  # shellcheck disable=SC2046
  "$FFMPEG" -hide_banner -loglevel error -y \
    -f lavfi -i "sine=frequency=440:sample_rate=48000" -t "$secs" $(common_audio) \
    -f hls -hls_time "$seg" -hls_playlist_type vod -hls_segment_filename "$out/segment%03d.ts" "$out/index.m3u8"
}

make_ts() { # $1 = out file, $2 = seconds, $3 = size, $4 = fps
  mkdir -p "$(dirname "$1")"
  # shellcheck disable=SC2046
  "$FFMPEG" -hide_banner -loglevel error -y \
    -f lavfi -i "testsrc2=size=${3}:rate=${4}" -f lavfi -i "sine=frequency=1000:sample_rate=48000" \
    -t "$2" $(common_video "$3" "$4") $(common_audio) -f mpegts "$1"
}

make_dash() { # $1 = out dir, $2 = seconds, $3 = size, $4 = fps, $5 = segment seconds
  local out="$1"
  mkdir -p "$out"
  # shellcheck disable=SC2046
  "$FFMPEG" -hide_banner -loglevel error -y \
    -f lavfi -i "testsrc2=size=${3}:rate=${4}" -f lavfi -i "sine=frequency=1000:sample_rate=48000" \
    -t "$2" $(common_video "$3" $(($4 * $5))) $(common_audio) \
    -f dash -seg_duration "$5" -use_template 1 -use_timeline 0 \
    -init_seg_name 'init-$RepresentationID$.m4s' -media_seg_name 'chunk-$RepresentationID$-$Number%05d$.m4s' \
    "$out/manifest.mpd"
}

if [[ "${1:-}" == "--unit-fixtures" ]]; then
  OUT="$REPO/core/playback/src/test/resources/streams"
  rm -rf "$OUT"
  make_hls_vod "$OUT/hls" 2 160x90 10 1
  make_hls_audio_only "$OUT/audio" 2 1
  make_ts "$OUT/ts/stream.ts" 2 160x90 10
  echo "Unit fixtures written to $OUT"
  du -sh "$OUT"
  exit 0
fi

OUT="${OUT:-$HERE/out}"
rm -rf "$OUT"
# 120 s of 2 s segments: served as a rolling live playlist by serve.py (loops with a discontinuity).
make_hls_vod "$OUT/live-src" 120 640x360 25 2
make_hls_vod "$OUT/vod" 30 640x360 25 2
make_hls_audio_only "$OUT/audio" 30 2
make_ts "$OUT/ts/stream.ts" 60 640x360 25
make_dash "$OUT/dash" 30 640x360 25 2
echo "Fixtures written to $OUT"
du -sh "$OUT"/*
