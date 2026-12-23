#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=output/indoor_release
mkdir -p "$out"
exec 9>"$out/run.lock"
if ! flock -n 9; then
    echo "室内感知验证已经在运行。请查看 $out/run.log"
    exit 1
fi
exec > >(tee -a "$out/run.log") 2>&1
export OPENBLAS_NUM_THREADS=1
.venv/bin/python -m indoor_sim.matrix
for module in final_model components; do
    echo "Checking $module"
    bash scripts/run_env.sh -u -m "indoor_sim.$module"
done
bash scripts/run_env.sh -u -m indoor_sim.final_eval --delivery
bash scripts/run_env.sh -u -m indoor_sim.challenge
bash scripts/run_env.sh -u -m indoor_sim.health
if [[ ! -s "$out/stereo.csv" && ! -s output/indoor_final/stereo.csv ]]; then
    bash scripts/run_env.sh -u -m indoor_sim.stereo
fi
bash scripts/run_env.sh -u -m indoor_sim.export_release
bash scripts/run_env.sh -u -m indoor_sim.final_report
echo "已生成 $out/验收报告.md"
