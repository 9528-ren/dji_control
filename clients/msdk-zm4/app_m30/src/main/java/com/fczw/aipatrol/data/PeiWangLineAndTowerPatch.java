package com.fczw.aipatrol.data;

public class PeiWangLineAndTowerPatch {
    public String towerName;
    public String lineName;
    public boolean increaseTowerNo;
    public boolean enable = true;
    public TowerPointData currentTowerPointData = null;

    public PeiWangLineAndTowerPatch(String lineName, String towerName, boolean increaseTowerNo) {
        this.lineName = lineName;
        this.towerName = towerName;
        this.increaseTowerNo = increaseTowerNo;
    }
}
