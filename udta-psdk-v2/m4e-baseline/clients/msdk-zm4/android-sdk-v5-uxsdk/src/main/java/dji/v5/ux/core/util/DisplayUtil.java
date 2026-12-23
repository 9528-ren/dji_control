package dji.v5.ux.core.util;

import android.content.Context;

/**
 * 补全：原工程定制 UXSDK 中的工具类，官方 UXSDK 没有。
 * 直接委托给 MSDK 自带的 dji.v5.utils.common.DisplayUtil（方法签名一致）。
 */
public class DisplayUtil {
    private DisplayUtil() {}
    public static int px2dip(Context c, float v) { return dji.v5.utils.common.DisplayUtil.px2dip(c, v); }
    public static int dip2px(Context c, float v) { return dji.v5.utils.common.DisplayUtil.dip2px(c, v); }
    public static int px2sp(Context c, float v) { return dji.v5.utils.common.DisplayUtil.px2sp(c, v); }
    public static int sp2px(Context c, float v) { return dji.v5.utils.common.DisplayUtil.sp2px(c, v); }
    public static float dipToPx(Context c, float v) { return dji.v5.utils.common.DisplayUtil.dipToPx(c, v); }
    public static float spToPx(Context c, float v) { return dji.v5.utils.common.DisplayUtil.spToPx(c, v); }
}
