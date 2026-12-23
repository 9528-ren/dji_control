package org.udta.fieldvision;

public final class OverheadCheckTest {
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }

    public static void main(String[] args) {
        check(OverheadCheck.axisError(.4, .6, 960, 120, 840) == 0, "content center");
        check(Math.abs(OverheadCheck.axisError(.3, .5, 960, 0, 768)) < 1e-9, "asymmetric padding");
        check(Double.isNaN(OverheadCheck.axisError(0, .1, 960, 120, 840)), "padding is invalid");
        OverheadCheck verifier = new OverheadCheck();
        for (int t = 0; t <= 2000; t += 200) {
            check(verifier.observe(t, .01, -.025, 240, -90.) == t, "continuous dwell");
        }
        check(verifier.observe(2200, .01, -.05, 240, -90.) == 0, "vertical offset resets");
        check(verifier.observe(2400, .05, 0, 240, -90.) == 0, "horizontal offset resets");
        check(verifier.observe(2600, 0, 0, 350, -90.) == 0, "stale frame resets");
        check(verifier.observe(2800, 0, 0, 240, null) == 0, "actual gimbal data is required");
        check(verifier.observe(3000, 0, 0, 240, -87.) == 0, "tilt outside tolerance resets");
        check(verifier.observe(3200, 0, 0, 240, -90.) == 0, "first valid frame");
        check(verifier.observe(3400, 0, 0, 240, -90.) == 200, "valid next frame");
        check(verifier.observe(4100, 0, 0, 240, -90.) == 0, "missing frames interrupt dwell");
        System.out.println("Overhead validation checks passed.");
    }
}
