//package com.airia.drone.ui.dialog;
//
//import android.content.Context;
//import android.view.Gravity;
//import android.view.View;
//import android.widget.AdapterView;
//import android.widget.CheckBox;
//import android.widget.CompoundButton;
//import android.widget.EditText;
//import android.widget.Spinner;
//
//import androidx.annotation.NonNull;
//
//import com.airia.drone.R;
//import com.fczw.aipatrol.util.AiriaThreadPoolManager;
//import com.fczw.aipatrol.util.SharedPreferencesUtil;
//import com.fczw.aipatrol.util.ToastUtils;
//import com.tencent.mars.xlog.Log;
//
//import java.util.concurrent.CountDownLatch;
//import java.util.concurrent.TimeUnit;
//
//import dji.sdk.sdkmanager.DJISDKManager;
//import dji.sdk.sdkmanager.LiveStreamManager;
//import dji.sdk.sdkmanager.LiveVideoBitRateMode;
//import dji.sdk.sdkmanager.LiveVideoResolution;
//
//public class LiveStreamSettingDialog extends CustomDialog {
//    private LiveStreamManager liveStreamManager;
//    private String liveStreamIpAndPort;
//
//    private String TAG = "LiveStream";
//
//    private boolean isStream = false;
//    private EditText et_dialog_rtmp_url, et_dialog_rtmp_stream_speed, et_dialog_rtmp_video_resolution;
//    private Spinner spinner_dialog_live_stream_resolution;
//    private CheckBox sw_dialog_is_manual_bitrate;
//
//    private long gcTime = 0;
//
//
//    public long getStartLiveStreamTime() {
//        return startLiveStreamTime;
//    }
//
//    private long startLiveStreamTime = 0;
//    private final LiveVideoResolution[] liveVideoResolutions = {
//            LiveVideoResolution.VIDEO_RESOLUTION_1920_1080,
////            LiveVideoResolution.VIDEO_RESOLUTION_1440_1080,
//            LiveVideoResolution.VIDEO_RESOLUTION_1280_960,
//            LiveVideoResolution.VIDEO_RESOLUTION_1280_720,
//            LiveVideoResolution.VIDEO_RESOLUTION_960_720,
//            LiveVideoResolution.VIDEO_RESOLUTION_960_540,
//            LiveVideoResolution.VIDEO_RESOLUTION_720_540,
//            LiveVideoResolution.VIDEO_RESOLUTION_480_360
//    };
//
//    private int liveVideoChosenId = 2;
//    private boolean useManualVideoBitRate = false;
//    private Thread watchDogThread = null;
//
//
//    LiveStreamManager.OnLiveErrorStatusListener onLiveErrorStatusListener = new LiveStreamManager.OnLiveErrorStatusListener() {
//        @Override
//        public void onError(int i, String s) {
//            Log.i(TAG, "liveStreamManager error status code=" + i + " msg=" + s);
//        }
//    };
//
//    LiveStreamManager.OnLiveChangeListener onLiveChangeListener;
//
//
//    public LiveStreamSettingDialog(Context context, int width, int height, @NonNull LiveStreamManager.OnLiveChangeListener liveChangeListener) {
//        super(context, width, height, R.layout.dialog_live_stream_setting, R.style.myDialogTheme, Gravity.CENTER);
//
//        onLiveChangeListener = liveChangeListener;
//        liveStreamManager = DJISDKManager.getInstance().getLiveStreamManager();
//        if (liveStreamManager != null) {
//            Log.i(TAG, "liveStreamManager add listener");
//            liveStreamManager.addLiveErrorStatusListener(onLiveErrorStatusListener);
////            liveStreamManager.registerListener(onLiveChangeListener);
//            liveStreamIpAndPort = SharedPreferencesUtil.getSpDefaultLiveStreamUrl(context);
//            et_dialog_rtmp_url = findViewById(R.id.et_dialog_rtmp_url);
//            et_dialog_rtmp_url.setText(liveStreamIpAndPort);
//            et_dialog_rtmp_stream_speed = findViewById(R.id.et_dialog_rtmp_stream_speed);
//            et_dialog_rtmp_stream_speed.setText("2048");
//            spinner_dialog_live_stream_resolution = findViewById(R.id.spinner_dialog_live_stream_resolution);
//            spinner_dialog_live_stream_resolution.setSelection(2);
//            spinner_dialog_live_stream_resolution.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
//                @Override
//                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
//                    liveVideoChosenId = position;
//                }
//
//                @Override
//                public void onNothingSelected(AdapterView<?> parent) {
//
//                }
//            });
//
//            sw_dialog_is_manual_bitrate = findViewById(R.id.cb_dialog_is_manual_bitrate);
//            sw_dialog_is_manual_bitrate.setChecked(false);
//            sw_dialog_is_manual_bitrate.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
//                @Override
//                public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
//                    useManualVideoBitRate = isChecked;
//                }
//            });
//            findViewById(R.id.tv_positive).setOnClickListener(new View.OnClickListener() {
//                @Override
//                public void onClick(View v) {
//                    String checkError = isInputSettingOK();
//                    if (checkError != null) {
//                        ToastUtils.setResultToToast(checkError);
//                        return;
//                    }
//                    liveStreamManager.setLiveUrl("rtmp://" + et_dialog_rtmp_url.getText().toString().trim());
//                    liveStreamManager.setVideoEncodingEnabled(true);
//                    liveStreamManager.setLiveVideoBitRateMode(useManualVideoBitRate ? LiveVideoBitRateMode.MANUAL : LiveVideoBitRateMode.AUTO);
//                    liveStreamManager.setLiveVideoBitRate(Float.parseFloat(et_dialog_rtmp_stream_speed.getText().toString().trim()));
//                    liveStreamManager.setLiveVideoResolution(liveVideoResolutions[liveVideoChosenId]);
//                    Log.i(TAG, "开始推流到" + liveStreamManager.getLiveUrl());
//                    int errorCode = liveStreamManager.startStream();
//                    if (errorCode == 0) {
//                        isStream = true;
//                        if (onLiveChangeListener != null) {
//                            onLiveChangeListener.onStatusChanged(0);
//                        }
//                        AiriaThreadPoolManager.execute(new Runnable() {
//                            @Override
//                            public void run() {
//                                Log.i(TAG, "推流br=" + liveStreamManager.getLiveVideoBitRate() + ",fps=" + liveStreamManager.getLiveVideoFps() +
//                                        ",rl=" + liveStreamManager.getLiveVideoResolution() + ",bm=" + liveStreamManager.getLiveVideoBitRateMode());
//                                SharedPreferencesUtil.setSpDefaultLiveStreamUrl(context, et_dialog_rtmp_url.getText().toString().trim());
//                                gcTime = System.currentTimeMillis();
//                                System.gc();
//                                if (watchDogThread == null) {
//                                    watchDogThread = new Thread(new Runnable() {
//                                        @Override
//                                        public void run() {
////                                    Random random = new Random(32);
//                                            while (isStream) {
//                                                try {
//                                                    Thread.sleep(2000);
//                                                } catch (InterruptedException e) {
//                                                    Thread.currentThread().interrupt();
//                                                    return;
//                                                }
////                                        Gimbal gimbal = AiriaAircraft.getGimbal();
////                                        if (gimbal != null) {
////                                            float pitchAngle = -random.nextInt(10) * 9;
////                                            gimbal.rotate(new Rotation.Builder()
////                                                            .time(0.3f)
////                                                            .pitch(pitchAngle)
////                                                            .roll(Rotation.NO_ROTATION)
////                                                            .yaw(Rotation.NO_ROTATION)
////                                                            .mode(RotationMode.ABSOLUTE_ANGLE).build(),
////                                                    new CommonCallbacks.CompletionCallback() {
////                                                        @Override
////                                                        public void onResult(DJIError djiError) {
////                                                            Log.i(TAG, djiError == null ? "云台旋转成功" : "云台旋转失败，" + djiError.getDescription());
////                                                        }
////                                                    });
////                                        }
//                                                if (System.currentTimeMillis() - gcTime > 30_000L) {
//                                                    gcTime = System.currentTimeMillis();
//                                                    System.gc();
//                                                }
//                                                if (DJISDKManager.getInstance().getLiveStreamManager().getLiveVideoFps() < 1) {
//                                                    Log.i(TAG, "推流断了");
//                                                    CountDownLatch countDownLatch = new CountDownLatch(1);
//                                                    AiriaThreadPoolManager.execute(new Runnable() {
//                                                        @Override
//                                                        public void run() {
//                                                            try {
//                                                                Thread.sleep(1000);
//                                                            } catch (InterruptedException e) {
//                                                                Thread.currentThread().interrupt();
//                                                                return;
//                                                            }
//                                                            liveStreamManager.stopStream();
//                                                            try {
//                                                                Thread.sleep(3000);
//                                                            } catch (InterruptedException e) {
//                                                                Thread.currentThread().interrupt();
//                                                                return;
//                                                            }
//                                                            liveStreamManager.startStream();
//                                                            try {
//                                                                Thread.sleep(1000);
//                                                            } catch (InterruptedException e) {
//                                                                Thread.currentThread().interrupt();
//                                                                return;
//                                                            }
//                                                            countDownLatch.countDown();
//                                                        }
//                                                    });
//                                                    try {
//                                                        boolean isRestart = countDownLatch.await(10, TimeUnit.SECONDS);
//                                                        if (!isRestart) {
//                                                            Log.i(TAG, "推流无法重启");
//                                                        }
//                                                    } catch (Exception e) {
//                                                        e.printStackTrace();
//                                                        break;
//                                                    }
//                                                }
//
//                                            }
//                                        }
//                                    });
//                                    watchDogThread.start();
//                                }
//                                Log.i(TAG, "推流成功");
//                                ToastUtils.setResultToToast("推送成功");
//                                startLiveStreamTime = System.currentTimeMillis();
//                            }
//                        });
//                        dismiss();
//                    } else {
//                        Log.i(TAG, "推流失败" + errorCode);
//                        ToastUtils.setResultToToast("推流失败");
//                    }
//                }
//            });
//
//            findViewById(R.id.tv_negative).setOnClickListener(new View.OnClickListener() {
//                @Override
//                public void onClick(View v) {
//                    dismiss();
//                }
//            });
//        } else {
//            ToastUtils.setResultToToast("无法推流");
//        }
//        isStream = false;
//    }
//
//
//    private String isInputSettingOK() {
//        if (et_dialog_rtmp_url == null || et_dialog_rtmp_url.getText() == null ||
//                et_dialog_rtmp_url.getText().toString().isEmpty()) {
//            return "推流地址不能为空";
//        }
//        if (et_dialog_rtmp_stream_speed == null || et_dialog_rtmp_stream_speed.getText() == null ||
//                et_dialog_rtmp_stream_speed.getText().toString().trim().isEmpty()) {
//            return "推流码率不能为空";
//        }
//        try {
//            Float.parseFloat(et_dialog_rtmp_stream_speed.getText().toString().trim());
//        } catch (NumberFormatException e) {
//            return "推流码率必须为浮点数";
//        }
//        if (0 > liveVideoChosenId || liveVideoChosenId > 5) {
//            return "分辨率选择不合法";
//        }
//        return null;
//    }
//
//    public void release() {
//        if (liveStreamManager != null) {
//            liveStreamManager.removeLiveErrorStatusListener(onLiveErrorStatusListener);
////            liveStreamManager.unregisterListener(onLiveChangeListener);
//            liveStreamManager.stopStream();
//            if (onLiveChangeListener != null) {
//                onLiveChangeListener.onStatusChanged(2);
//            }
//            ToastUtils.setResultToToast("停止推流");
//        }
//        if (watchDogThread != null && watchDogThread.isAlive()) {
//            watchDogThread.interrupt();
//        }
//        watchDogThread = null;
//        isStream = false;
//    }
//
//
//}
