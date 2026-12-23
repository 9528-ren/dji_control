package com.airia.drone.payload.core

import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.payload.data.PlRespDeviceInfo
import com.airia.drone.payload.obs.PlObsDataCallback
import com.airia.drone.payload.obs.data.ObsData
import com.fczw.aipatrol.autopilot.peiwang.control.FlyControlUtil
import com.fczw.aipatrol.util.ToastUtils
import com.fczw.aipatrol.autopilot.peiwang.stage.SpeedSmoother
import com.mapbox.mapboxsdk.style.expressions.Expression.max
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.v5.common.utils.GpsUtils
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.manager.aircraft.rtk.RTKCenter
import dji.v5.manager.aircraft.rtk.RTKLocationInfo
import dji.v5.manager.aircraft.rtk.RTKLocationInfoListener
import dji.v5.manager.interfaces.IRTKCenter
import org.opensextant.geodesy.Angle
import org.opensextant.geodesy.Geodetic2DArc;
import org.opensextant.geodesy.Geodetic2DPoint;
import org.opensextant.geodesy.Latitude;
import org.opensextant.geodesy.Longitude;
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.LinkedList
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt


class PlObsDataManager {
    // private val mLocation3DKey = FlightControllerKey.KeyAircraftLocation3D.create()
    private var mRtk: IRTKCenter? = null

    // app和盒子的时间差
    private var mTimeOffset2Payload = -100L /* Long.MAX_VALUE */
    // 飞机位置信息队列
    private val mXyQueue = LinkedList<UavXyData>()
    private val mZQueue = LinkedList<UavZData>()
    private val mPosRwLock = 0x01

    // 原始障碍物数据队列
    private val mObsDataRawQueue = ArrayList<ObsData>(MAX_OBS_COUNT).apply {
        repeat(MAX_OBS_COUNT) { add(ObsData.buildEmpty()) }
    }
    // 转换后的障碍物数据队列
    private val mObsDataAdjustedQueue = ArrayList<ObsData>(MAX_OBS_COUNT).apply {
        repeat(MAX_OBS_COUNT) { add(ObsData.buildEmpty()) }
    }
    // 已删除的障碍物索引队列
    private val mRemovedIndexSet = HashSet<Int>()
    private val mObsDataRwLock = 0x01

    private constructor()

    companion object {
        private val TAG = "PlObsDataManager"
        // 导线前瞻距离（米）
        const val MIN_LOOKAHEAD_DAOXIAN = 3.0
        const val MAX_LOOKAHEAD_DAOXIAN = 3.0
        // 障碍物前瞻距离（米）
        const val LOOKHEAD_OBS = 5.0
        // 视线通视最小净空垂线距离（米）
        const val LINE_OF_SIGHT_CLEARANCE = 1.0

        // 递推 LMS 前向生长参数
        const val FG_VERTICAL_THRESHOLD = 0.5   // 点到拟合线的最大垂直偏差(m)
        const val FG_MAX_SKIP = 2               // 连续野点最大容忍数
        const val FG_MIN_POINTS = 3             // 有效连续段最少点数,不足则放弃

        const val SPEED_All_MIN = 1.0
        const val SPEED_ALL_INIT_RATIO = 0.5
        const val SPEED_ALL_INCREMENT_DURATION = 5_000L

        // 最大下坡角度
        const val MAX_DOWNHILL_ANGLE = -45.0

        // 最小安全欧氏距离（包络线点到无人机的最近距离），低于此值紧急刹停
        const val SAFE_MIN_EUCLIDEAN_DIST = 1.0

        // 仅上升触发前向距离阈值(m)：前方近距离高障碍(墙)时，停止前向、只上升
        const val ASCEND_ONLY_H_THRESHOLD = 2.0
        // 仅上升硬停前向距离阈值(m)：低于此值立即停前向，不等平滑
        const val ASCEND_ONLY_H_HARD_STOP = 1.5

        const val VZ_POSITION_GAIN = 0.6  // 垂直位置误差→速度的比例增益 (1/s)
        // vz_ff 前馈权重（降低权重让 P 项保留话语权）
        const val VZ_FF_GAIN = 0.7
        // vz_ff 低通滤波系数（越小越平滑）
        const val VZ_FF_ALPHA = 0.7
        // 前瞻范围内最大可信高度差（米），超过此值视为传感器异常，避免 vz_ff 跳变
        const val MAX_HEIGHT_DIFF = 1.5
        // 相邻通道最大可信 |ΔV/ΔH| 比值（约 tanθ），超过视为传感器异常剔除
        const val MAX_VH_RATIO = 5.0

        // 保存最近N毫秒内的位置信息
        const val POS_SAVE_TIME_LIMIT = 1_000L

        const val OBS_DATA_HEAD_LENGTH = 9
        // 障碍物数据小数位精度(1: 米， 10: 分米， 100: 厘米)
        const val OBS_DATA_DECIMAL_PRECISION_V = 100
        const val OBS_DATA_DECIMAL_PRECISION_H = 10
        const val OBS_DATA_START_OFFSET_H = 0.4
        const val MAX_OBS_COUNT = 50

        private val sInstance = PlObsDataManager()

        @JvmStatic fun getInstance() = sInstance
    }

    fun init() {
        release()

        AiriaDroneStatus.registerAltChangeCallback(mAltChangeCallback, true)
        mRtk = RTKCenter.getInstance()
        if (mRtk == null) {
            Log.e(TAG, "init error, rtk is null")
            return
        } else {
            mRtk?.addRTKLocationInfoListener(mPosChangeCallback)
        }

        PlManager.getInstance()
                .getHeartbeatController()
                .registerPlCodeStatusCallbackSticky(mPlCodeStatusCallback, true)
    }

    fun release() {
        PlManager.getInstance()
                .getHeartbeatController()
                .registerPlCodeStatusCallbackSticky(mPlCodeStatusCallback, false)
        // mTimeOffset2Payload = Long.MAX_VALUE
        // mLocation3DKey.cancelListen(this)
        mRtk?.removeRTKLocationInfoListener(mPosChangeCallback)
        mRtk = null

        AiriaDroneStatus.registerAltChangeCallback(mAltChangeCallback, false)

        mXyQueue.clear()
        mZQueue.clear()

        resetStartPos()
        resetTargetPos()

        mObsDataAdjustedQueue.forEach { it.reset() }
        mObsDataRawQueue.forEach { it.reset() }
        mRemovedIndexSet.clear()

        mLstOfferObsDataTime = -1L
        mLstObsDataPlTime = -1L
        mConsecutiveTimeoutCount = 0
        mTimeoutToastShown = false
        mHasReceivedObsData = false
        mStartTime = -1L
        mSuggestedControlSpeed.fill(0.0)
        mSpeedSmoother = null
    }

    private val mPlCodeStatusCallback =
            object : PlHeartbeatController.PlCodeStatusCallback {
                override fun onPlCodeStatusChanged(
                        plCodeOk: Boolean,
                        algorithmOk: Boolean,
                        versionConsistent: Boolean,
                        plRespDeviceInfo: PlRespDeviceInfo?
                ) {
                    plRespDeviceInfo?.time?.let { updatePayloadTime(it) }
                }
            }

    private var mObsDataCallback: PlObsDataCallback? = null

    fun registerObsDataCallback(callback: PlObsDataCallback, register: Boolean) {
        if (register) {
            mObsDataCallback = callback
        } else {
            mObsDataCallback = null
        }
    }

    fun updatePayloadTime(paylodTime: Long) {
        // 只校验一次
        /* if (timeOffset2PayloadValid()) {
            return
        } */
        val crtTime = System.currentTimeMillis()
        val mTimeOffset2Payload = crtTime - paylodTime

        Log.i(TAG, "updatePayloadTime(%s): %s, %s", mTimeOffset2Payload, paylodTime, crtTime)
    }

