package org.udta.fieldvision;

public final class GimbalFollowTest {
    private static double step(double top, double bottom, double age) {
        return GimbalFollow.pitchStep(top, bottom, 960, 120, 840, age);
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }

    public static void main(String[] args) {
        check(step(.35, .65, 100) == 0, "centered target");
        check(step(.38, .66, 100) == 0, "dead zone");
        check(step(.34, .53, 200) >= .35, "target left at 41 percent height still gets a correction");
        check(step(.47, .59, 220) < 0, "small error below the dead zone still gets a correction");
        check(step(.15, .25, 100) > 0, "target above center pitches up");
        check(step(.70, .80, 100) < 0, "target below center pitches down");
        check(step(.13, .15, 100) == GimbalFollow.MAX_STEP_DEGREES, "bounded angle");
        check(step(.15, .25, 321) == 0, "stale frame");
        check(step(.15, .25, Double.NaN) == 0, "unknown frame age");
        check(step(.00, .10, 100) == 0, "padding ignored");
        check(step(.80, .70, 100) == 0, "malformed detection");
        check(GimbalFollow.pitchStep(.30, .50, 960, 0, 768, 100) == 0,
            "uses the active camera center with asymmetric padding");
        check(GimbalFollow.yawStep(.16, 200, 0.) > 0, "target right pans right");
        check(GimbalFollow.yawStep(-.16, 200, 0.) < 0, "target left pans left");
        check(GimbalFollow.yawStep(.16, 200, 22.) == 0, "right boundary");
        check(GimbalFollow.yawStep(.16, 200, 21.6) < .401, "clamped at boundary");
        check(GimbalFollow.yawStep(-.16, 200, -22.) == 0, "left boundary");
        check(GimbalFollow.yawStep(.16, 321, 0.) == 0, "stale target");
        check(GimbalFollow.yawStep(.16, 200, null) == 0, "requires yaw readback");
        System.out.println("19 pitch and yaw checks passed");
    }
}
