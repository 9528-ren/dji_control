#!/usr/bin/env bash
# Source before launching the PSDK application on the M4E Manifold 3.
udta_release="${UDTA_VISION_RUNTIME:-/home/dji/m3_follow_runtime/udta}"
udta_original="${UDTA_R3_ORIGINAL_ROOT:-/open_app/m3_home_archive/udta_indoor_bench/2026-12-02/field_vision_v1}"
udta_ort="${UDTA_R3_ORT_PATH:-/open_app/udta-field-cuda/ortgpu}"
export UDTA_R3_WORKER="$udta_release/libexec/r3_cuda_worker.py"
export UDTA_R3_MANIFEST="$udta_original/models/r3_guard/manifest.json"
export UDTA_R3_ACCEL_DIRECTORY="$udta_original/idle-fast-20261217-r1"
export PYTHONPATH="$udta_ort:$udta_original:$udta_original/pydeps${PYTHONPATH:+:$PYTHONPATH}"
export OPENBLAS_NUM_THREADS=1
# The installed Python worker owns the CUDA runtime. Native COCO and LETrack
# retain the bundled C++ ONNX Runtime and compute alongside independent R3 work.
export UDTA_VISION_PROVIDER=cpu
for udta_required_file in "$UDTA_R3_WORKER" "$UDTA_R3_MANIFEST" "$UDTA_R3_ACCEL_DIRECTORY/idle_fast.py"; do
    if [[ ! -r "$udta_required_file" ]]; then
        printf 'R3 runtime file is unavailable: %s\n' "$udta_required_file" >&2
        return 1
    fi
done
unset udta_release udta_original udta_ort udta_required_file