    private var mLstOfferObsDataTime = -1L
    private var mLstObsDataPlTime = -1L
    private val mOfferObsDataSbRaw = StringBuilder()

    fun offerObsData(data: ByteArray) {
        /* if (!timeOffset2PayloadValid()) {
            Log.e(TAG, "offerObsData error, time offset to payload invalid: %s", mTimeOffset2Payload)
            return
        } */

        val crtTime = System.currentTimeMillis()
        val duration = crtTime - mLstOfferObsDataTime
        mLstOfferObsDataTime = crtTime


        val buffer = ByteBuffer.wrap(data)
        buffer.order(ByteOrder.LITTLE_ENDIAN)

        val timePl = buffer.getLong()
        val timeApp = timePl + mTimeOffset2Payload
        val count = buffer.get()

        val duratoinPl = timePl - mLstObsDataPlTime
        mLstObsDataPlTime = timePl

        if (true) {
            mOfferObsDataSbRaw.setLength(0)

            for (i in 0 until count.toInt()) {
                mOfferObsDataSbRaw.append(buffer.getShort().toDouble() / OBS_DATA_DECIMAL_PRECISION_V)
                mOfferObsDataSbRaw.append(",")
            }

            mOfferObsDataSbRaw.append("timePl: ")
            mOfferObsDataSbRaw.append(/* DateOrTimeFormatUtil.getTimesTmp(timePl) */ timePl)
            mOfferObsDataSbRaw.append(",count: ")
            mOfferObsDataSbRaw.append(count)
            Log.i(TAG, "offer obs data, raw(%s, %s): %s", duration, duratoinPl, mOfferObsDataSbRaw.toString())
        }

        buffer.position(OBS_DATA_HEAD_LENGTH)

        var recentXyData: UavXyData? = null
        var recentZData: UavZData? = null
        var thenXyData: UavXyData? = null
        var thenZData: UavZData? = null
        synchronized(mPosRwLock) {
            recentXyData = mXyQueue.peekLast()?.copy()
            recentZData = mZQueue.peekLast()?.copy()
            thenXyData = getXyDataByTime(timeApp)?.copy()
            thenZData = getZDataByTime(timeApp)?.copy()
        }
        if (recentXyData == null || recentZData == null) {
            Log.e(TAG, "offer obs data error, get recent pos data, empty")
            return
        }
        if (thenXyData == null || thenZData == null) {
            Log.e(TAG, "offer obs data error, get pos data by time empty, time(pl: %s): %s", timePl, timeApp)
            return
        }

        val recentUavLat = recentXyData!!.getLat()
        val recentUavLng = recentXyData!!.getLng()
        val recentUavAlt = recentZData!!.getAlt()

        val offsetHFromThenTillNow = 0.0
                //GpsUtils.distance(recentUavLat, recentUavLng, thenXyData!!.getLat(), thenXyData!!.getLng())
        val offsetVFromThenTillNow = //0.0
            recentUavAlt - thenZData!!.getAlt()

        synchronized(mObsDataRwLock) {
            mObsDataAdjustedQueue.forEach { it.reset() }
            mObsDataRawQueue.forEach { it.reset() }

            for (i in 0 until count.toInt()) {
                val thenOffsetVDis2Uav = buffer.getShort().toDouble() / OBS_DATA_DECIMAL_PRECISION_V
                if (!ObsData.offsetValid(thenOffsetVDis2Uav)) {
                    continue
                }

                val thenOffsetHDis2Uav = (i.toDouble() + 1.0) * 2.0 / OBS_DATA_DECIMAL_PRECISION_H + OBS_DATA_START_OFFSET_H
                val nowOffsetHDis2Uav = thenOffsetHDis2Uav - offsetHFromThenTillNow
                val nowOffsetVDis2Uav = thenOffsetVDis2Uav - offsetVFromThenTillNow

                mObsDataAdjustedQueue[i].update(nowOffsetHDis2Uav, nowOffsetVDis2Uav)
                mObsDataRawQueue[i].update(thenOffsetHDis2Uav, thenOffsetVDis2Uav)
            }

            Log.i(TAG, "offer obs data, after(offset: %s(h), %s(v)), %s",
                    offsetHFromThenTillNow, offsetVFromThenTillNow, mObsDataAdjustedQueue.map { it.getSimpleDes() }.joinToString(", "))

            //mObsDataCallback?.onObsDataChanged(mObsDataRawQueue, mRemovedIndexSet, mObsDataAdjustedQueue)
        }
        // Log.i(TAG, "offer obs data, pro duration: " + (System.currentTimeMillis() - crtTime))

        /* try {
            Thread.sleep(1_000)
        } catch (e: Exception) {} */
    }

    // 0: 是否使用pl速度
    // 1: x speed
    // 2: z speed
    // 3: x speed smooth enabled: 0: enable, 1: disable
    // 4: z speed smooth enabled: 0: enable, 1: disable
    private val mSuggestedControlSpeed = DoubleArray(5) { 0.0 }

    private var mSpeedSmoother: SpeedSmoother? = null

    fun setSpeedSmoother(speedSmoother: SpeedSmoother) {
        mSpeedSmoother = speedSmoother
    }

    private val mStartPos = DoubleArray(3)
    private var mStartTime = -1L
    private val mTargetPos = DoubleArray(3)
    private val mPosInRecordTarget = DoubleArray(3)

    fun setStartPos(lat: Double, lng: Double, alt: Double) {
        mStartPos[0] = lat
        mStartPos[1] = lng
        mStartPos[2] = alt
        mStartTime = System.currentTimeMillis()
        mConsecutiveTimeoutCount = 0
        mTimeoutToastShown = false
        mHasReceivedObsData = false
        Log.i(TAG, "pl xz ctl: set start pos: [%.6f, %.6f, %.6f]", mStartPos[0], mStartPos[1], mStartPos[2])

        resetTargetPos()
    }

    private fun resetStartPos() {
        mStartPos.fill(181.0)
        mConsecutiveTimeoutCount = 0
        mTimeoutToastShown = false
        mHasReceivedObsData = false
        mPosInRecordTarget.fill(181.0)
        Log.i(TAG, "pl xz ctl: reset start pos")
    }

    fun setTargetPos(targetLat: Double, targetLng: Double, targetRelAlt: Double,
                     recentLat: Double, recentLng: Double, recentRelAlt: Double) {
        mTargetPos[0] = targetLat
        mTargetPos[1] = targetLng
        mTargetPos[2] = targetRelAlt
        
        mPosInRecordTarget[0] = recentLat
        mPosInRecordTarget[1] = recentLng
        mPosInRecordTarget[2] = recentRelAlt
        Log.i(TAG, "pl xz ctl: set target pos: [%.6f, %.6f, %.6f]", mTargetPos[0], mTargetPos[1], mTargetPos[2])
    }

    private fun resetTargetPos() {
        mTargetPos.fill(181.0)
        mPosInRecordTarget.fill(181.0)
        Log.i(TAG, "pl xz ctl: reset target pos")
    }

    private var mConsecutiveTimeoutCount = 0
    private var mTimeoutToastShown = false
    private var mHasReceivedObsData = false

