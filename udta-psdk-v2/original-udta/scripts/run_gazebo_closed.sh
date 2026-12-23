#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
run_id="${1:-reproduce01}"
if [[ "$run_id" == *[!a-zA-Z0-9_-]* ]]; then
    echo "Run ID must contain letters, digits, underscores or hyphens."
    exit 2
fi
mkdir -p "output/gazebo_closed/$run_id"
exec 9>"output/gazebo_closed/$run_id/.run.lock"
if ! flock -n 9; then
    echo "This Gazebo run is already active: $run_id"
    exit 1
fi
export OPENBLAS_NUM_THREADS=1
export LP_NUM_THREADS=2
run_trial() {
    local target="$1" scenario="$2"
    local directory="output/gazebo_closed/$run_id/${target}_${scenario}"
    if [[ ! -s "$directory/metrics.json" ]]; then
        /usr/bin/python3 -u -m gazebo_indoor.closed_run --target "$target" --case "$scenario" --out "$directory"
    fi
    if [[ ! -s "$directory/closed_loop.mp4" ]]; then
        bash scripts/run_env.sh -m gazebo_indoor.closed_visual "$directory"
    fi
}
run_trial drone rail
run_trial drone box
for scenario in normal dim turn; do
    for target in drone cart mannequin; do
        run_trial "$target" "$scenario"
    done
done
/usr/bin/python3 -m gazebo_indoor.closed_report "output/gazebo_closed/$run_id"
