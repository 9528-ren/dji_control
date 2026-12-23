"""Train a separate R3 candidate and validate its two exported detection heads offline."""
import argparse
import json
import os
from pathlib import Path
import shutil
from scripts.plan_a_r3_dataset import check, digest, MANIFEST


def train(dataset, out, epochs, device):
    import torch
    from ultralytics import YOLO
    audit=check(dataset)
    for model in ('M4E','M400'):
        for split in ('train','val'):
            for state in ('visible','empty'):
                if audit['counts'].get(f'{split}/{model}/{state}',0)==0:
                    raise ValueError(f'Missing {split}/{model}/{state}')
    config=json.loads(MANIFEST.read_text())['configuration']
    start=Path(config['primary_weight'])
    if digest(start)!=config['primary_sha256'] or config['primary_sha256']!=config['aux_sha256']:
        raise ValueError('Unexpected base model')
    out.mkdir(parents=True,exist_ok=False)
    params=dict(data=str(dataset/'data.yaml'),project=str(out),name='candidate',
                imgsz=640,epochs=epochs,batch=8,device=device,workers=2,seed=20261216,
                deterministic=True,optimizer='AdamW',lr0=.00006,lrf=.2,nbs=16,
                warmup_epochs=.55,patience=5,mosaic=0.,mixup=0.,degrees=1.5,
                translate=.045,scale=.21,fliplr=.5,plots=False,save=True,amp=False)
    (out/'run.json').write_text(json.dumps(dict(dataset=audit,params=params,base=digest(start)),indent=2))
    torch.set_num_threads(4)
    YOLO(str(start)).train(**params)
    return out/'candidate/weights/best.pt'


def export(weight,folder):
    import torch
    import onnx
    import onnxruntime as ort
    import numpy as np
    from ultralytics import YOLO
    torch.set_num_threads(4)
    folder.mkdir(parents=True,exist_ok=False)
    paths=[]
    for name,nms in [('primary',False),('secondary',True)]:
        pt=folder/(name+'.pt')
        shutil.copyfile(weight,pt)
        model=YOLO(str(pt))
        if len(model.names)!=1:
            raise ValueError('Expected single-class R3')
        file=Path(model.export(format='onnx',imgsz=640,opset=13,device='cpu',dynamic=False,
                               simplify=False,nms=nms,conf=.005,iou=.45,max_det=300))
        onnx.checker.check_model(str(file))
        paths.append(file)
    keys=[f'/model.{k}/cv2/act/Mul_output_0' for k in (16,19,22,25)]
    aux=['/model'+k for k in keys]
    primary=onnx.shape_inference.infer_shapes(onnx.load(paths[0]))
    shapes={x.name:x for x in primary.graph.value_info}
    for k in keys:
        primary.graph.output.append(shapes[k])
    onnx.save(primary,folder/'features.onnx')
    for src,name,inputs,outputs in [
        (folder/'features.onnx','backbone',['images'],keys),
        (folder/'features.onnx','head',keys,['output0']),
        (paths[1],'aux',aux,['output0'])]:
        onnx.utils.extract_model(str(src),str(folder/(name+'.onnx')),inputs,outputs)
    options=ort.SessionOptions()
    options.intra_op_num_threads=3
    def session(name):
        return ort.InferenceSession(str(folder/(name+'.onnx')),options,providers=['CPUExecutionProvider'])
    one,many,body,head,other=map(session,['primary','secondary','backbone','head','aux'])
    for seed in range(3):
        feed={'images':np.random.default_rng(seed).random((1,3,640,640),dtype=np.float32)}
        features=body.run(None,feed)
        for original,split,names in [(one,head,keys),(many,other,aux)]:
            ref=original.run(None,feed)[0]
            got=split.run(None,dict(zip(names,features)))[0]
            if got.shape!=(1,300,6) or not np.isfinite(got).all():
                raise ValueError('Bad detector output')
            np.testing.assert_allclose(got,ref,atol=.0001,rtol=.00001)
    from onnxruntime.transformers.float16 import convert_float_to_float16
    keep=[n.name for n in primary.graph.node if 'model.26/' in n.name or 'model.10/' in n.name]
    mixed=convert_float_to_float16(primary,keep_io_types=True,node_block_list=keep)
    g=mixed.graph
    known={x.name for x in [*g.input,*g.initializer]}|{''}
    todo=list(g.node)
    del g.node[:]
    while todo:
        ready=[node for node in todo if set(node.input)<=known]
        if not ready:
            raise ValueError('Unresolved dependencies')
        g.node.extend(ready)
        todo=[node for node in todo if node not in ready]
        for node in ready:
            known.update(node.output)
    onnx.checker.check_model(mixed)
    onnx.save(mixed,folder/'half_features.onnx')
    record=dict(weight=digest(weight),files={f.name:digest(f) for f in folder.glob('*.onnx')},
                status='offline_only',requires_new_engine=True)
    (folder/'candidate.json').write_text(json.dumps(record,indent=2))


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    action=parser.add_mutually_exclusive_group(required=True)
    action.add_argument('--train',type=Path)
    action.add_argument('--export',type=Path)
    parser.add_argument('--out',type=Path,required=True)
    parser.add_argument('--epochs',type=int,default=5)
    parser.add_argument('--device',default='0')
    args=parser.parse_args()
    os.environ.update(YOLO_AUTOINSTALL='false',WANDB_MODE='disabled',YOLO_OFFLINE='true')
    out=args.out.resolve()
    if args.train:
        weight=train(args.train.resolve(),out,args.epochs,args.device)
        export(weight,out/'export')
    else:
        export(args.export,out)
