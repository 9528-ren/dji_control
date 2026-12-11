package com.fczw.aipatrol.autopilot.shudian.jijian.stage;

import android.graphics.RectF;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaGridLinePhotoController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianNavHandler;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianKeyPointData;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerPartShootSetting;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerSideLocationAndHead;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.camera.CameraFocusMode;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.v5.common.utils.GpsUtils;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

/**
 * 塔侧面包含左右拍照阶段控制类
 */
public class JiJianTowerLeftAndRightSideStage extends JiJianBaseNavStage {

    private final boolean isLeftSide;

    private boolean isTowerPanoramaOk = false;
    private boolean isTowerPanoramaGimbalPitchSet = false;
    private RectF towerPanoramaRect = new RectF();

    private boolean isTowerTopShot = false;
    private boolean isTowerTopGimbalPitchSet = false;
    private RectF towerHeadRect = new RectF();

    private boolean isTowerMiddleAndBottomShot = false;
    private boolean isTowerMiddleAndBottomTopGimbalPitchSet = false;
    private RectF towerBodyRect = new RectF();

    private double currentTowerRelativeHeight;

    private String currentTowerDirection = "N";
    private JiJianTowerSideLocationAndHead towerSideLocationAndHead;
    private final double topRatios, middleRatios, bottomRatios, keypointRatios, safeAlt;

    private boolean isLocationSafetyChecked = false;
    private long locationSafetyCheckStartTime = 0;

    private boolean isKeyShotChecked = false;
    private long keyShotCheckStartTime = 0;
    private LineTowerTaskData.PhotoInfo.KeyShotRect keyShotRectF;
    private float currentGimbalPitch;
    private float currentGimbalYawRelative;
    private boolean isKeyShotStep = false;
    private boolean isKeyPointShot = false;
    private long keyShotDetectStartTime = 0;
    private Result mTowerHeadResult;
    /**
     * 全景照时塔头框高度在塔全貌占比
     */
    private float towerHeadHScale = 0.5f;
    private List<JiJianKeyPointData> mKeyPointDataList;
    /**
     * 全景照时塔身框宽度在塔全貌占比
     */
    private float towerBodyWScale = 1f;

    private Result mTowerBodyResult;

    private JiJianTowerPartShootSetting topPartShootSetting, middleAndBottomPartShootSetting;

    /* 塔侧边拍照点离塔距离与塔正面拍照点离塔距离的差值*/
    private double diffDistanceForwardAndSide = 0.0;

