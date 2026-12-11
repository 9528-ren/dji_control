package com.fczw.aipatrol.autopilot.peiwang.stage;

import static com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler.OBSTACLE_DIRECTION_DOWNWARD;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShootPointLocation;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.AIPhotoRecorder;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.v5.common.utils.GpsUtils;

/**
 * 本阶段目标：
 * 采用速度控制，完成上侧，前后左右四侧，通道侧六张方位照片的拍摄
 */
public class PeiWangTreeObstaclesTowerShotStage extends BaseNavStage {

    private double nextTowerDirectionAngle;
    private boolean upShot = false, rightShot = false, rightBackShot = false, frontShot = false, leftShot = false, leftBackShot = false, backShot = false, nextShot = false;
    //用于处理侧边拍照飞行失败拍照失败的异常情况：如果侧边拍照失败，则不进行侧边的设备等拍照，非RTK情况各个方位的角度计算依据也要做相应的调整
    private boolean rightShotFail = false, rightBackShotFail = false, frontShotFail = false, leftShotFail = false, leftBackShotFail = false, backShotFail = false;
    private Thread threadForNavGoSHotting = null;
    private float RelativeAltToTowerTop = 2.7f;
    private double ShotAngleToTower1 = 90;
    private double ShotAngleToTower2 = 90;
    private double ShotDistanceToTowerInM = 2.2;
    private double ShotDistance = 1;
    private double ShotDistanceToTowerInM1 = 2.2;
    private double ShotDistanceToTowerInM2 = 2.2;
    private double DistanceForNextTower = 1.2;
    private double GimbalAngle = -35;
    private TowerShootPointLocation leftPoint, rightPoint, frontPoint, backPoint, leftBackPoint, rightBackPoint;

    public PeiWangTreeObstaclesTowerShotStage(int[] needed_labels, PeiWangNavSetting peiWangNavSetting, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, peiWangNavSetting);
        this.currentLineTowerTaskData = lineTowerTaskData;
        this.yawAngleW = peiWangNavSetting.getYawAngleW();
        this.pitchAngleW = peiWangNavSetting.getPitchAngleW();
        this.ShotDistanceToTowerInM = peiWangNavSetting.getPeiWangShotDistance();
        this.ShotDistanceToTowerInM1 = Math.sqrt(ShotDistanceToTowerInM * ShotDistanceToTowerInM + ShotDistance * ShotDistance);
        this.ShotDistanceToTowerInM2 = Math.sqrt(ShotDistanceToTowerInM * ShotDistanceToTowerInM + 4 * ShotDistance * ShotDistance);
        this.ShotAngleToTower1 = Math.toDegrees(Math.atan(ShotDistance / ShotDistanceToTowerInM));
        this.ShotAngleToTower2 = Math.toDegrees(Math.atan((2 * ShotDistance) / ShotDistanceToTowerInM));
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        stagePrefix = getCurrentStagePrefix();
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        nextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
        isPointMove = isFixedRtk();

        /*//处理拍照点位
        if (peiWangNavSetting.isTdOnly()) {
            peiWangNavHandler.getCurrentTowerShotStrategy().shootRight = false;
            peiWangNavHandler.getCurrentTowerShotStrategy().shootFront = false;
            peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft = false;
            peiWangNavHandler.getCurrentTowerShotStrategy().shootBack = false;

            peiWangNavHandler.getCurrentTowerShotStrategy().shootTowerNo = false;
            peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi = false;
            peiWangNavHandler.getCurrentTowerShotStrategy().shootNextTower = true;
        } else {
            peiWangNavHandler.getCurrentTowerShotStrategy().shootNextTower = !peiWangNavSetting.isNotTd();
        }*/

