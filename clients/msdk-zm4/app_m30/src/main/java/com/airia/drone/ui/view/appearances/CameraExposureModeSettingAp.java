//package com.airia.drone.ui.view.appearances;
//
//import androidx.annotation.NonNull;
//
//import dji.ux.model.base.Appearance;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.model.base.ImageAppearance;
//import dji.ux.model.base.TextAppearance;
//import dji.ux.model.base.ViewAppearance;
//import dji.ux.R.layout;
//import dji.ux.R.id;
//
//public class CameraExposureModeSettingAp extends BaseWidgetAppearances {
//    private static final ViewAppearance a;
//    private static final ViewAppearance b;
//    private static final TextAppearance c;
//    private static final ImageAppearance d;
//    private static final ViewAppearance e;
//    private static final TextAppearance f;
//    private static final ViewAppearance g;
//    private static final TextAppearance h;
//    private static final ViewAppearance i;
//    private static final TextAppearance j;
//    private static final Appearance[] k;
//
//    public CameraExposureModeSettingAp() {
//    }
//
//    static {
//        int var0 = layout.widget_exposure_mode_setting;
//        a = new ViewAppearance(8, 1250, 160, 30, var0);
//        var0 = id.layout_camera_mode_p;
//        b = new ViewAppearance(8, 1250, 40, 30, var0);
//        var0 = id.textview_camera_mode_p;
//        c = new TextAppearance(17, 1254, 21, 9, var0, "AUTO", "Roboto-Medium");
//        var0 = id.imageview_exposure_automode_icon;
//        d = new ImageAppearance(20, 1264, 14, 11, var0);
//        var0 = id.layout_camera_mode_s;
//        e = new ViewAppearance(48, 1250, 40, 30, var0);
//        var0 = id.textview_camera_mode_s;
//        f = new TextAppearance(22, 1255, 11, 20, var0, "S", "Roboto-Regular");
//        var0 = id.layout_camera_mode_a;
//        g = new ViewAppearance(88, 1250, 40, 30, var0);
//        var0 = id.textview_camera_mode_a;
//        h = new TextAppearance(22, 1255, 11, 20, var0, "A", "Roboto-Regular");
//        var0 = id.layout_camera_mode_m;
//        i = new ViewAppearance(128, 1250, 40, 30, var0);
//        var0 = id.textview_camera_mode_m;
//        j = new TextAppearance(22, 1255, 15, 20, var0, "M", "Roboto-Regular");
//        k = new Appearance[]{b, c, d, e, f, g, h, i, j};
//    }
//
//    @NonNull
//    @Override
//    public ViewAppearance getMainAppearance() {
//        return a;
//    }
//
//    @NonNull
//    @Override
//    public Appearance[] getElementAppearances() {
//        return k;
//    }
//}
