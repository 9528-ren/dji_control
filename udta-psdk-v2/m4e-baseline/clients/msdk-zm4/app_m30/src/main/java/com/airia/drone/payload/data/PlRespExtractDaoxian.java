package com.airia.drone.payload.data;

import com.airia.drone.payload.core.PlManager;
import com.alibaba.fastjson.JSON;
import com.tencent.mars.xlog.Log;

public class PlRespExtractDaoxian extends PlBaseResp {

    public static String parseRespDes(String respContent) {
        String actionName = AiriaCMDType.CMD_705.CMDDescription;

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
            PlRespExtractDaoxian plResp = JSON.parseObject(respContent, PlRespExtractDaoxian.class);

            if (plResp == null || plResp.getRet() == null) {
                return String.format("指令异常:[%s]失败,指令响应数据异常\n%s", actionName, respContent);
            }
            int ret = plResp.getRet();
            if (plResp.ok()) {
                return String.format("[%s]成功%s", actionName, System.currentTimeMillis());
            } else {
                String resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "未知异常");
                if (ret == -1) {
                    resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "JSON解析失败");
                } else if (ret == -2) {
                    resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "line_name为空");
                } else if (ret == -3) {
                    resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "未找到档距数据文件夹");
                } else if (ret == -4) {
                    resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "算法map pcd文件缺失，slam出图失败");
                } else if (ret == -5) {
                    resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "杆塔位置文件缺失");
                } else if (ret == -6) {
                    resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "杆塔位置无效");
                } else if (ret == -8) {
                    resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "导线分割算法失败");
                } else if (ret == -9) {
                    resp = String.format("指令响应:[%s](ret: %s(%s))", actionName, ret, "重复请求");
                }
                Log.i("PlRespExtractDaoxian", "parseRespDes resp:" + resp);
                return String.format("指令响应:[%s](ret: %s)", actionName, ret);
            }
        } catch (Exception e) {
            return String.format("指令异常:[%s]失败,指令响应数据异常\n%s", actionName, respContent);
        }
    }

    @Override
    public String toString() {
        return "PlRespExtractDaoxian{" +
                ", ret=" + ret +
                '}';
    }
}
