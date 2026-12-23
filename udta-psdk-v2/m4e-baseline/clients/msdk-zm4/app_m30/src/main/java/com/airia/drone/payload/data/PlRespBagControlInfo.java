package com.airia.drone.payload.data;

import com.airia.drone.payload.core.PlManager;
import com.alibaba.fastjson.JSON;
import java.util.Date;


public class PlRespBagControlInfo extends PlBaseResp {
    private Integer type;
    
    public PlRespBagControlInfo() {}

    public static String parseRespError(String respContent) {
        String actionName = AiriaCMDType.CMD_704.CMDDescription;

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
            PlRespBagControlInfo plResp = JSON.parseObject(respContent, PlRespBagControlInfo.class);

            if (plResp == null || plResp.getRet() == null || plResp.getType() == null) {
                return String.format("指令异常:[%s]失败,指令响应数据异常\n%s", actionName, respContent);
            }
            if (plResp.ok()) {
                return null;
            } else {
                int ret = plResp.getRet();
                int typeI = plResp.getType();
                int type = typeI;
                String startOrStopDes = (type == 0 ? "结束" : "开始");
                
                return String.format("指令响应:[%s]%s(ret: %s)", actionName, startOrStopDes, ret);
            }
        } catch (Exception e) {
            return String.format("指令异常:[%s]失败,指令响应数据异常\n%s", actionName, respContent);
        }
    }

    public static String parseRespDes(String respContent) {
        String actionName = AiriaCMDType.CMD_704.CMDDescription;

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
            PlRespBagControlInfo plResp = JSON.parseObject(respContent, PlRespBagControlInfo.class);

            if (plResp == null || plResp.getRet() == null || plResp.getType() == null) {
                return String.format("指令异常:[%s]失败,指令响应数据异常\n%s", actionName, respContent);
            }
            int ret = plResp.getRet();
            int typeI = plResp.getType();
            int type = typeI;
            String startOrStopDes = (type == 0 ? "结束" : "开始");
            if (plResp.ok()) {
                return String.format("[%s][%s]成功%s", actionName, startOrStopDes, System.currentTimeMillis());
            } else {
                return String.format("指令响应:[%s]%s(ret: %s)", actionName, startOrStopDes, ret);
            }
        } catch (Exception e) {
            return String.format("指令异常:[%s]失败,指令响应数据异常\n%s", actionName, respContent);
        }
    }

    public void setType(Integer type) {
        this.type = type;
    }

    public Integer getType() {
        return type;
    }
    
    @Override
    public String toString() {
        return "PlRespBagControlInfo{" +
                "type=" + type +
                ", ret=" + ret +
                '}';
    }
}
