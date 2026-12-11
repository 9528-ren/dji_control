package com.fczw.aipatrol.autopilot.peiwang.stage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import com.airia.drone.BuildConfig;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaGimbalPitchRotateManager;
import com.airia.drone.core.AiriaRcButtonController;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.payload.data.PlReqSlamInfoDetect;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.autopilot.manualhelp.data.ManualHelpStickData;
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.autopilot.peiwang.paylaod.PlInteractCallback;
import com.fczw.aipatrol.autopilot.peiwang.util.PeiwangUtil;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.status.TaskMode;
import com.fczw.aipatrol.util.DegreeConvertUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;
import dji.sdk.keyvalue.key.FlightControllerKey;
import dji.sdk.keyvalue.key.KeyTools;
import dji.sdk.keyvalue.value.common.Velocity3D;
import dji.v5.common.utils.GpsUtils;
import dji.v5.manager.KeyManager;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler.OBSTACLE_DIRECTION_FORWARD;

/**
 * 本阶段目标：
 * 1.转动机头直到朝向目标塔
 * 2.飞向目标塔直到到达塔中心位置
 * <p>
 * 可能的辅助手段：点按或长按塔头位置（TouchTarget）
 */
public class PeiWangFlyToTowerStage extends BaseNavStage {
    private static final boolean ENABLE_ADJUST_YAW = true;
    private static final int INIT_GIMBAL_PITCH = -15;


    //下坡初始云台
    private static final int DOWN_HILL_INIT_GIMBAL_PITCH = -40;
    private boolean isHeadPointToTower = false;

    private boolean isNearTowerOK = false;
    private long rotateAircraftHeadToTowerStageStartTime = 0;
    private long moveToTowerTopCenterStageStartTime = 0;
    private long lastDetectTime = 0;

    private boolean locationOK = false;
    private double radiusTolerance = 0;
    private double headDirectionToNextTower = -200;
    private final int TIME_FOR_NOTIFY_HELP = 3000;

    //选中框或目标框
    private Result preferResult = new Result();
    //记录的最新辅助框
    private Result lstManualResult = new Result();
    //记录的最新点选辅助框状态
    private boolean lstManual;

    // 仅在非首塔才使用
    private double[] startPoint = new double[]{181, 181};

    private double nextTowerDirectionAngle = -200;

    private double noHeadResultTimes = 0;

    private boolean uavReachTowerTopCenter = false;

    /**
     * @param needed_labels
     * @param peiWangNavSetting
     * @param lineTowerTaskData
     */
    public PeiWangFlyToTowerStage(int[] needed_labels, PeiWangNavSetting peiWangNavSetting,
                                  LineTowerTaskData lineTowerTaskData) {
        super(needed_labels, peiWangNavSetting);
        this.radiusTolerance = peiWangNavSetting.getTowerTopCenterRadiusTolerance();
        this.currentLineTowerTaskData = lineTowerTaskData;
        this.yawAngleW = peiWangNavSetting.getYawAngleW();
        this.pitchAngleW = peiWangNavSetting.getPitchAngleW();
        this.peiWangNavSetting = peiWangNavSetting;
    }

