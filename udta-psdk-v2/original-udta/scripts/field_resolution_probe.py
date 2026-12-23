"""Compare two source resolutions on reviewed flight frames at a frozen operating point."""
import hashlib
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np
import torch

from scripts.compare_small_eval import infer
from scripts.field_p2_evaluate import Detector
from scripts.field_p2_verify_roi import refine
from scripts.public_joint_eval import box_iou
from scripts.tiny_uav_eval import field_rows


def inspect_stage(truth, boxes, threshold):
    qualified = [box for box in boxes if box[4] >= threshold]
    overlaps = box_iou([truth], [box[:4] for box in boxes])[0] if boxes else []
    hit = any(iou >= .5 and box[4] >= threshold for box, iou in zip(boxes, overlaps))
    return dict(hit=hit, unmatched=len(qualified) - int(hit),
                max_cached_iou=float(max(overlaps, default=0)), candidates=len(boxes))


def annotated_crop_probe(detector, image, truth, side, threshold):
    height, width = image.shape[:2]
    x = max(0, min(width - side, round((truth[0] + truth[2] - side) / 2)))
    y = max(0, min(height - side, round((truth[1] + truth[3] - side) / 2)))
    boxes = detector.predict(image[y:y + side, x:x + side])
    local_truth = [truth[0] - x, truth[1] - y, truth[2] - x, truth[3] - y]
    stats = inspect_stage(local_truth, boxes, threshold)
    stats['truth_fully_inside'] = min(local_truth[:2]) >= 0 and max(local_truth[2:]) <= side
    return stats


def main():
    root = Path(__file__).resolve().parents[1]
    policy = json.loads((root / 'output/field_p2_20261208/roi_tiled_frozen.json').read_text())
    weights = root / 'output/field_p2_20261208/export/uav_p2.pt'
    sha = hashlib.sha256(weights.read_bytes()).hexdigest()
    assert sha == policy['weights_sha256']
    detector = Detector(weights, 640)
    cv2.setNumThreads(2)
    torch.set_num_threads(4)
    detector.predict(np.zeros((640, 640, 3), dtype=np.uint8))
    frames = []
    widths = (1920, 3840)
    for index, row in enumerate(field_rows()):
        image = cv2.imread(row['image'])
        assert image.shape[:2] == (2160, 3840)
        assert len(row['boxes']) == 1
        entry = dict(id=row['id'], sequence=row['sequence_id'], time_s=row['timestamp_s'])
        for width in (widths if index % 2 == 0 else reversed(widths)):
            torch.cuda.synchronize()
            start = perf_counter()
            proposals, views = infer(detector, image, 'tiles640_border', tile_source_width=width)
            final, crops = refine(detector, image, proposals)
            torch.cuda.synchronize()
            elapsed_ms = (perf_counter() - start) * 1000
            entry[str(width)] = dict(
                first=inspect_stage(row['boxes'][0], proposals, policy['threshold']),
                final=inspect_stage(row['boxes'][0], final, policy['threshold']),
                views=views, refinement_views=len(crops), elapsed_ms=elapsed_ms)
        entry['annotated_center_diagnostic'] = {
            str(side): annotated_crop_probe(detector, image, row['boxes'][0], side, policy['threshold'])
            for side in (320, 640)
        }
        frames.append(entry)
    summary = {}
    for width in widths:
        values = [row[str(width)] for row in frames]
        final = [v['final'] for v in values]
        tp = sum(s['hit'] for s in final)
        fp = sum(s['unmatched'] for s in final)
        summary[str(width)] = dict(frames=len(final), tp=tp, fp=fp, precision=tp/(tp+fp) if tp+fp else 0,
            recall=tp/len(final), median_ms=float(np.median([v['elapsed_ms'] for v in values])),
            p95_ms=float(np.percentile([v['elapsed_ms'] for v in values], 95)),
            correct_box_any_cached_score=sum(s['max_cached_iou'] >= .5 for s in final))
    result = dict(weights_sha256=sha, network_size=640, proposal_floor=.05,
        threshold=policy['threshold'], matching_iou=.5, hardware=torch.cuda.get_device_name(),
        scope='One reused flight. Reviewed positives only. Includes serial detection and refinement; excludes decode and tracking.',
        annotated_center_diagnostic='Original-pixel square around human box center. One 640-input inference. Excluded from automatic metrics.',
        summary=summary, frames=frames)
    path = root / 'output/field_resolution_20261208/resolution.json'
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(result, indent=2))
    print(json.dumps(summary, indent=2), flush=True)


if __name__ == '__main__':
    main()
