package com.fczw.aipatrol.autopilot.shudian.kuaixun.stage;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualHelpStickMoveData;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunNavHandler;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerSideShootStrategy;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import cn.maicro.util.ResultConvertUtil;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.v5.common.utils.GpsUtils;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

public class KuaiXunFlyToTowerStage extends KuaiXunBaseNavStage {

    private boolean isHeadPointToTower = false;
    private boolean isHeadPointToNextTower = false;
    private boolean isNearTowerOK = false;
    private boolean isTowerTopFound = false;
    private boolean isHeightEnoughForDetect = false;
    private boolean isTowerShotStrategyOK = false;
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
    private boolean isflyDownGimbalPitchSet = false;
    private double nextTowerDirectionAngle = -200;
    private long flyDownToLowerHeightStageStartTime = 0;
    private final int TIME_FOR_NOTIFY_HELP = 3000;

    /**
     * 塔宽小于多少放大焦距
     */
    private int minTowerWidthWhenNeedZoomIn;
    /**
     * 塔宽大于多少缩小焦距
     */
    private int maxTowerWidthWhenNeedZoomOut;
    private boolean needConfirmTowerInfo;

    private boolean allowZoomIn = true, allowZoomOut = true;
    private double lastCameraFocalLengthChangeTime = 0;

