"""Export the second, GLAD detector for the same upstream C++ replay."""
import ast,pickle,sys,types,shutil
from pathlib import Path
sys.path.append('/media/stafff/data2/UDTA_training/public_joint_20261208/vendor')
import torch,torch.nn as nn,onnxruntime as ort,numpy as np,warnings
from scripts.lt_score import replay,names
import scripts.lt_score as runner
import json
torch.set_num_threads(3)
base=Path('third_party/YOLO_LT/inference_py')
work=Path('tmp/ltbench/glad')
work.mkdir(exist_ok=True)
# Only the seven YOLOv5 layers referenced by this checkpoint. Skip training and plotting imports.
layers={}
for stem in ('common','yolo'):
    file=base/'yolov5/models'/f'{stem}.py'
    for item in ast.parse(file.read_text()).body:
        if isinstance(item,ast.ClassDef) and item.name in ('Conv','Bottleneck','C3','SPPF','Concat','Detect','Model'):
            exec(compile(ast.Module(body=[item],type_ignores=[]),str(file),'exec'))
            layers['models.'+stem,item.name]=globals()[item.name]
class Reader(pickle.Unpickler):
    def find_class(self,module,name):
        if (module,name) in layers:return layers[module,name]
        if module+'.'+name in allowed:return super().find_class(module,name)
        raise pickle.UnpicklingError((module,name))
allowed=set('''torch.LongStorage torch.HalfStorage torch.FloatStorage torch.DoubleStorage torch.nn.modules.upsampling.Upsample torch.nn.modules.pooling.MaxPool2d torch.nn.modules.container.ModuleList torch.nn.modules.container.Sequential torch.nn.modules.conv.Conv2d torch.nn.modules.batchnorm.BatchNorm2d torch.nn.modules.activation.SiLU torch._utils._rebuild_parameter torch._utils._rebuild_tensor_v2 numpy.core.multiarray._reconstruct numpy.dtype numpy.ndarray __builtin__.set _codecs.encode collections.OrderedDict'''.split())
module=types.ModuleType('limited')
module.Unpickler=Reader
ckpt=torch.load(base/'model/TensorRT_10/yolov5s_GLAD.pt',map_location='cpu',pickle_module=module)
model=(ckpt.get('ema') or ckpt['model']).float().eval()
for m in model.modules():
    if isinstance(m,nn.Upsample):m.recompute_scale_factor=None
    if isinstance(m,Detect):
        m.inplace=False
        m.grid=[torch.zeros(1)]*m.nl
        if 'anchor_grid' in m._buffers:del m.anchor_grid
        m.anchor_grid=[torch.zeros(1)]*m.nl
class Inference(nn.Module):
    def __init__(self):
        super().__init__()
        self.net=model
    def forward(self,x):return self.net(x)[0]
target=work/'glad.onnx'
net=Inference().eval()
torch.manual_seed(42)
x=torch.rand((1,3,640,640))
with torch.no_grad():
    y=net(x).numpy()
    torch.onnx.export(net,x,str(target),opset_version=13,input_names=['images'],output_names=['output'])
opt=ort.SessionOptions()
opt.intra_op_num_threads=3
pred=ort.InferenceSession(str(target),opt,providers=['CPUExecutionProvider']).run(None,{'images':x.numpy()})[0]
assert pred.shape==(1,25200,6)
np.testing.assert_allclose(y,pred,atol=.002,rtol=.0001)
print('validated',pred.shape,np.max(abs(y-pred)),flush=True)
for p in runner.model.parent.glob('*.onnx*'):
    if 'GDUT' not in p.name and not (work/p.name).exists():(work/p.name).symlink_to(p.resolve())
runner.model=target
main=runner.out
runner.out=main/'glad'
runner.out.mkdir(exist_ok=True)
for name in names:replay(name,json.loads((main/f'{name}.json').read_text()))