    public JiJianTowerLeftAndRightSideStage(int[] needed_labels, JiJianNavSetting jiJianNavSetting,
                                            LineTowerTaskData lineTowerTaskData, boolean isLeftSide) {
        super(needed_labels, jiJianNavSetting);
        currentLineTowerTaskData = lineTowerTaskData;
        this.isLeftSide = isLeftSide;
        this.yawAngleW = jiJianNavSetting.getYawAngleW();
        this.pitchAngleW = jiJianNavSetting.getPitchAngleW();
        topRatios = jiJianNavSetting.getLeftAndRightTowerPartShootSetting().topZoomRatios;
        middleRatios = jiJianNavSetting.getLeftAndRightTowerPartShootSetting().middleZoomRatios;
        bottomRatios = jiJianNavSetting.getLeftAndRightTowerPartShootSetting().bottomZoomRatios;
        keypointRatios = jiJianNavSetting.getLeftAndRightTowerPartShootSetting().keypointZoomRatios;
        safeAlt = jiJianNavSetting.getSafeRelativeAlt();
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        if (!isTowerPanoramaOk) {
            if (isLeftSide) {
                JiJianNavHandler.getInstance().callForAttention(MaicroVoice.fly_to_tower_left_jijian);
            } else {
                JiJianNavHandler.getInstance().callForAttention(MaicroVoice.fly_to_tower_right_jijian);
            }
        }
        AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Shu_Dian_AI_Rectify, true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (!AiProvider.getINSTANCE().isInited()) {
            ToastUtils.setResultToToast("算法库初始化未成功，无法使用此功能");
            onError(AiProvider.ModelType.Shu_Dian_AI_Rectify + "初始化失败");
            return;
        }
        Log.i(TAG, stagePrefix + " 起始位置信息" + AiriaDroneStatus.getDroneStatus().toString());
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
        topPartShootSetting = currentLineTowerTaskData.getTopPartShootSetting();
        middleAndBottomPartShootSetting = currentLineTowerTaskData.getMiddleAndBottomPartShootSetting();
        double forwardDistance = currentLineTowerTaskData.getForwardTowerSideLocationAndHead().getDistanceToTowerTopCenter();
        towerSideLocationAndHead = isLeftSide ?
                currentLineTowerTaskData.getLeftTowerSideLocationAndHead() :
                currentLineTowerTaskData.getRightTowerSideLocationAndHead();
        diffDistanceForwardAndSide = towerSideLocationAndHead.getDistanceToTowerTopCenter() - forwardDistance;
        currentTowerDirection = towerSideLocationAndHead.getSideTag();
        currentTowerRelativeHeight = currentLineTowerTaskData.getCurrentTowerRelativeHeight();
        moveToTargetPointByWp(
                towerSideLocationAndHead.getLocationCoordinate2D().getLatitude(),
                towerSideLocationAndHead.getLocationCoordinate2D().getLongitude(),
                safeAlt, towerSideLocationAndHead.getHead(),
                -90, 3, safeAlt, 50_000L + System.currentTimeMillis());
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        sleep(1000, "等待确定位置安全");
        float targetPitch = targetPanoramaPitch(towerSideLocationAndHead.getDistanceToTowerTopCenter());
        rotateGimbalPitch(targetPitch, 1000);
        locationSafetyCheckStartTime = System.currentTimeMillis();
        jiJianNavHandler.callForAttention(MaicroVoice.move_to_safe_place);
        ToastUtils.setResultToToast("请协助拖动中心点至对准塔中心位置，如果已经对准可以忽略");
        Log.i(TAG, stagePrefix + " 准备等待位置纠正");
    }

    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (detectCostTime >= 400) {
            AiriaFlightController.setSpeedLevel(kp * 400f / detectCostTime);
        } else {
            AiriaFlightController.setSpeedLevel(kp);
        }
        waitLocationSafetyFixed();
        takePanoramaPhoto(detectResults, width, height);
        takeTopPartPhoto(detectResults, width, height);
        takeKeyPointPhoto(1, detectResults, width, height);
        takeMiddleAndBottomPartPhoto(detectResults, width, height);
        takeKeyPointPhoto(2, detectResults, width, height);
    }

    private void waitLocationSafetyFixed() throws InterruptedException {
        if (isLocationSafetyChecked) {
            return;
        }
        stagePrefix = "安全位置纠正阶段";
        if (manualTargetPathData == null || manualTargetPathData.endTime < locationSafetyCheckStartTime) {
            if (System.currentTimeMillis() - locationSafetyCheckStartTime > 7000) {
                Log.i(TAG, stagePrefix + " 超过5秒一直未辅助，判定位置安全");
                isLocationSafetyChecked = true;
            }
        }
        if (manualTargetPathData != null && manualTargetPathData.endTime > locationSafetyCheckStartTime) {
            if (System.currentTimeMillis() - manualTargetPathData.endTime > 5000) {
                Log.i(TAG, stagePrefix + " 超过3秒未继续辅助，判定位置安全");
                isLocationSafetyChecked = true;
            }
        }
        if (isLocationSafetyChecked) {
            Log.i(TAG, stagePrefix + " 位置安全,无需再辅助");
            jiJianNavHandler.handleManualHelpTypeSet(getManualType());
            checkSpeedControl();
            return;
        }

        flyAlongTargetPath();
    }

    public void flyAlongTargetPath() throws InterruptedException {
        if (manualTargetPathData == null) {
            return;
        } else {
            Log.i(TAG, stagePrefix + " 位置纠正data" + GsonUtil.toPrettyFormat(manualTargetPathData));
        }
        if (System.currentTimeMillis() < manualTargetPathData.endTime) {
            checkSpeedControl();
            double forwardSpeed = manualTargetPathData.pathLength / 150 * 1.5 * Math.sin(Math.toRadians(manualTargetPathData.slopDegree));
            double rightSpeed = manualTargetPathData.pathLength / 150 * 1.5 * Math.cos(Math.toRadians(manualTargetPathData.slopDegree));
            double startlat = AiriaDroneStatus.getDroneStatus().latitude;
            double startlon = AiriaDroneStatus.getDroneStatus().longitude;
            Log.i(TAG, stagePrefix + " 位置纠正 " +
                    ",角度方向：" + manualTargetPathData.slopDegree +
                    ",前进速度:" + forwardSpeed + ",右移速度：" + rightSpeed);
            Log.i(TAG, stagePrefix + " 位置纠正起点 lat=" + startlat + "，lon=" + startlon);
            int flyTime = 20;
            while (flyTime-- > 0) {
                setControlSpeed(rightSpeed, forwardSpeed, 0, 0.0);
                sleep(50, stagePrefix + " 位置纠正被中断");
            }
            hover();
            double endlat = AiriaDroneStatus.getDroneStatus().latitude;
            double endlon = AiriaDroneStatus.getDroneStatus().longitude;
            Log.i(TAG, stagePrefix + " 位置纠正后 lat=" + endlat + ",lon=" + endlon +
                    ",距离=" + GpsUtils.distance(startlat, startlon, endlat, endlon));
        } else {
            Log.i(TAG, stagePrefix + " 当前时间大于drawTargetPathData有效期");
        }
    }

    private void takePanoramaPhoto(List<Result> results, int width, int height) throws InterruptedException {
        if (!isLocationSafetyChecked) {
            return;
        }
        if (isTowerPanoramaOk) {
            return;
        }
        stagePrefix = "识别塔全貌阶段";
        if (!isTowerPanoramaGimbalPitchSet) {
            float targetPitch = targetPanoramaPitch(towerSideLocationAndHead.getDistanceToTowerTopCenter());
            rotateGimbalPitch(targetPitch, 1000);
            Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
            isTowerPanoramaGimbalPitchSet = true;
            return;
        }
        checkSpeedControl();
        hover();
        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
        } else {
            Result closedTowerPanoramaResult = null;
            Result closedTowerHeadResult = null;
            Result closedTowerBodyResult = null;
            int panoramaSize = 0;
            for (Result result : results) {
                if (result.label == 9) {
                    panoramaSize++;
                }
            }
            for (Result result : results) {
                Log.i(TAG, stagePrefix + " result:" + result);
                if (result.label == 9 && ((panoramaSize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 30) && result.isTargetRectCrossCenterYOfView(height))) {
                    if (closedTowerPanoramaResult == null) {
                        closedTowerPanoramaResult = result;
                    } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerPanoramaResult, width)) {
                        closedTowerPanoramaResult = result;
                    }
                }
                if (result.label == 6 && (panoramaSize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 30)) {
                    if (closedTowerHeadResult == null) {
                        closedTowerHeadResult = result;
                    } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                        closedTowerHeadResult = result;
                    }
                }

                if (result.label == 7 && (panoramaSize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 30)) {
                    if (closedTowerBodyResult == null) {
                        closedTowerBodyResult = result;
                    } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerBodyResult, width)) {
                        closedTowerBodyResult = result;
                    }
                }
            }

            if (closedTowerPanoramaResult == null) {
                Log.i(TAG, stagePrefix + " 未识别到目标 ");
                return;
            }
            if (!closedTowerPanoramaResult.isTargetRectCrossCenterXOfView(width)) {
                JiJianNavHandler.getInstance().callForHelp(MaicroVoice.help_tower_to_center);
                return;
            }

            Log.i(TAG, stagePrefix + " 识别到 塔全貌" + closedTowerPanoramaResult);
            towerPanoramaRect = closedTowerPanoramaResult.getRect();
            if (closedTowerHeadResult != null) {
                towerHeadHScale = closedTowerHeadResult.getHeight() / towerPanoramaRect.height();
            }

            if (closedTowerBodyResult != null) {
                towerBodyWScale = closedTowerBodyResult.getWidth() / towerPanoramaRect.width();
            }
            isTowerPanoramaOk = true;
            jiJianNavHandler.handleRefreshPhotoFlag(true);
            AiriaCamera.setShootModeAsync();
            if (null != AiriaCamera.shootPhotoSync()) {
                jiJianNavHandler.handleClearTrackingView();
                onError("拍照失败");
                return;
            }
            jiJianNavHandler.handleClearTrackingView();
            currentLineTowerTaskData.updatePhotoInfoList(1, 0, 0,
                    AiriaDroneStatus.getDroneStatus().aircraftYaw, currentTowerDirection, (int) (topRatios + 1),
                    towerPanoramaRect, 0, 0, null);
        }
    }

    /**
     * 检查拍照设置
     *
     * @param part 1==top ， 2 == middleAndBottom
     * @throws InterruptedException
     */
    private void checkPartShootSetting(int part) throws InterruptedException {
        if (part == 1) {
            Log.i(TAG, stagePrefix + " checkPartShootSetting topPartShootSetting " + topPartShootSetting);
            if (topPartShootSetting != null) {
                jiJianNavHandler.handleClearTrackingView();
                moveUpByVelocity(topPartShootSetting.getShootRelativeAlt() - AiriaDroneStatus.getDroneStatus().relativeAlt,
                        1, Math.round(topPartShootSetting.getShootRelativeAlt() * 1.5) * 1_000L + System.currentTimeMillis());
                if (isThreadInterrupt()) {
                    throw new InterruptedException("被中断");
                }
                float targetPitch = (float) (topPartShootSetting.getShootGimbalPitch() + diffDistanceForwardAndSide);
                rotateGimbalPitch(targetPitch, 1000);
                Log.i(TAG, stagePrefix + " 已到达拍摄塔头位置，云台俯仰角已到位");
            }
        }

        if (part == 2) {
            Log.i(TAG, stagePrefix + " checkPartShootSetting middleAndBottomPartShootSetting " + middleAndBottomPartShootSetting);
            if (middleAndBottomPartShootSetting != null) {
                jiJianNavHandler.handleClearTrackingView();
                moveUpByVelocity(middleAndBottomPartShootSetting.getShootRelativeAlt() - AiriaDroneStatus.getDroneStatus().relativeAlt,
                        1, Math.round(middleAndBottomPartShootSetting.getShootRelativeAlt() * 1.5) * 1_000L + System.currentTimeMillis());
                if (isThreadInterrupt()) {
                    throw new InterruptedException("被中断");
                }
                float targetPitch = (float) (middleAndBottomPartShootSetting.getShootGimbalPitch() + diffDistanceForwardAndSide);
                rotateGimbalPitch(targetPitch, 1000);
                Log.i(TAG, stagePrefix + " 已到达拍摄中下部分位置，云台俯仰角已到位");
            }
        }
    }

    private void takeTopPartPhoto(List<Result> results, int width, int height) throws InterruptedException {
        if (!isTowerPanoramaOk) {
            return;
        }
        if (isTowerTopShot) {
            return;
        }
        stagePrefix = "开始拍塔头部分";
        checkSpeedControl();
        hover();
        if (topPartShootSetting == null) {
            if (!isTowerTopGimbalPitchSet) {
                rotateGimbalPitch(-30f, 1500);
                Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
                isTowerTopGimbalPitchSet = true;
                return;
            }
            if (results == null || results.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别到，判断高度是否到达 ");
                if (AiriaDroneStatus.getDroneStatus().relativeAlt > currentTowerRelativeHeight + 5) {
                    setControlSpeed(0, 0, 0, -1.4);
                    Log.i(TAG, stagePrefix + " 未识别到，高度较高，缓慢下降");
                } else {
                    hover();
                    Log.i(TAG, stagePrefix + " 未识别到，高度已经较低，悬停等待 ");
                }
            } else {
                Result closedTowerHeadResult = null;
                Result closedTowerPanoramaResult = null;
                int panoramaSize = 0;
                for (Result result : results) {
                    if (result.label == 9) {
                        panoramaSize++;
                    }
                }
                for (Result result : results) {
                    Log.i(TAG, stagePrefix + " result:" + result);
                    if (result.label == 6 && (panoramaSize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 60)) {
                        if (closedTowerHeadResult == null) {
                            closedTowerHeadResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                            closedTowerHeadResult = result;
                        }
                    }
                    if (result.label == 9 && (panoramaSize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 60)) {
                        if (closedTowerPanoramaResult == null) {
                            closedTowerPanoramaResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerPanoramaResult, width)) {
                            closedTowerPanoramaResult = result;
                        }
                    }

                }

                if (closedTowerHeadResult == null) {
                    if (jiJianNavHandler.getHeightRightSideTopShot() > 1) {
                        if (Math.abs(AiriaDroneStatus.getDroneStatus().relativeAlt - jiJianNavHandler.getHeightRightSideTopShot()) < 1.5) {
                            if (closedTowerPanoramaResult != null) {
                                Log.i(TAG, stagePrefix + " 识别到了，以塔全貌代替塔头框 ");
                                closedTowerHeadResult = closedTowerPanoramaResult;
                            }
                        }
                    }
                }
                if (closedTowerHeadResult == null) {
                    Log.i(TAG, stagePrefix + " 未识别到，判断高度是否到达 ");
                    if (AiriaDroneStatus.getDroneStatus().relativeAlt > currentTowerRelativeHeight + 5) {
                        setControlSpeed(0, 0, 0, -1.4);
                        Log.i(TAG, stagePrefix + " 未识别到，高度较高，缓慢下降");
                    } else {
                        hover();
                        Log.i(TAG, stagePrefix + " 未识别到，高度已经较低，悬停等待 ");
                    }
                    return;
                }
                Log.i(TAG, stagePrefix + " 识别到塔头框 " + closedTowerHeadResult);
                float distanceToCenter = (float) (closedTowerHeadResult.y1 - (height * 1.0) / 2);
                float distanceToBottom = closedTowerHeadResult.y2 - height;
                Log.i(TAG, stagePrefix + " 识别到塔头框 distanceToCenter:" + distanceToCenter + " distanceToBottom:" + distanceToBottom);
                if (distanceToCenter > -100 || distanceToBottom > -100) {
                    setControlSpeed(0.0, 0.0, 0, -0.7);
                } else {
                    takeTopPartPhoto(closedTowerHeadResult);
                }
            }
        } else {
            if (!isTowerTopGimbalPitchSet) {
                Log.i(TAG, stagePrefix + " 初始调整云台和位置，丢弃前一帧 ");
                checkPartShootSetting(1);
                isTowerTopGimbalPitchSet = true;
                return;
            }
            if (results != null && !results.isEmpty()) {
                Result closedTowerHeadResult = null;
                Result closedTowerPanoramaResult = null;
                int panoramaSize = 0;
                for (Result result : results) {
                    if (result.label == 9) {
                        panoramaSize++;
                    }
                }
                for (Result result : results) {
                    Log.i(TAG, stagePrefix + " result:" + result);
                    if (result.label == 6 && (panoramaSize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 60)) {
                        if (closedTowerHeadResult == null) {
                            closedTowerHeadResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                            closedTowerHeadResult = result;
                        }
                    }
                    if (result.label == 9 && (panoramaSize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 60)) {
                        if (closedTowerPanoramaResult == null) {
                            closedTowerPanoramaResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerPanoramaResult, width)) {
                            closedTowerPanoramaResult = result;
                        }
                    }

                }

                if (closedTowerHeadResult == null) {
                    if (closedTowerPanoramaResult != null) {
                        Log.i(TAG, stagePrefix + " 识别到了，以塔全貌代替塔头框 ");
                        closedTowerHeadResult = closedTowerPanoramaResult;
                    }
                }
                if (closedTowerHeadResult == null) {
                    Log.i(TAG, stagePrefix + " 未识别到塔头或塔全貌框 ");
                    return;
                }
                Log.i(TAG, stagePrefix + " 识别到塔头框 " + closedTowerHeadResult);
                takeTopPartPhoto(closedTowerHeadResult);
            } else {
                Log.i(TAG, stagePrefix + " 未识别到 ");
            }
        }
    }

    private void takeTopPartPhoto(Result closedTowerHeadResult) throws InterruptedException {
        hover();
        jiJianNavHandler.handleClearTrackingView();
        towerHeadRect = closedTowerHeadResult.getRect();
        mTowerHeadResult = closedTowerHeadResult;
        changeAiDetectReady(true);
        Log.i(TAG, stagePrefix + " 开始拍塔上头部分，使用矩阵拍照");
        RectF noseRectF = new RectF();
        noseRectF.top = towerHeadRect.top / AiProvider.getINSTANCE().getBitmapWH().height;
        noseRectF.left = towerHeadRect.left / AiProvider.getINSTANCE().getBitmapWH().width;
        noseRectF.right = towerHeadRect.right / AiProvider.getINSTANCE().getBitmapWH().width;
        noseRectF.bottom = towerHeadRect.bottom / AiProvider.getINSTANCE().getBitmapWH().height;
        Log.i(TAG, stagePrefix + " takeSuperResolutionPhoto noseRectF:" + noseRectF);
        String result = AiriaCamera.Companion.startSuperResolutionCapture(noseRectF, topRatios);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (result == null) {
            currentLineTowerTaskData.updatePhotoInfoList(0, 0, 0, AiriaDroneStatus
                    .getDroneStatus().aircraftYaw, currentTowerDirection, (int) (topRatios + 1), towerPanoramaRect, 1, 0, null);
        } else {
            onError("拍塔上头部分" + result);
            return;
        }
        isTowerTopShot = true;
        currentGimbalPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
        currentGimbalYawRelative = (float) AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
        makeKeyShotReady();
    }

    private void takeMiddleAndBottomPartPhoto(List<Result> results, int width, int height) throws InterruptedException {
        if (!isTowerPanoramaOk || !isTowerTopShot || !isKeyPointShot) {
            return;
        }
        if (isTowerMiddleAndBottomShot) {
            return;
        }
        stagePrefix = "开始拍中下部分";
        checkSpeedControl();
        hover();
        if (middleAndBottomPartShootSetting == null) {
            if (!isTowerMiddleAndBottomTopGimbalPitchSet) {
                rotateGimbalPitch(-45f, 1500);
                Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
                isTowerMiddleAndBottomTopGimbalPitchSet = true;
                return;
            }
            if (results == null || results.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别到，判断高度是否到达 ");
                if (AiriaDroneStatus.getDroneStatus().relativeAlt > currentTowerRelativeHeight * 3 / 4) {
                    setControlSpeed(0, 0, 0, -1.4);
                    Log.i(TAG, stagePrefix + " 未识别到，高度较高，缓慢下降");
                } else {
                    hover();
                    Log.i(TAG, stagePrefix + " 未识别到，高度已经较低，悬停等待 ");
                }
            } else {
                Result closedTowerBodyResult = null;
                int bodySize = 0;
                for (Result result : results) {
                    if (result.label == 7) {
                        bodySize++;
                    }
                }
                for (Result result : results) {
                    if (result.label == 7 && (bodySize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 30)) {
                        if (closedTowerBodyResult == null) {
                            closedTowerBodyResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerBodyResult, width)) {
                            closedTowerBodyResult = result;
                        }
                    }
                }
                double heightDiff = AiriaDroneStatus.getDroneStatus().relativeAlt - currentTowerRelativeHeight * 3 / 4;
                Log.i(TAG, stagePrefix + " heightDiff :" + heightDiff);
                if (closedTowerBodyResult == null || (closedTowerBodyResult.y1 < 80 && heightDiff > 20) || closedTowerBodyResult.getWidth() > 0.35 * width) {
                    Log.i(TAG, stagePrefix + " 未识别到，判断高度是否到达 ");
                    if (AiriaDroneStatus.getDroneStatus().relativeAlt > currentTowerRelativeHeight * 3 / 4) {
                        setControlSpeed(0, 0, 0, -1.4);
                        Log.i(TAG, stagePrefix + " 未识别到，高度较高，缓慢下降");
                    } else {
                        hover();
                        Log.i(TAG, stagePrefix + " 未识别到，高度已经较低，悬停等待 ");
                    }
                    return;
                }
                Log.i(TAG, stagePrefix + " 塔身识别结果" + closedTowerBodyResult);
                if (closedTowerBodyResult.y1 < 100) {
                    Log.i(TAG, stagePrefix + " 识别到了，但是离画面上边沿太近，不采用 ");
                    hover();
                    return;
                }

                if (!closedTowerBodyResult.isTargetRectCrossCenterXOfView(width)) {
                    JiJianNavHandler.getInstance().callForHelp(MaicroVoice.help_tower_body_to_center);
                    return;
                }
                float distanceToBottom = closedTowerBodyResult.y2 - height;
                float distanceToTop = closedTowerBodyResult.y1;
                Log.i(TAG, stagePrefix + " 识别到塔身框 distanceToTop:" + distanceToTop + " distanceToBottom:" + distanceToBottom);
                if (distanceToBottom > -50 && distanceToTop > 80) {
                    setControlSpeed(0.0, 0.0, 0, -0.7);
                } else {
                    takeMiddleAndBottomPartPhoto(closedTowerBodyResult);
                }
            }
        } else {
            if (!isTowerMiddleAndBottomTopGimbalPitchSet) {
                checkPartShootSetting(2);
                Log.i(TAG, stagePrefix + " 初始调整云台和位置，丢弃前一帧 ");
                isTowerMiddleAndBottomTopGimbalPitchSet = true;
                return;
            }
            if (results != null && !results.isEmpty()) {
                Result closedTowerBodyResult = null;
                int bodySize = 0;
                for (Result result : results) {
                    if (result.label == 7) {
                        bodySize++;
                    }
                }
                for (Result result : results) {
                    Log.i(TAG, stagePrefix + " result:" + result);
                    if (result.label == 7 && (bodySize == 1 || result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 30)) {
                        if (closedTowerBodyResult == null) {
                            closedTowerBodyResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerBodyResult, width)) {
                            closedTowerBodyResult = result;
                        }
                    }
                }

                if (closedTowerBodyResult == null) {
                    Log.i(TAG, stagePrefix + " 未识别到塔身框");
                    return;
                }
                Log.i(TAG, stagePrefix + " 识别到塔身框 " + closedTowerBodyResult);
                takeMiddleAndBottomPartPhoto(closedTowerBodyResult);
            } else {
                Log.i(TAG, stagePrefix + " 未识别到 ");
            }
        }
    }

    private void takeMiddleAndBottomPartPhoto(Result closedTowerBodyResult) throws InterruptedException {
        hover();
        jiJianNavHandler.handleClearTrackingView();
        Log.i(TAG, stagePrefix + " 开始拍塔中间部分，使用矩阵拍照，识别结果" + closedTowerBodyResult);
        towerBodyRect = closedTowerBodyResult.getRect();
        mTowerBodyResult = closedTowerBodyResult;
        RectF bodyRectF = new RectF();
        bodyRectF.top = towerBodyRect.top / AiProvider.getINSTANCE().getBitmapWH().height;
        bodyRectF.left = towerBodyRect.left / AiProvider.getINSTANCE().getBitmapWH().width;
        bodyRectF.right = towerBodyRect.right / AiProvider.getINSTANCE().getBitmapWH().width;
        bodyRectF.bottom = towerBodyRect.centerY() / AiProvider.getINSTANCE().getBitmapWH().height;
        Log.i(TAG, stagePrefix + " takeSuperResolutionPhoto bodyRectF :" + bodyRectF);
        String result = AiriaCamera.Companion.startSuperResolutionCapture(bodyRectF, middleRatios);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (result == null) {
            currentLineTowerTaskData.updatePhotoInfoList(0, 0, 0, AiriaDroneStatus
                    .getDroneStatus().aircraftYaw, currentTowerDirection, (int) (middleRatios + 1), towerPanoramaRect, 1, 0, null);
        } else {
            onError("拍塔中间部分" + result);
        }
        RectF tailRectF = new RectF();
        tailRectF.top = towerBodyRect.centerY() / AiProvider.getINSTANCE().getBitmapWH().height;
        tailRectF.left = towerBodyRect.left / AiProvider.getINSTANCE().getBitmapWH().width;
        tailRectF.right = towerBodyRect.right / AiProvider.getINSTANCE().getBitmapWH().width;
        tailRectF.bottom = towerBodyRect.bottom / AiProvider.getINSTANCE().getBitmapWH().height;
        Log.i(TAG, stagePrefix + " 开始拍塔底部分，使用覆盖拍照");
        Log.i(TAG, stagePrefix + " takeSuperResolutionPhoto tailRectF :" + tailRectF);
        result = AiriaCamera.Companion.startSuperResolutionCapture(tailRectF, bottomRatios);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (result == null) {
            currentLineTowerTaskData.updatePhotoInfoList(0, 0, 0, AiriaDroneStatus
                    .getDroneStatus().aircraftYaw, currentTowerDirection, (int) (bottomRatios + 1), towerPanoramaRect, 1, 0, null);
        } else {
            onError("拍塔底部分" + result);
        }
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        //拍完，此阶段结束
        jiJianNavHandler.handleSideStagePartShotOver(sideIndex(), 2, towerPanoramaRect, tailRectF, 100);
        currentGimbalPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
        currentGimbalYawRelative = (float) AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
        isTowerMiddleAndBottomShot = true;
        makeKeyShotReady();
    }


    /**
     * 关键点位补拍阶段，识别加辅助调整拍照
     *
     * @param results
     * @param width
     * @param height
     */
    private void takeKeyPointPhoto(int part, List<Result> results, int width, int height) throws InterruptedException {
        if ((!isTowerTopShot && part == 1) || (!isTowerMiddleAndBottomShot && part == 2)) {
            return;
        }
        if (isKeyPointShot) {
            return;
        }
        stagePrefix = "关键点位补拍阶段";
        checkSpeedControl();
        hover();
        if (results != null && !results.isEmpty()) {
            for (Result result : results) {
                Log.i(TAG, stagePrefix + " 识别到关键点 result:" + result);
            }
        }
        if (System.currentTimeMillis() - keyShotDetectStartTime > 1500) {
            if (results == null || results.isEmpty()) {
                Log.i(TAG, stagePrefix + " 未识别出关键点位，进入下一步操作");
                mKeyPointDataList = null;
            } else {
                List<JiJianKeyPointData> keyPointDatas = new ArrayList<>();
                for (Result result : results) {
                    if (result.label == 30 && ((part == 1 && mTowerHeadResult.containRect(result)) || (part == 2 && mTowerBodyResult.containRect(result)))) {
                        if (keyPointDatas.size() < 3) {
                            keyPointDatas.add(handleKeyPointData(result, width, height));
                        }
                    }
                }
                if (keyPointDatas.isEmpty()) {
                    mKeyPointDataList = null;
                } else {
                    mKeyPointDataList = keyPointDatas;
                }
            }
            isKeyPointShot = true;
        }
        if (isKeyPointShot) {
            handleKeyPointShot(width, height);
        }
    }

    /**
     * 存储每个关键点的具体数据，云台俯仰角，偏航角和在塔全貌的占比
     *
     * @param result
     * @param width
     * @param height
     * @return
     */
    private JiJianKeyPointData handleKeyPointData(Result result, int width, int height) throws InterruptedException {
        JiJianKeyPointData keyPointData = new JiJianKeyPointData();
        double targetXToCenterX = result.getCenterX() / width - 0.5;
        double targetYToCenterY = 0.5 - result.getCenterY() / height;
        float rotatePitch = (float) (targetYToCenterY * pitchAngleW);
        float rotateYaw = (float) (targetXToCenterX * yawAngleW);
        float targetPitch = currentGimbalPitch + rotatePitch + offsetPitch_w2z;
        float targetYaw = currentGimbalYawRelative + rotateYaw + offsetYaw_w2z;
        keyPointData.setPointGimbalPitch(targetPitch);
        keyPointData.setPointGimbalYawRelative(targetYaw);
        keyPointData.setResult(result);
        keyShotRectF = new LineTowerTaskData.PhotoInfo.KeyShotRect();
        if (isTowerMiddleAndBottomShot) {
            RectF towerBodyRect1 = new RectF();
            float rect1Width = towerBodyRect.width() / towerBodyWScale;
            towerBodyRect1.top = towerBodyRect.top;
            towerBodyRect1.bottom = towerBodyRect.bottom;
            towerBodyRect1.left = towerBodyRect.centerX() - rect1Width / 2;
            towerBodyRect1.right = towerBodyRect.centerX() + rect1Width / 2;
            keyShotRectF.setX((result.getCenterX() - towerBodyRect1.left) / towerBodyRect1.width());
            keyShotRectF.setY(1 - (towerBodyRect1.bottom - result.getCenterY()) / (towerBodyRect1.height() / (1 - towerHeadHScale)));
        } else {
            keyShotRectF.setX(((result.getCenterX() - towerHeadRect.left) / towerHeadRect.width()));
            keyShotRectF.setY(((result.getCenterY() - towerHeadRect.top) / (towerHeadRect.height() / towerHeadHScale)));
        }
        keyPointData.setKeyShotRect(keyShotRectF);
        Log.i(TAG, stagePrefix + " handleKeyPointData :" + keyPointData);
        return keyPointData;
    }

    /**
     * 先变焦每个点位旋转云台绝对角度拍照结束后切回广角并复位角度
     *
     * @param width
     * @param height
     */
    private void handleKeyPointShot(int width, int height) throws InterruptedException {
        if (mKeyPointDataList == null) {
            Log.i(TAG, stagePrefix + "无关键点位补拍");
            if (isTowerMiddleAndBottomShot) {
                done();
            } else {
                isKeyShotStep = false;
                makeAiDetectReady();
            }
            return;
        } else {
            Log.i(TAG, stagePrefix + " 关键点位Data:" + GsonUtil.toPrettyFormat(mKeyPointDataList));
        }
        jiJianNavHandler.handleClearTrackingView();
        AiriaCamera.setShootModeSync();
        changeAiDetectReady(false);
        /**
         * 由于拍完超清矩阵照片之后切换到拍照模式需要等待足够时间变焦到矩阵模式不支持的倍数才能成功
         * 超清矩阵拍照只支持到15倍焦距
         */
        sleep(2500, stagePrefix + " 等待关键点位拍照模式到位");
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.ZOOM_CAMERA);
        AiriaGridLinePhotoController.setTargetRatiosZoomSource(keypointRatios);
        AiriaRcButtonController.setFocusMode(CameraFocusMode.AFC);
        sleep(500, stagePrefix + " 等待关键点位对焦到位");
        for (JiJianKeyPointData keyPointData : mKeyPointDataList) {
            Log.i(TAG, stagePrefix + " keyPointData:" + keyPointData);
            if (AiriaCamera.rotateGimbalSync(keyPointData.getPointGimbalPitch(), keyPointData.getPointGimbalYawRelative(), false) == null) {
                sleep(500, stagePrefix + " 等待关键点位角度到位");
                makeKeyShotCheckReady();
                ToastUtils.setResultToToast("请协助调整关键点位位置，如无需调整可以忽略");
                Log.i(TAG, stagePrefix + " 准备等待关键点位位置纠正");
                while (!isKeyShotChecked) {
                    waitKeyLocationFixed(keyPointData, width, height);
                    sleep(20, stagePrefix + " 等待关键点位到位");
                }
            }
        }
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
        //需要旋转云台角度到对应初始位置
        AiriaCamera.rotateGimbal(currentGimbalPitch, currentGimbalYawRelative, false);
        jiJianNavHandler.handleSideStagePartShotOver(sideIndex(), 2, towerPanoramaRect, null, 100);
        if (isTowerMiddleAndBottomShot) {
            done();
        } else {
            isKeyShotStep = false;
            makeAiDetectReady();
        }
    }

    /**
     * 关键点位参数复位
     */
    private void makeKeyShotReady() throws InterruptedException {
        if (keyShotDetectStartTime == 0) {
            jiJianNavHandler.callForAttention(MaicroVoice.notify_help_touch_key_point_for_detail_shot);
        }
        isKeyShotStep = true;
        isKeyPointShot = false;
        mKeyPointDataList = null;
        makeKeyShotCheckReady();
        ToastUtils.setResultToToast("连接件等关键点位补拍阶段");
        makeAiDetectReady();
        keyShotDetectStartTime = System.currentTimeMillis();
        Log.i(TAG, stagePrefix + " 准备等待关键点位识别");
    }

    /**
     * 切换识别模型，在上一阶段未结束时另起线程切换，缩短时间
     *
     * @param isKeyShot 是否切换成连接件的识别模型
     */
    private void changeAiDetectReady(boolean isKeyShot) {
        if (isKeyShot) {
            isKeyShotStep = true;
        } else {
            isKeyShotStep = false;
        }
        //由于makeAiDetectReady方法中初始化算法模型是同步的，所以需要起个线程。
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    makeAiDetectReady();
                } catch (InterruptedException e) {
                    Log.i(TAG, stagePrefix + " 切换检测模型被中断");
                }
            }
        });
    }


    /**
     * 关键点位辅助参数复位
     */
    private void makeKeyShotCheckReady() {
        keyShotCheckStartTime = System.currentTimeMillis();
        manualTargetPointData = null;
        isKeyShotChecked = false;
        jiJianNavHandler.handleManualHelpTypeSet(getManualType());
    }

    /**
     * 通过人工辅助手段选中关键点位进行补拍
     *
     * @param width
     * @param height
     */
    private void waitKeyLocationFixed(JiJianKeyPointData keyPointData, int width, int height) throws InterruptedException {
        if (!isKeyPointShot) {
            return;
        }
        if (isKeyShotChecked) {
            return;
        }
        if (manualTargetPointData == null || manualTargetPointData.endTime < keyShotCheckStartTime) {
            if (System.currentTimeMillis() - keyShotCheckStartTime > 3000) {
                Log.i(TAG, stagePrefix + " 超过5秒一直未操作，判定无需补拍");
                isKeyShotChecked = true;
            }
        }

        if (manualTargetPointData != null && manualTargetPointData.endTime > keyShotCheckStartTime) {
            if (System.currentTimeMillis() - manualTargetPointData.endTime > 1500) {
                Log.i(TAG, stagePrefix + " 超过3秒未继续操作，判定补拍位置到位");
                isKeyShotChecked = true;
            }
        }
        if (isKeyShotChecked) {
            Log.i(TAG, stagePrefix + " 补拍位置到位,无需再辅助");
            jiJianNavHandler.handleManualHelpTypeSet(getManualType());
            shootTargetKeyPoint(keyPointData);
            return;
        }

        rotateToTargetPoint(width, height);
    }

    /**
     * 启用速度模式旋转云台，角度为当前点按的坐标与中心点的差值
     *
     * @param width
     * @param height
     */
    public void rotateToTargetPoint(int width, int height) {
        if (manualTargetPointData == null) {
            return;
        } else {
            Log.i(TAG, stagePrefix + " 位置纠正data" + GsonUtil.toPrettyFormat(manualTargetPointData));
        }
        if (System.currentTimeMillis() < manualTargetPointData.endTime) {
            Float centerOffsetX = (float) (manualTargetPointData.xp - 0.5) * width;
            Float centerOffsetY = (float) (0.5 - manualTargetPointData.yp) * height;
            AiriaCamera.rotateGimbalBySpeed(centerOffsetY, centerOffsetX, false);
        } else {
            Log.i(TAG, stagePrefix + " 当前时间大于manualTargetPointData有效期");
        }
    }

    /**
     * 关键点位确认后拍照
     */
    public void shootTargetKeyPoint(JiJianKeyPointData keyPointData) throws InterruptedException {
        if (null != AiriaCamera.shootPhotoSync()) {
            jiJianNavHandler.handleClearTrackingView();
            onError("拍照失败");
            return;
        }
        Log.i(TAG, stagePrefix + " 记录关键点框：" + keyPointData.getKeyShotRect());
        currentLineTowerTaskData.updatePhotoInfoList(0, -1, -1,
                AiriaDroneStatus.getDroneStatus().aircraftYaw, currentTowerDirection, -1,
                towerPanoramaRect, 0, 1, keyPointData.getKeyShotRect());
        sleep(1000, stagePrefix + " 等待关键点位复位");
    }


    @Override
    public void checkParams() {
        if (currentLineTowerTaskData == null) {
            onError("数据为空");
        }
    }

    @Override
    public String stageDescription() {
        return isLeftSide ? "左侧拍摄阶段" : "右侧拍摄阶段";
    }

    @Override
    public ManualHelpType getManualType() {
        return isLocationSafetyChecked ? (isKeyShotChecked ? ManualHelpType.NONE : ManualHelpType.DragTarget) :
                ManualHelpType.DrawTargetPath;
    }

    @Override
    public int sideIndex() {
        if (isLeftSide) {
            return 4;
        } else {
            return 3;
        }
    }
}
