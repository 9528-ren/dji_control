package com.fczw.aipatrol.autopilot.peiwang;

import android.util.ArraySet;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.airia.drone.application.App;
import com.airia.drone.core.AiriaCamera;
import com.airia.drone.core.AiriaFlightController;
import com.airia.drone.core.AiriaGimbalPitchRotateManager;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.payload.core.PlManager;
import com.airia.drone.payload.core.PlObsDataManager;
import com.airia.drone.payload.data.PlReqChannelModeling;
import com.airia.drone.payload.data.PlReqDaoxianInfoDetect;
import com.airia.drone.payload.data.PlReqDaoxianModeling;
import com.airia.drone.payload.data.PlReqObsInfoDetect;
import com.airia.drone.payload.data.PlReqPathSafety;
import com.airia.drone.payload.data.PlReqPcBroadcastDetect;
import com.airia.drone.payload.data.PlReqSlamInfoDetect;
import com.airia.drone.payload.data.PlReqTowerInfoDetect;
import com.airia.drone.payload.data.PlRespDaoxianInfo;
import com.airia.drone.payload.view.data.PlShootPointInfo;
import com.fczw.aipatrol.autopilot.AiProvider;
import com.fczw.aipatrol.autopilot.AutoPilotUxCallback;
import com.fczw.aipatrol.autopilot.AutoPilotUxManager;
import com.fczw.aipatrol.autopilot.DirectionControlUxCallback;
import com.fczw.aipatrol.autopilot.peiwang.control.FlyControlParam;
import com.fczw.aipatrol.autopilot.peiwang.control.FlyControlUtil;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerAttrBean;
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy;
import com.fczw.aipatrol.autopilot.peiwang.paylaod.PlInteractCallback;
import com.fczw.aipatrol.autopilot.peiwang.stage.BaseNavStage;
import com.fczw.aipatrol.autopilot.peiwang.stage.PeiWangTowerShotPreparationStage;
import com.fczw.aipatrol.autopilot.peiwang.stage.SpeedSmoother;
import com.fczw.aipatrol.autopilot.peiwang.util.PeiwangUtil;
import com.fczw.aipatrol.util.AudioPlayer;
import com.fczw.aipatrol.util.DegreeConvertUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.LocationUtils;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.wp.FlyTask;
import com.fczw.aipatrol.wp.WayPointKit;
import com.tencent.mars.xlog.Log;
import org.opensextant.geodesy.Angle;
import org.opensextant.geodesy.Geodetic2DArc;
import org.opensextant.geodesy.Geodetic2DPoint;
import org.opensextant.geodesy.Latitude;
import org.opensextant.geodesy.Longitude;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cn.maicro.type.MaicroVoice;
import cn.maicro.util.Result;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.v5.common.utils.GpsUtils;
import dji.v5.utils.common.JsonUtil;
import dji.v5.ux.cameracore.widget.fpvinteraction.ManualHelpType;

public class PeiWangNavHandler {
    /**
     * 自适应过程忽略指令响应，仅供测试用
     */
    public static final boolean IGNORE_PL_RESP = SharedPreferencesUtil.getIgnorePlResp();

    public static final double SHOOT_H_OFFSET_DIS2_TOWER_TOP = 3.0;
    public static final double SLAM_START_H_OFFSET_DIS2_TOWER_TOP = 5.0;
    /**
     * 通道建模是否移动额外距离来保证杆塔建模完整
     */
    public static final boolean CHANNEL_MODELING_MOVE_EXTRA_DISTANCE = false;
    public static final float PREF_UAV_OFFSET_2_TOWER_GANZI_TOP = 3.0F;
    public static final float CHANNEL_TOP_MODELING_UAV_OFFSET_2_TOWER_GANZI_TOP = 7.0F;

    public static final boolean UX_NOTIFY_SHOW_DETAIL = true;
    public static final boolean TMP_HIDE_USELESS_MENU = true;
    /**
     * 是否是带盒子测试
     */
    public static final boolean TEST_WITH_PL = false;
    public static final boolean FLY_BESIDE_TOWER = true;

    public static final float CHANNEL_START_POINT_H_OFFSET = 6.0F;
    public static final float CHANNEL_START_POINT_V_OFFSET = 1.0F;

    private static PeiWangNavHandler instance = new PeiWangNavHandler();
    private PeiWangNavSetting peiWangNavSetting = null;
    private PeiWangNavEventNotifier notifier;
    private String TAG = getClass().getSimpleName();

    private long lastCallHelpTime = 0;
    private final long CALL_HELP_TIME_LIMIT_INTERVAL = 8_800L;

    private Byte mSoundSetLock = 0x01;
    private Set<MaicroVoice> mSoundSetPlayedSet = new ArraySet<>();

    private BaseNavStage activeStage;
    private ArrayList<BaseNavStage> stageList;
    private long startTime = 0;
    private boolean isStarted = false;
    private boolean isExiting = false;
    private String currentTowerName = null;
    private TowerShotStrategy currentTowerShotStrategy;
    private TowerShotStrategy lastTowerShotStrategy;
    //是否在打点状态下
    private boolean isAddPoint = false;
    //是否处于飞向塔阶段
    private boolean isFlyToTower = false;
    //是否暂停状态
    private boolean isPauseStatus = false;
    private boolean isShootTowerDevice = false;
    //是否手动补拍阶段
    private boolean isManualAddPointStage = false;

    //是否人工采塔阶段
    private boolean isManualCollectTowerStage = false;

    public static final int OBSTACLE_DIRECTION_FORWARD = 0;
    public static final int OBSTACLE_DIRECTION_BACKWARD = 1;
    public static final int OBSTACLE_DIRECTION_LEFT = 2;
    public static final int OBSTACLE_DIRECTION_RIGHT = 3;
    public static final int OBSTACLE_DIRECTION_UPWARD = 4;
    public static final int OBSTACLE_DIRECTION_DOWNWARD = 5;

    private float[] mObstacleDirectionDistanceArray = new float[]{60, 60, 60, 60, 60, 60};

    private DirectionControlUxCallback mDirectionControlUxCallback;
    private List<Double> nextTowerDirectionList = new ArrayList<>(6);

    private double[] mLstTowerPos = new double[]{181, 181};
    private boolean mNextTowerNear;
    // 第一个参数是符合要求的世界角度，第二个参数是触发次数，检测期间会有好多对塔，最终由导线方向定结果
    private HashMap<Integer, Integer> mDegreeHitCountMap = new HashMap<>();

    private int filterTowerStrategy = 0;

    private boolean mFlyingOverObstacle;

    private int mFoundTowerConfirmResult = -1;

    private Double[] mCrtTowerTopShootPointInfo = new Double[]{181.0, 181.0, null};
    private Double[] mNextTowerTopShootPointInfo = new Double[]{181.0, 181.0, null};
    private Double mNextTowerDirectionFromWp = null;

    private List<List<double[]>> mPlTowerInfoList = new ArrayList<>();
    private boolean mEnableReceivePlTowerInfo = false;
    private long mLstPlTowerInfoUpdateTime = -1L;
    private Byte mPlTowerInfoLock = 0x01;

    private Byte mPlLineInfoLock = 0x02;
    private List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> mLineInfoList = new ArrayList();
    private long mLstPlLineInfoUpdateTime = -1L;

    private double[] mSlamStartPointInfo = new double[]{181, 181, 181};

    private double[] mTowerPosInfo = new double[]{181, 181, 181};
    private double[] mCandidateTowerPosInfo = new double[]{181, 181, 181};

    private boolean mFuncTowerInfoDetectOpen = false;
    private boolean mFuncObsInfoDetectOpen = false;
    private boolean mFuncPcBroadcastDetectOpen = false;
    private boolean mFuncSlamInfoDetectOpen = false;
    private boolean mFuncDaoXianInfoDetectOpen = false;
    private boolean mSlamInfoDetectEverCalled = false;

    protected SpeedSmoother mSpeedSmoother = new SpeedSmoother();


    public boolean isStarted() {
        return isStarted;
    }

    public void setStarted(boolean started) {
        isStarted = started;
    }

    public FlyControlParam getFlyControlParam() {
        return mSpeedSmoother.getFlyControlParam();
    }

    public double calMaxSpeedThatCanStopX(double distance) {
        double deceleration = mSpeedSmoother.getFlyControlParam().getMaxDecelerationX();
        double reactionTime = mSpeedSmoother.getFlyControlParam().getReactionTimeH();
        return FlyControlUtil.computeSafeVxByBraking(distance, deceleration, reactionTime);
    }

    public double calMaxSpeedThatCanStopY(double distance) {
        double deceleration = mSpeedSmoother.getFlyControlParam().getMaxDecelerationY();
        double reactionTime = mSpeedSmoother.getFlyControlParam().getReactionTimeH();
        return FlyControlUtil.computeSafeVxByBraking(distance, deceleration, reactionTime);
    }

    public double[] smoothSpeed(double targetVx/* 前 */, double targetVy/* 右 */, double targetVz, double targetVyaw) {
        return mSpeedSmoother.smoothSpeed(targetVx, targetVy, targetVz, targetVyaw);
    }

    public double smoothAndUpdateVx(double vx) {
        return mSpeedSmoother.smoothAndUpdateVx(vx);
    }

    public double smoothAndUpdateVy(double vy) {
        return mSpeedSmoother.smoothAndUpdateVy(vy);
    }

    public double smoothAndUpdateVz(double vz) {
        return mSpeedSmoother.smoothAndUpdateVz(vz);
    }

    public double smoothAndUpdateVyaw(double vyaw) {
        return mSpeedSmoother.smoothAndUpdateVyaw(vyaw);
    }

    public void smoothSpeedReset(boolean toZero) {
        if (toZero) {
            mSpeedSmoother.reset2Zero();
        } else {
            mSpeedSmoother.reset();
        }
    }

    public double hSpeedLimit() {
        if (peiWangNavSetting != null) {
            return peiWangNavSetting.getHSpeedLimit();
        }
        return Integer.MAX_VALUE;
    }

    public boolean getFuncTowerInfoDetectOpen() {
        return mFuncTowerInfoDetectOpen;
    }

    public boolean getFuncObsInfoDetectOpen() {
        return mFuncObsInfoDetectOpen;
    }

    public boolean getFuncPcBroadcastDetectOpen() {
        return mFuncPcBroadcastDetectOpen;
    }

    public boolean getFuncSlamInfoDetectOpen() {
        return mFuncSlamInfoDetectOpen;
    }

    public boolean isSlamInfoDetectEverCalled() {
        return mSlamInfoDetectEverCalled;
    }

    public boolean getFuncDaoXianInfoDetectOpen() {
        return mFuncDaoXianInfoDetectOpen;
    }

    public void setFuncTowerInfoDetectOpen(boolean open) {
        this.mFuncTowerInfoDetectOpen = open;
    }

    public void setFuncObsInfoDetectOpen(boolean open) {
        this.mFuncObsInfoDetectOpen = open;
    }

    public void setFuncPcBroadcastDetectOpen(boolean open) {
        this.mFuncPcBroadcastDetectOpen = open;
    }

    public void setFuncSlamInfoDetectOpen(boolean open) {
        this.mFuncSlamInfoDetectOpen = open;
    }

    public void setSlamInfoDetectEverCalled(boolean called) {
        this.mSlamInfoDetectEverCalled = called;
    }

    public void setFuncDaoXianInfoDetectOpen(boolean open) {
        resetPlLineParams();
        this.mFuncDaoXianInfoDetectOpen = open;
    }

