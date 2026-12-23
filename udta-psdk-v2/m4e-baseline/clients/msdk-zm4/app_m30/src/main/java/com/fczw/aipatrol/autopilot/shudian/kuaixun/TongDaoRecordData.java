package com.fczw.aipatrol.autopilot.shudian.kuaixun;

import com.fczw.aipatrol.data.PointSimpleData;

public class TongDaoRecordData {
    //是否是悬停点位，即是否是塔顶上方
    private boolean isHoverPoint = false;
    //点位信息
    private PointSimpleData pointSimpleData;

    //开始录像的点位
    private boolean isStartRecord = false;

    //结束录像的点位
    private boolean isStopRecord = false;

    //是否是最后一个悬停的点位，用来区分最后一个塔后方不再添加转云台的动作
    private boolean isEndHoverPoint = false;

    //塔顶悬停时间：直线塔改为5秒，耐张塔改为7秒
    private int hoverTime = 5;

    public boolean isHoverPoint() {
        return isHoverPoint;
    }

    public void setHoverPoint(boolean hoverPoint) {
        isHoverPoint = hoverPoint;
    }

    public PointSimpleData getPointSimpleData() {
        return pointSimpleData;
    }

    public void setPointSimpleData(PointSimpleData pointSimpleData) {
        this.pointSimpleData = pointSimpleData;
    }

    public boolean isStartRecord() {
        return isStartRecord;
    }

    public void setStartRecord(boolean startRecord) {
        isStartRecord = startRecord;
    }

    public boolean isStopRecord() {
        return isStopRecord;
    }

    public void setStopRecord(boolean stopRecord) {
        isStopRecord = stopRecord;
    }

    public boolean isEndHoverPoint() {
        return isEndHoverPoint;
    }

    public void setEndHoverPoint(boolean endHoverPoint) {
        isEndHoverPoint = endHoverPoint;
    }

    public int getHoverTime() {
        return hoverTime;
    }

    public void setHoverTime(int hoverTime) {
        this.hoverTime = hoverTime;
    }
}
