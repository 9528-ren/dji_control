package com.fczw.aipatrol.autopilot.shudian.jijian.stage;

import androidx.annotation.NonNull;

import com.airia.drone.core.AiriaAircraft;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.TowerType;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianNavHandler;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerSideLocationAndHead;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.v5.common.utils.GpsUtils;

/**
 * 计算塔高阶段控制类
 */
public class JiJianTowerHeightFixStage extends JiJianBaseNavStage {

    private long lastCalculateHTime = 0;
    private boolean isHeightToTowerOK = false;
    private boolean isTowerHeadOK = false;
    private double heightToTowerTop = -1.0;
    private double currentTowerRelativeHeight = -1.0;
    private double currentTowerAbsoluteHeight = -1.0;

    private double firstGimbalPitch = 0.0;
    private double firstLat = 0.0;
    private double firstLon = 0.0;
    private double firstAlt = 0.0;
    private double endGimbalPitch = 0.0;
    private double endLat = 0.0;
    private double endLon = 0.0;
    private double endAlt = 0.0;
    private double towerHeadHeight = -1.0;
    private long lastRotateGimbalPitchTime = 0;
    private double towerTopCenterWidth = -1.0;
    private double towerTopCenterHeight = -1.0;
    private Result towerTopCenterResult = null;
    private double distanceToMeasureTower = -1.0;
    private TowerType towerType;
    private double sideShotDistance = 15;
    private boolean isTowerGimbalPitchSet = false;
    // 塔头的宽度，用来拍塔头时计算相机缩放倍数
    private static final int TOWER_HEAD_WIDTH_FOR_SHOT_SET_SIZE = 10;
    private Set<Float> towerHeadWidth4ShotSet = new HashSet<>(TOWER_HEAD_WIDTH_FOR_SHOT_SET_SIZE);

