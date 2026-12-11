package com.airia.drone.ui.directflight.data.flightmodel;

import com.fczw.aipatrol.data.FilePointData;

public class ThirdFlightModel {
    private boolean isCheck;
    private FilePointData filePointData;

    public boolean isCheck() {
        return isCheck;
    }

    public void setCheck(boolean check) {
        isCheck = check;
    }

    public FilePointData getFilePointData() {
        return filePointData;
    }

    public void setFilePointData(FilePointData filePointData) {
        this.filePointData = filePointData;
    }

    public ThirdFlightModel() {

    }

    public ThirdFlightModel(boolean isCheck, FilePointData filePointData) {
        this.isCheck = isCheck;
        this.filePointData = filePointData;
    }

    @Override
    public String toString() {
        return "ThirdFlightModel{" +
                "isCheck=" + isCheck +
                ", filePointData=" + filePointData +
                '}';
    }
}
