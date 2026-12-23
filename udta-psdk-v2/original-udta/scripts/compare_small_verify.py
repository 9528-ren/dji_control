"""Verify the deployment head regression, preserved inputs and delivered replays."""
import hashlib
import json
from pathlib import Path
import subprocess
import cv2
import numpy as np
from scripts.compare_small_eval import WORK,DATA,Detector,infer
from scripts.public_joint_eval import Detector as Native,source_canvas,box_iou


def main():
    weights=DATA/'selected/best.pt'
    candidate=Detector('yolo',weights,640);native=Native(weights,640)
    rows=[r for r in map(json.loads,(DATA/'prepared/base_manifest.jsonl').read_text().splitlines()) if r['split']=='val']
    checked=[]
    for index in np.linspace(0,len(rows)-1,10,dtype=int):
        row=rows[index];image=cv2.imread(row['image']);canvas,_,content=source_canvas(image,[])
        left,top=content[:2];gain=min(1280/image.shape[1],960/image.shape[0])
        predictions,_=infer(candidate,image,'full640')
        first=np.asarray([p for p in predictions if p[4]>=.25]).reshape(-1,5)
        second=np.asarray([[(x-left)/gain,(y-top)/gain,(x+w-left)/gain,(y+h-top)/gain,score]
                           for kind,(x,y,w,h),score in native.detect(canvas) if score>=.25]).reshape(-1,5)
        assert first.shape==second.shape
        coordinate_error=float(np.abs(first[:,:4]-second[:,:4]).max()) if len(first) else 0.
        score_error=float(np.abs(first[:,4]-second[:,4]).max()) if len(first) else 0.
        overlap=float(np.diag(box_iou(first[:,:4],second[:,:4])).min()) if len(first) else 1.
        assert candidate.model.predictor.model.end2end and native.model.end2end
        assert overlap>=.99 and score_error<=.01,(row['id'],coordinate_error,score_error,overlap)
        checked.append(dict(id=row['id'],boxes=len(first),coordinate_error_px=coordinate_error,score_error=score_error,min_iou=overlap))
    repository=Path(__file__).resolve().parents[1]
    ffmpeg=next((repository/'.venv/lib').glob('python*/site-packages/imageio_ffmpeg/binaries/ffmpeg-linux-*'))
    replays=[]
    for path in (WORK/'continuous_replay').glob('*.mp4'):
        subprocess.run([str(ffmpeg),'-hide_banner','-loglevel','error','-i',str(path),'-f','null','-'],check=True)
        replays.append(str(path))
    assert len(replays)==2
    initial=json.loads((WORK/'inventory_verification.json').read_text())
    from scripts.compare_small_inventory import main as inventory
    inventory()
    assert initial==json.loads((WORK/'inventory_verification.json').read_text())
    scripts={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in (repository/'scripts').glob('compare_small_*.py')}
    result=dict(status='verified',native_one_to_one_parity=checked,replays_full_decode_passed=replays,
                unchanged_input_inventory=True,evaluation_script_hashes=scripts,
                corrected_p2_policy='Explicit nms=False selects deployed one-to-one head. Previous mismatched results archived.',
                limits='Offline detector/acquisition evaluation. Relative-altitude geometry and closed-loop flight require further verification.')
    (WORK/'delivery_verification.json').write_text(json.dumps(result,indent=2))
    print('DELIVERY_VERIFIED')


if __name__=='__main__':
    main()
