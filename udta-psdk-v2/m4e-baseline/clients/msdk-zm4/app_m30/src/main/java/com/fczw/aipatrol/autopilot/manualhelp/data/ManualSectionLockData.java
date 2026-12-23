package com.fczw.aipatrol.autopilot.manualhelp.data;

public class ManualSectionLockData {
    public double startXp, startYp, endXp, endYp;
    public long endTime;

    public static ManualSectionLockData buildEmpty() {
        return new ManualSectionLockData();
    }

    private ManualSectionLockData() {}

    public void update(double startXp, double startYp, double endXp, double endYp) {
        this.startXp = startXp;
        this.startYp = startYp;
        this.endXp = endXp;
        this.endYp = endYp;
        endTime = System.currentTimeMillis() + 2000;
    }
}
