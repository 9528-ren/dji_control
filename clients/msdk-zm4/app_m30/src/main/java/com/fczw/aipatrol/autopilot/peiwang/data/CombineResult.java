package com.fczw.aipatrol.autopilot.peiwang.data;

import androidx.annotation.NonNull;

import com.fczw.aipatrol.util.GsonUtil;

import cn.maicro.util.Result;

/**
 * @ClassName CombileResult
 * @Description 融合结果
 * @Date 2024/3/27 11:17
 */
public class CombineResult {

    private Result result;
    private int findSize;


    public Result getResult() {
        return result;
    }

    public void setResult(Result result) {
        this.result = result;
    }

    public int getFindSize() {
        return findSize;
    }

    public void setFindSize(int findSize) {
        this.findSize = findSize;
    }

    @NonNull
    @Override
    public String toString() {
        return "CombineResult{" +
                "result=" + GsonUtil.getJsonString(result) +
                ", findSize=" + findSize +
                '}';
    }
}
