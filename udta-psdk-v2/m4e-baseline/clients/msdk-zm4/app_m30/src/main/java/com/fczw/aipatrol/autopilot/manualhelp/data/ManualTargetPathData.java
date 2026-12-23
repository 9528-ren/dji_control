package com.fczw.aipatrol.autopilot.manualhelp.data;

public class ManualTargetPathData {
    public double pathLength;
    public double slopDegree;
    public long endTime;

    public static ManualTargetPathData buildEmpty() {
        return new ManualTargetPathData();
    }

    private ManualTargetPathData() {}

    public void update(double pathLength, double slopDegree) {
        this.pathLength = pathLength;
        this.slopDegree = slopDegree;
        endTime = System.currentTimeMillis() + 1000;
    }
}
