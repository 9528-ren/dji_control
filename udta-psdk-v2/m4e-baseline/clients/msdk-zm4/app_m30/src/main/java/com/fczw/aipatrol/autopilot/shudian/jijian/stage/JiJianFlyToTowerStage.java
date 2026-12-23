package com.fczw.aipatrol.autopilot.shudian.jijian.stage;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualHelpStickMoveData;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianNavHandler;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import cn.maicro.util.ResultConvertUtil;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

public class JiJianFlyToTowerStage extends JiJianBaseNavStage {

    private boolean isHeadPointToTower = false;

    private boolean isNearTowerOK = false;
    private boolean isTowerTopFound = false;
    private boolean isHeightEnoughForDetect = false;
    private long startFlyToTowerTime = 0;
    private long lastDetectTime = 0;
    private long moveToTowerTopCenterTime = 0;
    private long rotateHeadTime = 0;

    private boolean locationOK = false;
    private double radiusTolerance = 0;

    private boolean headOK = false;
    private double yawAngleW = 74.1;
    private double pitchAngleW = 56.7;
    private boolean isTowerTopGimbalPitchSet = false;
    private boolean isFlyToTowerByLaser = true;
    private double nextTowerDirectionAngle = -200;
    private long flyDownToLowerHeightStageStartTime = 0;
    private final int TIME_FOR_NOTIFY_HELP = 3000;

