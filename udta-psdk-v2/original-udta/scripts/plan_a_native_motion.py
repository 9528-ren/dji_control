"""Replay actual adjacent frames. Compare background registration on a moving camera."""
from scripts.plan_a_passive_review import propose
import argparse
import json
from hashlib import sha256
from time import perf_counter
import cv2
from scripts.plan_a_box_eval import MANIFEST, ROOT, records, source_canvas
from scripts.plan_a_motion_probe import motion
from scripts.plan_a_residual import residual_candidates
from scripts.plan_a_review_regions import review
from scripts.plan_a_region_score import score


def main():
    p=argparse.ArgumentParser()
    mode=p.add_mutually_exclusive_group()
    mode.add_argument("--passive",action="store_true")
    mode.add_argument("--residual",action="store_true")
    p.add_argument("--offset",action="store_true")
    args=p.parse_args()
    prefix=("offset_" if args.offset else "")+("passive" if args.passive else "residual" if args.residual else "native")
    cv2.setNumThreads(1)
    meta={r["id"]:r for r in records(MANIFEST) if r.get("source")=="NPS-Drones" and r["split"]=="test"}
    samples=list(records(ROOT/("offset.jsonl" if args.offset else "holdout.jsonl")))
    combined=[]
    for clip in ("Clip_10","Clip_40","Clip_48"):
        rows={meta[r["id"]]["frame_index"]:r for r in samples if r["group"]==clip}
        cap=cv2.VideoCapture(meta[rows[min(rows)]["id"]]["original_video"])
        needed={i-lag for i in rows for lag in ((0,1,3,6) if args.passive else (0,1,3))}
        window={}
        data=[]
        try:
            for i in range(max(rows)+1):
                if not cap.grab():
                    raise ValueError(f"Cannot decode {i}")
                if i not in needed:
                    continue
                ok,im=cap.retrieve()
                if not ok:
                    raise ValueError("Missing video frame")
                frame,_,area=source_canvas(im,[])
                l,t,right,b=area
                window[i]=cv2.cvtColor(frame[t:b,l:right],cv2.COLOR_BGR2GRAY)
                if i not in rows:
                    continue
                row=rows[i]
                if sha256(im.tobytes()).hexdigest()!=meta[row["id"]]["decoded_sha256"]:
                    raise ValueError("Source hash mismatch")
                start=perf_counter()
                old=row["boxes"]["r3"]
                review_hint=None
                if args.passive:
                    adjusted,review_hint,status=propose(window[i],{i-k:v for k,v in window.items() if k<i},old,area)
                    hint=review_hint["rect"] if review_hint else None
                    boxes=[]
                else:
                    method=residual_candidates if args.residual else motion
                    candidates,status=method(window[i],[window[i-1],window[i-3]]) if i else ([],"missing")
                    boxes=[[x+l,y+t,u+l,v+t,s] for x,y,u,v,s in candidates]
                    adjusted,hint=review(old,boxes,area)
                    if args.residual:
                        adjusted=old
                        hint=next((p for p in boxes if p[4]>=3 and not any(
                            a<=p[0]+7<=u and d<=p[1]+5<=v for a,d,u,v,_ in old)),None)
                elapsed=1000*(perf_counter()-start)
                data.append(dict(id=row["id"],group=clip,gt=row["gt"],before=old,
                                 after=adjusted+([hint] if hint else []),status=status,
                                 hint=review_hint,proposals=boxes,ms=elapsed))
                window.clear()
        finally:
            cap.release()
        print(clip,score(data),flush=True)
        combined.extend(data)
    (ROOT/(prefix+".jsonl")).write_text("".join(json.dumps(r)+"\n" for r in combined))
    (ROOT/(prefix+".json")).write_text(json.dumps(score(combined),indent=2)+"\n")


if __name__=="__main__":
    main()