    // 1.42,0.99,-3.39,
    // 5.35,0.89,-3.59,
    // 1.47,-0.55,-3.49,
    // 4.22,-0.62,-3.58
    public void updatePlLineInfo(@Nullable List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> lineInfo) {
        synchronized (mPlLineInfoLock) {
            mLineInfoList.clear();
            if (lineInfo != null && lineInfo.size() > 0) {
                Log.i(TAG, "updatePlLineInfo notify receive daoxian info: %s", GsonUtil.getJsonString(lineInfo));
                mLineInfoList.addAll(lineInfo);
                mLstPlLineInfoUpdateTime = System.currentTimeMillis();
            } else {
                Log.w(TAG, "updatePlLineInfo received empty line info");
            }
        }
    }

    private final PlYYawControlCalculator mPlYYawControlCalculator = new PlYYawControlCalculator(mSpeedSmoother);

    public double[] getPlYYawControlSpeed(boolean uavReachTowerTopCenter) {
        final List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> lineSnapshot;
        final long lastUpdateTime;
        synchronized (mPlLineInfoLock) {
            lineSnapshot = mLineInfoList.isEmpty()
                    ? Collections.emptyList()
                    : new ArrayList<>(mLineInfoList);
            lastUpdateTime = mLstPlLineInfoUpdateTime;
        }
        return mPlYYawControlCalculator.calculate(uavReachTowerTopCenter, lineSnapshot, lastUpdateTime);
    }

    List<LocationCoordinate2D> midYPoints = new ArrayList<>();
    double lastDaoXianAngle = 0.0;
    // 记录上次有效的左侧导线信息，用于导线丢失时继续飞行
    private Double mLastLeftWireOffsetY = null;
    private Double mLastLeftWireAngle = null;
    private long mLastLeftWireUpdateTime = 0L;

    // 记录上次有效的右侧导线信息
    private Double mLastRightWireOffsetY = null;
    private Double mLastRightWireAngle = null;
    private long mLastRightWireUpdateTime = 0L;

    // 追踪模式标记：true=追踪左侧导线，false=追踪右侧导线，null=未初始化
    private Boolean mTrackingLeftWire = null;
    private static final long LEFT_WIRE_LOST_TIMEOUT = 3000; // 导线丢失超时时间3秒
    private static final long LINE_INFO_STALE_THRESHOLD = 1500; // 导线数据陈旧阈值1.5秒

