package com.fczw.aipatrol.util.crash;

import android.content.Context;

import com.tencent.mars.xlog.Log;


/**
 * 类描述：
 * 创建人： 花小宝
 * 创建时间：2020/12/17
 */
public class CrashUtils {
    public static void sendDingDing(Context context, String allErrorDetailsFromIntent) {
        try {
            CrashBean crashBean = new CrashBean();
            CrashBean.TextBean textBean = new CrashBean.TextBean();
            crashBean.setMsgtype("text");
            textBean.setContent("AndroidBug"+ "\n" + allErrorDetailsFromIntent);
            crashBean.setText(textBean);
            ApiCrashIndexMethods.sentCrashToDingDing(crashBean);
        } catch (Exception e) {
            Log.printErrStackTrace("crashSendDD", e, "发送crash到钉钉异常");
        }
    }
}
