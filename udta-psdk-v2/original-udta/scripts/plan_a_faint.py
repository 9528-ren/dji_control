"""Offline visual audit for narrow intensity minima. Output is a point, not an identity."""
import cv2
import numpy as np


def minimum(image):
    gray=cv2.cvtColor(image,cv2.COLOR_BGR2GRAY)
    smooth=cv2.blur(gray,(3,1))
    dark=cv2.subtract(cv2.blur(gray,(9,9)),smooth)
    peak=cv2.dilate(dark,np.ones((9,9),np.uint8))
    valid=(peak==dark)&(dark>=12)&(image[:,:,0].astype('int16')-image[:,:,2]>=8)
    valid[:8]=valid[-8:]=False
    valid[:,:8]=valid[:,-8:]=False
    y,x=np.where(valid)
    if not len(x):
        return None
    # Require a return to similar intensities on both sides of a narrow depression.
    ref=np.minimum(smooth[y-3,x],smooth[y+3,x]).astype(float)-smooth[y,x]
    sides=np.minimum(smooth[y,x-6],smooth[y,x+6]).astype(float)-smooth[y,x]
    score=np.minimum(ref,sides)*.6+dark[y,x]*.4
    best=None
    for j in np.argsort(-score)[:35]:
        if score[j]<12:
            break
        u,v=int(x[j]),int(y[j])
        tile=gray[v-7:v+8,u-7:u+8].astype(float)
        border=np.concatenate((tile[:4].ravel(),tile[-4:].ravel()))
        mad=np.median(abs(border-np.median(border)))
        mask=tile<np.median(border)-max(.42*score[j],8)
        yy,xx=np.where(mask)
        if not 5<=len(xx)<=32 or np.ptp(yy)>3 or np.ptp(xx)<3 or np.ptp(xx)>10:
            continue
        strength=round(float(score[j]/(3+mad)),3)
        if strength>=4 and (best is None or strength>best[-1]):
            best=[u,v,strength]
    return best
