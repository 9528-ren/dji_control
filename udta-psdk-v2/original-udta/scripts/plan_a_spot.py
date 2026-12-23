"""Single frame contrast cues for archived color footage. No labels or temporal state."""
import cv2
import numpy as np


def spots(image):
    # Local dark excursions in smooth blue-gray regions. Exclude padding upstream.
    gray=cv2.cvtColor(image,cv2.COLOR_BGR2GRAY)
    local=cv2.blur(gray,(3,3))
    diff=cv2.subtract(cv2.blur(gray,(13,13)),local)
    peak=cv2.dilate(diff,np.ones((13,13),np.uint8))
    mask=(peak==diff)&(diff>=11)&(image[:,:,0].astype(np.int16)-image[:,:,2]>=8)
    mask[:12]=mask[-12:]=False
    mask[:,:12]=mask[:,-12:]=False
    y,x=np.where(mask)
    if not len(y):
        return []
    # Compare against the surrounding texture without the central patch.
    a=diff.astype(np.float32)
    a*=a
    outer=(cv2.blur(a,(25,25))*625-cv2.blur(a,(11,11))*121)/504
    z=diff[y,x]/np.sqrt(4+np.maximum(0,outer[y,x]))
    selected=[]
    for j in np.argsort(-z)[:100]:
        if z[j]<3:
            break
        u,v=int(x[j]),int(y[j])
        if any(abs(u-i)<12 and abs(v-k)<12 for i,k,_ in selected):
            continue
        crop=diff[v-5:v+6,u-5:u+6]
        yy,xx=np.where(crop>=diff[v,u]*.55)
        if not 4<=len(xx)<=40 or np.ptp(yy)>7 or np.ptp(xx)<np.ptp(yy):
            continue
        selected.append([u,v,round(float(z[j]),3)])
        if len(selected)==5:
            break
    return selected
