package org.udta.fieldvision;

final class GimbalFollow {
    static final long MAX_FRAME_AGE_MS = 320;
    static final long MIN_COMMAND_INTERVAL_MS = 275;
    static final double MAX_STEP_DEGREES = 3.0;
    static final double MAX_BODY_YAW_DEGREES = 22.0;
    private static final double DEAD_ZONE = .03;
    private static final double MIN_STEP_DEGREES = .35;

    private GimbalFollow() {}

    static double pitchStep(double top, double bottom, double sourceHeight,
                            double contentTop, double contentBottom, double ageMs) {
        return pitchErrorStep(OverheadCheck.axisError(top, bottom, sourceHeight, contentTop, contentBottom), ageMs);
    }

    static double pitchErrorStep(double centerError,double ageMs) { return step(-centerError,ageMs); }

    static double yawStep(double centerError, double ageMs, Double currentYaw) {
        if (currentYaw == null || !Double.isFinite(currentYaw)) return 0.;
        double requested = step(centerError, ageMs);
        if (requested > 0) return Math.min(requested, Math.max(0., MAX_BODY_YAW_DEGREES - currentYaw));
        if (requested < 0) return Math.max(requested, Math.min(0., -MAX_BODY_YAW_DEGREES - currentYaw));
        return 0.;
    }

    private static double step(double error, double ageMs) {
        if (!(ageMs >= 0 && ageMs <= MAX_FRAME_AGE_MS && Double.isFinite(error))) return 0.;
        if (Math.abs(error) <= DEAD_ZONE) return 0;
        double step = 18 * (Math.abs(error) - DEAD_ZONE);
        return Math.copySign(Math.max(MIN_STEP_DEGREES, Math.min(MAX_STEP_DEGREES, step)), error);
    }
}
