package com.fczw.aipatrol.autopilot.shudian.jijian.data;

import com.airia.drone.core.AiriaAircraft;
import com.fczw.aipatrol.autopilot.FczwWideCameraFovAngle;
import com.fczw.aipatrol.autopilot.TowerType;

/**
 * @author chengzhen
 */
public class JiJianNavSetting {
    /**
     * flag目前主要用于三种情况：正常，旋转框，塔头分类，塔头关键点检测
     * 1. 正常即为0；
     * 2. 旋转框为6；
     * 3. 塔头分类：当bit0&1为真则做分类，否则不做分类
     * bit0&1为真的情况为1(0001)，3(0011)，5(0101)，7(0111)四种情况；
     * 塔头分类如下
     * 0 -> "塔头-O型"     1 -> "塔头-单横"    2 -> "塔头-双横"   3 -> "塔头-三横"
     * 4 -> "塔头-四横"    5 -> "塔头-部分截断"  6 -> "塔头-上字型-右" //即“上”
     * 7 -> "塔头-上字型-左" //即左右翻转后的“上”  8 -> "塔头-六横"  9 -> "塔头-七横"
     * 4. 塔头关键点检测：当bit1000&1为真则开启关键点检测，则flag为8
     */
    private int detectFlag = 0;

    public int getDetectFlag() {
        return detectFlag;
    }

    public void setDetectFlag(int detectFlag) {
        this.detectFlag = detectFlag;
    }

    /**
     * 速度控制系数
     */
    private double kp;

    /**
     * 横向广角视角范围
     */
    private double yawAngleW;

    /**
     * 竖向广角视角范围
     */
    private double pitchAngleW;
    /**
     * 起飞安全高度
     */
    private float safeRelativeAlt;

    /**
     * 拍照时无人机位置与塔顶的高度差，暂时没用上
     */
    private float heightToTowerTop;
    /**
     * 正面和背面的水平离塔距离和焦距
     */
    private JiJianTowerSideShootSetting forwardAndBackwardTowerSideShootSetting;
    /**
     * 左右侧面的水平离塔距离和焦距
     */
    private JiJianTowerSideShootSetting leftAndRightTowerSideShootSetting;

    /**
     * 塔的类型
     */
    private TowerType towerType;


    private JiJianNavSetting(double kp, float safeRelativeAlt, float heightToTowerTop,
                             double pitchAngleW, double yawAngleW,
                             JiJianTowerSideShootSetting forwardAndBackwardTowerSideShootSetting,
                             JiJianTowerSideShootSetting leftAndRightTowerSideShootSetting,
                             TowerType towerType) {
        detectFlag = 0;
        this.kp = kp;
        this.safeRelativeAlt = safeRelativeAlt;
        this.heightToTowerTop = heightToTowerTop;
        this.forwardAndBackwardTowerSideShootSetting = forwardAndBackwardTowerSideShootSetting;
        this.leftAndRightTowerSideShootSetting = leftAndRightTowerSideShootSetting;
        this.pitchAngleW = pitchAngleW;
        this.yawAngleW = yawAngleW;
        this.towerType = towerType;
    }

    public static class Builder {

        public Builder() {
        }

        public JiJianNavSetting create() {
            if (AiriaAircraft.isM300()) {
                setPitchAngleW(FczwWideCameraFovAngle.M_300.getPitchFovAngle());
                setYawAngleW(FczwWideCameraFovAngle.M_300.getYawFovAngle());
            } else {
                setPitchAngleW(FczwWideCameraFovAngle.M_3_SERIAL.getPitchFovAngle());
                setYawAngleW(FczwWideCameraFovAngle.M_3_SERIAL.getYawFovAngle());
            }
            return new JiJianNavSetting(kp, safeRelativeAlt, heightToTowerTop, pitchAngleW, yawAngleW,
                    forwardAndBackwardTowerSideShootSetting,
                    leftAndRightTowerSideShootSetting, towerType);

        }

        public Builder setKp(double kp) {
            this.kp = kp;
            return this;
        }

        public Builder setSafeRelativeAlt(float safeRelativeAlt) {
            this.safeRelativeAlt = safeRelativeAlt;
            return this;

        }

        public Builder setHeightToTowerTop(float heightToTowerTop) {
            this.heightToTowerTop = heightToTowerTop;
            return this;
        }

        public Builder setForwardAndBackwardTowerSideShootSetting(JiJianTowerSideShootSetting forwardAndBackwardTowerSideShootSetting) {
            this.forwardAndBackwardTowerSideShootSetting = forwardAndBackwardTowerSideShootSetting;
            return this;
        }

        public Builder setLeftAndRightTowerSideShootSetting(JiJianTowerSideShootSetting leftAndRightTowerSideShootSetting) {
            this.leftAndRightTowerSideShootSetting = leftAndRightTowerSideShootSetting;
            return this;
        }

        public Builder setTowerType(TowerType towerType) {
            this.towerType = towerType;
            return this;
        }

        public Builder setYawAngleW(double yawAngleW) {
            this.yawAngleW = yawAngleW;
            return this;
        }

        public Builder setPitchAngleW(double pitchAngleW) {
            this.pitchAngleW = pitchAngleW;
            return this;
        }

        private double kp = 0.7;
        private float safeRelativeAlt = 78;
        private float heightToTowerTop = 10;
        private double yawAngleW = 74.1;
        private double pitchAngleW = 56.7;
        private JiJianTowerSideShootSetting forwardAndBackwardTowerSideShootSetting =
                new JiJianTowerSideShootSetting(25, 10, 10, 15, 20);
        private JiJianTowerSideShootSetting leftAndRightTowerSideShootSetting =
                new JiJianTowerSideShootSetting(25, 10, 10, 15, 20);
        private TowerType towerType = TowerType.nai_zhang_jiao_gang_ta;
    }


    public double getKp() {
        return kp;
    }

    public double getYawAngleW() {
        return yawAngleW;
    }

    public double getPitchAngleW() {
        return pitchAngleW;
    }

    public float getSafeRelativeAlt() {
        return safeRelativeAlt;
    }

    public float getHeightToTowerTop() {
        return heightToTowerTop;
    }

    public JiJianTowerSideShootSetting getForwardAndBackwardTowerPartShootSetting() {
        return forwardAndBackwardTowerSideShootSetting;
    }

    public JiJianTowerSideShootSetting getLeftAndRightTowerPartShootSetting() {
        return leftAndRightTowerSideShootSetting;
    }

    public TowerType getTowerType() {
        return towerType;
    }


}
