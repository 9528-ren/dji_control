package com.airia.drone.payload.data;

public class PlReqBagControlInfo {
    private int status;
    private String line_name;
    
    public PlReqBagControlInfo() {}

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
    
    @Override
    public String toString() {
        return "PlReqBagControlInfo{" +
                "status=" + status +
                ", line_name=" + line_name +
                '}';
    }
}
