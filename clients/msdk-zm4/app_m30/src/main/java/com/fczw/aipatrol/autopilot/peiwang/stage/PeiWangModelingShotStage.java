package com.fczw.aipatrol.autopilot.peiwang.stage;

import com.airia.drone.core.AiriaDroneController;
import com.fczw.aipatrol.util.DegreeConvertUtil;
import androidx.annotation.NonNull;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.payload.data.PlReqDaoxianModeling;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.AIPhotoRecorder;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.v5.common.utils.GpsUtils;

public class PeiWangModelingShotStage extends BaseNavStage {

    private boolean firstTower;
    private double nextTowerDirectionAngle, preTowerDirectionAngle;
    private boolean upShot = false, rightShot = false, frontShot = false, leftShot = false, backShot = false,
            nextShot = false;
    // 用于处理侧边拍照飞行失败拍照失败的异常情况：如果侧边拍照失败，则不进行侧边的设备等拍照，非RTK情况各个方位的角度计算依据也要做相应的调整
    private boolean rightShotFail = false, frontShotFail = false, leftShotFail = false, backShotFail = false;
    private Thread threadForNavGoSHotting = null;
    private float RelativeAltToTowerTop = 2.7f;
    private double ShotDistanceToTowerInM = 2.2;
    private LocationCoordinate2D leftBackPoint, backPoint, rightBackPoint;
    private LocationCoordinate2D backPoint4CalTowerHeight;

