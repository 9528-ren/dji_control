package com.fczw.aipatrol.autopilot.manualhelp.data;

public class ManualTargetDirectionData {
    public double slopDegree;
    public long endTime;

    public static ManualTargetDirectionData buildEmpty() {
        return new ManualTargetDirectionData();
    }

    private ManualTargetDirectionData() {}

    public void update(double slopDegree) {
        this.slopDegree = slopDegree;
        endTime = System.currentTimeMillis() + 1600;
    }
}
