"""Draw saved field predictions with human boxes for visual inspection."""
import json
import cv2
import numpy as np
from scripts.compare_small_eval import WORK, match
from scripts.compare_small_field import REVIEW


def main():
    choices=json.loads((WORK/'frozen_selection.json').read_text())['choices']
    batch={r['id']:r for r in json.loads((REVIEW/'batch.json').read_text())}
    by_name={}
    for c in choices:
        rows=json.loads((WORK/'field'/c['name']/'frames.json').read_text())[c['mode']]
        by_name[c['name']]={r['id']:r for r in rows}
    ids=list(next(iter(by_name.values())))
    selected=[ids[i] for i in np.linspace(0,len(ids)-1,5,dtype=int)]
    panels=[]
    for key in selected:
        image=cv2.imread(str(REVIEW/batch[key]['image']))
        truths=by_name[choices[0]['name']][key]['truth']
        x1,y1,x2,y2=truths[0]
        left=max(0,min(image.shape[1]-512,round((x1+x2)/2-256)))
        top=max(0,min(image.shape[0]-512,round((y1+y2)/2-256)))
        columns=[]
        for choice in choices:
            row=by_name[choice['name']][key]
            predictions=[p for p in row['predictions'] if p[4]>=choice['threshold']]
            hits,_=match(truths,predictions)
            crop=image[top:top+512,left:left+512].copy()
            for boxes,color in ((truths,(0,255,0)),(predictions,(0,0,255))):
                for box in boxes:
                    cv2.rectangle(crop,(round(box[0]-left),round(box[1]-top)),
                                  (round(box[2]-left),round(box[3]-top)),color,2)
            crop=cv2.copyMakeBorder(crop,55,0,0,0,cv2.BORDER_CONSTANT)
            cv2.putText(crop,f'{choice["name"]} hits {len(hits)}/{len(truths)}',(10,22),cv2.FONT_HERSHEY_SIMPLEX,.6,(255,255,255),1)
            cv2.putText(crop,f'{row["time_s"]:.2f}s inspection crop',(10,45),cv2.FONT_HERSHEY_SIMPLEX,.5,(255,255,255),1)
            columns.append(crop)
        panels.append(np.hstack(columns))
    cv2.imwrite(str(WORK/'field_examples.jpg'),np.vstack(panels))


if __name__=='__main__':
    main()
