package com.fczw.aipatrol.autopilot;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.RectF;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import cn.maicro.ai.SnpeEnv;
import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import com.airia.drone.application.App;
import com.airia.drone.core.AiriaAircraft;
import com.airia.drone.core.AiriaDetectUtil;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.data_process.AIResultMessage;
import com.airia.drone.data_process.RecordMessage;
import com.airia.drone.map.MapData;
import com.airia.drone.ui.activity.MainActivity;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavEventNotifier;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerAttrBean;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.autopilot.peiwang.stage.PeiWangDiagonalTowerShotStage;
import com.fczw.aipatrol.autopilot.peiwang.stage.PeiWangFlyToTowerStage;
import com.fczw.aipatrol.autopilot.peiwang.stage.PeiWangFlyToTowerStageTest;
import com.fczw.aipatrol.autopilot.peiwang.stage.PeiWangModelingShotStage;
import com.fczw.aipatrol.autopilot.peiwang.stage.PeiWangTakeoffStage;
import com.fczw.aipatrol.autopilot.peiwang.stage.PeiWangTowerShotPreparationStage;
import com.fczw.aipatrol.autopilot.peiwang.stage.PeiWangTowerShotStage;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianNavEventNotifier;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianNavHandler;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianTaskManager;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;
import com.fczw.aipatrol.autopilot.shudian.jijian.stage.JiJianFlyToTowerStage;
import com.fczw.aipatrol.autopilot.shudian.jijian.stage.JiJianTakeoffStage;
import com.fczw.aipatrol.autopilot.shudian.jijian.stage.JiJianTowerForwardAndBackwardSideStage;
import com.fczw.aipatrol.autopilot.shudian.jijian.stage.JiJianTowerHeightFixStage;
import com.fczw.aipatrol.autopilot.shudian.jijian.stage.JiJianTowerLeftAndRightSideStage;
import com.fczw.aipatrol.autopilot.shudian.jijian.stage.JiJianTowerWireDirectionAngleFixStage;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunNavEventNotifier;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunNavHandler;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunTaskManager;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerSideShootStrategy;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.stage.KuaiXunFlyToTowerStage;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.stage.KuaiXunShotStage;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.stage.KuaiXunTakeoffStage;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.stage.KuaiXunTongDaoRecordStage;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.stage.KuaiXunTowerHeightFixStage;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.stage.KuaiXunTowerWireDirectionAngleFixStage;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.status.MaicroWorkState;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.FlyTask;
import com.fczw.authchecklib.CheckClient;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.common.LocationCoordinate3D;
import dji.sdk.keyvalue.value.flightcontroller.FCFlightMode;
import dji.sdk.keyvalue.value.flightcontroller.GoHomeState;
import dji.v5.common.utils.GpsUtils;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;
import dji.v5.ux.cameracore.widget.fpvinteraction.TouchTargetListener;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

public class AiProvider {

    private static final String TAG = "AiProvider";
    private static final AiProvider INSTANCE = new AiProvider();

    // 单帧识别耗时（单位：秒）
    public static double sRectifyTimeMin = 0.08;
    public static double sRectifyTimeMax = 0.10;

    private final AtomicBoolean isAiDetecting = new AtomicBoolean(false);
    private final AtomicBoolean isJiJianAiPatrolling = new AtomicBoolean(false);
    private final AtomicBoolean isPeiWangAiPatrolling = new AtomicBoolean(false);
    private final AtomicBoolean isKuaiXunAiPatrolling = new AtomicBoolean(false);
    private final AtomicBoolean forceStopInit = new AtomicBoolean(false);
    private final AtomicBoolean forceStopInitDefect = new AtomicBoolean(false);
    private int width, height;
    private ModelType modelType;
    private ExecutorService scheduledExecutorServiceForDetect;
    private AIResultMessage aiResultMessage;

    private long lastValidDetectTime = 0;
    private final Calendar calendar = Calendar.getInstance();
    //竖向参考范围（kpPitch~1）
    private float kpPitch = 0.5f;
    private boolean facingSun = false;

    private String mAiLibAssetsDir = "ai/lib/" + android.os.Build.SUPPORTED_ABIS[0] + "/";
    private String mAiModelDir = "ai/model/";
    public volatile static boolean isSpeedControlWorked = false;//ai导航 速度控制是否起作用

    public boolean isAiNavGo = false;

    private KuaiXunNavSetting kuaiXunNavSetting;

    private final int defectWidth = 640, defectHeight = 480, pwDefectHeight = 640;

    private AiProvider() {
    }

    public static AiProvider getINSTANCE() {
        return INSTANCE;
    }

    public static Result getThatMoreLikeTheRightResult(List<Result> resultList) {
        return AiriaDetectUtil.INSTANCE.getLargerAndCenterResult(resultList);
    }