    @Override
    public void enter() throws InterruptedException {
        super.enter();
        stagePrefix = stageDescription();
        peiWangNavSetting.setHaveDevice(false);
        peiWangNavSetting.setHavaBianYaQi(false);
        peiWangNavHandler.setCandidateTowerInfo(null);

        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        PeiWangNavHandler.getInstance().autoPilotUxUpdateLineName(currentLineTowerTaskData.getLineName());
        PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerName(currentLineTowerTaskData.getTmpNavTpd().getTowerName());
        String shoot = peiWangNavSetting.isShotAboveTower() ? "0/6" : "0/7";
        if (peiWangNavSetting.isShotAboveTower()) {
            if (peiWangNavSetting.isNotTd()) {
                shoot = "0/5";
            }
            if (peiWangNavSetting.isTdOnly()) {
                shoot = "0/2";
            }
        }
        if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
            shoot = "0/5";
        }
        PeiWangNavHandler.getInstance().autoPilotUxUpdateTowerShoot(shoot);
        if (currentLineTowerTaskData.isWayPointFlyToTower()) {
            if (currentLineTowerTaskData.getMode() == TaskMode.TASK_MODE_TREE_OBSTACLE_INSPECTION.mode) {
                nextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
                Log.d(TAG, stagePrefix + " before nextTowerDirectionAngle " + nextTowerDirectionAngle);
                double targetLat = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex()).getTowerLat());
                double targetLon = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex()).getTowerLon());
                double targetRelateAlt = currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentLineTowerTaskData.getCurrentTaskTowerIndex()).getTowerAbsoluteAltInMM() / 1000.0 - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top();
                //计算面向下一基塔的机头朝向
                if (nextTowerDirectionAngle < -199 || currentLineTowerTaskData.getCurrentTowerIndex() == 0) {//首塔
                    int currentIndex = currentLineTowerTaskData.getCurrentTaskTowerIndex();
                    if (currentIndex >= currentLineTowerTaskData.getTotalTaskTowerPointDataList().size() - 1) {//当前杆塔是最后一基杆塔，后续无杆塔数据
                        //无下一基杆塔，无法计算导线方向，不执行任务
                    } else {// 有多个杆塔
                        int nextIndex = currentLineTowerTaskData.getCurrentTaskTowerIndex() + 1;
                        double nextTargetLat = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentIndex + 1).getTowerLat());
                        double nextTargetLon = Double.parseDouble(currentLineTowerTaskData.getTotalTaskTowerPointDataList().get(currentIndex + 1).getTowerLon());
                        nextTowerDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                        Log.d(TAG, stagePrefix + " set nextTowerDirectionAngle " + nextTowerDirectionAngle);
                    }
                }
                if (currentLineTowerTaskData.getCurrentTowerIndex() > 0) {
                    rotateAircraftHead(nextTowerDirectionAngle, 100_000 + System.currentTimeMillis());
                } else {
                    double angleToTower = WayPointKit.getA(lat(), lng(), targetLat, targetLon);
                    Log.i(TAG, stagePrefix + " 首塔转动机头到：" + angleToTower);
                    rotateAircraftHead(angleToTower, 100_000 + System.currentTimeMillis());
                }
                //飞向杆塔
                Log.i(TAG, stagePrefix + " 飞向杆塔,当前机头：" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                try {
                    String result;
                    AiProvider.isSpeedControlWorked = false;
                    if (currentLineTowerTaskData.getCurrentTowerIndex() > 0) {
                        result = moveToTargetPointByWp(
                                targetLat,
                                targetLon,
                                targetRelateAlt, AiriaDroneStatus.getDroneStatus().aircraftYaw,
                                -90, 15, peiWangNavSetting.getTakeoffSafeRelativeAlt(), true, true, -1, true);

                    } else {
                        result = flyToTargetTowerByWp1(
                                15,
                                peiWangNavSetting.getTakeoffSafeRelativeAlt(),
                                currentLineTowerTaskData.getTotalTowerPointDataList(),
                                currentLineTowerTaskData.getNearestTowerIndex(),
                                currentLineTowerTaskData.getCurrentTaskTowerIndex(), nextTowerDirectionAngle,
                                -90, true, true);
                    }
                    if (result != null) {
                        onError(result);
                    }
                } catch (InterruptedException e) {
                    onError("航点飞行被中断");
                }
            } else {
                nextTowerDirectionAngle = currentLineTowerTaskData.getNextTowerDirectionAngle();
                Log.d(TAG, stagePrefix + " before nextTowerDirectionAngle " + nextTowerDirectionAngle);
                double targetLat = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerLat());
                double targetLon = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerLon());
                double targetRelateAlt = Double.parseDouble(currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getTowerAbsolutAlt()) - peiWangNavSetting.getGroundAlt() + peiWangNavSetting.getDis2Top();
                //计算面向下一基塔的机头朝向
                if (nextTowerDirectionAngle < -199 || currentLineTowerTaskData.getCurrentTowerIndex() == 0) {
                    int currentIndex = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex()).getIndex();
                    if (currentLineTowerTaskData.getParamLineTowerDataList().size() == 1) {
                        if (currentIndex == LineParamData.getInstance().getLineTowerDataList().size() - 1) {
                            double preTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLat());
                            double preTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLon());
                            double preTowerDirectionAngle = WayPointKit.getA(targetLat, targetLon, preTargetLat, preTargetLon);
                            Log.d(TAG, stagePrefix + " preTowerDirectionAngle " + preTowerDirectionAngle);
                            nextTowerDirectionAngle = preTowerDirectionAngle >= 0 ? preTowerDirectionAngle - 180 : preTowerDirectionAngle + 180;
                            Log.d(TAG, stagePrefix + " set nextTowerDirectionAngle " + nextTowerDirectionAngle);
                        } else {
                            double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLat());
                            double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLon());
                            nextTowerDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                            Log.d(TAG, stagePrefix + " set nextTowerDirectionAngle " + nextTowerDirectionAngle);
                        }
                    } else {
                        int nextIndex = currentLineTowerTaskData.getParamLineTowerDataList().get(currentLineTowerTaskData.getCurrentTowerIndex() + 1).getIndex();
                        double nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex).getTowerLat());
                        double nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex).getTowerLon());
                        if (nextIndex > currentIndex) {
                            nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLat());
                            nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex + 1).getTowerLon());
                        }
                        if (nextIndex < currentIndex) {
                            nextTargetLat = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLat());
                            nextTargetLon = Double.parseDouble(LineParamData.getInstance().getLineTowerDataList().get(currentIndex - 1).getTowerLon());
                        }
                        nextTowerDirectionAngle = WayPointKit.getA(targetLat, targetLon, nextTargetLat, nextTargetLon);
                        Log.d(TAG, stagePrefix + " set nextTowerDirectionAngle " + nextTowerDirectionAngle);
                    }
                }
                if (currentLineTowerTaskData.getCurrentTowerIndex() > 0) {
                    rotateAircraftHead(nextTowerDirectionAngle, 100_000 + System.currentTimeMillis());
                } else {
                    double angleToTower = WayPointKit.getA(lat(), lng(), targetLat, targetLon);
                    Log.i(TAG, stagePrefix + " 首塔转动机头到：" + angleToTower);
                    rotateAircraftHead(angleToTower, 100_000 + System.currentTimeMillis());
                }
                //飞向杆塔
                Log.i(TAG, stagePrefix + " 飞向杆塔,当前机头：" + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                try {
                    String result;
                    AiProvider.isSpeedControlWorked = false;
                    if (currentLineTowerTaskData.getCurrentTowerIndex() > 0) {
                        result = moveToTargetPointByWp(
                                targetLat,
                                targetLon,
                                targetRelateAlt, AiriaDroneStatus.getDroneStatus().aircraftYaw,
                                -90, 15, peiWangNavSetting.getTakeoffSafeRelativeAlt(), true, true, -1, true);

                    } else {
                        result = flyToTargetTowerByWp(
                                15,
                                peiWangNavSetting.getTakeoffSafeRelativeAlt(),
                                currentLineTowerTaskData.getParamLineTowerDataList(),
                                currentLineTowerTaskData.getNearestTowerIndex(),
                                currentLineTowerTaskData.getCurrentTowerIndex(), nextTowerDirectionAngle,
                                -90, true, true);
                    }
                    if (result != null) {
                        onError(result);
                    }
                } catch (InterruptedException e) {
                    onError("航点飞行被中断");
                }
            }
        } else {
            PeiWangNavHandler.getInstance().setPauseStatus(false);
            PeiWangNavHandler.getInstance().setFlyToTower(true);
            PeiWangNavHandler.getInstance().handleManualCollectTowerShow(true);
            isZoomToFindTower = false;
            isZoomToCheck = false;
            zoomWaitTimes = 0;
        }
        checkSpeedControl();
        AiProvider.isSpeedControlWorked = true;
    }


    @Override
    public void update(List<Result> detectResults, int width, int height, long detectCostTime) throws InterruptedException {
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (PeiWangNavHandler.getInstance().isPauseStatus()) {
            return;
        }
        if (PeiWangNavHandler.getInstance().isAddPoint()) {
            hover();
            return;
        }
        if (!AiProvider.isSpeedControlWorked) {
            checkSpeedControl();
            AiProvider.isSpeedControlWorked = true;
        }
        ManualHelpStickData manualHelpStickData =
                ManualHelpStickData.getValidManualHelpStickMoveData();
        // 如果手动拨杆了，那么拨杆控制优先生效，一般可用于人为辅助高度调整、位置调整
        if (manualHelpStickData != null) {
            Log.i(TAG, stagePrefix + " 辅助拨杆" + manualHelpStickData);
            //resetFlyOverObstacle();
            setSmoothControlSpeed(
                    manualHelpStickData.getRightData(),
                    manualHelpStickData.getFrontData(),
                    manualHelpStickData.getHeadCLockWiseData(),
                    manualHelpStickData.getUpData()
            );
        } else {
            // 人工辅助上升下降
            if (manualTargetPointData != null && manualTargetPointData.xp < 0 &&
                    manualTargetPointData.endTime > System.currentTimeMillis()) {
                //resetFlyOverObstacle();
                if (manualTargetPointData.yp > 0) {
                    setControlSpeedWithCheckObstacle(0, 0, 0, 2);
                } else {
                    setControlSpeedWithCheckObstacle(0, 0, 0, -1);
                }
                return;
            }

            //hover();

            //更新人工选塔目标
            if (manualTargetPointData != null &&
                    manualTargetPointData.endTime > System.currentTimeMillis()) {
                lstManual = true;
                if (detectResults == null) {
                    detectResults = new ArrayList<>();
                }
                Result result = new Result();
                int halfSize = 60;
                result.x1 = (int) Math.max(Math.round(manualTargetPointData.xp * width) - halfSize, 0);
                result.x2 = (int) Math.min(Math.round(manualTargetPointData.xp * width) + halfSize, width);
                result.y1 = (int) Math.max(Math.round(manualTargetPointData.yp * height) - halfSize, 0);
                result.y2 = (int) Math.min(Math.round(manualTargetPointData.yp * height) + halfSize, height);
                result.label = 6;
                result.score = 0.7f;
                result.isManualSet = true;
                detectResults.add(result);
                Log.i(TAG, stagePrefix + " 添加手动辅助识别结果" + result);

                if (!sameManualTarget(result)) {
                    Log.i(TAG, stagePrefix + " find tower, prefer manual: update");
                    updateResult(preferResult, result);
                }
                updateResult(lstManualResult, result);

                // 辅助点塔的时候降低kp，不然机头转动太快，不易选中目标
                AiriaFlightController.setSpeedLevel(0.5);
                Log.i(TAG, stagePrefix + " 添加手动辅助识别结果" + result);

                if (isHeadPointToTower && !isNearTowerOK) {
                    adjustGimbalPitch2FindTower(result, height);
                }
            } else if (lstManual) {
                lstManual = false;
                Log.i(TAG, stagePrefix + " find tower, prefer manual: clear");
                clearResult(lstManualResult);
            }

            // 非辅助点塔情况下正常kp
            if (!lstManual) {
                if (detectCostTime >= 400) {
                    AiriaFlightController.setSpeedLevel(kp * 400f / detectCostTime);
                } else if (PeiWangNavHandler.getInstance().isNextTowerNear()) {
                    //邻近塔避免跳塔,降低速度
                    AiriaFlightController.setSpeedLevel(0.5);
                } else {
                    AiriaFlightController.setSpeedLevel(kp);
                }
            }

            //flyForward();

            /*stagePrefix = "转动机头朝塔阶段";
            rotateAircraftHeadToTower(detectResults, width);*/

            isHeadPointToTower = true;
            //st1:航点任务飞到塔顶
            if (currentLineTowerTaskData.isWayPointFlyToTower()) {
                if (!isNearTowerOK) {
                    rotateAircraftHeadAndGimbalPitch(nextTowerDirectionAngle, -90.0F, 100_000 + System.currentTimeMillis());
                    // 此处不设置isNearTowerOk为 true，在flytotower()方法处会通过判断 gimbal down置位，
                    // 好处是：可以跳过当前无效帧
                    return;
                }
            } else {
                //st2:视觉飞塔
                stagePrefix = "找塔阶段";
                //findTower(detectResults, width, height);
                isFindTower = true;

                stagePrefix = "飞向塔阶段";
                flyToTower(detectResults, width, height);
            }
            stagePrefix = "塔上方位置调整阶段";
            moveToTowerTopCenter(detectResults, width, height);
            if (locationOK) {
                if (Math.abs(peiWangNavSetting.getCurrentSafeRelativeAlt() - AiriaDroneStatus.getDroneStatus().relativeAlt) > 1.5) {
                    Log.i(TAG, stagePrefix + " 修改安全高度" + peiWangNavSetting.getCurrentSafeRelativeAlt() + " -> " + AiriaDroneStatus.getDroneStatus().relativeAlt);
                    peiWangNavSetting.setCurrentSafeRelativeAlt((float) AiriaDroneStatus.getDroneStatus().relativeAlt);
                }
                judgeNearTowerDuohengdan();
                PeiWangNavHandler.getInstance().setTowerPosInfo(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude, AiriaDroneStatus.getDroneStatus().relativeAlt);
                double[] candidateTowerInfo = peiWangNavHandler.getCandidateTowerInfo();
                if (candidateTowerInfo != null && Math.abs(candidateTowerInfo[0]) < 181) {
                    double[] towerPosInfo = peiWangNavHandler.getTowerPosInfo();
                    double distance = GpsUtils.distance(candidateTowerInfo[0], candidateTowerInfo[1], towerPosInfo[0], towerPosInfo[1]);
                    Log.i(TAG, "杆塔经纬度diff: %.2f", distance);
                    ToastUtils.setResultToToast(String.format("杆塔位置差%.2f", distance));
                }
                PeiWangNavHandler.getInstance().setFlyToTower(false);
                PeiWangNavHandler.getInstance().setPauseStatus(false);
                PeiWangNavHandler.getInstance().handleManualCollectTowerShow(false);

                done();
            }
        }
    }

    private void onFly2TowerStart() {
        if (!PeiWangNavHandler.getInstance().isStarted()) {
            Log.i(TAG, stagePrefix + " onFly2TowerStart: isPeiWangAiPatrolling is already false, thread is dead.");
            return;
        }
        checkAndSetFuncTowerInfoDetect(true, true);
        checkAndSetFuncDaoXianInfoDetect(true, true);

        // 开启绕障，关闭点云推送
        if (peiWangNavSetting.isOpenObs()) {
            checkAndSetFuncPcBroadcastDetect(false, true);
            checkAndSetFuncObsInfoDetect(true, true);
        } else {
            checkAndSetFuncPcBroadcastDetect(true, true);
            checkAndSetFuncObsInfoDetect(false, true);
        }


        if (firstTower()) {
            checkAndSetFuncSlamInfoDetect(true, true, null, null, PlReqSlamInfoDetect.FLY_TYPE_NORMAL);
        }

        // 显示 杆塔检测结果、包络线、SLAM点云
        peiWangNavHandler.plNotifyUpdateInfoView((byte) (PlInteractCallback.PL_INFO_LINE | PlInteractCallback.PL_INFO_TOWER | PlInteractCallback.PL_INFO_OBS | PlInteractCallback.PL_INFO_SLAM));

        peiWangNavHandler.smoothSpeedReset(true);

    }

    private void onFly2TowerEnd() {
        peiWangNavHandler.smoothSpeedReset(true);

        peiWangNavHandler.plNotifyUpdateInfoView((byte) PlInteractCallback.PL_INFO_SLAM);

        checkAndSetFuncPcBroadcastDetect(false, true);

        checkAndSetFuncTowerInfoDetect(false, true);
        peiWangNavHandler.setEnableReceivePlTowerInfo(false);

        checkAndSetFuncDaoXianInfoDetect(false, true);

        checkAndSetFuncObsInfoDetect(false, true);

        checkAndSetFuncSlamInfoDetect(false, true, 1, PlReqSlamInfoDetect.ABORT_TYPE_NORMAL, PlReqSlamInfoDetect.FLY_TYPE_NORMAL);
        if (!firstTower() && !peiWangNavSetting.isSideSlam()) {
            sendExtractDaoxian();
        }
    }

    @Override
    public void stop() {
        super.stop();
    }

    //飞塔前是否找到塔
    private boolean isFindTower = false;
    //地势类型是否确认
    private boolean isConfirmTerrainType = false;
    private long findTowerStartTime = 0L;


    private void findTower(List<Result> detectResults, int width, int height) throws InterruptedException {
        if (isFindTower) {
            return;
        }


        if (AiriaFlightController.isGimbalDown()) {
            Log.i(TAG, "$stagePrefix 云台朝下，跳过 ");
            isFindTower = true;
        }

        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        if (findTowerStartTime == 0L) {
            findTowerStartTime = System.currentTimeMillis();
            stagePrefix = stageDescription() + "找塔阶段" + peiWangNavSetting.getTerrainType();
        }
        //查看当前视野内是否存在有效塔头框目标
        validResultList = filterValidResult(detectResults);
        //过滤掉导线
        if (!validResultList.isEmpty()) {
            for (int i = 0; i < validResultList.size(); i++) {
                if (validResultList.get(i).label == 60) {
                    validResultList.remove(i);
                    i--;
                }
            }
        }

        //1s内是否有有效塔头
        if (System.currentTimeMillis() - findTowerStartTime > 1500 && !isConfirmTerrainType && validResultList.isEmpty()) {
            //弹框确认当前地势类型
            chooseTerrainType();
            Log.i(TAG, "确认的地势类型=" + peiWangNavSetting.getTerrainType());
            isConfirmTerrainType = true;

            if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Downhill) {
                AiriaCamera.rotateGimbalSync((float) DOWN_HILL_INIT_GIMBAL_PITCH, 0f, false);
            }
            return;
        }

        if (!isConfirmTerrainType) {
            if (validResultList.isEmpty()) {
                if (firstTower() && !AiriaFlightController.isGimbalDown() && System.currentTimeMillis() - findTowerStartTime > 500) {
                    AiriaCamera.rotateGimbalSync((float) INIT_GIMBAL_PITCH, 0f, false);
                }
                return;
            } else {
                Log.i(TAG, stagePrefix + "not confirm TerrainType but has tower head ,setDefaultTerrainType");
                setDefaultTerrainType();
            }
        }

        //根据当前配置模式做不同找塔处理
        switch (peiWangNavSetting.getTerrainType()) {
            case PeiWangNavSetting.TerrainType.Flat:
                if (validResultList.isEmpty()) {
                    //没有有效目标,开始找塔策略
                    goForwardStrategy();
                } else {
                    //有,找到塔
                    isFindTower = true;
                    return;
                }

                break;
            /*case PeiWangNavSetting.TerrainType.Auto:
                if (validResultList.isEmpty()) {
                    //没有有效目标,开始找塔策略
                    rotateGimbalStrategy();
                } else {
                    //有,找到塔
                    isFindTower = true;
                    return;
                }
                break;*/
            case PeiWangNavSetting.TerrainType.Small_Uphill:
            case PeiWangNavSetting.TerrainType.Steep_Uphill:
                if (validResultList.isEmpty()) {
                    //没有有效目标,开始找塔策略
                    rotateAndUpStrategy();
                } else {
                    //有,找到塔
                    isFindTower = true;
                    return;
                }
                break;
            case PeiWangNavSetting.TerrainType.Downhill:
                if (validResultList.isEmpty()) {
                    //没有有效目标,开始找塔策略
                    rotateAndForwardStrategy();
                } else {
                    //有,找到塔
                    isFindTower = true;
                    return;
                }
                break;
            default:
                break;
        }

    }

    private void chooseTerrainType() throws InterruptedException {
        stagePrefix = stagePrefix + " 地势类型确认";
        peiWangNavSetting.setTerrainType(PeiWangNavSetting.TerrainType.UnKnown);
        PeiWangNavHandler.getInstance().handleConfirmTerrainType();
        int count = 120;
        while (peiWangNavSetting.getTerrainType() == -1 && count-- > 0) {
            sleep(1000, "地势类型确认等待中断");
        }

        if (peiWangNavSetting.getTerrainType() != PeiWangNavSetting.TerrainType.UnKnown) {
            Log.i(TAG, stagePrefix + "地势类型已确定，开始后续处理：" + peiWangNavSetting.getTerrainType());
        } else {
            PeiWangNavHandler.getInstance().handleDismissDialog();
            setDefaultTerrainType();
            Log.i(TAG, stagePrefix + "地势类型未确定，开始后续处理，默认类型：" + peiWangNavSetting.getTerrainType());
        }
    }

    private void setDefaultTerrainType() {
        double gimbal = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        Log.i(TAG, stagePrefix + "setDefaultTerrainType current gimbal :" + gimbal);
        if (gimbal < -10) {
            peiWangNavSetting.setTerrainType(PeiWangNavSetting.TerrainType.Flat);
        } else if (gimbal < 5) {
            peiWangNavSetting.setTerrainType(PeiWangNavSetting.TerrainType.Small_Uphill);
        } else {
            peiWangNavSetting.setTerrainType(PeiWangNavSetting.TerrainType.Steep_Uphill);
        }
        Log.i(TAG, stagePrefix + "setDefaultTerrainType :" + peiWangNavSetting.getTerrainType());
    }

    //往前走一段时间
    private void goForwardStrategy() throws InterruptedException {
        long callHelpTimeLimit = 32_000L;
        long detectLostTime = System.currentTimeMillis() - findTowerStartTime;

        //超时呼叫人工辅助,未超时做一些自动找塔逻辑
        if (detectLostTime < callHelpTimeLimit) {
            double speedLevel = AiriaFlightController.getSpeedLevel();
            // 从起始速递，每隔一定时间递增
            float startSpeed = (float) (3.5 / speedLevel);
            float speedForward = Math.min(startSpeed + (detectLostTime / 3000L), (float) (5.0 / speedLevel));
            setControlSpeedWithNoTarget(speedForward);
            Log.i(TAG, stagePrefix + String.format("%s 目标丢失，尝试往前飞，速度: %s", stagePrefix, speedForward));
        } else {
            hover();
            callTowerLocationHelp();
        }
    }

    private double beginGimbalPitch;
    private int meetBeginTimes = 0;

    private void rotateGimbalStrategy() {
        long callHelpTimeLimit = 18_000L;
        long detectLostTime = System.currentTimeMillis() - findTowerStartTime;

        //超时呼叫人工辅助,未超时做一些自动找塔逻辑
        if (detectLostTime < callHelpTimeLimit) {
            //1.记录当前云台角度
            //2. 每次30度向上找,直到云台35度
            //3. 最后打到-40度,再向上找,直到初始角度
            //4.超时,呼叫人工辅助
            if (System.currentTimeMillis() > waitUntilTime) {
                if (waitUntilTime == 0L) {
                    beginGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                    waitUntilTime = System.currentTimeMillis() + 3000L;
                } else {
                    if (meetBeginTimes >= 2) {
                        return;
                    }
                    if (Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - beginGimbalPitch) < 5) {
                        meetBeginTimes++;
                    }

                    if (AiriaDroneStatus.getDroneStatus().gimbalPitch + GIMBAL_INTERVAL < AiriaCamera.Companion.getGIMBAL_PITCH_MAX()) {
                        AiriaCamera.rotateGimbalSync(GIMBAL_INTERVAL, 0f, true);
                        waitUntilTime = System.currentTimeMillis() + 3000L;
                    } else if (AiriaDroneStatus.getDroneStatus().gimbalPitch + 5f < AiriaCamera.Companion.getGIMBAL_PITCH_MAX()) {
                        AiriaCamera.forceRotateGimbal(35);
                        waitUntilTime = System.currentTimeMillis() + 3000L;
                    } else {
                        AiriaCamera.forceRotateGimbal(-40);
                        waitUntilTime = System.currentTimeMillis() + 3000L;
                    }

                }
            }
        } else {
            hover();
            callTowerLocationHelp();
        }
    }


    private void rotateAndUpStrategy() {
        long callHelpTimeLimit = 32_000L;
        long detectLostTime = System.currentTimeMillis() - findTowerStartTime;
        //以初始角度等待1s找塔，防止过早调整云台找塔
        if (detectLostTime < 1000) {
            return;
        }
        //超时呼叫人工辅助,未超时做一些自动找塔逻辑
        if (detectLostTime < callHelpTimeLimit) {
            double targetDegree = -5;
            if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Steep_Uphill) {
                targetDegree = 15;
            } else if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Small_Uphill) {
                targetDegree = -5;
            }

            //1 调云台找塔
            // 2 等5s间隔
            //3 再调云台
            //4.等5s
            //5.云台已调到最大, 飞机缓慢上升
            if (System.currentTimeMillis() - waitUntilTime > 1000L) {
                Log.d(TAG, "飞机当前云台角度=" + AiriaDroneStatus.getDroneStatus().gimbalPitch);
                if (targetDegree - AiriaDroneStatus.getDroneStatus().gimbalPitch > 30) {
                    AiriaCamera.rotateGimbalSync(30f, 0f, true);
                    waitUntilTime = System.currentTimeMillis() + 1000L;
                } else if (targetDegree - AiriaDroneStatus.getDroneStatus().gimbalPitch > 2) {
                    AiriaCamera.rotateGimbalSync((float) targetDegree, 0f, false);
                    waitUntilTime = System.currentTimeMillis() + 1000L;
                } else {
                    //沿着坡度上升飞行
//                    //往前走一段距离
//                    double speedLevel = AiriaFlightController.getSpeedLevel();
//                    // 从起始速递，每隔一定时间递增
//                    float startSpeed = (float) (3.5 / speedLevel);
//                    float speedForward = Math.min(startSpeed + ((float) detectLostTime / 3000L), (float) (5.0 / speedLevel));
//                    double degree = 12;
//                    if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Steep_Uphill) {
//                        degree = 30;
//                    }
//                    if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Small_Uphill) {
//                        degree = 15;
//                    }
//                    goContinueWithSlop(degree, speedForward);

                    //飞塔逻辑沿导线飞行
                    isFindTower = true;

                }
            }
        } else {
            hover();
            callTowerLocationHelp();
        }
    }

    private void rotateAndForwardStrategy() throws InterruptedException {
        long callHelpTimeLimit = 32_000L;
        long detectLostTime = System.currentTimeMillis() - findTowerStartTime;

        //超时呼叫人工辅助,未超时做一些自动找塔逻辑
        if (detectLostTime < callHelpTimeLimit) {
            //1.从-40往上打云台,每次15度
            //2.一直打到-15度(正常模式的初始找塔云台角度)
            //3.如果还没找到, 往前走一段
            if (System.currentTimeMillis() - waitUntilTime > 1000L) {
                Log.d(TAG, "飞机当前云台角度=" + AiriaDroneStatus.getDroneStatus().gimbalPitch);
                if (Math.abs(INIT_GIMBAL_PITCH - AiriaDroneStatus.getDroneStatus().gimbalPitch) > 20) {
                    AiriaCamera.rotateGimbalSync(15f, 0f, true);
                    waitUntilTime = System.currentTimeMillis() + 5000L;
                } else if (Math.abs(INIT_GIMBAL_PITCH - AiriaDroneStatus.getDroneStatus().gimbalPitch) > 10) {
                    AiriaCamera.forceRotateGimbal(INIT_GIMBAL_PITCH);
                    waitUntilTime = System.currentTimeMillis() + 5000L;
                } else {
                    //往前走一段距离
                    double speedLevel = AiriaFlightController.getSpeedLevel();
                    // 从起始速递，每隔一定时间递增
                    float startSpeed = (float) (3.5 / speedLevel);
                    float speedForward = Math.min(startSpeed + (detectLostTime / 3000L), (float) (5.0 / speedLevel));
                    setControlSpeedWithNoTarget(speedForward);
                    Log.i(TAG, stagePrefix + String.format("%s 目标丢失，尝试往前飞，速度: %s", stagePrefix, speedForward));
                }
            }
        } else {
            hover();
            callTowerLocationHelp();
        }
    }


    private void adjustGimbalPitch2FindTower(Result target, int height) {
        float centerOffsetY = (height / 2) - target.getCenterY();
        int tolerance = 80/*(height / 4)*/;
        // TODO: 2023/10/24 幅度待确定
        if (Math.abs(centerOffsetY) > ((height / 2F) - tolerance)) {
            float maxGimbalPitch = INIT_GIMBAL_PITCH;
            float minGimbalPitch = -85;
            int step = 4/*(int) (pitchAngleW / 4)*/;
            double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
            if (centerOffsetY < 0) {
                /*double diff = currentGimbalPitch - minGimbalPitch;
                if (diff > 3) {
                    if (diff < step) {
                        step = (int) diff;
                    }
                    AiriaFlightController.rotateGimbalPitchToFindTower(-step);
                    Log.d(TAG, "adjust gimbal pitch to find tower: down");
                }*/
            } else {
                double diff = maxGimbalPitch - currentGimbalPitch;
                if (diff > 3) {
                    if (diff < step) {
                        step = (int) diff;
                    }
                    AiriaGimbalPitchRotateManager.Companion.getInstance().rotateGimbalPitchToFindTower(step);
                    Log.d(TAG, stagePrefix + " 辅助点塔靠近屏幕上方: 云台上调");
                }
            }
        }
    }


    private long moveToTowerTopCenterLostTowerStartTime = -1;
    private long moveToTowerTopCenterStartTime = -1L;
    private int filterTowerStrategy = -1;

    private void moveToTowerTopCenter(List<Result> results, int width, int height) {
        if (!isNearTowerOK) {
            return;
        }
        if (locationOK) {
            return;
        }
        if (moveToTowerTopCenterStartTime < 0) {
            moveToTowerTopCenterStartTime = System.currentTimeMillis();
            return;
        }
        PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
        if (filterTowerStrategy == -1) {
            filterTowerStrategy = 0;

            double[] lstTowerPos = peiWangNavHandler.getLstTowerPos();
            double distance = -1;
            if (lstTowerPos[0] != 181 && lstTowerPos[1] != 181) {
                distance = GpsUtils.distance(lstTowerPos[0], lstTowerPos[1],
                        lat(), lng());
                if (distance < 5) {
                    filterTowerStrategy = 1;
                }
            }
            peiWangNavHandler.setFilterTowerStrategy(filterTowerStrategy);
            if (filterTowerStrategy == 0) {
                Log.i(TAG, stagePrefix + String.format(" %s当前塔不靠近上一个塔：优先选择下方塔，距离: %s", stagePrefix, distance));
            } else {
                Log.i(TAG, stagePrefix + String.format(" %s当前塔靠近上一个塔：优先选择上方塔，距离: %s", stagePrefix, distance));
            }
        }

        boolean preferBottomResult = (peiWangNavHandler.getFilterTowerStrategy() == 0);
        Result result_top = null;
        List<Result> validResultList = filterValidResult(results);
        if (validResultList.size() > 0) {
            filterResult(validResultList, 6, towerHeadList, width, preferBottomResult);
            if (!towerHeadList.isEmpty()) {
                for (Result result : towerHeadList) {
                    if (result.label == 6) {
                        if (result_top == null ||
                                (preferBottomResult ? result.notOnEdgeAndCloserToBottomThan(result_top, width) : result.notOnEdgeAndCloserToTopThan(result_top, width))
                        ) {
                            result_top = result;
                        }
                    }
                }
            }
        }
        if (result_top == null) {
            Log.i(TAG, stagePrefix + " 未识别到塔头，刹住 ");
            long crtTime = System.currentTimeMillis();
            if (moveToTowerTopCenterLostTowerStartTime < 0) {
                moveToTowerTopCenterLostTowerStartTime = crtTime;
            }
            hover();
            if (crtTime - moveToTowerTopCenterLostTowerStartTime > 600) {
                callTowerLocationHelp();
            }
            return;
        } else {
            moveToTowerTopCenterLostTowerStartTime = -1;
        }
        PeiWangNavHandler.getInstance().handleNotifyUpdateTargetTowerView(result_top);
        float wp = 2.364f, wh = 1.576f;
        if (width == 960 && height == 720) {
            wp = 2.101f;
            wh = 1.576f;
        } else if (width == 1280 && height == 720) {
            wp = 2.364f;
            wh = 1.33f;
        }
        if (!locationOK) {
            Log.i(TAG, stagePrefix + "，使用塔头框来找中心");
            float xD = result_top.getCenterX() - (width / 2f);
            float yD = (height / 2f) - result_top.getCenterY();
            if (Math.sqrt(xD * xD + yD * yD) < radiusTolerance) {
                currentLineTowerTaskData.setTowerTopCenterResult(result_top);
                locationOK = true;
                Log.i(TAG, stagePrefix + "依据塔头判断塔顶中心位置已到达");
                hover();
                ToastUtils.setResultToToast("塔中心位置已到达");
            } else {
                setControlSpeed(
                        xD / width * wp * 2,
                        yD / height * wh * 2,
                        0, 0);
            }
        }
    }

    boolean isZoomToFindTower = false;
    boolean isZoomToCheck = false;
    int zoomWaitTimes = 0;

    private double flyToTowerStageStartGimbalPitch;
    private long flyToTowerStageStartTime = 0;

    private void flyToTower(List<Result> results, int width, int height) throws InterruptedException {
        if (!isHeadPointToTower || !isFindTower) {
            return;
        }
        if (!isNearTowerOK && AiriaFlightController.isGimbalDown()) {
            Log.i(TAG, stagePrefix + " 云台朝下，跳过 ");
            AiriaCamera.rotateGimbalSync(-90f, null, false);
            isNearTowerOK = true;
            onFly2TowerEnd();
        }
        if (isNearTowerOK) {
            peiWangNavHandler.setFlyingOverObstacle(false);
            return;
        }
        //hover();

        /* Boolean flyOverObstacle = flyOverObstacle();
        if (flyOverObstacle == null) {
            return;
        }
        if (flyOverObstacle) {
            // 重置飞塔时间参数
            flyToTowerStageStartTime = 0;
            lastDetectTime = 0;
            //成功绕过障碍物，在此处加安全点记到航迹文件
            Log.i(TAG, stagePrefix + " 飞过前方障碍物: 完成,添加安全点！");
            PointSimpleData pointSimpleData = getCurrentPointSimpleData("绕障安全点", false, null);
            ToastUtils.setResultToToast("记录了安全高度:" + pointSimpleData.getAlt());
            currentLineTowerTaskData.getNextTowerExtraPoints().add(pointSimpleData);
            if (currentLineTowerTaskData.getTowerCount() > 0) {
                PointSimpleData prePoint = WayPointKit.Companion.getP(pointSimpleData, null, DegreeConvertUtil.antiYaw(AiriaDroneStatus.getDroneStatus().aircraftYaw), AiriaDroneStatus.getDroneStatus().gimbalPitch, AiriaDroneStatus.getDroneStatus().aircraftYaw, 1);
                currentLineTowerTaskData.getPreTowerExtraPoints().add(prePoint);
            }
        } */

        if (flyToTowerStageStartTime == 0) {
            PeiWangNavHandler.getInstance().autoPilotUxNotifyStageChanged(getCurrentStagePrefix());
            flyToTowerStageStartTime = System.currentTimeMillis();
            flyToTowerStageStartGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;

            onFly2TowerStart();
            if (!firstTower()) {
                double[] towerPos = peiWangNavHandler.getTowerPosInfo();
                startPoint[0] = towerPos[0];
                startPoint[1] = towerPos[1];
            }

            peiWangNavHandler.setEnableReceivePlTowerInfo(true);
            return;
        }

        double[] slamStartPoint = peiWangNavHandler.getSlamStartPointInfo();
        double[] towerPos = peiWangNavHandler.getTowerPosInfo();
        if (Math.abs(slamStartPoint[0]) < 181 &&
                Math.abs(slamStartPoint[1]) < 181 &&
                Math.abs(towerPos[0]) < 181 &&
                Math.abs(towerPos[1]) < 181) {
            double crtUavLat = lat();
            double crtUavLng = lng();

            double disFromSlamStartPoint2TowerTopCenter = GpsUtils.distance(slamStartPoint[0], slamStartPoint[1], towerPos[0], towerPos[1]);
            double disFromSlamStartPoint2Uav = GpsUtils.distance(crtUavLat, crtUavLng, slamStartPoint[0], slamStartPoint[1]);
            uavReachTowerTopCenter = disFromSlamStartPoint2Uav > disFromSlamStartPoint2TowerTopCenter - 0.5;
        } else {
            uavReachTowerTopCenter = true;
        }

        // 无人机从slam开始点到塔顶的过程中，不调节云台（防止把自己当成下一基杆塔）
        if (uavReachTowerTopCenter) {
            validResultList = filterValidResult(results);
        } else {
            validResultList.clear();
        }

        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        if (validResultList == null || validResultList.isEmpty()) {
            onNoValidResult();
        } else {
            lastDetectTime = System.currentTimeMillis();
            Result closedTowerHeadResult = null;
            Result closedDaoxianResult = null;

            if (preferResult.valid()) {
                float upDis2Prefer = Integer.MAX_VALUE;
                float downDis2Prefer = Integer.MAX_VALUE;
                float tolerance = -1;
                if (preferResult.isManualSet) {
                    // 保持在辅助框内
                    tolerance = (preferResult.getWidth() / 2F) * (preferResult.getWidth() / 2F) +
                            (preferResult.getHeight() / 2F) * (preferResult.getHeight() / 2F);
                    Log.i(TAG, stagePrefix + " find tower, prefer manual: true");
                } else {
                    // 当前框再外扩一个框（2倍）
                    tolerance = preferResult.getWidth() * preferResult.getWidth() +
                            preferResult.getHeight() * preferResult.getHeight();
                    Log.i(TAG, stagePrefix + " find tower, prefer manual: false");
                }
                Result upResult = null;
                Result downResult = null;
                for (Result result : validResultList) {
                    // 选择下方最接近的一个
                    if (result.label == 6) {
                        if (result.isManualSet) {
                            continue;
                        }
                        float diffX = result.getCenterX() - preferResult.getCenterX();
                        float diffY = result.getCenterY() - preferResult.getCenterY();
                        // 不开方，减少计算
                        float dis = diffX * diffX + diffY * diffY;
                        if (dis < tolerance) {
                            if (preferResult.getCenterY() > result.getCenterY()) {
                                if (dis < upDis2Prefer) {
                                    upDis2Prefer = dis;
                                    upResult = result;
                                }
                            } else {
                                if (dis < downDis2Prefer) {
                                    downDis2Prefer = dis;
                                    downResult = result;
                                }
                            }
                        }
                    }
                }
                closedTowerHeadResult = downResult;
                if (closedTowerHeadResult == null) {
                    closedTowerHeadResult = upResult;
                }
                if (closedTowerHeadResult == null) {
                    // 如果没找到合适的塔头 && 还在辅助点塔，则使用辅助点塔
                    if (lstManualResult.valid()) {
                        closedTowerHeadResult = lstManualResult;
                        Log.i(TAG, stagePrefix + String.format("find tower, prefer: not found, use manual: %s, %s", upDis2Prefer, downDis2Prefer));
                    } else {
                        if (System.currentTimeMillis() - lstUpdateTrackTargetTime > 20 && preferResult.valid()) {
                            clearResult(preferResult);
                            Log.i(TAG, stagePrefix + String.format("find tower, prefer: not found too long, clear prefer"));
                        }
                    }
                }
                if (closedTowerHeadResult != null) {
                    lstUpdateTrackTargetTime = System.currentTimeMillis();
                    updateResult(preferResult, closedTowerHeadResult);
                    Log.i(TAG, stagePrefix + "find tower, target: " + closedTowerHeadResult);
                }
            } else {
//                checkTowerHeadWhenUphill();
                filterResult(validResultList, 6, towerHeadList, width, true);

                for (Result result : towerHeadList) {
                    if (result.label == 6) {
                        if (closedTowerHeadResult == null) {
                            closedTowerHeadResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                            closedTowerHeadResult = result;
                        }
                    }
                }

                filterDaoxianResult(validResultList, 60, daoxianList, closedTowerHeadResult, width);

                for (Result result : daoxianList) {
                    if (result.label == 60) {
                        if (closedDaoxianResult == null) {
                            closedDaoxianResult = result;
                        } else if (result.notOnEdgeAndCloserToBottomThan(closedDaoxianResult, width)) {
                            closedDaoxianResult = result;
                        }
                    }
                }
            }

            boolean haveTowerHead = (closedTowerHeadResult != null);
            boolean haveDaoxian = (closedDaoxianResult != null);
            Log.i(TAG, "%s 当前云台俯仰角度: %s, 筛选后的塔头: %s, 导线: %s, 塔顶中心: %s",
                    stagePrefix, currentGimbalPitch, closedTowerHeadResult, closedDaoxianResult, haveTowerTop);

            boolean haveValidResult = (haveTowerHead || haveDaoxian);
            if (haveValidResult) {
                if (closedTowerHeadResult == null) {
                    noHeadResultTimes++;
                    Log.i(TAG, stagePrefix + ",未识别到有效塔头的次数" + noHeadResultTimes);
                    //平坦模式云台才能根据导线框来调整默认角度
                    /*if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Flat) {
                        if (noHeadResultTimes > 3) {
                            Log.i(TAG, stagePrefix + "当前处于平原地势,未识别次数已达" + noHeadResultTimes + "次，认为之前识别的是无效塔头，所以调整云台继续找塔");
                            AiriaGimbalPitchRotateManager.Companion.getInstance().rotateGimbalPitchBySpeed(-15, false);
                            noHeadResultTimes = 0;
                        }
                    }*/
                } else {
                    PeiWangNavHandler.getInstance().handleNotifyUpdateTargetTowerView(closedTowerHeadResult);
                    checkNearTower(closedTowerHeadResult, results, width, height);
                    noHeadResultTimes = 0;
                }

                lostTargetStartTime = 0L;
            }

            if (!haveValidResult) {
                onNoValidResult();
                return;
            }

            Result result4AdjustAlt = null;
            if (closedTowerHeadResult != null) {
                result4AdjustAlt = filterResultByAlt(closedTowerHeadResult, width, height);
            }

            if (!haveTowerHead && (PeiWangNavSetting.TerrainType.Small_Uphill == peiWangNavSetting.getTerrainType() || peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Steep_Uphill)) {
                //有导线没有塔头，沿着导线边上升边前行
                double verticalFlyRadius = SMALL_HILL_DEFAULT_SLOP;
                if (PeiWangNavSetting.TerrainType.Small_Uphill == peiWangNavSetting.getTerrainType()) {
                    verticalFlyRadius = SMALL_HILL_DEFAULT_SLOP;
                } else if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Steep_Uphill) {
                    verticalFlyRadius = STEEP_HILL_DEFAULT_SLOP;
                }
                setControlSpeedWithAdjustAltByDaoxian(verticalFlyRadius, closedDaoxianResult, width, height);

            } else if (!setControlSpeedWithAdjustAlt(result4AdjustAlt, closedTowerHeadResult, closedDaoxianResult, width, height)) {
                hover();
                Log.i(TAG, stagePrefix + " 结束");
                //ToastUtils.setResultToToast("已到达塔顶上方区域");
                AiriaCamera.rotateGimbalSync(-90.0F, null, false);
                isNearTowerOK = true;
                onFly2TowerEnd();
            }
        }
    }

    private static Set<double[]> mPosSet = new HashSet<>();

    private void checkAndUpdateTowerPosAlt(double[] towerPos) {
        if (!SharedPreferencesUtil.getYanshi()) {
            return;
        }
        double minDis = Integer.MAX_VALUE;
        double[] res = null;
        for (double[] item : mPosSet) {
            double offsetDis = GpsUtils.distance(towerPos[0], towerPos[1], item[0], item[1]);
            if (offsetDis < minDis) {
                minDis = offsetDis;
                res = item;
            }
        }
        if (minDis < 2.5) {
            double towerPosAltBefore = towerPos[2];
            towerPos[0] = res[0];
            towerPos[1] = res[1];
            towerPos[2] = res[2];
            Log.i(TAG, "check and update tower pos, min dis: %s, before: %s, after: %s", minDis, towerPosAltBefore, towerPos[2]);
        }
    }

    static {
        mPosSet.add(new double[]{32.026361316, 118.916594526, 34.5 - 3.6});
        mPosSet.add(new double[]{32.02610007, 118.917045816, 32.77 - 2.5});
        mPosSet.add(new double[]{32.025843038, 118.9174805, 32.30 - 2.5});
        mPosSet.add(new double[]{32.025607877, 118.917870461, 32.95 - 2.7});

        // 绍兴
        mPosSet.add(new double[]{30.057014978, 120.362859349, 32.36 - 3.3});
        mPosSet.add(new double[]{30.056714459, 120.362996635, 32.22 - 3.8});
        mPosSet.add(new double[]{30.056427183, 120.363117359, 33.193 - 4.1});
        mPosSet.add(new double[]{30.056235391, 120.363195871, 33.2 - 4.7});
        mPosSet.add(new double[]{30.055829168, 120.363372773, 32.877 - 4.2});
        mPosSet.add(new double[]{30.055508856, 120.363508580, 32.881 - 3.2});
        mPosSet.add(new double[]{30.055188133, 120.363652489, 33.892 - 3.1});
        mPosSet.add(new double[]{30.054789058, 120.363818390, 33.883 - 4.2});

        // 山东
        mPosSet.add(new double[]{36.722071646, 117.275050110, 70.424 - 1.8});
        mPosSet.add(new double[]{36.722002693, 117.274450940, 71.858 - 1.8});
        mPosSet.add(new double[]{36.721939633, 117.273855004, 71.213 - 2.7});
        mPosSet.add(new double[]{36.721870779, 117.273236946, 70.604 - 2.7});
        mPosSet.add(new double[]{36.721809086, 117.272641414, 71.189 - 2.0});
        mPosSet.add(new double[]{36.721719113, 117.271861449, 71.143 - 2.1});
        mPosSet.add(new double[]{36.721652605, 117.271262396, 70.979 - 2.6});
    }

    @Override
    public void setControlSpeed(double speedRight,
                                double speedForward,
                                double speedYawCounterClockWise,
                                double speedUpward,
                                boolean ignoreKp) {
        if (ENABLE_ADJUST_YAW) {
            super.setControlSpeed(speedRight, speedForward, speedYawCounterClockWise, speedUpward, ignoreKp);
        } else {
            super.setControlSpeed(speedRight, speedForward, 0.0, speedUpward, ignoreKp);
        }
    }

    Result centerTatouResult = null;

    private boolean checkCenterValidTower(List<Result> results) {
        validResultList = filterValidResult(results);
        centerTatouResult = null;
        for (Result result : validResultList) {
            if (result.isManualSet) {
                centerTatouResult = result;
                return true;
            }
        }
        Result centerXDaoXianResult = null;
        Result centerXGanTouResult = null;
        Result centerXGanTaResult = null;
        Result centerXTaTouResult = null;
        for (Result result : validResultList) {
            if (result.label == 60) {
                if (result.y2 > height - 100) {
                    if (centerXDaoXianResult == null) {
                        centerXDaoXianResult = result;
                    } else {
                        if (Math.abs(centerXDaoXianResult.getCenterX() - width / 2f) > Math.abs(result.getCenterX() - width / 2f)) {
                            centerXDaoXianResult = result;
                        }
                    }
                }
            }
        }
        if (centerXDaoXianResult != null) {
            Log.i(TAG, stagePrefix + "validResultList 存在 centerXDaoXianResult:" + centerXDaoXianResult);
            for (int i = 0; i < validResultList.size(); i++) {
                if (validResultList.get(i).label == 6 && isInResult(validResultList.get(i), centerXDaoXianResult)
                        && isNearInnerTopResult(validResultList.get(i), centerXDaoXianResult)
                        && !isNearInnerMiddleResult(validResultList.get(i), centerXDaoXianResult)) {
                    if (centerXTaTouResult == null || centerXTaTouResult.getCenterY() < validResultList.get(i).getCenterY()) {
                        centerXTaTouResult = validResultList.get(i);
                    }
                }
            }
            Log.i(TAG, stagePrefix + "validResultList 存在 centerXTaTouResult:" + centerXTaTouResult);
            if (centerXTaTouResult != null) {
                for (int i = 0; i < validResultList.size(); i++) {
                    if (validResultList.get(i).label == 16 && isGanTouInnerTopTaTouResult(validResultList.get(i), centerXTaTouResult) && isInResult(validResultList.get(i), centerXDaoXianResult)
                            && isNearInnerTopResult(validResultList.get(i), centerXDaoXianResult)
                            && !isNearInnerMiddleResult(validResultList.get(i), centerXDaoXianResult)) {
                        if (centerXGanTouResult == null || centerXGanTouResult.getCenterY() < validResultList.get(i).getCenterY()) {
                            centerXGanTouResult = validResultList.get(i);
                        }
                    }
                    if (validResultList.get(i).label == 14 && isTaTouInnerTopGanTaResult(centerXTaTouResult, validResultList.get(i)) && isInResult(validResultList.get(i), centerXDaoXianResult)) {
                        if (centerXGanTaResult == null || centerXGanTaResult.getCenterY() < validResultList.get(i).getCenterY()) {
                            centerXGanTaResult = validResultList.get(i);
                        }
                    }
                }

            }
        } else {
            for (int i = 0; i < validResultList.size(); i++) {
                if (validResultList.get(i).label == 6) {
                    if (centerXTaTouResult == null || (centerXTaTouResult.getCenterY() < validResultList.get(i).getCenterY() && Math.abs(centerXTaTouResult.getCenterX() - width / 2f) > Math.abs(validResultList.get(i).getCenterX() - width / 2f))) {
                        centerXTaTouResult = validResultList.get(i);
                    }
                }
            }
            Log.i(TAG, stagePrefix + "validResultList 不存在centerXDaoXianResult  存在 centerXTaTouResult:" + centerXTaTouResult);
            if (centerXTaTouResult != null) {
                for (int i = 0; i < validResultList.size(); i++) {
                    if (validResultList.get(i).label == 16 && isInResult(validResultList.get(i), centerXTaTouResult) && isGanTouInnerTopTaTouResult(validResultList.get(i), centerXTaTouResult)) {
                        if (centerXGanTouResult == null || (centerXGanTouResult.getCenterY() < validResultList.get(i).getCenterY() && Math.abs(centerXGanTouResult.getCenterX() - width / 2f) > Math.abs(validResultList.get(i).getCenterX() - width / 2f))) {
                            centerXGanTouResult = validResultList.get(i);
                        }
                    }
                    if (validResultList.get(i).label == 14 && isTaTouInnerTopGanTaResult(centerXTaTouResult, validResultList.get(i))) {
                        if (centerXGanTaResult == null || (centerXGanTaResult.getCenterY() < validResultList.get(i).getCenterY() && Math.abs(centerXGanTaResult.getCenterX() - width / 2f) > Math.abs(validResultList.get(i).getCenterX() - width / 2f))) {
                            centerXGanTaResult = validResultList.get(i);
                        }
                    }
                }
            }
        }
        if (centerXTaTouResult != null) {
            if (centerXGanTouResult != null) {
                centerTatouResult = centerXGanTouResult;
                Log.i(TAG, stagePrefix + "validResultList 存在目标杆头框 :" + centerTatouResult);
            } else if (centerXGanTaResult != null) {
                centerTatouResult = centerXGanTaResult;
                Log.i(TAG, stagePrefix + "validResultList 存在目标杆塔框 :" + centerTatouResult);
            } else {
                centerTatouResult = centerXTaTouResult;
                Log.i(TAG, stagePrefix + "validResultList 存在目标塔头框 :" + centerTatouResult);
            }
        }
        return centerTatouResult != null;
    }

    private static final double STEEP_HILL_DEFAULT_SLOP = 30.0;
    private static final double SMALL_HILL_DEFAULT_SLOP = 15.0;

    //循着坡度上升一段距离
    private void goForwardWithSlop() throws InterruptedException {
        if (lostTargetStartTime == 0L) {
            lostTargetStartTime = System.currentTimeMillis();
        }
        long callHelpTimeLimit = 32_000L;
        long detectLostTime = System.currentTimeMillis() - lostTargetStartTime;

        if (detectLostTime < callHelpTimeLimit) {
            //沿着坡度上升飞行
            //往前走一段距离
            double speedLevel = AiriaFlightController.getSpeedLevel();
            float startSpeed = (float) (1.0 / speedLevel);
            float speedForward = Math.min(startSpeed + ((float) detectLostTime / 3000L), (float) (3.0 / speedLevel));
            double degree = SMALL_HILL_DEFAULT_SLOP;
            if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Steep_Uphill) {
                degree = STEEP_HILL_DEFAULT_SLOP;
            } else if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Small_Uphill) {
                degree = SMALL_HILL_DEFAULT_SLOP;
            }
            goContinueWithSlop(degree, speedForward);
            Log.i(TAG, stagePrefix + String.format("%s 目标丢失，尝试往前飞，速度: %s,坡度：%s", stagePrefix, speedForward, degree));
        } else {
            hover();
            callTowerLocationHelp();
        }
    }

    private boolean isVerticalTarget(Result result) {
        //angle角度值为右侧为0°，逆时针旋转一圈，x轴正方向0，y轴正方向90，x轴负方向180，y轴负方向-90
        double angle = Math.toDegrees(Math.atan2(result.getHeight(), result.getWidth()));
        Log.i(TAG, stagePrefix + "-" + " isVerticalTarget angle：" + angle);
        //两个识别框中心的角度要偏向于Y轴
        return (Math.abs(angle) > 60 && Math.abs(angle) < 120);
    }

    private void checkTowerHeadWhenUphill() {
        double gimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        boolean isUpHill = peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Small_Uphill || peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Steep_Uphill;
        Log.i(TAG, stagePrefix + " checkTowerHeadWhenUphill 当前云台角度：" + gimbalPitch + ";isUpHill:" + isUpHill);
        if (gimbalPitch > -20 && isUpHill) {
            Result preferDaoXianResult = null;
            if (!validResultList.isEmpty()) {
                for (int i = 0; i < validResultList.size(); i++) {
                    if (validResultList.get(i).label == 6) {
                        Log.i(TAG, stagePrefix + " checkTowerHeadWhenUphill 已存在有效塔头框，所以不做处理");
                        return;
                    }
                }
                for (int i = 0; i < validResultList.size(); i++) {
                    Result result = validResultList.get(i);
                    if (result.label == 60) {
                        if ((preferDaoXianResult == null || result.notOnEdgeAndCloserToBottomThan(preferDaoXianResult, width)) && isVerticalTarget(result) && result.y1 > 100) {
                            preferDaoXianResult = result;
                        }
                    }
                }
            }
            Log.i(TAG, stagePrefix + " checkTowerHeadWhenUphill 过滤完的导线框：" + preferDaoXianResult);
            if (preferDaoXianResult != null) {
                Result headResult = new Result();
                headResult.x1 = (int) (preferDaoXianResult.getCenterX() - 20);
                headResult.y1 = preferDaoXianResult.y1;
                headResult.x2 = (int) (preferDaoXianResult.getCenterX() + 20);
                headResult.y2 = (int) (headResult.y1 + headResult.getWidth() / 2f);
                headResult.label = 6;
                Log.i(TAG, stagePrefix + " checkTowerHeadWhenUphill 虚拟出来的塔头框：" + headResult);
                validResultList.add(headResult);
            }
        }
    }

    private long lostTargetStartTime = 0L;


    //云台俯仰角调整间隔
    private static final float GIMBAL_INTERVAL = 30f;

    //等待到什么时间
    private long waitUntilTime = 0L;


    //无有效目标进入
    private void onNoValidResult() throws InterruptedException {
        long callHelpTimeLimit = 3_000L;
        long detectLostTime = System.currentTimeMillis() - (lastDetectTime > 0 ? lastDetectTime : flyToTowerStageStartTime);

        switch (peiWangNavSetting.getTerrainType()) {
            case PeiWangNavSetting.TerrainType.Flat:
            case PeiWangNavSetting.TerrainType.Downhill:
                callHelpTimeLimit = 32_000L;

                //超时呼叫人工辅助,未超时做一些自动找塔逻辑
                if (detectLostTime < callHelpTimeLimit) {
                    double speedLevel = AiriaFlightController.getSpeedLevel();
                    // 从起始速递，每隔一定时间递增
                    float startSpeed = (float) (3.5 / speedLevel);
                    float speedForward = Math.min(startSpeed + ((float) detectLostTime / 3000L), (float) (5.0 / speedLevel));
                    setControlSpeedWithNoTarget(speedForward);
                    Log.i(TAG, stagePrefix + String.format("%s 目标丢失，尝试往前飞，速度: %s", stagePrefix, speedForward));
                } else {
                    hover();
                    callTowerLocationHelp();
                }
                break;
            case PeiWangNavSetting.TerrainType.Steep_Uphill:
            case PeiWangNavSetting.TerrainType.Small_Uphill:
                goForwardWithSlop();
                break;
            default:
                callHelpTimeLimit = 3_000L;
                //超时呼叫人工辅助
                if (detectLostTime > callHelpTimeLimit) {
                    hover();
                    callTowerLocationHelp();
                }
                break;
        }
    }

    private long lstUpdateTrackTargetTime = -1;

    private long quickFlyDownStartTime = -1L;
    private boolean quickFlyDownAlertPlayed;
    private boolean alignChannelEnabled = true;
    private boolean fullSpeedFlyAlertPlayed;

    // 辅助点塔头提供的垂向参考角度
    private double verticalDegreeFromManualHelp = 181;

    private void resetVerticalDegreeFromManualHelp() {
        verticalDegreeFromManualHelp = 181;
    }

    private void setControlSpeedWithNoTarget(float flySpeed) throws InterruptedException {
        double flySpeedForward;
        double flySpeedUpward;
        // 仅允许平飞或上飞
        if (Math.abs(verticalDegreeFromManualHelp) <= 180 && verticalDegreeFromManualHelp > 0) {
            double verticalFlyRadius = Math.toRadians(verticalDegreeFromManualHelp);
            flySpeedForward = flySpeed * Math.abs(Math.cos(verticalFlyRadius));
            flySpeedUpward = flySpeed * Math.sin(verticalFlyRadius);
            // 上飞限速
            flySpeedUpward = Math.min(flySpeedUpward, 0.5F / kp);
        } else {
            flySpeedForward = flySpeed;
            flySpeedUpward = 0;
        }

        //flySpeedForward = updateSpeedWithCheckObstacle(flySpeedForward, OBSTACLE_DIRECTION_FORWARD);
        setControlSpeedWithFixRate(0, flySpeedForward, 0, flySpeedUpward);
    }

    //沿着坡度飞行
    private void goContinueWithSlop(double verticalDegree, float flySpeed) throws InterruptedException {
        Log.i(TAG, stagePrefix + "goContinueWithSlop verticalDegree:" + verticalDegree + ";flySpeed:" + flySpeed);
        double flySpeedForward;
        double flySpeedUpward;


        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        boolean uavNearNextTower = (currentGimbalPitch < -40);
        if (uavNearNextTower) {
            Log.i(TAG, stagePrefix = "已靠近塔");
            return;
        }
        // 仅允许平飞或上飞
        if (Math.abs(verticalDegree) <= 180 && verticalDegree > 0) {
            double verticalFlyRadius = Math.toRadians(verticalDegree);
            flySpeedForward = flySpeed * Math.abs(Math.cos(verticalFlyRadius));
            flySpeedUpward = flySpeed * Math.sin(verticalFlyRadius);
            // 上飞限速,最大3m
            flySpeedUpward = Math.min(flySpeedUpward, 3 / kp);
        } else {
            flySpeedForward = flySpeed;
            flySpeedUpward = 0;
        }

        //flySpeedForward = updateSpeedWithCheckObstacle(flySpeedForward, OBSTACLE_DIRECTION_FORWARD);
        setControlSpeedWithFixRate(0, flySpeedForward, 0, flySpeedUpward);
    }

    //上一次导线宽度占比
    private float lastDaoxianWidthRation = -0f;

    /**
     * @param target4AdjustAlt 用于防地飞行的虚拟塔头
     * @param target4Focus     目标塔头
     * @param daoxianResult    目标导线
     * @param width
     * @param height
     * @return
     */

    private boolean setControlSpeedWithAdjustAlt(@Nullable Result target4AdjustAlt, @Nullable Result target4Focus, @Nullable Result daoxianResult,
                                                 int width, int height) throws InterruptedException {
        // 是否可以控制上升/下降（否则就是平飞）
        // 0: 平飞，1：仅允许上升，2：升降均可
        int controlAltFlag = 2;
        if (target4AdjustAlt == null) {
            controlAltFlag = 0;
        } else {
            if (daoxianResult != null) {
                //判断导线宽度占比,过大不下降
                float daoxianWidthRation = daoxianResult.getWidth() / width;
                if (daoxianWidthRation >= peiWangNavSetting.getDaoxianMaxWidthScale()) {
                    Log.i(TAG, stagePrefix + "daoxianWidthRation:" + daoxianWidthRation);
                    controlAltFlag = 1;
                }
                lastDaoxianWidthRation = daoxianWidthRation;
            } else {
                if (lastDaoxianWidthRation >= peiWangNavSetting.getDaoxianMaxWidthScale()) {
                    Log.i(TAG, stagePrefix + "lastDaoxianWidthRation:" + lastDaoxianWidthRation);
                    controlAltFlag = 1;
                }
            }
        }
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;

        boolean uavNearNextTower = (currentGimbalPitch < -55);
        if (uavNearNextTower) {
            Log.i(TAG, "fly align tower: disable adjust alt, gimbal pitch limit: " + currentGimbalPitch);
            controlAltFlag = 0;
        }

        // 是否近似平地
        boolean approximateFlatGround = false;
        double towerHeadAngleK = 0;
        double towerHeadAngleSpeedToCenterX = 0;
        double daoxianAngleSpeedToCenterX = 0;
        // 导线结果 > 塔头结果
        double angleSpeedToCenterX = 0;
        double verticalFlyRadius = 0;
        if (controlAltFlag > 0) {
            // 保护机制，防止飞的过近（之前是平飞，现在有上升/下降）
            float maxRatio4Focus = Math.max(target4Focus.getHeight() / height, target4Focus.getWidth() / width);
            if (maxRatio4Focus > 0.45F) {
                hover();
                Log.i(TAG, stagePrefix + "fly align tower: disable adjust alt, tower ratio too large: " + maxRatio4Focus);
                // 此时飞机可以上升（因为当飞机从低于塔头往上飞时，与塔头齐平塔头会出现一次最大，但是此时仍然可以上升）
                controlAltFlag = 1;
            }

            float flyCenterY;
            if (target4Focus.isManualSet) {
                // 如果是辅助点塔，则偏移量适当降低，因为辅助点塔的塔头框较大
                // 如果是辅助点塔，则不允许下降（在误识别低头情况下，会出现不管怎么点塔都是下降）
                float towerAltOffset = getTowerSize(target4Focus);
                flyCenterY = target4Focus.y1 - towerAltOffset;
                controlAltFlag = 1;
            } else {
                float towerAltOffset = calTowerAltOffset(target4Focus);
                flyCenterY = target4AdjustAlt.y1 - towerAltOffset;
            }

            double towerHeadAngleDist = target4Focus.getCenterX() - (width / 2F);
            if (Math.abs(towerHeadAngleDist) > 12) {
                towerHeadAngleSpeedToCenterX = towerHeadAngleDist / width * yawAngleW;
                towerHeadAngleK = Math.tan(Math.toRadians(towerHeadAngleSpeedToCenterX));
            }

            float verticalFlyDegree = PeiwangUtil.calVerticalFlyDegree(flyCenterY, height, pitchAngleW);
            if (target4Focus.isManualSet) {
                verticalDegreeFromManualHelp = verticalFlyDegree;
            } else {
                resetVerticalDegreeFromManualHelp();
            }
            Log.i(TAG, stagePrefix + "fly align tower: vertical fly degree: " + verticalFlyDegree);
            if (!target4Focus.isManualSet && Math.abs(verticalFlyDegree) < 2) {
                approximateFlatGround = true;
            }
            if (/*Math.abs(verticalFlyDegree - 0) < 5 ||
                    Math.abs(verticalFlyDegree - (-90)) < 5*/false) {
                Log.i(TAG, stagePrefix + "fly align tower: disable adjust alt, alt ok, " + verticalFlyDegree);
                controlAltFlag = 0;
            } else {
                verticalFlyRadius = Math.toRadians(verticalFlyDegree);
            }
        }
        if (daoxianResult != null) {
            double daoxianAngleDist = daoxianResult.getCenterX() - (width / 2F);
            if (Math.abs(daoxianAngleDist) > 12) {
                daoxianAngleSpeedToCenterX = daoxianAngleDist / width * yawAngleW;
            }
        }
        if (target4Focus != null && !target4Focus.isManualSet) {
            angleSpeedToCenterX = towerHeadAngleSpeedToCenterX;
        } else if (daoxianResult != null) {
            angleSpeedToCenterX = daoxianAngleSpeedToCenterX;
            Log.i(TAG, stagePrefix + "no tower head, use daoxian for yaw control, angleSpeed: " + angleSpeedToCenterX);
        }

        angleSpeedToCenterX = towerHeadAngleSpeedToCenterX;

        double flyAlignTowerJiajiao = 181;
        // 无人机是否偏离通道
        boolean uavFarFromChannel = false;
        // 非首塔 && 识别到塔头 && 下一级塔不在附近（太近，防止计算出错）
        if (alignChannelEnabled && !firstTower() && ((target4Focus != null && !target4Focus.isManualSet) || daoxianResult != null) && !peiWangNavHandler.isNextTowerNear()) {
            // todo 导线结果作用范围：找到可信的塔头之前
            // 选择较为接近屏幕中心的目标
            if (target4Focus != null && daoxianResult != null && Math.abs(daoxianAngleSpeedToCenterX) < Math.abs(angleSpeedToCenterX)) {
                angleSpeedToCenterX = daoxianAngleSpeedToCenterX;
            }

            double crtUavLat = lat();
            double crtUavLng = lng();

            double distance2Tower = GpsUtils.distance(startPoint[0], startPoint[1], crtUavLat, crtUavLng);
            // 距离过小可能产生计算误差
            boolean uavNearLstTower = (distance2Tower < 0.5);
            if (!uavNearLstTower && currentGimbalPitch > -60) {
                double tower2UavDegree = WayPointKit.getA(startPoint[0], startPoint[1], crtUavLat, crtUavLng);

                // 垂直于（无人机和塔头连线）的角度
                //double temp = DegreeConvertUtil.toMinus180To0To180(tower2UavDegree - 90);
                double aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                aircraftYaw += angleSpeedToCenterX;
                aircraftYaw = DegreeConvertUtil.toMinus180To0To180(aircraftYaw);
                double jiajiao = DegreeConvertUtil.minusYawWithFuhao(aircraftYaw, tower2UavDegree);
                if (Math.abs(jiajiao) > 1 && Math.abs(jiajiao) < 120) {
                    flyAlignTowerJiajiao = jiajiao;
                    // TODO: 2024/4/12 如果是通道的计算，是否精准?
                    if (Math.abs(jiajiao) > 6) {
                        uavFarFromChannel = true;
                    }

                    Log.i(TAG, stagePrefix + String.format("fly align tower, cal r speed, %s, %s, %s", tower2UavDegree, aircraftYaw, jiajiao));
                }
            } else if (uavNearLstTower) {
                angleSpeedToCenterX = 0;
                towerHeadAngleK = 0;
            }
        }

        double kp = AiriaFlightController.getSpeedLevel();

        double flySpeed = -1;
        if (target4Focus == null) {
            flySpeed = getNoValidTowerHeadResultSpeed();
            Log.i(TAG, stagePrefix + "no tower head result, use default speed: " + flySpeed);
        } else {
            float degree2TowerCenter = PeiwangUtil.calVerticalFlyDegree(target4Focus.getCenterY(), height, pitchAngleW);
            Log.i(TAG, stagePrefix + String.format("%s %s识别到 %s, 和塔头夹角: %s", stagePrefix, firstTower(), target4Focus, degree2TowerCenter));
            // 平地不偏离通道情况下：快速前进
            // 暂时禁用高速飞行
            approximateFlatGround = false;
            if (!firstTower() && approximateFlatGround && !uavFarFromChannel &&
                    !target4Focus.isManualSet && degree2TowerCenter > -55) {
                // todo 距离塔头一开始0.5米内也会进入此方案，影响待验证
                // 平地场景下：估算得出无人机离塔头距离（米）
                double disFromUav2TowerTop = 6;
                // 角速度（度）
                double jiaosuduInDegree = -12;
                flySpeed = Math.abs((disFromUav2TowerTop / Math.tan(Math.toRadians(degree2TowerCenter))) -
                        (disFromUav2TowerTop / Math.tan(Math.toRadians(degree2TowerCenter + jiaosuduInDegree)))) / kp;

                Velocity3D velocity3D = KeyManager.getInstance().getValue(KeyTools.createKey(FlightControllerKey.KeyAircraftVelocity));
                if (velocity3D != null && velocity3D.getX() != null && velocity3D.getY() != null) {
                    double speedPower = velocity3D.getX() * velocity3D.getX() + velocity3D.getY() * velocity3D.getY();
                    // 速度过快语音提示
                    if (speedPower > 6.5 * 6.5 && !fullSpeedFlyAlertPlayed) {
                        fullSpeedFlyAlertPlayed = true;
                        PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.alert_full_speed_fly);
                    }
                }
            } else {
                // 假设平地场景，飞机距离通道上方3米
                if (degree2TowerCenter > -90) {
                    // 俯仰角越接近-90度（越朝下），设置越小的 OFFSET_ALT，使推算的水平距离 offsetDis2Target 更小，从而让限速 flySpeed 更小
                    final double OFFSET_ALT_2_TOWER_IN_FLAT_GROUD;
                    if (degree2TowerCenter > -20) {
                        OFFSET_ALT_2_TOWER_IN_FLAT_GROUD = 3.0;
                    } else if (degree2TowerCenter > -21 && (target4Focus.getWidth() > width * 0.1 || target4Focus.getHeight() > height * 0.1)) {
                        OFFSET_ALT_2_TOWER_IN_FLAT_GROUD = 2.0;
                    } else if (degree2TowerCenter > -30 && (target4Focus.getWidth() > width * 0.15 || target4Focus.getHeight() > height * 0.15)) {
                        OFFSET_ALT_2_TOWER_IN_FLAT_GROUD = 1.5;
                    } else if (target4Focus.getWidth() > width * 0.2 || target4Focus.getHeight() > height * 0.2) {
                        OFFSET_ALT_2_TOWER_IN_FLAT_GROUD = 1.2;
                    } else {
                        OFFSET_ALT_2_TOWER_IN_FLAT_GROUD = 2.0;
                    }

                    final double offsetDis2Target = Math.abs(OFFSET_ALT_2_TOWER_IN_FLAT_GROUD / Math.tan(Math.toRadians(degree2TowerCenter)));
                    flySpeed = peiWangNavHandler.calMaxSpeedThatCanStopX(offsetDis2Target);
                }
                // if (degree2TowerCenter > (INIT_GIMBAL_PITCH - 1)) {
                //     flySpeed = 6.0;
                // } else if (degree2TowerCenter > -35) {
                //     flySpeed = 4.0;
                // } else if (degree2TowerCenter > -55) {
                //     flySpeed = 2.0;
                // } else if (degree2TowerCenter > -70) {
                //     flySpeed = 1.6;
                // } else if (currentGimbalPitch/*degree2TowerCenter*/ > -85) {
                //     flySpeed = 0.8;
                // }
            }
        }
        if (flySpeed == -1) {
            return false;
        }


        double flySpeedForward;
        double flySpeedUpward;
        double flySpeedRight;
        double flySpeedYaw = angleSpeedToCenterX;
        if (controlAltFlag > 0) {
            flySpeedForward = flySpeed * Math.abs(Math.cos(verticalFlyRadius));
            flySpeedUpward = flySpeed * Math.sin(verticalFlyRadius);
            // 如果是下降，限速2米/秒
            // todo 根据云台角度设置速度阈值
            flySpeedUpward = Math.max(flySpeedUpward, -2 / kp);
            // 如果是辅助点塔 & 点击位置靠近屏幕顶部，则强制上升
            if (target4Focus.isManualSet && target4Focus.getCenterY() < 80) {
                flySpeedUpward = Math.max(0.5F / kp, flySpeedUpward);
            }
            // 仅允许上升
            if (controlAltFlag < 2) {
                flySpeedUpward = Math.max(0, flySpeedUpward);
            }
        } else {
            flySpeedForward = flySpeed;
            flySpeedUpward = 0;
        }
        if (target4Focus == null && daoxianResult != null) {
            double daoxianAngleDist = daoxianResult.getCenterX() - (width / 2F);
            if (Math.abs(daoxianAngleDist) > 12) {
                double daoxianAngleK = Math.tan(Math.toRadians(daoxianAngleDist / width * yawAngleW));
                flySpeedRight = flySpeedForward * daoxianAngleK;
                Log.i(TAG, stagePrefix + "fly align tower: adjust right speed by daoxian, angleDist: " + daoxianAngleDist + ", angleK: " + daoxianAngleK);
            } else {
                flySpeedRight = 0;
            }
            if (Math.abs(angleSpeedToCenterX) > 2) {
                flySpeedYaw = angleSpeedToCenterX * 1.3;
                Log.i(TAG, stagePrefix + "only daoxian detected, enhance yaw speed: " + flySpeedYaw);
            }
        } else {
            flySpeedRight = flySpeedForward * towerHeadAngleK;
        }

        if (flyAlignTowerJiajiao < 181) {
            if (flyAlignTowerJiajiao > 45) {
                flyAlignTowerJiajiao = 90 - flyAlignTowerJiajiao;
            } else if (flyAlignTowerJiajiao < -45) {
                flyAlignTowerJiajiao = -90 - flyAlignTowerJiajiao;
            }
            // jiajiao范围：[-45, 45]
            double radius = Math.toRadians(flyAlignTowerJiajiao);
            flySpeedRight = flySpeedForward * Math.tan(radius);
            // 防止动作太大
            flySpeedRight *= 0.8F;

            // 如果飞机横向速度方向 和 偏航方向 【相反】，则偏航会被横向给抵消，需要适当增幅
            // TODO: 2023/11/25 是否根据角度动态增幅
            if (Math.abs(flyAlignTowerJiajiao) > 20 && adjustDirectionNotSame(flySpeedYaw, flySpeedRight)) {
                Log.i(TAG, stagePrefix + "fly align tower, power up yaw speed: " + flySpeedYaw);
                flySpeedYaw *= 1.6F;
            }
        }

        // 播报快速下降提示，一般情况下，下降速度不会超过 1m/s，要么落差很大，要么异常识别
        /* boolean shouldPlayQuickFLyDownAlert = (flySpeedUpward * kp < -1);
        if (shouldPlayQuickFLyDownAlert) {
            if (!quickFlyDownAlertPlayed) {
                long crtTime = System.currentTimeMillis();
                if (quickFlyDownStartTime == -1L) {
                    quickFlyDownStartTime = crtTime;
                } else if (crtTime - quickFlyDownStartTime > 840) {
                    quickFlyDownAlertPlayed = true;
                    PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.alert_quick_fly_down);
                }
            }
        } else {
            if (quickFlyDownStartTime != -1L) {
                Log.i(TAG, stagePrefix + "fly align tower, quick fly down canceled: " + (System.currentTimeMillis() - quickFlyDownStartTime));
            }
            quickFlyDownStartTime = -1L;
        } */
        flySpeedForward = updateSpeedWithCheckObstacle(flySpeedForward, OBSTACLE_DIRECTION_FORWARD);
        /* if (target4Focus != null && (height - target4Focus.getCenterY()) < 200) {
            //塔头靠近底部,限制前进速度,避免跳塔
            Log.i(TAG, stagePrefix + "setControlSpeedWithAdjustAlt height - target4Focus.centerY=" + (height - target4Focus.getCenterY()));
            flySpeedForward = flySpeedForward * (1 - target4Focus.getCenterY() / height) - 0.2;
            if (flySpeedForward < 0) {
                flySpeedForward = 0.0;
            }
        } */
        setControlSpeedWithFixRate(flySpeedRight, flySpeedForward, flySpeedYaw, flySpeedUpward, target4Focus);
        return true;
    }

    //基于导线前行，并增加一定垂直速度, 坡度
    private boolean setControlSpeedWithAdjustAltByDaoxian(double verticalFlyRadius, @Nullable Result daoxianResult,
                                                          int width, int height) throws InterruptedException {
        // 是否可以控制上升/下降（否则就是平飞）
        // 0: 平飞，1：仅允许上升，2：升降均可
        int controlAltFlag = 1;
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;

        boolean uavNearNextTower = (currentGimbalPitch < -55);
        if (uavNearNextTower) {
            Log.i(TAG, "fly align tower: disable adjust alt, gimbal pitch limit: " + currentGimbalPitch);
            controlAltFlag = 0;
        }

        // 是否近似平地
        double towerHeadAngleK = 0;
        double towerHeadAngleSpeedToCenterX = 0;
        double daoxianAngleSpeedToCenterX = 0;
        double angleSpeedToCenterX = 0;


        if (daoxianResult != null) {
            double daoxianAngleDist = daoxianResult.getCenterX() - (width / 2F);
            if (Math.abs(daoxianAngleDist) > 12) {
                daoxianAngleSpeedToCenterX = daoxianAngleDist / width * yawAngleW;
            }
        }
        angleSpeedToCenterX = towerHeadAngleSpeedToCenterX;

        double flyAlignTowerJiajiao = 181;
        // 无人机是否偏离通道
        boolean uavFarFromChannel = false;
        // 非首塔 && 识别到塔头 && 下一级塔不在附近（太近，防止计算出错）
        if (alignChannelEnabled && !firstTower() && daoxianResult != null && !peiWangNavHandler.isNextTowerNear()) {
            // todo 导线结果作用范围：找到可信的塔头之前
            // 选择较为接近屏幕中心的目标
            if (Math.abs(daoxianAngleSpeedToCenterX) < Math.abs(angleSpeedToCenterX)) {
                angleSpeedToCenterX = daoxianAngleSpeedToCenterX;
            }

            double crtUavLat = lat();
            double crtUavLng = lng();

            double distance2Tower = GpsUtils.distance(startPoint[0], startPoint[1], crtUavLat, crtUavLng);
            // 距离过小可能产生计算误差
            boolean uavNearLstTower = (distance2Tower < 0.5);
            if (!uavNearLstTower && currentGimbalPitch > -60) {
                double tower2UavDegree = WayPointKit.getA(startPoint[0], startPoint[1], crtUavLat, crtUavLng);

                // 垂直于（无人机和塔头连线）的角度
                //double temp = DegreeConvertUtil.toMinus180To0To180(tower2UavDegree - 90);
                double aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
                aircraftYaw += angleSpeedToCenterX;
                aircraftYaw = DegreeConvertUtil.toMinus180To0To180(aircraftYaw);
                double jiajiao = DegreeConvertUtil.minusYawWithFuhao(aircraftYaw, tower2UavDegree);
                if (Math.abs(jiajiao) > 1 && Math.abs(jiajiao) < 120) {
                    flyAlignTowerJiajiao = jiajiao;
                    // TODO: 2024/4/12 如果是通道的计算，是否精准?
                    if (Math.abs(jiajiao) > 6) {
                        uavFarFromChannel = true;
                    }

                    Log.i(TAG, stagePrefix + String.format("fly align tower, cal r speed, %s, %s, %s", tower2UavDegree, aircraftYaw, jiajiao));
                }
            } else if (uavNearLstTower) {
                angleSpeedToCenterX = 0;
                towerHeadAngleK = 0;
            }
        }


        double kp = AiriaFlightController.getSpeedLevel();

        double flySpeed = -1;

        flySpeed = getNoValidTowerHeadResultSpeed();
        Log.i(TAG, stagePrefix + "flySpeed=" + flySpeed);

        if (flySpeed == -1) {
            return false;
        }


        double flySpeedForward;
        double flySpeedUpward;
        double flySpeedRight;
        double flySpeedYaw = angleSpeedToCenterX;
        if (controlAltFlag > 0) {
            flySpeedForward = flySpeed * Math.abs(Math.cos(verticalFlyRadius));
            flySpeedUpward = flySpeed * Math.sin(verticalFlyRadius);
            // 如果是下降，限速2米/秒
            // todo 根据云台角度设置速度阈值
            flySpeedUpward = Math.max(flySpeedUpward, -2 / kp);
            // 仅允许上升
            if (controlAltFlag < 2) {
                flySpeedUpward = Math.max(0, flySpeedUpward);
            }
        } else {
            flySpeedForward = flySpeed;
            flySpeedUpward = 0;
        }

        if (daoxianResult != null) {
            double daoxianAngleDist = daoxianResult.getCenterX() - (width / 2F);
            if (Math.abs(daoxianAngleDist) > 12) {
                double daoxianAngleK = Math.tan(Math.toRadians(daoxianAngleDist / width * yawAngleW));
                flySpeedRight = flySpeedForward * daoxianAngleK;
                Log.i(TAG, stagePrefix + "fly align tower: adjust right speed by daoxian, angleDist: " + daoxianAngleDist + ", angleK: " + daoxianAngleK);
            } else {
                flySpeedRight = 0;
            }
        } else {
            flySpeedRight = flySpeedForward * towerHeadAngleK;
        }

        if (flyAlignTowerJiajiao < 181) {
            if (flyAlignTowerJiajiao > 45) {
                flyAlignTowerJiajiao = 90 - flyAlignTowerJiajiao;
            } else if (flyAlignTowerJiajiao < -45) {
                flyAlignTowerJiajiao = -90 - flyAlignTowerJiajiao;
            }
            // jiajiao范围：[-45, 45]
            double radius = Math.toRadians(flyAlignTowerJiajiao);
            flySpeedRight = flySpeedForward * Math.tan(radius);
            // 防止动作太大
            flySpeedRight *= 0.8F;

            // 如果飞机横向速度方向 和 偏航方向 【相反】，则偏航会被横向给抵消，需要适当增幅
            // TODO: 2023/11/25 是否根据角度动态增幅
            if (Math.abs(flyAlignTowerJiajiao) > 20 && adjustDirectionNotSame(flySpeedYaw, flySpeedRight)) {
                Log.i(TAG, stagePrefix + "fly align tower, power up yaw speed: " + flySpeedYaw);
                flySpeedYaw *= 1.6F;
            }
        }

        // 播报快速下降提示，一般情况下，下降速度不会超过 1m/s，要么落差很大，要么异常识别
        boolean shouldPlayQuickFLyDownAlert = (flySpeedUpward * kp < -1);
        if (shouldPlayQuickFLyDownAlert) {
            if (!quickFlyDownAlertPlayed) {
                long crtTime = System.currentTimeMillis();
                if (quickFlyDownStartTime == -1L) {
                    quickFlyDownStartTime = crtTime;
                } else if (crtTime - quickFlyDownStartTime > 840) {
                    quickFlyDownAlertPlayed = true;
                    PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.alert_quick_fly_down);
                }
            }
        } else {
            if (quickFlyDownStartTime != -1L) {
                Log.i(TAG, stagePrefix + "fly align tower, quick fly down canceled: " + (System.currentTimeMillis() - quickFlyDownStartTime));
            }
            quickFlyDownStartTime = -1L;
        }
        Log.i(TAG, stagePrefix + "flySpeedForward=" + flySpeedForward);
        flySpeedForward = updateSpeedWithCheckObstacle(flySpeedForward, OBSTACLE_DIRECTION_FORWARD);

        setControlSpeedWithFixRate(flySpeedRight, flySpeedForward, flySpeedYaw, flySpeedUpward);
        return true;
    }

    public void setControlSpeedWithFixRate(double speedRight,
                                           double speedForward,
                                           double speedYawCounterClockWise,
                                           double speedUpward) throws InterruptedException {
        setControlSpeedWithFixRate(speedRight, speedForward, speedYawCounterClockWise, speedUpward, null);
    }

    public void setControlSpeedWithFixRate(double speedRight,
                                           double speedForward,
                                           double speedYawCounterClockWise,
                                           double speedUpward,
                                           @Nullable Result closedTowerHeadResult) throws InterruptedException {
        if (setControlSpeedWithCheckPl(speedRight, speedForward, speedYawCounterClockWise, speedUpward, closedTowerHeadResult, uavReachTowerTopCenter)) {
            onFly2TowerEnd();
            isNearTowerOK = true;
        }
    }

    private float getNoValidTowerHeadResultSpeed() {
        long callHelpTimeLimit = 32_000L;
        double startSpeedConstant = 3.5;
        double maxSpeedConstant = 5.0;
        if (PeiWangNavSetting.TerrainType.Steep_Uphill == PeiWangNavHandler.getInstance().getPeiWangNavSetting().getTerrainType() ||
                PeiWangNavSetting.TerrainType.Small_Uphill == PeiWangNavHandler.getInstance().getPeiWangNavSetting().getTerrainType()) {
            startSpeedConstant = 1.0;
            maxSpeedConstant = 3.0;
        }


        long detectLostTime = System.currentTimeMillis() - (lastDetectTime > 0 ? lastDetectTime : flyToTowerStageStartTime);
        if (detectLostTime < callHelpTimeLimit) {
            double speedLevel = AiriaFlightController.getSpeedLevel();
            // 从起始速递，每隔一定时间递增
            float startSpeed = (float) (startSpeedConstant / speedLevel);
            float speedForward = Math.min(startSpeed + (detectLostTime / 3000L), (float) (maxSpeedConstant / speedLevel));
            return speedForward;
        }
        return -1;
    }

    private void onNoValidTowerHeadResult() throws InterruptedException {
        //rotateGimbalPitch2FocusTower(null, height);

        float speedForward = getNoValidTowerHeadResultSpeed();
        if (speedForward > 0) {
            setControlSpeedWithNoTarget(speedForward);
            Log.i(TAG, String.format("%s 目标丢失，尝试往前飞，速度: %s", stagePrefix, speedForward));
        } else {
            hover();
            callTowerLocationHelp();
        }
    }

    private boolean adjustDirectionNotSame(double one, double two) {
        if ((one > 0 && two < 0) || (one < 0 && two > 0)) {
            return true;
        }
        return false;
    }

    private float getTowerSize(Result target) {
        int minTowerSize = 20;
        int maxTowerSize = 100;
        //return Math.max(target.getHeight(), target.getWidth());
        return (float) Math.max(Math.min(target.getWidth(), maxTowerSize), minTowerSize);
    }

    private float calTowerAltOffset(Result target) {
        float towerSize = getTowerSize(target);
        float towerAltOffset = towerSize * 1.2F;
        return towerAltOffset;
    }

    private void callTowerLocationHelp() {
        boolean notFindTowerDirection = (!isHeadPointToTower && headDirectionToNextTower < -199);
        boolean notNearTower = isHeadPointToTower && !isNearTowerOK;
        boolean notInCenterOfTower = isNearTowerOK && !locationOK;
        if (notFindTowerDirection || notNearTower || notInCenterOfTower) {
            Log.i(TAG, stagePrefix + "提示需要协助点击杆塔塔头位置");
            PeiWangNavHandler.getInstance().callForHelp(MaicroVoice.lead_to_the_tower, "无法确定杆塔位置，请手动短按屏幕上的目标塔头协助");
        }
    }

    @Override
    public void makeAiDetectReady() throws InterruptedException {
        PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_flying_to_tower);
        AiProvider.getINSTANCE().makeReadyTargetDetectModel(AiProvider.ModelType.Pei_Dian_Nav_go, true);
        if (isThreadInterrupt()) {
            throw new InterruptedException("被中断");
        }
        if (!AiProvider.getINSTANCE().isInited()) {
            onError(AiProvider.ModelType.Pei_Dian_Nav_go + "初始化失败");
            return;
        }
        AiriaRcButtonController.gimbalYawCenterSync();
        //Thread.sleep(2000);
        if (!AiriaFlightController.isGimbalDown() || peiWangNavSetting.isTongdaoKuaixun()) {
            float initGimbalPitch = INIT_GIMBAL_PITCH;
            if (peiWangNavHandler.isNextTowerNear()) {
                // todo 此处云台值需要根据下降高度动态调整
                // todo 如果长时间没有检测到塔，需要抬头
                // 获取上一个塔的拍摄策略
                TowerShotStrategy shotStrategy = peiWangNavHandler.getCurrentTowerShotStrategy();
                // 7 点位：
                //    1. 下降： -45
                //    2. 不下降：-50；
                // 6 点位不下降：
                //     1. 拍通道：-70；
                //     2. 不拍通道：-50;
                // 6 点位下降：
                //     1. 拍通道：-50；
                //     2. 不拍通道：-45;
                if (shotStrategy != null && !shotStrategy.flyDown) {
                    // 6 点位拍摄通道会上升
                    if (peiWangNavSetting.isShotAboveTower() && shotStrategy.shootNextTower) {
                        initGimbalPitch = -70F;
                    } else {
                        initGimbalPitch = -50F;
                    }
                } else {
                    // 6 点位拍摄通道会上升
                    if (peiWangNavSetting.isShotAboveTower() && shotStrategy.shootNextTower) {
                        initGimbalPitch = -50F;
                    } else {
                        initGimbalPitch = -49F;
                    }
                }
                if (peiWangNavSetting.isShotAboveTower() && peiWangNavSetting.isNotTd()) {
                    initGimbalPitch = -75F;
                }
            } else if (peiWangNavSetting.getTerrainType() == PeiWangNavSetting.TerrainType.Downhill) {
                //下坡找塔,云台角度打低些
                initGimbalPitch = DOWN_HILL_INIT_GIMBAL_PITCH;
            }
            if (!firstTower()) {
                rotateGimbalPitchSync(initGimbalPitch);
            }
            Log.i(TAG, stagePrefix + "起始位置云台打到" + initGimbalPitch);
        } else {
            //人为参与控制的初始阶段
            Log.i(TAG, stagePrefix + "起始位置云台朝下,无需打云台");
        }
        flyToTowerStageStartGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
    }

    @Override
    public void checkParams() {

    }

    @Override
    public String stageDescription() {
        return "飞往塔阶段";
    }

    @Override
    public void manualTouchStart() {

    }

    @Override
    public ManualHelpType getManualType() {
        return ManualHelpType.ManualFlyHelpStage;
    }

    private HashMap<Integer, Result> tempMap = new HashMap<>();
    private List<Result> towerHeadList = new ArrayList<>();
    private List<Result> daoxianList = new ArrayList<>();

    private List<Result> validResultList = new ArrayList<>();

    private List<Result> invalidDaoXianResultList = new ArrayList<>();

    private boolean haveTowerTop = false;

    private List<Result> filterValidResult(List<Result> list) {
        haveTowerTop = false;

        List<Result> validResultList = new ArrayList<>();
        List<Result> daoXianResultList = new ArrayList<>();
        Result centerXDaoXianResult = null;
        invalidDaoXianResultList.clear();
        int headCount = 0;
        boolean isHaveCenterDaoXian = false;
        if (list != null && !list.isEmpty()) {
            for (Result item : list) {
                // 塔头和导线
                if (item.label == 6 || item.label == 60) {
                    validResultList.add(item);
                    if (item.label == 60) {
                        daoXianResultList.add(item);
                        if (item.x1 < width / 2 && item.x2 > width / 2 && height - item.y2 < 20 && isVerticalTarget(item)) {
                            isHaveCenterDaoXian = true;
                        }
                    }
                    if (item.label == 6) {
                        headCount++;
                    }
                } else if (item.label == 15 || item.label == 16) {
                    validResultList.add(item);
                    haveTowerTop = true;
                } else if (item.label == 14) {
                    validResultList.add(item);
                }
            }
        }
        //记录被包含的靠下的无用导线塔,并且在validResultList移除掉该识别框：
        //如果有矮塔，则会识别到矮塔的导线和高塔的导线，高塔的导线框包裹住矮塔并且矮塔在高塔导线框的下方。
        if (daoXianResultList.size() > 1) {
            for (int i = 0; i < daoXianResultList.size(); i++) {
                Result result = daoXianResultList.get(i);
                if (isYContainResult(result, daoXianResultList) || isNearInnerLowerResult(result, daoXianResultList)) {
                    //宽比高大于100的导线框或者占左半部分或右半部分的识别框可以定义为支线的导线框，这个时候就不要加进无效导线框做删除塔头筛选了
                    if (!(result.getWidth() - result.getHeight() > 100) || (result.x1 < 200 && Math.abs(result.x2 - width / 2) < 100) || (Math.abs(result.x1 - width / 2f) < 100 && Math.abs(result.x2 - width) < 200)) {
                        invalidDaoXianResultList.add(result);
                    }
                    for (int i1 = 0; i1 < validResultList.size(); i1++) {
                        if (validResultList.get(i1).equals(result)) {
                            Log.i(TAG, stagePrefix + "validResultList remove invalid daoxian:" + GsonUtil.getJsonString(validResultList.get(i1)));
                            validResultList.remove(i1);
                            i1--;
                        }
                    }
                }
            }
        }
        double gimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        Log.i(TAG, stagePrefix + "filterValidResult gimbalPitch:" + gimbalPitch);
        if (gimbalPitch > flyToTowerStageStartGimbalPitch - 15 && !peiWangNavHandler.isNextTowerNear()) {
            if (validResultList.size() > 1) {
                for (Result result : validResultList) {
                    if (result.label == 60) {
                        if (result.y2 > height - 100) {
                            if (centerXDaoXianResult == null) {
                                centerXDaoXianResult = result;
                            } else {
                                if (Math.abs(centerXDaoXianResult.getCenterX() - width / 2f) > Math.abs(result.getCenterX() - width / 2f)) {
                                    centerXDaoXianResult = result;
                                }
                            }
                        }
                    }
                }
            }

            if (centerXDaoXianResult != null) {
                Log.i(TAG, stagePrefix + "validResultList 存在 centerXDaoXianResult:" + centerXDaoXianResult);
                for (int i = 0; i < validResultList.size(); i++) {
                    if (validResultList.get(i).label == 60 && centerXDaoXianResult != validResultList.get(i)) {
                        invalidDaoXianResultList.add(validResultList.get(i));
                        validResultList.remove(i);
                        i--;
                    }
                }
                /* List<Result> centerXDaoXianResultList = new ArrayList<>();
                centerXDaoXianResultList.add(centerXDaoXianResult);
                for (int i = 0; i < validResultList.size(); i++) {
                    if (!isHeadInDaoXianResult(validResultList.get(i), centerXDaoXianResultList)) {
                        validResultList.remove(i);
                        i--;
                    }
                } */
            }
        }


        //飞塔时塔头框正常被导线框包含并且在导线框顶部，到达塔顶上方时会出现下基塔的导线框，则塔头框会在下基导线框的下方
        //有效的塔头和导线框里移除掉在在无效导线框里的偏上的塔头框
        /* if (validResultList.size() > 1) {
            for (int i = 0; i < validResultList.size(); i++) {
                Result result = validResultList.get(i);
                if (result.label == 6 && !result.isManualSet && isNearInnerTopResult(result, invalidDaoXianResultList)) {
                    Log.i(TAG, stagePrefix + "validResultList remove invalid Top 塔头:" + GsonUtil.getJsonString(validResultList.get(i)));
                    validResultList.remove(i);
                    i--;
                }
            }
        } */

        //移除导线框里偏中间的塔头，即导线框的上下两头都不靠的塔头就是矮塔的塔头
        //并且导线框centerX要在画面中心，容忍度为30，中心的导线才是主导线或者整个识别框包含画面中心，否则有可能为支线的导线框，过滤掉会导致误移除。
        /* if (validResultList.size() > 1) {
            for (int i = 0; i < validResultList.size(); i++) {
                Result result = validResultList.get(i);
                if (result.label == 6 && !result.isManualSet && isNearInnerMiddleResult(result, daoXianResultList)) {
                    Log.i(TAG, stagePrefix + "validResultList remove Middle 塔头:" + GsonUtil.getJsonString(validResultList.get(i)));
                    validResultList.remove(i);
                    i--;
                }
            }
        } */

        //如果有画面中有中间的竖向导线，则移除掉不包括画面中心的塔头
        if (isHaveCenterDaoXian) {
            for (int i = 0; i < validResultList.size(); i++) {
                if (validResultList.get(i).label == 6) {
                    if (validResultList.get(i).x2 < (width / 2 - 30) || validResultList.get(i).x1 > (width / 2 + 30)) {
                        validResultList.remove(i);
                        i--;
                    }
                }
            }
        }
        Log.i(TAG, stagePrefix + "filterValidResult :" + GsonUtil.getJsonString(validResultList));

        Log.i(TAG, stagePrefix + "validResultList headCount:" + headCount);
        //当塔头识别个数为1个时，将不做筛选移除操作
        if (headCount == 1) {
            return validResultList;
        }

        //飞塔过程中
        // 1. 如果该塔头没有被导线包含则移除
        // 2. 如果只有一个导线框，并且云台角度大于-20°时，则移除导线框下方的塔头
        /* if (!isNearTowerOK) {
            if (validResultList.size() > 1 && !daoXianResultList.isEmpty()) {
                for (int i = 0; i < validResultList.size(); i++) {
                    Result result = validResultList.get(i);
                    if (result.label == 6 && !result.isManualSet && !isHeadInDaoXianResult(result, daoXianResultList)) {
                        Log.i(TAG, stagePrefix + "validResultList remove !HeadInDaoXian 塔头:" + GsonUtil.getJsonString(validResultList.get(i)));
                        validResultList.remove(i);
                        i--;
                    }
                }
            }

            if (validResultList.size() > 1 && daoXianResultList.size() == 1 && gimbalPitch > -20) {
                for (int i = 0; i < validResultList.size(); i++) {
                    Result result = validResultList.get(i);
                    if (result.label == 6 && !result.isManualSet && !isNearInnerTopResult(result, daoXianResultList)) {
                        Log.i(TAG, stagePrefix + "validResultList remove only one daoxian, lower or middle 塔头:" + GsonUtil.getJsonString(validResultList.get(i)));
                        validResultList.remove(i);
                        i--;
                    }
                }
            }
        } */
        return validResultList;
    }

    /**
     * 列表中是否近似包含该识别结果，并且在靠下方
     *
     * @param result  识别目标
     * @param results 识别列表
     * @return
     */
    private boolean isNearInnerLowerResult(Result result, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return false;
        }
        for (int i = 0; i < results.size(); i++) {
            Result result1 = results.get(i);
            if (result1.x1 < result.getCenterX() && result1.x2 > result.getCenterX() &&
                    result1.y1 < result.y1 && result1.y2 - result.y2 > 50 &&
                    result1.getCenterY() < result.getCenterY() && result1.getHeight() > result.getHeight()) {
                Log.i(TAG, "isNearInnerLowerResult large:" + GsonUtil.getJsonString(result1));
                Log.i(TAG, "isNearInnerLowerResult inner:" + GsonUtil.getJsonString(result));
                return true;
            }
        }
        return false;
    }

    /**
     * 列表中是否近似包含该识别结果，并且靠中间，并且导线框的X中心要靠近画面中心或者整个识别框包含画面中心
     *
     * @param result  识别目标
     * @param results 识别列表
     * @return
     */
    private boolean isNearInnerMiddleResult(Result result, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return false;
        }
        for (int i = 0; i < results.size(); i++) {
            Result result1 = results.get(i);
            if (result1.x1 < result.getCenterX() && result1.x2 > result.getCenterX() &&
                    result.y1 - result1.y1 > 50 && result1.y2 - result.y2 > 50
                    && result1.getHeight() > result.getHeight() && ((Math.abs(result1.getCenterX() - width / 2f) < 30) || (result1.x1 > 300 && result1.x2 < 600))) {
                Log.i(TAG, "isNearInnerMiddleResult large:" + GsonUtil.getJsonString(result1));
                Log.i(TAG, "isNearInnerMiddleResult inner:" + GsonUtil.getJsonString(result));
                return true;
            }
        }
        return false;
    }

    /**
     * 列表中是否近似包含该识别结果，并且靠中间，并且导线框的X中心要靠近画面中心或者整个识别框包含画面中心
     *
     * @param result  识别目标
     * @param result1 识别列表
     * @return
     */
    private boolean isNearInnerMiddleResult(Result result, Result result1) {
        if (result1 == null) {
            return false;
        }
        if (result1.x1 < result.getCenterX() && result1.x2 > result.getCenterX() &&
                result.y1 - result1.y1 > 50 && result1.y2 - result.y2 > 50
                && result1.getHeight() > result.getHeight() && ((Math.abs(result1.getCenterX() - width / 2f) < 30) || (result1.x1 > 300 && result1.x2 < 600))) {
            Log.i(TAG, "isNearInnerMiddleResult large:" + GsonUtil.getJsonString(result1));
            Log.i(TAG, "isNearInnerMiddleResult inner:" + GsonUtil.getJsonString(result));
            return true;
        }
        return false;
    }

    /**
     * 列表中是否近似包含该识别结果，并且在靠上方
     *
     * @param result  识别目标
     * @param results 识别列表
     * @return
     */
    private boolean isNearInnerTopResult(Result result, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return false;
        }
        for (int i = 0; i < results.size(); i++) {
            Result result1 = results.get(i);
            if (result1.x1 < result.getCenterX() && result1.x2 > result.getCenterX() &&
                    result1.y1 < result.getCenterY() && result1.getCenterY() > result.getCenterY()
                    && result1.getHeight() > result.getHeight()) {
                Log.i(TAG, "isNearInnerTopResult large:" + GsonUtil.getJsonString(result1));
                Log.i(TAG, "isNearInnerTopResult inner:" + GsonUtil.getJsonString(result));
                return true;
            }
        }
        return false;
    }

    /**
     * 列表中是否近似包含该识别结果，并且在靠上方
     *
     * @param result  被包含目标
     * @param result1 包含目标
     * @return
     */
    private boolean isNearInnerTopResult(Result result, Result result1) {
        if (result1 == null) {
            return false;
        }
        if (result1.x1 < result.getCenterX() && result1.x2 > result.getCenterX() &&
                result1.y1 < result.getCenterY() && result1.getCenterY() > result.getCenterY()
                && result1.getHeight() > result.getHeight()) {
            Log.i(TAG, "isNearInnerTopResult large:" + GsonUtil.getJsonString(result1));
            Log.i(TAG, "isNearInnerTopResult inner:" + GsonUtil.getJsonString(result));
            return true;
        }
        return false;
    }

    /**
     * 塔头和杆塔有交集，并且塔头在杆塔的上方
     *
     * @param result  被包含目标
     * @param result1 包含目标
     * @return
     */
    private boolean isTaTouInnerTopGanTaResult(Result result, Result result1) {
        if (result1 == null) {
            return false;
        }
        if (result1.x1 > result.x1 && result1.x2 < result.x2 &&
                result1.y1 < result.getCenterY() && result1.getCenterY() > result.getCenterY()
                && result1.getHeight() > result.getHeight()) {
            Log.i(TAG, "isTaTouInnerTopGanTaResult large:" + GsonUtil.getJsonString(result1));
            Log.i(TAG, "isTaTouInnerTopGanTaResult inner:" + GsonUtil.getJsonString(result));
            return true;
        }
        return false;
    }

    /**
     * 杆头在塔头的上方中心
     *
     * @param result  被包含目标
     * @param result1 包含目标
     * @return
     */
    private boolean isGanTouInnerTopTaTouResult(Result result, Result result1) {
        if (result == null || result1 == null) {
            return false;
        }
        if (result1.x1 < result.x1 && result1.x2 > result.x2 &&
                result1.y1 < result.getCenterY() && result1.getCenterY() > result.getCenterY()
                && result1.getHeight() > result.getHeight()) {
            Log.i(TAG, "isGanTouInnerTopTaTouResult large:" + GsonUtil.getJsonString(result1));
            Log.i(TAG, "isGanTouInnerTopTaTouResult inner:" + GsonUtil.getJsonString(result));
            return true;
        }
        return false;
    }

    /**
     * 列表中是否包含或交错
     *
     * @param result  识别目标
     * @param results 识别列表
     * @return
     */
    private boolean isHeadInDaoXianResult(Result result, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return false;
        }
        for (int i = 0; i < results.size(); i++) {
            Result result1 = results.get(i);
            //导线框包含塔头框
            boolean isContain = (result.x1 >= result1.x1 && result.x2 <= result1.x2 && result.y1 >= result1.y1 && result.y2 <= result1.y2);
            // 交错
            //塔头框的上部份与导线框的下部分在x轴上重叠，即塔头的y1在导线中，y2不在
            boolean y1Inner = (result.y1 >= result1.y1 && result.y1 <= result1.y2);
            //塔头框的下部分与导线框的上部份在x轴上重叠，即塔头的y2在导线中，y1不在
            boolean y2Inner = (result.y2 >= result1.y1 && result.y2 <= result1.y2);
            //塔头框的左部分与导线框的右部份在y轴上重叠，即塔头的x1在导线中，x2不在
            boolean x1Inner = (result.x1 >= result1.x1 && result.x1 <= result1.x2);
            //塔头框的右部分与导线框的左部份在y轴上重叠，即塔头的x2在导线中，x1不在
            boolean x2Inner = (result.x2 >= result1.x1 && result.x2 <= result1.x2);
            //塔头框在y轴上包含整个导线框的宽度
            boolean xContain = (result.x1 < result1.x1 && result.x2 > result1.x2);
            //塔头框在x轴上包含整个导线框的高度
            boolean yContain = (result.y1 < result1.y1 && result.y2 > result1.y2);
            boolean jiaocha = (y1Inner || y2Inner || yContain) && (xContain || x1Inner || x2Inner);
            if (isContain || jiaocha) {
                /* Log.i(TAG, "isHeadInDaoXianResult large:" + GsonUtil.getJsonString(result1));
                Log.i(TAG, "isHeadInDaoXianResult inner:" + GsonUtil.getJsonString(result)); */
                return true;
            }
        }
        return false;
    }

    /**
     * 列表中是否包含或交错
     *
     * @param result  识别目标
     * @param result1 识别列表
     * @return
     */
    private boolean isInResult(Result result, Result result1) {
        if (result1 == null) {
            return false;
        }
        //导线框包含塔头框
        boolean isContain = (result.x1 >= result1.x1 && result.x2 <= result1.x2 && result.y1 >= result1.y1 && result.y2 <= result1.y2);
        // 交错
        //塔头框的上部份与导线框的下部分在x轴上重叠，即塔头的y1在导线中，y2不在
        boolean y1Inner = (result.y1 >= result1.y1 && result.y1 <= result1.y2);
        //塔头框的下部分与导线框的上部份在x轴上重叠，即塔头的y2在导线中，y1不在
        boolean y2Inner = (result.y2 >= result1.y1 && result.y2 <= result1.y2);
        //塔头框的左部分与导线框的右部份在y轴上重叠，即塔头的x1在导线中，x2不在
        boolean x1Inner = (result.x1 >= result1.x1 && result.x1 <= result1.x2);
        //塔头框的右部分与导线框的左部份在y轴上重叠，即塔头的x2在导线中，x1不在
        boolean x2Inner = (result.x2 >= result1.x1 && result.x2 <= result1.x2);
        //塔头框在y轴上包含整个导线框的宽度
        boolean xContain = (result.x1 < result1.x1 && result.x2 > result1.x2);
        //塔头框在x轴上包含整个导线框的高度
        boolean yContain = (result.y1 < result1.y1 && result.y2 > result1.y2);
        boolean jiaocha = (y1Inner || y2Inner || yContain) && (xContain || x1Inner || x2Inner);
        if (isContain || jiaocha) {
            Log.i(TAG, "isInResult large:" + GsonUtil.getJsonString(result1));
            Log.i(TAG, "isInResult inner:" + GsonUtil.getJsonString(result));
            return true;
        }
        return false;
    }

    /**
     * 列表中是否Y包含该识别结果
     *
     * @param result  识别目标
     * @param results 识别列表
     * @return
     */
    private boolean isYContainResult(Result result, List<Result> results) {
        if (results == null || results.isEmpty()) {
            return false;
        }
        for (int i = 0; i < results.size(); i++) {
            Result result1 = results.get(i);
            if (result.y1 > result1.y1 && result.y2 < result1.y2) {
                Log.i(TAG, "isYContainResult large:" + GsonUtil.getJsonString(result1));
                Log.i(TAG, "isYContainResult inner:" + GsonUtil.getJsonString(result));
                return true;
            }
        }
        return false;
    }

    private void filterDaoxianResult(@NonNull List<Result> results, int targetLabel, List<Result> dst, @Nullable Result towerHeadResult, int width) {
        Log.d(TAG, String.format("过滤导线result, 开始: %s", results));
        tempMap.clear();

        float refCenterY = 0;
        if (towerHeadResult != null) {
            refCenterY = towerHeadResult.getCenterY();
        }
        for (Result item : results) {
            boolean daoxian = (item.label == targetLabel);
            if (daoxian) {
                // 导线只能在塔头下面
                if (item.getCenterY() < refCenterY || !validDaoxian(item)) {
                    continue;
                }

                // [  0,  1,   2]
                // [0, 60, 120]
                int dang = (int) ((item.getCenterX() - (width / 2)) / 60);
                if (Math.abs(dang) > 2) {
                    continue;
                }
                //Log.d(TAG, String.format("filter dang: %s, tower head: %s", dang, towerHead));
                Result lst = tempMap.get(dang);
                if (lst == null || lst.getCenterY() < item.getCenterY()) {
                    tempMap.put(dang, item);
                }
            }
        }
        dst.clear();
        for (int i = 0; i < 3; i++) {
            Result item = tempMap.get(i);
            if (item != null) {
                dst.add(item);
            }
            if (i != 0) {
                item = tempMap.get(-i);
                if (item != null) {
                    dst.add(item);
                }
            }
        }
        Log.d(TAG, "过滤导线result, 结束: " + dst);
    }

    private boolean validDaoxian(@NonNull Result item) {
        // TODO: 2024/4/15 误识别过滤
        return (item.getHeight() / item.getWidth() > 0.88F);
    }

    /**
     * 横向以60px为一档，左右各分为四档（左侧[ -4, -3, -2, -1, 0]，右侧[ 0, 1, 2, 3, 4]）.
     * 如果preferBottomResult==true，则取每个档最下方的识别框。
     * 如果有人工辅助的识别框，则只获取人工辅助的，否则获取算法的识别框
     *
     * @param results            识别结果
     * @param width              屏幕宽度
     * @param preferBottomResult 是否偏向于底部的result
     */
    private void filterResult(@NonNull List<Result> results, int targetLabel, List<Result> dst, int width, /*是否偏向于底部的result*/boolean preferBottomResult) {
        Log.i(TAG, stagePrefix + String.format(" 过滤result, 是否偏向于底部的result: %s, 开始: %s", preferBottomResult, results));
        tempMap.clear();
        Result manualSetResult = null;
        for (Result item : results) {
            boolean towerHead = (item.label == targetLabel);
            if (towerHead) {
                // [  0,  1,   2,   3]
                // [0, 60, 120, 180, 220]
                int dang = (int) ((item.getCenterX() - (width / 2)) / 60);
                if (dang > 3) {
                    dang = 4;
                } else if (dang < -3) {
                    dang = -4;
                }
                //Log.d(TAG, String.format("filter dang: %s, tower head: %s", dang, towerHead));
                if (item.isManualSet) {
                    manualSetResult = item;
                }
                Result lst = tempMap.get(dang);
                if (lst == null || (Math.abs(lst.getCenterX() - width / 2f) > Math.abs(item.getCenterX() - width / 2f) && (preferBottomResult ? lst.getCenterY() < item.getCenterY() : lst.getCenterY() > item.getCenterY()))) {
                    tempMap.put(dang, item);
                }
            }
        }
        dst.clear();
        if (manualSetResult != null) {
            dst.add(manualSetResult);
        } else {
            for (int i = 0; i < 5; i++) {
                Result item = tempMap.get(i);
                if (item != null) {
                    dst.add(item);
                }
                if (i != 0) {
                    item = tempMap.get(-i);
                    if (item != null) {
                        dst.add(item);
                    }
                }
            }
        }
        Log.i(TAG, stagePrefix + " 过滤result, 结束: " + dst);
    }

    private Result filterResultByAlt(Result target, int width, int height) {
        // 如果是首个塔，则返回原结果，防止首个塔过低，导致下降不到位问题
        if (!BuildConfig.DEBUG && firstTower()) {
            return target;
        }
        // 落差限制需测量
        if (target.isManualSet) {
            return target;
        }
        double currentGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
        if (currentGimbalPitch < -55) {
            return target;
        }
        float centerOffsetY = height / 2F - target.getCenterY();
        float angleToCenterY = (float) (centerOffsetY / height * pitchAngleW);
        float preferGimbalPitch = (float) Math.max(-90.0, currentGimbalPitch + angleToCenterY);
        Log.i(TAG, stagePrefix + String.format(" filter result by alt, crt gimbal pitch, prefer: %s, crt: %s", preferGimbalPitch, currentGimbalPitch));
        // 需要靠近塔 && 靠近塔时塔头框不能太小（如果太小可能是塔远低于无人机，此时直接返回原结果）
        if (Math.min(preferGimbalPitch, currentGimbalPitch) > -22) {
            return target;
        }
        Result preferResult = null;
        double preferResultDegree = 181;
        for (Result item : validResultList) {
            // 选框 需 在目标框上方 && 相距不能太远
            if (item != target && item.label == 6 &&
                    item.getCenterY() < target.getCenterY()) {
                float maxRatio = Math.max(item.getWidth() / width, item.getHeight() / height);
                // 选框不能太小 && 与机头方向夹角不能过大（如果无人机是大角度切入则忽略） && 塔没有交错 && 与目标塔头框比例类似
                double twoTowerDegree = calTwoTowerDegree(target, item);
                boolean towerMixed = towerMixed(target, item);
                boolean towerDiffLarge = towerDiffLarge(target, item);
                //Log.d(TAG, String.format("filter result by alt: %s, %s, %s, %s, %s", item, maxRatio, twoTowerDegree, towerMixed));
                // TODO: 2023/11/7 角度限制
                float twoTowerDegreeLimit = firstTower() ? 60 : 50;
                if (maxRatio > 0.05 && Math.abs(twoTowerDegree) < twoTowerDegreeLimit && !towerMixed && !towerDiffLarge) {
                    if (preferResult == null || Math.abs(twoTowerDegree) < preferResultDegree) {
                        preferResult = item;
                        preferResultDegree = Math.abs(twoTowerDegree);
                    }
                }
            }
        }
        if (preferResult != null) {
            Log.i(TAG, stagePrefix + " filter result by alt, candidate result: " + preferResult);
            /*float towerAltOffsetPrefer = calTowerAltOffset(preferResult);
            float towerAltOffsetTarget = calTowerAltOffset(target);
            float towerAltOffsetAverage = (towerAltOffsetPrefer + towerAltOffsetTarget) / 2;*/
            float towerAltOffsetAverage = 0;

            float flyCenterYPrefer = preferResult.getCenterY() - towerAltOffsetAverage * (1 + ((float) 1 / 6));
            float verticalFlyDegreePrefer = PeiwangUtil.calVerticalFlyDegree(flyCenterYPrefer, height, pitchAngleW);

            float flyCenterYTarget = target.getCenterY() - towerAltOffsetAverage * (1 + ((float) 1 / 6));
            float verticalFlyDegreeTarget = PeiwangUtil.calVerticalFlyDegree(flyCenterYTarget, height, pitchAngleW);
            float diffDegree = Math.abs(verticalFlyDegreePrefer - verticalFlyDegreeTarget);
            Log.i(TAG, stagePrefix + String.format(" filter result by alt, target: %s, prefer: %s, diff: %s", verticalFlyDegreeTarget, verticalFlyDegreePrefer, diffDegree));
            if (diffDegree > 8/* && diffDegree < 20*/) {
                // TODO: 2023/11/7 是否会出现上面的result反而角度小
                return preferResult;
            }
        }
        return target;
    }

    /**
     * 使目标识别框无效
     *
     * @param result
     */
    private void clearResult(Result result) {
        result.x1 = 0;
        result.x2 = 0;
        result.y1 = 0;
        result.y2 = 0;
    }

    /**
     * 与上一个辅助框是否为相同的辅助框
     *
     * @param target 目标辅助框
     * @return
     */
    private boolean sameManualTarget(Result target) {
        if (!lstManualResult.valid()) {
            return false;
        }
        return (Math.abs(lstManualResult.getCenterX() - target.getCenterX()) < 10 &&
                Math.abs(lstManualResult.getCenterY() - target.getCenterY()) < 10);
    }

    /**
     * 更新识别结果框
     *
     * @param one   目标狂
     * @param other 参考框
     */
    private void updateResult(Result one, Result other) {
        one.label = other.label;
        one.score = other.score;
        one.x1 = other.x1;
        one.y1 = other.y1;
        one.x2 = other.x2;
        one.y2 = other.y2;
        one.setWidth(other.getWidth());
        one.setHeight(other.getHeight());
        one.setCenterX(other.getCenterX());
        one.setCenterY(other.getCenterY());
        one.isManualSet = other.isManualSet;
    }

    /* private static final int FLY_OVER_OBSTACLE_ALT_ADJUST_LIMIT = 10;
    // 前方遇障碍上升，当监测到前方安全后，仍继续上升的距离（如果是树障延伸的树枝，传感器可能监测不到）
    private static final int OBSTACLE_UPWARD_EXTRA_DIS = 3;

    private boolean flyingOverObstacle;
    private Integer flyOverObstacleExtraDisStartAlt = null;
    // TODO: 2023/9/13 由于位置升高带来的云台调整
    private double flyOverObstacleStartGimbalPitch;
    private double flyOverObstacleStartAlt = -1;
    private long flyOverObstacleStartTime = -1L;

    private void resetFlyOverObstacle() {
        flyingOverObstacle = false;
        flyOverObstacleExtraDisStartAlt = null;
        flyOverObstacleStartTime = -1L;
        PeiWangNavHandler.getInstance().setFlyingOverObstacle(false);
    }

    private Boolean flyOverObstacle() {
        if (AiriaDroneController.INSTANCE.isInSimulation()) {
            return false;
        }
        double forwardMinDis2Obstacle = 7;
        double forwardMaxDis2Obstacle = forwardMinDis2Obstacle + 5;
        float forwardObstacleDistance = peiWangNavHandler.getObstacleDistance(OBSTACLE_DIRECTION_FORWARD);
        if (!flyingOverObstacle) {
            if (forwardObstacleDistance != -1 && forwardObstacleDistance < forwardMinDis2Obstacle) {
                hover();
                flyingOverObstacle = true;
                flyOverObstacleStartTime = System.currentTimeMillis();
                flyOverObstacleStartAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
                flyOverObstacleStartGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch;
                Log.i(TAG, stagePrefix + " 飞过前方障碍物: 开始, 障碍物距离: " + forwardObstacleDistance);
                PeiWangNavHandler.getInstance().callForAttention(MaicroVoice.notify_fly_over_forward_obstacle);
                PeiWangNavHandler.getInstance().setFlyingOverObstacle(true);
                return null;
            }
        } else {
            double crtUavRelAlt = AiriaDroneStatus.getDroneStatus().relativeAlt;
            boolean obstacleDisSafe = (forwardObstacleDistance > forwardMaxDis2Obstacle);
            boolean need2FlyExtraDis = (System.currentTimeMillis() - flyOverObstacleStartTime > 600);
            if (obstacleDisSafe &&
                    (!need2FlyExtraDis || (flyOverObstacleExtraDisStartAlt != null && crtUavRelAlt - flyOverObstacleExtraDisStartAlt > OBSTACLE_UPWARD_EXTRA_DIS))) {
                resetFlyOverObstacle();
                Log.i(TAG, stagePrefix + " 飞过前方障碍物: 完成, 障碍物距离: " + forwardObstacleDistance);
                return true;
            } else {
                if (AiriaDroneStatus.getDroneStatus().relativeAlt - flyOverObstacleStartAlt > FLY_OVER_OBSTACLE_ALT_ADJUST_LIMIT) {
                    resetFlyOverObstacle();
                    Log.i(TAG, stagePrefix + " 飞过前方障碍物: 停止, 上升高度限制");
                    return true;
                }
                if (obstacleDisSafe) {
                    if (flyOverObstacleExtraDisStartAlt == null) {
                        // 小数默认进1
                        flyOverObstacleExtraDisStartAlt = ((int) crtUavRelAlt) + 1;
                        Log.i(TAG, stagePrefix + " 飞过前方障碍物: 继续上飞一段距离，当前高度: " + flyOverObstacleExtraDisStartAlt);
                    }
                } else {
                    flyOverObstacleExtraDisStartAlt = null;
                }
                if (forwardObstacleDistance < 4.2 && forwardObstacleDistance != -1) {
                    setControlSpeedWithCheckObstacle(0, -1, 0, 0);
                } else {
                    setControlSpeedWithCheckObstacle(0, 0, 0, 2);
                }
                return null;
            }
        }
        return false;
    } */

    private List<Result> tempList1 = new ArrayList<>();

    /**
     * 检测下面要巡检的 2 个塔是否靠近
     * 1. 云台<-60时检测（角度太大，塔头会重合）；
     * 2. 2 个塔头一直存在，不存在其中一个时有时无；
     * //3. 2 个塔头比例类似，宽度类似；
     * 4. 2 个塔头中心点连线限制[45, 135]度（slopDegree坐标系） 情况下生效（否则如果垂直于其切入，则未必飞向 2 塔方向）
     * //4. 2个塔头必须是：长>宽
     * 5. 塔头框宽度必须大于一定值，否则如果是下坡，2 个塔离得很远，也可能被误认为是双塔头；
     * <p>
     * <p>
     * 下一个塔过近判定：
     * 1. 在【飞行方向范围内】，一直在【目标塔】的【前方一定距离】有另外一个塔；
     * <p>
     * 检测方法：
     * 1. 先找到目标塔，然后在目标塔四周找到最接近前进方向的。一个塔，然后两个塔计算世界角度，如果连续N次。计算的角度偏差度不大的话，在一定范围内则视为正确
     * <p>
     * 特殊场景：
     * 1. 父子塔：塔头框宽度差异大；
     * 2. 多横担：当云台角度接近垂下时，此时，如果仅有一个塔头，则判定为非；
     */
    private void checkNearTower(Result target, @NonNull List<Result> list, int width, int height) {
        if (AiriaDroneStatus.getDroneStatus().gimbalPitch < -55) {
            Log.i(TAG, stagePrefix + " 检测临近塔, target: " + target);
            // 过滤 比例 < 0.05 的塔

            // 过滤和目标塔重合的塔（有时一个塔会出现多个塔头框，一个包一个， A 包含 B 或者 A 被 B 包含）

            // 前进方向往左 60 度内，度数最接近，距离最靠近的一个塔

            // 2 个塔头计算世界角度

            tempList1.clear();
            double aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
            for (Result item : list) {
                // 选框 需 在目标框上方 && 相距不能太远
                if (item != target && item.label == 6 &&
                        item.getCenterY() < target.getCenterY()) {
                    float maxRatio = Math.max(item.getWidth() / width, item.getHeight() / height);
                    // 选框不能太小 && 与机头方向夹角不能过大（如果无人机是大角度切入则忽略） && 塔没有交错 && 与目标塔头框比例类似
                    double twoTowerDegree = calTwoTowerDegree(target, item);
                    boolean towerMixed = towerMixed(target, item);
                    boolean towerDiffLarge = towerDiffLarge(target, item);
                    Log.d(TAG, String.format("checkNearTower: %s, %s, %s, %s, %s", item, maxRatio, twoTowerDegree, towerMixed, towerDiffLarge));
                    if (maxRatio > 0.05 && Math.abs(twoTowerDegree) < 60 && !towerMixed && !towerDiffLarge) {
                        tempList1.add(item);
                    }
                }
            }

            boolean hitDegree = true;
            if (tempList1.isEmpty()) {
                Log.d(TAG, "checkNearTower: no suitable tower found");
                hitDegree = false;
            }
            if (hitDegree) {
                Log.d(TAG, "checkNearTower, tower found: " + tempList1);
                for (Result item : tempList1) {
                    int degreeBefore = (int) (aircraftYaw + calTwoTowerDegree(target, item));
                    degreeBefore = (int) DegreeConvertUtil.toMinus180To0To180(degreeBefore);
                    int degreeAfter = peiWangNavHandler.hitDegreeCount(degreeBefore);
                    Log.i(TAG, stagePrefix + String.format(" checkNearTower, hit degree, degreeBefore: %s, degreeAfter: %s, target: %s", degreeBefore, degreeAfter, item));
                }
            }

            if (AiriaDroneStatus.getDroneStatus().gimbalPitch < -70 && tempList1.size() < 2) {
                checkNearTowerDuohengdan(target, tempList1);
            }
        }
    }

    private int mNearTowerExcludeDuohengdanHitCount = 0;

    /**
     * 靠近塔头场景：排除多横担场景
     */
    private void checkNearTowerDuohengdan(Result target, List<Result> list) {
        if (target.isManualSet) {
            return;
        }
        // 仅有一个塔头
        if (list.size() == 0) {
            mNearTowerExcludeDuohengdanHitCount++;
            //Log.i(TAG, "checkNearTower: hit duohenghan: false");
            return;
        }
        // 2个塔头，但是靠的比较近，也视为一个塔头
        if (Math.abs(target.getCenterY() - list.get(0).getCenterY()) < 100) {
            mNearTowerExcludeDuohengdanHitCount++;
            //Log.i(TAG, "checkNearTower: hit duohenghan: false");
        }
    }

    private void judgeNearTowerDuohengdan() {
        if (mNearTowerExcludeDuohengdanHitCount > 5) {
            Log.i(TAG, stagePrefix + " checkNearTower: may not be near tower: " + mNearTowerExcludeDuohengdanHitCount);
            peiWangNavHandler.resetNearTower();
        } else {
            Log.i(TAG, stagePrefix + " checkNearTower: may be near tower: " + mNearTowerExcludeDuohengdanHitCount);
        }
    }

    private boolean towerDiffLarge(Result target, Result item) {
        return (item.getWidth() * 2 < target.getWidth());
    }

    private boolean towerMixed(Result target, Result item) {
        // 交错
        boolean y1Inner = (target.y1 >= item.y1 && target.y1 <= item.y2);
        boolean y2Inner = (target.y2 >= item.y1 && target.y2 <= item.y2);
        boolean x1Inner = (target.x1 >= item.x1 && target.x1 <= item.x2);
        boolean x2Inner = (target.x2 >= item.x1 && target.x2 <= item.x2);
        boolean xContain = (target.x1 < item.x1 && target.x2 > item.x2);
        boolean yContain = (target.y1 < item.y1 && target.y2 > item.y2);
        boolean jiaocha = ((y1Inner || y2Inner) && (xContain || x1Inner || x2Inner)) ||
                ((x1Inner || x2Inner) && (yContain || y1Inner || y2Inner));
        // 包含
        boolean temp4 = (target.x1 < item.x1 && target.x2 > item.x2 && target.y1 < item.y1 && target.y2 > item.y2);
        boolean temp5 = (target.x1 > item.x1 && target.x2 < item.x2 && target.y1 > item.y1 && target.y2 < item.y2);
        boolean baohan = (temp4 || temp5);

        return (jiaocha || baohan);
    }

    private double calTwoTowerDegree(Result target, Result item) {
        float diffY = item.getCenterY() - target.getCenterY();
        float diffX = item.getCenterX() - target.getCenterX();
        double degree = Math.toDegrees(Math.atan2(Math.abs(diffY), Math.abs(diffX)));
        if (diffX < 0) {
            degree = 180 - degree;
        }
        return DegreeConvertUtil.slopDegree2UavDegree(degree);
    }
}
