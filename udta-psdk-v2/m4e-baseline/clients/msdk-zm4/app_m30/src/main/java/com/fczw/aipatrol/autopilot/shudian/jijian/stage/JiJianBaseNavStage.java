package com.fczw.aipatrol.autopilot.shudian.jijian.stage;

import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.fczw.aipatrol.autopilot.Node;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualSectionLockData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetDirectionData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetPathData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetPointData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualTargetRectData;
import com.fczw.aipatrol.autopilot.shudian.jijian.JiJianNavHandler;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianNavSetting;
import com.fczw.aipatrol.autopilot.shudian.jijian.data.JiJianTowerSideLocationAndHead;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.FlyErrorNotifier;
import com.fczw.aipatrol.wp.FlyTask;
import com.tencent.mars.xlog.Log;

import org.opensextant.geodesy.Angle;
import org.opensextant.geodesy.Geodetic2DArc;
import org.opensextant.geodesy.Geodetic2DPoint;
import org.opensextant.geodesy.Latitude;
import org.opensextant.geodesy.Longitude;

import java.util.List;
import java.util.Locale;

import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.common.LocationCoordinate3D;
import dji.v5.common.utils.GpsUtils;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

/**
 * 导航控制基类
 */
public abstract class JiJianBaseNavStage extends Node<JiJianBaseNavStage> {
    protected JiJianNavHandler jiJianNavHandler;
    private int[] needed_labels;
    protected double kp;
    private long timeOnEnter;
    protected String TAG = "Patrol@JiJian@" + getClass().getSimpleName();
    protected String stagePrefix;
    protected LineTowerTaskData currentLineTowerTaskData;
    /**
     * 广角下整个画幅的Yaw和Pitch的角度
     */
    protected double yawAngleW = 74.1;
    protected double pitchAngleW = 56.7;
    protected float offsetYaw_w2z = 0.2f;   //变焦相对于广角往右偏移量
    protected float offsetPitch_w2z = 0.7f; //变焦相对于广角往上偏移量

    protected ManualTargetPathData manualTargetPathData = ManualTargetPathData.buildEmpty();
    protected ManualSectionLockData manualSectionLockData = ManualSectionLockData.buildEmpty();
    protected ManualTargetPointData manualTargetPointData = ManualTargetPointData.buildEmpty();
    protected ManualTargetRectData manualTargetRectData = ManualTargetRectData.buildEmpty();
    protected ManualTargetDirectionData manualTargetDirectionData = ManualTargetDirectionData.buildEmpty();

    /**
     * 当前阶段需要的辅助手段类型
     */
    protected ManualHelpType manualHelpType = ManualHelpType.NONE;

    /**
     * 激光测距画面中心点目标实时距离
     */
    protected double currentLaserDistance = 0.0;

    protected JiJianNavSetting jiJianNavSetting;

    public int[] getNeeded_labels() {
        return needed_labels;
    }

    public boolean needArrow() {
        return false;
    }

    public String getCurrentStagePrefix() {
        return stagePrefix != null ? stagePrefix : stageDescription();
    }

    public JiJianBaseNavStage(int[] needed_labels, JiJianNavSetting jiJianNavSetting) {
        this.needed_labels = needed_labels;
        this.jiJianNavHandler = JiJianNavHandler.getInstance();
        this.kp = jiJianNavSetting.getKp();
        this.jiJianNavSetting = jiJianNavSetting;
    }

