package org.udta.fieldvision;

final class OverheadCheck {
    static final double CENTER_LIMIT = .03;
    static final double MAX_AGE_MS = 320;
    static final long HOLD_MS = 2000;
    private long stableSince = -1;
    private long previousAt = -1;

    static double axisError(double low, double high, double source, double start, double end) {
        if (!(low >= 0 && high <= 1 && high > low && start >= 0
                && end <= source && end > start && Double.isFinite(source))) return Double.NaN;
        double center = ((low + high) * .5 * source - start) / (end - start);
        return center >= 0 && center <= 1 ? center - .5 : Double.NaN;
    }

    long observe(long now, double x, double y, double ageMs, Double pitch) {
        if (!(ageMs >= 0 && ageMs <= MAX_AGE_MS && Math.abs(x) <= CENTER_LIMIT
                && Math.abs(y) <= CENTER_LIMIT && pitch != null && Math.abs(pitch + 90) <= 1)) {
            reset();
            return 0;
        }
        if (previousAt >= 0 && (now - previousAt > 400 || now < previousAt)) reset();
        previousAt = now;
        if (stableSince < 0) stableSince = now;
        return now - stableSince;
    }

    void reset() {
        stableSince = -1;
        previousAt = -1;
    }
}