    // 导线数据滤波相关参数
    private static final int WIRE_DATA_WINDOW_SIZE = 5; // 滑动窗口大小
    private List<Double> mWireOffsetYHistory = new ArrayList<>(); // Y偏移历史数据
    private List<Double> mWireAngleHistory = new ArrayList<>(); // 角度历史数据
    private static final double MAX_OFFSET_CHANGE_PER_UPDATE = 0.3; // 每次最大偏移变化量(米)
    private static final double MAX_ANGLE_CHANGE_PER_UPDATE = 3.0; // 每次最大角度变化量(度)
    private static final double OFFSET_DEAD_ZONE = 0.02; // 偏移死区(米)
    private static final double ANGLE_DEAD_ZONE = 0.3; // 角度死区(度)
    private static final int MIN_STABLE_COUNT = 2; // 最小稳定检测次数
    private Double mSmoothedOffsetY = null;
    private Double mSmoothedAngle = null;

//    public double[] getPlPositionYYawControlSpeed() {
//        // 计算出[横向移动速度，targetYaw]
//        synchronized (mPlLineInfoLock) {
//            // 获取当前飞机位置信息
//            double uavLat = AiriaDroneStatus.getDroneStatus().latitude;
//            double uavLng = AiriaDroneStatus.getDroneStatus().longitude;
//            Double uavAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
//            double uavYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;
//
//            // 检查导线数据是否陈旧
//            long currentTime = System.currentTimeMillis();
//            boolean isLineInfoStale = (mLstPlLineInfoUpdateTime > 0 &&
//                    (currentTime - mLstPlLineInfoUpdateTime > LINE_INFO_STALE_THRESHOLD));
//
//            if (mLineInfoList.isEmpty() || isLineInfoStale) {
//                if (isLineInfoStale) {
//                    Log.w(TAG, "pl daoxian info, line info is stale, age=%dms",
//                            currentTime - mLstPlLineInfoUpdateTime);
//                }
//
//                // 没有检测到任何导线或数据过时
//                // 清空历史数据
//                clearWireHistory();
//
//                // 当导线数据丢失时，只保持航向角，不进行横向移动
//                // 避免因为使用过期的位置信息导致持续偏移
//                if (mLastLeftWireAngle != null && (currentTime - mLastLeftWireUpdateTime < LEFT_WIRE_LOST_TIMEOUT)) {
//                    // 仅保持最后的航向角，横向速度归零
//                    mSuggestedControlSpeed[0] = mSpeedSmoother.smoothAndUpdateVy(0.0);
//                    mSuggestedControlSpeed[1] = mSpeedSmoother.smoothAndUpdateVyaw(mLastLeftWireAngle);
//                    Log.i(TAG, "pl daoxian info, line info lost, maintain yaw only: vy=0, vyaw=%s", mLastLeftWireAngle);
//                    return mSuggestedControlSpeed;
//                } else if (mLastRightWireAngle != null && (currentTime - mLastRightWireUpdateTime < LEFT_WIRE_LOST_TIMEOUT)) {
//                    // 仅保持最后的航向角，横向速度归零
//                    mSuggestedControlSpeed[0] = mSpeedSmoother.smoothAndUpdateVy(0.0);
//                    mSuggestedControlSpeed[1] = mSpeedSmoother.smoothAndUpdateVyaw(mLastRightWireAngle);
//                    Log.i(TAG, "pl daoxian info, line info lost, maintain yaw only: vy=0, vyaw=%s", mLastRightWireAngle);
//                    return mSuggestedControlSpeed;
//                }
//
//                mSuggestedControlSpeed[0] = mSpeedSmoother.smoothAndUpdateVy(0.0); // 横向速度
//                mSuggestedControlSpeed[1] = mSpeedSmoother.smoothAndUpdateVyaw(0.0); // 保持当前航向
//                return mSuggestedControlSpeed;
//            }
//
//            // 筛选导线并分类
//            List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> leftWires = new ArrayList<>();
//            List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> rightWires = new ArrayList<>();
//            List<PlRespDaoxianInfo.PlRespDaoxianItemInfo> middleWires = new ArrayList<>();
//
//            if (mLineInfoList.size() == 1) {
//                // 只有一根导线：基于相对飞机的位置判断
//                PlRespDaoxianInfo.PlRespDaoxianItemInfo wire = mLineInfoList.get(0);
//                double midY = (wire.getNearOffsetY() + wire.getRemoteOffsetY()) / 2.0;
//                if (midY < 0) {
//                    leftWires.add(wire);
//                    Log.i(TAG, "pl daoxian info, single wire on LEFT (midY=%s)", midY);
//                } else {
//                    rightWires.add(wire);
//                    Log.i(TAG, "pl daoxian info, single wire on RIGHT (midY=%s)", midY);
//                }
//            } else {
//                // 多根导线：基于导线之间的相对位置排序
//                // 计算每根导线的中点Y值
//                List<double[]> wireMidPoints = new ArrayList<>(); // [midY, index]
//                for (int i = 0; i < mLineInfoList.size(); i++) {
//                    PlRespDaoxianInfo.PlRespDaoxianItemInfo wire = mLineInfoList.get(i);
//                    double midY = (wire.getNearOffsetY() + wire.getRemoteOffsetY()) / 2.0;
//                    wireMidPoints.add(new double[]{midY, i});
//                }
//
//                // 按midY从小到大排序（从左到右）
//                wireMidPoints.sort((a, b) -> Double.compare(a[0], b[0]));
//
//                // 分配左右中
//                int count = wireMidPoints.size();
//                for (int i = 0; i < count; i++) {
//                    int originalIndex = (int) wireMidPoints.get(i)[1];
//                    PlRespDaoxianInfo.PlRespDaoxianItemInfo wire = mLineInfoList.get(originalIndex);
//                    double midY = wireMidPoints.get(i)[0];
//
//                    if (count == 2) {
//                        // 两根导线：左边的是左侧，右边的是右侧
//                        if (i == 0) {
//                            leftWires.add(wire);
//                            Log.i(TAG, "pl daoxian info, wire[%d] classified as LEFT (midY=%s, sorted pos=0)", originalIndex, midY);
//                        } else {
//                            rightWires.add(wire);
//                            Log.i(TAG, "pl daoxian info, wire[%d] classified as RIGHT (midY=%s, sorted pos=1)", originalIndex, midY);
//                        }
//                    } else {
//                        // 三根或以上：最左、中间、最右
//                        if (i == 0) {
//                            leftWires.add(wire);
//                            Log.i(TAG, "pl daoxian info, wire[%d] classified as LEFT (midY=%s, sorted pos=0/%d)", originalIndex, midY, count);
//                        } else if (i == count - 1) {
//                            rightWires.add(wire);
//                            Log.i(TAG, "pl daoxian info, wire[%d] classified as RIGHT (midY=%s, sorted pos=%d/%d)", originalIndex, midY, i, count);
//                        } else {
//                            middleWires.add(wire);
//                            Log.i(TAG, "pl daoxian info, wire[%d] classified as MIDDLE (midY=%s, sorted pos=%d/%d)", originalIndex, midY, i, count);
//                        }
//                    }
//                }
//            }
//
//            // 判断是否有三根导线（存在中间导线）
//            boolean hasThreeOrMoreWires = !middleWires.isEmpty();
//
//            // 确定追踪模式（只在首次确定，之后不轻易更改）
//            if (mTrackingLeftWire == null) {
//                // 首次确定追踪模式
//                if (hasThreeOrMoreWires) {
//                    // 三根或以上导线，追踪中间的导线
//                    mTrackingLeftWire = null; // 使用null表示追踪中间导线
//                    Log.i(TAG, "pl daoxian info, initial mode: track MIDDLE wire (%d wires detected)", mLineInfoList.size());
//                } else if (!leftWires.isEmpty() && !rightWires.isEmpty()) {
//                    // 两侧都有导线但不足3根，优先追踪左侧
//                    mTrackingLeftWire = true;
//                    Log.i(TAG, "pl daoxian info, initial mode: track LEFT wire (both sides available)");
//                } else if (!leftWires.isEmpty()) {
//                    // 只有左侧导线
//                    mTrackingLeftWire = true;
//                    Log.i(TAG, "pl daoxian info, initial mode: track LEFT wire (only left available)");
//                } else if (!rightWires.isEmpty()) {
//                    // 只有右侧导线
//                    mTrackingLeftWire = false;
//                    Log.i(TAG, "pl daoxian info, initial mode: track RIGHT wire (only right available)");
//                } else {
//                    // 理论上不会到这里
//                    mSuggestedControlSpeed[0] = mSpeedSmoother.smoothAndUpdateVy(0.0);
//                    mSuggestedControlSpeed[1] = mSpeedSmoother.smoothAndUpdateVyaw(0.0);
//                    return mSuggestedControlSpeed;
//                }
//            }
//
//            // 根据追踪模式执行不同的控制策略
//            if (mTrackingLeftWire != null && mTrackingLeftWire) {
//                // ========== 追踪左侧导线模式 ==========
//
//                // 如果没有左侧导线，即使有右侧导线也不切换，直接停止
//                if (leftWires.isEmpty()) {
//                    Log.i(TAG, "pl daoxian info, tracking LEFT but no left wire detected, stopping");
//                    clearWireHistory();
//                    mSuggestedControlSpeed[0] = mSpeedSmoother.smoothAndUpdateVy(0.0);
//                    mSuggestedControlSpeed[1] = mSpeedSmoother.smoothAndUpdateVyaw(0.0);
//                    return mSuggestedControlSpeed;
//                }
//
//                // 找到距离最近的左侧导线（对于多根导线的情况，leftWires只包含最左侧的那根）
//                midYPoints.clear();
//                PlRespDaoxianInfo.PlRespDaoxianItemInfo nearestLeftWire = leftWires.get(0);
//                double currentMidY = (nearestLeftWire.getNearOffsetY() + nearestLeftWire.getRemoteOffsetY()) / 2.0;
//
//                // 计算导线角度
//                double dirX = nearestLeftWire.getRemoteOffsetX() - nearestLeftWire.getNearOffsetX();
//                double dirY = nearestLeftWire.getRemoteOffsetY() - nearestLeftWire.getNearOffsetY();
//                double currentAngle = Math.toDegrees(Math.atan2(dirY, dirX));
//
//                // 应用滤波处理
//                double filteredOffsetY = applyFilter(currentMidY, mWireOffsetYHistory, mSmoothedOffsetY,
//                        MAX_OFFSET_CHANGE_PER_UPDATE, OFFSET_DEAD_ZONE);
//                double filteredAngle = applyFilter(currentAngle, mWireAngleHistory, mSmoothedAngle,
//                        MAX_ANGLE_CHANGE_PER_UPDATE, ANGLE_DEAD_ZONE);
//
//                // 更新平滑后的值
//                mSmoothedOffsetY = filteredOffsetY;
//                mSmoothedAngle = filteredAngle;
//
//                // 检查数据是否稳定
//                boolean isStable = isDataStable(mWireOffsetYHistory, MIN_STABLE_COUNT) &&
//                        isDataStable(mWireAngleHistory, MIN_STABLE_COUNT);
//
//                if (!isStable) {
//                    Log.i(TAG, "pl daoxian info, left wire data not stable yet, using current data with caution");
//                    // 数据不稳定时，不直接停止，而是使用当前数据但降低速度
//                    // 更新最后有效的左侧导线信息
//                    mLastLeftWireOffsetY = filteredOffsetY;
//                    mLastLeftWireAngle = filteredAngle;
//                    mLastLeftWireUpdateTime = System.currentTimeMillis();
//
//                    // 计算中点坐标并添加到midYPoints
//                    LocationCoordinate2D midYPoint;
//                    if (filteredOffsetY >= 0) {
//                        midYPoint = getTargetPoint(uavLat, uavLng, filteredOffsetY, getFixedIncludedAngle(uavYaw + 90));
//                    } else {
//                        midYPoint = getTargetPoint(uavLat, uavLng, Math.abs(filteredOffsetY), getFixedIncludedAngle(uavYaw - 90));
//                    }
//                    Log.e(TAG, "pl daoxian info, left wire midYPoint: %s,%s,%s", midYPoint.getLatitude(), midYPoint.getLongitude(), filteredOffsetY);
//                    midYPoints.add(midYPoint);
//
//                    // 目标：保持在左侧导线右边0.5米处
//                    double offsetY = filteredOffsetY + 0.5;
//
//                    double desiredVy = getDesiredVyNew(offsetY);
//                    double desiredVyaw = getDesiredVyaw(filteredAngle, 1);
//
//                    // 数据不稳定时，降低速度至50%
//                    desiredVy *= 0.5;
//                    desiredVyaw *= 0.5;
//
//                    if (shouldZeroDesiredVy(desiredVy)) {
//                        desiredVy = 0.0;
//                    }
//                    if (Math.abs(desiredVyaw) < 0.5) {
//                        desiredVyaw = 0.0;
//                    }
//                    lastDaoXianAngle = desiredVyaw;
//
//                    final double newVy = mSpeedSmoother.smoothAndUpdateVy(desiredVy);
//                    final double newVyaw = mSpeedSmoother.smoothAndUpdateVyaw(desiredVyaw);
//                    mSuggestedControlSpeed[0] = newVy;
//                    mSuggestedControlSpeed[1] = newVyaw;
//
//                    Log.i(TAG, "pl daoxian info, tracking LEFT wire (unstable): speed=%s(%s), raw=%s, filtered=%s, offset=%s, angle=%s",
//                            mSuggestedControlSpeed[0], mSuggestedControlSpeed[1], currentMidY, filteredOffsetY, offsetY, filteredAngle);
//                    return mSuggestedControlSpeed;
//                }
//
//                // 更新最后有效的左侧导线信息
//                mLastLeftWireOffsetY = filteredOffsetY;
//                mLastLeftWireAngle = filteredAngle;
//                mLastLeftWireUpdateTime = System.currentTimeMillis();
//
//                // 计算中点坐标并添加到midYPoints
//                LocationCoordinate2D midYPoint;
//                if (filteredOffsetY >= 0) {
//                    midYPoint = getTargetPoint(uavLat, uavLng, filteredOffsetY, getFixedIncludedAngle(uavYaw + 90));
//                } else {
//                    midYPoint = getTargetPoint(uavLat, uavLng, Math.abs(filteredOffsetY), getFixedIncludedAngle(uavYaw - 90));
//                }
//                Log.e(TAG, "pl daoxian info, left wire midYPoint: %s,%s,%s", midYPoint.getLatitude(), midYPoint.getLongitude(), filteredOffsetY);
//                midYPoints.add(midYPoint);
//
//                // 目标：保持在左侧导线右边0.5米处
//                // filteredOffsetY是导线相对于飞机的位置（负值表示左侧）
//                // 要让飞机在导线右边0.5米，即飞机应该向导线靠近0.5米
//                // 例如：导线在-1.3米，飞机应该在-0.8米（距离导线0.5米且在右侧）
//                // offsetY表示飞机当前位置与目标位置的偏差
//                double offsetY = filteredOffsetY - 0.5; // 目标位置在导线右边0.5米
//
//                double desiredVy = getDesiredVyNew(offsetY);
//                double desiredVyaw = getDesiredVyaw(filteredAngle, 1);
//
//                if (shouldZeroDesiredVy(desiredVy)) {
//                    desiredVy = 0.0;
//                }
//                if (Math.abs(desiredVyaw) < 0.5) {
//                    desiredVyaw = 0.0;
//                }
//                lastDaoXianAngle = desiredVyaw;
//
//                final double newVy = mSpeedSmoother.smoothAndUpdateVy(desiredVy);
//                final double newVyaw = mSpeedSmoother.smoothAndUpdateVyaw(desiredVyaw);
//                mSuggestedControlSpeed[0] = newVy;
//                mSuggestedControlSpeed[1] = newVyaw;
//
//                Log.i(TAG, "pl daoxian info, tracking LEFT wire: speed=%s(%s), raw=%s, filtered=%s, offset=%s, angle=%s",
//                        mSuggestedControlSpeed[0], mSuggestedControlSpeed[1], currentMidY, filteredOffsetY, offsetY, filteredAngle);
//
//            } else if (mTrackingLeftWire != null && !mTrackingLeftWire) {
//                // ========== 追踪右侧导线模式 ==========
//
//                // 如果没有右侧导线，即使有左侧导线也不切换，直接停止
//                if (rightWires.isEmpty()) {
//                    Log.i(TAG, "pl daoxian info, tracking RIGHT but no right wire detected, stopping");
//                    clearWireHistory();
//                    mSuggestedControlSpeed[0] = mSpeedSmoother.smoothAndUpdateVy(0.0);
//                    mSuggestedControlSpeed[1] = mSpeedSmoother.smoothAndUpdateVyaw(0.0);
//                    return mSuggestedControlSpeed;
//                }
//
//                // 找到距离最近的右侧导线（对于多根导线的情况，rightWires只包含最右侧的那根）
//                midYPoints.clear();
//                PlRespDaoxianInfo.PlRespDaoxianItemInfo nearestRightWire = rightWires.get(0);
//                double currentMidY = (nearestRightWire.getNearOffsetY() + nearestRightWire.getRemoteOffsetY()) / 2.0;
//
//                // 计算导线角度
//                double dirX = nearestRightWire.getRemoteOffsetX() - nearestRightWire.getNearOffsetX();
//                double dirY = nearestRightWire.getRemoteOffsetY() - nearestRightWire.getNearOffsetY();
//                double currentAngle = Math.toDegrees(Math.atan2(dirY, dirX));
//
//                // 应用滤波处理
//                double filteredOffsetY = applyFilter(currentMidY, mWireOffsetYHistory, mSmoothedOffsetY,
//                        MAX_OFFSET_CHANGE_PER_UPDATE, OFFSET_DEAD_ZONE);
//                double filteredAngle = applyFilter(currentAngle, mWireAngleHistory, mSmoothedAngle,
//                        MAX_ANGLE_CHANGE_PER_UPDATE, ANGLE_DEAD_ZONE);
//
//                // 更新平滑后的值
//                mSmoothedOffsetY = filteredOffsetY;
//                mSmoothedAngle = filteredAngle;
//
//                // 检查数据是否稳定
//                boolean isStable = isDataStable(mWireOffsetYHistory, MIN_STABLE_COUNT) &&
//                        isDataStable(mWireAngleHistory, MIN_STABLE_COUNT);
//
//                if (!isStable) {
//                    Log.i(TAG, "pl daoxian info, right wire data not stable yet, using current data with caution");
//                    // 数据不稳定时，不直接停止，而是使用当前数据但降低速度
//                    // 更新最后有效的右侧导线信息
//                    mLastRightWireOffsetY = filteredOffsetY;
//                    mLastRightWireAngle = filteredAngle;
//                    mLastRightWireUpdateTime = System.currentTimeMillis();
//
//                    // 计算中点坐标并添加到midYPoints
//                    LocationCoordinate2D midYPoint;
//                    if (filteredOffsetY >= 0) {
//                        midYPoint = getTargetPoint(uavLat, uavLng, filteredOffsetY, getFixedIncludedAngle(uavYaw + 90));
//                    } else {
//                        midYPoint = getTargetPoint(uavLat, uavLng, Math.abs(filteredOffsetY), getFixedIncludedAngle(uavYaw - 90));
//                    }
//                    Log.e(TAG, "pl daoxian info, right wire midYPoint: %s,%s,%s", midYPoint.getLatitude(), midYPoint.getLongitude(), filteredOffsetY);
//                    midYPoints.add(midYPoint);
//
//                    // 目标：保持在右侧导线左边0.5米处
//                    double offsetY = filteredOffsetY - 0.5;
//                    double desiredVy = getDesiredVyNew(offsetY);
//                    double desiredVyaw = getDesiredVyaw(filteredAngle, 1);
//
//                    // 数据不稳定时，降低速度至50%
//                    desiredVy *= 0.5;
//                    desiredVyaw *= 0.5;
//
//                    if (shouldZeroDesiredVy(desiredVy)) {
//                        desiredVy = 0.0;
//                    }
//                    if (Math.abs(desiredVyaw) < 0.5) {
//                        desiredVyaw = 0.0;
//                    }
//                    lastDaoXianAngle = desiredVyaw;
//
//                    final double newVy = mSpeedSmoother.smoothAndUpdateVy(desiredVy);
//                    final double newVyaw = mSpeedSmoother.smoothAndUpdateVyaw(desiredVyaw);
//                    mSuggestedControlSpeed[0] = newVy;
//                    mSuggestedControlSpeed[1] = newVyaw;
//
//                    Log.i(TAG, "pl daoxian info, tracking RIGHT wire (unstable): speed=%s(%s), raw=%s, filtered=%s, offset=%s, angle=%s",
//                            mSuggestedControlSpeed[0], mSuggestedControlSpeed[1], currentMidY, filteredOffsetY, offsetY, filteredAngle);
//                    return mSuggestedControlSpeed;
//                }
//
//                // 更新最后有效的右侧导线信息
//                mLastRightWireOffsetY = filteredOffsetY;
//                mLastRightWireAngle = filteredAngle;
//                mLastRightWireUpdateTime = System.currentTimeMillis();
//
//                // 计算中点坐标并添加到midYPoints
//                LocationCoordinate2D midYPoint;
//                if (filteredOffsetY >= 0) {
//                    midYPoint = getTargetPoint(uavLat, uavLng, filteredOffsetY, getFixedIncludedAngle(uavYaw + 90));
//                } else {
//                    midYPoint = getTargetPoint(uavLat, uavLng, Math.abs(filteredOffsetY), getFixedIncludedAngle(uavYaw - 90));
//                }
//                Log.e(TAG, "pl daoxian info, right wire midYPoint: %s,%s,%s", midYPoint.getLatitude(), midYPoint.getLongitude(), filteredOffsetY);
//                midYPoints.add(midYPoint);
//
//                // 目标：保持在右侧导线左边0.5米处
//                // filteredOffsetY是导线相对于飞机的位置（正值表示右侧）
//                // 要让飞机在导线左边0.5米，即飞机应该向导线靠近0.5米
//                // 例如：导线在+0.3米，飞机应该在+0.8米（距离导线0.5米且在左侧）
//                // offsetY表示飞机当前位置与目标位置的偏差
//                double offsetY = filteredOffsetY - 0.5; // 目标位置在导线左边0.5米
//                double desiredVy = getDesiredVyNew(offsetY);
//                double desiredVyaw = getDesiredVyaw(filteredAngle, 1);
//
//                if (shouldZeroDesiredVy(desiredVy)) {
//                    desiredVy = 0.0;
//                }
//                if (Math.abs(desiredVyaw) < 0.5) {
//                    desiredVyaw = 0.0;
//                }
//                lastDaoXianAngle = desiredVyaw;
//
//                final double newVy = mSpeedSmoother.smoothAndUpdateVy(desiredVy);
//                final double newVyaw = mSpeedSmoother.smoothAndUpdateVyaw(desiredVyaw);
//                mSuggestedControlSpeed[0] = newVy;
//                mSuggestedControlSpeed[1] = newVyaw;
//
//                Log.i(TAG, "pl daoxian info, tracking RIGHT wire: speed=%s(%s), raw=%s, filtered=%s, offset=%s, angle=%s",
//                        mSuggestedControlSpeed[0], mSuggestedControlSpeed[1], currentMidY, filteredOffsetY, offsetY, filteredAngle);
//            } else {
//                // ========== 追踪中间导线模式（三根或以上导线） ==========
//
//                // 如果导线数量少于3根，重新评估追踪模式
//                if (mLineInfoList.size() < 3) {
//                    Log.i(TAG, "pl daoxian info, wire count changed to %d, re-evaluating tracking mode", mLineInfoList.size());
//                    mTrackingLeftWire = null; // 重置，下次循环会重新确定模式
//                    clearWireHistory();
//                    mSuggestedControlSpeed[0] = mSpeedSmoother.smoothAndUpdateVy(0.0);
//                    mSuggestedControlSpeed[1] = mSpeedSmoother.smoothAndUpdateVyaw(0.0);
//                    return mSuggestedControlSpeed;
//                }
//
//                // 找到中间的导线（对于多根导线，middleWires包含所有中间导线，取第一个）
//                midYPoints.clear();
//                PlRespDaoxianInfo.PlRespDaoxianItemInfo middleWire = middleWires.get(0);
//                double currentMidY = (middleWire.getNearOffsetY() + middleWire.getRemoteOffsetY()) / 2.0;
//
//                // 计算导线角度
//                double dirX = middleWire.getRemoteOffsetX() - middleWire.getNearOffsetX();
//                double dirY = middleWire.getRemoteOffsetY() - middleWire.getNearOffsetY();
//                double currentAngle = Math.toDegrees(Math.atan2(dirY, dirX));
//
//                // 应用滤波处理
//                double filteredOffsetY = applyFilter(currentMidY, mWireOffsetYHistory, mSmoothedOffsetY,
//                        MAX_OFFSET_CHANGE_PER_UPDATE, OFFSET_DEAD_ZONE);
//                double filteredAngle = applyFilter(currentAngle, mWireAngleHistory, mSmoothedAngle,
//                        MAX_ANGLE_CHANGE_PER_UPDATE, ANGLE_DEAD_ZONE);
//
//                // 更新平滑后的值
//                mSmoothedOffsetY = filteredOffsetY;
//                mSmoothedAngle = filteredAngle;
//
//                // 检查数据是否稳定
//                boolean isStable = isDataStable(mWireOffsetYHistory, MIN_STABLE_COUNT) &&
//                        isDataStable(mWireAngleHistory, MIN_STABLE_COUNT);
//
//                if (!isStable) {
//                    Log.i(TAG, "pl daoxian info, middle wire data not stable yet, using current data with caution");
//                    // 数据不稳定时，不直接停止，而是使用当前数据但降低速度
//                    // 更新最后有效的导线信息（复用左侧变量）
//                    mLastLeftWireOffsetY = filteredOffsetY;
//                    mLastLeftWireAngle = filteredAngle;
//                    mLastLeftWireUpdateTime = System.currentTimeMillis();
//
//                    // 计算中点坐标并添加到midYPoints
//                    LocationCoordinate2D midYPoint;
//                    if (filteredOffsetY >= 0) {
//                        midYPoint = getTargetPoint(uavLat, uavLng, filteredOffsetY, getFixedIncludedAngle(uavYaw + 90));
//                    } else {
//                        midYPoint = getTargetPoint(uavLat, uavLng, Math.abs(filteredOffsetY), getFixedIncludedAngle(uavYaw - 90));
//                    }
//                    Log.e(TAG, "pl daoxian info, middle wire midYPoint: %s,%s,%s", midYPoint.getLatitude(), midYPoint.getLongitude(), filteredOffsetY);
//                    midYPoints.add(midYPoint);
//
//                    // 目标：保持在中间导线正上方（offsetY = 0）
//                    double targetPosition = 0.0;
//                    double offsetY = targetPosition - filteredOffsetY;
//
//                    double desiredVy = getDesiredVyNew(offsetY);
//                    double desiredVyaw = getDesiredVyaw(filteredAngle, 1);
//
//                    // 数据不稳定时，降低速度至50%
//                    desiredVy *= 0.5;
//                    desiredVyaw *= 0.5;
//
//                    if (Math.abs(desiredVy) < 0.3) {
//                        desiredVy = 0.0;
//                    }
//                    if (Math.abs(desiredVyaw) < 0.5) {
//                        desiredVyaw = 0.0;
//                    }
//                    lastDaoXianAngle = desiredVyaw;
//
//                    final double newVy = mSpeedSmoother.smoothAndUpdateVy(desiredVy);
//                    final double newVyaw = mSpeedSmoother.smoothAndUpdateVyaw(desiredVyaw);
//                    mSuggestedControlSpeed[0] = newVy;
//                    mSuggestedControlSpeed[1] = newVyaw;
//
//                    Log.i(TAG, "pl daoxian info, tracking MIDDLE wire (unstable): speed=%s(%s), raw=%s, filtered=%s, targetPos=%s, offset=%s, angle=%s",
//                            mSuggestedControlSpeed[0], mSuggestedControlSpeed[1], currentMidY, filteredOffsetY, targetPosition, offsetY, filteredAngle);
//                    return mSuggestedControlSpeed;
//                }
//                // 更新最后有效的导线信息
//                mLastLeftWireOffsetY = filteredOffsetY;
//                mLastLeftWireAngle = filteredAngle;
//                mLastLeftWireUpdateTime = System.currentTimeMillis();
//
//                // 计算中点坐标并添加到midYPoints
//                LocationCoordinate2D midYPoint;
//                if (filteredOffsetY >= 0) {
//                    midYPoint = getTargetPoint(uavLat, uavLng, filteredOffsetY, getFixedIncludedAngle(uavYaw + 90));
//                } else {
//                    midYPoint = getTargetPoint(uavLat, uavLng, Math.abs(filteredOffsetY), getFixedIncludedAngle(uavYaw - 90));
//                }
//                Log.e(TAG, "pl daoxian info, middle wire midYPoint: %s,%s,%s", midYPoint.getLatitude(), midYPoint.getLongitude(), filteredOffsetY);
//                midYPoints.add(midYPoint);
//
//                // 目标：保持在中间导线正上方（offsetY = 0）
//                double targetPosition = 0.0;
//                double offsetY = targetPosition - filteredOffsetY;
//
//                double desiredVy = getDesiredVyNew(offsetY);
//                double desiredVyaw = getDesiredVyaw(filteredAngle, 1);
//
//                if (Math.abs(desiredVy) < 0.3) {
//                    desiredVy = 0.0;
//                }
//                if (Math.abs(desiredVyaw) < 0.5) {
//                    desiredVyaw = 0.0;
//                }
//                lastDaoXianAngle = desiredVyaw;
//
//                final double newVy = mSpeedSmoother.smoothAndUpdateVy(desiredVy);
//                final double newVyaw = mSpeedSmoother.smoothAndUpdateVyaw(desiredVyaw);
//                mSuggestedControlSpeed[0] = newVy;
//                mSuggestedControlSpeed[1] = newVyaw;
//
//                Log.i(TAG, "pl daoxian info, tracking MIDDLE wire: speed=%s(%s), raw=%s, filtered=%s, targetPos=%s, offset=%s, angle=%s",
//                        mSuggestedControlSpeed[0], mSuggestedControlSpeed[1], currentMidY, filteredOffsetY, targetPosition, offsetY, filteredAngle);
//            }
//        }
//
//        return mSuggestedControlSpeed;
//    }

