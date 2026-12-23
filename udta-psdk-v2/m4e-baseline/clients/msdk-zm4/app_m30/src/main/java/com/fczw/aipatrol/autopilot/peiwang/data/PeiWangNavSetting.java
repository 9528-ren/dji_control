package com.fczw.aipatrol.autopilot.peiwang.data;

import com.airia.drone.core.AiriaAircraft;
import com.fczw.aipatrol.autopilot.FczwWideCameraFovAngle;
import com.tencent.mars.xlog.Log;

public class PeiWangNavSetting {
    public static final int DAOXIAN_MODELING_FLY_MODE_THREE_POINT = 0;
    public static final int DAOXIAN_MODELING_FLY_MODE_TWO_POINT = 1;

    public static final int CHANNEL_MODELING_FLY_MODE_SIDE = 0;
    public static final int CHANNEL_MODELING_FLY_MODE_TOP = 1;

    private int terrainType = TerrainType.Flat;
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

    private double directionFromFirstTowerToNext = -200;

    /**
     * 周边四向的拍照点位与杆塔中心的水平距离
     */
    private double peiWangShotDistance = 2.7;

    /**
     * 满足拍照高度时的塔头框占比，一般不能小于这个占比
     */
    private double peiwangShotMinRectScale = 0.45;
    /**
     * 导线宽度大于该值,仿地不下降
     */
    private double daoxianMaxWidthScale = 0.22;
    /**
     * 是否需要拍除了塔顶以外的点位
     */
    private boolean needShotOthers = true;
    /**
     * 是塔上方六点位拍照还是绕塔七点位拍照
     */
    private boolean isShotAboveTower = true;
    private float gimbalPitchForShotFourSide = -50;

    private boolean needThermalPhoto = false;
    private boolean short_speech = false;

    private double towerTopCenterRadiusTolerance = 30;

    /**
     * 是否下降拍塔上设备  0 不下降  1 下降
     */
    private int downToShootSheBei = -1;

    /**
     * 是否手动补拍  0 不补拍  1 补拍
     */
    private int manualAddPoint = -1;

    /**
     * 是否人工采塔  0 不人工采塔  1 人工采塔
     */
    private int manualCollectTower = -1;

    private double dis2Top = 5;

    /**
     * 0 不分类绝缘子，识别耗费时间最短 0000
     * 1 分类绝缘子，但不做关键点 0001
     * 3 分类且只对悬式绝缘子做关键点分析 0011
     * 5 分类且只对支撑式等非悬式绝缘子做关键点分析 0101
     * 6 不分类并对所有绝缘子做关键点分析 0110    (bit0是缺陷分析的开关，不需要时可以置为0,6不做缺陷分析)
     * 7 分类并对所有绝缘子做关键点分析 0111    (bit0是缺陷分析的开关，不需要时可以置为0/关注下设置flag为7后，单帧识别时间大幅变长的负面影响)
     * <p>
     * 9 对导线做单线识别
     * <p>
     * bit0 启用绝缘子分类
     * bit1 启用悬式绝缘子关键点
     * bit2 启用支撑式等非悬式绝缘子关键点
     * bit3 启用车辆检测
     * bit4 启用塔头跟踪
     * bit5 是否启用塔头阴影过滤
     */
    private int detectFlag = 0;

    private boolean isFilterHeadShadow = false;        //是否过滤塔头阴影


    private boolean isTdOnly = false;

    private int channelModelingFlyMode = -1;

    private int daoxianModelingFlyMode = -1;

    /**
     * 速度控制中使用的位置信息，是否来自盒子，还是使用飞机本身的
     */
    private boolean posDataFromPl = false;

    private boolean flyAlignChannel = false;

    private boolean autoRecordBag = false;

    private boolean openObs = false;

    private boolean sideSlam = false;

    private boolean isTongdaoKuaixun = false;

    private double hSpeedLimit = Integer.MAX_VALUE;

    private double safetyCheckExtraDis = 2.0;

