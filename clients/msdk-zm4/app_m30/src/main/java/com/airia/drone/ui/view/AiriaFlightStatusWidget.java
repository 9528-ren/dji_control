//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.util.AttributeSet;
//import android.view.View;
//import android.view.View.OnClickListener;
//import android.widget.FrameLayout;
//import android.widget.ImageView;
//import android.widget.TextView;
//import androidx.annotation.Keep;
//import androidx.annotation.MainThread;
//import dji.common.bus.EventBus;
//import com.airia.drone.ui.view.appearances.FlightStatusWidgetAp;
//
//import dji.common.bus.LogicEventBus;
//import dji.common.bus.UXSDKEventBus;
//import dji.internal.logics.FPVTipLogic.FPVTipEvent;
//import dji.internal.logics.LogicManager;
//import dji.internal.logics.Message;
//import dji.internal.logics.FPVTipLogic.FPVTipEvent;
//import dji.internal.logics.Message.Type;
//import dji.log.DJILog;
//import dji.thirdparty.rx.Observable;
//import dji.thirdparty.rx.android.schedulers.AndroidSchedulers;
//import dji.thirdparty.rx.functions.Action1;
//import dji.thirdparty.rx.subscriptions.CompositeSubscription;
//import dji.ux.R.drawable;
//import dji.ux.R.id;
//import dji.ux.base.MarqueeTextView;
//import dji.ux.base.c;
//import dji.ux.model.base.BaseWidgetAppearances;
//
//public class AiriaFlightStatusWidget extends c {
//    private BaseWidgetAppearances widgetAppearances;
//    private MarqueeTextView statusText;
//    private ImageView statusBackground;
//    private StatusType backGroundType;
//    private String textStatus;
//
//    public AiriaFlightStatusWidget(Context var1) {
//        this(var1, (AttributeSet)null, 0);
//    }
//
//    public AiriaFlightStatusWidget(Context var1, AttributeSet var2) {
//        this(var1, var2, 0);
//    }
//
//    public AiriaFlightStatusWidget(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//        this.textStatus = "";
//    }
//
//    private StatusType convertFromMessageType(Message.Type var1) {
//        if (var1.getValue() == Type.OFFLINE.getValue()) {
//            return StatusType.OFFLINE;
//        } else if (var1.getValue() == Type.GOOD.getValue()) {
//            return StatusType.GOOD;
//        } else {
//            return var1.getValue() == Type.WARNING.getValue() ? StatusType.WARNING : StatusType.ERROR;
//        }
//    }
//
//    @MainThread
//    private void updateView(Message var1) {
//        if (var1 != null) {
//            AiriaFlightStatusWidget var10000 = this;
//            Message var10001 = var1;
//            StatusType var2 = this.convertFromMessageType(var1.getType());
//            boolean var3 = var1.shouldBlink();
//            var10000.onStatusChange(var10001.getTitle(), var2, var3);
//        }
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        if (this.widgetAppearances == null) {
//            this.widgetAppearances = new FlightStatusWidgetAp();
//        }
//        return this.widgetAppearances;
//    }
//
//
//    public void setClickListener(OnClickListener clickListener){
//        this.statusText.setOnClickListener(clickListener);
//        this.setOnClickListener(clickListener);
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        this.statusText = (MarqueeTextView)this.findViewById(id.textview_preflight_status);
//        this.statusText.setDelay(0);
//        this.statusBackground = (ImageView)this.findViewById(id.imageview_preflight_color_indicator);
////        this.statusText.setOnClickListener(new OnClickListener() {
////            public void onClick(View var1) {
////                UXSDKEventBus.getInstance().post(new PreFlightCheckListControlEvent());
////            }
////        });
////        this.setOnClickListener(new OnClickListener() {
////            public void onClick(View var1) {
////                UXSDKEventBus.getInstance().post(new PreFlightCheckListControlEvent());
////            }
////        });
//    }
//
//    @Override
//    protected void onAttachedToWindow() {
//        super.onAttachedToWindow();
//        if (!this.isInEditMode()) {
//            LogicManager.getInstance().startFPVTipLogic();
//            super.subscription.add(LogicEventBus.getInstance().register(FPVTipEvent.class).observeOn(AndroidSchedulers.mainThread()).subscribe(new Action1<FPVTipEvent>() {
//                @Override
//                public void call(FPVTipEvent var1) {
//                    Message var2 = var1.getMessage();
//                    AiriaFlightStatusWidget.this.updateView(var2);
//                }
//            }, new Action1<Throwable>() {
//                @Override
//                public void call(Throwable var1) {
//                    Object[] var2;
//                    (var2 = new Object[1])[0] = var1;
//                    DJILog.e("BaseFrameLayout", var2);
//                }
//            }));
//        }
//    }
//
//    @Override
//    protected void onDetachedFromWindow() {
//        LogicManager.getInstance().stopFPVTipLogic();
//        super.onDetachedFromWindow();
//    }
//
//    @MainThread
//    @Keep
//    public void onStatusChange(String var1, StatusType var2, boolean var3) {
//        if (this.backGroundType != var2) {
//            this.backGroundType = var2;
//            if (var2 == StatusType.GOOD) {
//                this.statusBackground.setBackgroundResource(drawable.connected_status);
//            } else if (var2 == StatusType.WARNING) {
//                this.statusBackground.setBackgroundResource(drawable.warning_status);
//            } else if (var2 == StatusType.ERROR) {
//                this.statusBackground.setBackgroundResource(drawable.error_status);
//            } else {
//                this.statusBackground.setBackgroundResource(drawable.disconnected_status);
//            }
//        }
//
//        if (!this.textStatus.equals(var1)) {
//            this.textStatus = var1;
//            this.statusText.setText(var1);
//        }
//
//    }
//
//    public static enum StatusType {
//        OFFLINE(0),
//        GOOD(1),
//        WARNING(2),
//        ERROR(3);
//
//        private final int value;
//
//        private StatusType(int var3) {
//            this.value = var3;
//        }
//
//        public int getValue() {
//            return this.value;
//        }
//    }
//}
