package com.airia.drone.payload.data;

public class PlReqPayloadControlInfo {
    private int type;
    private String line_name;

    public PlReqPayloadControlInfo() {
    }

    public int getType() {
        return type;
    }

    public void setType(int type) {
        this.type = type;
    }

    public void setLine_name(String line_name) {
        this.line_name = line_name;
    }

    public String getLine_name() {
        return line_name;
    }

    @Override
    public String toString() {
        return "PlReqPayloadControlInfo{" +
                "type=" + type +
                ", line_name=" + line_name +
                '}';
    }
}
