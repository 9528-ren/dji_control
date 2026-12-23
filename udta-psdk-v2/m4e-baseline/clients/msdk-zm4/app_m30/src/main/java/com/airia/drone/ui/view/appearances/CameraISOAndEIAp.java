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
//public class CameraISOAndEIAp extends BaseWidgetAppearances {
//    private static final ViewAppearance a;
//    private static final TextAppearance b;
//    private static final ViewAppearance c;
//    private static final ViewAppearance d;
//    private static final ViewAppearance e;
//    private static final Appearance[] f;
//
//    public CameraISOAndEIAp() {
//    }
//
//    static {
//        int var0 = layout.widget_iso_ei_setting;
//        a = new ViewAppearance(0, 0, 211, 60, var0);
//        var0 = id.textview_iso_title;
//        b = new TextAppearance(8, 0, 16, 10, var0, "ISO", "Roboto-Regular");
//        var0 = id.seekbar_background;
//        c = new ViewAppearance(0, 14, 211, 46, var0);
//        var0 = id.seekbar_layout;
//        d = new ViewAppearance(0, 14, 211, 46, var0);
//        var0 = id.seekbar_ei;
//        e = new ViewAppearance(0, 14, 210, 46, var0);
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