        //考虑到位移控制安全，单独做控制，然后到达各方位拍照位置后，借助缓存的最新识别结果来纠偏
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    threadForNavGoSHotting = Thread.currentThread();
                    Log.i(TAG, stagePrefix + peiWangNavHandler.getCurrentTowerShotStrategy().towerName + "当前拍照策略 " +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().jump ? "跳过本塔 " : "选取本塔 ") +
                            ("拍照数量:" + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount) +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown ? " 允许逼近塔顶 " : "不允许逼近塔顶 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootRight ? "允许拍右侧 " : "不允许拍右侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi ? "允许拍变压器 " : "不允许拍变压器 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootFront ? "允许拍前侧 " : "不允许拍前侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootBack ? "允许拍后侧 " : "不允许拍后侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootNextTower ? ("需要拍通道,拍摄角度： " + peiWangNavHandler.getCurrentTowerShotStrategy().nextTowerPitch) : "不需要拍通道 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft ? "允许拍左侧 " : "不允许拍左侧 "));
                    float downwardObstacleDistance = peiWangNavHandler.getObstacleDistance(OBSTACLE_DIRECTION_DOWNWARD);
                    if (downwardObstacleDistance != -1 && downwardObstacleDistance < RelativeAltToTowerTop) {
                        RelativeAltToTowerTop = downwardObstacleDistance;
                    }
                    Log.i(TAG, "RelativeAltToTowerTop:" + RelativeAltToTowerTop);
                    PeiWangNavHandler.getInstance().handleTowerInfoFixed(RelativeAltToTowerTop, peiWangNavHandler.getCurrentTowerShotStrategy());
                    String towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
                    PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerName(towerName);
                    refreshShootCount();
                    PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerShoot("0/" + shootCount);
                    //创建一个list用于收集AI导航点位，这个可以和后续点位做对比
                    currentLineTowerTaskData.getCurrentTowerAIPoints().clear();
                    currentLineTowerTaskData.setUpdateNextTower(false);
                    if (!peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
//                        stagePrefix = stageDescription() + " 俯视拍塔顶 ";
//                        PeiWangNavHandler.getInstance().uxNotifyStageChanged(stagePrefix);
//                        Log.i(TAG, stagePrefix);
                        AIPhotoRecorder.shotPointPacks.clear();
                        rotateAircraftHead(nextTowerDirectionAngle, 100_000 + System.currentTimeMillis());
                        towerTopPointSimpleData = getCurrentPointSimpleData("塔头上侧", false, null);
//                        String result = AiriaCamera.shootPhotoSyncBetter();
//                        if (result != null) {
//                            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
//                            onError(result);
//                            return;
//                        }
//                        currentLineTowerTaskData.getCurrentTowerAIPoints().add(towerTopPointSimpleData);
//                        refreshCurrentCount();
//                        double currentHead = AiriaDroneStatus.getDroneStatus().aircraftYaw;
//                        upShot = true;
                        if (peiWangNavSetting.isNeedShotOthers()) {
                            GimbalAngle = gimbalAdjusted();
                            getAllPointLocationso4TreeObstacles();
                            //从左到右依次拍5个点
                            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft) {
                                stagePrefix = stageDescription() + " 拍左侧 ";
                                Log.i(TAG, stagePrefix);
                                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_left);
                                if (isPointMove) {
                                    shootLLBRRSideByLocation(leftPoint, "塔头左侧");
                                } else {
                                    shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - (180 - ShotAngleToTower2))
                                            , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                            , ShotDistanceToTowerInM2, "塔头左侧");
                                }
                                if (!leftShotFail) {
                                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
                                        shotSheBeiResultDataList.clear();
                                        PeiWangNavHandler.getInstance().setShootTowerDevice(true);
                                        stagePrefix = stageDescription() + " 变压器左上侧 ";
                                        Log.i(TAG, stagePrefix);
                                        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                        shootTaShangSheBei();
                                    }
                                    PeiWangNavHandler.getInstance().setShootTowerDevice(false);
                                    leftShot = true;
                                }
                            }
                            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft) {
                                stagePrefix = stageDescription() + " 拍左后侧 ";
                                Log.i(TAG, stagePrefix);
                                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_left);
                                if (isPointMove) {
                                    shootLLBRRSideByLocation(leftBackPoint, "塔头左后侧");
                                } else {
                                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft && leftShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , ShotDistance, "塔头左后侧");
                                    } else {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - (180 - ShotAngleToTower1))
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , ShotDistanceToTowerInM1, "塔头左后侧");
                                    }
                                }
                                if (!leftBackShotFail) {
                                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
                                        shotSheBeiResultDataList.clear();
                                        PeiWangNavHandler.getInstance().setShootTowerDevice(true);
                                        stagePrefix = stageDescription() + " 变压器左上侧 ";
                                        Log.i(TAG, stagePrefix);
                                        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                        shootTaShangSheBei();
                                    }
                                    PeiWangNavHandler.getInstance().setShootTowerDevice(false);
                                    leftBackShot = true;
                                }
                            }
                            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBack) {
                                stagePrefix = stageDescription() + " 拍后侧 ";
                                Log.i(TAG, stagePrefix);
                                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_back);
                                if (isPointMove) {
                                    shootLLBRRSideByLocation(backPoint, "塔头后侧");
                                } else {
                                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft && leftBackShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , ShotDistance, "塔头后侧");
                                    } else if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft && leftShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , 2 * ShotDistance, "塔头后侧");
                                    } else {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 180)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , ShotDistanceToTowerInM, "塔头后侧");
                                    }
                                }
                                if (!backShotFail) {
                                    backShot = true;
                                }
                            }

                            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRight) {
                                stagePrefix = stageDescription() + " 拍右后侧 ";
                                Log.i(TAG, stagePrefix);
                                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_right);
                                if (isPointMove) {
                                    shootLLBRRSideByLocation(rightBackPoint, "塔头右后侧");
                                } else {
                                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBack && backShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , ShotDistance, "塔头右后侧");
                                    } else if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft && leftBackShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , 2 * ShotDistance, "塔头右后侧");
                                    } else if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft && leftShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , 3 * ShotDistance, "塔头右后侧");
                                    } else {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + (180 - ShotAngleToTower1))
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , ShotDistanceToTowerInM1, "塔头右后侧");
                                    }
                                }
                                if (!rightBackShotFail) {
                                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
                                        shotSheBeiResultDataList.clear();
                                        PeiWangNavHandler.getInstance().setShootTowerDevice(true);
                                        stagePrefix = stageDescription() + " 变压器右上侧 ";
                                        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                        Log.i(TAG, stagePrefix);
                                        shootTaShangSheBei();
                                    }
                                    PeiWangNavHandler.getInstance().setShootTowerDevice(false);
                                    rightBackShot = true;
                                }
                            }

                            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRight) {
                                stagePrefix = stageDescription() + " 拍右侧 ";
                                Log.i(TAG, stagePrefix);
                                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_right);
                                if (isPointMove) {
                                    shootLLBRRSideByLocation(rightPoint, "塔头右侧");
                                } else {
                                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRight && rightBackShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , ShotDistance, "塔头右侧");
                                    } else if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBack && backShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , 2 * ShotDistance, "塔头右侧");
                                    } else if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft && leftBackShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , 3 * ShotDistance, "塔头右侧");
                                    } else if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft && leftShot) {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , 4 * ShotDistance, "塔头右侧");
                                    } else {
                                        shootLLBRRSide(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + (180 - ShotAngleToTower2))
                                                , getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)
                                                , ShotDistanceToTowerInM2, "塔头右侧");
                                    }
                                }
                                if (!rightShotFail) {
                                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
                                        shotSheBeiResultDataList.clear();
                                        PeiWangNavHandler.getInstance().setShootTowerDevice(true);
                                        stagePrefix = stageDescription() + " 变压器右上侧 ";
                                        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(stagePrefix);
                                        Log.i(TAG, stagePrefix);
                                        shootTaShangSheBei();
                                    }
                                    PeiWangNavHandler.getInstance().setShootTowerDevice(false);
                                    rightShot = true;
                                }
                            }
                        }

                        //信息更新要比拍照动作快，拍照信息来不及更新，因此延时等待一下
                        Thread.sleep(2 * 1000);
                        PeiwangTaskManager.refreshTowerInCloud(currentLineTowerTaskData);
                        currentLineTowerTaskData.setTowerCount(currentLineTowerTaskData.getTowerCount() + 1);

                        peiWangNavSetting.setManualAddPoint(-1);
                        if (peiWangNavSetting.isNeedManualShoot()) {
                            chooseTowerManualAddPoint();
                        }
                        if (peiWangNavSetting.getManualAddPoint() == 1) {
                            PeiWangNavHandler.getInstance().setManualAddPointStage(true);
                            while (PeiWangNavHandler.getInstance().isManualAddPointStage()) {
                                AiProvider.isSpeedControlWorked = false;
                                sleep(1000, stagePrefix + "手动补拍阶段等待中");
                            }
                            checkSpeedControl();
                            AiProvider.isSpeedControlWorked = true;
                            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.be_careful_to_go_up, MaicroVoice.be_careful_to_go_up.description);
                            AiriaCamera.Companion.setFocalLengthByMultipleSync(1);
                            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
                            double diffHeight = towerTopPointSimpleData.getRelativeAlt() - AiriaDroneStatus.getDroneStatus().relativeAlt;
                            moveUpByVelocity(diffHeight, 0.2, 30_000 + System.currentTimeMillis());
                            PointSimpleData pointSimpleData1 = getCurrentPointSimpleData("安全点", false, towerTopPointSimpleData.getAlt());
                            currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData1);
                            moveTargetPointByVelocity(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
                            PointSimpleData pointSimpleData2 = getCurrentPointSimpleData("安全点", false, towerTopPointSimpleData.getAlt());
                            currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData2);
                            if (!peiWangNavHandler.isNextTowerNear()) {
                                if (peiWangNavHandler.getCurrentTowerShotStrategy().shootNextTower) {
                                    moveUpByVelocity(1.2, 0.5, 8_000 + System.currentTimeMillis());
                                } else {
                                    moveUpByVelocity(3, 0.5, 8_000 + System.currentTimeMillis());
                                }
                            }
                        } else {
                            needDrawAiResult = false;
                            checkAndDoActionIfNextTowerNear();
                            if (!peiWangNavHandler.isNextTowerNear()) {
                                if (isPointMove) {
                                    moveTargetPointByVelocity(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
                                } else {
                                    double aircraftYaw = WayPointKit.getA(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude, towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
                                    double distance = GpsUtils.distance(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude, towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
                                    rotateAircraftHead(aircraftYaw, 30_000 + System.currentTimeMillis());
                                    moveForward(distance);
                                }
                                if (!peiWangNavHandler.getCurrentTowerShotStrategy().shootNextTower) {
                                    moveUpByVelocity(3, 0.5, 8_000 + System.currentTimeMillis());
                                }
                            }
                        }
                    } else {
                        needDrawAiResult = false;
                        checkAndDoActionIfNextTowerNear();
                    }
                    rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, gimbalPitch4FindNextTower(), 30_000 + System.currentTimeMillis());
                    if (currentLineTowerTaskData.getCurrentTowerIndex() == currentLineTowerTaskData.getParamLineTowerDataList().size() - 1) {
                        Log.i(TAG, stagePrefix + " 准备返航");
                        /*KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.task_finish_wp_go_home);
                        goHome();*/
                    } else if (currentLineTowerTaskData.getCurrentTaskTowerIndex() == currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() - 2
                            || currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex() + 1).getCollected()) {
                        Log.i(TAG, stagePrefix + " 主动结束任务");
                    } else {
                        //预写下一基塔的数据
                        List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList = currentLineTowerTaskData.getPeiWangLineAndTowerPatchList();
                        if (peiWangLineAndTowerPatchList.size() > 1) {
                            for (int i = 0; i < peiWangLineAndTowerPatchList.size(); i++) {
                                PeiWangLineAndTowerPatch patch = peiWangLineAndTowerPatchList.get(i);
                                if (!patch.enable) {
                                    Log.w(TAG, "计算下一基塔的名称，舍弃了" + patch.lineName);
                                    continue;
                                }
                                int step = patch.increaseTowerNo ? 1 : -1;
                                long currentTowerNumber = LineTowerTaskData.getCurrentTowerStepNumber(patch.towerName);
                                currentTowerNumber = currentTowerNumber == -99 ? -99 : currentTowerNumber + step;
                                patch.towerName = LineTowerTaskData.getTpdTowerName(patch.towerName, currentTowerNumber);
                            }
                        }
                        currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
                        currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
                        currentLineTowerTaskData.setCurrentTowerIndex(currentLineTowerTaskData.getCurrentTowerIndex() + 1);
                        currentLineTowerTaskData.setCurrentTaskTowerIndex(currentLineTowerTaskData.getCurrentTaskTowerIndex() + 1);
                        currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex()).getTowerName());
                        currentLineTowerTaskData.getTmpNavTpd().setTowerName(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex()).getTowerName());
                        currentLineTowerTaskData.getTmpNavTpd().setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + "_" + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
                    }
                    currentLineTowerTaskData.setUpdateNextTower(true);
                    nextShot = true;

                } catch (InterruptedException e) {
                    Log.i(TAG, stagePrefix + "拍照收尾阶段被中断");
                }
            }
        });
    }

    /**
     * 如果下一级塔在靠近，则飞到该塔上方，减少"'靠近塔'误识别"
     */
    private void checkAndDoActionIfNextTowerNear() throws InterruptedException {
        /*boolean mockNextTowerNear = (peiWangNavSetting.getSafeRelativeAlt() < 19);
        if (mockNextTowerNear) {*/
        if (peiWangNavHandler.isNextTowerNear()) {
            double offsetDis2NextNearTower = 1.5;
            if (isPointMove) {
                LocationCoordinate2D targetPoint;
                if (!peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
                    targetPoint = getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), offsetDis2NextNearTower, nextTowerDirectionAngle);
                } else {
                    targetPoint = getTargetPoint(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude, offsetDis2NextNearTower, nextTowerDirectionAngle);
                }
                moveTargetPointByVelocity(targetPoint.getLatitude(), targetPoint.getLongitude());
                return;
            }

            TowerShotStrategy shotStrategy = peiWangNavHandler.getCurrentTowerShotStrategy();
            if (shotStrategy.jump || !peiWangNavSetting.isNeedShotOthers()) {
                // 跳过拍摄 || 不拍摄其他点位
                rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, 0, System.currentTimeMillis() + 30_000L);
                moveForward(offsetDis2NextNearTower);
            } else {
                if (shotStrategy.shootNextTower) {
                    rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, 0, System.currentTimeMillis() + 30_000L);
                    // 之所以分开，因为该方法根据时间来计算，距离叠加到一起会超出实际距离
                    moveForward(DistanceForNextTower);
                    moveForward(offsetDis2NextNearTower);
                } else {
                    int angleTolerance = 8;
                    if (shotStrategy.shootBack) {
                        // 1.5 * tan(8) < 0.22
                        if (Math.abs(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - nextTowerDirectionAngle)) > angleTolerance) {
                            // 先回到塔顶中心
                            rotateGimbalPitch(0);
                            moveForward(ShotDistanceToTowerInM);
                            rotateAircraftHead(nextTowerDirectionAngle, System.currentTimeMillis() + 30_000L);
                            moveForward(offsetDis2NextNearTower);
                        } else {
                            rotateGimbalPitch(0);
                            // 之所以分开，因为该方法根据时间来计算，距离叠加到一起会超出实际距离
                            moveForward(ShotDistanceToTowerInM);
                            moveForward(offsetDis2NextNearTower);
                        }
                    } else if (shotStrategy.shootLeft) {
                        // 先回到塔顶
                        rotateGimbalPitch(0);
                        moveForward(ShotDistanceToTowerInM);
                        rotateAircraftHead(nextTowerDirectionAngle, System.currentTimeMillis() + 30_000L);
                        moveForward(offsetDis2NextNearTower);
                    } else if (shotStrategy.shootFront) {
                        double antiHead = getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 180);
                        if (Math.abs(getFixedIncludedAngle(antiHead - nextTowerDirectionAngle)) > angleTolerance) {
                            // 先回到塔顶中心
                            rotateGimbalPitch(0);
                            moveForward(ShotDistanceToTowerInM);
                            rotateAircraftHead(nextTowerDirectionAngle, System.currentTimeMillis() + 30_000L);
                            moveForward(offsetDis2NextNearTower);
                        } else {
                            moveForward(ShotDistanceToTowerInM - offsetDis2NextNearTower);
                        }
                    } else {
                        // 先回到塔顶
                        rotateGimbalPitch(0);
                        moveForward(ShotDistanceToTowerInM);
                        rotateAircraftHead(nextTowerDirectionAngle, System.currentTimeMillis() + 30_000L);
                        moveForward(offsetDis2NextNearTower);
                    }
                }
            }
            Log.i(TAG, stagePrefix + ",下一级塔在附近，前进到该塔上方");
        }
    }

    private void getAllFlyPointLocations() {
        rightPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), ShotDistanceToTowerInM, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90), ShotDistanceToTowerInM);
        Log.i(TAG, stagePrefix + ",拍右侧点位信息：" + rightPoint);
        frontPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), ShotDistanceToTowerInM, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 180), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw), ShotDistanceToTowerInM);
        Log.i(TAG, stagePrefix + ",拍前侧点位信息：" + frontPoint);
        leftPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), ShotDistanceToTowerInM, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90), ShotDistanceToTowerInM);
        Log.i(TAG, stagePrefix + ",拍左侧点位信息：" + leftPoint);
        backPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), ShotDistanceToTowerInM, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 180)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 180), ShotDistanceToTowerInM);
        Log.i(TAG, stagePrefix + ",拍后侧点位信息：" + backPoint);
    }

    private void getAllPointLocationso4TreeObstacles() {
        backPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), ShotDistanceToTowerInM, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 180)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 180), ShotDistanceToTowerInM);
        Log.i(TAG, stagePrefix + ",拍后侧点位信息：" + backPoint);

        rightPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(backPoint.shootPointLocation.getLatitude(), backPoint.shootPointLocation.getLongitude(), ShotDistance * 2, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90), ShotDistance * 2);
        Log.i(TAG, stagePrefix + ",拍右侧点位信息：" + rightPoint);
        rightBackPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(backPoint.shootPointLocation.getLatitude(), backPoint.shootPointLocation.getLongitude(), ShotDistance, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + 90), ShotDistance);
        Log.i(TAG, stagePrefix + ",拍右后侧点位信息：" + frontPoint);


        leftBackPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(backPoint.shootPointLocation.getLatitude(), backPoint.shootPointLocation.getLongitude(), ShotDistance, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90), ShotDistance);
        Log.i(TAG, stagePrefix + ",拍左后侧点位信息：" + leftPoint);
        leftPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(backPoint.shootPointLocation.getLatitude(), backPoint.shootPointLocation.getLongitude(), ShotDistance * 2, getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90)), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw), getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw - 90), ShotDistance * 2);
        Log.i(TAG, stagePrefix + ",拍左侧点位信息：" + leftPoint);
    }

    private int gimbalPitch4FindNextTower() {
        return -15;
    }

    /**
     * @param headToPosition       沿前进方向的机头角度，为了安全，需要机头方向与前进方向一致
     * @param headToShot           到达拍照位置后的拍照机头角度
     * @param moveDistanceInMeters 移动距离
     */
    private void shootRFLBSide(double headToPosition, double headToShot, double moveDistanceInMeters, String devicePartName) throws InterruptedException {
        needDrawAiResult = false;
        double currentYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        //往前走时云台朝前
        rotateAircraftHeadAndGimbalPitch(headToPosition, 0, 30_000 + System.currentTimeMillis());
        boolean moveTarget = moveForward(moveDistanceInMeters);
        if (!moveTarget) {
            Log.e(TAG, "shootRFLBSide 前方障碍物距离比目标位置近，无法飞行");
            ToastUtils.setResultToToast("前方障碍物距离比目标位置近，无法飞行拍照！");
            if (devicePartName.contains("右")) {
                rightShotFail = true;
            }
            if (devicePartName.contains("前")) {
                frontShotFail = true;
            }
            if (devicePartName.contains("左")) {
                leftShotFail = true;
            }
            if (devicePartName.contains("后")) {
                backShotFail = true;
            }
            rotateAircraftHeadAndGimbalPitch(currentYaw, 0, 30_000 + System.currentTimeMillis());
            return;
        }
        rotateAircraftHeadAndGimbalPitch(headToShot, peiWangNavSetting.getGimbalPitchForShotFourSide() +
                (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown ? 0 : -10), 30_000 + System.currentTimeMillis());
        needDrawAiResult = true;
        rectifyIdentifiedTarget(tmpResultList, true, 6);
        PointSimpleData pointSimpleData = getCurrentPointSimpleData(devicePartName + (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1 ? "1" : ""), true, null);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
        if (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1) {
            double step = -24f / peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
            for (int i = 1; i < peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount; i++) {
                sleep(500, "侧边补拍等待被中断");
                AiriaCamera.rotateGimbal((float) step, null, true);
                sleep(600, "侧边补拍被中断");
                PointSimpleData pointSimpleData1 = getCurrentPointSimpleData(devicePartName + (i + 1), true, null);
                String result1 = AiriaCamera.shootPhotoSyncBetter();
                if (result1 != null) {
                    PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                    onError(result1);
                    return;
                }
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData1);
                refreshCurrentCount();
            }
        }
    }

    /**
     * @param headToPosition       沿前进方向的机头角度，为了安全，需要机头方向与前进方向一致
     * @param headToShot           到达拍照位置后的拍照机头角度
     * @param moveDistanceInMeters 移动距离
     */
    private void shootLLBRRSide(double headToPosition, double headToShot, double moveDistanceInMeters, String devicePartName) throws InterruptedException {
        needDrawAiResult = false;
        double currentYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        //往前走时云台朝前
        rotateAircraftHeadAndGimbalPitch(headToPosition, 0, 30_000 + System.currentTimeMillis());
        boolean moveTarget = moveForward(moveDistanceInMeters);
        if (!moveTarget) {
            Log.e(TAG, "shootRFLBSide 前方障碍物距离比目标位置近，无法飞行");
            ToastUtils.setResultToToast("前方障碍物距离比目标位置近，无法飞行拍照！");
            if (devicePartName.contains("右")) {
                if (devicePartName.contains("右后")) {
                    rightBackShotFail = true;
                } else {
                    rightShotFail = true;
                }
            }
            if (devicePartName.contains("左")) {
                if (devicePartName.contains("左后")) {
                    leftBackShotFail = true;
                } else {
                    leftShotFail = true;
                }
            }
            if (devicePartName.contains("后")) {
                backShotFail = true;
            }
            rotateAircraftHeadAndGimbalPitch(currentYaw, 0, 30_000 + System.currentTimeMillis());
            return;
        }
        rotateAircraftHeadAndGimbalPitch(headToShot, (float) GimbalAngle, 30_000 + System.currentTimeMillis());
        needDrawAiResult = true;
        rectifyIdentifiedTarget(tmpResultList, true, 6);
        PointSimpleData pointSimpleData = getCurrentPointSimpleData(devicePartName + (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1 ? "1" : ""), true, null);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
        if (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1) {
            double step = -24f / peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
            for (int i = 1; i < peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount; i++) {
                sleep(500, "侧边补拍等待被中断");
                AiriaCamera.rotateGimbal((float) step, null, true);
                sleep(600, "侧边补拍被中断");
                PointSimpleData pointSimpleData1 = getCurrentPointSimpleData(devicePartName + (i + 1), true, null);
                String result1 = AiriaCamera.shootPhotoSyncBetter();
                if (result1 != null) {
                    PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                    onError(result1);
                    return;
                }
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData1);
                refreshCurrentCount();
            }
        }
    }


    private void shootRFLBSideByLocation(TowerShootPointLocation towerShootPointLocation, String devicePartName) throws InterruptedException {
        needDrawAiResult = false;
        boolean moveTarget = moveTargetPointByVelocity(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude());
        if (!moveTarget) {
            Log.e(TAG, "shootRFLBSideByLocation 前方障碍物距离比目标位置近，无法飞行");
            ToastUtils.setResultToToast("前方障碍物距离比目标位置近，无法飞行拍照！");
            if (devicePartName.contains("右")) {
                rightShotFail = true;
            }
            if (devicePartName.contains("前")) {
                frontShotFail = true;
            }
            if (devicePartName.contains("左")) {
                leftShotFail = true;
            }
            if (devicePartName.contains("后")) {
                backShotFail = true;
            }
            return;
        }
        needDrawAiResult = true;
        rotateAircraftHeadAndRectify(towerShootPointLocation.shootTowerYaw, peiWangNavSetting.getGimbalPitchForShotFourSide() +
                (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown ? 0 : -10), 6, 30_000 + System.currentTimeMillis());
        //rectifyIdentifiedTarget(tmpResultList, 6);
        PointSimpleData pointSimpleData = getCurrentPointSimpleData(devicePartName + (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1 ? "1" : ""), true, null);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
        if (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1) {
            double step = -24f / peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
            for (int i = 1; i < peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount; i++) {
                sleep(500, "侧边补拍等待被中断");
                AiriaCamera.rotateGimbal((float) step, null, true);
                sleep(600, "侧边补拍被中断");
                PointSimpleData pointSimpleData1 = getCurrentPointSimpleData(devicePartName + (i + 1), true, null);
                String result1 = AiriaCamera.shootPhotoSyncBetter();
                if (result1 != null) {
                    PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                    onError(result1);
                    return;
                }
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData1);
                refreshCurrentCount();
            }
        }
    }

    private void shootLLBRRSideByLocation(TowerShootPointLocation towerShootPointLocation, String devicePartName) throws InterruptedException {
        needDrawAiResult = false;
        boolean moveTarget = moveTargetPointByVelocity(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude());
        if (!moveTarget) {
            Log.e(TAG, "shootRFLBSideByLocation 前方障碍物距离比目标位置近，无法飞行");
            ToastUtils.setResultToToast("前方障碍物距离比目标位置近，无法飞行拍照！");
            if (devicePartName.contains("右")) {
                if (devicePartName.contains("右后")) {
                    rightBackShotFail = true;
                } else {
                    rightShotFail = true;
                }
            }
            if (devicePartName.contains("左")) {
                if (devicePartName.contains("左后")) {
                    leftBackShotFail = true;
                } else {
                    leftShotFail = true;
                }
            }
            if (devicePartName.contains("后")) {
                backShotFail = true;
            }
            return;
        }
        needDrawAiResult = true;
        rotateAircraftHeadAndRectify(towerShootPointLocation.shootTowerYaw, (float) GimbalAngle, false, 6, 30_000 + System.currentTimeMillis());
        //rectifyIdentifiedTarget(tmpResultList, 6);
        PointSimpleData pointSimpleData = getCurrentPointSimpleData(devicePartName + (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1 ? "1" : ""), true, null);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
        if (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1) {
            double step = -24f / peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
            for (int i = 1; i < peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount; i++) {
                sleep(500, "侧边补拍等待被中断");
                AiriaCamera.rotateGimbal((float) step, null, true);
                sleep(600, "侧边补拍被中断");
                PointSimpleData pointSimpleData1 = getCurrentPointSimpleData(devicePartName + (i + 1), true, null);
                String result1 = AiriaCamera.shootPhotoSyncBetter();
                if (result1 != null) {
                    PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                    onError(result1);
                    return;
                }
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData1);
                refreshCurrentCount();
            }
        }
    }

    /**
     * 转机头的同时，在机头即将到位时，开始纠偏(仅pitch)，适用于云台yaw不需要调整的情况
     */
    public void rotateAircraftHeadAndRectify(double targetYaw, float targetPitch, int targetLabel, long deadlineInMs) throws InterruptedException {
        try {
            checkSpeedControl();
            long startTime = -1;
            long crtTime = -1;

            boolean gimbalAdjusted = false;
            ArrayList<Result> copyResult = null;
            while ((crtTime = System.currentTimeMillis()) < deadlineInMs) {
                double currentYawError = getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndRectify targetYaw start:" + targetYaw + ";currentYaw:" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndRectify targetYaw currentYawError:" + currentYawError);
                if (Math.abs(currentYawError) > 160) {
                    currentYawError = Math.abs(currentYawError);
                }
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndRectify crt aircraftYaw  diff: " + currentYawError);
                // 机头方向接近目标方向
                boolean yawAlmostMeet = (Math.abs(currentYawError) < 15);
                boolean yawTargetMeet = (Math.abs(currentYawError) < 3);
                boolean gimbalPitchTargetMeet = Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < 4;
                if (gimbalPitchTargetMeet) {
                    gimbalAdjusted = true;
                }

                Result targetResult = null;
                synchronized (tmpResultList) {
                    if (yawAlmostMeet && !tmpResultList.isEmpty()) {
                        for (int i = 0; i < tmpResultList.size(); i++) {
                            Result item = tmpResultList.get(i);
                            if (item != null && item.label == targetLabel) {
                                if (targetResult == null || item.notOnEdgeAndCloserToBottomThan(targetResult, width)) {
                                    targetResult = item;
                                }
                            }
                        }
                    }
                }

                if (yawTargetMeet && (gimbalPitchTargetMeet || gimbalAdjusted)) {
                    hover();
                    break;
                } else {
                    if (!yawTargetMeet) {
                        setControlSpeed(
                                0.0,
                                0.0,
                                getFixedIncludedAngle(currentYawError),
                                0.0);
                    } else {
                        hover();
                    }

                    if (!gimbalAdjusted) {
                        long timeLast = crtTime - startTime;
                        // 云台每隔1秒调整一次
                        if (timeLast > 900) {
                            startTime = crtTime;
                            AiriaCamera.rotateGimbal(targetPitch, 0.0F, false);
                        }
                    } else if (targetResult != null) {
                        long timeLast = crtTime - startTime;
                        // 云台每隔1秒调整一次
                        if (timeLast > 900) {
                            startTime = crtTime;

                            double offsetPitch = (height / 2.0 - targetResult.getCenterY()) / height * pitchAngleW;
                            AiriaCamera.rotateGimbal((float) offsetPitch, 0.0F, true);
                        }
                    }
                }
                Thread.sleep(200);
            }
            if (Math.abs(getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw)) > 5) {
                onError("转机头控制异常");
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    /**
     * 转机头的同时，在机头即将到位时，开始纠偏(仅pitch)，适用于云台yaw不需要调整的情况
     */
    public void rotateAircraftHeadAndRectify(double targetYaw, float targetPitch, boolean isRectify, int targetLabel, long deadlineInMs) throws InterruptedException {
        try {
            checkSpeedControl();
            long startTime = -1;
            long crtTime = -1;

            boolean gimbalAdjusted = false;
            ArrayList<Result> copyResult = null;
            while ((crtTime = System.currentTimeMillis()) < deadlineInMs) {
                double currentYawError = getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndRectify targetYaw start:" + targetYaw + ";currentYaw:" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndRectify targetYaw currentYawError:" + currentYawError);
                if (Math.abs(currentYawError) > 160) {
                    currentYawError = Math.abs(currentYawError);
                }
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndRectify crt aircraftYaw  diff: " + currentYawError);
                // 机头方向接近目标方向
                boolean yawAlmostMeet = (Math.abs(currentYawError) < 15);
                boolean yawTargetMeet = (Math.abs(currentYawError) < 3);
                boolean gimbalPitchTargetMeet = Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < 4;
                if (gimbalPitchTargetMeet) {
                    gimbalAdjusted = true;
                }

                Result targetResult = null;
                synchronized (tmpResultList) {
                    if (yawAlmostMeet && !tmpResultList.isEmpty()) {
                        for (int i = 0; i < tmpResultList.size(); i++) {
                            Result item = tmpResultList.get(i);
                            if (item != null && item.label == targetLabel) {
                                if (targetResult == null || item.notOnEdgeAndCloserToBottomThan(targetResult, width)) {
                                    targetResult = item;
                                }
                            }
                        }
                    }
                }

                if (yawTargetMeet && (gimbalPitchTargetMeet || gimbalAdjusted)) {
                    hover();
                    break;
                } else {
                    if (!yawTargetMeet) {
                        setControlSpeed(
                                0.0,
                                0.0,
                                getFixedIncludedAngle(currentYawError),
                                0.0);
                    } else {
                        hover();
                    }

                    if (!gimbalAdjusted) {
                        long timeLast = crtTime - startTime;
                        // 云台每隔1秒调整一次
                        if (timeLast > 900) {
                            startTime = crtTime;
                            AiriaCamera.rotateGimbal(targetPitch, 0.0F, false);
                        }
                    } else if (isRectify && targetResult != null) {
                        long timeLast = crtTime - startTime;
                        // 云台每隔1秒调整一次
                        if (timeLast > 900) {
                            startTime = crtTime;

                            double offsetPitch = (height / 2.0 - targetResult.getCenterY()) / height * pitchAngleW;
                            AiriaCamera.rotateGimbal((float) offsetPitch, 0.0F, true);
                        }
                    }
                }
                Thread.sleep(200);
            }
            if (Math.abs(getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw)) > 5) {
                onError("转机头控制异常");
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    private double gimbalAdjusted() {
        TowerPointData nextTowerPointData1 = currentLineTowerTaskData.getTotalTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex() + 1);
        double distance = 3 + ShotDistanceToTowerInM + GpsUtils.distance(Double.parseDouble(nextTowerPointData1.getTowerLat()), Double.parseDouble(nextTowerPointData1.getTowerLon()), towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
        double angle1 = -90 - 28.35 + Math.toDegrees(Math.atan(distance / 4));
        double angle2 = -90 - 28.35 + Math.toDegrees(Math.atan(distance / 3));
        Log.i(TAG, "gimbalAdjusted angle1:" + angle1 + ";angle2:" + angle2 + ";distance:" + distance);
        return angle2;
//        ToastUtils.setResultToToast("建议云台角度" + angle1 + "度或" + angle2 + "度");
    }

    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        /* 加上这个是防止准备阶段DetectFlag = 7/3时耗时较长设置的kp值较小导致拍照阶段kp未更新转头时间过长异常退出 */
        if (detectCostTime >= 400) {
            AiriaFlightController.setSpeedLevel(kp * 400f / detectCostTime);
        } else {
            AiriaFlightController.setSpeedLevel(kp);
        }
        this.width = width;
        this.height = height;

        synchronized (tmpResultList) {
            tmpResultList.clear();
            if (detectResults != null) {
                tmpResultList.addAll(detectResults);
            }
        }
        if (nextShot) {
            done();
        }
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_enter_peiwang_shot_stage);
        AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_Nav_go, true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (!AiProvider.getINSTANCE().isInited()) {
            onError(AiProvider.ModelType.Pei_Dian_Nav_go + "初始化失败");
            return;
        }
    }

    @Override
    public void checkParams() {

    }

    @Override
    public String stageDescription() {
        return "杆塔拍照";
    }

    @Override
    public void manualTouchStart() {

    }

    @Override
    public void stop() {
        if (threadForNavGoSHotting != null && threadForNavGoSHotting.isAlive()) {
            threadForNavGoSHotting.interrupt();
        }
        super.stop();
    }
}