    /**
     * 获取建议的控制速度（贴合上包络线）
     * 纵向速度严格遵循固定加减速度区间，风险应对通过前向速度调节
     */
    fun getPlXZControlSpeed1(): DoubleArray {
        // ---------- 1. 参数校验 ----------
        if (mSpeedSmoother == null) {
            throw RuntimeException("flyControlParam not init")
        }
        val param = mSpeedSmoother!!.flyControlParam
        val maxVx = param.maxSpeedX
        val maxVz = param.maxSpeedZ
        val aX = param.maxAccelerationX      // 水平加速度
        val decX = param.maxDecelerationX    // 水平减速度
        val aZ = param.maxAccelerationZ      // 垂直加速度
        val reactionTime = param.reactionTimeH

        // 当前速度（从平滑器获取）
        val currentVx = mSpeedSmoother!!.lstVx()
        val currentVz = mSpeedSmoother!!.lstVz()

        // ---------- 2. 数据时效检查 ----------
        val currentTime = System.currentTimeMillis()
        if (currentTime - mLstOfferObsDataTime > 500L) {
            mObsDataCallback?.onObsControlPointChanged(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN)

            mConsecutiveTimeoutCount++
            if (mConsecutiveTimeoutCount > 2 && !mTimeoutToastShown && mHasReceivedObsData) {
                mTimeoutToastShown = true
                ToastUtils.setResultToToast("避障数据连续超时，请注意安全")
            }
            return onObsDataTimeout(currentVx, currentVz)
        }
        mConsecutiveTimeoutCount = 0
        mTimeoutToastShown = false
        mHasReceivedObsData = true

        // ---------- 3. 提取有效包络线点（斜率异常点剔除） ----------
        val lookaheadObs = LOOKHEAD_OBS
        val lookaheadDaoxian = MAX_LOOKAHEAD_DAOXIAN

        val validPoints = mutableMapOf<Double, Double>()
        val filterInvalidPoint = false
        mRemovedIndexSet.clear()
        var lastH: Double? = null
        var lastV: Double? = null
        synchronized(mObsDataRwLock) {
            for (i in 0 until mObsDataAdjustedQueue.size) {
                val obs = mObsDataAdjustedQueue[i]
                if (obs.valid() && obs.getHOffset() >= 1.0 && obs.getHOffset() <= lookaheadObs) {
                    val h = obs.getHOffset()
                    val v = obs.getVOffset()
                    if (filterInvalidPoint) {
                        if (lastH != null && lastV != null) {
                            val dh = h - lastH!!
                            val dv = v - lastV!!
                            if (dh > 0 && abs(dv / dh) > MAX_VH_RATIO) {
                                Log.w(TAG, "pl xz ctl: skip outlier, h=%.1f,v=%.2f,slope=%.1f",
                                    h, v, dv / dh)
                                mRemovedIndexSet.add(i)
                                continue
                            }
                        }
                    }
                    validPoints[h] = v
                    lastH = h
                    lastV = v
                }
            }

            if (filterInvalidPoint) {
                // 后处理：第一个点与第二个点斜率异常则剔除首点
                val sortedKeys = validPoints.keys.sorted()
                if (sortedKeys.size >= 2) {
                    val k0 = sortedKeys[0]
                    val k1 = sortedKeys[1]
                    val dh = k1 - k0
                    val dv = validPoints[k1]!! - validPoints[k0]!!
                    if (dh > 0 && abs(dv / dh) > MAX_VH_RATIO) {
                        Log.w(TAG, "pl xz ctl: remove leading outlier, h=%.1f,v=%.2f,slope=%.1f",
                            k0, validPoints[k0]!!, dv / dh)
                        validPoints.remove(k0)
                        mRemovedIndexSet.add(0)
                    }
                }
            }

            mObsDataCallback?.onObsDataChanged(mObsDataRawQueue, mObsDataAdjustedQueue, mRemovedIndexSet)
        }

        // 没有有效的包络线数据
        if (validPoints.isEmpty()) {
            mObsDataCallback?.onObsControlPointChanged(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN)
            return onObsDataInvalid(currentVx, currentVz)
        }

        // ---------- 最小欧氏距离安全检查 ----------
        val minDistSq = SAFE_MIN_EUCLIDEAN_DIST * SAFE_MIN_EUCLIDEAN_DIST
        var dangerousOffsetV = -Double.MAX_VALUE
        var dangerousOffsetH = -Double.MAX_VALUE
        for ((h, v) in validPoints) {
            if (h > 1.0 && h * h + v * v < minDistSq) {
                dangerousOffsetH = h
                dangerousOffsetV = v
                break   // 找到一个就立即退出
            }
        }
        if (dangerousOffsetH > -Double.MAX_VALUE) {
            Log.w(TAG, "pl xz ctl: emergency brake by minDist: dangerousOffsetH=%.2f, dangerousOffsetV=%.2f", dangerousOffsetH, dangerousOffsetV)
            mObsDataCallback?.onObsControlPointChanged(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN)
            return onEmergencyBrake(currentVz)
        }

        // ---------- 5. 提取前向段，再从近场往后扫描远场最高点 ----------
        val hDaoxianMax: Double
        val vDaoxianMax: Double
        var segLastH: Double? = null
        val segmentSlopeOut = doubleArrayOf(0.0)
        val segmentPoints = extractForwardSegment(validPoints, segmentSlopeOut)
        if (segmentPoints.isNotEmpty()) {
            // 提取出有效导线，用于和远场的信息进行对比，取高处的点而不是低处的点（危险）
            segLastH = segmentPoints.keys.lastOrNull { it <= lookaheadDaoxian }
        }
        if (segLastH == null) {
            hDaoxianMax = -Double.MAX_VALUE
            // 在没有导线数据的情况下，根据远场的点，只允许上升
            vDaoxianMax = 0.0
        } else {
            hDaoxianMax = segLastH
            vDaoxianMax = segmentPoints[segLastH]!!
        }

        // ---------- 6. 动态安全间隙（基于近场坡度，与目标点选择无关） ----------
        // 支持坡度[-39.0, 90.0]
        val segmentSlope = (if (abs(segmentSlopeOut[0]) < 91.0) segmentSlopeOut[0] else 0.0)
            .coerceAtLeast(-39.0)
        val cosSegmentSlope = Math.cos(Math.toRadians(segmentSlope))
        val gap = 2.5 / cosSegmentSlope

        // 从高到低扫描远场，取第一个与目标点（含gap）连线通视的最高点
        var hObsMax = -Double.MAX_VALUE
        var vObsMax = -Double.MAX_VALUE
        val farPoints = validPoints.filter { (h, _) -> h > hDaoxianMax && h <= lookaheadObs }
        val sortedFar = farPoints.entries.sortedWith(compareBy({ -it.value }, { it.key }))
        for ((hT, vT) in sortedFar) {
            val targetV = vT + gap
            val len = sqrt(hT * hT + targetV * targetV)
            var blocked = false
            for ((hI, vI) in validPoints) {
                if (hI <= hDaoxianMax || hI >= hT) continue
                // 中间点到目标连线的垂线距离: (targetV*hI - hT*vI) / len >= CLEARANCE
                val dist = (targetV * hI - hT * vI) / len
                if (dist < LINE_OF_SIGHT_CLEARANCE) {
                    blocked = true
                    break
                }
            }
            if (!blocked) {
                hObsMax = hT
                vObsMax = vT
                break
            }
        }

        val hMax: Double
        val vMax: Double
        // 远场有通视的最高点，且高度 > 近场点则取远场，否则取近场
        if (hObsMax > -Double.MAX_VALUE && vObsMax > vDaoxianMax) {
            hMax = hObsMax
            vMax = vObsMax

            Log.i(TAG, "pl xz ctl(obs los): hMax=%.2f, vMax=%.2f", hMax, vMax)
        } else if (hDaoxianMax > -Double.MAX_VALUE) {
            hMax = hDaoxianMax
            vMax = vDaoxianMax

            Log.i(TAG, "pl xz ctl(daoxian): hMax=%.2f, vMax=%.2f", hMax, vMax)
        } else {
            mObsDataCallback?.onObsControlPointChanged(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN)
            return onObsDataInvalid(currentVx, currentVz)
        }

        // 计算斜率（从起始点到hMax点）
        val targetHeight = vMax + gap

        val offsetDisFromStart2Dmax = hMax
        val offsetAltFromStart2Dmax = targetHeight
        val slopeFromStart2Dmax = Math.toDegrees(Math.atan2(offsetAltFromStart2Dmax, offsetDisFromStart2Dmax))
        val slopFromStart2DmaxRad = Math.toRadians(slopeFromStart2Dmax)

        val recentPos = getRecentPos()
        if (recentPos != null) {
            val recentLat = recentPos[0]
            val recentLng = recentPos[1]
            val recentRelAlt = recentPos[2]
            
            val targetPos = getTargetPoint(recentLat, recentLng, offsetDisFromStart2Dmax, AiriaDroneStatus.getDroneStatus().aircraftYaw)
            setTargetPos(targetPos.latitude, targetPos.longitude, recentRelAlt + targetHeight,
                recentLat, recentLng, recentRelAlt)   
        }

        val maxSpeedAllRatio = getMaxSpeedAllRatio()
        val maxSpeedAllIgnoreRatio = getMaxSpeedAllBySlope(slopeFromStart2Dmax, maxVx)
        val maxSpeedAll = maxSpeedAllIgnoreRatio * maxSpeedAllRatio

        Log.i(TAG, "pl xz ctl: slope: %.2f, maxSpeedAll: %s(%.2f*%.2f), offsetDis: %.2f, offsetAlt: %.2f, gap: %.2f(%.2f)",
            slopeFromStart2Dmax, maxSpeedAll, maxSpeedAllIgnoreRatio, maxSpeedAllRatio, offsetDisFromStart2Dmax, offsetAltFromStart2Dmax, gap, segmentSlope)

        mObsDataCallback?.onObsControlPointChanged(hDaoxianMax, vDaoxianMax, hObsMax, vObsMax, slopeFromStart2Dmax)

        val desiredVx: Double
        val desiredVz: Double

        val preferVx = maxSpeedAll * Math.cos(slopFromStart2DmaxRad)
        val preferVz = maxSpeedAll * Math.sin(slopFromStart2DmaxRad)

        // 根据刹停速度限定最大vx
        val safeVx = FlyControlUtil.computeSafeVxByBraking(hMax, decX, reactionTime)
        if (safeVx < preferVx) {
            desiredVx = safeVx
            desiredVz = safeVx * preferVz / preferVx

            Log.i(TAG, "pl xz ctl: x speed limit by safeVx: %.2f", safeVx)
        } else {
            desiredVx = preferVx
            desiredVz = preferVz
        }


        // 计算斜率（近场包络线坡度）
        /*val maxSpeedAll = maxVx
        val slopeFromCrt2Dmax = calcLocalSlope(validPoints, lookaheadObs)
        val slopeFromCrt2MaxRad = Math.toRadians(slopeFromCrt2Dmax)
        val desiredVx = maxSpeedAll * Math.cos(slopeFromCrt2MaxRad)
        val desiredVz = maxSpeedAll * Math.sin(slopeFromCrt2MaxRad)*/

        // ---------- 仅上升检查（前方近距离高障碍，如高墙） ----------
        // 取近场且高度接近/高于无人机(v > -0.5)的最近点 hOffset 作为前方距离判据
        var forwardMinH = Double.MAX_VALUE
        for ((h, v) in validPoints) {
            if (v > -0.5 && h < forwardMinH) {
                forwardMinH = h
            }
        }
        if (forwardMinH < ASCEND_ONLY_H_THRESHOLD) {
            // Vz 走平滑，按计算出的 desiredVz 上升
            val newVz = mSpeedSmoother!!.smoothAndPeekVz(desiredVz)

            // Vx 分两档：[1.5, 2.0) 走平滑减速到 0；<1.5 立即停
            val xSpeedSmooth: Boolean
            val outVx: Double
            if (forwardMinH < ASCEND_ONLY_H_HARD_STOP) {
                outVx = 0.0
                xSpeedSmooth = false
                Log.w(TAG, "pl xz ctl: ascend only(hard stop), forwardMinH=%.2f, vz=%.2f(%.2f)",
                    forwardMinH, newVz, desiredVz)
            } else {
                outVx = mSpeedSmoother!!.smoothAndPeekVx(0.0)
                xSpeedSmooth = true
                Log.w(TAG, "pl xz ctl: ascend only(smooth), forwardMinH=%.2f, vx=%.2f, vz=%.2f(%.2f)",
                    forwardMinH, outVx, newVz, desiredVz)
            }

            mObsDataCallback?.onObsControlPointChanged(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN)

            mSuggestedControlSpeed[0] = 1.0
            mSuggestedControlSpeed[1] = outVx
            mSuggestedControlSpeed[2] = desiredVz
            mSuggestedControlSpeed[3] = if (xSpeedSmooth) 0.0 else 1.0
            mSuggestedControlSpeed[4] = 0.0
            return mSuggestedControlSpeed
        }

        // 紧急情况刹停(忽略匀减速)
        val emergency = vMax > -0.5 && hMax < 1.0
        if (emergency) {
            return onEmergencyBrake(currentVz)
        } else {
            val newVz = mSpeedSmoother!!.smoothAndPeekVz(desiredVz)
            val newVx = mSpeedSmoother!!.smoothAndPeekVx(desiredVx)

            Log.i(TAG, "pl xz ctl: newVx: %.2f(%.2f), newVz: %.2f(%.2f)",
                newVx, desiredVx, newVz, desiredVz)

            // ---------- 9. 更新状态并输出 ----------
            //mForwardDisCallback?.onForwardDisChange(dMax)

            mSuggestedControlSpeed[0] = 1.0
            mSuggestedControlSpeed[1] = desiredVx
            mSuggestedControlSpeed[2] = desiredVz
            mSuggestedControlSpeed[3] = 0.0
            mSuggestedControlSpeed[4] = 0.0
            return mSuggestedControlSpeed
        }
    }

