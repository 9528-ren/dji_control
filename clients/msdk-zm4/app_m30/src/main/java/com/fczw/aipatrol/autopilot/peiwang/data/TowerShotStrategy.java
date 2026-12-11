package com.fczw.aipatrol.autopilot.peiwang.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TowerShotStrategy {

    public static TowerShotStrategy get6pTowerShotStrategy(String towerName, String lineName, int towerSideShotCount, boolean jump, boolean flyDown, boolean shootRight, boolean shootFront,
                                                           boolean shootLeft, boolean shootBack, boolean shootBianYaQi, boolean shootTowerNo, boolean shootNextTower, int nextTowerPitch,
                                                           int[] attribute_types, int towerType, int flyDirection, List<String> wpFilePathList, String nextTowerName) {
        TowerShotStrategy towerShotStrategy = new TowerShotStrategy();
        towerShotStrategy.towerName = towerName;
        towerShotStrategy.lineName = lineName;
        towerShotStrategy.towerSideShotCount = towerSideShotCount;
        towerShotStrategy.jump = jump;
        towerShotStrategy.flyDown = flyDown;
        towerShotStrategy.shootRight = shootRight;
        towerShotStrategy.shootFront = shootFront;
        towerShotStrategy.shootLeft = shootLeft;
        towerShotStrategy.shootBack = shootBack;
        towerShotStrategy.shootNextTower = shootNextTower;
        towerShotStrategy.shootBianYaQi = shootBianYaQi;
        towerShotStrategy.shootTowerNo = shootTowerNo;
        towerShotStrategy.nextTowerPitch = nextTowerPitch;
        towerShotStrategy.attribute_types = attribute_types;
        towerShotStrategy.towerType = towerType;
        towerShotStrategy.flyDirection = flyDirection;
        towerShotStrategy.wpFilePathList = wpFilePathList;
        towerShotStrategy.nextTowerName = nextTowerName;
        return towerShotStrategy;
    }


    public static TowerShotStrategy get7PTowerShotStrategy(String towerName, String lineName, int towerSideShotCount, boolean jump, boolean flyDown, boolean shootHead, boolean shootPanorama,
                                                           boolean shootLeftFront, boolean shootRightBack, boolean shootLeftMiddle, boolean shootRightMiddle, boolean shootRightFront, boolean shootLeftBack,
                                                           int[] attribute_types, int towerType, double shootKeypointDownDistance, int shootKeypointPitch,
                                                           boolean shootBianYaQi, boolean shootTowerNo, int shootFlyDownKeyPointType, String nextTowerName) {
        TowerShotStrategy towerShotStrategy = new TowerShotStrategy();
        towerShotStrategy.towerName = towerName;
        towerShotStrategy.lineName = lineName;
        towerShotStrategy.towerSideShotCount = towerSideShotCount;
        towerShotStrategy.jump = jump;
        towerShotStrategy.flyDown = flyDown;
        towerShotStrategy.shootHead = shootHead;
        towerShotStrategy.shootPanorama = shootPanorama;
        towerShotStrategy.shootLeftFront = shootLeftFront;
        towerShotStrategy.shootRightBack = shootRightBack;
        towerShotStrategy.shootRightFront = shootRightFront;
        towerShotStrategy.shootLeftBack = shootLeftBack;
        towerShotStrategy.shootLeftMiddle = shootLeftMiddle;
        towerShotStrategy.shootRightMiddle = shootRightMiddle;
        towerShotStrategy.attribute_types = attribute_types;
        towerShotStrategy.towerType = towerType;
        towerShotStrategy.shootKeypointDownDistance = shootKeypointDownDistance;
        towerShotStrategy.shootKeypointPitch = shootKeypointPitch;
        towerShotStrategy.shootBianYaQi = shootBianYaQi;
        towerShotStrategy.shootTowerNo = shootTowerNo;
        towerShotStrategy.shootFlyDownKeyPointType = shootFlyDownKeyPointType;
        towerShotStrategy.nextTowerName = nextTowerName;
        return towerShotStrategy;
    }

    private TowerShotStrategy() {
    }


    public boolean needShotSurround() {
        return shootRight || shootLeft || shootBack || shootFront || shootNextTower;
    }

    public String towerName = "#001";
    public String lineName = "10kV测试线";
    public int towerSideShotCount = 1;
    public boolean jump = false;
    public boolean flyDown = true;
    public boolean shootRight = true;
    public boolean shootBianYaQi = false;
    public boolean shootTowerNo = false;
    public boolean shootFront = true;
    public boolean shootLeft = true;
    public boolean shootBack = true;
    public boolean shootNextTower = true;
    public int nextTowerPitch = -27;
    public String nextTowerName = "#002";
    public boolean shootHead = true;
    public boolean shootPanorama = true;
    public boolean shootLeftFront = true;
    public boolean shootRightBack = true;
    public boolean shootRightFront = false;
    public boolean shootLeftBack = false;
    public boolean shootLeftMiddle = false;
    public boolean shootRightMiddle = false;

    //0:默认，1：起始塔，2：终端塔，3：支出塔，4：交跨塔，5：台区塔
    public int[] attribute_types;

    //杆塔类型：1 直线 2 耐张 3 转角
    public int towerType = 0;

    //侧边拍照时下降的高度
    public double shootKeypointDownDistance = 3;

    //侧边拍摄绝缘子时的云台俯仰角
    public int shootKeypointPitch = -15;

    //七点位时下降拍绝缘子和通道: 2:确认后下降拍照;1:直接下降;0:不下降
    public int shootFlyDownKeyPointType = 2;

    //塔号牌拍摄配置 start
    //塔号牌在右侧
    public boolean isTowerNoRight;

    //下降拍塔号牌高度
    public double downHeightForNo;

    //拍塔号牌云台角度
    public float gambalPitchForNo;
    //拍塔号牌侧边距离
    public double noSideDistance;

    //拍哪边
    public int[] noShootSide;

    //1:策略一，变焦找塔号牌，没找到提示手动补拍  2：策略二 ，下降拍塔号牌
    public int noStrategy;
    //塔号牌拍摄配置 end

    public int flyDirection;

    public List<String> wpFilePathList = new ArrayList<>();


    @Override
    public String toString() {
        return "TowerShotStrategy{" +
                "towerName='" + towerName + '\'' +
                ", lineName='" + lineName + '\'' +
                "channelTowerName='" + nextTowerName + '\'' +
                ", towerSideShotCount=" + towerSideShotCount +
                ", jump=" + jump +
                ", flyDown=" + flyDown +
                ", shootRight=" + shootRight +
                ", shootBianYaQi=" + shootBianYaQi +
                ", shootTowerNo=" + shootTowerNo +
                ", shootFront=" + shootFront +
                ", shootLeft=" + shootLeft +
                ", shootBack=" + shootBack +
                ", shootNextTower=" + shootNextTower +
                ", nextTowerPitch=" + nextTowerPitch +
                ", shootLeftFront=" + shootLeftFront +
                ", shootRightBack=" + shootRightBack +
                ", shootRightFront=" + shootRightFront +
                ", shootLeftBack=" + shootLeftBack +
                ", attribute_types=" + Arrays.toString(attribute_types) +
                ", towerType=" + towerType +
                ", shootKeypointDownDistance=" + shootKeypointDownDistance +
                ", shootKeypointPitch=" + shootKeypointPitch +
                ", shootFlyDownKeyPointType=" + shootFlyDownKeyPointType +
                ", isTowerNoRight=" + isTowerNoRight +
                ", deviceGimbalPitch=" + deviceGimbalPitch +
                ", downHeightForNo=" + downHeightForNo +
                ", gambalPitchForNo=" + gambalPitchForNo +
                ", noSideDistance=" + noSideDistance +
                ", noShootSide=" + Arrays.toString(noShootSide) +
                ", noStrategy=" + noStrategy +
                ", flyDirection=" + flyDirection +
                ", wpFilePathList=" + wpFilePathList +
                '}';
    }

    public float deviceGimbalPitch = -30f;

    public void setDeviceGimbalPitch(float deviceGimbalPitch) {
        this.deviceGimbalPitch = deviceGimbalPitch;
    }
}
