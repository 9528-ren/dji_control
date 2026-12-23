//package com.airia.drone.ui.view.appearances;
//
//import androidx.annotation.NonNull;
//
//import dji.ux.model.base.Appearance;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.model.base.TextAppearance;
//import dji.ux.model.base.ViewAppearance;
//import dji.ux.R.layout;
//import dji.ux.R.id;
//
//public class CameraShutterSettingAp extends BaseWidgetAppearances {
//    private static final ViewAppearance a;
//    private static final TextAppearance b;
//    private static final ViewAppearance c;
//    private static final ViewAppearance d;
//    private static final ViewAppearance e;
//    private static final Appearance[] f;
//
//    public CameraShutterSettingAp() {
//    }
//
//    static {
//        int var0 = layout.widget_shutter_setting;
//        a = new ViewAppearance(0, 0, 211, 60, var0);
//        var0 = id.textview_shutter_title;
//        b = new TextAppearance(8, 0, 210, 10, var0, "Shutter (Underexposed)", "Roboto-Regular");
//        var0 = id.imageview_camera_settings_shutter_background;
//        c = new ViewAppearance(1, 14, 210, 46, var0);
//        var0 = id.wheelview_camera_settings_shutter;
//        d = new ViewAppearance(1, 0, 210, 60, var0);
//        var0 = id.imageview_shutter_wheel_position;
//        e = new ViewAppearance(100, 50, 10, 7, var0);
//        f = new Appearance[]{b, c, d, e};
//    }
//
//    @NonNull
//    @Override
//    public ViewAppearance getMainAppearance() {
//        return a;
//    }
//    @Override
//    @NonNull
//    public Appearance[] getElementAppearances() {
//        return f;
//    }
//}
