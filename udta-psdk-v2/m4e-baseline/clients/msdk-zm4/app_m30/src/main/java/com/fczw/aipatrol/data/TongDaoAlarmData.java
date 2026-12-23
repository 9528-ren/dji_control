package com.fczw.aipatrol.data;

import androidx.annotation.NonNull;

/**
 * 通道巡检存储警告信息和预览帧
 */

public class TongDaoAlarmData {

    //警告信息
    private String alarmMsg;

    private String previewPath;

    public void setAlarmMsg(String alarmMsg) {
        this.alarmMsg = alarmMsg;
    }


    public String getAlarmMsg() {
        return alarmMsg;
    }

    public String getPreviewPath() {
        return previewPath;
    }

    public void setPreviewPath(String previewPath) {
        this.previewPath = previewPath;
    }

    @NonNull
    @Override
    public String toString() {
        return "TongDaoAlarmData{" +
                "alarmMsg='" + alarmMsg + '\'' +
                ", previewPath='" + previewPath + '\'' +
                '}';
    }
}