    // 通道建模时云台角度垂直于坡度
    private boolean channelModelingPitchVerticalToSlope = false;

    public boolean isTdOnly() {
        return isTdOnly;
    }

    public void setTdOnly(boolean tdOnly) {
        isTdOnly = tdOnly;
    }

    //是否不拍通道
    private boolean isNotTd = false;

    public boolean isNotTd() {
        return isNotTd;
    }

    public void setNotTd(boolean notTd) {
        isNotTd = notTd;
    }

    private boolean isNeedManualShoot = false;

    public boolean isNeedManualShoot() {
        return isNeedManualShoot;
    }

    public void setNeedManualShoot(boolean isNeedManualShoot) {
        this.isNeedManualShoot = isNeedManualShoot;
    }

    private boolean isNeedManualCollectTower = true;

    public boolean isNeedManualCollectTower() {
        return isNeedManualCollectTower;
    }

    public void setNeedManualCollectTower(boolean isNeedManualCollectTower) {
        this.isNeedManualCollectTower = isNeedManualCollectTower;
    }

    public int getDetectFlag() {
        if (isFilterHeadShadow) {
            //开启塔头阴影过滤
            return detectFlag | 0b100000;
        }
        return detectFlag;
    }

    public void setDetectFlag(int detectFlag) {
        this.detectFlag = detectFlag;
    }


    public void setFilterHeadShadow(boolean isFilter) {
        isFilterHeadShadow = isFilter;
    }

    public double getTowerTopCenterRadiusTolerance() {
        return towerTopCenterRadiusTolerance;
    }

    public boolean isNeedThermalPhoto() {
        return needThermalPhoto;
    }

    public boolean isShort_speech() {
        return short_speech;
    }

    public boolean isNeedShotOthers() {
        return needShotOthers;
    }

