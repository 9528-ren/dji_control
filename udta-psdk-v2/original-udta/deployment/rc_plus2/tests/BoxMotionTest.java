package org.udta.fieldvision;

public final class BoxMotionTest {
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }

    public static void main(String[] args) {
        BoxMotion motion = new BoxMotion();
        motion.update(1000, 245, .20, .2, .35, .6);
        check(motion.offsetX(1020) == 0, "first observation");
        motion.update(1167, 245, .23, .2, .38, .6);
        check(motion.offsetX(1200) > motion.offsetX(1167), "inter-frame motion");
        check(motion.offsetY(1200) == 0, "unmoving axis");
        check(motion.offsetX(1310) <= .40 * .15 + 1e-9, "bounded projection");
        check(motion.offsetX(1330) == 0, "expired observation");
        motion.update(1334, 245, .204, .2, .354, .6);
        check(motion.offsetX(1340) < 0, "direction reversal");
        motion.update(1501, 245, .54, .2, .69, .6);
        check(motion.offsetX(1508) == 0, "large identity or geometry jump");
        motion.reset();
        check(motion.offsetX(1518) == 0 && !motion.animating(1518), "reset on lost lock");
        System.out.println("Eight box motion checks passed.");
    }
}
