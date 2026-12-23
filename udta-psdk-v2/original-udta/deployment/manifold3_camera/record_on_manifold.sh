#!/usr/bin/env bash
set -euo pipefail
export LC_ALL=C
umask 077
ulimit -c 0

work="$1"
seconds="${2:-300}"
probe="/open_app/m3_home_archive/udta_indoor_bench/2026-12-01/udta_4e_camera_psdk317_profile/udta_4e_liveview_probe"
service=m3-mop-r1.service
test -x "$probe"
mkdir "$work"
cd "$work"
printf 'board_capture_directory=%s\n' "$work"

if systemctl --user is-active --quiet "$service"; then
    restore() {
        systemctl --user start "$service"
        printf 'restored_service='
        systemctl --user is-active "$service"
    }
    trap restore EXIT
    trap 'exit 129' HUP
    trap 'exit 130' INT
    trap 'exit 143' TERM
    systemctl --user stop "$service"
    printf 'capture_service_paused=1\n'
fi

status=0
timeout --kill-after=3s "$((seconds+25))s" stdbuf -oL -eL "$probe" 1 0 camera.es "$seconds" STOP >probe.log 2>&1 || status=$?
printf 'capture_exit=%s\n' "$status"
grep -E '^(liveview_init=|start_stream=|start_h264_stream=|video_receiving=|callback_chunks=)' probe.log || true
if declare -F restore >/dev/null; then
    restore
    trap - EXIT
fi
if ! test -s camera.es; then
    grep -Ei 'core init error|start sdk application failed|local channel bind failed|dji_liveview.c:' probe.log | grep -Eiv 'secret|password|license|app.?key|token|account' | tail -10 || true
    exit 1
fi
ffmpeg -nostdin -hide_banner -loglevel error -framerate 30 -f h264 -i camera.es -map 0:v:0 -c copy -movflags +faststart camera.mp4 2>mux.log
ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,width,height,r_frame_rate,nb_frames,duration -of default=nw=1 camera.mp4
