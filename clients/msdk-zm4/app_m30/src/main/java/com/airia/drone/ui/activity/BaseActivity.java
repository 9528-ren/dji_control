package com.airia.drone.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Display;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.airia.drone.application.App;
import com.airia.drone.callback.StreamStatusCallback;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.dialog.DataDialogUtil;
import com.fczw.aipatrol.data.ResponseTResult;
import com.fczw.aipatrol.http.FCSubscriberT;
import com.fczw.aipatrol.http.UserApiUtil;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.tencent.mars.xlog.Log;

import java.lang.ref.WeakReference;
import java.util.Calendar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

import me.jessyan.autosize.AutoSizeCompat;


/**
 * @author chengzhen
 */
public class BaseActivity extends AppCompatActivity {

    protected String TAG = "Patrol@" + getClass().getSimpleName();
    private boolean isResized = false;
    private static int startCount = 0;
    private static int stopCount = 0;
    protected float kpPitch = 0.5f;
    protected boolean facingSun = false;
    private Calendar calendar = Calendar.getInstance();
    protected boolean isLogout = false;
    protected boolean isPaused = false;

    public static boolean isAppInForeground() {
        Log.d("APP", "-life- isAppInForeground：" + startCount + "-" + stopCount);
        return startCount > stopCount;
    }

    protected void refreshFacing(double lat, double lon, double head, int hour, double pitch) {
        int year = calendar.get(Calendar.YEAR);
        int month = calendar.get(Calendar.MONTH) + 1;
        int day = calendar.get(Calendar.DATE);
        if (hour < 0) {
            hour = calendar.get(Calendar.HOUR_OF_DAY);
        }
        int minute = calendar.get(Calendar.MINUTE);
        int second = calendar.get(Calendar.SECOND);

        double JD0 = (int) (365.25 * (year - 1)) + (int) (30.6001 * (1 + 13)) + 1 + hour / 24 + 1720981.5;
        double JD2;

        if (month <= 2) {
            JD2 = (int) (365.25 * (year - 1)) + (int) (30.6001 * (month + 13)) + day + hour / 24 + 1720981.5;
        } else {
            JD2 = (int) (365.25 * year) + (int) (30.6001 * (month + 1)) + day + hour / 24 + 1720981.5;
        }
        double DOY = JD2 - JD0 + 1;
        double N0 = 79.6764 + 0.2422 * (year - 1985) - (int) ((year - 1985) / 4.0);
        double sitar = 2 * Math.PI * (DOY - N0) / 365.2422;
        double ED1 = 0.3723 + 23.2567 * Math.sin(sitar) +
                0.1149 * Math.sin(2 * sitar) -
                0.1712 * Math.sin(3 * sitar) -
                0.758 * Math.cos(sitar) +
                0.3656 * Math.cos(2 * sitar) +
                0.0201 * Math.cos(3 * sitar);
        double ED = ED1 * Math.PI / 180;
        int timeZone;
        int shangValue = (int) (lon / 15);
        double yushuValue = Math.abs(lon % 15);
        if (yushuValue <= 7.5) {
            timeZone = shangValue;
        } else {
            timeZone = shangValue + (lon > 0 ? 1 : -1);
        }
        double dLon = 0;
        if (lon >= 0) {
            if (timeZone == -13) {
                dLon = lon - (Math.floor((lon * 10 - 75) / 150) + 1) * 15.0;
            } else {
                dLon = lon - 8 * 15.0;  //地球上某一点与其所在时区中心的经度差
            }
        } else {
            if (timeZone == -13) {
                dLon = (Math.floor((lon * 10 - 75) / 150) + 1) * 15.0 - lon;
            } else {
                dLon = timeZone * 15.0 - lon;
            }
        }

        double Et = 0.0028 - 1.9857 * Math.sin(sitar) + 9.9059 * Math.sin(2 * sitar)
                - 7.0924 * Math.cos(sitar) - 0.6882 * Math.cos(2 * sitar);
        double gtdt1 = hour + minute / 60.0 + second / 3600.0 + dLon / 15;
        double gtdt = gtdt1 + Et / 60.0;
        double dTimeAngle1 = 15.0 * (gtdt - 12);
        double dTimeAngle = dTimeAngle1 * Math.PI / 180;
        double latitudeArc = lat * Math.PI / 180;

        double HeightAngleArc = Math.asin(Math.sin(latitudeArc) * Math.sin(ED) + Math.cos(latitudeArc) * Math.cos(ED) * Math.cos(dTimeAngle));

        double CosAzimuthAngle = (Math.sin(HeightAngleArc) * Math.sin(latitudeArc) - Math.sin(ED)) / Math.cos(HeightAngleArc) / Math.cos(latitudeArc);
        double AzimuthAngleArc = Math.acos(CosAzimuthAngle);
        double HeightAngle = HeightAngleArc * 180 / Math.PI;
        double ZenithAngle = 90 - HeightAngle;
        double AzimuthAngle1 = AzimuthAngleArc * 180 / Math.PI;
        double AzimuthAngle = 0;
        if (dTimeAngle < 0) {
            AzimuthAngle = 180 - AzimuthAngle1;
        } else {
            AzimuthAngle = 180 + AzimuthAngle1;
        }
//        Log.i(TAG,
//                String.format(" 角顶：%f 高：%f 方：%f ",
//                        ZenithAngle,
//                        HeightAngle,
//                        AzimuthAngle));
        if (head < 0) {
            head += 360;
        }

        int dissAngle = (int) Math.abs(head - AzimuthAngle);
        if (dissAngle > 60) {
            kpPitch = 0.5f;
            facingSun = false;
//            Log.e(TAG, "顺,角差" + dissAngle + ",kp=" + kpPitch);
        } else {
            facingSun = true;
            if (pitch > -20) {
                kpPitch = 0.85f;
            } else if (pitch > -50) {
                kpPitch = 0.7f;
            } else if (pitch > -70) {
                kpPitch = 0.6f;
            } else {
                kpPitch = 0.55f;
            }
//            Log.e(TAG, "逆,角差" + dissAngle + ",kp=" + kpPitch);
        }
    }


