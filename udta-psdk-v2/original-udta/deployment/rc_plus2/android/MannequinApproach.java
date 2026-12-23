package org.udta.fieldvision;

/** Bounded visual servo for a stationary marked target over a level field. */
final class MannequinApproach {
    static final double HEIGHT_M = 10.0;
    static final double MAX_SPEED = .45;
    static final double MAX_TRAVEL_M = 4.0;
    private static final double TAN_HALF_WIDTH = .79;
    private static final double TAN_HALF_HEIGHT = .45;
    private static final long TIME_LIMIT_MS = 25000;

    static final class Command {
        final double north, east;
        final String stop;
        final boolean verticalAim;

        Command(double north, double east, String stop, boolean verticalAim) {
            this.north = north;
            this.east = east;
            this.stop = stop;
            this.verticalAim = verticalAim;
        }
    }

    private final long started;
    private long centeredSince = -1;
    private long measuredAt;
    private double progressReference;

    MannequinApproach(long now) {
        started = measuredAt = now;
        progressReference = Double.NaN;
    }

    static boolean usableHeight(double height) { return Math.abs(height - HEIGHT_M) <= .5; }

    static boolean usableGimbal(double pitch, double roll) {
        return Math.abs(pitch + 90) <= 1 && Math.abs(roll) <= 4;
    }

    static boolean suitableStart(GroundMarker marker) {
        return marker != null && Math.abs(marker.x() - .5) <= .19 && Math.abs(marker.y() - .5) <= .22;
    }

    static double followPitch(double currentPitch, GroundMarker marker) {
        double error = .5 - marker.y();
        if (Math.abs(error) <= .025) return currentPitch;
        double correction = Math.toDegrees(Math.atan(error * 2 * TAN_HALF_HEIGHT)) * .75;
        double step = Math.max(-4., Math.min(4., correction));
        return Math.max(-90., Math.min(25., currentPitch + step));
    }

    Command update(long now, GroundMarker marker, double height, double pitch, double roll,
                   double yaw, double travelled) {
        if (marker == null || !marker.fresh(now)) return stop("靶标丢失");
        if (!usableHeight(height)) return stop("高度超出 10 米容差");
        if (!Double.isFinite(pitch) || Math.abs(roll) > 4 || !Double.isFinite(roll)
                || !Double.isFinite(yaw)) return stop("云台姿态无效");
        if (!(travelled < MAX_TRAVEL_M)) return stop("超出本次移动范围");
        if (now - started >= TIME_LIMIT_MS) return stop("接近超时");
        double dx = marker.x() - .5, dy = marker.y() - .5;
        if (!(Math.abs(dx) < .40 && Math.abs(dy) < .40)) return stop("靶标接近画面边缘");
        double tilt = Math.toRadians(-pitch);
        double downInImage = dy * 2 * TAN_HALF_HEIGHT;
        double down = Math.sin(tilt) + downInImage * Math.cos(tilt);
        if (!(down > .35)) return stop("目标视线与地面夹角过小");
        double forwardError = height * (Math.cos(tilt) - downInImage * Math.sin(tilt)) / down;
        double rightError = height * dx * 2 * TAN_HALF_WIDTH / down;
        double offset = Math.hypot(forwardError, rightError);
        if (offset > MAX_TRAVEL_M) return stop("目标超出短距离接近范围");
        boolean aimVertical = offset <= .26;
        if (usableGimbal(pitch, roll)
                && Math.abs(dx) <= OverheadCheck.CENTER_LIMIT && Math.abs(dy) <= OverheadCheck.CENTER_LIMIT) {
            if (centeredSince < 0) centeredSince = now;
            if (now - centeredSince >= OverheadCheck.HOLD_MS) return stop("已居中 2 秒");
            measuredAt = now;
            progressReference = offset;
            return new Command(0, 0, null, true);
        }
        centeredSince = -1;
        if (Double.isNaN(progressReference)) progressReference = offset;
        if (now - measuredAt >= 3500) {
            if (offset > progressReference - .05 && !aimVertical) return stop("位置偏差没有收敛");
            measuredAt = now;
            progressReference = offset;
        }
        double forward = forwardError * .55;
        double right = rightError * .55;
        double angle = Math.toRadians(yaw);
        double scale = Math.min(1., MAX_SPEED / Math.hypot(forward, right));
        return new Command(scale * (forward * Math.cos(angle) - right * Math.sin(angle)),
            scale * (forward * Math.sin(angle) + right * Math.cos(angle)), null, aimVertical);
    }

    private static Command stop(String reason) { return new Command(0, 0, reason, false); }
}
