package com.fczw.aipatrol.wp

import android.os.Environment
import android.text.TextUtils
import com.airia.drone.core.AiriaCamera
import com.airia.drone.core.AiriaDroneController
import com.airia.drone.core.AiriaFlightController.disableVirtualStick
import com.airia.drone.data.AiriaDroneStatus
import com.fczw.aipatrol.autopilot.LineParamData
import com.fczw.aipatrol.autopilot.shudian.kuaixun.TongDaoRecordData
import com.fczw.aipatrol.data.LineTowerTaskData
import com.fczw.aipatrol.data.PointSimpleData
import com.fczw.aipatrol.data.TowerPointData
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.GsonUtil
import com.fczw.aipatrol.util.ToastUtils
import com.fczw.aipatrol.util.kmz.TowerKmzUtil
import com.fczw.aipatrol.util.kmz.TongDaoRecordTowerKmzUtil
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.value.flightcontroller.FCFlightMode
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.common.utils.GpsUtils
import dji.v5.manager.aircraft.waypoint3.WaylineExecutingInfoListener
import dji.v5.manager.aircraft.waypoint3.WaypointMissionExecuteStateListener
import dji.v5.manager.aircraft.waypoint3.WaypointMissionManager
import dji.v5.manager.aircraft.waypoint3.model.WaylineExecutingInfo
import dji.v5.manager.aircraft.waypoint3.model.WaypointMissionExecuteState
import java.io.File
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class FlyTask {

    private val TAG = "FlyTask"
    private var missionId: String = ""
    private var kmzPath: String? = null
    private var waypointMissionManager: WaypointMissionManager? = null
    private var isMissionStarting = AtomicBoolean(false)
    private var waypointMissionExecuteState: WaypointMissionExecuteState? = null
    private var flyErrorNotifier: FlyErrorNotifier? = null
    private val paused: Boolean
        get() {
            return waypointMissionExecuteState == WaypointMissionExecuteState.INTERRUPTED;
        }
    var wpExecutingInterruptResumeTime: Long = 0
    private val waylineExecutingInfoListener: WaylineExecutingInfoListener =
        object : WaylineExecutingInfoListener {
            override fun onWaylineExecutingInfoUpdate(excutingWaylineInfo: WaylineExecutingInfo?) {
                excutingWaylineInfo?.let {
                    Log.i(
                        TAG,
                        " WaylineExecutingInfoUpdate ${it.missionFileName}  ${it.waylineID} ${it.currentWaypointIndex}"
                    )
                }
            }

            override fun onWaylineExecutingInterruptReasonUpdate(error: IDJIError?) {
                Log.e(TAG, "onWaylineExecutingInterruptReasonUpdate $error")
                error?.let {
                    if (it.description() != null) {
                        ToastUtils.setResultToToast(it.description())
                    } else {
                        if ("USER_BREAK" == it.errorCode()) {
                            ToastUtils.setResultToToast("用户主动暂停")
                        } else {
                            ToastUtils.setResultToToast(it.errorCode())
                        }
                    }
                    if (it.errorCode() != "USER_BREAK") {
                        if (wpExecutingInterruptResumeTime == 0L || System.currentTimeMillis() - wpExecutingInterruptResumeTime > 3000) {
                            resumeMission()
                        } else {
                            Log.e(TAG, "Interrupt 太频繁")
                            val error =
                                if (it.description() != null) it.description() else it.errorCode() + " Interrupt 太频繁"
                            flyErrorNotifier?.onError(error)
                        }
                        wpExecutingInterruptResumeTime = System.currentTimeMillis()
                    }
                }
            }
        }

    private fun initWaypointOperator(fLyCallback: FLyCallback): Boolean {
        if (AiriaDroneController.isAircraftConnect()) {
            waypointMissionManager = WaypointMissionManager.getInstance()
            waypointMissionManager?.let {
                waypointMissionManager?.clearAllWaylineExecutingInfoListener()
                waypointMissionManager?.clearAllWaypointMissionExecuteStateListener()
                waypointMissionManager?.addWaylineExecutingInfoListener(waylineExecutingInfoListener)
                waypointMissionManager?.addWaypointMissionExecuteStateListener(
                    WaypointMissionExecuteStateListener {
                        it.let {
                            waypointMissionExecuteState = it
                            Log.i(TAG, " onMissionStateUpdate $it ")
                            when (it) {
                                WaypointMissionExecuteState.PREPARING -> {
                                    Log.i(TAG, "任务状态：开始准备中")
                                }

                                WaypointMissionExecuteState.ENTER_WAYLINE -> {
                                    Log.i(TAG, "任务状态：启动了")

                                }

                                WaypointMissionExecuteState.EXECUTING -> {
                                    Log.i(TAG, "任务状态：正式开始")

                                }

                                WaypointMissionExecuteState.FINISHED -> {
                                    Log.i(TAG, "任务状态：结束")
                                    fLyCallback.onFinish()
                                }

                                WaypointMissionExecuteState.INTERRUPTED -> {
                                    Log.i(TAG, "任务状态：暂停")
                                }

                                WaypointMissionExecuteState.RECOVERING -> {
                                    Log.i(TAG, "任务状态：恢复中")
                                }

                                WaypointMissionExecuteState.RETURN_TO_START_POINT -> {
                                    Log.i(TAG, "任务状态：返回起点中")
                                }

                                WaypointMissionExecuteState.READY -> {
                                    Log.i(TAG, "任务状态：待命")
                                }

                                WaypointMissionExecuteState.NOT_SUPPORTED -> {
                                    Log.i(TAG, "任务状态：不支持")
                                }

                                WaypointMissionExecuteState.DISCONNECTED -> {
                                    Log.i(TAG, "任务状态：飞机断连")
                                }

                                WaypointMissionExecuteState.UPLOADING -> {
                                    Log.i(TAG, "任务状态：任务上传中")
                                }

                                else -> {
                                    Log.i(TAG, "任务状态：未知")
                                }
                            }
                        }
                    })
            }
            if (waypointMissionManager != null) {
                return true
            }
        }
        return false
    }

    private val isPausingMission = AtomicBoolean(false)
    private var manualPause = false;
    fun pauseMission(manual: Boolean) {
        waypointMissionManager?.let {
            if (isPausingMission.compareAndSet(false, true)) {
                Log.i(TAG, " 发送航线任务暂停命令 $manual")
                it.pauseMission(object : CommonCallbacks.CompletionCallback {
                    override fun onSuccess() {
                        Log.i(TAG, " 航线任务暂停成功")
                        manualPause = manual;
                        if (AiriaDroneStatus.getDroneStatus().isRemoteChangedFromP) {
                            Log.i(TAG, "航线任务被暂停22");
                            stopMission()
                            AiriaDroneStatus.copyIsRemoteChangedFromP(false)
                        }
                        isPausingMission.set(false);
                    }

                    override fun onFailure(error: IDJIError) {
                        val errorDescription = "航线任务暂停失败，$error"
                        Log.e(TAG, errorDescription)
                        isPausingMission.set(false);
                    }
                })
            }
        }
    }

    private val isResumingMission = AtomicBoolean(false)
    fun resumeMission() {
        waypointMissionManager?.let {
            if (isResumingMission.compareAndSet(false, true)) {
                Log.i(TAG, " 发送航线任务继续命令")
                it.resumeMission(object : CommonCallbacks.CompletionCallback {
                    override fun onSuccess() {
                        manualPause = false
                        Log.i(TAG, " 航线任务继续成功")
                        isResumingMission.set(false)
                    }

                    override fun onFailure(error: IDJIError) {
                        val errorDescription = "航线任务继续失败，$error"
                        Log.e(TAG, errorDescription)
                        isResumingMission.set(false)
                    }
                })
            }
        }
    }

    fun stopMission() {
        if (TextUtils.isEmpty(missionId)) {
            Log.i(TAG, " 航线任务无法停止，missionId为空")
            return
        }
        waypointMissionManager?.stopMission(missionId, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, " 航线任务停止成功")
            }

            override fun onFailure(error: IDJIError) {
                val errorDescription = "航线任务停止失败，$error"
                Log.e(TAG, errorDescription)
            }
        })
    }

    val isInMission: Boolean
        get() {
            if (AiriaDroneController.isAircraftConnect()) {
                return when (AiriaDroneStatus.getDroneStatus().fcFlightMode) {
                    FCFlightMode.NAVI_GO, FCFlightMode.NAVI_GO_NEW -> {
                        true
                    }
                    //这里需要注意的是，v5机型暂停任务后，飞机完全可控，但是航线任务并未退出，可以resume
                    else -> paused
                }
            }
            return false
        }

    companion object {
        val instance = FlyTask()
    }

    /**
     * 注意，本方法必须在保证safeRelativeAlt确实安全才能使用，且无人机必须已经起飞在空中了
     */
    @Throws(InterruptedException::class)
    fun flyToPoint(
        targetLat: Double,
        targetLon: Double,
        targetRelativeAlt: Double,
        targetYaw: Double,
        targetGimbalPitch: Double,
        speedInMps: Double,
        flyTimeLimit: Int,
        safeRelativeAlt: Double,
        isHeadAlongWayLine: Boolean,
        isGimbalAlongWayLine: Boolean,
        flyErrorNotifier: FlyErrorNotifier?,
        isAddSafePoint: Boolean,
        isGimbalManual: Boolean,
        lineName: String
    ): String? {
        val missionCompletableFuture = CompletableFuture<String>()
        this.flyErrorNotifier = flyErrorNotifier
        val fLyCallback: FLyCallback = object : FLyCallback {
            override fun onFinish() {
                missionCompletableFuture.complete(null)
            }

            override fun onExecuteError(error: String?) {
                flyErrorNotifier?.onError(error)
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete("执行错误，被中断")
            }

            override fun onStartError(error: String?) {
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete(if (TextUtils.isEmpty(error)) "启动错误" else error)
            }
        }
        disableVirtualStick()
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e
        }

        if (!initWaypointOperator(fLyCallback)) {
            fLyCallback.onStartError("无法获取航点控制器")
            return "无法获取航点控制器";
        }
        val pointSimpleDataList = ArrayList<PointSimpleData>()
        Log.i(
            TAG,
            "flyToPoint aircraftYaw:${AiriaDroneStatus.getDroneStatus().aircraftYaw} ,targetYaw:$targetYaw"
        )
        pointSimpleDataList.add(
            PointSimpleData(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                safeRelativeAlt,
                AiriaDroneStatus.getDroneStatus().aircraftYaw,
                AiriaDroneStatus.getDroneStatus().gimbalPitch
            )
        )

        if (isAddSafePoint && safeRelativeAlt - targetRelativeAlt > 1) {
            val pointSimpleData = PointSimpleData(
                targetLat, targetLon, safeRelativeAlt, targetYaw, -90.0
            )
            pointSimpleData.useOriginalGimbalPitch = true
            pointSimpleDataList.add(
                pointSimpleData
            )
        }
        pointSimpleDataList.add(
            PointSimpleData(
                targetLat, targetLon, targetRelativeAlt, targetYaw, targetGimbalPitch
            )
        )

        /**
         * 增加航点间的机头转向配置
         */
        for (i in pointSimpleDataList.indices) {
            val pointData = pointSimpleDataList[i]
            if (i < pointSimpleDataList.size - 1) {
                val nextPointData = pointSimpleDataList[i + 1]
                pointData.isClockWise =
                    getTurnMode(pointData.head.toInt(), nextPointData.head.toInt())
            } else {
                pointData.isClockWise = true
            }

        }

        for (c in pointSimpleDataList.indices) {
            Log.i(
                TAG,
                "flyToPoint 调整后的航点信息,序号$c : " + GsonUtil.toPrettyFormat(
                    pointSimpleDataList[c]
                )
            )
        }

        missionId = UUID.randomUUID().toString().replace("-", "_")
        kmzPath = TowerKmzUtil.createKmz(
            Environment.getExternalStorageDirectory().absolutePath + "/fczw/kmz",
            lineName,
            pointSimpleDataList,
            true,
            missionId,
            safeRelativeAlt,
            speedInMps,
            isHeadAlongWayLine,
            isGimbalAlongWayLine,
            false,
            false,
            "noAction",
            isGimbalManual
        )

        if (kmzPath != null) {
            missionId = File(kmzPath).name.replace(".kmz", "")
            val completableFuture = CompletableFuture<String>()
            Log.i(TAG, "flyToPoint pushKMZFileToAircraft id = $missionId, kmzPath = $kmzPath ")
            waypointMissionManager?.pushKMZFileToAircraft(
                kmzPath,
                object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
                    override fun onProgressUpdate(progress: Double?) {
                        progress?.let {
                            val t = pointSimpleDataList.size
                            Log.i(
                                TAG,
                                "flyToPoint pushKMZFileToAircraft progress $progress total $t"
                            )
                        }
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.e(TAG, "flyToPoint pushKMZFileToAircraft error $error")
                        fLyCallback.onStartError("航迹上传失败，$error")
                        completableFuture.complete("航迹上传失败，$error")
                    }

                    override fun onSuccess() {
                        Log.i(TAG, "flyToPoint pushKMZFileToAircraft succeed ")
                        completableFuture.complete(null)

                    }
                })
            try {
                val error = completableFuture.get();
                if (null != error) {
                    fLyCallback.onStartError(error)
                    return error;
                } else {
                    try {
                        if (pointSimpleDataList.size > 3) {
                            Thread.sleep(5000)
                        } else {
                            Thread.sleep(2500)
                        }
                    } catch (e: Exception) {
                        throw e
                    }
                    isMissionStarting.set(true);
                    waypointMissionManager?.startMission(missionId,
                        object : CommonCallbacks.CompletionCallback {
                            override fun onFailure(error: IDJIError) {
                                val errorDescription = "无人机航线任务$missionId 启动失败，$error "
                                Log.e(TAG, errorDescription)
                                fLyCallback.onStartError(errorDescription)
                            }

                            override fun onSuccess() {
                                Log.i(TAG, " 无人机航线任务$missionId 启动成功")
                            }
                        })
                }
            } catch (e: Exception) {
                Log.printErrStackTrace(TAG, e, "任务等待被中断")
                throw InterruptedException(e.message)
            }
        } else {
            Log.e(TAG, "Kmz航迹生成失败 ")
            fLyCallback.onStartError("Kmz航迹生成失败")
        }
        try {
            val error = missionCompletableFuture.get(flyTimeLimit.toLong(), TimeUnit.SECONDS)
            if (error != null) {
                return error
            }
        } catch (e: Exception) {
            Log.e(TAG, "FLYTASK等待阶段被中断 $e ")
            fLyCallback.onExecuteError("FLYTASK等待阶段被中断")
            //存在无人机进入航点任务的状态空隙，加一个保险措施
            if (isMissionStarting.get() && !isInMission) {
                AiriaThreadPoolManager.execute(Runnable {
                    try {
                        Thread.sleep(2000)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    if (isInMission) {
                        stopMission()
                    }
                })
            }
            throw e;
        }
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e;
        }
        return null
    }


    /**
     * 注意，本方法必须在保证safeRelativeAlt确实安全才能使用，且无人机必须已经起飞在空中了
     */
    @Throws(InterruptedException::class)
    fun flyToMultiPoint(
        towerList: List<LineParamData.LineTowerData>,
        startIndex: Int,
        endIndex: Int,
        groundAlt: Double,
        targetYaw: Double,
        targetGimbalPitch: Double,
        speedInMps: Double,
        flyTimeLimit: Int,
        safeRelativeAlt: Double,
        isHeadAlongWayLine: Boolean,
        isGimbalAlongWayLine: Boolean,
        flyErrorNotifier: FlyErrorNotifier?,
        isGimbalManual: Boolean,
        dis2Top: Double,
        lineName: String
    ): String? {
        val missionCompletableFuture = CompletableFuture<String>()
        this.flyErrorNotifier = flyErrorNotifier
        val fLyCallback: FLyCallback = object : FLyCallback {
            override fun onFinish() {
                missionCompletableFuture.complete(null)
            }

            override fun onExecuteError(error: String?) {
                flyErrorNotifier?.onError(error)
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete("执行错误，被中断")
            }

            override fun onStartError(error: String?) {
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete(if (TextUtils.isEmpty(error)) "启动错误" else error)
            }
        }
        disableVirtualStick()
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e
        }

        if (!initWaypointOperator(fLyCallback)) {
            fLyCallback.onStartError("无法获取航点控制器")
            return "无法获取航点控制器";
        }
        val pointSimpleDataList = ArrayList<PointSimpleData>()
        Log.i(
            TAG,
            "flyToMultiPoint aircraftYaw:${AiriaDroneStatus.getDroneStatus().aircraftYaw} ,targetYaw:$targetYaw"
        )
        val firstTowerAlt = towerList[startIndex].towerAbsolutAlt.toDouble() - groundAlt + dis2Top
        if (GpsUtils.distance(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                towerList[startIndex].towerLat.toDouble(),
                towerList[startIndex].towerLon.toDouble()
            ) > 0.5 && abs(AiriaDroneStatus.getDroneStatus().relativeAlt - firstTowerAlt) > 0.5
        ) {
            val aircraftYaw = WayPointKit.getA(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                towerList[startIndex].towerLat.toDouble(),
                towerList[startIndex].towerLon.toDouble()
            )
            val antiYaw = if (aircraftYaw >= 0) aircraftYaw - 180 else aircraftYaw + 180
            if (AiriaDroneStatus.getDroneStatus().relativeAlt > firstTowerAlt) {
                val pointSimpleData = PointSimpleData(
                    towerList[startIndex].towerLat.toDouble(),
                    towerList[startIndex].towerLon.toDouble(),
                    AiriaDroneStatus.getDroneStatus().relativeAlt,
                    AiriaDroneStatus.getDroneStatus().aircraftYaw,
                    AiriaDroneStatus.getDroneStatus().gimbalPitch
                )
                val prePoint = WayPointKit.getP(
                    pointSimpleData,
                    null,
                    antiYaw,
                    targetGimbalPitch,
                    aircraftYaw,
                    1.0
                )
                prePoint.relativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt
                pointSimpleDataList.add(prePoint)
            } else {
                val pointSimpleData = PointSimpleData(
                    AiriaDroneStatus.getDroneStatus().latitude,
                    AiriaDroneStatus.getDroneStatus().longitude,
                    firstTowerAlt,
                    AiriaDroneStatus.getDroneStatus().aircraftYaw,
                    AiriaDroneStatus.getDroneStatus().gimbalPitch
                )
                val nextPoint = WayPointKit.getP(
                    pointSimpleData,
                    null,
                    aircraftYaw,
                    targetGimbalPitch,
                    aircraftYaw,
                    1.0
                )
                nextPoint.relativeAlt = firstTowerAlt
                pointSimpleDataList.add(nextPoint)
            }

        }
        if (endIndex > startIndex) {
            for (i in startIndex until endIndex + 1) {
                if (i < endIndex) {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            towerList[i].towerLat.toDouble(),
                            towerList[i].towerLon.toDouble(),
                            towerList[i].towerAbsolutAlt.toDouble() - groundAlt + dis2Top,
                            WayPointKit.getA(
                                towerList[i].towerLat.toDouble(),
                                towerList[i].towerLon.toDouble(),
                                towerList[i + 1].towerLat.toDouble(),
                                towerList[i + 1].towerLon.toDouble()
                            ),
                            -10.0
                        )
                    )
                } else {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            towerList[i].towerLat.toDouble(),
                            towerList[i].towerLon.toDouble(),
                            towerList[i].towerAbsolutAlt.toDouble() - groundAlt + dis2Top,
                            targetYaw,
                            targetGimbalPitch
                        )
                    )
                }
            }
        } else {
            for (i in startIndex downTo endIndex) {
                if (i > endIndex) {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            towerList[i].towerLat.toDouble(),
                            towerList[i].towerLon.toDouble(),
                            towerList[i].towerAbsolutAlt.toDouble() - groundAlt + dis2Top,
                            WayPointKit.getA(
                                towerList[i].towerLat.toDouble(),
                                towerList[i].towerLon.toDouble(),
                                towerList[i - 1].towerLat.toDouble(),
                                towerList[i - 1].towerLon.toDouble()
                            ),
                            -10.0
                        )
                    )
                } else {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            towerList[i].towerLat.toDouble(),
                            towerList[i].towerLon.toDouble(),
                            towerList[i].towerAbsolutAlt.toDouble() - groundAlt + dis2Top,
                            targetYaw,
                            targetGimbalPitch
                        )
                    )
                }
            }
        }

        if (pointSimpleDataList.size == 1) {
            Log.i(TAG, "flyToMultiPoint 航点数为1，增加过渡航点")
            val pointSimpleData = pointSimpleDataList[0]
            val aircraftYaw = WayPointKit.getA(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                pointSimpleData.lat,
                pointSimpleData.lon
            )
            val antiYaw = if (aircraftYaw >= 0) aircraftYaw - 180 else aircraftYaw + 180
            val prePoint = WayPointKit.getP(
                pointSimpleData,
                null,
                antiYaw,
                targetGimbalPitch,
                aircraftYaw,
                1.0
            )
            prePoint.relativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt
            pointSimpleDataList.clear()
            pointSimpleDataList.add(prePoint)
            pointSimpleDataList.add(pointSimpleData)
        }

        /**
         * 增加航点间的机头转向配置
         */
        for (i in pointSimpleDataList.indices) {
            val pointData = pointSimpleDataList[i]
            if (i < pointSimpleDataList.size - 1) {
                val nextPointData = pointSimpleDataList[i + 1]
                pointData.isClockWise =
                    getTurnMode(pointData.head.toInt(), nextPointData.head.toInt())
            } else {
                pointData.isClockWise = true
            }

        }

        for (c in pointSimpleDataList.indices) {
            Log.i(
                TAG,
                "flyToMultiPoint 调整后的航点信息,序号$c : " + GsonUtil.toPrettyFormat(
                    pointSimpleDataList[c]
                )
            )
        }

        missionId = UUID.randomUUID().toString().replace("-", "_")
        kmzPath = TowerKmzUtil.createKmz(
            Environment.getExternalStorageDirectory().absolutePath + "/fczw/kmz",
            lineName,
            pointSimpleDataList,
            true,
            missionId,
            safeRelativeAlt,
            speedInMps,
            isHeadAlongWayLine,
            isGimbalAlongWayLine,
            false,
            false,
            "noAction",
            isGimbalManual
        )

        if (kmzPath != null) {
            missionId = File(kmzPath).name.replace(".kmz", "")
            val completableFuture = CompletableFuture<String>()
            Log.i(TAG, "flyToMultiPoint pushKMZFileToAircraft id = $missionId, kmzPath = $kmzPath ")
            waypointMissionManager?.pushKMZFileToAircraft(
                kmzPath,
                object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
                    override fun onProgressUpdate(progress: Double?) {
                        progress?.let {
                            val t = pointSimpleDataList.size
                            Log.i(
                                TAG,
                                "flyToMultiPoint pushKMZFileToAircraft progress $progress total $t"
                            )
                        }
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.e(TAG, "flyToMultiPoint pushKMZFileToAircraft error $error")
                        fLyCallback.onStartError("航迹上传失败，$error")
                        completableFuture.complete("航迹上传失败，$error")
                    }

                    override fun onSuccess() {
                        Log.i(TAG, "flyToMultiPoint pushKMZFileToAircraft succeed ")
                        completableFuture.complete(null)

                    }
                })
            try {
                val error = completableFuture.get();
                if (null != error) {
                    fLyCallback.onStartError(error)
                    return error;
                } else {
                    try {
                        if (pointSimpleDataList.size > 3) {
                            Thread.sleep(5000)
                        } else {
                            Thread.sleep(2500)
                        }
                    } catch (e: Exception) {
                        throw e
                    }
                    isMissionStarting.set(true);
                    waypointMissionManager?.startMission(missionId,
                        object : CommonCallbacks.CompletionCallback {
                            override fun onFailure(error: IDJIError) {
                                val errorDescription = "无人机航线任务$missionId 启动失败，$error "
                                Log.e(TAG, errorDescription)
                                fLyCallback.onStartError(errorDescription)
                            }

                            override fun onSuccess() {
                                Log.i(TAG, " 无人机航线任务$missionId 启动成功")
                            }
                        })
                }
            } catch (e: Exception) {
                Log.printErrStackTrace(TAG, e, "任务等待被中断")
                throw InterruptedException(e.message)
            }
        } else {
            Log.e(TAG, "Kmz航迹生成失败 ")
            fLyCallback.onStartError("Kmz航迹生成失败")
        }
        try {
            val error = missionCompletableFuture.get(flyTimeLimit.toLong(), TimeUnit.SECONDS)
            if (error != null) {
                return error
            }
        } catch (e: Exception) {
            Log.e(TAG, "FLYTASK等待阶段被中断 $e ")
            fLyCallback.onExecuteError("FLYTASK等待阶段被中断")
            //存在无人机进入航点任务的状态空隙，加一个保险措施
            if (isMissionStarting.get() && !isInMission) {
                AiriaThreadPoolManager.execute(Runnable {
                    try {
                        Thread.sleep(2000)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    if (isInMission) {
                        stopMission()
                    }
                })
            }
            throw e;
        }
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e;
        }
        return null
    }
 /**
     * 注意，本方法必须在保证safeRelativeAlt确实安全才能使用，且无人机必须已经起飞在空中了
     */
    @Throws(InterruptedException::class)
    fun flyToMultiPoint1(
     towerList: List<TowerPointData>,
     startIndex: Int,
     endIndex: Int,
     groundAlt: Double,
     targetYaw: Double,
     targetGimbalPitch: Double,
     speedInMps: Double,
     flyTimeLimit: Int,
     safeRelativeAlt: Double,
     isHeadAlongWayLine: Boolean,
     isGimbalAlongWayLine: Boolean,
     flyErrorNotifier: FlyErrorNotifier?,
     isGimbalManual: Boolean,
     dis2Top: Double,
     lineName: String
    ): String? {
        val missionCompletableFuture = CompletableFuture<String>()
        this.flyErrorNotifier = flyErrorNotifier
        val fLyCallback: FLyCallback = object : FLyCallback {
            override fun onFinish() {
                missionCompletableFuture.complete(null)
            }

            override fun onExecuteError(error: String?) {
                flyErrorNotifier?.onError(error)
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete("执行错误，被中断")
            }

            override fun onStartError(error: String?) {
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete(if (TextUtils.isEmpty(error)) "启动错误" else error)
            }
        }
        disableVirtualStick()
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e
        }

        if (!initWaypointOperator(fLyCallback)) {
            fLyCallback.onStartError("无法获取航点控制器")
            return "无法获取航点控制器";
        }
        val pointSimpleDataList = ArrayList<PointSimpleData>()
        Log.i(
            TAG,
            "flyToMultiPoint aircraftYaw:${AiriaDroneStatus.getDroneStatus().aircraftYaw} ,targetYaw:$targetYaw"
        )
        val firstTowerAlt = (towerList[startIndex].towerAbsoluteAltInMM / 1000.0) - groundAlt + dis2Top
        if (GpsUtils.distance(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                towerList[startIndex].towerLat.toDouble(),
                towerList[startIndex].towerLon.toDouble()
            ) > 0.5 && abs(AiriaDroneStatus.getDroneStatus().relativeAlt - firstTowerAlt) > 0.5
        ) {
            val aircraftYaw = WayPointKit.getA(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                towerList[startIndex].towerLat.toDouble(),
                towerList[startIndex].towerLon.toDouble()
            )
            val antiYaw = if (aircraftYaw >= 0) aircraftYaw - 180 else aircraftYaw + 180
            if (AiriaDroneStatus.getDroneStatus().relativeAlt > firstTowerAlt) {
                val pointSimpleData = PointSimpleData(
                    towerList[startIndex].towerLat.toDouble(),
                    towerList[startIndex].towerLon.toDouble(),
                    AiriaDroneStatus.getDroneStatus().relativeAlt,
                    AiriaDroneStatus.getDroneStatus().aircraftYaw,
                    AiriaDroneStatus.getDroneStatus().gimbalPitch
                )
                val prePoint = WayPointKit.getP(
                    pointSimpleData,
                    null,
                    antiYaw,
                    targetGimbalPitch,
                    aircraftYaw,
                    1.0
                )
                prePoint.relativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt
                pointSimpleDataList.add(prePoint)
            } else {
                val pointSimpleData = PointSimpleData(
                    AiriaDroneStatus.getDroneStatus().latitude,
                    AiriaDroneStatus.getDroneStatus().longitude,
                    firstTowerAlt,
                    AiriaDroneStatus.getDroneStatus().aircraftYaw,
                    AiriaDroneStatus.getDroneStatus().gimbalPitch
                )
                val nextPoint = WayPointKit.getP(
                    pointSimpleData,
                    null,
                    aircraftYaw,
                    targetGimbalPitch,
                    aircraftYaw,
                    1.0
                )
                nextPoint.relativeAlt = firstTowerAlt
                pointSimpleDataList.add(nextPoint)
            }

        }
        if (endIndex > startIndex) {
            for (i in startIndex until endIndex + 1) {
                if (i < endIndex) {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            towerList[i].towerLat.toDouble(),
                            towerList[i].towerLon.toDouble(),
                            towerList[i].towerAbsoluteAltInMM / 1000.0 - groundAlt + dis2Top,
                            WayPointKit.getA(
                                towerList[i].towerLat.toDouble(),
                                towerList[i].towerLon.toDouble(),
                                towerList[i + 1].towerLat.toDouble(),
                                towerList[i + 1].towerLon.toDouble()
                            ),
                            -10.0
                        )
                    )
                } else {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            towerList[i].towerLat.toDouble(),
                            towerList[i].towerLon.toDouble(),
                            towerList[i].towerAbsoluteAltInMM / 1000.0 - groundAlt + dis2Top,
                            targetYaw,
                            targetGimbalPitch
                        )
                    )
                }
            }
        } else {
            for (i in startIndex downTo endIndex) {
                if (i > endIndex) {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            towerList[i].towerLat.toDouble(),
                            towerList[i].towerLon.toDouble(),
                            towerList[i].towerAbsoluteAltInMM / 1000.0 - groundAlt + dis2Top,
                            WayPointKit.getA(
                                towerList[i].towerLat.toDouble(),
                                towerList[i].towerLon.toDouble(),
                                towerList[i - 1].towerLat.toDouble(),
                                towerList[i - 1].towerLon.toDouble()
                            ),
                            -10.0
                        )
                    )
                } else {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            towerList[i].towerLat.toDouble(),
                            towerList[i].towerLon.toDouble(),
                            towerList[i].towerAbsoluteAltInMM / 1000.0 - groundAlt + dis2Top,
                            targetYaw,
                            targetGimbalPitch
                        )
                    )
                }
            }
        }

        if (pointSimpleDataList.size == 1) {
            Log.i(TAG, "flyToMultiPoint 航点数为1，增加过渡航点")
            val pointSimpleData = pointSimpleDataList[0]
            val aircraftYaw = WayPointKit.getA(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                pointSimpleData.lat,
                pointSimpleData.lon
            )
            val antiYaw = if (aircraftYaw >= 0) aircraftYaw - 180 else aircraftYaw + 180
            val prePoint = WayPointKit.getP(
                pointSimpleData,
                null,
                antiYaw,
                targetGimbalPitch,
                aircraftYaw,
                1.0
            )
            prePoint.relativeAlt = AiriaDroneStatus.getDroneStatus().relativeAlt
            pointSimpleDataList.clear()
            pointSimpleDataList.add(prePoint)
            pointSimpleDataList.add(pointSimpleData)
        }

        /**
         * 增加航点间的机头转向配置
         */
        for (i in pointSimpleDataList.indices) {
            val pointData = pointSimpleDataList[i]
            if (i < pointSimpleDataList.size - 1) {
                val nextPointData = pointSimpleDataList[i + 1]
                pointData.isClockWise =
                    getTurnMode(pointData.head.toInt(), nextPointData.head.toInt())
            } else {
                pointData.isClockWise = true
            }

        }

        for (c in pointSimpleDataList.indices) {
            Log.i(
                TAG,
                "flyToMultiPoint 调整后的航点信息,序号$c : " + GsonUtil.toPrettyFormat(
                    pointSimpleDataList[c]
                )
            )
        }

        missionId = UUID.randomUUID().toString().replace("-", "_")
        kmzPath = TowerKmzUtil.createKmz(
            Environment.getExternalStorageDirectory().absolutePath + "/fczw/kmz",
            lineName,
            pointSimpleDataList,
            true,
            missionId,
            safeRelativeAlt,
            speedInMps,
            isHeadAlongWayLine,
            isGimbalAlongWayLine,
            false,
            false,
            "noAction",
            isGimbalManual
        )

        if (kmzPath != null) {
            missionId = File(kmzPath).name.replace(".kmz", "")
            val completableFuture = CompletableFuture<String>()
            Log.i(TAG, "flyToMultiPoint pushKMZFileToAircraft id = $missionId, kmzPath = $kmzPath ")
            waypointMissionManager?.pushKMZFileToAircraft(
                kmzPath,
                object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
                    override fun onProgressUpdate(progress: Double?) {
                        progress?.let {
                            val t = pointSimpleDataList.size
                            Log.i(
                                TAG,
                                "flyToMultiPoint pushKMZFileToAircraft progress $progress total $t"
                            )
                        }
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.e(TAG, "flyToMultiPoint pushKMZFileToAircraft error $error")
                        fLyCallback.onStartError("航迹上传失败，$error")
                        completableFuture.complete("航迹上传失败，$error")
                    }

                    override fun onSuccess() {
                        Log.i(TAG, "flyToMultiPoint pushKMZFileToAircraft succeed ")
                        completableFuture.complete(null)

                    }
                })
            try {
                val error = completableFuture.get();
                if (null != error) {
                    fLyCallback.onStartError(error)
                    return error;
                } else {
                    try {
                        if (pointSimpleDataList.size > 3) {
                            Thread.sleep(5000)
                        } else {
                            Thread.sleep(2500)
                        }
                    } catch (e: Exception) {
                        throw e
                    }
                    isMissionStarting.set(true);
                    waypointMissionManager?.startMission(missionId,
                        object : CommonCallbacks.CompletionCallback {
                            override fun onFailure(error: IDJIError) {
                                val errorDescription = "无人机航线任务$missionId 启动失败，$error "
                                Log.e(TAG, errorDescription)
                                fLyCallback.onStartError(errorDescription)
                            }

                            override fun onSuccess() {
                                Log.i(TAG, " 无人机航线任务$missionId 启动成功")
                            }
                        })
                }
            } catch (e: Exception) {
                Log.printErrStackTrace(TAG, e, "任务等待被中断")
                throw InterruptedException(e.message)
            }
        } else {
            Log.e(TAG, "Kmz航迹生成失败 ")
            fLyCallback.onStartError("Kmz航迹生成失败")
        }
        try {
            val error = missionCompletableFuture.get(flyTimeLimit.toLong(), TimeUnit.SECONDS)
            if (error != null) {
                return error
            }
        } catch (e: Exception) {
            Log.e(TAG, "FLYTASK等待阶段被中断 $e ")
            fLyCallback.onExecuteError("FLYTASK等待阶段被中断")
            //存在无人机进入航点任务的状态空隙，加一个保险措施
            if (isMissionStarting.get() && !isInMission) {
                AiriaThreadPoolManager.execute(Runnable {
                    try {
                        Thread.sleep(2000)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    if (isInMission) {
                        stopMission()
                    }
                })
            }
            throw e;
        }
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e;
        }
        return null
    }


    @Throws(InterruptedException::class)
    fun flyTongDaoRecord(
        tongDaoRecordDataList: List<TongDaoRecordData>,
        speedInMps: Double,
        flyTimeLimit: Int,
        safeRelativeAlt: Double,
        flyErrorNotifier: FlyErrorNotifier?
    ): String? {
        val missionCompletableFuture = CompletableFuture<String>()
        this.flyErrorNotifier = flyErrorNotifier
        val fLyCallback: FLyCallback = object : FLyCallback {
            override fun onFinish() {
                missionCompletableFuture.complete(null)
            }

            override fun onExecuteError(error: String?) {
                flyErrorNotifier?.onError(error)
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete("执行错误，被中断")
            }

            override fun onStartError(error: String?) {
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete(if (TextUtils.isEmpty(error)) "启动错误" else error)
            }
        }
        disableVirtualStick()
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e
        }

        if (!initWaypointOperator(fLyCallback)) {
            fLyCallback.onStartError("无法获取航点控制器")
            return "无法获取航点控制器";
        }
        val wpPointList = ArrayList<TongDaoRecordData>()
        Log.i(TAG, "flyTongDaoRecord aircraftYaw:${AiriaDroneStatus.getDroneStatus().aircraftYaw}")
        wpPointList.addAll(tongDaoRecordDataList)
        val aircraftYaw = WayPointKit.getA(
            tongDaoRecordDataList[tongDaoRecordDataList.size - 1].pointSimpleData.lat,
            tongDaoRecordDataList[tongDaoRecordDataList.size - 1].pointSimpleData.lon,
            AiriaDroneStatus.getDroneStatus().homeLocation.latitude,
            AiriaDroneStatus.getDroneStatus().homeLocation.longitude
        )
        val safePointSimpleData = PointSimpleData(
            tongDaoRecordDataList[tongDaoRecordDataList.size - 1].pointSimpleData.lat,
            tongDaoRecordDataList[tongDaoRecordDataList.size - 1].pointSimpleData.lon,
            safeRelativeAlt,
            aircraftYaw,
            tongDaoRecordDataList[tongDaoRecordDataList.size - 1].pointSimpleData.gimbalPitch
        )
        val lastSafePoint = WayPointKit.getP(
            safePointSimpleData,
            null,
            aircraftYaw,
            safePointSimpleData.gimbalPitch,
            aircraftYaw,
            1.0
        )
        lastSafePoint.relativeAlt = safeRelativeAlt
        val safePoint = TongDaoRecordData()
        safePoint.pointSimpleData = lastSafePoint
        wpPointList.add(safePoint)

        val safePointSimpleData1 = PointSimpleData(
            AiriaDroneStatus.getDroneStatus().homeLocation.latitude,
            AiriaDroneStatus.getDroneStatus().homeLocation.longitude,
            safeRelativeAlt,
            aircraftYaw,
            tongDaoRecordDataList[tongDaoRecordDataList.size - 1].pointSimpleData.gimbalPitch
        )
        val safePoint1 = TongDaoRecordData()
        safePoint1.pointSimpleData = safePointSimpleData1
        wpPointList.add(safePoint1)

        /**
         * 增加航点间的机头转向配置
         */
        for (i in wpPointList.indices) {
            val pointData = wpPointList[i]
            if (i < wpPointList.size - 1) {
                val nextPointData = wpPointList[i + 1]
                pointData.pointSimpleData.isClockWise =
                    getTurnMode(
                        pointData.pointSimpleData.head.toInt(),
                        nextPointData.pointSimpleData.head.toInt()
                    )
            } else {
                pointData.pointSimpleData.isClockWise = true
            }

        }

        for (c in wpPointList.indices) {
            Log.i(
                TAG,
                "flyTongDaoRecord 调整后的航点信息,序号$c : " + GsonUtil.toPrettyFormat(
                    wpPointList[c]
                )
            )
        }

        missionId = UUID.randomUUID().toString().replace("-", "_")
        kmzPath = TongDaoRecordTowerKmzUtil.createKmz(
            Environment.getExternalStorageDirectory().absolutePath + "/fczw/kmz",
            wpPointList,
            AiriaDroneController.isInSimulation(),
            missionId,
            AiriaDroneStatus.getDroneStatus().relativeAlt,
            speedInMps,
            "autoLand"
        )

        if (kmzPath != null) {
            val completableFuture = CompletableFuture<String>()
            Log.i(
                TAG,
                "flyTongDaoRecord pushKMZFileToAircraft id = $missionId, kmzPath = $kmzPath "
            )
            waypointMissionManager?.pushKMZFileToAircraft(
                kmzPath,
                object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
                    override fun onProgressUpdate(progress: Double?) {
                        progress?.let {
                            val t = wpPointList.size
                            Log.i(
                                TAG,
                                "flyTongDaoRecord pushKMZFileToAircraft progress $progress total $t"
                            )
                        }
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.e(TAG, "flyTongDaoRecord pushKMZFileToAircraft error $error")
                        fLyCallback.onStartError("航迹上传失败，$error")
                        completableFuture.complete("航迹上传失败，$error")
                    }

                    override fun onSuccess() {
                        Log.i(TAG, "flyTongDaoRecord pushKMZFileToAircraft succeed ")
                        completableFuture.complete(null)

                    }
                })
            try {
                val error = completableFuture.get();
                if (null != error) {
                    fLyCallback.onStartError(error)
                    return error;
                } else {
                    try {
                        if (wpPointList.size > 3) {
                            Thread.sleep(5000)
                        } else {
                            Thread.sleep(2500)
                        }
                    } catch (e: Exception) {
                        throw e
                    }
                    isMissionStarting.set(true);
                    waypointMissionManager?.startMission(missionId,
                        object : CommonCallbacks.CompletionCallback {
                            override fun onFailure(error: IDJIError) {
                                val errorDescription = "无人机航线任务$missionId 启动失败，$error "
                                Log.e(TAG, errorDescription)
                                fLyCallback.onStartError(errorDescription)
                            }

                            override fun onSuccess() {
                                Log.i(TAG, " 无人机航线任务$missionId 启动成功")
                                AiriaThreadPoolManager.execute {
                                    if (AiriaCamera.setVideoModeSync() == null) {
                                        AiriaCamera.startRecordSync()
                                    }
                                }
                            }
                        })
                }
            } catch (e: Exception) {
                Log.printErrStackTrace(TAG, e, "任务等待被中断")
                throw InterruptedException(e.message)
            }
        } else {
            Log.e(TAG, "Kmz航迹生成失败 ")
            fLyCallback.onStartError("Kmz航迹生成失败")
        }
        try {
            val error = missionCompletableFuture.get(flyTimeLimit.toLong(), TimeUnit.SECONDS)
            if (error != null) {
                return error
            }
        } catch (e: Exception) {
            Log.e(TAG, "FLYTASK等待阶段被中断 $e ")
            fLyCallback.onExecuteError("FLYTASK等待阶段被中断")
            //存在无人机进入航点任务的状态空隙，加一个保险措施
            if (isMissionStarting.get() && !isInMission) {
                AiriaThreadPoolManager.execute(Runnable {
                    try {
                        Thread.sleep(2000)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    if (isInMission) {
                        stopMission()
                    }
                })
            }
            throw e;
        }
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e;
        }
        return null
    }

    /**
     * 注意，本方法必须在保证safeRelativeAlt确实安全才能使用，且无人机必须已经起飞在空中了
     */
    @Throws(InterruptedException::class)
    fun flyGoHome(
        lineTowerTaskData: LineTowerTaskData,
        groundAlt: Double,
        speedInMps: Double,
        flyTimeLimit: Int,
        safeRelativeAlt: Double,
        flyErrorNotifier: FlyErrorNotifier?,
        isGimbalManual: Boolean,
        dis2Top: Double,
        lineName: String
    ): String? {
        val missionCompletableFuture = CompletableFuture<String>()
        this.flyErrorNotifier = flyErrorNotifier
        val fLyCallback: FLyCallback = object : FLyCallback {
            override fun onFinish() {
                missionCompletableFuture.complete(null)
            }

            override fun onExecuteError(error: String?) {
                flyErrorNotifier?.onError(error)
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete("执行错误，被中断")
            }

            override fun onStartError(error: String?) {
                ToastUtils.setResultToToast(error)
                missionCompletableFuture.complete(if (TextUtils.isEmpty(error)) "启动错误" else error)
            }
        }
        disableVirtualStick()
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e
        }

        if (!initWaypointOperator(fLyCallback)) {
            fLyCallback.onStartError("无法获取航点控制器")
            return "无法获取航点控制器";
        }
        val pointSimpleDataList = ArrayList<PointSimpleData>()
        var endTowerIndex = lineTowerTaskData.paramLineTowerDataList.size - 1
        if (lineTowerTaskData.currentTowerIndex <= endTowerIndex) {
            endTowerIndex = lineTowerTaskData.currentTowerIndex
        }

        if (GpsUtils.distance(
                AiriaDroneStatus.getDroneStatus().latitude,
                AiriaDroneStatus.getDroneStatus().longitude,
                lineTowerTaskData.paramLineTowerDataList[endTowerIndex].towerLat.toDouble(),
                lineTowerTaskData.paramLineTowerDataList[endTowerIndex].towerLon.toDouble()
            ) > 0.5
        ) {
            pointSimpleDataList.add(
                PointSimpleData(
                    AiriaDroneStatus.getDroneStatus().latitude,
                    AiriaDroneStatus.getDroneStatus().longitude,
                    lineTowerTaskData.paramLineTowerDataList[endTowerIndex].towerAbsolutAlt.toDouble() - groundAlt + dis2Top,
                    AiriaDroneStatus.getDroneStatus().aircraftYaw,
                    AiriaDroneStatus.getDroneStatus().gimbalPitch
                )
            )
        }
        if (endTowerIndex > lineTowerTaskData.nearestTowerIndex) {
            for (i in endTowerIndex downTo lineTowerTaskData.nearestTowerIndex) {
                if (i > lineTowerTaskData.nearestTowerIndex) {
                    pointSimpleDataList.add(
                        PointSimpleData(
                            lineTowerTaskData.paramLineTowerDataList[i].towerLat.toDouble(),
                            lineTowerTaskData.paramLineTowerDataList[i].towerLon.toDouble(),
                            lineTowerTaskData.paramLineTowerDataList[i].towerAbsolutAlt.toDouble() - groundAlt + dis2Top,
                            WayPointKit.getA(
                                lineTowerTaskData.paramLineTowerDataList[i].towerLat.toDouble(),
                                lineTowerTaskData.paramLineTowerDataList[i].towerLon.toDouble(),
                                lineTowerTaskData.paramLineTowerDataList[i - 1].towerLat.toDouble(),
                                lineTowerTaskData.paramLineTowerDataList[i - 1].towerLon.toDouble()
                            ),
                            -10.0
                        )
                    )
                }
            }
        } else if (endTowerIndex < lineTowerTaskData.nearestTowerIndex) {
            for (i in endTowerIndex until lineTowerTaskData.nearestTowerIndex) {
                pointSimpleDataList.add(
                    PointSimpleData(
                        lineTowerTaskData.paramLineTowerDataList[i].towerLat.toDouble(),
                        lineTowerTaskData.paramLineTowerDataList[i].towerLon.toDouble(),
                        lineTowerTaskData.paramLineTowerDataList[i].towerAbsolutAlt.toDouble() - groundAlt + dis2Top,
                        WayPointKit.getA(
                            lineTowerTaskData.paramLineTowerDataList[i].towerLat.toDouble(),
                            lineTowerTaskData.paramLineTowerDataList[i].towerLon.toDouble(),
                            lineTowerTaskData.paramLineTowerDataList[i + 1].towerLat.toDouble(),
                            lineTowerTaskData.paramLineTowerDataList[i + 1].towerLon.toDouble()
                        ),
                        -10.0
                    )
                )
            }
        }
        val aircraftYaw = WayPointKit.getA(
            lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerLat.toDouble(),
            lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerLon.toDouble(),
            AiriaDroneStatus.getDroneStatus().homeLocation.latitude,
            AiriaDroneStatus.getDroneStatus().homeLocation.longitude
        )
        val nearestTowerAlt =
            lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerAbsolutAlt.toDouble() - groundAlt + dis2Top
        pointSimpleDataList.add(
            PointSimpleData(
                lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerLat.toDouble(),
                lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerLon.toDouble(),
                nearestTowerAlt,
                aircraftYaw,
                -10.0
            )
        )
        if (safeRelativeAlt - nearestTowerAlt > 1) {
            val safePointSimpleData = PointSimpleData(
                lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerLat.toDouble(),
                lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerLon.toDouble(),
                safeRelativeAlt,
                aircraftYaw,
                -10.0
            )
            val lastSafePoint = WayPointKit.getP(
                safePointSimpleData,
                null,
                aircraftYaw,
                safePointSimpleData.gimbalPitch,
                aircraftYaw,
                1.0
            )
            lastSafePoint.relativeAlt = safeRelativeAlt
            pointSimpleDataList.add(lastSafePoint)
        }
        pointSimpleDataList.add(
            PointSimpleData(
                AiriaDroneStatus.getDroneStatus().homeLocation.latitude,
                AiriaDroneStatus.getDroneStatus().homeLocation.longitude,
                safeRelativeAlt,
                WayPointKit.getA(
                    lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerLat.toDouble(),
                    lineTowerTaskData.paramLineTowerDataList[lineTowerTaskData.nearestTowerIndex].towerLon.toDouble(),
                    AiriaDroneStatus.getDroneStatus().homeLocation.latitude,
                    AiriaDroneStatus.getDroneStatus().homeLocation.longitude
                ),
                -10.0
            )
        )

        /**
         * 增加航点间的机头转向配置
         */
        for (i in pointSimpleDataList.indices) {
            val pointData = pointSimpleDataList[i]
            if (i < pointSimpleDataList.size - 1) {
                val nextPointData = pointSimpleDataList[i + 1]
                pointData.isClockWise =
                    getTurnMode(pointData.head.toInt(), nextPointData.head.toInt())
            } else {
                pointData.isClockWise = true
            }

        }

        for (c in pointSimpleDataList.indices) {
            Log.i(
                TAG,
                "flyGoHome 调整后的航点信息,序号$c : " + GsonUtil.toPrettyFormat(
                    pointSimpleDataList[c]
                )
            )
        }

        missionId = UUID.randomUUID().toString().replace("-", "_")
        kmzPath = TowerKmzUtil.createKmz(
            Environment.getExternalStorageDirectory().absolutePath + "/fczw/kmz",
            lineName,
            pointSimpleDataList,
            true,
            missionId,
            safeRelativeAlt,
            speedInMps,
            false,
            true,
            false,
            false,
            "autoLand",
            isGimbalManual
        )

        if (kmzPath != null) {
            missionId = File(kmzPath).name.replace(".kmz", "")
            val completableFuture = CompletableFuture<String>()
            Log.i(TAG, "pushKMZFileToAircraft id = $missionId, kmzPath = $kmzPath ")
            waypointMissionManager?.pushKMZFileToAircraft(
                kmzPath,
                object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
                    override fun onProgressUpdate(progress: Double?) {
                        progress?.let {
                            val t = pointSimpleDataList.size
                            Log.i(TAG, "pushKMZFileToAircraft progress $progress total $t")
                        }
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.e(TAG, "pushKMZFileToAircraft error $error")
                        fLyCallback.onStartError("航迹上传失败，$error")
                        completableFuture.complete("航迹上传失败，$error")
                    }

                    override fun onSuccess() {
                        Log.i(TAG, "pushKMZFileToAircraft succeed ")
                        completableFuture.complete(null)

                    }
                })
            try {
                val error = completableFuture.get();
                if (null != error) {
                    fLyCallback.onStartError(error)
                    return error;
                } else {
                    try {
                        if (pointSimpleDataList.size > 3) {
                            Thread.sleep(5000)
                        } else {
                            Thread.sleep(2500)
                        }
                    } catch (e: Exception) {
                        throw e
                    }
                    isMissionStarting.set(true)
                    waypointMissionManager?.startMission(missionId,
                        object : CommonCallbacks.CompletionCallback {
                            override fun onFailure(error: IDJIError) {
                                val errorDescription = "无人机航线任务$missionId 启动失败，$error "
                                Log.e(TAG, errorDescription)
                                fLyCallback.onStartError(errorDescription)
                            }

                            override fun onSuccess() {
                                Log.i(TAG, " 无人机航线任务$missionId 启动成功")
                            }
                        })
                }
            } catch (e: Exception) {
                Log.printErrStackTrace(TAG, e, "任务等待被中断")
                throw InterruptedException(e.message)
            }
        } else {
            Log.e(TAG, "Kmz航迹生成失败 ")
            fLyCallback.onStartError("Kmz航迹生成失败")
        }
        try {
            val error = missionCompletableFuture.get(flyTimeLimit.toLong(), TimeUnit.SECONDS)
            if (error != null) {
                return error
            }
        } catch (e: Exception) {
            Log.e(TAG, "FLYTASK等待阶段被中断 $e ")
            fLyCallback.onExecuteError("FLYTASK等待阶段被中断")
            //存在无人机进入航点任务的状态空隙，加一个保险措施
            if (isMissionStarting.get() && !isInMission) {
                AiriaThreadPoolManager.execute(Runnable {
                    try {
                        Thread.sleep(2000)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    if (isInMission) {
                        stopMission()
                    }
                })
            }
            throw e;
        }
        try {
            Thread.sleep(1500)
        } catch (e: Exception) {
            throw e;
        }
        return null
    }

    /**
     * 获取航点间航向角的旋转方式， isClock=true为顺时针旋转
     */
    private fun getTurnMode(start: Int, end: Int): Boolean {
        var isClock = false
        isClock = if (0 <= start && start <= 180) {
            if (start <= end && end <= 180 || -180 < end && end < start - 180) {
                true
            } else {
                false
            }
        } else {
            if (start <= end && end <= 0 || 0 <= end && end <= 180 + start) {
                true
            } else {
                false
            }
        }
        return isClock
    }
}