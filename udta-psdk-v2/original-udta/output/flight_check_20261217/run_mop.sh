#!/usr/bin/env bash
set -euo pipefail
umask 077
ulimit -c 0
stage="$(dirname "${BASH_SOURCE[0]}")"
cd "$stage/.."
exec 9>field-mop.lock
flock -n 9
socket_path="$PWD/camera-mop.sock"
export UDTA_FIELD_CODE="$(cat connection-code)"
export UDTA_FIELD_CAMERA="$PWD/live_mop_source.sh" UDTA_FIELD_BIND=127.0.0.1
export UDTA_FIELD_PREVIEW_WIDTH=640 UDTA_FIELD_MAX_FPS="${UDTA_FIELD_MAX_FPS:-12}"
export UDTA_FIELD_LOCKED_AUX_INTERVAL="${UDTA_FIELD_LOCKED_AUX_INTERVAL:-2}"
previous=()
children=()
restore() {
    trap - EXIT HUP INT TERM
    if (("${#children[@]}")); then
        kill "${children[@]}" 2>/dev/null || true
        for _ in 1 2 3 4 5 6 7 8; do
            local active=0
            for pid in "${children[@]}"; do kill -0 "$pid" 2>/dev/null && active=1 || true; done
            ((active)) || break
            sleep .25
        done
        kill -KILL "${children[@]}" 2>/dev/null || true
        wait "${children[@]}" 2>/dev/null || true
    fi
    if test -S "$socket_path"; then rm -f "$socket_path"; fi
    if (("${#previous[@]}")); then systemctl --user --no-block start "${previous[@]}"; fi
}
trap restore EXIT
trap 'exit 0' HUP INT TERM
for service in udta-field-vision.service m3-mop-r1.service; do
    if systemctl --user is-active --quiet "$service"; then
        previous+=("$service")
        systemctl --user stop "$service"
    fi
done
if test -S "$socket_path"; then rm -f "$socket_path"; fi
stdbuf -oL -eL ./udta_mop_bridge "$socket_path" >"logs/mop-bridge-$(date +%Y%m%d-%H%M%S).log" 2>&1 &
children+=("$!")
for _ in $(seq 1 30); do
    if test -S "$socket_path"; then break; fi
    kill -0 "${children[0]}"
    sleep .20
done
test -S "$socket_path"
"$stage/run_live.sh" &
children+=("$!")
wait -n "${children[@]}"
