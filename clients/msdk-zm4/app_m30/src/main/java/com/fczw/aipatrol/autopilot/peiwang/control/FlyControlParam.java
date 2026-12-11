package com.fczw.aipatrol.autopilot.peiwang.control;

public class FlyControlParam {
    private static final double MAX_SPEED_X = 1.5;
    private static final double MAX_SPEED_Y = 0.24;
    private static final double MAX_SPEED_Z = 1.5;
    private static final double MAX_SPEED_YAW = 10.0;

    // 加/减速度限制 (m/s² 或 deg/s²)
    private static final double MAX_ACCELERATION_X = 1.0;
    private static final double MAX_DECELERATION_X = 2.0;
    private static final double MAX_ACCELERATION_Y = 0.7;
    private static final double MAX_DECELERATION_Y = 0.7;
    private static final double MAX_ACCELERATION_Z = 1.0;
    private static final double MAX_DECELERATION_Z = 2.0;
    private static final double MAX_ACCELERATION_YAW = 3.0;
    private static final double MAX_DECELERATION_YAW = 3.0;

    private static final double SAFE_DIS_H = 3.0;
    private static final double SAFE_DIS_V = 3.0;

    private static final double REACTION_TIME = 0.2;

    // 无人机自身尺寸(m)
    private static final double UAV_SIZE_H = 1.0;
    private static final double UAV_SIZE_V = 0.5;

    // 最大速度 (m/s)
    private double maxSpeedX;
    private double maxSpeedY;
    private double maxSpeedZ;
    private double maxSpeedYaw;
    
    // 加/减速度限制 (m/s²)
    private double maxAccelerationX;
    private double maxAccelerationY;
    private double maxAccelerationZ;
    private double maxAccelerationYaw;
    private double maxDecelerationX;
    private double maxDecelerationY;
    private double maxDecelerationZ;
    private double maxDecelerationYaw;

    // 反应时间(s)
    private double reactionTimeH;
    private double reactionTimeV;

    // 安全距离(m)
    private double safeDisH;
    private double safeDisV;

    private double uavSizeV;
    private double uavSizeH;

    public static FlyControlParam buildDef() {
        FlyControlParam item = new FlyControlParam();
        item.maxSpeedX = MAX_SPEED_X;
        item.maxSpeedY = MAX_SPEED_Y;
        item.maxSpeedZ = MAX_SPEED_Z;
        item.maxSpeedYaw = MAX_SPEED_YAW;
        item.maxAccelerationX = MAX_ACCELERATION_X;
        item.maxAccelerationY = MAX_ACCELERATION_Y;
        item.maxAccelerationZ = MAX_ACCELERATION_Z;
        item.maxAccelerationYaw = MAX_ACCELERATION_YAW;
        item.maxDecelerationX = MAX_DECELERATION_X;
        item.maxDecelerationY = MAX_DECELERATION_Y;
        item.maxDecelerationZ = MAX_DECELERATION_Z;
        item.maxDecelerationYaw = MAX_DECELERATION_YAW;
        item.reactionTimeH = REACTION_TIME;
        item.reactionTimeV = REACTION_TIME;
        item.safeDisH = SAFE_DIS_H;
        item.safeDisV = SAFE_DIS_V;
        item.uavSizeH = UAV_SIZE_H;
        item.uavSizeV = UAV_SIZE_V;
        return item;
    }

    private FlyControlParam() {}

    public double getSafeMarginH() {
        return (UAV_SIZE_H / 2.0) + SAFE_DIS_H;
    }

    public double getSafeMarginV() {
        return (UAV_SIZE_V / 2.0) + SAFE_DIS_V;
    }

    public void setAllMaxSpeed(double maxSpeedX, double maxSpeedY, double maxSpeedZ, double maxSpeedYaw) {
        this.maxSpeedX = maxSpeedX;
        this.maxSpeedY = maxSpeedY;
        this.maxSpeedZ = maxSpeedZ;
        this.maxSpeedYaw = maxSpeedYaw;
    }

    public void setAllAcceleration(double maxAccX, double maxAccY, double maxAccZ, double maxAccYaw,
                                double maxDecX, double maxDecY, double maxDecZ, double maxDecYaw) {
        this.maxAccelerationX = maxAccX;
        this.maxAccelerationY = maxAccY;
        this.maxAccelerationZ = maxAccZ;
        this.maxAccelerationYaw = maxAccYaw;
        this.maxDecelerationX = maxDecX;
        this.maxDecelerationY = maxDecY;
        this.maxDecelerationZ = maxDecZ;
        this.maxDecelerationYaw = maxDecYaw;
    }

    public void setAllReactionTime(double reactionTimeH, double reactionTimeV) {
        this.reactionTimeH = reactionTimeH;
        this.reactionTimeV = reactionTimeV;
    }

