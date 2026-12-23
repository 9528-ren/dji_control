package com.airia.drone.payload.data;

public class PlReqObsInfoDetect {
    private int status;
    
    public PlReqObsInfoDetect() {}

    public static PlReqObsInfoDetect build(int status) {
        PlReqObsInfoDetect item = new PlReqObsInfoDetect();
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
        return "PlReqObsInfoDetect{" +
                "status=" + status +
                '}';
    }
}
