"""Serial R3 processing for read-only evaluation. Callbacks own the model backend."""
from math import isfinite
from threading import Lock
from time import monotonic

from deployment.rc_plus2.board.r3_budget import RetryBudget


class SerialReview:
    """Run search or local review on one frame, with explicit fresh-frame selection."""

    def __init__(self, search, create_local, clock=monotonic, prime_local=None):
        self.search = search
        self.create_local = create_local
        self.clock = clock
        self.prime_local = prime_local
        self.lock = Lock()
        self.runner = None
        self.budget = RetryBudget()
        self.phase = 'search'
        self.generation = 0
        self.last_seq = -1
        self.last_stamp = None
        self.last_end = None
        self.area = None

    def _result(self, reason, **fields):
        return dict(phase=self.phase, generation=self.generation,
                    reason=reason, box=None, **fields)

    def process(self, image, seq, stamp, area, selection=None):
        if not self.lock.acquire(blocking=False):
            return self._result('busy')
        try:
            start = self.clock()
            if (not all(map(isfinite, (stamp, start))) or stamp > start
                    or (self.last_end is not None and start < self.last_end)):
                return self._result('invalid_clock')
            if self.runner is not None and start-self.runner.review.last_support > .300000001:
                self.runner = None
                self.phase = 'reselect'
            if seq <= self.last_seq or (self.last_stamp is not None and stamp <= self.last_stamp):
                return self._result('out_of_order')
            self.last_seq, self.last_stamp = seq, stamp
            if start - stamp > .150000001:
                return self._result('expired_input')
            l, t, r, b = area
            if not (0 <= l < r <= image.shape[1] and 0 <= t < b <= image.shape[0]):
                return self._result('invalid_area')
            if self.runner is not None and tuple(area) != self.area:
                self.runner = None
                self.phase = 'reselect'
                return self._result('area_changed')
            if selection is not None:
                if selection.get('seq') != seq or selection.get('stamp') != stamp:
                    return self._result('selection_frame_mismatch')
                box = selection.get('box', [])
                if len(box) != 4 or not all(map(isfinite, box)):
                    return self._result('invalid_selection')
                x, y, w, h = box
                if not (l <= x < x+w <= r and t <= y < y+h <= b):
                    return self._result('invalid_selection')
                runner = self.create_local(tuple(area))
                runner.initialize(image, box, seq, stamp)
                if self.prime_local is not None:
                    self.prime_local(runner, image, seq, stamp, tuple(area))
                self.runner = runner
                self.budget = RetryBudget()
                self.area = tuple(area)
                self.generation += 1
                self.phase = 'local'
                end = self.clock()
                if end-stamp > .150000001:
                    self.runner = None
                    self.phase = 'reselect'
                    return self._result('selection_expired', age_ms=1000*(end-stamp))
                return self._result('selected', age_ms=1000*(end-stamp))
            if self.runner is None:
                candidates = self.search(image, tuple(area))
                end = self.clock()
                # Search candidates have the existing 400 ms display lifetime.
                return self._result('search_result', candidates=candidates if end-stamp <= .4 else [],
                                    expired=end-stamp > .4, age_ms=1000*(end-stamp))
            row = self.runner.observe(image, stamp,
                lambda: self.budget.remaining(seq, stamp, start, self.clock()))
            self.budget.record(seq, row['retried'])
            end = self.clock()
            result = self.runner.review.evaluate(seq, stamp, end, row['prediction'], row['boxes'], area)
            if self.runner.review.lost:
                self.runner = None
                self.phase = 'reselect'
            packet = self._result(result['reason'], age_ms=1000*(end-stamp), observation=row,
                                  review=result)
            packet['box'] = result['box']
            return packet
        except Exception:
            self.runner = None
            self.phase = 'reselect'
            raise
        finally:
            end = self.clock()
            if isfinite(end) and (self.last_end is None or end >= self.last_end):
                self.last_end = end
            self.lock.release()
