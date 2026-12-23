package com.fczw.aipatrol.autopilot.shudian.kuaixun.stage;

import androidx.annotation.NonNull;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.Node;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualSectionLockData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetDirectionData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetPathData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetPointData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetRectData;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunNavHandler;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.KuaiXunTaskManager;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.TongDaoRecordData;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunNavSetting;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.KuaiXunTowerHeadAndSideLocation;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.RectifyType;
import com.fczw.aipatrol.autopilot.shudian.kuaixun.data.TargetType;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.AIPhotoRecorder;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.FlyErrorNotifier;
import com.fczw.aipatrol.wp.FlyTask;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;

import org.opensextant.geodesy.Angle;
import org.opensextant.geodesy.Geodetic2DArc;
import org.opensextant.geodesy.Geodetic2DPoint;
import org.opensextant.geodesy.Latitude;
import org.opensextant.geodesy.Longitude;

import java.util.ArrayList;
import java.util.List;

import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.common.LocationCoordinate3D;
import dji.v5.common.utils.GpsUtils;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

/**
 * 导航控制基类
 */
public abstract class KuaiXunBaseNavStage extends Node<KuaiXunBaseNavStage> {
    //后退拍塔全貌距离
    public static final double DISTANCE_BACK_PANORAMA = -30;
    protected KuaiXunNavHandler kuaiXunNavHandler;
    private int[] needed_labels;
    protected double kp;
    private long timeOnEnter;
    protected String TAG = "Patrol@KuaiXun@stage@" + getClass().getSimpleName();
    protected String stagePrefix;
    protected int width = AiProvider.getINSTANCE().getBitmapWH().width;
    protected int height = AiProvider.getINSTANCE().getBitmapWH().height;
    protected double yawAngleW = 74.1;
    protected double pitchAngleW = 56.7;
    protected LineTowerTaskData currentLineTowerTaskData;

    protected ManualTargetPathData manualTargetPathData = ManualTargetPathData.buildEmpty();
    protected ManualSectionLockData manualSectionLockData = ManualSectionLockData.buildEmpty();
    protected ManualTargetPointData manualTargetPointData = ManualTargetPointData.buildEmpty();
    protected ManualTargetRectData manualTargetRectData = ManualTargetRectData.buildEmpty();
    protected ManualTargetDirectionData manualTargetDirectionData = null;
    protected KuaiXunNavSetting kuaiXunNavSetting;

    /**
     * 当前阶段需要的辅助手段类型
     */
    protected ManualHelpType manualHelpType = ManualHelpType.NONE;


    public int[] getNeeded_labels() {
        return needed_labels;
    }

    public boolean needArrow() {
        return false;
    }

    public String getCurrentStagePrefix() {
        return stagePrefix != null ? stagePrefix : stageDescription();
    }

    public KuaiXunBaseNavStage(int[] needed_labels, KuaiXunNavSetting kuaiXunNavSetting) {
        this.needed_labels = needed_labels;
        this.kuaiXunNavHandler = KuaiXunNavHandler.getInstance();
        this.kuaiXunNavSetting = kuaiXunNavSetting;
        this.kp = kuaiXunNavSetting.getKp();
    }

