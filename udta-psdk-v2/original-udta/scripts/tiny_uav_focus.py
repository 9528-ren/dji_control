"""AFOD-inspired scheduling for offline video perception using the existing P2 detector."""
import math

from scripts.compare_small_eval import infer
from scripts.field_p2_verify_roi import refine

# Time-based settings approximate SpireCV's five-frame confirmation/loss at 12 Hz.
# A one-second full-frame refresh limits how long the local ROI can hide other candidates.
CONFIRMATIONS = 5
LOSS_SECONDS = 5 / 12
GLOBAL_PERIOD = 1.0
INITIAL_SCALE = 12
STABLE_SCALE = 8


def detect_global(detector, frame, threshold=None, *, prune_before_merge=False):
    minimum = threshold**2 - 1e-6 if threshold is not None else 0.0
    # The merge visits boxes in descending score order. Dropping weaker boxes
    # before the merge preserves the kept boxes that could pass local refinement.
    proposals, passes = infer(detector, frame, "tiles640_border",
                              minimum_tile_score=minimum if prune_before_merge else 0.0)
    if threshold is not None:
        # sqrt(global * local) cannot pass when global < threshold**2.
        proposals = [box for box in proposals if box[4] >= minimum]
    boxes, crops = refine(detector, frame, proposals)
    return boxes, passes + len(crops)


def center(box):
    return (box[0]+box[2])/2, (box[1]+box[3])/2


def extent(box):
    return max(box[2]-box[0],box[3]-box[1])


def associated(previous, boxes, factor):
    x, y = center(previous)
    radius = max(12, factor * extent(previous))
    compatible = []
    for other in boxes:
        u, v = center(other)
        distance = math.hypot(u-x,v-y)
        ratio = extent(other) / max(1.,extent(previous))
        if distance <= radius and .45 <= ratio <= 2.2:
            compatible.append((distance, -other[4], other))
    return min(compatible)[2] if compatible else None


class FocusDetector:
    """Remap verified local detections to original pixels, with timed global refresh."""

    def __init__(self, detector, threshold, *, refresh_seconds=GLOBAL_PERIOD, local_margin=None):
        self.detector = detector
        self.threshold = threshold
        self.candidate = None
        self.hits = 0
        self.locked = False
        self.last_seen = None
        self.last_global = -math.inf
        self.locked_since = None
        self.refresh_seconds = refresh_seconds
        self.local_margin = local_margin

    def update_global(self, timestamp, boxes):
        strong = [box for box in boxes if box[4] >= self.threshold]
        matched = associated(self.candidate, strong, 2) if self.candidate else None
        if matched is not None:
            self.hits += 1
            self.candidate = matched
            self.last_seen = timestamp
            if self.hits >= CONFIRMATIONS and not self.locked:
                self.locked = True
                self.locked_since = timestamp
        elif not self.locked or self.local_margin is not None:
            self.locked = False
            self.candidate = max(strong,key=lambda box:box[4],default=None)
            self.hits = int(self.candidate is not None)
            self.last_seen = timestamp if self.hits else None
        self.last_global = timestamp

    def predict(self, frame, timestamp):
        if self.locked and timestamp - self.last_seen >= LOSS_SECONDS:
            self.locked = False
            self.candidate = None
            self.hits = 0
        if not self.locked or timestamp - self.last_global >= self.refresh_seconds:
            boxes, passes = detect_global(self.detector, frame, self.threshold)
            self.update_global(timestamp,boxes)
            return boxes, passes, "global", None

        h, w = frame.shape[:2]
        scale = STABLE_SCALE if timestamp-self.locked_since > 1.25 else INITIAL_SCALE
        scale *= 1 + (timestamp-self.last_seen)/LOSS_SECONDS
        side = min(h,w,round(max(128,scale*extent(self.candidate))))
        cx, cy = center(self.candidate)
        x = max(0,min(w-side,round(cx-side/2)))
        y = max(0,min(h-side,round(cy-side/2)))
        candidates = self.detector.predict(frame[y:y+side,x:x+side])
        box = associated(self.candidate, [
            [a+x,b+y,c+x,d+y,s] for a,b,c,d,s in candidates if s >= self.threshold
        ], 1.5)
        if self.local_margin is not None and (
            box is None
            or box[4] < self.threshold + self.local_margin
            or math.dist(center(box), (cx, cy)) > .75 * extent(self.candidate)
        ):
            boxes, passes = detect_global(self.detector, frame, self.threshold)
            self.update_global(timestamp,boxes)
            return boxes, passes + 1, "fallback", [x,y,x+side,y+side]
        if box is not None:
            self.candidate = box
            self.last_seen = timestamp
        return [box] if box is not None else [], 1, "local", [x,y,x+side,y+side]
