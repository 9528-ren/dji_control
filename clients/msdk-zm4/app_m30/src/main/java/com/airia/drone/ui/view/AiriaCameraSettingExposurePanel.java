//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.util.AttributeSet;
//
//import android.widget.FrameLayout;
//
//import com.airia.drone.R;
//
//import dji.common.bus.EventBus;
//import dji.common.bus.UXSDKEventBus;
//import dji.thirdparty.rx.Observable;
//import dji.thirdparty.rx.android.schedulers.AndroidSchedulers;
//import dji.thirdparty.rx.functions.Action1;
//import dji.thirdparty.rx.subscriptions.CompositeSubscription;
//import dji.ux.R.id;
//import dji.ux.base.FrameLayoutWidget;
//import dji.ux.base.c;
//import dji.ux.internal.Events;
//import dji.ux.internal.Events.CameraSettingExposurePanelControlEvent;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.utils.ViewUtils;
//
//public class AiriaCameraSettingExposurePanel extends c {
//    private BaseWidgetAppearances widgetAppearances;
//    protected int keyIndex;
//    FrameLayoutWidget exposeMode;
//    FrameLayoutWidget isoSetting;
//    FrameLayoutWidget aperture;
//    FrameLayoutWidget shutter;
//    FrameLayoutWidget evSetting;
//    protected int subKeyIndex;
//    public AiriaCameraSettingExposurePanel(Context var1) {
//        this(var1, (AttributeSet)null, 0);
//    }
//
//    public AiriaCameraSettingExposurePanel(Context var1, AttributeSet var2) {
//        this(var1, var2, 0);
//    }
//
//    public AiriaCameraSettingExposurePanel(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//    }
//
//    @Override
//    protected void onAttachedToWindow() {
//        super.onAttachedToWindow();
//        if (!this.isInEditMode()) {
//            super.subscription.add(UXSDKEventBus.getInstance().register(Events.CameraSettingExposurePanelControlEvent.class).observeOn(AndroidSchedulers.mainThread()).subscribe(new Action1<Events.CameraSettingExposurePanelControlEvent>() {
//                @Override
//                public void call(Events.CameraSettingExposurePanelControlEvent var1) {
//                    if (var1.getIndex() == AiriaCameraSettingExposurePanel.this.keyIndex) {
//                        if (var1.shouldShow()) {
//                            AiriaCameraSettingExposurePanel.this.setVisibility(VISIBLE);
//                        } else {
//                            AiriaCameraSettingExposurePanel.this.setVisibility(INVISIBLE);
//                        }
//                    }
//
//                }
//            }));
//        }
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        if (this.widgetAppearances == null) {
//            this.widgetAppearances = new AiriaBaseWidgetAppearances();
//        }
//
//        return this.widgetAppearances;
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        ViewUtils.setClickableView(this);
//        this.exposeMode = ((FrameLayoutWidget)findViewById(R.id.widget_camera_exposure_mode));
//        this.isoSetting = ((FrameLayoutWidget)findViewById(R.id.widget_camera_iso_ei_setting));
//        this.aperture = ((FrameLayoutWidget)findViewById(R.id.widget_camera_aperture_setting));
//        this.shutter = ((FrameLayoutWidget)findViewById(R.id.widget_camera_shutter_setting));
//        this.evSetting = ((FrameLayoutWidget)findViewById(R.id.widget_camera_ev_setting));
//    }
//
//    public void setKeyIndex(int var1) {
//        this.keyIndex = var1;
//    }
//}
