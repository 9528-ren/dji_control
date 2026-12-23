package org.udta.fieldvision;

final class GroundMarker {
    static final String CODE = "UDTA-GROUND-72F9";
    static final long MAX_AGE_MS = 550;
    final double left, top, right, bottom;
    final long capturedAt;

    GroundMarker(double left, double top, double right, double bottom, long capturedAt) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.capturedAt = capturedAt;
    }

    double x() { return (left + right) * .5; }
    double y() { return (top + bottom) * .5; }

    boolean fresh(long now) { return now >= capturedAt && now - capturedAt <= MAX_AGE_MS; }
}
