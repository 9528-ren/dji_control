package com.airia.drone.payload.data;

public class PlRespChannelInfo {
    // {"angle":4.079741e-317,"slop":0.04089648995781232,"taskname":""}
    private String taskname;
    private Float angle;
    private Float slop;

    public PlRespChannelInfo() {}

    public String getTaskname() {
        return taskname;
    }

    public void setTaskname(String taskname) {
        this.taskname = taskname;
    }

    public Float getAngle() {
        return angle;
    }

    public void setAngle(Float angle) {
        this.angle = angle;
    }

    public Float getSlop() {
        return slop;
    }

    public void setSlop(Float slop) {
        this.slop = slop;
    }

    @Override
    public String toString() {
        return "PlRespChannelInfo{" +
                "taskname='" + taskname + '\'' +
                ", angle=" + angle +
                ", slop=" + slop +
                '}';
    }
}
