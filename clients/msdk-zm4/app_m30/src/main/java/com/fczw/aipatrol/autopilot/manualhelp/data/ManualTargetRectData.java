package com.fczw.aipatrol.autopilot.manualhelp.data;

public class ManualTargetRectData {
    public double sxp, syp, exp, eyp;
    public long endTime;
    
    public static ManualTargetRectData buildEmpty() {
        return new ManualTargetRectData();
    }
    
    private ManualTargetRectData() {}

    public void update(double sxp, double syp, double exp, double eyp) {
        this.sxp = sxp;
        this.syp = syp;
        this.exp = exp;
        this.eyp = eyp;
        endTime = System.currentTimeMillis() + 1600;
    }
}
