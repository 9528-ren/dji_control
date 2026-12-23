package com.fczw.aipatrol.autopilot.shudian.kuaixun;

import androidx.annotation.Nullable;

import com.airia.drone.application.App;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AutoPilotUxCallback;
import com.fczw.aipatrol.autopilot.AutoPilotUxManager;
import com.fczw.aipatrol.autopilot.DirectionControlUxCallback;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerSideShootStrategy;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.stage.KuaiXunBaseNavStage;
import com.fczw.aipatrol.util.AudioPlayer;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.FlyTask;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;


/**
 * 本类是组合AI导航巡检功能的核心控制类，
 * 上层可以根据需要按自定义顺序添加各种阶段（BaseNavStage的子类),
 * 添加完毕后start即可顺序执行，即
 * 从第一个阶段开始执行，执行完毕进入下一阶段直至最后一阶段完成
 * <p>
 * 另外，一些数据的记录和与外部交互的方法也可以添加到此类中，待完善
 */
public class KuaiXunNavHandler {
    private String TAG = getClass().getSimpleName();

    private static KuaiXunNavHandler instance = new KuaiXunNavHandler();

    public static KuaiXunNavHandler getInstance() {
        return instance;
    }

    private long lastCallHelpTime = 0;
    private final long CALL_HELP_TIME_LIMIT_INTERVAL = 7_500L;

    private KuaiXunBaseNavStage activeStage;
    private ArrayList<KuaiXunBaseNavStage> stageList;
    private KuaiXunNavEventNotifier notifier;
    private long startTime = 0;
    private AiriaDroneStatus towerTopCenterStatus = null;
    private boolean isStarted = false;
    private boolean isExiting = false;
    private KuaiXunTowerSideShootStrategy currentTowerSideShootStrategy;

    private DirectionControlUxCallback mDirectionControlUxCallback;
    private List<Double> nextTowerDirectionList = new ArrayList<>(6);

    public double getHeightRightSideTopShot() {
        return heightRightSideTopShot;
    }

    public void setHeightRightSideTopShot(double heightRightSideTopShot) {
        this.heightRightSideTopShot = heightRightSideTopShot;
    }

    private double heightRightSideTopShot = 0;

    private KuaiXunNavHandler() {
        activeStage = null;
        stageList = new ArrayList<>();
    }

    /**
     * 启动新的流程前先置位stage和状态，以防上一次未完全退出
     */
    public void initHandlerStage() {
        if (activeStage != null) {
            activeStage.setPrev(null);
            activeStage.setNext(null);
            activeStage.stop();
        }
        activeStage = null;
        stageList = new ArrayList<>();
        isExiting = false;
        isStarted = false;
    }

    public void addStage(KuaiXunBaseNavStage kuaiXunBaseNavStage) {
        if (stageList.isEmpty()) {
            kuaiXunBaseNavStage.setPrev(null);
        } else {
            stageList.get(stageList.size() - 1).setNext(kuaiXunBaseNavStage);
            kuaiXunBaseNavStage.setPrev(stageList.get(stageList.size() - 1));
        }
        stageList.add(kuaiXunBaseNavStage);
        kuaiXunBaseNavStage.setNext(null);
    }

    public void setActiveStage(KuaiXunBaseNavStage kuaiXunBaseNavStage) {
        activeStage = kuaiXunBaseNavStage;
    }

    public KuaiXunBaseNavStage getActiveStage() {
        return activeStage;
    }

    public ArrayList<KuaiXunBaseNavStage> getStageList() {
        return stageList;
    }

    public void handle(List<Result> detectResult, int width, int height, long detectCostTime) throws InterruptedException {
        if (null != activeStage) {
            activeStage.update(detectResult, width, height, detectCostTime);
        }
    }

    public boolean start(KuaiXunNavEventNotifier kuaiXunNavEventNotifier) throws InterruptedException {
        try {
            if (!isStarted) {
                setHeightRightSideTopShot(0);
                if (stageList.isEmpty()) {
                    Log.i(TAG, "Stage list is empty, start failed");
                    return false;
                } else {
                    AiriaCamera.Companion.initAICameraParam();
                    isExiting = false;
                    this.notifier = kuaiXunNavEventNotifier;
                    isStarted = true;
                    Log.i(TAG, "Start stage list execution");
                    if (null != notifier) {
                        notifier.onStart();
                    }
                    stageList.get(0).enter();
                    startTime = System.currentTimeMillis();
                    return true;
                }
            }
            return true;
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public void done() {
        if (isExiting || !isStarted) {
            return;
        }
        Log.i(TAG, "Stage list done");
        stageList.clear();
        activeStage = null;
        if (null != notifier) {
            notifier.onDone();
            this.notifier = null;
        }
        isStarted = false;
    }

    public void exit(Exception e) {
        if (isExiting) {
            Log.i(TAG, "Exit nav handler again " + e.getMessage());
            return;
        }
        isExiting = true;
        Log.printErrStackTrace(TAG, e, "发生错误");
        Log.i(TAG, "Exit nav handler");
        if (null != notifier) {
            notifier.onFail(e);
        }
        stageList.clear();
        stop();
    }


    public void stop() {
        if (isStarted) {
            stageList.clear();
            if (activeStage != null) {
                activeStage.setPrev(null);
                activeStage.setNext(null);
                activeStage.stop();
            } else {
                AiriaFlightController.hoverAircraft();
                if (FlyTask.Companion.getInstance().isInMission()) {
                    FlyTask.Companion.getInstance().stopMission();
                }
                AiriaFlightController.disableVirtualStickAsync();
            }
            activeStage = null;
            ToastUtils.setResultToToast("已退出输电快巡阶段导航");
        }
        isStarted = false;
    }

    /**
     * 播放语音提示需要人工辅助,有播放间隔限制
     *
     * @param audioRaw 语音资源id
     * @param tip      toast显示内容
     */
    public void callForHelp(MaicroVoice audioRaw, String tip) {
        if (lastCallHelpTime == 0 || System.currentTimeMillis() - lastCallHelpTime > CALL_HELP_TIME_LIMIT_INTERVAL) {
            lastCallHelpTime = System.currentTimeMillis();
            ToastUtils.setResultToToast(tip);
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audioRaw);
        }
    }

    /**
     * 播放语音提醒注意，一般用于阶段切换等时机
     *
     * @param audioRaw
     */
    public void callForAttention(MaicroVoice audioRaw) {
        AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audioRaw);
    }

