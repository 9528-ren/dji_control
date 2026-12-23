"""Score the deployed one-to-one UAV detector on deterministic MIDGARD images.

Image subsets do not preserve temporal continuity, so no tracking or temporal
confirmation scores are computed. Full+tiled is an offline coverage experiment
using the existing ten search ROIs, not deployment's per-frame schedule.
"""
import argparse
import csv
import json
from pathlib import Path
from time import perf_counter
from types import SimpleNamespace

from validate_complex_uav import ROOT, configure_vendor, matches, sha


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work", type=Path, default=Path("/media/stafff/data2/UDTA_validation/complex_20261207"))
    parser.add_argument("--run-name", default="midgard_detection_v1")
    args = parser.parse_args()
    configure_vendor(args.work)
    import cv2
    import numpy as np
    from deployment.manifold3.tensorrt_detect import OnnxCpu
    from deployment.rc_plus2.board import field_server as field

    cv2.setNumThreads(1)
    output = args.work / "runs" / args.run_name
    output.mkdir(parents=True, exist_ok=False)
    model = ROOT / "output/deployment/field_vision_models/uav_field.onnx"
    detector = field.Detectors.__new__(field.Detectors)
    detector.options = SimpleNamespace(uav_model=model)
    detector.uav, detector.person = OnnxCpu(model), None
    rows, previews = [], []
    try:
        root = args.work / "raw/midgard"
        for source in sorted(root.glob("*/*/images/*.png")):
            scene = str(source.parent.parent.relative_to(root))
            label = source.parent.parent / "annotation" / ("annot_" + source.stem.split("_")[-1] + ".csv")
            image = cv2.imread(str(source))
            if image is None:
                raise ValueError(source)
            h, w = image.shape[:2]
            truths, ignored = [], []
            for entry in csv.reader(label.read_text().splitlines()):
                if not entry:
                    continue
                target_id, x, y, bw, bh, distance, sigma = map(float, entry)
                box = field.clip_box([x, y, bw, bh], image.shape)
                if bw <= 0 or bh <= 0 or box is None:
                    ignored.append(entry)
                else:
                    truths.append(box)
            # Zero/invalid annotated targets may still be in the image, so do not
            # count their detections as false positives; exclude these whole images.
            if ignored:
                rows.append(dict(scene=scene, image=source.name, excluded=True, reason="invalid_or_fully_outside_GT"))
                continue
            start = perf_counter()
            full = [r for r in detector.detect(image, "uav") if r[2] >= .25]
            full_ms = (perf_counter() - start) * 1000
            tiled = list(full)
            for index in range(10):
                roi = field.uav_search_roi((0, 0, w, h), index)
                crop = [r for r in detector.detect(image, "uav", roi) if r[2] >= .25]
                tiled = field.merge_uav_views(tiled, crop)
            coverage_ms = (perf_counter() - start) * 1000
            modes = {}
            for name, predictions in (("full", full), ("full_plus_10_rois", tiled)):
                tp, fp, fn = matches(predictions, truths)
                modes[name] = dict(tp=tp, fp=fp, fn=fn)
            rows.append(dict(scene=scene, image=source.name, excluded=False, truths=truths,
                             full=full, tiled=tiled, metrics=modes, full_ms=full_ms, coverage_ms=coverage_ms))
            if sum(r.get("scene") == scene for r in previews) < 3:
                canvas = image.copy()
                for boxes, color in ((truths, (220, 180, 0)), ([r[1] for r in tiled], (0, 220, 70))):
                    for x, y, bw, bh in boxes:
                        x, y, bw, bh = map(round, (x, y, bw, bh))
                        cv2.rectangle(canvas, (x, y), (x+bw, y+bh), color, 1)
                cv2.putText(canvas, scene + " " + source.stem, (5, 20), 0, .4, (0, 255, 255), 1)
                dest = output / (scene.replace("/", "_") + "_" + source.stem + ".jpg")
                cv2.imwrite(str(dest), canvas)
                previews.append(dict(scene=scene, path=dest))
        (output / "images.json").write_text(json.dumps(rows, indent=2))
        summaries = []
        for scene in sorted({r["scene"] for r in rows}):
            valid = [r for r in rows if r["scene"] == scene and not r["excluded"]]
            for mode in ("full", "full_plus_10_rois"):
                tp, fp, fn = (sum(r["metrics"][mode][k] for r in valid) for k in ("tp", "fp", "fn"))
                summaries.append(dict(scene=scene, mode=mode, evaluated_images=len(valid),
                    excluded_images=sum(r["scene"] == scene and r["excluded"] for r in rows),
                    targets=tp+fn, tp=tp, fp=fp, fn=fn, recall=tp/(tp+fn) if tp+fn else None,
                    precision=tp/(tp+fp) if tp+fp else None,
                    inference_p50_ms=float(np.median([r["full_ms" if mode == "full" else "coverage_ms"] for r in valid]))))
        (output / "summary.json").write_text(json.dumps(summaries, indent=2))
        (output / "metadata.json").write_text(json.dumps(dict(model=str(model), model_sha256=sha(model),
            script_sha256=sha(Path(__file__)), backend="CPUExecutionProvider", conf=.25, iou=.5,
            truths="official CSV boxes clipped to image; invalid annotation images excluded",
            scope="static detection only, full+10 ROIs is offline exhaustive coverage, no temporal claims"), indent=2))
        print(json.dumps(summaries, indent=2))
    finally:
        detector.uav.close()


if __name__ == "__main__":
    main()
