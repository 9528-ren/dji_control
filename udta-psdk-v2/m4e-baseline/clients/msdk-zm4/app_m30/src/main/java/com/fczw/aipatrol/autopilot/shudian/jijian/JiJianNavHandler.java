package com.fczw.aipatrol.autopilot.shudian.jijian;

import android.graphics.RectF;

import com.airia.drone.application.App;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.shudian.jijian.stage.JiJianBaseNavStage;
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
public class JiJianNavHandler {
    private String TAG = getClass().getSimpleName();

    private static JiJianNavHandler instance = new JiJianNavHandler();

    public static JiJianNavHandler getInstance() {
        return instance;
    }

    private long lastCallHelpTime = 0;
    private final long CALL_HELP_TIME_LIMIT_INTERVAL = 7_500L;

    private JiJianBaseNavStage activeStage;
    private ArrayList<JiJianBaseNavStage> stageList;
    private JiJianNavEventNotifier notifier;
    private long startTime = 0;
    private AiriaDroneStatus towerTopCenterStatus = null;
    private boolean isStarted = false;
    private boolean isExiting = false;

    public double getHeightRightSideTopShot() {
        return heightRightSideTopShot;
    }

    public void setHeightRightSideTopShot(double heightRightSideTopShot) {
        this.heightRightSideTopShot = heightRightSideTopShot;
    }

    private double heightRightSideTopShot = 0;

    private JiJianNavHandler() {
        activeStage = null;
        stageList = new ArrayList<>();
    }

    public void addStage(JiJianBaseNavStage jiJianBaseNavStage) {
        if (stageList.isEmpty()) {
            jiJianBaseNavStage.setPrev(null);
        } else {
            stageList.get(stageList.size() - 1).setNext(jiJianBaseNavStage);
            jiJianBaseNavStage.setPrev(stageList.get(stageList.size() - 1));
        }
        stageList.add(jiJianBaseNavStage);
        jiJianBaseNavStage.setNext(null);
    }

    public void setActiveStage(JiJianBaseNavStage jiJianBaseNavStage) {
        activeStage = jiJianBaseNavStage;
    }

    public JiJianBaseNavStage getActiveStage() {
        return activeStage;
    }

    public ArrayList<JiJianBaseNavStage> getStageList() {
        return stageList;
    }

    public void handle(List<Result> detectResult, int width, int height, long detectCostTime) throws InterruptedException {
        if (null != activeStage) {
            activeStage.update(detectResult, width, height, detectCostTime);
        }
    }

    public boolean start(JiJianNavEventNotifier jiJianNavEventNotifier) throws InterruptedException {
        try {
            if (!isStarted) {
                setHeightRightSideTopShot(0);
                if (stageList.isEmpty()) {
                    Log.i(TAG, "Stage list is empty, start failed");
                    return false;
                } else {
                    AiriaCamera.Companion.initAICameraParam();
                    isExiting = false;
                    this.notifier = jiJianNavEventNotifier;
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
            ToastUtils.setResultToToast("已退出基建阶段导航");
        }
        isStarted = false;
    }

    /**
     * 播放语音提示需要人工辅助,有播放间隔限制
     *
     * @param audio 语音资源
     * @param tip   toast显示内容
     */
    public void callForHelp(MaicroVoice audio, String tip) {
        if (lastCallHelpTime == 0 || System.currentTimeMillis() - lastCallHelpTime > CALL_HELP_TIME_LIMIT_INTERVAL) {
            lastCallHelpTime = System.currentTimeMillis();
            ToastUtils.setResultToToast(tip);
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audio);
        }
    }

    /**
     * 播放语音提示需要人工辅助,有播放间隔限制
     *
     * @param audio 语音资源
     */
    public void callForHelp(MaicroVoice audio) {
        if (lastCallHelpTime == 0 || System.currentTimeMillis() - lastCallHelpTime > CALL_HELP_TIME_LIMIT_INTERVAL) {
            lastCallHelpTime = System.currentTimeMillis();
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audio);
        }
    }

    /**
     * 播放语音提醒注意，一般用于阶段切换等时机
     *
     * @param audioRawId
     */
    public void callForAttention(MaicroVoice audioRawId) {
        AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audioRawId);
    }

    public void handleTowerInfoFixed(double towerLat, double towerLon,
                                     double towerAbsoluteAlt) {
        if (null != notifier) {
            notifier.onTowerInfoFixed(towerLat, towerLon, towerAbsoluteAlt);
        }
    }

    public void handleSideStagePartShotOver(int stageIndex, int partIndex, RectF towerPanoramaRect,
                                            RectF towerPartRect, int photoCount) {
        if (null != notifier) {
            notifier.onSideStagePartShotOver(stageIndex, partIndex, towerPanoramaRect, towerPartRect, photoCount);
        }
    }

    public void handleClearTrackingView() {
        if (null != notifier) {
            notifier.clearTrackingView();
        }
    }

    public void handleRefreshPhotoFlag(boolean isWide) {
        if (null != notifier) {
            notifier.refreshPhotoFlag(isWide);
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
}
