"""Check exported one-to-one detector against the actual checkpoint on internal images."""
import argparse,hashlib,json,os,sys
from pathlib import Path
import cv2,numpy as np
from scipy.optimize import linear_sum_assignment
from scripts.public_joint_eval import Detector,source_canvas,predictions,box_iou


def main(work,trained):
    os.environ['YOLO_CONFIG_DIR']=str(work/'ultralytics_config')
    sys.path.insert(0,'/media/stafff/data2/UDTA_validation/complex_20261207/vendor/site_packages')
    from deployment.manifold3.tensorrt_detect import OnnxCpu,prepare,decode
    import torch
    torch.set_num_threads(4);cv2.setNumThreads(2)
    if trained:
        info=json.loads((work/'export/export_manifest.json').read_text());onnx=Path(info['file'])
        pt=work/'export/uav_public_joint.pt';size=next(iter(info['inputs'].values()))[2]
    else:
        onnx=Path('/home/stafff/my_work/UDTA/output/deployment/field_vision_models/uav_field.onnx')
        pt=work/'baseline/train_init.pt';size=640
    detector=Detector(pt,size);reference=OnnxCpu(onnx)
    rows=[r for r in map(json.loads,(work/'prepared/trainval_manifest.jsonl').read_text().splitlines()) if r['split']=='val']
    selected=[rows[i] for i in np.linspace(0,len(rows)-1,48,dtype=int)]
    # Include the earlier known non-empty UAV examples, only from training-side source data.
    selected += [dict(image=str(work/'sources/mavvid_original_sample.jpg'),id='mav_original_example'),
                 dict(image=str(work/'raw/halmstad_frames/V_DRONE_047/000031.jpg'),id='halmstad_047_example')]
    results=[]
    for row in selected:
        frame,_,_=source_canvas(cv2.imread(row['image']),[])
        rgb,gain,left,top=prepare(frame,size,size)
        aa=[b for b in decode(reference.infer(rgb),.25,gain,left,top,frame.shape) if b[4]>=.25 and b[5]==0 and b[2]-b[0]>=2 and b[3]-b[1]>=2]
        bb=predictions(detector.detect(frame))
        if aa and bb:
            iou=box_iou([b[:4] for b in aa],[b[:4] for b in bb]);i,j=linear_sum_assignment(-iou)
            overlap=float(iou[i,j].min());error=float(max(abs(aa[x][4]-bb[y][4]) for x,y in zip(i,j)))
        else:overlap=error=None
        results.append(dict(id=row['id'],onnx_count=len(aa),checkpoint_count=len(bb),min_matched_iou=overlap,max_score_error=error))
    report=dict(onnx=str(onnx),onnx_sha256=hashlib.sha256(onnx.read_bytes()).hexdigest(),
                checkpoint=str(pt),confidence=.25,images=len(results),images_with_boxes=sum(r['onnx_count']>0 for r in results),
                count_mismatches=[r for r in results if r['onnx_count']!=r['checkpoint_count']],
                results=results,note='ONNX CPU vs PyTorch CUDA FP32, same one-to-one head and preprocessing. Excludes near-zero-score top-k ordering; no performance timing comparison.')
    (work/('export/parity.json' if trained else 'baseline/expanded_parity.json')).write_text(json.dumps(report,indent=2))
    if report['count_mismatches'] or any(r['min_matched_iou'] is not None and r['min_matched_iou']<.98 for r in results):
        raise ValueError('Deployment/checkpoint parity requires review')
    print('PARITY_PASSED',len(results),'images; nonempty',report['images_with_boxes'],flush=True)


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--work',type=Path,default=Path('/media/stafff/data2/UDTA_training/public_joint_20261208'))
    p.add_argument('--trained',action='store_true');a=p.parse_args();main(a.work,a.trained)
