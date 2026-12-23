//package com.airia.drone.ui.view;
//
//import android.content.Context;
//import android.graphics.Point;
//import android.graphics.PointF;
//import android.os.Handler;
//import android.os.Message;
//import android.util.AttributeSet;
//import android.view.MotionEvent;
//import android.view.View;
//import android.view.View.OnTouchListener;
//
//import androidx.annotation.NonNull;
//
//import com.airia.drone.core.AiriaCamera;
//import com.airia.drone.data.AiriaDroneStatus;
//import com.fczw.aipatrol.util.AiriaThreadPoolManager;
//import com.fczw.aipatrol.util.GsonUtil;
//import com.tencent.mars.xlog.Log;
//
//import dji.common.bus.UXSDKEventBus;
//import dji.common.camera.CameraVideoStreamSource;
//import dji.common.camera.ThermalMeasurementMode;
//import dji.common.camera.SettingsDefinitions.DisplayMode;
//import dji.common.camera.SettingsDefinitions.ExposureCompensation;
//import dji.common.camera.SettingsDefinitions.MeteringMode;
//import dji.common.error.DJIError;
//import dji.internal.logics.CommonUtil;
//import dji.keysdk.CameraKey;
//import dji.keysdk.DJIKey;
//import dji.keysdk.KeyManager;
//import dji.keysdk.callback.GetCallback;
//import dji.keysdk.callback.SetCallback;
//import dji.thirdparty.rx.android.schedulers.AndroidSchedulers;
//import dji.thirdparty.rx.functions.Action1;
//import dji.thirdparty.rx.subscriptions.CompositeSubscription;
//import dji.ux.R.styleable;
//import dji.ux.base.FrameLayoutWidget;
//import dji.ux.internal.CenterPoint;
//import dji.ux.internal.CrossHair;
//import dji.ux.internal.GimbalControlPoint;
//import dji.ux.internal.GridLine;
//import dji.ux.internal.ThermalMeteringView;
//import dji.ux.internal.Events.FPVDimensionsEvent;
//import dji.ux.internal.Events.FPVDimensionsEvent;
//import dji.ux.internal.GridLine;
//import dji.ux.model.base.BaseWidgetAppearances;
//import dji.ux.widget.FPVOverlayWidget;
//import dji.ux.widget.FPVWidget;
//import dji.ux.widget.FPVWidget.VideoSource;
//import dji.ux.utils.CameraUtil;
//import dji.ux.utils.KeyIndexUtils;
//import dji.ux.utils.ViewUtils;
//import dji.ux.widget.FocusExposureSwitchWidget;
//import dji.ux.widget.FocusExposureSwitchWidget.ControlMode;
//
//public class AiriaFPVOverlayWidget extends FrameLayoutWidget implements OnTouchListener {
//
//    private static final Integer[] METER_ROW_INDEX = new Integer[]{0, 1, 2, 3, 4, 5, 6, 7};
//    private static final Integer[] METER_COL_INDEX = new Integer[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
//    private static final int LONG_PRESS_TIME = 500;
//    private static final int MSG_DELAY_DISMISS = 0;
//    private static final int TIME_EXPOSURE_VIEW_DISMISS = 2500;
//    private DJIKey meteringModeKey;
//    private DJIKey focusTargetKey;
//    private DJIKey meteringTargetKey;
//    private UIHandler handler;
//    private FPVWidget.VideoSource overlayVideoSource;
//    private CrossHair focusCrosshair;
//    private CrossHair exposureCrosshair;
//    private GimbalControlPoint gimbalControlPoint;
//    private MeteringMode meteringMode;
//    private FocusExposureSwitchWidget.ControlMode controlMode;
//    private float absTargetX;
//    private float absTargetY;
//    private AiriaGridLine gridLines;
//    private CenterPoint centerPoint;
//    private int viewHeight;
//    private int viewWidth;
//    private int relativeViewHeight;
//    private int relativeViewWidth;
//    private float oldAbsTargetX;
//    private float oldAbsTargetY;
//    private DJIKey aeLockKey;
//    private boolean isAELocked;
//    private DJIKey cameraDisPlayModeKey;
//    private DisplayMode displayMode;
//    private DJIKey thermalMeasurementModeKey;
//    private ThermalMeasurementMode thermalMeasurementMode;
//    private DJIKey targetPointKey;
//    private DJIKey temperatureDataKey;
//    private float temperatureValue;
//    private DJIKey mCompensationRangeKey;
//    private DJIKey mCameraEVKey;
//    private DJIKey mMultiVideoStreamSupportKey;
//    private boolean isMultiVideoStreamSupport;
//    private DJIKey cameraVideoStreamSourceKey;
//    private CameraVideoStreamSource currentCameraVideoStreamSource;
//    private ExposureCompensation mCameraEVValue;
//    private ExposureCompensation[] mCompensationRange;
//    private boolean isGridOverlayEnabled;
//    private boolean isCenterPointEnabled;
//    private boolean spotMeteringEnabled;
//    private boolean gimbalControlEnabled;
//    private boolean touchFocusEnabled;
//    private ThermalMeteringView thermalCrosshair;
//    private Runnable longPressed;
//
//    public AiriaFPVOverlayWidget(Context var1) {
//        this(var1, (AttributeSet) null, 0);
//    }
//
//    public AiriaFPVOverlayWidget(Context var1, AttributeSet var2) {
//        this(var1, var2, 0);
//    }
//
//    public AiriaFPVOverlayWidget(Context var1, AttributeSet var2, int var3) {
//        super(var1, var2, var3);
//        this.meteringMode = null;
//        this.controlMode = ControlMode.AUTO_FOCUS;
//        this.oldAbsTargetX = -1.0F;
//        this.oldAbsTargetY = -1.0F;
//        this.currentCameraVideoStreamSource = null;
//        this.isGridOverlayEnabled = true;
//        this.isCenterPointEnabled = true;
//        this.spotMeteringEnabled = true;
//        this.gimbalControlEnabled = true;
//        this.touchFocusEnabled = true;
//        this.longPressed = new Runnable() {
//            @Override
//            public void run() {
//                gimbalControlPoint.show(absTargetX, absTargetY);
//            }
//        };
//    }
//
//    private void updateEv(int var1) {
//        ExposureCompensation[] var2;
//        if (mCompensationRange != null && mCompensationRange.length > var1 && var1 > -1) {
//            if (this.exposureCrosshair.getVisibility() == VISIBLE) {
//                this.exposureCrosshair.showProgressBar();
//            }
//            if (focusCrosshair.getVisibility() == VISIBLE) {
//                focusCrosshair.showProgressBar();
//            }
//            ExposureCompensation var3 = mCompensationRange[var1];
//            setValueByKey(mCameraEVKey, var3).retry(0L).subscribe((var0) -> {
//            }, (var0) -> {
//            });
//        }
//    }
//
//    public void setThemalMeteringMode() {
//        ThermalMeasurementMode var1;
//        if (this.thermalMeasurementMode != (var1 = ThermalMeasurementMode.SPOT_METERING)) {
//            this.setValueByKey(this.thermalMeasurementModeKey, var1).retry(0L).subscribe((var1x) -> {
//                if (!var1x) {
//                    this.thermalMeasurementMode = ThermalMeasurementMode.UNKNOWN;
//                }
//            }, (var0) -> {
//
//            });
//        }
//
//    }
//
//    private void updateCameraTargetIfNeeded(float var1, float var2) {
//        if (KeyManager.getInstance() != null) {
//            FocusExposureSwitchWidget.ControlMode var3;
//            if ((var3 = this.controlMode) != ControlMode.AUTO_FOCUS && var3 != ControlMode.AUTO_FOCUS_CONTINUE) {
//                if (var3 == ControlMode.SPOT_METER) {
//                    Integer[] var5;
//                    int var9;
//                    int var10000 = var9 = (int) (var1 * (float) (var5 = METER_COL_INDEX).length);
//                    Integer[] var7;
//                    int var4 = (int) (var2 * (float) (var7 = METER_ROW_INDEX).length);
//                    if (var10000 >= 0 && var9 < var5.length && var4 >= 0 && var4 < var7.length) {
//                        final int var6 = var5[var9];
//                        final int var8 = METER_ROW_INDEX[var4];
//                        if (this.meteringMode != MeteringMode.SPOT) {
//                            KeyManager.getInstance().setValue(meteringModeKey, MeteringMode.SPOT, new SetCallback() {
//                                @Override
//                                public void onSuccess() {
//                                    Log.i("AE", "set metering mode to spot successfully");
//                                    AiriaDroneStatus.getDroneStatus().meteringMode = MeteringMode.SPOT;
//                                    KeyManager.getInstance().setValue(meteringTargetKey, new Point(var6, var8), new SetCallback() {
//                                        @Override
//                                        public void onSuccess() {
//                                            Log.i("AE_XXX", "1 set metering spot target to ( " + var6 + " , " + var8 + " ) successfully");
//                                            recoverAE();
//                                            KeyManager.getInstance().getValue(meteringTargetKey, new GetCallback() {
//                                                @Override
//                                                public void onSuccess(@NonNull Object o) {
//                                                    Log.i("AE", "get metering spot target = " + ((Point) o).toString());
//
//                                                }
//
//                                                @Override
//                                                public void onFailure(@NonNull DJIError djiError) {
//                                                    Log.i("AE", "get metering spot target fail " + djiError.getDescription());
//
//                                                }
//                                            });
//                                        }
//
//                                        @Override
//                                        public void onFailure(@NonNull DJIError var1) {
//                                            Log.i("AE_XXX", "1 set metering spot target to ( " + var6 + " , " + var8 + " ) fail," + var1.getDescription());
//                                            if (AiriaFPVOverlayWidget.this.oldAbsTargetX > 0.0F && AiriaFPVOverlayWidget.this.oldAbsTargetY > 0.0F) {
//                                                AiriaFPVOverlayWidget var10000 = AiriaFPVOverlayWidget.this;
//                                                var10000.controlMode = var10000.exposureCrosshair.clickEvent(AiriaFPVOverlayWidget.this.controlMode, AiriaFPVOverlayWidget.this.oldAbsTargetX, AiriaFPVOverlayWidget.this.oldAbsTargetY, (float) AiriaFPVOverlayWidget.this.viewWidth, (float) AiriaFPVOverlayWidget.this.viewHeight);
//                                            }
//
//                                            KeyManager.getInstance().getValue(meteringTargetKey, new GetCallback() {
//                                                @Override
//                                                public void onSuccess(@NonNull Object o) {
//                                                    Log.i("AE", "get metering spot target = " + ((Point) o).toString());
//
//                                                }
//
//                                                @Override
//                                                public void onFailure(@NonNull DJIError djiError) {
//                                                    Log.i("AE", "get metering spot target fail " + djiError.getDescription());
//
//                                                }
//                                            });
//
//                                        }
//                                    });
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError var1) {
//                                    Log.i("AE", "set metering mode to spot fail," + var1.getDescription());
//                                    AiriaFPVOverlayWidget var10000 = AiriaFPVOverlayWidget.this;
//                                    var10000.controlMode = var10000.exposureCrosshair.clickEvent(AiriaFPVOverlayWidget.this.controlMode, AiriaFPVOverlayWidget.this.oldAbsTargetX, AiriaFPVOverlayWidget.this.oldAbsTargetY, (float) AiriaFPVOverlayWidget.this.viewWidth, (float) AiriaFPVOverlayWidget.this.viewHeight);
//                                }
//                            });
//                        } else {
//                            KeyManager.getInstance().setValue(meteringTargetKey, new Point(var6, var8), new SetCallback() {
//
//                                @Override
//                                public void onSuccess() {
//                                    Log.i("AE_XXX", "2 set metering spot target to ( " + var6 + " , " + var8 + " ) successfully");
//                                    recoverAE();
//                                    KeyManager.getInstance().getValue(meteringTargetKey, new GetCallback() {
//                                        @Override
//                                        public void onSuccess(@NonNull Object o) {
//                                            Log.i("AE", "get metering spot target = " + ((Point) o).toString());
//
//                                        }
//
//                                        @Override
//                                        public void onFailure(@NonNull DJIError djiError) {
//                                            Log.i("AE", "get metering spot target fail " + djiError.getDescription());
//
//                                        }
//                                    });
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError var1) {
//                                    Log.i("AE_XXX", "2 set metering spot target to ( " + var6 + " , " + var8 + " ) fail," + var1.getDescription());
//                                    if (AiriaFPVOverlayWidget.this.oldAbsTargetX > 0.0F && AiriaFPVOverlayWidget.this.oldAbsTargetY > 0.0F) {
//                                        AiriaFPVOverlayWidget var10000 = AiriaFPVOverlayWidget.this;
//                                        var10000.controlMode = var10000.exposureCrosshair.clickEvent(AiriaFPVOverlayWidget.this.controlMode, AiriaFPVOverlayWidget.this.oldAbsTargetX, AiriaFPVOverlayWidget.this.oldAbsTargetY, (float) AiriaFPVOverlayWidget.this.viewWidth, (float) AiriaFPVOverlayWidget.this.viewHeight);
//                                    }
//
//                                    KeyManager.getInstance().getValue(meteringTargetKey, new GetCallback() {
//                                        @Override
//                                        public void onSuccess(@NonNull Object o) {
//                                            Log.i("AE", "get metering spot target = " + ((Point) o).toString());
//
//                                        }
//
//                                        @Override
//                                        public void onFailure(@NonNull DJIError djiError) {
//                                            Log.i("AE", "get metering spot target fail " + djiError.getDescription());
//
//                                        }
//                                    });
//
//                                }
//                            });
//                        }
//                    }
//                } else {
//                    KeyManager.getInstance().setValue(meteringModeKey, MeteringMode.CENTER, new SetCallback() {
//                        @Override
//                        public void onSuccess() {
//                            Log.i("AE", "set metering mode to center successfully");
//                            KeyManager.getInstance().getValue(meteringModeKey, new GetCallback() {
//                                @Override
//                                public void onSuccess(@NonNull Object o) {
//                                    Log.i("AE", "get metering mode =" + ((MeteringMode) o).name());
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError djiError) {
//                                    Log.i("AE", "get metering mode fail," + djiError.getDescription());
//
//                                }
//                            });
//
//                        }
//
//                        @Override
//                        public void onFailure(@NonNull DJIError var1) {
//                            Log.i("AE", "set metering mode to center fail," + var1.getDescription());
//                            AiriaFPVOverlayWidget var10000 = AiriaFPVOverlayWidget.this;
//                            var10000.controlMode = var10000.exposureCrosshair.clickEvent(AiriaFPVOverlayWidget.this.controlMode, AiriaFPVOverlayWidget.this.oldAbsTargetX, AiriaFPVOverlayWidget.this.oldAbsTargetY, (float) AiriaFPVOverlayWidget.this.viewWidth, (float) AiriaFPVOverlayWidget.this.viewHeight);
//                            KeyManager.getInstance().getValue(meteringModeKey, new GetCallback() {
//                                @Override
//                                public void onSuccess(@NonNull Object o) {
//                                    Log.i("AE", "get metering mode =" + ((MeteringMode) o).name());
//                                }
//
//                                @Override
//                                public void onFailure(@NonNull DJIError djiError) {
//                                    Log.i("AE", "get metering mode fail," + djiError.getDescription());
//
//                                }
//                            });
//                        }
//                    });
//                }
//            } else {
//                KeyManager.getInstance().setValue(focusTargetKey, new PointF(var1, var2), new SetCallback() {
//
//                    @Override
//                    public void onSuccess() {
//                        Log.i("AE", "set focus target to ( " + var1 + " , " + var2 + " ) " + " successfully ");
//
//                        KeyManager.getInstance().getValue(focusTargetKey, new GetCallback() {
//                            @Override
//                            public void onSuccess(@NonNull Object o) {
//                                Log.i("AE", "get focus target =" + ((PointF) o).toString());
//
//                            }
//
//                            @Override
//                            public void onFailure(@NonNull DJIError djiError) {
//                                Log.i("AE", "get focus target fail," + djiError.getDescription());
//                            }
//                        });
//
//                    }
//
//                    @Override
//                    public void onFailure(@NonNull DJIError var1) {
//                        Log.i("AE", "set focus target to ( " + var1 + " , " + var2 + " ) " + " fail," + var1.getDescription());
//                        if (oldAbsTargetX > 0.0F && oldAbsTargetY > 0.0F) {
//                            controlMode = focusCrosshair.clickEvent(controlMode, oldAbsTargetX, oldAbsTargetY, (float) viewWidth, (float) viewHeight);
//                        }
//
//                        KeyManager.getInstance().getValue(focusTargetKey, new GetCallback() {
//                            @Override
//                            public void onSuccess(@NonNull Object o) {
//                                Log.i("AE", "get focus target =" + ((PointF) o).toString());
//
//                            }
//
//                            @Override
//                            public void onFailure(@NonNull DJIError djiError) {
//                                Log.i("AE", "get focus target fail," + djiError.getDescription());
//                            }
//                        });
//                    }
//                });
//            }
//
//        }
//    }
//
//    private void updateExposureCrosshair() {
//        CrossHair var1;
//        if ((var1 = this.exposureCrosshair) != null && (this.displayMode == DisplayMode.THERMAL_ONLY || this.isAELocked)) {
//            var1.setVisibility(GONE);
//        }
//
//    }
//
//    private void adjustAspectRatio(FPVDimensionsEvent var1) {
//        Log.d("Overlay", GsonUtil.toPrettyFormat(var1));
//        int var4 = var1.getViewWidth();
//        int var2 = var1.getViewHeight();
//        FPVWidget.VideoSource var3;
//        if ((var3 = var1.getVideoSource()) != null && var3.equals(this.overlayVideoSource) && var4 > 0 && var2 > 0) {
//            this.relativeViewWidth = var4;
//            this.relativeViewHeight = var2;
//            this.redraw();
//        }
//
//    }
//
//    private void redraw() {
//        this.focusCrosshair.removeCrossHairBackground();
//        this.exposureCrosshair.removeCrossHairBackground();
//        this.gridLines.adjustAspectRatio(this.relativeViewWidth, this.relativeViewHeight);
//        this.invalidate();
//    }
//
//    private void setThermalSpotMeteringTargetPoint(PointF var1) {
//        this.setValueByKey(this.targetPointKey, var1).retry(0L).subscribe((var1x) -> {
//            if (!var1x) {
//                this.thermalCrosshair.setVisibility(GONE);
//            }
//
//        }, (var0) -> {
//        });
//    }
//
//    private void updateExpose() {
//        if (this.exposureCrosshair.getVisibility() != VISIBLE) {
//            int var1 = getEvValuePos(this.mCameraEVValue);
//            this.exposureCrosshair.setCurProgress(var1);
//        }
//
//    }
//
//    private boolean isThermalType() {
//        boolean var1 = false;
//        if (this.isMultiVideoStreamSupport) {
//            if (this.currentCameraVideoStreamSource != CameraVideoStreamSource.INFRARED_THERMAL) {
//                return var1;
//            }
//        } else if (this.displayMode != DisplayMode.THERMAL_ONLY) {
//            return var1;
//        }
//
//        var1 = true;
//        return var1;
//    }
//
//    @Override
//    public void initView(Context var1, AttributeSet var2, int var3) {
//        if (!this.isInEditMode()) {
//            this.handler = new UIHandler();
//            this.overlayVideoSource = VideoSource.find(ViewUtils.parseIntAttribute(var1, var2, styleable.FPVOverlayWidget, styleable.FPVOverlayWidget_overlayVideoSource, VideoSource.AUTO.value()));
//            this.setOnTouchListener(this);
//            this.focusCrosshair = new CrossHair(var1);
//            this.focusCrosshair.setProgressChangeListener((var1x) -> {
//                this.updateEv(var1x);
//                this.handler.removeMessages(0);
//                this.handler.sendEmptyMessageDelayed(0, 2500L);
//            });
//            this.addView(this.focusCrosshair);
//            this.focusCrosshair.setVisble(false);
//            this.exposureCrosshair = new CrossHair(var1);
//            this.exposureCrosshair.setVisble(false);
//            this.exposureCrosshair.setProgressChangeListener((var1x) -> {
//                this.updateEv(var1x);
//                this.handler.removeMessages(0);
//                this.handler.sendEmptyMessageDelayed(0, 2500L);
//            });
//            this.addView(this.exposureCrosshair);
//            this.thermalCrosshair = new ThermalMeteringView(var1);
//            this.addView(this.thermalCrosshair);
//            this.gimbalControlPoint = new GimbalControlPoint(var1);
//            this.addView(this.gimbalControlPoint);
//            this.gridLines = new AiriaGridLine(var1);
//            this.addView(this.gridLines);
//            this.centerPoint = new CenterPoint(var1);
//            this.addView(this.centerPoint);
//        }
//    }
//
//    @Override
//    protected void onAttachedToWindow() {
//        super.onAttachedToWindow();
//        if (!this.isInEditMode()) {
//            CompositeSubscription var1;
//            if ((var1 = super.subscription) != null) {
//                var1.add(UXSDKEventBus.getInstance().register(FocusExposureSwitchWidget.ControlMode.class).observeOn(AndroidSchedulers.mainThread()).subscribe(new Action1<FocusExposureSwitchWidget.ControlMode>() {
//                    @Override
//                    public void call(FocusExposureSwitchWidget.ControlMode var1) {
//                        AiriaFPVOverlayWidget.this.controlMode = var1;
//                        if (var1 == ControlMode.SPOT_METER) {
//                            AiriaFPVOverlayWidget.this.exposureCrosshair.setControlMode(var1);
//                            AiriaFPVOverlayWidget.this.exposureCrosshair.setVisibility(VISIBLE);
//                            AiriaFPVOverlayWidget.this.focusCrosshair.setVisibility(GONE);
//                        } else {
//                            AiriaFPVOverlayWidget.this.focusCrosshair.setControlMode(var1);
//                            AiriaFPVOverlayWidget.this.focusCrosshair.setVisibility(VISIBLE);
//                            AiriaFPVOverlayWidget.this.exposureCrosshair.setVisibility(GONE);
//                        }
//
//                    }
//                }));
//                super.subscription.add(UXSDKEventBus.getInstance().register(FPVDimensionsEvent.class).observeOn(AndroidSchedulers.mainThread()).subscribe(new Action1<FPVDimensionsEvent>() {
//                    @Override
//                    public void call(FPVDimensionsEvent var1) {
//                        AiriaFPVOverlayWidget.this.adjustAspectRatio(var1);
//                    }
//                }));
//            }
//
//        }
//    }
//
//
//    public void cl(float xPropotion, float yProption) {
//        AiriaCamera.setAELockEnable(false);
//        try {
//            Thread.sleep(100);
//        } catch (InterruptedException e) {
//            Thread.currentThread().interrupt();
//            return;
//        }
//        Log.d(getClass().getSimpleName(), "XXX update " + xPropotion + " , " + yProption);
//        updateCameraTargetIfNeeded(xPropotion, yProption);
//    }
//
//    @Override
//    public boolean onTouch(View var1, MotionEvent var2) {
//        this.oldAbsTargetX = this.absTargetX;
//        this.oldAbsTargetY = this.absTargetY;
//        this.absTargetX = var2.getX();
//        this.absTargetY = var2.getY();
//        this.viewHeight = var1.getHeight();
//        this.viewWidth = var1.getWidth();
//        if (controlMode != ControlMode.SPOT_METER && controlMode != ControlMode.CENTER_METER) {
//            exposureCrosshair.setVisibility(GONE);
//        } else {
//            focusCrosshair.setVisibility(GONE);
//        }
//
//        float relativeWidthOffset = (float) ((this.viewWidth - this.relativeViewWidth) / 2);
//        if (relativeWidthOffset < 0) {
//            relativeWidthOffset = 0;
//        }
//        int relativeHeightOffset = (this.viewHeight - this.relativeViewHeight) / 2;
//        if (relativeHeightOffset < 0) {
//            relativeHeightOffset = 0;
//        }
//
//        int var12 = var2.getAction();
//        if (var12 != 0) {
//            if (var12 != 1) {
//                if (var12 == 2) {
//                    if (absTargetX < relativeWidthOffset) {
//                        absTargetX = (float) (relativeWidthOffset + 1);
//                    } else {
//                        if ((viewWidth - absTargetX) < relativeWidthOffset) {
//                            absTargetX = viewWidth - relativeWidthOffset - 1;
//                        }
//                    }
//
//                    if (absTargetY < relativeHeightOffset) {
//                        absTargetY = relativeHeightOffset + 1;
//                    } else if (viewHeight - absTargetY < relativeHeightOffset) {
//                        absTargetY = viewHeight - relativeHeightOffset - 1;
//                    }
//
//                    if (this.gimbalControlPoint.isVisible()) {
//                        this.gimbalControlPoint.onMove(this.absTargetX, this.absTargetY);
//                    }
//                }
//            } else {
//                this.handler.removeCallbacks(this.longPressed);
//                if (this.gimbalControlPoint.isVisible()) {
//                    if (absTargetX < relativeWidthOffset) {
//                        absTargetX = relativeWidthOffset + 1;
//                    } else if (viewWidth - absTargetX < relativeWidthOffset) {
//                        absTargetX = viewWidth - relativeWidthOffset - 1;
//                    }
//
//                    this.gimbalControlPoint.hide();
//                    this.gimbalControlPoint.onMoveEnd();
//                } else {
//                    Log.d("CLICK_OVERLAY", "aaa atx=" + absTargetX + ",aty=" + absTargetY + " ,oy=" + getY() + ",vw=" + viewWidth + ",vh=" + viewHeight
//                            + ",rwo=" + relativeWidthOffset + ",rho=" + relativeHeightOffset +
//                            ",width=" + getWidth() + ",height=" + getHeight());
//                    float xProportion = (float) (absTargetX / this.viewWidth);
//                    float yProportion = (float) (absTargetY / this.viewHeight);
//                    if (controlMode == ControlMode.SPOT_METER) {
//                        if (this.spotMeteringEnabled && !this.isAELocked &&
//                                absTargetX > relativeWidthOffset && viewWidth - absTargetX > relativeWidthOffset &&
//                                absTargetY > relativeHeightOffset && viewHeight - absTargetY > relativeHeightOffset) {
//                            Log.d("CLICK_OVERLAY", "click spot  ");
//                            this.controlMode = this.exposureCrosshair.clickEvent(controlMode, absTargetX, absTargetY, viewWidth, viewHeight);
//                            if (!this.isThermalType()) {
//                                this.exposureCrosshair.setVisble(true);
//                                this.handler.removeMessages(0);
//                                this.handler.sendEmptyMessageDelayed(0, 2500L);
//                            }
//                            this.updateCameraTargetIfNeeded(xProportion, yProportion);
//                        } else {
//                            Log.d("CLICK_OVERLAY", "click spot invalid " + spotMeteringEnabled + " " + isAELocked);
//                        }
//                    } else if (this.touchFocusEnabled && absTargetX > relativeWidthOffset &&
//                            viewWidth - absTargetX > relativeWidthOffset &&
//                            absTargetY > relativeHeightOffset &&
//                            viewHeight - absTargetY > relativeWidthOffset) {
//                        this.controlMode = this.focusCrosshair.clickEvent(controlMode,
//                                absTargetX, absTargetY, viewWidth, viewHeight);
//                        this.updateCameraTargetIfNeeded(xProportion, yProportion);
//                    }
//                }
//            }
//        } else if (absTargetX > relativeWidthOffset &&
//                viewWidth - absTargetX > relativeWidthOffset && this.gimbalControlEnabled) {
//            this.handler.postDelayed(this.longPressed, 500L);
//        }
//
//        return true;
//    }
//
//    @Override
//    public void initKey() {
//        this.gimbalControlPoint.updateKeyOnIndex(this.getKeyIndex(), 0);
//        this.aeLockKey = CameraUtil.createCameraKeys(CameraKey.AE_LOCK, this.getKeyIndex(), super.subKeyIndex);
//        this.meteringModeKey = CameraUtil.createCameraKeys(CameraKey.METERING_MODE, this.getKeyIndex(), super.subKeyIndex);
//        this.focusTargetKey = CameraUtil.createCameraKeys(CameraKey.FOCUS_TARGET, this.getKeyIndex(), super.subKeyIndex);
//        this.meteringTargetKey = CameraUtil.createCameraKeys(CameraKey.SPOT_METERING_TARGET, this.getKeyIndex(), super.subKeyIndex);
//        this.mMultiVideoStreamSupportKey = CameraKey.create(CameraKey.IS_MULTI_VIDEO_STREAM_SOURCE_SUPPORTED, this.getKeyIndex());
//        this.cameraVideoStreamSourceKey = CameraKey.create(CameraKey.CAMERA_VIDEO_STREAM_SOURCE, this.getKeyIndex());
//        int var1 = CommonUtil.getIrLensIndex(this.getKeyIndex());
//        this.temperatureDataKey = CameraUtil.createCameraKeys(CameraKey.THERMAL_TEMPERATURE_DATA, this.getKeyIndex(), var1);
//        this.targetPointKey = CameraUtil.createCameraKeys(CameraKey.THERMAL_SPOT_METERING_TARGET_POINT, this.getKeyIndex(), var1);
//        this.cameraDisPlayModeKey = CameraUtil.createCameraKeys(CameraKey.DISPLAY_MODE, super.keyIndex, var1);
//        this.thermalMeasurementModeKey = CameraUtil.createCameraKeys(CameraKey.THERMAL_MEASUREMENT_MODE, super.keyIndex, var1);
//        this.mCameraEVKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_COMPENSATION, super.keyIndex, super.subKeyIndex);
//        this.mCompensationRangeKey = CameraUtil.createCameraKeys(CameraKey.EXPOSURE_COMPENSATION_RANGE, super.keyIndex, super.subKeyIndex);
//        this.addDependentKey(this.thermalMeasurementModeKey);
//        this.addDependentKey(this.mMultiVideoStreamSupportKey);
//        this.addDependentKey(this.cameraVideoStreamSourceKey);
//        this.addDependentKey(this.mCameraEVKey);
//        this.addDependentKey(this.mCompensationRangeKey);
//        this.addDependentKey(this.temperatureDataKey);
//        this.addDependentKey(this.aeLockKey);
//        this.addDependentKey(this.meteringModeKey);
//        this.addDependentKey(this.cameraDisPlayModeKey);
//    }
//
//    @Override
//    public void updateKeyOnIndex(int var1, int var2) {
//        super.updateKeyOnIndex(var1, var2);
//        this.gimbalControlPoint.updateKeyOnIndex(KeyIndexUtils.getGimbalIndexByCameraIndex(this.getKeyIndex()), 0);
//    }
//
//    @Override
//    public void transformValue(Object var1, DJIKey var2) {
//        if (var2.equals(this.aeLockKey)) {
//            this.isAELocked = (Boolean) var1;
//        } else if (var2.equals(this.meteringModeKey)) {
//            this.meteringMode = (MeteringMode) var1;
//        } else if (var2.equals(this.temperatureDataKey)) {
//            this.temperatureValue = (Float) var1;
//        } else if (var2.equals(this.cameraDisPlayModeKey)) {
//            this.displayMode = (DisplayMode) var1;
//        } else if (var2.equals(this.mCompensationRangeKey)) {
//            this.mCompensationRange = (ExposureCompensation[]) var1;
//        } else if (var2.equals(this.mCameraEVKey)) {
//            this.mCameraEVValue = (ExposureCompensation) var1;
//        } else if (var2.equals(this.mMultiVideoStreamSupportKey)) {
//            this.isMultiVideoStreamSupport = (Boolean) var1;
//        } else if (var2.equals(this.cameraVideoStreamSourceKey)) {
//            this.currentCameraVideoStreamSource = (CameraVideoStreamSource) var1;
//        } else if (var2.equals(this.thermalMeasurementMode)) {
//            this.thermalMeasurementMode = (ThermalMeasurementMode) var1;
//        }
//
//    }
//
//    @Override
//    protected BaseWidgetAppearances getWidgetAppearances() {
//        return null;
//    }
//
//    @Override
//    public void updateWidget(DJIKey var1) {
//        if (var1.equals(this.aeLockKey)) {
//            this.updateExposureCrosshair();
//        } else if (var1.equals(this.temperatureDataKey)) {
//            this.thermalCrosshair.updateTemperatureView(this.temperatureValue);
//        } else if (var1.equals(this.mCompensationRangeKey)) {
//            if (mCompensationRange != null && mCompensationRange.length > 0) {
//                this.exposureCrosshair.updateSeekRange(mCompensationRange.length - 1);
//                this.focusCrosshair.updateSeekRange(mCompensationRange.length - 1);
//            }
//        } else if (var1.equals(this.mCameraEVKey)) {
//            this.updateExpose();
//        } else {
//            if (var1.equals(this.cameraDisPlayModeKey)) {
//                if (this.displayMode == DisplayMode.THERMAL_ONLY) {
//                    return;
//                }
//            } else {
//                if (!var1.equals(this.cameraVideoStreamSourceKey)) {
//                    if (var1.equals(this.meteringModeKey) && this.meteringMode != MeteringMode.SPOT) {
//                        this.exposureCrosshair.setVisble(false);
//                    }
//
//                    return;
//                }
//
//                if (this.currentCameraVideoStreamSource == CameraVideoStreamSource.INFRARED_THERMAL) {
//                    return;
//                }
//            }
//
//            this.thermalCrosshair.setVisibility(GONE);
//        }
//
//    }
//
//    public void setGridOverlayEnabled(boolean var1) {
//        if (!this.isGridOverlayEnabled && var1) {
//            this.addView(this.gridLines);
//        } else if (this.isGridOverlayEnabled && !var1) {
//            this.removeView(this.gridLines);
//        }
//
//        this.isGridOverlayEnabled = var1;
//    }
//
//    public boolean isGridOverlayEnabled() {
//        return this.isGridOverlayEnabled;
//    }
//
//    public void setCurrentGridOverlayType(FPVOverlayWidget.GridOverlayType var1) {
//        this.gridLines.setType(var1);
//    }
//
//    public FPVOverlayWidget.GridOverlayType getCurrentGridOverlayType() {
//        return this.gridLines.getType();
//    }
//
//
//    public void setLockAEAuto(boolean lockAEAuto) {
//        this.lockAEAuto = lockAEAuto;
//    }
//
//    private boolean lockAEAuto = false;
//
//    private void recoverAE() {
//        if (!lockAEAuto) {
//            return;
//        }
//        AiriaThreadPoolManager.execute(new Runnable() {
//            @Override
//            public void run() {
//                try {
//                    Thread.sleep(400);
//                } catch (InterruptedException e) {
//                    Thread.currentThread().interrupt();
//                    return;
//                }
//                AiriaCamera.setAELockEnable(true);
//            }
//        });
//    }
//
//    public void setSpotMeteringEnabled(boolean var1) {
//        AiriaFPVOverlayWidget var10000 = this;
//        this.spotMeteringEnabled = var1;
//        CrossHair var2 = this.exposureCrosshair;
//        byte var3;
//        if (var10000.spotMeteringEnabled) {
//            var3 = VISIBLE;
//        } else {
//            var3 = GONE;
//        }
//
//        var2.setVisibility(var3);
//    }
//
//    public boolean isSpotMeteringEnabled() {
//        return this.spotMeteringEnabled;
//    }
//
//    public boolean isGimbalControlEnabled() {
//        return this.gimbalControlEnabled;
//    }
//
//    public void setGimbalControlEnabled(boolean var1) {
//        this.gimbalControlEnabled = var1;
//    }
//
//    public boolean isTouchFocusEnabled() {
//        return this.touchFocusEnabled;
//    }
//
//    public void setTouchFocusEnabled(boolean var1) {
//        this.touchFocusEnabled = var1;
//    }
//
//    public int getEvValuePos(ExposureCompensation var1) {
//        byte var2 = 0;
//        ExposureCompensation[] var4;
//        if (this.mCompensationRange != null && var1 != null) {
//            for (int var3 = 0; var3 < (var4 = this.mCompensationRange).length; ++var3) {
//                ExposureCompensation var5 = var4[var3];
//                if (var1.value() == var5.value()) {
//                    return var3;
//                }
//            }
//        }
//
//        return var2;
//    }
//
//    class UIHandler extends Handler {
//        UIHandler() {
//        }
//
//        @Override
//        public void handleMessage(@NonNull Message var1) {
//            super.handleMessage(var1);
//            if (var1.what == 0) {
//                exposureCrosshair.setVisble(false);
//            }
//
//        }
//    }
//
//    public static enum CenterPointType {
//        NONE(0),
//        STANDARD(1),
//        CROSS(2),
//        NARROW_CROSS(3),
//        FRAME(4),
//        FRAME_AND_CROSS(5),
//        SQUARE(6),
//        SQUARE_AND_CROSS(7),
//        UNKNOWN(8);
//
//        private static CenterPointType[] values;
//        private int value;
//
//        private CenterPointType(int var3) {
//            this.value = var3;
//        }
//
//        private boolean _equals(int var1) {
//            return this.value == var1;
//        }
//
//        public static CenterPointType[] getValues() {
//            if (values == null) {
//                values = values();
//            }
//
//            return values;
//        }
//
//        public static CenterPointType find(int var0) {
//            CenterPointType var1 = UNKNOWN;
//
//            for (int var2 = 0; var2 < getValues().length; ++var2) {
//                if (getValues()[var2]._equals(var0)) {
//                    var1 = getValues()[var2];
//                    break;
//                }
//            }
//
//            return var1;
//        }
//
//        public int value() {
//            return this.value;
//        }
//    }
//
//    public static enum GridOverlayType {
//        NONE(0),
//        PARALLEL(1),
//        PARALLEL_DIAGONAL(2),
//        UNKNOWN(3);
//
//        private static GridOverlayType[] values;
//        private int value;
//
//        private GridOverlayType(int var3) {
//            this.value = var3;
//        }
//
//        private boolean _equals(int var1) {
//            return this.value == var1;
//        }
//
//        public static GridOverlayType[] getValues() {
//            if (values == null) {
//                values = values();
//            }
//
//            return values;
//        }
//
//        public static GridOverlayType find(int var0) {
//            GridOverlayType var1 = UNKNOWN;
//
//            for (int var2 = 0; var2 < getValues().length; ++var2) {
//                if (getValues()[var2]._equals(var0)) {
//                    var1 = getValues()[var2];
//                    break;
//                }
//            }
//
//            return var1;
//        }
//    }
//}
