package com.airia.drone.payload.data;

public class PlReqExtractDaoxian {
    private String line_name;

    public PlReqExtractDaoxian() {
    }

    public static PlReqExtractDaoxian build(String line_name) {
        PlReqExtractDaoxian item = new PlReqExtractDaoxian();
        item.setLine_name(line_name);
        return item;
    }

    public String getLine_name() {
        return line_name;
    }

    public void setLine_name(String line_name) {
        this.line_name = line_name;
    }

    @Override
    public String toString() {
        return "PlReqExtractDaoxian{" +
                "line_name=" + line_name +
                '}';
    }
}
