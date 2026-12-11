package com.fczw.aipatrol.autopilot.shudian.jijian.data;

import dji.sdk.keyvalue.value.common.LocationCoordinate2D;

/**
 * 记录杆塔四面的拍摄点位及相关信息
 *
 * @author chengzhen
 */
public class JiJianTowerSideLocationAndHead {

    /**
     * 拍摄位置朝向塔的机头角度
     */
    private double head;
    /**
     * 杆塔四面的设定距离的拍摄位置的经纬度
     */
    private LocationCoordinate2D locationCoordinate2D;

    /**
     * 拍摄面的东西南北方位
     */
    private String sideTag;

    /**
     * 距离塔顶中心的距离
     */
    private double distanceToTowerTopCenter;

    public double getHead() {
        return head;
    }

    public void setHead(double head) {
        this.head = head;
    }

    public LocationCoordinate2D getLocationCoordinate2D() {
        return locationCoordinate2D;
    }

    public void setLocationCoordinate2D(LocationCoordinate2D locationCoordinate2D) {
        this.locationCoordinate2D = locationCoordinate2D;
    }

    public String getSideTag() {
        return sideTag;
    }

    public void setSideTag(String sideTag) {
        this.sideTag = sideTag;
    }

    public double getDistanceToTowerTopCenter() {
        return distanceToTowerTopCenter;
    }

    public void setDistanceToTowerTopCenter(double distanceToTowerTopCenter) {
        this.distanceToTowerTopCenter = distanceToTowerTopCenter;
    }

    public JiJianTowerSideLocationAndHead(String sideTag, double head, double distanceToTowerTopCenter, LocationCoordinate2D locationCoordinate2D) {
        this.sideTag = sideTag;
        this.head = head;
        this.distanceToTowerTopCenter = distanceToTowerTopCenter;
        this.locationCoordinate2D = locationCoordinate2D;
    }

    @Override
    public String toString() {
        return "TowerSideLocationAndHead{" +
                "head=" + head +
                ", locationCoordinate2D=" + locationCoordinate2D +
                ", sideTag='" + sideTag + '\'' +
                '}';
    }
}