    public void refreshFacing(double lat, double lon, double head, int hour, double pitch) {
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

        double HeightAngleArc = Math.asin(Math.sin(latitudeArc) * Math.sin(ED) +
                Math.cos(latitudeArc) * Math.cos(ED) * Math.cos(dTimeAngle));

        double CosAzimuthAngle =
                (Math.sin(HeightAngleArc) * Math.sin(latitudeArc) - Math.sin(ED)) / Math.cos(HeightAngleArc) /
                        Math.cos(latitudeArc);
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

    /**
     * 算法相关的logcat日志做了关键字替换
     *
     * @param flag
     * @param activity
     */
    public void collectingFromLogCat(AtomicBoolean flag, Activity activity) {
        String[] logcatCmd = {"logcat", "-c"};
        String shellCmd = "logcat -v time -s *:D";
        Process process = null;
        Runtime runtime = Runtime.getRuntime();
        BufferedReader reader = null;
        Log.i("LOGCAT_XXX", " watch logcat start");
        try {
            runtime.exec(logcatCmd).waitFor();
            process = runtime.exec(shellCmd);
            reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line = null;
            while ((line = reader.readLine()) != null && !flag.get() &&
                    (activity == null || (!activity.isFinishing() && !activity.isDestroyed()))) {
                if (line.contains("AiRiACom") || line.contains("MNN")) {
                    Log.d("LOGCAT_XXX", line.replace("AiRiACom", "airiacom").replace("MNN", "mnn"));
                }
                Thread.sleep(2);
            }
            Log.i("LOGCAT_XXX", "watch logcat end");
        } catch (Exception e) {
            Log.printErrStackTrace("LOGCAT_XXX", e, "error logcat ");
        } finally {
            try {
                if (process != null) {
                    process.destroy();
                }
                if (reader != null) {
                    reader.close();
                }
            } catch (IOException e) {
                Log.printErrStackTrace("LOGCAT_XXX", e, "error logcat close");
            }
        }
    }

//    public void setSourceResolution(int width, int height) {
//        this.width = width;
//        this.height = height;
//    }

    public boolean isInited() {
        return AiriaDetectUtil.INSTANCE.isInitSucceed();
    }

    public void makeReadyTargetDetectModel(@NonNull ModelType modelType, boolean isSync) {
        if (AiriaDetectUtil.INSTANCE.isAvailable(modelType)) {
            Log.i(TAG, "lib** 无需初始化 ");
            return;
        }
        Log.i(TAG, "lib** 初始化 ，" + modelType);
        forceStopInit.set(true);
        CompletableFuture<Boolean> completableFuture = new CompletableFuture<>();
        if (forceStopInit.compareAndSet(true, false)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    collectingFromLogCat(forceStopInit, null);
                }
            });

            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (AiriaDetectUtil.INSTANCE.isInitSucceed()) {
                            try {
                                Thread.sleep(2000);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                completableFuture.complete(false);
                                forceStopInit.set(true);
                                return;
                            }
                            AiriaDetectUtil.INSTANCE.release();
                            try {
                                Thread.sleep(2000);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                completableFuture.complete(false);
                                forceStopInit.set(true);
                                return;
                            }
                        }
                        if (modelType.version > 0) {
                            if (modelType.version > 1) {
                                boolean SnpeEnSetResult = SnpeEnv.init(App.getInstance().getApplication().getApplicationInfo().nativeLibraryDir);
                                Log.i(TAG, "SnpeEnv set Result: " + SnpeEnSetResult);
                            }
                            String libAbsolutePath = App.getInstance().getApplication().getCacheDir().getAbsolutePath()
                                    + "/ai/lib/" + android.os.Build.SUPPORTED_ABIS[0]
                                    + "/" + modelType.soLibName;
                            FileUtil.CopyAssetsAiLib(
                                    App.getInstance().getApplication(),
                                    mAiLibAssetsDir + modelType.soLibName, libAbsolutePath);
                            byte[] modelData = FileUtil.readAssets(App.getInstance().getApplication(), mAiModelDir + modelType.modelName);
                            if (modelData == null) {
                                Log.d(TAG, "onCreate:  jjkk init data invalid ");
                                completableFuture.complete(false);
                                forceStopInitDefect.set(true);
                                return;
                            }
                            AiriaDetectUtil.INSTANCE.initAlgo(libAbsolutePath, modelData, modelType);
                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace(CheckClient.getRRTT(), e, " jjkk-init_fail ");
                    }
                    forceStopInit.set(true);
                    completableFuture.complete(true);
                }
            });
            if (isSync) {
                try {
                    completableFuture.get(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException | TimeoutException e1) {
                    e1.printStackTrace();
                }
            }
            forceStopInit.set(true);
        }
    }

    public List<Result> detectBitmap(@NonNull Bitmap bitmap) {
        List<Result> results = AiriaDetectUtil.INSTANCE.identify(bitmap);
        return results;
    }

    public synchronized void startJiJianAiPatrol(@NonNull JiJianNavSetting jiJianNavSetting,
                                                 @NonNull LineTowerTaskData lineTowerTaskData) {
        if (isJiJianAiPatrolling.compareAndSet(false, true)) {
            if (getHolder() == null) {
                ToastUtils.setResultToToast("无法启动ai巡检，没有图传输入源");
                isJiJianAiPatrolling.set(false);
                return;
            }
//            JiJianNavHandler.getInstance().addStage(new JiJianManualTestStage(null, jiJianNavSetting, lineTowerTaskData));
            JiJianNavHandler.getInstance().addStage(new JiJianTakeoffStage(null, jiJianNavSetting));
            JiJianNavHandler.getInstance().addStage(new JiJianFlyToTowerStage(new int[]{6, 11}, jiJianNavSetting,
                    25, lineTowerTaskData));
            //计算线路方向，得出四个方向的指定距离的安全点位
            JiJianNavHandler.getInstance().addStage(new JiJianTowerWireDirectionAngleFixStage(new int[2], jiJianNavSetting,
                    lineTowerTaskData));
            JiJianNavHandler.getInstance().addStage(new JiJianTowerHeightFixStage(new int[]{6, 9}, jiJianNavSetting, lineTowerTaskData));
            //由于计算塔高时已经往后飞了，所以先拍后方
            //这里需要注意，不需要回到塔正上方，因为需要用计算好的航点直接飞到目标点位。
            JiJianNavHandler.getInstance().addStage(new JiJianTowerForwardAndBackwardSideStage(new int[]{6, 7, 9, 30}, jiJianNavSetting, false, lineTowerTaskData));
            JiJianNavHandler.getInstance().addStage(new JiJianTowerForwardAndBackwardSideStage(new int[]{6, 7, 9, 30}, jiJianNavSetting, true, lineTowerTaskData));
            JiJianNavHandler.getInstance().addStage(new JiJianTowerLeftAndRightSideStage(new int[]{6, 7, 9, 30}, jiJianNavSetting, lineTowerTaskData, false));
            JiJianNavHandler.getInstance().addStage(new JiJianTowerLeftAndRightSideStage(new int[]{6, 7, 9, 30}, jiJianNavSetting, lineTowerTaskData, true));
            startJiJianContinuouslyDetect(getBitmapWH().width, getBitmapWH().height, lineTowerTaskData, jiJianNavSetting);
        }
    }

    public synchronized void startKuaiXunAiPatrol(@NonNull KuaiXunNavSetting kuaiXunNavSetting,
                                                  @NonNull LineTowerTaskData lineTowerTaskData) {
        if (isKuaiXunAiPatrolling.compareAndSet(false, true)) {
            if (getHolder() == null) {
                ToastUtils.setResultToToast("无法启动ai巡检，没有图传输入源");
                isKuaiXunAiPatrolling.set(false);
                return;
            }
            KuaiXunNavHandler.getInstance().initHandlerStage();
            KuaiXunNavHandler.getInstance().addStage(new KuaiXunTakeoffStage(null, kuaiXunNavSetting));
            KuaiXunNavHandler.getInstance().addStage(new KuaiXunFlyToTowerStage(new int[]{6, 9, 11}, kuaiXunNavSetting, 25, lineTowerTaskData));
            if (kuaiXunNavSetting.getInspectMode() == 1) {
                KuaiXunNavHandler.getInstance().addStage(new KuaiXunTowerWireDirectionAngleFixStage(new int[]{1102}, kuaiXunNavSetting, lineTowerTaskData));
                KuaiXunNavHandler.getInstance().addStage(new KuaiXunTowerHeightFixStage(new int[]{6, 9}, kuaiXunNavSetting, lineTowerTaskData));
                KuaiXunNavHandler.getInstance().addStage(new KuaiXunShotStage(new int[]{7, 8}, kuaiXunNavSetting, lineTowerTaskData));
            } else {
                KuaiXunNavHandler.getInstance().addStage(new KuaiXunTongDaoRecordStage(null, kuaiXunNavSetting, lineTowerTaskData));
            }
            this.kuaiXunNavSetting = kuaiXunNavSetting;
            count = 0;
            startKuaiXunContinuouslyDetect(getBitmapWH().width, getBitmapWH().height, lineTowerTaskData);
        }
    }

    private boolean mIsStopping = false;

    public synchronized void stopAiNavPatrol(String errorMsg) {
        if (mIsStopping) {
            Log.i(TAG, "stopAiNavPatrol re-entered, skip");
            return;
        }
        mIsStopping = true;

        try {
            Log.i(TAG, " stop AiNavPatrol ");
            if (isJiJianAiPatrolling.compareAndSet(true, false)) {
                JiJianNavHandler.getInstance().stop();
                isAiDetecting.set(false);
                stopContinuouslyDetect();
                MainActivity tmp = getHolder();
                if (tmp != null) {
                    tmp.clearTrackingView();
                    tmp.exitJiJian();
                    tmp.showStopAiOptDialog("", errorMsg, "", "");
                }
            }
            if (isPeiWangAiPatrolling.compareAndSet(true, false)) {
                PeiWangNavHandler.getInstance().stop(true);
                isAiDetecting.set(false);
                stopContinuouslyDetect();
                MainActivity tmp = getHolder();
                if (tmp != null) {
                    AiriaThreadPoolManager.execute(() -> {
                        PeiwangTaskManager.updateTowerInCloud(tmp.getCurrentLineTowerTaskData());
//                    tmp.recordAllPeiWangTask(); 改到MainActivity 中的onNewPhoto保存
                    });
                    if (!tmp.isFinishing() && !tmp.isDestroyed()) {
                        tmp.clearTrackingView();
                        tmp.exitJiJian();
                        tmp.showStopAiOptDialog("", errorMsg, "", "");
                    }
                }
            }

            if (isKuaiXunAiPatrolling.compareAndSet(true, false)) {
                KuaiXunNavHandler.getInstance().stop();
                isAiDetecting.set(false);
                stopContinuouslyDetect();
                MainActivity tmp = getHolder();
                if (tmp != null) {
                    AiriaThreadPoolManager.execute(() -> {
                        if (tmp.getCurrentLineTowerTaskData().getCurrentTowerAIPoints().size() > 0 || tmp.getCurrentLineTowerTaskData().getPreTowerExtraPoints().size() > 0) {
                            //AI导航结束时，上一级塔有新添加的点，更新上一级塔航迹并上传
                            KuaiXunTaskManager.updateTowerInCloud(tmp.getCurrentLineTowerTaskData());
                            tmp.getCurrentLineTowerTaskData().getPreTowerExtraPoints().clear();
                            tmp.getCurrentLineTowerTaskData().getCurrentTowerAIPoints().clear();
                        }
//                    tmp.recordAllPeiWangTask(); 改到MainActivity 中的onNewPhoto保存
                    });
                    if (!tmp.isFinishing() && !tmp.isDestroyed()) {
                        tmp.clearTrackingView();
                        tmp.exitJiJian();
                        tmp.showStopAiOptDialog("", errorMsg, "如果选择原航线返航或者上升返航，请先确认无人机上方空域安全，上升返航期间不会撞线。\n否则，请选择手动接管，人工操控无人机安全返回", kuaiXunNavSetting.getInspectMode() == 1 ? "原航线返航" : "");
                    }
                }
            }

            onAiNavStateChanged(false);
            Log.appenderFlush();
        } finally {
            mIsStopping = false;
        }
    }

    private void onAiNavStateChanged(boolean started) {
        AiriaRcButtonController.tempForbiddenCustomButtonAction(started);
        //当MainActivity弱引用成功后再刷新状态信息
        if (started) {
            MainActivity tmp = getHolder();
            if (tmp != null) {
                tmp.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tmp.maicroWorkState = MaicroWorkState.MAICRO_WORK_STATE_TO_PAUSE.state;
                        tmp.ai_navgoing = true;
                        AiProvider.getINSTANCE().isAiNavGo = true;
                        tmp.refreshMaicroWorkStateBtn();
                        if (isPeiWangAiPatrolling.get() || (isKuaiXunAiPatrolling.get() && kuaiXunNavSetting.getInspectMode() == 1)) {
                            tmp.refreshNavInfo(true);
                        }
                    }
                });
            }
        }
    }

    /**
     * 是否需要截图障碍物现场照片
     */
    public synchronized boolean shouldRecordObstacleScene() {
        // todo 目前仅实现配网，快巡基建可参考
        return PeiWangNavHandler.getInstance().isFlyingOverObstacle();
    }

    public static long count = 0;//计数

    public synchronized void startPeiWangAiPatrol(@NonNull PeiWangNavSetting peiWangNavSetting,
                                                  @NonNull LineTowerTaskData lineTowerTaskData) {
        if (AiriaDroneStatus.getDroneStatus().m4()) {
            sRectifyTimeMin = 0.03;
            sRectifyTimeMax = 0.05;
        }
        if (isPeiWangAiPatrolling.compareAndSet(false, true)) {
            if (getHolder() == null) {
                ToastUtils.setResultToToast("无法启动ai巡检，没有图传输入源");
                isPeiWangAiPatrolling.set(false);
                return;
            }
            //检查是否开启RTK
            if (!AiriaDroneStatus.isFixedRtk()) {
                /*Log.i(TAG, "当前未使用RTK, 飞行速度较慢");
                ToastUtils.setResultToToast("当前未使用RTK, 飞行速度较慢");*/

            }

            PeiWangNavHandler.getInstance().addStage(new PeiWangTakeoffStage(null, peiWangNavSetting));
            PeiWangNavHandler.getInstance().addStage(new PeiWangFlyToTowerStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
//            PeiWangNavHandler.getInstance().addStage(new PeiWangFlyToTowerStageTest(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
            PeiWangNavHandler.getInstance().addStage(new PeiWangTowerShotPreparationStage(new int[]{6, 22}, peiWangNavSetting, lineTowerTaskData));
            if(peiWangNavSetting.isShotAboveTower()) {
                PeiWangNavHandler.getInstance().addStage(new PeiWangTowerShotStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
            }else{
                PeiWangNavHandler.getInstance().addStage(new PeiWangDiagonalTowerShotStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
            }
            count = 0;
            startPeiWangContinuouslyDetect(getBitmapWH().width, getBitmapWH().height, lineTowerTaskData, peiWangNavSetting);
        }
    }

    /**
     * 开始基建连续检测
     */
    private void startJiJianContinuouslyDetect(int width, int height, LineTowerTaskData lineTowerTaskData, JiJianNavSetting jiJianNavSetting) {
        if (isAiDetecting.compareAndSet(false, true)) {
            onAiNavStateChanged(true);

            this.width = width;
            this.height = height;
            lastValidDetectTime = 0;
            isSpeedControlWorked = false;
            if (getHolder() != null) {
                getHolder().setCanTouchTarget(true, new TouchTargetListener() {
                    @Override
                    public void onTouchTarget(float xProportion, float yProportion) {
                        JiJianNavHandler.getInstance().handleManualTargetPointSet(xProportion, yProportion);
                    }

                    @Override
                    public void onRectDraw(float startXp, float startYp, float endXp, float endYp, float slopDegree) {

                    }

                    @Override
                    public void onSectionLocked(double startXp, double startYp, double endXp, double endYp) {
                        JiJianNavHandler.getInstance().handleSectionLocked(startXp, startYp, endXp, endYp);
                    }

                    @Override
                    public void onDrawTargetPath(double pathLength, double slopDegree) {
                        JiJianNavHandler.getInstance().handleDrawTargetPath(pathLength, slopDegree);
                    }

                    @Override
                    public void onTouchStart() {

                    }
                });
            }
            scheduledExecutorServiceForDetect = AiriaThreadPoolManager.getExecutorService(1, "基建连续检测");
            scheduledExecutorServiceForDetect.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        JiJianNavHandler.getInstance().start(new JiJianNavEventNotifier() {
                            @Override
                            public void onStart() {
                                //ToastUtils.setResultToToast("已启动导航");
                            }

                            @Override
                            public void onEnterNextStage() {
                                if (getHolder() != null) {
                                    getHolder().clearTrackingView();
                                }
                            }

                            @Override
                            public void onDone() {
                                ToastUtils.setResultToToast("已完成");
                                stopAiNavPatrol(null);
                            }

                            @Override
                            public void onFail(Exception e) {
                                stopAiNavPatrol(e.getMessage());
                                ToastUtils.setResultToToast(e.getMessage());
                            }

                            @Override
                            public void onTowerInfoFixed(double towerLat, double towerLon, double towerAbsoluteAlt) {
                                lineTowerTaskData.setLatitude(towerLat);
                                lineTowerTaskData.setLongitude(towerLon);
                                lineTowerTaskData.setAltitude((int) (towerAbsoluteAlt * 1000));
                                String result = JiJianTaskManager.getInstance().updateLineTower(lineTowerTaskData);
                                if (result != null) {
                                    JiJianNavHandler.getInstance().exit(new Exception(result));
                                } else {
                                    if (getHolder() != null) {
                                        getHolder().initPhotoData();
                                    }
                                }
                            }

                            @Override
                            public void onSideStagePartShotOver(int stageIndex, int partIndex, RectF towerPanoramaRect, RectF towerPartRect, int photoCount) {
                                JiJianTaskManager.getInstance().restorePhotoData(stageIndex, lineTowerTaskData);
                            }

                            @Override
                            public void clearTrackingView() {
                                if (getHolder() != null) {
                                    getHolder().clearTrackingView();
                                }
                            }

                            @Override
                            public void refreshPhotoFlag(boolean isWide) {
                                if (getHolder() != null) {
                                    getHolder().refreshPhotoFlag(isWide);
                                }
                            }

                            @Override
                            public void changeManualType(ManualHelpType manualHelpType) {
                                if (getHolder() != null) {
                                    getHolder().handleManualTypeSet(manualHelpType);
                                }
                            }
                        });

                        while (isJiJianAiPatrolling.get()) {
                            if (getHolder() == null) {
                                Log.i(TAG, "无图传来源,无法识别");
                                JiJianNavHandler.getInstance().exit(new RuntimeException(TAG + ":" + "无图传来源,无法识别"));
                                return;
                            }
                            //######尺寸调整1:bitmap减小一号，降低内存压力
                            Bitmap bitmap = getHolder().getAircraftCameraBitmap(defectWidth, defectHeight);
                            if (!isJiJianAiPatrolling.get()) {
                                if (bitmap != null && !bitmap.isRecycled()) {
                                    bitmap.recycle();
                                }
                                return;
                            }
                            lastValidDetectTime = System.currentTimeMillis();
                            List<Result> resultList = AiriaDetectUtil.INSTANCE.identify(bitmap, jiJianNavSetting.getDetectFlag());
                            if (!isJiJianAiPatrolling.get()) {
                                if (bitmap != null && !bitmap.isRecycled()) {
                                    bitmap.recycle();
                                }
                                return;
                            }
                            if (resultList != null && !resultList.isEmpty()) {
                                for (Result result : resultList) {
                                    //######尺寸调整2:把识别结果重新调整为指定范围内
                                    result.x1 = (int) (result.x1 * width * 1.0 / defectWidth);
                                    result.x2 = (int) (result.x2 * width * 1.0 / defectWidth);
                                    result.y1 = (int) (result.y1 * height * 1.0 / defectHeight);
                                    result.y2 = (int) (result.y2 * height * 1.0 / defectHeight);
                                    result.setWidth(null);
                                    result.setHeight(null);
                                    result.setCenterX(null);
                                    result.setCenterY(null);
                                    if (result.slopArrow != null) {
                                        result.slopArrow.startX = result.slopArrow.startX * width / defectWidth;
                                        result.slopArrow.endX = result.slopArrow.endX * width / defectWidth;
                                        result.slopArrow.startY = result.slopArrow.startY * height / defectHeight;
                                        result.slopArrow.endY = result.slopArrow.endY * height / defectHeight;
                                    }

                                    Log.i(TAG, "识别到了" + result);
                                }
                            }
                            MainActivity tmp = getHolder();
                            if (tmp != null) {
                                tmp.handleAiResults(resultList,
                                        JiJianNavHandler.getInstance().getActiveStage() != null ?
                                                JiJianNavHandler.getInstance().getActiveStage().getNeeded_labels() : null,
                                        JiJianNavHandler.getInstance().getActiveStage() != null && JiJianNavHandler.getInstance().getActiveStage().needArrow(),
                                        width, height, JiJianNavHandler.getInstance().getActiveStage() != null ? JiJianNavHandler.getInstance().getActiveStage().getCurrentStagePrefix() : null);
                            }

                            JiJianNavHandler.getInstance().handle(resultList, width, height,
                                    System.currentTimeMillis() - lastValidDetectTime);
                            Thread.sleep(20);
                        }
                    } catch (Exception e) {
                        JiJianNavHandler.getInstance().exit(new RuntimeException(TAG + ":" + " AI导航控制终止 " + e.getMessage()));
                    }
                }
            });
        } else {
            ToastUtils.setResultToToast("已经在处理AI识别了，请先结束再开启");
        }
    }

    private void startPeiWangContinuouslyDetect(int width, int height,
                                                LineTowerTaskData lineTowerTaskData, PeiWangNavSetting peiWangNavSetting) {
        if (isAiDetecting.compareAndSet(false, true)) {
            onAiNavStateChanged(true);

            this.width = width;
            this.height = height;
            lastValidDetectTime = 0;
            isSpeedControlWorked = false;
            if (getHolder() != null) {
                getHolder().setCanTouchTarget(true, new TouchTargetListener() {
                    @Override
                    public void onTouchTarget(float xProportion, float yProportion) {
                        PeiWangNavHandler.getInstance().handleManualTargetPointSet(xProportion, yProportion);
                    }

                    @Override
                    public void onRectDraw(float startXp, float startYp, float endXp, float endYp, float slopDegree) {
                        if (slopDegree > -199) {
                            PeiWangNavHandler.getInstance().handleManualTargetSlopDegree(slopDegree);
                        } else {
                            PeiWangNavHandler.getInstance().handleManualTargetRect(startXp, startYp, endXp, endYp);
                        }
                    }

                    @Override
                    public void onSectionLocked(double startXp, double startYp, double endXp, double endYp) {
                    }

                    @Override
                    public void onDrawTargetPath(double pathLength, double slopDegree) {
                        PeiWangNavHandler.getInstance().handleDrawTargetPath(pathLength, slopDegree);
                    }

                    @Override
                    public void onTouchStart() {
                        PeiWangNavHandler.getInstance().handleManualTouchStart();
                    }
                });
            }
            scheduledExecutorServiceForDetect = AiriaThreadPoolManager.getExecutorService(1, "配网连续检测");
            scheduledExecutorServiceForDetect.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        PeiWangNavHandler.getInstance().start(peiWangNavSetting, new PeiWangNavEventNotifier() {
                            @Override
                            public void onStart() {
                                //ToastUtils.setResultToToast("已启动导航");
                            }

                            @Override
                            public void onEnterNextStage() {
                                if (getHolder() != null) {
                                    getHolder().clearTrackingView();
                                }
                            }

                            @Override
                            public void onDone() {
                                stopAiNavPatrol(null);
                                ToastUtils.setResultToToast("已完成");
                            }

                            @Override
                            public void onFail(Exception e) {
                                stopAiNavPatrol(e.getMessage());
                            }


                            @Override
                            public void onTowerInfoFixed(double relativeAltToTowerTop, TowerShotStrategy towerShotStrategy) {
                                //将上一基杆塔方向置位重新赋值
                                lineTowerTaskData.setPreTowerDirectionAngle(-200);
                                //添加采集下一个塔的阶段序列
                                if (!lineTowerTaskData.isWayPointFlyToTower() || lineTowerTaskData.getCurrentTowerIndex() < lineTowerTaskData.getParamLineTowerDataList().size() - 1) {
                                    Log.i(TAG, "onTowerInfoFixed: " + lineTowerTaskData.getTower_no() + " add next stage");
                                    PeiWangNavHandler.getInstance().addStage(new PeiWangTakeoffStage(null, peiWangNavSetting));
                                    PeiWangNavHandler.getInstance().addStage(new PeiWangFlyToTowerStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
                                    PeiWangNavHandler.getInstance().addStage(new PeiWangTowerShotPreparationStage(new int[]{6, 22}, peiWangNavSetting, lineTowerTaskData));
                                    if(peiWangNavSetting.isShotAboveTower()) {
                                        PeiWangNavHandler.getInstance().addStage(new PeiWangTowerShotStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
                                    }else{
                                        PeiWangNavHandler.getInstance().addStage(new PeiWangDiagonalTowerShotStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
                                    }
                                } else {
                                    Log.i(TAG, "onTowerInfoFixed: " + lineTowerTaskData.getTower_no() + " add next stage");
                                    if (lineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode && (lineTowerTaskData.getCurrentTaskTowerIndex() == lineTowerTaskData.getTotalTaskTowerPointDataList().size() - 2
                                            || lineTowerTaskData.getTotalTaskTowerPointDataList().get(lineTowerTaskData.getCurrentTaskTowerIndex() + 1).getCollected())) {
                                        Log.i(TAG, "onTowerInfoFixed: " + lineTowerTaskData.getTower_no() + " 主动结束，不添加next stage" + ((lineTowerTaskData.getCurrentTaskTowerIndex() < (lineTowerTaskData.getTotalTaskTowerPointDataList().size() - 1)) ? (" 下一基杆塔getCollected：" + lineTowerTaskData.getTotalTaskTowerPointDataList().get(lineTowerTaskData.getCurrentTaskTowerIndex() + 1).getCollected()) : (" getCurrentTaskTowerIndex " + lineTowerTaskData.getCurrentTaskTowerIndex())));
                                    } else {
                                        PeiWangNavHandler.getInstance().addStage(new PeiWangTakeoffStage(null, peiWangNavSetting));
                                        PeiWangNavHandler.getInstance().addStage(new PeiWangFlyToTowerStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
                                        //PeiWangNavHandler.getInstance().addStage(new PeiWangFlyToTowerStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
                                        PeiWangNavHandler.getInstance().addStage(new PeiWangTowerShotPreparationStage(new int[]{6, 22}, peiWangNavSetting, lineTowerTaskData));
                                        if(peiWangNavSetting.isShotAboveTower()) {
                                            PeiWangNavHandler.getInstance().addStage(new PeiWangTowerShotStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
                                        }else{
                                            PeiWangNavHandler.getInstance().addStage(new PeiWangDiagonalTowerShotStage(new int[]{6}, peiWangNavSetting, lineTowerTaskData));
                                        }
                                    }
                                }

                                //上一级塔如有新添加的点，更新上一级塔航迹并上传
                                //如果是交跨塔或者绕障有安全点位的也需要进行检查和添加
                                PeiwangTaskManager.updateTowerInCloud(lineTowerTaskData);

                                //在平台上创建杆塔并将杆塔更新到任务里
                                PeiwangTaskManager.createTowerInCloud(lineTowerTaskData, relativeAltToTowerTop, towerShotStrategy, peiWangNavSetting);
                                //地图上显示采集的杆塔
                                if (getHolder() != null && MapData.can_add_marker) {
                                    Log.i("地图操作", "去添加杆塔");
                                    getHolder().addMapTowerMarker(lineTowerTaskData.getTmpNavTpd());
                                }
                                //保存杆塔航迹文件地址，在AI导航结束时解析并加到杆塔列表中
                                PeiwangTaskManager.addNewTowerFilePathList(lineTowerTaskData);
                            }

                            @Override
                            public void clearTrackingView() {
                                if (getHolder() != null) {
                                    getHolder().clearTrackingView();
                                }
                            }

                            @Override
                            public void changeManualType(ManualHelpType manualHelpType) {
                                if (getHolder() != null) {
                                    getHolder().handleManualTypeSet(manualHelpType);
                                }
                            }


                            @Override
                            public void notifyTowerNameConfirmed(TowerAttrBean towerAttrBean) {
                                if (getHolder() != null) {
                                    getHolder().showTowerShotStrategyDialog(lineTowerTaskData, peiWangNavSetting, towerAttrBean);
                                }
                            }

                            @Override
                            public void dismissDialog() {
                                if (getHolder() != null) {
                                    getHolder().dismissAINavDialog();
                                }
                            }

                            @Override
                            public void changeToFatherOrChildLine(String lineName) {
                                if (getHolder() != null) {
                                    String currentLineName = lineTowerTaskData.getLineName();
                                    Log.i(TAG, "changeToFatherOrChildLine: 切换线路开始");
                                    PeiwangTaskManager.refreshTaskLineInfo(lineTowerTaskData, lineName);
                                    if (currentLineName.equals(lineTowerTaskData.getLineName())) {
                                        Log.i(TAG, "changeToFatherOrChildLine: 切换线路失败");
                                        AiProvider.getINSTANCE().stopAiNavPatrol("切换线路失败");
                                    } else {
                                        Log.i(TAG, "changeToFatherOrChildLine: 切换线路成功");
                                    }
                                }
                            }

                            @Override
                            public void notifyDownShootConfirmed() {
                                if (getHolder() != null) {
                                    getHolder().showDownToShootSheBeiDialog(peiWangNavSetting);
                                }
                            }

                            @Override
                            public void notifyDownShootNoConfirm(double downHeight) {
                                if (getHolder() != null) {
                                    getHolder().showDownToShootNoDialog(peiWangNavSetting, downHeight);
                                }
                            }

                            @Override
                            public void notifyConfirmTerrainType() {
                                if (getHolder() != null) {
                                    getHolder().showConfirmTerrainTypeDialog(peiWangNavSetting);
                                }
                            }

                            @Override
                            public void notifyManualAddPointConfirm() {
                                if (getHolder() != null) {
                                    getHolder().showManualAddPointConfirmDialog(peiWangNavSetting);
                                }
                            }

                            @Override
                            public void notifyManualCollectTowerShow(boolean show) {
                                if (!PeiWangNavHandler.TMP_HIDE_USELESS_MENU) {
                                    if (getHolder() != null) {
                                        getHolder().refreshManualCollectTowerShow(peiWangNavSetting, show);
                                    }
                                }
                            }

                            @Override
                            public void notifyUpdateTargetTowerView(Result result) {
                                if (getHolder() != null) {
                                    getHolder().updateTargetTowerMultiTrackingView(result, width, height);
                                }
                            }

                            @Override
                            public void notifyNavPause() {
                                Log.i(TAG, "notifyNavPause 当前执行状态：" + PeiWangNavHandler.getInstance().isPauseStatus());

                            }

                        });
                        Log.i(TAG, "本次任务线路杆塔初次概要：" + GsonUtil.toPrettyFormat(lineTowerTaskData));
                        while (isPeiWangAiPatrolling.get()) {
                            if (getHolder() != null) {
                                getHolder().refreshAINavPauseVisible();
                            }
                            long pauseStartTime = 0L;
                            while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                                if (pauseStartTime == 0L) {
                                    pauseStartTime = System.currentTimeMillis();
                                    AiriaFlightController.hoverAircraft();
                                    //清理画框
                                    if (getHolder() != null) {
                                        getHolder().clearTrackingView();
                                    }
                                    AiriaFlightController.disableVirtualStick();
                                    isSpeedControlWorked = false;
                                }
                                Thread.sleep(50);
                            }
                            if (getHolder() != null) {
                                getHolder().refreshAINavManualAddPointVisible();
                            }
                            long manualAddPointStartTime = 0L;
                            while (PeiWangNavHandler.getInstance().isManualAddPointStage()) {
                                if (manualAddPointStartTime == 0L) {
                                    manualAddPointStartTime = System.currentTimeMillis();
                                    AiriaFlightController.hoverAircraft();
                                    //清理画框
                                    if (getHolder() != null) {
                                        getHolder().clearTrackingView();
                                    }
                                    AiriaFlightController.disableVirtualStick();
                                }
                                Thread.sleep(50);
                            }
                            if (peiWangNavSetting.isNeedManualCollectTower()) {
                                long manualCollectTowerStartTime = 0L;
                                while (PeiWangNavHandler.getInstance().isManualCollectTowerStage()) {
                                    if (manualCollectTowerStartTime == 0L) {
                                        manualCollectTowerStartTime = System.currentTimeMillis();
                                        AiriaFlightController.hoverAircraft();
                                        //清理画框
                                        if (getHolder() != null) {
                                            getHolder().clearTrackingView();
                                        }
                                        AiriaFlightController.disableVirtualStick();
                                        isSpeedControlWorked = false;
                                    }
                                    Thread.sleep(50);
                                }
                            }
                            count++;
                            //电量低于25后，每隔5秒提示一次
                            if (count % (50 * 5) == 0 && (AiriaDroneStatus.getDroneStatus().battery <= 25)) {
                                Log.i(TAG, "当前计数和飞机电量  " + count + "   " + (AiriaDroneStatus.getDroneStatus().battery));
                                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.ai_low_battery);
                            }
                            Log.i(TAG, "此时飞机状态 fcFlightMode " + (AiriaDroneStatus.getDroneStatus().fcFlightMode));
                            if (AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.GO_HOME) {
                                Log.i(TAG, "正在返航，退出AI导航 ");
                                AiriaFlightController.INSTANCE.stopGoHome(new AiriaFlightController.OperationResult() {
                                    @Override
                                    public void succeed() {
                                        Log.i(TAG, "停止GoHome执行成功");
                                        forbiddenAI();
                                    }

                                    @Override
                                    public void failed(String content) {
                                        Log.i(TAG, "停止GoHome执行失败，" + content);
                                        forbiddenAI();
                                    }
                                });
                                return;
                            }
                            if (AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.AUTO_LANDING) {
                                Log.i(TAG, "正在自动着落，退出AI导航");
                                Log.i(TAG, "此时模式 " + FCFlightMode.AUTO_LANDING + "  自动着落，退出AI导航");
                                AiriaFlightController.INSTANCE.stopLanding(new AiriaFlightController.OperationResult() {
                                    @Override
                                    public void succeed() {
                                        Log.i(TAG, "停止自动着落执行成功");
                                        forbiddenAI();
                                    }

                                    @Override
                                    public void failed(String content) {
                                        Log.i(TAG, "停止自动着落执行失败，" + content);
                                        forbiddenAI();
                                    }
                                });
                                return;
                            }
                            if (AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.GPS_SPORT || AiriaDroneStatus.getDroneStatus().fcFlightMode == FCFlightMode.TRIPOD_GPS) {
                                Log.i(TAG, "档位发生变化,停止自适应=" + AiriaDroneStatus.getDroneStatus().fcFlightMode);
                                ToastUtils.setResultToToast("档位发生变化，退出AI导航");
                                PeiWangNavHandler.getInstance().exit(new RuntimeException("档位发生变化，退出AI导航"));
                                return;
                            }
                            if (isSpeedControlWorked && AiriaDroneStatus.getDroneStatus().fcFlightMode != FCFlightMode.JOYSTICK) {
                                AiriaFlightController.hoverAircraft();
                                int home_distance;
                                LocationCoordinate2D takeOffLocation = AiriaDroneStatus.getDroneStatus().takeOffLocation;
                                if (takeOffLocation != null) {
                                    Log.i(TAG, "takeOffLocation 纬度:" + takeOffLocation.getLatitude() + ";经度：" + takeOffLocation.getLongitude());
                                    Log.i(TAG, "当前位置 纬度:" + AiriaDroneStatus.getDroneStatus().latitude + ";经度：" + AiriaDroneStatus.getDroneStatus().longitude);
                                    home_distance = (int) GpsUtils.distance(takeOffLocation.getLatitude(), takeOffLocation.getLongitude(), AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
                                    Log.i(TAG, "飞行距离：" + home_distance);
                                    if (AiriaDroneStatus.getDroneStatus().aircraftDistanceLimitEnabled &&
                                            AiriaDroneStatus.getDroneStatus().aircraftDistanceLimit - home_distance <= 30) {
                                        Log.i(TAG, "飞行距离接近或超过限远距离，速度控制模式失效，退出AI导航");
                                        ToastUtils.setResultToToast("飞行距离接近或超过限远距离，速度控制模式失效，退出AI导航");
                                        PeiWangNavHandler.getInstance().exit(new RuntimeException(/*TAG + ":" + "AI导航控制终止-" + */"飞行距离接近或超过限远距离，速度控制模式失效，退出AI导航"));
                                        return;
                                    }
                                }
                                ToastUtils.setResultToToast("速度控制模式失效，请等待，重新恢复");
                                String startSpeedController = AiriaFlightController.startSpeedController();
                                if (startSpeedController != null) {
                                    Log.i(TAG, "速度控制模式恢复启动失败：" + startSpeedController);
                                    if (AiriaDroneStatus.getDroneStatus().fcFlightMode != FCFlightMode.JOYSTICK) {
                                        Log.i(TAG, "速度控制模式也已失效，退出AI导航");
                                        ToastUtils.setResultToToast("速度控制模式也已失效，退出AI导航");
                                        PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.ai_speed_control_failed);
                                        PeiWangNavHandler.getInstance().exit(new RuntimeException(/*TAG + ":" + "AI导航控制终止-" + */"速度控制模式失效，退出AI导航"));
                                        return;
                                    } else {
                                        Log.i(TAG, "速度控制模式恢复启动失败,但是飞行模式已切换为JOYSTICK，继续执行AI导航");
                                    }
                                }
                            }
                            if (getHolder() == null) {
                                Log.i(TAG, "无图传来源,无法识别");
                                ToastUtils.setResultToToast("无图传来源,无法识别");
                                PeiWangNavHandler.getInstance().exit(new RuntimeException(/*TAG + ":" + "AI导航控制终止-" +*/ "无图传来源,无法识别"));
                                return;
                            }
                            //######尺寸调整1:bitmap减小一号，降低内存压力
                            Bitmap bitmap = getHolder().getAircraftCameraBitmap(defectWidth, pwDefectHeight);
                            if (!isPeiWangAiPatrolling.get()) {
                                if (bitmap != null && !bitmap.isRecycled()) {
                                    bitmap.recycle();
                                }
                                return;
                            }
                            lastValidDetectTime = System.currentTimeMillis();
                            List<Result> resultList = AiriaDetectUtil.INSTANCE.identify(bitmap, peiWangNavSetting.getDetectFlag());
                            if (!isPeiWangAiPatrolling.get()) {
                                if (bitmap != null && !bitmap.isRecycled()) {
                                    bitmap.recycle();
                                }
                                return;
                            }
                            if (resultList != null && !resultList.isEmpty()) {
                                for (Result result : resultList) {
                                    //######尺寸调整2:把识别结果重新调整为指定范围内
                                    result.x1 = (int) (result.x1 * width * 1.0 / defectWidth);
                                    result.x2 = (int) (result.x2 * width * 1.0 / defectWidth);
                                    result.y1 = (int) (result.y1 * height * 1.0 / pwDefectHeight);
                                    result.y2 = (int) (result.y2 * height * 1.0 / pwDefectHeight);
                                    result.setWidth(null);
                                    result.setHeight(null);
                                    result.setCenterX(null);
                                    result.setCenterY(null);
                                    if (result.slopArrow != null) {
                                        result.slopArrow.startX = result.slopArrow.startX * width / defectWidth;
                                        result.slopArrow.endX = result.slopArrow.endX * width / defectWidth;
                                        result.slopArrow.startY = result.slopArrow.startY * height / pwDefectHeight;
                                        result.slopArrow.endY = result.slopArrow.endY * height / pwDefectHeight;
                                    }

                                    Log.i(TAG, "识别到了" + result);
                                    aiResultMessage = new AIResultMessage();
                                    aiResultMessage.initData(result);
                                    RecordMessage.recordidentifyResultLog(aiResultMessage.toString());
                                }
                            }

                            MainActivity tmp = getHolder();
                            if (tmp != null) {
                                tmp.handleAiResults(resultList,
                                        PeiWangNavHandler.getInstance().getActiveStage() != null ?
                                                PeiWangNavHandler.getInstance().getActiveStage().getNeeded_labels() : null,
                                        PeiWangNavHandler.getInstance().getActiveStage() != null && PeiWangNavHandler.getInstance().getActiveStage().needArrow(),
                                        width, height, PeiWangNavHandler.getInstance().getActiveStage() != null ? PeiWangNavHandler.getInstance().getActiveStage().getCurrentStagePrefix() : null,
                                        PeiWangNavHandler.getInstance().getActiveStage() != null && PeiWangNavHandler.getInstance().getActiveStage().needDrawAiResult());
                            }
                            PeiWangNavHandler.getInstance().handle(resultList, width, height,
                                    System.currentTimeMillis() - lastValidDetectTime);
                            Thread.sleep(50);
                        }
                    } catch (Exception e) {
                        Log.printErrStackTrace(TAG, e, "AI导航控制终止");
                        ToastUtils.setResultToToast(e.getMessage());
                        PeiWangNavHandler.getInstance().exit(new RuntimeException(/*TAG + ":" + "AI导航控制终止" + */e.getMessage()));
                    }
                }
            });
        } else {
            ToastUtils.setResultToToast("已经在处理AI识别了，请先结束再开启");
        }
    }

    /**
     * 开始输电快巡连续检测
     */
    private void startKuaiXunContinuouslyDetect(int width, int height, LineTowerTaskData lineTowerTaskData) {
        if (isAiDetecting.compareAndSet(false, true)) {
            onAiNavStateChanged(true);

            this.width = width;
            this.height = height;
            lastValidDetectTime = 0;
            isSpeedControlWorked = false;
            if (getHolder() != null) {
                getHolder().setCanTouchTarget(true, new TouchTargetListener() {
                    @Override
                    public void onTouchTarget(float xProportion, float yProportion) {
                        KuaiXunNavHandler.getInstance().handleManualTargetPointSet(xProportion, yProportion);
                    }

                    @Override
                    public void onRectDraw(float startXp, float startYp, float endXp, float endYp, float slopDegree) {
                        if (slopDegree > -199) {
                            KuaiXunNavHandler.getInstance().handleManualTargetSlopDegree(slopDegree);
                        } else {
                            KuaiXunNavHandler.getInstance().handleManualTargetRect(startXp, startYp, endXp, endYp);
                        }
                    }

                    @Override
                    public void onSectionLocked(double startXp, double startYp, double endXp, double endYp) {
                        KuaiXunNavHandler.getInstance().handleSectionLocked(startXp, startYp, endXp, endYp);
                    }

                    @Override
                    public void onDrawTargetPath(double pathLength, double slopDegree) {
                        KuaiXunNavHandler.getInstance().handleDrawTargetPath(pathLength, slopDegree);
                    }

                    @Override
                    public void onTouchStart() {
                        KuaiXunNavHandler.getInstance().handleManualTouchStart();
                    }
                });
            }
            scheduledExecutorServiceForDetect = AiriaThreadPoolManager.getExecutorService(1, "输电快巡连续检测");
            scheduledExecutorServiceForDetect.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        KuaiXunNavHandler.getInstance().start(new KuaiXunNavEventNotifier() {
                            @Override
                            public void onStart() {
                                //ToastUtils.setResultToToast("已启动导航");
                            }

                            @Override
                            public void onEnterNextStage() {
                                if (getHolder() != null) {
                                    getHolder().clearTrackingView();
                                }
                            }

                            @Override
                            public void onDone() {
                                ToastUtils.setResultToToast("已完成");
                                stopAiNavPatrol(null);
                            }

                            @Override
                            public void onFail(Exception e) {
                                stopAiNavPatrol(e.getMessage());
                                Log.i("Patrol@KuaiXun@" + TAG, "onFail :" + e.getMessage());
                            }

                            @Override
                            public void onTowerInfoFixed(KuaiXunTowerSideShootStrategy towerShotStrategy) {
                                Log.i("Patrol@KuaiXun@" + TAG, "onTowerInfoFixed: " + lineTowerTaskData.getTower_no());
                                if (!lineTowerTaskData.isWayPointFlyToTower() || lineTowerTaskData.getCurrentTowerIndex() < lineTowerTaskData.getParamLineTowerDataList().size() - 1) {
                                    Log.i("Patrol@KuaiXun@" + TAG, "onTowerInfoFixed: " + lineTowerTaskData.getTower_no() + " add next stage");
                                    KuaiXunNavHandler.getInstance().addStage(new KuaiXunFlyToTowerStage(new int[]{6, 9, 11}, kuaiXunNavSetting, 25, lineTowerTaskData));
                                    KuaiXunNavHandler.getInstance().addStage(new KuaiXunTowerWireDirectionAngleFixStage(new int[]{1102}, kuaiXunNavSetting, lineTowerTaskData));
                                    KuaiXunNavHandler.getInstance().addStage(new KuaiXunTowerHeightFixStage(new int[]{6, 9}, kuaiXunNavSetting, lineTowerTaskData));
                                    KuaiXunNavHandler.getInstance().addStage(new KuaiXunShotStage(new int[]{7, 8}, kuaiXunNavSetting, lineTowerTaskData));
                                }
                                if (lineTowerTaskData.getPreTowerExtraPoints().size() > 0) {
                                    //上一级塔有新添加的点，更新上一级塔航迹并上传
                                    KuaiXunTaskManager.updateTowerInCloud(lineTowerTaskData);
                                    lineTowerTaskData.getPreTowerExtraPoints().clear();
                                }

                                //在平台上创建杆塔并将杆塔更新到任务里
                                String result = KuaiXunTaskManager.createTowerInCloud(lineTowerTaskData, towerShotStrategy, kuaiXunNavSetting);
                                if (result != null) {
                                    KuaiXunNavHandler.getInstance().exit(new RuntimeException("Patrol@KuaiXun@" + TAG + ":" + result));
                                    return;
                                }
                                //地图上显示采集的杆塔
                                if (getHolder() != null) {
                                    getHolder().addMapTowerMarker(lineTowerTaskData.getTmpNavTpd());
                                }
                                //保存杆塔航迹文件地址，在AI导航结束时解析并加到杆塔列表中
                                lineTowerTaskData.getNewTowerFilePathList().add(lineTowerTaskData.getTmpNavTpd().getTowerFile());
                            }

                            @Override
                            public void clearTrackingView() {
                                if (getHolder() != null) {
                                    getHolder().clearTrackingView();
                                }
                            }

                            @Override
                            public void changeManualType(ManualHelpType manualHelpType) {
                                if (getHolder() != null) {
                                    getHolder().handleManualTypeSet(manualHelpType);
                                }
                            }

                            @Override
                            public void notifyTowerNameConfirmed(String towerName) {
                                if (getHolder() != null) {
                                    getHolder().showKuaiXunTowerShotStrategyDialog(towerName);
                                }
                            }

                            @Override
                            public void dismissDialog() {
                                if (getHolder() != null) {
                                    getHolder().dismissAINavDialog();
                                }
                            }
                        });
                        Log.i(TAG, "本次任务线路杆塔初次概要：" + GsonUtil.toPrettyFormat(lineTowerTaskData));
                        while (isKuaiXunAiPatrolling.get()) {

                            count++;
                            //电量低于25后，每隔5秒提示一次
                            if (count % (50 * 5) == 0 && (AiriaDroneStatus.getDroneStatus().battery <= 25)) {
                                Log.i("Patrol@KuaiXun@" + TAG, "当前计数和飞机电量  " + count + "   " + (AiriaDroneStatus.getDroneStatus().battery));
                                KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.ai_low_battery);
                            }
                            Log.i("Patrol@KuaiXun@" + TAG, "此时飞机状态 fcFlightMode " + (AiriaDroneStatus.getDroneStatus().fcFlightMode));
                            Log.i("Patrol@KuaiXun@" + TAG, "此时智能返航状态 goHomeState " + (AiriaDroneStatus.getDroneStatus().goHomeState));
                            if (AiriaDroneStatus.getDroneStatus().goHomeState != GoHomeState.IDLE) {
                                if (AiriaDroneStatus.getDroneStatus().goHomeState == GoHomeState.RETURNING_TO_HOME) {
                                    Log.i("Patrol@KuaiXun@" + TAG, "正在智能返航，退出AI导航 ");
                                    KuaiXunNavHandler.getInstance().exit(new RuntimeException(TAG + ":" + "AI导航控制终止-" + "正在智能返航，退出AI导航"));
                                }
                                if (AiriaDroneStatus.getDroneStatus().goHomeState == GoHomeState.LANDING) {
                                    double distance = GpsUtils.distance(
                                            AiriaDroneStatus.getDroneStatus().latitude,
                                            AiriaDroneStatus.getDroneStatus().longitude,
                                            AiriaDroneStatus.getDroneStatus().homeLocation.getLatitude(),
                                            AiriaDroneStatus.getDroneStatus().homeLocation.getLongitude()
                                    );
                                    if (distance > 20) {
                                        Log.i("Patrol@KuaiXun@" + TAG, "正在迫降，离home点" + distance + "米，退出AI导航 ");
                                        KuaiXunNavHandler.getInstance().exit(new RuntimeException(TAG + ":" + "AI导航控制终止-" + "正在智能返航，退出AI导航"));
                                        AiriaFlightController.INSTANCE.stopLanding(new AiriaFlightController.OperationResult() {
                                            @Override
                                            public void succeed() {
                                                Log.i("Patrol@KuaiXun@" + TAG, "停止迫降执行成功");
                                                ToastUtils.setResultToToast("停止离home点" + distance + "米迫降,请手动接管！");

                                            }

                                            @Override
                                            public void failed(String content) {
                                                Log.e("Patrol@KuaiXun@" + TAG, "停止迫降执行失败，" + content);
                                                ToastUtils.setResultToToast("正在离home点" + distance + "米迫降,停止迫降失败，请人工查看！");
                                            }
                                        });
                                        return;
                                    }
                                }
                                return;
                            }
                            if (isSpeedControlWorked && AiriaDroneStatus.getDroneStatus().fcFlightMode != FCFlightMode.JOYSTICK) {
                                AiriaFlightController.hoverAircraft();
                                int home_distance;
                                LocationCoordinate2D takeOffLocation = AiriaDroneStatus.getDroneStatus().takeOffLocation;
                                if (takeOffLocation != null) {
                                    Log.i(TAG, "takeOffLocation 纬度:" + takeOffLocation.getLatitude() + ";经度：" + takeOffLocation.getLongitude());
                                    Log.i(TAG, "当前位置 纬度:" + AiriaDroneStatus.getDroneStatus().latitude + ";经度：" + AiriaDroneStatus.getDroneStatus().longitude);
                                    home_distance = (int) GpsUtils.distance(takeOffLocation.getLatitude(), takeOffLocation.getLongitude(), AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
                                    Log.i(TAG, "飞行距离：" + home_distance);
                                    if (AiriaDroneStatus.getDroneStatus().aircraftDistanceLimitEnabled &&
                                            AiriaDroneStatus.getDroneStatus().aircraftDistanceLimit - home_distance <= 30) {
                                        Log.i(TAG, "飞行距离接近或超过限远距离，速度控制模式失效，退出AI导航");
                                        ToastUtils.setResultToToast("飞行距离接近或超过限远距离，速度控制模式失效，退出AI导航");
                                        KuaiXunNavHandler.getInstance().exit(new RuntimeException(TAG + ":" + "AI导航控制终止-" + "飞行距离接近或超过限远距离，速度控制模式失效，退出AI导航"));
                                        return;
                                    }
                                }
                                ToastUtils.setResultToToast("速度控制模式失效，请等待，重新恢复");
                                String startSpeedController = AiriaFlightController.startSpeedController();
                                if (startSpeedController != null) {
                                    Log.i(TAG, "速度控制模式恢复启动失败：" + startSpeedController);
                                    if (AiriaDroneStatus.getDroneStatus().fcFlightMode != FCFlightMode.JOYSTICK) {
                                        Log.i(TAG, "速度控制模式也已失效，退出AI导航");
                                        KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.ai_speed_control_failed);
                                        KuaiXunNavHandler.getInstance().exit(new RuntimeException(TAG + ":" + "AI导航控制终止-" + "速度控制模式失效，退出AI导航"));
                                        return;
                                    } else {
                                        Log.i(TAG, "速度控制模式恢复启动失败,但是飞行模式已切换为JOYSTICK，继续执行AI导航");
                                    }
                                }
                            }

                            if (getHolder() == null) {
                                Log.i("Patrol@KuaiXun@" + TAG, "无图传来源,无法识别");
                                KuaiXunNavHandler.getInstance().exit(new RuntimeException("Patrol@KuaiXun@" + TAG + ":" + "无图传来源,无法识别"));
                                return;
                            }
                            //######尺寸调整1:bitmap减小一号，降低内存压力
                            Bitmap bitmap = getHolder().getAircraftCameraBitmap(defectWidth, defectHeight);
                            if (!isKuaiXunAiPatrolling.get()) {
                                if (bitmap != null && !bitmap.isRecycled()) {
                                    bitmap.recycle();
                                }
                                return;
                            }
                            lastValidDetectTime = System.currentTimeMillis();
                            List<Result> resultList = AiriaDetectUtil.INSTANCE.identify(bitmap, kuaiXunNavSetting.getDetectFlag());
                            if (!isKuaiXunAiPatrolling.get()) {
                                if (bitmap != null && !bitmap.isRecycled()) {
                                    bitmap.recycle();
                                }
                                return;
                            }
                            if (resultList != null && !resultList.isEmpty()) {
                                for (Result result : resultList) {
                                    //######尺寸调整2:把识别结果重新调整为指定范围内
                                    result.x1 = (int) (result.x1 * width * 1.0 / defectWidth);
                                    result.x2 = (int) (result.x2 * width * 1.0 / defectWidth);
                                    result.y1 = (int) (result.y1 * height * 1.0 / defectHeight);
                                    result.y2 = (int) (result.y2 * height * 1.0 / defectHeight);
                                    result.setWidth(null);
                                    result.setHeight(null);
                                    result.setCenterX(null);
                                    result.setCenterY(null);
                                    if (result.slopArrow != null) {
                                        result.slopArrow.startX = result.slopArrow.startX * width / defectWidth;
                                        result.slopArrow.endX = result.slopArrow.endX * width / defectWidth;
                                        result.slopArrow.startY = result.slopArrow.startY * height / defectHeight;
                                        result.slopArrow.endY = result.slopArrow.endY * height / defectHeight;
                                    }
                                    Log.i(TAG, "识别到了" + result);
                                }
                            }
                            MainActivity tmp = getHolder();
                            if (tmp != null) {
                                tmp.handleAiResults(resultList,
                                        KuaiXunNavHandler.getInstance().getActiveStage() != null ?
                                                KuaiXunNavHandler.getInstance().getActiveStage().getNeeded_labels() : null,
                                        KuaiXunNavHandler.getInstance().getActiveStage() != null && KuaiXunNavHandler.getInstance().getActiveStage().needArrow(),
                                        width, height, KuaiXunNavHandler.getInstance().getActiveStage() != null ? KuaiXunNavHandler.getInstance().getActiveStage().getCurrentStagePrefix() : null);
                            }

                            KuaiXunNavHandler.getInstance().handle(resultList, width, height,
                                    System.currentTimeMillis() - lastValidDetectTime);
                            Thread.sleep(20);

                        }
                    } catch (Exception e) {
                        KuaiXunNavHandler.getInstance().exit(new RuntimeException(TAG + ":" + "AI导航控制终止" + e.getMessage()));
                    }
                }
            });
        } else {
            ToastUtils.setResultToToast("已经在处理AI识别了，请先结束再开启");
        }
    }


    /**
     * 停止连续检测
     */
    private void stopContinuouslyDetect() {
        AiriaThreadPoolManager.shutdownThreadPoolNow(scheduledExecutorServiceForDetect);
    }

    public String getTargetFromBitmap(Bitmap bitmap) {
        return AiriaDetectUtil.INSTANCE.getTargetFromBitmap(bitmap);
    }

    public void release() {
        AiriaDetectUtil.INSTANCE.release();
    }

    public void setCurrentTowerName(String name) {
        PeiWangNavHandler.getInstance().setCurrentTowerName(name);
    }

    public void setCurrentTowerShotStrategy(TowerShotStrategy towerShotStrategy) {
        PeiWangNavHandler.getInstance().setCurrentTowerShotStrategy(towerShotStrategy);
    }

    public void setCurrentTowerSideShootStrategy(KuaiXunTowerSideShootStrategy towerShotStrategy) {
        KuaiXunNavHandler.getInstance().setCurrentTowerSideShootStrategy(towerShotStrategy);
    }


    public enum ModelType {

        /**
         * 输电全类型识别模型
         */
        Shu_Dian_AI_Rectify("PT_20241008.dlc.maic", "libpower_transmission_all_impl.so", 2),

        Pei_Dian_Nav_go("DN_20251120.dlc.maic", "libdistribution_network_impl.so", 2),
        //        Pei_Dian_Nav_go("DN_240624.maic", "libdistribution_network_impl.so", 1),
        Pei_Dian_TongDao_WaiPo_Rectify("HN_231221.maic", "libhuainan_channel_impl.so", 1);
        public String modelName;

        public String soLibName;


        public int version;

        ModelType(String modelName, String soLibName, int version) {
            this.modelName = modelName;
            this.soLibName = soLibName;
            this.version = version;
        }

        ModelType(String modelName, String soLibName) {
            this.modelName = modelName;
            this.soLibName = soLibName;
        }
    }

    public enum BitmapWHType {
        /**
         * M30预览宽高
         */
        Model_M30_WH("M30T", 960, 720),

        /**
         * M300预览宽高
         */
        Model_M300_WH("M300", 960, 720),

        /**
         * MAVIC3E预览宽高
         */
        Model_MAVIC3E_WH("MAVIC3E", 960, 720);

        public String modelName;

        public int width;
        public int height;

        BitmapWHType(String modelName, int width, int height) {
            this.modelName = modelName;
            this.width = width;
            this.height = height;
        }
    }

    public static BitmapWHType getBitmapWH() {
        if (AiriaAircraft.isM30Series()) {
            return BitmapWHType.Model_M30_WH;
        } else if (AiriaAircraft.isM300()) {
            return BitmapWHType.Model_M300_WH;
        } else if (AiriaAircraft.isMavic3_Enterprice()) {
            return BitmapWHType.Model_MAVIC3E_WH;
        }
        return BitmapWHType.Model_M30_WH;
    }

    //延时停掉ai任务
    private void forbiddenAI() {
        new Thread() {
            @Override
            public void run() {
                try {
                    Thread.sleep(3 * 1000);
                } catch (Exception e) {

                } finally {
                    ToastUtils.setResultToToast("正在返航，退出AI导航");
                    PeiWangNavHandler.getInstance().exit(new RuntimeException(/*TAG + ":" + "AI导航控制终止-" + */"正在返航，退出AI导航"));
                }
            }
        }.start();
    }

    /**
     * @param lineTowerTaskData
     * @param speedInMps
     * @return
     * @throws InterruptedException
     */
    public String goHomeByWp(LineTowerTaskData lineTowerTaskData, double speedInMps) throws InterruptedException {
        double moveDistance = 0;
        Log.i("Patrol@KuaiXun@" + TAG, "goHomeByWp getNearestTowerIndex:" + lineTowerTaskData.getNearestTowerIndex());
        Log.i("Patrol@KuaiXun@" + TAG, "goHomeByWp getCurrentTowerIndex:" + lineTowerTaskData.getCurrentTowerIndex());
        Log.i("Patrol@KuaiXun@" + TAG, "goHomeByWp getParamLineTowerDataList:" + lineTowerTaskData.getParamLineTowerDataList());
        if (lineTowerTaskData.getCurrentTowerIndex() > lineTowerTaskData.getNearestTowerIndex()) {
            for (int i = lineTowerTaskData.getCurrentTowerIndex(); i > lineTowerTaskData.getNearestTowerIndex(); i--) {
                moveDistance += GpsUtils.distance3D(
                        new LocationCoordinate3D(Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLat()),
                                Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLon()),
                                Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()),
                        new LocationCoordinate3D(Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i - 1).getTowerLat()),
                                Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i - 1).getTowerLon()),
                                Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i - 1).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()));
            }

        } else if (lineTowerTaskData.getCurrentTowerIndex() < lineTowerTaskData.getNearestTowerIndex()) {
            for (int i = lineTowerTaskData.getCurrentTowerIndex(); i < lineTowerTaskData.getNearestTowerIndex(); i++) {
                moveDistance += GpsUtils.distance3D(
                        new LocationCoordinate3D(Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLat()),
                                Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLon()),
                                Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()),
                        new LocationCoordinate3D(Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i + 1).getTowerLat()),
                                Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i + 1).getTowerLon()),
                                Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(i + 1).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()));
            }
        }
        double diff = kuaiXunNavSetting.getTakeoffSafeRelativeAlt() - (Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(lineTowerTaskData.getNearestTowerIndex()).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
        if (Math.abs(diff) > 1) {
            moveDistance += Math.abs(diff);
        }
        moveDistance += GpsUtils.distance3D(
                new LocationCoordinate3D(Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(lineTowerTaskData.getNearestTowerIndex()).getTowerLat()),
                        Double.parseDouble(lineTowerTaskData.getParamLineTowerDataList().get(lineTowerTaskData.getNearestTowerIndex()).getTowerLon()),
                        (double) kuaiXunNavSetting.getTakeoffSafeRelativeAlt()),
                new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().homeLocation.getLatitude(),
                        AiriaDroneStatus.getDroneStatus().homeLocation.getLatitude(),
                        (double) kuaiXunNavSetting.getTakeoffSafeRelativeAlt()));
        moveDistance += kuaiXunNavSetting.getTakeoffSafeRelativeAlt();
        Log.i("Patrol@KuaiXun@" + TAG, "goHomeByWp moveDistance：" + moveDistance);
        try {
            return FlyTask.Companion.getInstance().flyGoHome(lineTowerTaskData, kuaiXunNavSetting.getGroundAlt(), speedInMps, (int) (moveDistance * 2), kuaiXunNavSetting.getTakeoffSafeRelativeAlt(), this::onError, true, kuaiXunNavSetting.getDis2Top(), lineTowerTaskData.getLineName());
        } catch (InterruptedException e) {
            throw e;
        }

    }

    public void onError(String error) {
        Log.i("Patrol@KuaiXun@" + TAG, "stopAiNavPatrol goHomeByWp onError :" + error);
        if (getHolder() != null) {
            getHolder().showStopAiOptDialog("原航线返航异常", error, "", "");
        }
    }

    private @Nullable MainActivity getHolder() {
        Activity crtActivity = App.getInstance().getCrtActivity();
        if (crtActivity != null && crtActivity instanceof MainActivity &&
                !crtActivity.isFinishing() && !crtActivity.isDestroyed()) {
            return (MainActivity) crtActivity;
        }
        return null;
    }
}