    /**
     * 播放语音提醒报警，一般用于危险阶段提醒
     *
     * @param audio
     */
    public void callForAlert(MaicroVoice audio) {
        AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audio, false);
    }

    /**
     * 播放语音提醒报警，一般用于危险阶段提醒
     *
     * @param audio
     */
    public void callForAlert(MaicroVoice audio, String tip) {
        ToastUtils.setResultToToast(tip);
        callForAlert(audio);
    }

    public void handleTowerInfoFixed(KuaiXunTowerSideShootStrategy towerShotStrategy) {
        if (null != notifier) {
            notifier.onTowerInfoFixed(towerShotStrategy);
        }
    }

    public void handleClearTrackingView() {
        if (null != notifier) {
            notifier.clearTrackingView();
        }
    }

    public void handleStageEnter() {
        if (null != notifier) {
            notifier.onEnterNextStage();
        }
    }

    public void handleManualHelpTypeSet(ManualHelpType manualHelpType) {
        if (null != notifier) {
            notifier.changeManualType(manualHelpType);
        }
    }

    public void handleTowerNameConfirmed(String towerName) {
        if (null != notifier) {
            notifier.notifyTowerNameConfirmed(towerName);
        }
    }

    public void handleDismissDialog() {
        Log.i(TAG, "handleDismissDialog");
        if (null != notifier) {
            notifier.dismissDialog();
        }
    }

    public void handleDrawTargetPath(double pathLength, double slopDegree) {
        if (activeStage != null) {
            activeStage.setTargetPath(pathLength, slopDegree);
        }
    }

    public void handleSectionLocked(double startXp, double startYp, double endXp, double endYp) {
        if (activeStage != null) {
            activeStage.setTargetSectionLockData(startXp, startYp, endXp, endYp);
        }
    }

    public void handleManualTargetPointSet(double xp, double yp) {
        if (activeStage != null) {
            activeStage.setManualTargetPoint(xp, yp);
        }
    }

    public void handleManualTargetRect(double sxp, double syp, double exp, double eyp) {
        if (activeStage != null) {
            activeStage.setManualTargetRect(sxp, syp, exp, eyp);
        }
    }

    public void handleManualTargetSlopDegree(double slopDegree) {
        if (activeStage != null) {
            activeStage.setManualTargetDirection(slopDegree);
        }
    }

    public void setCurrentTowerSideShootStrategy(KuaiXunTowerSideShootStrategy towerShotStrategy) {
        this.currentTowerSideShootStrategy = towerShotStrategy;
    }

    public KuaiXunTowerSideShootStrategy getCurrentTowerSideShootStrategy() {
        return currentTowerSideShootStrategy;
    }

    public void setDirectionControlUxCallback(@Nullable DirectionControlUxCallback uxCallback) {
        mDirectionControlUxCallback = uxCallback;
    }

    public void uxNotifyClearTowerDirection() {
        if (mDirectionControlUxCallback != null) {
            mDirectionControlUxCallback.notifyClearTowerDirection();
        }
    }

    public void uxNotifyGetTowerDirection(@Nullable List<Double> directionList) {
        nextTowerDirectionList.clear();
        if (directionList != null && !directionList.isEmpty()) {
            nextTowerDirectionList.addAll(directionList);
        }

        if (mDirectionControlUxCallback != null) {
            mDirectionControlUxCallback.onGetNextTowerDirection(nextTowerDirectionList);
        }
    }

    public void handleManualTouchStart() {
        if (activeStage != null) {
            activeStage.manualTouchStart();
        }
    }

    private AutoPilotUxManager mAutoPilotUxManager = new AutoPilotUxManager();

    public void setAutoPilotUxCallback(AutoPilotUxCallback callback) {
        mAutoPilotUxManager.setUxCallback(callback);
    }

    public void autoPilotUxNotifyStageChanged(String stageDes) {
        mAutoPilotUxManager.notifyStageChanged(stageDes);
    }

    public void autoPilotUxUpdateTowerName(String towerName) {
        Log.i(TAG, "update towerName: " + towerName);
        mAutoPilotUxManager.updateTowerName(towerName);
    }

    public void autoPilotUxUpdateLineName(String lineName) {
        Log.i(TAG, "update lineName: " + lineName);
        mAutoPilotUxManager.notifyLineNameChanged(lineName);
    }

    public void autoPilotUxUpdateTowerShoot(String towerShoot) {
        mAutoPilotUxManager.updateTowerShoot(towerShoot);
    }

}
