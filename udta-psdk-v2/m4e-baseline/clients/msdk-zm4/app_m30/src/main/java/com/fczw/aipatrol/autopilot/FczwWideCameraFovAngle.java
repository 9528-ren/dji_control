package com.fczw.aipatrol.autopilot;

public enum FczwWideCameraFovAngle {

    /**
     * 计算视角方法,
     *
     *  1/2 CMOS ,以下f为实际焦距
     *      yawForAngle =2 atan(6.4/2f))
     *      pitchFovAngle =2 atan(4.8/2f)
     *    对应常见镜头：
     *      1. DJI Mavic 3T 长焦、广角
     *      2. DJI M30  长焦、广角
     *
     *  1/1.7" CMOS
     *    yawForAngle =2 atan(6.4/2f*2/1.7))
     *    pitchFovAngle =2 atan(4.8/2f*2/1.7)
     *     对应 DJI h20变焦
     *
     *  1/2.3" CMOS
     *    yawForAngle =2 atan(6.4/2f*2/2.3))
     *    pitchFovAngle =2 atan(4.8/2f*2/2.3)
     *     对应 DJI h20广角
     *
     *
     *  4/3 CMOS ,以下f为实际焦距.
     *     yawForAngle =2 atan(18/2f))
     *      pitchFovAngle =2 atan(13.5/2f)
     *    对应 DJI Mavic 3E广角
     */

    /**
     * H20
     * 广角实际焦距4.5mm，等效24mm
     * 变焦实际焦距范围6.83-119.94mm 等效31.7-556.2 mm
     */
    M_300(63.462, 49.76),

    /**
     * 广角实际焦距4.4mm，等效24mm
     * 长焦实际焦距29.7mm，等效162mm
     */
    M_3_SERIAL(72.055, 57.221),


    /**
     * 广角实际焦距4.4mm，等效24mm
     * 变焦实际焦距 21-75 mm，等效 113-405mm
     */
    M_30_SERIAL(72.055, 57.221);

    double yawFovAngle;
    double pitchFovAngle;

    public double getYawFovAngle() {
        return yawFovAngle;
    }

    public double getPitchFovAngle() {
        return pitchFovAngle;
    }

    private FczwWideCameraFovAngle(double yawFovAngle, double pitchFovAngle) {
        this.yawFovAngle = yawFovAngle;
        this.pitchFovAngle = pitchFovAngle;
    }
}
