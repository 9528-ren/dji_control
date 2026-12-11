package com.fczw.aipatrol.autopilot.peiwang.stage;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import cn.maicro.util.ResultConvertUtil;
import com.airia.drone.BuildConfig;
import com.airia.drone.core.AiriaAircraft;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaDroneController;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.payload.data.PlReqSlamInfoDetect;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.TowerType;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualHelpStickData;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.autopilot.peiwang.data.BaseAngles;
import com.fczw.aipatrol.autopilot.peiwang.data.DiagonalShotConfig;
import com.fczw.aipatrol.autopilot.peiwang.data.DronePosture;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangTaShangSheBeiResultData;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShootPointLocation;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.autopilot.peiwang.paylaod.PlInteractCallback;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.AIPhotoRecorder;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.DegreeConvertUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.value.camera.CameraFocusMode;
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.sdk.keyvalue.value.common.LocationCoordinate3D;
import dji.v5.common.utils.GpsUtils;
import dji.v5.utils.common.JsonUtil;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler.OBSTACLE_DIRECTION_DOWNWARD;

/**
 * 本阶段目标：
 * 采用速度控制，完成塔顶，塔头，塔全貌，对角线绝缘子，大小通道七张方位照片的拍摄
 */
public class PeiWangDiagonalTowerShotStage extends BaseNavStage {

    private boolean upShot = false, nextShot = false;
    private boolean leftBackShot = false;
    private boolean rightFrontShot = false;
    private boolean rightBackShot = false;
    private boolean leftFrontShot = false;

    private boolean leftMiddleShot = false;
    private boolean rightMiddleShot = false;
    private boolean towerHeadShot = false;
    private boolean towerPanoramaShot = false;
    private Thread threadForNavGoSHotting = null;

    private float RelativeAltToTowerTop = 2.7f;
    private double ShotDistanceToTowerInM = 2.2;
    private long manualHelpStickMoveLastTime = 0;
    private boolean manualHelpStickMove = false;
    private boolean isLocationSafetyChecked = true;
    private long locationSafetyCheckStartTime = 0;
    private float shootKeypointPitch;
    private float shootKeypointHead;
    private double shootKeypointDownHeight = 0.0;
    // 采帧延迟会导致后续判断误差
    private boolean invalidDataFiltered;
    // 首次目标居中采用同步方法
    private boolean firstAlignToCenter = true;
    private boolean isDownToTarget;
    private long downToTargetStartTime;
    private boolean isTargetFound;
    private long lastDetectTime = 0;
    private long lastTargetDetectTime = 0;

    /**
     * 下降拍摄塔上设备的适宜pitch值
     */
    private static final int GIMBAL_LIMIT_TO_SHOOT_SHEBEI = -20;

    /**
     * 下降拍摄绝缘子的适宜pitch值
     */
    private static int GIMBAL_LIMIT_TO_SHOOT_HEAD = -10;
    /**
     * 云台俯仰角容忍度
     */
    private static final int GIMBAL_LIMIT_TOLERANCE = 5;
    private double currentHead, currentAntiHead, nextAntiAngle, preAntiAngle;
    private int shootSide = 0;

    private long lastCalculateHTime = 0;
    private boolean noFoundHead = false;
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
    private boolean isTowerGimbalPitchSet = false;

    private PointSimpleData safePoint = null;

    private long stageStartTime = 0;
    Double towerTopAbsAltD;

