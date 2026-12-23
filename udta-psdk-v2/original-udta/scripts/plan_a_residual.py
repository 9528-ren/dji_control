"""Offline contrast experiment. Returns review coordinates only, no live flight dependencies."""
import cv2
import numpy as np


def difference(old, now):
    # Track stationary background at half resolution. Reject poorly constrained fits.
    a,b=cv2.pyrDown(old),cv2.pyrDown(now)
    pts=cv2.goodFeaturesToTrack(a,500,.005,10)
    if pts is None or len(pts)<24:
        return None
    q,ok,err=cv2.calcOpticalFlowPyrLK(a,b,pts,None)
    keep=((ok==1)&(err<18)).ravel()
    if keep.sum()<24:
        return None
    p=2*pts[keep,0]
    q=2*q[keep,0]
    H,valid=cv2.findHomography(p,q,cv2.RANSAC,2.5)
    if H is None or valid.sum()<24 or valid.mean()<.50:
        return None
    if min(np.ptp(p[valid.ravel()>0],axis=0)/np.array(now.shape[::-1]))<.35:
        return None
    aligned=cv2.warpPerspective(old,H,now.shape[::-1],borderValue=0)
    # Tolerate subpixel registration error and high-frequency background edges.
    upper=cv2.dilate(aligned,None)
    lower=cv2.erode(aligned,None)
    mask=cv2.erode(cv2.warpPerspective(np.full_like(old,255),H,now.shape[::-1]),None)==255
    residual=cv2.max(cv2.subtract(now,upper),cv2.subtract(lower,now))
    residual[~mask]=0
    return residual


def residual_candidates(now,previous):
    if len(previous)!=2:
        return [],"missing"
    maps=[difference(image,now) for image in previous]
    if any(m is None for m in maps):
        return [],"registration"
    m=cv2.min(*maps).astype(np.float32)
    if (m>10).mean()>.03:
        return [],"clutter"
    # A small coherent residual should stand out relative to nearby clutter.
    small=cv2.blur(m,(3,3))
    medium=cv2.blur(m,(7,7))
    outer=np.maximum(0,(cv2.blur(m,(41,41))*1681-cv2.blur(m,(17,17))*289)/1392)
    salience=(small+medium)/(4+outer*6)
    peaks=(salience==cv2.dilate(salience,np.ones((25,25),np.uint8)))&(salience>=1)
    y,x=np.where(peaks)
    found=[]
    for j in np.argsort(-salience[y,x])[:100]:
        u,v=int(x[j]),int(y[j])
        if not (20<=u<now.shape[1]-20 and 20<=v<now.shape[0]-20):
            continue
        tile=m[v-8:v+9,u-8:u+9]
        points=np.argwhere(tile>=max(6.,.25*small[v,u]))
        if not 4<=len(points)<=100:
            continue
        dy,dx=np.median(points,axis=0)-8
        if max(abs(dx),abs(dy))>3:
            continue
        energy=round(float(salience[v,u]),3)
        found.append([float(u+dx-7),float(v+dy-5),float(u+dx+7),float(v+dy+5),energy])
    return found,"ok"
