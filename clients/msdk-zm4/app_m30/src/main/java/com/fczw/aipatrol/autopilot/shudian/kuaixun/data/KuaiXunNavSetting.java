package com.fczw.aipatrol.autopilot.shudian.kuaixun.data;

import com.airia.drone.core.AiriaAircraft;
import com.fczw.aipatrol.autopilot.FczwWideCameraFovAngle;
import com.fczw.aipatrol.data.TowerPointData;

/**
 * @author chengzhen
 */
public class KuaiXunNavSetting {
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
     * 起飞安全高度，用于起飞和返航
     */
    private float takeoffSafeRelativeAlt;

    /**
     * 当前安全高度，用于两塔之前航点飞行
     */
    private float currentSafeRelativeAlt;

    private double groundAlt = 0;

    /**
     * 拍照时无人机位置与塔顶的高度差，暂时没用上
     */
    private float heightToTowerTop;

    /**
     * 塔宽小于多少放大焦距
     */
    private int minTowerWidthWhenNeedZoomIn;
    /**
     * 塔宽大于多少缩小焦距
     */
    private int maxTowerWidthWhenNeedZoomOut;

    /**
     * 是否需要确认杆塔信息
     */
    private boolean needConfirmTowerInfo;

    private boolean isRecordTower;

    private TowerPointData baseTowerWayline;

    private boolean needThermalPhoto = true;

    private double dis2Top = 30;

    //快巡模式 1， 通道录像模式 2
    private int inspectMode = 1;

    //通道录像时云台俯仰角
    private double tongdaoGimbal = -45;

    public boolean isRecordTower() {
        return isRecordTower;
    }

    public TowerPointData getBaseTowerWayline() {
        return baseTowerWayline;
    }

    public boolean isNeedThermalPhoto() {
        return needThermalPhoto;
    }

    public double getDis2Top() {
        return dis2Top;
    }

    private KuaiXunNavSetting(double kp, float takeoffSafeRelativeAlt, float currentSafeRelativeAlt,
                              float heightToTowerTop, double pitchAngleW, double yawAngleW, int minTowerWidth,
                              int maxTowerWidth, boolean isRecordTower, TowerPointData baseTowerWayline,
                              double groundAlt, boolean needConfirmTowerInfo, boolean needThermalPhoto,
                              double dis2Top, int inspectMode, double tongdaoGimbal) {
        detectFlag = 0;
        this.kp = kp;
        this.takeoffSafeRelativeAlt = takeoffSafeRelativeAlt;
        this.currentSafeRelativeAlt = currentSafeRelativeAlt;
        this.heightToTowerTop = heightToTowerTop;
        this.pitchAngleW = pitchAngleW;
        this.yawAngleW = yawAngleW;
        this.minTowerWidthWhenNeedZoomIn = minTowerWidth;
        this.maxTowerWidthWhenNeedZoomOut = maxTowerWidth;
        this.isRecordTower = isRecordTower;
        this.baseTowerWayline = baseTowerWayline;
        this.groundAlt = groundAlt;
        this.needConfirmTowerInfo = needConfirmTowerInfo;
        this.needThermalPhoto = needThermalPhoto;
        this.dis2Top = dis2Top;
        this.inspectMode = inspectMode;
        this.tongdaoGimbal = tongdaoGimbal;
    }

    public static class Builder {

        public Builder() {
        }

        public KuaiXunNavSetting create() {
            if (AiriaAircraft.isM300()) {
                setPitchAngleW(FczwWideCameraFovAngle.M_300.getPitchFovAngle());
                setYawAngleW(FczwWideCameraFovAngle.M_300.getYawFovAngle());
            } else {
                setPitchAngleW(FczwWideCameraFovAngle.M_3_SERIAL.getPitchFovAngle());
                setYawAngleW(FczwWideCameraFovAngle.M_3_SERIAL.getYawFovAngle());
            }
            return new KuaiXunNavSetting(kp, takeoffSafeRelativeAlt, currentSafeRelativeAlt, heightToTowerTop,
                    pitchAngleW, yawAngleW, minTowerWidthWhenNeedZoomIn, maxTowerWidthWhenNeedZoomOut, isRecordTower,
                    baseTowerWayline, groundAlt, needConfirmTowerInfo, needThermalPhoto, dis2Top, inspectMode, tongdaoGimbal);

        }

