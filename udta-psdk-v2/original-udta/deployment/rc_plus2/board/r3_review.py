"""Offline review only. No flight, selection, permission or tracker state writes."""
import math


def overlap(a,b):
    x=max(0,min(a[2],b[2])-max(a[0],b[0]))
    y=max(0,min(a[3],b[3])-max(a[1],b[1]))
    return x*y/max(1e-9,(a[2]-a[0])*(a[3]-a[1])+(b[2]-b[0])*(b[3]-b[1])-x*y)


class Review:
    """Prediction can guide a crop but never replace independent detector evidence."""
    def __init__(self):
        self.last_seq=-1
        self.last_stamp=None
        self.last_support=None
        self.last_decision=None
        self.lost=True

    def select(self,seq,stamp):
        if seq<=self.last_seq or not math.isfinite(stamp) or (self.last_decision is not None and stamp<self.last_decision):
            raise ValueError('Selection must use a new frame')
        self.last_seq=seq
        self.last_decision=self.last_stamp=self.last_support=stamp
        self.lost=False

    def evaluate(self,seq,stamp,decision,prediction,boxes,area):
        result=dict(state='rejected',box=None,review=None)
        if not all(math.isfinite(t) for t in (stamp,decision)) or decision<stamp:
            return dict(result,reason='invalid_clock')
        if self.last_stamp is None or seq<=self.last_seq or stamp<=self.last_stamp or decision<self.last_decision:
            return dict(result,reason='out_of_order')
        self.last_stamp,self.last_seq,self.last_decision=stamp,seq,decision
        if decision-self.last_support>.300000001:
            self.lost=True
        if decision-stamp>.150000001:
            return dict(result,reason='expired')
        left,top,right,bottom=area
        def valid(b):
            return (len(b)>=4 and all(math.isfinite(x) for x in b)
                    and left<=b[0]<b[2]<=right and top<=b[1]<b[3]<=bottom)
        if not valid(prediction):
            return dict(result,reason='outside')
        support=[b for b in boxes if valid(b) and overlap(prediction,b)>=.35]
        if len(support)!=1:
            return dict(result,reason='ambiguous' if support else 'missing')
        if self.lost:
            return dict(result,state='reselect',review=support[0],reason='manual_review')
        self.last_support=stamp
        return dict(result,state='supported',box=support[0],reason='detector_overlap')


def joint_evidence(prediction,boxes,trace):
    """Diagnostic evidence only. Never overwrite accepted detections or tracker state."""
    if boxes or 'roi' not in trace:
        return []
    x,y=trace['roi'][:2]
    def near(key):
        result=[]
        for a,b,c,d,s in trace['raw_roi'].get(key,{}).get('accepted',[]):
            mapped=[a+x,b+y,c+x,d+y,s]
            if overlap(prediction,mapped)>=.5:
                result.append(mapped)
        return result
    first,second=near('primary'),near('secondary')
    if not first or not second:
        return []
    best=[max(group,key=lambda b:b[4]) for group in (first,second)]
    if overlap(*best)<.7 or any(overlap(best[0],b)<.45 for b in first+second):
        return []
    return [best[0]]
