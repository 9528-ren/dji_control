//package com.airia.drone.ui.view;
//
//import androidx.annotation.NonNull;
//
//import com.airia.drone.R.id;
//import com.airia.drone.R.layout;
//import dji.ux.model.base.Appearance;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.model.base.ViewAppearance;
//
//public class AiriaBaseWidgetAppearances extends BaseWidgetAppearances {
//    private static final ViewAppearance a;
//    private static final ViewAppearance b;
//    private static final ViewAppearance c;
//    private static final ViewAppearance d;
//    private static final ViewAppearance e;
//    private static final ViewAppearance f;
//    private static final ViewAppearance g;
//    private static final Appearance[] h;
//
//    public AiriaBaseWidgetAppearances() {
//    }
//
//    static {
//        int var0 = id.airia_widget_camera_exposure_mode;
//        a = new ViewAppearance(487, 1250, 159, 30, var0);
//        var0 = id.airia_widget_camera_iso_ei_setting;
//        b = new ViewAppearance(462, 1287, 211, 60, var0);
//        var0 = id.airia_widget_camera_aperture_setting;
//        c = new ViewAppearance(462, 1356, 211, 60, var0);
//        var0 = id.airia_widget_camera_shutter_setting;
//        d = new ViewAppearance(462, 1426, 211, 60, var0);
//        var0 = id.airia_widget_camera_ev_setting;
//        e = new ViewAppearance(462, 1495, 211, 64, var0);
//        var0 = layout.layout_widget_camera_exposure_setting;
//        f = new ViewAppearance(462, 1243, 211, 316, var0);
//        var0 = id.airia_background_exposure_setting;
//        g = new ViewAppearance(462, 1243, 211, 316, var0);
//        h = new Appearance[]{a, b, c, d, e, g};
//    }
//
//    @NonNull
//    @Override
//    public ViewAppearance getMainAppearance() {
//        return f;
//    }
//
//    @NonNull
//    @Override
//    public Appearance[] getElementAppearances() {
//        return h;
//    }
//}