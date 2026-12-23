package com.fczw.aipatrol.autopilot.shudian.kuaixun.stage;

import com.airia.drone.application.App;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaGridLinePhotoController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunNavHandler;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunTaskManager;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerHeadAndSideLocation;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.TowerLocationType;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

/**
 * 塔侧面包含左右拍照阶段控制类
 */
public class KuaiXunShotStage extends KuaiXunBaseNavStage {

    private KuaiXunTowerHeadAndSideLocation sideTowerHeadAndSideLocation;
    private double safeAlt;
    private double pitchAngleW;
    private boolean isTowerBodyOk = false;
    private boolean isTowerBodyGimbalPitchSet = false;
    private boolean isTowerPedestalOk = false;
    private boolean isTowerPedestalGimbalPitchSet = false;
    private double nextTowerDirectionAngle;
    private long towerBodyStartTime = 0;
    private long towerPedestalStartTime = 0;

    private List<Result> tmpResultList = new ArrayList<>();
    private float towerHeadDiffHeight;
    private double towerHeadRelativeAlt;


    //竖直移动，deadDate时间系数
    private static final int VERTICAL_SPEED_RATION = 5;

    private PointSimpleData topSafePoint;

    public KuaiXunShotStage(int[] needed_labels, KuaiXunNavSetting kuaiXunNavSetting, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, kuaiXunNavSetting);
        currentLineTowerTaskData = lineTowerTaskData;
        safeAlt = kuaiXunNavSetting.getCurrentSafeRelativeAlt();
        pitchAngleW = kuaiXunNavSetting.getPitchAngleW();
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        if (kuaiXunNavHandler.getCurrentTowerSideShootStrategy().shootSide == -1) {
            return;
        } else if (kuaiXunNavHandler.getCurrentTowerSideShootStrategy().shootSide == 0) {
            KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.fly_to_tower_right_jijian);
        } else {
            KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.fly_to_tower_left_jijian);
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
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
    }

    private void setNextTowerData() {
        String towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
        //预写下一基塔的数据
        currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
        currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
        LineTowerTaskData.setNextTowerName(towerName, currentLineTowerTaskData);
        currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
        currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
    }

    @Override
    public void enter() throws InterruptedException {
        stagePrefix = stageDescription();
        super.enter();
        kuaiXunNavSetting.setDetectFlag(0);
        nextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
        if (kuaiXunNavHandler.getCurrentTowerSideShootStrategy().shootSide == -1) {
            KuaiXunTaskManager.refreshTowerInCloud(currentLineTowerTaskData);
            currentLineTowerTaskData.setTowerCount(currentLineTowerTaskData.getTowerCount() + 1);
            if (!currentLineTowerTaskData.isWayPointFlyToTower()) {
                // 前进到塔正上方（防止重复巡塔） 并 朝向下一级塔
                moveForwardByVelocity(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude,
                        Math.abs(DISTANCE_BACK_PANORAMA), 1.0, 45_000L + System.currentTimeMillis());
                if (Math.abs(nextTowerDirectionAngle) <= 180) {
                    rotateAircraftHead(nextTowerDirectionAngle, 100_000L + System.currentTimeMillis());
                }
                setNextTowerData();
            } else {
                if (currentLineTowerTaskData.getCurrentTowerIndex() == currentLineTowerTaskData.getParamLineTowerDataList().size() - 1) {
                    stagePrefix = currentLineTowerTaskData.getTower_no() + " 巡检结束返航";
                    Log.i(TAG, stagePrefix + " 准备返航");
                    goHome();
                } else {
                    rotateAircraftHead(nextTowerDirectionAngle, 100_000 + System.currentTimeMillis());
                    Log.i(TAG, stagePrefix + " 预写下一基塔的数据");
                    currentLineTowerTaskData.setCurrentTowerIndex(currentLineTowerTaskData.getCurrentTowerIndex() + 1);
                    currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerName());
                    //预写下一基塔的数据
                    currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
                    currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
                    currentLineTowerTaskData.getTmpNavTpd().setTowerName(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerName());
                    Log.i(TAG, stagePrefix + " currentTowerIndex:" + currentLineTowerTaskData.getCurrentTowerIndex() + ",getTower_no:" + currentLineTowerTaskData.getTower_no());
                    stagePrefix = currentLineTowerTaskData.getTower_no() + " 即将飞塔阶段";
                }
            }
            done();
            return;
        }
        sideTowerHeadAndSideLocation = currentLineTowerTaskData.getTowerHeadAndSideLocation();
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        boolean needMoveByVelocity = true;
        if (AiriaDroneStatus.getDroneStatus().rtkUsed) {
            try {
                AiProvider.isSpeedControlWorked = false;
                String result = moveToTargetPointByWp(
                        sideTowerHeadAndSideLocation.getLocationCoordinate2D().getLatitude(),
                        sideTowerHeadAndSideLocation.getLocationCoordinate2D().getLongitude(),
                        currentLineTowerTaskData.getCurrentTowerDroneLocation().relativeAlt,
                        sideTowerHeadAndSideLocation.getShotHead(),
                        -90, 6, currentLineTowerTaskData.getCurrentTowerDroneLocation().relativeAlt,
                        false, false, 50_000L + System.currentTimeMillis(), false);
                if (result == null) {
                    needMoveByVelocity = false;
                }
            } catch (InterruptedException e) {
                onError("航点飞行被中断");
                return;
            }
        }
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (needMoveByVelocity) {
            //Todo 1.改为位移方法 飞往右侧  start
            //1.计算飞行距离
            //根据直角公式计算斜边
            double moveDistanceInMeters = Math.sqrt(Math.pow(sideTowerHeadAndSideLocation.getDistanceTowerTopCenter(), 2) + Math.pow(DISTANCE_BACK_PANORAMA, 2));

            //2.计算飞机移动航向角
            double tan = Math.abs(DISTANCE_BACK_PANORAMA) / sideTowerHeadAndSideLocation.getDistanceTowerTopCenter();
            double rltAngle = Math.atan(tan) * 180 / Math.PI;

            boolean shootRight = (kuaiXunNavHandler.getCurrentTowerSideShootStrategy().shootSide == 0);
            String sideDes = (shootRight ? "右侧" : "左侧");
            Log.i(TAG, String.format("%s，角度=%s", sideDes, rltAngle));

            //3.位移
            try {
                Log.i(TAG, String.format("%s，飞向方向：%s,飞行距离：%s,+结束航向：%s", sideDes, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + rltAngle), moveDistanceInMeters, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90)));

                if (shootRight) {
                    moveRFLBSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + rltAngle), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90), moveDistanceInMeters, -90);
                } else {
                    moveRFLBSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - rltAngle), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90), moveDistanceInMeters, -90);
                }
            } catch (InterruptedException e) {
                Log.e(TAG, String.format("飞向塔%s被中断", sideDes));
                onError(String.format("飞向塔%s被中断", sideDes));
                return;
            }
        }

        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        topSafePoint = getCurrentPointSimpleData("安全点", false);
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(topSafePoint);
        checkSpeedControl();
        AiProvider.isSpeedControlWorked = true;
        /**
         * 由于在塔顶的时候会下降到合适高度，路点模式又会上升到安全高度，所以下降的高度需要加上安全高度和塔顶合适高度差
         */
        towerHeadDiffHeight = (float) (/*(safeAlt - currentLineTowerTaskData.getCurrentTowerDroneLocation().relativeAlt) +*/ (float) currentLineTowerTaskData.getHeightToTowerTop() + (float) currentLineTowerTaskData.getTowerHeadHeight());
        towerHeadRelativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt - towerHeadDiffHeight;
        Log.i(TAG, stagePrefix + " towerHeadDiffHeight:" + towerHeadDiffHeight + ";towerHeadRelativeAlt:" + towerHeadRelativeAlt);
        moveUpByVelocity(-towerHeadDiffHeight, 1, Math.round(Math.max(Math.abs(towerHeadDiffHeight), Math.abs(towerHeadRelativeAlt)) * VERTICAL_SPEED_RATION) * 1_000L + System.currentTimeMillis());
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        takeChannelPhoto();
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
        this.width = width;
        this.height = height;
        if (detectResults != null) {
            tmpResultList.clear();
            tmpResultList.addAll(detectResults);
        }
        takeTowerBodyPhoto(detectResults);
        takeTowerPedestalPhoto(detectResults);
    }


    /**
     * 拍直线塔通道的话，航向角偏移为70°左右，云台俯仰角为-15°左右
     * 现改为电线前进和后退方向的机头角度偏向导线侧20°，再转头到拍照机头角度
     */
    private void takeChannelPhoto() throws InterruptedException {
        stagePrefix = stageDescription() + " 拍通道阶段";
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍通道");
        hover();
        AiriaRcButtonController.gimbalCenter();
        sleep(500, stagePrefix + " 等待云台回中");
        if (KuaiXunNavHandler.getInstance().getCurrentTowerSideShootStrategy().towerLocationType != TowerLocationType.TOWER_LOCATION_TYPE_END.type) {
            double forwardHead = kuaiXunNavHandler.getCurrentTowerSideShootStrategy().shootSide == 0 ? currentLineTowerTaskData.getForwardMoveDirectionAngle() - 15 : currentLineTowerTaskData.getForwardMoveDirectionAngle() + 15;
            rotateAircraftHead(getFixedIncludedAngle(forwardHead), 100_000 + System.currentTimeMillis());
            rotateGimbalPitch(currentLineTowerTaskData.getForwardGimbalPitch() == null ? 0 : currentLineTowerTaskData.getForwardGimbalPitch());
            sleep(500, stagePrefix + " 等待云台到位");
            AiriaCamera.setShootModeSync();
            String tongDaoName = currentLineTowerTaskData.isTowerNoOrderIncreasing() ? "前侧通道" : "后侧通道";
            PointSimpleData pointSimpleData = getCurrentPointSimpleData(tongDaoName, true);
            String result = AiriaCamera.shootPhotoSyncBetter();
            if (result != null) {
                KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                onError(tongDaoName + result);
                return;
            }
            currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
            refreshCurrentCount();
            ToastUtils.setResultToToast(tongDaoName + "拍照完成");
        }
        if (KuaiXunNavHandler.getInstance().getCurrentTowerSideShootStrategy().towerLocationType != TowerLocationType.TOWER_LOCATION_TYPE_START.type) {
            double backwardHead = kuaiXunNavHandler.getCurrentTowerSideShootStrategy().shootSide == 0 ? currentLineTowerTaskData.getBackwardMoveDirectionAngle() + 15 : currentLineTowerTaskData.getBackwardMoveDirectionAngle() - 15;
            rotateAircraftHead(getFixedIncludedAngle(backwardHead), 100_000 + System.currentTimeMillis());
            rotateGimbalPitch(currentLineTowerTaskData.getBackwardGimbalPitch() == null ? 0 : currentLineTowerTaskData.getBackwardGimbalPitch());
            sleep(500, stagePrefix + " 等待云台到位");
            String tongDaoName = currentLineTowerTaskData.isTowerNoOrderIncreasing() ? "后侧通道" : "前侧通道";
            PointSimpleData pointSimpleData1 = getCurrentPointSimpleData(tongDaoName, true);
            String result1 = AiriaCamera.shootPhotoSyncBetter();
            if (result1 != null) {
                KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                onError(tongDaoName + result1);
                return;
            }
            currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData1);
            refreshCurrentCount();
            ToastUtils.setResultToToast(tongDaoName + "拍照完成");
        }
        rotateAircraftHead(sideTowerHeadAndSideLocation.getShotHead(), 100_000 + System.currentTimeMillis());
        AiriaRcButtonController.gimbalCenter();
        sleep(500, stagePrefix + " 等待云台回中");
    }

    private float gimbalPitch4ShotPedestal = 181;

    private void takeTowerBodyPhoto(List<Result> results) throws InterruptedException {
        if (isTowerBodyOk) {
            return;
        }
        stagePrefix = stageDescription() + " 识别塔身阶段";
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍塔身");
        if (!isTowerBodyGimbalPitchSet) {
            AiriaCamera.forceRotateGimbal((float) kuaiXunNavHandler.getCurrentTowerSideShootStrategy().gimbalPitchForTaShen);
            Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
            isTowerBodyGimbalPitchSet = true;
            sleep(1000, stagePrefix + " 等待云台-20到位");
            return;
        }
        checkSpeedControl();
        hover();
        if (towerBodyStartTime == 0) {
            towerBodyStartTime = System.currentTimeMillis();
        }
        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
        } else {
            Result closedTowerBodyResult = null;
            Result closedTowerPedestalResult = null;
            for (Result result : results) {
                Log.i(TAG, stagePrefix + " result:" + result);
                if (result.label == 7 && (result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 60) && result.isTargetRectCrossCenterYOfView(height)) {
                    if (closedTowerBodyResult == null) {
                        closedTowerBodyResult = result;
                    } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerBodyResult, width)) {
                        closedTowerBodyResult = result;
                    }
                }
                if (result.label == 8) {
                    if (closedTowerPedestalResult == null) {
                        closedTowerPedestalResult = result;
                    } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerPedestalResult, width)) {
                        closedTowerPedestalResult = result;
                    }
                }
            }

            if (closedTowerPedestalResult != null) {
                double diff = (closedTowerPedestalResult.getCenterY() - height / 2F) / height * pitchAngleW;
                gimbalPitch4ShotPedestal = (float) (AiriaDroneStatus.getDroneStatus().gimbalPitch - diff);
                Log.i(TAG, stagePrefix + "计算塔基云台角度，根据塔基中心: " + gimbalPitch4ShotPedestal);
            } else if (closedTowerBodyResult != null) {
                // 取塔身的底部
                if (height - closedTowerBodyResult.y2 > 20) {
                    double diff = (closedTowerBodyResult.y2 - height / 2F) / height * pitchAngleW;
                    gimbalPitch4ShotPedestal = (float) (AiriaDroneStatus.getDroneStatus().gimbalPitch - diff);
                    Log.i(TAG, stagePrefix + "计算塔基云台角度，根据塔身底部: " + gimbalPitch4ShotPedestal);
                }
            }
            if (closedTowerBodyResult != null) {
                Log.i(TAG, stagePrefix + " 识别到 塔身" + closedTowerBodyResult);
                takeTowerBodyPhoto();
            } else {
                Log.i(TAG, stagePrefix + " 未识别到目标 ");
            }
        }
        if (!isTowerBodyOk && System.currentTimeMillis() - towerBodyStartTime > 4000) {
            takeTowerBodyPhoto();
        }
    }

    private void takeTowerPedestalPhoto(List<Result> results) throws InterruptedException {
        if (!isTowerBodyOk) {
            return;
        }
        if (isTowerPedestalOk) {
            return;
        }
        stagePrefix = stageDescription() + " 识别塔基阶段";
        KuaiXunNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍塔基");
        if (!isTowerPedestalGimbalPitchSet) {
            float gimbalPitchForTaJi = (float) kuaiXunNavHandler.getCurrentTowerSideShootStrategy().gimbalPitchForTaJi;
            if (gimbalPitch4ShotPedestal != 181) {
                gimbalPitchForTaJi = gimbalPitch4ShotPedestal;
            }
            AiriaCamera.forceRotateGimbal(gimbalPitchForTaJi);
            Log.i(TAG, stagePrefix + " 初始调整云台位置，丢弃前一帧 ");
            isTowerPedestalGimbalPitchSet = true;
            sleep(1000, stagePrefix + " 等待云台回中");
            return;
        }
        checkSpeedControl();
        hover();
        if (towerPedestalStartTime == 0) {
            towerPedestalStartTime = System.currentTimeMillis();
        }
        if (results == null || results.isEmpty()) {
            Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
        } else {
            Result closedTowerPedestalResult = null;
            for (Result result : results) {
                Log.i(TAG, stagePrefix + " result:" + result);
                if (result.label == 8 && (result.isTargetRectCrossCenterXOfView(width) || Math.abs(result.getCenterX() - (float) width / 2) < 60)) {
                    if (closedTowerPedestalResult == null) {
                        closedTowerPedestalResult = result;
                    } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerPedestalResult, width)) {
                        closedTowerPedestalResult = result;
                    }
                }
            }

            if (closedTowerPedestalResult != null) {
                Log.i(TAG, stagePrefix + " 识别到塔基 " + closedTowerPedestalResult);
                float maxScale = Math.max(closedTowerPedestalResult.getWidth() / width,
                        closedTowerPedestalResult.getHeight() / height);
                takeTowerPedestalPhoto(closedTowerPedestalResult, maxScale);
            } else {
                Log.i(TAG, stagePrefix + " 未识别到目标 ");
            }
        }
        if (!isTowerPedestalOk && System.currentTimeMillis() - towerPedestalStartTime > 4000) {
            takeTowerPedestalPhoto(null, 1);
        }
    }

    private void takeTowerBodyPhoto() throws InterruptedException {
        stagePrefix = stageDescription() + " 拍塔身阶段";
        isTowerBodyOk = true;
        kuaiXunNavHandler.handleClearTrackingView();
        AiriaCamera.setShootModeAsync();
        sleep(500, stagePrefix + " 等待拍塔身");
        PointSimpleData pointSimpleData = getCurrentPointSimpleData("塔身", true);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError("塔身" + result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
        ToastUtils.setResultToToast("塔身拍摄完成");
    }

    private void takeTowerPedestalPhoto(Result closedTowerPedestalResult, double scale) throws InterruptedException {
        stagePrefix = stageDescription() + " 拍塔基阶段";
        isTowerPedestalOk = true;
        kuaiXunNavHandler.handleClearTrackingView();
        AiriaCamera.setShootModeAsync();
        if (closedTowerPedestalResult != null && scale < 0.28) {
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.ZOOM_CAMERA);
            AiriaGridLinePhotoController.setTargetRatiosZoomSource(kuaiXunNavHandler.getCurrentTowerSideShootStrategy().pedestalZoomRatios);
            identifyAndRectifyTarget(tmpResultList, 8);
        }
        sleep(500, stagePrefix + " 等待拍塔基");
        PointSimpleData pointSimpleData = getCurrentPointSimpleData("塔基", true);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            KuaiXunNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError("塔基" + result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
        ToastUtils.setResultToToast("塔基拍摄完成");
        flyBackToTowerTopCenter();
    }

    private void flyBackToTowerTopCenter() throws InterruptedException {
        stagePrefix = currentLineTowerTaskData.getTower_no() + " 返回塔顶阶段";
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        boolean needMoveByVelocity = true;
        if (AiriaDroneStatus.getDroneStatus().rtkUsed) {
            try {
                AiProvider.isSpeedControlWorked = false;
                String result = moveToTargetPointByWp(
                        currentLineTowerTaskData.getCurrentTowerDroneLocation().latitude,
                        currentLineTowerTaskData.getCurrentTowerDroneLocation().longitude,
                        currentLineTowerTaskData.getCurrentTowerDroneLocation().relativeAlt,
                        nextTowerDirectionAngle,
                        -90, 6, currentLineTowerTaskData.getCurrentTowerDroneLocation().relativeAlt,
                        false, false, 50_000L + System.currentTimeMillis(), false);
                if (result == null) {
                    needMoveByVelocity = false;
                }
            } catch (InterruptedException e) {
                onError("航点飞行被中断");
                return;
            }
        }
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }

        if (needMoveByVelocity) {
            //Todo 2.改为位移方法  ，飞往塔顶中心 start
            //1.先往上飞
            Log.e(TAG, "往上飞：" + towerHeadDiffHeight);
            moveUpByVelocity(towerHeadDiffHeight, 1, Math.round(Math.max(Math.abs(towerHeadDiffHeight), Math.abs(towerHeadRelativeAlt)) * VERTICAL_SPEED_RATION) * 1_000L + System.currentTimeMillis());
            //2.水平飞向塔顶中心
            //2.1.计算飞行距离
            double moveDistanceInMeters = sideTowerHeadAndSideLocation.getDistanceTowerTopCenter();

            //2.3.位移
            try {
                Log.i(TAG, stagePrefix + " 飞向方向：" + getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw) + ",飞行距离：" + moveDistanceInMeters + ",+下一个塔方向：" + nextTowerDirectionAngle);
                moveRFLBSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw), nextTowerDirectionAngle, moveDistanceInMeters, -90);
            } catch (InterruptedException e) {
                Log.e(TAG, "飞向塔中心被中断");
                onError("飞向塔中心被中断");
                return;
            }
        }
        //Todo 2.改为位移方法  ，飞往塔顶中心 end

        AiriaCamera.forceRotateGimbal(-5f);
        AiProvider.isSpeedControlWorked = true;
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(topSafePoint.getCopy());
        PointSimpleData pointSimpleData = getCurrentPointSimpleData("安全点", false);
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        KuaiXunTaskManager.refreshTowerInCloud(currentLineTowerTaskData);
        currentLineTowerTaskData.setTowerCount(currentLineTowerTaskData.getTowerCount() + 1);
        if (currentLineTowerTaskData.isWayPointFlyToTower()) {
            //当前杆塔为最后一基塔则返航，否则将index+1
            if (currentLineTowerTaskData.getCurrentTowerIndex() == currentLineTowerTaskData.getParamLineTowerDataList().size() - 1) {
                stagePrefix = currentLineTowerTaskData.getTower_no() + " 巡检结束返航";
                Log.i(TAG, stagePrefix + " 准备返航");
                goHome();
            } else {
                rotateAircraftHead(nextTowerDirectionAngle, 100_000 + System.currentTimeMillis());
                Log.i(TAG, stagePrefix + " 预写下一基塔的数据");
                currentLineTowerTaskData.setCurrentTowerIndex(currentLineTowerTaskData.getCurrentTowerIndex() + 1);
                currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerName());
                //预写下一基塔的数据
                currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
                currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
                currentLineTowerTaskData.getTmpNavTpd().setTowerName(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerName());
                Log.i(TAG, stagePrefix + " currentTowerIndex:" + currentLineTowerTaskData.getCurrentTowerIndex() + ",getTower_no:" + currentLineTowerTaskData.getTower_no());
                stagePrefix = currentLineTowerTaskData.getTower_no() + " 即将飞塔阶段";
            }
        } else {
            rotateAircraftHead(nextTowerDirectionAngle, 100_000 + System.currentTimeMillis());
            setNextTowerData();
        }

        Log.i(TAG, stagePrefix + " 杆塔巡检结束,当前机头：" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
        done();
    }

    private void goHome() throws InterruptedException {
        LineParamData.LineTowerData currentLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex());
        double aircraftYaw = WayPointKit.getA(
                Double.parseDouble(currentLineTowerData.getTowerLat()),
                Double.parseDouble(currentLineTowerData.getTowerLon()),
                AiriaDroneStatus.getDroneStatus().homeLocation.getLatitude(),
                AiriaDroneStatus.getDroneStatus().homeLocation.getLongitude()

        );
        if (currentLineTowerTaskData.getCurrentTowerIndex() > 0) {
            LineParamData.LineTowerData preLineTowerData = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex() - 1);
            aircraftYaw = WayPointKit.getA(
                    Double.parseDouble(currentLineTowerData.getTowerLat()),
                    Double.parseDouble(currentLineTowerData.getTowerLon()),
                    Double.parseDouble(preLineTowerData.getTowerLat()),
                    Double.parseDouble(preLineTowerData.getTowerLon())
            );
        }
        Log.i(TAG, stagePrefix + " 提前转向上基塔方向：" + aircraftYaw);
        rotateAircraftHead(aircraftYaw, 100_000 + System.currentTimeMillis());
        KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.task_finish_wp_go_home);
        stagePrefix = "返航阶段";
        try {
            AiProvider.isSpeedControlWorked = false;
            String result = goHomeByWp(15);
            Log.i(TAG, stagePrefix + "返航结果：" + result);
        } catch (InterruptedException e) {
            onError("航点飞行被中断");
            return;
        }
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
    }


    /**
     * 移动到指定点位
     *
     * @param headToPosition       沿前进方向的机头角度，为了安全，需要机头方向与前进方向一致
     * @param headToShot           到达拍照位置后的拍照机头角度
     * @param moveDistanceInMeters 移动距离
     * @param targetPitch          到达点位后的云台俯仰角度
     */
    private void moveRFLBSide(double headToPosition, double headToShot, double moveDistanceInMeters, float targetPitch) throws InterruptedException {
        //调整机头
        rotateAircraftHead(headToPosition, 100_000 + System.currentTimeMillis());
        //往前走时云台朝前
        AiriaCamera.forceRotateGimbal(0);
        moveForward(moveDistanceInMeters);
        rotateAircraftHead(headToShot, 100_000 + System.currentTimeMillis());
        rotateGimbalPitch(targetPitch);
    }

    @Override
    public void checkParams() {

    }

    @Override
    public String stageDescription() {
        return currentLineTowerTaskData.getTower_no() + " 下降拍照阶段 ";
    }

    @Override
    public void manualTouchStart() {

    }

    @Override
    public ManualHelpType getManualType() {
        return ManualHelpType.NONE;
    }

}