    private fun getMaxSpeedAllRatio(): Double {
        val crtTime = System.currentTimeMillis()
        val ratio = min(max(crtTime - mStartTime, 0L).toDouble() / SPEED_ALL_INCREMENT_DURATION.toDouble(), 1.0)
        val maxSpeedAllRatio = SPEED_ALL_INIT_RATIO + (1.0 - SPEED_ALL_INIT_RATIO) * ratio
        return maxSpeedAllRatio
    }

    private fun getMaxSpeedAllBySlope(slope: Double, maxVx: Double): Double {
        if (slope >= 0) return maxVx
        val ratio = abs(slope).coerceAtMost(abs(MAX_DOWNHILL_ANGLE)) / abs(MAX_DOWNHILL_ANGLE)
        return maxVx - (maxVx - SPEED_All_MIN) * ratio
    }

    private fun getTargetPoint(startLat: Double, startLon: Double, diffDistance: Double, angleInDegree: Double): LocationCoordinate2D {
        val targetGeodetic2DPoint = Geodetic2DArc(
            Geodetic2DPoint(Longitude(startLon, Angle.DEGREES), Latitude(startLat, Angle.DEGREES)),
            diffDistance, Angle(angleInDegree, Angle.DEGREES)
        ).point2
        return LocationCoordinate2D(
            targetGeodetic2DPoint.latitudeAsDegrees,
            targetGeodetic2DPoint.longitudeAsDegrees
        )
    }

    private fun onEmergencyBrake(currentVz: Double): DoubleArray {
        val desiredVx = 0.0
        val desiredVz = 0.0
        val newVx = desiredVx
        val newVz: Double
        val zSpeedSmooth: Boolean
        if (currentVz < 0.0) {
            newVz = desiredVz
            zSpeedSmooth = false
            // todo speedSmoother reset
        } else {
            newVz = mSpeedSmoother!!.smoothAndPeekVz(desiredVz)
            zSpeedSmooth = true
        }
        mSuggestedControlSpeed[0] = 1.0
        mSuggestedControlSpeed[1] = desiredVx
        mSuggestedControlSpeed[2] = desiredVz
        mSuggestedControlSpeed[3] = 1.0
        mSuggestedControlSpeed[4] = if (zSpeedSmooth) 0.0 else 1.0
        Log.i(TAG, "pl xz ctl: x speed emergency brake")

        return mSuggestedControlSpeed
    }

