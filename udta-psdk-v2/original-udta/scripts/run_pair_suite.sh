#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
for scene in fast_pair turn_pair vertical_pair; do
  for model in LETrack SGLATrack AVTrack; do
    bash scripts/run_env.sh scripts/simulate_full_chain.py --model "$model" --detector yolo26n_p2 \
      --scenario "$scene" --followers 1 --seconds 16 --seed 42 --run-id "pair/${model}_${scene}_n1_s42"
  done
done
