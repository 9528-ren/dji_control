"""Offline manual-review regions. Keep source rectangles untouched, no control or identity APIs."""
import cv2
import numpy as np


def local_region(frame, area, rect):
    """For small horizontal candidates with little texture, estimate dark foreground support."""
    x,y,u,v,confidence = rect
    l,t,r,b = area
    w,h = u-x,v-y
    if not (4<=min(w,h) and max(w,h)<=20 and w>1.1*h):
        return list(rect), "shape"
    cx,cy = (x+u)/2,(y+v)/2
    ox,oy = round(cx)-24,round(cy)-24
    if ox<l or oy<t or ox+48>r or oy+48>b:
        return list(rect), "edge"
    gray = cv2.cvtColor(frame[oy:oy+48,ox:ox+48],cv2.COLOR_BGR2GRAY)
    if np.mean(np.abs(cv2.Laplacian(gray,cv2.CV_32F)))>4 or gray.std()>15:
        return list(rect), "texture"
    yy,xx = np.mgrid[:48,:48]
    outer = (xx-24)**2+(yy-24)**2>14**2
    ring = gray[outer]
    median = float(np.median(ring))
    noise = max(1.,float(np.median(abs(ring-median)))*1.4826)
    roi = (np.abs(xx+ox-cx)<=w/2)&(np.abs(yy+oy-cy)<=h/2)
    dark = median-gray.astype(np.float32)
    peak = float(dark[roi].max())
    if peak<max(10,noise*4):
        return list(rect), "weak"
    pts = np.argwhere(roi & (dark>=max(noise*2,.32*peak)))
    if not 5<=len(pts)<=.4*w*h:
        return list(rect), "support"
    y0,x0 = pts.min(0)
    y1,x1 = pts.max(0)
    mx,my = (x0+x1)/2+ox,(y0+y1)/2+oy
    if abs(mx-cx)>.23*w or abs(my-cy)>.23*h:
        return list(rect), "offset"
    dx,dy = .4*(mx-cx),.4*(my-cy)
    width=max(.75*w,min(w,x1-x0+4))
    height=max(.75*h,min(h,y1-y0+4))
    return [cx+dx-width/2,cy+dy-height/2,cx+dx+width/2,cy+dy+height/2,confidence],"local"


def hints(candidates, original, area):
    """At most two provisional motion cues per image. Values are not detector confidences."""
    l,t,r,b = area
    output = []
    for x,y,u,v,energy in candidates:
        w,h=u-x,v-y
        if not (energy>=100 and 10<=min(w,h) and max(w,h)<=64):
            continue
        cx,cy=(x+u)/2,(y+v)/2
        if any(a<=cx<=c and d<=cy<=e for a,d,c,e,*_ in original+output):
            continue
        # Difference masks often cover only part of a silhouette.
        dw,dh = min(6,.27*w),min(6,.27*h)
        output.append([max(l,x-dw),max(t,y-dh),min(r,u+dw),min(b,v+dh),energy])
        if len(output)==2:
            break
    return output


def review(before, candidates, area):
    """Offline overlay only. Reconcile one-to-one and allow one extra hint."""
    l,t,r,b=area
    revised = [list(box) for box in before]
    touched=set()
    hint=None
    for x,y,u,v,energy in candidates:
        w,h=u-x,v-y
        if not (energy>=100 and 10<=min(w,h) and max(w,h)<=64):
            continue
        cx,cy=(x+u)/2,(y+v)/2
        matches=[]
        for i,(a,d,c,e,_) in enumerate(before):
            inter=max(0,min(c,u)-max(a,x))*max(0,min(e,v)-max(d,y))
            if inter>=.45*min(w*h,(c-a)*(e-d)):
                matches.append(i)
        if matches:
            if len(matches)!=1 or matches[0] in touched:
                continue
            i=matches[0]
            a,d,c,e,score=before[i]
            bw,bh=c-a,e-d
            if not (20<=bw<=64 and bw>1.3*bh and .7<=w/bw<=1.6 and .7<=h/bh<=1.8):
                continue
            if abs((a+c)/2-cx)>.25*bw or abs((d+e)/2-cy)>.35*bh:
                continue
            touched.add(i)
            revised[i]=[max(l,a-min(.18*bw,max(0,a-x+2))),max(t,d-min(.18*bh,max(0,d-y+2))),
                        min(r,c+min(.18*bw,max(0,u-c+2))),min(b,e+min(.18*bh,max(0,v-e+2))),score]
            continue
        if hint or min((cx-l)/(r-l),(r-cx)/(r-l),(cy-t)/(b-t),(b-cy)/(b-t))<.05:
            continue
        if w>30 and h>.85*w:
            continue
        dw,dh=min(8,.4*w),min(8,.4*h)
        hint=[max(l,x-dw),max(t,y-dh),min(r,u+dw),min(b,v+dh),energy]
    return revised,hint
