package com.fczw.aipatrol.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 *  线路与杆塔信息类，用于保存previewMediaFolder下的照片属于哪条线路与哪个杆塔
 */

public class LineTowerPhotoInfo {

    //线路名称
    private String lineName;

    //杆塔信息
    private List<String> towerIds = new ArrayList<>();

    //杆塔与照片信息对应map
    private Map<String, List<String>> towerPreviewMap = new HashMap<>();

    public Map<String, List<String>> getTowerPreviewMap() {
        return towerPreviewMap;
    }

    public void setTowerPreviewMap(Map<String, List<String>> towerPreviewMap) {
        this.towerPreviewMap = towerPreviewMap;
    }

    public void setLineName(String lineName) {
        this.lineName = lineName;
    }

    public void setTowerIds(List<String> towerIds) {
        this.towerIds = towerIds;
    }

    public String getLineName() {
        return lineName;
    }

    public List<String> getTowerIds() {
        return towerIds;
    }
}
