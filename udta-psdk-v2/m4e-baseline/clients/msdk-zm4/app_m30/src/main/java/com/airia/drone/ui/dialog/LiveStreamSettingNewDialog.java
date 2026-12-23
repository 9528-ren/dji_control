package com.airia.drone.ui.dialog;

import android.content.Context;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.videopro.EncodeManager;
import com.airia.drone.videopro.ScreenEncodeManager;
import com.airia.drone.videopro.ScreenStreamUtils;
import com.fczw.aipatrol.data.LiveStreamData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

import dji.v5.ux.core.widget.fpv.FPVWidget;

public class LiveStreamSettingNewDialog extends CustomDialog {
    private final String TAG = "Patrol@LiveStreamSettingNewDialog";
    private RadioGroup mRgMimeType, rg_streamtype;
    private final LinearLayout mLyMimeType;
    private final LiveVideoResolution[] liveVideoResolutions = {
            LiveVideoResolution.VIDEO_RESOLUTION_1920_1080,
//            LiveVideoResolution.VIDEO_RESOLUTION_1440_1080,
            LiveVideoResolution.VIDEO_RESOLUTION_1280_960,
            LiveVideoResolution.VIDEO_RESOLUTION_1280_720,
            LiveVideoResolution.VIDEO_RESOLUTION_960_720,
            LiveVideoResolution.VIDEO_RESOLUTION_960_540,
            LiveVideoResolution.VIDEO_RESOLUTION_720_540,
            LiveVideoResolution.VIDEO_RESOLUTION_480_360
    };
    private final AtomicBoolean isRtmp = new AtomicBoolean(false);
    private final EditText et_dialog_rtmp_url, et_dialog_rtmp_param;
    private final EditText et_dialog_rtmp_stream_speed;
    OnLiveChangeListener onLiveChangeListener;
    Random random = new Random(32);
    private String mUrlH264 = "47.122.5.188:1935";
    private String mUrlH265 = "47.122.5.188:1935";
    private String mH264Param = null;
    private String mH265Param = null;
    private String mBiteRateH265 = "2000";
    private String mBiteRateH264 = "8000";
    private String liveStreamIpAndPort;
    private boolean isStream = false;
    private EditText et_dialog_rtmp_video_resolution;
    private EditText et_dialog_rtmp_channel;
    private Spinner spinner_dialog_live_stream_resolution;
    private int liveVideoChosenId = 0;
    private Thread watchDogThread = null;
    private LiveStreamData mLiveStreamData;
    private String mMimeType = "video/avc";

    private boolean isAircraftStream = true;