    private fun onObsDataTimeout(currentVx: Double, currentVz: Double): DoubleArray {
        var result = continueMove2Target()
        if (result == null) {
            result = brakeWithSlope(currentVx, currentVz)
        }
        Log.i(TAG, "pl xz ctl: obs data timeout, newVx: %.2f(0.0), newVz: %.2f", result[0], result[1])
        return result
    }

    private fun onObsDataInvalid(currentVx: Double, currentVz: Double): DoubleArray {
        var result = continueMove2Target()
        if (result == null) {
            result = brakeWithSlope(currentVx, currentVz)
            Log.i(TAG, "pl xz ctl: no valid obs points, newVx: %.2f(0.0), newVz: %.2f", result[0], result[1])
        }
        return result
    }

    private fun continueMove2Target(): DoubleArray? {
        val targetLat = mTargetPos[0]
        val targetLng = mTargetPos[1]
        val targetRelAlt = mTargetPos[2]

        val targetPosValid = (Math.abs(targetLat) < 181.0 && Math.abs(targetLng) < 181.0)
        if (targetPosValid) {
            val recentPos = getRecentPos()
            if (recentPos != null) {
                val recentLat = recentPos[0]
                val recentLng = recentPos[1]
                val recentRelAlt = recentPos[2]

                val offsetH2Target = GpsUtils.distance(recentLat, recentLng, targetLat, targetLng)
                val offsetV2Target = targetRelAlt - recentRelAlt
                val offsetH2RecordPos = GpsUtils.distance(recentLat, recentLng, mPosInRecordTarget[0], mPosInRecordTarget[1])
                val OffsetHFromRecord2Target = GpsUtils.distance(mPosInRecordTarget[0], mPosInRecordTarget[1], targetLat, targetLng)
                val mayPassedTarget = offsetH2RecordPos > OffsetHFromRecord2Target - 0.2
                val canContinueMove2Target = !mayPassedTarget && offsetH2Target > 0.5
                if (canContinueMove2Target) {
                    val slopeRad = Math.atan2(offsetV2Target, offsetH2Target)

                    val maxSpeedAll = 1.0
                    val maxDownSpeedZ = -0.5  // 最大下降速度
                    val desiredVx = maxSpeedAll * Math.cos(slopeRad)
                    val desiredVz = maxSpeedAll * Math.sin(slopeRad)
                    // 只限制下降速度，上升不限制
                    val scale = if (desiredVz < maxDownSpeedZ) maxDownSpeedZ / desiredVz else 1.0
                    val finalVx = desiredVx * scale
                    val finalVz = desiredVz * scale

                    val newVx = mSpeedSmoother!!.smoothAndPeekVx(finalVx)
                    val newVz = mSpeedSmoother!!.smoothAndPeekVz(finalVz)

                    mSuggestedControlSpeed[0] = 1.0
                    mSuggestedControlSpeed[1] = finalVx
                    mSuggestedControlSpeed[2] = finalVz
                    mSuggestedControlSpeed[3] = 0.0
                    mSuggestedControlSpeed[4] = 0.0

                    Log.i(TAG, "pl xz ctl: no valid obs points, continue move 2 target, newVx: %.2f(%.2f), newVz: %.2f(%.2f)",
                        newVx, finalVx, newVz, finalVz)

                    return mSuggestedControlSpeed
                }
            }
        }

        return null
    }

    private fun getRecentPos(): DoubleArray? {
        var recentXyData: UavXyData? = null
        var recentZData: UavZData? = null

        synchronized(mPosRwLock) {
            recentXyData = mXyQueue.peekLast()?.copy()
            recentZData = mZQueue.peekLast()?.copy()
        }

        val recentPosValid = (recentXyData != null && recentZData != null)
        if (recentPosValid) {
            val recentLat = recentXyData!!.getLat()
            val recentLng = recentXyData!!.getLng()
            val recentRelAlt = recentZData!!.getAlt()

            return doubleArrayOf(recentLat, recentLng, recentRelAlt)
        }

        return null
    }

    private fun extractForwardSegment(validPoints: Map<Double, Double>, slopeOut: DoubleArray): Map<Double, Double> {
        // 正常角度范围：[-90, 90]度
        val invalidSlope = 91.0
        if (validPoints.size < 2) {
            slopeOut[0] = invalidSlope
            return emptyMap()
        }
        val sorted = validPoints.entries.sortedBy { it.key }
        // 初始校验：0.1m内跳变>1.0m
        val initDh = sorted[1].key - sorted[0].key
        val initDv = sorted[1].value - sorted[0].value
        if (initDh < 0.2 && abs(initDv) > 1.0) {
            Log.w(TAG, "pl xz ctl: fg abort, init jump %.2f > 1.0", initDv)
            slopeOut[0] = invalidSlope
            return emptyMap()
        }
        var n = 2
        var sumH = sorted[0].key + sorted[1].key
        var sumV = sorted[0].value + sorted[1].value
        var sumHV = sorted[0].key * sorted[0].value + sorted[1].key * sorted[1].value
        var sumHH = sorted[0].key * sorted[0].key + sorted[1].key * sorted[1].key
        val result = mutableMapOf(sorted[0].key to sorted[0].value, sorted[1].key to sorted[1].value)
        var skipCount = 0
        var finalSlope: Double? = null
        for (i in 2 until sorted.size) {
            val h = sorted[i].key
            val v = sorted[i].value
            val denom = n * sumHH - sumH * sumH
            if (abs(denom) < 1e-10) break
            val slope = (n * sumHV - sumH * sumV) / denom
            finalSlope = slope
            val intercept = (sumV - slope * sumH) / n
            val res = abs(v - (slope * h + intercept))
            if (res < FG_VERTICAL_THRESHOLD) {
                result[h] = v
                sumH += h; sumV += v; sumHV += h * v; sumHH += h * h
                n++; skipCount = 0
            } else {
                skipCount++
                if (skipCount > FG_MAX_SKIP) {
                    Log.i(TAG, "pl xz ctl: fg cut at h=%.1f skip=%d seg=%dpts",
                        h, skipCount, result.size)
                    break
                }
            }
        }
        if (result.size < FG_MIN_POINTS) {
            Log.w(TAG, "pl xz ctl: fg abort, only %d pts", result.size)
            slopeOut[0] = invalidSlope
            return emptyMap()
        }
        if (finalSlope != null) {
            slopeOut[0] = Math.toDegrees(atan(finalSlope!!))
        } else {
            slopeOut[0] = invalidSlope
        }
        return result
    }

    /**
     * 端点法：取前视窗口内最近点和最远点计算包络线局部坡度
     * @param validPoints 有效包络线点 map<hOffset, vOffset>
     * @param lookahead 前视距离（米），建议用 LOOKAHEAD_DAOXIAN=3.0
     * @return 坡度（度），正=上坡，负=下坡
     */
    fun calcLocalSlope(validPoints: Map<Double, Double>, lookahead: Double): Double {
        // 排除无人机正下方盲区（h < 0.6m 不可靠）
        var hNear = Double.MAX_VALUE
        var vNear = 0.0
        var hFar = -Double.MAX_VALUE
        var vFar = 0.0
        var count = 0
        for ((h, v) in validPoints) {
            if (h < 0.6 || h > lookahead) continue
            if (h < hNear) {
                hNear = h
                vNear = v
            }
            if (h > hFar) {
                hFar = h
                vFar = v
            }
            count++
        }
        if (count < 2) return 0.0
        val deltaH = hFar - hNear
        if (deltaH < 0.01) return 0.0
        return Math.toDegrees(atan2(vFar - vNear, deltaH))
    }

