package org.udta.fieldvision;

final class GroundApproachPreview {
    static final double HEIGHT_M = 8;
    private static final double MAX_SPEED_MPS = .65;
    private static final double HALF_WIDTH_M = HEIGHT_M * .79;
    private static final double HALF_HEIGHT_M = HEIGHT_M * .45;
    private double x, y;
    private long updatedAt;
    private long centeredAt = -1;
    private boolean complete;

    GroundApproachPreview(GroundMarker marker, long now) {
        x = (marker.x() - .5) * 2 * HALF_WIDTH_M;
        y = (marker.y() - .5) * 2 * HALF_HEIGHT_M;
        updatedAt = now;
    }

    void update(long now) {
        double distance = distance();
        double dt = Math.min(Math.max(0., (now - updatedAt) / 1000.), .2);
        updatedAt = now;
        if (distance > .05) {
            double step = Math.min(distance, Math.min(MAX_SPEED_MPS, 1.4 * distance) * dt);
            x -= step * x / distance;
            y -= step * y / distance;
        }
        if (Math.abs(xError()) <= OverheadCheck.CENTER_LIMIT
                && Math.abs(yError()) <= OverheadCheck.CENTER_LIMIT && distance() <= .35) {
            if (centeredAt < 0) centeredAt = now;
            complete = now - centeredAt >= OverheadCheck.HOLD_MS;
        } else centeredAt = -1;
    }

    double xError() { return x / (2 * HALF_WIDTH_M); }
    double yError() { return y / (2 * HALF_HEIGHT_M); }
    double distance() { return Math.hypot(x, y); }
    boolean complete() { return complete; }
}
