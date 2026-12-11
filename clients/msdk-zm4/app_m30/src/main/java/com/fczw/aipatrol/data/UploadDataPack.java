package com.fczw.aipatrol.data;

public class UploadDataPack {
    public String mediaName;
    public String mediaFolderPath;
    public TaskDataBean taskDataBean;

    public UploadDataPack(String mediaName, String mediaFolderPath, TaskDataBean taskDataBean) {
        this.mediaName = mediaName;
        this.mediaFolderPath = mediaFolderPath;
        this.taskDataBean = taskDataBean;
    }
}
