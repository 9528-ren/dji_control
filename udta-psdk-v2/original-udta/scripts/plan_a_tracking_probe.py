"""Offline LETrack ablations. Predictions are diagnostics, never identity confirmations."""
import math
import numpy as np
from deployment.rc_plus2.board.r3_shift_trial import thumbnail, displacement


def center(box):
    x,y,w,h=box
    return np.array([x+w/2,y+h/2])


class Trial:
    def __init__(self, model, mode):
        if mode not in ('base','freeze','motion','both'):
            raise ValueError(mode)
        self.model=model
        self.motion=mode in ('motion','both')
        self.freeze=mode in ('freeze','both')

    def start(self, image, box, t):
        self.model.initialize(image,{'init_bbox':list(box)})
        self.t=t
        self.velocity=np.zeros(2)

    def step(self, image, t):
        dt=t-self.t
        if not math.isfinite(dt) or dt<=0:
            raise ValueError('Non-monotonic input')
        m=self.model
        prior=center(m.box)
        w,h=m.box[2:]
        side=math.ceil(4*math.sqrt(w*h))
        shift=np.zeros(2)
        if self.motion and dt<=.3:
            shift=np.clip(self.velocity*dt,-side/3,side/3)
            xy=np.clip(np.array(m.box[:2])+shift,0,[image.shape[1]-w,image.shape[0]-h])
            m.box=[*map(float,xy),w,h]
        cx,cy=center(m.box)
        left,top=round(cx-side/2),round(cy-side/2)
        old=m.memory
        x,y,bw,bh=m.track(image)['target_bbox']
        peak=(m.cold if old is None else m.warm).peak
        write=old is None or not self.freeze
        if not write:
            m.memory=old
        self.velocity=(.55*(center(m.box)-prior)/dt+.45*self.velocity if dt<=.3 else np.zeros(2))
        self.t=t
        return dict(box=[x,y,x+bw,y+bh],window=[left,top,left+side,top+side],
                    peak=peak,memory_updated=write)


