package com.fczw.aipatrol.autopilot.peiwang.stage;

import android.annotation.SuppressLint;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import cn.maicro.util.ResultConvertUtil;
import com.airia.drone.application.App;
import com.airia.drone.core.AiriaAircraft;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaGimbalPitchRotateManager;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.payload.core.PlManager;
import com.airia.drone.payload.core.PlObsDataManager;
import com.airia.drone.payload.data.AiriaCMDType;
import com.airia.drone.payload.data.PlBaseResp;
import com.airia.drone.payload.data.PlReqDaoxianInfoDetect;
import com.airia.drone.payload.data.PlReqExtractDaoxian;
import com.airia.drone.payload.data.PlReqObsInfoDetect;
import com.airia.drone.payload.data.PlReqPathSafety;
import com.airia.drone.payload.data.PlReqPcBroadcastDetect;
import com.airia.drone.payload.data.PlReqSlamInfoDetect;
import com.airia.drone.payload.data.PlReqTowerInfoDetect;
import com.airia.drone.payload.data.PlRespPathSafety;
import com.airia.drone.payload.data.PlRespSlamInfoDetect;
import com.alibaba.fastjson.JSON;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.Node;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetDirectionData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetPathData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetPointData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetRectData;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.peiwang.control.PIDController;
import com.fczw.aipatrol.autopilot.peiwang.data.CombineResult;
import com.fczw.aipatrol.autopilot.peiwang.data.DronePosture;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangTaShangSheBeiResultData;
import com.fczw.aipatrol.autopilot.peiwang.data.TongDaoLine;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerAttrBean;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShootPointLocation;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.util.AIPhotoRecorder;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DegreeConvertUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.PointClustering;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.FlyErrorNotifier;
import com.fczw.aipatrol.wp.FlyTask;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.key.FlightControllerKey;
import dji.sdk.keyvalue.key.KeyTools;
import dji.sdk.keyvalue.value.camera.CameraFocusMode;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.common.LocationCoordinate3D;
import dji.sdk.keyvalue.value.common.Velocity3D;
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution;
import dji.v5.common.utils.GpsUtils;
import dji.v5.manager.KeyManager;
import dji.v5.utils.common.JsonUtil;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;
import kotlin.text.Charsets;
import org.opensextant.geodesy.Angle;
import org.opensextant.geodesy.Geodetic2DArc;
import org.opensextant.geodesy.Geodetic2DPoint;
import org.opensextant.geodesy.Latitude;
import org.opensextant.geodesy.Longitude;
import rtk.MaicroRtkApi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler.OBSTACLE_DIRECTION_FORWARD;

public abstract class BaseNavStage extends Node<BaseNavStage> {
    protected PeiWangNavHandler peiWangNavHandler;
    private int[] needed_labels;
    protected double kp;
    private long timeOnEnter;
    protected String TAG = "Patrol@PeiWang@" + getClass().getSimpleName();
    protected String stagePrefix;
    protected LineTowerTaskData currentLineTowerTaskData;
    protected int width = AiProvider.getINSTANCE().getBitmapWH().width;
    protected int height = AiProvider.getINSTANCE().getBitmapWH().height;
    // 横向（水平） ≈71.6°
    // 纵向（垂直） ≈56.6°
    protected double yawAngleW = 74.1;
    protected double pitchAngleW = 56.7;
    protected PointSimpleData towerTopPointSimpleData;
    protected ManualTargetPathData manualTargetPathData = ManualTargetPathData.buildEmpty();
    protected ManualTargetPointData manualTargetPointData = ManualTargetPointData.buildEmpty();
    protected ManualTargetDirectionData manualTargetDirectionData = ManualTargetDirectionData.buildEmpty();
    protected ManualTargetRectData manualTargetRectData = ManualTargetRectData.buildEmpty();
    protected PeiWangNavSetting peiWangNavSetting;

    /**
     * 当前阶段需要的辅助手段类型
     */
    protected ManualHelpType manualHelpType = ManualHelpType.NONE;
    protected boolean needDrawAiResult = true;
    protected List<Result> tmpResultList = new CopyOnWriteArrayList<>();
    protected List<PeiWangTaShangSheBeiResultData> sheBeiResultDataList = new ArrayList<>();
    protected List<PeiWangTaShangSheBeiResultData> shotSheBeiResultDataList = new ArrayList<>();

    protected List<PeiWangTaShangSheBeiResultData> towerNoResultDataList = new ArrayList<>();
    protected List<PeiWangTaShangSheBeiResultData> shotTowerNoResultDataList = new ArrayList<>();
    protected boolean isPointMove = false;
    protected int shootCount = 0, currentCount = 0;

    protected long mLstGetResultTime = -1L;
    protected long mLstSetResultTime = -1L;

    protected long firstFixNextTowerLineStartTime = 0L;

    protected double fixedNextTowerDirectionAngle = -200;
    protected String basicStagePrefix;

    protected double nextTowerDirectionAngle;
    protected double preTowerDirectionAngle;

    protected TowerShootPointLocation towerHeadPoint, towerPanoramaPoint, leftFrontPoint, rightBackPoint, leftMiddlePoint, rightMiddlePoint, rightFrontPoint, leftBackPoint, shootTowerNoCorrectPoint;
    protected TowerShootPointLocation leftShootTowerNoPoint = null;
    protected TowerShootPointLocation rightShootTowerNoPoint = null;

    protected List<Result> getLatestResult() {
        mLstGetResultTime = System.currentTimeMillis();
        return tmpResultList;
    }

    protected void waitFrameReady() throws InterruptedException {
        waitFrameReady(1);
        boolean frameUpdated = (mLstSetResultTime > mLstGetResultTime);
        if (!frameUpdated) {
            waitFrameReady(0.5F);
            frameUpdated = (mLstSetResultTime > mLstGetResultTime);
            if (!frameUpdated) {
                waitFrameReady(0.25F);
            }
        }
    }

    protected void waitInvalidFrameGone() throws InterruptedException {
        waitFrameReady(6);
    }

    protected void waitFrameReady(float multiple) throws InterruptedException {
        // 100 改为 50， 平均 1 个塔快 10 秒
        sleep((int) (100 * multiple), "等待画面到位");
    }

    public int[] getNeeded_labels() {
        return needed_labels;
    }

    public boolean needArrow() {
        return false;
    }

    public String getCurrentStagePrefix() {
        return stagePrefix != null ? stagePrefix : stageDescription();
    }

    public BaseNavStage(int[] needed_labels, PeiWangNavSetting peiWangNavSetting) {
        this.needed_labels = needed_labels;
        this.peiWangNavHandler = PeiWangNavHandler.getInstance();
        this.peiWangNavSetting = peiWangNavSetting;
        this.kp = peiWangNavSetting.getKp();
    }

    public void enter() throws InterruptedException {
        try {
            AiriaFlightController.refreshStickControlMode();

            peiWangNavHandler.handleStageEnter();
            // ToastUtils.setResultToToast("进入了" + stageDescription());
            Log.i(TAG, "进入了" + stageDescription());
            checkParams();
            timeOnEnter = System.currentTimeMillis();
            peiWangNavHandler.setActiveStage(this);
            makeAiDetectReady();
            peiWangNavHandler.handleManualHelpTypeSet(getManualType());
        } catch (Exception e) {
            throw new InterruptedException(e.getMessage());
        }
    }

