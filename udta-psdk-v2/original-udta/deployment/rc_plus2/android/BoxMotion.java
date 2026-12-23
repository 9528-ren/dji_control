package org.udta.fieldvision;

final class BoxMotion {
    private static final long MAX_GAP_MS = 390;
    private static final double MAX_LOOKAHEAD_MS = 200;
    private long receivedAt = -1;
    private double centerX, centerY, width, height, vx, vy, ageMs;
    private boolean moving;

    void reset() {
        receivedAt = -1;
        vx = 0;
        vy = 0;
        moving = false;
    }

    void update(long now, double age, double left, double top, double right, double bottom) {
        double w = right - left, h = bottom - top;
        if (!(w > 0 && h > 0 && left >= 0 && right <= 1 && top >= 0 && bottom <= 1
                && age >= 0 && age < 400)) {
            reset();
            return;
        }
        double x = (left + right) * .5, y = (top + bottom) * .5;
        long gap = now - receivedAt;
        double dx = x - centerX, dy = y - centerY;
        if (receivedAt >= 0 && gap >= 70 && gap <= MAX_GAP_MS
                && Math.abs(dx) <= .8 * Math.min(w, width) && Math.abs(dy) <= .65 * Math.min(h, height)
                && w <= 1.5 * width && width <= 1.5 * w && h <= 1.5 * height && height <= 1.5 * h) {
            double dt = Math.max(90, Math.min(290, gap - age + ageMs));
            vx = smoothVelocity(vx, dx, dt);
            vy = smoothVelocity(vy, dy, dt);
            moving = Math.abs(vx) + Math.abs(vy) > 0;
        } else {
            vx = vy = 0;
            moving = false;
        }
        receivedAt = now;
        ageMs = age;
        centerX = x;
        centerY = y;
        width = w;
        height = h;
    }

    private static double smoothVelocity(double previous, double displacement, double dt) {
        if (Math.abs(displacement) < .002) return 0;
        double current = displacement / dt;
        return previous * current > 0 ? .35 * previous + .65 * current : current;
    }

    boolean animating(long now) {
        return moving && now >= receivedAt && now - receivedAt < MAX_LOOKAHEAD_MS
            && now - receivedAt + ageMs < 400;
    }

    double offsetX(long now) { return offset(vx, width, now); }
    double offsetY(long now) { return offset(vy, height, now); }

    private double offset(double velocity, double size, long now) {
        if (!moving || now < receivedAt || now - receivedAt + ageMs >= 400) return 0;
        double horizon = Math.min(MAX_LOOKAHEAD_MS, Math.min(ageMs, 75) + now - receivedAt);
        return Math.max(-.40 * size, Math.min(.40 * size, velocity * horizon));
    }
}
