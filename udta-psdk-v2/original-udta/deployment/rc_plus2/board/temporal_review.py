"""Offline candidate review. No authorization or track identity is inferred."""
import math
import numpy as np
from deployment.rc_plus2.board.guarded_uav import box_iou


def fully_visible(box, area):
    # A crop ending on the image boundary can hide the rest of a building
    # or vehicle. Keep these in the normal edge/re-entry review path.
    return min(box[0]-area[0], box[1]-area[1], area[2]-box[2], area[3]-box[3]) > 2


def review_candidates(detector, previous, now, area, proposals, accepted, conflicts):
    """Check small proposals against two strictly earlier, same-camera images.

    previous must be reset by the caller on source/zoom/geometry changes.
    The outputs are suggestions for operator review only.
    """
    if len(previous)!=2 or not now > previous[0][0] > previous[1][0] >= now-.35:
        return [], []
    alternatives, trace = [], []
    for b in proposals[:4]:
        x,y,r,d,score=b
        w,h=r-x,d-y
        if min(w,h)<=0 or max(w,h)>96 or b in conflicts or not fully_visible(b,area):
            continue
        if box_iou([b[:4]],[c[:4] for c in accepted+alternatives]).max(initial=0)>=.25:
            continue
        path=[b];rates=[]
        last=now
        for stamp, frame in previous:
            a,t,u,v,_=path[-1]
            old,_=detector.detect_selected(frame,area,[a,t,u-a,v-t],window=320)
            matches=[]
            for q in old:
                if not fully_visible(q,area):
                    continue
                dx=(q[0]+q[2]-a-u)*.5
                dy=(q[1]+q[3]-t-v)*.5
                if not (.6*w<=q[2]-q[0]<=1.6*w and .6*h<=q[3]-q[1]<=1.6*h):
                    continue
                if math.hypot(dx,dy)>max(10.,.8*max(w,h)):
                    continue
                rate=np.array([dx,dy])/(last-stamp)
                if rates and np.linalg.norm(rate-rates[-1])*(last-stamp)>max(5.,.45*max(w,h)):
                    continue
                matches.append((q,rate))
            if len(matches)!=1:
                break
            q,rate=matches[0]
            path.append(q)
            rates.append(rate)
            last=stamp
        if len(path)==3 and max(c[4] for c in path)>=.25:
            alternatives.append(b)
        trace.append(path)
    return alternatives,trace


def independent_displacement(current, older, area, path):
    """Measure detector displacement against a robust local background transform.

    Both frames must have the same geometry. Returns None when the background
    cannot be registered. Only applies to supplemental search proposals.
    """
    import cv2
    if len(path)!=3 or current.shape!=older.shape:
        return None
    x,y,u,v=path[0][:4]
    extent=max(u-x,v-y)
    radius=round(max(80,min(200,4*extent)))
    cx,cy=(x+u)/2,(y+v)/2
    l,t=max(area[0],round(cx-radius)),max(area[1],round(cy-radius))
    r,b=min(area[2],round(cx+radius)),min(area[3],round(cy+radius))
    def gray(frame):
        return cv2.cvtColor(frame[t:b,l:r],cv2.COLOR_BGR2GRAY)
    first,last=gray(current),gray(older)
    mask=np.full_like(first,255)
    cv2.circle(mask,(round(cx-l),round(cy-t)),round(extent*1.25),0,-1)
    points=cv2.goodFeaturesToTrack(first,100,.015,6,mask=mask)
    if points is None or len(points)<12:
        return None
    opts=dict(winSize=(19,19),maxLevel=3)
    mapped,ok,_=cv2.calcOpticalFlowPyrLK(first,last,points,None,**opts)
    back,seen,_=cv2.calcOpticalFlowPyrLK(last,first,mapped,None,**opts)
    stable=(ok[:,0]>0)&(seen[:,0]>0)&(np.linalg.norm(back-points,axis=2)[:,0]<=1.)
    if stable.sum()<12:
        return None
    source,target=points[stable,0],mapped[stable,0]
    matrix,inliers=cv2.estimateAffinePartial2D(source,target,ransacReprojThreshold=2.)
    if matrix is None or inliers.sum()<10 or inliers.mean()<.65:
        return None
    predicted=matrix@np.array([cx-l,cy-t,1.])
    a,d,c,e=path[-1][:4]
    shift=math.hypot((a+c)/2-l-predicted[0],(d+e)/2-t-predicted[1])
    return dict(displacement_px=shift, inliers=int(inliers.sum()),
                relative_motion=bool(shift>max(3.,.15*extent)))


def offline_search(detector, frame, previous, now, area):
    """PC replay entry. Keep supplemental evidence separate from auto confirmation."""
    raw,_=detector.detect(frame,area)
    base,verification=detector.verify_candidates(frame,area,raw)
    conflicts=[x['box'] for x in verification['checks'] if x.get('scene_conflict')]
    extra,paths=review_candidates(detector,previous,now,area,raw,base,conflicts)
    suggestions=[]
    for box in extra:
        path=next(x for x in paths if x[0]==box)
        evidence=independent_displacement(frame,previous[1][1],area,path)
        suggestions.append(dict(box=box,background=evidence,review_only=True))
    return dict(raw=raw,confirmed=base,suggestions=suggestions)