    public PeiWangModelingShotStage(int[] needed_labels, PeiWangNavSetting peiWangNavSetting,
                                    LineTowerTaskData lineTowerTaskData) {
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
        peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模");
        nextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
        preTowerDirectionAngle = currentLineTowerTaskData.getPreTowerDirectionAngle();
        firstTower = firstTower();
        isPointMove = isFixedRtk();

        // 考虑到位移控制安全，单独做控制，然后到达各方位拍照位置后，借助缓存的最新识别结果来纠偏
        AiriaThreadPoolManager.execute(() -> {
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
                        (peiWangNavHandler.getCurrentTowerShotStrategy().shootNextTower
                                ? ("需要拍通道,拍摄角度： " + peiWangNavHandler.getCurrentTowerShotStrategy().nextTowerPitch)
                                : "不需要拍通道 ")
                        +
                        (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft ? "允许拍左侧 " : "不允许拍左侧 "));
                PeiWangNavHandler.getInstance().handleTowerInfoFixed(RelativeAltToTowerTop,
                        peiWangNavHandler.getCurrentTowerShotStrategy());
                String towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
                PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerName(towerName);
                refreshShootCount();
                PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerShoot("0/" + shootCount);
                // 创建一个list用于收集AI导航点位，这个可以和后续点位做对比
                currentLineTowerTaskData.getCurrentTowerAIPoints().clear();
                currentLineTowerTaskData.setUpdateNextTower(false);
                if (!peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
                    Log.i(TAG, stagePrefix);
                    AIPhotoRecorder.shotPointPacks.clear();
                    towerTopPointSimpleData = getCurrentPointSimpleData("塔头上侧", true, null);
                    //currentLineTowerTaskData.getCurrentTowerAIPoints().add(towerTopPointSimpleData);
                    if (peiWangNavSetting.isNeedShotOthers()) {
                        getAllFlyPointLocations();

                        // 计算无人机距离塔顶高度
                        float gimbalPitchWhenMove = calUavOffset2TowerGanziTopAndAdjustGimbalPitch();
                        double daoxianModelingRelAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;

                        Double[] nextTowerTopShootPointInfo = peiWangNavHandler.getNextTowerTopShootPointInfo();
                        boolean wpInfoValid = (nextTowerTopShootPointInfo != null);

                        Double towerHeight = null;
                        // 计算杆塔高度
                        if (wpInfoValid) {
                            towerHeight = calTowerHeight();
                            AiriaCamera.rotateGimbalSync(gimbalPitchWhenMove, null, false);
                        }

                        // 前往leftBackPoint
                        peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：飞向A点");
                        PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.modeling_start_daoxian);
                        moveTargetPointByVelocity(leftBackPoint.getLatitude(), leftBackPoint.getLongitude(), daoxianModelingRelAlt,
                                new TargetMoveConfig.Builder()
                                        .gimbalPitchWhenForward(0.0F)
                                        .rotateUavYawBeforeMove(false)
                                        .estimatedDistance(10.0)
                                        .build());
                        rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, gimbalPitchWhenMove,
                                30_000 + System.currentTimeMillis());

                        if (PeiWangNavHandler.UX_NOTIFY_SHOW_DETAIL) {
                            peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：等待指令响应");
                        }
                        daoxianModelingStartMsgSend.set(true);


                        double[] extra = null;
                        if (wpInfoValid) {
                            double crtTowerLat = towerTopPointSimpleData.getLat();
                            double crtTowerLon = towerTopPointSimpleData.getLon();
                            double crtTowerAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt - PeiWangNavHandler.PREF_UAV_OFFSET_2_TOWER_GANZI_TOP;
                            double nextTowerLat = nextTowerTopShootPointInfo[0];
                            double nextTowerLon = nextTowerTopShootPointInfo[1];
                            double nextTowerAbsAlt = nextTowerTopShootPointInfo[2] - 3;
                            extra = new double[] { crtTowerLat, crtTowerLon, crtTowerAbsAlt, nextTowerLat, nextTowerLon, nextTowerAbsAlt, towerHeight };
                        }

                        proPlResp(peiWangNavHandler.plNotifyDaoxianModeling(PlReqDaoxianModeling.CMD_REACH_START_POINT, extra, true,
                                mContinueMoveSomeTimeBeforeHoverSyncCmdWaitCallback), true, true);

                        currentLineTowerTaskData.getCurrentTowerAIPoints().add(getCurrentPointSimpleData("A", false, null).autoFillTreeObstacleAnalysisInfo(true, true));

                        if (peiWangNavSetting
                                .getDaoxianModelingFlyMode() == PeiWangNavSetting.DAOXIAN_MODELING_FLY_MODE_THREE_POINT) {
                            // 前往backPoint
                            peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：飞向B点");
                            moveTargetPointByVelocity(backPoint.getLatitude(), backPoint.getLongitude(), daoxianModelingRelAlt,
                                    new TargetMoveConfig.Builder()
                                            .gimbalPitchWhenForward(gimbalPitchWhenMove)
                                            .speedLimit(1.0F)
                                            .rotateUavYawBeforeMove(false)
                                            .estimatedDistance(10.0)
                                            .build());
                            if (PeiWangNavHandler.UX_NOTIFY_SHOW_DETAIL) {
                                peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：等待指令响应");
                            }
                            proPlResp(peiWangNavHandler.plNotifyDaoxianModeling(PlReqDaoxianModeling.CMD_REACH_MIDDLE_POINT, true,
                                    mHoverSyncCmdWaitCallback), true, false);
                        }

                        // 前往rightBackPoint
                        peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：飞向C点");
                        moveTargetPointByVelocity(rightBackPoint.getLatitude(), rightBackPoint.getLongitude(), daoxianModelingRelAlt,
                                new TargetMoveConfig.Builder()
                                        .gimbalPitchWhenForward(gimbalPitchWhenMove)
                                        .speedLimit(1.0F)
                                        .rotateUavYawBeforeMove(false)
                                        .estimatedDistance(10.0)
                                        .build());
                        if (PeiWangNavHandler.UX_NOTIFY_SHOW_DETAIL) {
                            peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：等待指令响应");
                        }
                        daoxianModelingEndMsgSend.set(true);
                        proPlResp(peiWangNavHandler.plNotifyDaoxianModeling(PlReqDaoxianModeling.CMD_REACH_END_POINT, true,
                                mContinueMoveSomeTimeBeforeHoverSyncCmdWaitCallback), true, false);

                        currentLineTowerTaskData.getCurrentTowerAIPoints().add(getCurrentPointSimpleData("C", false, null).autoFillTreeObstacleAnalysisInfo(true, false));

                        // 回到塔顶
                        peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：回到塔顶");
                        moveTargetPointByVelocity(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), daoxianModelingRelAlt,
                                new TargetMoveConfig.Builder()
                                        .gimbalPitchWhenForward(0.0F)
                                        .rotateUavYawBeforeMove(false)
                                        .estimatedDistance(10.0)
                                        .build());
                    }

