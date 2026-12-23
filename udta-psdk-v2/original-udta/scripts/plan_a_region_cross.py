"""Cross-video check of frozen localization and optional temporal hints."""
import json
from pathlib import Path
from time import perf_counter

import cv2
from scripts.plan_a_box_eval import MANIFEST, ROOT, load_rows, records, source_canvas
from scripts.plan_a_motion_probe import motion
from scripts.plan_a_region_score import score
from scripts.plan_a_review_regions import review,local_region


def cross():
    cv2.setNumThreads(1)
    folder=Path("/media/stafff/data2/UDTA_validation/uav_follow_fix_20261210/board_input")
    files={r["frame"]:folder/r["file"] for r in json.loads((folder/"regression.json").read_text())}
    nps={r["id"]:r for r in records(MANIFEST) if r.get("source")=="NPS-Drones" and r["split"]=="test"}
    for holdout in (False,True):
        for im,area,row in load_rows(holdout):
            uid=row["id"]
            if not holdout and row["group"]!="far":
                continue
            l,t,r,b=area
            def gray(i):
                return cv2.cvtColor(i[t:b,l:r],cv2.COLOR_BGR2GRAY)
            history=[]
            for lag in (5,10):
                if holdout:
                    item=nps[uid]
                    old=nps.get(uid.rsplit("_",1)[0]+f"_{item['frame_index']-lag:05d}")
                    if not old or old["sequence_id"]!=item["sequence_id"]:
                        break
                    previous=source_canvas(cv2.imread(old["image"]),[])[0]
                else:
                    prev=files.get(int(uid.split("_")[-1])-lag)
                    if not prev:
                        break
                    previous=cv2.imread(str(prev))
                history.append(gray(previous))
            original=row["boxes"]["r3"]
            start=perf_counter()
            local=[local_region(im,area,x)[0] for x in original]
            regions,status=motion(gray(im),history) if len(history)==2 else ([],"missing")
            mapped=[[x+l,y+t,u+l,v+t,e] for x,y,u,v,e in regions]
            adjusted,hint=review(local,mapped,area)
            ms=1000*(perf_counter()-start)
            yield dict(group=row["group"],id=uid,gt=row["gt"],before=original,
                       after=adjusted+([hint] if hint else []),status=status,ms=ms)


if __name__=="__main__":
    rows=list(cross())
    (ROOT/"cross.jsonl").write_text("".join(json.dumps(row)+"\n" for row in rows))
    summary={name:score([r for r in rows if r["group"]==name]) for name in sorted({r["group"] for r in rows})}
    (ROOT/"cross.json").write_text(json.dumps(summary,indent=2)+"\n")
    print(summary)
