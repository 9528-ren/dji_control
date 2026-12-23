"""Offline translation experiment. No identity, detection or control outputs."""
import cv2
import numpy as np
from deployment.rc_plus2.board.r3_motion_review import BackgroundShift


def thumbnail(rgb):
    small=cv2.resize(rgb,(320,240),interpolation=cv2.INTER_AREA)
    grey=cv2.cvtColor(small,cv2.COLOR_RGB2GRAY).astype(np.float32)
    return grey-cv2.GaussianBlur(grey,(0,0),2)


def displacement(previous, current):
    """Two disjoint strips must support the same translation in working pixels."""
    shifts=[]
    for y in (40,120):
        a,b=previous[y:y+80],current[y:y+80]
        if min(a.std(),b.std())<2:
            return None
        shift,response=cv2.phaseCorrelate(a.copy(),b.copy(),cv2.createHanningWindow((320,80),cv2.CV_32F))
        if not np.isfinite([*shift,response]).all() or response<.18:
            return None
        shifts.append(np.array(shift)*4)
    if np.linalg.norm(shifts[0]-shifts[1])>8:
        return None
    shift=np.mean(shifts,axis=0)
    return shift if np.linalg.norm(shift)<=200 else None


class ShiftTrial:
    """Use only on the 1280x960 BGR replay canvas."""
    def __init__(self):
        self.backup=BackgroundShift(robust=True)
        self.previous=None

    def update(self, image, area, stamp):
        if image.shape!=(960,1280,3) or image.dtype!=np.uint8:
            raise ValueError("Expected 1280x960 uint8 BGR")
        old=self.backup.timestamp
        same=self.backup.area==tuple(area)
        dx,dy,response=self.backup.update(image,area,stamp)
        prior=self.previous
        self.previous=thumbnail(cv2.cvtColor(image,cv2.COLOR_BGR2RGB))
        if prior is None or not same or stamp-old>.3:
            return 0.,0.,'reset'
        l,t,r,b=area
        if l==0 and r==1280 and t<=160 and b>=800:
            pair=displacement(prior,self.previous)
            if pair is not None:
                return float(pair[0]),float(pair[1]),'strips'
        return dx,dy,'backup' if response else 'unknown'
