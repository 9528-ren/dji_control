"""Compare serialized FP16 and FP32 at identical detection settings."""
import json
from pathlib import Path

import cv2
import numpy as np
import torch

from scripts.field_candidate_consensus import OUTPUT
from scripts.field_focus_benchmark import field_frames, guarded, measure, pair_check, timed_boxes
from scripts.field_p2_evaluate import Detector
from scripts.tiny_uav_eval import INITIAL, FIXED, WORK, fred_rows, load_lines, score
from scripts.tiny_uav_focus import detect_global


class HalfDetector(Detector):
    def predict(self,image):
        result=self.model.predict(image,imgsz=self.size,conf=.05,iou=.45,device=0,
                                  rect=False,verbose=False,max_det=300,nms=False,quantize=16)[0]
        assert self.model.predictor.model.fp16,"FP16 inference was not enabled"
        rows=result.boxes.data.cpu().numpy()
        return rows[rows[:,5]==0,:5].tolist()


def frames():
    for path in sorted((WORK/"replay_prior_weight").glob("*.json")):
        for i,(row,image) in enumerate(field_frames(path)):
            if i%24==0 or row["truth"] is not None:
                yield "field", row, image
    for name,rows,step in [
        ("fred",fred_rows(),12),
        ("nps",[r for r in load_lines(WORK/"manifest.jsonl") if r["split"]=="test"],12)
    ]:
        for row in rows[::step]:
            image=cv2.imread(row["image"])
            if image is None:
                raise FileNotFoundError(row["image"])
            yield name,dict(id=row["id"],sequence=row["sequence_id"],time_s=row["timestamp_s"],
                           width=row["width"],height=row["height"],truth=row["boxes"]),image


def main():
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    detectors={"fp32":Detector(INITIAL,640),"fp16":HalfDetector(INITIAL,640)}
    stats={name:{key:[] for key in detectors} for name in ["field","fred","nps"]}
    checks=[]
    for index,(group,row,image) in enumerate(frames()):
        if index==0:
            for detector in detectors.values():
                detect_global(detector,image,FIXED)
        predictions={}
        for key in tuple(detectors)[::1 if index%2 else -1]:
            result,elapsed=measure(lambda:detect_global(detectors[key],image,FIXED))
            predictions[key]=result[0]
            stats[group][key].append(timed_boxes(row,result,elapsed,"global"))
        checks.append(dict(id=row["id"],group=group,**pair_check(predictions["fp32"],predictions["fp16"])))
        if index%50==0:
            print("Precision benchmark",index,group,flush=True)
    results={}
    for group,records in stats.items():
        results[group]={}
        for key,rows in records.items():
            summary=score([r for r in rows if r["truth"] is not None],FIXED)
            summary.update(sample_count=len(rows),
                           full_sample_median_ms=float(np.median([r["milliseconds"] for r in rows])),
                           full_sample_p95_ms=float(np.percentile([r["milliseconds"] for r in rows],95)))
            results[group][key]=summary
    (OUTPUT/"mixed_precision.json").write_text(json.dumps(dict(results=results,parity=checks,
        scope="Same checkpoint and 0.55 output threshold on matched samples, RTX4060. FP16 used in model inference. Neither setting selected on field truth."),indent=2))
    print("PRECISION_COMPLETE",{s:{name:(r["tp"],r["fp"],round(r["full_sample_median_ms"],1))
          for name,r in group.items()} for s,group in results.items()},flush=True)
    detector=detectors["fp32"]
    records=[]
    for path in sorted((WORK/"replay_prior_weight").glob("*.json")):
        focus=guarded(detector)
        for i,(row,image) in enumerate(field_frames(path)):
            (boxes,calls,state,roi),elapsed=measure(lambda:focus.predict(image,row["time_s"]))
            records.append(timed_boxes(row,(boxes,calls),elapsed,state,roi))
            if i%200==0:
                print("Serial guarded AFOD",path.stem,i,flush=True)
    assert len(records)==871
    summary=score([r for r in records if r["truth"] is not None], FIXED)
    summary.update(video_frames=len(records),
                   video_median_ms=float(np.median([r["milliseconds"] for r in records])),
                   video_p95_ms=float(np.percentile([r["milliseconds"] for r in records],95)),
                   video_mean_calls=float(np.mean([r["passes"] for r in records])),
                   states={state:sum(r["state"]==state for r in records) for state in ("local","global","fallback")})
    (OUTPUT/"guarded_serial.json").write_text(json.dumps(summary,indent=2))
    (OUTPUT/"guarded_serial.jsonl").write_text("".join(json.dumps(r)+"\n" for r in records))
    print("GUARDED_SERIAL_COMPLETE",summary["tp"],summary["fp"],flush=True)


if __name__=="__main__":
    main()
