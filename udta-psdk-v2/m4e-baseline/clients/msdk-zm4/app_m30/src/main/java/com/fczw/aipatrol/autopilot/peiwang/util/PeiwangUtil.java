package com.fczw.aipatrol.autopilot.peiwang.util;

import com.airia.drone.data.AiriaDroneStatus;
import dji.v5.common.utils.GpsUtils;

public class PeiwangUtil {
    /**
     * 用于计算塔头与飞机的夹角
     *
     * @param flyCenterY
     * @param height
     * @return
     */
    public static float calVerticalFlyDegree(float flyCenterY, int height, double pitchAngleW) {
        double targetDegree2Center = (((height / 2F) - flyCenterY) / height * pitchAngleW);
        double temp = (AiriaDroneStatus.getDroneStatus().gimbalPitch + targetDegree2Center);
        temp = Math.min(90, temp);
        temp = Math.max(-90, temp);
        return (float) temp;
    }

    public static Float mapAbsAlt2Y(double[] targetPos, int height, double pitchAngleW) {
        final double uavLat = AiriaDroneStatus.getDroneStatus().latitude;
        final double uavLng = AiriaDroneStatus.getDroneStatus().longitude;
        final Double uavAbsAltD = AiriaDroneStatus.getDroneStatus().absolutAlt;
        if (uavAbsAltD == null) {
            return null;
        }
        final double uavAbsAlt = uavAbsAltD.doubleValue();
        final double crtGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;

        double altDiff = targetPos[2] - uavAbsAlt;
        double dis = GpsUtils.distance(uavLat, uavLng, targetPos[0], targetPos[1]);
        double vAngle2Tower = Math.toDegrees(Math.atan2(altDiff, dis));
        double vAngleDiff = vAngle2Tower - crtGimbalPitch;
        double yOffset = vAngleDiff / pitchAngleW * height;

        double cy = height / 2.0 - yOffset;

        return (float) cy;
    }
}
