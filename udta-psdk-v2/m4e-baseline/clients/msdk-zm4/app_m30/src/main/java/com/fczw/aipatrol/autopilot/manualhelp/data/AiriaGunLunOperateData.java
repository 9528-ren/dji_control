package com.fczw.aipatrol.autopilot.manualhelp.data;

import com.tencent.mars.xlog.Log;

/**
 * @ClassName AiriaGunLunOperateData
 * @Description 滚轮操作数据
 * @Date 2024/1/17 11:22
 */
public class AiriaGunLunOperateData {
    private static AiriaGunLunOperateData instance=new AiriaGunLunOperateData();

    public static AiriaGunLunOperateData getInstance() {
        return instance;
    }

    /**
     * 滚轮从左到右是-660到660
     */
    private float leftDial,rightDial;

    private long lastLeftDialTime;

    public float getLeftDial() {
        return leftDial;
    }

    public void setLeftDial(float leftDial) {
        this.leftDial = leftDial;
        this.lastLeftDialTime =System.currentTimeMillis();
    }

    public float getRightDial() {
        return rightDial;
    }

    public void setRightDial(float rightDial) {
        this.rightDial = rightDial;
    }

    //右拨轮是否有效
    public boolean isLeftDialValid(){
       return AiriaGunLunOperateData.getInstance().leftDial!=0f || (System.currentTimeMillis()- lastLeftDialTime <500);
    }

    @Override
    public String toString() {
        return "AiriaGunLunOperateData{" +
                "leftDial=" + leftDial +
                ", rightDial=" + rightDial +
                ", lastRightDialTime=" + lastLeftDialTime +
                '}';
    }

    public boolean checkManual() {
        boolean isManual=false;
        if (Math.abs(leftDial) + Math.abs(rightDial) > 0) {
            Log.i("滚轮", "操作滚轮中 " + this);
            isManual=true;
        }
        return isManual;
    }

}
