"""Export the frozen FP32 segmentation stage and check it against desktop eager inference."""
import hashlib
import json
import platform

import cv2
import numpy as np
import torch

from .components import FILTER
from .final_model import OUT,SIZE,WEIGHTS,Segmenter
from .matrix import OUTPUT,ROOT


@torch.inference_mode()
def export(weights,artifact):
    torch.set_num_threads(2)
    model=Segmenter().eval()
    model.load_state_dict(torch.load(weights,map_location="cpu",weights_only=True))
    example=torch.zeros(1,3,SIZE[1],SIZE[0])
    exported=torch.jit.freeze(torch.jit.trace(model,example))
    temp=artifact.with_suffix(".tmp")
    torch.jit.save(exported,str(temp))
    loaded=torch.jit.load(str(temp))
    errors=[]
    for case in ("cart_low_light","mannequin_glare","drone_occlusion"):
        cap=cv2.VideoCapture(str(OUTPUT/case/"input.mp4"))
        try:
            for _ in range(6):
                ok,image=cap.read()
                if not ok:
                    raise ValueError(case)
                image=cv2.resize(image,SIZE,interpolation=cv2.INTER_AREA)
                tensor=torch.from_numpy(image).permute(2,0,1)[None].float()/255
                a,b=model(tensor),loaded(tensor)
                torch.testing.assert_close(b,a,rtol=1e-4,atol=5e-5)
                errors.append(float((b-a).abs().max()))
        finally:
            cap.release()
    temp.replace(artifact)
    return dict(compared_frames=len(errors),max_abs_logit_error=max(errors))


def main():
    artifacts={}
    for label,weights in (("obstacles",WEIGHTS),("target",OUT/"target_perception.pt")):
        path=OUT/(label+"_fp32.torchscript")
        artifacts[path.name]=export(weights,path)
    files=[*(OUT/k for k in artifacts),WEIGHTS,FILTER,OUT/"target_perception.pt",OUT/"target_components.xml",
           ROOT/"yolo11n.pt",ROOT/"results/detection/yolo26n_p2/weights/best.pt"]
    manifest=dict(input="float32[1,3,136,240], BGR / 255, INTER_AREA",
                  classes=["background","column","crate","barrier","drone","cart","mannequin"],
                  exports=artifacts,python=platform.python_version(),opencv=cv2.__version__,torch=torch.__version__,
                  sha256={str(path.relative_to(ROOT)):hashlib.sha256(path.read_bytes()).hexdigest() for path in files})
    (OUT/"release_manifest.json").write_text(json.dumps(manifest,indent=2))
    print("Validated both exported segmentation stages",flush=True)


if __name__=="__main__":
    main()
