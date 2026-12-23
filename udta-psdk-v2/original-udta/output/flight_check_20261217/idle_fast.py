"""Single sequential frame only. Keep auxiliary features device-side and clear after each frame."""
from deployment.manifold3.tensorrt_detect import prepare,decode
from deployment.rc_plus2.board.guarded_uav import GuardedUav,source_canvas
import numpy as np,cv2,onnxruntime as ort,hashlib,json
from time import monotonic
from pathlib import Path

def filtered(y,geometry):
 return [r[:5] for r in decode(y[0],.005,*geometry) if r[5]==0]

class SharedPrimary:
 def __init__(self,model,gpu):
  self.main=model
  self.gpu=gpu
  self.saved=[]
 def predict_batch(self,images):
  self.saved.clear()
  boxes=[]
  for a in images:
   x,g,l,t=prepare(a,640,640)
   blob=np.ascontiguousarray(x.transpose(2,0,1)[None],dtype=np.float32)
   blob/=255.
   io=self.main.io_binding()
   io.bind_cpu_input('images',blob)
   for j,k in enumerate(self.main.get_outputs()):
    io.bind_output(k.name,'cuda' if self.gpu and j else 'cpu')
   self.main.run_with_iobinding(io)
   y,*features=io.get_outputs()
   geometry=(g,l,t,a.shape)
   boxes.append(filtered(y.numpy(),geometry))
   self.saved.append((a,geometry,features))
  return boxes

class SharedSecondary:
 def __init__(self,aux,primary):self.aux=aux;self.primary=primary
 def predict_batch(self,images):
  saved=self.primary.saved
  if len(images)!=len(saved):raise ValueError('Wrong view count')
  result=[]
  for image,(original,geometry,features) in zip(images,saved):
   if not np.array_equal(image,original):raise ValueError('View mismatch')
   io=self.aux.io_binding()
   for k,v in zip(self.aux.get_inputs(),features):io.bind_ortvalue_input(k.name,v)
   io.bind_output('output0','cpu')
   self.aux.run_with_iobinding(io)
   result.append(filtered(io.get_outputs()[0].numpy(),geometry))
  return result

import tensorrt as trt

class FastPrimary:
    """One synchronous stream per instance. Each view has its own feature storage."""
    def __init__(self, plan, head, aux):
        self.logger = trt.Logger(trt.Logger.ERROR)
        self.runtime = trt.Runtime(self.logger)
        self.engine = engine = self.runtime.deserialize_cuda_engine(plan)
        if engine is None:
            raise RuntimeError("Invalid plan for this board")
        self.context = engine.create_execution_context()
        self.head, self.pool, self.saved = head, [], []
        inputs = head.get_inputs()
        self.names = [v.name for v in inputs]
        assert [(v.name,v.shape) for v in aux.get_inputs()] == [('/model'+v.name,v.shape) for v in inputs]
        expected = {'images':[1,3,640,640], **{v.name:v.shape for v in inputs}}
        self.order = [engine.get_binding_name(i) for i in range(engine.num_bindings)]
        assert set(self.order) == set(expected)
        for i,name in enumerate(self.order):
            assert engine.binding_is_input(i) == (name=='images')
            assert engine.get_binding_dtype(i)==trt.float32
            assert engine.get_binding_format(i)==trt.TensorFormat.LINEAR
            assert list(engine.get_binding_shape(i))==expected[name]
        self.shapes = expected
        self.input = self.allocate('images')

    def allocate(self,name):
        return ort.OrtValue.ortvalue_from_shape_and_type(self.shapes[name],np.float32,'cuda',0)

    def slot(self,index):
        if index==len(self.pool):
            values = {name:self.allocate(name) for name in self.names}
            io = self.head.io_binding()
            for name,value in values.items():
                io.bind_ortvalue_input(name,value)
            io.bind_output('output0','cpu')
            buffers = dict(values,images=self.input)
            self.pool.append(([buffers[k].data_ptr() for k in self.order],io,list(values.values())))
        return self.pool[index]

    def predict_batch(self,images):
        self.saved.clear()
        results = []
        for index,a in enumerate(images):
            x,g,l,t = prepare(a,640,640)
            blob = np.ascontiguousarray(x.transpose(2,0,1)[None],dtype=np.float32)
            blob /= 255.
            ptrs,io,features = self.slot(index)
            self.input.update_inplace(blob)
            if not self.context.execute_v2(ptrs):
                raise RuntimeError("TensorRT execution failed")
            self.head.run_with_iobinding(io)
            geometry = (g,l,t,a.shape)
            results.append(filtered(io.get_outputs()[0].numpy(),geometry))
            self.saved.append((a,geometry,features))
        return results
class CheckedPrimary:
    """Re-evaluate only uncertain views, retaining matched feature tensors for the auxiliary head."""
    def __init__(self, fast, original, config):
        self.fast, self.original, self.config = fast, original, config
        self.saved = []
        self.rechecks = 0

    def predict_batch(self, images):
        self.saved.clear()
        try:
            result = self.fast.predict_batch(images)
            self.saved.extend(self.fast.saved)
            uncertain = [i for i, boxes in enumerate(result)
                         if any(self.config['rescue_threshold'] <= b[4] < self.config['weak_limit'] for b in boxes)]
            if uncertain:
                checks = self.original.predict_batch([images[i] for i in uncertain])
                for j,i in enumerate(uncertain):
                    result[i] = checks[j]
                    self.saved[i] = self.original.saved[j]
                self.rechecks += len(uncertain)
            return result
        finally:
            self.fast.saved.clear()
            self.original.saved.clear()

def session(k):
    opt = ort.SessionOptions()
    opt.intra_op_num_threads = 2
    s = ort.InferenceSession(models[k],opt,providers=[('CUDAExecutionProvider',{'cudnn_conv_algo_search':'HEURISTIC'}),'CPUExecutionProvider'])
    assert s.get_providers()[0]=='CUDAExecutionProvider'
    return s


expected={'aux': '6e97fcd58e19acccd882304f443b1665d922a5bed6588ad6ccb2ab5a200b1147', 'half_features': 'a8484e796569232011a66f50a11abbd0e8290822084acdfaa409fd5a627f834e', 'head': '4a38007a8e760b4f90c810d50fc2f1dc0913dbe46a6eb9f1220fd576d9b782d5', 'engine': '9e966fc450bcdbb45016500c8cac99619a5f323e3e4e34151dccc8de0566780c'}
models={}
def init_fast(guard):
    assert [guard.profile[k]['sha256'] for k in ('primary','secondary')]==['8b5f88ee1be1673606079074563d2eea5be215e3751eba3ed4b608591dff39cf','b8edefb91d3e58a6282698b92437fa8565f5dad0d216484da0ffb31a3776cb1b']
    for k,h in expected.items():
        models[k]=(Path(__file__).parent/k).read_bytes()
        if hashlib.sha256(models[k]).hexdigest()!=h:raise ValueError('Wrong asset '+k)
    aux=session('aux')
    primary=CheckedPrimary(FastPrimary(models['engine'],session('head'),aux),
                           SharedPrimary(session('half_features'),True),guard.config)
    guard.idle_heads=[primary,SharedSecondary(aux,primary)]
    models.clear()
    idle_scan(guard,np.zeros((960,1280,3),np.uint8),[0,0,1280,960])

def idle_scan(guard,image,area):
    original=guard.heads
    guard.heads=guard.idle_heads
    try:
        return guard.detect(image,area)
    finally:
        guard.idle_heads[0].saved.clear()
        guard.heads=original
