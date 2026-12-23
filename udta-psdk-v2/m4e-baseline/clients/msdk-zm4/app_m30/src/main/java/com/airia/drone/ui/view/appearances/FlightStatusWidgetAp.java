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
//public class FlightStatusWidgetAp extends BaseWidgetAppearances {
//
//    private static final TextAppearance a;
//    private static final ViewAppearance b;
//    private static final ViewAppearance c;
//    private static final Appearance[] d;
//
//    public FlightStatusWidgetAp() {
//    }
//
//    static {
//        int var0 = id.textview_preflight_status;
//        a = new TextAppearance(19, 5, 200, 26, var0, "SAFE TO FLY  (GPS)", "Roboto-Regular");
//        var0 = id.imageview_preflight_color_indicator;
//        b = new ViewAppearance(0, 0, 238, 33, var0);
//        var0 = layout.widget_preflight_status;
//        c = new ViewAppearance(0, 0, 238, 33, var0);
//        d = new Appearance[]{a, b};
//    }
//
//    @NonNull
//    @Override
//    public ViewAppearance getMainAppearance() {
//        return c;
//    }
//
//    @NonNull
//    @Override
//    public Appearance[] getElementAppearances() {
//        return d;
//    }
//}