    private ExecutorService heartBeatService;
    private AtomicBoolean isHeartBeating = new AtomicBoolean(false);
    private WeakReference<StreamStatusCallback> mStreamStatusCallbackWeakRef;
    public static final int HEART_BEAT_HIGH_INTERVAL = 1000;
    public static final int HEART_BEAT_LOW_INTERVAL = 30000;

    private FCSubscriberT<ResponseTResult.StreamBean> heartBeatSubscriber = null;

    protected void startHeartBeat(String taskNO, String sn, StreamStatusCallback streamStatusCallback) {
        mStreamStatusCallbackWeakRef = new WeakReference<>(streamStatusCallback);
        if (TextUtils.isEmpty(sn)) {
            Log.e(TAG, "序列号为空,无法推送心跳");
            return;
        }
        if (isHeartBeating.compareAndSet(false, true)) {
            heartBeatService = AiriaThreadPoolManager.getExecutorService(1, "heartbeat-service");
            heartBeatService.execute(new Runnable() {
                @Override
                public void run() {
                    Log.i(TAG, "开始推送心跳");
                    AtomicBoolean isHeartBeatEnd = new AtomicBoolean(false);
                    while (isHeartBeating.get()) {
                        Activity crtAc = App.getInstance().getCrtActivity();
                        if (crtAc == null || crtAc.isFinishing() || crtAc.isDestroyed()) {
                            break;
                        }
                        boolean isHigh = SharedPreferencesUtil.getHeartbeatHighFrequency(App.getInstance().getApplication());
//                        Log.i(TAG, "HeartBeat isHigh:" + isHigh);
                        int interval = HEART_BEAT_LOW_INTERVAL;
                        if (isHigh) {
                            interval = HEART_BEAT_HIGH_INTERVAL;
                        }
                        try {
                            Log.i(TAG, AiriaDroneStatus.getDroneStatus().toString());
                            if (isHeartBeatEnd.compareAndSet(false, true)) {
                                heartBeatSubscriber = new FCSubscriberT<ResponseTResult.StreamBean>(TAG, "心跳") {
                                    @Override
                                    public void onSucceed(@NonNull ResponseTResult.StreamBean streamBean) {
                                        if (mStreamStatusCallbackWeakRef != null) {
                                            StreamStatusCallback callback = mStreamStatusCallbackWeakRef.get();
                                            if (callback != null) {
                                                        /*ResponseTResult.StreamBean mockStreamBean = new ResponseTResult.StreamBean();
                                                        mockStreamBean.setStream_switch(2);
                                                        mockStreamBean.setStream_zip(0);
                                                        String streamAddr = "rtmp://172.19.212.74:1935/live/test1";
                                                        mockStreamBean.setStream_addr(null);
                                                        mockStreamBean.setStream_phone_addr(streamAddr);
                                                        streamBean = mockStreamBean;*/
                                                callback.onStreamChange(streamBean.getStream_addr(), streamBean.getStream_phone_addr(),
                                                        streamBean.getStream_zip(), streamBean.getStream_switch());
                                            }
                                        }
                                        isHeartBeatEnd.set(false);
                                    }

                                    @Override
                                    public void onError(Throwable e) {
                                        super.onError(e);
                                        isHeartBeatEnd.set(false);
                                        if (e.getMessage() != null && e.getMessage().contains("授权已失效")) {
                                            stopHeartBeat();
                                            Activity temp = App.getInstance().getCrtActivity();
                                            if (temp != null && !temp.isFinishing() && !temp.isDestroyed() && !(temp instanceof LaunchActivity)) {
                                                temp.runOnUiThread(() -> showGoToLoginActivity(temp));
                                            }
                                        }
                                    }
                                };
                                UserApiUtil
                                        .heartBeat(ResponseTResult.StreamBean.class, AiriaDroneStatus.getDroneStatus().sn, AiriaDroneStatus.getDroneStatus().model)
                                        .subscribe(heartBeatSubscriber);
                            }
                            Thread.sleep(interval);
                        } catch (InterruptedException e) {
                            Log.e(TAG, "心跳推送失败，被中断2");
                            Thread.currentThread().interrupt();
                            isHeartBeating.set(false);
                            return;
                        }
                    }
                    Log.i(TAG, "停止推送心跳");
                }
            });
        }
    }

