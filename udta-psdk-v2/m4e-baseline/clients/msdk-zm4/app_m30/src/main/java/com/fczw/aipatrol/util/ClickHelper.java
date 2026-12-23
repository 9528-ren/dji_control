package com.fczw.aipatrol.util;

public class ClickHelper {
    private static long lastClickTime = 0L;
    private static long clickViewId = 0L;
    /**
     * 判断是否在短时间内多次点击
     */
    public static boolean isFastDoubleClick(long duration) {
        long time = System.currentTimeMillis();
        long div = time - lastClickTime;
        if (div < duration) {
            return true;
        }
        lastClickTime = time;
        return false;
    }


    /**
     * 判断是否在短时间点击
     * 首先比较点击的ViewId是否和上次的一样，如果不一致，可以点击
     * 如果一致，比较是否是短时间内点击
     */
    public static boolean isFastClick(long viewId) {
        if (clickViewId == viewId) {
            return isFastDoubleClick(1200);
        }
        clickViewId = viewId;
        lastClickTime = System.currentTimeMillis();
        return false;
    }
}
