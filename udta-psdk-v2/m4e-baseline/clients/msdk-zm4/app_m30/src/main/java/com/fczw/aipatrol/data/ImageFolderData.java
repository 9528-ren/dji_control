package com.fczw.aipatrol.data;


import com.tencent.mars.xlog.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * @author chengzhen
 */
public class ImageFolderData {
    public String folderName;
    public String lineTowerName;


    private String taskName;
    //任务状态
    private int taskStatus = 1;

    private String taskNo;

    private int taskMode;

    public String getTaskNo() {
        return taskNo == null ? "" : taskNo;
    }

    public void setTaskNo(String taskNo) {
        this.taskNo = taskNo == null ? "" : taskNo;
    }

    public int getTaskStatus() {
        return taskStatus;
    }

    public void setTaskStatus(int taskStatus) {
        this.taskStatus = taskStatus;
    }

    public String getTaskName() {
        return taskName == null ? "" : taskName;
    }

    public void setTaskName(String taskName) {
        this.taskName = taskName == null ? "" : taskName;
    }

    public int getTaskMode() {
        return taskMode;
    }

    public void setTaskMode(int taskMode) {
        this.taskMode = taskMode;
    }

    public ImageFolderData(String folderName, File[] fileList) {
        this.folderName = folderName;
        this.fileList = fileList;
        if (fileList != null && fileList.length > 0) {
            chooseArray = new boolean[fileList.length];
            Arrays.fill(chooseArray, false);
        }
    }

    public int returnTotalCount() {
        return fileList == null ? 0 : fileList.length;
    }

    public int getChooseCount() {
        int count = 0;
        if (chooseArray == null || chooseArray.length == 0) {
            return count;
        }
        for (boolean b : chooseArray) {
            if (b) {
                count++;
            }
        }
        return count;
    }

    public List<String> originalFilePath = new ArrayList<>();

    public File[] fileList;
    public boolean[] chooseArray;

    public String getFolderName() {
        return folderName;
    }

    public void setFolderName(String folderName) {
        this.folderName = folderName;
    }

    public File[] getFileList() {
        return fileList;
    }

    public void setFileList(File[] fileList) {
        this.fileList = fileList;
    }

    public boolean[] getChooseArray() {
        return chooseArray;
    }

    public void setChooseArray(boolean[] chooseArray) {
        this.chooseArray = chooseArray;
    }


    public boolean[] getFileListChosenArray() {
        return chooseArray;
    }

    public boolean isAllSelect() {
        if (chooseArray == null || chooseArray.length == 0) {
            return false;
        }
        for (boolean b : chooseArray) {
            if (!b) {
                return false;
            }
        }
        return true;
    }

    public boolean isNoneSelect() {
        if (chooseArray == null || chooseArray.length == 0) {
            return true;
        }
        for (boolean b : chooseArray) {
            if (b) {
                return false;
            }
        }
        return true;
    }

    public void selectAll(boolean isSelected) {
        if (chooseArray == null || chooseArray.length == 0) {
            return;
        }
        for (int i = 0; i < chooseArray.length; i++) {
            chooseArray[i] = isSelected;
        }
    }

    public List<File> getSelectedFiles() {
        if (fileList == null || fileList.length == 0) {
            return null;
        }
        List<File> files = new ArrayList<>();
        for (int i = 0; i < fileList.length; i++) {
            if (i < chooseArray.length) {
                if (chooseArray[i]) {
                    files.add(fileList[i]);
                }
            }
        }
        return files;
    }

    public void select(int index, boolean isSelect) {
        Log.i("photo_pick", (isSelect ? "选中了" : "取消选中") + folderName + "下的第" + (index + 1) + "张照片");
        if (chooseArray != null && index < chooseArray.length && index > -1) {
            chooseArray[index] = isSelect;
        }
    }

    @Override
    public String toString() {
        return "ImageFolderData{" +
                "folderName='" + folderName + '\'' +
                ", lineTowerName='" + lineTowerName + '\'' +
                ", taskName='" + taskName + '\'' +
                ", taskStatus=" + taskStatus +
                ", taskNo='" + taskNo + '\'' +
                ", originalFilePath=" + originalFilePath +
                ", fileList=" + Arrays.toString(fileList) +
                ", chooseArray=" + Arrays.toString(chooseArray) +
                '}';
    }

    public List<String> getOriginalFilePath() {
        return originalFilePath;
    }

    public void setOriginalFilePath(List<String> originalFilePath) {
        this.originalFilePath = originalFilePath;
    }
}
