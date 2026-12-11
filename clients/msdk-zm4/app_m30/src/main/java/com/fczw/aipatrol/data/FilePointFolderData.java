package com.fczw.aipatrol.data;

import java.util.ArrayList;
import java.util.List;

public class FilePointFolderData {
    //航迹文件的线路名
    public String lineName;
    //航迹文件列表
    public List<FilePointData> dataList;

    public String getLineName() {
        return lineName;
    }

    public void setLineName(String lineName) {
        this.lineName = lineName;
    }

    public List<FilePointData> getDataList() {
        if (dataList == null) {
            dataList = new ArrayList<>();
        }
        return dataList;
    }

    public void setDataList(List<FilePointData> dataList) {
        this.dataList = dataList;
    }
}
