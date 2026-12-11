//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.content.res.Resources;
//import android.util.AttributeSet;
//import android.view.View;
//import android.view.View.OnClickListener;
//import android.widget.FrameLayout;
//import android.widget.ImageView;
//import android.widget.LinearLayout;
//import android.widget.TextView;
//
//import androidx.annotation.NonNull;
//
//import com.airia.drone.core.AiriaCamera;
//import com.airia.drone.ui.view.appearances.CameraISOAndEIAp;
//import com.fczw.aipatrol.util.GsonUtil;
//import com.tencent.mars.xlog.Log;
//
//import dji.common.camera.CameraUtils;
//import dji.common.camera.ExposureSettings;
//import dji.common.camera.SettingsDefinitions;
//import dji.common.camera.SettingsDefinitions.CameraMode;
//import dji.common.camera.SettingsDefinitions.ExposureMode;
//import dji.common.camera.SettingsDefinitions.ExposureSensitivityMode;
//import dji.common.camera.SettingsDefinitions.FlatCameraMode;
//import dji.common.camera.SettingsDefinitions.ISO;
//import dji.common.error.DJIError;
//import dji.keysdk.CameraKey;
//import dji.keysdk.DJIKey;
//import dji.keysdk.KeyManager;
//import dji.keysdk.callback.GetCallback;
//import dji.keysdk.callback.SetCallback;
//import dji.ux.R.array;
//import dji.ux.R.id;
//import dji.ux.R.string;
//import dji.ux.base.FrameLayoutWidget;
//import dji.ux.internal.SeekBar;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.utils.AudioUtil;
//import dji.ux.utils.CameraUtil;
//import dji.ux.utils.DJIProductUtil;
//
//public class AiriaCameraISOAndEISettingWidget
//        extends FrameLayoutWidget
//        implements OnClickListener, SeekBar.OnSeekBarChangeListener {
//    private static final String LOCKED_ISO_VALUE = "500";
//    private static final String TAG = "ISOAndEISettingWidget";
//    private BaseWidgetAppearances widgetAppearances;
//    private DJIKey cameraISOKey;
//    private int cameraISO;
//    private ISO[] isoValueArray;
//    private SeekBar seekBarISO;
//    private ImageView autoISOButton;
//    private DJIKey isoRangeKey;
//    private DJIKey currentExposureValueKey;
//    private boolean isSeekBarTracking;
//    private boolean isISOSeekBarEnabled;
//    private boolean isISOAutoSupported;
//    private boolean isISOAutoSelected;
//    private boolean isISOLocked;
//    private DJIKey exposureSensitivityModeKey;
//    private DJIKey eiValueKey;
//    private DJIKey eiRecommendedValueKey;
//    private DJIKey eiValueRangeKey;
//    private boolean isEIEnabled;
//    private int eiValue;
//    private int eiRecommendedValue;
//    private int[] eiValueArray;
//    private DJIKey cameraModeKey;
//    private SettingsDefinitions.CameraMode cameraMode;
//    private DJIKey flatCameraModeKey;
//    private FlatCameraMode flatCameraMode;
//    private TextView title;
//    private SeekBar seekBarEI;
//    private LinearLayout seekBarISOLayout;
//    private DJIKey exposureModeKey;
//
//    public AiriaCameraISOAndEISettingWidget(Context var1) {
//        super(var1, (AttributeSet) null, 0);
//    }
//
//    public AiriaCameraISOAndEISettingWidget(Context var1, AttributeSet var2) {
//        super(var1, var2, 0);
//    }
//
//    public AiriaCameraISOAndEISettingWidget(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//    }
//
//    private static int getISOIndex(ISO[] var0, int var1) {
//        byte var4 = -1;
//        ISO var2 = CameraUtils.convertIntToISO(var1);
////        Log.i("AE", " updateISOValue = " + (var2 == null ? " unknown " : var2.name()));
////        AiriaCamera.updateAe(null, var2, null, null);
//        int var3;
//        if (var0 != null) {
//            for (var3 = 0; var3 < var0.length; ++var3) {
//                if (var2 == var0[var3]) {
//                    return var3;
//                }
//            }
//        }
//
//        var3 = var4;
//        return var3;
//    }
//
//    private boolean checkAutoISO(ISO[] var1) {
//        int var3 = var1.length;
//
//        for (int var2 = 0; var2 < var3; ++var2) {
//            if (var1[var2] == ISO.AUTO) {
//                return true;
//            }
//        }
//
//        return false;
//    }
//
//    private void updateISORangeValue(ISO[] var1) {
//        this.isISOAutoSupported = this.checkAutoISO(var1);
//        ISO[] arrayOfISO;
//        if (this.isISOAutoSupported) {
//            arrayOfISO = new ISO[var1.length - 1];
//        } else {
//            arrayOfISO = new ISO[var1.length];
//        }
//
//        int var3 = 0;
//
//        for (int var4 = 0; var3 < var1.length; ++var3) {
//            if (var1[var3] != ISO.AUTO) {
//                arrayOfISO[var4] = var1[var3];
//                ++var4;
//            }
//        }
//
//        this.isoValueArray =arrayOfISO;
//        Log.i("AE", " get Camera ISO array="
//                + GsonUtil.getJsonString(arrayOfISO));
//    }
//
//    private void updateISORangeUI() {
//        ISO[] var1;
//        if ((var1 = this.isoValueArray) != null && var1.length != 0) {
//            int var2 = CameraUtils.convertISOToInt(var1[0]);
//            this.seekBarISO.setLeftBoundaryText(String.valueOf(var2));
//            ISO[] var10006 = this.isoValueArray;
//            var2 = CameraUtils.convertISOToInt(var10006[var10006.length - 1]);
//            this.seekBarISO.setRightBoundaryText(String.valueOf(var2));
//            this.seekBarISO.setMax(this.isoValueArray.length - 1);
//            this.isISOSeekBarEnabled = true;
//            this.updateISOValue(this.isoValueArray, this.cameraISO);
//            this.updateAutoISOButton();
//        } else {
//            this.isISOSeekBarEnabled = false;
//        }
//
//    }
//
//    private void updateWidgetUI() {
//        if (this.isRecordVideoEIMode()) {
//            this.title.setText(string.camera_ei);
//            this.seekBarISOLayout.setVisibility(GONE);
//            this.seekBarEI.setVisibility(VISIBLE);
//        } else {
//            this.title.setText(string.camera_exposure_iso_title);
//            this.seekBarISOLayout.setVisibility(VISIBLE);
//            this.seekBarEI.setVisibility(GONE);
//        }
//
//    }
//
//    private void updateISOWidget(DJIKey var1) {
//        if (this.isISOLocked) {
//            this.updateISOLocked();
//        } else {
//            if (!var1.equals(this.currentExposureValueKey) && !var1.equals(this.cameraISOKey)) {
//                if (var1.equals(this.isoRangeKey)) {
//                    this.updateISORangeUI();
//                }
//            } else {
//                this.autoISOButton.setSelected(this.isISOAutoSelected);
//                if (!this.isSeekBarTracking) {
//                    this.updateISOValue(this.isoValueArray, this.cameraISO);
//                }
//            }
//
//            SeekBar var3 = this.seekBarISO;
//            boolean var2;
//            if (!this.isISOAutoSelected && this.isISOSeekBarEnabled) {
//                var2 = true;
//            } else {
//                var2 = false;
//            }
//
//            var3.enable(var2);
//        }
//
//    }
//
//    private void updateEIWidget(DJIKey var1) {
//        int[] var2;
//        if ((var2 = this.eiValueArray) != null && var2.length != 0) {
//            this.seekBarEI.enable(true);
//            if (var1.equals(this.eiValueKey)) {
//                if (!this.isSeekBarTracking) {
//                    this.updateEIValue(this.eiValueArray, this.eiValue);
//                }
//            } else if (var1.equals(this.eiValueRangeKey)) {
//                this.updateEIRangeUI(this.eiValueArray);
//            } else if (var1.equals(this.eiRecommendedValueKey)) {
//                this.updateEIBaseline(this.eiValueArray, this.eiRecommendedValue);
//            }
//
//        } else {
//            this.seekBarEI.enable(false);
//        }
//    }
//
//    private void updateAutoISOButton() {
//        if (this.isISOAutoSupported && this.isISOSeekBarEnabled
//                && !this.isRecordVideoEIMode()
//                && this.isAutoISOSupportedByProduct()) {
//            this.autoISOButton.setVisibility(VISIBLE);
//        } else {
//            this.autoISOButton.setVisibility(GONE);
//        }
//
//    }
//
//    private boolean isRecordVideoEIMode() {
//        return ((!CameraUtil.isPictureMode(this.flatCameraMode)) || (this.cameraMode == SettingsDefinitions.CameraMode.RECORD_VIDEO)) && (this.isEIEnabled);
//    }
//
//    private void updateISOValue(ISO[] var1, int var2) {
//        int var3 = getISOIndex(var1, var2);
//        AiriaCameraISOAndEISettingWidget.this.seekBarISO.setProgress(var3);
//    }
//
//    private void updateISOLocked() {
//        this.autoISOButton.setVisibility(GONE);
//        this.seekBarISO.enable(false);
//        SeekBar var10000 = this.seekBarISO;
//        var10000.setProgress(var10000.getMax() / 2 - 1);
//    }
//
//    private int getEIIndex(int[] var1, int var2) {
//        byte var4 = -1;
//        int var3;
//        if (var1 != null) {
//            for (var3 = 0; var3 < var1.length; ++var3) {
//                if (var1[var3] == var2) {
//                    return var3;
//                }
//            }
//        }
//
//        var3 = var4;
//        return var3;
//    }
//
//    private void updateEIRangeUI(int[] var1) {
//        if (var1 != null && var1.length > 0) {
//            this.seekBarEI.setMax(var1.length - 1);
//            this.seekBarEI.setLeftBoundaryText(String.valueOf(var1[0]));
//            this.seekBarEI.setRightBoundaryText(String.valueOf(var1[var1.length - 1]));
//            this.updateEIValue(var1, this.eiValue);
//            this.updateEIBaseline(var1, this.eiRecommendedValue);
//        }
//
//    }
//
//    private void updateEIValue(int[] var1, int var2) {
//        int var3 = this.getEIIndex(var1, var2);
//        Log.i("AE", "EI array=" + GsonUtil.getJsonString(var1)
//                + "current EI = " + var2);
//
//        this.seekBarEI.setProgress(var3);
//    }
//
//    private void updateEIBaseline(int[] var1, int var2) {
//        int var3;
//        if ((var3 = this.getEIIndex(var1, var2)) >= 0) {
//            this.seekBarEI.setBaselineProgress(var3);
//            this.seekBarEI.setBaselineVisibility(true);
//        } else {
//            this.seekBarEI.setBaselineVisibility(false);
//        }
//
//    }
//
//    private void updateISOToCamera(ISO var1) {
//        if (KeyManager.getInstance() != null) {
//            KeyManager.getInstance().setValue(this.cameraISOKey, var1, new SetCallback() {
//                @Override
//                public void onSuccess() {
//                    Log.i("AE", "set Camera ISO to " + var1 + " successfully");
//                    KeyManager.getInstance().getValue(cameraISOKey,
//                            new GetCallback() {
//                                @Override
//                                public void onSuccess(@NonNull Object o) {
//                                    Log.i("AE", "get Camera ISO =" + ((ISO) o).name());
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError djiError) {
//                                    Log.i("AE", "get Camera ISO fail,"
//                                            + djiError.getDescription());
//
//                                }
//                            });
//                }
//
//                @Override
//                public void onFailure(@NonNull DJIError var1) {
//                    AiriaCameraISOAndEISettingWidget.this.seekBarISO.restorePreviousProgress();
//                    Log.i("AE", "set Camera ISO to " + var1 + " fail," + var1.getDescription());
//
//                    KeyManager.getInstance().getValue(cameraISOKey,
//                            new GetCallback() {
//                                @Override
//                                public void onSuccess(@NonNull Object o) {
//                                    Log.i("AE", "get Camera ISO =" + ((ISO) o).name());
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError djiError) {
//                                    Log.i("AE", "get Camera ISO fail,"
//                                            + djiError.getDescription());
//
//                                }
//                            });
//
//                }
//            });
//        }
//    }
//
//    private void updateEIToCamera(int var1) {
//        if (KeyManager.getInstance() != null) {
//            KeyManager.getInstance().setValue(eiValueKey, var1, new SetCallback() {
//                @Override
//                public void onSuccess() {
//                    Log.i("AE", "set Camera EI to " + var1 + " successfully");
//                    KeyManager.getInstance().getValue(eiValueKey,
//                            new GetCallback() {
//                                @Override
//                                public void onSuccess(@NonNull Object o) {
//                                    Log.i("AE", "get Camera EI =" + o);
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError djiError) {
//                                    Log.i("AE", "get Camera EI fail,"
//                                            + djiError.getDescription());
//
//                                }
//                            });
//                }
//
//                @Override
//                public void onFailure(@NonNull DJIError var1) {
//                    AiriaCameraISOAndEISettingWidget.this.seekBarEI.restorePreviousProgress();
//                    Log.i("AE", "set Camera EI to " + var1 + " fail," + var1.getDescription());
//                    KeyManager.getInstance().getValue(AiriaCameraISOAndEISettingWidget.this.eiValueKey,
//                            new GetCallback() {
//                                @Override
//                                public void onSuccess(@NonNull Object o) {
//                                    Log.i("AE", "get Camera EI =" + o);
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError djiError) {
//                                    Log.i("AE", "get Camera EI fail,"
//                                            + djiError.getDescription());
//
//                                }
//                            });
//
//                }
//            });
//        }
//    }
//
//    private void setAutoISO(boolean var1) {
//        boolean var10000 = var1;
//        ISO var3 = null;
//        if (var10000) {
//            var3 = ISO.AUTO;
//        } else {
//            if (this.isoValueArray != null && this.seekBarISO.getProgress() < this.isoValueArray.length) {
//                var3 = this.isoValueArray[this.seekBarISO.getProgress()];
//            }
//        }
//
//        if (var3 != null) {
//            this.updateISOToCamera(var3);
//        }
//
//    }
//
//    private boolean isAutoISOSupportedByProduct() {
//        return (!DJIProductUtil.isMavicAir()) && (!DJIProductUtil.isMavicPro()) && (!DJIProductUtil.isMavicMini());
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        super.initView(var1, var2, var3);
//        int[] var4;
//        this.isoValueArray = new ISO[(var4 = var1.getResources().getIntArray(array.iso_values)).length];
//
//        for (int var5 = 0; var5 < var4.length; ++var5) {
//            this.isoValueArray[var5] = ISO.find(var4[var5]);
//        }
//
//        this.title = (TextView) this.findViewById(id.textview_iso_title);
//        this.seekBarISOLayout = (LinearLayout) this.findViewById(id.seekbar_layout);
//        this.seekBarISO = (SeekBar) this.findViewById(id.seekbar_iso);
//        this.autoISOButton = (ImageView) this.findViewById(id.button_iso_auto);
//        this.isISOSeekBarEnabled = false;
//        this.seekBarISO.setProgress(0);
//        this.updateISORangeValue(this.isoValueArray);
//        this.seekBarISO.enable(false);
//        this.seekBarISO.setOnSeekBarChangeListener(this);
//        this.seekBarISO.setBaselineVisibility(false);
//        this.seekBarISO.setMinValueVisibility(true);
//        this.seekBarISO.setMaxValueVisibility(true);
//        this.seekBarISO.setMinusVisibility(false);
//        this.seekBarISO.setPlusVisibility(false);
//        this.autoISOButton.setOnClickListener(this);
//        this.seekBarEI = (SeekBar) this.findViewById(id.seekbar_ei);
//        this.seekBarEI.setOnSeekBarChangeListener(this);
//        this.seekBarEI.setVisibility(GONE);
//        this.seekBarEI.setMinValueVisibility(true);
//        this.seekBarEI.setMaxValueVisibility(true);
//        this.seekBarEI.setMinusVisibility(false);
//        this.seekBarEI.setPlusVisibility(false);
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        if (this.widgetAppearances == null) {
//            this.widgetAppearances = new CameraISOAndEIAp();
//        }
//
//        return this.widgetAppearances;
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
//        this.cameraISOKey = CameraUtil.createCameraKeys(CameraKey.ISO, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.cameraISOKey);
//        this.currentExposureValueKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_SETTINGS, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.currentExposureValueKey);
//        this.isoRangeKey = CameraUtil.createCameraKeys(CameraKey.ISO_RANGE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.isoRangeKey);
//        this.exposureSensitivityModeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_SENSITIVITY_MODE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.exposureSensitivityModeKey);
//        this.eiValueKey = CameraUtil.createCameraKeys(CameraKey.EI_VALUE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.eiValueKey);
//        this.eiRecommendedValueKey = CameraUtil.createCameraKeys(CameraKey.RECOMMENDED_EI_VALUE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.eiRecommendedValueKey);
//        this.eiValueRangeKey = CameraUtil.createCameraKeys(CameraKey.EI_VALUE_RANGE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.eiValueRangeKey);
//        this.cameraModeKey = CameraUtil.createCameraKeys(CameraKey.MODE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.cameraModeKey);
//        this.flatCameraModeKey = CameraUtil.createCameraKeys(CameraKey.FLAT_CAMERA_MODE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.flatCameraModeKey);
//        this.exposureModeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_MODE, this.keyIndex, this.subKeyIndex);
//        addDependentKey(this.exposureModeKey);
//    }
//    @Override
//    public void transformValue(Object var1, DJIKey var2) {
//        boolean var4;
//        if (var2.equals(this.cameraISOKey)) {
//            ISO var3;
//            boolean var5;
//            if ((var3 = (ISO) var1) == ISO.AUTO) {
//                var5 = true;
//            } else {
//                var5 = false;
//            }
//
//            this.isISOAutoSelected = var5;
//            if (var3 == ISO.FIXED) {
//                var4 = true;
//            } else {
//                var4 = false;
//            }
//
//            this.isISOLocked = var4;
//        } else if (var2.equals(this.isoRangeKey)) {
//            this.updateISORangeValue((ISO[]) var1);
//        } else if (var2.equals(this.currentExposureValueKey)) {
//            this.cameraISO = ((ExposureSettings) var1).getISO();
//        } else if (var2.equals(this.exposureSensitivityModeKey)) {
//            if ((ExposureSensitivityMode) var1 == ExposureSensitivityMode.EI) {
//                var4 = true;
//            } else {
//                var4 = false;
//            }
//            this.isEIEnabled = var4;
//        } else if (var2.equals(this.eiValueKey)) {
//            this.eiValue = (Integer) var1;
//        } else if (var2.equals(this.eiRecommendedValueKey)) {
//            this.eiRecommendedValue = (Integer) var1;
//        } else if (var2.equals(this.eiValueRangeKey)) {
//            this.eiValueArray = (int[]) var1;
//        } else if (var2.equals(this.cameraModeKey)) {
//            this.cameraMode = (SettingsDefinitions.CameraMode) var1;
//        } else if (var2.equals(this.flatCameraModeKey)) {
//            this.flatCameraMode = (FlatCameraMode) var1;
//        } else if (var2.equals(this.exposureModeKey)) {
//            SettingsDefinitions.ExposureMode var6 = (SettingsDefinitions.ExposureMode) var1;
//            if (!this.isAutoISOSupportedByProduct()) {
//                if (var6 != ExposureMode.MANUAL) {
//                    this.isISOAutoSelected = true;
//                    this.setAutoISO(this.isISOAutoSelected);
//                } else {
//                    this.isISOAutoSelected = false;
//                }
//            }
//        }
//    }
//
//    @Override
//    public void updateWidget(DJIKey var1) {
//        if (!var1.equals(this.cameraISOKey) && !var1.equals(this.isoRangeKey) && !var1.equals(this.currentExposureValueKey) && !var1.equals(this.exposureModeKey)) {
//            if (!var1.equals(this.exposureSensitivityModeKey) && !var1.equals(this.cameraModeKey) && !var1.equals(this.flatCameraModeKey)) {
//                this.updateEIWidget(var1);
//            } else {
//                this.updateWidgetUI();
//            }
//        } else {
//            this.updateISOWidget(var1);
//        }
//
//    }
//
//    @Override
//    public void onClick(View var1) {
//        if (var1 == this.autoISOButton) {
//            this.isISOAutoSelected ^= true;
//            this.setAutoISO(this.isISOAutoSelected);
//        }
//
//    }
//
//    @Override
//    public void onProgressChanged(SeekBar var1, int var2) {
//        if (var1 == (var1 = this.seekBarISO)) {
//            if (this.isISOLocked) {
//                var1.setText("500");
//            } else {
//                ISO[] var3;
//                if ((var3 = this.isoValueArray) != null && var3.length != 0) {
//                    this.cameraISO = CameraUtils.convertISOToInt(var3[var2]);
//                    this.seekBarISO.setText(String.valueOf(this.cameraISO));
//                }
//            }
//        } else {
//            int[] var4;
//            if ((var4 = this.eiValueArray) != null && var2 < var4.length) {
//                this.seekBarEI.setText(String.valueOf(var4[var2]));
//            }
//        }
//
//    }
//
//    @Override
//    public void onStartTrackingTouch(SeekBar var1, int var2) {
//        this.isSeekBarTracking = true;
//    }
//
//    @Override
//    public void onStopTrackingTouch(SeekBar var1, int var2) {
//        this.isSeekBarTracking = false;
//        AudioUtil.playSimpleSound(getContext());
//        if (var1 == this.seekBarISO) {
//            ISO[] var3;
//            if ((var3 = this.isoValueArray) != null && var3.length != 0) {
//                this.updateISOToCamera(var3[var2]);
//            }
//        } else {
//            int[] var4;
//            if ((var4 = this.eiValueArray) != null && var2 < var4.length) {
//                this.updateEIToCamera(var4[var2]);
//            }
//        }
//
//    }
//
//    @Override
//    public void onPlusClicked(SeekBar var1) {
//    }
//
//    @Override
//    public void onMinusClicked(SeekBar var1) {
//    }
//}