    public void enter() throws InterruptedException {
        try {
            AiriaFlightController.refreshStickControlMode();

            stagePrefix = getCurrentStagePrefix();
            jiJianNavHandler.handleStageEnter();
            ToastUtils.setResultToToast("进入了" + stageDescription());
            Log.i(TAG, "进入了" + stageDescription());
            checkParams();
            timeOnEnter = System.currentTimeMillis();
            jiJianNavHandler.setActiveStage(this);
            makeAiDetectReady();
            jiJianNavHandler.handleManualHelpTypeSet(getManualType());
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
                jiJianNavHandler.done();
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
     * 获取塔每面拍照的点位和拍照航向角
     *
     * @param directionAngle           目标点位相对于塔顶点位的航向角，与拍照航向角为反角度
     * @param distanceToTowerTopCenter 目标点位相对于塔顶中心的距离
     * @param locationCoordinate2D     目标点位经纬度
     * @return
     */
    public JiJianTowerSideLocationAndHead getTowerSideLocationAndHead(double directionAngle, double distanceToTowerTopCenter, LocationCoordinate2D locationCoordinate2D) {
        return new JiJianTowerSideLocationAndHead(getSideTag(directionAngle), getAntiAngle(directionAngle), distanceToTowerTopCenter, locationCoordinate2D);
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
                                      double toleranceInM, long deadlineInMs, boolean isRotateGimbal) throws InterruptedException {
        try {
            checkSpeedControl();
            if (isRotateGimbal) {
                if (diffDistanceInM > 0) {
                    AiriaRcButtonController.gimbalCenter();
                } else {
                    AiriaRcButtonController.gimbalDown();
                }
            }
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
    public void moveToTargetPointByWp(double targetLat, double targetLon, double targetRelativeAlt,
                                      double targetYaw, double targetGimbalPitch, double speedInMps, double safeRelativeALt,
                                      long deadlineInMs) throws InterruptedException {
        double moveDistance = GpsUtils.distance3D(
                new LocationCoordinate3D(AiriaDroneStatus.getDroneStatus().latitude,
                        AiriaDroneStatus.getDroneStatus().longitude, AiriaDroneStatus.getDroneStatus().relativeAlt),
                new LocationCoordinate3D(targetLat, targetLon, targetRelativeAlt));
        try {
            FlyTask.Companion.getInstance().flyToPoint(targetLat,
                    targetLon,
                    targetRelativeAlt, targetYaw, targetGimbalPitch, 6.0,
                    Math.max(
                            deadlineInMs < 0 ? (int) (moveDistance * 2) : (int) ((deadlineInMs - System.currentTimeMillis()) / 1000),
                            30),
                    safeRelativeALt, false, false,
                    new FlyErrorNotifier() {
                        @Override
                        public void onError(String e) {
                            JiJianBaseNavStage.this.onError(e);
                        }
                    }, true, false, currentLineTowerTaskData.getLineName());
            Log.i(TAG, "目标位置(" + targetLat + "," + targetLon + "," + targetRelativeAlt + "," + targetYaw + "),当前位置（" +
                    AiriaDroneStatus.getDroneStatus().latitude + "," + AiriaDroneStatus.getDroneStatus().longitude +
                    "," + AiriaDroneStatus.getDroneStatus().relativeAlt + "," + AiriaDroneStatus.getDroneStatus().aircraftYaw + ")");
            double distanceToTarget = GpsUtils.distance(targetLat, targetLon,
                    AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
            Log.i(TAG, "水平位置误差：" + distanceToTarget + ",竖直误差：" +
                    (targetRelativeAlt - AiriaDroneStatus.getDroneStatus().relativeAlt) + ",角度误差：" +
                    (targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw));
            if (distanceToTarget > 0.7) {
                checkSpeedControl();
                double angleToTarget = getAngle(AiriaDroneStatus.getDroneStatus().latitude,
                        AiriaDroneStatus.getDroneStatus().longitude,
                        targetLat, targetLon);
                double angleDiff = angleToTarget - AiriaDroneStatus.getDroneStatus().aircraftYaw;
                double forwardSpeed = distanceToTarget * Math.cos(Math.toRadians(angleDiff));
                double rightSpeed = distanceToTarget * Math.sin(Math.toRadians(angleDiff));
                Log.i(TAG, "位置误差超过了0.7，需要纠正。目标位置方位角：" + angleToTarget +
                        ",角差：" + angleDiff + ",前进速度:" + forwardSpeed + ",右移速度：" + rightSpeed);
                int flyTime = 20;
                while (flyTime-- > 0) {
                    setControlSpeed(
                            rightSpeed, forwardSpeed,
                            0, 0.0);
                    Thread.sleep(50);
                }
                hover();
            }
        } catch (InterruptedException e) {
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
            if (diffHeightInM > 0) {
                AiriaRcButtonController.gimbalCenter();
            } else {
                AiriaRcButtonController.gimbalDown();
            }
            double targetRelativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt + diffHeightInM;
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

    /**
     * 转机头同步控制方法
     *
     * @param targetYaw
     * @param deadlineInMs
     */
    public void rotateAircraftHead(double targetYaw, long deadlineInMs) throws InterruptedException {
        try {
            checkSpeedControl();
            while (System.currentTimeMillis() < deadlineInMs) {
                double currentYawError = getFixedIncludedAngle(targetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHead targetYaw start:" + targetYaw + ";currentYaw:" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                Log.i(TAG, stagePrefix + " rotateAircraftHead targetYaw currentYawError:" + currentYawError);
                if (Math.abs(currentYawError) > 160) {
                    currentYawError = Math.abs(currentYawError);
                }
                if (Math.abs(currentYawError) < 1) {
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
            }
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public void onError(String error) {
        jiJianNavHandler.exit(new RuntimeException(TAG + ": " + error));
    }

    public abstract void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException;

    public abstract void makeAiDetectReady() throws InterruptedException;

    public abstract void checkParams();

    public abstract String stageDescription();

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

    /**
     * 拍照面的序号 1 - 后侧 2 - 前侧  3 - 右侧 4 - 左侧
     *
     * @return
     */
    public int sideIndex() {
        return -1;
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

    public void rotateGimbalPitch(float targetPitch, int timeInMs) throws InterruptedException {
        while (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) > 1) {
            AiriaCamera.forceRotateGimbal(targetPitch);
            sleep(timeInMs, stagePrefix + " 等待云台至" + targetPitch);
        }
    }

    /**
     * 根据不同飞行高度和离塔距离算出比较适合的云台角度
     * 飞行高度为75m，距离塔为25m时，云台俯仰角为-50°正好将塔基在屏幕下边缘上方合适位置
     * 相同塔距，飞行高度越高，云台俯仰角越偏下；
     * 相同高度，距离塔越近，云台俯仰角越偏下。
     * 两者皆以按一米旋转一度的规则。
     *
     * @param distanceToTower 离塔距离
     * @return 目标俯仰角
     */
    public float targetPanoramaPitch(double distanceToTower) {
        double currentRelativeAlt = Double.parseDouble(String.format(Locale.CHINESE, "%.1f",
                AiriaDroneStatus.getDroneStatus().relativeAlt));
        Log.i(TAG, stagePrefix + " targetPanoramaPitch currentRelativeAlt:" + currentRelativeAlt + " distanceToTower:" + distanceToTower);
        float targetPitch = -50f;
        double diffAlt = 75 - currentRelativeAlt;
        targetPitch = (float) (targetPitch + diffAlt);
        double diffDistance = distanceToTower - 25;
        targetPitch = (float) (targetPitch + diffDistance);
        Log.i(TAG, stagePrefix + " targetPanoramaPitch targetPitch:" + targetPitch + " diffAlt:" + diffAlt + " diffDistance:" + diffDistance + "targetPitch:" + targetPitch);
        return targetPitch;
    }

    protected void updateLaserDistance() {
        double laserDistance = AiriaDroneStatus.getDroneStatus().laserDistance;
        if (currentLaserDistance == 0.0) {
            currentLaserDistance = laserDistance;
        } else {
            if (currentLaserDistance > laserDistance) {
                currentLaserDistance = laserDistance;
            }
        }
        Log.i(TAG, stagePrefix + " laserDistance:" + laserDistance + ";currentLaserDistance:" + currentLaserDistance);
    }
}
