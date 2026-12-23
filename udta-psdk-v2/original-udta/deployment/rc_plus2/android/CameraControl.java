package org.udta.fieldvision;

/** Supported optical views; digital inference crops do not change these gains. */
final class CameraControl {
    private CameraControl() { }

    static boolean threeX(boolean zoom, Double ratio) {
        return zoom && ratio != null && Double.isFinite(ratio) && Math.abs(ratio-3.) <= .1;
    }

    static double gain(boolean wide, boolean zoom, Double ratio) {
        if (wide) return 1.;
        // Same-aspect active frames; nominal DJI diagonal FOVs 84 and 35 degrees.
        return threeX(zoom, ratio) ? Math.tan(Math.toRadians(35./2)) / Math.tan(Math.toRadians(84./2)) : 0.;
    }

    static boolean pairedUav(boolean zoom, Double ratio, boolean paired, boolean sameGeometry,
                              boolean live, boolean fastProfile, boolean selectedUav, double age) {
        return threeX(zoom,ratio) && paired && sameGeometry && live && fastProfile && selectedUav
            && Double.isFinite(age) && age >= 0 && age <= UavObliqueMission.FRAME_LIMIT_MS;
    }
}