                    // 信息更新要比拍照动作快，拍照信息来不及更新，因此延时等待一下
                    //Thread.sleep(2 * 1000);
                    //PeiwangTaskManager.refreshTowerInCloud(currentLineTowerTaskData);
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
                        PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.be_careful_to_go_up,
                                MaicroVoice.be_careful_to_go_up.description);
                        AiriaCamera.Companion.setFocalLengthByMultipleSync(1);
                        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
                        double diffHeight = towerTopPointSimpleData.getRelativeAlt()
                                - AiriaDroneStatus.getDroneStatus().relativeAlt;
                        if (diffHeight > 0.2) {
                            moveUpByVelocity(diffHeight, 0.2, 30_000 + System.currentTimeMillis());
                        }
                        PointSimpleData pointSimpleData1 = getCurrentPointSimpleData("安全点", false,
                                towerTopPointSimpleData.getAlt());
                        currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData1);
                        moveTargetPointByVelocity(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
                        PointSimpleData pointSimpleData2 = getCurrentPointSimpleData("安全点", false,
                                towerTopPointSimpleData.getAlt());
                        currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData2);
                    }
                }

                boolean flyBesideTower = peiWangNavSetting
                        .getChannelModelingFlyMode() == PeiWangNavSetting.CHANNEL_MODELING_FLY_MODE_SIDE;
                if (flyBesideTower) {
                    fly2StartPoint();
                    rectifyGanzi(height);
                } else {
                    double extraDistance = extraDistance();
                    if (extraDistance > 0) {
                        LocationCoordinate2D targetPoint = getTargetPoint(towerTopPointSimpleData.getLat(),
                                towerTopPointSimpleData.getLon(),
                                extraDistance,
                                getFixedIncludedAngle(nextTowerDirectionAngle + 180));
                        double targetRelAlt = AiriaDroneStatus.getDroneStatus().relativeAlt +
                                (PeiWangNavHandler.CHANNEL_TOP_MODELING_UAV_OFFSET_2_TOWER_GANZI_TOP - PeiWangNavHandler.PREF_UAV_OFFSET_2_TOWER_GANZI_TOP);
                        moveTargetPointByVelocity(targetPoint.getLatitude(), targetPoint.getLongitude(), targetRelAlt,
                                new TargetMoveConfig.Builder()
                                        .gimbalPitchWhenForward(0.0F)
                                        .rotateUavYawBeforeMove(true)
                                        .estimatedDistance(extraDistance * 2.0)
                                        .build());
                        rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, -90.0F);
                    } else {
                        moveUpByVelocityCheckObstacle(PeiWangNavHandler.CHANNEL_TOP_MODELING_UAV_OFFSET_2_TOWER_GANZI_TOP - PeiWangNavHandler.PREF_UAV_OFFSET_2_TOWER_GANZI_TOP, 0.5, System.currentTimeMillis() + 30_000L);
                        AiriaCamera.rotateGimbalSync(-90.0F, null, false);
                    }
                }

                /*
                 * checkAndDoActionIfNextTowerNear();
                 * rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle,
                 * gimbalPitch4FindNextTower(), 30_000 + System.currentTimeMillis());
                 */
                nextShot = true;
            } catch (InterruptedException e) {
                Log.i(TAG, stagePrefix + "拍照收尾阶段被中断");
            }
        });
    }

    /**
     * 计算无人机距离杆顶（部分塔型横担不在顶部，因此以“杆顶”为基准）高度
     * 计算步骤：
     * 1. 控制无人机沿着“下一基通道”的反方向飞行一段距离 d；
     * 2. 机头转向“下一基通道”方向，计算无人机和“杆顶”的云台pitch角度；
     * 3. 则无人机距离“杆顶”的高度 = d * tan(pitch角度)
     */
    private float calUavOffset2TowerGanziTopAndAdjustGimbalPitch() throws InterruptedException {
        final float defaultGimbalPitch = -30.0F;
        if (AiriaDroneController.INSTANCE.isInSimulation()) {
            return defaultGimbalPitch;
        }
        peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：计算杆塔高度");
        final boolean needRotateUavBeforeMove;
        if (firstTower) {
            needRotateUavBeforeMove = true;
        } else {
            double preTowerDirectionAngleReverse = DegreeConvertUtil.toMinus180To0To180(preTowerDirectionAngle + 180);
            double angleOffset = DegreeConvertUtil.minusYaw(nextTowerDirectionAngle, preTowerDirectionAngleReverse);
            needRotateUavBeforeMove = angleOffset > 25;
        }

        moveTargetPointByVelocity(backPoint.getLatitude(), backPoint.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt,
                new TargetMoveConfig.Builder()
                        .gimbalPitchWhenForward(0.0F)
                        .rotateUavYawBeforeMove(needRotateUavBeforeMove)
                        .estimatedDistance(10.0)
                        .build());

        rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, -45.0F,
                30_000 + System.currentTimeMillis());
        if (needRotateUavBeforeMove) {
            // 防止因为转机头导致的位置偏差
            moveTargetPointByVelocity(backPoint.getLatitude(), backPoint.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt,
                    new TargetMoveConfig.Builder()
                            .rotateUavYawBeforeMove(false)
                            .estimatedDistance(10.0)
                            .build());
        }
        PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.modeling_cal_tower_alt);

        waitInvalidFrameGone();
        final int needAdjustTime = 2;
        int adjustTime = 0;

        long startTime = System.currentTimeMillis();
        while (adjustTime < needAdjustTime) {
            // 如果超时，没有后续多次调整
            if (System.currentTimeMillis() - startTime > 3_000L) {
                break;
            }
            waitFrameReady();

            List<Result> results = getLatestResult();
            Result towerHeadResult = null;
            Result ganziResult = null;
            Result gantouResult = null;
            if (results != null && results.size() > 0) {
                for (Result result : results) {
                    boolean towerHeadLabel = (result.label == 6);
                    if (towerHeadLabel) {
                        if (towerHeadResult == null || result.getArea() > towerHeadResult.getArea()) {
                            towerHeadResult = result;
                        }
                    } else if (result.label == 15 || result.label == 16) {
                        if (gantouResult == null || result.getArea() > gantouResult.getArea()) {
                            gantouResult = result;
                        }
                    }
                }
                if (towerHeadResult != null) {
                    for (Result result : results) {
                        boolean ganziLabel = (result.label == 13 || result.label == 14);
                        if (ganziLabel && ganziInTowerHead(result, towerHeadResult)) {
                            ganziResult = result;
                            break;
                        }
                    }
                }
            }
            if (towerHeadResult != null && ganziResult != null) {
                float temp = ganziResult.y1 + (gantouResult == null ? 0 : gantouResult.getHeight() / 2.0F);
                float offsetGimbalPitch = (float) ((height * 0.5F - temp) / height * pitchAngleW);
                float targetGimbalPitch = (float) (AiriaDroneStatus.getDroneStatus().gimbalPitch + offsetGimbalPitch);
                if (targetGimbalPitch > -15.0F || targetGimbalPitch < -80.0F) {
                    Log.i(TAG, "[%s]calUavOffset2TowerGanziTop choose target filter invalid: %s, %s", adjustTime, towerHeadResult, ganziResult);
                    continue;
                } else {
                    Log.i(TAG, "[%s]calUavOffset2TowerGanziTop choose target: %s, %s", adjustTime, towerHeadResult, ganziResult);
                }
                AiriaCamera.rotateGimbalSync(targetGimbalPitch, null, false);
                adjustTime++;
                if (adjustTime < needAdjustTime) {
                    waitInvalidFrameGone();
                    // 重置时间
                    startTime = System.currentTimeMillis();
                }
            }
        }
        if (adjustTime < 1) {
            Log.i(TAG, "calUavOffset2TowerGanziTop timeout");
        } else {
            double uavOffset2TowerGanziTop = BACK_DIS_2_TOWER_CENTER * Math.tan(Math.toRadians(Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch)));
            double towerRelAlt = AiriaDroneStatus.getDroneStatus().relativeAlt - uavOffset2TowerGanziTop;
            ToastUtils.setResultToToast(String.format("杆塔相对高度: %.2f米", towerRelAlt));
            Log.i(TAG, "calUavOffset2TowerGanziTop suc: %s", uavOffset2TowerGanziTop);

            peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：调整无人机高度");
            if (Math.abs(uavOffset2TowerGanziTop) > 3) {
                PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.modeling_adjust_alt);
            }
            double uavRelAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
            double targetModelingRelAlt = uavRelAlt - uavOffset2TowerGanziTop + PeiWangNavHandler.PREF_UAV_OFFSET_2_TOWER_GANZI_TOP;
            Double[] crtTowerTopShootPointInfo = peiWangNavHandler.getCrtTowerTopShootPointInfo();
            if (crtTowerTopShootPointInfo != null) {
                Double uavAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
                if (uavAbsAlt != null) {
                    double altOffset = uavAbsAlt - uavRelAlt;
                    double wpAltLimitAbsAlt = crtTowerTopShootPointInfo[2] - 2;
                    double wpAltLimitRelAlt = wpAltLimitAbsAlt - altOffset;
                    Log.i(TAG, "calUavOffset2TowerGanziTop use alt from wp: %s, %s", wpAltLimitRelAlt, targetModelingRelAlt);
                    targetModelingRelAlt = Math.max(wpAltLimitRelAlt, targetModelingRelAlt);
                }
            }
            moveUpByVelocity(targetModelingRelAlt - AiriaDroneStatus.getDroneStatus().relativeAlt, 0.2, 1,
                    30_000 + System.currentTimeMillis());
        }

        return adjustGimbalPitchThatBestSeeChannelAndSelf(defaultGimbalPitch);
    }

    private double calTowerHeight() throws InterruptedException {
        if (true) {
            return 14.0;
        }
        PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.modeling_cal_tower_height);
        peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：计算杆塔呼高");

        // 后退至拍摄点
        moveTargetPointByVelocity(backPoint4CalTowerHeight.getLatitude(), backPoint4CalTowerHeight.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt,
                                new TargetMoveConfig.Builder()
                                        .rotateUavYawBeforeMove(false)
                                        .estimatedDistance(10.0)
                                        .build());

        waitInvalidFrameGone();
        final int needAdjustTime = 2;
        int adjustTime = 0;

        final float maxGimbalPitch4Ganzi = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;

        Float resGimbalPitch = null;
        long startTime = System.currentTimeMillis();
        while (adjustTime < needAdjustTime) {
            // 如果超时，没有后续多次调整
            if (System.currentTimeMillis() - startTime > 3_000L) {
                break;
            }
            waitFrameReady();

            List<Result> results = getLatestResult();
            Result ganziResult = null;
            if (results != null && results.size() > 0) {
                for (Result result : results) {
                    boolean ganziLabel = (result.label == 13 || result.label == 14);
                    if (ganziLabel) {
                        ganziResult = result;
                        break;
                    }
                }
            }
            if (ganziResult != null) {
                float offsetGimbalPitch = (float) ((height * 0.5F - ganziResult.y2) / height * pitchAngleW);
                float targetGimbalPitch = (float) (AiriaDroneStatus.getDroneStatus().gimbalPitch + offsetGimbalPitch);
                if (targetGimbalPitch > maxGimbalPitch4Ganzi) {
                    Log.i(TAG, "[%s]calTowerHeight choose target filter invalid: %s", adjustTime, ganziResult);
                    continue;
                } else {
                    Log.i(TAG, "[%s]calTowerHeight choose target: %s", adjustTime, ganziResult);
                }
                resGimbalPitch = targetGimbalPitch;
                adjustTime++;
                if (adjustTime < needAdjustTime) {
                    AiriaCamera.rotateGimbalSync(targetGimbalPitch, null, false);
                    waitInvalidFrameGone();
                    // 重置时间
                    startTime = System.currentTimeMillis();
                }
            }
        }
        if (adjustTime < 1) {
            Log.i(TAG, "calTowerHeight timeout");
            return 14.0;
        } else {
            double ganziHeight = BACK_DIS_2_TOWER_CENTER_4_CAL_TOWER_HEIGHT * Math.tan(Math.toRadians(Math.abs(resGimbalPitch))) - PeiWangNavHandler.PREF_UAV_OFFSET_2_TOWER_GANZI_TOP;
            ToastUtils.setResultToToast(String.format("杆塔高度: %.2f米", ganziHeight));
            Log.i(TAG, "calTowerHeight suc: %s", ganziHeight);
            return ganziHeight;
        }
    }

    private boolean ganziInTowerHead(@NonNull Result ganziResult, @NonNull Result towerHeadResult) {
        // 杆子x和塔头存在交集
        // 杆子y2超过塔头y2
        boolean xValid = !(ganziResult.x2 < towerHeadResult.x1 || ganziResult.x1 > towerHeadResult.x2);
        boolean yValid = ganziResult.y2 > towerHeadResult.y2;
        return xValid && yValid;
    }

    /**
     * 调整云台角度，使通道和杆塔都可见的前提下，尽可能的看得远
     */
    private float adjustGimbalPitchThatBestSeeChannelAndSelf(float defaultGimbalPitch) throws InterruptedException {
        // 通过航迹获取云台角度参考值
        Double[] nextTowerTopShootPointInfo = peiWangNavHandler.getNextTowerTopShootPointInfo();
        Double gimbalPitchMaxFromWp = null;
        if (nextTowerTopShootPointInfo != null) {
            double halfPitchAngleW = pitchAngleW / 2.0;
            double dis2NextTower = GpsUtils.distance(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude,
                    nextTowerTopShootPointInfo[0], nextTowerTopShootPointInfo[1]);
            double uavAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
            double podu = Math.toDegrees(Math.atan2(nextTowerTopShootPointInfo[2] - uavAbsAlt, dis2NextTower));
            int extra;
            if (podu < -5) {
                extra = 0;
            } else {
                extra = 6;
            }
            double altOffset = nextTowerTopShootPointInfo[2] + extra - uavAbsAlt;
            double gimbalPitchSeeNext = Math.toDegrees(Math.atan2(altOffset, dis2NextTower));
            double gimbalPitchSeeSelf = Math.toDegrees(Math.atan2(-PeiWangNavHandler.PREF_UAV_OFFSET_2_TOWER_GANZI_TOP, BACK_DIS_2_TOWER_CENTER * 0.6));


            // 计算出最佳云台角度
            if (gimbalPitchSeeNext - gimbalPitchSeeSelf > pitchAngleW) {
                gimbalPitchMaxFromWp = gimbalPitchSeeSelf + halfPitchAngleW;
            } else {
                gimbalPitchMaxFromWp = gimbalPitchSeeNext - halfPitchAngleW;
            }

            Log.i(TAG, "adjustGimbalPitchThatBestSeeChannelAndSelf pitch limit(from wp): %s", gimbalPitchMaxFromWp);
        }

        float targetGimbalPitch = defaultGimbalPitch;
        peiWangNavHandler.autoPilotUxNotifyStageChanged("导线建模：调整云台角度");
        waitInvalidFrameGone();

        boolean ok = false;
        long startTime = System.currentTimeMillis();
        while (!ok) {
            if (System.currentTimeMillis() - startTime > 3_000L) {
                break;
            }
            waitFrameReady();

            List<Result> results = getLatestResult();
            Result towerHeadResult = null;
            Result ganziResult = null;
            Result gantouResult = null;
            if (results != null && results.size() > 0) {
                for (Result result : results) {
                    boolean towerHeadLabel = (result.label == 6);
                    if (towerHeadLabel) {
                        if (towerHeadResult == null || result.getArea() > towerHeadResult.getArea()) {
                            towerHeadResult = result;
                        }
                    } else if (result.label == 15 || result.label == 16) {
                        if (gantouResult == null || result.getArea() > gantouResult.getArea()) {
                            gantouResult = result;
                        }
                    }
                }
                if (towerHeadResult != null) {
                    for (Result result : results) {
                        boolean ganziLabel = (result.label == 13 || result.label == 14);
                        if (ganziLabel && ganziInTowerHead(result, towerHeadResult)) {
                            ganziResult = result;
                            break;
                        }
                    }
                }
            }
            if (towerHeadResult != null && ganziResult != null) {
                Log.i(TAG, "adjustGimbalPitchThatBestSeeChannelAndSelf choose target: %s, %s, %s", towerHeadResult, ganziResult, gantouResult);
                float temp = ganziResult.y1 - (gantouResult == null ? 0 : gantouResult.getHeight() / 2.0F);
                float offsetGimbalPitch = (float) ((height * 0.76F - temp) / height * pitchAngleW);
                if (offsetGimbalPitch > 0) {
                    if (Math.abs(offsetGimbalPitch) > 30) {
                        offsetGimbalPitch *= 0.9;
                    }
                    if (gimbalPitchMaxFromWp == null) {
                        targetGimbalPitch = Math.min((float) (AiriaDroneStatus.getDroneStatus().gimbalPitch + offsetGimbalPitch), -15.0F);
                    } else {
                        targetGimbalPitch = gimbalPitchMaxFromWp.floatValue();
                    }
                    //ToastUtils.setResultToToast(String.format("航迹修正云台角度: %.2f(原), %.2f(纠正后)", targetGimbalPitch, gimbalPitchMaxFromWp));

                    AiriaCamera.rotateGimbalSync(targetGimbalPitch, 0.0F, false);
                }
                ok = true;
                break;
            }
        }
        if (!ok) {
            if (gimbalPitchMaxFromWp == null) {
                Log.i(TAG, "adjustGimbalPitchThatBestSeeChannelAndSelf timeout, adjust to default");
            } else {
                Log.i(TAG, "adjustGimbalPitchThatBestSeeChannelAndSelf timeout, adjust use wp");
                targetGimbalPitch = gimbalPitchMaxFromWp.floatValue();
            }
            AiriaCamera.rotateGimbalSync(targetGimbalPitch, 0.0F, false);
        }
        return targetGimbalPitch;
    }

    private void rectifyGanzi(int height) throws InterruptedException {
        peiWangNavHandler.autoPilotUxNotifyStageChanged("通道建模：对准杆塔");
        waitInvalidFrameGone();

        long startTime = System.currentTimeMillis();
        boolean ok = false;
        while (!ok) {
            waitFrameReady();

            List<Result> results = getLatestResult();
            Result ganziResult = null;
            if (results != null && !results.isEmpty()) {
                for (Result result : results) {
                    // 杆子
                    if (result.label == 13 || result.label == 14) {
                        ganziResult = result;
                        break;
                    }
                }
            }
            if (ganziResult != null) {
                double offsetGimbalPitch = ((height / 2.0F - ganziResult.getCenterY()) / height * pitchAngleW);
                float targetGimbalPitch = (float) (AiriaDroneStatus.getDroneStatus().gimbalPitch + offsetGimbalPitch);
                AiriaCamera.rotateGimbalSync(targetGimbalPitch, null, false);
                ok = true;
                Log.i(TAG, "rectify ganzi, found: %s", ganziResult);
                break;
            } else if (System.currentTimeMillis() - startTime > 2_000L) {
                ok = true;
                Log.i(TAG, "rectify ganzi, timeout");
                break;
            }
        }
    }

    private void fly2StartPoint() throws InterruptedException {
        peiWangNavHandler.autoPilotUxNotifyStageChanged("通道建模：飞向起始点");
        // 飞到开始点
        boolean rightOfTower = (peiWangNavHandler.getCurrentTowerShotStrategy().flyDirection == 1);
        int fuhao = (rightOfTower ? 1 : -1);
        float hOffsetDistance = PeiWangNavHandler.CHANNEL_START_POINT_H_OFFSET * fuhao;
        float vOffsetDistance = PeiWangNavHandler.CHANNEL_START_POINT_V_OFFSET;
        double nextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
        double crtRelativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        double targetRelAlt = crtRelativeAlt + vOffsetDistance;
        LocationCoordinate2D targetPoint = getTargetPoint(towerTopPointSimpleData.getLat(),
                towerTopPointSimpleData.getLon(),
                Math.abs(hOffsetDistance),
                getFixedIncludedAngle(nextTowerDirectionAngle + 90 * (rightOfTower ? 1 : -1)));
        moveTargetPointByVelocity(targetPoint.getLatitude(), targetPoint.getLongitude(), targetRelAlt,
                new TargetMoveConfig.Builder()
                        .gimbalPitchWhenForward(0.0F)
                        .rotateUavYawBeforeMove(true)
                        .estimatedDistance(10.0)
                        .build());

        // 朝向通道
        rotateAircraftHeadAndGimbalPitch(getFixedIncludedAngle(nextTowerDirectionAngle - 90 * (rightOfTower ? 1 : -1)),
                -45.0F);
    }

    /**
     * 如果下一级塔在靠近，则飞到该塔上方，减少"'靠近塔'误识别"
     */
    private void checkAndDoActionIfNextTowerNear() throws InterruptedException {
        /*
         * boolean mockNextTowerNear = (peiWangNavSetting.getSafeRelativeAlt() < 19);
         * if (mockNextTowerNear) {
         */
        if (peiWangNavHandler.isNextTowerNear()) {
            double offsetDis2NextNearTower = 1.5;
            if (isPointMove) {
                LocationCoordinate2D targetPoint;
                if (!peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
                    targetPoint = getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(),
                            offsetDis2NextNearTower, nextTowerDirectionAngle);
                } else {
                    targetPoint = getTargetPoint(AiriaDroneStatus.getDroneStatus().latitude,
                            AiriaDroneStatus.getDroneStatus().longitude, offsetDis2NextNearTower,
                            nextTowerDirectionAngle);
                }
                moveTargetPointByVelocity(targetPoint.getLatitude(), targetPoint.getLongitude());
            }
        }
    }

    private static final double SIDE_DIS_2_TOWER_CENTER = 1.6;
    private static final double BACK_DIS_2_TOWER_CENTER = 4;
    private static final double BACK_DIS_2_TOWER_CENTER_4_CAL_TOWER_HEIGHT = 6;

    private void getAllFlyPointLocations() {
        backPoint = getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(),
                BACK_DIS_2_TOWER_CENTER, getFixedIncludedAngle(nextTowerDirectionAngle - 180));
        leftBackPoint = getTargetPoint(backPoint.getLatitude(), backPoint.getLongitude(), SIDE_DIS_2_TOWER_CENTER,
                getFixedIncludedAngle(nextTowerDirectionAngle - 90));
        rightBackPoint = getTargetPoint(backPoint.getLatitude(), backPoint.getLongitude(), SIDE_DIS_2_TOWER_CENTER,
                getFixedIncludedAngle(nextTowerDirectionAngle + 90));

        backPoint4CalTowerHeight = getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(),
                BACK_DIS_2_TOWER_CENTER_4_CAL_TOWER_HEIGHT, getFixedIncludedAngle(nextTowerDirectionAngle - 180));
    }

    private int gimbalPitch4FindNextTower() {
        return -15;
    }

    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime)
            throws InterruptedException {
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

        if (detectResults != null) {
            tmpResultList.clear();
            tmpResultList.addAll(detectResults);
            mLstSetResultTime = System.currentTimeMillis();
        }

        if (nextShot) {
            done();
        }
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        //PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_enter_peiwang_shot_stage);
        // AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_Nav_go,
        // true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        /*
         * if (!AiProvider.getINSTANCE().isInited()) {
         * onError(AiProvider.ModelType.Pei_Dian_Nav_go + "初始化失败");
         * return;
         * }
         */
    }

    @Override
    public void checkParams() {

    }

    @Override
    public String stageDescription() {
        return "导线建模";
    }

    @Override
    public void manualTouchStart() {

    }

    private AtomicBoolean daoxianModelingStartMsgSend = new AtomicBoolean(false);
    private AtomicBoolean daoxianModelingEndMsgSend = new AtomicBoolean(false);

    private void checkAndNotifyEndWhenError() {
        if (daoxianModelingStartMsgSend.get() && !daoxianModelingEndMsgSend.get()) {
            peiWangNavHandler.plNotifyDaoxianModeling(PlReqDaoxianModeling.CMD_REACH_END_POINT, false, null);
        }
    }

    @Override
    public void stop() {
        checkAndNotifyEndWhenError();
        if (threadForNavGoSHotting != null && threadForNavGoSHotting.isAlive()) {
            threadForNavGoSHotting.interrupt();
        }
        super.stop();
    }
}
