"""Causal background suppression for offline, manually seeded R3 replay."""
from collections import deque
import cv2
import numpy as np


class AlignedHistory:
    def __init__(self):
        self.frames=deque(maxlen=31)
        self.total=np.zeros(2)
        self.area=None

    def push(self,image,stamp,area,shift,box):
        dx,dy,confidence=shift
        if not np.isfinite([stamp,dx,dy,confidence]).all():
            raise ValueError('Non-finite observation')
        if self.frames and stamp<=self.frames[-1][0]:
            raise ValueError('Repeated or out-of-order frame')
        if (self.area!=tuple(area) or confidence<.35 or
                (self.frames and stamp-self.frames[-1][0]>.30)):
            self.frames.clear()
            self.total[:]=0
        self.area=tuple(area)
        self.total+=[dx,dy]
        l,t,r,b=area
        x,y,w,h=box
        a=max(l,min(r-480,round(x+w/2)-240))
        c=max(t,min(b-480,round(y+h/2)-240))
        if min(r-l,b-t)<480:
            self.frames.clear()
            return
        self.frames.append((stamp,self.total.copy(),a,c,image[c:c+480,a:a+480].copy()))

    def residual(self):
        if len(self.frames)<8:
            return None
        now,offset,a,c,image=self.frames[-1]
        stack=[]
        for stamp,old,x,y,patch in self.frames:
            if not .40<=now-stamp<=2.55:
                continue
            dx,dy=np.rint(offset-old).astype(int)
            u,v=a+80-x-dx,c+80-y-dy
            if 0<=u<=160 and 0<=v<=160:
                stack.append(patch[v:v+320,u:u+320])
        if len(stack)<3:
            return None
        chosen=[stack[i] for i in np.linspace(0,len(stack)-1,5 if len(stack)>=5 else 3,dtype=int)]
        # Compare/swap on uint8 images avoids a float64 megapixel stack.
        for i in range(1,len(chosen)):
            for j in range(i,0,-1):
                x,y=chosen[j-1:j+1]
                chosen[j-1],chosen[j]=cv2.min(x,y),cv2.max(x,y)
        background=chosen[len(chosen)//2]
        current=image[80:400,80:400]
        mask=cv2.absdiff(cv2.cvtColor(current,cv2.COLOR_BGR2GRAY),
                         cv2.cvtColor(background,cv2.COLOR_BGR2GRAY))
        if (mask>50).mean()>.25:
            return None
        return cv2.addWeighted(current,2.,background,-2.,128.),a+80,c+80


class BackgroundReplay:
    """Causal, current-frame review. The tracker's memory is never rewritten from residuals."""
    def __init__(self,runner):
        self.runner=runner
        self.review=runner.review
        self.history=AlignedHistory()
        self.weak=False
        self.streak=0
        self.missed=False
        self.return_to_raw=False

    def initialize(self,frame,box,seq,stamp):
        self.history=AlignedHistory()
        self.weak=False
        self.streak=0
        self.missed=False
        self.return_to_raw=False
        self.runner.initialize(frame,box,seq,stamp)
        self.history.push(frame,stamp,self.runner.area,(0.,0.,1.),box)

    def prime(self, frames, image, stamp, shift):
        """Initialize background from earlier decoded frames, with no past target boxes."""
        if len(self.history.frames)!=1 or stamp!=self.history.frames[-1][0]:
            raise ValueError('Prime only immediately after selection')
        selected=self.history.frames[-1][0]
        frames=list(frames)
        stamps=[stamp for image,stamp in frames]
        if (any(not np.isfinite(stamp) or stamp>=selected for stamp in stamps)
                or any(b<=a for a,b in zip(stamps,stamps[1:]))):
            raise ValueError('Background must precede the selected frame')
        # Bounds are independent of cache size and video duration.
        frames=[(im,t) for im,t in frames if selected-2.55<=t][-30:]
        runner=self.runner
        l,t,r,b=runner.area
        history=AlignedHistory()
        for previous,when in frames:
            if previous.ndim!=3 or previous.shape[0]<b or previous.shape[1]<r:
                raise ValueError('Cached image region changed')
            movement=shift.update(previous,runner.area,when)
            history.push(previous,when,runner.area,movement,runner.runtime.box)
        movement=shift.update(image,runner.area,stamp)
        history.push(image,stamp,runner.area,movement,runner.runtime.box)
        self.history=history

    def observe(self,image,stamp,remaining):
        runner=self.runner
        l,t,r,b=runner.area
        dx,dy,confidence=runner.shift.update(image,runner.area,stamp)
        x,y,w,h=runner.runtime.box
        runner.runtime.box=[float(np.clip(x+dx,l,r-w)),float(np.clip(y+dy,t,b-h)),w,h]
        box=runner.runtime.track(cv2.cvtColor(image,cv2.COLOR_BGR2RGB))['target_bbox']
        x,y,w,h=box
        pred=[x,y,x+w,y+h]
        self.history.push(image,stamp,runner.area,(dx,dy,confidence),box)
        raw=[]
        enhanced=[]
        views=0
        route=[]
        def original():
            nonlocal views
            try:
                shifted=bool(route) or (not self.return_to_raw and len(self.history.frames)>=8 and (self.weak or (abs(dx)+abs(dy)>=2 and max(w,h)<24)))
                crop=[x+5,y+4,w,h] if shifted else box
                boxes,trace=runner.detector.detect_selected(image,runner.area,crop,480)
                views+=trace['views']
                route.append('shifted' if shifted else 'original')
                raw.extend(boxes)
            finally:
                runner.clear()
        def subtract():
            nonlocal views
            result=self.history.residual()
            if result is None:
                return
            tile,a,c=result
            # Keep current texture to reduce doubled silhouettes from a stale background.
            tile=cv2.addWeighted(tile,.65,image[c:c+320,a:a+320],.35,0.)
            try:
                boxes,trace=runner.detector.detect_selected(tile,(0,0,320,320),[x-a,y-c,w,h],320)
                views+=trace['views']
                route.append('residual')
                for x1,y1,x2,y2,score in boxes:
                    mapped=[x1+a,y1+c,x2+a,y2+c,score]
                    if score>=.10 and runner.overlap(mapped,pred)>=.35:
                        enhanced.append(mapped)
            finally:
                runner.clear()
        # Leave the next observation its normal cadence after a clean hit.
        # Spend a second pass only if the preceding observation had no support.
        retry=self.missed or len(self.history.frames)<8
        if self.weak and max(w,h)<32:
            subtract()
        if not route or (retry and not enhanced and remaining()>=.052):
            original()
        if retry and not self.return_to_raw and not raw and not enhanced and 'residual' not in route and remaining()>=.050:
            subtract()
        if retry and not raw and route==['original'] and remaining()>=.050:
            try:
                fallback,trace=runner.detector.detect_selected(image,runner.area,[x+5,y+4,w,h],480)
                route.append('shifted')
                raw.extend(fallback)
                views+=trace['views']
            finally:
                runner.clear()
        # A residual-only path is never allowed to become the permanent reference.
        self.streak=self.streak+1 if route==['residual'] else 0
        self.missed=not any(runner.overlap(pred,b)>=.35 for b in raw+enhanced)
        marginal=bool(raw) and max(b[4] for b in raw)<.16
        # After a failed residual-only observation reserve the next attempt for RGB.
        self.return_to_raw=self.missed and route==['residual']
        self.weak=(not raw or marginal) and self.streak<3 and not self.return_to_raw
        boxes=raw if raw else enhanced
        display=None
        if not raw and len(enhanced)==1:
            # Keep the original detector evidence for scoring/expiry. Display geometry only.
            display=[(a+b)*.5 for a,b in zip(pred,enhanced[0][:4])]
        return dict(prediction=pred,boxes=boxes,views=views,retried=len(route)>1,
                    shift=[dx,dy,confidence],route=route,enhanced=enhanced,display=display)