    public void enter() throws InterruptedException {
        try {
            AiriaFlightController.refreshStickControlMode();

            stagePrefix = getCurrentStagePrefix();
            kuaiXunNavHandler.handleStageEnter();
            ToastUtils.setResultToToast("进入了" + stageDescription());
            Log.i(TAG, "进入了" + stageDescription());
            checkParams();
            timeOnEnter = System.currentTimeMillis();
            kuaiXunNavHandler.setActiveStage(this);
            makeAiDetectReady();
            kuaiXunNavHandler.handleManualHelpTypeSet(getManualType());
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
                kuaiXunNavHandler.done();
            }
        } catch (Exception e) {
            throw new InterruptedException(e.getMessage());
        }
    }

    public void hover() {
        AiriaFlightController.hoverAircraft();
    }

    public void setControlSpeed(double speedRight,
                                double speedForward,
                                double speedYawCounterClockWise,
                                double speedUpward) {
        Log.i(TAG, getCurrentStagePrefix() + " set speed r=" + speedRight + " f=" + speedForward + " y=" + speedYawCounterClockWise + ",u=" + speedUpward);
        AiriaFlightController.setControlDataOfDistance(speedRight, speedForward,
                speedYawCounterClockWise, speedUpward);
    }

    public double getFixedIncludedAngle(double angle) {
        if (angle > 180) {
            return (float) (angle - 360);
        } else if (angle < -180) {
            return (float) (angle + 360);
        }
        return angle;
    }

    /**
     * 反角度
     *
     * @param angle
     * @return
     */
    public double getAntiAngle(double angle) {
        return getFixedIncludedAngle(angle + 180);
    }

    /**
     * 根据角度获取塔朝向
     *
     * @param directionAnge
     * @return
     */
    public String getSideTag(double directionAnge) {
        if (-45 <= directionAnge && directionAnge <= 45) {
            return "N";
        } else if (45.0 <= directionAnge && directionAnge <= 135.0) {
            return "E";
        } else if (-135 <= directionAnge && directionAnge <= -45) {
            return "W";
        } else {
            return "S";
        }
    }

    /**
     * 获取塔拍摄位置的点位和朝向塔的角度以及塔前后测的导线角度
     *
     * @param forwardAngle
     * @param backwardAngle
     * @param directionAngle       目标点位相对于塔顶点位的航向角，与拍照航向角为反角度
     * @param locationCoordinate2D 目标点位经纬度
     * @return
     */
    public KuaiXunTowerHeadAndSideLocation getTowerHeadAndSideLocation(double forwardAngle, double backwardAngle, double directionAngle, LocationCoordinate2D locationCoordinate2D) {
        return new KuaiXunTowerHeadAndSideLocation(forwardAngle, backwardAngle, getAntiAngle(directionAngle), locationCoordinate2D);
    }


    public void checkSpeedControl() throws InterruptedException {
        try {
            String error = AiriaFlightController.startSpeedController();
            if (error != null) {
                onError("无法使用速度控制," + error);
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    /**
     * 粗略的前后移动同步控制方法
     *
     * @param startLat
     * @param startLon
     * @param diffDistanceInM
     * @param toleranceInM
     * @param deadlineInMs
     */
    public void moveForwardByVelocity(double startLat, double startLon, double diffDistanceInM,
                                      double toleranceInM, long deadlineInMs) throws InterruptedException {
        try {
            checkSpeedControl();
            kuaiXunNavHandler.handleClearTrackingView();
            while (System.currentTimeMillis() < deadlineInMs) {
                double distanceError = Math.abs(diffDistanceInM) - GpsUtils.distance(startLat, startLon,
                        AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
                if (Math.abs(distanceError) < toleranceInM) {
                    hover();
                    break;
                } else {
                    setControlSpeed(
                            0.0,
                            diffDistanceInM > 0 ? distanceError : -distanceError,
                            0, 0.0);
                }
                Thread.sleep(200);
            }
            double distanceError = Math.abs(diffDistanceInM) - GpsUtils.distance(startLat, startLon,
                    AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
            if (Math.abs(distanceError) > toleranceInM + 1.8) {
                throw new InterruptedException("水平调整异常");
            }
        } catch (InterruptedException e) {
            throw e;
        }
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
                                        long deadlineInMs, boolean isFlyTower) throws InterruptedException {
        double moveDistance = GpsUtils.distance3D(
                new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().latitude,
                        AiriaDroneStatus.getDroneStatus().longitude, AiriaDroneStatus.getDroneStatus().relativeAlt),
                new LocationCoordinate3D(targetLat, targetLon, targetRelativeAlt));
        Log.i(TAG, stagePrefix + " moveToTargetPointByWp moveDistance：" + moveDistance);
        try {
            String result = FlyTask.Companion.getInstance().flyToPoint(targetLat,
                    targetLon,
                    targetRelativeAlt, targetYaw, targetGimbalPitch, speedInMps,
                    Math.max(deadlineInMs < 0 ? (int) (moveDistance * 2) : (int) ((deadlineInMs - System.currentTimeMillis()) / 1000),
                            100),
                    safeRelativeALt, isHeadAlongWayLine, isGimbalAlongWayLine,
                    new FlyErrorNotifier() {
                        @Override
                        public void onError(String e) {
                            KuaiXunBaseNavStage.this.onError(e);
                        }
                    }, !isFlyTower, isFlyTower, currentLineTowerTaskData.getLineName());

            Log.i(TAG, getCurrentStagePrefix() + " 目标位置(" + targetLat + "," + targetLon + "," + targetRelativeAlt + "," + targetYaw + "),当前位置（" +
                    AiriaDroneStatus.getDroneStatus().latitude + "," + AiriaDroneStatus.getDroneStatus().longitude +
                    "," + AiriaDroneStatus.getDroneStatus().relativeAlt + "," + AiriaDroneStatus.getDroneStatus().aircraftYaw + ")");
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
     * 较精确的点位移同步控制方法
     *
     * @param speedInMps
     */
    public String goHomeByWp(double speedInMps) throws InterruptedException {
        double moveDistance = 0;
        Log.i("Patrol@KuaiXun@" + TAG, "goHomeByWp getCurrentTowerIndex:" + currentLineTowerTaskData.getCurrentTowerIndex());
        Log.i("Patrol@KuaiXun@" + TAG, "goHomeByWp getParamLineTowerDataList:" + currentLineTowerTaskData.getParamLineTowerDataList());
        if (currentLineTowerTaskData.getCurrentTowerIndex() > currentLineTowerTaskData.getNearestTowerIndex()) {
            for (int i = currentLineTowerTaskData.getCurrentTowerIndex(); i > currentLineTowerTaskData.getNearestTowerIndex(); i--) {
                moveDistance += GpsUtils.distance3D(
                        new LocationCoordinate3D(Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLat()),
                                Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLon()),
                                Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()),
                        new LocationCoordinate3D(Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i - 1).getTowerLat()),
                                Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i - 1).getTowerLon()),
                                Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i - 1).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()));
            }

        } else if (currentLineTowerTaskData.getCurrentTowerIndex() < currentLineTowerTaskData.getNearestTowerIndex()) {
            for (int i = currentLineTowerTaskData.getCurrentTowerIndex(); i < currentLineTowerTaskData.getNearestTowerIndex(); i++) {
                moveDistance += GpsUtils.distance3D(
                        new LocationCoordinate3D(Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLat()),
                                Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerLon()),
                                Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()),
                        new LocationCoordinate3D(Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i + 1).getTowerLat()),
                                Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i + 1).getTowerLon()),
                                Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(i + 1).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()));
            }
        }
        double diff = kuaiXunNavSetting.getTakeoffSafeRelativeAlt() - (Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getNearestTowerIndex()).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
        if (Math.abs(diff) > 1) {
            moveDistance += diff;
        }
        moveDistance += GpsUtils.distance3D(
                new LocationCoordinate3D(Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getNearestTowerIndex()).getTowerLat()),
                        Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getNearestTowerIndex()).getTowerLon()),
                        (double) kuaiXunNavSetting.getTakeoffSafeRelativeAlt()),
                new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().homeLocation.getLatitude(),
                        AiriaDroneStatus.getDroneStatus().homeLocation.getLatitude(),
                        (double) kuaiXunNavSetting.getTakeoffSafeRelativeAlt()));
        moveDistance += kuaiXunNavSetting.getTakeoffSafeRelativeAlt();
        Log.i(TAG, "goHomeByWp moveDistance：" + moveDistance);
        try {
            return FlyTask.Companion.getInstance().flyGoHome(currentLineTowerTaskData, kuaiXunNavSetting.getGroundAlt(), speedInMps, (int) (moveDistance * 2), kuaiXunNavSetting.getTakeoffSafeRelativeAlt(), this::onError, true, kuaiXunNavSetting.getDis2Top(), currentLineTowerTaskData.getLineName());
        } catch (
                InterruptedException e) {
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
    public String flyToTargetTowerByWp(double speedInMps, double safeRelativeALt, List<LineParamData.LineTowerData> towerList, int startIndex, int endIndex, double targetYaw, double targetGimbalPitch,
                                       boolean isHeadAlongWayLine, boolean isGimbalAlongWayLine) throws InterruptedException {
        double moveDistance = 0;
        Log.i(TAG, stagePrefix + " flyToTargetTowerByWp startIndex:" + startIndex + ";endIndex:" + endIndex);
        if (startIndex > endIndex) {
            for (int i = startIndex; i >= endIndex; i--) {
                if (i > endIndex) {
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()), Double.parseDouble(towerList.get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()),
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i - 1).getTowerLat()),
                                    Double.parseDouble(towerList.get(i - 1).getTowerLon()), Double.parseDouble(towerList.get(i - 1).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()));
                } else {
                    double diff = safeRelativeALt - (Double.parseDouble(towerList.get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
                    if (Math.abs(diff) > 1) {
                        moveDistance += Math.abs(diff);
                    }
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()), safeRelativeALt),
                            new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().longitude,
                                    AiriaDroneStatus.getDroneStatus().latitude, safeRelativeALt));
                    moveDistance += safeRelativeALt;
                }
            }
            Log.i(TAG, stagePrefix + " flyToTargetTowerByWp moveDistance：" + moveDistance);
        } else {
            for (int i = startIndex; i <= endIndex; i++) {
                if (i < endIndex) {
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()), Double.parseDouble(towerList.get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()),
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i + 1).getTowerLat()),
                                    Double.parseDouble(towerList.get(i + 1).getTowerLon()), Double.parseDouble(towerList.get(i + 1).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top()));
                } else {
                    double diff = safeRelativeALt - (Double.parseDouble(towerList.get(i).getTowerAbsolutAlt()) - kuaiXunNavSetting.getGroundAlt() + kuaiXunNavSetting.getDis2Top());
                    if (Math.abs(diff) > 1) {
                        moveDistance += Math.abs(diff);
                    }
                    moveDistance += GpsUtils.distance3D(
                            new LocationCoordinate3D(Double.parseDouble(towerList.get(i).getTowerLat()),
                                    Double.parseDouble(towerList.get(i).getTowerLon()), safeRelativeALt),
                            new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().latitude,
                                    AiriaDroneStatus.getDroneStatus().longitude, safeRelativeALt));
                    moveDistance += safeRelativeALt;
                }
            }
            Log.i(TAG, stagePrefix + " flyToTargetTowerByWp moveDistance：" + moveDistance);
        }
        try {
            return FlyTask.Companion.getInstance().flyToMultiPoint(towerList, startIndex, endIndex, kuaiXunNavSetting.getGroundAlt(), targetYaw, targetGimbalPitch, speedInMps, (int) (moveDistance * 2), safeRelativeALt, isHeadAlongWayLine, isGimbalAlongWayLine, this::onError, true, kuaiXunNavSetting.getDis2Top(), currentLineTowerTaskData.getLineName());
        } catch (
                InterruptedException e) {
            throw e;
        }

    }


    /**
     * @param speedInMps            飞行速度
     * @param safeRelativeALt       起始点的安全高度
     * @param tongDaoRecordDataList 飞行的杆塔的所在总列表
     * @return
     * @throws InterruptedException
     */
    public String tongDaoRecordInspectionByWp(double speedInMps, double safeRelativeALt, List<TongDaoRecordData> tongDaoRecordDataList) throws InterruptedException {
        double moveDistance = 0;
        for (int i = tongDaoRecordDataList.size() - 1; i >= 0; i--) {
            if (i > 0) {
                moveDistance += GpsUtils.distance3D(
                        new LocationCoordinate3D(tongDaoRecordDataList.get(i).getPointSimpleData().getLat(),
                                tongDaoRecordDataList.get(i).getPointSimpleData().getLon(), tongDaoRecordDataList.get(i).getPointSimpleData().getRelativeAlt()),
                        new LocationCoordinate3D(tongDaoRecordDataList.get(i - 1).getPointSimpleData().getLat(),
                                tongDaoRecordDataList.get(i - 1).getPointSimpleData().getLon(), tongDaoRecordDataList.get(i - 1).getPointSimpleData().getRelativeAlt()));
            } else {
                double diff = safeRelativeALt - tongDaoRecordDataList.get(i).getPointSimpleData().getRelativeAlt();
                if (Math.abs(diff) > 1) {
                    moveDistance += Math.abs(diff);
                }
                moveDistance += GpsUtils.distance3D(
                        new LocationCoordinate3D(tongDaoRecordDataList.get(i).getPointSimpleData().getLat(),
                                tongDaoRecordDataList.get(i).getPointSimpleData().getLon(), safeRelativeALt),
                        new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().latitude,
                                AiriaDroneStatus.getDroneStatus().longitude, safeRelativeALt));
                moveDistance += safeRelativeALt;
            }
        }
        Log.i(TAG, "flyToTargetTowerByWp moveDistance：" + moveDistance);
        try {
            return FlyTask.Companion.getInstance().flyTongDaoRecord(tongDaoRecordDataList, speedInMps, (int) (moveDistance * 2), safeRelativeALt, this::onError);
        } catch (
                InterruptedException e) {
            throw e;
        }

    }

    /**
     * 粗略的竖直方向移动同步控制方法
     *
     * @param diffHeightInM 飞行高度差异值
     * @param toleranceInM  目标高度与当前高度容忍值
     * @param deadlineInMs  飞行截至时间
     */
    public void moveUpByVelocity(double diffHeightInM, double toleranceInM, long deadlineInMs) throws InterruptedException {
        try {
            checkSpeedControl();
            kuaiXunNavHandler.handleClearTrackingView();
            double targetRelativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt + diffHeightInM;
            Log.i(TAG, stagePrefix + " moveUpByVelocity targetRelativeAlt start:" + targetRelativeAlt + ";diffHeightInM:" + diffHeightInM);
            while (System.currentTimeMillis() < deadlineInMs) {
                double altError = targetRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt;
                if (Math.abs(altError) < toleranceInM) {
                    hover();
                    break;
                } else {
                    setControlSpeed(0.0, 0.0, 0, altError);
                }
                sleep(200, "竖直控制等待异常");
            }
            if (Math.abs(targetRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt) > toleranceInM + 1) {
                throw new InterruptedException("竖直控制异常");
            }
            double diff = AiriaDroneStatus.getDroneStatus().relativeAlt - targetRelativeAlt;
            Log.i(TAG, stagePrefix + " moveUpByVelocity currentRelativeAlt end:" + AiriaDroneStatus.getDroneStatus().relativeAlt + ";误差:" + diff);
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

    /**
     * 目标点位的经纬度
     *
     * @param startLat       当前纬度
     * @param startLon       当前经度
     * @param diffDistance   两点间的距离
     * @param angeleIndegree 前方位角
     * @return
     */
    public LocationCoordinate2D getTargetPoint(double startLat, double startLon, double diffDistance, double angeleIndegree) {
        Geodetic2DPoint targetGeodetic2DPoint = new Geodetic2DArc(
                new Geodetic2DPoint(new Longitude(startLon, Angle.DEGREES),
                        new Latitude(startLat, Angle.DEGREES)),
                diffDistance, new Angle(angeleIndegree, Angle.DEGREES)
        ).getPoint2();
        return new LocationCoordinate2D(targetGeodetic2DPoint.getLatitudeAsDegrees(), targetGeodetic2DPoint.getLongitudeAsDegrees());
    }

    public void rotateAircraftHeadPreciselySync(double targetYaw, long deadlineInMs, float tolerance) throws InterruptedException {
        rotateAircraftHead(targetYaw, deadlineInMs, tolerance);
    }

    public void rotateAircraftHead(double targetYaw, long deadlineInMs) throws InterruptedException {
        rotateAircraftHead(targetYaw, deadlineInMs, 1);
    }

    /**
     * 转机头同步控制方法
     *
     * @param targetYaw
     * @param deadlineInMs
     */
    public void rotateAircraftHead(double targetYaw, long deadlineInMs, float tolerance) throws InterruptedException {
        try {
            checkSpeedControl();
            kuaiXunNavHandler.handleClearTrackingView();
            while (System.currentTimeMillis() < deadlineInMs) {
                double currentYawError = getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHead targetYaw start:" + targetYaw + ";currentYaw:" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHead targetYaw currentYawError:" + currentYawError);
                if (Math.abs(currentYawError) > 160) {
                    currentYawError = Math.abs(currentYawError);
                }
                if (Math.abs(currentYawError) < tolerance) {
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
            }
            if (Math.abs(getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw)) > 5) {
                onError("转机头控制异常");
            } else {
                hover();
            }
            Log.i(TAG, stagePrefix + " rotateAircraftHead currentAircraftYaw end:" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public void onError(String error) {
        if (kuaiXunNavSetting.getInspectMode() == 2) {
            if (AiriaDroneStatus.getDroneStatus().isRecording) {
                AiriaCamera.stopRecordAsync();
            }
            currentLineTowerTaskData.setCurrentTowerIndex(currentLineTowerTaskData.getParamLineTowerDataList().size() - 1);
            AiriaCamera.setShootModeAsync();
        }
        kuaiXunNavHandler.exit(new RuntimeException(TAG + ": " + error));
    }

    public abstract void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException;

    public abstract void makeAiDetectReady() throws InterruptedException;

    public abstract void checkParams();

    public abstract String stageDescription();

    public abstract void manualTouchStart();

    public ManualHelpType getManualType() {
        return ManualHelpType.NONE;
    }

    public void stop() {
        hover();
        if (FlyTask.Companion.getInstance().isInMission()) {
            FlyTask.Companion.getInstance().stopMission();
        }
        AiriaFlightController.disableVirtualStickAsync();
    }

    protected boolean isThreadInterrupt() {
        return Thread.currentThread().isInterrupted();
    }

    public void setTargetPath(double pathLength, double slopDegree) {
        if (manualTargetPathData == null) {
            manualTargetPathData = ManualTargetPathData.buildEmpty();
        }
        manualTargetPathData.update(pathLength, slopDegree);
        Log.i(TAG, getCurrentStagePrefix() + " 更新了TargetPath" + GsonUtil.toPrettyFormat(manualTargetPathData));
    }

    public void setTargetSectionLockData(double startXp, double startYp, double endXp, double endYp) {
        if (manualSectionLockData == null) {
            manualSectionLockData = ManualSectionLockData.buildEmpty();
        }
        manualSectionLockData.update(startXp, startYp, endXp, endYp);
        Log.i(TAG, getCurrentStagePrefix() + " 更新了LockSection" + GsonUtil.toPrettyFormat(manualSectionLockData));
    }

    public void setManualTargetPoint(double xp, double yp) {
        if (manualTargetPointData == null) {
            manualTargetPointData = ManualTargetPointData.buildEmpty();
        }
        manualTargetPointData.update(xp, yp);
        Log.i(TAG, getCurrentStagePrefix() + " 更新了辅助点位TargetPoint " +
                GsonUtil.toPrettyFormat(manualTargetPointData));
    }

    public void setManualTargetRect(double sxp, double syp, double exp, double eyp) {
        if (manualTargetRectData == null) {
            manualTargetRectData = ManualTargetRectData.buildEmpty();
        }
        manualTargetRectData.update(sxp, syp, exp, eyp);
        Log.i(TAG, "更新了辅助框TargetRect " +
                GsonUtil.toPrettyFormat(manualTargetRectData));
    }

    public void setManualTargetDirection(double slopDegree) {
        if (manualTargetDirectionData == null) {
            manualTargetDirectionData = ManualTargetDirectionData.buildEmpty();
        }
        manualTargetDirectionData.update(slopDegree);
        Log.i(TAG, "更新了辅助方向TargetDirection " +
                GsonUtil.toPrettyFormat(manualTargetDirectionData));
    }

    /**
     * 纠偏获取纠偏角度
     * 屏幕FPVWidget宽高为1920*1200，纠偏以除以宽高的最大值取整2000得出数值
     */
    public Float getTargetAngle(double targetToCenter) {
        Float targetAngle = null;
        if (Math.abs(targetToCenter) > 0.02) {
            double dp = 1;
            if (Math.abs(targetToCenter) > 0.052) {
                dp = Math.min(Math.abs(targetToCenter) / 0.02, 6);
            }
            targetAngle = (float) (targetToCenter > 0 ? dp : -dp);
        }
        return targetAngle;
    }

    /**
     * 计算当前点位飞向目标点位的航向角，例如 飞机正后侧的点位则需要转180°，飞机正左侧的点位则需要转-90°
     *
     * @param head      当前航向角
     * @param slopAngle
     * @return
     */
    public double getDirectionFromSlopAngle(double head, double slopAngle) {
        double direction = head + (90 - slopAngle);
        if (direction > 180) {
            direction = direction - 360;
        } else if (direction < -180) {
            direction = direction + 360;
        }
        return direction;
    }

    protected double getDirectionFromSlopAngle(double slopAngle) {
        double fixedAircraftHead = AiriaDroneStatus.getDroneStatus().aircraftYaw + AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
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

    public void sleep(int timeInMs, String errorDesc) throws InterruptedException {
        try {
            Thread.sleep(timeInMs);
        } catch (InterruptedException e) {
            Log.printErrStackTrace(TAG, e, errorDesc);
            throw new InterruptedException(errorDesc);
        }
    }

    public void moveRight(double distanceInMeters) throws InterruptedException {
        try {
            setControlSpeed((distanceInMeters > 0 ? 1 : -1) / kp, 0, 0, 0);
            long endTime = System.currentTimeMillis() + Math.round(Math.abs(distanceInMeters) * 1000L);
            while (System.currentTimeMillis() < endTime) {
                Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }


    public void moveForward(double distanceInMeters) throws InterruptedException {
        try {
            setControlSpeed(0, 1 / kp, 0, 0);
            long endTime = System.currentTimeMillis() + Math.round(distanceInMeters * 1000L);
            while (System.currentTimeMillis() < endTime) {
                Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public void rotateGimbalPitch(float targetPitch) throws InterruptedException {
        while (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) > 1) {
            AiriaCamera.forceRotateGimbal(targetPitch);
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                throw e;
            }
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

    public boolean isOnlyShootTowerTop() {
        int signalQuality = AiriaDroneStatus.getDroneStatus().signalQuality;
        double videoDataRate = AiriaDroneStatus.getDroneStatus().videoDataRate;
        Log.i(TAG, "拍照时当前图传信号   " + signalQuality + "   " + videoDataRate);
        return /*(*/AiriaDroneController.INSTANCE.isInSimulation() /*|| (signalQuality < 40)*/ && currentLineTowerTaskData.isWayPointFlyToTower();
    }

    @NonNull
    public PointSimpleData getCurrentPointSimpleData(String devicePartName, boolean shoot) {
        PointSimpleData pointSimpleData = new PointSimpleData();
        pointSimpleData.setDevicePartName(devicePartName);
        pointSimpleData.setShoot(shoot);
        pointSimpleData.setCameraSource(AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType.name());
        pointSimpleData.setFocalLength(AiriaCamera.Companion.getFocalLength());
        pointSimpleData.setGimbalPitch(AiriaDroneStatus.getDroneStatus().gimbalPitch);
        pointSimpleData.setHead(getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().aircraftYaw + AiriaDroneStatus.getDroneStatus().gimbalYawRelative));
        pointSimpleData.setLon(AiriaDroneStatus.getDroneStatus().longitude);
        pointSimpleData.setLat(AiriaDroneStatus.getDroneStatus().latitude);
        pointSimpleData.setRtkPositionSolution(AiriaDroneStatus.getDroneStatus().rtkPositionSolution.name());
        if ("安全点".equals(devicePartName)) {
            pointSimpleData.setAlt(currentLineTowerTaskData.getCurrentTowerDroneLocation().absolutAlt);
        } else {
            pointSimpleData.setAlt(AiriaDroneStatus.getDroneStatus().relativeAlt);
            if (AiriaDroneStatus.getDroneStatus().absolutAlt != null) {
                pointSimpleData.setAlt(AiriaDroneStatus.getDroneStatus().absolutAlt);
            }
        }
        if (pointSimpleData.getShoot()) {
            pointSimpleData.setShotPointPack(AIPhotoRecorder.buildNewData("默认"));
            KuaiXunTaskManager.addTaskDataBean(currentLineTowerTaskData.getTmpNavTpd(), currentLineTowerTaskData, pointSimpleData.getDevicePartName(), kuaiXunNavSetting.isNeedThermalPhoto());
        }
        Log.i(TAG, stagePrefix + "getCurrentPointSimpleData:" + GsonUtil.getJsonString(pointSimpleData));
        return pointSimpleData;
    }

    /**
     * 对识别的目标进行转动云台和机头纠偏:包括广角和变焦两种镜头
     *
     * @param labels 目标label列表
     */
    public void identifyAndRectifyTarget(List<Result> tmpResultList, int targetType, int... labels) throws InterruptedException {
        int count = 3;
        Result closedTowerResult = null;
        while (count-- > 0) {
            sleep(50, stagePrefix + "被中断");
            if (tmpResultList != null && !tmpResultList.isEmpty()) {
                List<Result> newResultList = new ArrayList<>(tmpResultList);
                for (int i = 0; i < newResultList.size(); i++) {
                    Result cacheResult = newResultList.get(i);
                    if (labels != null) {
                        for (int i1 = 0; i1 < labels.length; i1++) {
                            int label = labels[i1];
                            if (cacheResult.label == label) {
                                if (closedTowerResult == null) {
                                    closedTowerResult = cacheResult;
                                } else if (cacheResult.notOnEdgeAndCloserToBottomThan(closedTowerResult, width)) {
                                    closedTowerResult = cacheResult;
                                }
                            }
                        }
                    }
                }
            }
        }
        if (closedTowerResult != null) {
            rectifyIdentifiedTarget(closedTowerResult, RectifyType.RECTIFY_TYPE_PITCH_YAW.type, 10, targetType);
        }
    }

    /**
     * 对识别的目标进行转动云台和机头纠偏:包括广角和变焦两种镜头
     */
    /**
     * @throws InterruptedException
     */
    public void rectifyIdentifiedTarget(Result targetResult, int rectifyType, int tolerance, int targetType) throws InterruptedException {
        Log.i(TAG, stagePrefix + " rectifyIdentifiedTarget targetResult:" + targetResult);
        if (targetResult == null) {
            return;
        }
        boolean isPitch = rectifyType == RectifyType.RECTIFY_TYPE_PITCH.type || rectifyType == RectifyType.RECTIFY_TYPE_PITCH_YAW.type;
        boolean isYaw = rectifyType == RectifyType.RECTIFY_TYPE_YAW.type || rectifyType == RectifyType.RECTIFY_TYPE_PITCH_YAW.type;
        Float angleToCenterY = null;
        Float angleToCenterX = null;
        float centerOffsetY = height / 2f - targetResult.getCenterY();
        float angleDist = targetResult.getCenterX() - width / 2f;
        Log.i(TAG, stagePrefix + " rectifyIdentifiedTarget centerOffsetY:" + centerOffsetY + ";angleDist:" + angleDist);
        if (Math.abs(centerOffsetY) > tolerance) {
            angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
        }
        if (Math.abs(angleDist) > tolerance) {
            angleToCenterX = (float) (angleDist / width * yawAngleW);
        }
        Log.i(TAG, stagePrefix + " rectifyIdentifiedTarget angleToCenterY:" + angleToCenterY + ";angleToCenterX:" + angleToCenterX);
        float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
        boolean isZoom = AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA;
        if (!isPitch) {
            angleToCenterY = null;
        }
        if (!isYaw) {
            angleToCenterX = null;
        }
        if (targetType == TargetType.TARGET_TYPE_HORIZON.type) {
            if (rectifyType == RectifyType.RECTIFY_TYPE_PITCH_YAW.type) {
                if (angleToCenterY != null && angleToCenterY > 10) {
                    Log.i(TAG, stagePrefix + " rectifyIdentifiedTarget 横向拍照，竖向纠偏太大就不纠偏");
                    angleToCenterY = null;
                }
            }
        }
        if (angleToCenterY != null || angleToCenterX != null) {
            boolean gimbalYawAdjustSuc = false;
            // 变焦大倍数后，偏移量很小，所以容忍度要降低
            double gimbalYaw = AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
            String errorDes = AiriaCamera.rotateGimbalPreciselySync(angleToCenterY != null ? angleToCenterY * (isZoom ? focalLengthKp : 1)/* * 0.65f*/ : 0, angleToCenterX != null ? angleToCenterX * (isZoom ? focalLengthKp : 1)/* * 0.65f*/ : 0, true);
            if (errorDes == null || !errorDes.equals("SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE")) {
                gimbalYawAdjustSuc = true;
            }

            // 如果云台yaw调整超过限值，则通过机头来调整
            if (!gimbalYawAdjustSuc && angleToCenterX != null) {
                double currentGimbalYaw = AiriaDroneStatus.getDroneStatus().gimbalYawRelative;
                double diff = Math.abs(currentGimbalYaw - gimbalYaw);
                Log.i(TAG, stagePrefix + "rectifyIdentifiedTarget 已经纠偏：" + diff);
                double angle = Math.abs(angleToCenterX * (isZoom ? focalLengthKp : 1)) - diff;
                double actualAngle = angleToCenterX > 0 ? angle : -angle;
                Log.i(TAG, stagePrefix + "rectifyIdentifiedTarget 还需纠偏：" + actualAngle);
                double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw + actualAngle;
                rotateAircraftHeadPreciselySync(targetYaw, 30_000L + System.currentTimeMillis(), 0.5f);
            }
                /*if (angleToCenterY != null) {
                    //如果到达限位接口报错，不调整【发送失败,SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE】
                    //yaw改为机头转动
                    AiriaCamera.rotateGimbalPreciselySync(angleToCenterY * (isZoom ? focalLengthKp : 1), 0f, true);
                }

                if (angleToCenterX != null) {
                    double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw + angleToCenterX * (isZoom ? focalLengthKp : 1);
                    rotateAircraftHeadPreciselySync(targetYaw, 10000 + System.currentTimeMillis(), 0.5f);
                }*/
        }
        sleep(200, stagePrefix + "等待被中断");
    }


    /**
     * 左右移动，根据传入的角度进行左右计算角度进行移动一定的距离
     *
     * @param angle            传入角度或者当前机头角
     * @param distanceInMeters 移动的距离
     * @throws InterruptedException
     */
    public void moveRightByGps(double angle, double distanceInMeters) throws InterruptedException {
        double angeleIndegree = 0.0;
        if (distanceInMeters > 0) {
            angeleIndegree = getFixedIncludedAngle(angle + 90);
        } else {
            angeleIndegree = getFixedIncludedAngle(angle - 90);
        }

        Log.i(TAG, stagePrefix + " moreRightByGps=" + distanceInMeters);
        LocationCoordinate2D targetPoint = getTargetPoint(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude, Math.abs(distanceInMeters), angeleIndegree);
        moveTargetPointByGPS(targetPoint.getLatitude(), targetPoint.getLongitude());
    }


    /**
     * 移动到目标点(不转机头
     * (只考虑短距离移动，5米内）
     *
     * @param targetLat
     * @param targetLon
     * @throws InterruptedException
     */
    public void moveTargetPointByGPS(double targetLat, double targetLon) throws InterruptedException {
        try {
            double droneLat = AiriaDroneStatus.getDroneStatus().latitude;
            double droneLon = AiriaDroneStatus.getDroneStatus().longitude;
            //计算两塔距离
            double distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLon);//飞机朝着指定位置的距离
            Log.i(TAG, stagePrefix + " moveTargetPointByVelocity distance=" + distanceInMeters);

            if (distanceInMeters < 0.1) {
                Log.i(TAG, stagePrefix + " moveTargetPointByVelocity 已移动到目标位置");
                hover();
                return;
            }
            long endTime = System.currentTimeMillis() + Math.round(distanceInMeters * 1000L) + 5000L;
            while (System.currentTimeMillis() < endTime) {
                droneLat = AiriaDroneStatus.getDroneStatus().latitude;
                droneLon = AiriaDroneStatus.getDroneStatus().longitude;
                //计算两塔距离
                distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLon);//飞机朝着指定位置的距离
                Log.i(TAG, stagePrefix + " moveTargetPointByVelocity distance=" + distanceInMeters);

                if (distanceInMeters < 0.1) {
                    Log.i(TAG, stagePrefix + " moveTargetPointByVelocity 已移动到目标位置");
                    hover();
                    return;
                }

                //计算两点角度
                double targetYaw = WayPointKit.Companion.getA(droneLat, droneLon, targetLat, targetLon);
                if (targetYaw < 0) {
                    targetYaw = targetYaw + 360;
                }
                double droneYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                if (droneYaw < 0) {
                    droneYaw = droneYaw + 360;
                }


                double rad = 0.0;

                rad = Math.toRadians(targetYaw - droneYaw);


                double rightWeight = (distanceInMeters * Math.sin(rad));
                double frontWeight = (distanceInMeters * Math.cos(rad));


                Log.i(TAG, stagePrefix + " ,rad=" + rad + ",distance=" + distanceInMeters);
                setControlSpeed(rightWeight / kp, frontWeight / kp, 0.0, 0.0);
                Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public void moveTargetPointByGPSForward(double targetLat, double targetLon) throws InterruptedException {
        moveTargetPointByGPSForward(targetLat, targetLon, 0);
    }

    /**
     * 往前移动
     *
     * @param targetLat
     * @param targetLon
     * @throws InterruptedException
     */
    public void moveTargetPointByGPSForward(double targetLat, double targetLon, float gimbalPitchWhenForward) throws InterruptedException {
        try {
            double droneLat = AiriaDroneStatus.getDroneStatus().latitude;
            double droneLon = AiriaDroneStatus.getDroneStatus().longitude;
            //计算两塔距离
            double distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLon);//飞机朝着指定位置的距离
            Log.i(TAG, stagePrefix + " moveTargetPointByVelocity distance=" + distanceInMeters);

            if (distanceInMeters < 0.1) {
                Log.i(TAG, stagePrefix + " moveTargetPointByVelocity 已移动到目标位置");
                hover();
                return;
            }
            //计算两点角度
            double targetYaw = WayPointKit.Companion.getA(droneLat, droneLon, targetLat, targetLon);
            rotateAircraftHeadAndGimbalPitch(targetYaw, gimbalPitchWhenForward, 30_000 + System.currentTimeMillis());
            long endTime = System.currentTimeMillis() + Math.round(distanceInMeters * 1000L);
            while (System.currentTimeMillis() < endTime) {
                droneLat = AiriaDroneStatus.getDroneStatus().latitude;
                droneLon = AiriaDroneStatus.getDroneStatus().longitude;
                //计算两塔距离
                distanceInMeters = GpsUtils.distance(droneLat, droneLon, targetLat, targetLon);//飞机朝着指定位置的距离
                Log.i(TAG, stagePrefix + " moveTargetPointByVelocity distance=" + distanceInMeters);

                if (distanceInMeters < 0.1) {
                    Log.i(TAG, stagePrefix + " moveTargetPointByVelocity 已移动到目标位置");
                    hover();
                    return;
                }

                //计算两点角度
                targetYaw = WayPointKit.Companion.getA(droneLat, droneLon, targetLat, targetLon);
                if (targetYaw < 0) {
                    targetYaw = targetYaw + 360;
                }
                double droneYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                if (droneYaw < 0) {
                    droneYaw = droneYaw + 360;
                }


                double rad = 0.0;

                //距离远时,忽略弧度
                if ((distanceInMeters > 200 && Math.abs(targetYaw - droneYaw) < 7)
                        || (distanceInMeters < 200 && distanceInMeters > 100 && Math.abs(targetYaw - droneYaw) < 5)
                        || (distanceInMeters < 100 && distanceInMeters > 5 && Math.abs(targetYaw - droneYaw) < 3)
                ) {
                    rad = 0.0;
                } else {
                    rad = Math.toRadians(targetYaw - droneYaw);
                }


                double rightWeight = (distanceInMeters * Math.sin(rad));
                double frontWeight = (distanceInMeters * Math.cos(rad));

                double k = kp;
                //根据距离调整右向系数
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

                Log.i(TAG, stagePrefix + " k=" + k + ",rad=" + rad + ",distance=" + distanceInMeters);
                if (distanceInMeters < 5) {
                    setControlSpeed(rightWeight / kp, frontWeight / kp, 0.0, 0.0);
                } else {
                    //朝目标点飞行
                    setControlSpeed(rightWeight * k, frontWeight * kp, 0.0, 0.0);
                }
                Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    /**
     * 同步转动机头和云台pitch(云台yaw始终保持居中)
     *
     * @param targetYaw
     * @param targetPitch
     * @param deadlineInMs
     */
    public void rotateAircraftHeadAndGimbalPitch(double targetYaw, float targetPitch, long deadlineInMs) throws InterruptedException {
        try {
            checkSpeedControl();
            long startTime = -1;
            long crtTime = -1;
            while ((crtTime = System.currentTimeMillis()) < deadlineInMs) {
                double currentYawError = getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndGimbalPitch targetYaw start:" + targetYaw + ";currentYaw:" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndGimbalPitch targetYaw currentYawError:" + currentYawError);
                if (Math.abs(currentYawError) > 160) {
                    currentYawError = Math.abs(currentYawError);
                }
                Log.i(TAG, stagePrefix + " rotateAircraftHeadAndGimbalPitch crt aircraftYaw  diff: " + currentYawError);
                boolean yawTargetMeet = (Math.abs(currentYawError) < 1);
                boolean gimbalPitchTargetMeet = Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < 1;
                if (yawTargetMeet && gimbalPitchTargetMeet) {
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

    public int shootCount = 7;

    public void refreshCurrentCount() {
        int currentCount = 0;
        for (int i = 0; i < currentLineTowerTaskData.getCurrentTowerAIPoints().size(); i++) {
            if (currentLineTowerTaskData.getCurrentTowerAIPoints().get(i).getShoot()) {
                currentCount++;
            }
        }
        Log.i(TAG, stagePrefix + "refreshCurrentCount currentCount: " + currentCount + ", shootCount :" + shootCount);
        if (currentCount >= shootCount) {
            shootCount = currentCount;
        }
        KuaiXunNavHandler.getInstance().autoPilotUxUpdateTowerShoot(currentCount + "/" + shootCount);
    }
}
