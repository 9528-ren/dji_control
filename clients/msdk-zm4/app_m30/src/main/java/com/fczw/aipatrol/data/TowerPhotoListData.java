package com.fczw.aipatrol.data;

import java.util.ArrayList;
import java.util.List;

/**
 * @ClassName TowerPhotoListData
 * @Description 杆塔中的照片数据
 * @Author marydeng
 * @Date 2023/7/5 20:14
 * @Version 1.0
 */
public class TowerPhotoListData {
    private String lineName;
    private String towerName;
    private List<String> photoList;
    private String photoTime;

    public String getLineName() {
        return lineName == null ? "" : lineName;
    }

    public void setLineName(String lineName) {
        this.lineName = lineName == null ? "" : lineName;
    }

    public String getTowerName() {
        return towerName == null ? "" : towerName;
    }

    public void setTowerName(String towerName) {
        this.towerName = towerName == null ? "" : towerName;
    }

    public List<String> getPhotoList() {
        if (photoList == null) {
            return new ArrayList<>();
        }
        return photoList;
    }

    public void setPhotoList(List<String> photoList) {
        this.photoList = photoList;
    }

    public String getPhotoTime() {
        return photoTime;
    }

    public void setPhotoTime(String photoTime) {
        this.photoTime = photoTime;
    }
}
