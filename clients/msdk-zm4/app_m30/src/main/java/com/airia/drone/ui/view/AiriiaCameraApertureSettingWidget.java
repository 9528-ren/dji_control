//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.content.res.Resources;
//import android.util.AttributeSet;
//import android.view.View;
//import android.widget.FrameLayout;
//import android.widget.ImageView;
//
//import androidx.annotation.NonNull;
//
//import com.airia.drone.core.AiriaCamera;
//import com.airia.drone.ui.view.appearances.CameraApertureSettingAp;
//import com.tencent.mars.xlog.Log;
//
//import dji.common.camera.ExposureSettings;
//import dji.common.camera.SettingsDefinitions;
//import dji.common.camera.SettingsDefinitions.Aperture;
//import dji.common.camera.SettingsDefinitions.ExposureMode;
//import dji.common.error.DJIError;
//import dji.keysdk.CameraKey;
//import dji.keysdk.DJIKey;
//import dji.keysdk.KeyManager;
//import dji.keysdk.callback.GetCallback;
//import dji.keysdk.callback.SetCallback;
//import dji.log.DJILog;
//import dji.thirdparty.spinnerwheel.AbstractWheel;
//import dji.thirdparty.spinnerwheel.OnWheelChangedListener;
//import dji.thirdparty.spinnerwheel.OnWheelScrollListener;
//import dji.thirdparty.spinnerwheel.WheelHorizontalView;
//import dji.thirdparty.spinnerwheel.adapters.AbstractWheelTextAdapter;
//import dji.ux.R.array;
//import dji.ux.R.id;
//import dji.ux.R.layout;
//import dji.ux.base.FrameLayoutWidget;
//import dji.ux.c.d;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.utils.AudioUtil;
//import dji.ux.utils.CameraUtil;
//
//public class AiriiaCameraApertureSettingWidget extends FrameLayoutWidget implements OnWheelChangedListener, OnWheelScrollListener {
//    private static final String TAG = "AiriiaCameraApertureSettingWidget";
//    private static final int DISABLE_ITEM_NUM = 1;
//    private static final int ENABLE_ITEM_NUM = 7;
//    private WheelHorizontalView apertureWheel;
//    private ImageView position_mark;
//    private Aperture currentAperture;
//    private d<String> adapterAperture;
//    private int curAperturePos = 0;
//    private String[] apertureNameArray;
//    private boolean wheelScrolling;
//    private DJIKey apertureKey;
//    private Object[] apertureValueArray;
//    private DJIKey apertureRangeKey;
//    private DJIKey exposureModeKey;
//    private SettingsDefinitions.ExposureMode cameraExposureMode;
//    private DJIKey currentExposureKey;
//    private CameraKey cameraTypeKey;
//    private boolean isZ30Camera;
//    private DJIKey variableApertureSupportedKey;
//    private boolean isVariableApertureSupported;
//    private CameraApertureSettingAp widgetAppearances;
//
//    public AiriiaCameraApertureSettingWidget(Context var1) {
//        super(var1, (AttributeSet) null, 0);
//    }
//
//    public AiriiaCameraApertureSettingWidget(Context var1, AttributeSet var2) {
//        super(var1, var2, 0);
//    }
//
//    public AiriiaCameraApertureSettingWidget(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//    }
//
//    private void updateApertureArray(Object[] var1) {
//        this.apertureValueArray = var1;
//        String[] var2 = new String[var1.length];
//
//        for (int var3 = 0; var3 < var1.length; ++var3) {
//            var2[var3] = CameraUtil.apertureDisplayName((Aperture) var1[var3]);
//        }
//
//        this.apertureNameArray = var2;
//    }
//
//    private void updateApertureWheel() {
//        if (this.apertureNameArray != null) {
//            this.adapterAperture = new d(this.getContext(), this.apertureNameArray);
//            this.adapterAperture.setItemResource(layout.wheel_item_camera_set_aperture);
//            this.adapterAperture.setItemTextResource(id.camera_settings_wheel_text);
//            this.adapterAperture.setCurPos(this.curAperturePos);
//            this.apertureWheel.removeChangingListener(this);
//            this.apertureWheel.addChangingListener(this);
//            this.apertureWheel.removeScrollingListener(this);
//            this.apertureWheel.addScrollingListener(this);
//            this.apertureWheel.setViewAdapter(this.adapterAperture);
//            this.apertureWheel.setCurrentItem(this.curAperturePos);
//        }
//
//        String[] var1;
//        if ((var1 = this.apertureNameArray) != null && var1.length <= 1) {
//            this.enableApertureWheel(false);
//        }
//
//    }
//
//    private void updateWidgetOnExposureMode() {
//        SettingsDefinitions.ExposureMode var1;
//        if ((var1 = this.cameraExposureMode) != ExposureMode.PROGRAM && var1 != ExposureMode.SHUTTER_PRIORITY) {
//            if (var1 == ExposureMode.APERTURE_PRIORITY || var1 == ExposureMode.MANUAL) {
//                this.enableApertureWheel(true);
//            }
//        } else {
//            this.enableApertureWheel(false);
//        }
//
//    }
//
//    private void enableApertureWheel(boolean var1) {
//        if (var1 && this.isVariableApertureSupported) {
//            this.apertureWheel.setEnabled(true);
//            this.position_mark.setVisibility(VISIBLE);
//            this.apertureWheel.setVisibleItems(7);
//        } else {
//            this.apertureWheel.setEnabled(false);
//            this.position_mark.setVisibility(GONE);
//            this.apertureWheel.setVisibleItems(1);
//        }
//
//
//        d var2 = this.adapterAperture;
//        if (apertureWheel.getVisibleItems() > 1) {
//            var1 = true;
//        } else {
//            var1 = false;
//        }
//
//        var2.setEnable(var1);
//    }
//
//    private int positionOfAperture(Aperture var1) {
//        byte var2 = 0;
//        int var3;
//        Object[] var4;
//        if (this.apertureValueArray != null) {
//            for (var3 = 0; var3 < (var4 = this.apertureValueArray).length; ++var3) {
//                if (var4[var3] == var1) {
//                    return var3;
//                }
//            }
//        } else if (this.apertureNameArray != null) {
//            String var5 = CameraUtil.apertureDisplayName(var1);
//
//            String[] var6;
//            for (var3 = 0; var3 < (var6 = this.apertureNameArray).length; ++var3) {
//                if (var6[var3].equalsIgnoreCase(var5)) {
//                    return var3;
//                }
//            }
//        }
//
//        return var2;
//    }
//
//    private void handleApertureChanged(int var1) {
//        if (KeyManager.getInstance() != null) {
//            Object[] var2;
//            if ((var2 = this.apertureValueArray) != null && var1 < var2.length) {
//                AudioUtil.playSimpleSound(this.getContext());
//                this.curAperturePos = var1;
//                final Aperture var3;
//                this.updateAperture(var3 = (Aperture) this.apertureValueArray[this.curAperturePos]);
//                KeyManager.getInstance().setValue(apertureKey, var3, new SetCallback() {
//                    @Override
//                    public void onSuccess() {
//                        String var10000 = "Camera Aperture " + var3.name() + " set successfully";
//                        Object[] var1 = new Object[0];
//                        DJILog.d("AiriiaCameraApertureSettingWidget", var10000, var1);
//                        Log.i("AE", "set Camera Aperture to " + var3.name() + " successfully");
//                        KeyManager.getInstance().getValue(apertureKey,
//                                new GetCallback() {
//                                    @Override
//                                    public void onSuccess(@NonNull Object o) {
//                                        Log.i("AE", "get Camera Aperture = " + ((Aperture) o).name());
//
//                                    }
//
//                                    @Override
//                                    public void onFailure(@NonNull DJIError djiError) {
//                                        Log.i("AE", "get Camera Aperture fail, " + djiError.getDescription());
//
//                                    }
//                                });
//                    }
//
//                    @Override
//                    public void onFailure(@NonNull DJIError var1) {
//                        Log.i("AE", "set Camera Aperture to " + var3.name() + " fail,"
//                                + var1.getDescription());
//                        AiriiaCameraApertureSettingWidget.this.post(new Runnable() {
//                            @Override
//                            public void run() {
//                                AiriiaCameraApertureSettingWidget.this.restoreToCurrentAperture();
//                            }
//                        });
//                        Object[] var2 = new Object[0];
//                        DJILog.d("AiriiaCameraApertureSettingWidget", "Failed to set Camera Aperture", var2);
//                        KeyManager.getInstance().getValue(AiriiaCameraApertureSettingWidget.this.apertureKey,
//                                new GetCallback() {
//                                    @Override
//                                    public void onSuccess(@NonNull Object o) {
//                                        Log.i("AE", "get Camera Aperture = " + ((Aperture) o).name());
//
//                                    }
//
//                                    @Override
//                                    public void onFailure(@NonNull DJIError djiError) {
//                                        Log.i("AE", "get Camera Aperture fail, " + djiError.getDescription());
//
//                                    }
//                                });
//                    }
//                });
//            }
//
//        }
//    }
//
//    private void restoreToCurrentAperture() {
//        if (currentAperture != null) {
//            this.updateAperture(currentAperture);
//        }
//
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        if (this.widgetAppearances == null) {
//            this.widgetAppearances = new CameraApertureSettingAp();
//        }
//
//        return this.widgetAppearances;
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        this.apertureWheel = (WheelHorizontalView) this.findViewById(id.wheelview_camera_settings_aperture);
//        this.position_mark = (ImageView) this.findViewById(id.imageview_aperture_wheel_position);
//        this.apertureNameArray = this.getResources().getStringArray(array.camera_aperture_array);
//        this.updateApertureWheel();
//    }
//
//    @Override
//    public void initKey() {
//        this.cameraTypeKey = CameraKey.create(CameraKey.CAMERA_TYPE, this.keyIndex);
//        this.apertureKey = CameraUtil.createCameraKeys(CameraKey.APERTURE, super.keyIndex, super.subKeyIndex);
//        this.currentExposureKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_SETTINGS, this.keyIndex, subKeyIndex);
//        this.exposureModeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_MODE, this.keyIndex, subKeyIndex);
//        this.apertureRangeKey = CameraUtil.createCameraKeys(CameraKey.APERTURE_RANGE, this.keyIndex, subKeyIndex);
//        this.variableApertureSupportedKey = CameraUtil.createCameraKeys(CameraKey.IS_ADJUSTABLE_APERTURE_SUPPORTED, keyIndex, subKeyIndex);
//        addDependentKey(this.variableApertureSupportedKey);
//        addDependentKey(this.cameraTypeKey);
//        addDependentKey(this.apertureKey);
//        addDependentKey(this.exposureModeKey);
//        addDependentKey(this.currentExposureKey);
//        addDependentKey(this.apertureRangeKey);
//    }
//
//    @Override
//    public void transformValue(Object var1, DJIKey var2) {
//        if (var2.equals(this.exposureModeKey)) {
//            this.cameraExposureMode = (SettingsDefinitions.ExposureMode) var1;
//        } else if (var2.equals(this.apertureKey)) {
//            this.currentAperture = (Aperture) var1;
//        } else if (var2.equals(this.currentExposureKey)) {
//            this.currentAperture = ((ExposureSettings) var1).getAperture();
//        } else if (var2.equals(this.apertureRangeKey)) {
//            this.updateApertureArray((Aperture[]) var1);
//        } else if (var2.equals(this.cameraTypeKey)) {
//            boolean var3;
//            if ((SettingsDefinitions.CameraType) var1 == SettingsDefinitions.CameraType.DJICameraTypeGD600) {
//                var3 = true;
//            } else {
//                var3 = false;
//            }
//
//            this.isZ30Camera = var3;
//        } else if (var2.equals(this.variableApertureSupportedKey)) {
//            this.isVariableApertureSupported = (Boolean) var1;
//            if (!this.isVariableApertureSupported) {
//                this.apertureValueArray = null;
//                this.apertureNameArray = null;
//            }
//        }
//
//    }
//
//    @Override
//    public boolean shouldTrack() {
//        return false;
//    }
//
//    @Override
//    public void updateWidget(DJIKey var1) {
//        if (var1.equals(this.exposureModeKey)) {
//            this.updateWidgetOnExposureMode();
//        } else if (var1.equals(this.apertureRangeKey)) {
//            this.updateApertureWheel();
//        } else if (!var1.equals(this.apertureKey) && !var1.equals(this.currentExposureKey)) {
//            if (var1.equals(this.cameraTypeKey)) {
//                Object var3;
//                if (this.currentAperture == null && this.isZ30Camera && (var3 = KeyManager.getInstance().getValue(this.apertureKey)) != null) {
//                    this.currentAperture = (Aperture) var3;
//                    this.updateAperture(this.currentAperture);
//                }
//            } else if (var1.equals(this.variableApertureSupportedKey)) {
//                this.enableApertureWheel(this.isVariableApertureSupported);
//            }
//        } else {
//            if (this.apertureNameArray == null || apertureNameArray.length == 1) {
//                this.updateApertureArray(new Aperture[]{this.currentAperture});
//                this.updateApertureWheel();
//            }
//
//            this.updateAperture(this.currentAperture);
//        }
//
//    }
//
//    public void updateAperture(Aperture var1) {
////        Log.i("AE","updateAperture "+var1);
////        AiriaCamera.updateAe(null,null,var1,null);
//        if (!this.wheelScrolling) {
//            this.curAperturePos = positionOfAperture(var1);
//            this.apertureWheel.setCurrentItem(this.curAperturePos);
//            this.adapterAperture.setCurPos(this.curAperturePos);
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
//    public void onScrollingFinished(AbstractWheel var1) {
//        this.wheelScrolling = false;
//        this.handleApertureChanged(var1.getCurrentItem());
//    }
//
//    @Override
//    public void onChanged(AbstractWheel var1, int var2, int var3) {
//        if (this.wheelScrolling) {
//            this.adapterAperture.setCurPos(var3);
//            this.apertureWheel.setCurrentItem(var3);
//        }
//
//    }
//}
