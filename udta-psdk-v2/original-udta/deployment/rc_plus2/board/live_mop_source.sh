#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"
source_url="unix://$PWD/camera-mop.sock"
decoder=ffmpeg
flags=()
if [[ "${1:-}" == --capture-stdin ]]; then
    source_url=pipe:0
    if [[ "${UDTA_REPLAY_SCALAR:-0}" == 1 ]]; then flags=(-cpuflags 0); fi
    decoder="${UDTA_REPLAY_FFMPEG:-ffmpeg}"
fi
exec "$decoder" "${flags[@]}" -nostdin -hide_banner -loglevel warning -threads 2 -analyzeduration 100000 \
    -probesize 65536 -f h264 -i "$source_url" -an -filter_threads 1 \
    -vf 'fps=12,scale=1280:960:force_original_aspect_ratio=decrease,pad=1280:960:(ow-iw)/2:(oh-ih)/2:color=magenta' \
    -pix_fmt bgr24 -f rawvideo pipe:1