    /**
     * 最小二乘法：对前视窗口内所有有效包络线点做线性回归
     * @param validPoints 有效包络线点 map<hOffset, vOffset>
     * @param lookahead 前视距离（米），建议用 LOOKAHEAD_DAOXIAN=3.0
     * @return 坡度（度），正=上坡，负=下坡
     */
    fun calcLocalSlopeLMS(validPoints: Map<Double, Double>, lookahead: Double): Double {
        var sumX = 0.0
        var sumY = 0.0
        var sumXY = 0.0
        var sumXX = 0.0
        var n = 0
        for ((h, v) in validPoints) {
            if (h < 0.6 || h > lookahead) continue
            sumX += h
            sumY += v
            sumXY += h * v
            sumXX += h * h
            n++
        }
        if (n < 2) return 0.0
        val denominator = n * sumXX - sumX * sumX
        if (abs(denominator) < 1e-10) return 0.0
        val slope = (n * sumXY - sumX * sumY) / denominator
        return Math.toDegrees(atan(slope))
    }

    // ---------- 辅助方法：线性插值获取指定水平距离的高度 ----------
    private fun getInterpolatedHeight(x: Double, points: Map<Double, Double>): Double {
        if (points.isEmpty()) return 0.0
        val keys = points.keys.sorted()
        if (x <= keys.first()) return points[keys.first()]!!
        if (x >= keys.last()) return points[keys.last()]!!
        val idx = keys.binarySearch(x).let { if (it < 0) -it - 2 else it }
        val x1 = keys[idx]
        val x2 = keys[idx + 1]
        val y1 = points[x1]!!
        val y2 = points[x2]!!
        return y1 + (y2 - y1) * (x - x1) / (x2 - x1)
    }

    private fun brakeWithSlope(currentVx: Double, currentVz: Double): DoubleArray {
        /*val slope = if (abs(currentVx) > 0.5) currentVz / abs(currentVx) else 0.0
        mSuggestedControlSpeed[0] = mSpeedSmoother!!.smoothAndUpdateVx(0.0)
        mSuggestedControlSpeed[1] = mSpeedSmoother!!.smoothAndUpdateVz(slope * abs(mSuggestedControlSpeed[0]))*/

        mSuggestedControlSpeed[0] = 0.0
        return mSuggestedControlSpeed
    }

    private val REACTION_TIME = 0.2
    private val F_ACCELERATION = 2.0

    private val V_ACCELERATION = 2.0

    private fun calFlyHTimeWhenKeepSpeed(
            forwardSpeedCrt: Double,
            forwardObsHOffset: Double
    ): Double {
        if (forwardSpeedCrt <= 0) {
            return Int.MAX_VALUE.toDouble()
        }

        val safetyMargin = safetyMargin(true)
        if (forwardObsHOffset < safetyMargin) {
            return 0.0
        }

        return (forwardObsHOffset - safetyMargin) / forwardSpeedCrt
    }

    /**
     * 计算从当前速度speedCrt，限时timeLimit，飞过距离obsOffset，能飞到的最大速度 考虑最大速度限制maxSpeed和加速度acceleration
     * @param speedCrt 当前速度 (m/s)
     * @param obsOffset 需要飞越的距离 (m)
     * @param timeLimit 时间限制 (s)
     * @param maxSpeed 最大速度 (m/s)
     * @param acceleration 加速度 (m/s^2)
     * @param reactionTime 系统反应时间 (s)
     * @return 能飞到的最大速度 (m/s)
     */
    private fun calMaxHSpeed(
            speedCrt: Double,
            obsOffset: Double,
            timeLimit: Double,
            maxSpeed: Double,
            acceleration: Double,
            reactionTime: Double
    ): Double {
        val safeObsOffset = obsOffset - safetyMargin(true)
        if (timeLimit <= 0 || safeObsOffset <= 0) return 0.0

        // 计算加速到最大速度所需的时间
        val timeToMaxSpeed = (maxSpeed - abs(speedCrt)) / acceleration

        // 计算加速到最大速度时飞行的距离
        val distanceToMaxSpeed =
                speedCrt * timeToMaxSpeed + 0.5 * acceleration * timeToMaxSpeed * timeToMaxSpeed

        // 计算剩余时间
        val remainingTime = timeLimit - timeToMaxSpeed - reactionTime
        if (remainingTime <= 0) {
            // 如果加速到最大速度前时间就到了，计算能达到的最大速度
            val t = maxOf(0.0, timeLimit - reactionTime)
            return if (t > 0) {
                (speedCrt + acceleration * t).coerceAtMost(maxSpeed)
            } else {
                speedCrt
            }
        }

        // 计算以最大速度飞行的距离
        val distanceAtMaxSpeed = maxSpeed * remainingTime

        // 如果总距离小于等于可飞行的距离，则可以加速到最大速度
        if (distanceToMaxSpeed + distanceAtMaxSpeed >= safeObsOffset) {
            return maxSpeed
        }

        // 否则，计算能达到的最大速度
        // 解方程: s = v0*t + 0.5*a*t^2 + v*(T-t) >= safeObsOffset
        // 其中 v = v0 + a*t
        // 解得: t = (sqrt(2*a*safeObsOffset + v0^2) - v0) / a
        val t =
                (sqrt(2 * acceleration * safeObsOffset + speedCrt * speedCrt) - speedCrt) /
                        acceleration
        return if (t <= timeLimit - reactionTime) {
            (speedCrt + acceleration * t).coerceAtMost(maxSpeed)
        } else {
            // 如果计算出的时间超过限制，则使用时间限制计算最大速度
            (speedCrt + acceleration * (timeLimit - reactionTime)).coerceAtMost(maxSpeed)
        }
    }

    /**
     * 计算从当前速度speedCrt，飞过距离obsOffset所需的时间 考虑最大速度限制maxSpeed和加速度acceleration
     * @param speedCrt 当前速度 (m/s)
     * @param obsOffset 需要飞越的距离 (m)
     * @param maxSpeed 最大速度 (m/s)
     * @param acceleration 加速度 (m/s^2)
     * @param reactionTime 系统反应时间 (s)
     * @return 所需时间 (s)
     */
    private fun calFlyHTime(
            speedCrt: Double,
            obsOffset: Double,
            maxSpeed: Double,
            acceleration: Double,
            reactionTime: Double = REACTION_TIME
    ): Double {
        val safetyMarginH = safetyMargin(true)
        if (obsOffset <= 0) return reactionTime
        if (obsOffset < safetyMarginH) return reactionTime

        val hDistance = obsOffset - safetyMarginH

        val speed = abs(speedCrt).coerceAtMost(maxSpeed)

        // 计算加速到最大速度所需的时间和距离
        val timeToMaxSpeed = (maxSpeed - speed) / acceleration
        val distanceToMaxSpeed =
                speed * timeToMaxSpeed + 0.5 * acceleration * timeToMaxSpeed * timeToMaxSpeed

        return if (distanceToMaxSpeed >= hDistance) {
            // 如果在加速到最大速度前就能飞越障碍物
            // 解方程: verticalObsDistance = v0 * t + 0.5 * a * t^2
            // 其中 v0 = speed, a = acceleration
            // 解这个二次方程求t
            val a = 0.5 * acceleration
            val b = speed
            val c = -hDistance

            val discriminant = b * b - 4 * a * c
            if (discriminant < 0) {
                // 无解，返回一个估计的时间
                hDistance / (speed + 0.5 * acceleration)
            } else {
                val t1 = (-b + sqrt(discriminant)) / (2 * a)
                val t2 = (-b - sqrt(discriminant)) / (2 * a)
                // 返回正的时间解
                if (t1 >= 0 && t2 >= 0) {
                            min(t1, t2)
                        } else {
                            max(t1, t2)
                        }
                        .coerceAtLeast(0.0) + reactionTime
            }
        } else {
            // 需要先加速到最大速度，然后以最大速度飞越剩余距离
            val remainingDistance = hDistance - distanceToMaxSpeed
            val timeAtMaxSpeed = remainingDistance / maxSpeed
            timeToMaxSpeed + timeAtMaxSpeed + reactionTime
        }
    }

