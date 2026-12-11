//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.util.AttributeSet;
//import android.widget.ImageView;
//import android.widget.TextView;
//
//import androidx.annotation.NonNull;
//
//import com.airia.drone.core.AiriaCamera;
//import com.airia.drone.ui.view.appearances.CameraShutterSettingAp;
//import com.tencent.mars.xlog.Log;
//
//import java.util.concurrent.atomic.AtomicBoolean;
//
//import dji.common.camera.ExposureSettings;
//import dji.common.camera.SettingsDefinitions;
//import dji.common.camera.SettingsDefinitions.ExposureMode;
//import dji.common.camera.SettingsDefinitions.ExposureState;
//import dji.common.camera.SettingsDefinitions.ShutterSpeed;
//import dji.common.error.DJIError;
//import dji.keysdk.CameraKey;
//import dji.keysdk.DJIKey;
//import dji.keysdk.KeyManager;
//import dji.keysdk.callback.GetCallback;
//import dji.keysdk.callback.SetCallback;
//import dji.log.DJILog;
//import dji.thirdparty.rx.Observable;
//import dji.thirdparty.rx.functions.Action1;
//import dji.thirdparty.rx.schedulers.Schedulers;
//import dji.thirdparty.spinnerwheel.AbstractWheel;
//import dji.thirdparty.spinnerwheel.OnWheelChangedListener;
//import dji.thirdparty.spinnerwheel.OnWheelScrollListener;
//import dji.thirdparty.spinnerwheel.WheelHorizontalView;
//import dji.thirdparty.spinnerwheel.adapters.AbstractWheelTextAdapter;
//import dji.ux.R.array;
//import dji.ux.R.color;
//import dji.ux.R.id;
//import dji.ux.R.layout;
//import dji.ux.R.string;
//import dji.ux.base.FrameLayoutWidget;
//import dji.ux.c.d;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.utils.AudioUtil;
//import dji.ux.utils.CameraUtil;
//import java.util.concurrent.atomic.AtomicBoolean;
//
//
//public class AiriaCameraShutterSettingWidget extends FrameLayoutWidget implements OnWheelScrollListener, OnWheelChangedListener {
//    private static final String TAG = "AiriaCameraShutterSettingWidget";
//    private static final int DISABLE_ITEM_NUM = 1;
//    private static final int ENABLE_ITEM_NUM = 7;
//    private CameraShutterSettingAp widgetAppearances;
//    private WheelHorizontalView shutterWheel;
//    private ImageView position_mark;
//    private DJIKey cameraShutterKey;
//    private ShutterSpeed currentShutter;
//    private ShutterWheelAdapter adapterShutter;
//    private int curShutterPos = 0;
//    private boolean wheelScrolling;
//    private SettingsDefinitions.ExposureMode exposureMode;
//    private Object[] shutterValueArray;
//    private String[] shutterNameArray;
//    private DJIKey currentExposureValueKey;
//    private  DJIKey exposureModeKey;
//    private  DJIKey shutterSpeedRangeKey;
//    private  DJIKey exposureStateKey;
//    private ExposureState exposureState;
//    private TextView shutterTitle;
//    private AtomicBoolean canSendCommand;
//
//    public AiriaCameraShutterSettingWidget(Context var1) {
//        super(var1, (AttributeSet) null, 0);
//        this.exposureState = ExposureState.UNKNOWN;
//        this.canSendCommand = new AtomicBoolean(true);
//    }
//
//    public AiriaCameraShutterSettingWidget(Context var1, AttributeSet var2) {
//        super(var1, var2, 0);
//        this.exposureState = ExposureState.UNKNOWN;
//        this.canSendCommand = new AtomicBoolean(true);
//    }
//
//    public AiriaCameraShutterSettingWidget(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//        this.exposureState = ExposureState.UNKNOWN;
//        this.canSendCommand = new AtomicBoolean(true);
//    }
//
//    private void updateShutterArray(Object[] paramArrayOfObject)
//    {
//        this.shutterValueArray = paramArrayOfObject;
//        String[] arrayOfString = new String[paramArrayOfObject.length];
//        for (int i = 0; i < paramArrayOfObject.length; i++) {
//            arrayOfString[i] = CameraUtil.shutterSpeedDisplayName((SettingsDefinitions.ShutterSpeed)paramArrayOfObject[i]);
//        }
//        this.shutterNameArray = arrayOfString;
//    }
//
//    private void updateTitleAndShutterWheelColour() {
//        if (this.exposureMode == ExposureMode.SHUTTER_PRIORITY) {
//            ExposureState var1;
//            if ((var1 = this.exposureState) == ExposureState.UNDEREXPOSED) {
//                Log.i("AE", "曝光过低");
//                this.shutterTitle.setText(string.camera_exposure_shutter_underexposed_title);
//                this.adapterShutter.setSelectColor(this.getResources().getColor(color.red));
//                this.adapterShutter.setInterval(this.curShutterPos, 2147483647);
//                return;
//            }
//
//            if (var1 == ExposureState.OVEREXPOSED) {
//                Log.i("AE", "曝光过高");
//                this.shutterTitle.setText(string.camera_exposure_shutter_overexposed_title);
//                this.adapterShutter.setSelectColor(this.getResources().getColor(color.red));
//                this.adapterShutter.setInterval(-2147483648, this.curShutterPos);
//                return;
//            }
//        }
//
//        this.shutterTitle.setText(string.camera_exposure_shutter_title);
//        this.adapterShutter.setSelectColor();
//        this.adapterShutter.resetInterval();
//    }
//
//    private void updateShutterWheel() {
//        this.adapterShutter = new ShutterWheelAdapter(this.getContext(), this.shutterNameArray);
//        this.adapterShutter.setItemResource(layout.wheel_item_camera_set_shutter);
//        this.adapterShutter.setItemTextResource(id.camera_settings_wheel_text);
//        this.adapterShutter.setCurPos(this.curShutterPos);
//        this.shutterWheel.removeChangingListener(this);
//        this.shutterWheel.addChangingListener(this);
//        this.shutterWheel.removeScrollingListener(this);
//        this.shutterWheel.addScrollingListener(this);
//        this.shutterWheel.setViewAdapter(this.adapterShutter);
//        this.shutterWheel.setCurrentItem(this.curShutterPos);
//    }
//
//    private int positionOfShutterSpeed(ShutterSpeed var1) {
//        byte var2 = 0;
//        int var3;
//        Object[] var4;
//        if (this.shutterValueArray != null) {
//            for (var3 = 0; var3 < (var4 = this.shutterValueArray).length; ++var3) {
//                if (var4[var3] == var1) {
//                    return var3;
//                }
//            }
//        } else if (this.shutterNameArray != null) {
//            String var5 = CameraUtil.shutterSpeedDisplayName(var1);
//
//            String[] var6;
//            for (var3 = 0; var3 < (var6 = this.shutterNameArray).length; ++var3) {
//                if (var6[var3].equalsIgnoreCase(var5)) {
//                    return var3;
//                }
//            }
//        }
//
//        return var2;
//    }
//
//    private void updateWidgetOnExposureMode() {
//        SettingsDefinitions.ExposureMode var1;
//        if ((var1 = this.exposureMode) != ExposureMode.PROGRAM && var1 != ExposureMode.APERTURE_PRIORITY) {
//            if (var1 == ExposureMode.SHUTTER_PRIORITY || var1 == ExposureMode.MANUAL) {
//                this.shutterWheel.setEnabled(true);
//                this.position_mark.setVisibility(VISIBLE);
//                this.shutterWheel.setVisibleItems(7);
//            }
//        } else {
//            this.shutterWheel.setEnabled(false);
//            this.position_mark.setVisibility(INVISIBLE);
//            this.shutterWheel.setVisibleItems(1);
//        }
//
//        AiriaCameraShutterSettingWidget var10000 = this;
//        ShutterWheelAdapter var2 = this.adapterShutter;
//        boolean var3;
//        if (var10000.shutterWheel.getVisibleItems() > 1) {
//            var3 = true;
//        } else {
//            var3 = false;
//        }
//
//        var2.setEnable(var3);
//    }
//
//    private void handleShutterChanged(int var1) {
//        if (KeyManager.getInstance() != null) {
//            if (this.shutterValueArray != null) {
//                AudioUtil.playSimpleSound(getContext());
//                this.curShutterPos = var1;
//                ShutterSpeed var2 = (ShutterSpeed) this.shutterValueArray[this.curShutterPos];
//                this.updateShutterSpeed(var2);
//                if (this.canSendCommand.compareAndSet(true, false)) {
//                    KeyManager.getInstance().setValue(this.cameraShutterKey, var2, new SetCallback() {
//
//                        @Override
//                        public void onSuccess() {
//                            canSendCommand.set(true);
//                            Log.i("AE", "set camera shutter to " + var2 + " successfully");
//                            KeyManager.getInstance().getValue(AiriaCameraShutterSettingWidget.this.cameraShutterKey, new GetCallback() {
//                                @Override
//                                public void onSuccess(@NonNull Object o) {
//                                    Log.i("AE", "get camera shutter = " + ((ShutterSpeed) o).name());
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError djiError) {
//                                    Log.i("AE", "get camera shutter fail, " + djiError.getDescription());
//                                }
//                            });
//                        }
//
//                        @Override
//                        public void onFailure(@NonNull DJIError var1) {
//                            Log.i("AE", "set camera shutter to " + var2 + " fail,"
//                                    + var1.getDescription());
//
//
//                            canSendCommand.set(true);
//                            AiriaCameraShutterSettingWidget.this.post(new Runnable() {
//                                @Override
//                                public void run() {
//                                    AiriaCameraShutterSettingWidget.this.restoreToCurrentShutter();
//                                }
//                            });
//                            String var10000 = "Failed to set Camera shutter: " + var1.getDescription();
//                            Object[] var2 = new Object[0];
//                            DJILog.d("AiriaCameraShutterSettingWidget", var10000, var2);
//                            KeyManager.getInstance().getValue(cameraShutterKey, new GetCallback() {
//                                @Override
//                                public void onSuccess(@NonNull Object o) {
//                                    Log.i("AE", "get camera shutter = " + ((ShutterSpeed) o).name());
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError djiError) {
//                                    Log.i("AE", "get camera shutter fail, " + djiError.getDescription());
//                                }
//                            });
//                        }
//                    });
//                }
//            }
//
//        }
//    }
//
//    private void restoreToCurrentShutter() {
//        ShutterSpeed var1;
//        if ((var1 = this.currentShutter) != null) {
//            this.updateShutterSpeed(var1);
//        }
//
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        if (this.widgetAppearances == null) {
//            this.widgetAppearances = new CameraShutterSettingAp();
//        }
//
//        return this.widgetAppearances;
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        this.shutterWheel = (WheelHorizontalView) this.findViewById(id.wheelview_camera_settings_shutter);
//        this.position_mark = (ImageView) this.findViewById(id.imageview_shutter_wheel_position);
//        this.shutterTitle = (TextView) this.findViewById(id.textview_shutter_title);
//        this.shutterNameArray = this.getResources().getStringArray(array.camera_shutter_names);
//        this.updateShutterWheel();
//    }
//
//    @Override
//    public void initKey()
//    {
//        this.cameraShutterKey = CameraUtil.createCameraKeys(CameraKey.SHUTTER_SPEED, this.keyIndex, this.subKeyIndex);
//        this.currentExposureValueKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_SETTINGS, this.keyIndex, this.subKeyIndex);
//        this.exposureModeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_MODE, this.keyIndex, this.subKeyIndex);
//        this.shutterSpeedRangeKey = CameraUtil.createCameraKeys(CameraKey.SHUTTER_SPEED_RANGE, this.keyIndex, this.subKeyIndex);
//        this.exposureStateKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_STATE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.currentExposureValueKey);
//        addDependentKey(this.cameraShutterKey);
//        addDependentKey(this.exposureModeKey);
//        addDependentKey(this.shutterSpeedRangeKey);
//        addDependentKey(this.exposureStateKey);
//    }
//
//    @Override
//    public void transformValue(Object var1, DJIKey var2) {
//        if (var2.equals(this.exposureModeKey)) {
//            this.exposureMode = (SettingsDefinitions.ExposureMode) var1;
//        } else if (var2.equals(this.cameraShutterKey)) {
//            this.currentShutter = (ShutterSpeed) var1;
//        } else if (var2.equals(this.currentExposureValueKey)) {
//            this.currentShutter = ((ExposureSettings) var1).getShutterSpeed();
//        } else if (var2.equals(this.shutterSpeedRangeKey)) {
//            this.updateShutterArray((ShutterSpeed[]) var1);
//        } else if (var2.equals(this.exposureStateKey)) {
//            this.exposureState = (ExposureState) var1;
//            Log.i("AE", "current exposureState = " + ((ExposureState) var1).name());
//
//        }
//
//    }
//
//    @Override
//    public void updateWidget(DJIKey var1) {
//        if (var1.equals(this.exposureModeKey)) {
//            this.updateWidgetOnExposureMode();
//            this.updateTitleAndShutterWheelColour();
//        } else if (!var1.equals(this.currentExposureValueKey) && !var1.equals(this.cameraShutterKey)) {
//            if (var1.equals(this.shutterSpeedRangeKey)) {
//                this.updateShutterWheel();
//            } else if (var1.equals(this.exposureStateKey)) {
//                this.updateTitleAndShutterWheelColour();
//            }
//        } else {
//            this.updateShutterSpeed(this.currentShutter);
//        }
//
//    }
//
//    public void updateShutterSpeed(ShutterSpeed var1) {
////        Log.i("AE", " updateShutterSpeed " + var1);
////        AiriaCamera.updateAe(null,null,null,var1);
//        if (var1 != null && !this.wheelScrolling) {
//            this.curShutterPos = positionOfShutterSpeed(var1);
//            this.shutterWheel.setCurrentItem(this.curShutterPos);
//            this.adapterShutter.setCurPos(this.curShutterPos);
//        }
//
//    }
//
//    @Override
//    public void onScrollingStarted(AbstractWheel var1) {
//        this.wheelScrolling = true;
//    }
//
//    @Override
//    public void onScrollingFinished(final AbstractWheel var1) {
//        this.wheelScrolling = false;
//        Observable.just(true).subscribeOn(Schedulers.computation()).subscribe(new Action1<Boolean>() {
//            @Override
//            public void call(Boolean var1x) {
//                AiriaCameraShutterSettingWidget.this.handleShutterChanged(var1.getCurrentItem());
//            }
//        });
//    }
//
//    @Override
//    public void onChanged(AbstractWheel var1, int var2, int var3) {
//        if (this.wheelScrolling) {
//            this.adapterShutter.setCurPos(var3);
//            this.shutterWheel.setCurrentItem(var3);
//        }
//
//    }
//
//    private class ShutterWheelAdapter extends d<String> {
//        public ShutterWheelAdapter(Context var2, String[] var3) {
//            super(var2, var3);
//        }
//
//        @Override
//        protected CharSequence getItemText(int var1) {
//            String var2 = (String) super.getItemText(var1);
//            if (!AiriaCameraShutterSettingWidget.this.shutterWheel.isEnabled() && !var2.contains("\"")) {
//                var2 = "1/" + var2 + "\"";
//            }
//
//            return var2;
//        }
//    }
//}
