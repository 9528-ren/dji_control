package com.fczw.aipatrol.data;

/**
 * @ClassName PhotoFolderTaskInfo
 * @Description 照片文件夹任务信息
 * @Author marydeng
 * @Date 2023/6/29 15:10
 * @Version 1.0
 */
public class PhotoFolderTaskInfo {
    private String taskName;

    //任务状态
    private int taskStatus = 1;

    private String taskNo;

    private int taskMode;

    public interface TaskStatus {
        int ALL = 0; //只做标志位使用
        int UNDOWNLOAD = 1;
        int DOWNLOADED = 2;
        int UPLOADED = 3;
    }

    public String getTaskName() {
        return taskName == null ? "" : taskName;
    }

    public void setTaskName(String taskName) {
        this.taskName = taskName == null ? "" : taskName;
    }

    public int getTaskStatus() {
        return taskStatus;
    }

    public void setTaskStatus(int taskStatus) {
        this.taskStatus = taskStatus;
    }

    public String getTaskNo() {
        return taskNo == null ? "" : taskNo;
    }

    public void setTaskNo(String taskNo) {
        this.taskNo = taskNo == null ? "" : taskNo;
    }

    public int getTaskMode() {
        return taskMode;
    }

    public void setTaskMode(int taskMode) {
        this.taskMode = taskMode;
    }
}