    public PeiWangDiagonalTowerShotStage(int[] needed_labels, PeiWangNavSetting peiWangNavSetting, LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, peiWangNavSetting);
        this.currentLineTowerTaskData = lineTowerTaskData;
        this.ShotDistanceToTowerInM = peiWangNavSetting.getPeiWangShotDistance();
    }

    @Override
    public void enter() throws InterruptedException {
        stageStartTime = System.currentTimeMillis();
        stagePrefix = stageDescription();
        super.enter();
        isZoomBad = !PeiWangNavHandler.getInstance().getPeiWangNavSetting().isZoomShotTowerNo();
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        nextTowerDirectionAngle = getFixedIncludedAngle(currentLineTowerTaskData.getNextTowerDirectionAngle());
        preTowerDirectionAngle = getFixedIncludedAngle(currentLineTowerTaskData.getPreTowerDirectionAngle());
        basicStagePrefix = stagePrefix + "+++" + peiWangNavHandler.getCurrentTowerShotStrategy().towerName + "+++";
        stagePrefix = basicStagePrefix;
        Log.i(TAG, stagePrefix + "开始");
        Log.i(TAG, stagePrefix + " 下一基塔方向:" + nextTowerDirectionAngle + ";上一基塔方向:" + preTowerDirectionAngle);
        isPointMove = isFixedRtk();
        Log.i(TAG, stagePrefix + "拍塔上设备云台俯仰角=" + PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().deviceGimbalPitch);
        //获取塔号牌拍摄策略
        downHeightForNo = peiWangNavHandler.getCurrentTowerShotStrategy().downHeightForNo;
        gambalPitchForNo = peiWangNavHandler.getCurrentTowerShotStrategy().gambalPitchForNo;
        noSideDistance = peiWangNavHandler.getCurrentTowerShotStrategy().noSideDistance;
//        AiriaFlightController.setObstacleAvoidanceType(ObstacleAvoidanceType.BYPASS);

        Log.i(TAG, stagePrefix + "塔号牌拍摄配置 " +
                JsonUtil.toJson(peiWangNavHandler.getCurrentTowerShotStrategy().noShootSide) + "," + noSideDistance + "," + downHeightForNo + "," + gambalPitchForNo + "," + peiWangNavHandler.getCurrentTowerShotStrategy().noStrategy
        );
        //考虑到位移控制安全，单独做控制，然后到达各方位拍照位置后，借助缓存的最新识别结果来纠偏
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    threadForNavGoSHotting = Thread.currentThread();
                    Log.i(TAG, stagePrefix + "当前拍照策略 " +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().jump ? "跳过本塔 " : "巡检本塔 ") +
                            ("侧边拍照层数:" + peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount) +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown ? "允许下降逼近塔顶 " : "不允许下降逼近塔顶 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightFront ? "允许拍右前侧绝缘子和小号侧 " : "不允许拍右前侧绝缘子和小号侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftFront ? "允许拍左前侧绝缘子和小号侧 " : "不允许拍左前侧绝缘子和小号侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftMiddle ? "允许拍左中侧绝缘子和小号侧 " : "不允许拍左中侧绝缘子和小号侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightMiddle ? "允许拍右中侧绝缘子和小号侧 " : "不允许拍右中侧绝缘子和小号侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftBack ? "允许拍左后侧绝缘子和大号侧 " : "不允许允许拍左后侧绝缘子和大号侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightBack ? "允许拍右后侧绝缘子和大号侧 " : "不允许拍右后侧绝缘子和大号侧 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi ? "允许拍塔上设备 " : "不允许拍塔上设备 ") +
                            (peiWangNavHandler.getCurrentTowerShotStrategy().shootTowerNo ? "允许拍塔号牌 " : "不允许拍塔号牌 ") +
                            "，拍摄绝缘子的下降高度： " + peiWangNavHandler.getCurrentTowerShotStrategy().shootKeypointDownDistance +
                            "米，拍摄绝缘子的云台俯仰角： " + peiWangNavHandler.getCurrentTowerShotStrategy().shootKeypointPitch);
                    float downwardObstacleDistance = peiWangNavHandler.getObstacleDistance(OBSTACLE_DIRECTION_DOWNWARD);
                    if (downwardObstacleDistance < 59 && downwardObstacleDistance < RelativeAltToTowerTop) {
                        RelativeAltToTowerTop = downwardObstacleDistance;
                    }
                    Log.i(TAG, stagePrefix + " 拍塔高度:" + RelativeAltToTowerTop);
                    PeiWangNavHandler.getInstance().handleTowerInfoFixed(RelativeAltToTowerTop, peiWangNavHandler.getCurrentTowerShotStrategy());
                    String towerName = currentLineTowerTaskData.getTmpNavTpd().getTowerName();
                    currentLineTowerTaskData.getTmpNavTpd().setPreTowerDirection(preTowerDirectionAngle);
                    currentLineTowerTaskData.getTmpNavTpd().setNextTowerDirection(nextTowerDirectionAngle);
                    PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerName(towerName);
                    refreshShootCount();
                    PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerShoot("0/" + shootCount);
                    //创建一个list用于收集AI导航点位，这个可以和后续点位做对比
                    currentLineTowerTaskData.getCurrentTowerAIPoints().clear();
                    currentLineTowerTaskData.setUpdateNextTower(false);
                    towerTopAbsAltD = alt();
                    if (towerTopAbsAltD == null) {
                        onError("海拔高度未确定, 无法拍照");
                        return;
                    }
                    // 检查是否正在退出自适应
                    if (PeiWangNavHandler.getInstance().isExiting()) {
                        Log.i(TAG, stagePrefix + " detected exiting state, abort");
                        return;
                    }
                    double towerTopLat = lat(true);
                    double towerTopLng = lng(true);
                    LocationCoordinate3D towerTopCenterPos = new LocationCoordinate3D(towerTopLat, towerTopLng, towerTopAbsAltD);
                    if (peiWangNavSetting.isTongdaoKuaixun()) {
                        towerTopPointSimpleData = getCurrentPointSimpleData("塔顶位置", false, null);
                    }
                    if (!peiWangNavHandler.getCurrentTowerShotStrategy().jump) {
                        if (!peiWangNavSetting.isTongdaoKuaixun()) {
                            stagePrefix = basicStagePrefix + "拍塔顶 ";

                            Log.i(TAG, stagePrefix + "¥¥¥开始");
                            PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍塔顶 ");
                            AIPhotoRecorder.shotPointPacks.clear();
                            towerTopPointSimpleData = getCurrentPointSimpleData("塔顶位置", true, null);
                            String result = AiriaCamera.shootPhotoSyncBetter();
                            if (result != null) {
                                Log.i(TAG, stagePrefix + "¥¥¥失败 " + result);
                                PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                                onError(result);
                                return;
                            }
                            Log.i(TAG, stagePrefix + "¥¥¥结束");
                            currentLineTowerTaskData.getCurrentTowerAIPoints().add(towerTopPointSimpleData);
                            refreshCurrentCount();

                            stagePrefix = basicStagePrefix + "点位信息计算";
                            Log.i(TAG, stagePrefix + "¥¥¥开始");
                            currentHead = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                            currentAntiHead = currentHead >= 0 ? currentHead - 180 : currentHead + 180;
                            Log.i(TAG, stagePrefix + " 当前机头方向:" + currentHead + ";当前机头反方向:" + currentAntiHead);
                            nextAntiAngle = nextTowerDirectionAngle >= 0 ? nextTowerDirectionAngle - 180 : nextTowerDirectionAngle + 180;
                            preAntiAngle = preTowerDirectionAngle >= 0 ? preTowerDirectionAngle - 180 : preTowerDirectionAngle + 180;
                            Log.i(TAG, stagePrefix + " 上基塔反方向:" + preAntiAngle + ";下基塔反方向:" + nextAntiAngle);
                            upShot = true;
                            if (peiWangNavSetting.isNeedShotOthers()) {
                                getPlannedAllFlyPointLocations();
                                checkShootSideCount();
                                if (AiriaDroneController.INSTANCE.isInSimulation()) {
                                    shootKeypointDownHeight = peiWangNavHandler.getCurrentTowerShotStrategy().shootKeypointDownDistance;
                                    shootKeypointPitch = peiWangNavHandler.getCurrentTowerShotStrategy().shootKeypointPitch;
                                    Log.i(TAG, stagePrefix + "仿真 shootKeypointDownHeight:" + shootKeypointDownHeight + ";shootKeypointPitch:" + shootKeypointPitch);
                                }

                                firstGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                                firstLat = AiriaDroneStatus.getDroneStatus().latitude;
                                firstLon = AiriaDroneStatus.getDroneStatus().longitude;
                                firstAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                                Log.i(TAG, stagePrefix + "¥¥¥结束");
                                shootTowerPanoramaAndHead();
                                shootTowerSide();
                                shootTowerSide();
                            }
                            stagePrefix = "回到塔顶";
                        }
                        //该方法仅仅只是更新保存当前杆塔的航迹文件，不做杆塔号等数据的处理
                        PeiwangTaskManager.refreshTowerInCloud(currentLineTowerTaskData);
                        currentLineTowerTaskData.setTowerCount(currentLineTowerTaskData.getTowerCount() + 1);
                        if (!peiWangNavSetting.isTongdaoKuaixun()) {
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
                                if (diffHeight > 0.2) {
                                    moveUpByVelocity(diffHeight, 0.2, 30_000 + System.currentTimeMillis());
                                }
                                PointSimpleData pointSimpleData1 = getCurrentPointSimpleData("安全点", false, towerTopPointSimpleData.getAlt());
                                currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData1);
                                moveTargetPointByVelocity(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
                            } else {
                                //直接飞到塔顶点位
                                if (peiWangNavSetting.isNeedShotOthers() && isPointMove && !peiWangNavHandler.isNextTowerNear()) {
                                    moveTargetPointByVelocity(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
                                }
                            }
                            if (peiWangNavSetting.isNeedShotOthers()) {
                                PointSimpleData pointSimpleData1 = getCurrentPointSimpleData("安全点", false, towerTopPointSimpleData.getAlt());
                                currentLineTowerTaskData.getPreTowerExtraPoints().add(pointSimpleData1);
                            }
                        }
                    }
                    CandidatePointInfo slamStartPointInfo = checkAndSetSlamStartPoint(towerTopCenterPos);
                    peiWangNavHandler.setSlamStartPointInfo(slamStartPointInfo.pos.getLatitude(), slamStartPointInfo.pos.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt);

                    uavAttitudeTo(slamStartPointInfo.pos.getLatitude(), slamStartPointInfo.pos.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, slamStartPointInfo.targetYaw, new GimbalPitchAdjustCooperateCallback(slamStartPointInfo.gimbalPitch));
                    rotateAircraftHead(slamStartPointInfo.targetYaw);
                    fixNextTowerLineDirectionStep(tmpResultList, width, height);
                    LineTowerTaskData.setChannelName(currentLineTowerTaskData.getTmpNavTpd(), currentLineTowerTaskData.getTmpNavTpd());
                    checkAndSetFuncSlamInfoDetect(true, true, null, null, PlReqSlamInfoDetect.FLY_TYPE_NORMAL);
                    needDrawAiResult = false;
                    proNextTowerInfo();
                    peiWangNavHandler.plNotifyUpdateInfoView((byte) PlInteractCallback.PL_INFO_SLAM);

                    nextShot = true;
                    Log.i(TAG, "拍照阶段结束");
                } catch (InterruptedException e) {
                    Log.printErrStackTrace(TAG, e, "拍照收尾阶段被中断", "");
                    onError("拍照阶段被中断:" + e.getMessage());
                } catch (Exception e) {
                    Log.printErrStackTrace(TAG, e, "拍照收尾阶段被中断", "");
                    onError("拍照阶段异常:" + e.getMessage());
                }
            }
        });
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

    /**
     * 塔头侧边下降拍摄
     */
    private void shootTowerSide() throws InterruptedException {
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftFront && !leftFrontShot) {
            stagePrefix = basicStagePrefix + "左前侧";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            // 检查是否正在退出自适应
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " shootTowerSide，detected exiting state, abort");
                return;
            }
            LocationCoordinate3D targetPointTopPos = new LocationCoordinate3D(leftFrontPoint.shootPointLocation.getLatitude(), leftFrontPoint.shootPointLocation.getLongitude(), towerTopAbsAltD);
            LocationCoordinate3D targetPointPos = new LocationCoordinate3D(leftFrontPoint.shootPointLocation.getLatitude(), leftFrontPoint.shootPointLocation.getLongitude(), peiWangNavHandler.getCandidateTowerInfo()[2]);
            ArrayList<LocationCoordinate3D> path = new ArrayList<>();
            path.add(targetPointTopPos);
            path.add(targetPointPos);
            List<Integer> canPassList = checkPathSafetyByHRef(path);
            if (canPassList.get(0) == 0) {
                Log.i(TAG, stagePrefix + " 左前侧路径安全检查通过，执行拍摄");
                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("左前侧");
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_left);//语音
                boolean isCanDown = false;
                if (canPassList.size() > 1) {
                    isCanDown = canPassList.get(1) == 0;
                }
                shootRFLBDaoXianSide(leftFrontPoint, preTowerDirectionAngle - 10, "左侧绝缘子横担", currentLineTowerTaskData.isTowerNoOrderIncreasing() ? "小号侧通道" : "大号侧通道", isCanDown);
                leftFrontShot = true;
                needDrawAiResult = false;
                if (!isPointMove) {
                    double headToPosition = leftFrontPoint.headToPosition;
                    if (headToPosition >= 0) {
                        headToPosition = headToPosition - 180;
                    } else {
                        headToPosition = headToPosition + 180;
                    }
                    headToPosition = (shootTowerNoCorrectPoint == null ? headToPosition : shootTowerNoCorrectPoint.headToPosition);
                    double towerTopHead = shootSide > 1 ? headToPosition : currentHead;
                    returnTowerTop(headToPosition, towerTopHead, shootTowerNoCorrectPoint == null ? leftFrontPoint.moveDistanceInMeters : shootTowerNoCorrectPoint.moveDistanceInMeters);
                    shootTowerNoCorrectPoint = null;
                }
                stagePrefix = basicStagePrefix + "左前侧";
                Log.i(TAG, stagePrefix + "¥¥¥结束");
            } else {
                Log.w(TAG, stagePrefix + " 左前侧路径安全检查不通过，放弃拍摄");
                notifyPathSafetyFail("左前侧");
                leftFrontShot = true;
            }
            return;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftMiddle && !leftMiddleShot) {
            stagePrefix = basicStagePrefix + "左中侧";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            // 检查是否正在退出自适应
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " shootTowerSide，detected exiting state, abort");
                return;
            }
            LocationCoordinate3D targetPointTopPos = new LocationCoordinate3D(leftMiddlePoint.shootPointLocation.getLatitude(), leftMiddlePoint.shootPointLocation.getLongitude(), towerTopAbsAltD);
            LocationCoordinate3D targetPointPos = new LocationCoordinate3D(leftMiddlePoint.shootPointLocation.getLatitude(), leftMiddlePoint.shootPointLocation.getLongitude(), peiWangNavHandler.getCandidateTowerInfo()[2]);
            ArrayList<LocationCoordinate3D> path = new ArrayList<>();
            path.add(targetPointTopPos);
            path.add(targetPointPos);
            List<Integer> canPassList = checkPathSafetyByHRef(path);
            if (canPassList.get(0) == 0) {
                Log.i(TAG, stagePrefix + " 左中侧路径安全检查通过，执行拍摄");
                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("左中侧");
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_left);//语音
                boolean isCanDown = false;
                if (canPassList.size() > 1) {
                    isCanDown = canPassList.get(1) == 0;
                }
                boolean usePre = peiWangNavHandler.getCurrentTowerShotStrategy().shootRightBack || peiWangNavHandler.getCurrentTowerShotStrategy().shootRightMiddle;
                shootRFLBDaoXianSide(leftMiddlePoint, usePre ? preTowerDirectionAngle - 7 : nextTowerDirectionAngle + 7, "左侧绝缘子横担", currentLineTowerTaskData.isTowerNoOrderIncreasing() && usePre ? "小号侧通道" : "大号侧通道", isCanDown);
                leftMiddleShot = true;
                needDrawAiResult = false;
                if (!isPointMove) {
                    double headToPosition = leftMiddlePoint.headToPosition;
                    if (headToPosition >= 0) {
                        headToPosition = headToPosition - 180;
                    } else {
                        headToPosition = headToPosition + 180;
                    }
                    headToPosition = (shootTowerNoCorrectPoint == null ? headToPosition : shootTowerNoCorrectPoint.headToPosition);
                    double towerTopHead = shootSide > 1 ? headToPosition : currentHead;
                    returnTowerTop(headToPosition, towerTopHead, shootTowerNoCorrectPoint == null ? leftMiddlePoint.moveDistanceInMeters : shootTowerNoCorrectPoint.moveDistanceInMeters);
                    shootTowerNoCorrectPoint = null;
                }
                stagePrefix = basicStagePrefix + "左中侧";
                Log.i(TAG, stagePrefix + "¥¥¥结束");
            } else {
                Log.w(TAG, stagePrefix + " 左中侧路径安全检查不通过，放弃拍摄");
                notifyPathSafetyFail("左中侧");
                leftMiddleShot = true;
            }
            return;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftBack && !leftBackShot) {
            stagePrefix = basicStagePrefix + "左后侧";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            // 检查是否正在退出自适应
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " shootTowerSide，detected exiting state, abort");
                return;
            }
            LocationCoordinate3D targetPointTopPos = new LocationCoordinate3D(leftBackPoint.shootPointLocation.getLatitude(), leftBackPoint.shootPointLocation.getLongitude(), towerTopAbsAltD);
            LocationCoordinate3D targetPointPos = new LocationCoordinate3D(leftBackPoint.shootPointLocation.getLatitude(), leftBackPoint.shootPointLocation.getLongitude(), peiWangNavHandler.getCandidateTowerInfo()[2]);
            ArrayList<LocationCoordinate3D> path = new ArrayList<>();
            path.add(targetPointTopPos);
            path.add(targetPointPos);
            List<Integer> canPassList = checkPathSafetyByHRef(path);
            if (canPassList.get(0) == 0) {
                Log.i(TAG, stagePrefix + " 左后侧路径安全检查通过，执行拍摄");
                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("左后侧");
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_left);//语音
                boolean isCanDown = false;
                if (canPassList.size() > 1) {
                    isCanDown = canPassList.get(1) == 0;
                }
                shootRFLBDaoXianSide(leftBackPoint, nextTowerDirectionAngle + 10, "左侧绝缘子横担", currentLineTowerTaskData.isTowerNoOrderIncreasing() ? "大号侧通道" : "小号侧通道", isCanDown);
                leftBackShot = true;
                needDrawAiResult = false;
                if (!isPointMove) {
                    double headToPosition = leftBackPoint.headToPosition;
                    if (headToPosition >= 0) {
                        headToPosition = headToPosition - 180;
                    } else {
                        headToPosition = headToPosition + 180;
                    }
                    headToPosition = (shootTowerNoCorrectPoint == null ? headToPosition : shootTowerNoCorrectPoint.headToPosition);
                    returnTowerTop(headToPosition, currentHead, shootTowerNoCorrectPoint == null ? leftBackPoint.moveDistanceInMeters : shootTowerNoCorrectPoint.moveDistanceInMeters);
                    shootTowerNoCorrectPoint = null;
                }
                stagePrefix = basicStagePrefix + "左后侧";
                Log.i(TAG, stagePrefix + "¥¥¥结束");
            } else {
                Log.w(TAG, stagePrefix + " 左后侧路径安全检查不通过，放弃拍摄");
                notifyPathSafetyFail("左后侧");
                leftBackShot = true;
            }
            return;
        }

        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightBack && !rightBackShot) {
            stagePrefix = basicStagePrefix + "右后侧";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            // 检查是否正在退出自适应
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " shootTowerSide，detected exiting state, abort");
                return;
            }
            LocationCoordinate3D targetPointTopPos = new LocationCoordinate3D(rightBackPoint.shootPointLocation.getLatitude(), rightBackPoint.shootPointLocation.getLongitude(), towerTopAbsAltD);
            LocationCoordinate3D targetPointPos = new LocationCoordinate3D(rightBackPoint.shootPointLocation.getLatitude(), rightBackPoint.shootPointLocation.getLongitude(), peiWangNavHandler.getCandidateTowerInfo()[2]);
            ArrayList<LocationCoordinate3D> path = new ArrayList<>();
            path.add(targetPointTopPos);
            path.add(targetPointPos);
            List<Integer> canPassList = checkPathSafetyByHRef(path);

            if (canPassList.get(0) == 0) {
                Log.i(TAG, stagePrefix + " 右后侧路径安全检查通过，执行拍摄");
                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("右后侧");
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_right);//语音
                boolean isCanDown = false;
                if (canPassList.size() > 1) {
                    isCanDown = canPassList.get(1) == 0;
                }
                shootRFLBDaoXianSide(rightBackPoint, nextTowerDirectionAngle - 10, "右侧绝缘子横担", currentLineTowerTaskData.isTowerNoOrderIncreasing() ? "大号侧通道" : "小号侧通道", isCanDown);
                rightBackShot = true;
                needDrawAiResult = false;
                if (!isPointMove) {
                    double headToPosition = rightBackPoint.headToPosition;
                    if (headToPosition >= 0) {
                        headToPosition = headToPosition - 180;
                    } else {
                        headToPosition = headToPosition + 180;
                    }
                    headToPosition = (shootTowerNoCorrectPoint == null ? headToPosition : shootTowerNoCorrectPoint.headToPosition);
                    returnTowerTop(headToPosition, currentHead, shootTowerNoCorrectPoint == null ? rightBackPoint.moveDistanceInMeters : shootTowerNoCorrectPoint.moveDistanceInMeters);
                    shootTowerNoCorrectPoint = null;
                }
                stagePrefix = basicStagePrefix + "右后侧";
                Log.i(TAG, stagePrefix + "¥¥¥结束");
            } else {
                Log.w(TAG, stagePrefix + " 右后侧路径安全检查不通过，放弃拍摄");
                notifyPathSafetyFail("右后侧");
                rightBackShot = true;
            }
            return;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightMiddle && !rightMiddleShot) {
            stagePrefix = basicStagePrefix + "右中侧";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            // 检查是否正在退出自适应
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " shootTowerSide，detected exiting state, abort");
                return;
            }
            LocationCoordinate3D targetPointTopPos = new LocationCoordinate3D(rightMiddlePoint.shootPointLocation.getLatitude(), rightMiddlePoint.shootPointLocation.getLongitude(), towerTopAbsAltD);
            LocationCoordinate3D targetPointPos = new LocationCoordinate3D(rightMiddlePoint.shootPointLocation.getLatitude(), rightMiddlePoint.shootPointLocation.getLongitude(), peiWangNavHandler.getCandidateTowerInfo()[2]);
            ArrayList<LocationCoordinate3D> path = new ArrayList<>();
            path.add(targetPointTopPos);
            path.add(targetPointPos);
            List<Integer> canPassList = checkPathSafetyByHRef(path);
            if (canPassList.get(0) == 0) {
                Log.i(TAG, stagePrefix + " 右中侧路径安全检查通过，执行拍摄");
                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("右中侧");
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_right);//语音
                boolean useNext = peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftFront || peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftMiddle;
                boolean isCanDown = false;
                if (canPassList.size() > 1) {
                    isCanDown = canPassList.get(1) == 0;
                }
                shootRFLBDaoXianSide(rightMiddlePoint, useNext ? nextTowerDirectionAngle - 7 : preTowerDirectionAngle + 7, "右侧绝缘子横担", currentLineTowerTaskData.isTowerNoOrderIncreasing() && useNext ? "大号侧通道" : "小号侧通道", isCanDown);
                rightMiddleShot = true;
                needDrawAiResult = false;
                if (!isPointMove) {
                    double headToPosition = rightMiddlePoint.headToPosition;
                    if (headToPosition >= 0) {
                        headToPosition = headToPosition - 180;
                    } else {
                        headToPosition = headToPosition + 180;
                    }
                    headToPosition = (shootTowerNoCorrectPoint == null ? headToPosition : shootTowerNoCorrectPoint.headToPosition);
                    returnTowerTop(headToPosition, currentHead, shootTowerNoCorrectPoint == null ? rightMiddlePoint.moveDistanceInMeters : shootTowerNoCorrectPoint.moveDistanceInMeters);
                    shootTowerNoCorrectPoint = null;
                }
                stagePrefix = basicStagePrefix + "右中侧";
                Log.i(TAG, stagePrefix + "¥¥¥结束");
            } else {
                Log.w(TAG, stagePrefix + " 右中侧路径安全检查不通过，放弃拍摄");
                notifyPathSafetyFail("右中侧");
                rightMiddleShot = true;
            }
            return;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightFront && !rightFrontShot) {
            stagePrefix = basicStagePrefix + "右前侧";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            // 检查是否正在退出自适应
            if (PeiWangNavHandler.getInstance().isExiting()) {
                Log.i(TAG, stagePrefix + " shootTowerSide，detected exiting state, abort");
                return;
            }
            LocationCoordinate3D targetPointTopPos = new LocationCoordinate3D(rightFrontPoint.shootPointLocation.getLatitude(), rightFrontPoint.shootPointLocation.getLongitude(), towerTopAbsAltD);
            LocationCoordinate3D targetPointPos = new LocationCoordinate3D(rightFrontPoint.shootPointLocation.getLatitude(), rightFrontPoint.shootPointLocation.getLongitude(), peiWangNavHandler.getCandidateTowerInfo()[2]);
            ArrayList<LocationCoordinate3D> path = new ArrayList<>();
            path.add(targetPointTopPos);
            path.add(targetPointPos);
            List<Integer> canPassList = checkPathSafetyByHRef(path);
            if (canPassList.get(0) == 0) {
                Log.i(TAG, stagePrefix + " 右前侧路径安全检查通过，执行拍摄");
                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("右前侧");
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_right);//语音
                boolean isCanDown = false;
                if (canPassList.size() > 1) {
                    isCanDown = canPassList.get(1) == 0;
                }
                shootRFLBDaoXianSide(rightFrontPoint, preTowerDirectionAngle + 10, "右侧绝缘子横担", currentLineTowerTaskData.isTowerNoOrderIncreasing() ? "小号侧通道" : "大号侧通道", isCanDown);
                rightFrontShot = true;
                needDrawAiResult = false;
                if (!isPointMove) {
                    double headToPosition = rightFrontPoint.headToPosition;
                    if (headToPosition >= 0) {
                        headToPosition = headToPosition - 180;
                    } else {
                        headToPosition = headToPosition + 180;
                    }
                    headToPosition = (shootTowerNoCorrectPoint == null ? headToPosition : shootTowerNoCorrectPoint.headToPosition);
                    double towerTopHead = shootSide > 1 ? headToPosition : currentHead;
                    returnTowerTop(headToPosition, towerTopHead, shootTowerNoCorrectPoint == null ? rightFrontPoint.moveDistanceInMeters : shootTowerNoCorrectPoint.moveDistanceInMeters);
                    shootTowerNoCorrectPoint = null;
                }
                stagePrefix = basicStagePrefix + "右前侧";
                Log.i(TAG, stagePrefix + "¥¥¥结束");
            } else {
                Log.w(TAG, stagePrefix + " 右前侧路径安全检查不通过，放弃拍摄");
                notifyPathSafetyFail("右前侧");
                rightFrontShot = true;
            }
        }
    }

    /**
     * 拍摄塔头和塔全貌
     */
    private void shootTowerPanoramaAndHead() throws InterruptedException {
        if (!peiWangNavHandler.getCurrentTowerShotStrategy().shootPanorama && !peiWangNavHandler.getCurrentTowerShotStrategy().shootHead) {
            return;
        }
        PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.goto_tower_back);//语音
        // 检查是否正在退出自适应
        if (PeiWangNavHandler.getInstance().isExiting()) {
            Log.i(TAG, stagePrefix + " shootTowerPanoramaAndHead，detected exiting state, abort");
            return;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootPanorama) {
            PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("塔全貌");
            stagePrefix = basicStagePrefix + "拍塔全貌 ";
            Log.i(TAG, stagePrefix + " 后移距离为：" + towerPanoramaPoint.moveDistanceInMeters);
            LocationCoordinate3D targetPos = new LocationCoordinate3D(towerPanoramaPoint.shootPointLocation.getLatitude(), towerPanoramaPoint.shootPointLocation.getLongitude(), towerTopAbsAltD);
            List<Integer> canPassList = checkPathSafetyByHRef(Collections.singletonList(targetPos));
            if (!canPassList.contains(1)) {
                Log.i(TAG, stagePrefix + " 塔全貌路径安全检查通过，执行拍摄");
                float shotTowerGimbalPitch = peiWangNavHandler.getCurrentTowerShotStrategy().towerType == TowerType.zhi_xian_ta.towerType ? -35 : -45;
                Log.i(TAG, stagePrefix + "¥¥¥开始");
                shootAndRectifyTowerPanorama(towerPanoramaPoint, shotTowerGimbalPitch, "塔全貌");
                Log.i(TAG, stagePrefix + "¥¥¥结束");
                towerPanoramaShot = true;
            } else {
                Log.w(TAG, stagePrefix + " 塔全貌路径安全检查不通过，放弃拍摄");
                notifyPathSafetyFail("塔全貌");
            }
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootHead) {
            stagePrefix = basicStagePrefix + "拍塔头";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            LocationCoordinate3D targetPos = new LocationCoordinate3D(towerHeadPoint.shootPointLocation.getLatitude(), towerHeadPoint.shootPointLocation.getLongitude(), towerTopAbsAltD);
            List<Integer> canPassList = checkPathSafetyByHRef(Collections.singletonList(targetPos));
            if (!canPassList.contains(1)) {
                Log.i(TAG, stagePrefix + " 塔头路径安全检查通过，执行拍摄");
                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("塔头");
                float shotHeadGimbalPitch = peiWangNavHandler.getCurrentTowerShotStrategy().towerType == TowerType.zhi_xian_ta.towerType ? -45 : -60;
                shootAndRectifyTowerHead(towerHeadPoint, shotHeadGimbalPitch, "塔头");
                Log.i(TAG, stagePrefix + " ¥¥¥结束");
                towerHeadShot = true;

                lastCalculateHTime = System.currentTimeMillis();
                towerTopCenterResult = currentLineTowerTaskData.getTowerTopCenterResult();
                if (!AiriaDroneController.INSTANCE.isInSimulation()) {
                    lastCalculateHTime = System.currentTimeMillis();
                    long loopStartTime = System.currentTimeMillis();
                    while (!isHeightToTowerOK) {
                        long totalLostTime = System.currentTimeMillis() - loopStartTime;
                        if (totalLostTime > 3500L) {
                            hover();
                            Log.i(TAG, stagePrefix + " 从循环开始超过3500ms未完成塔高计算，超时退出");
                            noFoundHead = true;
                            break;
                        }
                        calculateHeightToTowerTop(new ArrayList<>(tmpResultList), width, height);
                        if (noFoundHead) {
                            break;
                        }
                        sleep(100, "等待计算塔高被中断");
                    }

                    lastCalculateHTime = System.currentTimeMillis();
                    loopStartTime = System.currentTimeMillis();
                    while (!isTowerHeadOK) {
                        long totalLostTime = System.currentTimeMillis() - loopStartTime;
                        if (totalLostTime > 3500L) {
                            hover();
                            Log.i(TAG, stagePrefix + " 从循环开始超过3500ms未完成塔头高度计算，超时退出");
                            noFoundHead = true;
                            break;
                        }
                        if (noFoundHead) {
                            Log.i(TAG, stagePrefix + " 塔头未识别到");
                            break;
                        }
                        calculateHeightToTowerHead(new ArrayList<>(tmpResultList), width, height);
                        sleep(100, "等待计算塔头高度被中断");
                    }
                }
            } else {
                Log.w(TAG, stagePrefix + " 塔头路径安全检查不通过，放弃拍摄");
                notifyPathSafetyFail("塔头");
            }
        }
        if (!isPointMove) {
            //飞回塔顶
            stagePrefix = basicStagePrefix + "飞回塔顶";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            rotateAircraftHead(currentHead, 100_000 + System.currentTimeMillis());
            AiriaRcButtonController.gimbalCenter();
            if (peiWangNavHandler.getCurrentTowerShotStrategy().shootHead) {
                moveForward(ShotDistanceToTowerInM);
            } else {
                moveForward(towerPanoramaPoint.moveDistanceInMeters);
            }
            Log.i(TAG, stagePrefix + "¥¥¥结束");
        }
    }

    private void getPlannedAllFlyPointLocations() {
        towerPanoramaPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), ShotDistanceToTowerInM * 3, getFixedIncludedAngle(currentHead - 180)), getFixedIncludedAngle(currentHead), getFixedIncludedAngle(currentHead - 180), ShotDistanceToTowerInM * 3);
        Log.i(TAG, stagePrefix + ",塔全貌的计划点位信息：" + towerPanoramaPoint);
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootPanorama) {
            towerHeadPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), ShotDistanceToTowerInM, getFixedIncludedAngle(currentHead - 180)), getFixedIncludedAngle(currentHead), getFixedIncludedAngle(currentHead), ShotDistanceToTowerInM * 2);
            Log.i(TAG, stagePrefix + ",拍塔头的计划点位信息：" + towerHeadPoint);
        } else {
            towerHeadPoint = TowerShootPointLocation.getTowerShootPointLocation(getTargetPoint(towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon(), ShotDistanceToTowerInM, getFixedIncludedAngle(currentHead - 180)), getFixedIncludedAngle(currentHead), getFixedIncludedAngle(currentHead - 180), ShotDistanceToTowerInM);
            Log.i(TAG, stagePrefix + ",拍塔头的计划点位信息：" + towerHeadPoint);
        }


        //2.计算进出线中间线角度
        double centerAngle = getFixedIncludedAngle((nextTowerDirectionAngle + preTowerDirectionAngle) / 2);
        double leftMoveDirecton;
        double rightMoveDirecton;
        //3.通过计算补角获得左右侧角度
        if (nextTowerDirectionAngle - centerAngle < 0) {
            rightMoveDirecton = centerAngle;
            leftMoveDirecton = getFixedIncludedAngle(centerAngle - 180);
        } else {
            leftMoveDirecton = centerAngle;
            rightMoveDirecton = getFixedIncludedAngle(centerAngle + 180);
        }
        Log.i(TAG, stagePrefix + "塔号牌默认位置方向 leftMoveDirecton=" + leftMoveDirecton + ",rightMoveDirecton=" + rightMoveDirecton + ",nextTowerDirectionAngle=" + nextTowerDirectionAngle + ",preTowerDirectionAngle=" + preTowerDirectionAngle);

        leftShootTowerNoPoint = TowerShootPointLocation.getTowerShootPointLocation(
                getTargetPoint(
                        towerTopPointSimpleData.getLat(),
                        towerTopPointSimpleData.getLon(),
                        noSideDistance,
                        leftMoveDirecton
                ),
                getFixedIncludedAngle(leftMoveDirecton + 180),
                leftMoveDirecton,
                noSideDistance
        );
        Log.i(TAG, stagePrefix + ",拍左侧塔号牌的计划点位信息：" + leftShootTowerNoPoint);
        rightShootTowerNoPoint = TowerShootPointLocation.getTowerShootPointLocation(
                getTargetPoint(
                        towerTopPointSimpleData.getLat(),
                        towerTopPointSimpleData.getLon(),
                        noSideDistance,
                        rightMoveDirecton
                ),
                getFixedIncludedAngle(rightMoveDirecton + 180),
                rightMoveDirecton,
                noSideDistance
        );
        Log.i(TAG, stagePrefix + ",拍右侧塔号牌的计划点位信息：" + rightShootTowerNoPoint);
        double moveDistanceInMeters = ShotDistanceToTowerInM * 1.415;
        BaseAngles baseAngles = new BaseAngles(currentHead, currentAntiHead, nextTowerDirectionAngle, nextAntiAngle, preTowerDirectionAngle, preAntiAngle);
        DiagonalShotConfig diagonalShotConfig = new DiagonalShotConfig(ShotDistanceToTowerInM, moveDistanceInMeters, 0.2, -20, 10, 55);

        leftFrontPoint = WayPointKit.getDiagonalShotPoint(towerTopPointSimpleData, peiWangNavHandler.getCurrentTowerShotStrategy(), baseAngles, diagonalShotConfig, shootKeypointPitch, true, true).toPoint();
        leftMiddlePoint = WayPointKit.getMiddlePoint(towerTopPointSimpleData, peiWangNavHandler.getCurrentTowerShotStrategy(), baseAngles, diagonalShotConfig, shootKeypointPitch, true).toPoint();
        leftBackPoint = WayPointKit.getDiagonalShotPoint(towerTopPointSimpleData, peiWangNavHandler.getCurrentTowerShotStrategy(), baseAngles, diagonalShotConfig, shootKeypointPitch, true, false).toPoint();

        rightFrontPoint = WayPointKit.getDiagonalShotPoint(towerTopPointSimpleData, peiWangNavHandler.getCurrentTowerShotStrategy(), baseAngles, diagonalShotConfig, shootKeypointPitch, false, true).toPoint();
        rightMiddlePoint = WayPointKit.getMiddlePoint(towerTopPointSimpleData, peiWangNavHandler.getCurrentTowerShotStrategy(), baseAngles, diagonalShotConfig, shootKeypointPitch, false).toPoint();
        rightBackPoint = WayPointKit.getDiagonalShotPoint(towerTopPointSimpleData, peiWangNavHandler.getCurrentTowerShotStrategy(), baseAngles, diagonalShotConfig, shootKeypointPitch, false, false).toPoint();

    }

    private void checkShootSideCount() {
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftFront) {
            shootSide++;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightBack) {
            shootSide++;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftMiddle) {
            shootSide++;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightMiddle) {
            shootSide++;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightFront) {
            shootSide++;
        }
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftBack) {
            shootSide++;
        }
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
                if (peiWangNavHandler.getCurrentTowerShotStrategy().shootRightFront ||
                        peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftFront ||
                        peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftMiddle ||
                        peiWangNavHandler.getCurrentTowerShotStrategy().shootRightMiddle ||
                        peiWangNavHandler.getCurrentTowerShotStrategy().shootLeftBack ||
                        peiWangNavHandler.getCurrentTowerShotStrategy().shootRightBack) {
                    rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, 0, System.currentTimeMillis() + 30_000L);
                    moveForward(offsetDis2NextNearTower);
                } else {
                    rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, 0, System.currentTimeMillis() + 30_000L);
                    moveForward(offsetDis2NextNearTower);
                }
            }
            Log.i(TAG, stagePrefix + ",下一级塔在附近，前进到该塔上方");
        }
    }

    private void returnTowerTop(double headToPosition, double towerCenterHead, double moveDistanceInMeters) throws InterruptedException {
        Log.i(TAG, stagePrefix + " returnTowerTop 前进方向的机头角度:" + headToPosition + ";到塔顶的机头角度：" + towerCenterHead + "，飞行距离：" + moveDistanceInMeters);
        //往前走时云台朝前
        rotateAircraftHeadAndGimbalPitch(headToPosition, 0, 30_000 + System.currentTimeMillis());
        moveForward(moveDistanceInMeters);
        rotateAircraftHead(towerCenterHead, 100_000 + System.currentTimeMillis());
    }


    private void waitLocationSafetyFixed() throws InterruptedException {
        if (isLocationSafetyChecked) {
            return;
        }
        stagePrefix = stageDescription() + " 安全位置纠正阶段 ";
        if (manualTargetPathData == null || manualTargetPathData.endTime < locationSafetyCheckStartTime) {
            if (System.currentTimeMillis() - locationSafetyCheckStartTime > 3000) {
                Log.i(TAG, stagePrefix + " 超过3秒一直未辅助，判定位置安全");
                isLocationSafetyChecked = true;
            }
        }
        if (manualTargetPathData != null && manualTargetPathData.endTime > locationSafetyCheckStartTime) {
            if (System.currentTimeMillis() - manualTargetPathData.endTime > 2000) {
                Log.i(TAG, stagePrefix + " 超过2秒未继续辅助，判定位置安全");
                isLocationSafetyChecked = true;
            }
        }
        if (isLocationSafetyChecked) {
            Log.i(TAG, stagePrefix + " 位置安全,无需再辅助");
            peiWangNavHandler.handleManualHelpTypeSet(getManualType());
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

    private int gimbalPitch4FindNextTower() {
        return -15;
    }

    private void shootAndRectifyTowerPanorama(TowerShootPointLocation towerShootPointLocation, float shootAngle, String devicePartName) throws InterruptedException {
        needDrawAiResult = false;
        /*if (isPointMove) {
            moveTargetPointByVelocity(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude());
        } else {
            rotateAircraftHeadAndGimbalPitch(towerShootPointLocation.headToPosition, 0, 30_000 + System.currentTimeMillis());
            moveForward(towerShootPointLocation.moveDistanceInMeters);
        }
        if (isPointMove) {
            needDrawAiResult = true;
            rotateAircraftHeadAndRectify(towerShootPointLocation.shootTowerYaw, shootAngle +
                    (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown ? 0 : -10), 6, 13, 14);
        } else {
            rotateAircraftHeadAndGimbalPitch(towerShootPointLocation.shootTowerYaw, shootAngle +
                    (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown ? 0 : -10), 30_000 + System.currentTimeMillis());
            needDrawAiResult = true;
            rectifyIdentifiedMultiTarget(tmpResultList, 6, 13, 14);
        }*/
        double targetGimbalPitch = shootAngle + (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown ? 0 : -10);
        checkAndUavToTarget(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, towerShootPointLocation.shootTowerYaw, targetGimbalPitch);
        needDrawAiResult = true;
        rectifyIdentifiedMultiTarget(tmpResultList, 6, 13, 14);
        PointSimpleData pointSimpleData = getCurrentPointSimpleData(devicePartName, true, null);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
    }

    private void shootAndRectifyTowerHead(TowerShootPointLocation towerShootPointLocation, float shootAngle, String devicePartName) throws InterruptedException {
        float targetPitch = shootAngle + (peiWangNavHandler.getCurrentTowerShotStrategy().flyDown ? 0 : -10);
        needDrawAiResult = false;
        /*if (isPointMove) {
            TargetMoveConfig targetMoveConfig = new TargetMoveConfig.Builder().gimbalPitchWhenForward(targetPitch)
                    .build();

            moveTargetPointByVelocity(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, targetMoveConfig);
        } else {
            rotateAircraftHeadAndGimbalPitch(towerShootPointLocation.headToPosition, targetPitch, 30_000 + System.currentTimeMillis());
            moveForward(towerShootPointLocation.moveDistanceInMeters);
        }
        rotateAircraftHeadAndGimbalPitch(towerShootPointLocation.shootTowerYaw, targetPitch, 30_000 + System.currentTimeMillis());*/
        checkAndUavToTarget(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, towerShootPointLocation.shootTowerYaw, targetPitch);
        needDrawAiResult = true;
        rectifyIdentifiedTarget(tmpResultList, false, 6);
        PointSimpleData pointSimpleData = getCurrentPointSimpleData(devicePartName, true, null);
        String result = AiriaCamera.shootPhotoSyncBetter();
        if (result != null) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result);
            return;
        }
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
        refreshCurrentCount();
    }

    /**
     * 转机头的同时，在机头即将到位时，开始纠偏(仅pitch)，适用于云台yaw不需要调整的情况
     */
    public void rotateAircraftHeadAndRectify(double targetYaw, float targetPitch, int topLabels, int... bottomLabels) throws InterruptedException {
        try {
            checkSpeedControl();
            long startTime = -1;
            long crtTime = -1;

            long deadlineInMs = 30_000 + System.currentTimeMillis();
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
                boolean yawTargetMeet = (Math.abs(currentYawError) < 1.5);
                boolean gimbalPitchTargetMeet = Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < 4;
                if (gimbalPitchTargetMeet) {
                    gimbalAdjusted = true;
                }

                Float angleToCenterY = null;
                Result closedBottomResult = null;
                Result closedTopResult = null;
                if (yawAlmostMeet && tmpResultList != null && !tmpResultList.isEmpty()) {
                    if (copyResult == null) {
                        copyResult = new ArrayList<>(tmpResultList);
                    } else {
                        copyResult.clear();
                        copyResult.addAll(tmpResultList);
                    }
                    for (int i = 0; i < copyResult.size(); i++) {
                        Result cacheResult = copyResult.get(i);
                        if (bottomLabels != null) {
                            for (int i1 = 0; i1 < bottomLabels.length; i1++) {
                                int label = bottomLabels[i1];
                                if (cacheResult.label == label) {
                                    if (closedBottomResult == null) {
                                        closedBottomResult = cacheResult;
                                    } else if (cacheResult.notOnEdgeAndCloserToBottomThan(closedBottomResult, width)) {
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
                    } else if (closedBottomResult != null) {
                        long timeLast = crtTime - startTime;
                        // 云台每隔1秒调整一次
                        if (timeLast > 900) {
                            startTime = crtTime;

                            float centerOffsetY = height / 2f - closedBottomResult.getCenterY();
                            if (closedTopResult != null) {
                                centerOffsetY = height / 2f - ((closedBottomResult.y2 + closedTopResult.y1) / 2f);
                            }
                            if (Math.abs(centerOffsetY) > 20) {
                                angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                            }
                            float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
                            boolean isZoom = AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA;
                            if (angleToCenterY != null) {
                                AiriaCamera.rotateGimbal(angleToCenterY * (isZoom ? focalLengthKp : 1), 0f, true);
                            }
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
     * @param towerShootPointLocation 沿前进方向的机头角度，为了安全，需要机头方向与前进方向一致
     */
    private void shootRFLBDaoXianSide(TowerShootPointLocation towerShootPointLocation, double headToShotDaoXian, String keyPointName, String daoXianName, boolean isCanDown) throws InterruptedException {
        String currentStagePrefix = stagePrefix + "-";
        needDrawAiResult = false;
        /*if (isPointMove) {
            //转向点位并飞向点位
            stagePrefix = currentStagePrefix + " 精准飞往点位 ";
            boolean moveTarget = moveTargetPointByVelocity(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude());
            if (!moveTarget) {
                Log.e(TAG, stagePrefix + "shootRFLBDaoXianSide 前方障碍物距离比目标位置近，无法飞行");
                ToastUtils.setResultToToast("前方障碍物距离比目标位置近，无法飞行拍照！");
                return;
            }
        } else {
            //往前走时云台朝前
            stagePrefix = currentStagePrefix + " 粗略飞往点位 ";
            rotateAircraftHeadAndGimbalPitch(towerShootPointLocation.headToPosition, 0, 30_000 + System.currentTimeMillis());
            boolean moveTarget = moveForward(towerShootPointLocation.moveDistanceInMeters);
            if (!moveTarget) {
                Log.e(TAG, stagePrefix + "shootRFLBDaoXianSide 前方障碍物距离比目标位置近，无法飞行");
                ToastUtils.setResultToToast("前方障碍物距离比目标位置近，无法飞行拍照！");
                return;
            }
        }*/
        int shootFlyDownKeyPointType = peiWangNavHandler.getCurrentTowerShotStrategy().shootFlyDownKeyPointType;
        double gimbalPitch = -50;
        /*if (shootFlyDownKeyPointType == 2) {
            gimbalPitch = -90;
        }*/
        if (shootKeypointDownHeight != 0.0) {
            gimbalPitch = shootKeypointPitch;
        }
        checkAndUavToTarget(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude(), AiriaDroneStatus.getDroneStatus().relativeAlt, towerShootPointLocation.shootTowerYaw, gimbalPitch);
        double towerTopDistance = AiriaDroneStatus.getDroneStatus().relativeAlt;
        if (shootFlyDownKeyPointType > 0 && isCanDown) {
            stagePrefix = currentStagePrefix + "拍摄横担前检查下降位置安全阶段";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            //rotateAircraftHeadAndGimbalPitch(towerShootPointLocation.shootTowerYaw, -90, 10_000 + System.currentTimeMillis());
            /*if (shootFlyDownKeyPointType == 2) {
                checkLocationSafe();
            }*/
            PointSimpleData pointSimpleData = getCurrentPointSimpleData("安全点", false, towerTopPointSimpleData.getAlt());
            currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
            Log.i(TAG, stagePrefix + "¥¥¥结束");
            stagePrefix = currentStagePrefix + "拍横担阶段";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            //如果是第一次下降则边识别边下降记录拍照点位的下降距离和云台角度当已经执行过识别下降的逻辑后直接调整云台下降对应高度纠偏拍照
            if (shootKeypointDownHeight != 0.0) {
                stagePrefix = currentStagePrefix + "拍横担阶段 利用另一侧参数下降";
                //AiriaCamera.forceRotateGimbal(-90);
                moveUpByVelocityCheckObstacle(-shootKeypointDownHeight, 0.2, 30_000 + System.currentTimeMillis());
                //rotateGimbalPitch(shootKeypointPitch);
                needDrawAiResult = true;
                rectifyIdentifiedTarget(tmpResultList, true, 6);
            } else {
                stagePrefix = currentStagePrefix + "拍横担阶段 边识别边下降";
                //rotateGimbalPitchSync(-50);
                needDrawAiResult = true;
                GIMBAL_LIMIT_TO_SHOOT_HEAD = (int) peiWangNavSetting.getGimbalPitchForShotFourSide();
                downToTarget(6, GIMBAL_LIMIT_TO_SHOOT_HEAD, "塔头");
                sleep(600, "侧边下降结束等待云台到位");
                rectifyIdentifiedTarget(tmpResultList, true, 6);
                shootKeypointDownHeight = towerTopDistance - AiriaDroneStatus.getDroneStatus().relativeAlt;
                shootKeypointPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
                Log.i(TAG, stagePrefix + "塔侧塔头放置中心 下降距离：" + shootKeypointDownHeight + "拍摄绝缘子：" + shootKeypointPitch);
            }
        } else {
            stagePrefix = currentStagePrefix + "拍横担阶段 不下降";
            //rotateAircraftHeadAndGimbalPitch(towerShootPointLocation.shootTowerYaw, -50, 30_000 + System.currentTimeMillis());
            needDrawAiResult = true;
            rectifyIdentifiedTarget(tmpResultList, true, 6);
            shootKeypointDownHeight = towerTopDistance - AiriaDroneStatus.getDroneStatus().relativeAlt;
            shootKeypointPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
        }
        shootKeypointHead = (float) AiriaDroneStatus.getDroneStatus().aircraftYaw;
        Log.i(TAG, stagePrefix + "拍摄绝缘子横担 云台俯仰角度：" + AiriaDroneStatus.getDroneStatus().gimbalPitch);
        PointSimpleData pointSimpleData1 = getCurrentPointSimpleData(keyPointName + (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1 ? "1" : ""), true, null);
        String result1 = AiriaCamera.shootPhotoSyncBetter();
        if (result1 != null) {
            Log.i(TAG, stagePrefix + "¥¥¥失败 " + result1);
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
            onError(result1);
            return;
        }
        Log.i(TAG, stagePrefix + "¥¥¥结束");
        currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData1);
        refreshCurrentCount();
        if (peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount > 1) {
            stagePrefix = currentStagePrefix + "横担分层补拍阶段";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            double step = -24f / peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount;
            for (int i = 1; i < peiWangNavHandler.getCurrentTowerShotStrategy().towerSideShotCount; i++) {
                sleep(500, stagePrefix + "等待被中断1");
                AiriaCamera.rotateGimbalSync((float) step, null, true);
                sleep(600, stagePrefix + "等待被中断2");
                PointSimpleData pointSimpleData2 = getCurrentPointSimpleData(keyPointName + (i + 1), true, null);
                String result2 = AiriaCamera.shootPhotoSyncBetter();
                if (result2 != null) {
                    PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                    onError(result2);
                    return;
                }
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData2);
                refreshCurrentCount();
            }
            Log.i(TAG, stagePrefix + "¥¥¥结束");
        }
        //起始塔不拍"小号侧通道"，终端塔不拍"大号侧通道"
        if (!(Arrays.toString(peiWangNavHandler.getCurrentTowerShotStrategy().attribute_types).contains("1")
                && "小号侧通道".equals(daoXianName))
                && !(Arrays.toString(peiWangNavHandler.getCurrentTowerShotStrategy().attribute_types).contains("2")
                && "大号侧通道".equals(daoXianName))) {
            stagePrefix = currentStagePrefix + "拍" + daoXianName;
            PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(daoXianName);
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            rotateAircraftHeadAndGimbalPitch(headToShotDaoXian, -10, 30_000 + System.currentTimeMillis());
            needDrawAiResult = true;
            PointSimpleData pointSimpleData3 = getCurrentPointSimpleData(daoXianName, true, null);
            String result3 = AiriaCamera.shootPhotoSyncBetter();
            if (result3 != null) {
                PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                onError(result3);
                return;
            }
            currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData3);
            refreshCurrentCount();
            Log.i(TAG, stagePrefix + "¥¥¥结束");
        }

        //拍摄塔上设备
        if (peiWangNavSetting.isNeedShootDevice() && peiWangNavHandler.getCurrentTowerShotStrategy().shootBianYaQi) {
            PeiWangNavHandler.getInstance().setShootTowerDevice(true);//调整位置
            stagePrefix = currentStagePrefix + "调整位置拍塔上设备";
            PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("调整位置拍塔上设备");
            TowerShootPointLocation deviceShootPointLocation;
            boolean rightOfTower = keyPointName.contains("右");
            if (rightOfTower) {
                deviceShootPointLocation = rightShootTowerNoPoint;
            } else {
                deviceShootPointLocation = leftShootTowerNoPoint;
            }
            LocationCoordinate3D deviceShootPointLocationPos = new LocationCoordinate3D(deviceShootPointLocation.shootPointLocation.getLatitude(), deviceShootPointLocation.shootPointLocation.getLongitude(), alt());
            List<Integer> canPassList = checkPathSafetyByVRef(Collections.singletonList(deviceShootPointLocationPos));
            if (!canPassList.contains(1)) {
                Log.i(TAG, stagePrefix + " 塔上设备路径安全检查通过，调整位置");
                double diffDistance = GpsUtils.distance(lat(isFixedRtk()), lng(isFixedRtk()), deviceShootPointLocation.shootPointLocation.getLatitude(), deviceShootPointLocation.shootPointLocation.getLongitude());
                Log.i(TAG, stagePrefix + "diffDistance=" + diffDistance);
                if (diffDistance > 0.5) {
                    if (isPointMove) {
                        moveTargetPointByVelocity(
                                deviceShootPointLocation.shootPointLocation.getLatitude(),
                                deviceShootPointLocation.shootPointLocation.getLongitude()
                        );
                    } else {
                        rotateAircraftHeadAndGimbalPitch(
                                deviceShootPointLocation.headToPosition,
                                0f,
                                30000 + System.currentTimeMillis()
                        );
                        moveForward(deviceShootPointLocation.moveDistanceInMeters);
                    }
                }

            } else {
                Log.w(TAG, stagePrefix + " 塔上设备路径安全检查不通过，放弃调整位置");
                notifyPathSafetyFail((rightOfTower ? "右侧" : "左侧") + "塔上设备", "跳过调整位置");
            }
            rotateAircraftHead(
                    deviceShootPointLocation.shootTowerYaw,
                    30000 + System.currentTimeMillis()
            );

            stagePrefix = currentStagePrefix + "拍塔上设备阶段";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍塔上设备");
            shotSheBeiResultDataList.clear();
            safePoint = null;
            //TODO 暂时先不进行下降拍塔上设备，等雷达计算出下降安全高度再进行下降
            if (/*peiWangNavHandler.getCurrentTowerShotStrategy().shootFlyDownKeyPointType > 0*/false) {
                AiriaCamera.Companion.rotateGimbalSync(-90f, null, false);
                chooseDownToShootSheBei(currentStagePrefix);
                Log.i(TAG, stagePrefix + "是否下降拍塔上设备=" + (peiWangNavSetting.getDownToShootSheBei() == 1));
                if (peiWangNavSetting.getDownToShootSheBei() == 0) {
                    stagePrefix = currentStagePrefix + "不下降拍-";
                    AiriaCamera.Companion.rotateGimbalSync(PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().deviceGimbalPitch, null, false);
                    shootTaShangSheBei();
                } else if (peiWangNavSetting.getDownToShootSheBei() >= 1) {
                    stagePrefix = currentStagePrefix + "下降拍-";
                    AiriaCamera.Companion.rotateGimbalSync(-90f, null, false);
                    if (peiWangNavSetting.getDownToShootSheBei() == 2) {
                        stagePrefix = stagePrefix + " 检查下降位置安全阶段";
                        Log.i(TAG, stagePrefix + "¥¥¥开始");
                        checkLocationSafe();
                        Log.i(TAG, stagePrefix + "¥¥¥结束");
                    } else {
                        Log.i(TAG, stagePrefix + " 直接下降拍");
                    }
                    PointSimpleData pointSimpleData =
                            getCurrentPointSimpleData("安全点", false, null);
                    currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                    needDrawAiResult = true;

                    stagePrefix = currentStagePrefix + "下降拍-查找设备阶段-";
                    AiriaCamera.Companion.rotateGimbalSync(PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().deviceGimbalPitch, null, false, 1.5f);
                    findSheBei();
                    if (sheBeiResultDataList.isEmpty()) {
                        Log.i(TAG, stagePrefix + " 未识别到塔上设备，无需拍照");
                        ToastUtils.setResultToToast("未识别到塔上设备，无需拍照");
                    } else {
                        stagePrefix = currentStagePrefix + "下降拍塔上设备-下降阶段-";
                        downToDeviceTarget(GIMBAL_LIMIT_TO_SHOOT_SHEBEI);
                        stagePrefix = currentStagePrefix + "下降拍塔上设备-拍摄阶段-";
                        downShootTaShangSheBei();
//                        //下降到第一个塔设备之后再进行不下降扫描并拍摄下面的设备
                        checkDownTaShangSheBei();
                        safePoint = getCurrentPointSimpleData("安全点", false, null);
                    }
                }
            } else {
                stagePrefix = currentStagePrefix + "不下降拍塔上设备阶段-";
                AiriaCamera.Companion.rotateGimbalSync(PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().deviceGimbalPitch, null, false, 1.5f);
                shootTaShangSheBei();
            }
            stagePrefix = currentStagePrefix + "拍塔上设备阶段-";
            Log.i(TAG, stagePrefix + "¥¥¥结束");
        }
        if (peiWangNavSetting.isNeedShootTowerNo() && peiWangNavHandler.getCurrentTowerShotStrategy().shootTowerNo) {
            PeiWangNavHandler.getInstance().setShootTowerDevice(false);
            stagePrefix = currentStagePrefix + "拍塔号牌-";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            shotTowerNoResultDataList.clear();
            PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍塔号牌");
            shootTowerNo(towerShootPointLocation.moveDistanceInMeters, keyPointName.contains("右"), currentStagePrefix);
            //如果下降后移动了，需要返回初始位置再上升
            if (safePoint != null) {
                moveTargetPointByVelocity(safePoint.getLat(), safePoint.getLon(), 0, true, true);
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(safePoint);
            }
            Log.i(TAG, stagePrefix + "¥¥¥结束");
        }
        PeiWangNavHandler.getInstance().setShootTowerDevice(false);
        double upDistance = towerTopDistance - AiriaDroneStatus.getDroneStatus().relativeAlt;
        Log.i(TAG, stagePrefix + ",拍摄完毕，一侧共下降了" + upDistance + "米");
        if (peiWangNavHandler.getCurrentTowerShotStrategy().shootFlyDownKeyPointType > 0) {
            //拍完后上升
            stagePrefix = currentStagePrefix + "下降拍完-上升阶段";
            Log.i(TAG, stagePrefix + "¥¥¥开始");
            moveUpByVelocity(upDistance, 0.2, 30_000 + System.currentTimeMillis());
            PointSimpleData pointSimpleData4 = getCurrentPointSimpleData("安全点", false, towerTopPointSimpleData.getAlt());
            currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData4);
            stagePrefix = currentStagePrefix + "下降拍完-上升阶段";
            Log.i(TAG, stagePrefix + "¥¥¥结束");
        }
    }

    // -1：未尝试拍摄；0：尝试拍摄，但是没有找到；1：尝试拍摄并拍摄成功
    private int towerLeftShotTowerNo = -1;
    private int towerRightShotTowerNo = -1;

    // 杆塔两侧是否均拍摄塔号牌，默认一边拍摄完毕，就不拍摄另一边
    private boolean towerNoShootBothSide = false;


    private void shootTowerNo(double sideShootDistance, boolean rigthOfTower, String crtStagePrefix) throws InterruptedException {
        if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noStrategy == 1) {
            shootTowerNo6(sideShootDistance, rigthOfTower, crtStagePrefix);
        } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noStrategy == 2) {
            shootTowerNo1(sideShootDistance, rigthOfTower, crtStagePrefix);
        }
    }


    private boolean shotStrategyIsTest = BuildConfig.DEBUG && false;

    //下降拍塔号牌高度
    private double downHeightForNo = 2.0;

    //拍塔号牌云台角度
    private float gambalPitchForNo = -60f;

    //拍塔号牌侧边距离
    private double noSideDistance = 4.0;

    /**
     * 广角8k拍塔号牌
     * 1.到达指定点位
     * 2.确认是否下降
     * 3.下降到横担下方2米位置
     * 4.对着塔号牌纠偏拍照
     * 5.不下降变焦拍摄
     */
    private void shootTowerNo1(
            double sideShootDistance,
            boolean rigthOfTower,
            String crtStagePrefix
    ) throws InterruptedException {

        if (towerLeftShotTowerNo == 1 || towerRightShotTowerNo == 1) {
            Log.i(TAG, "塔号牌已拍");
            return;
        }

        if (rigthOfTower && towerRightShotTowerNo == 1) {
            Log.i(TAG, stagePrefix + "右侧塔号牌已拍");
            return;
        }
        if (!rigthOfTower && towerLeftShotTowerNo == 1) {
            Log.i(TAG, stagePrefix + "左侧塔号牌已拍");
            return;
        }


        if (rigthOfTower && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[3] == 0 && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[4] == 0 && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[5] == 0) {
            Log.i(TAG, stagePrefix + "右侧不用拍塔号牌");
            return;
        }
        if (!rigthOfTower && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[0] == 0 && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[1] == 0 && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[2] == 0) {
            Log.i(TAG, stagePrefix + "左侧不用拍塔号牌");
            return;
        }


        //调整位置
        stagePrefix = basicStagePrefix + " 调整位置拍摄塔号牌";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("调整位置拍摄塔号牌");
        TowerShootPointLocation towerShootPointLocation = null;
        if (rigthOfTower) {
            if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[3] == 1) {
                //使用拍绝缘子的点位
                towerShootPointLocation = rightFrontPoint;
            } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[4] == 1) {
                towerShootPointLocation = rightShootTowerNoPoint;
            } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[5] == 1) {
                //使用拍绝缘子的点位
                towerShootPointLocation = rightBackPoint;
            } else {
                Log.w(TAG, stagePrefix + "点位不对");
                return;
            }
        } else {
            if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[0] == 1) {
                //使用拍绝缘子的点位
                towerShootPointLocation = leftFrontPoint;
            } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[1] == 1) {
                towerShootPointLocation = leftShootTowerNoPoint;
            } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[2] == 1) {
                //使用拍绝缘子的点位
                towerShootPointLocation = leftBackPoint;
            } else {
                Log.w(TAG, stagePrefix + "点位不对");
                return;
            }
        }


        if (isPointMove) {
            boolean moveTarget = moveTargetPointByVelocity(
                    towerShootPointLocation.shootPointLocation.getLatitude(),
                    towerShootPointLocation.shootPointLocation.getLongitude(),
                    AiriaDroneStatus.getDroneStatus().relativeAlt,
                    new TargetMoveConfig.Builder().gimbalPitchWhenForward(-15f)
                            .build()
            );
            if (!moveTarget) {
                Log.e(TAG, stagePrefix + "shootRFLBDaoXianSide 前方障碍物距离比目标位置近，无法飞行");
                ToastUtils.setResultToToast("前方障碍物距离比目标位置近，无法飞行拍照！");
                if (rigthOfTower) {
                    towerRightShotTowerNo = 2;
                } else {
                    towerLeftShotTowerNo = 2;
                }
                return;
            }
        } else {
            rotateAircraftHeadAndGimbalPitch(
                    towerShootPointLocation.headToPosition,
                    -15f,
                    30000 + System.currentTimeMillis()
            );
            moveForward(towerShootPointLocation.moveDistanceInMeters);
        }
        rotateAircraftHead(
                towerShootPointLocation.shootTowerYaw,
                30000 + System.currentTimeMillis()
        );


        //下降到距离塔底8m
        //目标点相对高度
        if (AiriaDroneController.INSTANCE.isInSimulation()) {
            currentTowerRelativeHeight = 11.0;
            towerHeadHeight = 0.75;
        }
        double differHeight = 2.0;
        if (towerHeadHeight != -1.0 && currentTowerRelativeHeight != -1.0) {
            double targetRltAlt = currentTowerRelativeHeight - towerHeadHeight - downHeightForNo;
            differHeight = AiriaDroneStatus.getDroneStatus().relativeAlt - targetRltAlt;
        }
        Log.i(
                TAG,
                "下降距离是 $differHeight 塔头高度是 $towerHeadHeight 塔顶相对高度是 $currentTowerRelativeHeight"
        );
        if (differHeight > 0.2) {
            //下降确认安全
            rotateGimbalPitchSync(-90f);
            stagePrefix = basicStagePrefix + "拍摄塔号牌是否下降确认阶段";
            chooseDownToShootTowerNo(differHeight);
        } else {
            peiWangNavSetting.setDownToShootNo(0);
        }

        boolean isShoot = false;
        if (peiWangNavSetting.getDownToShootNo() == 0) {
            stagePrefix = basicStagePrefix + "拍塔号牌-不下降";
            shootTowerNo5(sideShootDistance, rigthOfTower, crtStagePrefix);
            isShoot = true;
        } else if (peiWangNavSetting.getDownToShootNo() >= 1) {
            stagePrefix = basicStagePrefix + "拍塔号牌-下降";
            if (peiWangNavSetting.getDownToShootNo() > 1) {
                stagePrefix = stageDescription() + "拍摄塔号牌检查下降位置安全阶段";
                checkLocationSafe();
            }
            PointSimpleData pointSimpleData =
                    getCurrentPointSimpleData("安全点", false, null);
            currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);

            needDrawAiResult = true;
            moveUpByVelocityCheckObstacle(
                    -differHeight,
                    0.2,
                    30_000L + System.currentTimeMillis());
            //对中高部拍摄
            AiriaCamera.rotateGimbalSync(gambalPitchForNo, 0.0f, false);
        }

        int foundTimes = 2;
        while (foundTimes-- > 0) {
            if (identifyTowerNo(width, height)) {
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
                sleep(500, stagePrefix + "被中断");

                String result = AiriaCamera.shootPhotoSyncBetter();
                if (result != null) {
                    PeiWangNavHandler.getInstance().callForAlert(
                            MaicroVoice.ai_shoot_fail,
                            MaicroVoice.ai_shoot_fail.description
                    );
                    onError(result);
                    return;
                }
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                refreshCurrentCount();
                updateTowerNoShotState(rigthOfTower, 1);
                isShoot = true;
                break;
            } else {
                Log.i(TAG, stagePrefix + "向上转云台 $foundTimes");
                AiriaCamera.Companion.setFocalLengthByMultipleSync(5.0);
                AiriaCamera.rotateGimbalSync(10f, 0.0f, true);
                Thread.sleep(500);
            }
        }

        if (!isShoot) {
//            Log.i(TAG, stagePrefix + "未识别到塔号牌，手动补拍");
//            hover()
//            PeiWangNavHandler.getInstance().isTowerNoShotConfirm = false
//            //等待用户确认
//            PeiWangNavHandler.getInstance().handleTowerNoConfirm()
//            while (!PeiWangNavHandler.getInstance().isTowerNoShotConfirm) {
//                sleep(100, "等待用户确认拍摄塔号牌")
//            }
//            //进入手动拍摄塔号牌阶段
//            manualShotTowerNoStage =
//                    ManualShotTowerNoStage(AudioPlayer.mContext);
//            manualShotTowerNoStage ?.enter()
//            while (!(manualShotTowerNoStage !!.isDone())){
//                manualShotTowerNoStage ?.update(
//                        tmpResultList,
//                        width,
//                        height,
//                        20
//                );
//                sleep(20, "手动补拍阶段被中断")
//            }
//            //补拍后，添加补点到当前杆塔
//            currentLineTowerTaskData !!.getCurrentTowerAIPoints()
//                    .addAll(manualShotTowerNoStage !!.getAllPoints())
//            Log.d(
//                    TAG,
//                    stagePrefix + "补拍点位=" + JsonUtil.toJson(manualShotTowerNoStage ?.getAllPoints())
//            )

        }


        if (rigthOfTower) {
            towerRightShotTowerNo = 1;
        } else {
            towerLeftShotTowerNo = 1;
        }


    }

    /**
     * 识别塔号牌，并纠偏
     */
    private boolean identifyTowerNo(int width, int height) throws InterruptedException {
        long lostStartTime = System.currentTimeMillis();
        long deadlineInMs = System.currentTimeMillis() + 30000L;
        int founTowerNoTimes = 0;
        while (System.currentTimeMillis() < deadlineInMs) {
            sleep(100, stagePrefix + "被中断");
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result sheBeiResult = null;
            sheBeiResult = getCenterBottomResult(tmpResultList, 5);
            long crtTime = System.currentTimeMillis();
            if (sheBeiResult != null) {
                founTowerNoTimes++;
                lostStartTime = crtTime;
                Float centerOffsetY = height / 2f - sheBeiResult.getCenterY();
                Float angleDist = sheBeiResult.getCenterX() - width / 2f;
                Float focalLengthKp = 24.0f / AiriaCamera.Companion.getFocalLength();
                if (Math.abs(centerOffsetY) > 15) {
                    angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
                    angleToCenterY *= focalLengthKp;
                }
                if (Math.abs(angleDist) > 15) {
                    angleToCenterX = (float) (angleDist / width * yawAngleW);
                    angleToCenterX *= focalLengthKp;
                }
                if (angleToCenterY != null || angleToCenterX != null) {
                    // 变焦大倍数后，偏移量很小，所以容忍度要降低
                    AiriaCamera.rotateGimbalPreciselySync(angleToCenterY, angleToCenterX, true);
                }
                return true;

            } else {
                // 超过 800 ms未识别到目标
                if (crtTime - lostStartTime > 800L) {
                    return false;
                }
            }
        }
        return false;
    }


    /**
     * 到达指定位置，变焦拍塔号牌，
     * 未识别到，提示手动补拍
     */

    private void shootTowerNo6(
            double sideShootDistance,
            boolean rigthOfTower,
            String crtStagePrefix
    ) throws InterruptedException {
        if (towerLeftShotTowerNo == 1 || towerRightShotTowerNo == 1) {
            Log.i(TAG, "塔号牌已拍");
            return;
        }

        if (rigthOfTower && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[3] == 0 && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[4] == 0 && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[5] == 0) {
            Log.i(TAG, stagePrefix + "右侧不用拍塔号牌");
            return;
        }
        if (!rigthOfTower && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[0] == 0 && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[1] == 0 && PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[2] == 0) {
            Log.i(TAG, stagePrefix + "左侧不用拍塔号牌");
            return;
        }


        boolean isMoveDistance = false;
        //调整位置
        stagePrefix = stageDescription() + "拍塔号牌";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍塔号牌");
        TowerShootPointLocation towerShootPointLocation = null;
        if (rigthOfTower) {
            if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[3] == 1) {
                //使用拍绝缘子的点位
                towerShootPointLocation = rightFrontPoint;
            } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[4] == 1) {
                towerShootPointLocation = rightShootTowerNoPoint;
                isMoveDistance = true;
            } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[5] == 1) {
                //使用拍绝缘子的点位
                towerShootPointLocation = rightBackPoint;
            } else {
                Log.w(TAG, stagePrefix + "点位不对");
                return;
            }
        } else {
            if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[0] == 1) {
                //使用拍绝缘子的点位
                towerShootPointLocation = leftFrontPoint;
            } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[1] == 1) {
                towerShootPointLocation = leftShootTowerNoPoint;
                isMoveDistance = true;
            } else if (PeiWangNavHandler.getInstance().getCurrentTowerShotStrategy().noShootSide[2] == 1) {
                //使用拍绝缘子的点位
                towerShootPointLocation = leftBackPoint;
            } else {
                Log.w(TAG, stagePrefix + "点位不对");
                return;
            }
        }

        LocationCoordinate3D deviceShootPointLocationPos = new LocationCoordinate3D(towerShootPointLocation.shootPointLocation.getLatitude(), towerShootPointLocation.shootPointLocation.getLongitude(), alt());
        List<Integer> canPassList = checkPathSafetyByVRef(Collections.singletonList(deviceShootPointLocationPos));
        if (!canPassList.contains(1)) {
            Log.i(TAG, stagePrefix + " 塔号牌路径安全检查通过，调整位置");
            if (isPointMove) {
                boolean moveTarget = moveTargetPointByVelocity(
                        towerShootPointLocation.shootPointLocation.getLatitude(),
                        towerShootPointLocation.shootPointLocation.getLongitude(),
                        AiriaDroneStatus.getDroneStatus().relativeAlt,
                        new TargetMoveConfig.Builder().gimbalPitchWhenForward(-15f)
                                .build()
                );
                if (!moveTarget) {
                    Log.e(TAG, "shootRFLBDaoXianSide 前方障碍物距离比目标位置近，无法飞行");
                    ToastUtils.setResultToToast("前方障碍物距离比目标位置近，无法飞行拍照！");
                    if (rigthOfTower) {
                        towerRightShotTowerNo = 2;
                    } else {
                        towerLeftShotTowerNo = 2;
                    }
                    return;
                }
            } else {
                rotateAircraftHeadAndGimbalPitch(
                        towerShootPointLocation.headToPosition,
                        -15f,
                        30000 + System.currentTimeMillis()
                );
                moveForward(towerShootPointLocation.moveDistanceInMeters);
            }
        } else {
            Log.w(TAG, stagePrefix + " 塔号牌路径安全检查不通过，放弃调整位置");
            notifyPathSafetyFail((rigthOfTower ? "右侧" : "左侧") + "塔号牌", "跳过调整位置");
        }
        rotateAircraftHead(
                towerShootPointLocation.shootTowerYaw,
                30000 + System.currentTimeMillis()
        );

        stagePrefix = stageDescription() + "不下降拍塔号牌阶段";
        boolean isShot = shootTowerNo5(sideShootDistance, rigthOfTower, crtStagePrefix);

        if (rigthOfTower) {
            towerRightShotTowerNo = isShot ? 1 : 2;
        } else {
            towerLeftShotTowerNo = isShot ? 1 : 2;
        }
        if (!canPassList.contains(1) && isMoveDistance && !isPointMove) {
            rotateAircraftHeadAndGimbalPitch(getFixedIncludedAngle(towerShootPointLocation.headToPosition + 180), -15, 30000 + System.currentTimeMillis());
            moveForward(towerShootPointLocation.moveDistanceInMeters);
        }
    }

    //变焦镜头不能拍照
    private boolean isZoomBad = false;

    /**
     * 变焦拍塔号牌
     * 1.云台-65度，对着杆底纠偏
     * 2.放大到5倍，放大杆子宽到0.3占比
     * 3.发现塔号牌，纠偏放大塔号牌
     * 4.拍照
     * 5.恢复5倍焦距,向上两次转云台,再寻找塔号牌
     * 6.没有发现塔号牌,提示手动补拍
     */
    private boolean shootTowerNo5(
            double sideShootDistance,
            boolean rigthOfTower,
            String crtStagePrefix
    ) throws InterruptedException {
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍塔号牌");
        Log.i(TAG, stagePrefix + "¥¥¥开始");
        updateTowerNoShotState(rigthOfTower, 0);
        long startTime = System.currentTimeMillis();
        boolean isShoot = false;
        AiriaCamera.rotateGimbalSync(peiWangNavHandler.getCurrentTowerShotStrategy().gambalPitchForNo, null, false, 1f);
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
                if (isZoomBad) {
                    ToastUtils.setResultToToast("拍照成功标记");
                } else {
                    String result = AiriaCamera.shootPhotoSyncBetter();
                    if (result != null) {
                        PeiWangNavHandler.getInstance().callForAlert(
                                MaicroVoice.ai_shoot_fail,
                                MaicroVoice.ai_shoot_fail.description
                        );
                        onError(result);
                        return false;
                    }
                }


                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                refreshCurrentCount();
                updateTowerNoShotState(rigthOfTower, 1);
                Log.i(
                        TAG,
                        stagePrefix + "shoot tower no, suc, time: " + (System.currentTimeMillis() - startTime)
                );
                isShoot = true;

            }

            //改为只拍一次最下面的塔号牌，因为中段的塔号牌目前误识别率太高
            foundTimes++;
        } while (foundTimes < 1);

        if (!isShoot) {
            //Todo 未识别到，手动补拍, 飞行照片需要关联
//            Log.i(TAG, stagePrefix + "未识别到塔号牌，手动补拍");
//            hover();
//            PeiWangNavHandler.getInstance().isTowerNoShotConfirm = false;
//            //等待用户确认
//            PeiWangNavHandler.getInstance().handleTowerNoConfirm();
//            while (!PeiWangNavHandler.getInstance().isTowerNoShotConfirm) {
//                sleep(100, "等待用户确认拍摄塔号牌");
//            }
//            //进入手动拍摄塔号牌阶段
//            manualShotTowerNoStage =
//                    new ManualShotTowerNoStage();
//            manualShotTowerNoStage.enter();
//            while (!(manualShotTowerNoStage !!.isDone())){
//                manualShotTowerNoStage ?.update(
//                        tmpResultList,
//                        width,
//                        height,
//                        20
//                );
//                sleep(20, "手动补拍阶段被中断");
//            }
//            //补拍后，添加补点到当前杆塔
//            currentLineTowerTaskData.getCurrentTowerAIPoints()
//                    .addAll(manualShotTowerNoStage.getAllPoints());
//            Log.d(TAG, stagePrefix + "补拍点位=" + JsonUtil.toJson(manualShotTowerNoStage.getAllPoints()));

        }


        if (AiriaCamera.Companion.getZoomRatio() > 7 && AiriaAircraft.isMavic3_Enterprice()) {
            sleep(1000, stagePrefix + "被中断3");
            AiriaCamera.Companion.resetCameraSync();
            sleep(1000, stagePrefix + "被中断4");
        }
        // 恢复成广角
        AiriaCamera.Companion.initAICameraParam();
        Log.i(TAG, stagePrefix + "¥¥¥结束");
        return isShoot;
    }


    private double calFirstFindTowerNoGimbalPitch(double sideShootDistance) {
        double relativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
        double uav2TowerBottomDegree = Math.toDegrees(Math.atan2(relativeAlt, sideShootDistance));
        //double gimbalPitch2FindTowerNo = -uav2TowerBottomDegree + (pitchAngleW / 2.0) - 15;
        Log.i(TAG, stagePrefix + "calFirstFindTowerNoGimbalPitch relativeAlt:" + relativeAlt + ",sideShootDistance:" + sideShootDistance + ";uav2TowerBottomDegree:" + uav2TowerBottomDegree);
        double gimbalPitch2FindTowerNo = -uav2TowerBottomDegree;
        return gimbalPitch2FindTowerNo;
    }

    private void updateTowerNoShotState(boolean rightOfTower, int state) {
        if (rightOfTower) {
            towerRightShotTowerNo = state;
        } else {
            towerLeftShotTowerNo = state;
        }
    }

    private double forwardDis;
    // 调整位置前：前进方向
    private double targetYaw;
    // 调整到位后，朝向杆塔方向
    private double reachedPointYaw;

    /**
     * 判断无人机是否正对塔号牌，如果不是，则飞行调整
     * 1. 根据塔号牌在杆子中的位置，计算移动位置（在通道安全范围内）；
     */
    private boolean adjustUav2BestShootTowerNo(/*杆塔拍照方向：左侧/右侧*/boolean rightOfTower, Float bestGimbalPitch) throws InterruptedException {
        if (Math.abs(preTowerDirectionAngle) > 180 || Math.abs(nextTowerDirectionAngle) > 180) {
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, dangerous: channel direction invalid: %s, %s", preTowerDirectionAngle, nextTowerDirectionAngle));
            return false;
        }
        // 第一个 10 度为通道角度偏差，第二个 10 度为容忍度
        int inChannelTolerance = 10 + 10;
        double channelJiajiao = DegreeConvertUtil.minusYaw(preTowerDirectionAngle, nextTowerDirectionAngle);
        if (channelJiajiao < inChannelTolerance * 2 + 10) {
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, dangerous: channel jiajiao invalid: %s, %s, %s", preTowerDirectionAngle, nextTowerDirectionAngle, channelJiajiao));
            return false;
        }
        //int safeForwardDis = 5;
        /*if (firstTower) {
            safeForwardDis = 2;
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, dangerous: first tower, pre channel direction unknown, decrease forward dis to: " + safeForwardDis));
        }*/
        // 如果有多个塔号牌，选择靠下方的
        double dis2TowerCenter = GpsUtils.distance(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude,
                towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
        // 假设杆塔直径25cm
        double towerRadiusInM = 0.25 / 2;
        double temp = calculateAngle(dis2TowerCenter, towerRadiusInM, Math.abs(averageAngle));

        double aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
        // 不能够构成三角形
        if (Double.isNaN(temp)) {
            // 取正好能构成三角形的极限角度
            temp = Math.toDegrees(Math.acos(towerRadiusInM / dis2TowerCenter));
            Log.i(TAG, "shoot tower no, adjust uav to better shoot, try to use limit degree: " + temp);
        }

        boolean tempValid = calAndCheckTemp(aircraftYaw, temp, dis2TowerCenter, inChannelTolerance, rightOfTower);
        // 在通道安全范围外，或者跨通道
        if (!tempValid) {
            // 根据通道方向取安全角度
            temp = calAdjustUav2BetterShootTowerNoAngleUseChannelLimitDegree(aircraftYaw, inChannelTolerance + 2, rightOfTower);
            tempValid = calAndCheckTemp(aircraftYaw, temp, dis2TowerCenter, inChannelTolerance, rightOfTower);
        }

        /*if (temp > 89) {
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, cal angle invalid: %s, %s", dis2TowerCenter, temp));
            return false;
        }*/

        if (tempValid) {
            PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.alert_adjust_uav_pos_to_shoot_tower_no);
            ToastUtils.setResultToToast("注意：即将调整塔号牌拍摄位置");
            sleep(1000, stagePrefix + "被中断");

            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);
            rotateAircraftHeadAndGimbalPitch(targetYaw, 0, System.currentTimeMillis() + 30_000L);
            double forwardSpeed;
            if (forwardDis < 4) {
                forwardSpeed = 0.4;
            } else if (forwardDis < 10) {
                forwardSpeed = 1;
            } else {
                forwardSpeed = 1.5;
            }
            moveForward(forwardDis, forwardSpeed);
            double aircraftLat = AiriaDroneStatus.getDroneStatus().latitude;
            double aircraftLng = AiriaDroneStatus.getDroneStatus().longitude;
            double moveDistanceInMeters = GpsUtils.distance(aircraftLat, aircraftLng,
                    towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());

            double reachedPointYawCorrected = WayPointKit.getA(aircraftLat, aircraftLng, towerTopPointSimpleData.getLat(), towerTopPointSimpleData.getLon());
            shootTowerNoCorrectPoint = TowerShootPointLocation.getTowerShootPointLocation(null, -200, reachedPointYawCorrected, moveDistanceInMeters);
            // 云台对准塔头底部
            double gimbalPitch2FindTowerNo = calFirstFindTowerNoGimbalPitch(moveDistanceInMeters);
            Log.i(TAG, "shoot tower no: set gimbal pitch to: " + gimbalPitch2FindTowerNo);
            if (bestGimbalPitch != null) {
                rotateAircraftHeadAndGimbalPitch(reachedPointYawCorrected, bestGimbalPitch, System.currentTimeMillis() + 30_000L);
            } else {
                rotateAircraftHeadAndGimbalPitch(reachedPointYawCorrected, (float) gimbalPitch2FindTowerNo, System.currentTimeMillis() + 30_000L);
            }
            return true;
        }
        return false;
    }

    /**
     * 使移动方向平行于通道方向
     */
    private boolean correctTargetYaw(boolean rightOfTower, int inChannelTolerance) {
        int temp = inChannelTolerance / 2;
        double duibiDirection;
        boolean correctYaw = false;
        if (rightOfTower) {
            if (averageAngle > 0) {
                duibiDirection = getFixedIncludedAngle(nextTowerDirectionAngle + temp);
                if (DegreeConvertUtil.minusYawWithFuhao(targetYaw, duibiDirection) < 0) {
                    correctYaw = true;
                }
            } else {
                duibiDirection = getFixedIncludedAngle(preTowerDirectionAngle - temp);
                if (DegreeConvertUtil.minusYawWithFuhao(targetYaw, duibiDirection) > 0) {
                    targetYaw = duibiDirection;
                    correctYaw = true;
                }
            }
        } else {
            if (averageAngle > 0) {
                duibiDirection = getFixedIncludedAngle(preTowerDirectionAngle + temp);
                if (DegreeConvertUtil.minusYawWithFuhao(targetYaw, duibiDirection) < 0) {
                    correctYaw = true;
                }
            } else {
                duibiDirection = getFixedIncludedAngle(nextTowerDirectionAngle - temp);
                if (DegreeConvertUtil.minusYawWithFuhao(targetYaw, duibiDirection) > 0) {
                    correctYaw = true;
                }
            }
        }
        if (correctYaw) {
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, correct yaw from: %s to %s", targetYaw, duibiDirection));
            targetYaw = duibiDirection;
        }
        return correctYaw;
    }

    private boolean calAndCheckTemp(double aircraftYaw, double temp, double dis2TowerCenter, int inChannelTolerance, boolean rightOfTower) {
        double rotateDiffAngle = (180.0 - Math.abs(temp)) / 2.0;
        if (averageAngle < 0) {
            rotateDiffAngle *= -1;
        }

        targetYaw = getFixedIncludedAngle(aircraftYaw + rotateDiffAngle);
        reachedPointYaw = getFixedIncludedAngle(getFixedIncludedAngle(targetYaw - 180) + rotateDiffAngle);

        double calInChannelYaw = getFixedIncludedAngle(reachedPointYaw + 180);
        /*if (forwardDis > safeForwardDis) {
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, dangerous: forward dis too large: %s, %s, %s", forwardDis, dis2TowerCenter, temp));
            return false;
        }*/
        Boolean directionOfTower = directionOfTower(calInChannelYaw, preTowerDirectionAngle, nextTowerDirectionAngle, inChannelTolerance);
        if (directionOfTower == null) {
            // 是否在通道安全范围内
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, dangerous: target location near channel: %s, %s, %s, %s, %s", preTowerDirectionAngle, nextTowerDirectionAngle, directionOfTower, rightOfTower, calInChannelYaw));
            return false;
        } else if (!((directionOfTower && rightOfTower) || (!directionOfTower && !rightOfTower))) {
            // 是否跨通道
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, dangerous: target location direction and shot direction not same: %s, %s, %s, %s", preTowerDirectionAngle, nextTowerDirectionAngle, directionOfTower, rightOfTower));
            return false;
        }
        // 为保证安全，使移动方向平行于通道
        if (correctTargetYaw(rightOfTower, inChannelTolerance)) {
            forwardDis = calculateLine(dis2TowerCenter, Math.abs(temp), DegreeConvertUtil.minusYaw(aircraftYaw, targetYaw));
        } else {
            forwardDis = dis2TowerCenter * Math.cos(Math.toRadians(Math.abs(rotateDiffAngle))) * 2;
        }
        Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot: %s, %s, %s, %s, %s", dis2TowerCenter, temp, forwardDis, preTowerDirectionAngle, nextTowerDirectionAngle));
        return true;
    }

    private double calAdjustUav2BetterShootTowerNoAngleUseChannelLimitDegree(double aircraftYaw, int inChannelTolerance, boolean rightOfTower) {
        double calChannel;
        boolean dataValid = false;
        double antiYaw = getFixedIncludedAngle(aircraftYaw + 180);
        if (rightOfTower) {
            if (averageAngle > 0) {
                calChannel = getFixedIncludedAngle(nextTowerDirectionAngle + inChannelTolerance);
                Boolean b = directionOfTower(calChannel, antiYaw, nextTowerDirectionAngle, -1);
                if (b != null && b) {
                    dataValid = true;
                }
            } else {
                calChannel = getFixedIncludedAngle(preTowerDirectionAngle - inChannelTolerance);
                Boolean b = directionOfTower(calChannel, antiYaw, preTowerDirectionAngle, -1);
                if (b != null && !b) {
                    dataValid = true;
                }
            }
        } else {
            if (averageAngle > 0) {
                calChannel = getFixedIncludedAngle(preTowerDirectionAngle + inChannelTolerance);
                Boolean b = directionOfTower(calChannel, antiYaw, preTowerDirectionAngle, -1);
                if (b != null && b) {
                    dataValid = true;
                }
            } else {
                calChannel = getFixedIncludedAngle(nextTowerDirectionAngle - inChannelTolerance);
                Boolean b = directionOfTower(calChannel, antiYaw, nextTowerDirectionAngle, -1);
                if (b != null && !b) {
                    dataValid = true;
                }
            }
        }
        if (dataValid) {
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, use limit channel degree: %s, %s, %s", preTowerDirectionAngle, nextTowerDirectionAngle, calChannel));
            return DegreeConvertUtil.minusYaw(antiYaw, calChannel);
        } else {
            Log.i(TAG, String.format("shoot tower no, adjust uav to better shoot, use limit channel degree fail, ignore: %s, %s, %s", preTowerDirectionAngle, nextTowerDirectionAngle, calChannel));
            return 181;
        }
    }

    /**
     * raw相对于next的位置，true：右侧，false：左侧，null：tolerance内
     */
    private Boolean directionOfTower(double raw, double preTowerDirectionAngle, double nextTowerDirectionAngle, int tolerance) {
        if (tolerance != -1) {
            if ((int) DegreeConvertUtil.minusYaw(raw, preTowerDirectionAngle) <= tolerance ||
                    (int) DegreeConvertUtil.minusYaw(raw, nextTowerDirectionAngle) <= tolerance) {
                return null;
            }
        }
        double tempRaw = DegreeConvertUtil.to0To360Angle(raw);
        double tempPre = DegreeConvertUtil.to0To360Angle(preTowerDirectionAngle);
        double tempNext = DegreeConvertUtil.to0To360Angle(nextTowerDirectionAngle);
        double diffShunshizhen1 = calDiffShunshizhen(tempNext, tempRaw);
        double diffShunshizhen2 = calDiffShunshizhen(tempNext, tempPre);
        return (diffShunshizhen2 > diffShunshizhen1);
    }

    /**
     * 从one 顺时针转到 two需要的角度
     *
     * @return
     */
    private double calDiffShunshizhen(double one, double two) {
        double diff = two - one;
        if (diff < 0) {
            diff += 360;
        }
        return diff;
    }

    private static double calculateLine(double a, double d, double d1) {
        double temp = a * Math.sin(Math.toRadians(d));
        double temp1 = d1 - (90 - d);
        return (temp / Math.cos(Math.toRadians(temp1)));
    }

    private static double calculateAngle(double a, double b, double d) {
        double radius = Math.toRadians(d);
        double sin = Math.sin(radius);
        double cos = Math.cos(radius);
        double temp = Math.sqrt((b * b - a * a * sin * sin) * cos * cos) * 2 * a;
        double c = Math.sqrt(a * a + b * b - 2 * a * a * sin * sin - temp);

        double res = Math.toDegrees(Math.acos((a - c * cos) / b));
        return res;
    }

    /**
     * 放大塔号牌到合适大小
     */
    private boolean scaleTowerNo4Shoot(int width, int height) throws InterruptedException {
        // 变焦最大变动范围，防止抖动过大丢失目标
        float maxZoomDiffRatio = 0.2F;
        float maxZoomDiff = Math.min(((float) width) * maxZoomDiffRatio, ((float) height) * maxZoomDiffRatio);
        float preferTargetRatio = 0.36F;

        long lostStartTime = System.currentTimeMillis();
        long deadlineInMs = System.currentTimeMillis() + 30_000L;
        while (System.currentTimeMillis() < deadlineInMs) {
            sleep(100, stagePrefix + "被中断");
            Float angleToCenterY = null;
            Float angleToCenterX = null;
            Result sheBeiResult = null;
            sheBeiResult = getCenterBottomResult(tmpResultList, 5);
            long crtTime = System.currentTimeMillis();
            if (sheBeiResult != null) {
                lostStartTime = crtTime;
                float maxScale = Math.max(sheBeiResult.getWidth() / width, sheBeiResult.getHeight() / height);
                boolean targetRatioReached = (maxScale > preferTargetRatio);
                if (targetRatioReached) {
                    Log.i(TAG, "shoot tower no, scale for shoot, ratio reached: " + maxScale);
                    // 等待画面和识别框一致，进行最后一次纠偏
                    sleep(200, stagePrefix + "被中断");
                }

                float targetSize = Math.max(sheBeiResult.getWidth(), sheBeiResult.getHeight());
                double k = maxZoomDiff / targetSize;
                AiriaCamera.Companion.zoomInPreciselySync(k);
                Log.i(TAG, String.format("shoot tower no, scale for shoot, crt ratio: %s, zoom in: %s", maxScale, k));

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

                if (angleToCenterY != null || angleToCenterX != null) {
                    // 变焦大倍数后，偏移量很小，所以容忍度要降低
                    AiriaCamera.rotateGimbalPreciselySync(angleToCenterY, angleToCenterX, true);
                }

                if (targetRatioReached) {
                    return true;
                }

                /*if (angleToCenterX != null) {
                    double targetYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw + angleToCenterX * focalLengthKp;
                    rotateAircraftHead(targetYaw, 10000 + System.currentTimeMillis());
                }*/
            } else {
                // 超过 800 ms未识别到目标
                if (crtTime - lostStartTime > 800L) {
                    ToastUtils.setResultToToast("未发现塔号牌");
                    return false;
                }
            }
        }
        return false;
    }

    //下降前的位置安全检查，如不安全则调整位置
    private void checkLocationSafe() throws InterruptedException {
        //安全位置判断start
        if (!AiriaDroneController.INSTANCE.isInSimulation()) {
            //云台朝下
            rotateGimbalPitchSync(-90);
            sleep(500, "等待云台朝下被中断");
            needDrawAiResult = false;
            //分析视野中塔头位置，是否靠近中心，若靠近中心，，提示人工辅助，，人工辅助中心位置到安全区域，基建安全下降
            int mObstacleDistances = AiriaDroneStatus.getDroneStatus().mObstacleDistances[5];
            Log.i(TAG, stagePrefix + " 首次确认 障碍物距离 :" + mObstacleDistances + " 下降距离 :" + -shootKeypointDownHeight + " 偏差 :" + (mObstacleDistances - (-shootKeypointDownHeight)));
            isLocationSafetyChecked = false;
            peiWangNavHandler.handleManualHelpTypeSet(getManualType());
            peiWangNavHandler.callForAttention(MaicroVoice.move_to_safe_place);
            ToastUtils.setResultToToast("请协助拖动中心点至安全位置，如果已经安全可以忽略");
            Log.i(TAG, stagePrefix + " 准备等待位置纠正");
            locationSafetyCheckStartTime = System.currentTimeMillis();
            while (!isLocationSafetyChecked) {
                waitLocationSafetyFixed();
                sleep(20, "等待位置安全辅助中被中断");
            }
            mObstacleDistances = AiriaDroneStatus.getDroneStatus().mObstacleDistances[5];
            Log.i(TAG, stagePrefix + "再次确认 障碍物距离 :" + mObstacleDistances + " 下降距离 :" + -shootKeypointDownHeight + " 偏差 :" + (mObstacleDistances - (-shootKeypointDownHeight)));
            if (mObstacleDistances > 0 && (mObstacleDistances * 0.001 - (-shootKeypointDownHeight)) < 3) {
                ToastUtils.setResultToToast("当前位置仍不安全，不再下降");
                Log.i(TAG, stagePrefix + " 当前位置仍不安全，不再下降,将下降距离设为0");
                shootKeypointDownHeight = 0;
            } else {
                ToastUtils.setResultToToast("准备下降，注意安全!");
                PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.notify_short_fly_down);
                sleep(500, "等待下降被中断");
            }
        }
        //安全位置判断end
    }

    /**
     * 边识别边下降，如果识别到过目标，但是下降的过程中超过两秒未识别到则不再下降直接判定到达位置
     *
     * @param label          目标label
     * @param targetPitch    判定到达目标的云台角度
     * @param devicePartName 设备名称
     * @throws InterruptedException
     */
    private void downToTarget(int label, float targetPitch, String devicePartName) throws InterruptedException {
        Log.i(TAG, stagePrefix + "targetPitch=" + targetPitch + ",devicePartName=" + devicePartName + ",label=" + label);
        isDownToTarget = false;
        downToTargetStartTime = 0;
        lastDetectTime = 0;
        lastTargetDetectTime = System.currentTimeMillis();
        while (!isDownToTarget) {
            //这里等待时间应当大于单帧的识别时间，防止识别结果重复利用
            sleep(250, "下降至" + devicePartName + "目标位置等待被中断");
            double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            boolean gimbalHorizontal = Math.abs(currentGimbalPitch) < GIMBAL_LIMIT_TOLERANCE;

            if (gimbalHorizontal) {
                Log.i(TAG, stagePrefix + " 云台水平，跳过 ");
                isDownToTarget = true;
            }
            if (isDownToTarget) {
                return;
            }
            hover();
            if (System.currentTimeMillis() - lastTargetDetectTime > 2000) {
                hover();
                Log.i(TAG, stagePrefix + " 超过2s未识别到" + devicePartName + "放弃下降，判定已到拍摄位置 结束");
                isDownToTarget = true;
                return;
            }

            if (downToTargetStartTime == 0) {
                downToTargetStartTime = System.currentTimeMillis();
            }
            boolean hasBeenDetected = (lastDetectTime > 0);
            /*waitFrameReady();
            List<Result> results = getLatestResult();*/
            if (tmpResultList == null || tmpResultList.isEmpty()) {
                long lostDetectTime = System.currentTimeMillis() - lastDetectTime;
                long lostTime = System.currentTimeMillis() - downToTargetStartTime;
                // （未识别到 || 距离上次识别到 > 1500）&& 下降持续时间 < 3000
                if ((!hasBeenDetected || lostDetectTime > 1500) && lostTime < 3000) {
                    Log.i(TAG, stagePrefix + " 未识别到，且刚开始寻找 " + devicePartName + "，尝试往下飞");
                    setControlSpeed(0, 0, 0, -0.6f);
                } else {
                    Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
                    if (hasBeenDetected && lostDetectTime > 500L) {
                        if (isTargetFound) {
                            if (lostDetectTime < 1_000L) {
                                setControlSpeed(0, 0, 0, -0.4f);
                                Log.i(TAG, stagePrefix + " 超过500ms未识别到，目标丢失，慢速前行");
                                if (currentGimbalPitch < -GIMBAL_LIMIT_TOLERANCE) {
                                    AiriaFlightController.rotateGimbalPitchToFindTowerSync(-1);
                                }
                            } else if (lostDetectTime < 3_000L) {
                                Log.i(TAG, stagePrefix + " 1000ms未识别到，目标丢失，尝试上打云台。上升找塔");
                                hover();
                                AiriaFlightController.rotateGimbalPitchToFindTowerSync(1);
                            } else {
                                hover();
                                callTowerLocationHelp();
                            }
                        } else {
                            if (lostDetectTime < 1_500L || lostTime < 3000) {
                                Log.i(TAG, stagePrefix + " 超过500ms未识别到，目标丢失，慢速前行");
                                setControlSpeed(0, 0, 0, -0.4f);
                            } else if (lostDetectTime < 3_000L) {
                                Log.i(TAG, stagePrefix + " 超过1500ms未识别到，目标丢失，尝试稍微下打云台.慢速前进");
                                if (currentGimbalPitch < -GIMBAL_LIMIT_TOLERANCE) {
                                    AiriaFlightController.rotateGimbalPitchToFindTowerSync(1);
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
                Result closedTowerDeviceResult;
                if (label == 6) {
                    closedTowerDeviceResult = getCenterXResult(tmpResultList, label);
                } else {
                    closedTowerDeviceResult = getCenterBottomResult(tmpResultList, label);
                }
                isTargetFound = (closedTowerDeviceResult != null);
                Log.i(TAG, stagePrefix + " 当前云台俯仰角度 " + currentGimbalPitch + (isTargetFound ? "，识别到了" + devicePartName : "，未识别" + devicePartName));
                Integer angleToCenterY = null;
                Double angleSpeedToCenterX = null;
                float angleK = 0;
                if (closedTowerDeviceResult != null) {
                    // 为了安全，保持飞机在导线上方 ，已塔头上边缘+偏移量到达中心为目标 bydml20241115
//                    float centerOffsetY = (height / 2f) - closedTowerDeviceResult.getCenterY();
                    float centerOffsetY = (height / 2f) - (closedTowerDeviceResult.y1 + 50);
                    double angleDist = closedTowerDeviceResult.getCenterX() - width / 2f;
                    Log.i(TAG, stagePrefix + " centerOffsetY: " + centerOffsetY);
                    // 始终保持在中心，因为是通过判断云台是否到达合适的角度来判断是否到达适宜拍照点的
                    angleToCenterY = (int) (centerOffsetY / height * pitchAngleW);
                    if (Math.abs(angleDist) > 12) {
                        angleSpeedToCenterX = angleDist / width * yawAngleW;
                        angleK = (float) Math.tan(Math.toRadians(angleSpeedToCenterX));
                        Log.i(TAG, stagePrefix + " angleK: " + angleK);
                    }
                }

                Log.i(TAG, stagePrefix + " angleToCenterY: " + angleToCenterY + ", gimbal pitch: " + currentGimbalPitch);
                if (angleToCenterY != null /*&& angleToCenterY < 0*/) {
                    if (!invalidDataFiltered) {
                        invalidDataFiltered = true;
                    }
                }
                if (isTargetFound && invalidDataFiltered && angleToCenterY != null) {
                    if (firstAlignToCenter) {
                        firstAlignToCenter = false;
                        AiriaCamera.rotateGimbalSync((float) (currentGimbalPitch + angleToCenterY), null, false);
                    } else {
                        AiriaFlightController.rotateGimbalPitchToFindTowerSync(angleToCenterY);
                    }
                }
                Log.i(TAG, stagePrefix + " now gimbal pitch: " + AiriaDroneStatus.getDroneStatus().gimbalPitch);
                currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                if (isTargetFound) {
                    lastTargetDetectTime = System.currentTimeMillis();
                    float gimbalLimit = targetPitch - GIMBAL_LIMIT_TOLERANCE; // -20 - 5;
                    double kp = AiriaFlightController.getSpeedLevel();
                    float speedYaw = angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0;
                    if (currentGimbalPitch > 10) {
                        setControlSpeed(0, 0,
                                speedYaw, Math.min(0.6 / kp, 1.0));
                    } else if (currentGimbalPitch > 0) {
                        setControlSpeed(0, 0,
                                speedYaw, Math.min(0.4 / kp, 1.0));
                    } else if (currentGimbalPitch > -5) {
                        setControlSpeed(0, 0,
                                speedYaw, Math.min(0.2 / kp, 1.0));
                    } else if (currentGimbalPitch < Math.max(gimbalLimit - 30, -90)) { //-25-30
                        setControlSpeed(0, 0,
                                speedYaw, Math.max(-0.6 / kp, -1.0));
                    } else if (currentGimbalPitch < Math.max(gimbalLimit - 10, -90)) { // -25-10
                        setControlSpeed(0, 0,
                                speedYaw, Math.max(-0.4 / kp, -1.0));
                    } else if (currentGimbalPitch < gimbalLimit - GIMBAL_LIMIT_TOLERANCE) { // -25-5
                        setControlSpeed(0, 0f,
                                speedYaw, Math.max(-0.2 / kp, -1.0));
                    } else {
                        hover();
                        Log.i(TAG, stagePrefix + " 已到拍摄位置 结束");
                        ToastUtils.setResultToToast("已到拍摄位置");
                        isDownToTarget = true;
                        return;
                    }
                } else {
                    Log.i(TAG, stagePrefix + " 未识别到:" + devicePartName + ";云台俯仰角：" + currentGimbalPitch);
                    if (currentGimbalPitch > 10) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, 0.6f);
                    } else if (currentGimbalPitch > 0) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, 0.4f);
                    } else if (currentGimbalPitch > -5) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, 0.2f);
                    } else {
                        hover();
                    }
                }
            }
        }
    }


    /**
     * 针对塔上设备，动态筛选下降目标（有变压器优先选择变压器，否则选择y轴最小的设备）
     * 边识别边下降，如果识别到过目标，但是下降的过程中超过两秒未识别到则不再下降直接判定到达位置
     *
     * @param targetPitch 判定到达目标的云台角度
     * @throws InterruptedException
     */
    private void downToDeviceTarget(float targetPitch) throws InterruptedException {
        Log.i(TAG, stagePrefix + "targetPitch=" + targetPitch);
        isDownToTarget = false;
        downToTargetStartTime = 0;
        lastDetectTime = 0;
        lastTargetDetectTime = System.currentTimeMillis();
        int currentLabel = 0;
        while (!isDownToTarget) {
            sleep(250, "下降至目标位置等待被中断");
            double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            boolean gimbalHorizontal = Math.abs(currentGimbalPitch) < GIMBAL_LIMIT_TOLERANCE;

            if (gimbalHorizontal) {
                Log.i(TAG, stagePrefix + " 云台水平，跳过 ");
                isDownToTarget = true;
            }
            if (isDownToTarget) {
                return;
            }
            hover();
            if (System.currentTimeMillis() - lastTargetDetectTime > 2000) {
                hover();
                Log.i(TAG, stagePrefix + " 超过2s未识别到" + currentLabel + "放弃下降，判定已到拍摄位置 结束");
                isDownToTarget = true;
                return;
            }

            if (downToTargetStartTime == 0) {
                downToTargetStartTime = System.currentTimeMillis();
            }
            boolean hasBeenDetected = (lastDetectTime > 0);
            /*waitFrameReady();
            List<Result> results = getLatestResult();*/
            if (tmpResultList == null || tmpResultList.isEmpty()) {
                long lostDetectTime = System.currentTimeMillis() - lastDetectTime;
                long lostTime = System.currentTimeMillis() - downToTargetStartTime;
                // （未识别到 || 距离上次识别到 > 1500）&& 下降持续时间 < 3000
                if ((!hasBeenDetected || lostDetectTime > 1500) && lostTime < 3000) {
                    Log.i(TAG, stagePrefix + " 未识别到，且刚开始寻找 " + currentLabel + "，尝试往下飞");
                    setControlSpeed(0, 0, 0, -0.6f);
                } else {
                    Log.i(TAG, stagePrefix + " 未识别到，刹住 ");
                    if (hasBeenDetected && lostDetectTime > 500L) {
                        if (isTargetFound) {
                            if (lostDetectTime < 1_000L) {
                                setControlSpeed(0, 0, 0, -0.4f);
                                Log.i(TAG, stagePrefix + " 超过500ms未识别到，目标丢失，慢速前行");
                                if (currentGimbalPitch < -GIMBAL_LIMIT_TOLERANCE) {
                                    AiriaFlightController.rotateGimbalPitchToFindTowerSync(-1);
                                }
                            } else if (lostDetectTime < 3_000L) {
                                Log.i(TAG, stagePrefix + " 1000ms未识别到，目标丢失，尝试上打云台。上升找塔");
                                hover();
                                AiriaFlightController.rotateGimbalPitchToFindTowerSync(1);
                            } else {
                                hover();
                                callTowerLocationHelp();
                            }
                        } else {
                            if (lostDetectTime < 1_500L || lostTime < 3000) {
                                Log.i(TAG, stagePrefix + " 超过500ms未识别到，目标丢失，慢速前行");
                                setControlSpeed(0, 0, 0, -0.4f);
                            } else if (lostDetectTime < 3_000L) {
                                Log.i(TAG, stagePrefix + " 超过1500ms未识别到，目标丢失，尝试稍微下打云台.慢速前进");
                                if (currentGimbalPitch < -GIMBAL_LIMIT_TOLERANCE) {
                                    AiriaFlightController.rotateGimbalPitchToFindTowerSync(1);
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
                //有变压器优先选择变压器，否则选择y轴最小的设备
                Result closedTowerDeviceResult = getDeviceTarget(tmpResultList);
                if (closedTowerDeviceResult != null) {
                    currentLabel = closedTowerDeviceResult.label;
                }
                isTargetFound = (closedTowerDeviceResult != null);
                Log.i(TAG, stagePrefix + " 当前云台俯仰角度 " + currentGimbalPitch + (isTargetFound ? "，识别到了" + currentLabel : "，未识别" + currentLabel));
                Integer angleToCenterY = null;
                Double angleSpeedToCenterX = null;
                float angleK = 0;
                if (closedTowerDeviceResult != null) {
                    float centerOffsetY = (height / 2f) - closedTowerDeviceResult.getCenterY();
                    double angleDist = closedTowerDeviceResult.getCenterX() - width / 2f;
                    Log.i(TAG, stagePrefix + " centerOffsetY: " + centerOffsetY);
                    // 始终保持在中心，因为是通过判断云台是否到达合适的角度来判断是否到达适宜拍照点的
                    angleToCenterY = (int) (centerOffsetY / height * pitchAngleW);
                    if (Math.abs(angleDist) > 12) {
                        angleSpeedToCenterX = angleDist / width * yawAngleW;
                        angleK = (float) Math.tan(Math.toRadians(angleSpeedToCenterX));
                        Log.i(TAG, stagePrefix + " angleK: " + angleK);
                    }
                }

                Log.i(TAG, stagePrefix + " angleToCenterY: " + angleToCenterY + ", gimbal pitch: " + currentGimbalPitch);
                if (angleToCenterY != null /*&& angleToCenterY < 0*/) {
                    if (!invalidDataFiltered) {
                        invalidDataFiltered = true;
                    }
                }
                if (isTargetFound && invalidDataFiltered && angleToCenterY != null) {
                    if (firstAlignToCenter) {
                        firstAlignToCenter = false;
                        AiriaCamera.rotateGimbalSync((float) (currentGimbalPitch + angleToCenterY), null, false);
                    } else {
                        AiriaFlightController.rotateGimbalPitchToFindTowerSync(angleToCenterY);
                    }
                }
                Log.i(TAG, stagePrefix + " now gimbal pitch: " + AiriaDroneStatus.getDroneStatus().gimbalPitch);
                currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                if (isTargetFound) {
                    lastTargetDetectTime = System.currentTimeMillis();
                    float gimbalLimit = targetPitch - GIMBAL_LIMIT_TOLERANCE; // -20 - 5;
                    double kp = AiriaFlightController.getSpeedLevel();
                    if (currentGimbalPitch > 10) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, Math.min(0.6 / kp, 1.0));
                    } else if (currentGimbalPitch > 0) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, Math.min(0.4 / kp, 1.0));
                    } else if (currentGimbalPitch > -5) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, Math.min(0.2 / kp, 1.0));
                    } else if (currentGimbalPitch < Math.max(gimbalLimit - 30, -90)) { //-25-30
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, Math.max(-0.6 / kp, -1.0));
                    } else if (currentGimbalPitch < Math.max(gimbalLimit - 10, -90)) { // -25-10
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, Math.max(-0.4 / kp, -1.0));
                    } else if (currentGimbalPitch < gimbalLimit - GIMBAL_LIMIT_TOLERANCE) { // -25-5
                        setControlSpeed(0, 0f,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, Math.max(-0.2 / kp, -1.0));
                    } else {
                        hover();
                        Log.i(TAG, stagePrefix + " 已到拍摄位置 结束");
                        ToastUtils.setResultToToast("已到拍摄位置");
                        isDownToTarget = true;
                        return;
                    }
                } else {
                    Log.i(TAG, stagePrefix + " 未识别到:" + currentLabel + ";云台俯仰角：" + currentGimbalPitch);
                    if (currentGimbalPitch > 10) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, 0.6f);
                    } else if (currentGimbalPitch > 0) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, 0.4f);
                    } else if (currentGimbalPitch > -5) {
                        setControlSpeed(0, 0,
                                angleSpeedToCenterX != null ? angleSpeedToCenterX.floatValue() : 0, 0.2f);
                    } else {
                        hover();
                    }
                }
            }
        }
    }

    //有变压器优先选择变压器，否则选择y轴最小的设备
    private Result getDeviceTarget(List<Result> results) {
        Result result = null;
        List<Result> deviceList = new ArrayList<>();
        synchronized (results) {
            for (Result cacheResult : results) {
                if (cacheResult != null && ResultConvertUtil.isTowerDevice(cacheResult) && isTowerDeviceWeakValid(cacheResult)) {
                    deviceList.add(cacheResult);
                }
            }

            if (!deviceList.isEmpty()) {
                float targetCenterY = deviceList.get(0).getCenterY();
                result = deviceList.get(0);
                for (int i = 0; i < deviceList.size(); i++) {
                    //有变压器优先使用变压器
                    if (ResultConvertUtil.isBianYaQi(deviceList.get(i).label)) {
                        result = deviceList.get(i);
                        Log.i(TAG, stagePrefix + "：存在变压器" + JsonUtil.toJson(deviceList.get(i)));
                        break;
                    }

                    //否则选y轴最小的
                    if (deviceList.get(i).getCenterY() < targetCenterY) {
                        result = deviceList.get(i);
                    }
                }
            }

        }
        return result;
    }

    private void callTowerLocationHelp() {
        ToastUtils.setResultToToast("寻找帮助：暂无");
    }

    /**
     * 选择是否下降拍塔上设备
     *
     * @param currentStagePrefix
     * @throws InterruptedException
     */
    private void chooseDownToShootSheBei(String currentStagePrefix) throws InterruptedException {
        stagePrefix = currentStagePrefix + " 塔上设备下降策略确认阶段 ";
        peiWangNavSetting.setDownToShootSheBei(-1);
        PeiWangNavHandler.getInstance().handleDownShootConfirm();
        //给杆塔名称修改和拍照策略确认过程预留120秒时间
        int count = 30;
        while (peiWangNavSetting.getDownToShootSheBei() == -1 && count-- > 0) {
            sleep(100, "塔上设备拍照策略确认等待中断");
        }
        PeiWangNavHandler.getInstance().handleDismissDialog();
        if (peiWangNavSetting.getDownToShootSheBei() != -1) {
            Log.i(TAG, stagePrefix + "塔上设备拍照策略已确定，开始后续处理：" + peiWangNavSetting.getDownToShootSheBei());
        } else {
            PeiWangNavHandler.getInstance().handleDismissDialog();
            peiWangNavSetting.setDownToShootSheBei(0);
            Log.i(TAG, stagePrefix + "塔上设备拍照策略未确定，默认不下降，开始后续处理");
        }
    }


    /**
     * 选择是否下降拍塔号牌
     *
     * @throws InterruptedException
     */
    private void chooseDownToShootTowerNo(double downHeight) throws InterruptedException {
        peiWangNavSetting.setDownToShootNo(-1);
        PeiWangNavHandler.getInstance().handleDownShootNoConfirm(downHeight);
        //给杆塔名称修改和拍照策略确认过程预留120秒时间
        int count = 120;
        while (peiWangNavSetting.getDownToShootNo() == -1 && count-- > 0) {
            sleep(1000, stagePrefix + "塔号牌拍照策略确认等待中断");
        }
        if (peiWangNavSetting.getDownToShootNo() != -1) {
            Log.i(TAG, stagePrefix + "塔号牌拍照策略已确定，开始后续处理：" + peiWangNavSetting.getDownToShootSheBei());
        } else {
            PeiWangNavHandler.getInstance().handleDismissDialog();
            peiWangNavSetting.setDownToShootNo(0);
            Log.i(TAG, stagePrefix + "塔号牌拍照策略未确定，默认不下降，开始后续处理");
        }
    }

    /**
     * 8k广角拍摄,全程广角
     * 下降后再识别纠偏目标拍摄，如果未识别到任何目标则拍摄下降前的目标
     *
     * @throws InterruptedException
     */
    private void downShootTaShangSheBei() throws InterruptedException {
        float currentGimbalPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
        Log.i(TAG, stagePrefix + "downShootTaShangSheBei:" + currentGimbalPitch);
        AiriaCamera.setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.WIDE_CAMERA);

        //所有塔上设备都寻找一遍
        int[] allDeviceLabel = new int[]{31, 32, 34, 35, 36, 43};
        String[] allDeviceName = new String[]{"隔离开关", "柱上开关", "变压器", "跌落式避雷器", "跌落式熔断器", "隔离开关"};
        for (int i = 0; i < allDeviceLabel.length; i++) {
            int searchLabel = allDeviceLabel[i];
            //检查是否存在该设备
            Result searchResult = checkDeviceExit(searchLabel);
            Log.i(TAG, stagePrefix + "寻找" + searchLabel + ",搜寻结果=" + searchResult);


            if (searchResult != null) {
                ToastUtils.setResultToToast("寻找到：" + allDeviceName[i]);
                PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("拍" + allDeviceName[i]);
                //纠偏
                correctDeviceTargetCenter(searchLabel);
                sleep(1000, stagePrefix + "等待画面同步");
                //拍照
                PointSimpleData pointSimpleData = getCurrentPointSimpleData(allDeviceName[i], true, null);
                String result = AiriaCamera.shootPhotoSyncBetter();
                if (result != null) {
                    Log.e(TAG, stagePrefix + "拍照结果" + result);
                    PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                    onError(result);
                    return;
                }
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                refreshCurrentCount();

                PeiWangTaShangSheBeiResultData resultData = new PeiWangTaShangSheBeiResultData();
                resultData.result = new Result();
                resultData.result.label = searchLabel;
                resultData.label = resultData.result.label;
                resultData.devicePartName = ResultConvertUtil.getTagFromLabel(resultData.result);
                DronePosture dronePosture = new DronePosture();
                dronePosture.aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                dronePosture.gimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                dronePosture.streamSourceType = AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType;
                dronePosture.zoomRation = AiriaCamera.Companion.getZoomRatio();
                resultData.dronePosture = dronePosture;
                shotSheBeiResultDataList.add(resultData);

            }
        }

    }


    private Result checkDeviceExit(int searchLabel) throws InterruptedException {
        int count = 5;
        long sleepTime = 100L;
        while (count-- > 0) {
            synchronized (tmpResultList) {
                for (int i = 0; i < tmpResultList.size(); i++) {
                    Result cacheResult = tmpResultList.get(i);
                    if (cacheResult != null) {
                        if (cacheResult.label == searchLabel) {
                            return cacheResult;
                        }
                    }
                }
                if (!tmpResultList.isEmpty() && tmpResultList.get(0) != null) {
                    sleepTime = tmpResultList.get(0).detectTime;
                }
            }
            sleep((int) sleepTime, "等待下次识别结果");
        }
        return null;
    }

    /**
     * 下降后再识别纠偏目标拍摄，如果未识别到任何目标则拍摄下降前的目标
     *
     * @param devicePartName 下降前识别的设备名称
     * @throws InterruptedException
     */
    private void downShootTaShangSheBei1(String devicePartName) throws InterruptedException {
        float currentGimbalPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
        Log.i(TAG, stagePrefix + "downShootTaShangSheBei:" + currentGimbalPitch);
        identifyTaShangSheBei();
        float allDeviceScaleRatio;
        //判断是否有变压器
        if (hasTransformer()) {
            allDeviceScaleRatio = 0.6f;
            //塔上设备变焦纠偏,找到一个合适的识别姿态
            scaleAllDevice4Shoot(allDeviceScaleRatio, true);
            sleep(200, "等待画面稳定");
        } else {
            allDeviceScaleRatio = 0.2f;
        }
        if (!sheBeiResultDataList.isEmpty()) {
            for (int i = 0; i < sheBeiResultDataList.size(); i++) {
                PeiWangTaShangSheBeiResultData resultData = sheBeiResultDataList.get(i);
                Log.i(TAG, stagePrefix + "shootTaShangSheBei: " + resultData.devicePartName);
                AiriaCamera.Companion.setFocalLengthByMultipleSync(resultData.dronePosture.zoomRation);
                if (scaleDevice4Shoot(resultData.label)) {
                    Log.i(TAG, "设备放大成功+" + resultData.devicePartName);
                } else {
                    Log.i(TAG, "设备放大失败+" + resultData.devicePartName);
                }

                sleep(1000, stagePrefix + "被中断");
                PointSimpleData pointSimpleData = getCurrentPointSimpleData(resultData.devicePartName, true, null);
                if (AiriaAircraft.isMavic3_Enterprice() && AiriaCamera.getZoomRatio() < 7) {
                    Log.i(TAG, getCurrentStagePrefix() + "御3行业版，广角镜头焦段无需对焦");
                } else {
                    Log.i(TAG, stagePrefix + "--开始对焦");
                    String focusResult = AiriaCamera.focusTargetSync(resultData.result.getCenterX() / width, resultData.result.getCenterY() / height);
                    if (focusResult != null) {
                        Log.i(TAG, stagePrefix + ResultConvertUtil.getTagFromLabel(resultData.result) + " focusTargetSync:" + focusResult);
                    }
                    Log.i(TAG, stagePrefix + "--对焦完成");
                }
                String result = AiriaCamera.shootPhotoSyncBetter();
                if (result != null) {
                    PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                    onError(result);
                    return;
                }
                shotSheBeiResultDataList.add(resultData);
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                refreshCurrentCount();
                sleep(1000, stagePrefix + "拍照后等待切换被中断");
            }
        } else {
            Log.i(TAG, stagePrefix + "下降后未识别到塔上设备,拍摄下降前的识别到的第一个目标：" + devicePartName);
            PointSimpleData pointSimpleData = getCurrentPointSimpleData(devicePartName, true, null);
            if (AiriaAircraft.isMavic3_Enterprice() && AiriaCamera.getZoomRatio() < 7) {
                Log.i(TAG, getCurrentStagePrefix() + "御3行业版，广角镜头焦段无需对焦");
            } else {
                Log.i(TAG, getCurrentStagePrefix() + "--开始对焦");
                String focusResult = AiriaCamera.focusTargetSync(0.5, 0.5);
                if (focusResult != null) {
                    Log.i(TAG, stagePrefix + devicePartName + " focusTargetSync:" + focusResult);
                }
                Log.i(TAG, getCurrentStagePrefix() + "--对焦完成");
            }
            String result = AiriaCamera.shootPhotoSyncBetter();
            if (result != null) {
                PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                onError(result);
                return;
            }
            currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
            refreshCurrentCount();
        }
    }


    /**
     * 8k广角拍摄,不放大
     * 下降后再识别纠偏目标拍摄，如果未识别到任何目标则拍摄下降前的目标
     *
     * @param devicePartName 下降前识别的设备名称
     * @throws InterruptedException
     */
    @Deprecated
    private void downShootTaShangSheBei2(String devicePartName) throws InterruptedException {
        AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA);

        float currentGimbalPitch = (float) AiriaDroneStatus.getDroneStatus().gimbalPitch;
        Log.i(TAG, stagePrefix + "downShootTaShangSheBei:" + currentGimbalPitch);
        identifyTaShangSheBei();
        //判断是否有变压器
        if (hasTransformer()) {
            sheBeiResultDataList.clear();
            int[] allLabel = new int[]{31, 32, 34, 35, 36, 43, 91, 92, 93, 94, 95};
            for (int oneLabel : allLabel) {
                PeiWangTaShangSheBeiResultData resultData = new PeiWangTaShangSheBeiResultData();
                resultData.result = new Result();
                resultData.result.label = oneLabel;
                resultData.label = resultData.result.label;
                resultData.devicePartName = ResultConvertUtil.getTagFromLabel(resultData.result);
                DronePosture dronePosture = new DronePosture();
                dronePosture.aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                dronePosture.gimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                dronePosture.streamSourceType = AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType;
                dronePosture.zoomRation = AiriaCamera.Companion.getZoomRatio();
                resultData.dronePosture = dronePosture;

                sheBeiResultDataList.add(resultData);
            }

        } else {

        }
        if (!sheBeiResultDataList.isEmpty()) {
            for (int i = 0; i < sheBeiResultDataList.size(); i++) {
                PeiWangTaShangSheBeiResultData resultData = sheBeiResultDataList.get(i);

                moveDeviceCenter(resultData.label);

                PointSimpleData pointSimpleData = getCurrentPointSimpleData(resultData.devicePartName, true, null);
                if (AiriaAircraft.isMavic3_Enterprice() && AiriaCamera.getZoomRatio() < 7) {
                    Log.i(TAG, getCurrentStagePrefix() + "御3行业版，广角镜头焦段无需对焦");
                } else {
                    Log.i(TAG, getCurrentStagePrefix() + "--开始对焦");
                    String focusResult = AiriaCamera.focusTargetSync(resultData.result.getCenterX() / width, resultData.result.getCenterY() / height);
                    if (focusResult != null) {
                        Log.i(TAG, stagePrefix + ResultConvertUtil.getTagFromLabel(resultData.result) + " focusTargetSync:" + focusResult);
                    }
                    Log.i(TAG, getCurrentStagePrefix() + "--对焦完成");
                }
                String result = AiriaCamera.shootPhotoSyncBetter();
                if (result != null) {
                    PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                    onError(result);
                    return;
                }
                shotSheBeiResultDataList.add(resultData);
                currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
                refreshCurrentCount();
                sleep(1000, stagePrefix + "拍照后等待切换被中断");
            }
        } else {
            Log.i(TAG, stagePrefix + "下降后未识别到塔上设备,拍摄下降前的识别到的第一个目标：" + devicePartName);
            PointSimpleData pointSimpleData = getCurrentPointSimpleData(devicePartName, true, null);
            if (AiriaAircraft.isMavic3_Enterprice() && AiriaCamera.getZoomRatio() < 7) {
                Log.i(TAG, getCurrentStagePrefix() + "御3行业版，广角镜头焦段无需对焦");
            } else {
                Log.i(TAG, getCurrentStagePrefix() + "--开始对焦");
                String focusResult = AiriaCamera.focusTargetSync(0.5, 0.5);
                if (focusResult != null) {
                    Log.i(TAG, stagePrefix + devicePartName + " focusTargetSync:" + focusResult);
                    Log.i(TAG, getCurrentStagePrefix() + "--对焦完成");
                }
            }
            String result = AiriaCamera.shootPhotoSyncBetter();
            if (result != null) {
                PeiWangNavHandler.getInstance().callForAlert(MaicroVoice.ai_shoot_fail, MaicroVoice.ai_shoot_fail.description);
                onError(result);
                return;
            }
            currentLineTowerTaskData.getCurrentTowerAIPoints().add(pointSimpleData);
            refreshCurrentCount();
        }
    }

    /**
     * 移动目标识别物到
     *
     * @param label
     */
    private void moveDeviceCenter(int label) {

    }

    private void calculateHeightToTowerTop(List<Result> results, int width, int height) throws InterruptedException {
        if (isHeightToTowerOK) {
            return;
        }
        stagePrefix = basicStagePrefix + " 计算距离塔高阶段";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("计算塔高");
        PeiWangNavHandler.getInstance().handleClearTrackingView();


        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        long lostTime = System.currentTimeMillis() - lastCalculateHTime;


        if (lastCalculateHTime > 0) {
            boolean haveTowerHead = false;
            Result closedTowerHeadResult = null;
            Result closedGanziResult = null;

            if (results != null && !results.isEmpty()) {
                /**
                 * 寻找标签为6的塔头目标；如果没有塔头，则允许使用杆子(13/14)作为兜底
                 * 塔头：选择最接近屏幕底部且不在边缘的
                 * 杆子：选择中心点最靠近屏幕中心的
                 */

                for (Result result : results) {
                    if (result.label == 6) {
                        haveTowerHead = true;
                        if (closedTowerHeadResult == null) {
                            closedTowerHeadResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                            closedTowerHeadResult = result;
                        } else if (result.label == 13 || result.label == 14) {
                            if (closedGanziResult == null) {
                                closedGanziResult = result;
                            } else {
                                double currentOffset = Math.abs(closedGanziResult.getCenterX() - (double) width / 2);
                                double candidateOffset = Math.abs(result.getCenterX() - (double) width / 2);
                                if (candidateOffset < currentOffset) {
                                    closedGanziResult = result;
                                }
                            }
                        }
                    }
                }
            }
            Log.i(TAG, stagePrefix + " 当前云台俯仰角度 " + currentGimbalPitch +
                    (closedTowerHeadResult != null ? "，识别到了塔头" :
                            (closedGanziResult != null ? "，未识别到塔头，使用杆子兜底" : "，未识别塔头和杆子")));

            // 塔头和杆子都没有，按原逻辑处理超时并退出
            if (closedTowerHeadResult == null && closedGanziResult == null) {
                Log.i(TAG, stagePrefix + " 未识别到塔头或杆子 ");
                if (lostTime > 1500L) {
                    hover();
                    Log.i(TAG, stagePrefix + "寻找塔头超时,退出calculateHeightToTowerTop计算");
                    noFoundHead = true;

                }
                return;
            }
            // 记录用于计算的目标框：优先使用塔头，其次使用杆子
            Result targetResult = closedTowerHeadResult != null ? closedTowerHeadResult : closedGanziResult;

            lastCalculateHTime = System.currentTimeMillis();
            Log.i(TAG, stagePrefix + " 识别到用于计算塔高的目标: " + targetResult);
            hover();

            Float targetPitch = null;
            Float targetYaw = null;
            /**
             * 计算塔高时需要将目标框上边缘放在屏幕中央而非塔头框中心
             *  height/2 - centerY  ---> height/2 - top
             *  当没有塔头时，退化为使用杆子的上边缘
             */
            double centerOffsetY = (double) height / 2 - targetResult.y1;
            double centerOffsetX = (targetResult.getCenterX() - (double) width / 2);
            if (Math.abs(centerOffsetY) > 10) {
                if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                    targetPitch = (float) (centerOffsetY / height * (pitchAngleW / (AiriaCamera.Companion.getZoomRatio())));
                } else {
                    targetPitch = (float) (centerOffsetY / height * pitchAngleW);
                }
            }
            if (Math.abs(centerOffsetX) > 20) {
                if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.ZOOM_CAMERA) {
                    targetYaw = (float) (centerOffsetX / width * (yawAngleW / (AiriaCamera.Companion.getZoomRatio())));
                } else {
                    targetYaw = (float) (centerOffsetX / width * yawAngleW);
                }
            }
            Log.i(TAG, stagePrefix + "targetPitch :" + targetPitch + "targetYaw " + targetYaw);
            if (targetPitch != null || targetYaw != null) {
                if (System.currentTimeMillis() - lastRotateGimbalPitchTime < 500) {
                    return;
                }
                boolean gimbalYawAdjustSuc = false;
                lastRotateGimbalPitchTime = System.currentTimeMillis();

                String errorDes = AiriaCamera.rotateGimbalSync(targetPitch, targetYaw, true);
                if (errorDes == null || !errorDes.equals("SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE")) {
                    sleep(50, stagePrefix + " 转云台时等待到位");
                    gimbalYawAdjustSuc = true;
                }
                // 如果云台yaw调整超过限值，则通过机头来调整
                if (!gimbalYawAdjustSuc && targetYaw != null) {
                    targetYaw = (float) (AiriaDroneStatus.getDroneStatus().aircraftYaw + targetYaw);
                    rotateAircraftHead(targetYaw, 30_000L + System.currentTimeMillis());
                }
            } else {
                sleep(1000, stagePrefix + " 框到位显示等待");
                endGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                endLat = AiriaDroneStatus.getDroneStatus().latitude;
                endLon = AiriaDroneStatus.getDroneStatus().longitude;
                endAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                // 使用选中的目标高度来计算塔高：优先塔头高度，兜底使用杆子高度
                calculateTowerHeight(targetResult.getHeight(), width, height);
                isHeightToTowerOK = true;
            }
        }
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
        if (AiriaDroneStatus.getDroneStatus().absolutAlt != null && AiriaDroneStatus.getDroneStatus().absolutAlt > 0.0) {
            currentTowerAbsoluteHeight = AiriaDroneStatus.getDroneStatus().absolutAlt - heightToTowerTop;
        }

        towerHeadHeight = flightDistance * Math.tan(Math.toRadians(pitchAngleW / 2)) * (rectHeight / height) * 2;
        towerTopCenterWidth = heightToTowerTop * Math.tan(Math.toRadians(yawAngleW / 2)) * (towerTopCenterResult.getWidth() / width) * 2;
        towerTopCenterHeight = heightToTowerTop * Math.tan(Math.toRadians(pitchAngleW / 2)) * (towerTopCenterResult.getHeight() / height) * 2;
        Log.i(TAG, stagePrefix + " calculateTowerHeight towerHeadHeight:" + towerHeadHeight);
        Log.i(TAG, stagePrefix + " calculateTowerHeight towerTopCenterWidth:" + towerTopCenterWidth + " towerTopCenterHeight:" + towerTopCenterHeight);
        Log.i(TAG, stagePrefix + " calculateTowerHeight heightToTowerTop:" + heightToTowerTop + " currentTowerRelativeHeight :" + currentTowerRelativeHeight + " currentTowerAbsoluteHeight :" + currentTowerAbsoluteHeight);
        ToastUtils.setResultToToast("当前距离塔高:" + heightToTowerTop + "塔的相对高度为：" + String.format(Locale.CHINESE, "%.2f", currentTowerRelativeHeight) + " 塔的海拔高度为：" + String.format(Locale.CHINESE, "%.2f", currentTowerAbsoluteHeight));
    }

    private void calculateHeightToTowerHead(List<Result> results, int width, int height) throws
            InterruptedException {
        if (!isHeightToTowerOK) {
            return;
        }
        if (isTowerHeadOK) {
            return;
        }
        stagePrefix = stageDescription() + " 计算塔头高度阶段";
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged("计算塔头高度");
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        long lostTime = System.currentTimeMillis() - lastCalculateHTime;

        if (lastCalculateHTime > 0) {
            boolean haveTowerHead = false;
            Result closedTowerHeadResult = null;
            if (results != null && !results.isEmpty()) {
                for (Result result : results) {
                    if (result.label == 6) {
                        haveTowerHead = true;
                        if (closedTowerHeadResult == null) {
                            closedTowerHeadResult = result;
                        } else if (result.score > closedTowerHeadResult.score && result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                            closedTowerHeadResult = result;
                        }
                    }
                }
            }
            Log.i(TAG, stagePrefix + " 当前云台俯仰角度 " + currentGimbalPitch +
                    (haveTowerHead ? "，识别到了塔头" : "，未识别塔头"));
            if (closedTowerHeadResult == null) {
                Log.i(TAG, stagePrefix + " 未识别到塔头 ");
                if (lostTime > 1500L) {
                    hover();
                    Log.i(TAG, stagePrefix + "寻找塔头超时,退出calculateHeightToTowerTop计算");
                    noFoundHead = true;

                }
                return;
            }
            Log.i(TAG, stagePrefix + " 识别到 " + closedTowerHeadResult);
            hover();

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
                    targetYaw = (float) (centerOffsetX / width * (yawAngleW / (AiriaCamera.Companion.getZoomRatio())));
                } else {
                    targetYaw = (float) (centerOffsetX / width * yawAngleW);
                }
            }
            Log.i(TAG, stagePrefix + "targetPitch :" + targetPitch + "targetYaw " + targetYaw);
            if (targetPitch != null || targetYaw != null) {
                if (System.currentTimeMillis() - lastRotateGimbalPitchTime < 500) {
                    return;
                }
                boolean gimbalYawAdjustSuc = false;
                lastRotateGimbalPitchTime = System.currentTimeMillis();

                String errorDes = AiriaCamera.rotateGimbalSync(targetPitch, targetYaw, true);
                if (errorDes == null || !errorDes.equals("SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE")) {
                    sleep(50, stagePrefix + " 转云台时等待到位");
                    gimbalYawAdjustSuc = true;
                }
                // 如果云台yaw调整超过限值，则通过机头来调整
                if (!gimbalYawAdjustSuc && targetYaw != null) {
                    targetYaw = (float) (AiriaDroneStatus.getDroneStatus().aircraftYaw + targetYaw);
                    rotateAircraftHead(targetYaw, 30_000L + System.currentTimeMillis());
                }

            } else {
                sleep(1000, stagePrefix + " 框到位显示等待");
                endGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                endLat = AiriaDroneStatus.getDroneStatus().latitude;
                endLon = AiriaDroneStatus.getDroneStatus().longitude;
                endAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                calculateTowerHeadHeight(closedTowerHeadResult.getHeight(), height);
                isTowerHeadOK = true;
                refreshTowerInfo();
            }
        }
    }

    private void calculateTowerHeadHeight(float rectHeight, int height) {
        double flightDistance = GpsUtils.distance(firstLat, firstLon, endLat, endLon);
        Log.i(TAG, stageDescription() + " calculateTowerHeadHeight flightDistance:" + flightDistance);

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
        Log.i(TAG, stageDescription() + " calculateTowerHeadHeight towerHeadHeight:" + towerHeadHeight + ";towerHeadHeight1:" + towerHeadHeight1);
        ToastUtils.setResultToToast("当前塔头高度:" + String.format(Locale.CHINESE, "%.2f", towerHeadHeight));
    }

    private void refreshTowerInfo() {
        currentLineTowerTaskData.setHeightToTowerTop(heightToTowerTop);
        currentLineTowerTaskData.setCurrentTowerRelativeHeight(currentTowerRelativeHeight);
        currentLineTowerTaskData.setCurrentTowerAbsoluteHeight(currentTowerAbsoluteHeight);
        currentLineTowerTaskData.setTowerTopCenterWidth(towerTopCenterWidth);
        currentLineTowerTaskData.setTowerTopCenterHeight(towerTopCenterHeight);
        currentLineTowerTaskData.setTowerHeadHeight(towerHeadHeight);
    }

    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws
            InterruptedException {
        //这里不去主动处理，交由其他地方处理
//        if (isThreadInterrupt()) {
//            // 记录详细的中断日志，方便后续排查问题
//            Log.w(TAG, "线程被中断，准备抛出 InterruptedException");
//            // 抛出带详细信息的中断异常
//            throw new InterruptedException("线程 " + Thread.currentThread().getName() + " 被中断");
//        }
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

        //如果有拨杆，先响应拨杆，flytotower，加最后一次拨杆时间，
        ManualHelpStickData manualHelpStickData =
                ManualHelpStickData.getValidManualHelpStickMoveData();
        // 如果手动拨杆了，那么拨杆控制优先生效，一般可用于人为辅助高度调整、位置调整
        if (manualHelpStickData != null) {
            manualHelpStickMove = true;
            manualHelpStickMoveLastTime = System.currentTimeMillis();
            Log.i(TAG, "辅助拨杆" + manualHelpStickData);
            ManualHelpStickData.updateVirtualStick();
        } else {
            //无人工辅助，2S后继续拍照线程
            if (System.currentTimeMillis() > manualHelpStickMoveLastTime + 2000) {
                //继续拍照线程
                manualHelpStickMove = false;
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

    @Override
    public ManualHelpType getManualType() {
        return isLocationSafetyChecked ? (isDownToTarget ? ManualHelpType.NONE : ManualHelpType.DrawRect) : ManualHelpType.DrawTargetPath;
    }
}