    /**
     * 应用滤波处理
     *
     * @param currentValue 当前检测值
     * @param history      历史数据列表
     * @param lastSmoothed 上次平滑值
     * @param maxChange    最大允许变化量
     * @param deadZone     死区阈值
     * @return 滤波后的值
     */
    private double applyFilter(double currentValue, List<Double> history, Double lastSmoothed,
                               double maxChange, double deadZone) {
        // 添加到历史记录
        history.add(currentValue);
        if (history.size() > WIRE_DATA_WINDOW_SIZE) {
            history.remove(0);
        }

        // 如果历史数据不足，返回当前值
        if (history.size() < 2) {
            return currentValue;
        }

        // 计算滑动平均值
        double sum = 0;
        for (double val : history) {
            sum += val;
        }
        double average = sum / history.size();

        // 如果有上次平滑值，限制变化幅度
        if (lastSmoothed != null) {
            double change = average - lastSmoothed;

            // 死区处理：小变化部分衰减而非完全忽略
            if (Math.abs(change) < deadZone) {
                // 使用渐变方式更新，而不是完全忽略
                return lastSmoothed + change * 0.5;
            }

            // 限制最大变化量
            if (change > maxChange) {
                return lastSmoothed + maxChange;
            } else if (change < -maxChange) {
                return lastSmoothed - maxChange;
            }
        }

        return average;
    }

    /**
     * 检查数据是否稳定
     *
     * @param history  历史数据
     * @param minCount 最小数据点数
     * @return 是否稳定
     */
    private boolean isDataStable(List<Double> history, int minCount) {
        if (history.size() < minCount) {
            return false;
        }

        // 计算标准差
        double sum = 0;
        for (double val : history) {
            sum += val;
        }
        double mean = sum / history.size();

        double variance = 0;
        for (double val : history) {
            variance += Math.pow(val - mean, 2);
        }
        variance /= history.size();
        double stdDev = Math.sqrt(variance);

        // 标准差小于阈值认为稳定（可根据实际情况调整）
        double stabilityThreshold = 0.3; // 30厘米的波动认为稳定
        return stdDev < stabilityThreshold;
    }