    public JiJianTowerHeightFixStage(int[] needed_labels, JiJianNavSetting jiJianNavSetting, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, jiJianNavSetting);
        this.yawAngleW = jiJianNavSetting.getYawAngleW();
        this.pitchAngleW = jiJianNavSetting.getPitchAngleW();
        currentLineTowerTaskData = lineTowerTaskData;
        towerType = jiJianNavSetting.getTowerType();
        sideShotDistance = jiJianNavSetting.getLeftAndRightTowerPartShootSetting().horizontalDistanceToTowerCenter;
    }


    @Override
    public void enter() throws InterruptedException {
        jiJianNavSetting.setDetectFlag(0);
        super.enter();
        towerTopCenterResult = currentLineTowerTaskData.getTowerTopCenterResult();
        firstGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        firstLat = AiriaDroneStatus.getDroneStatus().latitude;
        firstLon = AiriaDroneStatus.getDroneStatus().longitude;
        firstAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        moveForwardByVelocity(firstLat, firstLon, -20, 1.0, 45_000L + System.currentTimeMillis(), true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        lastCalculateHTime = System.currentTimeMillis();
    }


    @Override
    public void update(List<Result> results, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        calculateHeightToTowerTop(results, width, height);
        calculateHeightToTowerHead(results, width, height);
    }

    private void calculateHeightToTowerTop(List<Result> results, int width, int height) throws InterruptedException {
        if (isHeightToTowerOK) {
            return;
        }
        stagePrefix = stageDescription() + " 计算距离塔高阶段";
        /**
         * 将云台旋转动作从enter移植到识别塔头的第一帧，是为了防止云台状态未刷新时但已经角度到位并且识别到目标。
         * 在识别塔头的第一帧用来旋转云台并且丢弃该识别结果获取第二帧的结果做计算
         */
        if (!isTowerGimbalPitchSet) {
            rotateGimbalPitch(-50f);
            if (AiriaAircraft.isMavic3_Enterprice()) {
                sleep(500, stagePrefix + " 计算前云台调整");
            }
            Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
            isTowerGimbalPitchSet = true;
            return;
        }
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        long lostTime = System.currentTimeMillis() - lastCalculateHTime;

        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
            hover();
            if (lastCalculateHTime > 0 && lostTime > 2500L) {
                if (lostTime < 5_000L) {
                    Log.i(TAG, stagePrefix + " 超过2500ms未识别到，目标丢失，慢速后退");
                } else if (lostTime < 20_000L) {
                    Log.i(TAG, stagePrefix + " 超过5000ms未识别到，目标丢失，尝试稍微下打云台.慢速后退");
                    if (currentGimbalPitch > -60) {
                        AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                    }
                } else {
                    hover();
                }
            }
        } else {
            if (lastCalculateHTime > 0) {
                boolean haveTowerHead = false;
                Result closedTowerHeadResult = null;
                for (Result result : results) {
                    if (result.label == 6 || result.label == 9) {
                        haveTowerHead = true;
                        if (closedTowerHeadResult == null) {
                            closedTowerHeadResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                            closedTowerHeadResult = result;
                        }
                    }
                }
                Log.i(TAG, stagePrefix + " 当前云台俯仰角度 " + currentGimbalPitch +
                        (haveTowerHead ? "，识别到了塔头" : "，未识别塔头"));
                if (closedTowerHeadResult == null) {
                    Log.i(TAG, stagePrefix + " 未识别到塔头 ");
                    hover();
                    if (lostTime < 5000) {
                        Log.i(TAG, stagePrefix + " 超过2500ms未识别到，目标丢失，慢速后退");
                    } else if (lostTime < 19_000L) {
                        Log.i(TAG, stagePrefix + " 超过5000ms未识别到，目标丢失，尝试稍微下打云台.慢速后退");
                        if (currentGimbalPitch > -60) {
                            AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                        }
                    } else {
                        hover();
                    }
                    return;
                }
                Log.i(TAG, stagePrefix + " 识别到 " + closedTowerHeadResult);
                hover();

                addTowerHead(closedTowerHeadResult, width, height);
                Float targetPitch = null;
                Float targetYaw = null;
                /**
                 * 计算塔高时需要将塔头框上边缘放在屏幕中央而非塔头框中心
                 *  height/2 - centerY  ---> height/2 - top
                 */
                double centerOffsetY = (double) height / 2 - closedTowerHeadResult.y1;
                double centerOffsetX = (closedTowerHeadResult.getCenterX() - (double) width / 2);
                if (Math.abs(centerOffsetY) > 10) {
                    if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                        targetPitch = (float) (centerOffsetY / 720f * (pitchAngleW / (AiriaCamera.Companion.getZoomRatio())));
                    } else {
                        targetPitch = (float) (centerOffsetY / 720f * pitchAngleW);
                    }
                }
                if (Math.abs(centerOffsetX) > 20) {
                    if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                        targetYaw = (float) (centerOffsetX / width * (yawAngleW / (AiriaCamera.Companion.getZoomRatio() + 1)));
                    } else {
                        targetYaw = (float) (centerOffsetX / width * yawAngleW);
                    }
                }
                Log.i(TAG, stagePrefix + "targetPitch :" + targetPitch + "targetYaw " + targetYaw);
                if (targetPitch != null || targetYaw != null) {
                    if (System.currentTimeMillis() - lastRotateGimbalPitchTime < 500) {
                        return;
                    }
                    lastRotateGimbalPitchTime = System.currentTimeMillis();
                    AiriaCamera.rotateGimbalSync(targetPitch, targetYaw, true);
                    sleep(50, stagePrefix + " 转云台时等待到位");
                } else {
                    sleep(1000, stagePrefix + " 框到位显示等待");
                    endGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                    endLat = AiriaDroneStatus.getDroneStatus().latitude;
                    endLon = AiriaDroneStatus.getDroneStatus().longitude;
                    endAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                    calculateTowerHeight(closedTowerHeadResult.getHeight(), width, height);
                    isHeightToTowerOK = true;
                }
            }
        }
    }

    private void refreshTowerInfo() {
        currentLineTowerTaskData.setHeightToTowerTop(heightToTowerTop);
        currentLineTowerTaskData.setCurrentTowerRelativeHeight(currentTowerRelativeHeight);
        currentLineTowerTaskData.setCurrentTowerAbsoluteHeight(currentTowerAbsoluteHeight);
        currentLineTowerTaskData.setTowerTopCenterWidth(towerTopCenterWidth);
        currentLineTowerTaskData.setTowerTopCenterHeight(towerTopCenterHeight);
        currentLineTowerTaskData.setTowerHeadHeight(towerHeadHeight);
        /* 根据计算塔顶实际宽度来重新设置侧边拍照点位，距离为 塔顶宽/2+设置距离 */
        JiJianTowerSideLocationAndHead leftTowerSideLocationAndHead = currentLineTowerTaskData.getLeftTowerSideLocationAndHead();
        double leftDiffDistance = sideShotDistance + towerTopCenterWidth / 2f;
        leftTowerSideLocationAndHead.setLocationCoordinate2D(getTargetPoint(
                currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                leftDiffDistance,
                getAntiAngle(leftTowerSideLocationAndHead.getHead())));
        leftTowerSideLocationAndHead.setDistanceToTowerTopCenter(leftDiffDistance);
        currentLineTowerTaskData.setLeftTowerSideLocationAndHead(leftTowerSideLocationAndHead);

        JiJianTowerSideLocationAndHead rightTowerSideLocationAndHead = currentLineTowerTaskData.getRightTowerSideLocationAndHead();
        double rightDiffDistance = sideShotDistance + towerTopCenterWidth / 2f;
        rightTowerSideLocationAndHead.setLocationCoordinate2D(getTargetPoint(
                currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                rightDiffDistance,
                getAntiAngle(rightTowerSideLocationAndHead.getHead())));
        rightTowerSideLocationAndHead.setDistanceToTowerTopCenter(rightDiffDistance);
        currentLineTowerTaskData.setRightTowerSideLocationAndHead(rightTowerSideLocationAndHead);
    }


    private void calculateTowerHeight(float rectHeight, int width, int height) {
        Log.i(TAG, stagePrefix + " calculateTowerHeight firstLat :" + firstLat + " firstLon :" + firstLon + " endLat :" + endLat + " endLon :" + endLon + " relativeAlt " +
                AiriaDroneStatus.getDroneStatus().relativeAlt);
        Log.i(TAG, stagePrefix + " calculateTowerHeight firstGimbalPitch :" + firstGimbalPitch + " toRadians:" +
                Math.toRadians(Math.abs(firstGimbalPitch)) + "endGimbalPitch :" + endGimbalPitch + " toRadians :" +
                Math.toRadians(Math.abs(endGimbalPitch)));
        double flightDistance = GpsUtils.distance(firstLat, firstLon, endLat, endLon);
        Log.i(TAG, stagePrefix + " calculateTowerHeight flightDistance:" + flightDistance);

        heightToTowerTop = Math.abs(firstGimbalPitch) > 90 ?
                flightDistance * Math.tan(Math.toRadians(180 - Math.abs(firstGimbalPitch))) *
                        Math.tan(Math.toRadians(Math.abs(endGimbalPitch))) /
                        (Math.tan(Math.toRadians(Math.abs(endGimbalPitch))) +
                                Math.tan(Math.toRadians(180 - Math.abs(firstGimbalPitch))))
                :
                flightDistance * Math.tan(Math.toRadians(Math.abs(firstGimbalPitch))) *
                        Math.tan(Math.toRadians(Math.abs(endGimbalPitch))) /
                        (Math.tan(Math.toRadians(Math.abs(firstGimbalPitch))) -
                                Math.tan(Math.toRadians(Math.abs(endGimbalPitch))));

        currentTowerRelativeHeight = AiriaDroneStatus.getDroneStatus().relativeAlt - heightToTowerTop;
        if (AiriaDroneStatus.getDroneStatus().absolutAlt != null) {
            currentTowerAbsoluteHeight = AiriaDroneStatus.getDroneStatus().absolutAlt - heightToTowerTop;
        }

        towerHeadHeight = flightDistance * Math.tan(Math.toRadians(pitchAngleW / 2)) * (rectHeight / height) * 4;
        towerTopCenterWidth = heightToTowerTop * Math.tan(Math.toRadians(yawAngleW / 2)) * (towerTopCenterResult.getWidth() / width) * 2;
        towerTopCenterHeight = heightToTowerTop * Math.tan(Math.toRadians(pitchAngleW / 2)) * (towerTopCenterResult.getHeight() / height) * 2;
        distanceToMeasureTower = flightDistance;
        Log.i(TAG, stagePrefix + " calculateTowerHeight towerHeadHeight:" + towerHeadHeight);
        Log.i(TAG, stagePrefix + " calculateTowerHeight towerTopCenterWidth:" + towerTopCenterWidth + " towerTopCenterHeight:" + towerTopCenterHeight);
        Log.i(TAG, stagePrefix + " calculateTowerHeight heightToTowerTop:" + heightToTowerTop + " currentTowerRelativeHeight :" + currentTowerRelativeHeight + " currentTowerAbsoluteHeight :" + currentTowerAbsoluteHeight);
        ToastUtils.setResultToToast("当前距离塔高:" + heightToTowerTop + "塔的相对高度为：" + String.format(Locale.CHINESE, "%.2f", currentTowerRelativeHeight) + " 塔的海拔高度为：" + String.format(Locale.CHINESE, "%.2f", currentTowerAbsoluteHeight));
    }


    private void calculateHeightToTowerHead(List<Result> results, int width, int height) throws InterruptedException {
        if (!isHeightToTowerOK) {
            return;
        }
        if (isTowerHeadOK) {
            return;
        }
        stagePrefix = stageDescription() + " 计算塔头高度阶段";
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        long lostTime = System.currentTimeMillis() - lastCalculateHTime;

        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
            hover();
            if (lastCalculateHTime > 0 && lostTime > 2500L) {
                if (lostTime < 5_000L) {
                    Log.i(TAG, stagePrefix + " 超过2500ms未识别到，目标丢失，慢速后退");
                } else if (lostTime < 20_000L) {
                    Log.i(TAG, stagePrefix + " 超过5000ms未识别到，目标丢失，尝试稍微下打云台.慢速后退");
                    if (currentGimbalPitch > -60) {
                        AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                    }
                } else {
                    hover();
                }
            }
        } else {
            if (lastCalculateHTime > 0) {
                boolean haveTowerHead = false;
                Result closedTowerHeadResult = null;
                for (Result result : results) {
                    if (result.label == 6 || result.label == 9) {
                        haveTowerHead = true;
                        if (closedTowerHeadResult == null) {
                            closedTowerHeadResult = result;
                        } else if (result.score > closedTowerHeadResult.score && result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                            closedTowerHeadResult = result;
                        }
                    }
                }
                Log.i(TAG, stagePrefix + " 当前云台俯仰角度 " + currentGimbalPitch +
                        (haveTowerHead ? "，识别到了塔头" : "，未识别塔头"));
                if (closedTowerHeadResult == null) {
                    Log.i(TAG, stagePrefix + " 未识别到塔头 ");
                    hover();
                    if (lostTime < 5000) {
                        Log.i(TAG, stagePrefix + " 超过2500ms未识别到，目标丢失，慢速后退");
                    } else if (lostTime < 19_000L) {
                        Log.i(TAG, stagePrefix + " 超过5000ms未识别到，目标丢失，尝试稍微下打云台.慢速后退");
                        if (currentGimbalPitch > -60) {
                            AiriaFlightController.rotateGimbalPitchToFindTower(-1);
                        }
                    } else {
                        hover();
                    }
                    return;
                }
                Log.i(TAG, stagePrefix + " 识别到 " + closedTowerHeadResult);
                hover();

                addTowerHead(closedTowerHeadResult, width, height);
                Float targetPitch = null;
                Float targetYaw = null;
                double centerOffsetY = (double) height / 2 - closedTowerHeadResult.getCenterY();
                double centerOffsetX = (closedTowerHeadResult.getCenterX() - (double) width / 2);
                if (Math.abs(centerOffsetY) > 10) {
                    if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                        targetPitch = (float) (centerOffsetY / height * (pitchAngleW / (AiriaCamera.Companion.getZoomRatio())));
                    } else {
                        targetPitch = (float) (centerOffsetY / height * pitchAngleW);
                    }
                }
                if (Math.abs(centerOffsetX) > 20) {
                    if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                        targetYaw = (float) (centerOffsetX / width * (yawAngleW / (AiriaCamera.Companion.getZoomRatio() + 1)));
                    } else {
                        targetYaw = (float) (centerOffsetX / width * yawAngleW);
                    }
                }
                Log.i(TAG, stagePrefix + "targetPitch :" + targetPitch + "targetYaw " + targetYaw);
                if (targetPitch != null || targetYaw != null) {
                    if (System.currentTimeMillis() - lastRotateGimbalPitchTime < 500) {
                        return;
                    }
                    lastRotateGimbalPitchTime = System.currentTimeMillis();
                    AiriaCamera.rotateGimbalSync(targetPitch, targetYaw, true);
                    sleep(50, stagePrefix + " 转云台时等待到位");
                } else {
                    sleep(1000, stagePrefix + " 框到位显示等待");
                    endGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                    endLat = AiriaDroneStatus.getDroneStatus().latitude;
                    endLon = AiriaDroneStatus.getDroneStatus().longitude;
                    endAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                    calculateTowerHeadHeight(closedTowerHeadResult.getHeight(), height);
                    isHeightToTowerOK = true;
                    refreshTowerInfo();
                    jiJianNavHandler.handleTowerInfoFixed(currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                            currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                            currentLineTowerTaskData.getCurrentTowerDroneLocation().absolutAlt
                    );
                    done();
                }
            }
        }
    }

    private void calculateTowerHeadHeight(float rectHeight, int height) {
        double flightDistance = GpsUtils.distance(firstLat, firstLon, endLat, endLon);
        Log.i(TAG, "calculateTowerHeadHeight flightDistance:" + flightDistance);

        double heightToTowerHeadCenter = Math.abs(firstGimbalPitch) > 90 ?
                flightDistance * Math.tan(Math.toRadians(180 - Math.abs(firstGimbalPitch))) *
                        Math.tan(Math.toRadians(Math.abs(endGimbalPitch))) /
                        (Math.tan(Math.toRadians(Math.abs(endGimbalPitch))) +
                                Math.tan(Math.toRadians(180 - Math.abs(firstGimbalPitch))))
                : flightDistance * Math.tan(Math.toRadians(Math.abs(firstGimbalPitch))) *
                Math.tan(Math.toRadians(Math.abs(endGimbalPitch))) /
                (Math.tan(Math.toRadians(Math.abs(firstGimbalPitch))) -
                        Math.tan(Math.toRadians(Math.abs(endGimbalPitch))));
        towerHeadHeight = (heightToTowerHeadCenter - heightToTowerTop) * 2;
        double towerHeadHeight1 = flightDistance * Math.tan(Math.toRadians(pitchAngleW / 2)) * (rectHeight / height) * 4;
        if (towerHeadHeight > currentTowerRelativeHeight || towerHeadHeight < 0) {
            towerHeadHeight = towerHeadHeight1;
        }
        Log.i(TAG, "calculateTowerHeadHeight towerHeadHeight:" + towerHeadHeight + ";towerHeadHeight1:" + towerHeadHeight1);
        ToastUtils.setResultToToast("当前塔头高度:" + String.format(Locale.CHINESE, "%.2f", towerHeadHeight));
    }

    private void addTowerHead(@NonNull Result target, int width, int height) {
        if (target.label == 6 && towerHeadWidth4ShotSet.size() < 10) {
            towerHeadWidth4ShotSet.add(Math.max(target.getWidth() / width, target.getHeight() / height));
        }
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        JiJianNavHandler.getInstance().callForAttention(MaicroVoice.find_tower_height_jijian);
        AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (!AiProvider.getINSTANCE().isInited()) {
            onError(AiProvider.ModelType.Shu_Dian_AI_Rectify + "初始化失败");
            return;
        }
        Log.i(TAG, stagePrefix + "起始位置信息" + AiriaDroneStatus.getDroneStatus().toString());
        AiriaRcButtonController.gimbalDown();
        sleep(1000, stagePrefix + " 云台调整");
    }

    @Override
    public void checkParams() {

    }

    @Override
    public String stageDescription() {
        return "计算塔高阶段";
    }


}
