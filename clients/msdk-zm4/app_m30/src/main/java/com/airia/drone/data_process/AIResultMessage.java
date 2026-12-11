package com.airia.drone.data_process;

import androidx.annotation.NonNull;

import java.io.Serializable;

import cn.maicro.util.Result;

public class AIResultMessage implements Serializable {
    /**
     * 算法坐标 宽高
     * {x1=487, y1=189, x2=510, y2=204, centerX=498.5, centerY=196.5,
     * width=23.0, height=15.0,
     * detectTime=0,
     * score=0.2694217, label=6,
     * subId=-1, subLabel=-1, subScore=0.0,
     * iskeyPoint=false, slopeDegree=null,
     * slopArrow=null, isManualSet=false}
     */

    public Result result;

    public void initData(Result result) {
        this.result = result;

    }

    @NonNull
    @Override
    public String toString() {
        return result.x1 + "," + result.y1 + "," + result.x2 + "," + result.y2 + "," + (result.x2 - result.x1) + "," + (result.y2 - result.y1) + "," + result.score + "," + result.label;
    }
}