    /** 计算飞越目标告诉所需要的时间 */
    private fun calFlyVTime(
            speedCrt: Double,
            obsOffset: Double,
            maxSpeed: Double,
            acceleration: Double,
            reactionTime: Double
    ): Double {
        if (obsOffset <= 0) return 0.0

        val safetyMarginV = safetyMargin(false)

        val vDistance = obsOffset + safetyMarginV

        val speed = abs(speedCrt).coerceAtMost(maxSpeed)

        // 计算加速到最大速度所需的时间和距离
        val timeToMaxSpeed = (maxSpeed - speed) / acceleration
        val distanceToMaxSpeed =
                speed * timeToMaxSpeed + 0.5 * acceleration * timeToMaxSpeed * timeToMaxSpeed

        return if (distanceToMaxSpeed >= vDistance) {
            // 如果在加速到最大速度前就能飞越障碍物
            // 解方程: verticalObsDistance = v0 * t + 0.5 * a * t^2
            // 其中 v0 = speed, a = acceleration
            // 解这个二次方程求t
            val a = 0.5 * acceleration
            val b = speed
            val c = -vDistance

            val discriminant = b * b - 4 * a * c
            if (discriminant < 0) {
                // 无解，返回一个估计的时间
                vDistance / (speed + 0.5 * acceleration)
            } else {
                val t1 = (-b + sqrt(discriminant)) / (2 * a)
                val t2 = (-b - sqrt(discriminant)) / (2 * a)
                // 返回正的时间解
                if (t1 >= 0 && t2 >= 0) {
                            min(t1, t2)
                        } else {
                            max(t1, t2)
                        }
                        .coerceAtLeast(0.0) + reactionTime
            }
        } else {
            // 需要先加速到最大速度，然后以最大速度飞越剩余距离
            val remainingDistance = vDistance - distanceToMaxSpeed
            val timeAtMaxSpeed = remainingDistance / maxSpeed
            timeToMaxSpeed + timeAtMaxSpeed + reactionTime
        }
    }

    /**
     * 计算飞越障碍物后的最终速度
     * @param speedCrt 当前速度
     * @param obsOffset 障碍物偏移量
     * @param maxSpeed 最大速度
     * @param acceleration 加速度
     * @return 飞越障碍物后的最终速度
     */
    private fun calFinalVSpeed(
            speedCrt: Double,
            obsOffset: Double,
            maxSpeed: Double,
            acceleration: Double
    ): Double {
        val safetyMarginV = safetyMargin(false)
        if (obsOffset <= 0) return speedCrt

        val vDistance = obsOffset + safetyMarginV
        val speed = abs(speedCrt).coerceAtMost(maxSpeed)

        // 计算加速到最大速度所需的时间和距离
        val timeToMaxSpeed = (maxSpeed - speed) / acceleration
        val distanceToMaxSpeed =
                speed * timeToMaxSpeed + 0.5 * acceleration * timeToMaxSpeed * timeToMaxSpeed

        return if (distanceToMaxSpeed >= vDistance) {
            // 在加速到最大速度前就能飞越障碍物
            // 使用公式 v^2 = u^2 + 2as
            sqrt(speed * speed + 2 * acceleration * vDistance).coerceAtMost(maxSpeed)
        } else {
            // 已经达到最大速度
            maxSpeed
        }
    }

    private fun getNextVTillZero(verticalSpeedCrt: Double): Double {
        if (verticalSpeedCrt > 0) {
            return (verticalSpeedCrt - V_ACCELERATION).coerceAtLeast(0.0)
        }
        return (verticalSpeedCrt + V_ACCELERATION).coerceAtMost(0.0)
    }

    private fun getNextV(verticalSpeedCrt: Double, accelerate: Boolean, limitAbs: Double): Double {
        if (accelerate) {
            return (verticalSpeedCrt + V_ACCELERATION).coerceAtMost(limitAbs)
        } else {
            return (verticalSpeedCrt - V_ACCELERATION).coerceAtLeast(-limitAbs)
        }
    }

    /** 根据前方障碍物距离计算最大安全速度 参考公式：v² = u² + 2a */
    private fun getSafeSpeedThatCanBrakeH(forwardObsDistance: Double): Double {
        if (forwardObsDistance <= 0) return 0.0

        // 1. 反应时间（秒）- 与getSafeBreakingDistance保持一致
        val reactionTime = REACTION_TIME // 300ms 系统反应时间

        // 2. 减速度 (m/s²) - 与getSafeBreakingDistance保持一致
        val deceleration = F_ACCELERATION

        // 3. 安全余量 (米) - 与getSafeBreakingDistance保持一致
        val safetyMarginH = safetyMargin(true)

        // 计算可用于反应和刹车的距离（总距离减去安全余量）
        val availableDistance = forwardObsDistance - safetyMarginH
        if (availableDistance <= 0) return 0.0

        // 根据公式：distance = v * reactionTime + (v²)/(2*deceleration)
        // 解这个二次方程：v² + (2*deceleration*reactionTime)*v - 2*deceleration*availableDistance = 0
        val a = 1.0
        val b = 2 * deceleration * reactionTime
        val c = -2 * deceleration * availableDistance

        // 计算判别式
        val discriminant = b * b - 4 * a * c
        if (discriminant < 0) return 0.0 // 无实数解，返回0

        // 计算正根
        val speed = (-b + sqrt(discriminant)) / (2 * a)

        // 返回非负速度
        return maxOf(0.0, speed)
    }

    /**
     * 计算从当前速度完全刹停所需的总时间
     * @param currentSpeed 当前速度 (m/s)
     * @param deceleration 减速度 (m/s²)
     * @param reactionTime 系统反应时间 (s)
     * @return 刹停所需的总时间 (s)
     */
    private fun calBrakingTimeFromNow(
            currentSpeed: Double,
            deceleration: Double = F_ACCELERATION,
            reactionTime: Double = REACTION_TIME
    ): Double {
        if (currentSpeed <= 0) return 0.0
        if (deceleration <= 0) return Double.POSITIVE_INFINITY

        val brakingTime = currentSpeed / deceleration
        return reactionTime + brakingTime
    }

    /** 获取当前速度(m/s) */
    private fun crtSpeed(): DoubleArray {
        val resArray = DoubleArray(2) { 0.0 }

        var hSpeedNow = 0.0
        var vSpeedNow = 0.0
        val velocity3D = FlightControllerKey.KeyAircraftVelocity.create().get()
        velocity3D?.let {
            hSpeedNow = sqrt(velocity3D.x * velocity3D.x + velocity3D.y * velocity3D.y)
            vSpeedNow = -velocity3D.z
        }
        resArray[0] = hSpeedNow
        resArray[1] = vSpeedNow
        return resArray
    }

    private fun safetyMargin(h: Boolean): Double {
        return (if (h) mSpeedSmoother!!.flyControlParam.safeMarginH
        else mSpeedSmoother!!.flyControlParam.safeMarginV)
    }

    /** 获取无人机大小(m) */
    private fun uavSize(h: Boolean): Double {
        return if (h) mSpeedSmoother!!.flyControlParam.uavSizeH
        else mSpeedSmoother!!.flyControlParam.uavSizeV
    }

    private var mXyUpdateTime = -1L
    private var mZUpdateTime = -1L

    private val mAltChangeCallback = object : AiriaDroneStatus.AltChangeCallback{
        override fun onRelAltChange(relAlt: Double) {
            val crtTime = System.currentTimeMillis()
            //Log.i(TAG, "[%s]on alt change: %s", crtTime - mZUpdateTime, relAlt)
            mZUpdateTime = crtTime

            relAlt?.let { mZQueue.offer(UavZData.build(it)) }
        }

        override fun onAbsAltChange(absAlt: Double) {}
    }

