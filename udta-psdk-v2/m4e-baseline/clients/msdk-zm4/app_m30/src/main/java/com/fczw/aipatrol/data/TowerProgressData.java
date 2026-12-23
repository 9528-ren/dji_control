package com.fczw.aipatrol.data;

public class TowerProgressData {
    public String name;
    public int expectCount = -1;
    public int actualCount = 0;
    public boolean finished = false;

    public TowerProgressData() {
    }

    public TowerProgressData(String name, int expectCount, int actualCount, boolean finished) {
        this.name = name;
        this.expectCount = expectCount;
        this.actualCount = actualCount;
        this.finished = finished;
    }
}