    /**
     * 清空导线历史数据
     */
    private void clearWireHistory() {
        mWireOffsetYHistory.clear();
        mWireAngleHistory.clear();
        mSmoothedOffsetY = null;
        mSmoothedAngle = null;
        mPlYYawControlCalculator.reset();
    }

    private void resetPlLineParams() {
        mLineInfoList.clear();
        midYPoints.clear();
        lastDaoXianAngle = 0;
        mLastLeftWireOffsetY = null;
        mLastLeftWireAngle = null;
        mLastLeftWireUpdateTime = 0L;
        mLastRightWireOffsetY = null;
        mLastRightWireAngle = null;
        mLastRightWireUpdateTime = 0L;
        mTrackingLeftWire = null;
        mLstPlLineInfoUpdateTime = -1L;
        clearWireHistory();
    }

    /**
     * 将相对于飞机的机身坐标系偏移量转换为目标点的经纬高
     *
     * @param uavLat    飞机纬度
     * @param uavLng    飞机经度
     * @param uavAbsAlt 飞机绝对高度（海拔）
     * @param uavYaw    飞机航向角（度，正北为0，顺时针为正）
     * @param offsetX   目标点相对于飞机的X偏移（前方为正，单位：米）
     * @param offsetY   目标点相对于飞机的Y偏移（右方为正，单位：米）
     * @param offsetZ   目标点相对于飞机的Z偏移（下方为正，单位：米）
     * @return double[3] {纬度, 经度, 海拔高度}，失败返回null
     */
    public double[] convertBodyOffsetToLatLonAlt(
            double uavLat, double uavLng, double uavAbsAlt, double uavYaw,
            double offsetX, double offsetY, double offsetZ) {
        double diffAngle = Math.toDegrees(Math.atan2(offsetY, offsetX));
        double targetDistance = Math.sqrt(offsetX * offsetX + offsetY * offsetY);
        LocationCoordinate2D targetPoint = getTargetPoint(uavLat, uavLng, targetDistance, getFixedIncludedAngle(uavYaw + diffAngle));

        double targetLat = targetPoint.getLatitude();
        double targetLon = targetPoint.getLongitude();
        double targetAlt = uavAbsAlt - offsetZ;

        return new double[]{targetLat, targetLon, targetAlt};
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

    public double getFixedIncludedAngle(double angle) {
        if (angle > 180) {
            return (float) (angle - 360);
        } else if (angle < -180) {
            return (float) (angle + 360);
        }
        return angle;
    }

    public void setSlamStartPointInfo(double lat, double lng, double relAlt) {
        mSlamStartPointInfo[0] = lat;
        mSlamStartPointInfo[1] = lng;
        mSlamStartPointInfo[2] = relAlt;
    }

    public double[] getSlamStartPointInfo() {
        return mSlamStartPointInfo;
    }

    public void setTowerPosInfo(double lat, double lng, double relAlt) {
        mTowerPosInfo[0] = lat;
        mTowerPosInfo[1] = lng;
        mTowerPosInfo[2] = relAlt;
    }

    public double[] getTowerPosInfo() {
        return mTowerPosInfo;
    }

    public void setCandidateTowerInfo(@Nullable double[] candidateTowerPosInfo) {
        if (candidateTowerPosInfo == null) {
            mCandidateTowerPosInfo[0] = 181;
            mCandidateTowerPosInfo[1] = 181;
            mCandidateTowerPosInfo[2] = 181;
        } else {
            mCandidateTowerPosInfo[0] = candidateTowerPosInfo[0];
            mCandidateTowerPosInfo[1] = candidateTowerPosInfo[1];
            mCandidateTowerPosInfo[2] = candidateTowerPosInfo[2];
        }

        Log.i(TAG, "set candidate tower info: %.2f, %.2f, %.2f", mCandidateTowerPosInfo[0], mCandidateTowerPosInfo[1], mCandidateTowerPosInfo[2]);
    }

    public double[] getCandidateTowerInfo() {
        return mCandidateTowerPosInfo;
    }

    public void setEnableReceivePlTowerInfo(boolean enable) {
        synchronized (mPlTowerInfoLock) {
            Log.i(TAG, "pl tower info, set enable: %s", enable);
            mEnableReceivePlTowerInfo = enable;

            if (!enable) {
                mPlTowerInfoList.clear();
            }
        }
    }

    public boolean getEnableReceivePlTowerInfo() {
        synchronized (mPlTowerInfoLock) {
            return mEnableReceivePlTowerInfo;
        }
    }

    /* public void updatePlLineInfo(List<) {

    } */

    public void updatePlTowerInfo(List<double[]> towerInfoArray) {
        if (!isStarted) {
            return;
        }
        synchronized (mPlTowerInfoLock) {
            if (!mEnableReceivePlTowerInfo) {
                Log.i(TAG, "pl tower info, update info, enabled: %s", mEnableReceivePlTowerInfo);
                return;
            }


            // 5米内的点成为一团（现不区分高度）
            final double PACK_DISTANCE_LIMIT = 5.0;
            final double PACK_ALT_LIMIT = 100/* 0.5 */;

            double crtLat = AiriaDroneStatus.getDroneStatus().rtkOneLat;
            double crtLng = AiriaDroneStatus.getDroneStatus().rtkOneLon;

            List<double[]> tempTowerInfoList = new ArrayList<>();
            for (double[] itemOther : towerInfoArray) {
                if (!LocationUtils.rightInChina(itemOther[0], itemOther[1])) {
                    Log.i(TAG, "pl tower info, update info, ignore item, out of china: [%s, %s, %s]", itemOther[0], itemOther[1], itemOther[2]);
                    continue;
                }
                double crt2ItemAngle = WayPointKit.getA(crtLat, crtLng, itemOther[0], itemOther[1]);
                double crt2ItemDis = GpsUtils.distance(crtLat, crtLng, itemOther[0], itemOther[1]);
                double angleDiff = DegreeConvertUtil.minusYaw(crt2ItemAngle, AiriaDroneStatus.getDroneStatus().aircraftYaw);
                // todo 是否以上一个塔头来计算角度，而非当前飞机位置
                if (Math.abs(angleDiff) > 10) {
                    Log.i(TAG, "pl tower info, update info, ignore item, yaw diff large(%s): [%s, %s, %s], offset dis: %s", angleDiff, itemOther[0], itemOther[1], itemOther[2], crt2ItemDis);
                    continue;
                }


                boolean itemInserted = false;
                for (List<double[]> itemList : mPlTowerInfoList) {
                    double tempMaxDis = 0.0;
                    double tempMaxAlt = 0.0;
                    for (double[] item : itemList) {
                        double distance = GpsUtils.distance(itemOther[0], itemOther[1], item[0], item[1]);
                        if (distance > tempMaxDis) {
                            tempMaxDis = distance;
                        }
                        double altOffset = Math.abs(itemOther[2] - item[2]);
                        if (altOffset > tempMaxAlt) {
                            tempMaxAlt = altOffset;
                        }
                    }
                    if (tempMaxDis < PACK_DISTANCE_LIMIT && tempMaxAlt < PACK_ALT_LIMIT) {
                        itemList.add(itemOther);
                        itemInserted = true;
                        Log.i(TAG, "pl tower info, update info, insert to item list(%s): [%s, %s, %s], offset dis: %s", itemList.size(), itemOther[0], itemOther[1], itemOther[2], crt2ItemDis);
                        break;
                    } else {
                        Log.i(TAG, "pl tower info, update info, not fit to any list, maxDis=%f, maxAlt=%f, offset dis: %s", tempMaxDis, tempMaxAlt, crt2ItemDis);
                    }
                }
                if (!itemInserted) {
                    List<double[]> newItemList = new ArrayList<>();
                    newItemList.add(itemOther);
                    mPlTowerInfoList.add(newItemList);
                    Log.i(TAG, "pl tower info, update info, add new item list(%s): [%s, %s, %s], offset dis: %s", newItemList.size(), itemOther[0], itemOther[1], itemOther[2], crt2ItemDis);
                }
            }


            //double[] testTower = new double[]{32.028024, 118.918098, 25.28};
            //mPlTowerInfoList.add(testTower);   

            mLstPlTowerInfoUpdateTime = System.currentTimeMillis();
        }
    }

    public double[] getBestPlTowerInfo(double nextTowerDirectionAngle, Result closedTowerHeadResult, int height, double pitchAngleW) {
        synchronized (mPlTowerInfoLock) {
            if (closedTowerHeadResult == null) {
                Log.i(TAG, "pl tower info, mark invalid result, tower head null");
                return null;
            }
            // 如果塔头框很小，说明可能是误检，标记为无效
            if (closedTowerHeadResult != null && closedTowerHeadResult.getWidth() < 36) {
                Log.i(TAG, "pl tower info, mark invalid result, tower head too small: %s", closedTowerHeadResult);
                return null;
            }
            // 结合视觉筛选结果判断算法给出的高度是否有效
            Float verticalDegreeByView = null;
            if (closedTowerHeadResult != null) {
                verticalDegreeByView = PeiwangUtil.calVerticalFlyDegree(closedTowerHeadResult.y1, height, pitchAngleW);
            }

            if (System.currentTimeMillis() - mLstPlTowerInfoUpdateTime > 3_000L) {
                mPlTowerInfoList.clear();
                //Log.i(TAG, "pl tower info, get timeout, clear info");
                return null;
            }
            if (mPlTowerInfoList.isEmpty()) {
                return null;
            }
            // 删除在飞机后面的点
            for (int i = 0; i < mPlTowerInfoList.size(); i++) {
                List<double[]> itemList = mPlTowerInfoList.get(i);
                if (itemList.size() > 0) {
                    double[] item = itemList.get(0);
                    if (posBehindUav(item)) {
                        mPlTowerInfoList.remove(i);
                        i--;
                        Log.i(TAG, "pl tower info, remove list behind uav(%s)", itemList.size());
                    } else {
                        for (int j = 0; j < itemList.size(); j++) {
                            double[] item1 = itemList.get(j);
                            if (posFarFromTargetTowerByView(item1, closedTowerHeadResult, height, pitchAngleW)) {
                                itemList.remove(j);
                                j--;
                                Log.i(TAG, "pl tower info, remove list item(%s)", itemList.size());
                            }
                        }
                    }
                }
            }
            int preferIndex = -1;
            int tempCount = 0;
            final int MIN_PACK_COUNT = 2;
            // todo 筛选角度最合适的
            for (int i = 0; i < mPlTowerInfoList.size(); i++) {
                List<double[]> itemList = mPlTowerInfoList.get(i);
                if (itemList.size() > tempCount) {
                    preferIndex = i;
                    tempCount = itemList.size();
                }
            }
            if (preferIndex < 0) {
                return null;
            }
            Log.i(TAG, "pl tower info, get best info, prefer index: %s, count: %s", preferIndex, tempCount);
            double[] lstTowerPosInfo = getTowerPosInfo();
            if (Math.abs(lstTowerPosInfo[0]) < 181.0) {
                // todo 考虑平均值方式
                int bestAltItemIndex = -1;
                int minAngleItemIndex = -1;
                double minAngleOffset = 181.0;
                List<double[]> itemList = mPlTowerInfoList.get(preferIndex);
                for (int j = 0; j < itemList.size(); j++) {
                    double[] item = itemList.get(j);
                    double lstTower2CandidateTowerAngle = WayPointKit.getA(lstTowerPosInfo[0], lstTowerPosInfo[1], item[0], item[1]);
                    double angleOffset = DegreeConvertUtil.minusYaw(lstTower2CandidateTowerAngle, nextTowerDirectionAngle);
                    if (angleOffset < minAngleOffset) {
                        minAngleOffset = Math.abs(angleOffset);
                        minAngleItemIndex = j;
                    }
                    Log.i(TAG, "pl tower info, angleOffset: %s, towerInfo: [%s, %s, %s]", angleOffset, item[0], item[1], item[2]);
                }
                if (minAngleItemIndex > -1 && minAngleOffset < 5.0) {
                    double[] minAngleItem = itemList.get(minAngleItemIndex);
                    /* double tempAlt = minAngleItem[2];
                    for (int j = 0; j < itemList.size(); j++) {
                        double[] item = itemList.get(j);
                        double lstTower2CandidateTowerAngle = WayPointKit.getA(lstTowerPosInfo[0], lstTowerPosInfo[1], item[0], item[1]);
                        double angleOffset = DegreeConvertUtil.minusYaw(lstTower2CandidateTowerAngle, nextTowerDirectionAngle);
                        if (Math.abs(angleOffset - minAngleOffset) < 1.0) {
                            if (item[2] > tempAlt) {
                                tempAlt = item[2];
                                bestAltItemIndex = j;
                            }
                        }
                    } */

                    return checkTargetTowerPosAndReturn(new double[]{minAngleItem[0], minAngleItem[1], minAngleItem[2]}, verticalDegreeByView);
                }
            }

            return checkTargetTowerPosAndReturn(mPlTowerInfoList.get(preferIndex).get(tempCount - 1), verticalDegreeByView);
        }
    }

    private boolean posFarFromTargetTowerByView(@NonNull double[] posRaw, @Nullable Result closedTowerHeadResult, int height, double pitchAngleW) {
        if (closedTowerHeadResult == null) {
            return true;
        }
        Float y = PeiwangUtil.mapAbsAlt2Y(posRaw, height, pitchAngleW);
        if (y == null) {
            Log.i(TAG, "pl tower info, mark invalid, abs alt is null");
            return true;
        }
        float diffY = Math.abs(y - closedTowerHeadResult.getCenterY());
        if (diffY > 174.0F) {
            Log.i(TAG, "pl tower info, mark invalid, y diff large from view(%s), y: %s, viewY: %s, [%s, %s, %s]",
                    diffY, y, closedTowerHeadResult.getCenterY(), posRaw[0], posRaw[1], posRaw[2]);
            return true;
        } else {
            Log.i(TAG, "pl tower info, mark valid, y diff small from view(%s), y: %s, viewY: %s", diffY, y, closedTowerHeadResult.getCenterY());
            return false;
        }
    }

    private boolean posBehindUav(@NonNull double[] pos) {
        double crtLat = AiriaDroneStatus.getDroneStatus().rtkOneLat;
        double crtLng = AiriaDroneStatus.getDroneStatus().rtkOneLon;
        double crtYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw;

        double uav2PosAngle = WayPointKit.getA(crtLat, crtLng, pos[0], pos[1]);
        boolean behindUav = (DegreeConvertUtil.minusYaw(crtYaw, uav2PosAngle) > 90);
        if (behindUav) {
            Log.i(TAG, "pl tower info, mark invalid, behind uav: [%s, %s, %s]", pos[0], pos[1], pos[2]);
        }
        return behindUav;
    }

    private double[] checkTargetTowerPosAndReturn(double[] posRaw, Float verticalDegreeByView) {
        if (posRaw == null) {
            return null;
        }

        final double uavLat = AiriaDroneStatus.getDroneStatus().latitude;
        final double uavLng = AiriaDroneStatus.getDroneStatus().longitude;
        final Double uavAbsAltD = AiriaDroneStatus.getDroneStatus().absolutAlt;
        if (uavAbsAltD == null) {
            return null;
        }

        double[] startTowerPosInfo = getTowerPosInfo();
        double offsetDisFromStart = GpsUtils.distance(startTowerPosInfo[0], startTowerPosInfo[1], uavLat, uavLng);
        if (offsetDisFromStart < 25) {
            Log.i(TAG, "pl tower info, mark invalid result, too close from lst tower: %s", offsetDisFromStart);
            return null;
        }

        double[] pos = new double[]{posRaw[0], posRaw[1], posRaw[2]};

        final double uavAbsAlt = uavAbsAltD.doubleValue();
        final double dis2NextTower = GpsUtils.distance(uavLat, uavLng, pos[0], pos[1]);

        if (verticalDegreeByView != null) {
            double targetTowerAbsAltByView = calTargetTowerAbsAlt(new double[]{uavLat, uavLng, uavAbsAlt}, pos, verticalDegreeByView);
            Log.i(TAG, "pl tower info, cal tower alt by view: %s(view), %s(raw)]", targetTowerAbsAltByView, pos[2]);
            //pos[2] = Math.max(pos[2], targetTowerAbsAltByView);
            pos[2] = targetTowerAbsAltByView;
        }
        final double offsetAlt2TowerTop = pos[2] - uavAbsAlt;
        final double degree = Math.toDegrees(Math.atan2(offsetAlt2TowerTop, dis2NextTower));

        if (degree < -40) {
            Log.i(TAG, "pl tower info, tower alt invalid: offsetH: %s, offsetV: %s]", dis2NextTower, offsetAlt2TowerTop);
            return null;
        }
        /* if (verticalDegreeByView != null) {
            double diff = Math.abs(verticalDegreeByView - degree);
            if (diff > 10) {
                Log.i(TAG, "pl tower info, tower alt diff large from view(%s), %s, %s(view)]", diff, degree, verticalDegreeByView);
                return null;
            } else {
                Log.i(TAG, "pl tower info, tower alt diff small from view(%s), %s, %s(view)]", diff, degree, verticalDegreeByView);
            }
        } */
        return pos;
    }

    private double calTargetTowerAbsAlt(double[] pointA3, double[] pointB2, double pitchAngle) {
        double horizontalDistance = GpsUtils.distance(pointA3[0], pointA3[1], pointB2[0], pointB2[1]);

        double pitchRad = Math.toRadians(pitchAngle);
        double altitudeDifference = horizontalDistance * Math.tan(pitchRad);

        double altB = pointA3[2] + altitudeDifference;

        return altB;
    }

    public Double calNextDirectionAngleFromWp() {
        if (mNextTowerDirectionFromWp != null) {
            return mNextTowerDirectionFromWp;
        }
        if (!towerTopShootPointInfoValid(mNextTowerTopShootPointInfo)) {
            return null;
        }
        mNextTowerDirectionFromWp = WayPointKit.getA(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude,
                mNextTowerTopShootPointInfo[0], mNextTowerTopShootPointInfo[1]);
        return mNextTowerDirectionFromWp;
    }

    public Double calSlopFromWp() {
        if (!towerTopShootPointInfoValid(mNextTowerTopShootPointInfo)) {
            return null;
        }
        Double crtTowerAbsAlt = AiriaDroneStatus.getDroneStatus().absolutAlt;
        Double nextTowerAbsAlt = mNextTowerTopShootPointInfo[2];
        if (crtTowerAbsAlt != null && nextTowerAbsAlt != null) {
            double distance = GpsUtils.distance(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude,
                    mNextTowerTopShootPointInfo[0], mNextTowerTopShootPointInfo[1]);
            double slopeAngle = Math.toDegrees(Math.atan((nextTowerAbsAlt + 3 - crtTowerAbsAlt) / distance));
            return checkSlopAngleOrThrow(slopeAngle);
        }
        return null;
    }

    public double checkSlopAngleOrThrow(double slopeAngle) {
        if (Math.abs(slopeAngle) > 50) {
            throw new RuntimeException("坡度异常，请检查航迹文件高度信息是否正确");
        }
        return slopeAngle;
    }

    public Double[] getNextTowerTopShootPointInfo() {
        if (towerTopShootPointInfoValid(mNextTowerTopShootPointInfo)) {
            return mNextTowerTopShootPointInfo;
        }
        return null;
    }

    public void setNextTowerTopShootPointInfo(double lat, double lng, Double absAlt) {
        mNextTowerTopShootPointInfo[0] = lat;
        mNextTowerTopShootPointInfo[1] = lng;
        mNextTowerTopShootPointInfo[2] = absAlt;
        Log.i(TAG, "set next tower top info: %s, %s, %s", lat, lng, absAlt);
    }

    public void resetNextTowerTopShootPointInfo() {
        mNextTowerTopShootPointInfo[0] = 181.0;
        mNextTowerTopShootPointInfo[1] = 181.0;
        mNextTowerTopShootPointInfo[2] = null;

        mNextTowerDirectionFromWp = null;
        Log.i(TAG, "reset next tower top info");
    }

    public Double[] getCrtTowerTopShootPointInfo() {
        if (towerTopShootPointInfoValid(mCrtTowerTopShootPointInfo)) {
            return mCrtTowerTopShootPointInfo;
        }
        return null;
    }

    public void setCrtTowerTopShootPointInfo(double lat, double lng, Double absAlt) {
        mCrtTowerTopShootPointInfo[0] = lat;
        mCrtTowerTopShootPointInfo[1] = lng;
        mCrtTowerTopShootPointInfo[2] = absAlt;
        Log.i(TAG, "set crt tower top info: %s, %s, %s", lat, lng, absAlt);
    }

    public void resetCrtTowerTopShootPointInfo() {
        mCrtTowerTopShootPointInfo[0] = 181.0;
        mCrtTowerTopShootPointInfo[1] = 181.0;
        mCrtTowerTopShootPointInfo[2] = null;
        Log.i(TAG, "reset crt tower top info");
    }

    private boolean towerTopShootPointInfoValid(Double[] towerTopShootPointInfo) {
        return (towerTopShootPointInfo[2] != null &&
                GpsUtils.isValid(towerTopShootPointInfo[0], towerTopShootPointInfo[1]));
    }

    public boolean isWaitingFoundTowerConfirm() {
        return (mFoundTowerConfirmResult == -2);
    }

    public void uxNotifyWaitFoundTowerConfirm() {
        mFoundTowerConfirmResult = -2;

        mAutoPilotUxManager.notifyWaitFoundTowerConfirm();
    }

    public void setConfirmFoundTower(boolean foundTower) {
        mFoundTowerConfirmResult = (foundTower ? 1 : 0);
    }

    public int getFoundTowerConfirmResult() {
        return mFoundTowerConfirmResult;
    }

    public void resetFoundTowerConfirmResult() {
        mFoundTowerConfirmResult = -1;
    }

    private PlInteractCallback mPlInteractCallback;

    public void setPlInteractCallback(PlInteractCallback plCallback) {
        this.mPlInteractCallback = plCallback;
    }

    private double[] mDaoxianModelingExtra = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0};

