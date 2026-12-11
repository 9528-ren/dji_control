package com.fczw.aipatrol.data;

public class TaskTowerDataInfo {
    public String towerNO;
    public int expectCount;
    public int actualCount;
    public boolean finished;

    public TaskTowerDataInfo() {
    }

    public TaskTowerDataInfo(String towerNO, int expectCount,
                             int actualCount, boolean finished) {
        this.towerNO = towerNO;
        this.expectCount = expectCount;
        this.actualCount = actualCount;
        this.finished = finished;
    }
}
