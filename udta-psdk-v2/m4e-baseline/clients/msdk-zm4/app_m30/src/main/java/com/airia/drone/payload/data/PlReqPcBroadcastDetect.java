package com.airia.drone.payload.data;

public class PlReqPcBroadcastDetect {
    private int status;

    public PlReqPcBroadcastDetect() {}

    public static PlReqPcBroadcastDetect build(int status) {
        PlReqPcBroadcastDetect item = new PlReqPcBroadcastDetect();
        item.setStatus(status);
        return item;
    }

    public int getStatus() {
        return status;
    }

    public void setStatus(int status) {
        this.status = status;
    }

    @Override
    public String toString() {
        return "PlReqPcBroadcastDetect{" +
                "status=" + status +
                '}';
    }
}
