package com.fczw.aipatrol.autopilot.shudian.kuaixun.stage;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.TowerType;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunNavHandler;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.TowerLocationType;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

/**
 * 转角塔线路角度计算阶段
 */
public class KuaiXunTowerWireDirectionAngleFixStage extends KuaiXunBaseNavStage {

    private boolean isTowerCornerOK = false;
    private LineTowerTaskData currentLineTowerTaskData;
    private boolean forwardDirectionFixed = false,
            backwardDirectionFixed = false;
    private long fixNextTowerDirectionStageStartTime = 0;
    private long fixPreTowerDirectionStageStartTime = 0;
    private boolean lstWaitingNextDirectionConfirm = false;
    private boolean waitingNextDirectionConfirm = false;
    private long waitingNextDirectionConfirmTime;
    private boolean needManualChooseDirection = false;
    private ArrayList<Double> towerDirectionSlopDegreeList = new ArrayList<>();
    private boolean fixTowerDirectionKeyPointValid = false;
    private final int TIME_FOR_NOTIFY_HELP = 3000;
    private boolean isVoiceNotify = false;

    public KuaiXunTowerWireDirectionAngleFixStage(int[] needed_labels, KuaiXunNavSetting kuaiXunNavSetting,
                                                  LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, kuaiXunNavSetting);
        this.currentLineTowerTaskData = lineTowerTaskData;
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        if (kuaiXunNavHandler.getCurrentTowerSideShootStrategy().towerType == TowerType.zhi_xian_jiao_gang_ta) {
            return;
        }
        if (currentLineTowerTaskData.isWayPointFlyToTower()) {
            return;
        }
        AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (!AiProvider.getINSTANCE().isInited()) {
            onError(AiProvider.ModelType.Shu_Dian_AI_Rectify + "初始化失败");
        }
        AiriaCamera.rotateGimbalSync(-90f, 0f, false);
        sleep(500, stagePrefix + " 云台down");
    }

    @Override
    public boolean needArrow() {
        return true;
    }

    @Override
    public void enter() throws InterruptedException {
        stagePrefix = stageDescription();
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
        super.enter();
        resetCurrentTowerWideAngle();
        if (currentLineTowerTaskData.isWayPointFlyToTower()) {
            fixTowerHead();
        } else {
            if (kuaiXunNavHandler.getCurrentTowerSideShootStrategy().towerType == TowerType.zhi_xian_jiao_gang_ta) {
                fixTowerSideLocationAndHeadAndDone();
            }
        }
    }

    private void fixTowerHead() throws InterruptedException {
        int currentIndex = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getIndex();
        int nextIndex = currentIndex + 1; // 默认升序

        if (currentLineTowerTaskData.getCurrentTowerIndex() < currentLineTowerTaskData.getParamLineTowerDataList().size() - 1) {
            nextIndex = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex() + 1).getIndex();
        }

        boolean isTowerIncrease = nextIndex > currentIndex;
        double targetLat = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerLat());
        double targetLon = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerLon());
        double targetAlt = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerAbsolutAlt());
        if (currentIndex == 0) {
            if (isTowerIncrease) {
                double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLat());
                double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLon());
                double nextTargetAlt = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerAbsolutAlt());
                double forwardDiffAlt = nextTargetAlt - targetAlt;
                if (Math.abs(forwardDiffAlt) > 90) {
                    currentLineTowerTaskData.setForwardGimbalPitch(forwardDiffAlt > 0 ? 10f : -10f);
                } else {
                    currentLineTowerTaskData.setForwardGimbalPitch(0f);
                }
                currentLineTowerTaskData.setBackwardGimbalPitch(0f);
                Log.i(TAG, stagePrefix + " 飞机前侧导线云台俯仰角：" + currentLineTowerTaskData.getForwardGimbalPitch());
                double forwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                currentLineTowerTaskData.setForwardMoveDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getForwardMoveDirectionAngle());
                double backwardDirectionAngle = currentLineTowerTaskData.getForwardMoveDirectionAngle() >= 0 ? currentLineTowerTaskData.getForwardMoveDirectionAngle() - 180 : currentLineTowerTaskData.getForwardMoveDirectionAngle() + 180;
                currentLineTowerTaskData.setBackwardMoveDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getBackwardMoveDirectionAngle());
                currentLineTowerTaskData.setNextTowerDirectionAngle(currentLineTowerTaskData.getForwardMoveDirectionAngle());
            } else {
                double preTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLat());
                double preTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLon());
                double preTargetAlt = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerAbsolutAlt());
                double backwardDiffAlt = preTargetAlt - targetAlt;
                currentLineTowerTaskData.setForwardGimbalPitch(0f);
                if (Math.abs(backwardDiffAlt) > 90) {
                    currentLineTowerTaskData.setBackwardGimbalPitch(backwardDiffAlt > 0 ? 10f : -10f);
                } else {
                    currentLineTowerTaskData.setBackwardGimbalPitch(0f);
                }
                Log.i(TAG, stagePrefix + " 飞机后侧导线云台俯仰角：" + currentLineTowerTaskData.getBackwardGimbalPitch());

                double backwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
                currentLineTowerTaskData.setBackwardMoveDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getBackwardMoveDirectionAngle());

                double forwardDirectionAngle = currentLineTowerTaskData.getBackwardMoveDirectionAngle() >= 0 ? currentLineTowerTaskData.getBackwardMoveDirectionAngle() - 180 : currentLineTowerTaskData.getBackwardMoveDirectionAngle() + 180;
                currentLineTowerTaskData.setForwardMoveDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getForwardMoveDirectionAngle());

                currentLineTowerTaskData.setNextTowerDirectionAngle(currentLineTowerTaskData.getForwardMoveDirectionAngle());
            }
        } else if (currentIndex == LineParamData.getInstance().getLineTowerDataList().size() - 1) {
            if (isTowerIncrease) {
                double preTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLat());
                double preTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLon());
                double preTargetAlt = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerAbsolutAlt());
                double backwardDiffAlt = preTargetAlt - targetAlt;
                currentLineTowerTaskData.setForwardGimbalPitch(0f);
                if (Math.abs(backwardDiffAlt) > 90) {
                    currentLineTowerTaskData.setBackwardGimbalPitch(backwardDiffAlt > 0 ? 10f : -10f);
                } else {
                    currentLineTowerTaskData.setBackwardGimbalPitch(0f);
                }
                Log.i(TAG, stagePrefix + " 飞机后侧导线云台俯仰角：" + currentLineTowerTaskData.getBackwardGimbalPitch());
                double backwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
                currentLineTowerTaskData.setBackwardMoveDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getBackwardMoveDirectionAngle());

                double forwardDirectionAngle = currentLineTowerTaskData.getBackwardMoveDirectionAngle() >= 0 ? currentLineTowerTaskData.getBackwardMoveDirectionAngle() - 180 : currentLineTowerTaskData.getBackwardMoveDirectionAngle() + 180;
                currentLineTowerTaskData.setForwardMoveDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getForwardMoveDirectionAngle());
                currentLineTowerTaskData.setNextTowerDirectionAngle(currentLineTowerTaskData.getForwardMoveDirectionAngle());
            } else {
                double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLat());
                double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLon());
                double nextTargetAlt = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerAbsolutAlt());
                double forwardDiffAlt = nextTargetAlt - targetAlt;
                if (Math.abs(forwardDiffAlt) > 90) {
                    currentLineTowerTaskData.setForwardGimbalPitch(forwardDiffAlt > 0 ? 10f : -10f);
                } else {
                    currentLineTowerTaskData.setForwardGimbalPitch(0f);
                }
                currentLineTowerTaskData.setBackwardGimbalPitch(0f);

                double forwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                currentLineTowerTaskData.setForwardMoveDirectionAngle(forwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getForwardMoveDirectionAngle());

                double backwardDirectionAngle = currentLineTowerTaskData.getForwardMoveDirectionAngle() >= 0 ? currentLineTowerTaskData.getForwardMoveDirectionAngle() - 180 : currentLineTowerTaskData.getForwardMoveDirectionAngle() + 180;
                currentLineTowerTaskData.setBackwardMoveDirectionAngle(backwardDirectionAngle);
                Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getBackwardMoveDirectionAngle());
                currentLineTowerTaskData.setNextTowerDirectionAngle(currentLineTowerTaskData.getForwardMoveDirectionAngle());
            }
        } else {
            double preTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex - 1 : currentIndex + 1).getTowerLat());
            double preTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex - 1 : currentIndex + 1).getTowerLon());
            double preTargetAlt = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex - 1 : currentIndex + 1).getTowerAbsolutAlt());
            double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex + 1 : currentIndex - 1).getTowerLat());
            double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex + 1 : currentIndex - 1).getTowerLon());
            double nextTargetAlt = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(isTowerIncrease ? currentIndex + 1 : currentIndex - 1).getTowerAbsolutAlt());
            double forwardDiffAlt = nextTargetAlt - targetAlt;
            double backwardDiffAlt = preTargetAlt - targetAlt;
            Log.i(TAG, stagePrefix + " preTargetLat:" + preTargetLat + " preTargetLon:" + preTargetLon + " preTargetAlt:" + preTargetAlt);
            Log.i(TAG, stagePrefix + " targetLat:" + targetLat + " targetLon:" + targetLon + " targetAlt:" + targetAlt);
            Log.i(TAG, stagePrefix + " nextTargetLat" + nextTargetLat + "nextTargetLon:" + nextTargetLon + "nextTargetAlt:" + nextTargetAlt);
            Log.i(TAG, stagePrefix + " forwardDiffAlt" + forwardDiffAlt + " backwardDiffAlt" + backwardDiffAlt);
            if (Math.abs(forwardDiffAlt) > 90) {
                currentLineTowerTaskData.setForwardGimbalPitch(forwardDiffAlt > 0 ? 10f : -10f);
            } else {
                currentLineTowerTaskData.setForwardGimbalPitch(0f);
            }
            Log.i(TAG, stagePrefix + " 飞机前侧导线云台俯仰角：" + currentLineTowerTaskData.getForwardGimbalPitch());
            if (Math.abs(backwardDiffAlt) > 90) {
                currentLineTowerTaskData.setBackwardGimbalPitch(backwardDiffAlt > 0 ? 10f : -10f);
            } else {
                currentLineTowerTaskData.setBackwardGimbalPitch(0f);
            }
            Log.i(TAG, stagePrefix + " 飞机后侧导线云台俯仰角：" + currentLineTowerTaskData.getBackwardGimbalPitch());
            double forwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
            currentLineTowerTaskData.setForwardMoveDirectionAngle(forwardDirectionAngle);
            Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getForwardMoveDirectionAngle());
            double backwardDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
            currentLineTowerTaskData.setBackwardMoveDirectionAngle(backwardDirectionAngle);
            Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getBackwardMoveDirectionAngle());
            currentLineTowerTaskData.setNextTowerDirectionAngle(currentLineTowerTaskData.getForwardMoveDirectionAngle());
        }
        ToastUtils.setResultToToast("侧边拍照点位和导线方向计算完毕！");
        done();
    }

    private void resetCurrentTowerWideAngle() {
        currentLineTowerTaskData.setForwardMoveDirectionAngle(null);
        currentLineTowerTaskData.setBackwardMoveDirectionAngle(null);
        currentLineTowerTaskData.setTowerHeadAndSideLocation(null);
    }

    /**
     * 筛选角度相近的识别结果
     *
     * @param a1
     * @param offset
     * @param results
     * @return
     */
    private int getCloseAngleCount(double a1, double offset, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < results.size(); i++) {
            Result result = results.get(i);
            if (result.iskeyPoint) {
                Log.i(TAG, stagePrefix + " 目标角度" + a1 + ",角度差" + Math.abs(a1 - result.slopeDegree) + "，容忍值" + offset);
                try {
                    if (Math.abs(a1 - result.slopeDegree) < offset) {
                        count++;
                    }
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "相近角度计算");
                }
            }
        }
        Log.i(TAG, stagePrefix + " 目标角度" + a1 + ",相近角度个数" + count);
        return count;
    }


    @Override
    public void update(List<Result> results, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        stagePrefix = " 计算转角阶段";
        kuaiXunNavSetting.setDetectFlag(6);
        if (KuaiXunNavHandler.getInstance().getCurrentTowerSideShootStrategy().towerLocationType != TowerLocationType.TOWER_LOCATION_TYPE_END.type) {
            fixNextTowerDirection(results);
        } else {
            forwardDirectionFixed = true;
        }
        if (KuaiXunNavHandler.getInstance().getCurrentTowerSideShootStrategy().towerLocationType != TowerLocationType.TOWER_LOCATION_TYPE_START.type) {
            fixPreTowerDirection(results);
        } else {
            backwardDirectionFixed = true;
        }
        isTowerCornerOK = backwardDirectionFixed && forwardDirectionFixed;
        if (isTowerCornerOK) {
            fixTowerSideLocationAndHeadAndDone();
        }
    }

    private void fixNextTowerDirection(List<Result> results) throws InterruptedException {
        if (forwardDirectionFixed) {
            return;
        }
        stagePrefix = getCurrentStagePrefix() + "-出线方向 ";
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("计算导线出线方向");
        hover();
        if (fixNextTowerDirectionStageStartTime == 0) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        // TODO: 2023/10/24 临时从 2000改为 500
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                    KuaiXunNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
                }
            });
            fixNextTowerDirectionStageStartTime = System.currentTimeMillis();
            fixTowerDirectionKeyPointValid = false;
            isVoiceNotify = false;
        }
        Double outAngle = null;
        towerDirectionSlopDegreeList.clear();
        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到 ");
        } else {
            ArrayList<Result> insulatorsTopResult = new ArrayList<>();
            ArrayList<Result> insulatorsValidResult = new ArrayList<>();
            Result towerTopResult = null;
            /**
             * 筛选有效结果：
             * 1. 绝缘子的位置不能在塔顶框的横向往外延伸50，竖向往外延伸80的框以外
             * 2. 上侧绝缘子的centerY要比塔顶关键点框的上方或塔顶框的上1/4，下侧同理
             *
             */
            for (Result result : results) {
                if (result.label == 11) {
                    towerTopResult = result;
                }
            }
            if (towerTopResult != null) {
                currentLineTowerTaskData.setTowerTopCenterResult(towerTopResult);
            }
            for (Result result : results) {
                if ((currentLineTowerTaskData.getTowerTopCenterResult().x1 - result.getCenterX() < 50 || result.getCenterX() - currentLineTowerTaskData.getTowerTopCenterResult().x2 < 50)
                        && (currentLineTowerTaskData.getTowerTopCenterResult().y1 - result.getCenterY() < 70 || result.getCenterY() - currentLineTowerTaskData.getTowerTopCenterResult().y2 < 70)) {
                    insulatorsValidResult.add(result);
                }
            }
            for (Result result : insulatorsValidResult) {
                if (result.label == 1102 && result.getSlopeDegree() != null)
                    if (currentLineTowerTaskData.getTowerTopCenterResult() != null) {
                        if (result.getCenterY() < currentLineTowerTaskData.getTowerTopCenterResult().y1 || (result.getCenterY() <
                                ((currentLineTowerTaskData.getTowerTopCenterResult().y1 + currentLineTowerTaskData.getTowerTopCenterResult().getCenterY()) / 2))) {
                            insulatorsTopResult.add(result);
                        }
                    }
            }
            if (insulatorsTopResult.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别到上绝缘子 ");
            } else {
                Log.i(TAG, stagePrefix + " 识别到上绝缘子数量 " + insulatorsTopResult.size());
                if (!insulatorsTopResult.isEmpty()) {
                    //上侧的箭头方向统一纠正为一、二象限的正角度
                    for (Result result : insulatorsTopResult) {
                        if (result.getSlopeDegree() < 0) {
                            result.slopeDegree = getAntiAngle(result.slopeDegree);
                        }
                    }
                    for (int y = 0; y < insulatorsTopResult.size(); y++) {
                        fixTowerDirectionKeyPointValid = true;
                        if (getCloseAngleCount(insulatorsTopResult.get(y).slopeDegree, 4, insulatorsTopResult) < 2) {
                            Log.d(TAG, stagePrefix + " 上绝缘子 移除孤点方向" + insulatorsTopResult.get(y));
                            insulatorsTopResult.remove(y);
                            y--;
                        }
                    }
                    for (int i = 0; i < insulatorsTopResult.size(); i++) {
                        Log.d(TAG, stagePrefix + " 上绝缘子 筛选后的上侧方向" + insulatorsTopResult.get(i));
                    }
                }
                if (insulatorsTopResult.isEmpty()) {
                    Log.i(TAG, stagePrefix + " 上绝缘子 平行方向参数数量过少，继续等待");
                    hover();
                } else {
                    double total = 0;
                    for (Result result : insulatorsTopResult) {
                        if (result.slopeDegree >= 0) {
                            total += result.slopeDegree;
                        }
                    }
                    outAngle = (total / insulatorsTopResult.size());
                    towerDirectionSlopDegreeList.add(outAngle);
                }
            }
        }
        //人工指引下一基杆塔方向，有两种情况：一是非直线塔无绝缘子导向，二是存在分叉线需要画出即将要飞的方向
        if (manualTargetDirectionData != null && manualTargetDirectionData.endTime > System.currentTimeMillis()) {
            currentLineTowerTaskData.setForwardMoveDirectionAngle(getDirectionFromSlopAngle(manualTargetDirectionData.slopDegree));
            Log.i(TAG, stagePrefix + " 得到了人工指引飞机前侧导线机头方向 " + currentLineTowerTaskData.getForwardMoveDirectionAngle() + "，夹角" + manualTargetDirectionData.slopDegree);
            Log.i(TAG, stagePrefix + "等待人工指引失效，防止后侧方向直接使用该方向");
            sleep(2000, "等待人工指引失效被中断");
            forwardDirectionFixed = true;
            kuaiXunNavHandler.uxNotifyClearTowerDirection();
            return;
        }
        if (needManualChooseDirection && !waitingNextDirectionConfirm) {
            hover();
            Log.i(TAG, stagePrefix + "提示需要手动选择前进方向");
            if (!isVoiceNotify) {
                KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.select_forward_direction, "请确认或者划出出线方向");
                isVoiceNotify = true;
            }
            return;
        }
        if (waitingNextDirectionConfirm) {
            // 预留4秒时间让用户确认
            if (System.currentTimeMillis() - waitingNextDirectionConfirmTime < 4_000) {
                Log.i(TAG, stagePrefix + "飞机前侧导线机头方向等待确认：等待中");
            } else {
                waitingNextDirectionConfirm = false;
                Log.i(TAG, stagePrefix + "飞机前侧导线机头方向等待确认：等待到时");
            }
            return;
        } else if (lstWaitingNextDirectionConfirm) {
            Log.i(TAG, stagePrefix + "飞机前侧导线机头方向等待确认：已确认");
            lstWaitingNextDirectionConfirm = false;
            waitingNextDirectionConfirm = false;
            forwardDirectionFixed = true;
            kuaiXunNavHandler.uxNotifyClearTowerDirection();
            return;
        }
        if (outAngle == null) {
            Log.i(TAG, stagePrefix + "上方关键点出口方向不确定");
            hover();
            //未得到过有效的方向并且也超过识别也了2s
            if (!fixTowerDirectionKeyPointValid && System.currentTimeMillis() - fixNextTowerDirectionStageStartTime > 2000) {
                currentLineTowerTaskData.setForwardMoveDirectionAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.w(TAG, stagePrefix + " 未能识别到关键点，使用当前机头方向为飞机前侧导线机头方向 " + currentLineTowerTaskData.getForwardMoveDirectionAngle());
                kuaiXunNavHandler.uxNotifyGetTowerDirection(Arrays.asList(90.0));
                proWaitingNextDirection();
            } else {
                //识别时间超过3s，提示语音
                if (System.currentTimeMillis() - fixNextTowerDirectionStageStartTime > TIME_FOR_NOTIFY_HELP) {
                    if (!isVoiceNotify) {
                        KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.select_forward_direction, "请确认或者划出出线方向");
                        isVoiceNotify = true;
                    }
                    needManualChooseDirection = true;
                }
            }
        } else {
            if (currentLineTowerTaskData.getForwardMoveDirectionAngle() == null) {
                Log.i(TAG, stagePrefix + "关键点方向与当前机头夹角有：" + towerDirectionSlopDegreeList.toString());
                if (towerDirectionSlopDegreeList.size() > 2) {
                    hover();

                    if (!needManualChooseDirection) {
                        needManualChooseDirection = true;
                        Log.i(TAG, stagePrefix + "显示识别出的通道方向");
                        kuaiXunNavHandler.uxNotifyGetTowerDirection(towerDirectionSlopDegreeList);
                    }
                } else {
                    double tmpAngle = -200;
                    for (int i = 0; i < towerDirectionSlopDegreeList.size(); i++) {
                        if (tmpAngle < -199) {
                            tmpAngle = towerDirectionSlopDegreeList.get(i);
                        } else {
                            tmpAngle = getCloserAngle(tmpAngle, towerDirectionSlopDegreeList.get(i), 90);
                        }
                    }
                    if (tmpAngle < 0) {
                        tmpAngle = tmpAngle + 180;
                    }
                    Log.i(TAG, stagePrefix + "关键点方向得出的飞机前侧导线机头方向有：" + getDirectionFromSlopAngle(tmpAngle) + "，依据角度" + tmpAngle);
                    currentLineTowerTaskData.setForwardMoveDirectionAngle(getDirectionFromSlopAngle(tmpAngle));
                    kuaiXunNavHandler.uxNotifyGetTowerDirection(Arrays.asList(tmpAngle));
                    proWaitingNextDirection();
                    hover();
                }
            }
        }
    }


    private void fixPreTowerDirection(List<Result> results) throws InterruptedException {
        if (!forwardDirectionFixed || backwardDirectionFixed) {
            return;
        }
        stagePrefix = getCurrentStagePrefix() + "-入线方向 ";
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("计算导线入线方向");
        //非首塔情况直接根据两点计算上一基塔方向并赋值
        if (currentLineTowerTaskData.getBackwardMoveDirectionAngle() == null && !firstTower()) {
            double angle = getTowerToPreDirection();
            if (angle > -199) {
                currentLineTowerTaskData.setBackwardMoveDirectionAngle(getTowerToPreDirection());
                Log.i(TAG, stagePrefix + " 计算电线后退方向机头方向为" + currentLineTowerTaskData.getBackwardMoveDirectionAngle());
                backwardDirectionFixed = true;
            }
        }
        isTowerCornerOK = backwardDirectionFixed && forwardDirectionFixed;
        if (isTowerCornerOK) {
            return;
        }
        hover();
        if (fixPreTowerDirectionStageStartTime == 0) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                    KuaiXunNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
                }
            });
            fixPreTowerDirectionStageStartTime = System.currentTimeMillis();
            fixTowerDirectionKeyPointValid = false;
            waitingNextDirectionConfirm = false;
            lstWaitingNextDirectionConfirm = false;
            waitingNextDirectionConfirmTime = 0;
            isVoiceNotify = false;
        }
        Double outAngle = null;
        towerDirectionSlopDegreeList.clear();
        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到 ");
        } else {
            ArrayList<Result> insulatorsBottomResult = new ArrayList<>();
            ArrayList<Result> insulatorsValidResult = new ArrayList<>();
            Result towerTopResult = null;
            /**
             * 筛选有效结果：
             * 1. 绝缘子的位置不能在塔顶框的横向往外延伸50，竖向往外延伸80的框以外
             * 2. 上侧绝缘子的centerY要比塔顶关键点框的上方或塔顶框的上1/4，下侧同理
             *
             */
            for (Result result : results) {
                if (result.label == 11) {
                    towerTopResult = result;
                }
            }
            if (towerTopResult != null) {
                currentLineTowerTaskData.setTowerTopCenterResult(towerTopResult);
            }
            for (Result result : results) {
                if ((currentLineTowerTaskData.getTowerTopCenterResult().x1 - result.getCenterX() < 50 || result.getCenterX() - currentLineTowerTaskData.getTowerTopCenterResult().x2 < 50)
                        && (currentLineTowerTaskData.getTowerTopCenterResult().y1 - result.getCenterY() < 70 || result.getCenterY() - currentLineTowerTaskData.getTowerTopCenterResult().y2 < 70)) {
                    insulatorsValidResult.add(result);
                }
            }
            for (Result result : insulatorsValidResult) {
                if (result.label == 1102 && result.getSlopeDegree() != null)
                    if (currentLineTowerTaskData.getTowerTopCenterResult() != null) {
                        if (result.getCenterY() > currentLineTowerTaskData.getTowerTopCenterResult().y2 || (result.getCenterY() >
                                ((currentLineTowerTaskData.getTowerTopCenterResult().y2 + currentLineTowerTaskData.getTowerTopCenterResult().getCenterY()) / 2))) {
                            insulatorsBottomResult.add(result);
                        }
                    }
            }
            if (insulatorsBottomResult.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别到绝缘子 ");
            } else {
                Log.i(TAG, stagePrefix + " 识别到下绝缘子数量 " + insulatorsBottomResult.size());
                if (!insulatorsBottomResult.isEmpty()) {
                    //下侧的箭头方向统一纠正为为三、四象限的负角度
                    for (Result result : insulatorsBottomResult) {
                        Log.d(TAG, stagePrefix + result.toString());
                        if (result.getSlopeDegree() > 0) {
                            result.slopeDegree = getAntiAngle(result.slopeDegree);
                        }
                    }
                    for (int y = 0; y < insulatorsBottomResult.size(); y++) {
                        fixTowerDirectionKeyPointValid = true;
                        if (getCloseAngleCount(insulatorsBottomResult.get(y).slopeDegree, 4, insulatorsBottomResult) < 2) {
                            Log.d(TAG, stagePrefix + " 下绝缘子 移除孤点方向" + insulatorsBottomResult.get(y));
                            insulatorsBottomResult.remove(y);
                            y--;
                        }
                    }
                    for (int i = 0; i < insulatorsBottomResult.size(); i++) {
                        Log.d(TAG, stagePrefix + " 下绝缘子 筛选后的下侧方向" + insulatorsBottomResult.get(i));
                    }
                }
                if (insulatorsBottomResult.isEmpty()) {
                    Log.i(TAG, stagePrefix + " 下绝缘子 平行方向参数数量过少，继续等待");
                    hover();
                } else {
                    double total = 0;
                    for (Result result : insulatorsBottomResult) {
                        if (result.slopeDegree <= 0) {
                            total += result.slopeDegree;
                        }
                    }
                    outAngle = (total / insulatorsBottomResult.size());
                    towerDirectionSlopDegreeList.add(outAngle);
                }
            }
        }

        //人工指引下一基杆塔方向，有两种情况：一是非直线塔无绝缘子导向，二是存在分叉线需要画出即将要飞的方向
        if (manualTargetDirectionData != null && manualTargetDirectionData.endTime > System.currentTimeMillis()) {
            currentLineTowerTaskData.setBackwardMoveDirectionAngle(getDirectionFromSlopAngle(manualTargetDirectionData.slopDegree));
            Log.i(TAG, stagePrefix + " 得到了人工指引飞机后侧导线机头方向 " + currentLineTowerTaskData.getBackwardMoveDirectionAngle() + "，夹角" + manualTargetDirectionData.slopDegree);
            backwardDirectionFixed = true;
            kuaiXunNavHandler.uxNotifyClearTowerDirection();
            return;
        }
        if (needManualChooseDirection && !waitingNextDirectionConfirm) {
            hover();
            Log.i(TAG, stagePrefix + "提示需要手动选择飞机后侧导线机头方向");
            if (!isVoiceNotify) {
                KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.select_backward_direction, "请确认或者划出入线方向");
                isVoiceNotify = true;
            }
            return;
        }
        if (waitingNextDirectionConfirm) {
            // 预留4秒时间让用户确认
            if (System.currentTimeMillis() - waitingNextDirectionConfirmTime < 4_000) {
                Log.i(TAG, stagePrefix + "飞机后侧导线机头方向等待确认：等待中");
            } else {
                waitingNextDirectionConfirm = false;
                Log.i(TAG, stagePrefix + "飞机后侧导线机头方向等待确认：等待到时");
            }
            return;
        } else if (lstWaitingNextDirectionConfirm) {
            Log.i(TAG, stagePrefix + "飞机后侧导线机头方向等待确认：已确认");
            lstWaitingNextDirectionConfirm = false;
            waitingNextDirectionConfirm = false;
            backwardDirectionFixed = true;
            kuaiXunNavHandler.uxNotifyClearTowerDirection();
            return;
        }
        if (outAngle == null) {
            Log.i(TAG, stagePrefix + "下方关键点出口方向不确定");
            hover();
            //未得到过有效的方向并且也超过识别也了2s
            if (!fixTowerDirectionKeyPointValid && System.currentTimeMillis() - fixPreTowerDirectionStageStartTime > 2000) {
                currentLineTowerTaskData.setBackwardMoveDirectionAngle(getAntiAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw));
                Log.w(TAG, stagePrefix + " 未能识别到关键点，使用当前机头反方向为飞机后侧导线机头方向 " + currentLineTowerTaskData.getBackwardMoveDirectionAngle());
                kuaiXunNavHandler.uxNotifyGetTowerDirection(Arrays.asList(-90.0));
                proWaitingNextDirection();
            } else {
                //识别时间超过3s，提示语音
                if (System.currentTimeMillis() - fixPreTowerDirectionStageStartTime > TIME_FOR_NOTIFY_HELP) {
                    if (!isVoiceNotify) {
                        KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.select_backward_direction, "请确认或者划出入线方向");
                        isVoiceNotify = true;
                    }
                    needManualChooseDirection = true;
                }
            }
        } else {
            if (currentLineTowerTaskData.getBackwardMoveDirectionAngle() == null) {
                Log.i(TAG, stagePrefix + "关键点方向与当前机头夹角有：" + towerDirectionSlopDegreeList.toString());
                if (towerDirectionSlopDegreeList.size() > 2) {
                    hover();
                    if (!needManualChooseDirection) {
                        needManualChooseDirection = true;
                        Log.i(TAG, stagePrefix + "显示识别出的通道方向");
                        kuaiXunNavHandler.uxNotifyGetTowerDirection(towerDirectionSlopDegreeList);
                    }
                } else {
                    double tmpAngle = -200;
                    for (int i = 0; i < towerDirectionSlopDegreeList.size(); i++) {
                        if (tmpAngle < -199) {
                            tmpAngle = towerDirectionSlopDegreeList.get(i);
                        } else {
                            tmpAngle = getCloserAngle(tmpAngle, towerDirectionSlopDegreeList.get(i), -90);
                        }
                    }
                    if (tmpAngle > 0) {
                        tmpAngle = tmpAngle - 180;
                    }
                    Log.i(TAG, stagePrefix + "关键点方向得出的飞机后侧导线机头有：" + getDirectionFromSlopAngle(tmpAngle) + "，依据角度" + tmpAngle);
                    currentLineTowerTaskData.setBackwardMoveDirectionAngle(getDirectionFromSlopAngle(tmpAngle));
                    kuaiXunNavHandler.uxNotifyGetTowerDirection(Arrays.asList(tmpAngle));
                    proWaitingNextDirection();
                    hover();
                }
            }
        }
    }

    /**
     * 处理塔四侧的拍摄点位和角度：以飞机的机头为正方向，上（前）下（后）左右；
     */
    private void fixTowerSideLocationAndHeadAndDone() throws InterruptedException {
        if (currentLineTowerTaskData.getForwardMoveDirectionAngle() == null) {
            currentLineTowerTaskData.setForwardMoveDirectionAngle(
                    getDirectionFromSlopAngle(currentLineTowerTaskData.getCurrentTowerDroneLocation().aircraftYaw, 90));
        }
        Log.i(TAG, stagePrefix + " 飞机前侧导线机头角度：" + currentLineTowerTaskData.getForwardMoveDirectionAngle());

        if (currentLineTowerTaskData.getBackwardMoveDirectionAngle() == null) {
            currentLineTowerTaskData.setBackwardMoveDirectionAngle(
                    getDirectionFromSlopAngle(currentLineTowerTaskData.getCurrentTowerDroneLocation().aircraftYaw, -90));
        }
        Log.i(TAG, stagePrefix + " 飞机后侧导线机头角度：" + currentLineTowerTaskData.getBackwardMoveDirectionAngle());
        currentLineTowerTaskData.setNextTowerDirectionAngle(currentLineTowerTaskData.getForwardMoveDirectionAngle());
        ToastUtils.setResultToToast("侧边拍照点位和导线方向计算完毕！");
        done();
    }

    /**
     * 根据当前位置和上一基杆塔位置计算，小号侧通道方向
     *
     * @return
     */
    private Double getTowerToPreDirection() {
        double angle = -200;
        if (currentLineTowerTaskData.getPreTowerPointData() != null && currentLineTowerTaskData.getPreTowerPointData().getTowerLat() != null && AiriaDroneStatus.getDroneStatus().latitude != 0.0) {
            double preTowerLat = Double.parseDouble(currentLineTowerTaskData.getPreTowerPointData().getTowerLat());
            double preTowerLon = Double.parseDouble(currentLineTowerTaskData.getPreTowerPointData().getTowerLon());
            double towerLat = AiriaDroneStatus.getDroneStatus().latitude;
            double towerLon = AiriaDroneStatus.getDroneStatus().longitude;
            if (preTowerLat != 0.0 && towerLat != 0.0) {
                double slopeAngle = getSlopeAngleFromHeadAndDirection(AiriaDroneStatus.getDroneStatus().aircraftYaw, WayPointKit.getA(towerLat, towerLon, preTowerLat, preTowerLon));
                angle = (getFixedIncludedAngle(getDirectionFromSlopAngle(slopeAngle)));
            }
        }
        Log.i(TAG, stagePrefix + "getTowerToPreDirection :" + angle);
        return angle;
    }

    private void proWaitingNextDirection() {
        Log.i(TAG, stagePrefix + "等待确认：开始等待");
        waitingNextDirectionConfirm = true;
        lstWaitingNextDirectionConfirm = true;
        waitingNextDirectionConfirmTime = System.currentTimeMillis();
        if (!isVoiceNotify) {
            if (forwardDirectionFixed) {
                KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.select_backward_direction, "请确认或者划出入线方向");
            } else {
                KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.select_forward_direction, "请确认或者划出出线方向");
            }
            isVoiceNotify = true;
        }
    }

    @Override
    public void checkParams() {

    }

    @Override
    public String stageDescription() {
        return currentLineTowerTaskData.getTower_no() + " 导线方向计算阶段 ";
    }

    private boolean firstTower() {
        return (currentLineTowerTaskData.getCurrentTowerIndex() > 0);
    }

    @Override
    public ManualHelpType getManualType() {
        if (!isTowerCornerOK) {
            return ManualHelpType.DrawDirection;
        } else {
            return ManualHelpType.NONE;
        }
    }

    public void manualTouchStart() {
        Log.i(TAG, stagePrefix + "manualTouchStart");
        waitingNextDirectionConfirmTime = System.currentTimeMillis() + 4_000;
        Log.i(TAG, stagePrefix + "重置确认时间");
    }
}
