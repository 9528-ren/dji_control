"""Offline validation of the deployed UAV branch on Halmstad RGB videos.

Uses the existing ONNX detector, exported LETrack, search and identity gates.
No camera, aircraft, SDK, network server or control command is opened.
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
import sys
from pathlib import Path
from time import perf_counter
from types import SimpleNamespace

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))


def configure_vendor(work):
    sys.path.insert(0, str(work / "vendor/site_packages"))
    sys.path.insert(0, str(next((work / "vendor").glob("mcos_decoder-*.whl"))))


def annotations(path, count):
    """Read numeric frame matrices, excluding MCOS filename/timestamp metadata.

    The upstream convenience decoder mistakes an 80-byte filename for a frame
    and 112-byte two-object matrices for absent targets in these RGB files.
    Select MATLAB mxDOUBLE_CLASS matrices by dimensions instead of byte size.
    """
    import numpy as np
    import scipy.io
    from mcos_decoder import MatStream

    stream = MatStream(scipy.io.loadmat(path)["__function_workspace__"].tobytes(), skip_header=8)
    frames = []

    def visit(element, depth=0):
        if element.type_id == 14 and depth == 5 and len(element.children) >= 2:
            flags = element.children[0].as_array()
            dims = element.children[1].as_array()
            if flags is not None and dims is not None and int(flags[0]) & 255 == 6:
                shape = tuple(int(x) for x in dims)
                if shape == (0, 0):
                    frames.append([])
                    return
                if len(shape) == 2 and shape[1] == 4:
                    data = [c.as_array() for c in element.children if c.type_id == 9]
                    if len(data) != 1 or data[0].size != shape[0] * 4:
                        raise ValueError(f"Invalid frame matrix in {path}")
                    boxes = np.asarray(data[0]).reshape(shape, order="F").astype(float)
                    if not np.isfinite(boxes).all() or (boxes[:, 2:] <= 0).any():
                        raise ValueError(f"Invalid boxes in {path}")
                    boxes[:, :2] -= 1.0  # MATLAB image coordinates to zero-based xywh.
                    frames.append(boxes.tolist())
                    return
        for child in element.children:
            visit(child, depth + 1)

    for element in stream.walk():
        visit(element)
    # Each RGB frame has four label columns: airplane, bird, drone, helicopter.
    # All columns, including empty numeric cells, must participate in alignment.
    if len(frames) != count * 4:
        raise ValueError(f"Label/video alignment mismatch: {path}: {len(frames)} != {count} * 4")
    return [sum(frames[index:index + 4], []) for index in range(0, len(frames), 4)]


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def perturb(frame, boxes, variant, index, total):
    import cv2
    import numpy as np

    image = frame.copy()
    visible = True
    if variant == "low_light":
        image = np.clip(image.astype(np.float32) * .35, 0, 255).astype(np.uint8)
    elif variant == "motion_blur":
        kernel = np.zeros((11, 11), np.float32)
        kernel[5] = 1 / 11
        image = cv2.filter2D(image, -1, kernel)
    elif variant == "haze":
        image = np.clip(image.astype(np.float32) * .45 + 220 * .55, 0, 255).astype(np.uint8)
    elif variant == "occlusion" and total // 3 <= index < total // 3 + 15:
        # A controlled half-second masking interval, not natural occlusion GT.
        for x, y, w, h in boxes:
            x1, y1 = max(0, int(x) - 3), max(0, int(y) - 3)
            x2, y2 = min(frame.shape[1], int(x + w) + 4), min(frame.shape[0], int(y + h) + 4)
            image[y1:y2, x1:x2] = (100, 100, 100)
        visible = False
    return image, visible


def matches(predictions, truths):
    from deployment.rc_plus2.board.field_server import overlap

    edges = sorted(((overlap(p[1], t), i, j) for i, p in enumerate(predictions)
                    for j, t in enumerate(truths)), reverse=True)
    used_p, used_t = set(), set()
    for iou, i, j in edges:
        if iou >= .5 and i not in used_p and j not in used_t:
            used_p.add(i)
            used_t.add(j)
    return len(used_t), len(predictions) - len(used_p), len(truths) - len(used_t)


def summarize(rows):
    import numpy as np

    positive = [r for r in rows if r["target_visible"]]
    after = [r for r in positive if r["selected_before"]]
    negative = [r for r in rows if not r["target_visible"]]
    times = [r["compute_ms"] for r in rows[5:]]
    first = next((r["time_s"] for r in rows if r["selected_now"]), None)
    recoveries, gap, max_gap = [], 0, 0
    was_masked = False
    recovery_start = None
    for r in rows:
        if r["masked"]:
            was_masked = True
        elif was_masked:
            recovery_start = r["time_s"]
            was_masked = False
        if recovery_start is not None and r["track_iou"] >= .5:
            recoveries.append(r["time_s"] - recovery_start)
            recovery_start = None
        if r["selected_before"] and r["target_visible"] and r["track_iou"] < .5:
            gap += 1
            max_gap = max(max_gap, gap)
        else:
            gap = 0
    def divide(n, d):
        return n / d if d else None
    return dict(frames=len(rows), visible_target_frames=len(positive),
                raw_tp=sum(r["raw_tp"] for r in rows), raw_fp=sum(r["raw_fp"] for r in rows),
                raw_fn=sum(r["raw_fn"] for r in rows),
                raw_recall=divide(sum(r["raw_tp"] for r in rows), sum(r["raw_tp"] + r["raw_fn"] for r in rows)),
                raw_precision=divide(sum(r["raw_tp"] for r in rows), sum(r["raw_tp"] + r["raw_fp"] for r in rows)),
                confirmed_recall=divide(sum(r["confirmed_tp"] for r in rows), len(positive)),
                confirmed_false_boxes=sum(r["confirmed_fp"] for r in rows),
                negative_frames=len(negative), negative_frames_with_confirmed_uav=sum(r["confirmed_fp"] > 0 for r in negative),
                selected=first is not None, selection_time_s=first,
                end_to_end_iou50=divide(sum(r["track_iou"] >= .5 for r in positive), len(positive)),
                end_to_end_iou25=divide(sum(r["track_iou"] >= .25 for r in positive), len(positive)),
                end_to_end_center_hit=divide(sum(r["center_hit"] for r in positive), len(positive)),
                sot_iou50=divide(sum(r["sot_iou"] >= .5 for r in positive if not r["sot_initialized_now"]),
                                 sum(not r["sot_initialized_now"] for r in positive)),
                sot_iou25=divide(sum(r["sot_iou"] >= .25 for r in positive if not r["sot_initialized_now"]),
                                 sum(not r["sot_initialized_now"] for r in positive)),
                post_selection_iou50=divide(sum(r["track_iou"] >= .5 for r in after), len(after)),
                post_selection_visible_frames=len(after), longest_failure_frames=max_gap,
                recovery_after_mask_s=recoveries[0] if recoveries else None,
                unresolved_recovery=recovery_start is not None,
                compute_p50_ms=float(np.median(times)) if times else None,
                compute_p95_ms=float(np.percentile(times, 95)) if times else None)


def run_sequence(video, variant, detector, runtime, sot_runtime, args):
    import cv2
    from deployment.rc_plus2.board import field_server as field

    capture = cv2.VideoCapture(str(video))
    fps = capture.get(cv2.CAP_PROP_FPS)
    count = round(capture.get(cv2.CAP_PROP_FRAME_COUNT))
    if not capture.isOpened() or fps <= 0:
        raise ValueError(f"Unreadable video {video}")
    labels = annotations(video.with_name(video.stem + "_LABELS.mat"), count)
    count = min(count, args.max_frames) if args.max_frames else count
    negative = "BIRD" in video.stem
    directory = args.work / "runs" / args.run_name / video.stem / variant
    directory.mkdir(parents=True, exist_ok=False)
    tracking = field.Tracking(runtime, .75)
    search = field.UavSearch()
    selected = False
    sot_initialized = False
    rows = []
    writer = None
    try:
        for index in range(count):
            ok, frame = capture.read()
            if not ok:
                raise ValueError(f"Video ended early {video} frame {index}")
            frame, unmasked = perturb(frame, labels[index], variant, index, count)
            truth = labels[index][0] if labels[index] and not negative else None
            target_visible = truth is not None and unmasked
            truths = [truth] if target_visible else []
            now = index / fps
            start = perf_counter()
            locked = tracking.target is not None and tracking.state == "tracking"
            full = detector.detect(frame, "uav")
            roi = field.uav_search_roi((0, 0, frame.shape[1], frame.shape[0]), index // field.UAV_SCAN_INTERVAL) if (
                not locked and index % field.UAV_SCAN_INTERVAL == 2) else None
            crops = detector.detect(frame, "uav", roi) if roi is not None else []
            objects = search.candidates(full, now, crops, roi, tracking.target.box if locked else None)
            selected_before = selected
            output = tracking.update(frame, objects, now)
            selected_now = False
            # Simulated operator selects a single confirmed candidate once, without GT.
            # Bird clips never get an operator click; they test acquisition false alarms.
            if not selected and not negative and len(objects) == 1:
                tracking.start(frame, "uav", objects[0][1], now)
                selected = selected_now = True
                output = ("uav", objects[0][1])
            elapsed = (perf_counter() - start) * 1000
            prediction = output[1] if output is not None else None
            score = field.overlap(prediction, truth) if prediction is not None and target_visible else 0.
            center_hit = False
            if prediction is not None and target_visible:
                px, py, pw, ph = prediction
                tx, ty, tw, th = truth
                center_hit = tx <= px + pw / 2 <= tx + tw and ty <= py + ph / 2 <= ty + th
            # Independent standard SOT experiment: one manual GT initialization.
            # This state is never passed into search, detector or deployed Tracking.
            sot_box = None
            sot_initialized_now = False
            if truth is not None:
                rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
                if not sot_initialized:
                    sot_runtime.initialize(rgb, {"init_bbox": truth.copy()})
                    sot_initialized = sot_initialized_now = True
                    sot_box = truth.copy()
                else:
                    sot_box = sot_runtime.track(rgb)["target_bbox"]
            sot_iou = field.overlap(sot_box, truth) if sot_box is not None and target_visible else 0.
            raw_tp, raw_fp, raw_fn = matches(full, truths)
            confirmed_tp, confirmed_fp, _ = matches(objects, truths)
            row = dict(frame=index, time_s=now, target_visible=target_visible, masked=not unmasked,
                       selected_before=selected_before, selected_now=selected_now,
                       state=tracking.state, reason=tracking.association_reason,
                       raw_tp=raw_tp, raw_fp=raw_fp, raw_fn=raw_fn,
                       confirmed_tp=confirmed_tp, confirmed_fp=confirmed_fp,
                       track_iou=score, center_hit=center_hit, compute_ms=elapsed,
                       sot_iou=sot_iou, sot_prediction=sot_box, sot_initialized_now=sot_initialized_now,
                       prediction=prediction, truth=truth, raw_candidates=full, confirmed_candidates=objects)
            rows.append(row)
            if args.video:
                canvas = frame.copy()
                for box, color in ((truth, (230, 180, 0)), (prediction, (0, 220, 80)), (sot_box, (220, 0, 220))):
                    if box is not None:
                        x, y, w, h = map(round, box)
                        cv2.rectangle(canvas, (x, y), (x+w, y+h), color, 1)
                cv2.putText(canvas, f"{video.stem} {variant} {tracking.state} IoU={score:.2f}",
                            (8, 22), cv2.FONT_HERSHEY_SIMPLEX, .43, (255, 255, 255), 1)
                if writer is None:
                    writer = cv2.VideoWriter(str(directory / "preview.mp4"), cv2.VideoWriter_fourcc(*"mp4v"), fps,
                                             canvas.shape[1::-1])
                    if not writer.isOpened():
                        raise RuntimeError("MP4 encoder failed")
                writer.write(canvas)
            if index in {0, count // 2, count - 1}:
                cv2.imwrite(str(directory / f"frame_{index:04d}.jpg"), frame)
    finally:
        capture.release()
        if writer is not None:
            writer.release()
    with (directory / "frames.jsonl").open("w") as stream:
        for row in rows:
            stream.write(json.dumps(row) + "\n")
    summary = dict(sequence=video.stem, variant=variant, fps=fps, original_frames=len(labels),
                   video_sha256=sha(video), annotation_sha256=sha(video.with_name(video.stem + "_LABELS.mat")),
                   **summarize(rows))
    (directory / "summary.json").write_text(json.dumps(summary, indent=2))
    print(json.dumps(summary), flush=True)
    return summary


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work", type=Path, default=Path("/media/stafff/data2/UDTA_validation/complex_20261207"))
    parser.add_argument("--run-name", default="deployment_rgb_v1")
    parser.add_argument("--variants", nargs="+", default=["clean", "low_light", "motion_blur", "haze", "occlusion"],
                        choices=["clean", "low_light", "motion_blur", "haze", "occlusion"])
    parser.add_argument("--sequences", nargs="+")
    parser.add_argument("--max-frames", type=int, default=0)
    parser.add_argument("--video", action="store_true")
    args = parser.parse_args()
    configure_vendor(args.work)
    import cv2
    import onnxruntime
    from deployment.manifold3.tensorrt_detect import OnnxCpu
    from deployment.rc_plus2.board import field_server as field
    from deployment.rc_plus2.board.letrack_runtime import ExportedLETrack

    cv2.setNumThreads(1)
    models = ROOT / "output/deployment/field_vision_models"
    # Use the exact deployed one-to-one detector head rather than a PT proposal head.
    detector = field.Detectors.__new__(field.Detectors)
    detector.options = SimpleNamespace(uav_model=models / "uav_field.onnx")
    detector.uav, detector.person = OnnxCpu(detector.options.uav_model), None
    runtime = ExportedLETrack(models / "letrack_cold.onnx", models / "letrack_warm.onnx")
    sot_runtime = ExportedLETrack(models / "letrack_cold.onnx", models / "letrack_warm.onnx")
    run = args.work / "runs" / args.run_name
    run.mkdir(parents=True, exist_ok=False)
    metadata = dict(command=sys.argv, source_root=str(ROOT), backend="CPUExecutionProvider",
                    onnxruntime=onnxruntime.__version__, label_coordinates="MATLAB xywh converted x,y minus one",
                    selection="one simulated click on first sole confirmed candidate, no GT used",
                    separate_sot="one GT initialization, independent runtime, initialization frame excluded from SOT metrics",
                    scope="UAV branch, no auxiliary COCO suppression, no frame skipping or flight dynamics",
                    annotation_reader="numeric MCOS matrices; preserves multiple boxes; exact video frame-count assertion",
                    hashes={str(p.relative_to(ROOT)): sha(p) for p in [Path(__file__),
                        ROOT / "deployment/rc_plus2/board/field_server.py",
                        ROOT / "deployment/rc_plus2/board/letrack_runtime.py",
                        ROOT / "deployment/manifold3/tensorrt_detect.py", *models.glob("*.onnx")]})
    (run / "metadata.json").write_text(json.dumps(metadata, indent=2))
    videos = sorted((args.work / "raw/halmstad").glob("*.mp4"))
    if args.sequences:
        videos = [p for p in videos if p.stem in args.sequences]
    if not videos:
        raise ValueError("No matching input sequences")
    summaries = []
    try:
        for video in videos:
            for variant in (["clean"] if "BIRD" in video.stem else args.variants):
                summaries.append(run_sequence(video, variant, detector, runtime, sot_runtime, args))
                (run / "summary.json").write_text(json.dumps(summaries, indent=2))
        with (run / "summary.csv").open("w", newline="") as output:
            writer = csv.DictWriter(output, fieldnames=summaries[0].keys())
            writer.writeheader()
            writer.writerows(summaries)
    finally:
        runtime.close()
        sot_runtime.close()
        detector.uav.close()


if __name__ == "__main__":
    main()
