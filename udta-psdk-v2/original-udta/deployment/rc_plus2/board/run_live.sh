#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")"
export UDTA_FIELD_CODE="$(cat connection-code)" PYTHONPATH="$PWD:$PWD/pydeps" OPENBLAS_NUM_THREADS=1
suffix=engine
backend=()
for model in uav_field person letrack_cold letrack_warm; do
    if [[ ! -s models/$model.engine ]]; then suffix=onnx; break; fi
done
if [[ -n "${UDTA_FIELD_CUDA_RUNTIME:-}" && -d "$UDTA_FIELD_CUDA_RUNTIME/onnxruntime" ]]; then
    export PYTHONPATH="$UDTA_FIELD_CUDA_RUNTIME:$PYTHONPATH"
    suffix=onnx
    backend=(--onnx-cuda)
fi
if [[ -s models/r3_guard/manifest.json ]]; then
    backend+=(--uav-guard models/r3_guard/manifest.json)
fi
if [[ "${UDTA_FIELD_ON_DEMAND_JPEG:-0}" == 1 ]]; then
    backend+=(--on-demand-jpeg)
fi
exec python3 -u -m deployment.rc_plus2.board.field_server \
    --live-command "${UDTA_FIELD_CAMERA:-$PWD/live_source.sh}" --bind "${UDTA_FIELD_BIND:-0.0.0.0}" \
    --max-fps "${UDTA_FIELD_MAX_FPS:-8}" --preview-width "${UDTA_FIELD_PREVIEW_WIDTH:-960}" \
    --locked-aux-interval "${UDTA_FIELD_LOCKED_AUX_INTERVAL:-1}" \
    --preview-quality "${UDTA_FIELD_JPEG_QUALITY:-77}" \
    --uav-model "models/uav_field.$suffix" --person-model "models/person.$suffix" \
    --track-cold "models/letrack_cold.$suffix" --track-warm "models/letrack_warm.$suffix" \
    --log "logs/field-$(date +%Y%m%d-%H%M%S-%N).jsonl" "${backend[@]}"
