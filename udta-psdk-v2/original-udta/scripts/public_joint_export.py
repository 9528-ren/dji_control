"""Export the frozen offline candidate without touching a running deployment."""
import argparse,hashlib,json,os,shutil,sys
from pathlib import Path


def main(work):
    os.environ['YOLO_CONFIG_DIR']=str(work/'ultralytics_config')
    sys.path.insert(0,str(work/'vendor'))
    import onnx,torch
    from ultralytics import YOLO
    torch.set_num_threads(4)
    frozen=json.loads((work/'freeze.json').read_text())
    weights=Path(json.loads((work/'training_complete.json').read_text())['best'])
    if hashlib.sha256(weights.read_bytes()).hexdigest()!=frozen['weights_sha256']:
        raise ValueError('Frozen checkpoint changed')
    output=work/'export';output.mkdir(exist_ok=True)
    copied=output/'uav_public_joint.pt';shutil.copy2(weights,copied)
    size=960 if frozen['config']=='trained_960' else 640
    model=YOLO(str(copied));model.model.end2end=True
    path=Path(model.export(format='onnx',imgsz=size,opset=13,simplify=False,nms=False,dynamic=False,device='cpu'))
    graph=onnx.load(path);onnx.checker.check_model(graph)
    shape=lambda x:[int(d.dim_value) for d in x.type.tensor_type.shape.dim]
    report=dict(file=str(path),sha256=hashlib.sha256(path.read_bytes()).hexdigest(),
                inputs={v.name:shape(v) for v in graph.graph.input},outputs={v.name:shape(v) for v in graph.graph.output},
                opset=13,config=frozen['config'],deployment='Not deployed; offline artifact only')
    if list(report['inputs'].values())!=[[1,3,size,size]] or list(report['outputs'].values())!=[[1,300,6]]:
        raise ValueError(report)
    (output/'export_manifest.json').write_text(json.dumps(report,indent=2))
    print(json.dumps(report,indent=2))


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--work',type=Path,default=Path('/media/stafff/data2/UDTA_training/public_joint_20261208'))
    main(p.parse_args().work)