    private void resetDaoxianModelingExtra() {
        mDaoxianModelingExtra[0] = 0.0;
        mDaoxianModelingExtra[1] = 0.0;
        mDaoxianModelingExtra[2] = 0.0;
        mDaoxianModelingExtra[3] = 0.0;
        mDaoxianModelingExtra[4] = 0.0;
        mDaoxianModelingExtra[5] = 0.0;

        mDaoxianModelingExtra[6] = 0.0;
    }

    private boolean daoxianModelingExtraValid() {
        return (Math.abs(mDaoxianModelingExtra[0]) > 0.1 &&
                Math.abs(mDaoxianModelingExtra[1]) > 0.1 &&
                Math.abs(mDaoxianModelingExtra[3]) > 0.1 &&
                Math.abs(mDaoxianModelingExtra[4]) > 0.1);
    }

    public String plNotifyCheckPathSafety(PlReqPathSafety plReqPathSafety, PlManager.SyncCmdWaitCallback waitcallback) {
        if (IGNORE_PL_RESP) {
            return null;
        }
        if (mPlInteractCallback != null) {
            return mPlInteractCallback.plNotifyCheckPathSafety(plReqPathSafety, waitcallback);
        }
        return "";
    }

    public String plNotifyFuncTowerInfoDetect(PlReqTowerInfoDetect plReqTowerInfoSet, PlManager.SyncCmdWaitCallback waitcallback) {
        if (IGNORE_PL_RESP) {
            return null;
        }
        if (mPlInteractCallback != null) {
            return mPlInteractCallback.plNotifyFuncTowerInfoDetect(plReqTowerInfoSet, waitcallback);
        }
        return "";
    }

