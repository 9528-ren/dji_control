package com.airia.drone.payload.data;

public class PlReqDaoxianInfoDetect {
    private int detect;
    private int cloud_num;
    
    public PlReqDaoxianInfoDetect() {}

    public static PlReqDaoxianInfoDetect build(int detect, int cloud_num) {
        PlReqDaoxianInfoDetect item = new PlReqDaoxianInfoDetect();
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
        return "PlReqDaoxianInfoDetect{" +
                "detect=" + detect +
                ", cloud_num=" + cloud_num +
                '}';
    }
}
