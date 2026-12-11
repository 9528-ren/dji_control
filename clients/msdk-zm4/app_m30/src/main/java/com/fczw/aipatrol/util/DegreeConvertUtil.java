package com.fczw.aipatrol.util;

public class DegreeConvertUtil {
    public static double to0To360Angle(double raw) {
        if (raw < 0) {
            raw += 360;
        }
        raw %= 360;
        return raw;
    }

    public static double toMinus180To0To180(double raw) {
        if (raw < -180) {
            raw += 360;
        } else if (raw > 180) {
            raw = ((raw % 360) % 180) - 180;
        }
        return raw;
    }

    /**
     * @return (> 0 ： one 在 two 右侧 ， = 0 ： 共线 ， < 0 ： one 在 two 左侧)
     */
    public static double minusYawWithFuhao(double one, double two) {
        double result = one - two;
        if (result > 180) {
            result = result - 360;
        } else if (result < -180) {
            result += 360;
        }
        return result;
    }

    public static double minusYaw(double one, double two) {
        double result = Math.abs(one - two);
        if (result > 180) {
            result = 360 - result;
        }
        return result;
    }

    public static double antiYaw(double yaw) {
        yaw -= 180;
        if (yaw < -180) {
            yaw += 360;
        }
        return yaw;
    }

    public static float slopDegree2ViewDegree(float raw) {
        float temp = (360 - (raw + 180) - 90);
        if (temp < 0) {
            temp += 360;
        }
        return temp;
    }

    public static double uavDegree2SlopDegree(double raw) {
        raw = 360 - (raw + 180) - 90;
        if (raw > 180) {
            raw = raw - 360;
        }
        return raw;
    }

    //slope角度坐标系为x轴正方向为0°，逆时针旋转，即y轴正方向为90°
    //飞机坐标系为y轴正方向为0°，顺时针旋转，即x轴正方向为90°
    //slope角度转为飞机角度：上下翻转再逆时针转90°，即180-angle再-90
    public static double slopDegree2UavDegree(double raw) {
        raw = 180 - raw - 90;
        if (raw > 180) {
            raw -= 360;
        }
        return raw;
    }
}
