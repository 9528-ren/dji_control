"""Short optical-flow bridge for fragmented or briefly missing detections."""
import cv2
import numpy as np


class ShortTrack:
    def __init__(self):
        self.gray=None
        self.box=None
        self.points=None
        self.age=0

    def update(self,image,detection,fps):
        gray=cv2.cvtColor(image,cv2.COLOR_BGR2GRAY)
        prediction=None
        if self.points is not None and self.box is not None:
            points,ok,_=cv2.calcOpticalFlowPyrLK(self.gray,gray,self.points,None,winSize=(13,13),maxLevel=2)
            if points is not None:
                back,valid,_=cv2.calcOpticalFlowPyrLK(gray,self.gray,points,None,winSize=(13,13),maxLevel=2)
                if back is not None:
                    use=(ok.ravel()>0)&(valid.ravel()>0)&(np.linalg.norm((back-self.points)[:,0],axis=1)<1.5)
                    if use.sum()>=3:
                        dx,dy=np.median((points-self.points)[use,0],axis=0)
                        prediction=self.box+np.array([dx,dy,0,0])
        state="search"
        self.age+=1
        if detection is not None:
            box=np.array(detection,dtype=float)
            state="observed"
            if prediction is not None:
                # Preserve extent when an observation is mostly inside the previous silhouette.
                lo=np.maximum(box[:2],prediction[:2])
                hi=np.minimum(box[:2]+box[2:],prediction[:2]+prediction[2:])
                overlap=np.maximum(hi-lo,0).prod()/box[2:].prod()
                if overlap>.65 and box[2:].prod()<.70*prediction[2:].prod() and self.age<=max(1,round(.25*fps)):
                    box=prediction
                    state="partial_flow"
            if state=="observed":
                self.age=0
        elif prediction is not None and self.age<=max(1,round(.25*fps)):
            box=prediction
            state="flow"
        else:
            box=None
        self.points=None
        if box is not None:
            h,w=gray.shape
            lo=np.maximum(np.round(box[:2]).astype(int),0)
            hi=np.minimum(np.round(box[:2]+box[2:]).astype(int),[w,h])
            if np.all(hi-lo>=3):
                box=np.r_[lo,hi-lo].astype(float)
                x,y=lo
                points=cv2.goodFeaturesToTrack(gray[y:hi[1],x:hi[0]],16,.02,2)
                if points is not None:
                    self.points=points+lo.astype(np.float32)
            else:
                box=None
                state="search"
        self.gray,self.box=gray,box
        return (box.astype(int).tolist() if box is not None else None),state