    public void done() throws InterruptedException {
        try {
            if (this.getNext() != null) {
                Log.i(TAG, "enter next stage");
                this.getNext().enter();
            } else {
                Log.i(TAG, "done current stage");
                peiWangNavHandler.done();
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    protected void hoverUntilStop(double speedTolerance, double targetYaw) throws InterruptedException {
        final double yawMoveTolerance;
        if (AiriaDroneStatus.mediumSizeUav()) {
            yawMoveTolerance = 1.5;
        } else {
            yawMoveTolerance = 1.0;
        }

        long startTime = System.currentTimeMillis();
        while (System.currentTimeMillis() - startTime < 5_000L) {
            // 检查是否正在退出自适应
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " hoverUntilStop, detected exiting state, abort");
                hover();
                throw new InterruptedException("自适应退出中断");
            }
            boolean almostStop = false;
            boolean yawMeet = false;

            Velocity3D velocity3D = KeyManager.getInstance()
                    .getValue(KeyTools.createKey(FlightControllerKey.KeyAircraftVelocity));
            if (velocity3D == null) {
                break;
            }
            Double x = velocity3D.getX();
            Double y = velocity3D.getY();
            Double z = velocity3D.getZ();
            if (x == null || y == null || z == null) {
                break;
            }
            if (Math.abs(x) < speedTolerance && Math.abs(y) < speedTolerance && Math.abs(z) < speedTolerance) {
                almostStop = true;
            }
            double currentYawError = DegreeConvertUtil.minusYawWithFuhao(targetYaw,
                    AiriaDroneStatus.getDroneStatus().aircraftYaw);
            if (Math.abs(currentYawError) < yawMoveTolerance) {
                currentYawError = 0.0;
                yawMeet = true;
            }
            setControlSpeed(0.0, 0.0, currentYawError, 0.0);
            Log.i(TAG, "hoverUntilStop, x=" + x + ", y=" + y + ", z=" + z + ", yaw=" + currentYawError);

            if (almostStop && yawMeet) {
                break;
            }

            Thread.sleep(50);
        }
    }

    public void hover() {
        AiriaFlightController.hoverAircraft();
    }

    protected double updateSpeedWithCheckObstacle(double speed, int direction) {
        /*
         * final float obstacleDistance;
         * if (AiriaDroneController.INSTANCE.isInSimulation()) {
         * obstacleDistance = -1;
         * } else {
         * obstacleDistance = peiWangNavHandler.getObstacleDistance(direction);
         * }
         * if (obstacleDistance != -1) {
         * double speedLevel = AiriaFlightController.getSpeedLevel();
         * int speedFuhao = (speed > 0 ? 1 : -1);
         * double speedValue = Math.abs(speed);
         *
         * // 5 米内直接停止：8 米限速 4 米，假设 500 毫秒(下一帧不超过500ms)后，移动 2 米，距离变为 6 米，此时速度强制变为 0
         * if (obstacleDistance < 4) {
         * speed = 0;
         * Log.i(TAG, getCurrentStagePrefix() + String.
         * format("obstacle near: direction: %s, distance: %s, adjust speed to: %s",
         * direction, obstacleDistance, speed));
         * } else if (obstacleDistance < speedValue * speedLevel * 2) {
         * speed = (obstacleDistance / (2 * speedLevel) * speedFuhao);
         * Log.i(TAG, getCurrentStagePrefix() + String.
         * format("obstacle near: direction: %s, distance: %s, adjust speed to: %s",
         * direction, obstacleDistance, speed));
         * }
         * }
         */
        return speed;
    }

    protected void setControlSpeedWithCheckObstacle(double speedRight,
                                                    double speedForward,
                                                    double speedYawCounterClockWise,
                                                    double speedUpward) {
        Log.i(TAG, getCurrentStagePrefix() + "set speed r=" + speedRight +
                " f=" + speedForward + " y=" + speedYawCounterClockWise +
                ",u=" + speedUpward);
        double speedRightNow = speedRight/*
         * > 0 ? updateSpeedWithCheckObstacle(speedRight, OBSTACLE_DIRECTION_RIGHT) :
         * updateSpeedWithCheckObstacle(speedRight, OBSTACLE_DIRECTION_LEFT)
         */;
        double speedForwardNow = speedForward/*
         * > 0 ? updateSpeedWithCheckObstacle(speedForward,
         * OBSTACLE_DIRECTION_FORWARD) : updateSpeedWithCheckObstacle(speedForward,
         * OBSTACLE_DIRECTION_BACKWARD)
         */;
        double speedUpwardNow = speedUpward/*
         * > 0 ? updateSpeedWithCheckObstacle(speedUpward, OBSTACLE_DIRECTION_UPWARD)
         * : updateSpeedWithCheckObstacle(speedUpward, OBSTACLE_DIRECTION_DOWNWARD)
         */;

        AiriaFlightController.setControlDataOfDistance(
                speedRightNow,
                speedForwardNow,
                speedYawCounterClockWise,
                speedUpwardNow);
    }

    public void setSmoothControlSpeed(double speedRight,
                                      double speedForward,
                                      double speedYawCounterClockWise,
                                      double speedUpward) {
        setSmoothControlSpeed(speedRight, speedForward, speedYawCounterClockWise, speedUpward, false);
    }

    public void setSmoothControlSpeed(double speedRight,
                                      double speedForward,
                                      double speedYawCounterClockWise,
                                      double speedUpward, boolean ignoreKp) {
        double actualSpeedForward = ignoreKp ? speedForward : speedForward * kp;
        double actualSpeedRight = ignoreKp ? speedRight : speedRight * kp;
        double actualSpeedUpward = ignoreKp ? speedUpward : speedUpward * kp;
        double actualSpeedYawCounterClockWise = ignoreKp ? speedYawCounterClockWise : speedYawCounterClockWise * kp;

        double newSpeedForward = peiWangNavHandler.smoothAndUpdateVx(actualSpeedForward);
        double newSpeedRight = peiWangNavHandler.smoothAndUpdateVy(actualSpeedRight);
        double newSpeedUpward = peiWangNavHandler.smoothAndUpdateVz(actualSpeedUpward);
        double newSpeedYawCounterClockWise = peiWangNavHandler.smoothAndUpdateVyaw(actualSpeedYawCounterClockWise);

        setControlSpeed(newSpeedRight / kp, newSpeedForward / kp, newSpeedYawCounterClockWise / kp, newSpeedUpward / kp);
    }

    public boolean setControlSpeedWithCheckPl(double speedRight,
                                              double speedForward,
                                              double speedYawCounterClockWise,
                                              double speedUpward,
                                              @Nullable Result closedTowerHeadResult,
                                              boolean uavReachTowerTopCenter) throws InterruptedException {
        // 定义：
        // pl：从点云中计算得到的速度控制量；
        // pos_candidate: 点云得到的杆塔位置(未确定)；
        // pos_ready: 点云得到的杆塔位置(已确定)；
        // pos: pos_candidate 和 pos_ready 的总称, pos_ready > pos_candidate；
        // view：视觉计算结果；

        // 如果“启用绕障”，则：
        ////// x速度，min(pl, pos > view)
        ////// z速度, pl > pos > view
        ////// y速度, pl > pos > view
        ////// yaw速度, pl > view
        // 否则：
        ////// 如果pos_ready有效：
        ////////// 直接飞过去；
        ////// 否则：
        ////////// x速度，pos > view
        ////////// z速度，pos > view
        ////////// y速度，pos > view
        ////////// yaw速度，view

        // 云台pitch调整
        // pos > view

        boolean obsDetectOpen = peiWangNavHandler.getFuncObsInfoDetectOpen();

        final Double offsetGimbalPitchFromView;
        final double speedXFromView = speedForward * kp;
        final double speedZFromView = speedUpward * kp;
        final double speedYFromView = speedRight * kp;
        final double speedYawFromView = speedYawCounterClockWise * kp;

        if (closedTowerHeadResult == null) {
            offsetGimbalPitchFromView = null;
        } else {
            float centerOffsetY = height / 2F - closedTowerHeadResult.getCorrectCenterY();
            if (centerOffsetY < -1) {
                offsetGimbalPitchFromView = centerOffsetY / height * pitchAngleW;
            } else {
                offsetGimbalPitchFromView = null;
            }
        }

        double[] plXzControlSpeed = PlObsDataManager.getInstance().getPlXZControlSpeed1();
        boolean plXzControlValid = plXzControlSpeed[0] > 0.0;
        final Double speedXFromPl;
        final Double speedZFromPl;
        if (plXzControlValid) {
            speedXFromPl = plXzControlSpeed[1];
            speedZFromPl = plXzControlSpeed[2];
        } else {
            speedXFromPl = null;
            speedZFromPl = null;
        }
        double[] plYYawControlSpeed = peiWangNavHandler.getPlYYawControlSpeed(uavReachTowerTopCenter);
        boolean plYYawControlValid = plYYawControlSpeed[0] > 0.0;
        final Double speedYFromPl;
        final Double speedYawFromPl;
        if (plYYawControlValid) {
            speedYFromPl = plYYawControlSpeed[1];
            speedYawFromPl = plYYawControlSpeed[2];
        } else {
            speedYFromPl = null;
            speedYawFromPl = null;
        }

        double[] candidateTowerInfo = peiWangNavHandler.getCandidateTowerInfo();
        boolean towerPosReady = (candidateTowerInfo != null && Math.abs(candidateTowerInfo[0]) < 181);
        final double[] towerPosInfo;
        if (towerPosReady) {
            towerPosInfo = candidateTowerInfo;
        } else {
            towerPosInfo = peiWangNavHandler.getBestPlTowerInfo(currentLineTowerTaskData.getNextTowerDirectionAngle(), closedTowerHeadResult, height, pitchAngleW);
        }

        boolean enable_pos_data = false;
        Double offsetGimbalPitchFromPos;
        Double speedXFromPos;
        Double speedZFromPos;
        Double speedYFromPos;

        double dis2NextTower = 0;
        final Double uavAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
        final double uavRelAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        final double uavLat = AiriaDroneStatus.getDroneStatus().latitude;
        final double uavLng = AiriaDroneStatus.getDroneStatus().longitude;
        final double uavHead = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        if (towerPosInfo != null && uavAbsAlt != null) {
            final double towerTopRelAlt = uavRelAlt - uavAbsAlt + towerPosInfo[2];

            dis2NextTower = GpsUtils.distance(uavLat, uavLng, towerPosInfo[0], towerPosInfo[1]);
            final double offsetAlt2TowerTop = towerTopRelAlt - uavRelAlt;

            // 无人机距离塔顶的距离
            final double uav2TowerTopVOffsetMax = 3.0;
            final double uav2TowerTopVOffsetMin = 2.3;
            final double targetRelAltMax = towerTopRelAlt + uav2TowerTopVOffsetMax;
            final double targetRelAltMin = towerTopRelAlt + uav2TowerTopVOffsetMin;
            // 选择就近的高度
            final double targetRelAlt;
            if (uavRelAlt > targetRelAltMax) {
                targetRelAlt = targetRelAltMax;
            } else if (uavRelAlt < targetRelAltMin) {
                targetRelAlt = targetRelAltMin;
            } else {
                targetRelAlt = uavRelAlt;
            }
            final double offsetAlt2Target = targetRelAlt - uavRelAlt;


            final double head2Target = WayPointKit.getA(uavLat, uavLng, towerPosInfo[0], towerPosInfo[1]);
            final double horizontalDegree2Target = DegreeConvertUtil.minusYawWithFuhao(head2Target, uavHead);
            final double horizontalRad2Target = Math.toRadians(horizontalDegree2Target);
            final boolean horizontalAngleSignificant = (Math.abs(horizontalDegree2Target) > 1.0);

            final double distanceX2NextTower = dis2NextTower * Math.abs(Math.cos(horizontalRad2Target));
            final double distanceY2NextTowerWithFuhao = dis2NextTower * Math.sin(horizontalRad2Target);
            final double distanceY2NextTower = Math.abs(distanceY2NextTowerWithFuhao);

            final double verticalDegree2Target = Math.toDegrees(Math.atan2(offsetAlt2Target, distanceX2NextTower));
            final double verticalRad2Target = Math.toRadians(verticalDegree2Target);

            offsetGimbalPitchFromPos = Math.toDegrees(Math.atan2(offsetAlt2TowerTop, distanceX2NextTower));

            final boolean nextTowerInfoShouldReady = (!towerPosReady && dis2NextTower < 8.0);
            if (nextTowerInfoShouldReady) {
                peiWangNavHandler.setCandidateTowerInfo(towerPosInfo);
                peiWangNavHandler.handleClearTrackingView();
            }
            // 距离足够近时直接飞到目标并退出飞塔
            boolean directFlyReady = !obsDetectOpen
                    ? dis2NextTower < 8.0
                    : dis2NextTower < 2.0;
            if (directFlyReady) {
                double flyTargetAlt = !obsDetectOpen
                        ? targetRelAlt                 // 关闭绕障：飞到塔顶上方 2.3~3m
                        : uavRelAlt;                   // 开启绕障：保持当前高度飞过去
                Log.i(TAG, String.format(
                        "chkPl: directFly dis=%.1f obs=%b alt=%.1f → return", dis2NextTower, obsDetectOpen, flyTargetAlt));
                moveTargetPointByVelocity(towerPosInfo[0], towerPosInfo[1], flyTargetAlt,
                        new TargetMoveConfig.Builder()
                                .speedLimit((float) peiWangNavHandler.hSpeedLimit())
                                .smoothSpeed(true)
                                .rotateUavYawBeforeMove(false)
                                .build(), new GimbalPitchAdjustCooperateCallback(-90.0F));
                return true;
            }

            final double pos_control_gain = 0.6;

            final double maxSpeedX = peiWangNavHandler.getFlyControlParam().getMaxSpeedX();
            final double maxSpeedXz = maxSpeedX;

            // 最大速度限速
            final double preferSpeedX = Math.min(peiWangNavHandler.calMaxSpeedThatCanStopX(distanceX2NextTower), distanceX2NextTower * pos_control_gain);
            final double preferSpeedY = Math.signum(distanceY2NextTowerWithFuhao) *
                    Math.min(peiWangNavHandler.calMaxSpeedThatCanStopY(distanceY2NextTower), distanceY2NextTower * pos_control_gain);

            double limitSpeedX = maxSpeedXz * Math.cos(verticalRad2Target);
            if (horizontalAngleSignificant) {
                limitSpeedX = Math.min(limitSpeedX, Math.abs(preferSpeedY / Math.tan(horizontalRad2Target)));
            }

            boolean flyOverTarget = Math.abs(horizontalDegree2Target) > 90.0;
            double speedXSig = flyOverTarget ? -1.0 : 1.0;
            if (limitSpeedX < preferSpeedX) {
                speedXFromPos = limitSpeedX * speedXSig;
            } else {
                speedXFromPos = preferSpeedX * speedXSig;
            }
            speedZFromPos = Math.abs(speedXFromPos) * Math.tan(verticalRad2Target);
            if (horizontalAngleSignificant) {
                speedYFromPos = speedXFromPos * Math.tan(horizontalRad2Target);
            } else {
                speedYFromPos = 0.0;
            }
        } else {
            offsetGimbalPitchFromPos = null;
            speedXFromPos = null;
            speedZFromPos = null;
            speedYFromPos = null;
        }
        if (!enable_pos_data) {
            offsetGimbalPitchFromPos = null;
            speedXFromPos = null;
            speedZFromPos = null;
            speedYFromPos = null;
        }

        final double speedXBeforeSmooth;
        final double speedZBeforeSmooth;
        double speedYBeforeSmooth;
        double speedYawBeforeSmooth;
        boolean speedXShouldSmooth = true;
        boolean speedZShouldSmooth = true;

        if (obsDetectOpen) {
            final double speedXFromMinPosAndView;
            if (speedXFromPos != null) {
                speedXFromMinPosAndView = speedXFromPos;
            } else {
                speedXFromMinPosAndView = speedXFromView;
            }

            if (speedXFromPl != null) {
                if (speedXFromPl < speedXFromMinPosAndView) {
                    speedXBeforeSmooth = speedXFromPl;
                    if (plXzControlSpeed[3] > 0.0) {
                        speedXShouldSmooth = false;
                    }
                } else {
                    speedXBeforeSmooth = speedXFromMinPosAndView;
                }
            } else {
                speedXBeforeSmooth = speedXFromMinPosAndView;
            }

            if (speedZFromPl != null) {
                speedZBeforeSmooth = speedZFromPl;
                if (plXzControlSpeed[4] > 0.0) {
                    speedZShouldSmooth = false;
                }
            } else if (speedZFromPos != null) {
                speedZBeforeSmooth = speedZFromPos;
            } else {
                speedZBeforeSmooth = speedZFromView;
            }


            if (speedYFromPl != null) {
                speedYBeforeSmooth = speedYFromPl;
            } else if (speedYFromPos != null) {
                speedYBeforeSmooth = speedYFromPos;
            } else {
                speedYBeforeSmooth = speedYFromView;
            }

            if (speedYawFromPl != null) {
                speedYawBeforeSmooth = speedYawFromPl;
            } else {
                speedYawBeforeSmooth = speedYawFromView;
            }
        } else {
            if (speedXFromPos != null) {
                speedXBeforeSmooth = speedXFromPos;
            } else {
                speedXBeforeSmooth = speedXFromView;
            }

            if (speedZFromPos != null) {
                speedZBeforeSmooth = speedZFromPos;
            } else {
                speedZBeforeSmooth = speedZFromView;
            }

            if (speedYFromPos != null) {
                speedYBeforeSmooth = speedYFromPos;
            } else {
                speedYBeforeSmooth = speedYFromView;
            }

            speedYawBeforeSmooth = speedYawFromView;
        }

        if (!uavReachTowerTopCenter) {
            speedYBeforeSmooth = 0.0;
            speedYawBeforeSmooth = 0.0;

            // 如果在从slam开始点飞往塔顶，则根据杆塔经纬度计算横向速度（直直的前进可能会飞偏）
            double[] towerPosInfoTemp = peiWangNavHandler.getTowerPosInfo();
            if (towerPosInfoTemp != null && Math.abs(towerPosInfoTemp[0]) < 181.0) {
                double dis2TowerTemp = GpsUtils.distance(uavLat, uavLng, towerPosInfoTemp[0], towerPosInfoTemp[1]);
                // 防止因距离太短，导致计算的角度不准确
                if (dis2TowerTemp > 1.0) {
                    double angle2TowerTemp = WayPointKit.getA(uavLat, uavLng, towerPosInfoTemp[0], towerPosInfoTemp[1]);
                    double diffAngle2UavHead = DegreeConvertUtil.minusYawWithFuhao(angle2TowerTemp, uavHead);
                    if (Math.abs(diffAngle2UavHead) < 45.0) {
                        speedYBeforeSmooth = speedXBeforeSmooth * Math.tan(Math.toRadians(diffAngle2UavHead));
                    }
                }
            }
        }

        double speedXFinal = speedXShouldSmooth ? peiWangNavHandler.smoothAndUpdateVx(speedXBeforeSmooth) : speedXBeforeSmooth;
        double speedZFinal = speedZShouldSmooth ? peiWangNavHandler.smoothAndUpdateVz(speedZBeforeSmooth) : speedZBeforeSmooth;
        double speedYFinal = peiWangNavHandler.smoothAndUpdateVy(speedYBeforeSmooth);
        double speedYawFinal = peiWangNavHandler.smoothAndUpdateVyaw(speedYawBeforeSmooth);

        Log.i(TAG, String.format(
                "chkPl: obs=%b pl(%d,%.1f,%.1f,%d,%d) pos(%d,%.1f,%.1f,%.1f,%.1f,[%s,%s,%s]) view(%.1f,%.1f) src(%d,%d,%d) out(%.2f,%.2f,%.2f,%.2f)",
                obsDetectOpen,
                plXzControlValid ? 1 : 0,
                speedXFromPl != null ? speedXFromPl : 0,
                speedZFromPl != null ? speedZFromPl : 0,
                plXzControlValid && plXzControlSpeed[3] > 0 ? 1 : 0,
                plXzControlValid && plXzControlSpeed[4] > 0 ? 1 : 0,
                speedXFromPos != null ? 1 : 0,
                speedXFromPos != null ? speedXFromPos : 0,
                speedYFromPos != null ? speedYFromPos : 0,
                speedZFromPos != null ? speedZFromPos : 0,
                dis2NextTower,
                towerPosInfo != null ? String.format("%.6f", towerPosInfo[0]) : "null",
                towerPosInfo != null ? String.format("%.6f", towerPosInfo[1]) : "null",
                towerPosInfo != null ? String.format("%.2f", towerPosInfo[2]) : "null",
                speedXFromView, speedZFromView,
                speedXBeforeSmooth == speedXFromView ? 0 : (speedXFromPl != null && speedXBeforeSmooth == speedXFromPl ? 1 : (speedXFromPos != null && speedXBeforeSmooth == speedXFromPos ? 2 : 3)),
                speedZBeforeSmooth == speedZFromView ? 0 : (speedZFromPl != null && speedZBeforeSmooth == speedZFromPl ? 1 : (speedZFromPos != null && speedZBeforeSmooth == speedZFromPos ? 2 : 3)),
                speedYBeforeSmooth == speedYFromView ? 0 : (speedYFromPos != null && speedYBeforeSmooth == speedYFromPos ? 2 : 3),
                speedXFinal, speedZFinal, speedYFinal, speedYawFinal));

        setControlSpeed(speedYFinal / kp, speedXFinal / kp, speedYawFinal / kp, speedZFinal / kp);

        final double offsetGimbalPitchFinal;
        if (offsetGimbalPitchFromPos != null) {
            offsetGimbalPitchFinal = offsetGimbalPitchFromPos;
        } else if (offsetGimbalPitchFromView != null) {
            offsetGimbalPitchFinal = offsetGimbalPitchFromView;
        } else {
            offsetGimbalPitchFinal = 0.0;
        }
        AiriaGimbalPitchRotateManager.Companion.getInstance().rotateGimbalPitchBySpeed((int) offsetGimbalPitchFinal, true);

        return false;
    }

    public double[] getCurrentSpeed() {
        double[] resArray = new double[3];

        double xSpeedNow = 0.0;
        double ySpeedNow = 0.0;
        double vSpeedNow = 0.0;
        Velocity3D velocity3D = KeyManager.getInstance()
                .getValue(KeyTools.createKey(FlightControllerKey.KeyAircraftVelocity));
        if (velocity3D != null) {
            xSpeedNow = velocity3D.getX();
            ySpeedNow = velocity3D.getY();
            vSpeedNow = -velocity3D.getZ();
        }
        resArray[0] = xSpeedNow;
        resArray[1] = ySpeedNow;
        resArray[2] = vSpeedNow;
        return resArray;
    }

    public void setControlSpeed(double speedRight,
                                double speedForward,
                                double speedYawCounterClockWise,
                                double speedUpward) {
        setControlSpeed(speedRight, speedForward, speedYawCounterClockWise, speedUpward, false);
    }

    public void setControlSpeed(double speedRight,
                                double speedForward,
                                double speedYawCounterClockWise,
                                double speedUpward,
                                boolean ignoreKp) {
        Log.i(TAG, getCurrentStagePrefix() + "set speed r=" + speedRight +
                " f=" + speedForward + " y=" + speedYawCounterClockWise +
                ",u=" + speedUpward);
        AiriaFlightController.setControlDataOfDistance(speedRight, speedForward,
                speedYawCounterClockWise, speedUpward, ignoreKp);
    }

    protected int getCloseAngleCount(double a1, double offset, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < results.size(); i++) {
            Result result = results.get(i);
            if (result.iskeyPoint) {
                try {
                    // Log.i(TAG, "目标角度" + a1 + ",角度差" + Math.abs(getFixedIncludedAngle(a1 -
                    // result.slopeDegree)) + "，容忍值" + offset);
                    if (Math.abs(getFixedIncludedAngle(a1 - result.slopeDegree)) < offset) {
                        count++;
                    }
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "相近角度计算");
                }
            }
        }
        Log.i(TAG, getCurrentStagePrefix() + "目标角度" + a1 + ",相近角度个数" + count);
        return count;
    }

    protected double getBestAngle(double a1, double offset, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return a1;
        }

        List<Double> closeErrorAngleList = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            Result result = results.get(i);
            if (result.iskeyPoint) {
                try {
                    double angelError = getFixedIncludedAngle(result.slopeDegree - a1);
                    if (Math.abs(angelError) < offset) {
                        closeErrorAngleList.add(angelError);
                    }
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, getCurrentStagePrefix() + "相近角度计算");
                }
            }
        }
        if (!closeErrorAngleList.isEmpty()) {
            double sum = 0;
            for (Double tmpAngle : closeErrorAngleList) {
                sum += tmpAngle;
            }
            double average = sum / closeErrorAngleList.size();
            double result = getFixedIncludedAngle(average + a1);
            Log.i(TAG, getCurrentStagePrefix() + "目标角度" + a1 + "，容忍值" + offset +
                    ",相近角度误差集平均值" + average + ",最后值" + result);
            return result;
        }
        return a1;
    }

    /**
     * 返回a1和a2与direct方向更接近的角度值
     *
     * @param a1
     * @param a2
     * @param direct
     * @return
     */
    protected double getCloserAngle(double a1, double a2, double direct) {
        double offset1 = Math.abs(a1 - direct);
        double offset2 = Math.abs(a2 - direct);
        if (offset1 > 180) {
            offset1 = 360 - offset1;
        }
        if (offset2 > 180) {
            offset2 = 360 - offset2;
        }
        if (offset1 >= offset2) {
            return a2;
        } else {
            return a1;
        }
    }

    protected double getSlopeAngleFromHeadAndDirection(double head, double direction) {
        double offset = direction - head;
        double targetSlopeAngle = 90 - offset;
        if (targetSlopeAngle > 180) {
            targetSlopeAngle = targetSlopeAngle - 360;
        }
        return targetSlopeAngle;
    }

    protected double getDirectionFromSlopAngle(double slopAngle) {
        double fixedAircraftHead = AiriaDroneStatus.getDroneStatus().aircraftYaw
                + AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
        if (fixedAircraftHead > 180) {
            fixedAircraftHead = (fixedAircraftHead - 360);
        } else if (fixedAircraftHead < -180) {
            fixedAircraftHead = fixedAircraftHead + 360;
        }
        double direction = fixedAircraftHead + (90 - slopAngle);
        if (direction > 180) {
            direction = direction - 360;
        } else if (direction < -180) {
            direction = direction + 360;
        }
        return direction;
    }

    /**
     * 将角度转换到[-180，180]
     */
    public double getFixedIncludedAngle(double angle, boolean rotateRight) {
        angle %= 360;
        if (angle == 0) {
            return angle;
        }
        if (angle > 0 && !rotateRight) {
            angle -= 360;
        }
        if (angle < 0 && rotateRight) {
            angle += 360;
        }
        return angle;
    }

    /**
     * 将角度转换到[-180，180]
     */
    public double getFixedIncludedAngle(double angle) {
        if (angle > 180) {
            return (float) (angle - 360);
        } else if (angle < -180) {
            return (float) (angle + 360);
        }
        return angle;
    }

    public double getAntiAngle(double andle) {
        return getFixedIncludedAngle(andle + 180);
    }

    public void checkSpeedControl() throws InterruptedException {
        try {
            String error = AiriaFlightController.startSpeedController();
            if (error != null) {
                // onError("无法使用速度控制," + error);
                throw new InterruptedException("无法使用速度控制," + error);
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    private final PIDController xPid = new PIDController(0.6, 0.01, 0.2);
    private final PIDController yPid = new PIDController(0.6, 0.01, 0.2);
    private final PIDController zPid = new PIDController(1.2, 0.03, 0.4);
    private final PIDController yawPid = new PIDController(1.2, 0.03, 0.3);

    private double getM3DynamicXyLimit(double distanceInMeters) {
        final double baseLimit = Math.min(Math.sqrt(distanceInMeters) * 0.8, Math.min(8.0, peiWangNavHandler.hSpeedLimit()));
        return Math.max(0.6, baseLimit);
    }

    private double getM3MinYawLimit(double yawErrorAbs) {
        if (yawErrorAbs > 15.0) {
            return 8.0;
        }
        if (yawErrorAbs > 6.0) {
            return 6.0;
        }
        return 5.0;
    }

    public void uavAttitudeTo(double targetLat, double targetLng) throws InterruptedException {
        uavAttitudeTo(targetLat, targetLng, AiriaDroneStatus.getDroneStatus().relativeAlt);
    }

    public void uavAttitudeTo(double targetLat, double targetLng, double targetRelAlt) throws InterruptedException {
        uavAttitudeTo(targetLat, targetLng, targetRelAlt, AiriaDroneStatus.getDroneStatus().aircraftYaw);
    }

    public void uavAttitudeTo(double targetLat, double targetLng, double targetRelAlt, double targetYaw)
            throws InterruptedException {
        uavAttitudeTo(targetLat, targetLng, targetRelAlt, targetYaw, null);
    }

    @SuppressLint("DefaultLocale")
    public void uavAttitudeTo(double targetLat, double targetLng, double targetRelAlt, double targetYaw,
                              @Nullable UavAttitudeAdjustCooperateCallback callback)
            throws InterruptedException {
        final double yawMoveTolerance;
        final double altMoveTolerance = 0.5;
        final boolean isM3 = AiriaAircraft.isMavic3_Enterprice();
        if (AiriaDroneStatus.mediumSizeUav()) {
            yawMoveTolerance = 1.5;
        } else {
            yawMoveTolerance = 1.0;
        }
        try {
            double startUavLat = AiriaDroneStatus.getDroneStatus().latitude;
            double startUavLng = AiriaDroneStatus.getDroneStatus().longitude;
            double startUavAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
            double startUavYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
            double startDistanceInMeters = GpsUtils.distance(startUavLat, startUavLng, targetLat, targetLng);
            double startYawOffset = Math.abs(DegreeConvertUtil.minusYawWithFuhao(targetYaw, startUavYaw));
            double startAltOffset = Math.abs(targetRelAlt - startUavAlt);
            Log.i(TAG, "uavAttitudeTo, startDistanceInMeters: %s, startYawOffset: %s, startAltOffset: %s",
                    startDistanceInMeters, startYawOffset, startAltOffset);
            if (startDistanceInMeters < 0.5 && startAltOffset < altMoveTolerance) {
                Log.i(TAG, "uavAttitudeTo, Target position already reached");
                moveTargetPointByVelocity(targetLat, targetLng, targetRelAlt,
                        new TargetMoveConfig.Builder()
                                .rotateUavYawBeforeMove(false)
                                .build());
                return;
            }

            final double xyLimit = Math.min(Math.sqrt(startDistanceInMeters) * 0.8,
                    Math.min(8.0, peiWangNavHandler.hSpeedLimit()));
            final double maxSpeedZ = peiWangNavHandler.getFlyControlParam().getMaxSpeedZ();
            final double zLimit = Math.min(startAltOffset / 2.0, Math.min(6.0, maxSpeedZ));
            xPid.setDeadband(0.2);
            yPid.setDeadband(0.2);
            zPid.setDeadband(altMoveTolerance);
            yawPid.setDeadband(yawMoveTolerance);

            if (isM3) {
                xPid.setKp(0.56);
                xPid.setKi(0.008);
                xPid.setKd(0.18);
                yPid.setKp(0.60);
                yPid.setKi(0.01);
                yPid.setKd(0.20);
                zPid.setKp(1.2);
                zPid.setKi(0.03);
                zPid.setKd(0.4);
                yawPid.setKp(0.98);
                yawPid.setKi(0.01);
                yawPid.setKd(0.32);
            } else {
                xPid.setKp(0.6);
                xPid.setKi(0.01);
                xPid.setKd(0.2);
                yPid.setKp(0.6);
                yPid.setKi(0.01);
                yPid.setKd(0.2);
                zPid.setKp(1.2);
                zPid.setKi(0.03);
                zPid.setKd(0.4);
                yawPid.setKp(1.2);
                yawPid.setKi(0.03);
                yawPid.setKd(0.3);
            }

            final double initialXyLimit = isM3 ? getM3DynamicXyLimit(startDistanceInMeters) : xyLimit;
            xPid.setLimit(-initialXyLimit, initialXyLimit, 8.0);
            yPid.setLimit(-initialXyLimit, initialXyLimit, 8.0);
            zPid.setLimit(-zLimit, zLimit, 12.0);
            final double maxYawOutput = isM3 ? 40.0 : 25.0;
            final double initialMinYawLimit = isM3 ? getM3MinYawLimit(startYawOffset) : 6.0;
            final double yawLimit = Math.min(Math.max(startYawOffset * 0.8, initialMinYawLimit), maxYawOutput);
            yawPid.setLimit(-yawLimit, yawLimit, maxYawOutput);
            Log.i(TAG, String.format("%s uavAttitudeTo init, isM3=%s, xyLimit=%.2f, yawLimit=%.2f, minYawLimit=%.2f, yawTolerance=%.2f",
                    stagePrefix, isM3, initialXyLimit, yawLimit, initialMinYawLimit, yawMoveTolerance));

            // 初始化PID控制器
            xPid.reset();
            yPid.reset();
            zPid.reset();
            yawPid.reset();
            PIDController.CalOffsetCallback yawCalOffsetCallback = new PIDController.CalOffsetCallback() {
                @Override
                public double calOffset(double setpoint, double currentValue) {
                    return DegreeConvertUtil.minusYawWithFuhao(setpoint, currentValue);
                }
            };

            // 设置目标值
            zPid.setSetpoint(targetRelAlt);
            yawPid.setSetpoint(targetYaw);

            // 记录开始时间
            final long startTime = System.currentTimeMillis();
            final long timeoutMs = 30_000; // 30秒超时

            // 主控制循环
            boolean timeout = true;
            while (System.currentTimeMillis() - startTime < timeoutMs) {
                // 检查是否正在退出自适应
                if (PeiWangNavHandler.getInstance().isExiting()) {
                    Log.i(TAG, stagePrefix + " uavAttitudeTo, detected exiting state, abort");
                    hover();
                    throw new InterruptedException("自适应退出中断");
                }
                // 获取当前状态
                AiriaDroneStatus status = AiriaDroneStatus.getDroneStatus();
                if (status == null) {
                    Log.e(TAG, stagePrefix + " uavAttitudeTo: Drone status is null");
                    Thread.sleep(50);
                    continue;
                }

                double droneLat = status.latitude;
                double droneLon = status.longitude;
                double droneYaw = status.aircraftYaw;
                double currentAlt = status.relativeAlt;

                // 计算水平距离和角度
                double distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLng);
                double bearing = WayPointKit.Companion.getA(droneLat, droneLon, targetLat, targetLng);

                // 计算目标点在无人机机体坐标系中的位置
                double relYaw = Math.toRadians(DegreeConvertUtil.minusYawWithFuhao(bearing, droneYaw));
                double targetX = distanceInMeters * Math.sin(relYaw);
                double targetY = distanceInMeters * Math.cos(relYaw);

                // 设置PID目标值
                xPid.setSetpoint(targetX);
                yPid.setSetpoint(targetY);

                double yawError = DegreeConvertUtil.minusYawWithFuhao(targetYaw, droneYaw);

                // 更新PID控制器
                double xOutput = xPid.update(0); // 当前X位置为0（机体坐标系）
                double yOutput = yPid.update(0); // 当前Y位置为0（机体坐标系）
                double zOutput = zPid.update(currentAlt);
                double yawOutput = yawPid.update(droneYaw, yawCalOffsetCallback);

                // 记录调试信息
                Log.i(TAG, String.format(
                        stagePrefix + " uavAttitudeTo, Control Output - X: %.2f, Y: %.2f, Z: %.2f, Yaw: %.2f, Dist: %.2fm, AltErr: %.2fm, YawErr: %.2f°",
                        xOutput, yOutput, zOutput, yawOutput,
                        distanceInMeters, targetRelAlt - currentAlt, yawError));

                // 应用控制输出
                setControlSpeed(xOutput / kp, yOutput / kp, yawOutput / kp, zOutput / kp);

                if (callback != null) {
                    callback.onCooperate();
                }

                // 检查是否到达目标
                if (distanceInMeters < 0.5 &&
                        Math.abs(targetRelAlt - currentAlt) < altMoveTolerance &&
                        Math.abs(DegreeConvertUtil.minusYawWithFuhao(targetYaw, droneYaw)) < yawMoveTolerance) {
                    Log.i(TAG, String.format("%s uavAttitudeTo, Target position reached, dist=%.2f, altErr=%.2f, yawErr=%.2f",
                            stagePrefix, distanceInMeters, targetRelAlt - currentAlt,
                            DegreeConvertUtil.minusYawWithFuhao(targetYaw, droneYaw)));
                    timeout = false;
                    hover();
                    break;
                }

                // 控制循环频率
                Thread.sleep(50);
            }

            if (callback != null) {
                callback.onDone();
            }
            moveTargetPointByVelocity(targetLat, targetLng, targetRelAlt,
                    new TargetMoveConfig.Builder()
                            .rotateUavYawBeforeMove(false)
                            .build());

            // 超时处理
            if (timeout) {
                Log.w(TAG, stagePrefix + " uavAttitudeTo, timeout");
            }
            hoverUntilStop(0.1, targetYaw);
        } catch (InterruptedException e) {
            Log.e(TAG, stagePrefix + " uavAttitudeTo, interrupted: %s", e.getLocalizedMessage());
            hover();
            throw e;
        } catch (Exception e) {
            Log.e(TAG, stagePrefix + " uavAttitudeTo, Error: %s", e.getLocalizedMessage());
            hover();
            throw new InterruptedException("Error in moveTargetPointByVelocity: " + e.getMessage());
        }
    }

    public class GimbalPitchAdjustCooperateCallback extends UavAttitudeAdjustCooperateCallback {
        public GimbalPitchAdjustCooperateCallback(float targetGimbalPitch) {
            super(targetGimbalPitch);
        }

        @Override
        void onCooperate() {
            final boolean isM3 = AiriaAircraft.isMavic3_Enterprice();
            float crtGimbalPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
            float targetGimbalPitch = (float) targetValue;
            float diff = (targetGimbalPitch - crtGimbalPitch);
            final float absDiff = Math.abs(diff);
            final float doneTolerance = isM3 ? 1.5F : 3.0F;
            if (absDiff < doneTolerance) {
                Log.i(TAG, String.format("rotate by speed, done, prefer: %s, crt: %s", targetGimbalPitch, crtGimbalPitch));
                AiriaCamera.rotateGimbalBySpeed(0F, 0F, false);
            } else {
                final float speed;
                if (isM3) {
                    final float k;
                    if (absDiff > 45.0F) {
                        k = 5.0F;
                    } else if (absDiff > 25.0F) {
                        k = 5.0F;
                    } else if (absDiff > 12.0F) {
                        k = 8.0F;
                    } else if (absDiff > 6.0F) {
                        k = 12.0F;
                    } else {
                        k = 16.0F;
                    }
                    float s = diff * k;
                    final float maxSpeedAbs = 300.0F;
                    final float nearMaxSpeedAbs = 120.0F;
                    final float speedAbsLimit = absDiff > 12.0F ? maxSpeedAbs : nearMaxSpeedAbs;
                    if (Math.abs(s) > speedAbsLimit) {
                        s = Math.copySign(speedAbsLimit, s);
                    }
                    if (absDiff > 25.0F) {
                        final float minSpeedAbs = 120.0F;
                        if (Math.abs(s) < minSpeedAbs) {
                            s = Math.copySign(minSpeedAbs, s);
                        }
                    }
                    speed = s;
                    Log.i(TAG, String.format("rotate by speed, m3 strategy diff=%.2f, k=%.2f, limit=%.2f", diff, k, speedAbsLimit));
                } else {
                    float s = diff * 3;
                    if (absDiff > 40) {
                        s = diff * 5;
                    } else if (absDiff > 30) {
                        s = diff * 8;
                    } else if (absDiff > 20) {
                        s = diff * 10;
                    } else if (absDiff > 10) {
                        s = diff * 15;
                    } else if (absDiff > 5) {
                        s = diff * 25;
                    }
                    speed = s;
                }

                Log.i(TAG, String.format("rotate by speed, speed: %s, prefer: %s, crt: %s", speed, targetGimbalPitch,
                        crtGimbalPitch));
                float adjustFactor;
                if (isM3) {
                    adjustFactor = 1.0F;
                } else if (AiProvider.sRectifyTimeMin > 0.05) {
                    adjustFactor = 1.4F;
                } else {
                    adjustFactor = 1.0F;
                }
                AiriaCamera.rotateGimbalBySpeed((speed * adjustFactor), 0F, false);
            }
        }

        @Override
        void onDone() {
            Log.i(TAG, String.format("rotate by speed, finalize sync target=%s", targetValue));
            AiriaCamera.rotateGimbalBySpeed(0F, 0.0F, false);
            if (AiriaAircraft.isMavic3_Enterprice()) {
                AiriaCamera.rotateGimbalSync((float) targetValue, 0.0F, false);
            } else {
                AiriaCamera.rotateGimbalSync((float) targetValue, 0.0F, false);
            }
        }
    }

    public abstract class UavAttitudeAdjustCooperateCallback {
        protected Object targetValue;

        public UavAttitudeAdjustCooperateCallback(Object targetValue) {
            this.targetValue = targetValue;
        }

        abstract void onCooperate();

        abstract void onDone();
    }

    /**
     * 较精确的点位移同步控制方法
     *
     * @param targetLat
     * @param targetLon
     * @param targetRelativeAlt
     * @param targetYaw
     * @param targetGimbalPitch
     * @param speedInMps
     * @param safeRelativeALt   需注意安全高度的设置
     * @param deadlineInMs      不确定需要多少时间时，可设置为-1
     */
    public String moveToTargetPointByWp(double targetLat, double targetLon, double targetRelativeAlt,
                                        double targetYaw, double targetGimbalPitch, double speedInMps,
                                        double safeRelativeALt, boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine,
                                        long deadlineInMs, boolean isAddSafePoint) throws InterruptedException {
        double moveDistance = GpsUtils.distance3D(
                new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().latitude,
                        AiriaDroneStatus.getDroneStatus().longitude, AiriaDroneStatus.getDroneStatus().relativeAlt),
                new LocationCoordinate3D(targetLat, targetLon, targetRelativeAlt));
        Log.i(TAG, stagePrefix + " moveToTargetPointByWp moveDistance：" + moveDistance);
        try {
            String result = FlyTask.Companion.getInstance().flyToPoint(targetLat,
                    targetLon,
                    targetRelativeAlt, targetYaw, targetGimbalPitch, speedInMps,
                    Math.max(
                            deadlineInMs < 0 ? (int) (moveDistance * 2)
                                    : (int) ((deadlineInMs - System.currentTimeMillis()) / 1000),
                            100),
                    safeRelativeALt, isHeadAlongWayLine, isGimbalAlongWayLine,
                    new FlyErrorNotifier() {
                        @Override
                        public void onError(String e) {
                            onError(e);
                        }
                    }, isAddSafePoint, true, currentLineTowerTaskData.getLineName());

            Log.i(TAG, getCurrentStagePrefix() + " 目标位置(" + targetLat + "," + targetLon + "," + targetRelativeAlt + ","
                    + targetYaw + "),当前位置（" +
                    AiriaDroneStatus.getDroneStatus().latitude + "," + AiriaDroneStatus.getDroneStatus().longitude +
                    "," + AiriaDroneStatus.getDroneStatus().relativeAlt + ","
                    + AiriaDroneStatus.getDroneStatus().aircraftYaw + ")");
            double distanceToTarget = GpsUtils.distance(targetLat, targetLon,
                    AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
            Log.i(TAG, getCurrentStagePrefix() + " 水平位置误差：" + distanceToTarget + ",竖直误差：" +
                    (targetRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt) + ",角度误差：" +
                    (targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw));
            return result;
        } catch (InterruptedException e) {
            throw e;
        }

    }

    /**
     * @param speedInMps           飞行速度
     * @param safeRelativeALt      起始点的安全高度
     * @param towerList            飞行的杆塔的所在总列表
     * @param startIndex           飞行杆塔列表的起始index
     * @param endIndex             飞行杆塔列表的结束index
     * @param targetYaw            目标机头方向
     * @param targetGimbalPitch    目标云台角度
     * @param isHeadAlongWayLine   机头是否跟随航线
     * @param isGimbalAlongWayLine 云台角度是否跟随航线
     * @return
     * @throws InterruptedException
     */
    public String flyToTargetTowerByWp(double speedInMps, double safeRelativeALt,
                                       List<LineParamData.LineTowerData> towerList, int startIndex, int endIndex, double targetYaw,
                                       double targetGimbalPitch,
                                       boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine) throws InterruptedException {
        double moveDistance = 0;
        Log.i(TAG, "flyToTargetTowerByWp startIndex:" + startIndex + ";endIndex:" + endIndex);
        if (startIndex > endIndex) {
            for (int i = startIndex; i >= endIndex; i--) {
                if (i > endIndex) {
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()),
                                    Double.parseDouble(towerList.get(i).getTowerAbsolutAlt())
                                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top()),
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i - 1).getTowerLat()),
                                    Double.parseDouble(towerList.get(i - 1).getTowerLon()),
                                    Double.parseDouble(towerList.get(i - 1).getTowerAbsolutAlt())
                                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top()));
                } else {
                    double diff = safeRelativeALt - (Double.parseDouble(towerList.get(i).getTowerAbsolutAlt())
                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top());
                    if (Math.abs(diff) > 1) {
                        moveDistance += diff;
                    }
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()), safeRelativeALt),
                            new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().longitude,
                                    AiriaDroneStatus.getDroneStatus().latitude, safeRelativeALt));
                    moveDistance += safeRelativeALt;
                }
            }
            Log.i(TAG, "flyToTargetTowerByWp moveDistance：" + moveDistance);
        } else {
            for (int i = startIndex; i <= endIndex; i++) {
                if (i < endIndex) {
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()),
                                    Double.parseDouble(towerList.get(i).getTowerAbsolutAlt())
                                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top()),
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i + 1).getTowerLat()),
                                    Double.parseDouble(towerList.get(i + 1).getTowerLon()),
                                    Double.parseDouble(towerList.get(i + 1).getTowerAbsolutAlt())
                                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top()));
                } else {
                    double diff = safeRelativeALt - (Double.parseDouble(towerList.get(i).getTowerAbsolutAlt())
                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top());
                    if (Math.abs(diff) > 1) {
                        moveDistance += diff;
                    }
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()), safeRelativeALt),
                            new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().latitude,
                                    AiriaDroneStatus.getDroneStatus().longitude, safeRelativeALt));
                    moveDistance += safeRelativeALt;
                }
            }
            Log.i(TAG, "flyToTargetTowerByWp moveDistance：" + moveDistance);
        }
        try {
            return FlyTask.Companion.getInstance().flyToMultiPoint(towerList, startIndex, endIndex,
                    peiWangNavSetting.getGroundAlt(), targetYaw, targetGimbalPitch, speedInMps,
                    (int) (moveDistance * 2), safeRelativeALt, isHeadAlongWayLine, isGimbalAlongWayLine, this::onError,
                    true, peiWangNavSetting.getDis2Top(), currentLineTowerTaskData.getLineName());
        } catch (InterruptedException e) {
            throw e;
        }

    }

    /**
     * @param speedInMps           飞行速度
     * @param safeRelativeALt      起始点的安全高度
     * @param towerList            飞行的杆塔的所在总列表
     * @param startIndex           飞行杆塔列表的起始index
     * @param endIndex             飞行杆塔列表的结束index
     * @param targetYaw            目标机头方向
     * @param targetGimbalPitch    目标云台角度
     * @param isHeadAlongWayLine   机头是否跟随航线
     * @param isGimbalAlongWayLine 云台角度是否跟随航线
     * @return
     * @throws InterruptedException
     */
    public String flyToTargetTowerByWp1(double speedInMps, double safeRelativeALt, List<TowerPointData> towerList,
                                        int startIndex, int endIndex, double targetYaw, double targetGimbalPitch,
                                        boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine) throws InterruptedException {
        double moveDistance = 0;
        Log.i(TAG, "flyToTargetTowerByWp startIndex:" + startIndex + ";endIndex:" + endIndex);
        if (startIndex > endIndex) {
            for (int i = startIndex; i >= endIndex; i--) {
                if (i > endIndex) {
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()),
                                    (towerList.get(i).getTowerAbsoluteAltInMM() / 1000.0)
                                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top()),
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i - 1).getTowerLat()),
                                    Double.parseDouble(towerList.get(i - 1).getTowerLon()),
                                    (towerList.get(i - 1).getTowerAbsoluteAltInMM() / 1000.0)
                                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top()));
                } else {
                    double diff = safeRelativeALt - ((towerList.get(i).getTowerAbsoluteAltInMM() / 1000.0)
                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top());
                    if (Math.abs(diff) > 1) {
                        moveDistance += diff;
                    }
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()), safeRelativeALt),
                            new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().longitude,
                                    AiriaDroneStatus.getDroneStatus().latitude, safeRelativeALt));
                    moveDistance += safeRelativeALt;
                }
            }
            Log.i(TAG, "flyToTargetTowerByWp moveDistance：" + moveDistance);
        } else {
            for (int i = startIndex; i <= endIndex; i++) {
                if (i < endIndex) {
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()),
                                    (towerList.get(i).getTowerAbsoluteAltInMM() / 1000.0)
                                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top()),
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i + 1).getTowerLat()),
                                    Double.parseDouble(towerList.get(i + 1).getTowerLon()),
                                    (towerList.get(i + 1).getTowerAbsoluteAltInMM() / 1000.0)
                                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top()));
                } else {
                    double diff = safeRelativeALt - ((towerList.get(i).getTowerAbsoluteAltInMM() / 1000.0)
                            - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top());
                    if (Math.abs(diff) > 1) {
                        moveDistance += diff;
                    }
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()), safeRelativeALt),
                            new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().latitude,
                                    AiriaDroneStatus.getDroneStatus().longitude, safeRelativeALt));
                    moveDistance += safeRelativeALt;
                }
            }
            Log.i(TAG, "flyToTargetTowerByWp moveDistance：" + moveDistance);
        }
        try {
            return FlyTask.Companion.getInstance().flyToMultiPoint1(towerList, startIndex, endIndex,
                    peiWangNavSetting.getGroundAlt(), targetYaw, targetGimbalPitch, speedInMps,
                    (int) (moveDistance * 2), safeRelativeALt, isHeadAlongWayLine, isGimbalAlongWayLine, this::onError,
                    true, peiWangNavSetting.getDis2Top(), currentLineTowerTaskData.getLineName());
        } catch (InterruptedException e) {
            throw e;
        }

    }

    public void moveUpByVelocity(double diffHeightInM, double toleranceInM, long deadlineInMs)
            throws InterruptedException {
        moveUpByVelocity(diffHeightInM, toleranceInM, Integer.MAX_VALUE, deadlineInMs);
    }

    /**
     * 粗略的竖直方向移动同步控制方法
     *
     * @param diffHeightInM
     * @param toleranceInM
     * @param deadlineInMs
     */
    public void moveUpByVelocity(double diffHeightInM, double toleranceInM, double flyDownSpeedLimit, long deadlineInMs)
            throws InterruptedException {
        try {
            boolean isEnterPause = false;
            checkSpeedControl();
            double targetRelativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt + diffHeightInM;
            Log.i(TAG, getCurrentStagePrefix() + "moveUpByVelocity targetRelativeAlt start:" + targetRelativeAlt);
            while (System.currentTimeMillis() < deadlineInMs) {
                // 检查是否正在退出自适应
                if (PeiWangNavHandler.getInstance().isExiting()) {
                    Log.i(TAG, stagePrefix + " moveUpByVelocity，detected exiting state, abort");
                    hover();
                    return;
                }
                double altError = targetRelativeAlt -
                        AiriaDroneStatus.getDroneStatus().relativeAlt;
                if (Math.abs(altError) < toleranceInM) {
                    hover();
                    break;
                } else {
                    if (altError < 0) {
                        // 限速仅针对下降
                        setControlSpeed(0.0, 0.0,
                                0, -Math.min(Math.min(flyDownSpeedLimit, 2.0), Math.abs(altError)));
                    } else {
                        setControlSpeed(0.0, 0.0,
                                0, altError);
                    }
                }
                Thread.sleep(200);

                // 进入暂停状态
                while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                    // 检查是否正在退出自适应
                    if (PeiWangNavHandler.getInstance().isExiting()) {
                        Log.i(TAG, stagePrefix + " moveUpByVelocity，detected exiting state, abort");
                        return;
                    }
                    AiProvider.isSpeedControlWorked = false;
                    isEnterPause = true;
                    Thread.sleep(100);
                }
                AiProvider.isSpeedControlWorked = true;
                checkSpeedControl();

                // 重置deadlineInMs
                if (isEnterPause) {
                    deadlineInMs = System.currentTimeMillis() + 30_000L;
                    isEnterPause = false;
                }
            }
            if (Math.abs(targetRelativeAlt -
                    AiriaDroneStatus.getDroneStatus().relativeAlt) > toleranceInM + 0.5) {
                throw new InterruptedException("竖直控制异常");
            }
            Log.i(TAG, getCurrentStagePrefix() + "moveUpByVelocity currentRelativeAlt end:"
                    + AiriaDroneStatus.getDroneStatus().relativeAlt);
        } catch (InterruptedException e) {
            throw e;
        }
    }

    /**
     * 粗略的竖直方向移动同步控制方法(检测障碍物）
     *
     * @param diffHeightInM
     * @param toleranceInM
     * @param deadlineInMs
     */
    protected void moveUpByVelocityCheckObstacle(
            double diffHeightInM,
            double toleranceInM,
            long deadlineInMs) throws InterruptedException {
        try {
            boolean isEnterPause = false;
            checkSpeedControl();
            double targetRelativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt + diffHeightInM;
            Log.i(
                    TAG,
                    getCurrentStagePrefix() + "moveUpByVelocity targetRelativeAlt start:" + targetRelativeAlt);

            int obstacleClickTimes = 0;
            while (System.currentTimeMillis() < deadlineInMs) {
                // 检查是否正在退出自适应
                if (PeiWangNavHandler.getInstance().isExiting()) {
                    Log.i(TAG, stagePrefix + " moveUpByVelocityCheckObstacle, detected exiting state, abort");
                    hover();
                    throw new InterruptedException("自适应退出中断");
                }
                double altError = targetRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt;
                if (Math.abs(altError) < toleranceInM) {
                    hover();
                    break;
                } else {
                    if (!AiriaDroneController.INSTANCE.isInSimulation()) {
                        if (altError < 0) {
                            float obstacleDistance = peiWangNavHandler
                                    .getObstacleDistance(PeiWangNavHandler.OBSTACLE_DIRECTION_DOWNWARD);

                            if (obstacleDistance < 2 && obstacleDistance != -1) {
                                hover();
                                Log.i(
                                        TAG,
                                        stagePrefix
                                                + ":检测到障碍物小于2m，停止下降 $obstacleClickTimes 当前高度 ${AiriaDroneStatus.getDroneStatus().relativeAlt}");
                                ToastUtils.setResultToToast("检测到障碍物小于2米，停止下降");
                                return;
                            } else if (obstacleDistance < 4 && obstacleDistance != -1) {
                                obstacleClickTimes++;
                            }
                        }

                        if (obstacleClickTimes > 4) {
                            hover();
                            Log.i(
                                    TAG,
                                    stagePrefix
                                            + ":检测到障碍物，停止下降 $obstacleClickTimes 当前高度 ${AiriaDroneStatus.getDroneStatus().relativeAlt}");
                            ToastUtils.setResultToToast("检测到障碍物，停止下降");
                            return;
                        }
                    }

                    if (altError < -2) {
                        setControlSpeed(
                                0.0, 0.0,
                                0.0, -2.0);
                    } else {
                        setControlSpeed(
                                0.0, 0.0,
                                0.0, altError);
                    }
                }
                Thread.sleep(200);

                // 进入暂停状态
                while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                    // 检查是否正在退出自适应
                    if (PeiWangNavHandler.getInstance().isExiting()) {
                        Log.i(TAG, stagePrefix + " moveUpByVelocityCheckObstacle, detected exiting state, abort");
                        hover();
                        throw new InterruptedException("自适应退出中断");
                    }
                    AiProvider.isSpeedControlWorked = false;
                    isEnterPause = true;
                    Thread.sleep(100);
                }
                AiProvider.isSpeedControlWorked = true;
                checkSpeedControl();

                // 重置deadlineInMs
                if (isEnterPause) {
                    deadlineInMs = System.currentTimeMillis() + 30000L;
                    isEnterPause = false;
                }
            }
            if (Math.abs(
                    targetRelativeAlt -
                            AiriaDroneStatus.getDroneStatus().relativeAlt) > toleranceInM + 0.5) {
                throw new InterruptedException("竖直控制异常");
            }
            Log.i(
                    TAG,
                    getCurrentStagePrefix() + "moveUpByVelocity currentRelativeAlt end:"
                            + AiriaDroneStatus.getDroneStatus().relativeAlt);
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public double getFixedHead() {
        double tmpAngle = AiriaDroneStatus.getDroneStatus().aircraftYaw +
                AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
        if (tmpAngle > 180) {
            tmpAngle = (tmpAngle - 360);
        } else if (tmpAngle < -180) {
            tmpAngle = tmpAngle + 360;
        }
        return tmpAngle;
    }

    public double getAngle(double flat, double flon, double tlat, double tlon) {
        return new Geodetic2DArc(new Geodetic2DPoint(
                new Longitude(flon, Angle.DEGREES),
                new Latitude(flat, Angle.DEGREES)),
                new Geodetic2DPoint(
                        new Longitude(tlon, Angle.DEGREES),
                        new Latitude(tlat, Angle.DEGREES)))
                .getForwardAzimuth().inDegrees();
    }

    public LocationCoordinate2D getTargetPoint(double startLat, double startLon, double diffDistance,
                                               double angeleIndegree) {
        Geodetic2DPoint targetGeodetic2DPoint = new Geodetic2DArc(
                new Geodetic2DPoint(new Longitude(startLon, Angle.DEGREES),
                        new Latitude(startLat, Angle.DEGREES)),
                diffDistance, new Angle(angeleIndegree, Angle.DEGREES)).getPoint2();
        return new LocationCoordinate2D(targetGeodetic2DPoint.getLatitudeAsDegrees(),
                targetGeodetic2DPoint.getLongitudeAsDegrees());
    }

    public LocationCoordinate3D getTargetPoint(double startLat, double startLon, double diffDistance,
                                               double angeleIndegree, double endAlt) {
        Geodetic2DPoint targetGeodetic2DPoint = new Geodetic2DArc(
                new Geodetic2DPoint(new Longitude(startLon, Angle.DEGREES),
                        new Latitude(startLat, Angle.DEGREES)),
                diffDistance, new Angle(angeleIndegree, Angle.DEGREES)).getPoint2();
        return new LocationCoordinate3D(targetGeodetic2DPoint.getLatitudeAsDegrees(),
                targetGeodetic2DPoint.getLongitudeAsDegrees(), endAlt);
    }

    public void rotateAircraftHeadAndGimbalPitch(double targetYaw, float targetPitch) throws InterruptedException {
        rotateAircraftHeadAndGimbalPitch(targetYaw, targetPitch, 30_000L + System.currentTimeMillis());
    }

    /**
     * 同步转动机头和云台pitch(云台yaw始终保持居中)
     *
     * @param targetYaw
     * @param targetPitch
     * @param deadlineInMs
     */
    public void rotateAircraftHeadAndGimbalPitch(double targetYaw, float targetPitch, long deadlineInMs) throws InterruptedException {
        rotateAircraftHeadAndGimbalPitch(targetYaw, targetPitch, deadlineInMs, 1.5);
    }

    /**
     * 同步转动机头和云台pitch(云台yaw始终保持居中)
     *
     * @param targetYaw
     * @param targetPitch
     * @param deadlineInMs
     */
    public void rotateAircraftHeadAndGimbalPitch(double targetYaw, float targetPitch, long deadlineInMs, double tolerance)
            throws InterruptedException {
        try {
            boolean isEnterPause = false;
            checkSpeedControl();
            long startTime = -1;
            long crtTime = -1;
            double YawTolerance = tolerance;
            double PitchTolerance = tolerance;
            while ((crtTime = System.currentTimeMillis()) < deadlineInMs) {
                // 检查是否正在退出自适应
                if (PeiWangNavHandler.getInstance().isExiting()) {
                    Log.i(TAG, stagePrefix + " rotateAircraftHeadAndGimbalPitch，detected exiting state, abort");
                    return;
                }
                double currentYawError = getFixedIncludedAngle(
                        targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndGimbalPitch targetYaw start:" + targetYaw
                        + ";currentYaw:" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG,
                        stagePrefix + " rotateAircraftHeadAndGimbalPitch targetYaw currentYawError:" + currentYawError);
                if (Math.abs(currentYawError) > 160) {
                    currentYawError = Math.abs(currentYawError);
                }

                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndGimbalPitch crt aircraftYaw  diff: " + currentYawError);
                boolean yawTargetMeet = (Math.abs(currentYawError) < YawTolerance);
                boolean gimbalPitchTargetMeet = Math
                        .abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < PitchTolerance;
                if (yawTargetMeet && gimbalPitchTargetMeet) {
                    hover();
                    break;
                } else {
                    if (!yawTargetMeet) {
                        setControlSpeed(
                                0.0,
                                0.0,
                                currentYawError,
                                0.0);
                    } else {
                        hover();
                    }
                    if (!gimbalPitchTargetMeet) {
                        long timeLast = crtTime - startTime;
                        // 云台每隔1秒调整一次
                        if (timeLast > 900) {
                            startTime = crtTime;
                            AiriaCamera.rotateGimbal(targetPitch, 0.0F, false);
                        }
                    }
                }
                Thread.sleep(200);

                // 进入暂停状态
                while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                    // 检查是否正在退出自适应
                    if (PeiWangNavHandler.getInstance().isExiting()) {
                        Log.i(TAG, stagePrefix + " rotateAircraftHeadAndGimbalPitch，detected exiting state, abort");
                        return;
                    }
                    AiProvider.isSpeedControlWorked = false;
                    isEnterPause = true;
                    Thread.sleep(100);
                }
                AiProvider.isSpeedControlWorked = true;
                checkSpeedControl();

                // 重置deadlineInMs
                if (isEnterPause) {
                    deadlineInMs = System.currentTimeMillis() + 30_000L;
                    isEnterPause = false;
                }
            }
            if (Math.abs(getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw)) > 5) {
                onError("转机头控制异常");
            }
            if (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) > 4) {
                onError("转动云台异常");
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public boolean moveForward(double distanceInMeters, double speed) throws InterruptedException {
        try {
            double obstacleDistance = peiWangNavHandler.getObstacleDistance(OBSTACLE_DIRECTION_FORWARD);
            if (distanceInMeters > obstacleDistance && obstacleDistance != -1) {
                Log.e(TAG, "moveTargetPointByVelocity 前方障碍物距离比目标位置近，无法飞行");
                hover();
                return false;
            }
            boolean isEnterPause = false;
            setControlSpeed(0, speed / kp, 0, 0);
            long endTime = System.currentTimeMillis() + Math.round(distanceInMeters / speed * 1000L);
            while (System.currentTimeMillis() < endTime) {
                // 检查是否正在退出自适应
                if (PeiWangNavHandler.getInstance().isExiting()) {
                    Log.i(TAG, stagePrefix + " moveForward，detected exiting state, abort");
                    return false;
                }
                Thread.sleep(50);

                // 进入暂停状态
                while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                    // 检查是否正在退出自适应
                    if (PeiWangNavHandler.getInstance().isExiting()) {
                        Log.i(TAG, stagePrefix + " moveForward，detected exiting state, abort");
                        return false;
                    }
                    AiProvider.isSpeedControlWorked = false;
                    isEnterPause = true;
                    Thread.sleep(100);
                }
                AiProvider.isSpeedControlWorked = true;
                checkSpeedControl();

                // 重置deadlineInMs
                if (isEnterPause) {
                    endTime = System.currentTimeMillis() + Math.round(distanceInMeters / speed * 1000L);
                    isEnterPause = false;
                }

            }
            hover();
            return true;
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public boolean moveForward(double distanceInMeters) throws InterruptedException {
        return moveForward(distanceInMeters, 1);
    }

    /**
     * 先转动机头朝向目标点（云台置0），再移动到目标点
     */
    public boolean moveTargetPointByVelocity(double targetLat, double targetLon) throws InterruptedException {
        return moveTargetPointByVelocity(targetLat, targetLon, AiriaDroneStatus.getDroneStatus().relativeAlt,
                new TargetMoveConfig.Builder()
                        .build());
    }

    public boolean moveTargetPointByVelocity(double targetLat, double targetLon, double targetRelAlt,
                                             TargetMoveConfig config) throws InterruptedException {
        return moveTargetPointByVelocity(targetLat, targetLon, targetRelAlt, config, null);
    }

    public boolean moveTargetPointByVelocity(double targetLat, double targetLon, double targetRelAlt,
                                             TargetMoveConfig config, @Nullable UavAttitudeAdjustCooperateCallback callback)
            throws InterruptedException {
        float gimbalPitchWhenForward = config.getGimbalPitchWhenForward();
        float speedLimit = config.getSpeedLimit();
        boolean rotateUavYawBeforeMove = config.isRotateUavYawBeforeMove();
        double estimatedDistance = config.getEstimatedDistance();
        boolean smoothSpeed = config.isSmoothSpeed();
        try {
            boolean isEnterPause = false;
            double droneLat = lat();
            double droneLon = lng();
            double altOffset = targetRelAlt - AiriaDroneStatus.getDroneStatus().relativeAlt;
            // 计算两塔距离
            double distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLon);// 飞机朝着指定位置的距离
            Log.i(TAG, "moveTargetPointByVelocity start, distance(estimated: %s): %.2f, altOffset: %.2f",
                    estimatedDistance, distanceInMeters, altOffset);
            if (distanceInMeters > estimatedDistance) {
                hover();
                onError("超出预估距离，无法飞行");
                return false;
            }

            if (distanceInMeters < 0.1 && Math.abs(altOffset) < 0.2) {
                Log.i(TAG, "moveTargetPointByVelocity end: no need to move");
                hover();

                if (callback != null) {
                    callback.onDone();
                }
                return true;
            }
            // 计算两点角度
            double targetYaw;
            if (rotateUavYawBeforeMove) {
                targetYaw = WayPointKit.Companion.getA(droneLat, droneLon, targetLat, targetLon);
                rotateAircraftHeadAndGimbalPitch(targetYaw, gimbalPitchWhenForward,
                        30_000 + System.currentTimeMillis());
            }
            /*
             * double obstacleDistance =
             * peiWangNavHandler.getObstacleDistance(OBSTACLE_DIRECTION_FORWARD);
             * if (distanceInMeters > obstacleDistance && obstacleDistance != -1) {
             * Log.e(TAG, "moveTargetPointByVelocity 前方障碍物距离比目标位置近，无法飞行:" +
             * obstacleDistance);
             * hover();
             * return false;
             * }
             */
            if (peiWangNavSetting.isPosDataFromPl()) {
                speedLimit = Math.min(speedLimit, 1.5F);
            }
            float speedLimitRatio = (speedLimit > 1 ? 1 : (1.0F / speedLimit * 10F/* 防止移动不到位 */));
            // todo 优化时间
            long endTime = System.currentTimeMillis()
                    + Math.round(Math.max(distanceInMeters, Math.abs(altOffset)) * speedLimitRatio * 1_000L) + 10_000L;

            boolean ok = false;
            String errorDes = null;
            final double DISTANCE_DEADBAND = 0.1;
            final double ALT_DEADBAND = 0.2;
            while (System.currentTimeMillis() < endTime) {
                // 检查是否正在退出自适应
                if (PeiWangNavHandler.getInstance().isExiting()) {
                    Log.i(TAG, stagePrefix + " moveTargetPointByVelocity, detected exiting state, abort");
                    hover();
                    throw new InterruptedException("自适应退出中断");
                }
                droneLat = lat();
                droneLon = lng();
                altOffset = targetRelAlt - AiriaDroneStatus.getDroneStatus().relativeAlt;
                // 计算两塔距离
                distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLon);// 飞机朝着指定位置的距离

                if (distanceInMeters > estimatedDistance) {
                    errorDes = "超出预估距离，无法飞行";
                    break;
                }

                if (callback != null) {
                    callback.onCooperate();
                }
                if (distanceInMeters < DISTANCE_DEADBAND && Math.abs(altOffset) < ALT_DEADBAND) {
                    ok = true;
                    break;
                }

                // 计算两点角度
                targetYaw = WayPointKit.Companion.getA(droneLat, droneLon, targetLat, targetLon);
                if (targetYaw < 0) {
                    targetYaw = targetYaw + 360;
                }
                double droneYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                if (droneYaw < 0) {
                    droneYaw = droneYaw + 360;
                }

                double rad;
                // 距离远时,忽略弧度
                if ((distanceInMeters > 200 && Math.abs(targetYaw - droneYaw) < 7)
                        || (distanceInMeters < 200 && distanceInMeters > 100 && Math.abs(targetYaw - droneYaw) < 5)
                        || (distanceInMeters < 100 && distanceInMeters > 6 && Math.abs(targetYaw - droneYaw) < 3)) {
                    rad = 0.0;
                } else {
                    rad = Math.toRadians(targetYaw - droneYaw);
                }

                // 合速度
                double speedAll = Math.min(distanceInMeters, speedLimit);
                double rightWeight = (speedAll * Math.sin(rad));
                double frontWeight = (speedAll * Math.cos(rad));

                double k = kp;
                // 根据距离调整右向系数
                if (distanceInMeters > 200) {
                    k = 0.03;
                } else if (distanceInMeters > 100) {
                    k = 0.05;
                } else if (distanceInMeters > 50) {
                    k = 0.14;
                } else if (distanceInMeters > 30) {
                    k = 0.18;
                } else if (distanceInMeters > 15) {
                    k = 0.20;
                } else if (distanceInMeters > 6) {
                    k = 0.23;
                } else {
                    k = kp;
                }

                double maxSpeedZ = peiWangNavHandler.getFlyControlParam().getMaxSpeedZ();
                if (altOffset > 0) {
                    altOffset = Math.min(altOffset, maxSpeedZ);
                } else {
                    altOffset = Math.max(altOffset, -maxSpeedZ);
                }
                Log.i(TAG, stagePrefix + " moveTargetPointByVelocity update, distance: %.2f, altOffset: %.2f, k: %s, rad: %s",
                        distanceInMeters, altOffset, k, rad);

                final double finalSpeedRight;
                final double finalSpeedForward;
                if (distanceInMeters < 10) {
                    finalSpeedRight = rightWeight / kp;
                    finalSpeedForward = frontWeight / kp;
                } else {
                    finalSpeedRight = rightWeight * k;
                    finalSpeedForward = frontWeight * kp;
                }
                if (smoothSpeed) {
                    double maxSpeedThatCanStop = peiWangNavHandler.calMaxSpeedThatCanStopX(distanceInMeters);
                    double safeForwardSpeed = Math.min(Math.abs(finalSpeedForward), maxSpeedThatCanStop);
                    double forwardSpeedDirection = Math.signum(finalSpeedForward);

                    setSmoothControlSpeed(finalSpeedRight, safeForwardSpeed * forwardSpeedDirection, 0.0, altOffset);
                } else {
                    setControlSpeed(finalSpeedRight, finalSpeedForward, 0.0, altOffset);
                }
                waitNewPosReady();

                // 进入暂停状态
                while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                    AiProvider.isSpeedControlWorked = false;
                    isEnterPause = true;
                    Thread.sleep(100);
                }
                AiProvider.isSpeedControlWorked = true;
                checkSpeedControl();

                // 重置deadlineInMs
                if (isEnterPause) {
                    endTime = System.currentTimeMillis() + Math.round(distanceInMeters * 1000L);
                    isEnterPause = false;
                }
            }

            hover();
            peiWangNavHandler.smoothSpeedReset(true);
            if (errorDes == null) {
                if (callback != null) {
                    callback.onDone();
                }
                Log.i(TAG, stagePrefix + " moveTargetPointByVelocity end: %s", ok ? "ok" : "timeout");
            } else {
                onError(errorDes);
            }
            return ok;
        } catch (InterruptedException e) {
            hover();
            peiWangNavHandler.smoothSpeedReset(true);
            throw e;
        }
    }

    /**
     * @param targetLat
     * @param targetLon
     * @param gimbalPitchWhenForward 移动时，云台角度
     * @param rotateHead             移动时，是否将机头对着目标点
     * @throws InterruptedException
     */
    public boolean moveTargetPointByVelocity(double targetLat, double targetLon, float gimbalPitchWhenForward,
                                             boolean rotateHead, boolean ignoreObstacle) throws InterruptedException {
        try {
            boolean isEnterPause = false;
            double droneLat = AiriaDroneStatus.getDroneStatus().latitude;
            double droneLon = AiriaDroneStatus.getDroneStatus().longitude;
            // 计算两塔距离
            double distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLon);// 飞机朝着指定位置的距离
            Log.i(TAG, getCurrentStagePrefix() + "moveTargetPointByVelocity distance=" + distanceInMeters);

            if (distanceInMeters < 0.2) {
                Log.i(TAG, getCurrentStagePrefix() + "moveTargetPointByVelocity 已移动到目标位置");
                hover();
                return true;
            }
            // 计算两点角度
            double targetYaw = WayPointKit.Companion.getA(droneLat, droneLon, targetLat, targetLon);
            // 一些情况不用转机头（比如塔顶锁定定位）
            if (rotateHead) {
                rotateAircraftHeadAndGimbalPitch(targetYaw, gimbalPitchWhenForward,
                        30_000 + System.currentTimeMillis());
            }
            double obstacleDistance = peiWangNavHandler.getObstacleDistance(OBSTACLE_DIRECTION_FORWARD);
            if (!ignoreObstacle && !AiriaDroneStatus.isPerceptionDisable()
                    && !AiriaDroneController.INSTANCE.isInSimulation() && distanceInMeters > obstacleDistance
                    && obstacleDistance < 59 && obstacleDistance != -1) {
                Log.e(TAG,
                        getCurrentStagePrefix() + "moveTargetPointByVelocity 前方障碍物距离比目标位置近，无法飞行:" + obstacleDistance);
                hover();
                return false;
            }
            long endTime = System.currentTimeMillis() + Math.round(distanceInMeters * 1000L);
            while (System.currentTimeMillis() < endTime) {
                droneLat = AiriaDroneStatus.getDroneStatus().latitude;
                droneLon = AiriaDroneStatus.getDroneStatus().longitude;
                // 计算两塔距离
                distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLon);// 飞机朝着指定位置的距离
                Log.i(TAG, getCurrentStagePrefix() + "moveTargetPointByVelocity distance=" + distanceInMeters);

                if (distanceInMeters < 0.2) {
                    Log.i(TAG, getCurrentStagePrefix() + "moveTargetPointByVelocity 已移动到目标位置");
                    hover();
                    return true;
                }

                // 计算两点角度
                targetYaw = WayPointKit.Companion.getA(droneLat, droneLon, targetLat, targetLon);
                if (targetYaw < 0) {
                    targetYaw = targetYaw + 360;
                }
                double droneYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                if (droneYaw < 0) {
                    droneYaw = droneYaw + 360;
                }

                double rad = 0.0;

                // 距离远时,忽略弧度
                if ((distanceInMeters > 200 && Math.abs(targetYaw - droneYaw) < 7)
                        || (distanceInMeters < 200 && distanceInMeters > 100 && Math.abs(targetYaw - droneYaw) < 5)
                        || (distanceInMeters < 100 && distanceInMeters > 5 && Math.abs(targetYaw - droneYaw) < 3)) {
                    rad = 0.0;
                } else {
                    rad = Math.toRadians(targetYaw - droneYaw);
                }

                double rightWeight = (distanceInMeters * Math.sin(rad));
                double frontWeight = (distanceInMeters * Math.cos(rad));

                double k = kp;
                // 根据距离调整右向系数
                if (distanceInMeters > 200) {
                    k = 0.03;
                } else if (distanceInMeters > 100) {
                    k = 0.05;
                } else if (distanceInMeters > 50) {
                    k = 0.14;
                } else if (distanceInMeters > 30) {
                    k = 0.18;
                } else if (distanceInMeters > 15) {
                    k = 0.20;
                } else if (distanceInMeters > 5) {
                    k = 0.23;
                } else {
                    k = kp;
                }

                Log.i(TAG, getCurrentStagePrefix() + "k=" + k + ",rad=" + rad + ",distance=" + distanceInMeters);
                if (distanceInMeters < 5) {
                    setControlSpeed(rightWeight / kp, frontWeight / kp, 0.0, 0.0);
                } else {
                    // 朝目标点飞行
                    setControlSpeed(rightWeight * k, frontWeight * kp, 0.0, 0.0);
                }
                Thread.sleep(50);

                // 进入暂停状态
                while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                    AiProvider.isSpeedControlWorked = false;
                    isEnterPause = true;
                    Thread.sleep(100);
                }
                AiProvider.isSpeedControlWorked = true;
                checkSpeedControl();

                // 重置deadlineInMs
                if (isEnterPause) {
                    endTime = System.currentTimeMillis() + Math.round(distanceInMeters * 1000L);
                    isEnterPause = false;
                }
            }
            return true;
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public void rotateGimbalPitch(float targetPitch) throws InterruptedException {
        while (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) > 4) {
            AiriaCamera.forceRotateGimbal(targetPitch);
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                throw e;
            }
        }
    }

    public void rotateGimbalPitchSync(float targetPitch) throws InterruptedException {
        while (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) > 4) {
            AiriaCamera.rotateGimbalSync(targetPitch, null, false);
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                throw e;
            }
        }
    }

    public void rotateAircraftHead(double targetYaw) throws InterruptedException {
        rotateAircraftHead(targetYaw, 30_000 + System.currentTimeMillis());
    }

    /**
     * 转机头同步控制方法
     *
     * @param targetYaw
     * @param deadlineInMs
     */
    public void rotateAircraftHead(double targetYaw, long deadlineInMs) throws InterruptedException {
        rotateAircraftHead(targetYaw, deadlineInMs, 1);
    }

    /**
     * 转机头同步控制方法
     *
     * @param targetYaw
     * @param deadlineInMs
     */
    public void rotateAircraftHead(double targetYaw, long deadlineInMs, double yawTolerance) throws InterruptedException {
        try {
            double currentYawErrorInit = getFixedIncludedAngle(
                    targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw);
            if (Math.abs(currentYawErrorInit) < yawTolerance) {
                return;
            }
            boolean isEnterPause = false;
            checkSpeedControl();
            while (System.currentTimeMillis() < deadlineInMs) {
                double currentYawError = getFixedIncludedAngle(
                        targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHead targetYaw start:" + targetYaw + ";currentYaw:"
                        + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHead targetYaw currentYawError:" + currentYawError);
                if (Math.abs(currentYawError) > 160) {
                    currentYawError = Math.abs(currentYawError);
                }
                if (Math.abs(currentYawError) < yawTolerance) {
                    hover();
                    break;
                } else {
                    setControlSpeed(
                            0.0,
                            0.0,
                            getFixedIncludedAngle(currentYawError),
                            0.0);
                }
                Thread.sleep(200);

                // 进入暂停状态
                while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                    AiProvider.isSpeedControlWorked = false;
                    isEnterPause = true;
                    Thread.sleep(100);
                }
                AiProvider.isSpeedControlWorked = true;
                checkSpeedControl();

                // 重置deadlineInMs
                if (isEnterPause) {
                    deadlineInMs = System.currentTimeMillis() + 30_000L;
                    isEnterPause = false;
                }
            }
            if (Math.abs(getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw)) > 5) {
                onError("转机头控制异常");
            }
            Log.i(TAG, stagePrefix + " rotateAircraftHead currentAircraftYaw end:"
                    + AiriaDroneStatus.getDroneStatus().aircraftYaw);
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public void onError(String error) {
        onError(error, true);
    }

    public void onError(String error, boolean exit) {
        Log.i(TAG, "onError :" + error);
        ToastUtils.setResultToToast(error);
        if (exit) {
            peiWangNavHandler.exit(new RuntimeException(/* TAG + ": " + */error));
        }
    }

    public abstract void update(List<Result> detectResults, int width, int height, long detectCostTime)
            throws InterruptedException;

    public abstract void makeAiDetectReady() throws InterruptedException;

    public abstract void checkParams();

    public abstract String stageDescription();

    public abstract void manualTouchStart();

    public ManualHelpType getManualType() {
        return ManualHelpType.NONE;
    }

    public void stop() {
        stop(false);
    }

    public void stop(boolean byUser) {
        hover();
        if (FlyTask.Companion.getInstance().isInMission()) {
            FlyTask.Companion.getInstance().stopMission();
        }
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                if (AiriaFlightController.disableVirtualStick()) {
                    AiriaFlightController.disableVirtualStickAsync();
                }
            }
        });

        checkAndSetFuncPcBroadcastDetect(false, false);
        peiWangNavHandler.setFuncPcBroadcastDetectOpen(false);

        checkAndSetFuncTowerInfoDetect(false, false);
        PeiWangNavHandler.getInstance().setFuncTowerInfoDetectOpen(false);
        peiWangNavHandler.setEnableReceivePlTowerInfo(false);

        checkAndSetFuncDaoXianInfoDetect(false, false);
        peiWangNavHandler.setFuncDaoXianInfoDetectOpen(false);

        checkAndSetFuncObsInfoDetect(false, false);
        PeiWangNavHandler.getInstance().setFuncObsInfoDetectOpen(false);

        PeiWangNavHandler.getInstance().setSlamInfoDetectEverCalled(false);
        checkAndSetFuncSlamInfoDetect(false, false, 1, byUser ? PlReqSlamInfoDetect.ABORT_TYPE_USER : PlReqSlamInfoDetect.ABORT_TYPE_NORMAL, PlReqSlamInfoDetect.FLY_TYPE_NORMAL);
        PeiWangNavHandler.getInstance().setFuncSlamInfoDetectOpen(false);
        if (!firstTower()) {
            sendExtractDaoxian();
        }
    }

    public void setTargetPath(double pathLength, double slopDegree) {
        if (manualTargetPathData == null) {
            manualTargetPathData = ManualTargetPathData.buildEmpty();
        }
        manualTargetPathData.update(pathLength, slopDegree);
        Log.i(TAG, getCurrentStagePrefix() + " 更新了TargetPath" + GsonUtil.toPrettyFormat(manualTargetPathData));
    }

    public void setManualTargetPoint(double xp, double yp) {
        if (manualTargetPointData == null) {
            manualTargetPointData = ManualTargetPointData.buildEmpty();
        }
        manualTargetPointData.update(xp, yp);
        Log.i(TAG, "更新了辅助点位TargetPoint " +
                GsonUtil.toPrettyFormat(manualTargetPointData));
    }

    public void setManualTargetDirection(double slopDegree) {
        if (manualTargetDirectionData == null) {
            manualTargetDirectionData = ManualTargetDirectionData.buildEmpty();
        }
        manualTargetDirectionData.update(slopDegree);
        Log.i(TAG, "更新了辅助方向TargetDirection " +
                GsonUtil.toPrettyFormat(manualTargetDirectionData));
    }

    public void setManualTargetRect(double sxp, double syp, double exp, double eyp) {
        if (manualTargetRectData == null) {
            manualTargetRectData = ManualTargetRectData.buildEmpty();
        }
        manualTargetRectData.update(sxp, syp, exp, eyp);
        Log.i(TAG, "更新了辅助框TargetRect " +
                GsonUtil.toPrettyFormat(manualTargetRectData));
    }

    public void sleep(int timeInMs, String errorDesc) throws InterruptedException {
        try {
            Thread.sleep(timeInMs);
        } catch (InterruptedException e) {
            Log.printErrStackTrace(TAG, e, errorDesc);
            throw new InterruptedException(errorDesc);
        }
    }

    protected boolean isThreadInterrupt() {
        return Thread.currentThread().isInterrupted();
    }

    public boolean needDrawAiResult() {
        return needDrawAiResult;
    }

    public boolean isFixedRtk() {
        return AiriaDroneStatus.getCopyDroneStatus().isRTKEnabled && AiriaDroneStatus.getDroneStatus().rtkUsed
                && AiriaDroneStatus.getDroneStatus().rtkPositionSolution == RTKPositioningSolution.FIXED_POINT;
    }

    /**
     * 是否发现变压器
     *
     * @return
     */
    protected boolean hasTransformer() throws InterruptedException {
        boolean findTransformer = false;
        int count = 3;
        while (count-- > 0) {
            synchronized (tmpResultList) {
                for (int i = 0; i < tmpResultList.size(); i++) {
                    Result cacheResult = tmpResultList.get(i);
                    if (ResultConvertUtil.isBianYaQi(cacheResult.label)) {
                        Log.i(TAG, "hasTransformer true");
                        findTransformer = true;
                        break;
                    }
                }
            }
            sleep(300, stagePrefix + "检测是否有变压器");
        }
        return findTransformer;
    }

    /**
     * 对识别的目标进行转动云台和机头纠偏:包括广角和变焦两种镜头
     *
     * @param tmpResultList     识别结果，重点注意：这个list在本方法执行期间会被刷新
     * @param isCenterTopPrefer 中心偏上/中心偏下
     * @param labels            目标label列表
     */
    public void rectifyIdentifiedTarget(List<Result> tmpResultList, boolean isCenterTopPrefer, int... labels)
            throws InterruptedException {
        int count = 4;
        while (count-- > 0) {
            sleep(500, stagePrefix + "被中断");
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result closedTowerHeadResult = null;
            synchronized (tmpResultList) {
                int targetCount = 0;
                for (int i = 0; i < tmpResultList.size(); i++) {
                    if (tmpResultList.get(i).x2 < width / 2 - 100 || tmpResultList.get(i).x1 > width / 2 + 100) {
                        tmpResultList.remove(i);
                        i--;
                    }
                }
                for (int i = 0; i < tmpResultList.size(); i++) {
                    Result cacheResult = tmpResultList.get(i);
                    if (cacheResult != null && labels != null) {
                        for (int i1 = 0; i1 < labels.length; i1++) {
                            int label = labels[i1];
                            if (cacheResult.label == label) {
                                targetCount++;
                                closedTowerHeadResult = cacheResult;
                            }
                        }
                    }
                }
                Log.i(TAG, stagePrefix + "rectifyIdentifiedTarget  本次纠偏目标一共有" + targetCount + "个");
                if (targetCount > 1) {
                    closedTowerHeadResult = null;
                    for (int i = 0; i < tmpResultList.size(); i++) {
                        Result cacheResult = tmpResultList.get(i);
                        if (cacheResult != null) {
                            for (int label : labels) {
                                if (cacheResult.label == label) {
                                    if (isCenterTopPrefer && cacheResult.y1 < 100 && cacheResult.y2 < 200) {
                                        Log.i(TAG, stagePrefix + "rectifyIdentifiedTarget isCenterTopPrefer 筛选上边缘的识别结果");
                                        continue;
                                    }
                                    if (Math.max(cacheResult.getHeight(), cacheResult.getWidth()) < 100) {
                                        Log.i(TAG, stagePrefix + "rectifyIdentifiedTarget  筛选过小过远的识别结果");
                                        continue;
                                    }
                                    if (closedTowerHeadResult == null) {
                                        closedTowerHeadResult = cacheResult;
                                    } else if (isCenterTopPrefer
                                            ? cacheResult.notOnEdgeAndCloserToTopThan(closedTowerHeadResult, width)
                                            : cacheResult.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                                        closedTowerHeadResult = cacheResult;
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (closedTowerHeadResult != null) {
                float centerOffsetY = height / 2f - closedTowerHeadResult.getCenterY();
                float angleDist = closedTowerHeadResult.getCenterX() - width / 2f;
                if (Math.abs(centerOffsetY) > 15) {
                    angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                }
                if (Math.abs(angleDist) > 20) {
                    angleToCenterX = (float) (angleDist / width * yawAngleW);
                }
                float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
                boolean isZoom = AiriaDroneStatus
                        .getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA;

                double offsetX = 0.0;
                double offsetY = 0.0;
                if (angleToCenterX != null) {
                    offsetX = angleToCenterX * (isZoom ? focalLengthKp : 1);
                }
                if (angleToCenterY != null) {
                    offsetY = angleToCenterY * (isZoom ? focalLengthKp : 1);
                }

                boolean rectifyXUseGimbal = true;
                if (rectifyXUseGimbal) {
                    if (angleToCenterX != null || angleToCenterY != null) {
                        AiriaCamera.rotateGimbalSync((float) offsetY, (float) offsetX, true);
                    }
                } else {
                    if (angleToCenterY != null) {
                        AiriaCamera.rotateGimbalSync((float) offsetY, 0f, true);
                    }

                    if (angleToCenterX != null) {
                        double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw + offsetX;
                        rotateAircraftHead(targetYaw, 10000 + System.currentTimeMillis());
                    }
                }
                break;
            }
        }
    }

    public void rectifyIdentifiedMultiTarget(List<Result> tmpResultList, int topLabels, int... bottomLabels)
            throws InterruptedException {
        int count = 5;
        while (count-- > 0) {
            sleep(700, stagePrefix + "被中断");
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result closedBottomResult = null;
            Result closedTopResult = null;
            synchronized (tmpResultList) {
                for (int i = 0; i < tmpResultList.size(); i++) {
                    Result cacheResult = tmpResultList.get(i);
                    if (cacheResult != null) {
                        if (bottomLabels != null) {
                            for (int i1 = 0; i1 < bottomLabels.length; i1++) {
                                int label = bottomLabels[i1];
                                if (cacheResult.label == label) {
                                    if (closedBottomResult == null) {
                                        closedBottomResult = cacheResult;
                                    } else if (cacheResult.notOnEdgeAndCloserToTopThan(closedBottomResult, width)) {
                                        closedBottomResult = cacheResult;
                                    }
                                }
                            }
                        }
                        if (cacheResult.label == topLabels) {
                            if (closedTopResult == null) {
                                closedTopResult = cacheResult;
                            } else if (cacheResult.notOnEdgeAndCloserToTopThan(closedTopResult, width)) {
                                closedTopResult = cacheResult;
                            }
                        }
                    }
                }
            }
            if (closedBottomResult != null) {
                float centerOffsetY = height / 2f - closedBottomResult.getCenterY();
                if (closedTopResult != null) {
                    centerOffsetY = height / 2f - ((closedBottomResult.y2 + closedTopResult.y1) / 2f);
                }
                float angleDist = closedBottomResult.getCenterX() - width / 2f;
                if (Math.abs(centerOffsetY) > 20) {
                    angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                }
                if (Math.abs(angleDist) > 20) {
                    angleToCenterX = (float) (angleDist / width * yawAngleW);
                }
                float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
                boolean isZoom = AiriaDroneStatus
                        .getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA;
                if (angleToCenterY != null) {
                    // 如果到达限位接口报错，不调整【发送失败,SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE】
                    // yaw改为机头转动
                    AiriaCamera.rotateGimbalSync(angleToCenterY * (isZoom ? focalLengthKp : 1), 0f, true);
                }

                if (angleToCenterX != null) {
                    double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw
                            + angleToCenterX * (isZoom ? focalLengthKp : 1);
                    rotateAircraftHead(targetYaw, 10000 + System.currentTimeMillis());
                }
                break;
            }
        }
    }

    /**
     * 对识别的目标进行左右移动纠偏
     *
     * @param tmpResultList 识别结果，重点注意：这个list在本方法执行期间会被刷新
     * @param labels        目标label列表
     */
    public void moveToTargetCenter(List<Result> tmpResultList, int... labels) throws InterruptedException {
        int count = 5;
        while (count-- > 0) {
            sleep(50, stagePrefix + "被中断");
            Result closedTowerHeadResult = null;
            synchronized (tmpResultList) {
                for (int i = 0; i < tmpResultList.size(); i++) {
                    Result cacheResult = tmpResultList.get(i);
                    if (cacheResult != null && labels != null) {
                        for (int i1 = 0; i1 < labels.length; i1++) {
                            int label = labels[i1];
                            if (cacheResult.label == label) {
                                if (closedTowerHeadResult == null) {
                                    closedTowerHeadResult = cacheResult;
                                } else if (cacheResult.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                                    closedTowerHeadResult = cacheResult;
                                }
                            }
                        }
                    }
                }
            }
            float wp = 2.364f, wh = 1.576f;
            if (width == 960 && height == 720) {
                wp = 2.101f;
                wh = 1.576f;
            } else if (width == 1280 && height == 720) {
                wp = 2.364f;
                wh = 1.33f;
            }
            if (closedTowerHeadResult != null) {
                float yD = height / 2f - closedTowerHeadResult.getCenterY();
                float xD = closedTowerHeadResult.getCenterX() - width / 2f;
                float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
                boolean isZoom = AiriaDroneStatus
                        .getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA;
                if (Math.sqrt(xD * xD + yD * yD) < 20) {
                    Log.i(TAG, stagePrefix + "依据识别框判断目标中心位置已到达");
                    hover();
                    break;
                } else {
                    setControlSpeed(xD / width * wp * 2 * (isZoom ? focalLengthKp : 1),
                            yD / height * wh * 2 * (isZoom ? focalLengthKp : 1), 0, 0);
                }
            }
        }
    }

    // 下降的用广角拍摄，不下降用变焦拍摄

    protected void shootTaShangSheBei() throws InterruptedException {
        // 记录进入时的飞机姿态
        DronePosture startDronePosture = new DronePosture();
        startDronePosture.aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;

        AiriaCamera.Companion.setFocalLengthByMultipleSync(1);
        AiriaCamera.setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.ZOOM_CAMERA);
        // //拍塔上设备设置成4k拍照,规避卡屏问题
        // AiriaCamera.Companion.setPhotoSizeSync(ComponentIndexType.LEFT_OR_MAIN,
        // CameraLensType.CAMERA_LENS_WIDE,
        // PhotoSize.SIZE_DEFAULT);
        sleep(100, "等待画面稳定");
        // 向下找塔，如果未找到设备则没有识别到就放弃拍照
        findSheBei();
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        Log.i(TAG, stagePrefix + "shootTaShangSheBei start currentGimbalPitch:" + currentGimbalPitch);
        double currentAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        // double maxAngle = -getMaxAngleToTargetPoint(currentAlt);
        double maxAngle = -80.0; // 飞机相对高度在地势有起伏时,计算不对,改为固定值
        int count = 1;
        while (currentGimbalPitch - maxAngle > 5) {
            // 检查是否正在退出自适应
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " shootTaShangSheBei，detected exiting state, abort");
                return;
            }
            currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            Log.i(TAG, stagePrefix + "shootTaShangSheBei while start currentGimbalPitch:" + currentGimbalPitch);
            if (count > 1) {
                AiriaCamera.Companion.setFocalLengthByMultipleSync(1);
                AiriaCamera.setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.ZOOM_CAMERA);
                sleep(100, "等待画面稳定");
                if (currentGimbalPitch - 15 > maxAngle) {
                    AiriaCamera.rotateGimbalSync(-15f, null, true);
                    // 向下找塔，如果未找到设备则没有识别到就放弃拍照
                    findSheBei();
                } else {
                    AiriaCamera.rotateGimbalSync((float) maxAngle, null, false);
                    identifyTaShangSheBei();
                }
                if (sheBeiResultDataList.isEmpty()) {
                    Log.i(TAG, stagePrefix + "未识别到塔上设备，无需拍照");
                    // ToastUtils.setResultToToast("未识别到塔上设备，无需拍照");
                    break;
                }
            }
            currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            Log.i(TAG, stagePrefix + "shootTaShangSheBei find end currentGimbalPitch:" + currentGimbalPitch);
            if (!sheBeiResultDataList.isEmpty()) {
                float allDeviceScaleRatio;
                // 判断是否有变压器
                if (hasTransformer()) {
                    allDeviceScaleRatio = 0.6f;
                    // 塔上设备变焦纠偏,找到一个合适的识别姿态
                    scaleAllDevice4Shoot(allDeviceScaleRatio, true);
                    sleep(200, "等待画面稳定");
                } else {
                    allDeviceScaleRatio = 0.2f;
                }
            }

            // 识别塔上设备
            identifyTaShangSheBei();

            // 依次拍摄塔上设备
            if (!sheBeiResultDataList.isEmpty()) {
                try {
                    sheBeiResultDataList.sort((o1, o2) -> {
                        long dif = o1.result.y1 - o2.result.y1;
                        if (dif > 0) {
                            return 1;
                        } else if (dif < 0) {
                            return -1;
                        } else {
                            return 0;
                        }
                    });
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, stagePrefix + "sheBeiResultDataList.sort error");
                }
                for (int i = 0; i < sheBeiResultDataList.size(); i++) {
                    // 进入暂停状态
                    while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                        AiProvider.isSpeedControlWorked = false;
                        Thread.sleep(100);
                    }
                    AiProvider.isSpeedControlWorked = true;
                    checkSpeedControl();

                    PeiWangTaShangSheBeiResultData resultData = sheBeiResultDataList.get(i);
                    Log.i(TAG, stagePrefix + "shootTaShangSheBei: " + resultData.devicePartName);
                    PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍" + resultData.devicePartName);
                    boolean sheBeiFound = false;
                    // 复原飞机姿态
                    // rotateAircraftHeadAndGimbalPitch(resultData.dronePosture.aircraftYaw, (float)
                    // resultData.dronePosture.gimbalPitch, 30_000L + System.currentTimeMillis());
                    // AiriaCamera.Companion.setCameraVideoStreamSource(resultData.dronePosture.streamSourceType);
                    AiriaCamera.setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.ZOOM_CAMERA);
                    AiriaCamera.Companion.setFocalLengthByMultipleSync(resultData.dronePosture.zoomRation);

                    if (scaleDevice4Shoot(resultData.label)) {
                        Log.i(TAG, stagePrefix + "设备放大成功+" + resultData.label);
                        if (peiWangNavSetting.getDownToShootSheBei() == 1) {
                            // 恢复成广角
                            AiriaCamera.setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.WIDE_CAMERA);
                            // 等待聚焦反应到画面上
                            sleep(500, stagePrefix + "被中断");
                        } else {
                            sleep(1000, stagePrefix + "被中断");
                            String focusResult = AiriaCamera.focusTargetSync(resultData.result.getCenterX() / width,
                                    resultData.result.getCenterY() / height);
                            if (focusResult != null) {
                                Log.i(TAG, stagePrefix + ResultConvertUtil.getTagFromLabel(resultData.result)
                                        + " focusTargetSync:" + focusResult);
                            }
                        }
                        PointSimpleData pointSimpleData = getCurrentPointSimpleData(resultData.devicePartName, true,
                                null);
                        String result = AiriaCamera.shootPhotoSyncBetter();
                        if (result != null) {
                            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail,
                                    MaicroVoice.ai_shoot_fail.description);
                            onError(result);
                        }
                        shotSheBeiResultDataList.add(resultData);
                        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                        refreshCurrentCount();
                    } else {
                        Log.i(TAG, stagePrefix + "设备放大失败+" + resultData.label);
                        sheBeiResultDataList.remove(i);
                        i--;
                    }
                }

            } else {
                Log.i(TAG, stagePrefix + "未识别到塔上设备，无需拍照");
            }
            count++;
            currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            Log.i(TAG, stagePrefix + "shootTaShangSheBei while end currentGimbalPitch:" + currentGimbalPitch);
        }

        // //恢复8k拍照
        // AiriaCamera.Companion.setPhotoSizeSync(ComponentIndexType.LEFT_OR_MAIN,
        // CameraLensType.CAMERA_LENS_WIDE,
        // PhotoSize.SIZE_LARGE);
        // 飞机姿态复原
        AiriaCamera.setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.WIDE_CAMERA);
        if (!isPointMove) {
            rotateAircraftHead(startDronePosture.aircraftYaw, 30_000L + System.currentTimeMillis());
        }

    }
    // 下降的用广角拍摄，不下降用变焦拍摄

    /**
     * 检查底部是否还有其他设备
     *
     * @throws InterruptedException
     */
    protected void checkDownTaShangSheBei() throws InterruptedException {
        stagePrefix = stageDescription() + "寻找底部其他设备";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("寻找设备中");

        // 记录进入时的飞机姿态
        DronePosture startDronePosture = new DronePosture();
        startDronePosture.aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        // 向下找塔，如果未找到设备则没有识别到就放弃拍照
        findSheBei();
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        Log.i(TAG, stagePrefix + "shootTaShangSheBei start currentGimbalPitch:" + currentGimbalPitch);
        double currentAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        // double maxAngle = -getMaxAngleToTargetPoint(currentAlt);
        double maxAngle = -80.0; // 飞机相对高度在地势有起伏时,计算不对,改为固定值
        int count = 1;
        while (currentGimbalPitch - maxAngle > 5) {
            currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            Log.i(TAG, stagePrefix + "shootTaShangSheBei while start currentGimbalPitch:" + currentGimbalPitch);
            if (count > 1) {
                if (currentGimbalPitch - 15 > maxAngle) {
                    AiriaCamera.rotateGimbalSync(-15f, null, true);
                    // 向下找塔，如果未找到设备则没有识别到就放弃拍照
                    findSheBei();
                } else {
                    AiriaCamera.rotateGimbalSync((float) maxAngle, null, false);
                    identifyTaShangSheBei();
                }
                if (sheBeiResultDataList.isEmpty()) {
                    Log.i(TAG, stagePrefix + "未识别到塔上设备，无需拍照");
                    // ToastUtils.setResultToToast("未识别到塔上设备，无需拍照");
                    break;
                }
            }
            currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            Log.i(TAG, stagePrefix + "shootTaShangSheBei find end currentGimbalPitch:" + currentGimbalPitch);

            // 识别塔上设备
            identifyTaShangSheBei();

            // 依次拍摄塔上设备
            if (!sheBeiResultDataList.isEmpty()) {
                for (int i = 0; i < sheBeiResultDataList.size(); i++) {
                    while (PeiWangNavHandler.getInstance().isPauseStatus()) {
                        Thread.sleep(100);
                    }
                    PeiWangTaShangSheBeiResultData resultData = sheBeiResultDataList.get(i);
                    Log.i(TAG, stagePrefix + "shootTaShangSheBei: " + resultData.devicePartName);
                    PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍" + resultData.devicePartName);
                    // 纠偏
                    correctDeviceTargetCenter(resultData.label);
                    sleep(1000, stagePrefix + "被中断");

                    PointSimpleData pointSimpleData = getCurrentPointSimpleData(resultData.devicePartName, true, null);
                    String result = AiriaCamera.shootPhotoSyncBetter();
                    if (result != null) {
                        PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail,
                                MaicroVoice.ai_shoot_fail.description);
                        onError(result);
                        return;
                    }
                    shotSheBeiResultDataList.add(resultData);
                    currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                    refreshCurrentCount();
                }

            } else {
                Log.i(TAG, stagePrefix + "未识别到塔上设备，无需拍照");
            }
            count++;
            currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            Log.i(TAG, stagePrefix + "shootTaShangSheBei while end currentGimbalPitch:" + currentGimbalPitch);
        }

        // 飞机姿态复原
        AiriaCamera.setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.WIDE_CAMERA);
        if (!isPointMove) {
            rotateAircraftHead(startDronePosture.aircraftYaw, 30_000L + System.currentTimeMillis());
        }

    }

    protected void correctDeviceTargetCenter(int searchLabel) throws InterruptedException {
        Result searchResult = null;

        // 找目标
        int count = 5;
        long sleepTime = 100L;
        while (count-- > 0) {
            // 变压器取单个，其他融合
            if (ResultConvertUtil.isBianYaQi(searchLabel)) {
                searchResult = getCenterBottomResult(tmpResultList, searchLabel);
            } else {
                // 其他设备,整体拍摄
                CombineResult combineResult = getCombineResult(tmpResultList, searchLabel, false);
                searchResult = combineResult.getResult();
            }

            // 有结果，退出循环
            if (searchResult != null) {
                break;
            }
            if (!tmpResultList.isEmpty() && tmpResultList.get(0) != null) {
                if (tmpResultList.get(0).detectTime != 0) {
                    sleepTime = tmpResultList.get(0).detectTime;
                }
            }
            sleep((int) sleepTime, "等待下次识别结果");
        }

        // 纠偏
        if (searchResult != null) {
            float centerOffsetY = height / 2f - searchResult.getCenterY();
            float angleDist = searchResult.getCenterX() - width / 2f;
            float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();

            Float angleToCenterY = null;
            Float angleToCenterX = null;
            if (Math.abs(centerOffsetY) > 15) {
                angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                angleToCenterY *= focalLengthKp;
            }
            if (Math.abs(angleDist) > 15) {
                angleToCenterX = (float) (angleDist / width * yawAngleW);
                angleToCenterX *= focalLengthKp;
            }
            Log.i(TAG, stagePrefix + "correctDeviceTargetCenter angleToCenterX:" + angleToCenterX + "angleToCenterY:"
                    + angleToCenterY);
            if (angleToCenterY != null || angleToCenterX != null) {
                double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw
                        + (angleToCenterX == null ? 0.0 : angleToCenterX);
                double targetPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch
                        + (angleToCenterY == null ? 0.0 : angleToCenterY);
                rotateAircraftHeadAndGimbalPitch(targetYaw, (float) targetPitch, 30_000L + System.currentTimeMillis());
            }
        }
    }

    public void identifyTaShangSheBei(float targetPitch) throws InterruptedException {
        // 31 -> "隔离开关"
        // 32 -> "柱上开关"
        // 33 -> "藤曼"
        // 34 -> "变压器"
        // 35 -> "跌落式避雷器"
        // 36 -> "跌落式熔断器"
        // 如果当前云台角度小于<targetPitch, 用更低的角度
        if (targetPitch > -66) {
            rotateGimbalPitch(-66);
        } else {
            rotateGimbalPitch(targetPitch);
        }
        identifyTaShangSheBei();
    }

    /**
     * 不停的往下转云台寻找设备，当寻找到未拍摄的设备或者云台角度已经是最大幅度到地面，则不再往下找设备
     *
     * @throws InterruptedException
     */
    public void findSheBei() throws InterruptedException {
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("查找设备");
        sheBeiResultDataList.clear();
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        double alt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        // double maxAngle = -getMaxAngleToTargetPoint(alt);
        double maxAngle = -80.0; // 上下坡起伏时,用相对高度计算不对,改为最大值
        boolean isToFind = currentGimbalPitch - maxAngle > 5;
        while (isToFind) {
            currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            Log.i(TAG, stagePrefix + "findSheBei currentGimbalPitch:" + currentGimbalPitch);
            identifyTaShangSheBei();
            sleep(200, stagePrefix + "被中断");
            isToFind = sheBeiResultDataList.isEmpty() && currentGimbalPitch - maxAngle > 5;
            Log.i(TAG, stagePrefix + "findSheBei isToFind:" + isToFind);
            if (isToFind) {
                if (currentGimbalPitch - 25 < maxAngle) {
                    AiriaCamera.Companion.rotateGimbalSync((float) maxAngle, null, false);
                } else {
                    AiriaCamera.Companion.rotateGimbalSync(-25f, null, true);
                }
                sleep(200, stagePrefix + "被中断");
            }
        }
    }

    public void findTowerNo() throws InterruptedException {
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        double alt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        double maxAngle = -getMaxAngleToTargetPoint(alt);
        boolean isToFind = currentGimbalPitch - maxAngle > 5;
        Log.i(TAG, stagePrefix + "findTowerNo start isToFind:" + isToFind);
        while (isToFind) {
            currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            Log.i(TAG, stagePrefix + "findTowerNo currentGimbalPitch:" + currentGimbalPitch);
            identifyTowerNo();
            isToFind = towerNoResultDataList.isEmpty() && currentGimbalPitch - maxAngle > 5;
            Log.i(TAG, stagePrefix + "findTowerNo isToFind:" + isToFind);
            if (isToFind) {
                if (currentGimbalPitch - 10 < maxAngle) {
                    AiriaCamera.Companion.rotateGimbalSync((float) maxAngle, null, false);
                } else {
                    AiriaCamera.Companion.rotateGimbalSync(-10f, null, true);
                }
            }
        }
    }

    /**
     * 获取当前点位从平视塔顶中心到往下旋转特定高度的旋转角度
     *
     * @param alt 旋转高度
     * @return 旋转角度
     */
    public double getMaxAngleToTargetPoint(double alt) {
        double angle;
        double distance = GpsUtils.distance(AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                Double.parseDouble(currentLineTowerTaskData.getTmpNavTpd().getTowerLat()),
                Double.parseDouble(currentLineTowerTaskData.getTmpNavTpd().getTowerLon()));
        angle = Math.toDegrees(Math.atan2(alt, distance));
        Log.i(TAG, stagePrefix + "getHeightToTowerMaxAngle alt:" + alt + ",distance:" + distance + ";angle:" + angle);
        return angle;
    }

    public void identifyTaShangSheBei() throws InterruptedException {
        sheBeiResultDataList.clear();
        int count = 5;
        while (count-- > 0) {
            long sleepTime = 100L;
            if (tmpResultList != null && !tmpResultList.isEmpty()) {
                sleepTime = tmpResultList.get(0).detectTime + 50L;
            }
            sleep((int) sleepTime, stagePrefix + " 识别等待被中断");
            synchronized (tmpResultList) {
                for (int i = 0; i < tmpResultList.size(); i++) {
                    Result cacheResult = tmpResultList.get(i);
                    if (cacheResult == null)
                        continue;
                    if (ResultConvertUtil.isTowerDevice(cacheResult)) {
                        checkAddSheBeiResult(cacheResult);
                    }
                }
            }
        }
    }

    public void identifyTowerNo() throws InterruptedException {
        towerNoResultDataList.clear();
        PeiWangTaShangSheBeiResultData resultData = new PeiWangTaShangSheBeiResultData();
        DronePosture dronePosture = new DronePosture();
        dronePosture.aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        dronePosture.gimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        dronePosture.streamSourceType = AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType;
        dronePosture.zoomRation = AiriaCamera.Companion.getZoomRatio();
        resultData.dronePosture = dronePosture;
        int count = 5;
        while (count-- > 0) {
            sleep(200, stagePrefix + " 识别等待被中断");
            synchronized (tmpResultList) {
                for (int i = 0; i < tmpResultList.size(); i++) {
                    Result cacheResult = tmpResultList.get(i);
                    if (cacheResult == null)
                        continue;
                    if (cacheResult.label == 5) {
                        if (resultData.result == null
                                || cacheResult.notOnEdgeAndCloserToBottomThan(resultData.result, width)) {
                            Log.i(TAG, stagePrefix + "identifyTowerNo update:" + cacheResult);
                            resultData.result = cacheResult;
                            resultData.label = cacheResult.label;
                            resultData.devicePartName = ResultConvertUtil.getTagFromLabel(cacheResult);
                        }
                    }
                }
            }
        }
        if (resultData.result != null) {
            towerNoResultDataList.add(resultData);
        }
        Log.i(TAG, stagePrefix + "identifyTowerNo " + GsonUtil.getJsonString(towerNoResultDataList));

    }

    /**
     * 放大目标设备到合适大小
     *
     * @param targetLabel 识别目标label
     * @return
     * @throws InterruptedException
     */
    protected boolean scaleDevice4Shoot(int targetLabel) throws InterruptedException {

        float preferTargetRatio = 0.4f;
        // 变焦最大变动范围，防止抖动过大丢失目标
        float maxZoomDiffRatio = 0.2F;
        float maxZoomDiff = Math.min(((float) width) * maxZoomDiffRatio, ((float) height) * maxZoomDiffRatio);

        long lostStartTime = System.currentTimeMillis();
        long deadlineInMs = System.currentTimeMillis() + 30_000L;
        while (System.currentTimeMillis() < deadlineInMs) {
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result sheBeiResult = null;
            if (ResultConvertUtil.isBianYaQi(targetLabel)) {
                sheBeiResult = getCenterBottomResult(tmpResultList, targetLabel);
            } else {
                // 其他设备,整体拍摄
                CombineResult combineResult = getCombineResult(tmpResultList, targetLabel, false);
                sheBeiResult = combineResult.getResult();
                // 目前识别不好,存在部分熔断器/避雷器不识别的情况, 识别少,放大小些
                if (sheBeiResult != null && ResultConvertUtil.isSmallTowerDevice(sheBeiResult.label)) {
                    if (combineResult.getFindSize() < 3) {
                        preferTargetRatio = 0.1f;
                    } else {
                        preferTargetRatio = 0.3f;
                    }
                }
            }
            long crtTime = System.currentTimeMillis();
            if (sheBeiResult != null) {
                float maxScale = Math.max(sheBeiResult.getWidth() / width, sheBeiResult.getHeight() / height);
                boolean targetRatioReached = (maxScale > preferTargetRatio);
                if (targetRatioReached) {
                    Log.i(TAG, stagePrefix + "scaleDevice4Shoot:shoot devices, scale for shoot, ratio reached: "
                            + maxScale + ",targetLabel=" + targetLabel);
                    // 等待画面和识别框一致，进行最后一次纠偏
                    sleep(200, stagePrefix + "被中断");
                }

                float centerOffsetY = height / 2f - sheBeiResult.getCenterY();
                float angleDist = sheBeiResult.getCenterX() - width / 2f;
                float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();

                if (Math.abs(centerOffsetY) > 15) {
                    angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                    angleToCenterY *= focalLengthKp;
                }
                if (Math.abs(angleDist) > 15) {
                    angleToCenterX = (float) (angleDist / width * yawAngleW);
                    angleToCenterX *= focalLengthKp;
                }
                Log.i(TAG, stagePrefix + "scaleDevice4Shoot angleToCenterX:" + angleToCenterX + "angleToCenterY:"
                        + angleToCenterY);
                if (angleToCenterY != null || angleToCenterX != null) {
                    // 变焦大倍数后，偏移量很小，所以容忍度要降低
                    double gimbalYaw = AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
                    String errorDes = AiriaCamera.rotateGimbalPreciselySync(angleToCenterY != null ? angleToCenterY : 0,
                            angleToCenterX != null ? angleToCenterX : 0, true);
                    Log.i(TAG, stagePrefix + " rectifyIdentifiedTarget rotateGimbalPreciselySync errorDes：" + errorDes);

                    // 如果云台yaw调整超过限值或者横向纠偏接口成功实际未执行，则通过机头来调整
                    if (angleToCenterX != null) {
                        double currentGimbalYaw = AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
                        double diff = Math.abs(currentGimbalYaw - gimbalYaw);
                        Log.i(TAG, stagePrefix + "rectifyIdentifiedTarget startGimbalYaw：" + gimbalYaw
                                + ";currentGimbalYaw:" + currentGimbalYaw);
                        Log.i(TAG, stagePrefix + "rectifyIdentifiedTarget 已经纠偏：" + diff);
                        double angle = Math.abs(angleToCenterX) - diff;
                        double actualAngle = angleToCenterX > 0 ? angle : -angle;
                        Log.i(TAG, stagePrefix + "rectifyIdentifiedTarget 还需纠偏：" + actualAngle);
                        if (Math.abs(actualAngle) > 0.5) {
                            double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw + actualAngle;
                            rotateAircraftHead(targetYaw, 30_000L + System.currentTimeMillis());
                        }
                    }
                }

                if (targetRatioReached) {
                    // 规避7倍变焦拍照卡死的问题
                    if (AiriaCamera.Companion.getZoomRatio() >= 7.0) {
                        AiriaCamera.Companion.setFocalLengthByMultipleSync(6.0);
                    }
                    return true;
                }

                float targetSize = Math.max(sheBeiResult.getWidth(), sheBeiResult.getHeight());
                double k = maxZoomDiff / targetSize;
                AiriaCamera.Companion.zoomInPreciselySync(k);
                Log.i(TAG,
                        String.format(stagePrefix
                                        + "scaleDevice4Shoot:shoot devices, scale for shoot, crt ratio: %s, zoom in: %s",
                                maxScale, k));
                sleep(700, "塔上设备放大被中断");
                lostStartTime = System.currentTimeMillis();
            } else {
                // 超过 1500 ms未识别到目标
                if (crtTime - lostStartTime > 1500L) {
                    // ToastUtils.setResultToToast("目标丢失");
                    Log.i(TAG, "目标设备丢失,targetLabel=" + targetLabel);
                    return false;
                }
                sleep(500, "塔上设备放大被中断,目标设备丢失,targetLabel=" + targetLabel);
            }
        }
        return false;
    }

    /**
     * 放大所有设备到合适大小
     *
     * @param preferTargetRatio // 变焦最大比例
     * @return
     * @throws InterruptedException
     */
    protected boolean scaleAllDevice4Shoot(float preferTargetRatio, boolean isDevice) throws InterruptedException {
        // 变焦最大变动范围，防止抖动过大丢失目标
        float maxZoomDiffRatio = 0.2F;
        float maxZoomDiff = Math.min(((float) width) * maxZoomDiffRatio, ((float) height) * maxZoomDiffRatio);
        Log.i(TAG, String.format(
                stagePrefix + "scaleAllDevice4Shoot :shoot devices, scale all devices, maxZoomDiff: %s", maxZoomDiff));
        long lostStartTime = System.currentTimeMillis();
        long deadlineInMs = System.currentTimeMillis() + 30_000L;
        while (System.currentTimeMillis() < deadlineInMs) {
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " scaleAllDevice4Shoot，detected exiting state, abort");
                return false;
            }
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result sheBeiResult = null;
            sheBeiResult = isDevice ? getAllDevicesCombineResult() : getAllTowerNoCombineResult();
            long crtTime = System.currentTimeMillis();
            if (sheBeiResult != null) {
                float maxScale = Math.max(sheBeiResult.getWidth() / width, sheBeiResult.getHeight() / height);
                boolean targetRatioReached = (maxScale > preferTargetRatio);
                if (targetRatioReached) {
                    Log.i(TAG, stagePrefix + "scaleAllDevice4Shoot :shoot devices, scale all devices, ratio reached: "
                            + maxScale + ",allDevices");
                    // 等待画面和识别框一致，进行最后一次纠偏
                    sleep(200, stagePrefix + "被中断");
                }

                float centerOffsetY = height / 2f - sheBeiResult.getCenterY();
                float angleDist = sheBeiResult.getCenterX() - width / 2f;
                float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();

                if (Math.abs(centerOffsetY) > 15) {
                    angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                    angleToCenterY *= focalLengthKp;
                }
                if (Math.abs(angleDist) > 15) {
                    angleToCenterX = (float) (angleDist / width * yawAngleW);
                    angleToCenterX *= focalLengthKp;
                }
                Log.i(TAG, stagePrefix + "scaleAllDevice4Shoot angleToCenterX:" + angleToCenterX + "angleToCenterY:"
                        + angleToCenterY);
                if (isDevice) {
                    if (angleToCenterY != null || angleToCenterX != null) {
                        // 变焦大倍数后，偏移量很小，所以容忍度要降低
                        double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw
                                + (angleToCenterX == null ? 0.0 : angleToCenterX);
                        double targetPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch
                                + (angleToCenterY == null ? 0.0 : angleToCenterY);
                        rotateAircraftHeadAndGimbalPitch(targetYaw, (float) targetPitch,
                                30_000L + System.currentTimeMillis());
                    }
                } else {
                    boolean gimbalYawAdjustSuc = false;
                    if (angleToCenterY != null || angleToCenterX != null) {
                        // 变焦大倍数后，偏移量很小，所以容忍度要降低
                        String errorDes = AiriaCamera.rotateGimbalSync(angleToCenterY, angleToCenterX, true);
                        if (errorDes == null || !errorDes.equals("SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE")) {
                            gimbalYawAdjustSuc = true;
                        }
                    }

                    // 如果云台yaw调整超过限值，则通过机头来调整
                    if (!gimbalYawAdjustSuc && angleToCenterX != null) {
                        double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw + angleToCenterX;
                        rotateAircraftHead(targetYaw, 30_000L + System.currentTimeMillis());
                    }
                }
                if (targetRatioReached) {
                    Log.i(TAG, stagePrefix + "scaleAllDevice4Shoot :shoot devices, scale all devices, ratio reached: "
                            + maxScale + ",allDevices");
                    return true;
                }
                float targetSize = Math.max(sheBeiResult.getWidth(), sheBeiResult.getHeight());
                double k = maxZoomDiff / targetSize;
                AiriaCamera.Companion.zoomInPreciselySync(k);
                Log.i(TAG,
                        String.format(stagePrefix
                                        + "scaleAllDevice4Shoot :shoot devices, scale all devices, crt ratio: %s, zoom in: %s",
                                maxScale, k));
                sleep(300, "塔上所有设备放大被中断");
                lostStartTime = System.currentTimeMillis();
            } else {
                // 超过 800 ms未识别到目标
                if (crtTime - lostStartTime > 1500L) {
                    Log.i(TAG, stagePrefix + "scaleAllDevice4Shoot : 未识别到所有目标，目标丢失");
                    ToastUtils.setResultToToast("目标丢失");
                    return false;
                }
            }
        }
        return false;
    }

    private Result getAllDevicesCombineResult() throws InterruptedException {
        Result allDevicesResult = null;
        // 找到所有设备
        List<Result> devicesResults = new ArrayList<>();
        synchronized (tmpResultList) {
            for (int i = 0; i < tmpResultList.size(); i++) {
                Result cacheResult = tmpResultList.get(i);
                if (cacheResult == null)
                    continue;
                if (ResultConvertUtil.isTowerDevice(cacheResult)) {
                    devicesResults.add(cacheResult);
                }
            }
        }

        // 融合成一个大框
        if (!devicesResults.isEmpty()) {
            int minX = devicesResults.get(0).x1;
            int maxX = devicesResults.get(0).x2;
            int minY = devicesResults.get(0).y1;
            int maxY = devicesResults.get(0).y2;
            if (devicesResults.size() > 1) {
                for (int i1 = 1; i1 < devicesResults.size(); i1++) {
                    Result result = devicesResults.get(i1);
                    minX = Math.min(minX, result.x1);
                    maxX = Math.max(maxX, result.x2);
                    minY = Math.min(minY, result.y1);
                    maxY = Math.max(maxY, result.y2);
                }
            }
            // 融合后的大框
            allDevicesResult = new Result(minX, minY, maxX, maxY, 1f, 1000);
        }
        Log.i(TAG, stagePrefix + "getAllDevicesCombineResult allDevicesResult:" + allDevicesResult);
        return allDevicesResult;
    }

    private Result getAllTowerNoCombineResult() throws InterruptedException {
        Result allTowerNoResult = null;
        // 找到所有识别到的塔号牌
        List<Result> towerNoResults = new ArrayList<>();
        synchronized (tmpResultList) {
            for (int i = 0; i < tmpResultList.size(); i++) {
                Result cacheResult = tmpResultList.get(i);
                if (cacheResult == null)
                    continue;
                if (cacheResult.label == 5) {
                    towerNoResults.add(cacheResult);
                }
            }
        }

        // 融合成一个大框
        if (!towerNoResults.isEmpty()) {
            int minX = towerNoResults.get(0).x1;
            int maxX = towerNoResults.get(0).x2;
            int minY = towerNoResults.get(0).y1;
            int maxY = towerNoResults.get(0).y2;
            if (towerNoResults.size() > 1) {
                for (int i1 = 1; i1 < towerNoResults.size(); i1++) {
                    Result result = towerNoResults.get(i1);
                    minX = Math.min(minX, result.x1);
                    maxX = Math.max(maxX, result.x2);
                    minY = Math.min(minY, result.y1);
                    maxY = Math.max(maxY, result.y2);
                }
            }
            // 融合后的大框
            allTowerNoResult = new Result(minX, minY, maxX, maxY, 1f, 1000);
        }
        Log.i(TAG, stagePrefix + "getAllTowerNoCombineResult allTowerNoResult:" + allTowerNoResult);
        return allTowerNoResult;
    }

    public CombineResult getCombineResult(List<Result> tmpResultList, int resultData) throws InterruptedException {
        return getCombineResult(tmpResultList, resultData, true);
    }

    public CombineResult getCombineResult(List<Result> tmpResultList, int resultData, boolean isFilterScatter) {
        CombineResult combineResult = new CombineResult();
        Result sheBeiResult = null;
        List<Result> filterResultList = new ArrayList<>();
        synchronized (tmpResultList) {
            for (int i1 = 0; i1 < tmpResultList.size(); i1++) {
                Result cacheResult = tmpResultList.get(i1);
                if (cacheResult.label == resultData) {
                    filterResultList.add(cacheResult);
                }
            }
        }

        Log.d(TAG, stagePrefix + "filterResultList=" + JsonUtil.toJson(filterResultList));

        // 过滤掉散点，排除误识别干扰
        if (filterResultList.size() > 2 && isFilterScatter) {
            // Log.i(TAG, stagePrefix + "过滤散点前" + GsonUtil.getJsonString(filterResultList));
            filterResultList = PointClustering.filterScatterPoints(filterResultList);
            // Log.i(TAG, stagePrefix + "过滤散点后" + GsonUtil.getJsonString(filterResultList));
        }

        // 融合成一个大区域
        if (!filterResultList.isEmpty()) {
            // sheBeiFound = true;

            int minX = filterResultList.get(0).x1;
            int maxX = filterResultList.get(0).x2;
            int minY = filterResultList.get(0).y1;
            int maxY = filterResultList.get(0).y2;
            if (filterResultList.size() > 1) {
                for (int i1 = 1; i1 < filterResultList.size(); i1++) {
                    Result result = filterResultList.get(i1);
                    minX = Math.min(minX, result.x1);
                    maxX = Math.max(maxX, result.x2);
                    minY = Math.min(minY, result.y1);
                    maxY = Math.max(maxY, result.y2);
                }
            }
            // 融合后的大框
            sheBeiResult = new Result(minX, minY, maxX, maxY, 1f, resultData);
            combineResult.setFindSize(filterResultList.size());
            combineResult.setResult(sheBeiResult);
        }
        Log.d(TAG, stagePrefix + "getCombineResult: " + combineResult);
        return combineResult;
    }

    /**
     * 寻找x轴靠近中心,y轴靠近底部的结果
     *
     * @param targetLabel
     * @return
     */
    public Result getCenterBottomResult(List<Result> tmpResultList, int targetLabel) {
        Result result = null;
        synchronized (tmpResultList) {
            for (int i1 = 0; i1 < tmpResultList.size(); i1++) {
                Result cacheResult = tmpResultList.get(i1);
                if (cacheResult != null && cacheResult.label == targetLabel) {
                    if (result == null) {
                        result = cacheResult;
                    } else if (cacheResult.notOnEdgeAndCloserToBottomThan(result, width)) {
                        result = cacheResult;
                    }
                }
            }
        }
        return result;
    }

    /**
     * 寻找x轴靠近中心的结果
     *
     * @param targetLabel
     * @return
     */
    public Result getCenterXResult(List<Result> tmpResultList, int targetLabel) {
        Result result = null;
        synchronized (tmpResultList) {
            for (int i1 = 0; i1 < tmpResultList.size(); i1++) {
                Result cacheResult = tmpResultList.get(i1);
                if (cacheResult != null && cacheResult.label == targetLabel) {
                    if (result == null) {
                        result = cacheResult;
                    } else if (cacheResult.isCenterXThan(result, width)) {
                        result = cacheResult;
                    }
                }
            }
        }
        return result;
    }

    /**
     * 添加识别结果到列表中
     * 添加条件:1.label相同只添加依次,2.优选x轴不在边缘,更靠近底部的识别结果
     *
     * @param result
     */
    public void checkAddSheBeiResult(Result result) {
        // 31 -> "隔离开关"
        // 32 -> "柱上开关"
        // 34 -> "变压器"
        // 35 -> "跌落式避雷器"
        // 36 -> "跌落式熔断器"
        // 43 -> "隔离开关"
        PeiWangTaShangSheBeiResultData resultData = new PeiWangTaShangSheBeiResultData();
        resultData.result = result;
        resultData.label = result.label;
        resultData.devicePartName = ResultConvertUtil.getTagFromLabel(result);
        DronePosture dronePosture = new DronePosture();
        dronePosture.aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        dronePosture.gimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        dronePosture.streamSourceType = AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType;
        dronePosture.zoomRation = AiriaCamera.Companion.getZoomRatio();
        resultData.dronePosture = dronePosture;

        if (!sheBeiResultDataList.isEmpty()) {
            sheBeiResultDataList.removeAll(Collections.singleton(null));
            for (int i = 0; i < sheBeiResultDataList.size(); i++) {
                PeiWangTaShangSheBeiResultData sheBeiResultData = sheBeiResultDataList.get(i);
                if (sheBeiResultData.label == result.label) {
                    if (sheBeiResultData.result.y1 > result.y1) {
                        Log.i(TAG, stagePrefix + "checkAddSheBeiResult update:" + sheBeiResultData.devicePartName + "; "
                                + GsonUtil.getJsonString(sheBeiResultData));
                        sheBeiResultData.result = result;
                    }
                    return;
                }
            }
        }

        if (!isContainsSheBei(resultData)) {
            sheBeiResultDataList.add(resultData);
            Log.i(TAG, stagePrefix + "checkAddSheBeiResult add:" + resultData.devicePartName + "; "
                    + GsonUtil.getJsonString(resultData));
        }
    }

    /**
     * 已拍照的列表里是否包含本次识别的结果
     *
     * @param resultData
     * @return
     */
    protected boolean isContainsSheBei(PeiWangTaShangSheBeiResultData resultData) {
        if (!shotSheBeiResultDataList.isEmpty()) {
            for (int i = 0; i < shotSheBeiResultDataList.size(); i++) {
                if (shotSheBeiResultDataList.get(i).label == resultData.label) {
                    Log.i(TAG, "isContainsSheBei 已拍摄的设备中包含了该类型：" + resultData.devicePartName);
                    return true;
                }
            }
        }
        return false;
    }

    @NonNull
    protected PointSimpleData getCurrentPointSimpleData(String devicePartName, boolean shoot, Double alt) {
        PointSimpleData pointSimpleData = new PointSimpleData();
        pointSimpleData.setDevicePartName(devicePartName);
        pointSimpleData.setShoot(shoot);
        pointSimpleData.setCameraSource(AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType.name());
        pointSimpleData.setFocalLength(AiriaCamera.Companion.getFocalLength());
        pointSimpleData.setGimbalPitch(AiriaDroneStatus.getDroneStatus().gimbalPitch);
        pointSimpleData.setHead(getFixedIncludedAngle(
                AiriaDroneStatus.getDroneStatus().aircraftYaw + AiriaDroneStatus.getDroneStatus().gimbalYawRelative));
        pointSimpleData.setLon(lng());
        pointSimpleData.setLat(lat());
        pointSimpleData.setRtkPositionSolution(AiriaDroneStatus.getDroneStatus().rtkPositionSolution.name());
        if (alt != null) {
            pointSimpleData.setAlt(alt);
        } else {
            pointSimpleData.setRelativeAlt(AiriaDroneStatus.getDroneStatus().relativeAlt);
            pointSimpleData.setAlt(AiriaDroneStatus.getDroneStatus().relativeAlt);
            Double absolutAlt = absAlt();
            if (absolutAlt != null) {
                pointSimpleData.setAlt(absolutAlt);
            }
        }
        if (pointSimpleData.getShoot()) {
            pointSimpleData.setShotPointPack(AIPhotoRecorder.buildNewData("默认"));
            PeiwangTaskManager.addTaskDataBean(currentLineTowerTaskData.getTmpNavTpd(), currentLineTowerTaskData,
                    pointSimpleData.getDevicePartName(), peiWangNavSetting.isNeedThermalPhoto());
        }
        Log.i(TAG,
                stagePrefix + "getCurrentPointSimpleData:" + devicePartName + GsonUtil.getJsonString(pointSimpleData));
        return pointSimpleData;
    }

    protected void refreshCurrentCount() {
        currentCount++;
        if (currentCount >= shootCount) {
            Log.i(TAG,
                    stagePrefix + "refreshCurrentCount currentCount: " + currentCount + ", shootCount :" + shootCount);
            shootCount = currentCount;
        }
        PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerShoot(currentCount + "/" + shootCount);
    }

    /**
     * 选择是否手动补拍
     *
     * @throws InterruptedException
     */
    protected void chooseTowerManualAddPoint() throws InterruptedException {
        stagePrefix = " 手动补拍确认阶段 ";
        PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.manual_add_point_confirm,
                MaicroVoice.manual_add_point_confirm.description);
        PeiWangNavHandler.getInstance().handleManualAddPointConfirm();
        // 给手动补拍确认过程预留120秒时间
        int count = 120;
        while (peiWangNavSetting.getManualAddPoint() == -1 && count-- > 0) {
            sleep(1000, "手动补拍确认等待中断");
        }
        if (peiWangNavSetting.getManualAddPoint() != -1) {
            Log.i(TAG, stagePrefix + "手动补拍已确定，开始后续处理：" + peiWangNavSetting.getManualAddPoint());
        } else {
            PeiWangNavHandler.getInstance().handleDismissDialog();
            peiWangNavSetting.setManualAddPoint(0);
            Log.i(TAG, stagePrefix + "手动补拍未确定，默认不手动补拍，开始后续处理");
        }
    }

    protected double extraDistance() {
        boolean nextWpValid = (peiWangNavHandler.getNextTowerTopShootPointInfo() != null);
        boolean moveExtraDistance = PeiWangNavHandler.CHANNEL_MODELING_MOVE_EXTRA_DISTANCE && nextWpValid;
        if (moveExtraDistance) {
            double extraDistance = PeiWangNavHandler.CHANNEL_TOP_MODELING_UAV_OFFSET_2_TOWER_GANZI_TOP
                    * (Math.tan(Math.toRadians(pitchAngleW / 2.0)));
            return extraDistance;
        }
        return -1;
    }

    protected boolean firstTower() {
        double chosenLineMoveDirectionAngle = peiWangNavSetting.getDirectionFromFirstTowerToNext();
        return (chosenLineMoveDirectionAngle > -199);
    }

    protected void refreshShootCount() {
        if (peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
            shootCount = 0;
        } else {
            if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                shootCount = 5;
            } else if (peiWangNavSetting.isShotAboveTower()) {
                if (peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
                    shootCount = 0;
                } else {
                    shootCount = 1;
                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRight) {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
                        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
                            shootCount++;
                        }
                    }
                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootFront) {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
                    }
                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeft) {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
                        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
                            shootCount++;
                        }
                    }
                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootBack) {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
                    }
                    if (peiWangNavHandler.getCurrentTowerShotStrategy().shootNextTower) {
                        shootCount++;
                    }
                }
            } else {
                if (peiWangNavSetting.isNeedShotOthers()) {
                    shootCount = 3;
                } else {
                    shootCount = 1;
                }
                if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftFront) {
                    // 起始塔不拍"小号侧通道"
                    if (Arrays.toString(peiWangNavHandler.getCurrentTowerShotStrategy().attribute_types)
                            .contains("1")) {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
                    } else {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount
                                + 1;
                    }
                }
                if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftBack) {
                    // 终端塔不拍"大号侧通道"
                    if (Arrays.toString(peiWangNavHandler.getCurrentTowerShotStrategy().attribute_types)
                            .contains("2")) {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
                    } else {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount
                                + 1;
                    }
                }
                if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightFront) {
                    // 起始塔不拍"小号侧通道"
                    if (Arrays.toString(peiWangNavHandler.getCurrentTowerShotStrategy().attribute_types)
                            .contains("1")) {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
                    } else {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount
                                + 1;
                    }
                }
                if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightBack) {
                    // 终端塔不拍"大号侧通道"
                    if (Arrays.toString(peiWangNavHandler.getCurrentTowerShotStrategy().attribute_types)
                            .contains("2")) {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
                    } else {
                        shootCount = shootCount + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount
                                + 1;
                    }
                }
            }
        }
    }

    protected PlManager.SyncCmdWaitCallback mHoverSyncCmdWaitCallback = new PlManager.SyncCmdWaitCallback() {
        @Override
        public void onWait() {
            hover();
        }
    };

    /**
     * 在hover前继续移动一段距离
     */
    protected PlManager.SyncCmdWaitCallback mContinueMoveSomeTimeBeforeHoverSyncCmdWaitCallback = new PlManager.SyncCmdWaitCallback() {
        private static final int MOVE_COUNT_LIMIT = 5;
        private int moveCount = 0;

        @Override
        public void onWait() {
            if (moveCount++ < MOVE_COUNT_LIMIT) {
                setControlSpeedWithCheckObstacle(0.2 / AiriaFlightController.getSpeedLevel(), 0, 0, 0);
            } else {
                hover();
            }
        }
    };

    private void waitNewPosReady() throws InterruptedException {
        if (peiWangNavSetting.isPosDataFromPl()) {
            Thread.sleep(Math.max(50, MaicroRtkApi.RTK_POS_UPDATE_INTERVAL + 20));
        } else {
            Thread.sleep(50);
        }
    }

    private Double absAlt() {
        if (peiWangNavSetting.isPosDataFromPl()) {
            return MaicroRtkApi.getInstance().getRtkPosition(false).getAlt();
        }
        return AiriaDroneStatus.getDroneStatus().absolutAlt;
    }

    protected Double alt() {
        Double alt = AiriaDroneStatus.getDroneStatus().absolutAlt;
        if (AiriaDroneController.INSTANCE.isInSimulation()) {
            alt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        }
        return alt;
    }

    protected double lat() {
        return lat(false);
    }

    protected double lng() {
        return lng(false);
    }

    protected double lat(boolean rtk) {
        if (rtk) {
            return AiriaDroneStatus.getDroneStatus().rtkOneLat;
        }
        return (AiriaDroneStatus.getDroneStatus().latitude);
    }

    protected double lng(boolean rtk) {
        if (rtk) {
            return AiriaDroneStatus.getDroneStatus().rtkOneLon;
        }
        return (AiriaDroneStatus.getDroneStatus().longitude);
    }

    protected void checkAndSetFuncTowerInfoDetect(boolean open, boolean exitOnFail) {
        boolean openNow = peiWangNavHandler.getFuncTowerInfoDetectOpen();
        if (openNow == open) {
            return;
        }
        if (proFuncTowerInfoDetectResp(peiWangNavHandler.plNotifyFuncTowerInfoDetect(
                PlReqTowerInfoDetect.build(open ? 1 : 0, 1), mHoverSyncCmdWaitCallback), exitOnFail)) {
            peiWangNavHandler.setFuncTowerInfoDetectOpen(open);
        }
    }

    protected void checkAndSetFuncDaoXianInfoDetect(boolean open, boolean exitOnFail) {
        boolean openNow = peiWangNavHandler.getFuncDaoXianInfoDetectOpen();
        if (openNow == open) {
            return;
        }
        if (proFuncDaoXianInfoDetectResp(peiWangNavHandler.plNotifyFuncDaoXianInfoDetect(
                PlReqDaoxianInfoDetect.build(open ? 1 : 0, 1), mHoverSyncCmdWaitCallback), exitOnFail)) {
            peiWangNavHandler.setFuncDaoXianInfoDetectOpen(open);
        }
    }

    protected void checkAndSetFuncObsInfoDetect(boolean open, boolean exitOnFail) {
        boolean openNow = peiWangNavHandler.getFuncObsInfoDetectOpen();
        if (openNow == open) {
            return;
        }
        if (proFuncObsInfoDetectResp(peiWangNavHandler.plNotifyFuncObsInfoDetect(PlReqObsInfoDetect.build(open ? 1 : 0),
                mHoverSyncCmdWaitCallback), exitOnFail)) {
            peiWangNavHandler.setFuncObsInfoDetectOpen(open);
        }
    }

    protected void checkAndSetFuncPcBroadcastDetect(boolean open, boolean exitOnFail) {
        boolean openNow = peiWangNavHandler.getFuncPcBroadcastDetectOpen();
        if (openNow == open) {
            return;
        }
        if (proFuncPcBroadcastDetectResp(peiWangNavHandler.plNotifyFuncPcBroadcastDetect(PlReqPcBroadcastDetect.build(open ? 1 : 0),
                mHoverSyncCmdWaitCallback), exitOnFail)) {
            peiWangNavHandler.setFuncPcBroadcastDetectOpen(open);
        }
    }

    private boolean mSlamStopAlreadyFailed = false;

    protected void checkAndSetFuncSlamInfoDetect(boolean open, boolean exitOnFail, Integer ext_wire, Integer abort_type, Integer fly_type) {
        Log.i(TAG, stagePrefix + " checkAndSetFuncSlamInfoDetect: open= %s, exitOnFail= %s, mSlamStopAlreadyFailed= %s, fly_type = %s", open, exitOnFail, mSlamStopAlreadyFailed, fly_type);
        if (open && !PeiWangNavHandler.getInstance().isStarted()) {
            Log.i(TAG, stagePrefix + " checkAndSetFuncSlamInfoDetect: isPeiWangAiPatrolling is already false, thread is dead.");
            return;
        }
        boolean openNow = peiWangNavHandler.getFuncSlamInfoDetectOpen();
        if (openNow == open) {
            return;
        }
        if (open && fly_type == PlReqSlamInfoDetect.FLY_TYPE_NORMAL) {
            PlObsDataManager.getInstance().setStartPos(lat(), lng(), AiriaDroneStatus.getDroneStatus().relativeAlt);
        }
        if (!open && mSlamStopAlreadyFailed) {
            mSlamStopAlreadyFailed = false;
            return;
        }

        if (open) {
            peiWangNavHandler.setSlamInfoDetectEverCalled(false);
        }

        String taskName = null;
        if (open) {
            TowerPointData tmpNavTpd = currentLineTowerTaskData.getTmpNavTpd();
            String lineName = tmpNavTpd.getLineName();
            String towerName = tmpNavTpd.getChannelTowerName();
            taskName = String.format("%s_%s", lineName, towerName);
            Log.i(TAG, stagePrefix + " checkAndSetFuncSlamInfoDetect taskName: %s", taskName);
        }
        PlReqSlamInfoDetect plReqSlamInfoDetect = open ? PlReqSlamInfoDetect.buildOpenInfo(taskName, fly_type, PlReqSlamInfoDetect.FAKE_SLAM_FALSE) : PlReqSlamInfoDetect.buildCloseInfo(abort_type);
        if (proFuncSlamInfoDetectResp(peiWangNavHandler.plNotifyFuncSlamInfoDetect(plReqSlamInfoDetect, mHoverSyncCmdWaitCallback), exitOnFail, open)) {
            if (open) {
                peiWangNavHandler.setSlamInfoDetectEverCalled(true);
            }
            peiWangNavHandler.setFuncSlamInfoDetectOpen(open);
        }
    }

    protected void sendExtractDaoxian() {
        PlReqExtractDaoxian item = new PlReqExtractDaoxian();
        TowerPointData tmpNavTpd = currentLineTowerTaskData.getTmpNavTpd();
        String lineName = tmpNavTpd.getLineName();
        String towerName = tmpNavTpd.getChannelTowerName();
        if (towerName == null) {
            LineTowerTaskData.setChannelName(currentLineTowerTaskData.getPreTowerPointData(), tmpNavTpd);
            towerName = tmpNavTpd.getChannelTowerName();
        }
        String taskName = String.format("%s_%s", lineName, towerName);
        Log.i(TAG, stagePrefix + " sendExtractDaoxian taskName: %s", taskName);
        item.setLine_name(taskName);
        String content = JSON.toJSONString(item);
        PlManager.getInstance().send(AiriaCMDType.CMD_705.CMDType, content.getBytes(Charsets.UTF_8), plError -> {
            Log.i(TAG, stagePrefix + " sendExtractDaoxian: %s", plError.toString());
            return null;
        }, s -> {
            Log.i(TAG, stagePrefix + " sendExtractDaoxian: %s", s);
            return null;
        });
    }

    protected boolean proFuncTowerInfoDetectResp(String respContent, boolean exitOnFail) {
        if (PeiWangNavHandler.IGNORE_PL_RESP || AiriaDroneController.INSTANCE.isInSimulation()) {
            return true;
        }
        String error = PlBaseResp.parseRespError(AiriaCMDType.CMD_100.CMDDescription, respContent);
        if (error != null) {
            onError(error, exitOnFail);
            return false;
        }
        return true;
    }

    protected boolean proFuncObsInfoDetectResp(String respContent, boolean exitOnFail) {
        if (PeiWangNavHandler.IGNORE_PL_RESP || AiriaDroneController.INSTANCE.isInSimulation()) {
            return true;
        }
        String error = PlBaseResp.parseRespError(AiriaCMDType.CMD_103.CMDDescription, respContent);
        if (error != null) {
            onError(error, exitOnFail);
            return false;
        }
        return true;
    }

    protected boolean proFuncPcBroadcastDetectResp(String respContent, boolean exitOnFail) {
        if (PeiWangNavHandler.IGNORE_PL_RESP || AiriaDroneController.INSTANCE.isInSimulation()) {
            return true;
        }
        String error = PlBaseResp.parseRespError(AiriaCMDType.CMD_800.CMDDescription, respContent);
        if (error != null) {
            onError(error, exitOnFail);
            return false;
        }
        return true;
    }

    protected boolean proFuncSlamInfoDetectResp(String respContent, boolean exitOnFail, boolean open) {
        if (PeiWangNavHandler.IGNORE_PL_RESP ||
                AiriaDroneController.INSTANCE.isInSimulation()) {
            return true;
        }
        String error = PlRespSlamInfoDetect.parseRespError(respContent);
        if (error != null) {
            if (!open && exitOnFail) {
                mSlamStopAlreadyFailed = true;
            }
            /*onError(error, exitOnFail);*/
            return false;
        }
        return true;
    }

    protected boolean proFuncDaoXianInfoDetectResp(String respContent, boolean exitOnFail) {
        if (PeiWangNavHandler.IGNORE_PL_RESP || AiriaDroneController.INSTANCE.isInSimulation()) {
            return true;
        }
        String error = PlBaseResp.parseRespError(AiriaCMDType.CMD_104.CMDDescription, respContent);
        if (error != null) {
            onError(error, exitOnFail);
            return false;
        }
        return true;
    }

    protected boolean proPlResp(String respContent, boolean daoxianModeling, boolean start) {
        if (PeiWangNavHandler.IGNORE_PL_RESP || AiriaDroneController.INSTANCE.isInSimulation()) {
            return true;
        }
        if (respContent == null) {
            onError("指令异常：超时未得到盒子响应");
            return false;
        }
        if ("".equals(respContent)) {
            onError("指令异常：发送失败");
            return false;
        }
        PlBaseResp plResp = JSON.parseObject(respContent, PlBaseResp.class);

        if (plResp == null || plResp.getRet() == null) {
            onError("指令异常：建模失败，指令响应数据异常\n" + respContent);
            return false;
        }
        if (plResp.ok()) {
            return true;
        } else {
            if (daoxianModeling) {
                Integer ret = plResp.getRet();
                if (ret == 1) {
                    onError("指令异常：建模失败，未检测到导线");
                } else if (ret == 2) {
                    onError("指令异常：建模失败，匹配失败");
                } else if (ret == 3) {
                    onError("指令异常：建模失败，缺少图像");
                } else {
                    onError("指令异常：建模失败，请尝试重新建模");
                }
            } else {
                Integer ret = plResp.getRet();
                if (ret == 2) {
                    if (start) {
                        onError("指令异常：不处于等待指令状态，无法正常开始，请重试");
                    } else {
                        onError("指令异常：处于等待指令状态，无法正常结束，请重试");
                    }
                } else {
                    onError("指令异常：建模失败，请尝试重新建模");
                }
            }
            return false;
        }
    }

    protected boolean hasDevices() throws InterruptedException {
        if (tmpResultList == null || tmpResultList.isEmpty()) {
            return false;
        }
        boolean findTowerDevices = false;
        int count = 2;
        int SheBeiCount = 0;
        while (count-- > 0) {
            List<Result> currentTmpResultList = new ArrayList<>(tmpResultList);
            for (int i = 0; i < currentTmpResultList.size(); i++) {
                Result cacheResult = currentTmpResultList.get(i);
                if (cacheResult != null && ResultConvertUtil.isTowerDeviceButNotBianYaQi(cacheResult)
                        && isTowerDeviceStrongValid(cacheResult)) {
                    Log.i(TAG, getCurrentStagePrefix() + "hasSheBei true");
                    SheBeiCount++;
                }
            }
            sleep(200, getCurrentStagePrefix() + "检测是否有柱上设备");
        }
        if (SheBeiCount >= 1) {
            findTowerDevices = true;
        }
        return findTowerDevices;
    }

    protected boolean isTowerDeviceStrongValid(Result cacheResult) {
        return cacheResult != null && Math.max(cacheResult.getWidth(), cacheResult.getHeight()) >= 55
                && Math.min(cacheResult.getWidth(), cacheResult.getHeight()) > 25;
    }

    protected boolean zhixianTowerByView(@NonNull Result towerHeadResult) {
        return (towerHeadResult.getWidth() / towerHeadResult.getHeight()) > 2.4f;
    }

    protected boolean lastTower(TowerAttrBean towerAttrBean) {
        boolean lastTower = towerAttrBean != null
                && ((currentLineTowerTaskData.isTowerNoOrderIncreasing() && towerAttrBean.isLastTower())
                || (!currentLineTowerTaskData.isTowerNoOrderIncreasing() && towerAttrBean.isFirstTower()));
        Log.i(TAG, getCurrentStagePrefix() + " lastTower " + lastTower);
        return lastTower;
    }

    /**
     * 判断是否是最后一个或者第一个塔
     *
     * @param towerType 1 first 2 last
     * @return
     */
    protected boolean firstOrLastTower(int towerType) {
        boolean isLastTower = false;
        boolean isFirstTower = false;
        if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy() != null) {
            int[] attribute_types = PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().attribute_types;
            // 0:默认，1：起始塔，2：终端塔，3：支出塔，4：交跨塔，5：台区塔
            if (attribute_types != null && attribute_types.length > 0) {
                for (int i = 0; i < attribute_types.length; i++) {
                    if (attribute_types[i] == 2) {
                        isLastTower = true;
                    }
                    if (attribute_types[i] == 1) {
                        isFirstTower = true;
                    }
                }
            }
        }
        boolean lastTower = (currentLineTowerTaskData.isTowerNoOrderIncreasing() && isLastTower)
                || (!currentLineTowerTaskData.isTowerNoOrderIncreasing() && isFirstTower);
        boolean firstTower = (currentLineTowerTaskData.isTowerNoOrderIncreasing() && isFirstTower)
                || (!currentLineTowerTaskData.isTowerNoOrderIncreasing() && isLastTower);
        Log.i(TAG, getCurrentStagePrefix() + " lastTower " + lastTower + " firstTower " + firstTower);
        if (towerType == 1) {
            return firstTower;
        } else if (towerType == 2) {
            return lastTower;
        }
        return false;
    }

    protected boolean zhixianTower() {
        if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy() != null) {
            int towerType = PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().towerType;
            // 1 直线 2 耐张 3 转角
            return towerType == 1;
        }
        return false;
    }

    /**
     * 是否是转角塔
     * 下基塔方向与上基塔反方向角度差大于10°为转角塔
     *
     * @return
     */
    protected boolean isCornerTower() {
        boolean isCornerTower = false;
        if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy() != null) {
            int towerType = PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().towerType;
            // 1 直线 2 耐张 3 转角
            isCornerTower = towerType == 2;
        }
        if (isCornerTower) {
            fixedNextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
            double preTowerDirectionAngle = currentLineTowerTaskData.getPreTowerDirectionAngle();
            double preAntiAngle = preTowerDirectionAngle >= 0 ? preTowerDirectionAngle - 180
                    : preTowerDirectionAngle + 180;
            Log.i(TAG, stagePrefix + " 上基塔反方向:" + preAntiAngle + ";下基塔方向:" + fixedNextTowerDirectionAngle);
            if (Math.abs(
                    getFixedIncludedAngle(preAntiAngle) - getFixedIncludedAngle(fixedNextTowerDirectionAngle)) < 10) {
                isCornerTower = false;
            }
        }
        return isCornerTower;
    }

    LocationCoordinate2D locationNextTowerLineStart;
    double lastBestAngle = -2;

    /**
     * 通过识别连接塔头走向下一基塔的单根导线的方向识别来判定下一塔导线方向
     *
     * @param detectResults       识别结果
     * @param width               屏幕宽度
     * @param height              屏幕高度
     * @param locationOfTowerTop  塔顶的坐标位置
     * @param isCheckLinePosition 是否校验导线相对于塔头的水平位置，俯视角度无需检测因为左右两侧导线方向平行；在塔头后上方时检测需要校验防止只获取一侧导线导致方向偏差
     * @return
     * @throws InterruptedException
     */
    protected boolean fixNextTowerLineDirection(List<Result> detectResults, int width, int height,
                                                LocationCoordinate2D locationOfTowerTop, boolean isCheckLinePosition) throws InterruptedException {
        if (firstFixNextTowerLineStartTime == 0) {
            locationNextTowerLineStart = new LocationCoordinate2D(AiriaDroneStatus.getDroneStatus().latitude,
                    AiriaDroneStatus.getDroneStatus().longitude);
            fixedNextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
            double angleDiff = getFixedIncludedAngle(
                    fixedNextTowerDirectionAngle - AiriaDroneStatus.getDroneStatus().aircraftYaw);
            if (Math.abs(angleDiff) > 3) {
                rotateAircraftHead(fixedNextTowerDirectionAngle, 30_000L + System.currentTimeMillis());
            }
            hover();
            firstFixNextTowerLineStartTime = System.currentTimeMillis();
            peiWangNavSetting.setDetectFlag(0x100);
            lastBestAngle = -2;
            return false;
        }
        if (detectResults != null) {
            Result upDaoXianResult = null;
            Result towerHeadResult = null;
            for (Result result : detectResults) {
                if (result == null)
                    continue;
                if (result.getLabel() == 6 && Math.min(result.getWidth(), result.getHeight()) > 80) {
                    if (towerHeadResult == null) {
                        towerHeadResult = result;
                    } else if (result.getTargetRectCenterDistanceToViewCenter(width, height) < towerHeadResult
                            .getTargetRectCenterDistanceToViewCenter(width, height)) {
                        towerHeadResult = result;
                    }
                }
            }
            double daoxianANgle = 90;
            if (towerHeadResult != null) {
                for (Result result : detectResults) {
                    if (result == null)
                        continue;
                    if (result.getLabel() == 60 && Math.min(result.getWidth(), result.getHeight()) > 60) {
                        double tmpdaoxianANgle = Math.toDegrees(
                                Math.atan2(towerHeadResult.getCenterY() - result.getCenterY(),
                                        result.getCenterX() - towerHeadResult.getCenterX()));
                        if (Math.abs(tmpdaoxianANgle - 90) > 45) {
                            continue;
                        }
                        if (upDaoXianResult == null) {
                            upDaoXianResult = result;
                            daoxianANgle = tmpdaoxianANgle;
                        } else if (Math.abs(result.getCenterX() - width / 2f) < Math
                                .abs(upDaoXianResult.getCenterX() - width / 2f)) {
                            upDaoXianResult = result;
                            daoxianANgle = tmpdaoxianANgle;
                        }
                    }
                }
            }
            boolean isOk = false;
            Log.i(TAG, stagePrefix + "识别到上基塔的导线框" + upDaoXianResult + " 参考塔头框为：" + towerHeadResult + " 目标计算方向角为"
                    + daoxianANgle + " 粗略的下一基导线方向" + fixedNextTowerDirectionAngle);
            if (towerHeadResult == null) {
                if (System.currentTimeMillis() - firstFixNextTowerLineStartTime > 3_000) {
                    Log.i(TAG, stagePrefix + "3秒内未确定下基塔的导线方向，放弃,使用估算方向=" + fixedNextTowerDirectionAngle);
                    peiWangNavSetting.setDetectFlag(0);
                    AiriaFlightController.setSpeedLevel(peiWangNavSetting.getKp());
                    moveTargetPointByVelocity(locationNextTowerLineStart.getLatitude(),
                            locationNextTowerLineStart.getLongitude(), -90, false, false);
                    peiWangNavSetting.setCurrentTongDaoLine(
                            new TongDaoLine(locationOfTowerTop.getLatitude(), locationOfTowerTop.getLongitude(),
                                    fixedNextTowerDirectionAngle, 4, false));
                    return true;
                }
                return false;
            }
            List<Result> keyPointResults = new ArrayList<>();
            for (int i = 0; i < detectResults.size(); i++) {
                Result result = detectResults.get(i);
                if (result == null || !result.iskeyPoint || result.getSlopeDegree() == null
                        || result.slopArrow == null) {
                    continue;
                }
                if (/*
                 * && upDaoXianResult.x1 <= Math.min(result.x1, result.x2) &&
                 * Math.max(result.x1, result.x2) <= upDaoXianResult.x2 && upDaoXianResult.y1 <=
                 * Math.min(result.y1, result.y2) && Math.max(result.y1, result.y2) <=
                 * upDaoXianResult.y2)
                 */
                        Math.abs(daoxianANgle - result.slopeDegree) <= 30) {
                    if (isCheckLinePosition) {
                        if (result.slopArrow.startX >= towerHeadResult.x1
                                && result.slopArrow.startX <= towerHeadResult.x2
                                && result.getCenterY() < towerHeadResult.y2 * 0.45f) {
                            keyPointResults.add(result);
                        }
                    } else {
                        if (result.getCenterY() < height * 0.45f) {
                            keyPointResults.add(result);

                        }
                    }
                }
            }
            Log.i(TAG, stagePrefix + "导线过滤后可用角度=" + GsonUtil.getJsonString(keyPointResults));
            if (keyPointResults.size() >= 2) {
                boolean hasLeftWire = false;
                boolean hasRightWire = false;
                List<Result> leftWireResults = new ArrayList<>();
                List<Result> rightWireResults = new ArrayList<>();
                if (isCheckLinePosition) {
                    for (Result result : keyPointResults) {
                        if (result.slopArrow != null) {
                            if (result.slopArrow.endX >= result.slopArrow.startX) {
                                leftWireResults.add(result);
                                hasLeftWire = true;
                            } else {
                                rightWireResults.add(result);
                                hasRightWire = true;
                            }
                        }
                    }
                    Log.i(TAG, stagePrefix + "导线分布：左侧导线=" + hasLeftWire + ", 右侧导线=" + hasRightWire);
                    Log.i(TAG, stagePrefix + "左侧导线个数=" + leftWireResults.size() + "；可用角度="
                            + GsonUtil.getJsonString(leftWireResults));
                    Log.i(TAG, stagePrefix + "右侧导线个数=" + rightWireResults.size() + "；可用角度="
                            + GsonUtil.getJsonString(rightWireResults));
                    // 转角塔存在下基塔方向偏移的情况（即飞机不在导线中心的正后方导致两侧导线没有分布在画面两侧偏向一边），所以需要特殊处理
                    if (isCornerTower()) {
                        boolean isDaoXianLeftScreen = true;
                        boolean isDaoXianRightScreen = true;
                        for (Result result : keyPointResults) {
                            if (result.slopArrow != null) {
                                if (result.slopArrow.startX < width / 2f) {
                                    isDaoXianRightScreen = false;
                                } else {
                                    isDaoXianLeftScreen = false;
                                }
                            }
                        }
                        if (isDaoXianRightScreen || isDaoXianLeftScreen) {
                            Log.i(TAG, stagePrefix + "导线分布：画面左侧导线=" + isDaoXianLeftScreen + ", 画面右侧导线="
                                    + isDaoXianRightScreen);
                            if (!hasLeftWire && hasRightWire && !rightWireResults.isEmpty()) {
                                rightWireResults.sort(Comparator.comparingDouble(r -> r.slopArrow.startX));
                                leftWireResults.add(rightWireResults.remove(0));
                                hasLeftWire = true;
                                Log.i(TAG, stagePrefix + "将右侧导线列表最左侧的导线添加至左侧列表");
                            } else if (!hasRightWire && hasLeftWire && !leftWireResults.isEmpty()) {
                                leftWireResults
                                        .sort((r1, r2) -> Double.compare(r2.slopArrow.startX, r1.slopArrow.startX));
                                rightWireResults.add(leftWireResults.remove(0));
                                hasRightWire = true;
                                Log.i(TAG, stagePrefix + "将左侧导线列表最右侧的导线添加至右侧列表");
                            }
                        }
                    }
                } else {
                    hasLeftWire = true;
                    hasRightWire = true;
                }
                if (!hasLeftWire || !hasRightWire) {
                    Log.i(TAG, stagePrefix + "导线分布不满足要求：左侧导线=" + hasLeftWire + ", 右侧导线=" + hasRightWire);
                } else {
                    if (isCheckLinePosition) {
                        double leftBestAngle = -2;
                        double rightBestAngle = -2;
                        // 左侧导线计算平均值
                        // 对leftWireResults按slopeDegree排序
                        leftWireResults.sort(Comparator.comparingDouble(r -> r.slopeDegree));
                        if (leftWireResults.size() == 1) {
                            leftWireResults.add(leftWireResults.get(0));
                        }
                        // 创建分组列表
                        List<List<Result>> leftGroups = new ArrayList<>();
                        List<Result> currentLeftGroup = new ArrayList<>();
                        currentLeftGroup.add(leftWireResults.get(0));

                        // 分组逻辑：slopeDegree相差在2度以内的分为一组
                        for (int i = 1; i < leftWireResults.size(); i++) {
                            Result prev = leftWireResults.get(i - 1);
                            Result curr = leftWireResults.get(i);
                            if (Math.abs(curr.slopeDegree - prev.slopeDegree) <= 3.5) {
                                currentLeftGroup.add(curr);
                            } else {
                                leftGroups.add(currentLeftGroup);
                                currentLeftGroup = new ArrayList<>();
                                currentLeftGroup.add(curr);
                            }
                        }
                        leftGroups.add(currentLeftGroup); // 添加最后一个组
                        // 过滤掉元素少于2的组，并计算平均值
                        List<Double> averageAngles = new ArrayList<>();
                        for (List<Result> group : leftGroups) {
                            if (group.size() >= 2) {
                                double sum = 0;
                                for (Result result : group) {
                                    sum += result.slopeDegree;
                                }
                                averageAngles.add(sum / group.size());
                            }
                        }

                        // 如果有有效分组，使用第一个组的平均值
                        if (!averageAngles.isEmpty()) {
                            for (Double averageAngle : averageAngles) {
                                Log.i(TAG, stagePrefix + "左侧导线过滤后可用角度=" + averageAngle);
                                if (Math.abs(averageAngle - 90) < Math.abs(leftBestAngle - 90)) {
                                    leftBestAngle = averageAngle;
                                }
                            }
                        } else {
                            Log.e(TAG, stagePrefix + "左侧未发现平行导线，无法计算有效平均值");
                            if (leftWireResults.size() == 2) {
                                leftBestAngle = (leftWireResults.get(0).slopeDegree
                                        + leftWireResults.get(1).slopeDegree) / 2;
                                Log.e(TAG, stagePrefix + "左侧未发现平行导线，只有两个导线的情况下，使用两个导线的平均值");
                            }
                        }

                        // 右侧导线计算平均值
                        // 对rightWireResults按slopeDegree排序
                        rightWireResults.sort(Comparator.comparingDouble(r -> r.slopeDegree));
                        if (rightWireResults.size() == 1) {
                            rightWireResults.add(rightWireResults.get(0));
                        }
                        // 创建分组列表
                        List<List<Result>> rightGroups = new ArrayList<>();
                        List<Result> currentRightGroup = new ArrayList<>();
                        currentRightGroup.add(rightWireResults.get(0));

                        // 分组逻辑：slopeDegree相差在2度以内的分为一组
                        for (int i = 1; i < rightWireResults.size(); i++) {
                            Result prev = rightWireResults.get(i - 1);
                            Result curr = rightWireResults.get(i);
                            if (Math.abs(curr.slopeDegree - prev.slopeDegree) <= 3.5) {
                                currentRightGroup.add(curr);
                            } else {
                                rightGroups.add(currentRightGroup);
                                currentRightGroup = new ArrayList<>();
                                currentRightGroup.add(curr);
                            }
                        }
                        rightGroups.add(currentRightGroup); // 添加最后一个组
                        // 过滤掉元素少于2的组，并计算平均值
                        List<Double> rightAverageAngles = new ArrayList<>();
                        for (List<Result> group : rightGroups) {
                            if (group.size() >= 2) {
                                double sum = 0;
                                for (Result result : group) {
                                    sum += result.slopeDegree;
                                }
                                rightAverageAngles.add(sum / group.size());
                            }
                        }

                        // 如果有有效分组，使用第一个组的平均值
                        if (!rightAverageAngles.isEmpty()) {
                            for (Double averageAngle : rightAverageAngles) {
                                Log.i(TAG, stagePrefix + "右侧导线过滤后可用角度=" + averageAngle);
                                if (Math.abs(averageAngle - 90) < Math.abs(rightBestAngle - 90)) {
                                    rightBestAngle = averageAngle;
                                }
                            }
                        } else {
                            Log.e(TAG, stagePrefix + "右侧未发现平行导线，无法计算有效平均值");
                            if (rightWireResults.size() == 2) {
                                rightBestAngle = (rightWireResults.get(0).slopeDegree
                                        + rightWireResults.get(1).slopeDegree) / 2;
                                Log.e(TAG, stagePrefix + "右侧未发现平行导线，只有两个导线的情况下，使用两个导线的平均值");
                            }
                        }

                        // 最终左右侧角度计算平均值得出最终角度
                        if (rightBestAngle > -1 && leftBestAngle > -1) {
                            double currentBestAngle = (leftBestAngle + rightBestAngle) / 2;
                            Log.i(TAG, stagePrefix + "导线过滤后选择的左角度=" + leftBestAngle + "导线过滤后选择的右角度=" + rightBestAngle
                                    + "导线过滤后选择的角度=" + currentBestAngle);
                            if (lastBestAngle > -1) {
                                double bestAngle = (currentBestAngle + lastBestAngle) / 2;
                                fixedNextTowerDirectionAngle = getDirectionFromSlopAngle(bestAngle);
                                Log.i(TAG, stagePrefix + "导线过滤后选择的平均角度=" + bestAngle + "下一基塔精确方向"
                                        + fixedNextTowerDirectionAngle);
                                isOk = true;
                            } else {
                                lastBestAngle = currentBestAngle;
                            }
                        } else {
                            Log.i(TAG, stagePrefix + "导线二次过滤后无可用角度");
                        }
                    } else {
                        // 对keyPointResults按slopeDegree排序
                        keyPointResults.sort(Comparator.comparingDouble(r -> r.slopeDegree));

                        // 创建分组列表
                        List<List<Result>> groups = new ArrayList<>();
                        List<Result> currentGroup = new ArrayList<>();
                        currentGroup.add(keyPointResults.get(0));

                        // 分组逻辑：slopeDegree相差在2度以内的分为一组
                        for (int i = 1; i < keyPointResults.size(); i++) {
                            Result prev = keyPointResults.get(i - 1);
                            Result curr = keyPointResults.get(i);
                            if (Math.abs(curr.slopeDegree - prev.slopeDegree) <= 3.5) {
                                currentGroup.add(curr);
                            } else {
                                groups.add(currentGroup);
                                currentGroup = new ArrayList<>();
                                currentGroup.add(curr);
                            }
                        }
                        groups.add(currentGroup); // 添加最后一个组
                        // 过滤掉元素少于2的组，并计算平均值
                        List<Double> averageAngles = new ArrayList<>();
                        for (List<Result> group : groups) {
                            if (group.size() >= 2) {
                                double sum = 0;
                                for (Result result : group) {
                                    sum += result.slopeDegree;
                                }
                                averageAngles.add(sum / group.size());
                            }
                        }
                        // 如果有有效分组，使用第一个组的平均值
                        if (!averageAngles.isEmpty()) {
                            double currentBestAngle = -2;
                            for (Double averageAngle : averageAngles) {
                                Log.i(TAG, stagePrefix + "导线过滤后可用角度=" + averageAngle);
                                if (Math.abs(averageAngle - 90) < Math.abs(currentBestAngle - 90)) {
                                    currentBestAngle = averageAngle;
                                }
                            }
                            if (currentBestAngle > -1) {
                                Log.i(TAG, stagePrefix + "导线过滤后选择的角度=" + currentBestAngle);
                                if (lastBestAngle > -1) {
                                    double bestAngle = (currentBestAngle + lastBestAngle) / 2;
                                    fixedNextTowerDirectionAngle = getDirectionFromSlopAngle(bestAngle);
                                    Log.i(TAG, stagePrefix + "导线过滤后选择的平均角度=" + bestAngle + "下一基塔精确方向"
                                            + fixedNextTowerDirectionAngle);
                                    isOk = true;
                                } else {
                                    lastBestAngle = currentBestAngle;
                                }
                            } else {
                                Log.i(TAG, stagePrefix + "导线二次过滤后无可用角度");
                            }
                        } else {
                            Log.e(TAG, stagePrefix + "未发现平行导线，无法计算有效平均值");
                        }
                    }
                }
            } else {
                Log.i(TAG, stagePrefix + "未筛选出出线的导线，无可用角度");
            }

            if (isOk) {
                currentLineTowerTaskData.setNextTowerDirectionAngle(fixedNextTowerDirectionAngle);
                peiWangNavSetting.setDetectFlag(0);
                peiWangNavSetting.setCurrentTongDaoLine(
                        new TongDaoLine(locationOfTowerTop.getLatitude(), locationOfTowerTop.getLongitude(),
                                fixedNextTowerDirectionAngle, 2, true));
                AiriaFlightController.setSpeedLevel(peiWangNavSetting.getKp());
                moveTargetPointByVelocity(locationNextTowerLineStart.getLatitude(),
                        locationNextTowerLineStart.getLongitude(), -90, false, false);
                rotateAircraftHead(fixedNextTowerDirectionAngle, 30_000L + System.currentTimeMillis());
                return true;
            }

            if (System.currentTimeMillis() - firstFixNextTowerLineStartTime > 3_000) {
                Log.i(TAG, stagePrefix + "3秒内未确定下基塔的导线方向，放弃,使用估算方向=" + fixedNextTowerDirectionAngle);
                peiWangNavSetting.setDetectFlag(0);
                AiriaFlightController.setSpeedLevel(peiWangNavSetting.getKp());
                moveTargetPointByVelocity(locationNextTowerLineStart.getLatitude(),
                        locationNextTowerLineStart.getLongitude(), -90, false, false);
                peiWangNavSetting.setCurrentTongDaoLine(
                        new TongDaoLine(locationOfTowerTop.getLatitude(), locationOfTowerTop.getLongitude(),
                                fixedNextTowerDirectionAngle, 4, false));
                return true;
            }
        }
        return false;
    }

    protected boolean isTowerDeviceWeakValid(Result cacheResult) {
        return cacheResult != null && Math.min(cacheResult.getWidth(), cacheResult.getHeight()) >= 12;
    }

    protected void proNextTowerInfo() {
        String towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
        PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerName(towerName);

        TowerPointData tmpPreTowerPointData = currentLineTowerTaskData.getTmpNavTpd().getClone();

        //将人工选定的线路前进方向角置位重新赋值,该值只有在首塔时才会>-199,非首塔都是-200
        peiWangNavSetting.setDirectionFromFirstTowerToNext(-200);

        if (currentLineTowerTaskData
                .getCurrentTowerIndex() == currentLineTowerTaskData.getParamLineTowerDataList().size() - 1) {
            Log.i(TAG, stagePrefix + " 准备返航");
            /*
             * KuaiXunNavHandler.getInstance().callForAttention(MaicroVoice.
             * task_finish_wp_go_home);
             * goHome();
             */
        } else {
            // 预写下一基塔的数据
            List<PeiWangLineAndTowerPatch> peiWangLineAndTowerPatchList = currentLineTowerTaskData
                    .getPeiWangLineAndTowerPatchList();
            if (peiWangLineAndTowerPatchList.size() > 1) {
                for (int i = 0; i < peiWangLineAndTowerPatchList.size(); i++) {
                    PeiWangLineAndTowerPatch patch = peiWangLineAndTowerPatchList.get(i);
                    if (!patch.enable) {
                        Log.w(TAG, "计算下一基塔的名称，舍弃了" + patch.lineName);
                        continue;
                    }
                    if (!peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
                        int step = patch.increaseTowerNo ? 1 : -1;
                        long currentTowerNumber = LineTowerTaskData.getCurrentTowerStepNumber(patch.towerName);
                        currentTowerNumber = currentTowerNumber == -99 ? -99 : currentTowerNumber + step;
                        patch.towerName = LineTowerTaskData.getTpdTowerName(patch.towerName,
                                currentTowerNumber);
                    }
                }
                PeiwangTaskManager.saveLinePatch(peiWangLineAndTowerPatchList);
            }
            currentLineTowerTaskData.setTmpNavTpd(new TowerPointData());
            currentLineTowerTaskData.getTmpNavTpd().setLineName(currentLineTowerTaskData.getLineName());
            if (!peiWangNavSetting.isSideSlam()) {
                if (currentLineTowerTaskData.getPreTowerPointData() != null) {
                    LineTowerTaskData.setChannelName(currentLineTowerTaskData.getPreTowerPointData(), currentLineTowerTaskData.getTmpNavTpd());
                } else {
                    LineTowerTaskData.setChannelName(tmpPreTowerPointData, currentLineTowerTaskData.getTmpNavTpd());
                }
            }
            if (currentLineTowerTaskData.isWayPointFlyToTower()) {
                currentLineTowerTaskData
                        .setCurrentTowerIndex(currentLineTowerTaskData.getCurrentTowerIndex() + 1);
                currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getParamLineTowerDataList()
                        .get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerName());
                currentLineTowerTaskData.getTmpNavTpd()
                        .setTowerName(currentLineTowerTaskData.getParamLineTowerDataList()
                                .get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerName());
            } else {
                if (peiWangLineAndTowerPatchList.size() > 1) {
                    currentLineTowerTaskData.getTmpNavTpd()
                            .setLineName(peiWangLineAndTowerPatchList.get(0).lineName);
                    currentLineTowerTaskData.getTmpNavTpd()
                            .setTowerName(peiWangLineAndTowerPatchList.get(0).towerName);
                } else {
                    if (peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
                        currentLineTowerTaskData.getTmpNavTpd().setTowerName(towerName);
                    } else {
                        LineTowerTaskData.setNextTowerName(towerName, currentLineTowerTaskData);
                    }
                    /**
                     * 离线任务如果只保存了一个回路 那么更新回路的线路名字以及杆塔名字
                     */
                    if (!currentLineTowerTaskData.isOnLineTask()) {
                        List<PeiWangLineAndTowerPatch> list = PeiwangTaskManager.getSaveLinePatch();
                        if (!list.isEmpty()) {
                            list.get(0).towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
                            list.get(0).lineName = currentLineTowerTaskData.getTmpNavTpd().getLineName();
                            PeiwangTaskManager.saveLinePatch(list);
                        }
                    }
                }
                currentLineTowerTaskData.setTower_no(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
            }
            currentLineTowerTaskData.getTmpNavTpd()
                    .setName(currentLineTowerTaskData.getTmpNavTpd().getLineName() + App.APPEND_STR
                            + currentLineTowerTaskData.getTmpNavTpd().getTowerName());
        }
        currentLineTowerTaskData.setUpdateNextTower(true);
    }

    protected final static int TOWER_TOP_CENTER_INDEX = 0;
    protected final static int TOWER_TOP_RIGHT_INDEX = 1;
    protected final static int TOWER_TOP_FRONT_INDEX = 2;
    protected final static int TOWER_TOP_LEFT_INDEX = 3;
    protected final static int TOWER_TOP_BACK_INDEX = 4;
    protected final static int TOWER_CHANNEL_NEXT_INDEX = 5;
    protected final static int TOWER_CHANNEL_SLAM_START_INDEX = 6;

    protected static class CandidatePointInfo {
        protected LocationCoordinate3D pos;
        protected int index;
        protected double targetYaw;
        protected float gimbalPitch;
        protected String devicePartName;
        protected int poiLabel;

        public static CandidatePointInfo build(LocationCoordinate3D pos, int index, double targetYaw, float gimbalPitch, String devicePartName, int poiLabel) {
            CandidatePointInfo info = new CandidatePointInfo();
            info.pos = pos;
            info.index = index;
            info.targetYaw = targetYaw;
            info.gimbalPitch = gimbalPitch;
            info.devicePartName = devicePartName;
            info.poiLabel = poiLabel;
            return info;
        }

        public void updatePos(LocationCoordinate3D pos) {
            this.pos = pos;
        }

        public boolean needRectify() {
            return (poiLabel > -1);
        }

        public boolean needShoot() {
            return !TextUtils.isEmpty(devicePartName);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            CandidatePointInfo that = (CandidatePointInfo) o;
            return index == that.index;
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(index);
        }
    }

    protected List<Integer> checkPathSafetyByHRef(List<LocationCoordinate3D> endPos) {
        double[] refArray = getHRefArray(endPos);
        if (refArray == null) {
            return Collections.nCopies(endPos.size(), -1);
        }
        return checkPathSafety(endPos, refArray, 3.0);
    }

    /**
     * 路径安全检查失败时弹出 WARNING 等级通知，默认动作"跳过拍摄"。
     *
     * @param pointName 点位名称，如"左前侧"、"塔头"
     */
    protected void notifyPathSafetyFail(String pointName) {
        notifyPathSafetyFail(pointName, "跳过拍摄");
    }

    /**
     * 路径安全检查失败时弹出 WARNING 等级通知。
     *
     * @param pointName 点位名称
     * @param action    失败后动作描述，如"跳过拍摄"、"跳过调整位置"
     */
    protected void notifyPathSafetyFail(String pointName, String action) {
        ToastUtils.addWarningMsg(pointName + "点位不安全，" + action);
    }

    protected List<Integer> checkPathSafetyByVRef(List<LocationCoordinate3D> endPos) {
        // 临时用href，大小圆半径一致
        double[] refArray = getHRefArray(endPos);
        if (refArray == null) {
            return Collections.nCopies(endPos.size(), -1);
        }
        return checkPathSafety(endPos, refArray, 1.0);
    }

    private double[] getHRefArray(List<LocationCoordinate3D> posList) {
        Double uavAbsAltD = alt();
        if (uavAbsAltD == null) {
            Log.w(TAG, stagePrefix + " 海拔高度未确定，无法进行路径安全检查");
            return null;
        }
        double[] towerPosInfo = peiWangNavHandler.getTowerPosInfo();
        if (Math.abs(towerPosInfo[0]) > 180.0 || Math.abs(towerPosInfo[1]) > 180.0) {
            Log.w(TAG, stagePrefix + " 杆塔位置无效，无法进行路径安全检查");
            return null;
        }
        double towerLat = towerPosInfo[0];
        double towerLng = towerPosInfo[1];

        double uavLat = lat();
        double uavLng = lng();
        double uavAbsAlt = uavAbsAltD;

        double[] refArray = new double[posList.size() * 6];
        int idx = 0;

        double startLat = uavLat;
        double startLng = uavLng;
        for (LocationCoordinate3D targetPos : posList) {
            double targetLat = targetPos.getLatitude();
            double targetLng = targetPos.getLongitude();
            double targetAbsAlt = targetPos.getAltitude();

            double angleFromCrt2Target;
            if (Math.abs(targetAbsAlt - uavAbsAlt) > 0.8) {
                angleFromCrt2Target = WayPointKit.getA(towerLat, towerLng, targetLat, targetLng);
            } else {
                angleFromCrt2Target = WayPointKit.getA(startLat, startLng, targetLat, targetLng);
            }
            LocationCoordinate2D refPointRight = getTargetPoint(targetLat, targetLng, 1.0, getFixedIncludedAngle(angleFromCrt2Target + 90));
            LocationCoordinate2D refPointLeft = getTargetPoint(targetLat, targetLng, 1.0, getFixedIncludedAngle(angleFromCrt2Target - 90));
            refArray[idx++] = refPointRight.getLatitude();
            refArray[idx++] = refPointRight.getLongitude();
            refArray[idx++] = targetAbsAlt;
            refArray[idx++] = refPointLeft.getLatitude();
            refArray[idx++] = refPointLeft.getLongitude();
            refArray[idx++] = targetAbsAlt;

            startLat = targetLat;
            startLng = targetLng;
        }
        return refArray;
    }

    private double[] getVRefArray(List<LocationCoordinate3D> posList, boolean towerOnRightFromSightLine) {
        Double uavAbsAltD = alt();
        if (uavAbsAltD == null) {
            Log.w(TAG, stagePrefix + " 海拔高度未确定，无法进行路径安全检查");
            return null;
        }
        double uavAbsAlt = uavAbsAltD;

        double[] refArray = new double[posList.size() * 6];
        int idx = 0;
        for (LocationCoordinate3D targetPos : posList) {
            double targetLat = targetPos.getLatitude();
            double targetLng = targetPos.getLongitude();
            if (towerOnRightFromSightLine) {
                refArray[idx++] = targetLat;
                refArray[idx++] = targetLng;
                refArray[idx++] = uavAbsAlt + 1.0;
                refArray[idx++] = targetLat;
                refArray[idx++] = targetLng;
                refArray[idx++] = uavAbsAlt - 1.0;
            } else {
                refArray[idx++] = targetLat;
                refArray[idx++] = targetLng;
                refArray[idx++] = uavAbsAlt - 1.0;
                refArray[idx++] = targetLat;
                refArray[idx++] = targetLng;
                refArray[idx++] = uavAbsAlt + 1.0;
            }
        }
        return refArray;
    }

    /**
     * 检查路径的安全性
     * 当传递参数只有一个时，表示当前位置飞向目标位置检查安全；
     * 当传递参数大于一个时，表示当前位置飞向第一个目标位置检查安全，第二个目标飞向第三个目标检查安全性，以此类推
     *
     * @param endPos 目标位置列表
     * @return 返回长度与 endPos 相同的列表，list.get(i) 表示段 i (points[i] -> points[i+1]) 的安全性:
     * 0:安全, 1:不安全, -1:不确定
     */
    private List<Integer> checkPathSafety(List<LocationCoordinate3D> endPos, double[] refArray, double radiusMax) {
        int segCount = endPos.size();
        if (SharedPreferencesUtil.getYanshi()) {
            Log.i(TAG, stagePrefix + " 演示模式，跳过路径安全检查");
            return Collections.nCopies(segCount, 0);
        }

        if (!peiWangNavHandler.isSlamInfoDetectEverCalled()) {
            Log.w(TAG, stagePrefix + " 未调用过SLAM接口，跳过路径安全检查，返回不确定(-1)");
            return Collections.nCopies(segCount, -1);
        }

        Double uavAbsAltD = alt();
        if (uavAbsAltD == null) {
            Log.w(TAG, stagePrefix + " 海拔高度未确定，无法进行路径安全检查");
            return Collections.nCopies(segCount, -1);
        }
        double uavLat = lat();
        double uavLng = lng();
        double uavAbsAlt = uavAbsAltD;
        List<LocationCoordinate3D> points = new ArrayList<>();
        points.add(new LocationCoordinate3D(uavLat, uavLng, uavAbsAlt));
        points.addAll(endPos);
        double[] pointArray = new double[points.size() * 3];
        for (int i = 0; i < points.size(); i++) {
            pointArray[i * 3] = points.get(i).getLatitude();
            pointArray[i * 3 + 1] = points.get(i).getLongitude();
            pointArray[i * 3 + 2] = points.get(i).getAltitude();
        }

        // 距离过近的段(水平距离<0.5m)直接视作安全，不检查
        int[] pathArray = new int[segCount * 2];
        List<Integer> nearSegs = new ArrayList<>();
        int pathIdx = 0;
        for (int i = 0; i < segCount; i++) {
            LocationCoordinate3D a = points.get(i);
            LocationCoordinate3D b = points.get(i + 1);
            double segPosDist = GpsUtils.distance(a.getLatitude(), a.getLongitude(),
                    b.getLatitude(), b.getLongitude());
            double segAltDist = Math.abs(a.getAltitude() - b.getAltitude());
            if (segPosDist < 0.5 && segAltDist < 0.5) {
                Log.i(TAG, stagePrefix + " 段 " + i + " 距离过近(" + segPosDist + "m)，跳过检查，视做安全");
                nearSegs.add(i);
                continue;
            }
            pathArray[pathIdx * 2] = i;
            pathArray[pathIdx * 2 + 1] = i + 1;
            pathIdx++;
        }

        // 所有段都过近，无需调用检查，直接全部安全
        if (pathIdx == 0) {
            return new ArrayList<>(Collections.nCopies(segCount, 0));
        }

        int[] trimmedPathArray = Arrays.copyOf(pathArray, pathIdx * 2);
        PlReqPathSafety plReqPathSafety = PlReqPathSafety.build(pointArray, trimmedPathArray,
                1.0, radiusMax,
                2.0, -0.8,
                refArray);
        String respContent = peiWangNavHandler.plNotifyCheckPathSafety(plReqPathSafety, mHoverSyncCmdWaitCallback);

        Log.i(TAG, stagePrefix + " 路径安全检查响应: " + respContent);

        if (respContent != null) {
            try {
                PlRespPathSafety plRespPathSafety = JSON.parseObject(respContent, PlRespPathSafety.class);
                if (plRespPathSafety != null) {
                    return pathCanPass(plRespPathSafety.parsePath(), segCount);
                }
            } catch (Exception e) {
                Log.e(TAG, stagePrefix + " 解析路径安全检查响应异常: " + e.getLocalizedMessage());
            }
        }

        // 解析失败: 默认不确定(-1)，但过近段未参与检查，仍保持安全(0)
        List<Integer> result = new ArrayList<>(Collections.nCopies(segCount, -1));
        for (Integer s : nearSegs) {
            result.set(s, 0);
        }
        return result;
    }

    /**
     * 检查各路径段是否可以通过
     *
     * @param invalidPathArray 不可通过的段索引列表(成对存放点索引)
     * @param segCount        路径段总数(等于 endPos.size())
     * @return 长度等于 segCount 的列表，每项为 0(安全) / 1(不安全)
     */
    private List<Integer> pathCanPass(int[] invalidPathArray, int segCount) {
        List<Integer> result = new ArrayList<>(Collections.nCopies(segCount, 0));
        if (invalidPathArray == null) {
            return result;
        }
        int pathSize = invalidPathArray.length / 2;
        for (int i = 0; i < pathSize; i++) {
            int crtStartPathIndex = invalidPathArray[i * 2];
            int crtEndPathIndex = invalidPathArray[i * 2 + 1];
            Log.i(TAG, stagePrefix + " pathCanPass: %s, %s", crtStartPathIndex, crtEndPathIndex);
            for (int seg = 0; seg < segCount; seg++) {
                if ((crtStartPathIndex == seg && crtEndPathIndex == seg + 1) ||
                        (crtStartPathIndex == seg + 1 && crtEndPathIndex == seg)) {
                    result.set(seg, 1);
                    break;
                }
            }
        }
        return result;
    }

    /**
     * 检查并设置SLAM开始点位置
     */
    protected CandidatePointInfo checkAndSetSlamStartPoint(LocationCoordinate3D towerTopCenterPos) throws InterruptedException {
        LocationCoordinate3D slamStartPointPos = getTargetPoint(towerTopCenterPos.getLatitude(), towerTopCenterPos.getLongitude(),
                PeiWangNavHandler.SLAM_START_H_OFFSET_DIS2_TOWER_TOP, getFixedIncludedAngle(nextTowerDirectionAngle + 180), towerTopCenterPos.getAltitude());
        CandidatePointInfo slamStartPointInfo = CandidatePointInfo.build(slamStartPointPos, 0,
                nextTowerDirectionAngle, -15.0F, null, -1);

        Log.i(TAG, stagePrefix + " 准备设置SLAM开始点，开始路径安全检查");

        List<Integer> canPassList = checkPathSafetyByHRef(Collections.singletonList(slamStartPointPos));

        if (!canPassList.contains(1)) {
            Log.i(TAG, stagePrefix + " SLAM开始点路径安全检查通过，使用原始位置");
        } else {
            Log.w(TAG, stagePrefix + " SLAM开始点路径安全检查不通过，尝试降级方案");

            LocationCoordinate3D nextChannelPointPos = getTargetPoint(towerTopCenterPos.getLatitude(), towerTopCenterPos.getLongitude(),
                    PeiWangNavHandler.SHOOT_H_OFFSET_DIS2_TOWER_TOP, getFixedIncludedAngle(nextTowerDirectionAngle + 180), towerTopCenterPos.getAltitude());

            List<Integer> nextChannelCanPassList = checkPathSafetyByHRef(Collections.singletonList(nextChannelPointPos));

            if (!nextChannelCanPassList.contains(1)) {
                Log.i(TAG, stagePrefix + " SLAM开始点降级到通道点位位置");
                slamStartPointInfo.updatePos(nextChannelPointPos);
            } else {
                Log.w(TAG, stagePrefix + " 通道点位也不安全，SLAM开始点降级到塔顶位置");
                slamStartPointInfo.updatePos(towerTopCenterPos);
            }
        }

        return slamStartPointInfo;
    }

    protected boolean isTaHaoPaiShot = false;

    /**
     * 变焦拍塔号牌
     * 1.云台-65度，对着杆底纠偏
     * 2.放大到5倍，放大杆子宽到0.3占比
     * 3.发现塔号牌，纠偏放大塔号牌
     * 4.拍照
     * 5.恢复5倍焦距,向上两次转云台,再寻找塔号牌
     * 6.没有发现塔号牌,提示手动补拍
     */
    protected boolean shootTowerNo5() throws InterruptedException {
        if (isTaHaoPaiShot) {
            Log.i(TAG, stagePrefix + "塔号牌已拍,无需重复拍");
            return true;
        }
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍塔号牌");
        Log.i(TAG, stagePrefix + "¥¥¥开始");
        long startTime = System.currentTimeMillis();
        boolean isShoot = false;
        AiriaCamera.rotateGimbalSync(-67f, null, false, 1f);
        sleep(300, stagePrefix + "转完云台后等待画面同步");
        //先对杆子底部纠偏到屏幕中间
        moveGanziBottomCenter();

//        //拍塔号牌设置成4k拍照,规避卡屏问题
//        AiriaCamera.Companion.setPhotoSizeSync(ComponentIndexType.LEFT_OR_MAIN,
//                PhotoSize.SIZE_DEFAULT);

        // 切换成变焦相机
        AiriaCamera.setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.ZOOM_CAMERA);
        AiriaCamera.Companion.setFocalLengthByMultipleSync(5.0);
        AiriaCamera.Companion.setFocusModeSync(CameraFocusMode.AFC);
        sleep(100, stagePrefix + "被中断");
        // 纠偏杆子，使杆子水平居中，杆子底部接近屏幕底部
        // 一直纠偏杆子底部，直到找到塔号牌，或者到达放大限度（杆子宽度比例达到阈值）
        if (rectifyGanziBottomTillFindTowerNo(true)) {
            Log.i(TAG, stagePrefix + "纠偏杆子后，发现塔号牌");
        }
        int foundTimes = 0;
        do {
            if (foundTimes > 0) {
                //首次不调云台
                //云台向上打两次10度,找塔号牌  (多个塔号牌的情况,存在连着和分开的情况)
                Log.i(TAG, stagePrefix + "向上转云台 foundTimes :" + foundTimes);
                AiriaCamera.Companion.setFocalLengthByMultipleSync(5.0);
                String result = AiriaCamera.rotateGimbalSync(10f, 0f, true);
                sleep(1000, stagePrefix + "被中断-1");
                if (result != null) {
                    Log.i(TAG, stagePrefix + "向上转云台失败 :" + result);
                    sleep(800, stagePrefix + "被中断0");
                    AiriaCamera.resetCameraSync();
                    sleep(1000, stagePrefix + "被中断1");
                    AiriaCamera.Companion.initAICameraParam();
                    continue;
                }
            }

            if (scaleTowerNo4Shoot2(width, height)) {
                PointSimpleData pointSimpleData =
                        getCurrentPointSimpleData("塔号牌", true, null);
                if (AiriaAircraft.isMavic3_Enterprice() && AiriaCamera.getZoomRatio() < 7) {
                    Log.i(TAG, getCurrentStagePrefix() + "御3行业版，广角镜头焦段无需对焦");
                } else {
                    Log.i(TAG, stagePrefix + "--开始对焦");
                    AiriaCamera.focusTargetSync(0.5, 0.5);
                    Log.i(TAG, stagePrefix + "--对焦完成");
                }
                // 等待聚焦反应到画面上
                sleep(800, stagePrefix + "被中断2");
                String result = AiriaCamera.shootPhotoSyncBetter();
                if (result != null) {
                    PeiWangNavHandler.getInstance().callForAlert(
                            MaicroVoice.ai_shoot_fail,
                            MaicroVoice.ai_shoot_fail.description
                    );
                    onError(result);
                    return false;
                }


                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                refreshCurrentCount();
                Log.i(
                        TAG,
                        stagePrefix + "shoot tower no, suc, time: " + (System.currentTimeMillis() - startTime)
                );
                isShoot = true;
                isTaHaoPaiShot = true;

            }

            //改为只拍一次最下面的塔号牌，因为中段的塔号牌目前误识别率太高
            foundTimes++;
        } while (foundTimes < 1);


        if (isShoot && AiriaCamera.Companion.getZoomRatio() > 7 && AiriaAircraft.isMavic3_Enterprice()) {
            sleep(1000, stagePrefix + "被中断3");
            AiriaCamera.Companion.resetCameraSync();
            sleep(1000, stagePrefix + "被中断4");
        }
        // 恢复成广角
        AiriaCamera.Companion.initAICameraParam();
        Log.i(TAG, stagePrefix + "¥¥¥结束");
        return isShoot;
    }

    //对杆塔纠偏，水平到中间，底部到屏幕底部0.8
    protected void moveGanziBottomCenter() throws InterruptedException {
        long lostGanziTime = -1;
        long deadlineInMs = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadlineInMs) {
            sleep(100, stagePrefix + "被中断");
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result ganziResult = null;
            int findTowerNoCount = -1;
            List<Result> currentTmpResultList = new ArrayList<>(tmpResultList);
            for (int i = 0; i < currentTmpResultList.size(); i++) {
                Result cacheResult = currentTmpResultList.get(i);
                if (cacheResult == null) continue;
                if (cacheResult.label == 14 || cacheResult.label == 15) {
                    if (cacheResult.getWidth() / width > 0.9) {
                        continue;
                    }
                    if (ganziResult == null) {
                        ganziResult = cacheResult;
                    } else if (ganziOneBetterThanTwo(cacheResult, ganziResult)) {
                        ganziResult = cacheResult;
                    }
                } else if (cacheResult.label == 5) {
                    if (findTowerNoCount == -1) {
                        findTowerNoCount = 0;
                    }
                }
            }

            if (ganziResult != null) {
                Float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
                Double ganziAlignBottomRatio = 0.50;
                Double preferGanziBottom = height * ganziAlignBottomRatio;

                Float angleDist = (ganziResult.getCenterX() - width / 2f);
                Double centerOffsetY = preferGanziBottom - ganziResult.y2;
                if (Math.abs(centerOffsetY) > (height * 0.01)) {
                    angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                    angleToCenterY *= focalLengthKp;
                }
                if (Math.abs(angleDist) > 15) {
                    angleToCenterX = (float) (angleDist / width * yawAngleW);
                    angleToCenterX *= focalLengthKp;
                }
                if (angleToCenterY != null) {
                    // 变焦大倍数后，偏移量很小，所以容忍度要降低
                    AiriaCamera.rotateGimbalSync(angleToCenterY, null, true);
                }

                if (angleToCenterX != null) {
                    double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw + angleToCenterX;
                    rotateAircraftHead(targetYaw, 10_000L + System.currentTimeMillis(), 1f);
                }
                break;
            } else {
                long crtTime = System.currentTimeMillis();
                if (lostGanziTime == -1L) {
                    lostGanziTime = crtTime;
                } else if (crtTime - lostGanziTime > 2000L) {
                    Log.i(TAG, "correct ganzi, lost target, ignore");
                    ToastUtils.setResultToToast("未识别到杆塔");
                    break;
                }
            }
        }

    }

    protected boolean ganziOneBetterThanTwo(Result one, Result two) {
        return (Math.abs(one.getCenterX() - width / 2F) < Math.abs(two.getCenterX() - width / 2F));
    }

    protected int shootTowerNoNeed2AdjustPos = 0;
    protected double averageAngle;
    // 判断是否是较粗的杆子
    protected double ganziAverageRatio = -1;

    /**
     * 纠偏杆子，使杆子水平居中，杆子底部接近屏幕底部
     */

    protected boolean rectifyGanziBottomTillFindTowerNo(boolean firstRectify) throws InterruptedException {
        ganziAverageRatio = -1.0;
        boolean towerNoFound = false;
        double maxWidthRatio2FindTowerNo = 0.3; // 节约时间，放大到0.3就可以， //0.78
        long lostGanziTime = -1L;
        long deadlineInMs = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadlineInMs) {
            sleep(100, stagePrefix + "被中断");
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result ganziResult = null;
            int findTowerNoCount = -1;

            List<Result> currentTmpResultList = new ArrayList<>(tmpResultList);
            for (int i = 0; i < currentTmpResultList.size(); i++) {
                Result cacheResult = currentTmpResultList.get(i);
                if (cacheResult == null) continue;
                if (cacheResult.label == 14 || cacheResult.label == 15) {
                    if (cacheResult.getWidth() / width > 0.9) {
                        continue;
                    }
                    if (ganziResult == null) {
                        ganziResult = cacheResult;
                    } else if (ganziOneBetterThanTwo(cacheResult, ganziResult)) {
                        ganziResult = cacheResult;
                    }
                } else if (cacheResult.label == 5) {
                    if (findTowerNoCount == -1) {
                        findTowerNoCount = 0;
                    }
                }
            }
            if (ganziResult != null) {
                float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
                double crtGanziRatio =
                        ganziResult.getWidth() / width * focalLengthKp;
                if (ganziAverageRatio == -1.0) {
                    ganziAverageRatio = crtGanziRatio;
                } else {
                    ganziAverageRatio = (ganziAverageRatio + crtGanziRatio) / 2.0;
                }
                lostGanziTime = -1;
                double widthRatio = (ganziResult.getWidth() / width);
                double ganziAlignBottomRatio = 0.80;
                double preferGanziBottom = height * ganziAlignBottomRatio;
                // 确保放大后，杆子底部仍然在屏幕内
//                val zoomInRatio: Double = ((1 - 0.05) / ganziAlignBottomRatio) - 1
                double zoomInRatio = Math.max(0.6, 0.3 / widthRatio); //0.1875放大倍数太小，影响效率 bydml20240904
                if (widthRatio < maxWidthRatio2FindTowerNo) {
                    AiriaCamera.Companion.zoomInPreciselySync(zoomInRatio);
                }
                Log.i(
                        TAG,
                        String.format(
                                "shoot tower no, zoom to find it, crt ganzi ratio: %s, zoom in: %s",
                                widthRatio,
                                zoomInRatio
                        )
                );
                float angleDist = (ganziResult.getCenterX() - width / 2f);
                double centerOffsetY = preferGanziBottom - ganziResult.y2;
                if (Math.abs(centerOffsetY) > (height * 0.01)) {
                    angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                    angleToCenterY *= focalLengthKp;
                    if (Math.abs(angleToCenterY) < 1) {
                        angleToCenterY = null;
                    }
                }
                if (Math.abs(angleDist) > 15) {
                    angleToCenterX = (float) (angleDist / width * yawAngleW);
                    angleToCenterX *= focalLengthKp;
                    if (Math.abs(angleToCenterX) < 1) {
                        angleToCenterX = null;
                    }
                }
                if (angleToCenterY != null || angleToCenterX != null) {
                    // 变焦大倍数后，偏移量很小，所以容忍度要降低
                    AiriaCamera.rotateGimbalSync(angleToCenterY, angleToCenterX, true, 1.5f);
                }

                /*if (angleToCenterX != null) {
                    double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw + angleToCenterX * focalLengthKp;
                    rotateAircraftHead(targetYaw, 10_000L + System.currentTimeMillis());
                }*/
                // 发现towerNo，多次确认避免偶然识别
                averageAngle = 0.0;
                shootTowerNoNeed2AdjustPos = 0;
                boolean suitRatio2FindTowerNo = (widthRatio > 0.08);
                boolean towerNoRecognized = (findTowerNoCount == 0);
                if (suitRatio2FindTowerNo && towerNoRecognized) {
                    for (int i = 0; i < 3; i++) {
                        sleep(100, stagePrefix + "被中断");
                        Result tempGanziResult = null;
                        Result tempTowerNoResult = null;
                        List<Result> currentTmpResultList2 = new ArrayList<>(currentTmpResultList);
                        for (int j = 0; j < currentTmpResultList2.size(); j++) {
                            Result item = currentTmpResultList2.get(j);
                            if (item != null) {
                                if (item.label == 5) {
                                    if (tempTowerNoResult == null || item.notOnEdgeAndCloserToBottomThan(
                                            tempTowerNoResult,
                                            width
                                    )
                                    ) {
                                        tempTowerNoResult = item;
                                    }
                                } else if (item.label == 14 || item.label == 15) {
                                    if (tempGanziResult == null || item.notOnEdgeAndCloserToBottomThan(
                                            tempGanziResult,
                                            width
                                    )
                                    ) {
                                        tempGanziResult = item;
                                    }
                                }
                                if (tempGanziResult != null && tempTowerNoResult != null) {
                                    findTowerNoCount++;
                                    towerNoCenterHorizontalInGanzi(
                                            tempTowerNoResult,
                                            tempGanziResult,
                                            firstRectify
                                    );
                                    break;
                                }
                            }
                        }
                    }
                    if (findTowerNoCount > 1) {
                        towerNoFound = true;
                        averageAngle /= findTowerNoCount;
                        Log.i(
                                TAG,
                                String.format(
                                        "shoot tower no, angle: %s, need2Adjust: %s, ganziRatio: %s",
                                        averageAngle,
                                        shootTowerNoNeed2AdjustPos,
                                        ganziAverageRatio
                                )
                        );
                        break;
                    }
                }
                if (towerNoFound) {
                    Log.i(TAG, "shoot tower no, zoom to find it, found");
                    break;
                } else {
                    Log.i(
                            TAG,
                            "shoot tower no, zoom to find it, found accidentally, ignore: " + findTowerNoCount
                    );
                }

                if (!towerNoRecognized && widthRatio > (ganziLarger() ? 0.32 : 0.28) && (AiriaCamera.Companion.getFocalLength() / 24f > 6)) {
                    ToastUtils.setResultToToast("未发现塔号牌");
                    Log.i(
                            TAG,
                            "shoot tower no, not found tower no from start till limit ratio, give up: " + widthRatio
                    );
                    break;
                }
                if (towerNoRecognized && widthRatio > maxWidthRatio2FindTowerNo) {
                    Log.i(TAG, "shoot tower no, reach max ganzi ratio, giveup: " + widthRatio);
                    break;
                }
            } else {
                long crtTime = System.currentTimeMillis();
                if (lostGanziTime == -1L) {
                    lostGanziTime = crtTime;
                } else if (crtTime - lostGanziTime > 2000L) {
                    Log.i(TAG, "shoot tower no, lost target, ignore");
                    ToastUtils.setResultToToast("未发现杆塔和塔号牌");
                    break;
                }
            }
        }
        return towerNoFound;
    }

    private void towerNoCenterHorizontalInGanzi(Result towerNoResult, Result ganziResult, boolean firstRectify) {
        float ratio = (Math.abs(towerNoResult.getCenterX() - ganziResult.getCenterX()) / ganziResult.getWidth());
        // 第二次调整放松判断
        double ratioTolerance = (firstRectify ? 0.07 : 0.15);
        boolean towerNoCenterInGanzi = (ratio < ratioTolerance);
        if (towerNoCenterInGanzi) {
            shootTowerNoNeed2AdjustPos--;
        } else {
            shootTowerNoNeed2AdjustPos++;
        }


        // 是否是较粗的杆子
        double tempRatio = 0.4F;
        /*if (ganziLarger()) {
            tempRatio = 0.28F;
        }*/

        float diffX;
        // 如果塔号牌特别偏
        float towerNoInGanziRatio = towerNoResult.getWidth() / ganziResult.getWidth();
        if (!towerNoCenterInGanzi && towerNoInGanziRatio < tempRatio && !ganziLarger()) {
            float commonTowerNoSize = ganziResult.getWidth() * 0.55F;
            if (towerNoResult.getCenterX() > ganziResult.getCenterX()) {
                diffX = towerNoResult.getCenterX() + commonTowerNoSize / 2.0F - ganziResult.getCenterX();
            } else {
                diffX = towerNoResult.getCenterX() - commonTowerNoSize / 2.0F - ganziResult.getCenterX();
            }
        } else {
            diffX = towerNoResult.getCenterX() - ganziResult.getCenterX();
        }
        float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
        double angle = diffX / width * yawAngleW * focalLengthKp;
        averageAngle += angle;
        Log.i(TAG, String.format("shoot tower no, angle: %s, towerNoCenterHorizontalInGanzi: %s, towerNoInGanziRatio: %s", angle, ratio, towerNoInGanziRatio));
    }

    private boolean ganziLarger() {
        return (ganziAverageRatio > 0.036);
    }

    /**
     * 放大塔号牌到合适大小preferTargetRatio
     * 调整塔号牌比例
     * 放大过程中识别到塔号牌2次，认为找到塔号牌
     */
    protected boolean scaleTowerNo4Shoot2(int width, int height) throws InterruptedException {
        // 变焦最大变动范围，防止抖动过大丢失目标
        float maxZoomDiffRatio = 0.2f;
        float maxZoomDiff =
                Math.min(width * maxZoomDiffRatio, height * maxZoomDiffRatio);
        float preferTargetRatio = 0.15f;
        long lostStartTime = System.currentTimeMillis();
        long deadlineInMs = System.currentTimeMillis() + 5000L;
        int foundTowerNoTimes = 0;
        boolean isFoundTowerNo = false;
        while (System.currentTimeMillis() < deadlineInMs) {
            if (AiriaCamera.Companion.getZoomRatio() > 15) {
                sleep(300, stagePrefix + "被中断");  //大变焦倍数,对焦慢
            } else {
                sleep(100, stagePrefix + "被中断");
            }
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result sheBeiResult = null;
            sheBeiResult = getCenterBottomResult(tmpResultList, 5);
            long crtTime = System.currentTimeMillis();
            if (sheBeiResult != null) {
                foundTowerNoTimes++;
                lostStartTime = crtTime;
                Log.i(TAG, stagePrefix + "shoot tower no, found tower no, " + sheBeiResult);
                Float maxScale = Math.max(sheBeiResult.getWidth() / width, sheBeiResult.getHeight() / height);
                Boolean targetRatioReached = maxScale > preferTargetRatio;
                if (targetRatioReached) {
                    Log.i(TAG, stagePrefix + "shoot tower no, scale for shoot, ratio reached: " + maxScale);
                    // 等待画面和识别框一致，进行最后一次纠偏
                    sleep(200, stagePrefix + "被中断");
                }
                Float targetSize = Math.max(sheBeiResult.getWidth(), sheBeiResult.getHeight());
                double k = maxZoomDiff / targetSize;
                if (AiriaCamera.Companion.getZoomRatio() < 22) {
                    AiriaCamera.Companion.zoomInPreciselySync(Math.max(k, 1.0));
                    Log.i(
                            TAG,
                            String.format(
                                    "shoot tower no, scale for shoot, crt ratio: %s, zoom in: %s",
                                    maxScale,
                                    k
                            )
                    );
                } else {
                    Log.i(
                            TAG,
                            String.format(
                                    "shoot tower no, scale for too larege, crt ratio: %s",
                                    AiriaCamera.Companion.getZoomRatio()
                            )
                    );
                }
                Float centerOffsetY = height / 2f - sheBeiResult.getCenterY();
                Float angleDist = sheBeiResult.getCenterX() - width / 2f;
                Float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
                if (Math.abs(centerOffsetY) > 15) {
                    angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                    angleToCenterY *= focalLengthKp;
                    if (Math.abs(angleToCenterY) < 0.7) {
                        angleToCenterY = null;
                    }
                }
                if (Math.abs(angleDist) > 15) {
                    angleToCenterX = (float) (angleDist / width * yawAngleW);
                    angleToCenterX *= focalLengthKp;
                    if (Math.abs(angleToCenterX) < 0.7) {
                        angleToCenterX = null;
                    }
                }
                if (angleToCenterY != null || angleToCenterX != null) {
                    // 变焦大倍数后，偏移量很小，所以容忍度要降低
                    AiriaCamera.rotateGimbalSync(angleToCenterY, angleToCenterX, true, 0.7f);
                }
                if (targetRatioReached || AiriaCamera.Companion.getZoomRatio() >= 22) {
                    return true;
                }

            } else {
                // 超过 x ms未识别到目标
                if (crtTime - lostStartTime > 2000L) {
                    Log.i(TAG, stagePrefix + "寻找塔号牌超时=" + foundTowerNoTimes);
                    //出现过三次塔号牌，认为找到，直接拍照
                    if (foundTowerNoTimes >= 2) {
                        return true;
                    } else {
                        return false;
                    }
                }
            }
        }
        if (foundTowerNoTimes >= 2) {
            return true;
        }
        return false;
    }

    public void checkAndUavToTarget(double targetLat, double targetLng, double targetRelAlt, double targetYaw, double targetPitch) throws InterruptedException {
        needDrawAiResult = false;
        boolean gimbalPitchNear = Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < 1;
        double distance = GpsUtils.distance(lat(true), lng(true), targetLat, targetLng);
        boolean disNear = distance < 0.5;

        Log.i(TAG, stagePrefix + " ===== 移动和拍摄前检查 =====");
        Log.i(TAG, stagePrefix + " 目标位置: lat=" + targetLat + ", lng=" + targetLng);
        Log.i(TAG, stagePrefix + " 当前位置: lat=" + lat(true) + ", lng=" + lng(true));
        Log.i(TAG, stagePrefix + " 距离目标: " + distance + " 米");
        Log.i(TAG, stagePrefix + " disNear: " + disNear + " (阈值0.5米)");
        Log.i(TAG, stagePrefix + " 当前云台: " + AiriaDroneStatus.getDroneStatus().gimbalPitch + ", 目标云台: " + targetPitch);
        Log.i(TAG, stagePrefix + " gimbalPitchNear: " + gimbalPitchNear + " (阈值1度)");
        if (!gimbalPitchNear && !disNear) {
            Log.i(TAG, stagePrefix + " >>> 执行：同时移动位置和云台");
            uavAttitudeTo(targetLat, targetLng, targetRelAlt, targetYaw, new GimbalPitchAdjustCooperateCallback((float) targetPitch));
        } else {
            if (!disNear) {
                Log.i(TAG, stagePrefix + " >>> 执行：仅移动位置");
                uavAttitudeTo(targetLat, targetLng, targetRelAlt, targetYaw);
            } else {
                Log.i(TAG, stagePrefix + " >>> 跳过：位置已接近");
            }

            if (!gimbalPitchNear) {
                Log.i(TAG, stagePrefix + " >>> 执行：仅移动云台");
                if (AiriaAircraft.isMavic3_Enterprice()) {
                    AiriaCamera.rotateGimbalSync((float) targetPitch, 0.0F, false);
                } else {
                    AiriaCamera.rotateGimbalSync((float) targetPitch, 0.0F, false);
                }
            } else {
                Log.i(TAG, stagePrefix + " >>> 跳过：云台已接近");
            }
        }
    }
}
