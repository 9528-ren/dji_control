package com.fczw.aipatrol.autopilot.shudian.jijian.data;

import com.fczw.aipatrol.data.LineTowerTaskData;

import cn.maicro.util.Result;

public class JiJianKeyPointData {
    /**
     * 点位云台航向偏航角
     */
    private float pointGimbalYawRelative;
    /**
     * 点位云台俯仰角
     */
    private float pointGimbalPitch;
    /**
     * 点位相对于塔全貌的比例框
     */
    private LineTowerTaskData.PhotoInfo.KeyShotRect keyShotRect;
    /**
     * 识别结果
     */
    private Result result;

    public float getPointGimbalYawRelative() {
        return pointGimbalYawRelative;
    }

    public void setPointGimbalYawRelative(float pointGimbalYawRelative) {
        this.pointGimbalYawRelative = pointGimbalYawRelative;
    }

    public float getPointGimbalPitch() {
        return pointGimbalPitch;
    }

    public void setPointGimbalPitch(float pointGimbalPitch) {
        this.pointGimbalPitch = pointGimbalPitch;
    }

    public LineTowerTaskData.PhotoInfo.KeyShotRect getKeyShotRect() {
        return keyShotRect;
    }

    public void setKeyShotRect(LineTowerTaskData.PhotoInfo.KeyShotRect keyShotRect) {
        this.keyShotRect = keyShotRect;
    }

    public Result getResult() {
        return result;
    }

    public void setResult(Result result) {
        this.result = result;
    }

    @Override
    public String toString() {
        return "KeyPointData{" +
                "pointGimbalYawRelative=" + pointGimbalYawRelative +
                ", pointGimbalPitch=" + pointGimbalPitch +
                ", keyShotRect=" + keyShotRect +
                ", result=" + result +
                '}';
    }
}
