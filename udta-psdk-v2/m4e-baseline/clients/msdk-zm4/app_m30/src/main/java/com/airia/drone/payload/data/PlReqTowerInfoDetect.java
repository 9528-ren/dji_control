package com.airia.drone.payload.data;

public class PlReqTowerInfoDetect {
    private int detect;
    private int cloud_num;
    
    public PlReqTowerInfoDetect() {}

    public static PlReqTowerInfoDetect build(int detect, int cloud_num) {
        PlReqTowerInfoDetect item = new PlReqTowerInfoDetect();
        item.setDetect(detect);
        item.setCloud_num(cloud_num);
        return item;
    }

    public int getDetect() {
        return detect;
    }

    public void setDetect(int detect) {
        this.detect = detect;
    }

    public int getCloud_num() {
        return cloud_num;
    }

    public void setCloud_num(int cloud_num) {
        this.cloud_num = cloud_num;
    }

    @Override
    public String toString() {
        return "PlReqTowerInfoDetect{" +
                "detect=" + detect +
                ", cloud_num=" + cloud_num +
                '}';
    }
}