        public Builder setKp(double kp) {
            this.kp = kp;
            return this;
        }

        public Builder setTakeoffSafeRelativeAlt(float takeoffSafeRelativeAlt) {
            this.takeoffSafeRelativeAlt = takeoffSafeRelativeAlt;
            return this;

        }

        public Builder setCurrentSafeRelativeAlt(float currentSafeRelativeAlt) {
            this.currentSafeRelativeAlt = currentSafeRelativeAlt;
            return this;

        }

        public Builder setGroundAlt(double groundAlt) {
            this.groundAlt = groundAlt;
            return this;

        }

        public Builder setHeightToTowerTop(float heightToTowerTop) {
            this.heightToTowerTop = heightToTowerTop;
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

        public Builder setRecordTower(boolean recordTower) {
            isRecordTower = recordTower;
            return this;
        }

        public Builder setBaseTowerWayline(TowerPointData baseTowerWayline) {
            this.baseTowerWayline = baseTowerWayline;
            return this;
        }

        public Builder setNeedThermalPhoto(boolean needThermal) {
            this.needThermalPhoto = needThermal;
            return this;
        }

        private double kp = 0.7;
        private float takeoffSafeRelativeAlt = 78;
        private float currentSafeRelativeAlt = 78;
        private double groundAlt = 0;
        private float heightToTowerTop = 10;
        private double yawAngleW = 74.1;
        private double pitchAngleW = 56.7;
        private boolean needConfirmTowerInfo = true;

        /**
         * 塔宽小于多少放大焦距
         */
        private int minTowerWidthWhenNeedZoomIn;
        /**
         * 塔宽大于多少缩小焦距
         */
        private int maxTowerWidthWhenNeedZoomOut;

        private boolean isRecordTower = false;

        private TowerPointData baseTowerWayline;
        private boolean needThermalPhoto = true;

        private double dis2Top = 30;

        //快巡模式 1， 通道录像模式 2
        private int inspectMode = 1;

        //通道录像时云台俯仰角
        private double tongdaoGimbal = -45;

        public Builder setDis2Top(double dis2Top) {
            this.dis2Top = dis2Top;
            return this;

        }

        public Builder setMinTowerWidthWhenNeedZoomIn(int minTowerWidthWhenNeedZoomIn) {
            this.minTowerWidthWhenNeedZoomIn = minTowerWidthWhenNeedZoomIn;
            return this;
        }

        public Builder setMaxTowerWidthWhenNeedZoomOut(int maxTowerWidthWhenNeedZoomOut) {
            this.maxTowerWidthWhenNeedZoomOut = maxTowerWidthWhenNeedZoomOut;
            return this;
        }

        public Builder setNeedConfirmTowerInfo(boolean needConfirmTowerInfo) {
            this.needConfirmTowerInfo = needConfirmTowerInfo;
            return this;
        }

        public Builder setTongdaoGimbal(double tongdaoGimbal) {
            this.tongdaoGimbal = tongdaoGimbal;
            return this;

        }

        public Builder setInspectMode(int inspectMode) {
            this.inspectMode = inspectMode;
            return this;
        }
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

    public float getTakeoffSafeRelativeAlt() {
        return takeoffSafeRelativeAlt;
    }

    public void setTakeoffSafeRelativeAlt(float takeoffSafeRelativeAlt) {
        this.takeoffSafeRelativeAlt = takeoffSafeRelativeAlt;
    }

    public float getCurrentSafeRelativeAlt() {
        return currentSafeRelativeAlt;
    }

    public void setCurrentSafeRelativeAlt(float currentSafeRelativeAlt) {
        this.currentSafeRelativeAlt = currentSafeRelativeAlt;
    }

    public float getHeightToTowerTop() {
        return heightToTowerTop;
    }

    public int getMinTowerWidthWhenNeedZoomIn() {
        return minTowerWidthWhenNeedZoomIn;
    }


    public int getMaxTowerWidthWhenNeedZoomOut() {
        return maxTowerWidthWhenNeedZoomOut;
    }

    public double getGroundAlt() {
        return groundAlt;
    }

    public boolean isNeedConfirmTowerInfo() {
        return needConfirmTowerInfo;
    }

    public int getInspectMode() {
        return inspectMode;
    }

    public double getTongdaoGimbal() {
        return tongdaoGimbal;
    }
}
