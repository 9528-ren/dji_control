"""Render the reviewed field frames that distinguish the two detector checkpoints."""
from collections import defaultdict
import json
from pathlib import Path
import cv2
import numpy as np
from scripts.tiny_uav_eval import WORK, field_rows, load_lines, FIXED
from scripts.public_joint_eval import match


def main():
    old=load_lines(WORK/"evaluation/old_field.jsonl")
    new=load_lines(WORK/"evaluation/new_field.jsonl")
    source={r["id"]:r for r in field_rows()}
    cases=defaultdict(list)
    for a,b in zip(old,new,strict=True):
        assert a["id"]==b["id"] and a["truth"]==b["truth"]
        flags=tuple(bool(match(r["truth"],[p for p in r["predictions"] if p[4]>=FIXED])[0]) for r in (a,b))
        cases[flags].append((a,b))
    summary = {f"old_{int(flags[0])}_new_{int(flags[1])}":len(items) for flags,items in sorted(cases.items())}
    (WORK/"field_weight_comparison.json").write_text(json.dumps(summary,indent=2))
    strips=[]
    for flags,items in sorted(cases.items(),reverse=True):
        for a,b in items[:2]:
            row=source[a["id"]]
            original=cv2.imread(row["image"])
            x1,y1,x2,y2=a["truth"][0]
            margin=round(1.2*max(x2-x1,y2-y1))
            left=max(0,round(x1)-margin)
            top=max(0,round(y1)-margin)
            right=min(original.shape[1],round(x2)+margin)
            bottom=min(original.shape[0],round(y2)+margin)
            pair=[]
            for prediction,label in [(a,"Prior weight"),(b,"NPS fine-tuned")]:
                crop=original[top:bottom,left:right].copy()
                for x,y,z,t in prediction["truth"]:
                    cv2.rectangle(crop,(round(x-left),round(y-top)),(round(z-left),round(t-top)),(0,255,0),2)
                for x,y,z,t,s in prediction["predictions"]:
                    if s>=FIXED:
                        cv2.rectangle(crop,(round(x-left),round(y-top)),(round(z-left),round(t-top)),(0,0,255),2)
                preview=cv2.resize(crop,(440,260),interpolation=cv2.INTER_AREA)
                banner=np.zeros((30,440,3),np.uint8)
                clip=Path(row["sequence_id"]).stem.split("_")[-2]
                cv2.putText(banner,f"{label} | {clip} | {row['timestamp_s']:.2f}s",(8,21),
                            cv2.FONT_HERSHEY_SIMPLEX,.52,(255,255,255),1)
                pair.append(np.vstack((banner,preview)))
            strips.append(np.hstack(pair))
    assert cv2.imwrite(str(WORK/"field_examples.jpg"),np.vstack(strips))
    print(summary,flush=True)


if __name__=="__main__":
    main()