    public boolean isShotAboveTower() {
        return isShotAboveTower;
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

    public int getChannelModelingFlyMode() {
        return channelModelingFlyMode;
    }

    public int getDaoxianModelingFlyMode() {
        return daoxianModelingFlyMode;
    }

    public boolean isPosDataFromPl() {
        return posDataFromPl;
    }

    public boolean isFlyAlignChannel() {
        return flyAlignChannel;
    }

    public boolean isAutoRecordBag() {
        return autoRecordBag;
    }

    public boolean isOpenObs() {
        return openObs;
    }

    public boolean isSideSlam() {
        return sideSlam;
    }

    public boolean isTongdaoKuaixun() {
        return isTongdaoKuaixun;
    }

    public double getHSpeedLimit() {
        return hSpeedLimit;
    }

    public double getSafetyCheckExtraDis() {
        return safetyCheckExtraDis;
    }

    public boolean isChannelModelingPitchVerticalToSlope() {
        return channelModelingPitchVerticalToSlope;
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

    public void setDirectionFromFirstTowerToNext(double directionFromFirstTowerToNext) {
        this.directionFromFirstTowerToNext = directionFromFirstTowerToNext;
    }

    public double getDirectionFromFirstTowerToNext() {
        return directionFromFirstTowerToNext;
    }

    public double getPeiWangShotDistance() {
        return peiWangShotDistance;
    }

    public double getPeiwangShotMinRectScale() {
        return peiwangShotMinRectScale;
    }

    public double getDaoxianMaxWidthScale() {
        return daoxianMaxWidthScale;
    }

    public void setDaoxianMaxWidthScale(double daoxianMaxWidthScale) {
        this.daoxianMaxWidthScale = daoxianMaxWidthScale;
    }

    public int getDownToShootSheBei() {
        return downToShootSheBei;
    }

    public void setDownToShootSheBei(int downToShootSheBei) {
        this.downToShootSheBei = downToShootSheBei;
    }

    public int getManualAddPoint() {
        return manualAddPoint;
    }

    public void setManualAddPoint(int manualAddPoint) {
        this.manualAddPoint = manualAddPoint;
    }

    public int getManualCollectTower() {
        return manualCollectTower;
    }

    public void setManualCollectTower(int manualCollectTower) {
        this.manualCollectTower = manualCollectTower;
    }

    private double poleHeadMaxWidth = 55.0;

    //下方避障最短距离（过小不下降）
    private double downObstacleDistance = 2.0;

    public double getPoleHeadMaxWidth() {
        return poleHeadMaxWidth;
    }

    public void setPoleHeadMaxWidth(double poleHeadMaxWidth) {
        this.poleHeadMaxWidth = poleHeadMaxWidth;
    }

    public double getDownObstacleDistance() {
        return downObstacleDistance;
    }

    public void setDownObstacleDistance(double downObstacleDistance) {
        this.downObstacleDistance = downObstacleDistance;
    }

    public double getGroundAlt() {
        return groundAlt;
    }

    public double getDis2Top() {
        return dis2Top;
    }

    public int getTerrainType() {
        return terrainType;
    }

    public void setTerrainType(int terrainType) {
        this.terrainType = terrainType;
    }

    /**
     * 是否下降拍塔号牌  0 不下降  1 下降
     */
    private int downToShootNo = -1;

    public void setDownToShootNo(int downToShootNo) {
        this.downToShootNo = downToShootNo;
    }

    public int getDownToShootNo() {
        return downToShootNo;
    }

    private boolean isZoomShotTowerNo = true;

    public void setZoomShotTowerNo(boolean zoomShotTowerNo) {
        isZoomShotTowerNo = zoomShotTowerNo;
    }

    public boolean isZoomShotTowerNo() {
        return isZoomShotTowerNo;
    }


    private boolean haveDevice = false;

    public boolean isHaveDevice() {
        return haveDevice;
    }

    public void setHaveDevice(boolean haveDevice) {
        this.haveDevice = haveDevice;
    }

    private boolean havaBianYaQi = false;


    public boolean isHavaBianYaQi() {
        return havaBianYaQi;
    }

    public void setHavaBianYaQi(boolean havaBianYaQi) {
        this.havaBianYaQi = havaBianYaQi;
    }

    private TongDaoLine currentTongDaoLine;

    public TongDaoLine getCurrentTongDaoLine() {
        return currentTongDaoLine;
    }

    public void setCurrentTongDaoLine(TongDaoLine currentTongDaoLine) {
        Log.i("PeiWangNavSetting", "setCurrentTongDaoLine 设置通道参数: " + currentTongDaoLine);
        this.currentTongDaoLine = currentTongDaoLine;
    }

    private boolean isNeedShootDevice = false;

    public boolean isNeedShootDevice() {
        return isNeedShootDevice;
    }

    public void setNeedShootDevice(boolean needShootDevice) {
        isNeedShootDevice = needShootDevice;
    }

    private boolean isNeedShootTowerNo = false;

    public boolean isNeedShootTowerNo() {
        return isNeedShootTowerNo;
    }

    public void setNeedShootTowerNo(boolean needShootTowerNo) {
        isNeedShootTowerNo = needShootTowerNo;
    }

    private PeiWangNavSetting(double kp, double yawAngleW, double pitchAngleW, float takeoffSafeRelativeAlt, float currentSafeRelativeAlt, float heightToTowerTop,
                              double peiWangShotDistance, double peiwangShotMinRectScale, boolean needShotOthers,
                              boolean short_speech, int gimbalPitchForShotFourSide, boolean needThermalPhoto,
                              double directionFromFirstTowerToNext, boolean isShotAboveTower, boolean isTdOnly,
                              double downObstacleDistance, double poleHeadMaxWidth, double groundAlt,
                              double dis2Top, boolean isNotTd, boolean isNeedManualShoot, boolean isNeedManualCollectTower,
                              boolean isZoomShotTowerNo, int channelModelingFlyMode, int daoxianModelingFlyMode, boolean posDataFromPl, boolean flyAlignChannel, boolean channelModelingPitchVerticalToSlope, boolean autoRecordBag, boolean openObs, double hSpeedLimit, boolean sideSlam, boolean isTongdaoKuaixun, double safetyCheckExtraDis, boolean isNeedShootDevice, boolean isNeedShootTowerNo) {
        this.kp = kp;
        this.yawAngleW = yawAngleW;
        this.pitchAngleW = pitchAngleW;
        this.takeoffSafeRelativeAlt = takeoffSafeRelativeAlt;
        this.currentSafeRelativeAlt = currentSafeRelativeAlt;
        this.heightToTowerTop = heightToTowerTop;
        this.peiWangShotDistance = peiWangShotDistance;
        this.peiwangShotMinRectScale = peiwangShotMinRectScale;
        this.needShotOthers = needShotOthers;
        this.short_speech = short_speech;
        this.gimbalPitchForShotFourSide = gimbalPitchForShotFourSide;
        this.needThermalPhoto = needThermalPhoto;
        this.directionFromFirstTowerToNext = directionFromFirstTowerToNext;
        detectFlag = 0;
        this.isShotAboveTower = isShotAboveTower;
        this.isTdOnly = isTdOnly;
        this.downObstacleDistance = downObstacleDistance;
        this.poleHeadMaxWidth = poleHeadMaxWidth;
        this.groundAlt = groundAlt;
        this.dis2Top = dis2Top;
        this.isNotTd = isNotTd;
        this.isNeedManualShoot = isNeedManualShoot;
        this.isNeedManualCollectTower = isNeedManualCollectTower;
        this.isZoomShotTowerNo = isZoomShotTowerNo;
        this.channelModelingFlyMode = channelModelingFlyMode;
        this.daoxianModelingFlyMode = daoxianModelingFlyMode;
        this.posDataFromPl = posDataFromPl;
        this.flyAlignChannel = flyAlignChannel;
        this.channelModelingPitchVerticalToSlope = channelModelingPitchVerticalToSlope;
        this.autoRecordBag = autoRecordBag;
        this.openObs = openObs;
        this.hSpeedLimit = hSpeedLimit;
        this.sideSlam = sideSlam;
        this.isTongdaoKuaixun = isTongdaoKuaixun;
        this.safetyCheckExtraDis = safetyCheckExtraDis;
        this.isNeedShootDevice = isNeedShootDevice;
        this.isNeedShootTowerNo = isNeedShootTowerNo;
    }

    public float getGimbalPitchForShotFourSide() {
        return gimbalPitchForShotFourSide;
    }

    public static class Builder {
        private double daoxianMaxRectScale;

        public Builder() {
        }

        public PeiWangNavSetting create() {
            if (AiriaAircraft.isM300()) {
                setPitchAngleW(FczwWideCameraFovAngle.M_300.getPitchFovAngle());
                setYawAngleW(FczwWideCameraFovAngle.M_300.getYawFovAngle());
            } else {
                setPitchAngleW(FczwWideCameraFovAngle.M_3_SERIAL.getPitchFovAngle());
                setYawAngleW(FczwWideCameraFovAngle.M_3_SERIAL.getYawFovAngle());
            }
            PeiWangNavSetting peiWangNavSetting = new PeiWangNavSetting(kp, yawAngleW, pitchAngleW, takeoffSafeRelativeAlt, currentSafeRelativeAlt,
                    heightToTowerTop, peiWangShotDistance, peiwangShotMinRectScale,
                    needShotOthers, short_speech, gimbalPitchForShotFourSide, needThermalPhoto,
                    directionFromFirstTowerToNext, isShotAboveTower, isTdOnly, downObstacleDistance,
                    poleHeadMaxWidth, groundAlt, dis2Top, isNotTd, isNeedManualShoot, isNeedManualCollectTower,
                    isZoomShotTowerNo, channelModelingFlyMode, daoxianModelingFlyMode, posDataFromPl, flyAlignChannel, channelModelingPitchVerticalToSlope, autoRecordBag, openObs, hSpeedLimit, sideSlam, isTongdaoKuaixun, safetyCheckExtraDis, isNeedShootDevice, isNeedShootTowerNo);

            peiWangNavSetting.setDaoxianMaxWidthScale(daoxianMaxRectScale);
            return peiWangNavSetting;
        }

        public Builder setKp(double kp) {
            this.kp = kp;
            return this;
        }

        public Builder setTakeoffSafeRelativeAlt(float takeoffSafeRelativeAlt) {
            this.takeoffSafeRelativeAlt = takeoffSafeRelativeAlt;
            return this;
        }

        public Builder setChannelModelingFlyMode(int channelModelingFlyMode) {
            this.channelModelingFlyMode = channelModelingFlyMode;
            return this;
        }

        public Builder setDaoxianModelingFlyMode(int daoxianModelingFlyMode) {
            this.daoxianModelingFlyMode = daoxianModelingFlyMode;
            return this;
        }

        public Builder setPosDataFromPl(boolean posDataFromPl) {
            this.posDataFromPl = posDataFromPl;
            return this;
        }

        public Builder setFlyAlignChannel(boolean flyAlignChannel) {
            this.flyAlignChannel = flyAlignChannel;
            return this;
        }

        public Builder setAutoRecordBag(boolean autoRecordBag) {
            this.autoRecordBag = autoRecordBag;
            return this;
        }

        public Builder setOpenObs(boolean openObs) {
            this.openObs = openObs;
            return this;
        }

        public Builder setSideSlam(boolean sideSlam) {
            this.sideSlam = sideSlam;
            return this;
        }

        public Builder setTongdaoKuaixun(boolean isTongdaoKuaixun) {
            this.isTongdaoKuaixun = isTongdaoKuaixun;
            return this;
        }

        public Builder setHSpeedLimit(double hSpeedLimit) {
            this.hSpeedLimit = hSpeedLimit;
            return this;
        }

        public Builder setSafetyCheckExtraDis(double safetyCheckExtraDis) {
            this.safetyCheckExtraDis = safetyCheckExtraDis;
            return this;
        }

        public Builder setChannelModelingPitchVerticalToSlope(boolean channelModelingPitchVerticalToSlope) {
            this.channelModelingPitchVerticalToSlope = channelModelingPitchVerticalToSlope;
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

        public Builder setDirectionFromFirstTowerToNext(double directionFromFirstTowerToNext) {
            this.directionFromFirstTowerToNext = directionFromFirstTowerToNext;
            return this;
        }


        public Builder setPeiWangShotDistance(double peiWangShotDistance) {
            this.peiWangShotDistance = peiWangShotDistance;
            return this;
        }

        public Builder setPeiwangShotMinRectScale(double peiwangShotMinRectScale) {
            this.peiwangShotMinRectScale = peiwangShotMinRectScale;
            return this;
        }

        public Builder setNeedShotOthers(boolean needShotOthers) {
            this.needShotOthers = needShotOthers;
            return this;
        }

        public Builder setNeedThermalPhoto(boolean needThermal) {
            this.needThermalPhoto = needThermal;
            return this;
        }

        public Builder setShort_speech(boolean short_speech) {
            this.short_speech = short_speech;
            return this;
        }

        public Builder setGimbalPitchForShootSide(int gimbalPitchForShotFourSide) {
            this.gimbalPitchForShotFourSide = gimbalPitchForShotFourSide;
            return this;
        }

        public Builder setIsShotAboveTower(boolean isShotAboveTower) {
            this.isShotAboveTower = isShotAboveTower;
            return this;
        }

        private boolean isShotAboveTower = true;
        private boolean needShotOthers = true;
        private boolean needThermalPhoto = false;

        private double peiWangShotDistance = 2.7;
        private double peiwangShotMinRectScale = 0.45;
        private double kp = 0.7;
        private float takeoffSafeRelativeAlt = 20;
        private float currentSafeRelativeAlt = 20;
        private double groundAlt = 0;
        private double dis2Top = 4;
        private float heightToTowerTop = 3;
        private double yawAngleW = 74.1;
        private double pitchAngleW = 56.7;
        private double directionFromFirstTowerToNext;
        private boolean short_speech = false;
        private int gimbalPitchForShotFourSide = -20;
        private int downToShootSheBei = 0;

        //是否只拍通道
        private boolean isTdOnly = false;
        private int channelModelingFlyMode = -1;
        private int daoxianModelingFlyMode = -1;
        private boolean posDataFromPl = false;
        private boolean flyAlignChannel = false;
        private boolean channelModelingPitchVerticalToSlope = false;
        private boolean autoRecordBag = false;
        private boolean openObs = false;
        private double hSpeedLimit = Integer.MAX_VALUE;
        private double safetyCheckExtraDis = 2.0;
        private boolean sideSlam = false;
        private boolean isTongdaoKuaixun = false;

        public Builder setTdOnly(boolean tdOnly) {
            isTdOnly = tdOnly;
            return this;
        }


        public boolean isTdOnly() {
            return isTdOnly;
        }

        //是否不拍通道
        private boolean isNotTd = false;

        public Builder setNotTd(boolean NotTd) {
            isNotTd = NotTd;
            return this;
        }

        public boolean isNotTd() {
            return isNotTd;
        }

        private boolean isNeedManualShoot = false;

        public Builder setNeedManualShoot(boolean isNeedManualShoot) {
            this.isNeedManualShoot = isNeedManualShoot;
            return this;
        }

        public boolean isNeedManualShoot() {
            return isNeedManualShoot;
        }

        private boolean isNeedManualCollectTower = true;

        public Builder setNeedManualCollectTower(boolean isNeedManualShoot) {
            this.isNeedManualCollectTower = isNeedManualShoot;
            return this;
        }

        public boolean isNeedManualCollectTower() {
            return isNeedManualCollectTower;
        }

        //杆头宽度最大值（超过不下降）
        private double poleHeadMaxWidth = 55.0;

        //下方避障最短距离（过小不下降）
        private double downObstacleDistance = 2.0;

        public Builder setDownObstacleDistance(double downObstacleDistance) {
            this.downObstacleDistance = downObstacleDistance;
            return this;
        }

        public Builder setPoleHeadMaxWidth(double poleHeadMaxWidth) {
            this.poleHeadMaxWidth = poleHeadMaxWidth;
            return this;
        }

        public Builder setDis2Top(double dis2Top) {
            this.dis2Top = dis2Top;
            return this;
        }

        private boolean isZoomShotTowerNo = true;

        public Builder setZoomShotTowerNo(boolean zoomShotTowerNo) {
            isZoomShotTowerNo = zoomShotTowerNo;
            return this;
        }

        public boolean isZoomShotTowerNo() {
            return isZoomShotTowerNo;
        }

        public Builder setDaoxianMaxRectScale(double daoxianMaxRectScale) {
            this.daoxianMaxRectScale = daoxianMaxRectScale;
            return this;
        }

        private boolean isNeedShootDevice = false;

        public Builder setNeedShootDevice(boolean isNeedShootDevice) {
            this.isNeedShootDevice = isNeedShootDevice;
            return this;
        }

        public boolean isNeedShootDevice() {
            return isNeedShootDevice;
        }

        private boolean isNeedShootTowerNo = false;

        public Builder setNeedShootTowerNo(boolean isNeedShootTowerNo) {
            this.isNeedShootTowerNo = isNeedShootTowerNo;
            return this;
        }

        public boolean isNeedShootTowerNo() {
            return isNeedShootTowerNo;
        }
    }

    //地势类型
    public interface TerrainType {
        //平地
        int Flat = 0;
        //陡坡
        int Steep_Uphill = 1;
        //下坡
        int Downhill = 2;
        //小坡
        int Small_Uphill = 3;
        int UnKnown = -1;
    }

}
