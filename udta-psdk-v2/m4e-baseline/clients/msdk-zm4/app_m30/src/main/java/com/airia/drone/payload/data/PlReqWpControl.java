package com.airia.drone.payload.data;

public class PlReqWpControl {
    // 0：结束航线任务；1：开始航线任务；2：暂停任务；3：航线恢复
    public static final int CMD_STOP_MISSION = 0;
    public static final int CMD_START_MISSION = 1;
    public static final int CMD_PAUSE_MISSION = 2;
    public static final int CMD_RESUME_MISSION = 3;

    private Integer status;

    public PlReqWpControl() {}

    public static PlReqWpControl build(int status) {
        PlReqWpControl item = new PlReqWpControl();
        item.status = status;
        return item;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    @Override
    public String toString() {
        return "PlReqWpControl{" +
                "status=" + status +
                '}';
    }
}
