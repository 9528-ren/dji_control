package com.fczw.aipatrol.autopilot.peiwang.wp.data;

import java.util.Arrays;

public class WpInfo {
    private String fileName;
    private String filePath;
    private double pos[];

    public WpInfo() {}

    public String getFileName() {
        return fileName;
    }   

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getFilePath() {
        return filePath;
    }

    public double[] getPos() {
        return pos;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public void setPos(double[] pos) {
        this.pos = pos;
    }

    @Override
    public String toString() {
        return "WpInfo [fileName=" + fileName + ", filePath=" + filePath + ", pos=" + Arrays.toString(pos) + "]";
    }
}
