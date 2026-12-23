"""Replay recorded RGB-D and odometry through the current indoor guidance code."""

import argparse
import hashlib
import json
from pathlib import Path
import platform
from time import perf_counter_ns

import numpy as np
import scipy
from scipy.spatial.transform import Rotation

from gazebo_indoor.guidance import Guidance, HEIGHT, WIDTH


TOLERANCE = 1e-5


def load_sample(directory):
    manifest = json.loads((directory / "manifest.json").read_text())
    if manifest.get("replay_format_version") != 1:
        raise ValueError("Unsupported replay input format")
    algorithm_dir = Path(__file__).resolve().parent / "gazebo_indoor"
    for name in ("guidance.py", "closed_world.py", "vehicle.py"):
        expected = manifest["sha256"].get(name)
        if expected is None:
            raise ValueError(f"Missing source hash in manifest: {name}")
        actual = hashlib.sha256((algorithm_dir / name).read_bytes()).hexdigest()
        if actual != expected:
            raise ValueError(f"Source hash mismatch: {name}")
    references = [
        json.loads(line) for line in (directory / "replay_reference.jsonl").read_text().splitlines()
    ]
    with np.load(directory / "replay_inputs.npz", allow_pickle=False) as archive:
        arrays = {key: archive[key] for key in archive.files}
    count = manifest["frame_count"]
    expected_shapes = {
        "rgb": (count, HEIGHT, WIDTH, 3),
        "depth": (count, HEIGHT, WIDTH),
        "sensor_stamp_ns": (count,),
        "pose_stamp_ns": (count,),
        "position_world_m": (count, 3),
        "orientation_xyzw": (count, 4),
    }
    if count < 1 or len(references) != count:
        raise ValueError("Reference count does not match the manifest")
    for key, shape in expected_shapes.items():
        if arrays[key].shape != shape:
            raise ValueError(f"Invalid shape for {key}: {arrays[key].shape}")
    if arrays["rgb"].dtype != np.uint8 or arrays["depth"].dtype != np.dtype("<f4"):
        raise ValueError("Expected uint8 RGB and float32 little-endian depth")
    sensor = arrays["sensor_stamp_ns"]
    pose = arrays["pose_stamp_ns"]
    if sensor.dtype != np.int64 or pose.dtype != np.int64:
        raise ValueError("Expected integer nanosecond timestamps")
    if np.any(np.diff(sensor) <= 0) or np.any(np.abs(pose - sensor) > 20_000_000):
        raise ValueError("Unordered camera timestamps or pose/camera offset above 20 ms")
    position = arrays["position_world_m"]
    orientation = arrays["orientation_xyzw"]
    if not np.all(np.isfinite(position)) or not np.allclose(
        np.linalg.norm(orientation, axis=1), 1.0, rtol=0.0, atol=TOLERANCE
    ):
        raise ValueError("Invalid position or quaternion")
    return manifest, references, arrays


def differs(field, actual, expected):
    if field in ("state", "box") or actual is None or expected is None:
        return actual != expected
    return not np.allclose(actual, expected, rtol=0.0, atol=TOLERANCE)


def run(sample, output):
    manifest, references, data = load_sample(sample)
    output.mkdir(parents=True, exist_ok=False)
    guidance = Guidance()
    durations = []
    mismatch_count = 0
    state_counts = {}
    with (output / "frames.jsonl").open("w") as stream:
        for index, expected in enumerate(references):
            stamp = int(data["sensor_stamp_ns"][index])
            t = stamp / 1e9
            position = data["position_world_m"][index]
            orientation = Rotation.from_quat(data["orientation_xyzw"][index]).as_matrix()
            start = perf_counter_ns()
            velocity, yaw, box, state, target = guidance.update(
                data["rgb"][index], data["depth"][index], position, orientation, t, manifest["target"]
            )
            elapsed_ms = (perf_counter_ns() - start) / 1e6
            durations.append(elapsed_ms)
            state_counts[state] = state_counts.get(state, 0) + 1
            actual = {
                "state": state,
                "box": list(box) if box is not None else None,
                "velocity_world_mps": velocity.tolist(),
                "yaw_rate_rad_s": yaw,
                "observed_target_world_m": guidance.history[-1].tolist() if box is not None else None,
                "tracked_target_world_xy_m": target.tolist() if target is not None else None,
            }
            mismatch_fields = [
                field for field, value in actual.items() if differs(field, value, expected[field])
            ]
            mismatch_count += bool(mismatch_fields)
            stream.write(json.dumps({
                "frame": index,
                "sensor_stamp_ns": stamp,
                "pose_stamp_ns": int(data["pose_stamp_ns"][index]),
                "time_s": t,
                "processing_ms": elapsed_ms,
                **actual,
                "mismatch_fields": mismatch_fields,
            }, allow_nan=False) + "\n")

    # Include the first frame so the table reflects every call in this run.
    summary = {
        "target": manifest["target"],
        "case": manifest["case"],
        "frames": len(durations),
        "mismatch_frames": mismatch_count,
        "matches_reference": mismatch_count == 0,
        "comparison_absolute_tolerance": TOLERANCE,
        "max_camera_pose_offset_ms": float(
            np.max(np.abs(data["pose_stamp_ns"] - data["sensor_stamp_ns"])) / 1e6
        ),
        "guidance_ms": {
            "median": float(np.median(durations)),
            "p95": float(np.percentile(durations, 95)),
            "max": max(durations),
        },
        "state_counts": state_counts,
        "environment": {
            "machine": platform.machine(),
            "python": platform.python_version(),
            "numpy": np.__version__,
            "scipy": scipy.__version__,
        },
    }
    report = json.dumps(summary, ensure_ascii=False, indent=2)
    (output / "summary.json").write_text(report + "\n")
    print(report, flush=True)
    return 1 if mismatch_count else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sample", type=Path, default=Path(__file__).resolve().parent / "sample")
    parser.add_argument("--out", required=True, type=Path, help="New output directory")
    args = parser.parse_args()
    try:
        return run(args.sample, args.out)
    except (OSError, ValueError, KeyError) as error:
        parser.exit(2, f"Replay failed: {error}\n")


if __name__ == "__main__":
    raise SystemExit(main())
