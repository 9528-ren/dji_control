package org.udta.fieldvision;

/** Uses synchronized metric observations. Only the preview supplies observations today. */
final class UavFollowController {
    static final double FOLLOW_DISTANCE = 12.;
    static final double PREVIEW_LANE_Y = 12.;
    private static final double UPDATE_LIMIT_MS = 350;
    private static final double STOP_SPEED = .25;
    private static final double MAX_SPEED = 6.;
    private static final double MIN_SEPARATION = 6.;

    static final class Observation {
        final String identity;
        final long time;
        final double x, y, vx, vy;
        Observation(String identity, long time, double x, double y, double vx, double vy) {
            this.identity = identity;
            this.time = time;
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
        }
    }

    static final class Command {
        final double vx, vy;
        final String hover;
        Command(double vx, double vy, String hover) {
            this.vx = vx;
            this.vy = vy;
            this.hover = hover;
        }
    }

    private final String selected;
    private String hoverReason;

    UavFollowController(String selected) { this.selected = selected; }

    Command update(long now, Observation own, Observation leader) {
        if (hoverReason != null) return new Command(0, 0, hoverReason);
        if (leader == null || !selected.equals(leader.identity)) return hover("目标身份不可确认");
        if (!fresh(now, own) || !fresh(now, leader)) return hover("位置或速度已过期");
        if (Math.abs(own.y) > 1.) return hover("本机偏离预设航道");
        double dx = leader.x - own.x, dy = leader.y - own.y;
        double range = Math.hypot(dx, dy);
        if (!(range > MIN_SEPARATION) || Math.abs(dy) < MIN_SEPARATION) return hover("航道或机间距不足");
        if (Math.abs(leader.vy) > .35) return hover("目标偏离平行航道");
        double speed = leader.vx;
        if (Math.abs(speed) <= STOP_SPEED) return hover("领航机已停");
        if (speed < 0) return hover("领航机已掉头");
        if (speed > MAX_SPEED) return hover("领航速度超过预演设置");
        if (dx < MIN_SEPARATION) return hover("纵向间隔不足");
        double closing = Math.max(0, ((own.vx - leader.vx) * dx + (own.vy - leader.vy) * dy) / range);
        if (range < MIN_SEPARATION + closing * .55 + closing * closing / 3.)
            return hover("制动距离不足");
        double vx = speed + .45 * (dx - FOLLOW_DISTANCE);
        return new Command(Math.max(0, Math.min(MAX_SPEED, vx)), 0, null);
    }

    /** Converts the image ray into a longitudinal position using a known lateral lane. */
    static double alongLane(double ownX, double ownY, double targetLaneY, double yawDeg,
                            double pitchDeg, double imageX, double imageY) {
        double lateral = targetLaneY - ownY;
        if (!(Math.abs(lateral) >= MIN_SEPARATION && Math.abs(imageX) < .45 && Math.abs(imageY) < .45))
            return Double.NaN;
        double pitch = Math.toRadians(-pitchDeg), yaw = Math.toRadians(yawDeg);
        double f = Math.cos(pitch) - imageY * .90 * Math.sin(pitch);
        double right = imageX * 1.58;
        double x = f * Math.cos(yaw) - right * Math.sin(yaw);
        double y = f * Math.sin(yaw) + right * Math.cos(yaw);
        double norm = Math.hypot(x, y);
        if (!(norm > .3 && Math.abs(y) / norm >= .18 && y * lateral > 0))
            return Double.NaN;
        double distance = lateral / y;
        return distance * norm <= 80 ? ownX + distance * x : Double.NaN;
    }

    private static boolean fresh(long now, Observation value) {
        return value != null && now >= value.time && now - value.time <= UPDATE_LIMIT_MS
            && Double.isFinite(value.x) && Double.isFinite(value.y)
            && Double.isFinite(value.vx) && Double.isFinite(value.vy);
    }

    private Command hover(String reason) {
        hoverReason = reason;
        return new Command(0, 0, reason);
    }
}
