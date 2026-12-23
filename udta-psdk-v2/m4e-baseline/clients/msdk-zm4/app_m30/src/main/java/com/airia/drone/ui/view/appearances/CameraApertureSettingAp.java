//package com.airia.drone.ui.view.appearances;
//
//import androidx.annotation.NonNull;
//
//import dji.ux.model.base.Appearance;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.model.base.TextAppearance;
//import dji.ux.model.base.ViewAppearance;
//import dji.ux.R.id;
//import dji.ux.R.layout;
//
//public class CameraApertureSettingAp extends BaseWidgetAppearances {
//    private static final ViewAppearance a;
//    private static final TextAppearance b;
//    private static final ViewAppearance c;
//    private static final ViewAppearance d;
//    private static final ViewAppearance e;
//    private static final Appearance[] f;
//
//    public CameraApertureSettingAp() {
//    }
//
//    static {
//        int var0 = layout.widget_aperture_setting;
//        a = new ViewAppearance(0, 0, 211, 60, var0);
//        var0 = id.textview_aperture_title;
//        b = new TextAppearance(8, 0, 44, 10, var0, "APERTURE", "Roboto-Regular");
//        var0 = id.imageview_camera_settings_aperture_background;
//        c = new ViewAppearance(1, 14, 210, 46, var0);
//        var0 = id.wheelview_camera_settings_aperture;
//        d = new ViewAppearance(8, 0, 200, 60, var0);
//        var0 = id.imageview_aperture_wheel_position;
//        e = new ViewAppearance(100, 50, 10, 7, var0);
//        f = new Appearance[]{b, c, d, e};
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
//        return f;
//    }
//}
