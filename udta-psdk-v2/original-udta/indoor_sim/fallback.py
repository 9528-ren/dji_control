"""Independent object detectors for reacquisition from unmarked RGB imagery."""
from pathlib import Path

import numpy as np


class Fallback:
    def __init__(self):
        self.models={}

    def find(self,image,target,prior):
        if target=="cart":
            return None
        if target not in self.models:
            from ultralytics import YOLO
            root=Path(__file__).resolve().parents[1]
            path=root/("results/detection/yolo26n_p2/weights/best.pt" if target=="drone" else "yolo11n.pt")
            self.models[target]=YOLO(str(path))
        boxes=self.models[target].predict(image,classes=[0],conf=.35,device="cpu",imgsz=480,
                                          verbose=False)[0].boxes.xyxy.cpu().numpy()
        choices=[]
        for x0,y0,x1,y1 in boxes.round().astype(int).tolist():
            center=np.array([(x0+x1)/2,(y0+y1)/2])
            if prior is None or np.linalg.norm(center-prior)<image.shape[1]*.18:
                choices.append(([x0,y0,x1-x0,y1-y0],center))
        return choices[0] if len(choices)==1 else None
