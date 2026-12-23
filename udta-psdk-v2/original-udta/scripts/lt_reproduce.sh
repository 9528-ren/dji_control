#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PYTHONPATH="$PWD:/media/stafff/data2/UDTA_validation/complex_20261207/vendor/site_packages"
mkdir -p tmp/ltbench/zoom output/yolo_lt_compare
test "$(git -C third_party/YOLO_LT rev-parse HEAD)" = 05d961e41d68397fdbb3c17b5f1036d98177cd7e
if [[ ! -d tmp/ltbench/onnxruntime-linux-x64-1.23.2 ]]; then
  tar -C tmp/ltbench -xzf tmp/ltbench/ort.tgz
fi
python3 scripts/lt_build.py
.venv/bin/python scripts/lt_compare.py prepare baseline
.venv/bin/python scripts/lt_compare.py public prepare baseline
python3 scripts/lt_score.py run
.venv/bin/python scripts/lt_glad.py
.venv/bin/python scripts/lt_cadence.py
python3 scripts/lt_score.py score
.venv/bin/python scripts/lt_review.py
python3 scripts/lt_report.py
