"""Image and timestamp checks for local camera replay. Timestamps are in seconds."""
import json
import math

import cv2
import numpy as np

from .final_model import OUT


class CameraHealth:
    def __init__(self,fps):
        self.period=1/fps
        self.last_time=None
        self.last_image=None
        self.same_since=None

    def check(self,frame,timestamp):
        if not math.isfinite(timestamp):
            return "invalid_timestamp"
        if self.last_time is not None and timestamp<=self.last_time:
            return "stale_timestamp"
        gap=self.last_time is not None and timestamp-self.last_time>3.5*self.period
        self.last_time=timestamp
        if frame is None or frame.dtype!=np.uint8 or frame.ndim!=3 or frame.shape[2]!=3 or not frame.size:
            return "invalid_frame"
        thumb=cv2.resize(frame,(24,16),interpolation=cv2.INTER_AREA)
        if np.max(thumb)<12:
            return "dark"
        if np.min(thumb)>245:
            return "saturated"
        if self.last_image is None or not np.array_equal(thumb,self.last_image):
            self.same_since=timestamp
        self.last_image=thumb
        if gap:
            return "time_gap"
        if timestamp-self.same_since>=1:
            return "unchanged_image"
        return "ok"


def verify():
    from .matrix import OUTPUT
    cap=cv2.VideoCapture(str(OUTPUT/"cart_reference/input.mp4"))
    ok,image=cap.read()
    cap.release()
    if not ok:
        raise IOError("cart_reference/input.mp4")
    checks=CameraHealth(12)
    samples=[(image,0,"ok"),(image,0,"stale_timestamp"),(image,float("nan"),"invalid_timestamp"),
             (None,.1,"invalid_frame"),(np.zeros_like(image),.2,"dark"),
             (np.full_like(image,255),.3,"saturated"),(image,.9,"time_gap")]
    samples.extend((image,t,"unchanged_image" if t>=1 else "ok") for t in (1.,1.1))
    samples.append((255-image,1.2,"ok"))
    observed=[]
    for frame,t,expected in samples:
        value=checks.check(frame,t)
        if value!=expected:
            raise AssertionError((expected,value))
        observed.append(value)
    (OUT/"camera_check.json").write_text(json.dumps(observed,indent=2))
    print(observed)


if __name__=="__main__":
    verify()
