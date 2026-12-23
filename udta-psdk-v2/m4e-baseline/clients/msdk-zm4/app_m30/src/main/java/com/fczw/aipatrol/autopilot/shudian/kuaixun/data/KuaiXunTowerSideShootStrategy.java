package com.fczw.aipatrol.autopilot.shudian.kuaixun.data;

import androidx.annotation.NonNull;

import com.airia.drone.core.AiriaAircraft;
import com.fczw.aipatrol.autopilot.TowerType;

/**
 * @author chengzhen
 */
public class KuaiXunTowerSideShootStrategy {

    /**
     * 与塔中心点的水平距离
     */
    public double horizontalDistanceToTowerCenter;

    /**
     * 拍摄塔身时的云台俯仰角
     */
    public double gimbalPitchForTaShen;

    /**
     * 拍摄塔基时的云台俯仰角
     */
    public double gimbalPitchForTaJi;

    //-1 不拍，0 拍右侧，1 拍左侧
    public int shootSide = -1;

    /**
     * 当前杆塔类型
     */
    public TowerType towerType;

    //塔基的变焦倍数
    public double pedestalZoomRatios;

    //起始塔终端塔类型，起始塔1，终端塔2，中间塔3
    public int towerLocationType = -1;

    public KuaiXunTowerSideShootStrategy() {
    }

    public static KuaiXunTowerSideShootStrategy buildDef() {
        return getKuaiXunTowerSideShootStrategy(10, 2, -35, AiriaAircraft.isMavic3_Enterprice() ? -66 : -70, -1, TowerType.zhi_xian_jiao_gang_ta, -1);
    }

    public static KuaiXunTowerSideShootStrategy getKuaiXunTowerSideShootStrategy(double horizontalDistanceToTowerCenter, double pedestalZoomRatios, double gimbalPitchForTaShen, double gimbalPitchForTaJi, int shootSide, TowerType towerType, int towerLocationType) {
        KuaiXunTowerSideShootStrategy kuaiXunTowerSideShootStrategy = new KuaiXunTowerSideShootStrategy();
        kuaiXunTowerSideShootStrategy.horizontalDistanceToTowerCenter = horizontalDistanceToTowerCenter;
        kuaiXunTowerSideShootStrategy.pedestalZoomRatios = pedestalZoomRatios;
        kuaiXunTowerSideShootStrategy.gimbalPitchForTaShen = gimbalPitchForTaShen;
        kuaiXunTowerSideShootStrategy.gimbalPitchForTaJi = gimbalPitchForTaJi;
        kuaiXunTowerSideShootStrategy.shootSide = shootSide;
        kuaiXunTowerSideShootStrategy.towerType = towerType;
        kuaiXunTowerSideShootStrategy.towerLocationType = towerLocationType;
        return kuaiXunTowerSideShootStrategy;
    }

    @NonNull
    @Override
    public String toString() {
        return "KuaiXunTowerSideShootStrategy{" +
                "horizontalDistanceToTowerCenter=" + horizontalDistanceToTowerCenter +
                ", gimbalPitchForTaShen=" + gimbalPitchForTaShen +
                ", gimbalPitchForTaJi=" + gimbalPitchForTaJi +
                ", shootSide=" + shootSide +
                ", pedestalZoomRatios=" + pedestalZoomRatios +
                '}';
    }
}
