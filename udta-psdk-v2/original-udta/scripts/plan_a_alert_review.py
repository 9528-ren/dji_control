"""Render unmatched review points on unlabeled frames for manual adjudication."""
import cv2
import numpy as np
import json
from scripts.plan_a_external_clips import OUT,CLIPS
from scripts.plan_a_contrast_data import source_canvas


def main():
    tiles=[]
    cases=[]
    for n in CLIPS:
        rows=json.loads((OUT/f"Clip_{n}_strong.json").read_text())
        keep={x["index"]:x["new"] for x in rows if not x["gt"] and x["new"]}
        if not keep:
            continue
        cap=cv2.VideoCapture(str(OUT/f"independent/Clip_{n}.mov"))
        try:
            for i in range(max(keep)+1):
                if not cap.grab():
                    raise ValueError("Decode failed")
                if i not in keep:
                    continue
                ok,im=cap.retrieve()
                if not ok:
                    raise ValueError("Image missing")
                image,_,_=source_canvas(im,[])
                x,y,u,v=map(round,keep[i])
                cx,cy=(x+u)//2,(y+v)//2
                left,top=min(1160,max(cx-60,0)),min(870,max(cy-45,0))
                tile=cv2.resize(image[top:top+90,left:left+120],(360,270),interpolation=cv2.INTER_NEAREST)
                cv2.rectangle(tile,(3*(x-left),3*(y-top)),(3*(u-left),3*(v-top)),(0,210,255),1)
                cv2.rectangle(tile,(0,0),(360,26),(32,27,20),-1)
                cv2.putText(tile,f"Clip {n}  /  {i}",(8,19),0,.55,(245,245,245),1,cv2.LINE_AA)
                cases.append(dict(clip=n,index=i,box=keep[i]))
                tiles.append(tile)
        finally:
            cap.release()
    (OUT/"alerts.json").write_text(json.dumps(cases,indent=2))
    if tiles:
        while len(tiles)%3:
            tiles.append(np.zeros_like(tiles[0]))
        page=np.vstack([np.hstack(tiles[i:i+3]) for i in range(0,len(tiles),3)])
        if not cv2.imwrite(str(OUT/"alerts.png"),page):
            raise ValueError("Write failed")


if __name__=="__main__":
    main()
