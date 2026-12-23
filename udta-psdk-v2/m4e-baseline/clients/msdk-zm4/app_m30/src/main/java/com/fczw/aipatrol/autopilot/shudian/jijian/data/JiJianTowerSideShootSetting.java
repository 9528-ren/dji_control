package com.fczw.aipatrol.autopilot.shudian.jijian.data;

/**
 * @author chengzhen
 */
public class JiJianTowerSideShootSetting {

    /**
     * 与塔的水平距离
     */
    public double horizontalDistanceToTowerCenter;

    //上、中、下、关键点位各部分的覆盖拍照变焦倍数
    public double topZoomRatios, middleZoomRatios, bottomZoomRatios, keypointZoomRatios;

    public JiJianTowerSideShootSetting(double horizontalDistanceToTowerCenter, double topZoomRatios,
                                       double middleZoomRatios, double bottomZoomRatios, double keypointZoomRatios) {
        this.horizontalDistanceToTowerCenter = horizontalDistanceToTowerCenter;
        this.topZoomRatios = topZoomRatios;
        this.middleZoomRatios = middleZoomRatios;
        this.bottomZoomRatios = bottomZoomRatios;
        this.keypointZoomRatios = keypointZoomRatios;
    }
}
