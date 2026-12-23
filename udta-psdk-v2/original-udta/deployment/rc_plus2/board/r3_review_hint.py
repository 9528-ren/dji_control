"""Offline, display-only filtering of manual review proposals."""
from math import dist, isfinite


class ReviewHint:
    """One instance per selection. Never feed hints back into Review or LETrack."""

    def __init__(self):
        self.previous = None
        self.last_time = None

    def update(self, stamp, result):
        if not isfinite(stamp) or (self.last_time is not None and stamp <= self.last_time):
            self.previous = None
            return None
        self.last_time = stamp
        if result.get('reason') == 'missing':
            return None
        prior, self.previous = self.previous, None
        if result.get('state') != 'reselect' or result.get('reason') != 'manual_review':
            return None
        box = result.get('review')
        if not box or len(box) < 4 or not all(map(isfinite, box[:4])):
            return None
        l, t, r, b = box[:4]
        if r <= l or b <= t:
            return None
        center = ((l+r)/2, (t+b)/2)
        diagonal = dist((l,t), (r,b))
        self.previous = (stamp, center, diagonal)
        if prior is None:
            return None
        when, last_center, last_diagonal = prior
        if (stamp - when <= .20 and max(diagonal, last_diagonal) <= 1.5 * min(diagonal, last_diagonal)
                and dist(center, last_center) <= max(diagonal, last_diagonal) * 1.5):
            return list(box)
        return None


class AnchoredHint:
    """Offline manual suggestions only. Freeze shape at the last supported observation."""
    def __init__(self):
        self.filter=ReviewHint()
        self.shape=None

    def update(self,stamp,result):
        from math import log
        box=result.get('box')
        if result.get('state')=='supported' and box is not None:
            w,h=box[2]-box[0],box[3]-box[1]
            self.shape=(w,h) if min(w,h)>0 and isfinite(w) and isfinite(h) else None
        if result.get('state')=='reselect':
            candidate=result.get('review')
            if self.shape is None or not candidate or len(candidate)<4:
                self.filter.previous=None
                return None
            w,h=candidate[2]-candidate[0],candidate[3]-candidate[1]
            if not (w>0 and h>0 and isfinite(w) and isfinite(h)):
                self.filter.previous=None
                return None
            # Reuse existing field_server shape and area limits, with no automatic recovery.
            dw,dh=log(w)-log(self.shape[0]),log(h)-log(self.shape[1])
            if abs(dw-dh)>.54 or abs(dw+dh)>1.2:
                self.filter.previous=None
                return None
        return self.filter.update(stamp,result)
