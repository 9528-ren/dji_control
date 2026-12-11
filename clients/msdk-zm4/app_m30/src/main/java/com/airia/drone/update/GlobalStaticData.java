package com.airia.drone.update;

import com.airia.drone.BuildConfig;

public class GlobalStaticData {
    public static boolean isFirst = true;
    /**
     * 指的是选中的杆塔名字
     * 如果这个值不为null或者空，则处理
     */
    public static String current_towerName = "";

    public static long time_stap = 0L;

    public static boolean home_test_env = BuildConfig.DEBUG;//是否是家里测试环境
    public static String current_ip = home_test_env ? "172.10.60.75" : "25.83.6.34";
    public static int current_port = home_test_env ? 9161 : 16284;
}
