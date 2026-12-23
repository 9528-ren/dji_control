"""One candidate maximum. Compare scale and clutter changes at fixed motion locations."""
import json
from collections import Counter
import numpy as np
from scripts.plan_a_contrast_data import GROUPS,OUT,PRIOR
from scripts.plan_a_gap_score import center,motion,pairs


def adjust(patch,base,energy):
    if patch.shape!=(33,33):
        raise ValueError("Patch geometry")
    diff=np.abs(patch.astype(np.float32)-np.median(patch))
    noise=float(np.median(diff))
    peak=float(diff[12:21,12:21].max())
    mask=diff[8:25,8:25]>max(6,.4*peak)
    yy,xx=np.where(mask)
    if peak<3*max(1,noise) or (len(xx)>85 and energy<6):
        return None,"clutter"
    if not len(xx) or energy>=24:
        return base,"unchanged"
    width,height=np.ptp(xx)+1,np.ptp(yy)+1
    if width<=5 and height<=5 and noise<=5:
        w,h=8,8
    elif width>=12 and height>=5 and noise<=5 and len(xx)>=15:
        w,h=22,17
    else:
        return base,"unchanged"
    x,y=center(base)
    return [x-w/2,y-h/2,x+w/2,y+h/2],"resize"


def measure(rows,crops):
    result=Counter()
    details=[]
    for t,(r,patch) in enumerate(zip(rows,crops,strict=True)):
        gt=r["gt"]
        b=motion(rows,t,"uniform")
        result.update(frames=1,targets=len(gt),negative=int(not gt))
        if b is None:
            continue
        energy=r["profiles"]["uniform"]["hint"][-1]
        x,y=center(b)
        if energy>=24:
            b=[x-10,y-8,x+10,y+8]
        new,why=adjust(patch,b,energy)
        oldhits=pairs([b],gt)
        hits=pairs([new] if new else [],gt)
        result.update(before=len(oldhits),after=len(hits),unmatched_before=1-len(oldhits),
                      unmatched_after=int(bool(new))-len(hits),lost=len(oldhits.keys()-hits.keys()),
                      gained=len(hits.keys()-oldhits.keys()),alerts_before=int(not gt),
                      alerts_after=int(not gt and bool(new)))
        result[why]+=1
        details.append(dict(frame=r["index"],before=b,after=new,reason=why,
                            original=list(oldhits),adjusted=list(hits)))
    return result,details


if __name__=="__main__":
    out={}
    cases={}
    for group in GROUPS:
        folder=OUT if group=="holdout" else PRIOR
        totals=Counter()
        with np.load(OUT/(group+".npz")) as archive:
            for key,crops in archive.items():
                result,cases[key]=measure(json.loads((folder/(key+".json")).read_text()),crops)
                out[key]=result
                totals.update(result)
                if result["lost"] or result["gained"]:
                    print(key,result["gained"],result["lost"])
        print(group,dict(totals))
        out[group]=totals
    (OUT/"contrast_summary.json").write_text(json.dumps(out,indent=2))
    (OUT/"changes.json").write_text(json.dumps(cases,indent=2))
