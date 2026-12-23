package com.fczw.aipatrol.autopilot.shudian.kuaixun.data;

import androidx.annotation.NonNull;

import dji.sdk.keyvalue.value.common.LocationCoordinate2D;

/**
 * 记录杆塔四面的拍摄点位及相关信息
 *
 * @author chengzhen
 */
public class KuaiXunTowerHeadAndSideLocation {

    /**
     * 拍摄位置朝向塔的机头角度
     */
    private double shotHead;
    /**
     * 拍摄位置的设定距离的拍摄位置的经纬度
     */
    private LocationCoordinate2D locationCoordinate2D;

    /**
     * 塔前侧的机头角度
     */
    private double forwardHead;

    /**
     * 塔后侧的机头角度
     */
    private double backwardHead;

    /**
     * 距离塔顶中心的距离
     */

    private double distanceTowerTopCenter;


    public double getShotHead() {
        return shotHead;
    }

    public void setShotHead(double shotHead) {
        this.shotHead = shotHead;
    }

    public LocationCoordinate2D getLocationCoordinate2D() {
        return locationCoordinate2D;
    }

    public void setLocationCoordinate2D(LocationCoordinate2D locationCoordinate2D) {
        this.locationCoordinate2D = locationCoordinate2D;
    }

    public double getForwardHead() {
        return forwardHead;
    }

    public void setForwardHead(double forwardHead) {
        this.forwardHead = forwardHead;
    }

    public double getBackwardHead() {
        return backwardHead;
    }

    public void setBackwardHead(double backwardHead) {
        this.backwardHead = backwardHead;
    }

    public KuaiXunTowerHeadAndSideLocation(double forwardHead, double backwardHead, double shotHead, LocationCoordinate2D locationCoordinate2D) {
        this.forwardHead = forwardHead;
        this.backwardHead = backwardHead;
        this.shotHead = shotHead;
        this.locationCoordinate2D = locationCoordinate2D;
    }

    public double getDistanceTowerTopCenter() {
        return distanceTowerTopCenter;
    }

    public void setDistanceTowerTopCenter(double distanceTowerTopCenter) {
        this.distanceTowerTopCenter = distanceTowerTopCenter;
    }

    @NonNull
    @Override
    public String toString() {
        return super.toString();
    }
}
