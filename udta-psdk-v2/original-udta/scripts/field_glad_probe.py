"""Probe published GLAD detector weights with the existing offline search pipeline."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
from time import perf_counter

import cv2
import numpy as np
import torch

from scripts.compare_small_eval import infer, summarize
from scripts.field_p2_verify_roi import refine
from scripts.field_resolution_probe import annotated_crop_probe
from scripts.tiny_uav_eval import field_rows


class GladDetector:
    def __init__(self, weights):
        from models.experimental import attempt_load
        from utils.augmentations import letterbox
        from utils.general import non_max_suppression, scale_coords

        self.model = attempt_load(str(weights), map_location='cuda:0')
        assert len(self.model.names) == 1, self.model.names
        self.letterbox = letterbox
        self.nms = non_max_suppression
        self.remap = scale_coords

    @torch.inference_mode()
    def predict(self, image):
        padded, ratio, padding = self.letterbox(image, 640, color=(128, 128, 128), auto=False)
        rgb = np.ascontiguousarray(padded[:, :, ::-1].transpose(2, 0, 1))
        tensor = torch.from_numpy(rgb).to('cuda:0').float().unsqueeze(0) / 255
        raw = self.model(tensor)[0]
        boxes = self.nms(raw, conf_thres=.05, iou_thres=.45, classes=[0], max_det=300)[0]
        boxes[:, :4] = self.remap(tensor.shape[2:], boxes[:, :4], image.shape,
                                 ratio_pad=(ratio, padding))
        return boxes[:, :5].cpu().tolist()


def main(args):
    sys.path.insert(0, str(args.yolov5))
    sys.path.insert(0, str(args.extra_dependencies))
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    global_path = args.glad / 'weights/yolov5s_GLAD.pt'
    local_path = args.glad / 'weights/yolov5s_GLAD-crop.pt'
    global_detector = GladDetector(global_path)
    local_detector = GladDetector(local_path)
    for detector in (global_detector, local_detector):
        detector.predict(np.zeros((640, 640, 3), dtype=np.uint8))

    output = args.output
    output.mkdir(parents=True, exist_ok=True)
    records = []
    with (output / 'glad_frames.jsonl').open('w') as stream:
        for row in field_rows():
            image = cv2.imread(row['image'])
            assert image is not None
            record = dict(id=row['id'], sequence=row['sequence_id'], time_s=row['timestamp_s'],
                          truth=row['boxes'], width=image.shape[1], height=image.shape[0], runs={})
            for name, mode in (('global_full640', 'full640'), ('global_tiles640', 'tiles640_border')):
                torch.cuda.synchronize()
                start = perf_counter()
                proposals, views = infer(global_detector, image, mode)
                torch.cuda.synchronize()
                milliseconds = (perf_counter() - start) * 1000
                record['runs'][name] = dict(predictions=proposals, milliseconds=milliseconds, views=views)
                if mode == 'tiles640_border':
                    start = perf_counter()
                    boxes, crops = refine(local_detector, image, proposals)
                    torch.cuda.synchronize()
                    record['runs']['global_tiles_local_refine'] = dict(predictions=boxes,
                        milliseconds=milliseconds+(perf_counter()-start)*1000, views=views+len(crops))
            record['annotated_center_diagnostic'] = {
                str(side): annotated_crop_probe(local_detector, image, row['boxes'][0], side, .55)
                for side in (320, 640)
            }
            stream.write(json.dumps(record)+'\n')
            stream.flush()
            records.append(record)

    summary = {}
    for name in records[0]['runs']:
        values = [{**row, **row['runs'][name]} for row in records]
        summary[name] = dict(metrics=summarize(values, .55),
            median_ms=float(np.median([r['milliseconds'] for r in values])),
            p95_ms=float(np.percentile([r['milliseconds'] for r in values], 95)))
    sources = []
    for directory, files in ((args.glad, [global_path, local_path]), (args.yolov5, [])):
        sources.append(dict(path=str(directory), commit=subprocess.check_output(
            ['git', '-C', str(directory), 'rev-parse', 'HEAD'], text=True).strip(),
            files={p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in files}))
    result = dict(summary=summary, sources=sources, class_names=global_detector.model.names,
        hardware=torch.cuda.get_device_name(), confidence=.55, proposal_floor=.05, network_size=640,
        limitation='Published detector weights in the UDTA offline pipeline. GLAD motion fusion and state machine are outside this probe. One reused flight with 39 reviewed positives. Confidence is fixed, without field threshold optimization.',
        timing='Preprocessing, serial inference, remapping and merge. Excludes decoding and tracking.')
    (output / 'glad_summary.json').write_text(json.dumps(result, indent=2))
    print(json.dumps(summary, indent=2), flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--glad', type=Path, required=True)
    parser.add_argument('--yolov5', type=Path, required=True)
    parser.add_argument('--extra-dependencies', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    main(parser.parse_args())
