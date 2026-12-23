"""Experimental local rectangle regression, trained only on public NPS training clips."""
from hashlib import sha256
import json
from pathlib import Path

import cv2
import numpy as np
import torch
from torch import nn
from scripts.plan_a_holdout import MANIFEST, ROOT, records, source_canvas

TRAIN = {f"Clip_{i}" for i in (1,3,7,13,17,20,28,32,36,50)}


def net():
    layers = []
    for a,b in ((1,12),(12,20),(20,32)):
        layers.extend([nn.Conv2d(a,b,3,padding=1,bias=False),nn.BatchNorm2d(b),nn.ReLU(),
                       nn.MaxPool2d(2)])
    return nn.Sequential(*layers,nn.Flatten(),nn.Linear(512,64),nn.ReLU(),nn.Linear(64,4))


def patch(gray,x,y,side):
    scale = 32/side
    return cv2.warpAffine(gray,np.float32([[scale,0,15.5-scale*x],[0,scale,15.5-scale*y]]),
                          (32,32),borderMode=cv2.BORDER_REFLECT_101)


def tensor(images):
    x = torch.from_numpy(np.array(images)).float().unsqueeze(1)
    x = x-x.mean((2,3),keepdim=True)
    return (x/(x.square().mean((2,3),keepdim=True)+36).sqrt()).clamp(-5,5)


def training():
    rng = np.random.default_rng(20261215)
    images, labels, audit = [], [], []
    # decoded_sha256 refers to pre-JPEG video pixels. Check both source and cached JPEG.
    held = {key for r in records(MANIFEST) if r.get("source")=="NPS-Drones"
            and r["split"]!="train" for key in (r["decoded_sha256"],sha256(Path(r["image"]).read_bytes()).hexdigest())}
    for r in records(MANIFEST):
        if r.get("source")!="NPS-Drones" or r["split"]!="train" or r["sequence_id"] not in TRAIN:
            continue
        raw = Path(r["image"]).read_bytes()
        im = cv2.imdecode(np.frombuffer(raw,np.uint8),cv2.IMREAD_COLOR)
        digest = sha256(raw).hexdigest()
        if digest in held or r["decoded_sha256"] in held or im.shape[:2]!=(r["height"],r["width"]):
            raise ValueError(r["id"])
        frame, boxes, (l,t,right,bottom) = source_canvas(im,r["boxes"])
        gray = cv2.cvtColor(frame,cv2.COLOR_BGR2GRAY)
        before = len(labels)
        for x,y,u,v in boxes:
            w,h = u-x,v-y
            if min(w,h)<4 or max(w,h)>70 or min(x-l,y-t,right-u,bottom-v)<2:
                continue
            for _ in range(5):
                side = max(20.,max(w,h)*rng.uniform(1.7,5.5))
                dx,dy = rng.uniform(-.15,.15,2)
                cx,cy = (x+u)/2-side*dx,(y+v)/2-side*dy
                if not (l<=cx-side/2 and cx+side/2<=right and t<=cy-side/2 and cy+side/2<=bottom):
                    continue
                images.append(patch(gray,cx,cy,side))
                labels.append([dx,dy,w/side,h/side])
        if len(labels)>before:
            audit.append(dict(id=r["id"],clip=r["sequence_id"],sha256=digest,n=len(labels)-before))
    (ROOT/"training.jsonl").write_text("".join(json.dumps(a)+"\n" for a in audit))
    return tensor(images), torch.tensor(labels,dtype=torch.float32)


def main():
    ROOT.mkdir(exist_ok=True,parents=True)
    torch.manual_seed(20261215)
    torch.set_num_threads(4)
    cv2.setNumThreads(1)
    x,y = training()
    print("patches",len(y),flush=True)
    model = net()
    opt = torch.optim.AdamW(model.parameters(),lr=.002)
    sched = torch.optim.lr_scheduler.CosineAnnealingLR(opt,16)
    for epoch in range(16):
        total = 0.
        for i in torch.randperm(len(x)).split(128):
            inputs, targets = x[i], y[i]
            if torch.rand(()) < .5:
                inputs = inputs.flip(3)
                targets[:,0].neg_()
            if torch.rand(()) < .5:
                inputs = -inputs
            output = model(inputs)
            loss = nn.functional.smooth_l1_loss(output, targets, beta=.03)
            opt.zero_grad()
            loss.backward()
            opt.step()
            total += float(loss.detach())*len(i)
        sched.step()
        print(epoch+1,total/len(x),flush=True)
        if epoch+1 in (8,16):
            torch.save(model.state_dict(),ROOT/f"local_{epoch+1}.pt")


if __name__=="__main__":
    main()
