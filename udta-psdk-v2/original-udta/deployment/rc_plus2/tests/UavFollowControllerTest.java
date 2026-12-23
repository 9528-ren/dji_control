package org.udta.fieldvision;

public final class UavFollowControllerTest {
    private static UavFollowController.Observation obs(String id, long time, double x, double y, double vx) {
        return new UavFollowController.Observation(id, time, x, y, vx, 0);
    }

    private static void check(boolean condition, String test) {
        if (!condition) throw new AssertionError(test);
    }

    public static void main(String[] args) {
        double bearing = Math.toDegrees(Math.atan2(12, 15));
        check(Math.abs(UavFollowController.alongLane(3, 0, 12, bearing, 0, 0, 0) - 18) < 1e-9,
            "known lateral separation gives longitudinal target position");
        check(Double.isNaN(UavFollowController.alongLane(0, 0, 0, 15, 0, 0, 0)), "lane separation required");
        check(Double.isNaN(UavFollowController.alongLane(0, 0, 12, 1, 0, 0, 0)), "nearly parallel ray");
        check(Double.isNaN(UavFollowController.alongLane(0, 0, -12, 30, 0, 0, 0)), "wrong side rejected");
        long now = 450;
        UavFollowController.Observation me = obs("own", now, 10, 0, 4);
        UavFollowController trial = new UavFollowController("A");
        UavFollowController.Command normal = trial.update(now, me, obs("A", now, 22, 12, 4));
        check(normal.hover == null && normal.vx == 4 && normal.vy == 0, "speed matched without lateral move");
        check(trial.update(now, me, obs("B", now, 22, 12, 4)).hover != null, "other ID rejected");
        check(trial.update(now, me, obs("A", now, 22, 12, 4)).vx == 0, "no automatic resume or switching");
        check(new UavFollowController("A").update(now, me, obs("A", now, 22, 12, 0)).hover != null, "target stopped");
        check(new UavFollowController("A").update(now, me, obs("A", 0, 22, 12, 4)).hover != null, "stale");
        check(new UavFollowController("A").update(now, me, null).hover != null, "target lost");
        check(new UavFollowController("A").update(now, me, obs("A", now, 14, 12, 4)).hover != null, "too close longitudinally");
        check(new UavFollowController("A").update(now, me, obs("A", now, 22, 2, 4)).hover != null, "lane encroachment");
        check(new UavFollowController("A").update(now, obs("own", now, 10, 1.5, 4),
            obs("A", now, 22, 12, 4)).hover != null, "follower lane departure");
        System.out.println("13 camera-lane, speed, separation, target-loss and identity checks passed.");
    }
}
