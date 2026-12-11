package com.airia.drone.payload.data;

import com.airia.drone.payload.core.PlManager;
import com.alibaba.fastjson.JSON;

public class PlBaseResp {
    // ：0 - 成功；-1 - 失败
    protected Integer ret;

    public static String parseRespError(String actionName, String respContent) {
        int code = PlManager.mapError(respContent);
        if (code == PlManager.CODE_REQ_TIMEOUT) {
            return String.format("指令异常：[%s]超时未得到盒子响应", actionName);
        }
        if (code == PlManager.CODE_REQ_FAIL) {
            return String.format("指令异常：[%s]发送失败", actionName);
        }
        if (code == PlManager.CODE_REQ_INTERRUPT) {
            return String.format("指令异常：[%s]发送中断", actionName);
        }
        try {
            PlBaseResp plResp = JSON.parseObject(respContent, PlBaseResp.class);

            if (plResp == null || plResp.getRet() == null) {
                return String.format("指令异常:[%s]失败,指令响应数据异常\n%s", actionName, respContent);
            }
            if (plResp.ok()) {
                return null;
            } else {
                int ret = plResp.getRet();
                return String.format("指令异常:[%s]失败(ret: %s)", actionName, ret);
            }
        } catch (Exception e) {
            return String.format("指令异常:[%s]失败,指令响应数据异常\n%s", actionName, respContent);
        }
    }

    public boolean ok() {
        return (ret != null && ret == 0);
    }

    public PlBaseResp() {}

    public Integer getRet() {
        return ret;
    }

    public void setRet(Integer ret) {
        this.ret = ret;
    }

    @Override
    public String toString() {
        return "PlBaseResp{" +
                "ret=" + ret +
                '}';
    }
}