    public String plNotifyFuncObsInfoDetect(PlReqObsInfoDetect plReqObsInfoDetect, PlManager.SyncCmdWaitCallback waitcallback) {
        if (IGNORE_PL_RESP) {
            return null;
        }
        if (mPlInteractCallback != null) {
            return mPlInteractCallback.plNotifyFuncObsInfoDetect(plReqObsInfoDetect, waitcallback);
        }
        return "";
    }

    public String plNotifyFuncPcBroadcastDetect(PlReqPcBroadcastDetect plReqPcBroadcastDetect, PlManager.SyncCmdWaitCallback waitcallback) {
        if (IGNORE_PL_RESP) {
            return null;
        }
        if (mPlInteractCallback != null) {
            return mPlInteractCallback.plNotifyFuncPcBroadcastDetect(plReqPcBroadcastDetect, waitcallback);
        }
        return "";
    }

    public String plNotifyFuncSlamInfoDetect(PlReqSlamInfoDetect plReqSlamInfoDetect, PlManager.SyncCmdWaitCallback waitcallback) {
        if (IGNORE_PL_RESP) {
            return null;
        }
        if (mPlInteractCallback != null) {
            return mPlInteractCallback.plNotifyFuncSlamInfoDetect(plReqSlamInfoDetect, waitcallback);
        }
        return "";
    }

    public String plNotifyFuncDaoXianInfoDetect(PlReqDaoxianInfoDetect plReqDaoxianInfoDetect, PlManager.SyncCmdWaitCallback waitcallback) {
        if (IGNORE_PL_RESP) {
            return null;
        }
        if (mPlInteractCallback != null) {
            return mPlInteractCallback.plNotifyFuncDaoXianInfoDetect(plReqDaoxianInfoDetect, waitcallback);
        }
        return "";
    }


    public void plNotifyUpdateInfoView(byte infoType) {
        if (mPlInteractCallback != null) {
            mPlInteractCallback.plNotifyUpdateInfoView(infoType);
        }
    }

    public void plNotifyShootPointChanged(@Nullable List<PlShootPointInfo> shootPointInfoList) {
        if (mPlInteractCallback != null) {
            mPlInteractCallback.plNotifyShootPointChanged(shootPointInfoList);
        }
    }

    public void plNotifyRecordBag(boolean start) {
        if (mPlInteractCallback != null) {
            mPlInteractCallback.plNotifyRecordBag(start);
        }
    }

    public String plNotifyDaoxianModeling(int cmd, boolean sync, PlManager.SyncCmdWaitCallback waitCallback) {
        return plNotifyDaoxianModeling(cmd, null, sync, waitCallback);
    }

    public String plNotifyDaoxianModeling(int cmd, double[] extra, boolean sync, PlManager.SyncCmdWaitCallback waitCallback) {
        if (IGNORE_PL_RESP) {
            return null;
        }
        if (mPlInteractCallback != null) {
            if (cmd == PlReqDaoxianModeling.CMD_REACH_START_POINT) {
                if (extra != null && extra.length > 5) {
                    mDaoxianModelingExtra[0] = extra[0];
                    mDaoxianModelingExtra[1] = extra[1];
                    mDaoxianModelingExtra[2] = extra[2];
                    mDaoxianModelingExtra[3] = extra[3];
                    mDaoxianModelingExtra[4] = extra[4];
                    mDaoxianModelingExtra[5] = extra[5];

                    mDaoxianModelingExtra[6] = extra[6];
                } else {
                    resetDaoxianModelingExtra();
                }
            }
            return mPlInteractCallback.plNotifyDaoxianModeling(cmd, extra, sync, waitCallback);
        }
        return "";
    }

    public String plNotifyChannelModeling(int cmd, boolean sync, PlManager.SyncCmdWaitCallback waitCallback) {
        return plNotifyChannelModeling(cmd, -1, sync, waitCallback);
    }

    public String plNotifyChannelModeling(int cmd, int direction, boolean sync, PlManager.SyncCmdWaitCallback waitCallback) {
        if (IGNORE_PL_RESP) {
            return null;
        }
        if (mPlInteractCallback != null) {
            boolean needExtra = (cmd == PlReqChannelModeling.CMD_REACH_START_POINT);
            return mPlInteractCallback.plNotifyChannelModeling(cmd, direction, needExtra ? mDaoxianModelingExtra : null, sync, waitCallback);
        }
        return "";
    }

    public int getFilterTowerStrategy() {
        return filterTowerStrategy;
    }

    public void setFilterTowerStrategy(int filterTowerStrategy) {
        this.filterTowerStrategy = filterTowerStrategy;
    }

