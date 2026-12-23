package org.udta.fieldvision;

final class MannequinAscent {
    static final double MAX_DRIFT_M = 1.5;
    private long withinBandSince = -1;

    double climb(double height) {
        if (!Double.isFinite(height)) return 0;
        return Math.max(0, Math.min(.55, (MannequinApproach.HEIGHT_M - height) * .8));
    }

    boolean settled(long now, double height) {
        if (!(height >= 9.8 && height <= 10.4)) {
            withinBandSince = -1;
            return false;
        }
        if (withinBandSince < 0) withinBandSince = now;
        return now - withinBandSince >= 850;
    }
}
