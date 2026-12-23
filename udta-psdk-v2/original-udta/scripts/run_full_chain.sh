#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

detector="${DETECTOR:-yolo26n_p2}"
for model in LETrack SGLATrack AVTrack; do
  for spec in "turn 0" "occlusion 2" "distractor 2"; do
    read -r scenario seed <<< "$spec"
    run_id="${model}_${scenario}_n3_s${seed}"
    bash scripts/run_env.sh scripts/simulate_full_chain.py \
      --model "$model" --detector "$detector" --scenario "$scenario" \
      --seed "$seed" --followers 3 --seconds 15 --run-id "$run_id"
  done
done

bash scripts/run_env.sh scripts/summarize.py --results-dir results/full_chain
bash scripts/run_env.sh scripts/render_formation_comparison.py \
  --results-dir results/full_chain \
  --output output/videos/full_chain_detection_association_tracking.mp4
