"""Compact segmentation network trained on independently randomized synthetic rooms."""
import argparse
import json
import os
from pathlib import Path

import cv2
import numpy as np
import torch
from torch import nn
from torch.nn import functional as F

from .scene import IndoorScene
from .imaging import apply_imaging

OUT = Path(__file__).resolve().parents[1] / "output/indoor_release"
WEIGHTS = OUT / "perception.pt"
TARGETS = ("drone", "cart", "mannequin")
SIZE = (240, 136)


def block(inputs, outputs):
    return nn.Sequential(nn.Conv2d(inputs, outputs, 3, padding=1), nn.BatchNorm2d(outputs), nn.ReLU(),
                         nn.Conv2d(outputs, outputs, 3, padding=1), nn.BatchNorm2d(outputs), nn.ReLU())


class Segmenter(nn.Module):
    def __init__(self):
        super().__init__()
        self.a = block(3, 12)
        self.b = block(12, 20)
        self.c = block(20, 32)
        self.d = block(32, 48)
        self.up_c = block(80, 32)
        self.up_b = block(52, 20)
        self.up_a = block(32, 12)
        self.head = nn.Conv2d(12, 7, 1)

    def forward(self, image):
        a = self.a(image)
        b = self.b(F.max_pool2d(a, 2))
        c = self.c(F.max_pool2d(b, 2))
        x = self.d(F.max_pool2d(c, 2))
        for earlier, layer in ((c,self.up_c),(b,self.up_b),(a,self.up_a)):
            x = layer(torch.cat((F.interpolate(x, size=earlier.shape[-2:], mode="nearest"), earlier), 1))
        return self.head(x)


class VariedRoom(IndoorScene):
    def _view(self,t,camera):
        origin,basis,rays=super()._view(t,camera)
        origin+=self.offset
        return origin,basis,rays


def room(rng):
    scene = VariedRoom(*SIZE, hfov_deg=rng.uniform(54,88), layout=rng.choice(["open","aisle","clutter","clutter"]))
    scene.offset=np.array([rng.uniform(-.7,.7),rng.uniform(-.3,.4),rng.uniform(-.8,.8)],np.float32)
    if rng.random()<.5:
        h=rng.uniform(.5,2.8)
        scene.objects.append(((rng.uniform(-2.4,2.4),rng.uniform(1.5,6.),h/2),
                              (rng.uniform(.3,1.6),rng.uniform(.04,.15),h),41,"barrier",
                              rng.uniform([70,85,90],[170,195,210])))
    if rng.random()<.5:
        h=rng.uniform(.2,1.2)
        scene.objects.append(((rng.uniform(-2.4,2.4),rng.uniform(1.6,6.),h/2),
                              (rng.uniform(.4,1.4),rng.uniform(.35,1.1),h),25,"crate",(95,125,145)))
    shifts = {}
    objects = []
    for pos,size,idx,kind,color in scene.objects:
        if idx not in shifts:
            shifts[idx] = np.array([rng.uniform(-1.4,1.4),rng.uniform(-1.4,1.8),0])
        objects.append((pos+shifts[idx],size,idx,kind,np.clip(color*rng.uniform(.77,1.23,3),0,255)))
    scene.objects = objects
    return scene


def sample(rng, i):
    scene = room(rng)
    target = TARGETS[i%3]
    t = rng.uniform(0,8)
    frame = scene.render(t, target_type=target, camera=rng.choice(["fixed","translate","pan"]),
                         motion=rng.choice(["turn","crossing","fast","exit"]), target_present=i%11!=0,
                         target_y_offset_m=rng.uniform(-2.4,4.5), texture=rng.choice(["normal","normal","plain"]))
    preset = rng.choice(["clean","clean","low_light","led_banding","light_transition","glare","motion_blur","combined"])
    image = apply_imaging(frame["bgr"], preset, t_s=t, seed=i, frame_index=i)
    image = np.clip(image * rng.uniform(.83,1.17) + rng.uniform(-8,8),0,255).astype(np.uint8)
    if rng.random()<.8:
        ok,encoded=cv2.imencode(".jpg",image,[cv2.IMWRITE_JPEG_QUALITY,int(rng.integers(45,96))])
        if ok:
            image=cv2.imdecode(encoded,cv2.IMREAD_COLOR)
    label = np.zeros(image.shape[:2],np.uint8)
    for src,dst in ((4,1),(5,2),(8,3),(6,4+i%3)):
        label[frame["semantic"]==src] = dst
    return image,label


def train():
    OUT.mkdir(exist_ok=True, parents=True)
    torch.manual_seed(1937)
    rng = np.random.default_rng(51287)
    device = "cuda" if torch.cuda.is_available() else "cpu"
    torch.set_num_threads(3)
    pairs = [sample(rng,i) for i in range(1600)]
    images = torch.from_numpy(np.stack([a for a,b in pairs])).permute(0,3,1,2)
    labels = torch.from_numpy(np.stack([b for a,b in pairs]))
    model = Segmenter().to(device)
    opt = torch.optim.AdamW(model.parameters(), lr=.002)
    weights = torch.tensor([.5,2,1.5,8,12,10,8],device=device)
    for step in range(2000):
        ix = torch.randint(len(images),(12,))
        x,y = images[ix].to(device).float()/255,labels[ix].to(device).long()
        if step%2:
            x,y = x.flip([-1]),y.flip([-1])
        if step==1450:
            opt.param_groups[0]["lr"] = .0006
        logits = model(x)
        loss = F.cross_entropy(logits,y,weight=weights)
        opt.zero_grad()
        loss.backward()
        opt.step()
        if step%100==0:
            print(step, float(loss), flush=True)
    temporary = WEIGHTS.with_suffix(".tmp")
    torch.save(model.cpu().state_dict(),temporary)
    os.replace(temporary,WEIGHTS)


if __name__ == "__main__":
    if not WEIGHTS.exists():
        train()
