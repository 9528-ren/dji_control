"""Render both unaltered annotation sets over the same decoded image for audit."""
import json
import cv2
import numpy as np
from scripts.plan_a_label_audit import OUT,ROOT,pairs


def render(rows):
    cap=cv2.VideoCapture(str(ROOT/'videos/Clip_44.mov'))
    lookup={r["frame"]:r for r in rows}
    panels=[]
    try:
        for i in range(max(lookup)+1):
            if not cap.grab():
                raise ValueError("Unreadable video")
            if i not in lookup:
                continue
            ok,im=cap.retrieve()
            if not ok:
                raise ValueError(i)
            row=lookup[i]
            x,y=round(row["v2"][0])-52,max(0,round(row["v2"][1])-28)
            tile=im[y:y+92,x:x+128]
            tile=cv2.resize(tile,(384,276),interpolation=cv2.INTER_NEAREST)
            for box,color in [(a,(60,210,255)) for a in row["v1"]]+[(row["v2"],(255,205,30))]:
                a,b,c,d=box
                cv2.rectangle(tile,(round((a-x)*3),round((b-y)*3)),(round((c-x)*3),round((d-y)*3)),color,2)
            if row['point']:
                a,b=row['point']
                cv2.circle(tile,((a-x)*3,(b-y)*3),13,(100,255,100) if row['supported'] else (220,220,220),1)
            cv2.rectangle(tile,(0,248),(384,276),(42,33,28),-1)
            cv2.putText(tile,f"index {i}    MOT {i+1}    v2 {row['confidence']:.1f}",(8,267),0,.54,(245,245,245),1,cv2.LINE_AA)
            panels.append(tile)
    finally:
        cap.release()
    for k in range(0,len(panels),12):
        page=np.vstack([np.hstack(panels[j:j+3]) for j in range(k,k+12,3)])
        if not cv2.imwrite(str(OUT/f"dual_{520+k}.png"),page):
            raise ValueError("Write failed")


if __name__=="__main__":
    data=json.loads((OUT/'labels.json').read_text())
    render(data['rows'])
    comparison={}
    for w,h in [(14,10),(24,22)]:
        for source in ('v1','v2'):
            hits=[]
            for r in data['rows']:
                if not r['supported'] or not r['v1']:
                    continue
                x,y=r['point']
                gt=r['v1'] if source=='v1' else [r['v2']]
                if pairs([[x-w/2,y-h/2,x+w/2,y+h/2]],gt):
                    hits.append(r['frame'])
            comparison[f"{source}_{w}x{h}"]=hits
    (OUT/'scale_check.json').write_text(json.dumps(comparison,indent=2))
    print(comparison)
