"""Passive rectified stereo reference. Invalid or inconsistent disparities stay unknown."""
import csv

import cv2
import numpy as np

from .challenge import ChallengeRoom
from .final_model import OUT
from .imaging import apply_imaging


class RightRoom(ChallengeRoom):
    def __init__(self,glass,baseline):
        super().__init__(glass)
        self.baseline=baseline

    def _view(self,t,camera):
        origin,basis,rays=super()._view(t,camera)
        return origin+self.baseline*basis[0],basis,rays


class RectifiedStereo:
    def __init__(self):
        params=dict(numDisparities=64,blockSize=5,P1=200,P2=800,uniquenessRatio=12,
                    speckleWindowSize=40,speckleRange=1,disp12MaxDiff=1)
        self.left=cv2.StereoSGBM_create(minDisparity=0,**params)
        self.right=cv2.StereoSGBM_create(minDisparity=-64,**params)

    def depth(self,left,right,fx,baseline):
        a=cv2.cvtColor(left,cv2.COLOR_BGR2GRAY)
        b=cv2.cvtColor(right,cv2.COLOR_BGR2GRAY)
        dl=self.left.compute(a,b).astype(np.float32)/16
        dr=self.right.compute(b,a).astype(np.float32)/16
        y,x=np.indices(dl.shape)
        xr=np.rint(x-dl).astype(int)
        reverse=dr[y,np.clip(xr,0,a.shape[1]-1)]
        valid=(dl>1)&(xr>=0)&(reverse<0)&(reverse>=-64)&(np.abs(dl+reverse)<1)
        z=np.zeros_like(dl)
        z[valid]=fx*baseline/dl[valid]
        return z


def main():
    baseline=.12
    estimator=RectifiedStereo()
    records=[]
    for mode in ("normal","plain","dim","glass"):
        left=ChallengeRoom(mode=="glass")
        right=RightRoom(mode=="glass",baseline)
        for i in range(36):
            args=dict(camera="translate",texture="plain" if mode=="plain" else "normal",
                      target_present=False)
            t=i/12
            a,b=left.render(t,**args),right.render(t,**args)
            images=[apply_imaging(frame["bgr"],"low_light" if mode=="dim" else "clean",
                                  t_s=t,seed=423+j,frame_index=i) for j,frame in enumerate((a,b))]
            z=estimator.depth(*images,left.f,baseline)
            for region,mask in (("obstacles",np.isin(a["semantic"],[4,5,8])),
                                ("panel",a["instance"]==41)):
                valid=mask&(z>0)
                err=z[valid]-a["depth_m"][valid]
                records.append(dict(mode=mode,region=region,frame=i,pixels=int(mask.sum()),
                                    valid=int(valid.sum()),abs_error_sum_m=float(np.abs(err).sum()),
                                    overestimate_gt_1m=int((err>1).sum())))
    with (OUT/"stereo.csv").open("w",newline="") as f:
        writer=csv.DictWriter(f,fieldnames=records[0])
        writer.writeheader()
        writer.writerows(records)


if __name__=="__main__":
    main()
