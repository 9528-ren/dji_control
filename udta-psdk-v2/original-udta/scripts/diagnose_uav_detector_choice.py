"""Fixed small external diagnostic: deployed model vs existing DUT checkpoints.

This is detector-only model selection evidence, not deployment acceptance.
No thresholds are tuned and no aircraft interfaces are used.
"""
import json
from pathlib import Path
from time import perf_counter
import sys

from validate_complex_uav import ROOT, annotations, configure_vendor, matches, sha

WORK = Path('/media/stafff/data2/UDTA_validation/complex_20261207')


def main():
    configure_vendor(WORK)
    import cv2
    import numpy as np
    import torch
    from ultralytics import YOLO
    from deployment.manifold3.tensorrt_detect import OnnxCpu
    from deployment.rc_plus2.board import field_server as field
    from types import SimpleNamespace

    cv2.setNumThreads(1)
    torch.set_num_threads(4)
    out = WORK / 'detector_choice_diagnostic'
    out.mkdir(exist_ok=False)
    samples = []
    for name in ['V_DRONE_017', 'V_DRONE_033', 'V_DRONE_036', 'V_DRONE_047',
                 'V_DRONE_078', 'V_DRONE_100', 'V_BIRD_001', 'V_BIRD_010']:
        path = WORK / 'raw/halmstad' / (name + '.mp4')
        capture = cv2.VideoCapture(str(path))
        count = round(capture.get(cv2.CAP_PROP_FRAME_COUNT))
        labels = annotations(path.with_name(name + '_LABELS.mat'), count)
        for index in np.linspace(0, count-1, 12 if 'DRONE' in name else 6).round().astype(int):
            capture.set(cv2.CAP_PROP_POS_FRAMES, int(index))
            ok, image = capture.read()
            if not ok:
                raise ValueError(path)
            samples.append(dict(sequence=name, frame=int(index), image=image,
                                truth=labels[index] if 'DRONE' in name else []))
        capture.release()
    rows, totals = [], []

    def evaluate(name, predict, metadata):
        local = []
        for sample in samples:
            start = perf_counter()
            predictions = predict(sample['image'])
            tp, fp, fn = matches(predictions, sample['truth'])
            local.append(dict(sequence=sample['sequence'], frame=sample['frame'],
                              truth=sample['truth'], predictions=predictions, tp=tp, fp=fp, fn=fn,
                              ms=(perf_counter()-start)*1000))
        tp, fp, fn = (sum(r[k] for r in local) for k in ('tp','fp','fn'))
        summary = dict(model=name, positive_frames=72, negative_frames=12, tp=tp, fp=fp, fn=fn,
                       recall=tp/(tp+fn), precision=tp/(tp+fp) if tp+fp else None, **metadata)
        totals.append(summary)
        rows.append(dict(model=name, frames=local))
        (out/'summary.json').write_text(json.dumps(totals, indent=2))
        (out/'predictions.json').write_text(json.dumps(rows, indent=2))
        print(json.dumps(summary), flush=True)

    path = ROOT/'output/deployment/field_vision_models/uav_field.onnx'
    detector = field.Detectors.__new__(field.Detectors)
    detector.options = SimpleNamespace(uav_model=path)
    detector.uav, detector.person = OnnxCpu(path), None
    evaluate('deployed_indoor_ONNX', lambda image:[r for r in detector.detect(image,'uav') if r[2]>=.25],
             dict(weights=str(path), sha256=sha(path), head='one_to_one', input=640))
    detector.uav.close()
    for model_name, relative in [('DUT_YOLO11n','results/detection/yolo11n/weights/best.pt'),
                                 ('DUT_YOLO26n_P2','results/detection/yolo26n_p2/weights/best.pt')]:
        path = ROOT/relative
        network = YOLO(str(path))
        if model_name == 'DUT_YOLO26n_P2':
            network.model.end2end = True
            assert network.model.end2end
        def predict(image):
            result = network.predict(image, device='cpu', imgsz=640, rect=False, conf=.25, verbose=False)[0]
            return field.Detectors.boxes(result.boxes.data.cpu().tolist(), image, 'uav')
        evaluate(model_name, predict, dict(weights=str(path), sha256=sha(path),
                 head='one_to_one' if network.model.end2end else 'NMS', input=640))
        del network
    from rfdetr import RFDETRNano
    path = ROOT/'results/detection/rfdetr_nano/checkpoint_best_ema.pth'
    network = RFDETRNano(pretrain_weights=str(path), device='cpu')
    def predict_rf(image):
        result = network.predict(cv2.cvtColor(image,cv2.COLOR_BGR2RGB),threshold=.25)
        return [('uav',[float(x),float(y),float(x2-x),float(y2-y)],float(score))
                for (x,y,x2,y2),score in zip(result.xyxy,result.confidence)]
    evaluate('DUT_RF_DETR_Nano', predict_rf, dict(weights=str(path),sha256=sha(path),input=384))
    (out/'metadata.json').write_text(json.dumps(dict(script_sha256=sha(Path(__file__)),
        scope='84 fixed external frames; diagnostic subset already seen; not independent acceptance',
        confidence=.25,iou=.5,backend='CPU; RF-DETR native 384 input, others 640; no runtime ranking',
        command=sys.argv),indent=2))


if __name__ == '__main__':
    main()
