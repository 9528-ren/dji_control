"""Offline conservative comparison on stored imagery. Coordinates only, no device/selection APIs."""
from time import perf_counter
import json
import cv2
from scripts.plan_a_motion_probe import ROOT,FRED,records,source_canvas,motion
from scripts.plan_a_residual import residual_candidates
from scripts.plan_a_review_regions import review
from scripts.plan_a_localization_report import report


def propose(current,history,original,area):
    """history keys are source-frame lags. All frames must be the same active grayscale geometry."""
    l,t,right,bottom=area
    lags=(3,6) if original else (1,3)
    if (current.shape!=(bottom-t,right-l) or
        any(k not in history or history[k].shape!=current.shape for k in lags)):
        return list(original),None,"invalid_history"
    past=[history[k] for k in lags]
    candidates,status=(motion if original else residual_candidates)(current,past)
    mapped=[[a+l,y+t,u+l,v+t,energy] for a,y,u,v,energy in candidates]
    if original:
        adjusted,_=review(original,mapped,area)
        return adjusted,None,status
    # Experimental display only. No detector score is invented from motion energy.
    if mapped and mapped[0][4]>=3:
        return [],dict(rect=mapped[0][:4],energy=mapped[0][4],review_only=True),status
    return [],None,status


def main():
    cv2.setNumThreads(1)
    meta={(r["sequence_id"],r["frame_index"]):r for r in records(FRED)}
    rows=[]
    for split in ("holdout_extra","remaining"):
        for r in records(ROOT/(split+"_motion.jsonl")):
            seq=r["group"]
            i=int(r["id"].split("_")[-1])
            frames={}
            for k in ((0,3,6) if r["before"] else (0,1,3)):
                if (seq,i-k) not in meta:
                    continue
                full,_,area=source_canvas(cv2.imread(meta[seq,i-k]["image"]),[])
                l,t,u,v=area
                frames[k]=cv2.cvtColor(full[t:v,l:u],cv2.COLOR_BGR2GRAY)
            start=perf_counter()
            revised,hint,status=propose(frames.pop(0),frames,r["before"],area)
            ms=(perf_counter()-start)*1000
            rows.append(dict(id=r["id"],group=seq,gt=r["gt"],before=r["before"],
                             after=revised+([hint["rect"]] if hint else []),hint=hint,status=status,ms=ms))
    (ROOT/"passive_fred.jsonl").write_text("".join(json.dumps(r)+"\n" for r in rows))
    results=report(rows)
    (ROOT/"passive_fred.json").write_text(json.dumps(results,indent=2)+"\n")
    print(results)


if __name__=="__main__":
    main()