    protected AlertDialog alertDialog;

    protected void showGoToLoginActivity(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (alertDialog == null) {
            alertDialog = new AlertDialog.Builder(this)
                    .setTitle("登录已过期")
                    .setNegativeButton("退出应用", (dialog, which) -> {
                        App.getInstance().stopAllActivity();
                        System.exit(0);
                    })
                    .setCancelable(false)
                    .create();
        }
        if (!alertDialog.isShowing()) {
            alertDialog.show();
        }
    }

    protected void gotoLoginActivity() {
        isLogout = true;
        Intent intent = new Intent(this, LaunchActivity.class);
        startActivity(intent);
        finish();
    }

    protected void stopHeartBeat() {
        if (mStreamStatusCallbackWeakRef != null) {
            mStreamStatusCallbackWeakRef.clear();
        }
        mStreamStatusCallbackWeakRef = null;
        if (isHeartBeating.compareAndSet(true, false)) {
            AiriaThreadPoolManager.shutdownThreadPoolNow(heartBeatService);
            if (heartBeatSubscriber != null) {
                heartBeatSubscriber.unsubscribe();
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Log.d(TAG, "-life- onCreate");
        // 补全工程修改：requestFeature 必须在内容添加前调用，移到 super.onCreate 之前
        requestNoTitleSafely();
        super.onCreate(savedInstanceState);
        App.getInstance().addActivity(this);
        initBar();
    }


    @Override
    public void onBackPressed() {
        Log.d(TAG, "-life- onBackPressed");
        super.onBackPressed();
    }

    @Override
    protected void onStop() {
        Log.d(TAG, "-life- onStop");
        super.onStop();
        stopCount++;
    }


    @Override
    protected void onStart() {
        Log.d(TAG, "-life- onStart");
        super.onStart();
        startCount++;
    }

    @Override
    protected void onResume() {
        Log.d(TAG, "-life- onResume");
        App.getInstance().setCrtActivity(this);
        super.onResume();
        isPaused = false;

    }

    @Override
    protected void onPause() {
        Log.d(TAG, "-life- onPause");
        super.onPause();
        isPaused = true;
    }

    @Override
    public void onLowMemory() {
        Log.d(TAG, "-life- onLowMemory");
        System.gc();
        super.onLowMemory();
    }

    @Override
    public void onTrimMemory(int level) {
        Log.d(TAG, "-life- onTrimMemory" + level);
        super.onTrimMemory(level);
    }

    @Override
    public void onAttachedToWindow() {
        Log.d(TAG, "-life- onAttachedToWindow");
        super.onAttachedToWindow();
    }

    @Override
    public void onDetachedFromWindow() {
        Log.d(TAG, "-life- onDetachedFromWindow");
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDestroy() {
        Log.d(TAG, "-life- onDestroy");
        DataDialogUtil.destroy();
        super.onDestroy();
        App.getInstance().removeActivity(this);
        if (alertDialog != null && alertDialog.isShowing()) {
            alertDialog.dismiss();
        }
    }

    @Override
    public Resources getResources() {
        try {
            boolean isPortrait = true;
            if (getWindowManager() != null) {
                Display display = getWindowManager().getDefaultDisplay();
                isPortrait = display.getWidth() < display.getHeight();
            }
            if (!isPortrait) {
                if (!isResized && Looper.myLooper() == Looper.getMainLooper()) {
                    Log.d(TAG, "resize UI ");
                    isResized = true;
                    AutoSizeCompat.autoConvertDensityOfGlobal(super.getResources());//如果没有自定义需求用这个方法
//                AutoSizeCompat.autoConvertDensity(super.getResources(), 940, true);//如果有自定义需求就用这个方法
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return super.getResources();
    }

    private void initBar() {
        //取消状态栏的标题（已移到 onCreate 开头的 requestNoTitleSafely）
        //判断SDK的版本是否 =21
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            //允许页面可以拉伸到顶部状态栏并且定义顶部状态栏透名
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
            //设置全屏显示
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            //设置状态栏为透明
            window.setStatusBarColor(Color.TRANSPARENT);
            //设置虚拟键为透明
            window.setNavigationBarColor(Color.TRANSPARENT);
        }
    }

    private void requestNoTitleSafely() {
        try {
            getWindow().requestFeature(Window.FEATURE_NO_TITLE);
        } catch (Exception e) {
            Log.w(TAG, "requestFeature(FEATURE_NO_TITLE) ignored: " + e.getMessage());
        }
    }
}
