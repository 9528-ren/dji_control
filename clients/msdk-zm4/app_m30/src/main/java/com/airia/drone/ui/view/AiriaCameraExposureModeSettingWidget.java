//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.util.AttributeSet;
//import android.view.View;
//import android.view.View.OnClickListener;
//import android.widget.FrameLayout;
//
//import androidx.annotation.NonNull;
//
//import com.airia.drone.ui.view.appearances.CameraExposureModeSettingAp;
//import com.tencent.mars.xlog.Log;
//
//import dji.common.camera.SettingsDefinitions;
//import dji.common.camera.SettingsDefinitions.ExposureMode;
//import dji.common.error.DJIError;
//import dji.keysdk.CameraKey;
//import dji.keysdk.DJIKey;
//import dji.keysdk.KeyManager;
//import dji.keysdk.callback.GetCallback;
//import dji.keysdk.callback.SetCallback;
//import dji.log.DJILog;
//import dji.ux.R.drawable;
//import dji.ux.R.id;
//import dji.ux.base.FrameLayoutWidget;
//
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.utils.CameraUtil;
//
//public class AiriaCameraExposureModeSettingWidget extends FrameLayoutWidget implements OnClickListener {
//    static final String TAG = "CameraExposureModeSettingWidget";
//    private SettingsDefinitions.ExposureMode exposureMode;
//    private FrameLayout modePLayout;
//    private DJIKey exposureModeKey;
//    private DJIKey setExposureModeKey;
//    private FrameLayout modeSLayout;
//    private FrameLayout modeALayout;
//    private FrameLayout modeMLayout;
//    private DJIKey exposureModeRangeKey;
//    private SettingsDefinitions.ExposureMode[] exposureModeRange;
//    private CameraExposureModeSettingAp widgetAppearances;
//
//    public AiriaCameraExposureModeSettingWidget(Context var1) {
//        super(var1, (AttributeSet) null, 0);
//    }
//
//    public AiriaCameraExposureModeSettingWidget(Context var1, AttributeSet var2) {
//        super(var1, var2, 0);
//    }
//
//    public AiriaCameraExposureModeSettingWidget(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//    }
//
//    private boolean rangeContains(SettingsDefinitions.ExposureMode[] var1, SettingsDefinitions.ExposureMode var2) {
//        if(var1==null){
//            return false;
//        }
//        int var4 = var1.length;
//        for (int var3 = 0; var3 < var4; ++var3) {
//            if (var1[var3].equals(var2)) {
//                return true;
//            }
//        }
//        return false;
//    }
//
//    private void updateExposureModeRange(SettingsDefinitions.ExposureMode[] var1) {
//        this.modeALayout.setEnabled(this.rangeContains(var1, ExposureMode.APERTURE_PRIORITY));
//        this.modeSLayout.setEnabled(this.rangeContains(var1, ExposureMode.SHUTTER_PRIORITY));
//        this.modeMLayout.setEnabled(this.rangeContains(var1, ExposureMode.MANUAL));
//        this.modePLayout.setEnabled(this.rangeContains(var1, ExposureMode.PROGRAM));
//    }
//
//    private void updateExposureMode(SettingsDefinitions.ExposureMode var1) {
////        Log.i("AE", "update ExposureMode" + var1.name());
//        this.modePLayout.setSelected(false);
//        this.modeMLayout.setSelected(false);
//        this.modeSLayout.setSelected(false);
//        this.modeALayout.setSelected(false);
//        if (var1 == ExposureMode.PROGRAM) {
//            if (!this.modePLayout.isSelected()) {
//                this.modePLayout.setSelected(true);
//            }
//        } else if (var1 == ExposureMode.SHUTTER_PRIORITY) {
//            if (!this.modeSLayout.isSelected()) {
//                this.modeSLayout.setSelected(true);
//            }
//        } else if (var1 == ExposureMode.APERTURE_PRIORITY) {
//            if (!this.modeALayout.isSelected()) {
//                this.modeALayout.setSelected(true);
//            }
//        } else if (var1 == ExposureMode.MANUAL && !this.modeMLayout.isSelected()) {
//            this.modeMLayout.setSelected(true);
//        }
//
//    }
//
//    private void restoreToCurrentExposureMode() {
//        if (KeyManager.getInstance() != null) {
//            Object var1;
//            if ((var1 = KeyManager.getInstance().getValue(this.exposureModeKey)) != null) {
//                this.exposureMode = (SettingsDefinitions.ExposureMode) var1;
//                this.updateExposureMode(this.exposureMode);
//            }
//
//        }
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        if (this.widgetAppearances == null) {
//            this.widgetAppearances = new CameraExposureModeSettingAp();
//        }
//
//        return this.widgetAppearances;
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        this.setBackgroundResource(drawable.camera_exposure_mode_setting_background);
//        this.modePLayout = (FrameLayout) this.findViewById(id.layout_camera_mode_p);
//        this.modeSLayout = (FrameLayout) this.findViewById(id.layout_camera_mode_s);
//        this.modeALayout = (FrameLayout) this.findViewById(id.layout_camera_mode_a);
//        this.modeMLayout = (FrameLayout) this.findViewById(id.layout_camera_mode_m);
//        this.modePLayout.setOnClickListener(this);
//        this.modeALayout.setOnClickListener(this);
//        this.modeSLayout.setOnClickListener(this);
//        this.modeMLayout.setOnClickListener(this);
//        this.modePLayout.setSelected(true);
//    }
//
//    @Override
//    public boolean shouldTrack() {
//        return false;
//    }
//
//    @Override
//    public void initKey()
//    {
//        setExposureModeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_MODE, this.keyIndex, this.subKeyIndex);
//        this.exposureModeKey = CameraKey.create(CameraKey.EXPOSURE_MODE, super.keyIndex);;
//        addDependentKey(this.exposureModeKey);
////        this.exposureModeRangeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_MODE_RANGE, this.keyIndex, this.subKeyIndex);
//        this.exposureModeRangeKey = CameraKey.create(CameraKey.EXPOSURE_MODE_RANGE, this.keyIndex);
//        addDependentKey(this.exposureModeRangeKey);
//    }
//
//    @Override
//    public void transformValue(Object var1, DJIKey var2) {
//        if (var2.equals(this.exposureModeKey)) {
//            this.exposureMode = (SettingsDefinitions.ExposureMode) var1;
//        } else if (var2.equals(this.exposureModeRangeKey)) {
//            this.exposureModeRange = (SettingsDefinitions.ExposureMode[]) var1;
//        }
//
//    }
//
//    @Override
//    public void updateWidget(DJIKey var1) {
//        if (var1.equals(this.exposureModeKey)) {
//            this.updateExposureMode(this.exposureMode);
//        } else if (var1.equals(this.exposureModeRangeKey)) {
//            this.updateExposureModeRange(this.exposureModeRange);
//        }
//
//    }
//
//    @Override
//    public void onClick(View var1) {
//        View var10000 = var1;
//        SettingsDefinitions.ExposureMode var3 = this.exposureMode;
//        int var2;
//        if ((var2 = var10000.getId()) == id.layout_camera_mode_p) {
//            this.exposureMode = ExposureMode.PROGRAM;
//        } else if (var2 == id.layout_camera_mode_a) {
//            this.exposureMode = ExposureMode.APERTURE_PRIORITY;
//        } else if (var2 == id.layout_camera_mode_s) {
//            this.exposureMode = ExposureMode.SHUTTER_PRIORITY;
//        } else if (var2 == id.layout_camera_mode_m) {
//            this.exposureMode = ExposureMode.MANUAL;
//        }
//
//        if (!this.exposureMode.equals(var3)) {
//            this.updateExposureMode(this.exposureMode);
//            if (KeyManager.getInstance() != null) {
//
//                KeyManager.getInstance().setValue(setExposureModeKey, this.exposureMode, new SetCallback() {
//                    @Override
//                    public void onSuccess() {
//                        Object[] var1 = new Object[0];
//                        DJILog.d("AiriaCameraExposureModeSettingWidget", "Camera Exposure Mode set successfully", var1);
//                        Log.i("AE","set Camera Exposure Mode to "
//                                + exposureMode.name()+" successfully");
//                        KeyManager.getInstance().getValue(setExposureModeKey, new GetCallback() {
//                            @Override
//                            public void onSuccess(@NonNull Object o) {
//                                Log.i("AE","get Camera Exposure Mode = "
//                                        + ((SettingsDefinitions.ExposureMode)o).name());
//                            }
//
//                            @Override
//                            public void onFailure(@NonNull DJIError djiError) {
//                                Log.i("AE","get Camera Exposure fail, "
//                                        + djiError.getDescription());
//                            }
//                        });
//                    }
//
//                    @Override
//                    public void onFailure(@NonNull DJIError var1) {
//                        Log.i("AE","set Camera Exposure Mode to "
//                                + exposureMode.name()+" fail,"+var1.getDescription());
//                        AiriaCameraExposureModeSettingWidget.this.post(new Runnable() {
//                            @Override
//                            public void run() {
//                                AiriaCameraExposureModeSettingWidget.this.restoreToCurrentExposureMode();
//                            }
//                        });
//                        Object[] var2 = new Object[0];
//                        DJILog.d("AiriaCameraExposureModeSettingWidget", "Failed to set Camera Exposure Mode", var2);
//                        KeyManager.getInstance().getValue(setExposureModeKey, new GetCallback() {
//                            @Override
//                            public void onSuccess(@NonNull Object o) {
//                                Log.i("AE","get Camera Exposure Mode = "
//                                        + ((SettingsDefinitions.ExposureMode)o).name());
//                            }
//
//                            @Override
//                            public void onFailure(@NonNull DJIError djiError) {
//                                Log.i("AE","get Camera Exposure Mode fail,"
//                                        + djiError.getDescription());
//                            }
//                        });
//                    }
//                });
//            }
//        }
//    }
//}
