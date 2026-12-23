package com.airia.drone.ui.view;//package com.airia.drone.ui.view;
//
//import android.app.AlertDialog;
//import android.app.AlertDialog.Builder;
//import android.content.Context;
//import android.content.DialogInterface;
//import android.content.DialogInterface.OnClickListener;
//import android.content.res.Resources;
//import android.os.Handler;
//import android.util.AttributeSet;
//import android.view.KeyEvent;
//import android.view.View;
//import android.widget.Button;
//import android.widget.EditText;
//import android.widget.TextView;
//import android.widget.Toast;
//import androidx.annotation.ColorInt;
//import androidx.annotation.NonNull;
//import androidx.recyclerview.widget.LinearLayoutManager;
//import dji.common.bus.LogicEventBus;
//import dji.common.bus.UXSDKEventBus;
//import dji.common.error.DJIError;
//import dji.common.flightcontroller.LandingGearMode;
//import dji.common.remotecontroller.AircraftMappingStyle;
//import dji.common.remotecontroller.BatteryState;
//import dji.common.util.DJIParamMinMaxCapability;
//import dji.internal.logics.LogicManager;
//import dji.internal.logics.Message;
//import dji.internal.logics.BatteryLogic.BatteryEvent;
//import dji.internal.logics.CompassLogic.CompassEvent;
//import dji.internal.logics.ESCLogic.ESCEvent;
//import dji.internal.logics.FPVTipLogic.FPVTipEvent;
//import dji.internal.logics.GimbalLogic.GimbalEvent;
//import dji.internal.logics.IMULogic.IMUEvent;
//import dji.internal.logics.RadioChannelQualityLogic.RadioChannelQualityEvent;
//import dji.internal.logics.VisionLogic;
//import dji.internal.logics.VisionLogic.VisionEvent;
//import dji.keysdk.BatteryKey;
//import dji.keysdk.CameraKey;
//import dji.keysdk.DJIKey;
//import dji.keysdk.FlightControllerKey;
//import dji.keysdk.KeyManager;
//import dji.keysdk.ProductKey;
//import dji.keysdk.RemoteControllerKey;
//import dji.keysdk.callback.ActionCallback;
//import dji.keysdk.callback.SetCallback;
//import dji.sdk.sdkmanager.DJISDKManager;
//import dji.thirdparty.rx.Observable;
//import dji.thirdparty.rx.Subscription;
//import dji.thirdparty.rx.android.schedulers.AndroidSchedulers;
//import dji.thirdparty.rx.functions.Action1;
//import dji.thirdparty.rx.schedulers.Schedulers;
//import dji.thirdparty.rx.subscriptions.CompositeSubscription;
//import dji.ux.R.color;
//import dji.ux.R.drawable;
//import dji.ux.R.string;
//import dji.ux.R.styleable;
//import dji.ux.base.w;
//import dji.ux.base.w.a;
//import dji.ux.c.c;
//import dji.ux.c.c.b;
//import dji.ux.d.H;
//import dji.ux.d.k;
//import dji.ux.internal.SlidingDialog;
//import dji.ux.internal.Events.PreFlightCheckListControlEvent;
//import dji.ux.internal.SlidingDialog.OnEventListener;
//import dji.ux.panel.AiriaPreFlightCheckListPanel;
//import dji.ux.workflow.CompassCalibratingWorkFlow;
//import java.util.ArrayList;
//import java.util.Arrays;
//import java.util.Iterator;
//import java.util.List;
//import java.util.Locale;
//import java.util.concurrent.atomic.AtomicBoolean;
//
//public class AiriaPreFlightCheckListPanel extends w {
//    private static final int BATTERY_RED_THRESHOLD = 20;
//    private static final int AIRPORT_WARNING_MAX_HEIGHT = 120;
//    private DJIKey flightModeStringKey;
//    private DJIKey intelligentFlightAssistantKey;
//    private DJIKey remoteControllerModeKey;
//    private DJIKey remoteControllerBatteryKey;
//    private DJIKey aircraftBatteryTempKey;
//    private DJIKey sdCardRemainingSpaceKey;
//    private DJIKey sdUSBConnectedKey;
//    private DJIKey sdCardInsertedKey;
//    private DJIKey connectionKey;
//    private DJIKey sdCardFullKey;
//    private DJIKey sdCardSlowKey;
//    private DJIKey sdCardValidKey;
//    private DJIKey sdCardIllegalKey;
//    private DJIKey sdCardReadOnlyKey;
//    private DJIKey sdCardIsFormattedKey;
//    private DJIKey sdCardFormattingKey;
//    private DJIKey sdCardBusyKey;
//    private DJIKey sdCardHasErrorKey;
//    private DJIKey sdCardInitializingKey;
//    private DJIKey sdCardNeedsFormattingKey;
//    private DJIKey sdCardRepairingFilesKey;
//    private DJIKey sdCardWriteSlowKey;
//    private DJIKey isInternalStorageSupportedKey;
//    private DJIKey internalStorageRemainingSpaceKey;
//    private DJIKey internalStorageInsertedKey;
//    private DJIKey internalStorageFullKey;
//    private DJIKey internalStorageSlowKey;
//    private DJIKey internalStorageValidKey;
//    private DJIKey internalStorageIllegalKey;
//    private DJIKey internalStorageReadOnlyKey;
//    private DJIKey internalStorageIsFormattedKey;
//    private DJIKey internalStorageFormattingKey;
//    private DJIKey internalStorageBusyKey;
//    private DJIKey internalStorageHasErrorKey;
//    private DJIKey internalStorageInitializingKey;
//    private DJIKey isLandingGearMovableKey;
//    private DJIKey landingGearModeKey;
//    private DJIKey noviceModeEnabledKey;
//    private DJIKey maxAltitudeKey;
//    private DJIKey maxAltitudeRangeKey;
//    private DJIKey maxFlightRadiusRangeKey;
//    private DJIKey maxFlightRadiusEnabledKey;
//    private DJIKey maxFlightRadiusKey;
//    private List<DJIKey> sdCardKeys;
//    private List<DJIKey> internalStorageKeys;
//    private c maxAltitudeItem;
//    private c maxFlightRadiusItem;
//    private c overallItem;
//    private c radioItem;
//    private c imuItem;
//    private c compassItem;
//    private c airBatteryItem;
//    private c rcBatteryItem;
//    private c flightItem;
//    private c remoteModeItem;
//    private c airBatteryTemp;
//    private c sdCardItem;
//    private c gimbalItem;
//    private c escItem;
//    private c visionItem;
//    private c internalStorageItem;
//    private c travelModeItem;
//    private CompositeSubscription subscriptions;
//    private AtomicBoolean isEventRegistered;
//    private Observable<VisionLogic.VisionEvent> visionObservable;
//    private Observable<RadioChannelQualityEvent> radioObservable;
//    private Observable<FPVTipEvent> fpvTipObservable;
//    private Observable<GimbalEvent> gimbalObservable;
//    private Observable<IMUEvent> imuObservable;
//    private Observable<ESCEvent> escObservable;
//    private Observable<CompassEvent> compassObservable;
//    private Observable<BatteryEvent> batteryObservable;
//    private boolean isUSBConnected;
//    private boolean isSdCardInserted;
//    private boolean isSdCardFull;
//    private boolean isSdCardSlow;
//    private boolean isSdCardValid;
//    private boolean isSdCardIllegal;
//    private boolean isSdCardWriteProtected;
//    private boolean isSdCardFormatted;
//    private boolean isSdCardFormatting;
//    private boolean isSdCardBusy;
//    private boolean isSdCardHasUnknownError;
//    private boolean isSdCardInitializing;
//    private boolean sdCardNeedsFormatting;
//    private boolean isSdCardRepairingFiles;
//    private boolean isSdCardWriteSlow;
//    private int sdCardRemainingSpace;
//    private boolean isObstacleAvoidanceEnabled;
//    private boolean isProductConnected;
//    private boolean isNoviceModeEnabled;
//    private String maxAltitudeUnit;
//    private int maxAltitudeValue;
//    private String maxAltitudeRange;
//    private String maxFlightRadiusRange;
//    private String maxFlightRadiusUnit;
//    private int maxFlightRadiusValue;
//    private boolean isMaxFlightRadiusEnabled;
//    private int inputMaxAltitude;
//    private boolean isInternalStorageSupported;
//    private boolean isInternalStorageInserted;
//    private boolean isInternalStorageFull;
//    private boolean isInternalStorageSlow;
//    private boolean isInternalStorageValid;
//    private boolean isInternalStorageIllegal;
//    private boolean isInternalStorageWriteProtected;
//    private boolean isInternalStorageFormatted;
//    private boolean isInternalStorageFormatting;
//    private boolean isInternalStorageBusy;
//    private boolean isInternalStorageHasUnknownError;
//    private boolean isInternalStorageInitializing;
//    private int internalStorageRemainingSpace;
//    private SlidingDialog formatSDCardDlg;
//    private SlidingDialog calibrateCompassDlg;
//    private int flightRadiusMinLimit;
//    private int flightRadiusMaxLimit;
//    private int flightAltitudeMinLimit;
//    private int flightAltitudeMaxLimit;
//    private boolean isLandingGearMovable;
//    private LandingGearMode landingGearMode;
//
//    public AiriaPreFlightCheckListPanel(Context var1) {
//        this(var1, (AttributeSet)null, 0);
//    }
//
//    public AiriaPreFlightCheckListPanel(Context var1, AttributeSet var2) {
//        this(var1, var2, 0);
//    }
//
//    public AiriaPreFlightCheckListPanel(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//        this.subscriptions = new CompositeSubscription();
//        this.isEventRegistered = new AtomicBoolean(false);
//        this.maxAltitudeUnit = "m";
//        this.maxAltitudeRange = "";
//        this.maxFlightRadiusRange = "";
//        this.maxFlightRadiusUnit = "m";
//    }
//
//    private void initItems(dji.ux.a.c var1, int var2) {
//        Resources var3 = this.getResources();
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.OVERVIEW)) {
//            this.overallItem = c.b(drawable.ic_checklist_overall, var3.getString(string.overall_status), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.overallItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.FLIGHT_MODE)) {
//            this.flightItem = c.b(drawable.ic_topbar_flight_mode, var3.getString(string.flight_mode), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.flightItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.COMPASS)) {
//            this.compassItem = c.a(drawable.ic_checklist_compass, var3.getString(string.compass), var3.getString(string.value_unknown), -7829368, var3.getString(string.compass_calibrate));
//            var1.a(this.compassItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.IMU_STATUS)) {
//            this.imuItem = c.b(drawable.ic_checklist_imu, var3.getString(string.imu), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.imuItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.ESC_STATUS)) {
//            this.escItem = c.b(drawable.ic_checklist_esc, var3.getString(string.esc_status), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.escItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.VISION_SENSORS)) {
//            this.visionItem = c.b(drawable.visual_enable, var3.getString(string.vision_status), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.visionItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.RADIO_CHANNEL_QUALITY)) {
//            this.radioItem = c.b(drawable.ic_checklist_radio_channel_quality, var3.getString(string.radio_quality), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.radioItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.REMOTE_CONTROLLER_MODE)) {
//            this.remoteModeItem = c.b(drawable.ic_camera_setting_remote, var3.getString(string.remote_controller_mode), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.remoteModeItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.AIRCRAFT_BATTERY)) {
//            this.airBatteryItem = c.b(drawable.ic_camera_setting_battery, var3.getString(string.aircraft_battery), var3.getString(string.string_default_value), -65536);
//            var1.a(this.airBatteryItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.REMOTE_CONTROLLER_BATTERY)) {
//            this.rcBatteryItem = c.b(drawable.ic_checklist_controler_battery, var3.getString(string.remote_controller_battery), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.rcBatteryItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.AIRCRAFT_BATTERY_TEMPERATURE)) {
//            this.airBatteryTemp = c.b(drawable.ic_checklist_aircraft_battery_temperature, var3.getString(string.aircraft_battery_temperature), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.airBatteryTemp);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.REMAINING_STORAGE_CAPACITY)) {
//            this.sdCardItem = c.a(drawable.ic_checklist_sdcard, var3.getString(string.sd_card_capacity), var3.getString(string.value_unknown), -7829368, var3.getString(string.format));
//            var1.a(this.sdCardItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.GIMBAL_STATUS)) {
//            this.gimbalItem = c.b(drawable.ic_checklist_gimbal, var3.getString(string.preflight_checklist_gimbal_status), var3.getString(string.value_unknown), -7829368);
//            var1.a(this.gimbalItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.MAX_ALTITUDE)) {
//            this.maxAltitudeItem = c.a(drawable.ic_checklist_max_altitude, var3.getString(string.max_altitude), var3.getString(string.value_unknown), -7829368, c.b.h);
//            this.maxAltitudeItem.e(true);
//            var1.a(this.maxAltitudeItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.MAX_FLIGHT_DISTANCE)) {
//            int var10003 = drawable.ic_checklist_max_distance;
//            String var10004 = var3.getString(string.max_flight_distance);
//            String var10005 = var3.getString(string.value_unknown);
//            c.b var4 = c.b.h;
//            String var5 = this.getResources().getString(string.app_enable);
//            this.maxFlightRadiusItem = c.a(var10003, var10004, var10005, -7829368, var4, var5);
//            var1.a(this.maxFlightRadiusItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.REMAINING_INTERNAL_STORAGE)) {
//            this.internalStorageItem = c.a(drawable.ic_checklist_internal_storage, var3.getString(string.internal_storage_capacity), var3.getString(string.value_unknown), -7829368, var3.getString(string.format));
//            var1.a(this.internalStorageItem);
//        }
//
//        if (!AiriaPreFlightCheckListPanel.ExcludeItem.isItemExcluded(var2, AiriaPreFlightCheckListPanel.ExcludeItem.TRAVEL_MODE_STATUS)) {
//            this.travelModeItem = c.a(var3.getString(string.enter_travel_mode));
//            var1.a(this.travelModeItem);
//        }
//
//    }
//
//    private void registerEvent() {
//        if (this.isEventRegistered.compareAndSet(false, true)) {
//            final Resources var1 = this.getResources();
//            if (this.subscriptions == null) {
//                this.subscriptions = new CompositeSubscription();
//            } else {
//                this.unregisterEvent();
//                this.subscriptions = new CompositeSubscription();
//            }
//
//            AiriaPreFlightCheckListPanel var10000 = this;
//            Subscription var2 = UXSDKEventBus.getInstance().register(PreFlightCheckListControlEvent.class).observeOn(AndroidSchedulers.mainThread()).subscribe(new Action1<PreFlightCheckListControlEvent>() {
//                public void call(PreFlightCheckListControlEvent var1) {
//                    if (AiriaPreFlightCheckListPanel.this.getVisibility() == 0) {
//                        AiriaPreFlightCheckListPanel.this.setVisibility(8);
//                    } else {
//                        AiriaPreFlightCheckListPanel.this.setVisibility(0);
//                    }
//
//                }
//            });
//            this.subscriptions.add(var2);
//            LogicManager.getInstance().startFPVTipLogic();
//            var2 = this.fpvTipObservable.subscribe(new Action1<FPVTipEvent>() {
//                public void call(FPVTipEvent var1x) {
//                    Message var2 = var1x.getMessage();
//                    AiriaPreFlightCheckListPanel var10000 = AiriaPreFlightCheckListPanel.this;
//                    var10000.updateListItemUsingLogicMessage(var10000.overallItem, var2, var1);
//                }
//            });
//            this.subscriptions.add(var2);
//            LogicManager.getInstance().startGimbalLogic();
//            var2 = this.gimbalObservable.subscribe(new Action1<GimbalEvent>() {
//                public void call(GimbalEvent var1x) {
//                    Message var2 = var1x.getMessage();
//                    AiriaPreFlightCheckListPanel var10000 = AiriaPreFlightCheckListPanel.this;
//                    var10000.updateListItemUsingLogicMessage(var10000.gimbalItem, var2, var1);
//                }
//            });
//            this.subscriptions.add(var2);
//            LogicManager.getInstance().startRadioChannelQualityLogic();
//            var2 = this.radioObservable.subscribe(new Action1<RadioChannelQualityEvent>() {
//                public void call(RadioChannelQualityEvent var1x) {
//                    Message var2 = var1x.getMessage();
//                    AiriaPreFlightCheckListPanel var10000 = AiriaPreFlightCheckListPanel.this;
//                    var10000.updateListItemUsingLogicMessage(var10000.radioItem, var2, var1);
//                }
//            });
//            this.subscriptions.add(var2);
//            LogicManager.getInstance().startIMULogic();
//            var2 = this.imuObservable.subscribe(new Action1<IMUEvent>() {
//                public void call(IMUEvent var1x) {
//                    Message var2 = var1x.getMessage();
//                    AiriaPreFlightCheckListPanel var10000 = AiriaPreFlightCheckListPanel.this;
//                    var10000.updateListItemUsingLogicMessage(var10000.imuItem, var2, var1);
//                }
//            });
//            this.subscriptions.add(var2);
//            LogicManager.getInstance().startESCLogic();
//            var2 = this.escObservable.subscribe(new Action1<ESCEvent>() {
//                public void call(ESCEvent var1x) {
//                    Message var2 = var1x.getMessage();
//                    AiriaPreFlightCheckListPanel var10000 = AiriaPreFlightCheckListPanel.this;
//                    var10000.updateListItemUsingLogicMessage(var10000.escItem, var2, var1);
//                }
//            });
//            this.subscriptions.add(var2);
//            LogicManager.getInstance().startVisionLogic();
//            var2 = this.visionObservable.subscribe(new Action1<VisionLogic.VisionEvent>() {
//                public void call(VisionLogic.VisionEvent var1x) {
//                    Message var2 = var1x.getMessage();
//                    AiriaPreFlightCheckListPanel var10000 = AiriaPreFlightCheckListPanel.this;
//                    var10000.updateListItemUsingLogicMessage(var10000.visionItem, var2, var1);
//                }
//            });
//            this.subscriptions.add(var2);
//            LogicManager.getInstance().startCompassLogic();
//            var2 = this.compassObservable.subscribe(new Action1<CompassEvent>() {
//                public void call(CompassEvent var1x) {
//                    Message var2 = var1x.getMessage();
//                    if (AiriaPreFlightCheckListPanel.this.compassItem != null) {
//                        AiriaPreFlightCheckListPanel.this.compassItem.a(true);
//                    }
//
//                    AiriaPreFlightCheckListPanel var10000 = AiriaPreFlightCheckListPanel.this;
//                    var10000.updateListItemUsingLogicMessage(var10000.compassItem, var2, var1);
//                }
//            });
//            this.subscriptions.add(var2);
//            LogicManager.getInstance().startBatteryLogic();
//            Subscription var3 = this.batteryObservable.subscribe(new Action1<BatteryEvent>() {
//                public void call(BatteryEvent var1x) {
//                    Message var2 = var1x.getMessage();
//                    AiriaPreFlightCheckListPanel var10000 = AiriaPreFlightCheckListPanel.this;
//                    var10000.updateListItemUsingLogicMessage(var10000.airBatteryItem, var2, var1);
//                }
//            });
//            var10000.subscriptions.add(var3);
//        }
//
//    }
//
//    private void unregisterEvent() {
//        if (this.isEventRegistered.compareAndSet(true, false) && !this.subscriptions.isUnsubscribed()) {
//            this.subscriptions.unsubscribe();
//            this.subscriptions = null;
//        }
//
//    }
//
//    private void updateListItemUsingLogicMessage(c var1, Message var2, Resources var3) {
//        if (var2 != null && var1 != null && (var1.n() == null || !var1.n().equals(var2.getTitle()))) {
//            var1.h(var2.getTitle());
//            int var5;
//            if ((var5 = SyntheticClass_1.$SwitchMap$dji$internal$logics$Message$Type[var2.getType().ordinal()]) != 1) {
//                if (var5 != 2) {
//                    if (var5 != 3) {
//                        var1.f(-16711936);
//                    } else {
//                        var1.f(-7829368);
//                    }
//                } else {
//                    var1.f(var3.getColor(color.yellow));
//                }
//            } else {
//                var1.f(var3.getColor(color.red));
//            }
//
//            final int var4 = super.adapter.b(var1);
//            this.post(new Runnable() {
//                public void run() {
//                    AiriaPreFlightCheckListPanel.access$900(AiriaPreFlightCheckListPanel.this).notifyItemChanged(var4);
//                }
//            });
//        }
//
//    }
//
//    private String getRemoteControllerModeName(@NonNull AircraftMappingStyle var1) {
//        String var2 = this.getResources().getString(string.value_unknown);
//        if (var1.value() == AircraftMappingStyle.STYLE_1.value()) {
//            var2 = "Mode 1";
//        } else if (var1.value() == AircraftMappingStyle.STYLE_2.value()) {
//            var2 = "Mode 2";
//        } else if (var1.value() == AircraftMappingStyle.STYLE_3.value()) {
//            var2 = "Mode 3";
//        } else if (var1.value() == AircraftMappingStyle.STYLE_CUSTOM.value()) {
//            var2 = "Custom";
//        }
//
//        return var2;
//    }
//
//    private void initSdCardField(Object var1, DJIKey var2) {
//        if (var2.equals(this.sdCardRemainingSpaceKey)) {
//            this.sdCardRemainingSpace = (Integer)var1;
//        } else if (var2.equals(this.sdCardInsertedKey)) {
//            this.isSdCardInserted = (Boolean)var1;
//        } else if (var2.equals(this.sdCardFullKey)) {
//            this.isSdCardFull = (Boolean)var1;
//        } else if (var2.equals(this.sdCardSlowKey)) {
//            this.isSdCardSlow = (Boolean)var1;
//        } else if (var2.equals(this.sdCardValidKey)) {
//            this.isSdCardValid = (Boolean)var1;
//        } else if (var2.equals(this.sdCardReadOnlyKey)) {
//            this.isSdCardWriteProtected = (Boolean)var1;
//        } else if (var2.equals(this.sdCardIsFormattedKey)) {
//            this.isSdCardFormatted = (Boolean)var1;
//        } else if (var2.equals(this.sdCardFormattingKey)) {
//            this.isSdCardFormatting = (Boolean)var1;
//        } else if (var2.equals(this.sdCardIllegalKey)) {
//            this.isSdCardIllegal = (Boolean)var1;
//        } else if (var2.equals(this.sdCardBusyKey)) {
//            this.isSdCardBusy = (Boolean)var1;
//        } else if (var2.equals(this.sdCardHasErrorKey)) {
//            this.isSdCardHasUnknownError = (Boolean)var1;
//        } else if (var2.equals(this.sdCardInitializingKey)) {
//            this.isSdCardInitializing = (Boolean)var1;
//        } else if (var2.equals(this.sdCardRepairingFilesKey)) {
//            this.isSdCardRepairingFiles = (Boolean)var1;
//        } else if (var2.equals(this.sdCardNeedsFormattingKey)) {
//            this.sdCardNeedsFormatting = (Boolean)var1;
//        } else if (var2.equals(this.sdCardWriteSlowKey)) {
//            this.isSdCardWriteSlow = (Boolean)var1;
//        } else if (var2.equals(this.sdUSBConnectedKey)) {
//            this.isUSBConnected = (Boolean)var1;
//        }
//
//    }
//
//    private void initInternalStorageField(Object var1, DJIKey var2) {
//        if (var2.equals(this.internalStorageRemainingSpaceKey)) {
//            this.internalStorageRemainingSpace = (Integer)var1;
//        } else if (var2.equals(this.internalStorageInsertedKey)) {
//            this.isInternalStorageInserted = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageFullKey)) {
//            this.isInternalStorageFull = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageSlowKey)) {
//            this.isInternalStorageSlow = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageValidKey)) {
//            this.isInternalStorageValid = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageReadOnlyKey)) {
//            this.isInternalStorageWriteProtected = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageIsFormattedKey)) {
//            this.isInternalStorageFormatted = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageFormattingKey)) {
//            this.isInternalStorageFormatting = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageIllegalKey)) {
//            this.isInternalStorageIllegal = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageBusyKey)) {
//            this.isInternalStorageBusy = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageHasErrorKey)) {
//            this.isInternalStorageHasUnknownError = (Boolean)var1;
//        } else if (var2.equals(this.internalStorageInitializingKey)) {
//            this.isInternalStorageInitializing = (Boolean)var1;
//        }
//
//    }
//
//    private void updateInternalStorageField() {
//        c var1;
//        if ((var1 = this.internalStorageItem) != null) {
//            if (this.isInternalStorageSupported) {
//                this.updateItem(var1, a.a);
//            } else {
//                this.updateItem(var1, a.c);
//            }
//
//            dji.ux.a.c var10000 = super.adapter;
//            var10000.notifyItemChanged(var10000.b(this.internalStorageItem));
//        }
//
//    }
//
//    private void updateTravelModeField() {
//        c var1;
//        if ((var1 = this.travelModeItem) != null) {
//            if (this.isLandingGearMovable) {
//                this.updateItem(var1, a.a);
//            } else {
//                this.updateItem(var1, a.c);
//            }
//
//            dji.ux.a.c var10000 = super.adapter;
//            var10000.notifyItemChanged(var10000.b(this.travelModeItem));
//        }
//
//    }
//
//    private void updateDisconnectStatus() {
//        for(int var1 = 0; var1 < super.adapter.getItemCount(); ++var1) {
//            super.adapter.b(var1).f(-7829368);
//            super.adapter.b(var1).h(this.getResources().getString(string.value_unknown));
//            super.adapter.b(var1).a(-7829368);
//            super.adapter.b(var1).d(this.getResources().getString(string.value_unknown));
//            super.adapter.b(var1).a(false);
//            super.adapter.b(var1).b(false);
//            super.adapter.notifyItemChanged(var1);
//        }
//
//        this.unregisterEvent();
//    }
//
//    private void restoreConnectStatus() {
//        Iterator var1 = this.getDependentKeys().iterator();
//
//        while(var1.hasNext()) {
//            KeyManager.getInstance().getValue((DJIKey)var1.next());
//        }
//
//        for(int var2 = 0; var2 < super.adapter.getItemCount(); ++var2) {
//            super.adapter.b(var2).b(true);
//        }
//
//        this.registerEvent();
//    }
//
//    private String updateVisionItemStr() {
//        return this.isObstacleAvoidanceEnabled ? super.context.getString(string.normal) : super.context.getString(string.disabled);
//    }
//
//    private String updateSdCardItemStr() {
//        return this.sdCardRemainingSpace == 0 && this.isUSBConnected ? super.context.getString(string.sd_card_usb_connected) : (!this.isSdCardInserted ? super.context.getString(string.sd_card_missing) : (this.isSdCardFull ? super.context.getString(string.sd_card_full) : (this.isSdCardSlow ? super.context.getString(string.sd_card_slow) : (this.isSdCardValid && !this.isSdCardIllegal ? (this.isSdCardWriteProtected ? super.context.getString(string.sd_card_write_protect) : (!this.isSdCardFormatted ? super.context.getString(string.sd_card_not_formatted) : (this.isSdCardFormatting ? super.context.getString(string.sd_card_formatting) : (this.isSdCardBusy ? super.context.getString(string.sd_card_busy) : (this.isSdCardHasUnknownError ? super.context.getString(string.sd_card_unknown_error) : (this.isSdCardInitializing ? super.context.getString(string.sd_card_initial) : (this.isSdCardRepairingFiles ? super.context.getString(string.sd_card_recover_file) : (this.sdCardNeedsFormatting ? super.context.getString(string.sd_card_needs_formatting) : (this.isSdCardWriteSlow ? super.context.getString(string.sd_card_write_slow) : super.context.getString(string.sd_card_remaining_space, new Object[]{this.sdCardRemainingSpace})))))))))) : super.context.getString(string.sd_card_invalid)))));
//    }
//
//    private String updateInternalStorageItemStr() {
//        String var1 = "";
//        if (this.isInternalStorageSupported) {
//            if (!this.isInternalStorageInserted) {
//                var1 = super.context.getString(string.internal_storage_missing);
//            } else if (this.isInternalStorageFull) {
//                var1 = super.context.getString(string.internal_storage_full);
//            } else if (this.isInternalStorageSlow) {
//                var1 = super.context.getString(string.internal_storage_slow);
//            } else if (this.isInternalStorageValid && !this.isInternalStorageIllegal) {
//                if (this.isInternalStorageWriteProtected) {
//                    var1 = super.context.getString(string.internal_storage_write_protect);
//                } else if (!this.isInternalStorageFormatted) {
//                    var1 = super.context.getString(string.internal_storage_not_formatted);
//                } else if (this.isInternalStorageFormatting) {
//                    var1 = super.context.getString(string.internal_storage_formatting);
//                } else if (this.isInternalStorageBusy) {
//                    var1 = super.context.getString(string.internal_storage_busy);
//                } else if (this.isInternalStorageHasUnknownError) {
//                    var1 = super.context.getString(string.internal_storage_unknown_error);
//                } else if (this.isInternalStorageInitializing) {
//                    var1 = super.context.getString(string.internal_storage_initial);
//                } else {
//                    var1 = super.context.getString(string.internal_storage_remaining_space, new Object[]{this.internalStorageRemainingSpace});
//                }
//            } else {
//                var1 = super.context.getString(string.internal_storage_invalid);
//            }
//        }
//
//        return var1;
//    }
//
//    @ColorInt
//    private int updateVisionItemColor() {
//        return this.isObstacleAvoidanceEnabled ? -16711936 : this.getResources().getColor(color.yellow);
//    }
//
//    @ColorInt
//    private int updateSdCardItemColor() {
//        return (this.sdCardRemainingSpace != 0 || this.isUSBConnected) && !this.isSdCardFull && !this.isSdCardSlow && this.isSdCardValid && !this.isSdCardIllegal && !this.isSdCardWriteProtected && this.isSdCardFormatted && !this.isSdCardFormatting && !this.isSdCardBusy && !this.isSdCardHasUnknownError && !this.isSdCardInitializing && !this.isSdCardRepairingFiles && !this.sdCardNeedsFormatting && !this.isSdCardWriteSlow ? -16711936 : this.getResources().getColor(color.yellow);
//    }
//
//    @ColorInt
//    private int updateInternalStorageItemColor() {
//        return this.internalStorageRemainingSpace != 0 && !this.isInternalStorageFull && !this.isInternalStorageSlow && this.isInternalStorageValid && !this.isInternalStorageIllegal && !this.isInternalStorageWriteProtected && this.isInternalStorageFormatted && !this.isInternalStorageFormatting && !this.isInternalStorageBusy && !this.isInternalStorageHasUnknownError && !this.isInternalStorageInitializing ? -16711936 : this.getResources().getColor(color.yellow);
//    }
//
//    private void updateMaxFlightDistanceItem() {
//        c var1;
//        if ((var1 = this.maxFlightRadiusItem) != null) {
//            if (this.isMaxFlightRadiusEnabled) {
//                var1.b(this.getResources().getString(string.app_disable));
//                this.maxFlightRadiusItem.h(this.maxFlightRadiusRange);
//                this.maxFlightRadiusItem.d(this.maxFlightRadiusValue + this.maxFlightRadiusUnit);
//                this.maxFlightRadiusItem.a(-16711936);
//            } else {
//                var1.b(this.getResources().getString(string.app_enable));
//                this.maxFlightRadiusItem.h("");
//            }
//
//            this.maxFlightRadiusItem.e(this.isMaxFlightRadiusEnabled);
//            this.maxFlightRadiusItem.d(this.isMaxFlightRadiusEnabled);
//            dji.ux.a.c var10000 = super.adapter;
//            var10000.notifyItemChanged(var10000.b(this.maxFlightRadiusItem));
//        }
//
//    }
//
//    private void updateMaxAltitudeItem() {
//        c var1;
//        if ((var1 = this.maxAltitudeItem) != null) {
//            var1.b(this.isNoviceModeEnabled ^ true);
//            if (this.isNoviceModeEnabled) {
//                this.maxAltitudeItem.a(this.getResources().getColor(color.light_gray));
//                this.maxAltitudeItem.f(0);
//                this.maxAltitudeItem.h("");
//            } else {
//                this.maxAltitudeItem.d(this.maxAltitudeValue + this.maxAltitudeUnit);
//                this.maxAltitudeItem.a(-16711936);
//                int var2;
//                if (this.inputMaxAltitude != (var2 = this.maxAltitudeValue) && var2 == 120) {
//                    this.inputMaxAltitude = var2;
//                    this.showWarningZoneAlert();
//                }
//            }
//
//            dji.ux.a.c var10000 = super.adapter;
//            var10000.notifyItemChanged(var10000.b(this.maxAltitudeItem));
//        }
//
//    }
//
//    private void updateTravelModeItem() {
//        LandingGearMode var1;
//        if ((var1 = this.landingGearMode) != null && var1 != LandingGearMode.UNKNOWN) {
//            if (var1 == LandingGearMode.TRANSPORT) {
//                this.travelModeItem.c(super.context.getString(string.exit_travel_mode));
//            } else {
//                this.travelModeItem.c(super.context.getString(string.enter_travel_mode));
//            }
//        }
//
//    }
//
//    private void showWarningZoneAlert() {
//        AlertDialog var10000 = (new AlertDialog.Builder(this.getContext())).setCancelable(true).setTitle(string.app_warning).setMessage(string.max_altitude_warning_zone_message).setPositiveButton(string.app_ok, new OnClickListener() {
//            public void onClick(DialogInterface var1, int var2) {
//                var1.dismiss();
//            }
//        }).create();
//        var10000.getWindow().setFlags(8, 8);
//        var10000.show();
//    }
//
//    private boolean isDoneActionClicked(int var1, KeyEvent var2) {
//        return var1 == 3 || var1 == 6 || var2 != null && var2.getAction() == 0 && var2.getKeyCode() == 66;
//    }
//
//    private void setMaxFlightDistance(String var1) {
//        if (var1 != null && !var1.isEmpty() && DJISDKManager.getInstance().hasSDKRegistered() && !(var1 = var1.substring(0, var1.indexOf(this.maxFlightRadiusUnit))).isEmpty()) {
//            int var2;
//            if ((var2 = this.isInRange(this.flightRadiusMinLimit, this.flightRadiusMaxLimit, Integer.valueOf(var1))) == this.maxFlightRadiusValue) {
//                this.updateMaxFlightDistanceItem();
//                return;
//            }
//
//            KeyManager.getInstance().setValue(this.maxFlightRadiusKey, var2, new SetCallback() {
//                public void onSuccess() {
//                    Toast.makeText(AiriaPreFlightCheckListPanel.this.getContext(), AiriaPreFlightCheckListPanel.this.getResources().getString(string.app_set_value_successful), 1).show();
//                }
//
//                public void onFailure(@NonNull DJIError var1) {
//                    Toast.makeText(AiriaPreFlightCheckListPanel.this.getContext(), AiriaPreFlightCheckListPanel.this.getResources().getString(string.app_set_value_failed), 1).show();
//                    AiriaPreFlightCheckListPanel.this.getHandler().post(new Runnable() {
//                        public void run() {
//                            AiriaPreFlightCheckListPanel.this.maxFlightRadiusItem.d(AiriaPreFlightCheckListPanel.this.maxFlightRadiusValue + AiriaPreFlightCheckListPanel.this.maxFlightRadiusUnit);
//                            AiriaPreFlightCheckListPanel.this.updateMaxFlightDistanceItem();
//                        }
//                    });
//                }
//            });
//        }
//
//    }
//
//    private void verifyAndSetMaxAltitude(String var1) {
//        if (var1 != null && !var1.isEmpty() && DJISDKManager.getInstance().hasSDKRegistered()) {
//            if (var1.indexOf(this.maxAltitudeUnit) > 0) {
//                var1 = var1.substring(0, var1.indexOf(this.maxAltitudeUnit));
//            }
//
//            if (!var1.isEmpty()) {
//                this.inputMaxAltitude = Integer.valueOf(var1);
//                this.inputMaxAltitude = this.isInRange(this.flightAltitudeMinLimit, this.flightAltitudeMaxLimit, Integer.valueOf(this.inputMaxAltitude));
//                int var2;
//                if ((var2 = this.inputMaxAltitude) == this.maxAltitudeValue) {
//                    this.updateMaxAltitudeItem();
//                    return;
//                }
//
//                if (var2 > 120) {
//                    AlertDialog.Builder var10000 = new AlertDialog.Builder(this.getContext());
//                    var10000.setTitle(string.app_warning).setMessage(string.max_altitude_faa_message).setPositiveButton(string.app_agree, new OnClickListener() {
//                        public void onClick(DialogInterface var1, int var2) {
//                            AiriaPreFlightCheckListPanel.this.setMaxAltitude();
//                        }
//                    }).setNegativeButton(string.app_refuse, new OnClickListener() {
//                        public void onClick(DialogInterface var1, int var2) {
//                            var1.dismiss();
//                        }
//                    }).setCancelable(true);
//                    var10000.create().show();
//                } else {
//                    this.setMaxAltitude();
//                }
//            }
//        }
//
//    }
//
//    private void setMaxAltitude() {
//        if (DJISDKManager.getInstance().hasSDKRegistered()) {
//            KeyManager.getInstance().setValue(this.maxAltitudeKey, this.inputMaxAltitude, new SetCallback() {
//                public void onSuccess() {
//                    Handler var10000 = AiriaPreFlightCheckListPanel.this.getHandler();
//                    AiriaPreFlightCheckListPanel var10003 = AiriaPreFlightCheckListPanel.this;
//                    var10000.post(var10003.new MessageRunnable(var10003.getResources().getString(string.app_set_value_successful)));
//                }
//
//                public void onFailure(@NonNull DJIError var1) {
//                    Handler var10001 = AiriaPreFlightCheckListPanel.this.getHandler();
//                    AiriaPreFlightCheckListPanel var10004 = AiriaPreFlightCheckListPanel.this;
//                    var10001.post(var10004.new MessageRunnable(var10004.getResources().getString(string.app_set_value_failed)));
//                    AiriaPreFlightCheckListPanel.this.getHandler().post(new Runnable() {
//                        public void run() {
//                            AiriaPreFlightCheckListPanel.this.maxAltitudeItem.d(AiriaPreFlightCheckListPanel.this.maxAltitudeValue + AiriaPreFlightCheckListPanel.this.maxAltitudeUnit);
//                            AiriaPreFlightCheckListPanel.this.updateMaxAltitudeItem();
//                        }
//                    });
//                }
//            });
//        }
//
//    }
//
//    private void formatSDCard() {
//        if (DJISDKManager.getInstance().hasSDKRegistered()) {
//            SlidingDialog var1;
//            if ((var1 = this.formatSDCardDlg) != null) {
//                if (!var1.isShowing()) {
//                    this.formatSDCardDlg.show();
//                }
//
//                return;
//            }
//
//            SlidingDialog.OnEventListener var2;
//            var2 = new SlidingDialog.OnEventListener() {
//                public void onRightBtnClick(DialogInterface var1, int var2) {
//                    var1.dismiss();
//                    k.b(AiriaPreFlightCheckListPanel.this.getContext());
//                }
//
//                public void onLeftBtnClick(DialogInterface var1, int var2) {
//                    var1.dismiss();
//                }
//
//                public void onCbChecked(DialogInterface var1, boolean var2, int var3) {
//                }
//            }.<init>();
//            this.formatSDCardDlg = H.a(this.getContext(), this.getContext().getString(string.camera_setting_format_sdcard_confirm), var2);
//        }
//
//    }
//
//    private void formatInternalStorage() {
//        if (DJISDKManager.getInstance().hasSDKRegistered()) {
//            SlidingDialog.OnEventListener var1;
//            var1 = new SlidingDialog.OnEventListener() {
//                public void onRightBtnClick(DialogInterface var1, int var2) {
//                    var1.dismiss();
//                    k.a(AiriaPreFlightCheckListPanel.this.getContext());
//                }
//
//                public void onLeftBtnClick(DialogInterface var1, int var2) {
//                    var1.dismiss();
//                }
//
//                public void onCbChecked(DialogInterface var1, boolean var2, int var3) {
//                }
//            }.<init>();
//            H.a(this.getContext(), this.getContext().getString(string.camera_setting_format_internal_storage_confirm), var1);
//        }
//
//    }
//
//    private void calibrateCompass() {
//        if (DJISDKManager.getInstance().hasSDKRegistered()) {
//            SlidingDialog var1;
//            if ((var1 = this.calibrateCompassDlg) != null) {
//                if (!var1.isShowing()) {
//                    this.calibrateCompassDlg.show();
//                }
//
//                return;
//            }
//
//            SlidingDialog.OnEventListener var2;
//            var2 = new SlidingDialog.OnEventListener() {
//                public void onRightBtnClick(DialogInterface var1, int var2) {
//                    var1.dismiss();
//                    CompassCalibratingWorkFlow.startCalibration((ActionCallback)null);
//                    AiriaPreFlightCheckListPanel.this.setVisibility(8);
//                }
//
//                public void onLeftBtnClick(DialogInterface var1, int var2) {
//                    var1.dismiss();
//                }
//
//                public void onCbChecked(DialogInterface var1, boolean var2, int var3) {
//                }
//            }.<init>();
//            this.calibrateCompassDlg = H.a(this.getContext(), this.getContext().getString(string.compass_calibration_confirm), var2);
//        }
//
//    }
//
//    private void toggleTransportMode() {
//        if (DJISDKManager.getInstance().hasSDKRegistered()) {
//            if (this.landingGearMode != LandingGearMode.TRANSPORT) {
//                SlidingDialog.OnEventListener var1;
//                var1 = new SlidingDialog.OnEventListener() {
//                    public void onRightBtnClick(DialogInterface var1, int var2) {
//                        var1.dismiss();
//                        KeyManager.getInstance().performAction(FlightControllerKey.create(FlightControllerKey.ENTER_TRANSPORT_MODE), new ActionCallback() {
//                            public void onSuccess() {
//                            }
//
//                            public void onFailure(@NonNull DJIError var1) {
//                                Toast.makeText(AiriaPreFlightCheckListPanel.access$1900(AiriaPreFlightCheckListPanel.this), var1.getDescription(), 0).show();
//                            }
//                        }, new Object[0]);
//                    }
//
//                    public void onLeftBtnClick(DialogInterface var1, int var2) {
//                        var1.dismiss();
//                    }
//
//                    public void onCbChecked(DialogInterface var1, boolean var2, int var3) {
//                    }
//                }.<init>();
//                H.a(this.getContext(), this.getContext().getString(string.enter_travel_mode_message), var1);
//            } else {
//                KeyManager.getInstance().performAction(FlightControllerKey.create(FlightControllerKey.EXIT_TRANSPORT_MODE), new ActionCallback() {
//                    public void onSuccess() {
//                    }
//
//                    public void onFailure(@NonNull DJIError var1) {
//                        Toast.makeText(AiriaPreFlightCheckListPanel.access$2000(AiriaPreFlightCheckListPanel.this), var1.getDescription(), 0).show();
//                    }
//                }, new Object[0]);
//            }
//        }
//
//    }
//
//    private int isInRange(int var1, int var2, int var3) {
//        if (var1 >= var3) {
//            Toast.makeText(this.getContext(), this.getResources().getString(string.exceed_min_message), 0).show();
//            return var1;
//        } else if (var2 <= var3) {
//            Toast.makeText(this.getContext(), this.getResources().getString(string.exceed_max_message), 0).show();
//            return var2;
//        } else {
//            return var3;
//        }
//    }
//
//    public void updateTitle(TextView var1) {
//        if (var1 != null) {
//            var1.setText(string.aircraft_status);
//        }
//
//    }
//
//    public boolean shouldTrack() {
//        return true;
//    }
//
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        int var4 = H.a(var1, var2, styleable.AiriaPreFlightCheckListPanel, styleable.AiriaPreFlightCheckListPanel_excludeItem, 0);
//        this.setBackgroundColor(-16777216);
//        super.adapter = new dji.ux.a.c(this, this);
//        this.initItems(super.adapter, var4);
//        super.adapter.b(true);
//        super.contentList.setHasFixedSize(true);
//        super.contentList.setAdapter(super.adapter);
//        super.contentList.setLayoutManager(new LinearLayoutManager(var1));
//        if (!this.isInEditMode()) {
//            this.fpvTipObservable = LogicEventBus.getInstance().register(FPVTipEvent.class).observeOn(Schedulers.computation());
//            this.gimbalObservable = LogicEventBus.getInstance().register(GimbalEvent.class).observeOn(Schedulers.computation());
//            this.visionObservable = LogicEventBus.getInstance().register(VisionLogic.VisionEvent.class).observeOn(Schedulers.computation());
//            this.radioObservable = LogicEventBus.getInstance().register(RadioChannelQualityEvent.class).observeOn(Schedulers.computation());
//            this.imuObservable = LogicEventBus.getInstance().register(IMUEvent.class).observeOn(Schedulers.computation());
//            this.escObservable = LogicEventBus.getInstance().register(ESCEvent.class).observeOn(Schedulers.computation());
//            this.compassObservable = LogicEventBus.getInstance().register(CompassEvent.class).observeOn(Schedulers.computation());
//            this.batteryObservable = LogicEventBus.getInstance().register(BatteryEvent.class).observeOn(Schedulers.computation());
//        }
//    }
//
//    public void initKey() {
//        this.intelligentFlightAssistantKey = FlightControllerKey.createFlightAssistantKey(FlightControllerKey.INTELLIGENT_FLIGHT_ASSISTANT_IS_USERAVOID_ENABLE);
//        this.addDependentKey(this.intelligentFlightAssistantKey);
//        this.flightModeStringKey = FlightControllerKey.create(FlightControllerKey.FLIGHT_MODE_STRING);
//        this.addDependentKey(this.flightModeStringKey);
//        this.remoteControllerModeKey = RemoteControllerKey.create(RemoteControllerKey.AIRCRAFT_MAPPING_STYLE);
//        this.addDependentKey(this.remoteControllerModeKey);
//        this.remoteControllerBatteryKey = RemoteControllerKey.create(RemoteControllerKey.BATTERY_STATE);
//        this.addDependentKey(this.remoteControllerBatteryKey);
//        this.aircraftBatteryTempKey = BatteryKey.create(BatteryKey.TEMPERATURE);
//        this.addDependentKey(this.aircraftBatteryTempKey);
//        this.sdCardRemainingSpaceKey = CameraKey.create(CameraKey.SDCARD_REMAINING_SPACE_IN_MB);
//        this.addDependentKey(this.sdCardRemainingSpaceKey);
//        this.sdCardInsertedKey = CameraKey.create(CameraKey.SDCARD_IS_INSERTED);
//        this.addDependentKey(this.sdCardInsertedKey);
//        this.sdCardFullKey = CameraKey.create(CameraKey.SDCARD_IS_FULL);
//        this.addDependentKey(this.sdCardFullKey);
//        this.sdCardSlowKey = CameraKey.create(CameraKey.SDCARD_IS_SLOW);
//        this.addDependentKey(this.sdCardSlowKey);
//        this.sdCardValidKey = CameraKey.create(CameraKey.SDCARD_IS_VERIFIED);
//        this.addDependentKey(this.sdCardValidKey);
//        this.sdCardIllegalKey = CameraKey.create(CameraKey.SDCARD_IS_INVALID_FORMAT);
//        this.addDependentKey(this.sdCardIllegalKey);
//        this.sdCardReadOnlyKey = CameraKey.create(CameraKey.SDCARD_IS_READ_ONLY);
//        this.addDependentKey(this.sdCardReadOnlyKey);
//        this.sdCardIsFormattedKey = CameraKey.create(CameraKey.SDCARD_IS_FORMATTED);
//        this.addDependentKey(this.sdCardIsFormattedKey);
//        this.sdCardFormattingKey = CameraKey.create(CameraKey.SDCARD_IS_FORMATTING);
//        this.addDependentKey(this.sdCardFormattingKey);
//        this.sdCardBusyKey = CameraKey.create(CameraKey.SDCARD_IS_BUSY);
//        this.addDependentKey(this.sdCardBusyKey);
//        this.sdCardHasErrorKey = CameraKey.create(CameraKey.SDCARD_HAS_ERROR);
//        this.addDependentKey(this.sdCardHasErrorKey);
//        this.sdCardInitializingKey = CameraKey.create(CameraKey.SDCARD_IS_INITIALIZING);
//        this.addDependentKey(this.sdCardInitializingKey);
//        this.sdCardRepairingFilesKey = CameraKey.create(CameraKey.SDCARD_IS_REPAIRING_FILES);
//        this.addDependentKey(this.sdCardRepairingFilesKey);
//        this.sdCardNeedsFormattingKey = CameraKey.create(CameraKey.SDCARD_NEEDS_FORMATTING);
//        this.addDependentKey(this.sdCardNeedsFormattingKey);
//        this.sdCardWriteSlowKey = CameraKey.create(CameraKey.SDCARD_IS_WRITE_SLOW);
//        this.addDependentKey(this.sdCardWriteSlowKey);
//        this.sdUSBConnectedKey = CameraKey.create(CameraKey.SDCARD_IS_CONNECTED_TO_PC);
//        this.addDependentKey(this.sdUSBConnectedKey);
//        this.sdCardKeys = new ArrayList();
//        List var10068 = this.sdCardKeys;
//        DJIKey[] var1;
//        DJIKey[] var10069 = var1 = new DJIKey[16];
//        var1[0] = this.sdCardRemainingSpaceKey;
//        var1[1] = this.sdCardInsertedKey;
//        var1[2] = this.sdCardFullKey;
//        var1[3] = this.sdCardSlowKey;
//        var1[4] = this.sdCardValidKey;
//        var1[5] = this.sdCardIllegalKey;
//        var1[6] = this.sdCardReadOnlyKey;
//        var1[7] = this.sdCardIsFormattedKey;
//        var1[8] = this.sdCardFormattingKey;
//        var1[9] = this.sdCardBusyKey;
//        var1[10] = this.sdCardHasErrorKey;
//        var1[11] = this.sdCardInitializingKey;
//        var1[12] = this.sdCardRepairingFilesKey;
//        var1[13] = this.sdCardNeedsFormattingKey;
//        var1[14] = this.sdCardWriteSlowKey;
//        var10069[15] = this.sdUSBConnectedKey;
//        var10068.addAll(Arrays.asList(var10069));
//        this.connectionKey = ProductKey.create(ProductKey.CONNECTION);
//        this.addDependentKey(this.connectionKey);
//        this.noviceModeEnabledKey = FlightControllerKey.create(FlightControllerKey.NOVICE_MODE_ENABLED);
//        this.addDependentKey(this.noviceModeEnabledKey);
//        this.maxAltitudeKey = FlightControllerKey.create(FlightControllerKey.MAX_FLIGHT_HEIGHT);
//        this.addDependentKey(this.maxAltitudeKey);
//        this.maxAltitudeRangeKey = FlightControllerKey.create(FlightControllerKey.MAX_FLIGHT_HEIGHT_RANGE);
//        this.addDependentKey(this.maxAltitudeRangeKey);
//        this.maxFlightRadiusEnabledKey = FlightControllerKey.create(FlightControllerKey.MAX_FLIGHT_RADIUS_ENABLED);
//        this.addDependentKey(this.maxFlightRadiusEnabledKey);
//        this.maxFlightRadiusKey = FlightControllerKey.create(FlightControllerKey.MAX_FLIGHT_RADIUS);
//        this.addDependentKey(this.maxFlightRadiusKey);
//        this.maxFlightRadiusRangeKey = FlightControllerKey.create(FlightControllerKey.MAX_FLIGHT_RADIUS_RANGE);
//        this.addDependentKey(this.maxFlightRadiusRangeKey);
//        this.isInternalStorageSupportedKey = CameraKey.create(CameraKey.IS_INTERNAL_STORAGE_SUPPORTED);
//        this.addDependentKey(this.isInternalStorageSupportedKey);
//        this.internalStorageRemainingSpaceKey = CameraKey.create(CameraKey.INNERSTORAGE_REMAINING_SPACE_IN_MB);
//        this.addDependentKey(this.internalStorageRemainingSpaceKey);
//        this.internalStorageInsertedKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_INSERTED);
//        this.addDependentKey(this.internalStorageInsertedKey);
//        this.internalStorageFullKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_FULL);
//        this.addDependentKey(this.internalStorageFullKey);
//        this.internalStorageSlowKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_SLOW);
//        this.addDependentKey(this.internalStorageSlowKey);
//        this.internalStorageValidKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_VERIFIED);
//        this.addDependentKey(this.internalStorageValidKey);
//        this.internalStorageIllegalKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_INVALID_FORMAT);
//        this.addDependentKey(this.internalStorageIllegalKey);
//        this.internalStorageReadOnlyKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_READ_ONLY);
//        this.addDependentKey(this.internalStorageReadOnlyKey);
//        this.internalStorageIsFormattedKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_FORMATTED);
//        this.addDependentKey(this.internalStorageIsFormattedKey);
//        this.internalStorageFormattingKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_FORMATTING);
//        this.addDependentKey(this.internalStorageFormattingKey);
//        this.internalStorageBusyKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_BUSY);
//        this.addDependentKey(this.internalStorageBusyKey);
//        this.internalStorageHasErrorKey = CameraKey.create(CameraKey.INNERSTORAGE_HAS_ERROR);
//        this.addDependentKey(this.internalStorageHasErrorKey);
//        this.internalStorageInitializingKey = CameraKey.create(CameraKey.INNERSTORAGE_IS_INITIALIZING);
//        this.addDependentKey(this.internalStorageInitializingKey);
//        this.internalStorageKeys = new ArrayList();
//        List var10006 = this.internalStorageKeys;
//        DJIKey[] var10007 = var1 = new DJIKey[12];
//        var1[0] = this.internalStorageRemainingSpaceKey;
//        var1[1] = this.internalStorageInsertedKey;
//        var1[2] = this.internalStorageFullKey;
//        var1[3] = this.internalStorageSlowKey;
//        var1[4] = this.internalStorageValidKey;
//        var1[5] = this.internalStorageIllegalKey;
//        var1[6] = this.internalStorageReadOnlyKey;
//        var1[7] = this.internalStorageIsFormattedKey;
//        var1[8] = this.internalStorageFormattingKey;
//        var1[9] = this.internalStorageBusyKey;
//        var1[10] = this.internalStorageHasErrorKey;
//        var10007[11] = this.internalStorageInitializingKey;
//        var10006.addAll(Arrays.asList(var10007));
//        this.isLandingGearMovableKey = FlightControllerKey.create(FlightControllerKey.IS_LANDING_GEAR_MOVABLE);
//        this.addDependentKey(this.isLandingGearMovableKey);
//        this.landingGearModeKey = FlightControllerKey.create(FlightControllerKey.LANDING_GEAR_MODE);
//        this.addDependentKey(this.landingGearModeKey);
//    }
//
//    public void transformValue(Object var1, DJIKey var2) {
//        int var3 = -16711936;
//        c var4;
//        if (var2.equals(this.flightModeStringKey) && (var4 = this.flightItem) != null) {
//            var4.h((String)var1);
//            this.flightItem.f(var3);
//        } else if (var2.equals(this.remoteControllerModeKey) && (var4 = this.remoteModeItem) != null) {
//            var4.h(this.getRemoteControllerModeName((AircraftMappingStyle)var1));
//            this.remoteModeItem.f(var3);
//        } else if (var2.equals(this.remoteControllerBatteryKey) && this.rcBatteryItem != null) {
//            int var7;
//            if ((var7 = ((BatteryState)var1).getRemainingChargeInPercent()) < 20) {
//                var3 = -65536;
//            }
//
//            this.rcBatteryItem.f(var3);
//            this.rcBatteryItem.h(var7 + "%");
//        } else if (var2.equals(this.aircraftBatteryTempKey) && (var4 = this.airBatteryTemp) != null) {
//            AiriaPreFlightCheckListPanel var10000 = this;
//            StringBuilder var10002 = new StringBuilder();
//            Locale var10003 = Locale.getDefault();
//            Object[] var5;
//            (var5 = new Object[1])[0] = (Float)var1;
//            var4.h(var10002.append(String.format(var10003, "%.1f", var5)).append("° C").toString());
//            var10000.airBatteryTemp.f(var3);
//        } else if (this.sdCardKeys.contains(var2) && this.sdCardItem != null) {
//            this.initSdCardField(var1, var2);
//            this.sdCardItem.h(this.updateSdCardItemStr());
//            this.sdCardItem.f(this.updateSdCardItemColor());
//            this.sdCardItem.a(this.isSdCardInserted);
//        } else if (var2.equals(this.intelligentFlightAssistantKey) && this.visionItem != null) {
//            this.isObstacleAvoidanceEnabled = (Boolean)var1;
//            this.visionItem.h(this.updateVisionItemStr());
//            this.visionItem.f(this.updateVisionItemColor());
//        } else if (var2.equals(this.connectionKey)) {
//            this.isProductConnected = (Boolean)var1;
//        } else if (var2.equals(this.noviceModeEnabledKey)) {
//            this.isNoviceModeEnabled = (Boolean)var1;
//        } else if (var2.equals(this.maxAltitudeKey) && this.maxAltitudeItem != null) {
//            this.maxAltitudeValue = (Integer)var1;
//        } else {
//            DJIParamMinMaxCapability var6;
//            if (var2.equals(this.maxAltitudeRangeKey) && this.maxAltitudeItem != null) {
//                this.flightAltitudeMinLimit = (Integer)(var6 = (DJIParamMinMaxCapability)var1).getMin();
//                this.flightAltitudeMaxLimit = (Integer)var6.getMax();
//                this.maxAltitudeRange = this.getResources().getString(string.preflight_range, new Object[]{this.flightAltitudeMinLimit, this.flightAltitudeMaxLimit});
//                this.maxAltitudeItem.h(this.maxAltitudeRange);
//                this.maxAltitudeItem.f(-7829368);
//            } else if (var2.equals(this.maxFlightRadiusRangeKey) && this.maxFlightRadiusItem != null) {
//                this.flightRadiusMinLimit = (Integer)(var6 = (DJIParamMinMaxCapability)var1).getMin();
//                this.flightRadiusMaxLimit = (Integer)var6.getMax();
//                this.maxFlightRadiusRange = this.getResources().getString(string.preflight_range, new Object[]{this.flightRadiusMinLimit, this.flightRadiusMaxLimit});
//                this.maxFlightRadiusItem.h(this.maxFlightRadiusRange);
//                this.maxFlightRadiusItem.f(-7829368);
//                this.maxFlightRadiusItem.a(true);
//            } else if (var2.equals(this.maxFlightRadiusEnabledKey)) {
//                this.isMaxFlightRadiusEnabled = (Boolean)var1;
//            } else if (var2.equals(this.maxFlightRadiusKey) && this.maxFlightRadiusItem != null) {
//                this.maxFlightRadiusValue = (Integer)var1;
//            } else if (var2.equals(this.isInternalStorageSupportedKey)) {
//                this.isInternalStorageSupported = (Boolean)var1;
//            } else if (this.internalStorageKeys.contains(var2) && this.internalStorageItem != null) {
//                this.initInternalStorageField(var1, var2);
//                this.internalStorageItem.h(this.updateInternalStorageItemStr());
//                this.internalStorageItem.f(this.updateInternalStorageItemColor());
//                this.internalStorageItem.a(this.isInternalStorageInserted);
//            } else if (var2.equals(this.isLandingGearMovableKey)) {
//                this.isLandingGearMovable = (Boolean)var1;
//            } else if (var2.equals(this.landingGearModeKey)) {
//                this.landingGearMode = (LandingGearMode)var1;
//                this.updateTravelModeItem();
//            }
//        }
//
//    }
//
//    public void updateWidget(DJIKey var1) {
//        if (var1.equals(this.connectionKey)) {
//            if (this.isProductConnected) {
//                this.restoreConnectStatus();
//            } else {
//                this.updateDisconnectStatus();
//            }
//        } else {
//            c var2;
//            if (var1.equals(this.flightModeStringKey)) {
//                if ((var2 = this.flightItem) == null) {
//                    return;
//                }
//            } else if (var1.equals(this.remoteControllerModeKey)) {
//                if ((var2 = this.remoteModeItem) == null) {
//                    return;
//                }
//            } else if (var1.equals(this.remoteControllerBatteryKey)) {
//                if ((var2 = this.rcBatteryItem) == null) {
//                    return;
//                }
//            } else if (var1.equals(this.aircraftBatteryTempKey)) {
//                if ((var2 = this.airBatteryTemp) == null) {
//                    return;
//                }
//            } else if (this.sdCardKeys.contains(var1)) {
//                if ((var2 = this.sdCardItem) == null) {
//                    return;
//                }
//            } else if (var1.equals(this.intelligentFlightAssistantKey)) {
//                if ((var2 = this.visionItem) == null) {
//                    return;
//                }
//            } else {
//                label119: {
//                    if (!var1.equals(this.maxAltitudeKey) && !var1.equals(this.noviceModeEnabledKey) && !var1.equals(this.maxAltitudeRangeKey)) {
//                        if (!var1.equals(this.maxFlightRadiusKey) && !var1.equals(this.maxFlightRadiusEnabledKey) && !var1.equals(this.maxFlightRadiusRangeKey)) {
//                            if (this.internalStorageKeys.contains(var1)) {
//                                if ((var2 = this.internalStorageItem) == null) {
//                                    return;
//                                }
//                            } else {
//                                if (!var1.equals(this.landingGearModeKey)) {
//                                    if (var1.equals(this.isLandingGearMovableKey)) {
//                                        this.updateTravelModeField();
//                                    } else if (var1.equals(this.isInternalStorageSupportedKey)) {
//                                        this.updateInternalStorageField();
//                                        return;
//                                    }
//
//                                    return;
//                                }
//
//                                if ((var2 = this.travelModeItem) == null) {
//                                    return;
//                                }
//                            }
//                            break label119;
//                        }
//
//                        this.updateMaxFlightDistanceItem();
//                        return;
//                    }
//
//                    this.updateMaxAltitudeItem();
//                    return;
//                }
//            }
//
//            dji.ux.a.c var10000 = super.adapter;
//            var10000.notifyItemChanged(var10000.b(var2));
//        }
//
//    }
//
//    public void updateSelectedItem(c var1, View var2) {
//        if (var1.equals(this.sdCardItem)) {
//            this.formatSDCard();
//        } else if (var1.equals(this.internalStorageItem)) {
//            this.formatInternalStorage();
//        } else if (var1.equals(this.compassItem)) {
//            this.calibrateCompass();
//        } else if (var1.equals(this.maxFlightRadiusItem)) {
//            if (var2 instanceof Button && DJISDKManager.getInstance().hasSDKRegistered()) {
//                KeyManager.getInstance().setValue(this.maxFlightRadiusEnabledKey, this.isMaxFlightRadiusEnabled ^ true, (SetCallback)null);
//            }
//        } else if (var1.equals(this.travelModeItem)) {
//            this.toggleTransportMode();
//        }
//
//    }
//
//    public boolean handleKeyboardAction(View var1, int var2, int var3, KeyEvent var4) {
//        EditText var5;
//        c var6;
//        if ((var6 = super.adapter.b(var2)) == this.maxFlightRadiusItem) {
//            var5 = (EditText)var1;
//            if (this.isDoneActionClicked(var3, var4)) {
//                if (var4 != null && var4.isShiftPressed()) {
//                    return false;
//                }
//
//                this.setMaxFlightDistance(var5.getText().toString());
//                var5.setCursorVisible(false);
//            }
//
//            return false;
//        } else if (var6 == this.maxAltitudeItem) {
//            var5 = (EditText)var1;
//            if (this.isDoneActionClicked(var3, var4)) {
//                if (var4 != null && var4.isShiftPressed()) {
//                    return false;
//                }
//
//                var5.setCursorVisible(false);
//                this.verifyAndSetMaxAltitude(var5.getText().toString());
//            }
//
//            return false;
//        } else {
//            return true;
//        }
//    }
//
//    protected void onWindowVisibilityChanged(int var1) {
//        super.onWindowVisibilityChanged(var1);
//        if (var1 != 0) {
//            if (var1 == 4 || var1 == 8) {
//                this.unregisterEvent();
//            }
//        } else {
//            this.registerEvent();
//        }
//
//    }
//
//    private class MessageRunnable implements Runnable {
//        private String message;
//
//        public MessageRunnable(String var2) {
//            this.message = var2;
//        }
//
//        public void run() {
//            Toast.makeText(AiriaPreFlightCheckListPanel.this.getContext(), this.message, 0).show();
//        }
//    }
//
//    private static enum ExcludeItem {
//        NONE(0),
//        OVERVIEW(1),
//        FLIGHT_MODE(2),
//        COMPASS(4),
//        IMU_STATUS(8),
//        ESC_STATUS(16),
//        VISION_SENSORS(32),
//        RADIO_CHANNEL_QUALITY(64),
//        REMOTE_CONTROLLER_MODE(128),
//        AIRCRAFT_BATTERY(256),
//        REMOTE_CONTROLLER_BATTERY(512),
//        AIRCRAFT_BATTERY_TEMPERATURE(1024),
//        REMAINING_STORAGE_CAPACITY(2048),
//        GIMBAL_STATUS(4096),
//        MAX_ALTITUDE(8192),
//        MAX_FLIGHT_DISTANCE(16384),
//        REMAINING_INTERNAL_STORAGE(32768),
//        TRAVEL_MODE_STATUS(65536);
//
//        private final int value;
//
//        private ExcludeItem(int var3) {
//            this.value = var3;
//        }
//
//        static boolean isItemExcluded(int var0, AiriaPreFlightCheckListPanel.ExcludeItem var1) {
//            return (var0 & var1.value()) == var1.value;
//        }
//
//        public int value() {
//            return this.value;
//        }
//    }
//}
//
