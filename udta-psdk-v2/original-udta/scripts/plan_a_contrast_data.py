"""Extract unlabeled local image evidence for paired offline review."""
import json
from pathlib import Path
import cv2
import numpy as np
from scripts.plan_a_gap_replay import ROOT, OUT as PRIOR, EXTRA, WINDOWS, FRESH, replay, source_canvas
from scripts.plan_a_gap_score import center

OUT=Path("output/plan_a_contrast_20261215")
UNSEEN=[(n,110) for n in (1,3,7,13,17,20,28,32,36,50)]+[(10,900),(24,900),(40,900),(44,320),(48,320),(5,900)]
GROUPS=dict(development=EXTRA,contrast=WINDOWS,transfer=FRESH,holdout=UNSEEN)


def crops(n,rows):
    cap=cv2.VideoCapture(str(ROOT/"videos"/f"Clip_{n}.mov"))
    frames={r["index"]:r for r in rows}
    patches=[]
    try:
        for i in range(max(frames)+1):
            if not cap.grab():
                raise ValueError("Missing source")
            if i not in frames:
                continue
            hint=frames[i]["profiles"]["uniform"]["hint"]
            if not hint:
                patches.append(np.zeros((33,33),np.uint8))
                continue
            ok,im=cap.retrieve()
            if not ok:
                raise ValueError("Decode error")
            canvas,_,_=source_canvas(im,[])
            gray=cv2.cvtColor(canvas,cv2.COLOR_BGR2GRAY)
            patches.append(cv2.getRectSubPix(gray,(33,33),center(hint)))
    finally:
        cap.release()
    return np.stack(patches)


if __name__=="__main__":
    cv2.setNumThreads(1)
    OUT.mkdir(exist_ok=True,parents=True)
    for group,windows in GROUPS.items():
        patches={}
        for n,start in windows:
            key=f"Clip_{n}_{start}"
            if group=="holdout":
                rows=replay(n,start,{"uniform":list(range(36))})
                (OUT/(key+".json")).write_text(json.dumps(rows))
            else:
                rows=json.loads((PRIOR/(key+".json")).read_text())
            patches[key]=crops(n,rows)
        np.savez_compressed(OUT/(group+".npz"),**patches)
        print(group,flush=True)
