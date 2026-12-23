package dji.v5.ux.core.util;

import dji.sdk.keyvalue.value.common.ComponentIndexType;

/** 补全：原工程定制 UXSDK 中的工具类。云台索引与相机位置一一对应，直接返回。 */
public class CommonUtils {
    private CommonUtils() {}

    public static ComponentIndexType getGimbalIndex(ComponentIndexType devicePosition) {
        return devicePosition;
    }
}