    private val mPosChangeCallback =
            object : RTKLocationInfoListener {
                override fun onUpdate(data: RTKLocationInfo?) {
                    val crtTime = System.currentTimeMillis()
                    //Log.i(TAG, "[%s]on location change: %s", crtTime - mXyUpdateTime, data)
                    mXyUpdateTime = crtTime

                    data?.rtkLocation?.mobileStationLocation?.let {
                        offerPosData(it.latitude, it.longitude)
                    }
                }
            }

    private fun getXyDataByTime(time: Long): UavXyData? {
        if (mXyQueue.isEmpty()) {
            Log.i(TAG, "getXyDataByTime error, empty: %s", time)
            return null
        }
        val oldestItem = mXyQueue.peek()
        val latestItem = mXyQueue.peekLast()
        val oldestTime = oldestItem.getTime()
        val latestTime = latestItem.getTime()
        if (time < oldestTime || time > latestTime) {
            if (time > latestTime) {
                return latestItem
            } else {
                val tempOffset = (latestTime - time)
                Log.i(
                        TAG,
                        "getXyDataByTime error, time out of range[%s, %s]: %s(%s)",
                        oldestTime,
                        latestTime,
                        time,
                        tempOffset
                )
                return oldestItem
            }
        }
        var left: UavXyData? = null
        var right: UavXyData? = null
        // 数据从旧到新遍历
        var tempLeft: UavXyData? = null
        for (item in mXyQueue) {
            val itemTime = item.getTime()
            if (itemTime == time) {
                left = item
                right = item
                break
            } else if (itemTime > time) {
                right = item
                left = tempLeft
                break
            }

            tempLeft = item
        }

        // 此时left和right必不为空
        val finalLeft = left!!
        val finalRight = right!!

        if (finalLeft.getTime() == time) {
            // Log.i(TAG, "getXyDataByTime, time: %s, res(left): %s", time, finalLeft)
            return finalLeft.copy()
        }

        // 对left和right进行插值
        val leftTime = finalLeft.getTime()
        val rightTime = finalRight.getTime()
        val leftRatio = (time - leftTime).toDouble() / (rightTime - leftTime)

        val targetLat = finalLeft.getLat() + (finalRight.getLat() - finalLeft.getLat()) * leftRatio
        val targetLng = finalLeft.getLng() + (finalRight.getLng() - finalLeft.getLng()) * leftRatio

        val targetPosData = UavXyData.build(time, targetLat, targetLng)
        // Log.i(TAG, "getXyDataByTime, time: %s, res(interpolated): %s", time, targetPosData)
        return targetPosData
    }

    private fun getZDataByTime(time: Long): UavZData? {
        if (mZQueue.isEmpty()) {
            Log.i(TAG, "get ZDataByTime error, empty: %s", time)
            return null
        }
        val oldestItem = mZQueue.peek()
        val latestItem = mZQueue.peekLast()
        val oldestTime = oldestItem.getTime()
        val latestTime = latestItem.getTime()
        if (time < oldestTime || time > latestTime) {
            if (time > latestTime) {
                return latestItem
            } else {
                val tempOffset = (latestTime - time)
                Log.i(
                    TAG,
                    "get ZDataByTime error, time out of range[%s, %s]: %s(%s)",
                    oldestTime,
                    latestTime,
                    time,
                    tempOffset
                )
                return oldestItem
            }
        }
        var left: UavZData? = null
        var right: UavZData? = null
        // 数据从旧到新遍历
        var tempLeft: UavZData? = null
        for (item in mZQueue) {
            val itemTime = item.getTime()
            if (itemTime == time) {
                left = item
                right = item
                break
            } else if (itemTime > time) {
                right = item
                left = tempLeft
                break
            }

            tempLeft = item
        }

        // 此时left和right必不为空
        val finalLeft = left!!
        val finalRight = right!!

        if (finalLeft.getTime() == time) {
            // Log.i(TAG, "getZDataByTime, time: %s, res(left): %s", time, finalLeft)
            return finalLeft.copy()
        }

        // 对left和right进行插值
        val leftTime = finalLeft.getTime()
        val rightTime = finalRight.getTime()
        val leftRatio = (time - leftTime).toDouble() / (rightTime - leftTime)

        val targetAlt = finalLeft.getAlt() + (finalRight.getAlt() - finalLeft.getAlt()) * leftRatio

        val targetZData = UavZData.build(time, targetAlt)
        // Log.i(TAG, "getZDataByTime, time: %s, res(interpolated): %s", time, targetZData)
        return targetZData
    }

    private fun offerPosData(lat: Double, lng: Double) {
        synchronized(mPosRwLock) {
            val posData = UavXyData.build(lat, lng)
            mXyQueue.offer(posData)

            // 移除过期的数据
            if (mXyQueue.peek().expired()) {
                mXyQueue.removeIf {
                    val expired = it.expired()
                    // Log.i(TAG, "offer pos data, remove expired: %s", it)
                    expired
                }
                // Log.i(TAG, "offer pos data, queue size: %s", mPosQueue.size)
            }
        }
    }

    private fun timeOffset2PayloadValid(): Boolean {
        return mTimeOffset2Payload < Long.MAX_VALUE
    }

    private var mForwardDisCallback: PlForwardDisCallback? = null

    fun registerForwardDisCallback(callback: PlForwardDisCallback, register: Boolean) {
        if (register) {
            mForwardDisCallback = callback
        } else {
            mForwardDisCallback = null
        }
    }

    interface PlForwardDisCallback {
        fun onForwardDisChange(dis: Double)
    }

    class ObsDataRel {
        private var time: Long = -1L
        private var data: ByteArray? = null

        companion object {
            fun build(time: Long, data: ByteArray): ObsDataRel {
                return ObsDataRel().apply {
                    this.time = time
                    this.data = data
                }
            }
        }

        fun getTime(): Long {
            return time
        }

        fun getData(): ByteArray? {
            return data
        }

        fun setTime(time: Long) {
            this.time = time
        }

        fun setData(data: ByteArray?) {
            this.data = data
        }
    }

    class UavZData : UavBaseData() {
        private var alt: Double = 0.0

        companion object {
            fun build(alt: Double): UavZData {
                return build(System.currentTimeMillis(), alt)
            }

            fun build(time: Long, alt: Double): UavZData {
                val item = UavZData()
                item.setTime(time)
                item.alt = alt
                return item
            }
        }

        fun copy(): UavZData {
            val item = UavZData()
            item.setTime(this.getTime())
            item.alt = this.alt
            return item
        }

        fun getAlt(): Double {
            return alt
        }

        fun setAlt(alt: Double) {
            this.alt = alt
        }

        override fun toString(): String {
            return "UavZData(time=${getTime()}, alt=$alt)"
        }
    }

    class UavXyData : UavBaseData() {
        private var lat: Double = 0.0
        private var lng: Double = 0.0

        companion object {
            fun build(lat: Double, lng: Double): UavXyData {
                return build(System.currentTimeMillis(), lat, lng)
            }

            fun build(time: Long, lat: Double, lng: Double): UavXyData {
                val item = UavXyData()
                item.setTime(time)
                item.lat = lat
                item.lng = lng
                return item
            }
        }

        fun copy(): UavXyData {
            val item = UavXyData()
            item.setTime(this.getTime())
            item.lat = this.lat
            item.lng = this.lng
            return item
        }

        fun getLat(): Double {
            return lat
        }

        fun getLng(): Double {
            return lng
        }

        fun setLat(lat: Double) {
            this.lat = lat
        }

        fun setLng(lng: Double) {
            this.lng = lng
        }

        override fun toString(): String {
            return "UavXyData(time=${getTime()}, lat=$lat, lng=$lng)"
        }
    }

    open class UavBaseData {
        private var time: Long = -1L

        fun expired(): Boolean {
            return System.currentTimeMillis() - time > PlObsDataManager.POS_SAVE_TIME_LIMIT
        }

        fun getTime(): Long {
            return time
        }

        fun setTime(time: Long) {
            this.time = time
        }
    }
}
