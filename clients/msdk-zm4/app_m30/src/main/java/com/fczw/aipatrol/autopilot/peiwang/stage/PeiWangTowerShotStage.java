package com.fczw.aipatrol.autopilot.peiwang.stage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.payload.data.PlReqSlamInfoDetect;
import com.airia.drone.payload.view.data.PlShootPointInfo;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShootPointLocation;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.autopilot.peiwang.paylaod.PlInteractCallback;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.common.LocationCoordinate3D;
import dji.v5.common.utils.GpsUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler.OBSTACLE_DIRECTION_DOWNWARD;

/**
 * 本阶段目标：
 * 采用速度控制，完成上侧，前后左右四侧，通道侧六张方位照片的拍摄
 */
public class PeiWangTowerShotStage extends BaseNavStage {

    private boolean upShot = false, rightShot = false, frontShot = false, leftShot = false, backShot = false, nextShot = false;
    //用于处理侧边拍照飞行失败拍照失败的异常情况：如果侧边拍照失败，则不进行侧边的设备等拍照，非RTK情况各个方位的角度计算依据也要做相应的调整
    private boolean rightShotFail = false, frontShotFail = false, leftShotFail = false, backShotFail = false;
    private Thread threadForNavGoSHotting = null;
    private float RelativeAltToTowerTop = 2.7f;
    private double ShotDistanceToTowerInM = 2.2;
    private double DistanceForNextTower = 1.2;
    private TowerShootPointLocation leftPoint, rightPoint, frontPoint, backPoint;
    private boolean canRightShootPointPass = false, canLeftShootPointPass = false;

    public PeiWangTowerShotStage(int[] needed_labels, PeiWangNavSetting peiWangNavSetting, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, peiWangNavSetting);
        this.currentLineTowerTaskData = lineTowerTaskData;
        this.yawAngleW = peiWangNavSetting.getYawAngleW();
        this.pitchAngleW = peiWangNavSetting.getPitchAngleW();
        this.ShotDistanceToTowerInM = peiWangNavSetting.getPeiWangShotDistance();
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        stagePrefix = getCurrentStagePrefix();
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        nextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
        isPointMove = isFixedRtk();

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

                    //记录塔顶位置，由于只做记录和参数使用不实际执行拍照所以该点位拍照参数为false，防止ShotPointPack和TaskDataBean误用导致拍照数据库错位
                    towerTopPointSimpleData = getCurrentPointSimpleData("塔顶位置", false, null);

                    checkAndOrgFlyPath();

