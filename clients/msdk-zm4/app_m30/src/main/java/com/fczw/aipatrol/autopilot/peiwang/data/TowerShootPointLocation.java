package com.fczw.aipatrol.autopilot.peiwang.data;


import dji.sdk.keyvalue.value.common.LocationCoordinate2D;

public class TowerShootPointLocation {
    //拍摄点位位置
    public LocationCoordinate2D shootPointLocation;
    //拍摄绝缘子的机头角度
    public double shootTowerYaw;
    //飞向拍摄点位的机头角度
    public double headToPosition;
    //距拍摄点位的距离
    public double moveDistanceInMeters;

    public static TowerShootPointLocation getTowerShootPointLocation(LocationCoordinate2D shootPointLocation, double shootTowerYaw, double headToPosition, double moveDistanceInMeters) {
        TowerShootPointLocation towerShootPointLocation = new TowerShootPointLocation();
        towerShootPointLocation.shootPointLocation = shootPointLocation;
        towerShootPointLocation.shootTowerYaw = shootTowerYaw;
        towerShootPointLocation.headToPosition = headToPosition;
        towerShootPointLocation.moveDistanceInMeters = moveDistanceInMeters;
        return towerShootPointLocation;
    }

    @Override
    public String toString() {
        return "TowerShootPointLocation{" +
                "shootPointLocation=" + shootPointLocation +
                ", shootTowerYaw=" + shootTowerYaw +
                ", headToPosition=" + headToPosition +
                ", moveDistanceInMeters=" + moveDistanceInMeters +
                '}';
    }
}