    /**
     * @param needed_labels
     * @param kuaiXunNavSetting
     * @param towerTopCenterRadiusTolerance 塔顶识别框中心与画面中心的像素偏差容忍度，建议大于20
     * @param lineTowerTaskData
     */
    public KuaiXunFlyToTowerStage(int[] needed_labels, KuaiXunNavSetting kuaiXunNavSetting,
                                  double towerTopCenterRadiusTolerance, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, kuaiXunNavSetting);
        this.radiusTolerance = towerTopCenterRadiusTolerance;
        this.currentLineTowerTaskData = lineTowerTaskData;
        this.yawAngleW = kuaiXunNavSetting.getYawAngleW();
        this.pitchAngleW = kuaiXunNavSetting.getPitchAngleW();
        this.minTowerWidthWhenNeedZoomIn = kuaiXunNavSetting.getMinTowerWidthWhenNeedZoomIn();
        this.maxTowerWidthWhenNeedZoomOut = kuaiXunNavSetting.getMaxTowerWidthWhenNeedZoomOut();
        this.needConfirmTowerInfo = kuaiXunNavSetting.isNeedConfirmTowerInfo();
        Log.i(TAG, "minTowerWidth=" + minTowerWidthWhenNeedZoomIn + ",maxTowerWidth=" + maxTowerWidthWhenNeedZoomOut + ",needConfirmTowerInfo=" + needConfirmTowerInfo);
    }

    @Override
    public void enter() throws InterruptedException {
        stagePrefix = stageDescription();
        nextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
        Log.d(TAG, stagePrefix + " before nextTowerDirectionAngle " + nextTowerDirectionAngle);
        super.enter();
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        KuaiXunNavHandler.getInstance().autoPilotUxUpdateLineName(currentLineTowerTaskData.getLineName());
        KuaiXunNavHandler.getInstance().autoPilotUxUpdateTowerName(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
        KuaiXunNavHandler.getInstance().autoPilotUxUpdateTowerShoot("0/7");
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
        if (currentLineTowerTaskData.isWayPointFlyToTower()) {
            KuaiXunTowerSideShootStrategy strategy = KuaiXunTowerSideShootStrategy.buildDef();
            strategy.towerType = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerType();
            kuaiXunNavHandler.setCurrentTowerSideShootStrategy(strategy);
            double targetLat = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerLat());
            double targetLon = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerLon());
            double targetRelateAlt = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top();
            //计算面向下一基塔的机头朝向
            if (nextTowerDirectionAngle < -199 || currentLineTowerTaskData.getCurrentTowerIndex() == 0) {
                int currentIndex = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getIndex();
                if (currentLineTowerTaskData.getParamLineTowerDataList().size() == 1) {
                    if (currentIndex == LineParamData.getInstance().getLineTowerDataList().size() - 1) {
                        double preTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLat());
                        double preTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLon());
                        double preTowerDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
                        Log.d(TAG, stagePrefix + " preTowerDirectionAngle " + preTowerDirectionAngle);
                        nextTowerDirectionAngle = preTowerDirectionAngle >= 0 ? preTowerDirectionAngle - 180 : preTowerDirectionAngle + 180;
                        Log.d(TAG, stagePrefix + " set nextTowerDirectionAngle " + nextTowerDirectionAngle);
                    } else {
                        double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLat());
                        double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLon());
                        nextTowerDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                        Log.d(TAG, stagePrefix + " set nextTowerDirectionAngle " + nextTowerDirectionAngle);
                    }
                } else {
                    int nextIndex = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex() + 1).getIndex();
                    double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex).getTowerLat());
                    double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex).getTowerLon());
                    if (nextIndex > currentIndex) {
                        nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLat());
                        nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLon());
                    }
                    if (nextIndex < currentIndex) {
                        nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLat());
                        nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLon());
                    }
                    nextTowerDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                    Log.d(TAG, stagePrefix + " set nextTowerDirectionAngle " + nextTowerDirectionAngle);
                }
            }
            if (currentLineTowerTaskData.getCurrentTowerIndex() > 0) {
//                rotateAircraftHead(nextTowerDirectionAngle, 10_0000 + System.currentTimeMillis());
            } else {
                double angleToTower = WayPointKit.getA(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude, targetLat, targetLon);
                Log.i(TAG, stagePrefix + " 首塔转动机头到：" + angleToTower);
                rotateAircraftHead(angleToTower, 100_000 + System.currentTimeMillis());
            }
            //飞向杆塔
            Log.i(TAG, stagePrefix + " 飞向杆塔,当前机头：" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
            try {
                String result;
                AiProvider.isSpeedControlWorked = false;
                if (currentLineTowerTaskData.getCurrentTowerIndex() > 0) {
                    result = moveToTargetPointByWp(
                            targetLat,
                            targetLon,
                            targetRelateAlt, AiriaDroneStatus.getDroneStatus().aircraftYaw,
                            -90, 15, kuaiXunNavSetting.getCurrentSafeRelativeAlt(), true, true, -1, true);

                } else {
                    if (GpsUtils.distance(
                            AiriaDroneStatus.getDroneStatus().latitude,
                            AiriaDroneStatus.getDroneStatus().longitude,
                            targetLat,
                            targetLon) < 1) {
                        Log.i(TAG, stagePrefix + " 飞向杆塔,小于1米，当前就在塔上方");
                        result = null;
                    } else {
                        result = flyToTargetTowerByWp(
                                15,
                                kuaiXunNavSetting.getCurrentSafeRelativeAlt(),
                                currentLineTowerTaskData.getParamLineTowerDataList(),
                                currentLineTowerTaskData.getNearestTowerIndex(),
                                currentLineTowerTaskData.getCurrentTowerIndex(), nextTowerDirectionAngle,
                                -90, true, true);
                    }
                }
                if (result != null) {
                    onError(result);
                    return;
                } else {
                    AiProvider.isSpeedControlWorked = true;
                    rotateAircraftHead(nextTowerDirectionAngle, 100_000 + System.currentTimeMillis());
                    if (kuaiXunNavSetting.getInspectMode() == 2) {
                        done();
                        return;
                    }
                    KuaiXunNavHandler.getInstance().handleTowerInfoFixed(kuaiXunNavHandler.getCurrentTowerSideShootStrategy());
                }
            } catch (InterruptedException e) {
                onError("航点飞行被中断");
            }
        }
        //创建一个list用于收集AI导航点位，这个可以和后续点位做对比
        currentLineTowerTaskData.getCurrentTowerAIPoints().clear();
        if (isOnlyShootTowerTop()) {
            shootTowerTopAndGoToNext();
        }
        checkSpeedControl();
        AiProvider.isSpeedControlWorked = true;
    }

    public void shootTowerTopAndGoToNext() throws InterruptedException {
        Log.i(TAG, "shootTowerTopAndGoToNext");
        stagePrefix = "拍摄塔顶";
        if (!AiriaFlightController.isGimbalDown()) {
            rotateGimbalPitch(-90f);
            sleep(500, stagePrefix + currentLineTowerTaskData.getTower_no() + " 航线飞到塔顶云台调整等待被中断");
            Log.i(TAG, stagePrefix + " 航线飞到塔顶云台调整，丢弃前一帧 ");
        }
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        PointSimpleData pointSimpleData = getCurrentPointSimpleData("塔顶", true);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
        if (Math.abs(kuaiXunNavSetting.getCurrentSafeRelativeAlt() - AiriaDroneStatus.getDroneStatus().relativeAlt) > 1.5) {
            Log.i(TAG, stagePrefix + " 修改安全高度" + kuaiXunNavSetting.getCurrentSafeRelativeAlt() + " -> " + AiriaDroneStatus.getDroneStatus().relativeAlt);
            kuaiXunNavSetting.setCurrentSafeRelativeAlt((float) AiriaDroneStatus.getDroneStatus().relativeAlt);
        }
        done();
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
            Log.i(TAG, stagePrefix + " 辅助拨杆" + manualHelpStickMoveData);
            setControlSpeed(
                    manualHelpStickMoveData.getRightData(),
                    manualHelpStickMoveData.getFrontData(),
                    manualHelpStickMoveData.getHeadCLockWiseData(),
                    manualHelpStickMoveData.getUpData()
            );
        } else {
            if (manualTargetPointData != null && manualTargetPointData.xp < 0 &&
                    manualTargetPointData.endTime > System.currentTimeMillis()) {
                if (manualTargetPointData.yp > 0) {
                    setControlSpeed(0, 0, 0, 2);
                } else {
                    setControlSpeed(0, 0, 0, -1);
                }
                return;
            }
            hover();
            if (detectCostTime >= 400) {
                AiriaFlightController.setSpeedLevel(kp * 400f / detectCostTime);
            } else {
                AiriaFlightController.setSpeedLevel(kp);
            }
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
                Log.i(TAG, stagePrefix + " 添加手动辅助识别结果" + result);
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
            if (currentLineTowerTaskData.isWayPointFlyToTower()) {
                if (!isNearTowerOK) {
                    rotateAircraftHead(nextTowerDirectionAngle, 100_000 + System.currentTimeMillis());
                    if (!AiriaFlightController.isGimbalDown()) {
                        rotateGimbalPitch(-90f);
                        sleep(500, stagePrefix + currentLineTowerTaskData.getTower_no() + " 航线飞到塔顶云台调整等待被中断");
                        Log.i(TAG, stagePrefix + " 航线飞到塔顶云台调整，丢弃前一帧 ");
                        isNearTowerOK = true;
                        return;
                    }
                    isNearTowerOK = true;
                    return;
                }
            } else {
                if (nextTowerDirectionAngle > -199) {
                    findNextTower(detectResults, width, height);
                } else {
                    rotateAircraftHeadToTower(detectResults, width);
                }
                flyToTower(detectResults, width, height);
            }
            flyDownToLowerHeight(detectResults, width, height);
            rotateHeadToTowerNoseDirection(detectResults, width, height);
            moveToTowerTopCenter(detectResults, width, height);
        }
    }

    public void changeFocalLengthToFindTower(double stepRatios, boolean zoomIn, int waitTime) {
        if (lastCameraFocalLengthChangeTime == 0 || System.currentTimeMillis() - lastCameraFocalLengthChangeTime > waitTime) {
            if (zoomIn && allowZoomIn) {
                if (AiriaCamera.Companion.getZoomRatio() > 25) {
                    allowZoomIn = false;
                    ToastUtils.setResultToToast("已经放大到很大倍数了，建议手动协助靠近目标塔");
                    return;
                }
                if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.WIDE_CAMERA) {
                    AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.ZOOM_CAMERA);
                    AiriaCamera.Companion.resetZoom(2);
                } else {
                    AiriaCamera.Companion.zoomInSync(stepRatios);
                }
                allowZoomOut = true;
                lastCameraFocalLengthChangeTime = System.currentTimeMillis();
            } else if (!zoomIn && allowZoomOut) {
                if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                    if (AiriaCamera.Companion.getZoomRatio() - 2.0 < 0.5) {
                        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
                        allowZoomOut = false;
                        allowZoomIn = true;
                    } else {
                        AiriaCamera.Companion.zoomOutSync(stepRatios);
                    }
                    lastCameraFocalLengthChangeTime = System.currentTimeMillis();
                }
            }
        }
    }

    private void findNextTower(List<Result> results, int width, int height) {
        if (isHeadPointToNextTower) {
            return;
        }
        stagePrefix = stageDescription() + "变焦找寻下一基塔阶段";
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("找寻下一基塔");
        hover();
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        Log.i(TAG, "findNextTower currentGimbalPitch:" + currentGimbalPitch);
        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到结果，调焦 ");
            changeFocalLengthToFindTower(2.0, true, 1000);
        } else {
            Result closedTowerHeadResult = null;
            Result closedTowerPanoramaResult = null;
            for (Result result : results) {
                if (result.label == 6) {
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
                            if (Math.abs(result.getCenterX() - width / 2f) < 220) {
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
                if (result.label == 9) {
                    if (result.isTargetRectCrossCenterXOfView(width)) {
                        if (closedTowerPanoramaResult == null) {
                            closedTowerPanoramaResult = result;
                        } else {
                            if (closedTowerPanoramaResult.isTargetRectCrossCenterXOfView(width)) {
                                if (result.getWidth() > closedTowerPanoramaResult.getWidth()) {
                                    closedTowerPanoramaResult = result;
                                }
                            } else {
                                closedTowerPanoramaResult = result;
                            }
                        }
                    } else {
                        if (closedTowerPanoramaResult == null) {
                            if (Math.abs(result.getCenterX() - width / 2f) < 220) {
                                closedTowerPanoramaResult = result;
                            }
                        } else {
                            if (!closedTowerPanoramaResult.isTargetRectCrossCenterXOfView(width)) {
                                if (result.notOnEdgeAndCloserToBottomThan(closedTowerPanoramaResult, width)) {
                                    closedTowerPanoramaResult = result;
                                }
                            }
                        }
                    }
                }
            }
            if (closedTowerHeadResult == null) {
                if (closedTowerPanoramaResult != null) {
                    Log.i(TAG, stagePrefix + " 识别塔全貌结果" + closedTowerPanoramaResult);
                    int angleToCenterY = 0;
                    double angleSpeedToCenterX = 0;
                    //塔全貌使用偏上位置纠偏
                    double centerOffsetY = height / 2.0 - (closedTowerPanoramaResult.y1 + closedTowerPanoramaResult.getCenterY()) / 2.0;
                    double centerOffsetX = closedTowerPanoramaResult.getCenterX() - width / 2.0;
                    Log.i(TAG, stagePrefix + " closedTowerPanoramaResult centerOffsetY :" + centerOffsetY + ";centerOffsetX:" + centerOffsetX);
                    if (Math.abs(centerOffsetY) > 10) {
                        if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                            angleToCenterY = (int) (centerOffsetY / 720f * (pitchAngleW / (AiriaCamera.Companion.getZoomRatio())));
                        } else {
                            angleToCenterY = (int) (centerOffsetY / 720f * pitchAngleW);
                        }
                    }
                    if (Math.abs(centerOffsetX) > 10) {
                        if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                            angleSpeedToCenterX = centerOffsetX / width * (yawAngleW / (AiriaCamera.Companion.getZoomRatio() + 1));
                        } else {
                            angleSpeedToCenterX = centerOffsetX / width * yawAngleW;
                        }
                    }
                    Log.i(TAG, stagePrefix + " angleToCenterY :" + angleToCenterY + ";angleSpeedToCenterX:" + angleSpeedToCenterX);
                    AiriaCamera.rotateGimbalSync((float) angleToCenterY, 0f, true);
                    setControlSpeed(0.0, 0.0, angleSpeedToCenterX, 0.0);
                    if (closedTowerPanoramaResult.getWidth() < minTowerWidthWhenNeedZoomIn) {
                        changeFocalLengthToFindTower(1.0, true, 1000);
                    } else {
                        isHeadPointToNextTower = true;
                    }
                } else {
                    Log.i(TAG, stagePrefix + " 目标塔头塔全貌未识别到,调焦 ");
                    changeFocalLengthToFindTower(1.0, true, 1000);
                }
            } else {
                Log.i(TAG, stagePrefix + " 识别塔头结果" + closedTowerHeadResult);
                int angleToCenterY = 0;
                double angleSpeedToCenterX = 0;
                double centerOffsetY = (double) height / 2 - closedTowerHeadResult.getCenterY();
                double centerOffsetX = (closedTowerHeadResult.getCenterX() - (double) width / 2);
                Log.i(TAG, stagePrefix + " centerOffsetY :" + centerOffsetY + ";centerOffsetX:" + centerOffsetX);
                if (Math.abs(centerOffsetY) > 10) {
                    if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                        angleToCenterY = (int) (centerOffsetY / 720f * (pitchAngleW / (AiriaCamera.Companion.getZoomRatio())));
                    } else {
                        angleToCenterY = (int) (centerOffsetY / 720f * pitchAngleW);
                    }
                }
                if (Math.abs(centerOffsetX) > 10) {
                    if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                        angleSpeedToCenterX = centerOffsetX / width * (yawAngleW / (AiriaCamera.Companion.getZoomRatio() + 1));
                    } else {
                        angleSpeedToCenterX = centerOffsetX / width * yawAngleW;
                    }
                }
                Log.i(TAG, stagePrefix + " angleToCenterY :" + angleToCenterY + ";angleSpeedToCenterX:" + angleSpeedToCenterX);
                AiriaCamera.rotateGimbalSync((float) angleToCenterY, 0f, true);
