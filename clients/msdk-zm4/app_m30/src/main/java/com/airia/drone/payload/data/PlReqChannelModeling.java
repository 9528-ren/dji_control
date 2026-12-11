package com.airia.drone.payload.data;

import com.airia.drone.payload.util.PlUtil;

public class PlReqChannelModeling {
    // 1-通道重建开始命令
    // 2-通道重建结束命令
    public static final int CMD_REACH_START_POINT = 1;
    public static final int CMD_REACH_END_POINT = 2;

    public static final int FLY_DIRECTION_FORWARD = 1;
    public static final int FLY_DIRECTION_BACKWARD = 2;
    public static final int FLY_DIRECTION_LEFT = 3;
    public static final int FLY_DIRECTION_RIGHT = 4;

    // 任务名，作为后面生成树障报告的唯一标识
    private String taskname;
    private int cmd;
    private int direction;
    private double lat1;
    private double lon1;
    private double alt1;
    private double lat2;
    private double lon2;
    private double alt2;
    //private double towerHeight;

    public PlReqChannelModeling() {}

    public static PlReqChannelModeling build(String taskname, int cmd) {
        return build(taskname, cmd, -1);
    }

    public static PlReqChannelModeling build(String taskname, int cmd, int direction) {
        PlReqChannelModeling item = new PlReqChannelModeling();
        item.setTaskname(taskname);
        item.setCmd(cmd);
        item.setDirection(direction);
        item.setExtra(0, 0, 0, 0, 0, 0, 0);
        return item;
    }

    public void setExtra(double lat1, double lon1, double alt1, double lat2, double lon2, double alt2, double towerHeight) {
        setLat1(lat1);
        setLon1(lon1);
        setAlt1(alt1);
        setLat2(lat2);
        setLon2(lon2);
        setAlt2(alt2);

        //this.towerHeight = towerHeight;
    }

    public double getLat1() {
        return lat1;
    }

    public void setLat1(double lat1) {
        this.lat1 = PlUtil.keepXiaoshuLength(lat1, 6);
    }

    public double getLon1() {
        return lon1;
    }

    public void setLon1(double lon1) {
        this.lon1 = PlUtil.keepXiaoshuLength(lon1, 6);
    }

    public double getAlt1() {
        return alt1;
    }

    public void setAlt1(double alt1) {
        this.alt1 = PlUtil.keepXiaoshuLength(alt1, 2);
    }

    public double getLat2() {
        return lat2;
    }

    public void setLat2(double lat2) {
        this.lat2 = PlUtil.keepXiaoshuLength(lat2, 6);
    }

    public double getLon2() {
        return lon2;
    }

    public void setLon2(double lon2) {
        this.lon2 = PlUtil.keepXiaoshuLength(lon2, 6);
    }

    public double getAlt2() {
        return alt2;
    }

    public void setAlt2(double alt2) {
        this.alt2 = PlUtil.keepXiaoshuLength(alt2, 2);
    }

    /*public void setTowerHeight(double towerHeight) {
        this.towerHeight = towerHeight;
    }

    public double getTowerHeight() {
        return towerHeight;
    }*/

    public String getTaskname() {
        return taskname;
    }

    public void setTaskname(String taskname) {
        this.taskname = taskname;
    }

    public int getCmd() {
        return cmd;
    }

    public void setCmd(int cmd) {
        this.cmd = cmd;
    }

    public int getDirection() {
        return direction;
    }

    public void setDirection(int direction) {
        this.direction = direction;
    }

    @Override
    public String toString() {
        return "PlChannelModeling{" +
                "taskname='" + taskname + '\'' +
                ", cmd=" + cmd +
                ", direction=" + direction +
                ", lat1=" + lat1 +
                ", lon1=" + lon1 +
                ", alt1=" + alt1 +
                ", lat2=" + lat2 +
                ", lon2=" + lon2 +
                ", alt2=" + alt2 +
                //", towerHeight=" + towerHeight +
                '}';
    }
}
