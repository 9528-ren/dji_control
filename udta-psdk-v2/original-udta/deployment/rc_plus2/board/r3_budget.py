"""Read-only R3 replay timing. Sequence numbers count decoder outputs, not source video indices."""
from math import isfinite


class RetryBudget:
    def __init__(self):
        self.last_retry = None

    def remaining(self, index, ready, started, now):
        if not all(map(isfinite, (ready, started, now))) or not ready <= started <= now:
            return 0.
        if self.last_retry is not None and index - self.last_retry < 5:
            return 0.
        if started - ready > .008 or now - started > .084:
            return 0.
        return max(0., .130 - (now - ready))

    def record(self, index, retried):
        if retried:
            self.last_retry = index
