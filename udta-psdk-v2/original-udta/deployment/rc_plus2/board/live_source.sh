#!/usr/bin/env bash
set -euo pipefail
umask 077
ulimit -c 0
cd "$(dirname "${BASH_SOURCE[0]}")"
work="$(mktemp -d "$PWD/logs/live.XXXXXXXX")"
pipe="$work/camera.h264"
service=m3-mop-r1.service
restore=0
capture_pid=
decode_pid=
cleanup() {
    trap - EXIT TERM HUP INT
    if [[ -n "$decode_pid" ]]; then kill "$decode_pid" 2>/dev/null || true; fi
    if [[ -n "$capture_pid" ]]; then kill "$capture_pid" 2>/dev/null || true; fi
    if [[ -n "$decode_pid" ]]; then wait -n "$capture_pid" "$decode_pid" 2>/dev/null || true; fi
    if [[ -n "$capture_pid" ]]; then wait "$capture_pid" 2>/dev/null || true; fi
    rm -f "$pipe"
    if (( restore )); then
        systemctl --user start "$service"
        systemctl --user is-active "$service" >>"$work/services.log"
    fi
}
trap cleanup EXIT
trap 'exit 0' TERM HUP INT
if systemctl --user is-active --quiet "$service"; then
    restore=1
    systemctl --user stop "$service" >>"$work/services.log" 2>&1
fi
mkfifo "$pipe"
./udta_field_camera 1 0 "$pipe" --continuous >"$work/camera.log" 2>&1 &
capture_pid=$!
ffmpeg -nostdin -hide_banner -loglevel warning -threads 2 -analyzeduration 100000 \
    -probesize 65536 -f h264 -i "$pipe" -an -filter_threads 1 \
    -vf 'fps=12,scale=1280:960:force_original_aspect_ratio=decrease,pad=1280:960:(ow-iw)/2:(oh-ih)/2' \
    -pix_fmt bgr24 -f rawvideo pipe:1 2>"$work/decoder.log" &
decode_pid=$!
wait -n "$capture_pid" "$decode_pid"