                    nextShot = true;

                } catch (InterruptedException e) {
                    Log.i(TAG, stagePrefix + "拍照收尾阶段被中断");
                }
            }
        });
    }


    /**
     * 检查路径安全，并确定最安全的飞行路径
     */
    private void checkAndOrgFlyPath() throws InterruptedException {
        Double towerTopAbsAltD = AiriaDroneStatus.getDroneStatus().absolutAlt;
        if (AiriaDroneController.INSTANCE.isInSimulation()) {
            towerTopAbsAltD = AiriaDroneStatus.getDroneStatus().relativeAlt;
        }
        if (towerTopAbsAltD == null) {
            onError("海拔高度未确定, 无法拍照");
            return;
        }
        // 检查是否正在退出自适应
        if (PeiWangNavHandler.getInstance().isExiting()) {
            Log.i(TAG, stagePrefix + " checkAndOrgFlyPath, detected exiting state, abort");
            return;
        }
        double towerTopLat = lat(isFixedRtk());
        double towerTopLng = lng(isFixedRtk());
        double towerFace = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        double nextChannelDirection = nextTowerDirectionAngle;
        LocationCoordinate3D towerTopCenterPos = new LocationCoordinate3D(towerTopLat, towerTopLng, towerTopAbsAltD);
        CandidatePointInfo towerTopCenterShootPointInfo = CandidatePointInfo.build(towerTopCenterPos, TOWER_TOP_CENTER_INDEX, towerFace, -90.0F, "塔顶", -1);

        Map<Integer, Float> shootPointPoiLabel2GimbalPitchMap = new HashMap<>();

        // 同样的poiLabel可以复用云台角度
        if (!peiWangNavSetting.isTongdaoKuaixun()) {

            move2TargetAndShootWithSafetyCheck(towerTopCenterShootPointInfo, shootPointPoiLabel2GimbalPitchMap);

            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRight) {
                checkAndShootSidePoint(TOWER_TOP_RIGHT_INDEX, "塔头右侧", getFixedIncludedAngle(towerFace + 90), -55.0F, 6, towerTopCenterPos, shootPointPoiLabel2GimbalPitchMap);
            } else {
                Log.i(TAG, stagePrefix + " 用户未选择拍摄右侧，跳过右侧拍摄");
            }

            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootFront) {
                checkAndShootSidePoint(TOWER_TOP_FRONT_INDEX, "塔头前侧", towerFace, -55.0F, 6, towerTopCenterPos, shootPointPoiLabel2GimbalPitchMap);
            } else {
                Log.i(TAG, stagePrefix + " 用户未选择拍摄前侧，跳过前侧拍摄");
            }

            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft) {
                checkAndShootSidePoint(TOWER_TOP_LEFT_INDEX, "塔头左侧", getFixedIncludedAngle(towerFace - 90), -55.0F, 6, towerTopCenterPos, shootPointPoiLabel2GimbalPitchMap);
            } else {
                Log.i(TAG, stagePrefix + " 用户未选择拍摄左侧，跳过左侧拍摄");
            }

            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBack) {
                checkAndShootSidePoint(TOWER_TOP_BACK_INDEX, "塔头后侧", getFixedIncludedAngle(towerFace + 180), -55.0F, 6, towerTopCenterPos, shootPointPoiLabel2GimbalPitchMap);
            } else {
                Log.i(TAG, stagePrefix + " 用户未选择拍摄后侧，跳过后侧拍摄");
            }

            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootNextTower) {
                checkAndShootChannelPoint(nextChannelDirection, towerTopCenterPos, shootPointPoiLabel2GimbalPitchMap);
            } else {
                Log.i(TAG, stagePrefix + " 用户未选择拍摄通道，跳过通道拍摄");
            }

            if (!firstTower() && peiWangNavSetting.isSideSlam() && !canLeftShootPointPass && !canRightShootPointPass) {
                sendExtractDaoxian();
            }
        }

        CandidatePointInfo slamStartPointInfo = checkAndSetSlamStartPoint(towerTopCenterPos);
        peiWangNavHandler.setSlamStartPointInfo(slamStartPointInfo.pos.getLatitude(), slamStartPointInfo.pos.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt);

        uavAttitudeTo(slamStartPointInfo.pos.getLatitude(), slamStartPointInfo.pos.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, nextChannelDirection);
        rotateAircraftHead(slamStartPointInfo.targetYaw);

        fixNextTowerLineDirectionStep(tmpResultList, width, height);
        LineTowerTaskData.setChannelName(currentLineTowerTaskData.getTmpNavTpd(), currentLineTowerTaskData.getTmpNavTpd());
        checkAndSetFuncSlamInfoDetect(true, true, null, null, PlReqSlamInfoDetect.FLY_TYPE_NORMAL);
        PeiwangTaskManager.refreshTowerInCloud(currentLineTowerTaskData);
        currentLineTowerTaskData.setTowerCount(currentLineTowerTaskData.getTowerCount() + 1);
        proNextTowerInfo();
        // 只显示SLAM点云(先清空点云)
        //peiWangNavHandler.plNotifyUpdateInfoView((byte) PlInteractCallback.PL_INFO_NONE);
        peiWangNavHandler.plNotifyUpdateInfoView((byte) PlInteractCallback.PL_INFO_SLAM);
    }

    /**
     * 检查并拍摄侧面点位
     */
    private void checkAndShootSidePoint(int pointIndex, String pointName, double targetYaw, float gimbalPitch, int poiLabel, LocationCoordinate3D towerTopCenterPos, Map<Integer, Float> shootPointPoiLabel2GimbalPitchMap) throws InterruptedException {
        LocationCoordinate3D sidePointPos = getTargetPoint(towerTopCenterPos.getLatitude(), towerTopCenterPos.getLongitude(),
                PeiWangNavHandler.SHOOT_H_OFFSET_DIS2_TOWER_TOP, targetYaw, towerTopCenterPos.getAltitude());
        CandidatePointInfo sideShootPointInfo = CandidatePointInfo.build(sidePointPos, pointIndex, getFixedIncludedAngle(targetYaw + 180), gimbalPitch, pointName, poiLabel);

        Log.i(TAG, stagePrefix + " 准备拍摄" + pointName + "，开始路径安全检查");

        List<Integer> canPassList = checkPathSafetyByHRef(Collections.singletonList(sidePointPos));

        if (!canPassList.contains(1)) {
            Log.i(TAG, stagePrefix + " " + pointName + "路径安全检查通过，执行拍摄");
            move2TargetAndShootWithSafetyCheck(sideShootPointInfo, shootPointPoiLabel2GimbalPitchMap);

            if (pointIndex == TOWER_TOP_RIGHT_INDEX) {
                canRightShootPointPass = true;
            } else if (pointIndex == TOWER_TOP_LEFT_INDEX) {
                canLeftShootPointPass = true;
            }
        } else {
            Log.w(TAG, stagePrefix + " " + pointName + "路径安全检查不通过，放弃拍摄");
            notifyPathSafetyFail(pointName);
        }
    }

    /**
     * 检查并拍摄通道点位
     */
    private void checkAndShootChannelPoint(double nextChannelDirection, LocationCoordinate3D towerTopCenterPos,
                                           Map<Integer, Float> shootPointPoiLabel2GimbalPitchMap) throws InterruptedException {
        LocationCoordinate3D nextChannelPointPos = getTargetPoint(towerTopCenterPos.getLatitude(), towerTopCenterPos.getLongitude(),
                PeiWangNavHandler.SHOOT_H_OFFSET_DIS2_TOWER_TOP, getFixedIncludedAngle(nextChannelDirection + 180), towerTopCenterPos.getAltitude());
        CandidatePointInfo nextChannelShootPointInfo = CandidatePointInfo.build(nextChannelPointPos, TOWER_CHANNEL_NEXT_INDEX,
                nextChannelDirection, -15.0F, "通道", -1);

        Log.i(TAG, stagePrefix + " 准备拍摄通道点位，开始路径安全检查");
        List<Integer> canPassList = checkPathSafetyByHRef(Collections.singletonList(nextChannelPointPos));

        if (!canPassList.contains(1)) {
            Log.i(TAG, stagePrefix + " 通道点位路径安全检查通过，执行拍摄");
            move2TargetAndShootWithSafetyCheck(nextChannelShootPointInfo, shootPointPoiLabel2GimbalPitchMap);
        } else {
            Log.w(TAG, stagePrefix + " 通道点位路径安全检查不通过，改为从塔顶拍摄");
            nextChannelShootPointInfo.updatePos(towerTopCenterPos);
            move2TargetAndShootWithSafetyCheck(nextChannelShootPointInfo, shootPointPoiLabel2GimbalPitchMap);
        }
    }


    /**
     * 带安全检查的移动和拍摄（用于延迟检查策略）
     */
    private void move2TargetAndShootWithSafetyCheck(CandidatePointInfo shootPointInfo, Map<Integer, Float> shootPointPoiLabel2GimbalPitchMap) throws InterruptedException {
        if (PeiWangNavHandler.getInstance().isExiting()) {
            Log.i(TAG, stagePrefix + " move2TargetAndShootWithSafetyCheck, detected exiting state, abort");
            return;
        }

        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(String.format("拍摄: %s", shootPointInfo.devicePartName));

        switch (shootPointInfo.index) {
            case TOWER_TOP_RIGHT_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_right);
                break;
            case TOWER_TOP_LEFT_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_left);
                break;
            case TOWER_TOP_FRONT_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_front);
                break;
            case TOWER_TOP_BACK_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_back);
                break;
            case TOWER_CHANNEL_NEXT_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_next);
                break;
            default:
                break;
        }

        float targetGimbalPitch = shootPointInfo.gimbalPitch;
        Float referenceGimbalPitch = shootPointPoiLabel2GimbalPitchMap.get(shootPointInfo.poiLabel);
        boolean canReference = referenceGimbalPitch != null;
        if (canReference) {
            targetGimbalPitch = referenceGimbalPitch;
        } else {
            if (shootPointInfo.needRectify()) {
                double[] candidateTowerInfo = peiWangNavHandler.getCandidateTowerInfo();
                double[] towerPosInfo = peiWangNavHandler.getTowerPosInfo();
                if (candidateTowerInfo != null && Math.abs(candidateTowerInfo[0]) < 181 && Math.abs(towerPosInfo[0]) < 181) {
                    Double uavAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
                    if (uavAbsAlt != null) {
                        final double uavRelAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                        final double towerTopRelAlt = uavRelAlt - uavAbsAlt + candidateTowerInfo[2];
                        final double offsetAlt2TowerTop = towerTopRelAlt - uavRelAlt;
                        final double offsetDis2TowerTopCenter = PeiWangNavHandler.SHOOT_H_OFFSET_DIS2_TOWER_TOP;
                        final double gimbalPitch2NextTowerTop = Math.max(-90.0, Math.toDegrees(Math.atan2(offsetAlt2TowerTop, offsetDis2TowerTopCenter)));
                        targetGimbalPitch = (float) gimbalPitch2NextTowerTop;
                        Log.i(TAG, "cal gimbal pitch by tower pos: %s, %s, %s", targetGimbalPitch, uavRelAlt, towerTopRelAlt);
                    }
                }
            }
        }

        checkAndUavToTarget(shootPointInfo.pos.getLatitude(), shootPointInfo.pos.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, shootPointInfo.targetYaw, targetGimbalPitch);
        needDrawAiResult = shootPointInfo.needRectify() && !canReference;
        if (needDrawAiResult) {
            rectifyIdentifiedTarget(tmpResultList, true, shootPointInfo.poiLabel);
            needDrawAiResult = false;
            shootPointPoiLabel2GimbalPitchMap.put(shootPointInfo.poiLabel, (float) AiriaDroneStatus.getDroneStatus().gimbalPitch);
        }

        if (peiWangNavSetting.isSideSlam()) {
            if (shootPointInfo.index == TOWER_TOP_RIGHT_INDEX) {
                checkAndSetFuncSlamInfoDetect(true, true, null, null, PlReqSlamInfoDetect.FLY_TYPE_RIGHT);
            }
            if (shootPointInfo.index == TOWER_TOP_LEFT_INDEX) {
                checkAndSetFuncSlamInfoDetect(true, true, null, null, PlReqSlamInfoDetect.FLY_TYPE_LEFT);
            }
        }

        PointSimpleData pointSimpleData = getCurrentPointSimpleData(shootPointInfo.devicePartName, true, null);
        String result = AiriaCamera.shootPhotoSyncBetter();

        if (result != null) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }

        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);

        if (shootPointInfo.index == TOWER_TOP_RIGHT_INDEX || shootPointInfo.index == TOWER_TOP_LEFT_INDEX) {
            if (peiWangNavSetting.isNeedShootDevice() && peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
                shootTaShangSheBei();
            }
            if (peiWangNavSetting.isNeedShootTowerNo() && peiWangNavHandler.getCurrentTowerShotStrategy().shootTowerNo) {
                shootTowerNo5();
            }
        }

        if (peiWangNavSetting.isSideSlam()) {
            if (shootPointInfo.index == TOWER_TOP_RIGHT_INDEX) {
                checkAndSetFuncSlamInfoDetect(false, true, 1, PlReqSlamInfoDetect.ABORT_TYPE_NORMAL, PlReqSlamInfoDetect.FLY_TYPE_RIGHT);
                if (!firstTower() && !canLeftShootPointPass) {
                    sendExtractDaoxian();
                }
            }
            if (shootPointInfo.index == TOWER_TOP_LEFT_INDEX) {
                checkAndSetFuncSlamInfoDetect(false, true, 1, PlReqSlamInfoDetect.ABORT_TYPE_NORMAL, PlReqSlamInfoDetect.FLY_TYPE_LEFT);
                if (!firstTower()) {
                    sendExtractDaoxian();
                }
            }
        }
    }

    private void fixNextTowerLineDirectionStep(List<Result> detectResults, int width, int height) throws InterruptedException {
        stagePrefix = stageDescription() + " 识别筛选下基塔的导线方向 ";
        boolean isNextTowerLineDirectionFixed = false;
        if (firstOrLastTower(1) || firstOrLastTower(2)) {
            Log.i(TAG, stagePrefix + " 终端塔或起始塔，无需识别下基塔的导线方向");
            isNextTowerLineDirectionFixed = true;
        }

        if (zhixianTower()) {
            Log.i(TAG, stagePrefix + " 直线塔无需再次纠正下基塔方向");
            isNextTowerLineDirectionFixed = true;

        }
        if (!isCornerTower()) {
            Log.i(TAG, stagePrefix + " 直线耐张塔无需再次纠正下基塔方向");
            isNextTowerLineDirectionFixed = true;

        }
        if (isNextTowerLineDirectionFixed) {
            return;
        }
        LocationCoordinate2D towerTopLocation = new LocationCoordinate2D(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
        needDrawAiResult = true;
        while (!isNextTowerLineDirectionFixed) {
            isNextTowerLineDirectionFixed = fixNextTowerLineDirection(detectResults, width, height, towerTopLocation, true);
            if (!isNextTowerLineDirectionFixed) {
                sleep(500, "检测下基塔单根导线等待");
            }
        }
        needDrawAiResult = false;
    }

    private void move2TargetAndShoot(CandidatePointInfo shootPointInfo, Map<Integer, Float> shootPointPoiLabel2GimbalPitchMap,
                                     CandidatePointInfo towerTopCenterShootPointInfo, Set<CandidatePointInfo> invalidShootPointInfoSet) throws InterruptedException {

        // 检查是否正在退出自适应
        if (PeiWangNavHandler.getInstance().isExiting()) {
            Log.i(TAG, stagePrefix + " move2TargetAndShoot, detected exiting state, abort");
            return;
        }
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(String.format("拍摄: %s", shootPointInfo.devicePartName));
        switch (shootPointInfo.index) {
            case TOWER_TOP_RIGHT_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_right);
                break;
            case TOWER_TOP_LEFT_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_left);
                break;
            case TOWER_TOP_FRONT_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_front);
                break;
            case TOWER_TOP_BACK_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_back);
                break;
            case TOWER_CHANNEL_NEXT_INDEX:
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_next);
                break;
            default:
                break;
        }

        float targetGimbalPitch = shootPointInfo.gimbalPitch;
        Float referenceGimbalPitch = shootPointPoiLabel2GimbalPitchMap.get(shootPointInfo.poiLabel);
        boolean canReference = referenceGimbalPitch != null;
        if (canReference) {
            targetGimbalPitch = referenceGimbalPitch;
        } else {
            if (shootPointInfo.needRectify()) {
                double[] candidateTowerInfo = peiWangNavHandler.getCandidateTowerInfo();
                double[] towerPosInfo = peiWangNavHandler.getTowerPosInfo();
                if (candidateTowerInfo != null && Math.abs(candidateTowerInfo[0]) < 181 && Math.abs(towerPosInfo[0]) < 181) {
                    Double uavAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
                    if (uavAbsAlt != null) {
                        final double uavRelAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                        final double towerTopRelAlt = uavRelAlt - uavAbsAlt + candidateTowerInfo[2];
                        final double offsetAlt2TowerTop = towerTopRelAlt - uavRelAlt;
                        final double offsetDis2TowerTopCenter = PeiWangNavHandler.SHOOT_H_OFFSET_DIS2_TOWER_TOP;//GpsUtils.distance(lat(true), lng(true), towerPosInfo[0], towerPosInfo[1]);
                        final double gimbalPitch2NextTowerTop = Math.max(-90.0, Math.toDegrees(Math.atan2(offsetAlt2TowerTop, offsetDis2TowerTopCenter)));

                        targetGimbalPitch = (float) gimbalPitch2NextTowerTop;
                        Log.i(TAG, "cal gimbal pitch by tower pos: %s, %s, %s", targetGimbalPitch, uavRelAlt, towerTopRelAlt);
                        //ToastUtils.setResultToToast(targetGimbalPitch + ", " + offsetAlt2TowerTop + ", " + offsetDis2TowerTopCenter);
                    }
                }
            }
        }
        boolean gimbalPitchNear = Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetGimbalPitch) < 1;

        boolean disNear = GpsUtils.distance(lat(isFixedRtk()), lng(isFixedRtk()), shootPointInfo.pos.getLatitude(), shootPointInfo.pos.getLongitude()) < 0.5;
        if (!gimbalPitchNear && !disNear) {
            uavAttitudeTo(shootPointInfo.pos.getLatitude(), shootPointInfo.pos.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, shootPointInfo.targetYaw, new GimbalPitchAdjustCooperateCallback(targetGimbalPitch));
        } else {
            if (!disNear) {
                uavAttitudeTo(shootPointInfo.pos.getLatitude(), shootPointInfo.pos.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, shootPointInfo.targetYaw);
            }
            if (!gimbalPitchNear) {
                AiriaCamera.rotateGimbalSync(targetGimbalPitch, 0.0F, false);
            }
        }

        notifyShootPointChanged(towerTopCenterShootPointInfo, invalidShootPointInfoSet);

        boolean needRectify = shootPointInfo.needRectify() && !canReference;
        if (needRectify) {
            needDrawAiResult = true;
            rectifyIdentifiedTarget(tmpResultList, true, shootPointInfo.poiLabel);
            needDrawAiResult = false;

            shootPointPoiLabel2GimbalPitchMap.put(shootPointInfo.poiLabel, (float) AiriaDroneStatus.getDroneStatus().gimbalPitch);
        }

        if (peiWangNavSetting.isSideSlam()) {
            if (shootPointInfo.index == TOWER_TOP_RIGHT_INDEX) {
                checkAndSetFuncSlamInfoDetect(true, true, null, null, PlReqSlamInfoDetect.FLY_TYPE_RIGHT);
            }
            if (shootPointInfo.index == TOWER_TOP_LEFT_INDEX) {
                checkAndSetFuncSlamInfoDetect(true, true, null, null, PlReqSlamInfoDetect.FLY_TYPE_LEFT);
            }
        }
        PointSimpleData pointSimpleData = getCurrentPointSimpleData(shootPointInfo.devicePartName, true, null);
        String result = AiriaCamera.shootPhotoSyncBetter();
        notifyShootPointChanged(null, null);
        if (result != null) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);

        if (shootPointInfo.index == TOWER_TOP_RIGHT_INDEX || shootPointInfo.index == TOWER_TOP_LEFT_INDEX) {
            if (peiWangNavSetting.isNeedShootDevice() && peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
                shootTaShangSheBei();
            }

            if (peiWangNavSetting.isNeedShootTowerNo() && peiWangNavHandler.getCurrentTowerShotStrategy().shootTowerNo) {
                shootTowerNo5();
            }
        }
        if (peiWangNavSetting.isSideSlam()) {
            if (shootPointInfo.index == TOWER_TOP_RIGHT_INDEX) {
                checkAndSetFuncSlamInfoDetect(false, true, 1, PlReqSlamInfoDetect.ABORT_TYPE_NORMAL, PlReqSlamInfoDetect.FLY_TYPE_RIGHT);
                if (!firstTower() && !canLeftShootPointPass) {
                    sendExtractDaoxian();
                }

            }
            if (shootPointInfo.index == TOWER_TOP_LEFT_INDEX) {
                checkAndSetFuncSlamInfoDetect(false, true, 1, PlReqSlamInfoDetect.ABORT_TYPE_NORMAL, PlReqSlamInfoDetect.FLY_TYPE_LEFT);
                if (!firstTower()) {
                    sendExtractDaoxian();
                }
            }
        }
    }

    private void notifyShootPointChanged(@NonNull CandidatePointInfo towerTopCenterShootPointInfo,
                                         @Nullable Set<CandidatePointInfo> invalidShootPointInfoSet) {

        if (invalidShootPointInfoSet == null || invalidShootPointInfoSet.size() < 1) {
            peiWangNavHandler.plNotifyShootPointChanged(null);
            return;
        }

        Double absAltD = AiriaDroneStatus.getDroneStatus().absolutAlt;
        if (absAltD == null) {
            return;
        }
        double absAlt = absAltD.doubleValue();

        List<CandidatePointInfo> allPointInfoList = new ArrayList<>(invalidShootPointInfoSet.size() + 1);
        allPointInfoList.addAll(invalidShootPointInfoSet);
        allPointInfoList.add(towerTopCenterShootPointInfo);

        List<PlShootPointInfo> plShootPointInfoList = new ArrayList<>(allPointInfoList.size());

        for (CandidatePointInfo itemShootPointInfo : allPointInfoList) {
            PlShootPointInfo plShootPointInfo = new PlShootPointInfo();
            plShootPointInfo.setLat(itemShootPointInfo.pos.getLatitude());
            plShootPointInfo.setLng(itemShootPointInfo.pos.getLongitude());
            plShootPointInfo.setAbsAlt(absAlt);
            plShootPointInfo.setType((towerTopCenterShootPointInfo.equals(itemShootPointInfo)) ? PlShootPointInfo.TYPE_TOWER : PlShootPointInfo.TYPE_OBS);
            plShootPointInfo.setName(itemShootPointInfo.devicePartName);

            plShootPointInfoList.add(plShootPointInfo);
        }


        peiWangNavHandler.plNotifyShootPointChanged(plShootPointInfoList);
    }

    // item: 基本信息：经纬度高度，朝向，云台角度
    private List<String> findBestFLyPath() {
        return null;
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
                    targetPoint = getTargetPoint(lat(), lng(), offsetDis2NextNearTower, nextTowerDirectionAngle);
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
        notifyShootPointChanged(null, null);
        if (threadForNavGoSHotting != null && threadForNavGoSHotting.isAlive()) {
            threadForNavGoSHotting.interrupt();
        }
        super.stop();
    }
}
