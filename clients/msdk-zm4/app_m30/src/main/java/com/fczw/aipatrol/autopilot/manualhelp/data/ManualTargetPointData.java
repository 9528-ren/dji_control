package com.fczw.aipatrol.autopilot.manualhelp.data;

public class ManualTargetPointData {
    public double xp, yp;
    public long endTime;

    public static ManualTargetPointData buildEmpty() {
        return new ManualTargetPointData();
    }

    private ManualTargetPointData() {}

    public void update(double xp, double yp) {
        this.xp = xp;
        this.yp = yp;
        if (xp < 0) {
            endTime = System.currentTimeMillis() + 300;
        } else {
            endTime = System.currentTimeMillis() + 1600;
        }
    }
}
