package org.udta.fieldvision;

public final class GroundApproachPreviewTest {
    public static void main(String[] args) {
        GroundMarker marker = new GroundMarker(.65, .24, .78, .40, 500);
        if (marker.fresh(499) || !marker.fresh(1050) || marker.fresh(1051)) {
            throw new AssertionError("marker age");
        }
        GroundApproachPreview sim = new GroundApproachPreview(marker, 500);
        double initial = sim.distance();
        sim.update(600);
        if (initial - sim.distance() > .0650001 || sim.complete()) {
            throw new AssertionError("speed limit and confirmation dwell");
        }
        for (long t = 700; t <= 12000; t += 100) sim.update(t);
        if (!sim.complete() || sim.distance() > .35 || Math.abs(sim.xError()) > .03
                || Math.abs(sim.yError()) > .03) {
            throw new AssertionError("center dwell");
        }
        System.out.println("Marker freshness, bounded movement and centered dwell passed.");
    }
}
