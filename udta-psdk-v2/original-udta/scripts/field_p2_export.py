"""Export the frozen P2 checkpoint and compare the normal ONNX decoder to Torch."""
import hashlib
import json
from pathlib import Path
import shutil
import sys
import argparse
import cv2
import numpy as np
from scripts.field_p2_prepare import ROOT,WORK

# Reuse the already pinned offline export/runtime dependencies.
VENDOR=Path('/media/stafff/data2/UDTA_validation/complex_20261207/vendor/site_packages')
if VENDOR.exists():sys.path.insert(0,str(VENDOR))
sys.path.append('/media/stafff/data2/UDTA_training/public_joint_20261208/vendor')
from ultralytics import YOLO
from deployment.manifold3.tensorrt_detect import OnnxCpu,prepare,decode
from scripts.public_joint_eval import source_canvas,box_iou


def main(local=False):
    frozen=json.loads((WORK/'frozen.json').read_text())['choice']
    if local:frozen['size']=640
    output=WORK/'export'
    output.mkdir(exist_ok=True)
    destination=output/('uav_p2_local.pt' if local else 'uav_p2.pt')
    shutil.copyfile(frozen['weights'],destination)
    model=YOLO(str(destination))
    onnx=Path(model.export(format='onnx',imgsz=frozen['size'],opset=13,dynamic=False,simplify=False,nms=False,device='cpu'))
    runtime=OnnxCpu(str(onnx))
    assert runtime.session.get_inputs()[0].shape==[1,3,frozen['size'],frozen['size']]
    manifest=ROOT/'output/small_hardneg_20261208_r2/prepared/base_manifest.jsonl'
    rows=[r for r in map(json.loads,manifest.read_text().splitlines()) if r['split']=='val'][::100][:10]
    checks=[]
    predictor=YOLO(str(destination))
    for r in rows:
        image=cv2.imread(r['image'])
        image,_,_=source_canvas(image,[])
        rgb,gain,left,top=prepare(image,runtime.height,runtime.width)
        actual=decode(runtime.infer(rgb),frozen['threshold'],gain,left,top,image.shape)
        expected=predictor.predict(image,imgsz=frozen['size'],device='cpu',rect=False,
                        conf=frozen['threshold'],nms=False,verbose=False,max_det=300)[0].boxes.data.numpy()[:,:5]
        assert len(actual)==len(expected),(r['id'],len(actual),len(expected))
        overlap=box_iou(expected[:,:4],[b[:4] for b in actual]) if len(actual) else np.empty((0,0))
        minimum=1.
        score_error=0.
        if len(actual):
            match=overlap.argmax(axis=1)
            assert len(set(match.tolist()))==len(match)
            minimum=float(overlap[np.arange(len(expected)),match].min())
            score_error=float(np.abs(expected[:,4]-np.asarray(actual)[match,4]).max())
        assert minimum>=.99 and score_error<=.01,(r['id'],minimum,score_error)
        checks.append(dict(id=r['id'],count=len(actual),min_iou=minimum,max_score_error=score_error))
    result=dict(onnx=str(onnx),onnx_sha256=hashlib.sha256(onnx.read_bytes()).hexdigest(),
                checkpoint_sha256=hashlib.sha256(destination.read_bytes()).hexdigest(),input_size=frozen['size'],
                checks=checks,scope='CPU normal deployment prepare/decode parity. Hardware runtime and end-to-end video latency pending.')
    (output/('local_verification.json' if local else 'verification.json')).write_text(json.dumps(result,indent=2))
    print('EXPORT_PARITY_COMPLETE',flush=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--local',action='store_true')
    main(parser.parse_args().local)