//                rotateAircraftHead(angleSpeedToCenterX + AiriaDroneStatus.getDroneStatus().aircraftYaw, 30_000 + System.currentTimeMillis());
                setControlSpeed(0.0, 0.0, angleSpeedToCenterX, 0.0);
                if (closedTowerHeadResult.getWidth() < minTowerWidthWhenNeedZoomIn) {
                    changeFocalLengthToFindTower(1.0, true, 1000);
                } else {
                    isHeadPointToNextTower = true;
                }
            }
        }
    }

    private void rotateAircraftHeadToTower(List<Result> results, int width) {
        stagePrefix = stageDescription() + " 转动机头朝塔阶段";
        if (!isHeadPointToTower && AiriaFlightController.isGimbalDown()) {
            Log.i(TAG, getCurrentStagePrefix() + " 云台朝下，跳过 ");
            isHeadPointToTower = true;
        }
        if (!isHeadPointToTower) {
            KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("转动机头朝塔");
            if (results == null || results.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
                hover();
                if (startFlyToTowerTime == 0L) {
                    startFlyToTowerTime = System.currentTimeMillis();
                }
                if (startFlyToTowerTime > 0 && System.currentTimeMillis() - startFlyToTowerTime < 5000) {
                    setControlSpeed(0.0, 1.2, 0.0, 0.0);
                } else {
                    KuaiXunNavHandler.getInstance().callForHelp(MaicroVoice.lead_to_the_tower, "无法确定杆塔位置，请手动短按屏幕上的目标塔头协助");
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
                        KuaiXunNavHandler.getInstance().callForHelp(MaicroVoice.lead_to_the_tower,
                                "无法确定杆塔位置，请手动短按屏幕上的目标塔头协助");
                    }
                    AiriaFlightController.rotateGimbalPitchToFindTower(-1);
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

    private void flyToTower(List<Result> results, int width, int height) {
        if (nextTowerDirectionAngle > -199) {
            if (!isHeadPointToNextTower) {
                return;
            }
        } else {
            if (!isHeadPointToTower) {
                return;
            }
        }
        if (!isNearTowerOK && AiriaFlightController.isGimbalDown()) {
            stagePrefix = stageDescription() + " 飞向塔";
            Log.i(TAG, stagePrefix + " 云台朝下，跳过 ");
            isNearTowerOK = true;
        }
        if (!isNearTowerOK) {
            stagePrefix = stageDescription() + " 飞向塔";
            KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("飞向塔阶段");
            if (startFlyToTowerTime == 0L) {
                startFlyToTowerTime = System.currentTimeMillis();
            }
            double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            if (results == null || results.isEmpty()) {
                if ((lastDetectTime == 0L || System.currentTimeMillis() - lastDetectTime > 1500) && System.currentTimeMillis() - startFlyToTowerTime < 5000) {
                    Log.i(TAG, stagePrefix + " 未识别到，且刚飞塔，尝试往前飞 ");
                    setControlSpeed(0.0, 1.2, 0.0, 0.0);
                } else {
                    Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
                    long lostTime = System.currentTimeMillis() - lastDetectTime;
                    if (lastDetectTime > 0 && lostTime > 500L) {
                        if (isTowerTopFound) {
                            if (lostTime < 1000L) {
                                setControlSpeed(0.0, 0.7, 0.0, 0.0);
                                Log.i(TAG, stagePrefix + " 超过500ms未识别到，目标丢失，慢速前行");
                                if (currentGimbalPitch > -87) {
                                    AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                                }
                            } else if (lostTime < 20_000) {
                                Log.i(TAG, stagePrefix + " 1000ms未识别到，目标丢失，尝试下打云台。上升找塔");
                                setControlSpeed(0.0, 0.0, 0.0, 2.0);
                                AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                            } else {
                                hover();
                                callTowerLocationHelp();
                            }
                        } else {
                            if (lostTime < 1500L || startFlyToTowerTime > 0 && System.currentTimeMillis() - startFlyToTowerTime < 6000) {
                                Log.i(TAG, stagePrefix + " 超过500ms未识别到，目标丢失，慢速前行");
                                setControlSpeed(0.0, 0.7, 0.0, 0.0);
                            } else if (1500 < lostTime && lostTime < 20_000) {
                                Log.i(TAG, stagePrefix + " 超过1500ms未识别到，目标丢失，尝试稍微下打云台.慢速前进");
                                if (currentGimbalPitch > -87) {
                                    AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                                }
                                hover();
                            } else {
                                hover();
                                callTowerLocationHelp();
                            }
                        }
                    } else if (lastDetectTime == 0) {
                        callTowerLocationHelp();
                    }
                }
            } else {
                lastDetectTime = System.currentTimeMillis();
                boolean haveTowerTop = false;
                Result closedTowerHeadResult = null;
                Result closedTowerPanoramaResult = null;
                for (Result result : results) {
                    if (result.label == 6) {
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
                                if (Math.abs(result.getCenterX() - width / 2f) < 220) {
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
                    if (result.label == 9) {
                        if (result.isTargetRectCrossCenterXOfView(width)) {
                            if (closedTowerPanoramaResult == null) {
                                closedTowerPanoramaResult = result;
                            } else {
                                if (closedTowerPanoramaResult.isTargetRectCrossCenterXOfView(width)) {
                                    if (result.getWidth() > closedTowerPanoramaResult.getWidth()) {
                                        closedTowerPanoramaResult = result;
                                    }
                                } else {
                                    closedTowerPanoramaResult = result;
                                }
                            }
                        } else {
                            if (closedTowerPanoramaResult == null) {
                                if (Math.abs(result.getCenterX() - width / 2f) < 220) {
                                    closedTowerPanoramaResult = result;
                                }
                            } else {
                                if (!closedTowerPanoramaResult.isTargetRectCrossCenterXOfView(width)) {
                                    if (result.notOnEdgeAndCloserToBottomThan(closedTowerPanoramaResult, width)) {
                                        closedTowerPanoramaResult = result;
                                    }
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
                if (closedTowerHeadResult == null) {
                    closedTowerHeadResult = closedTowerPanoramaResult;
                }
                if (closedTowerHeadResult == null) {
                    Log.i(TAG, stagePrefix + " 未识别到塔头塔顶塔全貌");
                    hover();
                    return;
                }
                Log.i(TAG, stagePrefix + " 当前云台俯仰角度 " + currentGimbalPitch +
                        "，识别到了塔头" + closedTowerHeadResult
                        + (haveTowerTop ? "，识别到了塔顶中心" : "，未识别到塔顶中心"));
                int angleToCenterY = 0;
                double angleSpeedToCenterX = 0;
                double centerOffsetY = height / 2.0 - closedTowerHeadResult.getCenterY();
                if (closedTowerHeadResult.label == 9) {
                    centerOffsetY = height / 2.0 - (closedTowerHeadResult.y1 + closedTowerHeadResult.getCenterY()) / 2.0;
                }
                double centerOffsetX = (closedTowerHeadResult.getCenterX() - (double) width / 2);
                if (Math.abs(centerOffsetY) > 20) {
                    if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                        angleToCenterY = (int) (centerOffsetY / 720f * (pitchAngleW / (AiriaCamera.Companion.getZoomRatio())));
                    } else {
                        angleToCenterY = (int) (centerOffsetY / 720f * pitchAngleW);
                    }
                }
                if (Math.abs(centerOffsetX) > 20) {
                    if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                        angleSpeedToCenterX = centerOffsetX / width * (yawAngleW / (AiriaCamera.Companion.getZoomRatio() + 1));
                    } else {
                        angleSpeedToCenterX = centerOffsetX / width * yawAngleW;
                    }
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
                        KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.fly_to_tower_top_center);
                        isNearTowerOK = true;
                    }
                    if (!isNearTowerOK) {
                        if (nextTowerDirectionAngle > -199) {
                            if (closedTowerHeadResult.getWidth() > maxTowerWidthWhenNeedZoomOut) {
                                changeFocalLengthToFindTower(1.0, false, 1000);
                            }
                        }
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
                    if (nextTowerDirectionAngle > -199) {
                        if (closedTowerHeadResult.getWidth() > 220) {
                            changeFocalLengthToFindTower(1.0, false, 1000);
                        }
                    }
                    setControlSpeed(0.0, sf, angleSpeedToCenterX, 0.0);
                }
            }
        }
    }

    private void flyDownToLowerHeight(List<Result> detectResults, int width, int height) throws InterruptedException {
        if (!isNearTowerOK) {
            return;
        }
        if (isHeightEnoughForDetect) {
            return;
        }
        stagePrefix = stageDescription() + " 下降到适合识别的高度阶段";
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("下降到适合高度");
        if (!isflyDownGimbalPitchSet) {
            AiriaCamera.rotateGimbalSync(-90f, 0f, false);
            Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
            sleep(500, stagePrefix + currentLineTowerTaskData.getTower_no() + " 塔顶云台调整等待被中断");
            isflyDownGimbalPitchSet = true;
            return;
        }
        if (flyDownToLowerHeightStageStartTime == 0) {
            KuaiXunNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
            flyDownToLowerHeightStageStartTime = System.currentTimeMillis();
            KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.notify_short_fly_down);
        }
        Result closedTowerHeadResult = null;
        if (detectResults != null && !detectResults.isEmpty()) {
            for (Result result : detectResults) {
                if (result.label == 11 || result.label == 6) {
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
                KuaiXunNavHandler.getInstance().callForHelp(MaicroVoice.help_rect_tower_head, "未识别到塔头，请手动协助从塔顶中心拉框来框选出塔头");
            }
            return;
        }
        lastDetectTime = System.currentTimeMillis();
        float maxScale = Math.max(closedTowerHeadResult.getWidth() / width,
                closedTowerHeadResult.getHeight() / height);
        Log.i(TAG, stagePrefix + " maxScale :" + maxScale);
        // 如果塔顶占满全屏，需要适当上升，否则影响后续计算塔高程等信息
        if (maxScale > 0.95F) {
            setControlSpeed(0, 0, 0, 0.5f);
        } else if (maxScale < 0.22) {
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
        if (AiriaDroneController.INSTANCE.isInSimulation()) {
            headOK = true;
        }
        if (headOK) {
            return;
        }
        stagePrefix = stageDescription() + " 塔上方角度调整阶段";
        if (rotateHeadTime == 0) {
            KuaiXunNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
            rotateHeadTime = System.currentTimeMillis();
        }
        if (!isTowerTopGimbalPitchSet) {
            AiriaCamera.rotateGimbalSync(-90f, 0f, false);
            Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
            isTowerTopGimbalPitchSet = true;
            sleep(500, stagePrefix + " 等待云台gimbalDown到位");
            return;
        }
        kuaiXunNavSetting.setDetectFlag(6);
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("塔上方角度调整");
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

                if (result_top_arrow != null) {
                    Log.i(TAG, stagePrefix + " update top arrow Result " + result_top_arrow);
                }

                if (result_top.isTowerTop() && result_top_arrow != null) {
                    double fixedDirection = getDirectionFromSlopAngle(ResultConvertUtil.INSTANCE.getChuiZhiChaoShangJiaoDu(result_top_arrow));
                    Log.i(TAG, stagePrefix + " ,机头角度" + fixedDirection + ";getChuiZhiChaoShangJiaoDu:" + ResultConvertUtil.INSTANCE.getChuiZhiChaoShangJiaoDu(result_top_arrow));
                    Log.i(TAG, stagePrefix + " ,机头和塔顶角度差:" + Math.abs(fixedDirection - getFixedHead()));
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
        stagePrefix = stageDescription() + " 塔上方位置调整阶段";
        kuaiXunNavSetting.setDetectFlag(0);
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("塔上方位置调整");
        if (moveToTowerTopCenterTime == 0) {
            KuaiXunNavHandler.getInstance().handleManualHelpTypeSet(getManualType());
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
                                checkSideShoot();
                                PointSimpleData pointSimpleData = getCurrentPointSimpleData("塔顶", true);
                                String result = AiriaCamera.shootPhotoSyncBetter();
                                if (result != null) {
                                    KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail);
                                    onError(result);
                                    return;
                                }
                                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                                refreshCurrentCount();
                                if (Math.abs(kuaiXunNavSetting.getCurrentSafeRelativeAlt() - AiriaDroneStatus.getDroneStatus().relativeAlt) > 1.5) {
                                    Log.i(TAG, stagePrefix + " 修改安全高度" + kuaiXunNavSetting.getCurrentSafeRelativeAlt() + " -> " + AiriaDroneStatus.getDroneStatus().relativeAlt);
                                    kuaiXunNavSetting.setCurrentSafeRelativeAlt((float) AiriaDroneStatus.getDroneStatus().relativeAlt);
                                }
                                LineParamData.LineTowerData lineTowerData = new LineParamData.LineTowerData();
                                lineTowerData.setVoltage("220kV");
                                lineTowerData.setLineName(currentLineTowerTaskData.getLineName());
                                lineTowerData.setTowerName(currentLineTowerTaskData.getTower_no());
                                lineTowerData.setIndex(currentLineTowerTaskData.getParamLineTowerDataList().size());
                                lineTowerData.setTowerLon(String.valueOf(tmp.longitude));
                                lineTowerData.setTowerLat(String.valueOf(tmp.latitude));
                                lineTowerData.setTowerAbsolutAlt(String.valueOf(tmp.absolutAlt));
                                lineTowerData.setTowerRelativeAlt(tmp.relativeAlt);
                                lineTowerData.setTowerType(kuaiXunNavHandler.getCurrentTowerSideShootStrategy().towerType);
                                LineParamData.getInstance().updateAccountLineTowerDataList(lineTowerData);
                                currentLineTowerTaskData.setParamLineTowerDataList(LineParamData.getInstance().getLineTowerDataList());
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

    private void checkSideShoot() throws InterruptedException {
        if (isTowerShotStrategyOK) {
            return;
        }
        if (locationOK) {
            kuaiXunNavHandler.setCurrentTowerSideShootStrategy(null);
            hover();
            KuaiXunNavHandler.getInstance().handleTowerNameConfirmed(currentLineTowerTaskData.getTower_no());
            //给杆塔名称修改和拍照策略确认过程预留45秒时间
            int count = 120;
            while (KuaiXunNavHandler.getInstance().getCurrentTowerSideShootStrategy() == null && count-- > 0) {
                sleep(1000, "杆塔拍照策略确认等待中断");
            }
            if (KuaiXunNavHandler.getInstance().getCurrentTowerSideShootStrategy() != null) {
                Log.i(TAG, stagePrefix + " 塔上拍照策略已确定，开始后续处理");
                isTowerShotStrategyOK = true;
            } else {
                KuaiXunNavHandler.getInstance().handleDismissDialog();
                throw new InterruptedException("未能确认当前杆塔拍照策略，无法继续！！");
            }
        }
    }

    private void callTowerLocationHelp() {
        boolean notFindTowerDirection = (!isHeadPointToTower || !isHeadPointToNextTower);
        boolean notNearTower = (isHeadPointToTower || isHeadPointToNextTower) && !isNearTowerOK;
        boolean notInCenterOfTower = isNearTowerOK && !locationOK;
        if (notFindTowerDirection || notNearTower || notInCenterOfTower) {
            Log.i(TAG, stagePrefix + " 提示需要协助点击杆塔塔头位置");
            KuaiXunNavHandler.getInstance().callForHelp(MaicroVoice.lead_to_the_tower, "无法确定杆塔位置，请手动短按屏幕上的目标塔头协助");
        }
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.notify_flying_to_tower);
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
        if (nextTowerDirectionAngle > -199) {
            AiriaCamera.forceRotateGimbal(-5f);
            Log.i(TAG, stagePrefix + "起始位置云台打到-5");
        } else {
            if (!AiriaFlightController.isGimbalDown()) {
                AiriaCamera.forceRotateGimbal(-20f);
                Log.i(TAG, stagePrefix + "起始位置云台打到-20");
            } else {
                //人为参与控制的初始阶段
                Log.i(TAG, stagePrefix + "起始位置云台朝下,无需打云台");
            }
        }
    }

    @Override
    public void checkParams() {
        if (radiusTolerance > 20 || radiusTolerance == 0) {
            Log.i(TAG, stagePrefix + " 修正塔顶中心的容忍度为" + radiusTolerance);
            radiusTolerance = 15;
        }
    }

    @Override
    public String stageDescription() {
        return currentLineTowerTaskData.getTower_no() + " 飞往杆塔阶段 ";
    }

    @Override
    public void manualTouchStart() {

    }

    @Override
    public ManualHelpType getManualType() {
        if (!isNearTowerOK) {
            return ManualHelpType.ManualFlyHelpStage;
        } else if (!isHeightEnoughForDetect) {
            return ManualHelpType.DrawRect;
        } else if (!headOK) {
            return ManualHelpType.DrawRect;
        } else if (!locationOK) {
            return ManualHelpType.DrawRect;
        }
        return ManualHelpType.NONE;
    }


}
