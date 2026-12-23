"""Export the frozen detector and appearance network and verify normal CPU decoding."""
import hashlib
import json
from pathlib import Path

import cv2
import numpy as np
import torch

from scripts.public_refine_prepare import WORK,read_rows
from scripts.public_local_classifier import appearance_model
from scripts.field_p2_export import OnnxCpu,prepare,decode
from scripts.public_joint_eval import source_canvas,box_iou
from ultralytics import YOLO
import onnxruntime


def main():
    torch.set_num_threads(4)
    policy=json.loads((WORK/'freeze.json').read_text())['choice']
    destination=WORK/'export/detector.pt'
    assert hashlib.sha256(destination.read_bytes()).hexdigest()==policy['sha256']
    model=YOLO(str(destination))
    onnx=Path(model.export(format='onnx',imgsz=640,opset=13,dynamic=False,simplify=False,nms=False,device='cpu'))
    runtime=OnnxCpu(str(onnx))
    records=[r for r in read_rows(WORK/'manifest.jsonl') if r['split']=='val'][::59][:10]
    checks=[]
    for row in records:
        image,_,_=source_canvas(cv2.imread(row['image']),[])
        prepared,gain,left,top=prepare(image,640,640)
        actual=decode(runtime.infer(prepared),policy['threshold'],gain,left,top,image.shape)
        expected=model.predict(image,imgsz=640,device='cpu',rect=False,conf=policy['threshold'],
                               nms=False,verbose=False,max_det=300)[0].boxes.data.numpy()[:,:5]
        assert len(actual)==len(expected)
        minimum,error=1.,0.
        if len(actual):
            overlap=box_iou(expected[:,:4],[b[:4] for b in actual])
            indices=overlap.argmax(1)
            assert len(set(indices))==len(indices)
            minimum=float(overlap[np.arange(len(expected)),indices].min())
            error=float(np.abs(expected[:,4]-np.asarray(actual)[indices,4]).max())
        assert minimum>=.99 and error<=.01
        checks.append(dict(id=row['id'],boxes=len(actual),minimum_iou=minimum,max_score_error=error))
    classifier=appearance_model()
    classifier.load_state_dict(torch.load(WORK/'local_classifier.pt',map_location='cpu',weights_only=True),strict=True)
    network=torch.nn.Sequential(classifier,torch.nn.Softmax(dim=1)).eval()
    sample=torch.rand((1,3,32,32),generator=torch.Generator().manual_seed(20261209))
    class_path=WORK/'export/classifier.onnx'
    torch.onnx.export(network,sample,str(class_path),opset_version=13,input_names=['images'],output_names=['probabilities'])
    session=onnxruntime.InferenceSession(str(class_path),providers=['CPUExecutionProvider'])
    actual=session.run(None,{'images':sample.numpy()})[0]
    with torch.inference_mode():
        expected=network(sample).numpy()
    classifier_error=float(np.abs(actual-expected).max())
    assert classifier_error<1e-5
    result=dict(detector=str(onnx),detector_sha256=hashlib.sha256(onnx.read_bytes()).hexdigest(),
        classifier=str(class_path),classifier_sha256=hashlib.sha256(class_path.read_bytes()).hexdigest(),
        detector_checks=checks,classifier_max_error=classifier_error,
        scope='CPU prepare/decode parity on public validation. Classifier export returns positive class1 probability. Onboard execution and combined camera pipeline pending.')
    (WORK/'export/verification.json').write_text(json.dumps(result,indent=2))
    print('PUBLIC_REFINE_EXPORT_VERIFIED',len(checks),classifier_error,flush=True)


if __name__=='__main__':
    main()
