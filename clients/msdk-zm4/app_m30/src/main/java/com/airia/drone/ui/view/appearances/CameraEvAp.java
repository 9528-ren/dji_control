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
//public class CameraEvAp extends BaseWidgetAppearances {
//    private static final ViewAppearance a;
//    private static final TextAppearance b;
//    private static final ViewAppearance c;
//    private static final ViewAppearance d;
//    private static final TextAppearance e;
//    private static final ViewAppearance f;
//    private static final TextAppearance g;
//    private static final ViewAppearance h;
//    private static final Appearance[] i;
//
//    public CameraEvAp() {
//    }
//
//    static {
//        int var0 = layout.widget_ev_setting;
//        a = new ViewAppearance(0, 0, 211, 60, var0);
//        var0 = id.textview_ev_title;
//        b = new TextAppearance(8, 0, 21, 10, var0, "EV", "Roboto-Regular");
//        var0 = id.imageview_camera_settings_ev_background;
//        c = new ViewAppearance(1, 14, 210, 46, var0);
//        var0 = id.imagebutton_ev_setting_minus;
//        d = new ViewAppearance(40, 25, 28, 28, var0);
//        var0 = id.textview_setting_ev_value;
//        e = new TextAppearance(80, 27, 50, 19, var0, "+0.7", "Roboto-Medium");
//        var0 = id.imagebutton_ev_setting_plus;
//        f = new ViewAppearance(143, 25, 28, 28, var0);
//        var0 = id.textview_setting_ev_status_value;
//        g = new TextAppearance(95, 25, 20, 11, var0, "+0.7", "Roboto-Regular");
//        var0 = id.stripeview_setting_ev_status;
//        h = new ViewAppearance(63, 40, 84, 10, var0);
//        i = new Appearance[]{c, b, d, e, f, g, h};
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
//        return i;
//    }
//}
