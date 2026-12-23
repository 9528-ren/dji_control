//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.util.AttributeSet;
//import android.view.View;
//import android.widget.ImageView;
//import android.widget.TextView;
//
//import androidx.annotation.NonNull;
//
//import com.airia.drone.core.AiriaCamera;
//import com.airia.drone.R;
//import com.airia.drone.ui.view.appearances.CameraEvAp;
//import com.tencent.mars.xlog.Log;
//
//import dji.common.camera.ExposureSettings;
//import dji.common.camera.SettingsDefinitions;
//import dji.common.camera.SettingsDefinitions.ExposureCompensation;
//import dji.common.camera.SettingsDefinitions.ExposureMode;
//import dji.common.camera.SettingsDefinitions.ExposureSensitivityMode;
//import dji.common.error.DJIError;
//import dji.keysdk.CameraKey;
//import dji.keysdk.DJIKey;
//import dji.keysdk.KeyManager;
//import dji.keysdk.callback.GetCallback;
//import dji.keysdk.callback.SetCallback;
//import dji.log.DJILog;
//import dji.ux.R.array;
//import dji.ux.R.id;
//import dji.ux.R.raw;
//import dji.ux.R.string;
//import dji.ux.base.FrameLayoutWidget;
//import dji.ux.internal.StripeView;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.utils.AudioUtil;
//import dji.ux.utils.CameraUtil;
//
//public class AiriaCameraEVSettingWidget extends FrameLayoutWidget {
//    private static final String TAG = "CameraEVSettingWidget";
//    private TextView evTitle;
//    private ImageView evMinusView;
//    private TextView evValueText;
//    private ImageView evPlusView;
//    private StripeView evStatusView;
//    private DJIKey cameraEVKey;
//    private DJIKey currentExposureKey;
//    private SettingsDefinitions.ExposureMode exposureMode;
//    private SettingsDefinitions.ExposureCompensation cameraEV;
//    private String[] evNameArray;
//    private Object[] evValueArray;
//    private int currentEvPos = 0;
//    private TextView evStatusValueText;
//    private DJIKey compensationRangeKey;
//    private DJIKey exposureModeKey;
//    private DJIKey exposureSensitivityModeKey;
//    private CameraEvAp widgetAppearances;
//    private SettingsDefinitions.ExposureCompensation cameraMMEV;
//    private boolean isEvAdjustable;
//    private boolean isEIEnabled;
//
//    public AiriaCameraEVSettingWidget(Context var1) {
//        super(var1, (AttributeSet) null, 0);
//    }
//
//    public AiriaCameraEVSettingWidget(Context var1, AttributeSet var2) {
//        super(var1, var2, 0);
//    }
//
//    public AiriaCameraEVSettingWidget(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//    }
//
//    private void initEVWidgetWithInitialValue() {
//        int[] var1 = super.context.getResources().getIntArray(array.camera_ev_value_array);
//        if (!this.isInEditMode()) {
//            ExposureCompensation[] var2 = new ExposureCompensation[var1.length];
//
//            for(int var3 = 0; var3 < var1.length; ++var3) {
//                var2[var3] = ExposureCompensation.find(var1[var3]);
//            }
//
//            this.updateEvArray(var2);
//            this.evStatusView.setZeroPosition(this.evNameArray.length / 2);
//            this.currentEvPos = this.evNameArray.length / 2;
//            this.updateEVStateView(this.currentEvPos);
//        }
//
//        this.evTitle.setText(string.camera_exposure_ev_title);
//        this.initClickListener();
//        this.enableEditable(true);
//    }
//
//    private void updateEVStateView(int var1) {
//        this.evStatusValueText.setText(this.evNameArray[var1]);
//        this.evValueText.setText(this.evNameArray[var1]);
//        this.evStatusView.setSelectedPosition(var1);
//    }
//
//    private void updateEvArray(Object[] paramArrayOfObject)
//    {
//        this.evValueArray = paramArrayOfObject;
//        String[] arrayOfString = new String[paramArrayOfObject.length];
//        for (int i = 0; i < paramArrayOfObject.length; i++) {
//            arrayOfString[i] = CameraUtil.exposureValueDisplayName((SettingsDefinitions.ExposureCompensation)paramArrayOfObject[i]);
//        }
//        this.evNameArray = arrayOfString;
//    }
//
//    private void updateEVStatusViewRange() {
//        this.evStatusView.setZeroPosition(this.evNameArray.length / 2);
//    }
//
//    private void updateEditable(SettingsDefinitions.ExposureMode var1, SettingsDefinitions.ExposureCompensation var2) {
//        boolean var3;
//        if (var1 != SettingsDefinitions.ExposureMode.MANUAL && var2 != SettingsDefinitions.ExposureCompensation.FIXED) {
//            var3 = true;
//        } else {
//            var3 = false;
//        }
//
//        if (this.isEvAdjustable != var3) {
//            this.enableEditable(var3);
//        }
//
//    }
//
//    private void initClickListener() {
//        this.evMinusView.setOnClickListener(new View.OnClickListener() {
//
//            @Override
//            public void onClick(View var1) {
//                if (AiriaCameraEVSettingWidget.this.currentEvPos > 0) {
//                    AiriaCameraEVSettingWidget.this.currentEvPos--;
//                    AiriaCameraEVSettingWidget var10000 = AiriaCameraEVSettingWidget.this;
//                    var10000.handleEvChanged(var10000.currentEvPos, false);
//                }
//
//            }
//        });
//        this.evPlusView.setOnClickListener(new View.OnClickListener() {
//            @Override
//            public void onClick(View var1) {
//                if (AiriaCameraEVSettingWidget.this.currentEvPos < AiriaCameraEVSettingWidget.this.evNameArray.length - 1) {
//                    AiriaCameraEVSettingWidget.this.currentEvPos++;
//                    AiriaCameraEVSettingWidget var10000 = AiriaCameraEVSettingWidget.this;
//                    var10000.handleEvChanged(var10000.currentEvPos, false);
//                }
//
//
//            }
//        });
//        this.evValueText.setOnClickListener(new View.OnClickListener() {
//            @Override
//            public void onClick(View var1) {
//                if (AiriaCameraEVSettingWidget.this.currentEvPos != AiriaCameraEVSettingWidget.this.evNameArray.length / 2) {
//                    AiriaCameraEVSettingWidget var10001 = AiriaCameraEVSettingWidget.this;
//                    var10001.currentEvPos = var10001.evNameArray.length / 2;
//                    AiriaCameraEVSettingWidget var10000 = AiriaCameraEVSettingWidget.this;
//                    var10000.handleEvChanged(var10000.currentEvPos, true);
//                }
//
//            }
//        });
//    }
//
//    private void handleEvChanged(int var1, boolean var2) {
//        if (KeyManager.getInstance() != null) {
//            Object[] var3 = this.evValueArray;
//            if (var3 != null && var1 < var3.length) {
//                if (var2) {
//                    this.playEvCenterSound();
//                } else {
//                    this.playSimpleSound();
//                }
//
//                final ExposureCompensation var4 = (ExposureCompensation) this.evValueArray[var1];
//                this.updateEV(var4);
//                KeyManager.getInstance().setValue(this.cameraEVKey, var4, new SetCallback() {
//
//                    @Override
//                    public void onSuccess() {
//                        String var10000 = " set Camera EV to " + var4.name() + " successfully";
//                        Object[] var1 = new Object[0];
//                        Log.i("AE", var10000);
//                        DJILog.d("CameraEVSettingWidget", var10000, var1);
//                        KeyManager.getInstance().getValue(AiriaCameraEVSettingWidget.this.cameraEVKey, new GetCallback() {
//                            @Override
//                            public void onSuccess(@NonNull Object o) {
//                                Log.i("AE", "get Camera EV=" + ((ExposureCompensation) o).name());
//                            }
//
//                            @Override
//                            public void onFailure(@NonNull DJIError djiError) {
//                                Log.e("AE", "get Camera EV fail ," + djiError.getDescription());
//
//                            }
//                        });
//                    }
//
//                    @Override
//                    public void onFailure(@NonNull DJIError var1) {
//                        AiriaCameraEVSettingWidget.this.post(new Runnable() {
//                            @Override
//                            public void run() {
//                                AiriaCameraEVSettingWidget.this.restoreToCurrentEv();
//                            }
//                        });
//
//                        String var10000 = "Failed to set Camera EV " + var4.name();
//                        Object[] var2 = new Object[0];
//                        DJILog.d("AiriaCameraEVSettingWidget", var10000, var2);
//                        KeyManager.getInstance().getValue(AiriaCameraEVSettingWidget.this.cameraEVKey, new GetCallback() {
//                            @Override
//                            public void onSuccess(@NonNull Object o) {
//                                Log.i("AE", "get Camera EV=" + ((ExposureCompensation) o).name());
//
//                            }
//
//                            @Override
//                            public void onFailure(@NonNull DJIError djiError) {
//                                Log.e("AE", "get Camera EV fail ," + djiError.getDescription());
//                            }
//                        });
//                    }
//                });
//            }
//        }
//    }
//
//    private void restoreToCurrentEv()
//    {
//        updateEV(this.cameraEV);
//    }
//
//    private void playEvCenterSound()
//    {
//        AudioUtil.playSoundInBackground(getContext(), R.raw.camera_ev_center);
//    }
//
//    private void playSimpleSound()
//    {
//        AudioUtil.playSoundInBackground(getContext(), R.raw.camera_simple_click);
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        if (this.widgetAppearances == null) {
//            this.widgetAppearances = new CameraEvAp();
//        }
//
//        return this.widgetAppearances;
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        this.evTitle = (TextView) this.findViewById(id.textview_ev_title);
//        this.evMinusView = (ImageView) this.findViewById(id.imagebutton_ev_setting_minus);
//        this.evValueText = (TextView) this.findViewById(id.textview_setting_ev_value);
//        this.evPlusView = (ImageView) this.findViewById(id.imagebutton_ev_setting_plus);
//        this.evStatusView = (StripeView) this.findViewById(id.stripeview_setting_ev_status);
//        this.evStatusValueText = (TextView) this.findViewById(id.textview_setting_ev_status_value);
//        this.initEVWidgetWithInitialValue();
//    }
//
//    @Override
//    public void initKey() {
//        this.cameraEVKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_COMPENSATION, super.keyIndex, super.subKeyIndex);
//        this.exposureModeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_MODE, super.keyIndex, super.subKeyIndex);
//        this.compensationRangeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_COMPENSATION_RANGE, super.keyIndex, super.subKeyIndex);
//        this.currentExposureKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_SETTINGS, super.keyIndex, super.subKeyIndex);
//        this.exposureSensitivityModeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_SENSITIVITY_MODE, super.keyIndex, super.subKeyIndex);
//
////        this.cameraEVKey = CameraKey.createLensKey(CameraKey.EXPOSURE_COMPENSATION, 0,0);
////        this.exposureModeKey = CameraKey.createLensKey(CameraKey.EXPOSURE_MODE,0,0);
////        this.compensationRangeKey = CameraKey.createLensKey(CameraKey.EXPOSURE_COMPENSATION_RANGE, 0,0);
////        this.currentExposureKey = CameraKey.createLensKey(CameraKey.EXPOSURE_SETTINGS,0,0);
////        this.exposureSensitivityModeKey = CameraKey.createLensKey(CameraKey.EXPOSURE_SENSITIVITY_MODE,0,0);
//        this.addDependentKey(this.exposureModeKey);
//        this.addDependentKey(this.cameraEVKey);
//        this.addDependentKey(this.currentExposureKey);
//        this.addDependentKey(this.compensationRangeKey);
//        this.addDependentKey(this.exposureSensitivityModeKey);
//    }
//
//    @Override
//    public void transformValue(Object var1, DJIKey var2) {
//        if (var2.equals(this.exposureModeKey)) {
//            this.exposureMode = (SettingsDefinitions.ExposureMode) var1;
//        } else if (var2.equals(this.currentExposureKey)) {
//            this.cameraMMEV = ((ExposureSettings) var1).getExposureCompensation();
//        } else if (var2.equals(this.cameraEVKey)) {
//            this.cameraEV = (ExposureCompensation) var1;
//        } else if (var2.equals(this.compensationRangeKey)) {
//            this.updateEvArray((ExposureCompensation[]) var1);
//        } else if (var2.equals(this.exposureSensitivityModeKey)) {
//            boolean var3;
//            if ((ExposureSensitivityMode) var1 == ExposureSensitivityMode.EI) {
//                var3 = true;
//            } else {
//                var3 = false;
//            }
//
//            this.isEIEnabled = var3;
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
//            this.updateEditable(this.exposureMode, this.cameraEV);
//        } else if (var1.equals(this.compensationRangeKey)) {
//            this.updateEVStatusViewRange();
//        } else if (var1.equals(this.exposureSensitivityModeKey)) {
//            int var2;
//            if (this.isEIEnabled) {
//                var2 = GONE;
//            } else {
//                var2 = VISIBLE;
//            }
//
//            this.setVisibility(var2);
//        } else {
//            this.updateEditable(this.exposureMode, this.cameraEV);
//            if (this.isEvAdjustable) {
//                this.updateEV(this.cameraEV);
//            } else {
//                this.updateEV(this.cameraMMEV);
//            }
//        }
//
//    }
//
//    public int getEvValuePos(ExposureCompensation var1) {
//        byte var2 = 0;
//        Object[] var3 = this.evValueArray;
//        if (var3 != null) {
//            int var5 = 0;
//
//            for (int var4 = var3.length; var5 < var4; ++var5) {
//                if (var1 == this.evValueArray[var5]) {
//                    return var5;
//                }
//            }
//        }
//        return var2;
//    }
//
//    public void updateEV(ExposureCompensation var1) {
//        if (var1 == ExposureCompensation.FIXED) {
//            var1 = ExposureCompensation.N_0_0;
//        }
////        Log.i("AE", "update Ev " + var1);
////        AiriaCamera.updateAe(var1,null,null,null);
//        this.currentEvPos = this.getEvValuePos(var1);
//        this.updateEVStateView(this.currentEvPos);
//    }
//
//    public void enableEditable(boolean var1) {
//        this.isEvAdjustable = var1;
//        if (var1) {
//            this.evPlusView.setEnabled(true);
//            this.evPlusView.setVisibility(VISIBLE);
//            this.evMinusView.setEnabled(true);
//            this.evMinusView.setVisibility(VISIBLE);
//            this.evValueText.setEnabled(true);
//            this.evValueText.setVisibility(VISIBLE);
//            this.evStatusView.setVisibility(INVISIBLE);
//            this.evStatusValueText.setVisibility(INVISIBLE);
//        } else {
//            this.evMinusView.setEnabled(false);
//            this.evMinusView.setVisibility(INVISIBLE);
//            this.evPlusView.setEnabled(false);
//            this.evPlusView.setVisibility(INVISIBLE);
//            this.evValueText.setEnabled(false);
//            this.evValueText.setVisibility(INVISIBLE);
//            this.evStatusView.setVisibility(VISIBLE);
//            this.evStatusValueText.setVisibility(VISIBLE);
//        }
//
//    }
//}