    public void setAllSafeDistance(double safeDisH, double safeDisV) {
        this.safeDisH = safeDisH;
        this.safeDisV = safeDisV;
    }

    public void setUavSizeH(double uavSizeH) {
        this.uavSizeH = uavSizeH;
    }

    public void setUavSizeV(double uavSizeV) {
        this.uavSizeV = uavSizeV;
    }

    public void setMaxSpeedX(double maxSpeedX) {
        this.maxSpeedX = maxSpeedX;
    }

    public void setMaxSpeedY(double maxSpeedY) {
        this.maxSpeedY = maxSpeedY;
    }

    public void setMaxSpeedZ(double maxSpeedZ) {
        this.maxSpeedZ = maxSpeedZ;
    }

    public void setMaxSpeedYaw(double maxSpeedYaw) {
        this.maxSpeedYaw = maxSpeedYaw;
    }

    public void setMaxAccelerationX(double maxAccelerationX) {
        this.maxAccelerationX = maxAccelerationX;
    }

    public void setMaxAccelerationY(double maxAccelerationY) {
        this.maxAccelerationY = maxAccelerationY;
    }

    public void setMaxAccelerationZ(double maxAccelerationZ) {
        this.maxAccelerationZ = maxAccelerationZ;
    }

    public void setMaxAccelerationYaw(double maxAccelerationYaw) {
        this.maxAccelerationYaw = maxAccelerationYaw;
    }

    public void setMaxDecelerationX(double maxDecelerationX) {
        this.maxDecelerationX = maxDecelerationX;
    }

    public void setMaxDecelerationY(double maxDecelerationY) {
        this.maxDecelerationY = maxDecelerationY;
    }

    public void setMaxDecelerationZ(double maxDecelerationZ) {
        this.maxDecelerationZ = maxDecelerationZ;
    }

    public void setMaxDecelerationYaw(double maxDecelerationYaw) {
        this.maxDecelerationYaw = maxDecelerationYaw;
    }

    public void setReactionTimeH(double reactionTimeH) {
        this.reactionTimeH = reactionTimeH;
    }

    public void setReactionTimeV(double reactionTimeV) {
        this.reactionTimeV = reactionTimeV;
    }

    public void setSafeDisH(double safeDisH) {
        this.safeDisH = safeDisH;
    }

    public void setSafeDisV(double safeDisV) {
        this.safeDisV = safeDisV;
    }

    public double getUavSizeH() {
        return UAV_SIZE_H;
    }

    public double getUavSizeV() {
        return UAV_SIZE_V;
    }

    public double getMaxSpeedX() {
        return maxSpeedX;
    }

    public double getMaxSpeedY() {
        return maxSpeedY;
    }

    public double getMaxSpeedZ() {
        return maxSpeedZ;
    }

    public double getMaxSpeedYaw() {
        return maxSpeedYaw;
    }

    public double getMaxAccelerationX() {
        return maxAccelerationX;
    }

    public double getMaxAccelerationY() {
        return maxAccelerationY;
    }

    public double getMaxAccelerationZ() {
        return maxAccelerationZ;
    }

    public double getMaxAccelerationYaw() {
        return maxAccelerationYaw;
    }

    public double getMaxDecelerationX() {
        return maxDecelerationX;
    }

    public double getMaxDecelerationY() {
        return maxDecelerationY;
    }

    public double getMaxDecelerationZ() {
        return maxDecelerationZ;
    }

    public double getMaxDecelerationYaw() {
        return maxDecelerationYaw;
    }

    public double getReactionTimeH() {
        return reactionTimeH;
    }

    public double getReactionTimeV() {
        return reactionTimeV;
    }

    public double getSafeDisH() {
        return safeDisH;
    }

    public double getSafeDisV() {
        return safeDisV;
    }



    @Override
    public String toString() {
        return "FlyControlParam{" +
                "maxSpeedX=" + maxSpeedX +
                ", maxSpeedY=" + maxSpeedY +
                ", maxSpeedZ=" + maxSpeedZ +
                ", maxSpeedYaw=" + maxSpeedYaw +
                ", maxAccelerationX=" + maxAccelerationX +
                ", maxAccelerationY=" + maxAccelerationY +
                ", maxAccelerationZ=" + maxAccelerationZ +
                ", maxAccelerationYaw=" + maxAccelerationYaw +
                ", maxDecelerationX=" + maxDecelerationX +
                ", maxDecelerationY=" + maxDecelerationY +
                ", maxDecelerationZ=" + maxDecelerationZ +
                ", maxDecelerationYaw=" + maxDecelerationYaw +
                ", reactionTimeH=" + reactionTimeH +
                ", reactionTimeV=" + reactionTimeV +
                ", safeDisH=" + safeDisH +
                ", safeDisV=" + safeDisV +
                '}';
    }
}
