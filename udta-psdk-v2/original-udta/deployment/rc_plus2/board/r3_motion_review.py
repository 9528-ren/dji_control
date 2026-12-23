"""Image-only diagnostics for replay. Does not publish target or control messages."""
import cv2
import numpy as np


class BackgroundShift:
    """Estimate translation on the active image, excluding the preview padding."""
    def __init__(self,robust=False):
        self.robust=robust
        self.window=cv2.createHanningWindow((320,180),cv2.CV_32F)
        self.previous=None
        self.timestamp=None
        self.area=None

    def update(self,image,area,stamp):
        if not np.isfinite(stamp) or (self.timestamp is not None and stamp<=self.timestamp):
            raise ValueError('Expected increasing source times')
        l,t,r,b=area
        if not (0<=l<r<=image.shape[1] and 0<=t<b<=image.shape[0]):
            raise ValueError('Invalid active area')
        small=cv2.resize(image[t:b,l:r],(320,180),interpolation=cv2.INTER_AREA)
        if small.ndim==3:
            small=cv2.cvtColor(small,cv2.COLOR_BGR2GRAY)
        current=small.astype(np.float32)
        prev,old,region=self.previous,self.timestamp,self.area
        self.previous,self.timestamp,self.area=current,stamp,tuple(area)
        if prev is None or region!=self.area or stamp-old>.3 or min(prev.std(),current.std())<3:
            return (0.,0.,0.)
        # OpenCV may apply the window in place.
        (x,y),confidence=cv2.phaseCorrelate(prev.copy(),current.copy(),self.window)
        if self.robust and confidence<.35:
            # Recover a large pan only when several non-flat image regions agree.
            shifts=[]
            for top in (24,72,120):
                for left in (80,136,192):
                    tile=prev[top:top+32,left:left+48]
                    if tile.std()<6:
                        continue
                    response=cv2.matchTemplate(current,tile,cv2.TM_CCOEFF_NORMED)
                    _,peak,_,(u,v)=cv2.minMaxLoc(response)
                    if peak<.55:
                        continue
                    response[max(0,v-5):v+6,max(0,u-5):u+6]=-1
                    if peak-float(response.max())>=.08:
                        shifts.append((u-left,v-top))
            if len(shifts)>=3:
                center=np.median(shifts,axis=0)
                agree=np.max(np.abs(np.asarray(shifts)-center),axis=1)<=5
                if agree.sum()>=max(3,.6*len(shifts)):
                    x,y=np.median(np.asarray(shifts)[agree],axis=0)
                    confidence=float(agree.mean())
        dx,dy=x*(r-l)/320,y*(b-t)/180
        if not np.isfinite([dx,dy,confidence]).all() or confidence<.35 or abs(x)>64 or abs(y)>36:
            return (0.,0.,0.)
        return (dx if abs(dx)>=2 else 0.,dy if abs(dy)>=2 else 0.,confidence)


class PatchReview:
    """Frozen selection template. A patch match is a hint only."""
    def __init__(self,image,box):
        x,y,w,h=box
        self.shape=(round(w),round(h))
        self.anchor=cv2.getRectSubPix(cv2.cvtColor(image,cv2.COLOR_BGR2GRAY),self.shape,(x+w/2,y+h/2))

    def match(self,image,prediction,area):
        x,y,right,bottom=prediction
        w,h=self.shape
        if self.anchor.std()<5 or w<6 or h<6:
            return None
        cx,cy=round((x+right)/2),round((y+bottom)/2)
        l,t,r,b=area
        x0,y0=max(l,cx-2*w),max(t,cy-2*h)
        roi=image[y0:min(b,cy+2*h),x0:min(r,cx+2*w)]
        if roi.shape[0]<h or roi.shape[1]<w:
            return None
        response=cv2.matchTemplate(cv2.cvtColor(roi,cv2.COLOR_BGR2GRAY),self.anchor,cv2.TM_CCOEFF_NORMED)
        _,score,_,(i,j)=cv2.minMaxLoc(response)
        response[max(0,j-h//2):j+h//2+1,max(0,i-w//2):i+w//2+1]=-1
        second=float(response.max())
        return [x0+i,y0+j,x0+i+w,y0+j+h,score,second]


class MotionReplay:
    """Use a replay-owned LETrack instance. A lost review never auto-selects."""
    def __init__(self,runtime,detector,review,overlap,clear,area,mode):
        self.runtime=runtime
        self.detector=detector
        self.review=review
        self.overlap=overlap
        self.clear=clear
        self.area=area
        self.mode=mode
        self.shift=BackgroundShift(robust=mode in ('bounded','lean'))

    def initialize(self,frame,box,seq,stamp):
        self.review.select(seq,stamp)
        self.shift.update(frame,self.area,stamp)
        self.runtime.initialize(cv2.cvtColor(frame,cv2.COLOR_BGR2RGB),{'init_bbox':list(box)})

    def observe(self,image,stamp,remaining):
        dx,dy,response=(0.,0.,0.)
        if self.mode!='baseline':
            dx,dy,response=self.shift.update(image,self.area,stamp)
            l,t,r,b=self.area
            x,y,w,h=self.runtime.box
            self.runtime.box=[float(np.clip(x+dx,l,r-w)),float(np.clip(y+dy,t,b-h)),w,h]
        x,y,w,h=self.runtime.track(cv2.cvtColor(image,cv2.COLOR_BGR2RGB))['target_bbox']
        prediction=[x,y,x+w,y+h]
        def detect(box,side):
            try:
                return self.detector.detect_selected(image,self.area,box,side)
            finally:
                self.clear()
        boxes,info=detect([x,y,w,h],480)
        views=info['views']
        retried=False
        budget={'retry':.060,'bounded':.050}.get(self.mode)
        if budget is not None and not boxes and remaining()>=budget:
            # Shift by roughly half a stride after scaling to 640. Same source frame.
            retried=True
            boxes,info=detect([x+5,y+4,w,h],480)
            views+=info['views']
        return dict(prediction=prediction,boxes=boxes,views=views,retried=retried,
                    shift=[dx,dy,response])
