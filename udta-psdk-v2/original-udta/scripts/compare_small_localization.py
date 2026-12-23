"""Separate missing candidates from strict box-localization failures."""
import json
import numpy as np
from scripts.compare_small_eval import WORK,box_iou


def main():
    output={}
    for name in ('yolo26p2','yolo11s','rtmdet_s'):
        summary=json.loads((WORK/'field'/name/'summary.json').read_text())
        choice=summary['choice'];strict=summary['strict_precision_reference']['selection']
        rows=json.loads((WORK/'field'/name/'frames.json').read_text())[choice['mode']]
        points={}
        for point,threshold in [('recall',choice['threshold']),('precision',strict['threshold'])]:
            counts={str(t):0 for t in (.1,.3,.5)};center_hits=0;details=[]
            for row in rows:
                predictions=[p for p in row['predictions'] if p[4]>=threshold]
                truth=np.asarray(row['truth'][0],float)
                ious=box_iou([truth],[p[:4] for p in predictions])[0] if predictions else np.zeros(0)
                best=float(ious.max()) if len(ious) else 0.
                for t in (.1,.3,.5):counts[str(t)]+=best>=t
                center=(truth[:2]+truth[2:])/2;size=truth[2:]-truth[:2]
                nearby=[]
                for prediction in predictions:
                    box=np.asarray(prediction[:4]);candidate=(box[:2]+box[2:])/2
                    area=np.prod(box[2:]-box[:2])/np.prod(size)
                    if np.all(candidate>=truth[:2]) and np.all(candidate<=truth[2:]) and .15<=area<=4 and np.linalg.norm(candidate-center)<=.25*np.linalg.norm(size):
                        nearby.append(prediction)
                center_hits+=bool(nearby)
                details.append(dict(id=row['id'],best_iou=best,near_center_candidates=nearby))
            points[point]=dict(threshold=threshold,frames=len(rows),hits_at_iou=counts,
                               near_center_candidate_frames=center_hits,details=details)
        output[name]=points
    (WORK/'localization_diagnostic.json').write_text(json.dumps(dict(results=output,
        scope='Post-evaluation diagnosis. IoU0.5 remains primary. Center and loose IoU indicate candidates needing box/identity review, not validated tracking.'),indent=2))
    for name,points in output.items():
        print(name,[(key,value['hits_at_iou'],value['near_center_candidate_frames']) for key,value in points.items()])


if __name__=='__main__':
    main()
