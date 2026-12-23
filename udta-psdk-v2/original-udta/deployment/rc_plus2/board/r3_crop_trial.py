"""Offline single-pass R3 crop experiment. Only a scheduling decision, no target output."""


class CropTrial:
    def __init__(self):
        self.reset()

    def reset(self):
        self.small=False
        self.last=None

    def choose(self, stamp, prediction):
        if self.last is not None and (stamp<=self.last or stamp-self.last>.3):
            self.reset()
        if not self.small or max(prediction[2]-prediction[0],prediction[3]-prediction[1])>80:
            return 480
        return 320

    def record(self,stamp,side,boxes):
        # Change scale on the next image only. Never override ambiguous detections.
        self.last=stamp
        self.small=not boxes and side==480


class LocalTrial:
    """Replay adapter for SerialReview. The caller owns the gate and the model sessions."""
    def __init__(self, runtime, detector, area, clear=lambda: None):
        from deployment.rc_plus2.board.r3_review import Review
        self.runtime=runtime
        self.detector=detector
        self.area=tuple(area)
        self.clear=clear
        self.review=Review()
        self.policy=CropTrial()

    def initialize(self,frame,box,seq,stamp):
        import cv2
        from deployment.rc_plus2.board.r3_shift_trial import ShiftTrial
        self.review.select(seq,stamp)
        self.policy.reset()
        self.shift=ShiftTrial()
        self.shift.update(frame,self.area,stamp)
        self.runtime.initialize(cv2.cvtColor(frame,cv2.COLOR_BGR2RGB),{'init_bbox':list(box)})

    def observe(self,image,stamp,remaining):
        import cv2
        dx,dy,route=self.shift.update(image,self.area,stamp)
        x,y,w,h=self.runtime.box
        self.runtime.box=[max(0,min(image.shape[1]-w,x+dx)),max(0,min(image.shape[0]-h,y+dy)),w,h]
        x,y,w,h=self.runtime.track(cv2.cvtColor(image,cv2.COLOR_BGR2RGB))['target_bbox']
        prediction=[x,y,x+w,y+h]
        side=self.policy.choose(stamp,prediction)
        try:
            boxes,meta=self.detector.detect_selected(image,self.area,[x,y,w,h],side)
        finally:
            self.clear()
        self.policy.record(stamp,side,boxes)
        return dict(prediction=prediction,boxes=boxes,views=meta['views'],retried=False,
                    side=side,shift=[dx,dy],route=route)
