"""Read v1 and v2 without rewriting annotations. Source indices in output are zero-based."""
from collections import defaultdict
import hashlib
import json
from math import dist
import re
import zipfile
import numpy as np
from scripts.plan_a_external_clips import OUT
from scripts.plan_a_contrast_data import ROOT,OUT as PREV,PRIOR
from scripts.plan_a_gap_score import center,pairs
from deployment.rc_plus2.board.guarded_uav import box_iou


def original(lines):
    data={}
    for line in lines:
        m=re.fullmatch(r'time_layer:\s*(\d+)\s*detections:\s*(.*)',line.strip())
        if not m:
            raise ValueError(line)
        i=int(m[1])-1
        if i in data:
            raise ValueError("Duplicate frame")
        coords=re.findall(r'\((\d+),\s*(\d+),\s*(\d+),\s*(\d+)\)',m[2])
        if len(coords)!=m[2].count('('):
            raise ValueError(line)
        data[i]=[[x,y,u,v] for y,x,v,u in (map(int,b) for b in coords)]
    return data


def main():
    raw=OUT/"Video_Annotation-v1.zip"
    updated=ROOT/"Video_Annotation-v2.zip"
    with zipfile.ZipFile(raw) as z:
        v1=original(z.read('Video_Annotation-v1/Clip_44_gt.txt').decode().splitlines())
    with zipfile.ZipFile(updated) as z:
        lines=z.read("Video_Annotation-v2/refined_gt/Clip_44_refined.txt").splitlines()
    v2=defaultdict(list)
    for line in lines:
        i,k,x,y,w,h,c,*_=map(float,line.split(b','))
        v2[int(i)-1].append(([x,y,x+w,y+h],c))
    archive=list(map(json.loads,(PRIOR.parent/"plan_a_dense_20261215/Clip_44.jsonl").read_text().splitlines()))
    evidence=json.loads((PREV/"faint.json").read_text())["details"]["native"]
    rows=[]
    for r,p in zip(archive,evidence,strict=True):
        i=r['index']
        (g,c),=v2[i]
        if i!=p['index'] or not np.allclose([g],r['gt'],rtol=0,atol=1e-6):
            raise ValueError('Mismatch with frozen labels')
        legacy=v1[i]
        pt=p['point']
        d=dict(frame=i,official=i+1,v1=legacy,v2=g,confidence=c,point=pt,supported=p['supported'])
        if legacy:
            a,=legacy
            d.update(shift=dist(center(a),center(g)),iou=float(box_iou([a],[g])[0,0]))
        for name,gt in [('original',legacy),('updated',[g])]:
            if pt and gt:
                x,y=pt
                d[name]=dict(distance=dist(pt,center(gt[0])),inside=gt[0][0]<=x<=gt[0][2] and gt[0][1]<=y<=gt[0][3],
                             hit=bool(pairs([[x-7,y-5,x+7,y+5]],gt)))
        rows.append(d)
    both=[r for r in rows if r['v1']]
    summary=dict(frames=len(rows),both=len(both),interpolated=sum(r['confidence']<1 for r in rows),
                 shift_p50=float(np.median([r['shift'] for r in both])),
                 iou_p50=float(np.median([r['iou'] for r in both])),
                 agreement=sum(r['iou']>=.5 for r in both))
    for key in ['original','updated']:
        pts=[r[key] for r in both if r['supported']]
        summary[key]=dict(supported=len(pts),inside=sum(p['inside'] for p in pts),
                          near=sum(p['distance']<=8 for p in pts),hit=sum(p['hit'] for p in pts))
    print(summary)
    hashes={f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in [raw,updated,ROOT/'videos/Clip_44.mov']}
    (OUT/'labels.json').write_text(json.dumps(dict(summary=summary,hashes=hashes,rows=rows),indent=2))


if __name__=='__main__':
    main()