    public int hitDegreeCount(int degree) {
        int chooseKey = -1;
        Iterator<Map.Entry<Integer, Integer>> iterator = mDegreeHitCountMap.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, Integer> item = iterator.next();
            // 角度值在【-5, 5】范围内的视为同一个塔
            if (DegreeConvertUtil.minusYaw(item.getKey(), degree) < 5) {
                chooseKey = item.getKey();
            }
        }
        if (chooseKey == -1) {
            mDegreeHitCountMap.put(degree, 1);
            //Log.i("checkNearTower", "hit degree: " + degree);
            return degree;
        } else {
            int count = mDegreeHitCountMap.get(chooseKey);
            mDegreeHitCountMap.put(chooseKey, ++count);
            //Log.i("checkNearTower", String.format("hit degree add: %s, count: %s", degree, count));
            return chooseKey;
        }
    }

    public void resetNearTower() {
        mDegreeHitCountMap.clear();
    }

    public void judgeNearTower(int degree) {
        boolean nextNearTower = false;

        if (mDegreeHitCountMap.size() > 0) {
            int tolerance = 10;

            int chooseKey = -1;
            int offset = 181;
            Iterator<Map.Entry<Integer, Integer>> iterator = mDegreeHitCountMap.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<Integer, Integer> item = iterator.next();
                int temp = (int) DegreeConvertUtil.minusYaw(item.getKey(), degree);
                if (temp < tolerance && temp < offset) {
                    chooseKey = item.getKey();
                    offset = temp;
                }
            }
            if (chooseKey != -1) {
                int count = mDegreeHitCountMap.get(chooseKey);
                Log.i("checkNearTower", String.format("match hit degree, degree: %s, matched: %s, count: %s", degree, chooseKey, count));
                if (count > 10) {
                    nextNearTower = true;
                }
            } else {
                Log.i("checkNearTower", String.format("no match hit degree: %s", degree));
            }
            resetNearTower();
        }
        setNextTowerNear(nextNearTower);
    }

    public boolean isNextTowerNear() {
        return mNextTowerNear;
    }

    public void setNextTowerNear(boolean mTwoNearTower) {
        this.mNextTowerNear = mTwoNearTower;
    }

    public double[] getLstTowerPos() {
        return mLstTowerPos;
    }

    public void setLstTowerPos(double lat, double lng) {
        mLstTowerPos[0] = lat;
        mLstTowerPos[1] = lng;
    }

    public void resetLstTowerPos() {
        mLstTowerPos[0] = 181;
        mLstTowerPos[1] = 181;
    }

    public void setDirectionControlUxCallback(@Nullable DirectionControlUxCallback uxCallback) {
        mDirectionControlUxCallback = uxCallback;
    }

    public void uxNotifyClearTowerDirection() {
        if (mDirectionControlUxCallback != null) {
            mDirectionControlUxCallback.notifyClearTowerDirection();
        }
    }

    public void uxNotifyGetTowerDirection(@Nullable List<Double> directionList) {
        nextTowerDirectionList.clear();
        if (directionList != null && directionList.size() > 0) {
            nextTowerDirectionList.addAll(directionList);
        }

        if (mDirectionControlUxCallback != null) {
            mDirectionControlUxCallback.onGetNextTowerDirection(nextTowerDirectionList);
        }
    }

    public void updateObstacleDirectionDistance(float forward, float backward, float left, float right, float up, float down) {
        mObstacleDirectionDistanceArray[0] = forward;
        mObstacleDirectionDistanceArray[1] = backward;
        mObstacleDirectionDistanceArray[2] = left;
        mObstacleDirectionDistanceArray[3] = right;
        mObstacleDirectionDistanceArray[4] = up;
        mObstacleDirectionDistanceArray[5] = down;
    }

    public float getObstacleDistance(int direction) {
        if (direction < 0 || direction > mObstacleDirectionDistanceArray.length - 1) {
            return -1;
        }
        if (mObstacleDirectionDistanceArray[direction] < 0 || mObstacleDirectionDistanceArray[direction] == 60) {
            return -1;
        }
        return mObstacleDirectionDistanceArray[direction];
    }

    private void resetObstacleData() {
        mObstacleDirectionDistanceArray[0] = 60;
        mObstacleDirectionDistanceArray[1] = 60;
        mObstacleDirectionDistanceArray[2] = 60;
        mObstacleDirectionDistanceArray[3] = 60;
        mObstacleDirectionDistanceArray[4] = 60;
        mObstacleDirectionDistanceArray[5] = 60;
    }

    public PeiWangNavSetting getPeiWangNavSetting() {
        return peiWangNavSetting;
    }

    public String getCurrentTowerName() {
        return currentTowerName;
    }

    public void setCurrentTowerName(String currentTowerName) {
        this.currentTowerName = currentTowerName;
    }


    public static PeiWangNavHandler getInstance() {
        return instance;
    }

    private PeiWangNavHandler() {
        activeStage = null;
        stageList = new ArrayList<>();
    }

    public void addStage(BaseNavStage baseNavStage) {
        if (stageList.isEmpty()) {
            baseNavStage.setPrev(null);
        } else {
            stageList.get(stageList.size() - 1).setNext(baseNavStage);
            baseNavStage.setPrev(stageList.get(stageList.size() - 1));
        }
        stageList.add(baseNavStage);
        baseNavStage.setNext(null);
    }

    public void setActiveStage(BaseNavStage baseNavStage) {
        activeStage = baseNavStage;
    }

    public BaseNavStage getActiveStage() {
        return activeStage;
    }

    public ArrayList<BaseNavStage> getStageList() {
        return stageList;
    }

    public void handle(List<Result> detectResult, int width, int height, long detectCostTime) throws InterruptedException {
        if (null != activeStage) {
            activeStage.update(detectResult, width, height, detectCostTime);
        }
    }

    public boolean start(PeiWangNavSetting peiWangNavSetting, PeiWangNavEventNotifier peiWangNavEventNotifier) throws InterruptedException {
        try {
            if (!isStarted) {
                if (stageList.isEmpty()) {
                    Log.i(TAG, "Stage list is empty, start failed");
                    return false;
                } else {
                    boolean autoRecordBag = peiWangNavSetting == null ? false : peiWangNavSetting.isAutoRecordBag();
                    if (autoRecordBag) {
                        plNotifyRecordBag(true);
                    }

                    AiriaGimbalPitchRotateManager.Companion.getInstance().init();
                    AiriaCamera.Companion.initAICameraParam();
                    this.peiWangNavSetting = peiWangNavSetting;
                    isExiting = false;
                    this.notifier = peiWangNavEventNotifier;
                    isStarted = true;
                    this.mSpeedSmoother.setLimit(peiWangNavSetting.getHSpeedLimit());
                    PlObsDataManager.getInstance().setSpeedSmoother(mSpeedSmoother);
                    Log.i(TAG, "Start stage list execution");
                    if (null != notifier) {
                        notifier.onStart();
                    }
                    stageList.get(0).enter();
                    startTime = System.currentTimeMillis();
                    return true;
                }
            }
            return true;
        } catch (InterruptedException e) {
            throw e;
        }
    }

    public void done() {
        if (isExiting || !isStarted) {
            return;
        }
        Log.i(TAG, "Stage list done");
        stageList.clear();
        activeStage = null;
        clearVoiceInLstStage();
        if (null != notifier) {
            notifier.onDone();
            this.notifier = null;
        }
        isStarted = false;
    }

    public void exit(Exception e) {
        AiriaFlightController.hoverAircraft();
        if (isExiting) {
            Log.i(TAG, "Exit nav handler again " + e.getMessage());
            return;
        }
        isExiting = true;
        Log.printErrStackTrace(TAG, e, "发生错误");
        Log.i(TAG, "Exit nav handler");
        if (null != notifier) {
            notifier.onFail(e);
            notifier = null;
        }
        stageList.clear();
        stop();
    }

    public boolean isExiting() {
        Log.i(TAG, "isExiting: " + isExiting);
        return isExiting;
    }

    public void stop() {
        stop(false);
    }

    public void stop(boolean byUser) {
        AiriaGimbalPitchRotateManager.Companion.getInstance().release();
        AiriaFlightController.hoverAircraft();
        if (isStarted) {
            stageList.clear();
            if (activeStage != null) {
                activeStage.setPrev(null);
                activeStage.setNext(null);
                activeStage.stop(byUser);
            } else {
                AiriaFlightController.hoverAircraft();
                if (FlyTask.Companion.getInstance().isInMission()) {
                    FlyTask.Companion.getInstance().stopMission();
                }
                if (AiriaFlightController.disableVirtualStick()) {
                    AiriaFlightController.disableVirtualStickAsync();
                }
            }
            activeStage = null;
            //ToastUtils.setResultToToast("已退出配网阶段导航");
        }
        boolean autoRecordBag = peiWangNavSetting == null ? false : peiWangNavSetting.isAutoRecordBag();
        if (autoRecordBag) {
            plNotifyRecordBag(false);
        }
        setSlamStartPointInfo(181.0, 181.0, 181.0);
        setTowerPosInfo(181.0, 181.0, 181.0);
        resetDaoxianModelingExtra();
        resetNextTowerTopShootPointInfo();
        resetCrtTowerTopShootPointInfo();
        resetFoundTowerConfirmResult();
        setFlyingOverObstacle(false);
        resetObstacleData();
        resetLstTowerPos();
        resetHandlerParam();
        filterTowerStrategy = 0;
        AiProvider.isSpeedControlWorked = false;
        isExiting = true;
        isStarted = false;
        clearVoiceInLstStage();
        notifier = null;
        resetPlLineParams();
        plNotifyUpdateInfoView((byte) PlInteractCallback.PL_INFO_SLAM);
    }

    public void resetHandlerParam() {
        mNextTowerNear = false;
        isPauseStatus = false;
        isAddPoint = false;
        isFlyToTower = false;
        isManualCollectTowerStage = false;
        isShootTowerDevice = false;
    }

    public void cancelPlayVoice(MaicroVoice audio) {
        AudioPlayer.cancelPlayMaicroVoice(audio);
    }

    /**
     * 播放语音提示需要人工辅助,有播放间隔限制（ignoreWhenBusy）
     *
     * @param audio 语音资源id
     * @param tip   界面提示文字
     */
    public void callForHelp(MaicroVoice audio, String tip) {
        if (lastCallHelpTime == 0 || System.currentTimeMillis() - lastCallHelpTime > CALL_HELP_TIME_LIMIT_INTERVAL) {
            lastCallHelpTime = System.currentTimeMillis();
            ToastUtils.setResultToToast(tip);

            addSound2Set(audio);
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audio);
        }
    }

    /**
     * 播放语音提醒注意，一般用于阶段切换等时机（ignoreWhenBusy）
     *
     * @param audio
     */
    public void callForAttention(MaicroVoice audio) {
        addSound2Set(audio);
        AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audio);
    }

    /**
     * 播放语音提醒报警，一般用于危险阶段提醒
     *
     * @param audio
     */
    public void callForAlert(MaicroVoice audio, String tip) {
        ToastUtils.setResultToToast(tip);
        addSound2Set(audio);
        callForAlert(audio);
    }

    /**
     * 播放语音提醒报警，一般用于危险阶段提醒
     *
     * @param audio
     */
    public void callForAlert(MaicroVoice audio) {
        addSound2Set(audio);
        AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), audio, false);
    }

    public void handleClearTrackingView() {
        if (null != notifier) {
            notifier.clearTrackingView();
        }
    }

    public void handleTowerInfoFixed(double relativeAltToTowerTop, TowerShotStrategy towerShotStrategy) {
        if (null != notifier) {
            notifier.onTowerInfoFixed(relativeAltToTowerTop, towerShotStrategy);
        }
    }


    public void handleStageEnter() {
        clearVoiceInLstStage();
        if (null != notifier) {
            notifier.onEnterNextStage();
        }
    }

    private void addSound2Set(MaicroVoice audio) {
        synchronized (mSoundSetLock) {
            mSoundSetPlayedSet.add(audio);
        }
    }

    /**
     * 取消上一个阶段所有未播放的语音
     */
    public void clearVoiceInLstStage() {
        synchronized (mSoundSetLock) {
            if (mSoundSetPlayedSet.size() > 0) {
                for (MaicroVoice item : mSoundSetPlayedSet) {
                    cancelPlayVoice(item);
                }
                mSoundSetPlayedSet.clear();
            }
        }
    }

    public void handleManualHelpTypeSet(ManualHelpType manualHelpType) {
        if (null != notifier) {
            notifier.changeManualType(manualHelpType);
        }
    }

    public void handleDrawTargetPath(double pathLength, double slopDegree) {
        if (activeStage != null) {
            activeStage.setTargetPath(pathLength, slopDegree);
        }
    }

    public void handleManualTargetPointSet(double xp, double yp) {
        if (activeStage != null) {
            activeStage.setManualTargetPoint(xp, yp);
        }
    }

    public void handleManualTargetSlopDegree(double slopDegree) {
        if (activeStage != null) {
            activeStage.setManualTargetDirection(slopDegree);
        }
    }

    public void handleManualTargetRect(double sxp, double syp, double exp, double eyp) {
        if (activeStage != null) {
            activeStage.setManualTargetRect(sxp, syp, exp, eyp);
        }
    }

    public void handleManualTouchStart() {
        if (activeStage != null) {
            activeStage.manualTouchStart();
        }
    }

    public void handleTowerNameConfirm(TowerAttrBean towerAttrBean) {
        if (null != notifier) {
            notifier.notifyTowerNameConfirmed(towerAttrBean);
        }
    }

    public void handleDismissDialog() {
        Log.i(TAG, "handleDismissDialog");
        if (null != notifier) {
            notifier.dismissDialog();
        }
    }

    public void handleShooting() {
        if (activeStage instanceof PeiWangTowerShotPreparationStage) {
            ((PeiWangTowerShotPreparationStage) activeStage).handleShooting();
        }
    }

    public void handleNotifyNavPause() {
        if (null != notifier) {
            notifier.notifyNavPause();
        }
    }

    public void setCurrentTowerShotStrategy(TowerShotStrategy towerShotStrategy) {
        if (this.currentTowerShotStrategy != null && !this.currentTowerShotStrategy.jump) {
            this.lastTowerShotStrategy = this.currentTowerShotStrategy;
        }
        this.currentTowerShotStrategy = towerShotStrategy;

        Log.d(TAG, "currentTowerShotStrategy=" + JsonUtil.toJson(currentTowerShotStrategy));
    }

    public TowerShotStrategy getCurrentTowerShotStrategy() {
        return currentTowerShotStrategy;
    }

    public TowerShotStrategy getLastTowerShotStrategy() {
        return lastTowerShotStrategy;
    }

    public boolean isAddPoint() {
        return isAddPoint;
    }

    public void setAddPoint(boolean addPoint) {
        isAddPoint = addPoint;
    }

    public boolean isFlyToTower() {
        return isFlyToTower;
    }

    public void setFlyToTower(boolean flyToTower) {
        isFlyToTower = flyToTower;
    }

    public boolean isShootTowerDevice() {
        return isShootTowerDevice;
    }

    public void setShootTowerDevice(boolean shootTowerDevice) {
        isShootTowerDevice = shootTowerDevice;
    }

    public boolean isPauseStatus() {
        return isPauseStatus;
    }

    public void setPauseStatus(boolean pauseStatus) {
        isPauseStatus = pauseStatus;
    }

    public boolean isFlyingOverObstacle() {
        return mFlyingOverObstacle;
    }

    public void setFlyingOverObstacle(boolean flyingOverObstacle) {
        this.mFlyingOverObstacle = flyingOverObstacle;
    }

    public boolean isManualAddPointStage() {
        return isManualAddPointStage;
    }

    public void setManualAddPointStage(boolean manualAddPointStage) {
        isManualAddPointStage = manualAddPointStage;
    }

    public boolean isManualCollectTowerStage() {
        return isManualCollectTowerStage;
    }

    public void setManualCollectTowerStage(boolean manualCollectTowerStage) {
        isManualCollectTowerStage = manualCollectTowerStage;
    }

    public void handleChangeToFatherChildLine(String lineName) {
        if (notifier != null) {
            notifier.changeToFatherOrChildLine(lineName);
        }
    }

    public void handleDownShootConfirm() {
        if (null != notifier) {
            notifier.notifyDownShootConfirmed();
        }
    }

    private AutoPilotUxManager mAutoPilotUxManager = new AutoPilotUxManager();

    public void setAutoPilotUxCallback(AutoPilotUxCallback callback) {
        mAutoPilotUxManager.setUxCallback(callback);
    }

    public void autoPilotUxNotifyStageChanged(String stageDes) {
        mAutoPilotUxManager.notifyStageChanged(stageDes);
    }

    public void autoPilotUxUpdateTowerName(String towerName) {
        Log.i(TAG, "update towerName: " + towerName);
        final String towerNameAfter;
        String[] tempArray = towerName.split("_");
        if (tempArray.length < 2) {
            towerNameAfter = towerName;
        } else {
            String towerNameCrt = tempArray[0];
            //String towerNameNext = tempArray[1];

            towerNameAfter = towerNameCrt;
        }
        mAutoPilotUxManager.updateTowerName(towerNameAfter);
    }

    public void autoPilotUxUpdateLineName(String lineName) {
        Log.i(TAG, "update lineName: " + lineName);
        mAutoPilotUxManager.notifyLineNameChanged(lineName);
    }

    public void autoPilotUxUpdateTowerShoot(String towerShoot) {
        mAutoPilotUxManager.updateTowerShoot(towerShoot);
    }

    public void handleDownShootNoConfirm(double downHeight) {
        if (null != notifier) {
            notifier.notifyDownShootNoConfirm(downHeight);
        }
    }

    public void handleConfirmTerrainType() {
        if (null != notifier) {
            notifier.notifyConfirmTerrainType();
        }
    }

    public void handleManualAddPointConfirm() {
        if (null != notifier) {
            notifier.notifyManualAddPointConfirm();
        }
    }

    public void handleManualCollectTowerShow(boolean show) {
        if (null != notifier) {
            notifier.notifyManualCollectTowerShow(show);
        }
    }

    public void handleNotifyUpdateTargetTowerView(Result result) {
        if (null != notifier) {
            notifier.notifyUpdateTargetTowerView(result);
        }
    }

}
