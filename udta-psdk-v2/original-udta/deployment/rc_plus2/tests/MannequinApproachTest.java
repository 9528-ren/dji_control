package org.udta.fieldvision;

public final class MannequinApproachTest {
    private static GroundMarker mark(double x, double y, long time) {
        return new GroundMarker(x - .01, y - .01, x + .01, y + .01, time);
    }

    private static void check(boolean condition, String test) {
        if (!condition) throw new AssertionError(test);
    }

    public static void main(String[] args) {
        GroundMarker start = mark(.64, .39, 1000);
        check(MannequinApproach.suitableStart(start), "start near target");
        check(!MannequinApproach.suitableStart(mark(.81, .40, 1000)), "outside approach area");
        MannequinApproach a = new MannequinApproach(1000);
        MannequinApproach.Command command = a.update(1100, start, 10., -90., 0., 0., 0.);
        check(command.north > 0 && command.east > 0 && command.stop == null, "yaw zero axes");
        check(Math.hypot(command.north, command.east) <= .4500001, "speed capped");
        command = a.update(1200, start, 10., -90., 0., 90., 0.);
        check(command.north < 0 && command.east > 0, "yaw rotates command");
        check(a.update(1700, start, 10., -90., 0., 0., 0.).stop != null, "old image stops");
        check(a.update(1200, start, 9.3, -90., 0., 0., 0.).stop != null, "low altitude stops");
        check(a.update(1200, start, 10., Double.NaN, 0., 0., 0.).stop != null, "invalid gimbal tilt stops");
        check(a.update(1200, start, 10., -90., 0., 0., 4.).stop != null, "travel stops");
        check(a.update(4500, mark(.64, .39, 4500), 10., -90., 0., 0., 0.).stop != null, "no progress stops");
        for (long t = 5000; t < 7000; t += 100) {
            command = a.update(t, mark(.5, .5, t), 10., -90., 0., 0., 0.);
            check(command.stop == null && command.north == 0 && command.east == 0, "hold center");
        }
        check("已居中 2 秒".equals(a.update(7000, mark(.5, .5, 7000), 10., -90., 0., 0., 0.).stop),
            "two-second verification");
        double east = 1.8, north = 1.1, travel = 0;
        MannequinApproach closedLoop = new MannequinApproach(0);
        String result = null;
        for (long t = 0; t < 15000 && result == null; t += 100) {
            command = closedLoop.update(t, mark(.5 + east/15.8, .5 - north/9, t),
                10., -90., 0., 0., travel);
            result = command.stop;
            east -= command.east * .1;
            north -= command.north * .1;
            travel += Math.hypot(command.east, command.north) * .1;
        }
        check("已居中 2 秒".equals(result), "closed-loop end-to-end");
        MannequinAscent ascent = new MannequinAscent();
        check(ascent.climb(1.2) == .55, "climb capped");
        check(ascent.climb(10.3) == 0 && ascent.climb(Double.NaN) == 0, "no unsafe climb");
        check(!ascent.settled(0, 1.2), "cannot leave climb at the takeoff hover height");
        double height = 1.2;
        long ready = -1;
        for (long t = 100; t <= 36000; t += 100) {
            height += ascent.climb(height) * .1;
            if (ascent.settled(t, height)) {
                ready = t;
                break;
            }
        }
        check(ready > 0 && height >= 9.8, "settles at ten metres within the ascent window");
        check(!ascent.settled(ready+100, 9.7), "height drop resets settling");
        check(!ascent.settled(ready+200, 10), "fresh dwell after height drop");
        testContinuousCamera();
        System.out.println("Mannequin approach limits, translation and acceptance passed.");
    }

    private static GroundMarker project(long t, double height, double north, double east, double pitch) {
        double tilt = Math.toRadians(-pitch);
        double front = north * Math.cos(tilt) + height * Math.sin(tilt);
        return mark(.5 + east / 1.58 / front,
            .5 + (height * Math.cos(tilt) - north * Math.sin(tilt)) / .9 / front, t);
    }

    private static void testContinuousCamera() {
        double north = 2.2, east = .30, height = .35, pitch = -9, travel = 0;
        MannequinAscent ascent = new MannequinAscent();
        MannequinApproach approach = null;
        String result = null;
        boolean verifiedAngledTranslation = false;
        for (long t = 0; t < 50000 && result == null; t += 100) {
            GroundMarker target = project(t, height, north, east, pitch);
            check(target.x() > .1 && target.x() < .9 && target.y() > .08 && target.y() < .92,
                "same marker stays in the image");
            boolean nadir = false;
            if (approach == null) {
                height += ascent.climb(height) * .1;
                if (ascent.settled(t, height)) approach = new MannequinApproach(t);
            } else {
                MannequinApproach.Command motion = approach.update(t, target, height, pitch, 0, 0, travel);
                result = motion.stop;
                nadir = motion.verticalAim;
                if (pitch > -88 && motion.north > 0) verifiedAngledTranslation = true;
                north -= motion.north * .1;
                east -= motion.east * .1;
                travel += Math.hypot(motion.north, motion.east) * .1;
            }
            if (t % 300 == 0)
                pitch = nadir ? Math.max(-90, pitch - 4) : MannequinApproach.followPitch(pitch, target);
        }
        check(verifiedAngledTranslation && "已居中 2 秒".equals(result) && pitch <= -89,
            "aircraft translates while following and only finishes when vertical");
    }
}
