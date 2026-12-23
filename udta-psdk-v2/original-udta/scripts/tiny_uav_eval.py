"""Compare small-target training at fixed settings and AFOD-style offline video detection."""
from collections import defaultdict
import hashlib
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np
import torch
from scripts.compare_small_eval import summarize
from scripts.field_p2_evaluate import Detector
from scripts.public_joint_eval import match
from scripts.tiny_uav_focus import FocusDetector, detect_global
from scripts.tiny_uav_train import INITIAL, RUN, WORK
from scripts.field_p2_prepare import ROOT

OUT = WORK / "evaluation"
THRESHOLDS = (.15,.25,.35,.45,.55,.65,.75,.85,.90,.95)
FIXED = .55
FIELD = ROOT / "output/field_review_20261208_r2"


def load_lines(path):
    return [json.loads(line) for line in path.read_text().splitlines()]


def record(row, frame, predictions, seconds, passes, **extra):
    height, width = frame.shape[:2]
    return dict(id=row["id"], sequence=row.get("sequence_id"), time_s=row.get("timestamp_s"),
                frame_index=row.get("frame_index"), truth=row["boxes"], predictions=predictions,
                width=width, height=height, milliseconds=seconds*1000, passes=passes, **extra)


def image_run(name, detector, rows, threshold=None, focus=False):
    path = OUT / f"{name}.jsonl"
    if path.exists():
        result = load_lines(path)
        assert [r["id"] for r in result] == [r["id"] for r in rows], path
        return result
    previous = None
    tracker = None
    records = []
    with path.with_suffix(".partial").open("w") as stream:
        for i, row in enumerate(rows):
            frame = cv2.imread(row["image"])
            if frame is None:
                raise FileNotFoundError(row["image"])
            state = "global"
            roi = None
            if focus and row["sequence_id"] != previous:
                tracker = FocusDetector(detector,threshold)
                previous = row["sequence_id"]
            torch.cuda.synchronize()
            start = perf_counter()
            if focus:
                predictions, passes, state, roi = tracker.predict(frame,row["timestamp_s"])
            else:
                predictions, passes = detect_global(detector,frame)
            torch.cuda.synchronize()
            r = record(row,frame,predictions,perf_counter()-start,passes,state=state,roi=roi)
            records.append(r)
            stream.write(json.dumps(r)+"\n")
            if i % 200 == 0:
                print(name,i,len(rows),flush=True)
    path.with_suffix(".partial").replace(path)
    return records


def score(records, threshold):
    summary = summarize(records,threshold,"tiles640_border")
    timing = [r["milliseconds"] for r in records]
    summary.update(threshold=threshold,median_ms=float(np.median(timing)),
                   p95_ms=float(np.percentile(timing,95)),mean_model_calls=float(np.mean([r["passes"] for r in records])),
                   local_frames=sum(r["state"]=="local" for r in records))
    return summary


def field_rows():
    truth = json.loads((FIELD/"exports/field_test_20261208_120306/manifest.json").read_text())
    assert len(truth)==39 and all(r["review"]["status"]=="reviewed_positive" for r in truth)
    return [dict(id=r["id"],sequence_id=r["source_id"],frame_index=r["frame"],timestamp_s=r["time_s"],
                 boxes=r["review"]["boxes"],image=str(FIELD/r["image"]),source_path=r["source_path"]) for r in truth]


def fred_rows():
    manifest = ROOT/"output/small_hardneg_20261208_r2/prepared/test_manifest.jsonl"
    groups = defaultdict(list)
    for r in load_lines(manifest):
        if r["sequence_id"]!="187":
            groups[r["sequence_id"]].append(r)
    result = []
    for _, rows in sorted(groups.items()):
        rows.sort(key=lambda r:r["frame_index"])
        select = {round(t*30/12) for t in range(int((len(rows)-1)/30*12)+1)}
        result.extend(r for i,r in enumerate(rows) if i in select)
    assert len(result)==1008
    return result


def main():
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    OUT.mkdir(exist_ok=True)
    rows=load_lines(WORK/"manifest.jsonl")
    validation=[r for r in rows if r["split"]=="val"]
    nps_test=[r for r in rows if r["split"]=="test"]
    field=field_rows()
    fred=fred_rows()
    new = Detector(RUN/"weights/best.pt",640)
    old = Detector(INITIAL,640)
    val_records=image_run("new_nps_val",new,validation)
    curve={str(t):score(val_records,t) for t in THRESHOLDS}
    eligible=[s for s in curve.values() if s["precision"]>=.9 and s["recall"]>=.9]
    choice=max(eligible or list(curve.values()),key=lambda s:(s["small_f2"],s["precision"]))
    threshold=choice["threshold"]
    freeze=dict(checkpoint=str(RUN/"weights/best.pt"),
                sha256=hashlib.sha256((RUN/"weights/best.pt").read_bytes()).hexdigest(),
                nps_validation=choice,baseline_threshold=FIXED,new_threshold=threshold,curve=curve,
                eligibility="Use NPS validation only. Prefer precision and recall >=.9, maximize small F2. If none qualify, highest small F2 is diagnostic.",
                temporal="Five consistent global frames, 5/12s timeout, 1s global refresh, local ROI scale 12/8, no motion requirement.")
    (WORK/"policy.json").write_text(json.dumps(freeze,indent=2))
    export_choice = dict(weights=freeze["checkpoint"],weights_sha256=freeze["sha256"],
                         size=640,mode="tiles640_border",threshold=threshold)
    (WORK/"frozen.json").write_text(json.dumps(dict(choice=export_choice),indent=2))
    results={}
    for stage, items in [("nps_test",nps_test),("field",field),("fred_outdoor",fred)]:
        baseline=image_run("old_"+stage,old,items)
        updated=image_run("new_"+stage,new,items)
        results[stage] = dict(prior_fixed=score(baseline,FIXED),new_fixed=score(updated,FIXED),
                              new_calibrated=score(updated,threshold))
    # A controlled AFOD comparison using the unchanged detector thresholds on sequential frames.
    focus=image_run("focus_fred_outdoor",new,fred,threshold,focus=True)
    results["fred_outdoor"]["focus_calibrated"]=score(focus,threshold)
    (WORK/"results.json").write_text(json.dumps(results,indent=2))
    print("EVALUATION_COMPLETE",flush=True)


if __name__=="__main__":
    main()