    public LiveStreamSettingNewDialog(Context context, FPVWidget fpvWidget,
                                      OnLiveChangeListener liveChangeListener, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, R.layout.dialog_live_stream_setting_new, R.style.myDialogTheme);
        onLiveChangeListener = liveChangeListener;
        et_dialog_rtmp_url = findViewById(R.id.et_dialog_rtmp_url);
        et_dialog_rtmp_param = findViewById(R.id.et_dialog_rtmp_param);
        et_dialog_rtmp_stream_speed = findViewById(R.id.et_dialog_rtmp_stream_speed);
        mLyMimeType = findViewById(R.id.ly_mimetype);
        mRgMimeType = findViewById(R.id.rg_mimetype);
        rg_streamtype = findViewById(R.id.rg_streamtype);
        rg_streamtype.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (checkedId == R.id.rb_aircraft) {
                    isAircraftStream = true;
                } else {
                    isAircraftStream = false;
                }
            }
        });
        boolean supportHevc = EncodeManager.getInstance().isSupportHevcCodec();
        if (EncodeManager.getInstance().isSupportAvcCodec() || supportHevc) {
            if (supportHevc) {
                mLyMimeType.setVisibility(View.VISIBLE);
            } else {
                mLyMimeType.setVisibility(View.GONE);
            }
            et_dialog_rtmp_url.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override
                public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        Log.i(TAG, "rtmp_url :" + et_dialog_rtmp_url.getText());
                        if (mRgMimeType.getCheckedRadioButtonId() == R.id.rb_h264) {
                            mUrlH264 = et_dialog_rtmp_url.getText().toString().trim();
                        } else {
                            mUrlH265 = et_dialog_rtmp_url.getText().toString().trim();
                        }
                        return true;
                    }
                    return false;
                }
            });
            et_dialog_rtmp_param.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override
                public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        Log.i(TAG, "rtmp_param :" + et_dialog_rtmp_param.getText());
                        if (mRgMimeType.getCheckedRadioButtonId() == R.id.rb_h264) {
                            mH264Param = et_dialog_rtmp_param.getText().toString().trim();
                        } else {
                            mH265Param = et_dialog_rtmp_param.getText().toString().trim();
                        }
                        return true;
                    }
                    return false;
                }
            });
            et_dialog_rtmp_stream_speed.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override
                public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        Log.i(TAG, "BiteRate :" + et_dialog_rtmp_stream_speed.getText());
                        if (mRgMimeType.getCheckedRadioButtonId() == R.id.rb_h264) {
                            mBiteRateH264 = et_dialog_rtmp_stream_speed.getText().toString().trim();
                        } else {
                            mBiteRateH265 = et_dialog_rtmp_stream_speed.getText().toString().trim();
                        }
                        return true;
                    }
                    return false;
                }
            });
            mRgMimeType.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(RadioGroup group, int checkedId) {
                    if (checkedId == R.id.rb_h264) {
                        mMimeType = "video/avc";
                        et_dialog_rtmp_url.setText(mUrlH264);
                        et_dialog_rtmp_param.setText(mH264Param);
                        et_dialog_rtmp_stream_speed.setText(mBiteRateH264);
                    } else {
                        mMimeType = "video/hevc";
                        et_dialog_rtmp_url.setText(mUrlH265);
                        et_dialog_rtmp_param.setText(mH265Param);
                        et_dialog_rtmp_stream_speed.setText(mBiteRateH265);
                    }
                }
            });
            findViewById(R.id.tv_positive).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String checkError = isInputSettingOK();
                    if (checkError != null) {
                        ToastUtils.setResultToToast(checkError);
                        return;
                    }
                    restoreData();
                    if (isAircraftStream) {
                        EncodeManager.getInstance().setMimeType(mMimeType);
                        if (mMimeType.equals("video/avc")) {
                            EncodeManager.getInstance().setStreamType(2);
                            EncodeManager.getInstance().setBitRate(Integer.parseInt(mBiteRateH264));
                        } else {
                            EncodeManager.getInstance().setStreamType(3);
                            EncodeManager.getInstance().setBitRate(Integer.parseInt(mBiteRateH265));
                        }
                        EncodeManager.getInstance()
                                .setStreamUrl("rtmp://" + et_dialog_rtmp_url.getText().toString().trim());
                        EncodeManager.getInstance()
                                .setStreamParam(et_dialog_rtmp_param.getText().toString().trim());
                        isRtmp.set(true);
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                collectingFromLogCat(isRtmp);
                            }
                        });
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                if (EncodeManager.getInstance().connectRtmp() >= 0) {
                                    isStream = true;
                                    if (onLiveChangeListener != null) {
                                        onLiveChangeListener.onStatusChanged(0);
                                    }
                                    getBitmapAndSend(fpvWidget);
                                    Log.i(TAG, "推流成功");
                                ToastUtils.setResultToToast("推送成功");
                                } else {
                                    Log.i(TAG, "推流失败");
                                ToastUtils.setResultToToast("连接失败，无法推流");
                                    EncodeManager.getInstance().disconnectRtmp();
                                    isRtmp.set(false);
                                }
                            }
                        });
                    } else {
                        ScreenEncodeManager.getInstance().setMimeType(mMimeType);
                        if (mMimeType.equals("video/avc")) {
                            ScreenEncodeManager.getInstance().setStreamType(2);
                            ScreenEncodeManager.getInstance().setBitRate(Integer.parseInt(mBiteRateH264));
                        } else {
                            ScreenEncodeManager.getInstance().setStreamType(3);
                            ScreenEncodeManager.getInstance().setBitRate(Integer.parseInt(mBiteRateH265));
                        }
                        ScreenEncodeManager.getInstance()
                                .setStreamUrl("rtmp://" + et_dialog_rtmp_url.getText().toString().trim());
                        ScreenEncodeManager.getInstance()
                                .setStreamParam(et_dialog_rtmp_param.getText().toString().trim());
                        isRtmp.set(true);
                        AiriaThreadPoolManager.execute(new Runnable() {
                            @Override
                            public void run() {
                                collectingFromLogCat(isRtmp);
                            }
                        });
                        clickCallback.onPositiveClick();
                    }
                    dismiss();
                }
            });

            findViewById(R.id.tv_negative).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                }
            });
        } else {
            ToastUtils.setResultToToast("无法推流");
        }
        isStream = false;
    }

    private void restoreData() {
        if (mLiveStreamData == null) {
            mLiveStreamData = LiveStreamData.getDefault();
        }
        if (et_dialog_rtmp_stream_speed.getText() != null) {
            if (mRgMimeType.getCheckedRadioButtonId() == R.id.rb_h264) {
                mBiteRateH264 = et_dialog_rtmp_stream_speed.getText().toString().trim();
            } else {
                mBiteRateH265 = et_dialog_rtmp_stream_speed.getText().toString().trim();
            }
        }
        if (et_dialog_rtmp_url.getText() != null) {
            if (mRgMimeType.getCheckedRadioButtonId() == R.id.rb_h264) {
                mUrlH264 = et_dialog_rtmp_url.getText().toString().trim();
                mH264Param = et_dialog_rtmp_param.getText().toString().trim();
            } else {
                mUrlH265 = et_dialog_rtmp_url.getText().toString().trim();
                mH265Param = et_dialog_rtmp_param.getText().toString().trim();
            }
        }
        mLiveStreamData.setH264RtmpLink(mUrlH264);
        mLiveStreamData.setH265RtmpLink(mUrlH265);
        mLiveStreamData.setH264RtmpParam(mH264Param);
        mLiveStreamData.setH265RtmpParam(mH265Param);
        mLiveStreamData.setH264BiteRate(mBiteRateH264);
        mLiveStreamData.setH265BiteRate(mBiteRateH265);
        mLiveStreamData.setLiveVideoChosenId(liveVideoChosenId);
        mLiveStreamData.setVideoWidth(liveVideoResolutions[liveVideoChosenId].getWidth());
        mLiveStreamData.setVideoHeight(liveVideoResolutions[liveVideoChosenId].getHeight());
        mLiveStreamData.setMimeType(mMimeType);
        mLiveStreamData.setInitiative(true);
        LiveStreamData.writeStreamFile(mLiveStreamData);
        if (isAircraftStream) {
            EncodeManager.getInstance().setInitiative(true);
        } else {
            ScreenEncodeManager.getInstance().setInitiative(true);
        }
    }


    private String isInputSettingOK() {
        if (et_dialog_rtmp_url == null || et_dialog_rtmp_url.getText() == null ||
                et_dialog_rtmp_url.getText().toString().isEmpty()) {
            return "推流地址不能为空";
        }
        if (et_dialog_rtmp_stream_speed == null || et_dialog_rtmp_stream_speed.getText() == null ||
                et_dialog_rtmp_stream_speed.getText().toString().trim().isEmpty()) {
            return "推流码率不能为空";
        }
        try {
            Float.parseFloat(et_dialog_rtmp_stream_speed.getText().toString().trim());
        } catch (NumberFormatException e) {
            return "推流码率必须为浮点数";
        }
        if (0 > liveVideoChosenId || liveVideoChosenId > 5) {
            return "分辨率选择不合法";
        }
        return null;
    }

    @Override
    public void show() {
        super.show();
        mLiveStreamData = LiveStreamData.readStreamFileData();
        Log.i(TAG, "show liveStreamData :" + mLiveStreamData);
        if (mLiveStreamData == null) {
            mLiveStreamData = LiveStreamData.getDefault();
        }
        if (mLiveStreamData != null) {
            if (mLiveStreamData.getH264RtmpLink() != null) {
                mUrlH264 = mLiveStreamData.getH264RtmpLink();
            }
            if (mLiveStreamData.getH265RtmpLink() != null) {
                mUrlH265 = mLiveStreamData.getH265RtmpLink();
            }
            if (!TextUtils.isEmpty(mLiveStreamData.getH264RtmpParam())) {
                mH264Param = mLiveStreamData.getH264RtmpParam();
            }
            if (!TextUtils.isEmpty(mLiveStreamData.getH265RtmpParam())) {
                mH265Param = mLiveStreamData.getH265RtmpParam();
            }
            if (mLiveStreamData.getH264BiteRate() != null) {
                mBiteRateH264 = mLiveStreamData.getH264BiteRate();
            }
            if (mLiveStreamData.getH265BiteRate() != null) {
                mBiteRateH265 = mLiveStreamData.getH265BiteRate();
            }
            if (mLiveStreamData.getMimeType() != null) {
                mMimeType = mLiveStreamData.getMimeType();
            }
            liveVideoChosenId = mLiveStreamData.getLiveVideoChosenId();
        }
        if (mLyMimeType.getVisibility() == View.VISIBLE) {
            if (mMimeType.equals("video/avc")) {
                mRgMimeType.check(R.id.rb_h264);
                et_dialog_rtmp_url.setText(mUrlH264);
                et_dialog_rtmp_param.setText(mH264Param);
                et_dialog_rtmp_stream_speed.setText(mBiteRateH264);
            } else if (mMimeType.equals("video/hevc")) {
                mRgMimeType.check(R.id.rb_h265);
                et_dialog_rtmp_url.setText(mUrlH265);
                et_dialog_rtmp_param.setText(mH265Param);
                et_dialog_rtmp_stream_speed.setText(mBiteRateH265);
            }
        } else {
            mMimeType = "video/avc";
            et_dialog_rtmp_url.setText(mUrlH264);
            et_dialog_rtmp_param.setText(mH264Param);
            et_dialog_rtmp_stream_speed.setText(mBiteRateH264);
        }
    }

    public void release() {
        Log.i(TAG, "release: lvs start");
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                if (isAircraftStream) {
                    EncodeManager.getInstance().releaseEncoder();
                } else {
                    ScreenEncodeManager.getInstance().releaseEncoder();
                    ScreenStreamUtils.getInstance().tearDownMediaProjection();
                    ScreenStreamUtils.getInstance().stopVirtual();
                }
                if (onLiveChangeListener != null) {
                    onLiveChangeListener.onStatusChanged(2);
                }
                ToastUtils.setResultToToast("停止推流");
                if (watchDogThread != null && watchDogThread.isAlive()) {
                    watchDogThread.interrupt();
                }
                watchDogThread = null;
                isStream = false;
                isRtmp.set(false);
                Log.i(TAG, "release: lvs end");
            }
        });
    }

    private void getBitmapAndSend(FPVWidget fpvWidget) {
        Log.i(TAG, "getBitmapAndSend start");
        EncodeManager.getInstance().setWidthHeight(liveVideoResolutions[liveVideoChosenId]
                .getWidth(), liveVideoResolutions[liveVideoChosenId].getHeight());
        EncodeManager.getInstance().setBitRate(Integer
                .parseInt(et_dialog_rtmp_stream_speed.getText().toString().trim()));
        EncodeManager.getInstance().initEncoder();
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                    return;
                }
                while (EncodeManager.getInstance().isRunning()) {
                    long startTime = System.currentTimeMillis();
                    Log.v(TAG, "getBitmapAndSend getBitmap start");
                    try {
                        Bitmap bitmap = fpvWidget.getBitmap(liveVideoResolutions[liveVideoChosenId]
                                .getWidth(), liveVideoResolutions[liveVideoChosenId].getHeight());
                        Log.v(TAG, "getBitmapAndSend getBitmap end " + bitmap.getWidth() + " " + bitmap.getHeight() +
                                " " + bitmap.hashCode() + " " + (System.currentTimeMillis() - startTime));
                        if (!bitmap.isRecycled()) {
                            EncodeManager.getInstance().encodeAndSend(bitmap);
                        }
                        Log.v(TAG, "getBitmapAndSend encodeAndSend end:" + (System.currentTimeMillis() - startTime));
                        if (System.currentTimeMillis() - startTime < 40 &&
                                0 < System.currentTimeMillis() - startTime) {
                            try {
                                Thread.sleep(Math.max(40 - (System.currentTimeMillis() - startTime), 0));
                            } catch (InterruptedException e) {
                                Log.e(TAG, "getBitmapAndSend sleep time Exception :" + e.toString());
                                Thread.currentThread().interrupt();
                                break;
                            }
                        }
                        Log.v(TAG, "getBitmapAndSend end :" + (System.currentTimeMillis() - startTime));
                    } catch (Exception exception) {
                        Log.e(TAG, "getBitmapAndSend error:" + exception);
                    }
                }
            }
        });
    }

    public void collectingFromLogCat(AtomicBoolean flag) {
        String[] logcatCmd = {
                "logcat", "-c"
        };
        String shellCmd = "logcat -v time -s *:D";
        Process process = null;
        Runtime runtime = Runtime.getRuntime();
        BufferedReader reader = null;
        Log.i(TAG, " watch logcat start");
        try {
            runtime.exec(logcatCmd).waitFor();
            process = runtime.exec(shellCmd);
            reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line = null;
            while ((line = reader.readLine()) != null && flag.get()) {
                if (line.contains("ALGCV")) {
                    Log.d(TAG, line.replace("ALGCV", "algcv"));
                }
            }
            Log.i(TAG, "watch logcat end");
        } catch (Exception e) {
            Log.printErrStackTrace(TAG, e, "error logcat ");
        } finally {
            try {
                if (reader != null) {
                    reader.close();
                }
            } catch (IOException e) {
                Log.printErrStackTrace(TAG, e, "error logcat close");
            }
        }
    }


    public interface OnLiveChangeListener {
        void onStatusChanged(int var1);
    }

    public static class LiveVideoResolution {
        int width;
        int height;

        public LiveVideoResolution(int width, int height) {
            this.width = width;
            this.height = height;
        }

        public int getWidth() {
            return width;
        }

        public int getHeight() {
            return height;
        }

        public static LiveVideoResolution VIDEO_RESOLUTION_1920_1080 = new LiveVideoResolution(1920, 1080);
        public static LiveVideoResolution VIDEO_RESOLUTION_1280_960 = new LiveVideoResolution(1280, 960);
        public static LiveVideoResolution VIDEO_RESOLUTION_1280_720 = new LiveVideoResolution(1280, 720);
        public static LiveVideoResolution VIDEO_RESOLUTION_960_720 = new LiveVideoResolution(960, 720);
        public static LiveVideoResolution VIDEO_RESOLUTION_960_540 = new LiveVideoResolution(960, 540);
        public static LiveVideoResolution VIDEO_RESOLUTION_720_540 = new LiveVideoResolution(720, 540);
        public static LiveVideoResolution VIDEO_RESOLUTION_480_360 = new LiveVideoResolution(480, 360);
    }

}
