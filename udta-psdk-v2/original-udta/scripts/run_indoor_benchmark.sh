#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
logs=output/indoor_preparation
mkdir -p "$logs"
exec 9>"$logs/benchmark.lock"
if ! flock -n 9; then
    echo "An indoor benchmark is already running. See $logs/benchmark.log."
    exit 1
fi
exec > >(tee -a "$logs/benchmark.log") 2>&1
date -Is
export OPENBLAS_NUM_THREADS=1
.venv/bin/python -u -m indoor_sim.matrix
for tracker in LETrack SGLATrack AVTrack; do
    echo "Running $tracker"
    bash scripts/run_env.sh -u -m indoor_sim.benchmark "$tracker"
done
.venv/bin/python -u -m indoor_sim.obstacles
.venv/bin/python -m indoor_sim.report
