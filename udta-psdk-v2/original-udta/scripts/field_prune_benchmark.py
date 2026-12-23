"""Verify exact-box pre-merge pruning at the frozen refinement threshold."""
import json

import cv2
import numpy as np
import torch
from scripts.field_candidate_consensus import OUTPUT
from scripts.field_focus_benchmark import measure, thresholded
from scripts.field_p2_evaluate import Detector
from scripts.field_precision_benchmark import frames
from scripts.tiny_uav_eval import INITIAL, FIXED
from scripts.tiny_uav_focus import detect_global


def main():
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    detector=Detector(INITIAL,640)
    stats=[]
    for index,(group,row,image) in enumerate(frames()):
        if index==0:
            detect_global(detector,image,FIXED)
        if group!="field" and index%3:
            continue
        methods=(False,True) if index%2 else (True,False)
        runs={prune:measure(lambda:detect_global(detector,image,FIXED,prune_before_merge=prune)) for prune in methods}
        normal,normal_ms=runs[False]
        optimized,pruned_ms=runs[True]
        same=thresholded(normal[0])==thresholded(optimized[0]) and normal[1]==optimized[1]
        stats.append(dict(id=row["id"],group=group,normal_ms=normal_ms,pruned_ms=pruned_ms,exact=same))
        if len(stats)%30==0:
            print("Prune benchmark",len(stats),flush=True)
    data=np.array([(r["normal_ms"],r["pruned_ms"]) for r in stats])
    summary=dict(frames=len(stats),exact=sum(r["exact"] for r in stats),
                 median_ms=dict(zip(("normal","pruned"),map(float,np.median(data,axis=0)))),
                 p95_ms=dict(zip(("normal","pruned"),map(float,np.percentile(data,95,axis=0)))),
                 threshold=FIXED,records=stats)
    (OUTPUT/"prune.json").write_text(json.dumps(summary,indent=2))
    print("PRUNE_COMPLETE",summary["exact"],summary["frames"],summary["median_ms"],flush=True)


if __name__=="__main__":
    main()
