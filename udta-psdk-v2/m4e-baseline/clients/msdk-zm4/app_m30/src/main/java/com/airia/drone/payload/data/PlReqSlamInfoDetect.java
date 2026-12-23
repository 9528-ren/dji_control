package com.airia.drone.payload.data;

public class PlReqSlamInfoDetect {
    public static final int ABORT_TYPE_NORMAL = 0;
    public static final int ABORT_TYPE_USER = 1;

    /**
     * 通道建模
     */
    public static final int FLY_TYPE_NORMAL = 0;
    /**
     * 杆塔左侧建模
     */
    public static final int FLY_TYPE_LEFT = 1;
    /**
     * 杆塔右侧建模
     */
    public static final int FLY_TYPE_RIGHT = 2;

    public static final int FAKE_SLAM_TRUE = 1;
    public static final int FAKE_SLAM_FALSE = 0;

    private int status;
    private String line_name;
    private Integer fake_slam;
    private Integer abort_type;
    private Integer fly_type;

    public PlReqSlamInfoDetect() {
    }

    public static PlReqSlamInfoDetect buildOpenInfo(String line_name, Integer fly_type, Integer fake_slam) {
        PlReqSlamInfoDetect item = new PlReqSlamInfoDetect();
        item.setStatus(1);
        item.setLine_name(line_name);
        item.setAbort_type(null);
        item.setFly_type(fly_type);
        item.setFake_slam(fake_slam);
        return item;
    }

    public static PlReqSlamInfoDetect buildCloseInfo(Integer abort_type) {
        PlReqSlamInfoDetect item = new PlReqSlamInfoDetect();
        item.setStatus(0);
        item.setLine_name(null);
        item.setAbort_type(abort_type);
        item.setFly_type(null);
        item.setFake_slam(null);
        return item;
    }

    public void setStatus(int status) {
        this.status = status;
    }

    public int getStatus() {
        return status;
    }

    public void setLine_name(String line_name) {
        this.line_name = line_name;
    }

    public String getLine_name() {
        return line_name;
    }

    public void setFake_slam(Integer fake_slam) {
        this.fake_slam = fake_slam;
    }

    public Integer getFake_slam() {
        return fake_slam;
    }

    public void setAbort_type(Integer abort_type) {
        this.abort_type = abort_type;
    }

    public Integer getAbort_type() {
        return abort_type;
    }

    public Integer getFly_type() {
        return fly_type;
    }

    public void setFly_type(Integer fly_type) {
        this.fly_type = fly_type;
    }

    @Override
    public String toString() {
        return "PlReqSlamInfoDetect{" +
                "status=" + status +
                ", line_name=" + line_name +
                ", fake_slam=" + fake_slam +
                ", abort_type=" + abort_type +
                ", fly_type=" + fly_type +
                '}';
    }
}