    /**
     * @param needed_labels
     * @param jiJianNavSetting
     * @param towerTopCenterRadiusTolerance 塔顶识别框中心与画面中心的像素偏差容忍度，建议大于20
     * @param lineTowerTaskData
     */
    public JiJianFlyToTowerStage(int[] needed_labels, JiJianNavSetting jiJianNavSetting,
                                 double towerTopCenterRadiusTolerance, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, jiJianNavSetting);
        this.radiusTolerance = towerTopCenterRadiusTolerance;
        this.currentLineTowerTaskData = lineTowerTaskData;
        this.yawAngleW = jiJianNavSetting.getYawAngleW();
        this.pitchAngleW = jiJianNavSetting.getPitchAngleW();
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        checkSpeedControl();
    }

    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        ManualHelpStickMoveData manualHelpStickMoveData =
                ManualHelpStickMoveData.getValidManualHelpStickMoveData();
        // 如果手动拨杆了，那么拨杆控制优先生效，一般可用于人为辅助高度调整、位置调整
        if (manualHelpStickMoveData != null) {
            Log.i(TAG, "辅助拨杆" + manualHelpStickMoveData);
            setControlSpeed(
                    manualHelpStickMoveData.getRightData(),
                    manualHelpStickMoveData.getFrontData(),
                    manualHelpStickMoveData.getHeadCLockWiseData(),
                    manualHelpStickMoveData.getUpData()
            );
        } else {
            if (manualTargetPointData != null &&
                    manualTargetPointData.endTime > System.currentTimeMillis()) {
                if (detectResults == null) {
                    detectResults = new ArrayList<>();
                }
                Result result = new Result();
                result.x1 = (int) Math.max(Math.round(manualTargetPointData.xp * width) - 80, 0);
                result.x2 = (int) Math.min(Math.round(manualTargetPointData.xp * width) + 80, width);
                result.y1 = (int) Math.max(Math.round(manualTargetPointData.yp * height) - 80, 0);
                result.y2 = (int) Math.min(Math.round(manualTargetPointData.yp * height) + 80, height);
                result.label = 6;
                result.score = 0.7f;
                result.isManualSet = true;
                detectResults.add(result);
                Log.i(TAG, "添加手动辅助识别结果" + result);
            }
            if (manualTargetRectData != null && manualTargetRectData.endTime > System.currentTimeMillis()) {
                Result result = new Result();
                result.x1 = (int) (manualTargetRectData.sxp * width);
                result.y1 = (int) (manualTargetRectData.syp * height);
                result.x2 = (int) (manualTargetRectData.exp * width);
                result.y2 = (int) (manualTargetRectData.eyp * height);
                result.label = 11;
                result.score = 0.7f;
                result.isManualSet = true;
                detectResults.add(result);
                manualTargetRectData.endTime = 0;
            }
            if (manualTargetDirectionData != null && manualTargetDirectionData.endTime > System.currentTimeMillis()) {
                Result result = new Result();
                result.slopArrow = new Result.Arrow(480, 360, 490, 370);
                result.iskeyPoint = true;
                result.label = 1101;
                result.slopeDegree = manualTargetDirectionData.slopDegree;
                result.score = 0.7f;
                result.isManualSet = true;
                detectResults.add(result);
                manualTargetDirectionData.endTime = 0;
            }
            if (detectCostTime >= 400) {
                AiriaFlightController.setSpeedLevel(kp * 400f / detectCostTime);
            } else {
                AiriaFlightController.setSpeedLevel(kp);
            }
            rotateAircraftHeadToTower(detectResults, width);
            flyToTower(detectResults, width, height);
            flyDownToLowerHeight(detectResults, width, height);
            rotateHeadToTowerNoseDirection(detectResults, width, height);
            moveToTowerTopCenter(detectResults, width, height);
        }
    }

    /**
     * 1. 优化找塔逻辑：先筛选屏幕中央较近目标，如中央无塔再筛选偏下方横向偏中心的塔
     * 2. 找塔识别到目标后实时监听激光测距，确定目标后飞向塔。
     * 3. 塔上方角度调整时实时监听离塔距离。
     *
     * @param results
     * @param width
     */
    private void rotateAircraftHeadToTower(List<Result> results, int width) {
        if (!isHeadPointToTower && AiriaFlightController.isGimbalDown()) {
            Log.i(TAG, getCurrentStagePrefix() + " 云台朝下，跳过 ");
            isHeadPointToTower = true;
        }
        if (!isHeadPointToTower) {
            stagePrefix = "转动机头朝塔阶段";
            if (results == null || results.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
                hover();
                if (startFlyToTowerTime == 0L) {
                    startFlyToTowerTime = System.currentTimeMillis();
                }
                if (startFlyToTowerTime > 0 && System.currentTimeMillis() - startFlyToTowerTime < 5000) {
                    setControlSpeed(0.0, 1.2, 0.0, 0.0);
                } else {
                    JiJianNavHandler.getInstance().callForHelp(MaicroVoice.lead_to_the_tower, "无法确定杆塔位置，请手动短按屏幕上的目标塔头协助");
                }
            } else {
                Result closedTowerHeadResult = null;
                for (Result result : results) {
                    if ((result.label == 6 || result.label == 9 || result.label == 11)) {
                        if (result.isTargetRectCrossCenterXOfView(width)) {
                            if (closedTowerHeadResult == null) {
                                closedTowerHeadResult = result;
                            } else {
                                if (closedTowerHeadResult.isTargetRectCrossCenterXOfView(width)) {
                                    if (result.getWidth() > closedTowerHeadResult.getWidth()) {
                                        closedTowerHeadResult = result;
                                    }
                                } else {
                                    closedTowerHeadResult = result;
                                }
                            }
                        } else {
                            if (closedTowerHeadResult == null) {
                                if (Math.abs(result.getCenterX() - width / 2f) < 100) {
                                    closedTowerHeadResult = result;
                                }
                            } else {
                                if (!closedTowerHeadResult.isTargetRectCrossCenterXOfView(width)) {
                                    if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                                        closedTowerHeadResult = result;
                                    }
                                }
                            }
                        }
                    }
                }
                updateLaserDistance();
                if (closedTowerHeadResult == null) {
                    int resultSize = 0;
                    Result fixResult = null;
                    for (Result result : results) {
                        if (result.label == 9) {
                            resultSize++;
                            fixResult = result;
                        }
                    }
                    if (resultSize == 1) {
                        closedTowerHeadResult = fixResult;
                    }
                }
                if (closedTowerHeadResult == null) {
                    Log.i(TAG, stagePrefix + " 未识别到塔头");
                    hover();
                    if (startFlyToTowerTime > 0 && System.currentTimeMillis() - startFlyToTowerTime < 5000) {
                        setControlSpeed(0.0, 1.2, 0.0, 0.0);
                    } else {
                        JiJianNavHandler.getInstance().callForHelp(MaicroVoice.lead_to_the_tower, "无法确定杆塔位置，请手动短按屏幕上的目标塔头协助");
                    }
                    AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                    return;
                } else {
                    Log.i(TAG, stagePrefix + " 识别结果" + closedTowerHeadResult);
                    double angleDist = (closedTowerHeadResult.getCenterX() - width / 2f);
                    double angleSpeed = angleDist / width * 74;
                    if (Math.abs(angleDist) > 20) {
                        setControlSpeed(0.0, 0.0, angleSpeed, 0.0);
                    } else {
                        Log.i(TAG, stagePrefix + " 结束");
                        hover();
                        startFlyToTowerTime = 0;
                        isHeadPointToTower = true;
                    }
                }
            }
        }
    }

    private void flyToTower(List<Result> results, int width, int height) throws InterruptedException {
        if (!isHeadPointToTower) {
            return;
        }
        if (!isNearTowerOK && AiriaFlightController.isGimbalDown()) {
            Log.i(TAG, stagePrefix + " 云台朝下，跳过 ");
            isNearTowerOK = true;
        }
        if (!isNearTowerOK) {
            stagePrefix = "飞向塔阶段";
            if (!isFlyToTowerByLaser) {
                closeToTowerByLaser();
                isFlyToTowerByLaser = true;
                return;
            }
            if (startFlyToTowerTime == 0L) {
                startFlyToTowerTime = System.currentTimeMillis();
            }
            double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            if (results == null || results.isEmpty()) {
                if (lastDetectTime == 0L && startFlyToTowerTime > 0 && System.currentTimeMillis() - startFlyToTowerTime < 5000) {
                    Log.i(TAG, stagePrefix + " 未识别到，且刚飞塔，尝试往前飞 ");
                    setControlSpeed(0.0, 1.2, 0.0, 0.0);
                } else {
                    Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
                    long lostTime = System.currentTimeMillis() - lastDetectTime;
                    if (lastDetectTime > 0 && lostTime > 500L) {
                        if (isTowerTopFound) {
                            if (lostTime < 1000L) {
                                setControlSpeed(0.0, 0.7, 0.0, 0.0);
                                Log.i(TAG, stagePrefix + "超过500ms未识别到，目标丢失，慢速前行");
                                if (currentGimbalPitch > -87) {
                                    AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                                }
                            } else if (2000 < lostTime && lostTime < 20_000) {
                                Log.i(TAG, stagePrefix + "1000ms未识别到，目标丢失，尝试下打云台。上升找塔");
                                setControlSpeed(0.0, 0.0, 0.0, 2.0);
                                AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                            } else {
                                hover();
                            }
                        } else {
                            if (lostTime < 1500L || startFlyToTowerTime > 0 && System.currentTimeMillis() - startFlyToTowerTime < 6000) {
                                Log.i(TAG, stagePrefix + "超过500ms未识别到，目标丢失，慢速前行");
                                setControlSpeed(0.0, 0.7, 0.0, 0.0);
                            } else if (1500 < lostTime && lostTime < 20_000) {
                                Log.i(TAG, stagePrefix + "超过1500ms未识别到，目标丢失，尝试稍微下打云台.慢速前进");
                                if (currentGimbalPitch > -87) {
                                    AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                                }
                                hover();
                            } else {
                                hover();
                            }
                        }
                    }
                }
            } else {
                lastDetectTime = System.currentTimeMillis();
                boolean haveTowerTop = false;
                Result closedTowerHeadResult = null;
                for (Result result : results) {
                    if (result.label == 6 || result.label == 9 || result.label == 11) {
                        if (result.isTargetRectCrossCenterXOfView(width)) {
                            if (closedTowerHeadResult == null) {
                                closedTowerHeadResult = result;
                            } else {
                                if (closedTowerHeadResult.isTargetRectCrossCenterXOfView(width)) {
                                    if (result.getWidth() > closedTowerHeadResult.getWidth()) {
                                        closedTowerHeadResult = result;
                                    }
                                } else {
                                    closedTowerHeadResult = result;
                                }
                            }
                        } else {
                            if (closedTowerHeadResult == null) {
                                if (Math.abs(result.getCenterX() - width / 2f) < 100) {
                                    closedTowerHeadResult = result;
                                }
                            } else {
                                if (!closedTowerHeadResult.isTargetRectCrossCenterXOfView(width)) {
                                    if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                                        closedTowerHeadResult = result;
                                    }
                                }
                            }
                        }
                        if (closedTowerHeadResult != null) {
                            if (result.label == 11) {
                                haveTowerTop = true;
                                if (result.score > 0.4) {
                                    isTowerTopFound = true;
                                }
                            }
                        }
                    }
                }
                if (closedTowerHeadResult == null) {
                    int resultSize = 0;
                    Result fixResult = null;
                    for (Result result : results) {
                        if (result.label == 9) {
                            resultSize++;
                            fixResult = result;
                        }
                    }
                    if (resultSize == 1) {
                        closedTowerHeadResult = fixResult;
                    }
                }
                if (closedTowerHeadResult == null) {
                    Log.i(TAG, stagePrefix + "未识别到塔头塔顶");
                    hover();
                    return;
                }
                Log.i(TAG, stagePrefix + " 当前云台俯仰角度 " + currentGimbalPitch +
                        "，识别到了塔头" + closedTowerHeadResult
                        + (haveTowerTop ? "，识别到了塔顶中心" : "，未识别到塔顶中心"));
                int angleToCenterY = 0;
                double angleSpeedToCenterX = 0;
                double centerOffsetY = (double) height / 2 - closedTowerHeadResult.getCenterY();
                double angleDist = (closedTowerHeadResult.getCenterX() - (double) width / 2);
                if (centerOffsetY < -20) {
                    angleToCenterY = (int) (centerOffsetY / 720f * pitchAngleW);
                }
                if (Math.abs(angleDist) > 30) {
                    angleSpeedToCenterX = angleDist / width * yawAngleW;
                }

                AiriaFlightController.rotateGimbalPitchToFindTower(angleToCenterY);
                if (haveTowerTop) {
                    double sf = 0;
                    if (currentGimbalPitch > -45) {
                        sf = 5;
                    } else if (currentGimbalPitch > -70) {
                        sf = 3.5;
                    } else if (currentGimbalPitch > -85) {
                        sf = 1.5;
                    } else {
                        hover();
                        Log.i(TAG, stagePrefix + " 结束");
                        JiJianNavHandler.getInstance().callForAttention(MaicroVoice.fly_to_tower_top_center);
                        isNearTowerOK = true;
                    }
                    if (!isNearTowerOK) {
                        setControlSpeed(0.0, sf, angleSpeedToCenterX, 0.0);
                    }
                } else {
                    double sf = 2;
                    if (currentGimbalPitch > -30) {
                        sf = 7;
                    } else if (currentGimbalPitch > -45) {
                        sf = 6;
                    } else if (currentGimbalPitch > -75) {
                        sf = 4;
                    }
                    setControlSpeed(0.0, sf, angleSpeedToCenterX, 0.0);
                }
            }
        }
    }


    /**
     * 根据激光测距往目标塔飞行，由于飞机在塔上方一定高度，所以距离-30为飞行距离
     *
     * @throws InterruptedException
     */
    private void closeToTowerByLaser() throws InterruptedException {
        ToastUtils.setResultToToast(String.format(Locale.CHINA, "当前距离目标塔%.2f米", currentLaserDistance));
        Log.i(TAG, stagePrefix + "currentLaserDistance :" + currentLaserDistance);
        if (currentLaserDistance > 40) {
            jiJianNavHandler.handleClearTrackingView();
            AiriaRcButtonController.gimbalDown();
            moveForwardByVelocity(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude, currentLaserDistance - 30, 1, (long) (System.currentTimeMillis() + (currentLaserDistance * 45000L)), false);
            rotateGimbalPitch(-80f, 1000);
        }
    }

    private void flyDownToLowerHeight(List<Result> detectResults, int width, int height) {
        if (!isNearTowerOK) {
            return;
        }
        if (isHeightEnoughForDetect) {
            return;
        }
        stagePrefix = "下降到适合识别的高度阶段";
        if (flyDownToLowerHeightStageStartTime == 0) {
            JiJianNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
            flyDownToLowerHeightStageStartTime = System.currentTimeMillis();
            JiJianNavHandler.getInstance().callForAttention(MaicroVoice.notify_short_fly_down);
        }
        Result closedTowerHeadResult = null;
        if (detectResults != null && !detectResults.isEmpty()) {
            for (Result result : detectResults) {
                if (result.label == 11) {
                    if (closedTowerHeadResult == null) {
                        closedTowerHeadResult = result;
                    } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                        closedTowerHeadResult = result;
                    }
                }
            }
        }
        if (manualTargetRectData != null && manualTargetRectData.endTime > System.currentTimeMillis()) {
            boolean needAdd = false;
            if (closedTowerHeadResult == null) {
                closedTowerHeadResult = new Result();
                needAdd = true;
            }
            closedTowerHeadResult.score = 0.9f;
            closedTowerHeadResult.label = 6;
            closedTowerHeadResult.isManualSet = true;
            closedTowerHeadResult.x1 = (int) (manualTargetRectData.sxp * width);
            closedTowerHeadResult.y1 = (int) (manualTargetRectData.syp * height);
            closedTowerHeadResult.x2 = (int) (manualTargetRectData.exp * width);
            closedTowerHeadResult.y2 = (int) (manualTargetRectData.eyp * height);
            if (needAdd && detectResults != null) {
                detectResults.add(closedTowerHeadResult);
            }
            manualTargetRectData.endTime = 0;
        }
        if (closedTowerHeadResult == null) {
            Log.i(TAG, stagePrefix + " 未识别到塔头");
            hover();
            if ((lastDetectTime == 0 && System.currentTimeMillis() - flyDownToLowerHeightStageStartTime > TIME_FOR_NOTIFY_HELP) || System.currentTimeMillis() - lastDetectTime > TIME_FOR_NOTIFY_HELP) {
                JiJianNavHandler.getInstance().callForHelp(MaicroVoice.help_rect_tower_head, "未识别到塔头，请手动协助从塔顶中心拉框来框选出塔头");
            }
            return;
        }
        lastDetectTime = System.currentTimeMillis();
        float maxScale = Math.max(closedTowerHeadResult.getWidth() / width,
                closedTowerHeadResult.getHeight() / height);
        if (maxScale < 0.22) {
            setControlSpeed(0, 0, 0, -0.5f);
        } else {
            hover();
            isHeightEnoughForDetect = true;
        }
    }

    private void rotateHeadToTowerNoseDirection(List<Result> results, int width, int height) throws InterruptedException {
        if (!isHeightEnoughForDetect) {
            return;
        }
        if (headOK) {
            return;
        }
        if (rotateHeadTime == 0) {
            JiJianNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
            rotateHeadTime = System.currentTimeMillis();
        }
        if (!isTowerTopGimbalPitchSet) {
            AiriaRcButtonController.gimbalDown();
            Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
            isTowerTopGimbalPitchSet = true;
            sleep(1500, stagePrefix + " 等待云台gimbalDown到位");
            return;
        }
        stagePrefix = "塔上方角度调整阶段";
        jiJianNavSetting.setDetectFlag(6);
        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
            hover();
        } else {
            boolean isValid = false;
            Result result_top_center = null;
            Result result_top = null;
            Result result_top_arrow = null;
            for (Result result : results) {
                if (result.label == 11 || result.label == 21) {
                    isValid = true;
                    if (result.label == 11) {
                        if (result_top == null || result_top.score < result.score) {
                            result_top = result;
                        }
                    } else {
                        if ((result_top_center == null || result_top_center.score < result.score)
                                && result.isValid() && result.isCenterCloseTo(result_top)) {
                            result_top_center = result;
                        }
                    }
                }
                if (result.label == 1101) {
                    if (Math.abs(result.slopArrow.startX - 480) < 50
                            && (result_top_arrow == null || result_top_arrow.score < result.score)) {
                        result_top_arrow = result;
                    }
                }
            }
            if (isValid) {
                if (result_top != null) {
                    Log.i(TAG, stagePrefix + " update top Result " + result_top);
                } else {
                    Log.i(TAG, stagePrefix + " no top Result ,wait");
                    hover();
                    return;
                }
                if (result_top_center != null) {
                    Log.i(TAG, stagePrefix + " update top center Result " + result_top_center);
                }
                updateLaserDistance();

                if (result_top.isTowerTop() && result_top_arrow != null) {
                    double fixedDirection = getDirectionFromSlopAngle(ResultConvertUtil.INSTANCE.getChuiZhiChaoShangJiaoDu(result_top_arrow));

                    if (Math.abs(fixedDirection - getFixedHead()) < 2) {
                        hover();
                        Log.i(TAG, stagePrefix + " 调整机头完毕,机头角度" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                        headOK = true;
                    } else {
                        rotateAircraftHead(fixedDirection, 100_000 + System.currentTimeMillis());
                    }
                }
            }
        }
    }

    private void moveToTowerTopCenter(List<Result> results, int width, int height) throws InterruptedException {
        if (!headOK) {
            return;
        }
        if (locationOK) {
            return;
        }
        stagePrefix = "塔上方位置调整阶段";
        jiJianNavSetting.setDetectFlag(0);
        if (moveToTowerTopCenterTime == 0) {
            JiJianNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
            moveToTowerTopCenterTime = System.currentTimeMillis();
        }
        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
            hover();
        } else {
            boolean isValid = false;
            Result result_top_center = null;
            Result result_top = null;
            for (Result result : results) {
                if (result.label == 11 || result.label == 21) {
                    isValid = true;
                    if (result.label == 11) {
                        if (result_top == null || result_top.score < result.score) {
                            result_top = result;
                        }
                    } else {
                        if ((result_top_center == null || result_top_center.score < result.score)
                                && result.isValid() && result.isCenterCloseTo(result_top)) {
                            result_top_center = result;
                        }
                    }
                }
            }
            if (isValid) {
                if (result_top != null) {
                    Log.i(TAG, stagePrefix + " update top Rect " + result_top);
                }
                if (result_top_center != null) {
                    Log.i(TAG, stagePrefix + " update top center Distance " + result_top_center);
                }
                float wp = 2.364f;
                float wh = 1.576f;
                if (width == 960 && height == 720) {
                    wp = 2.101f;
                    wh = 1.576f;
                } else if (width == 1280 && height == 720) {
                    wp = 2.364f;
                    wh = 1.33f;
                }
                if (result_top != null) {
                    updateLaserDistance();
                    if (!locationOK) {
                        double xD = result_top.getCenterX() - width / 2f;
                        double yD = height / 2f - result_top.getCenterY();
                        if (Math.abs(xD) < radiusTolerance && Math.abs(yD) < radiusTolerance) {
                            if (Math.max(result_top.getWidth(), result_top.getHeight()) < 260) { //根据湖南实际情况：塔顶宽度为260已经下降到合适高度了
                                Log.i(TAG, stagePrefix + " 附加高度调整");
                                setControlSpeed(0.0, 0.0, 0.0, -1);
                            } else {
                                locationOK = true;
                                Log.i(TAG, stagePrefix + "塔顶中心位置已到达");
                                hover();
                                if (result_top_center != null) {
                                    currentLineTowerTaskData.setTowerTopCenterResult(result_top_center);
                                } else {
                                    currentLineTowerTaskData.setTowerTopCenterResult(result_top);
                                }
                                AiriaDroneStatus tmp = AiriaDroneStatus.getCopyDroneStatus();
                                tmp.aircraftYaw = getFixedHead();
                                currentLineTowerTaskData.setCurrentTowerDroneLocation(tmp);
                                Log.i(TAG, stagePrefix + " updateJGTDistance towerDroneLocationAndDirection : " + currentLineTowerTaskData.getCurrentTowerDroneLocation());
                                AiriaCamera.Companion.forceRotateGimbal(-90);
                                done();
                            }

                        } else {
                            float upwardVelocity = 0f;
                            if (Math.max(result_top.getWidth(), result_top.getHeight()) < 260) {
                                upwardVelocity = -1f;
                                Log.i(TAG, stagePrefix + " 附加高度调整");
                            }
                            Log.i(TAG, stagePrefix + " 位置调整");
                            setControlSpeed((xD / width * wp * 8), (yD / height * wh * 8), 0.0, upwardVelocity);
                        }
                    }
                } else {
                    hover();
                }
            } else {
                Log.i(TAG, stagePrefix + " 未识别到塔顶和中心，刹住");
                hover();
            }
        }
    }


    @Override
    public void makeAiDetectReady() throws InterruptedException {
        JiJianNavHandler.getInstance().callForAttention(MaicroVoice.notify_flying_to_tower);
        AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (!AiProvider.getINSTANCE().isInited()) {
            onError(AiProvider.ModelType.Shu_Dian_AI_Rectify + "初始化失败");
            return;
        }
        AiriaRcButtonController.gimbalYawCenter();
        sleep(2000, stagePrefix + " 云台回中调整异常");
        if (!AiriaFlightController.isGimbalDown()) {
            rotateGimbalPitch(-20f, 1000);
            Log.i(TAG, stagePrefix + "起始位置云台打到-20");
        } else {
            //人为参与控制的初始阶段
            Log.i(TAG, stagePrefix + "起始位置云台朝下,无需打云台");
        }
    }

    @Override
    public void checkParams() {
        if (radiusTolerance < 20) {
            Log.i(TAG, "修正塔顶中心的容忍度为" + radiusTolerance);
            radiusTolerance = 20;
        }
    }

    @Override
    public String stageDescription() {
        return "飞往杆塔阶段";
    }

    @Override
    public ManualHelpType getManualType() {
        if (!isNearTowerOK) {
            return ManualHelpType.ManualFlyHelpStage;
        } else if (!isHeightEnoughForDetect) {
            return ManualHelpType.DrawRect;
        } else if (!headOK) {
            return ManualHelpType.DrawDirection;
        } else if (!locationOK) {
            return ManualHelpType.DrawRect;
        }
        return ManualHelpType.NONE;
    }


}
