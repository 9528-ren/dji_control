package com.fczw.aipatrol.wp

import android.os.Build
import android.os.Environment
import android.text.TextUtils
import androidx.annotation.RequiresApi
import cn.maicro.type.MaicroVoice
import cn.maicro.util.ResultConvertUtil
import com.airia.drone.application.App
import com.airia.drone.callback.WaypointMissionCallback
import com.airia.drone.core.AiriaCamera
import com.airia.drone.core.AiriaCamera.Companion.forceRotateGimbal
import com.airia.drone.core.AiriaCamera.Companion.setCameraVideoStreamSource
import com.airia.drone.core.AiriaCamera.Companion.supportZoom
import com.airia.drone.core.AiriaDroneController
import com.airia.drone.data.AiriaDroneStatus
import com.fczw.aipatrol.autopilot.TowerType
import com.fczw.aipatrol.autopilot.peiwang.data.BaseAngles
import com.fczw.aipatrol.autopilot.peiwang.data.DiagonalShotConfig
import com.fczw.aipatrol.autopilot.peiwang.data.PlanPoint
import com.fczw.aipatrol.autopilot.peiwang.data.TowerShotStrategy
import com.fczw.aipatrol.data.LineTowerTaskData
import com.fczw.aipatrol.data.PointSimpleData
import com.fczw.aipatrol.data.STData
import com.fczw.aipatrol.data.TaskDataBean
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.AudioPlayer
import com.fczw.aipatrol.util.GsonUtil
import com.fczw.aipatrol.util.ToastUtils
import com.fczw.aipatrol.util.kmz.TowerKmzUtil
import com.fczw.authchecklib.CheckClient
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.value.camera.CameraExposureMode
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.CameraLensType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightcontroller.FCFlightMode
import dji.sdk.keyvalue.value.rtkmobilestation.RTKPositioningSolution
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.common.utils.GpsUtils
import dji.v5.manager.aircraft.waypoint3.WaylineExecutingInfoListener
import dji.v5.manager.aircraft.waypoint3.WaypointMissionExecuteStateListener
import dji.v5.manager.aircraft.waypoint3.WaypointMissionManager
import dji.v5.manager.aircraft.waypoint3.model.WaylineExecutingInfo
import dji.v5.manager.aircraft.waypoint3.model.WaypointMissionExecuteState
import org.greenrobot.eventbus.EventBus
import org.opensextant.geodesy.Angle
import org.opensextant.geodesy.Geodetic2DArc
import org.opensextant.geodesy.Geodetic2DPoint
import org.opensextant.geodesy.Latitude
import org.opensextant.geodesy.Longitude
import java.io.File
import java.util.Calendar
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

class WayPointKit {
    private val TAG = "WPV3"
    private val TAG_3 = "OSDK"
    private val TAG_2 = "WPV3_XXX"
    private var nextHead: Double? = null
    private var lastHead: Int? = null
    var isMissionNotAllowed = false
    var isRectifyEnable = true
    private var fastModeEnable = true
    private var needAIContrast = false
    private var aeEnable = true
    private var recordVideoEnable = false
    private var spotCheck = false
    private var auto_rtl = false
    private var useNpu = false
    private var defectEnable = false
    private var usePwModel = true
    private var groundAlt = 0.0
    private var DetectTime = 300
    private val RectifyTime = 250
    private val AETime = 350
    private val AFC_TIME = 2500
    private val ShotWaitTime = 1000
    private var wayPointReachedTime: Long = 0
    private var haveEnterMission = false;
    private var haveFinishMission = false;
    private var canUploadMission = false
    private var isUploadingMission = false;
    private var excessPhotoCount = 0
    private var actualExcessPhotoCount = 0
    private var watchRTK = false

    public var missionId: String = ""
    private var kmzPath: String? = null

    private var waypointMissionManager: WaypointMissionManager? = null
    private var pointSimpleDataList: ArrayList<PointSimpleData> = ArrayList<PointSimpleData>()
    private var tmpPointListForDetour: ArrayList<PointSimpleData> = ArrayList<PointSimpleData>();
    private var tmpReachIndexForDetour = -1
    private var tmpFlySpeed = 3f
    private var tmpTaskDataBeanList: ArrayList<TaskDataBean>? = null;
    private var waypointMissionCallback: WaypointMissionCallback? = null
    private val isFixGimbal = AtomicBoolean(false)
    private val isStarted = AtomicBoolean(false)
    private val isUploaded = AtomicBoolean(false);
    private var currentTaskDataBeans: MutableList<TaskDataBean>? = null
    private var tongdaoTask = false

    private val waylineExecutingInfoListener: WaylineExecutingInfoListener =
        object : WaylineExecutingInfoListener {
            override fun onWaylineExecutingInfoUpdate(excutingWaylineInfo: WaylineExecutingInfo?) {
                excutingWaylineInfo?.let {
                    Log.i(
                        TAG,
                        " WaylineExecutingInfoUpdate ${it.missionFileName}  ${it.waylineID} ${it.currentWaypointIndex}"
                    )
                    if (haveEnterMission) {
                        if (it.currentWaypointIndex >= pointSimpleDataList.size) {
                            return
                        }
                        if (reachIndex >= (it.currentWaypointIndex + excessPhotoCount)) {
                            return
                        }
                        reachIndex = it.currentWaypointIndex + excessPhotoCount;
                        Log.i(TAG_2, "onExecutionUpdate:   当前航点：$reachIndex 已到达")
                        handleMissionReachPointProgress(false)

                    }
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
                }
            }
        }

    private fun handleMissionReachPointProgress(beginWhenGimbalReady: Boolean) {
        val isShootPoint = currentPointIsShootPoint()

        if (isShootPoint) {
            Log.i(TAG_2, "onExecutionUpdate:   当前航点拍照目标 $nameOfTarget")
            val targetFocalLength = currentFocalLengthOfShootPoint();
            val targetCameraSource = currentCameraSourceOfShootPoint();
            if (isFixGimbal.compareAndSet(false, true)) {
                //切换至目标镜头
                setCameraVideoStreamSource(targetCameraSource)
                val headStartTime = System.currentTimeMillis()
                AiriaThreadPoolManager.execute(object : Runnable {
                    override fun run() {
                        val deadLineTime =
                            AETime + RectifyTime + DetectTime * 2 + System.currentTimeMillis() - 500;
                        //等待机头到位
                        while (isFixGimbal.get()) {
                            if (isTestTG) {
                                //开启相机自动调光
                                AiriaCamera.setAutoDiming()
                            }

                            if (isHeadOK(AiriaDroneStatus.getDroneStatus().aircraftYaw)) {
                                //机头到位后，主动发命令来调整云台pitch到目标角度
                                forceRotateGimbal(currentPointPitch.toFloat())
                                Log.i(
                                    TAG,
                                    "机头角度到位，用时" + (System.currentTimeMillis() - headStartTime)
                                )
                                break
                            } else {
                                //  Log.i(TAG, "等待机头角度到位，耗时" + (System.currentTimeMillis() - headStartTime));
                            }
                            try {
                                Thread.sleep(30)
                            } catch (e: InterruptedException) {
                                isFixGimbal.set(false)
                                return
                            }
                            if (System.currentTimeMillis() - headStartTime > 2000) {
                                Log.i(
                                    TAG,
                                    "等待机头角度到位，超时" + (System.currentTimeMillis() - headStartTime)
                                )
                                forceRotateGimbal(currentPointPitch.toFloat())
                                break
                            }
                        }
                        if (!beginWhenGimbalReady) {
                            wayPointReachedTime = System.currentTimeMillis();
                        }
                        val gimbalWaitStartTime = System.currentTimeMillis()

                        //等待云台到位
                        while (isFixGimbal.get()) {
                            if (isGimbalOK(AiriaDroneStatus.getDroneStatus().gimbalPitch)) {
                                Log.i(
                                    TAG,
                                    "云台角度到位，用时" + (System.currentTimeMillis() - gimbalWaitStartTime)
                                )
                                break
                            }
                            try {
                                Thread.sleep(30)
                            } catch (e: InterruptedException) {
                                isFixGimbal.set(false)
                                return
                            }
                            if (System.currentTimeMillis() - gimbalWaitStartTime > 2000) {
                                Log.i(
                                    TAG,
                                    "等待云台角度到位，超时" + (System.currentTimeMillis() - gimbalWaitStartTime)
                                )
                                break
                            }
                        }
                        if (!needAIContrast) {
                            if (isFixGimbal.get() && aeEnable && !spotCheck) {
                                clickNextPointSpotTarget(reachIndex)
                            }
                        }
                        if (CameraVideoStreamSourceType.ZOOM_CAMERA.equals(targetCameraSource) && targetFocalLength != null) {
                            val focalLengthWaitStartTime =
                                System.currentTimeMillis();
                            while (isFixGimbal.get()) {
                                if (isFocalLengthOK(AiriaCamera.getFocalLength())) {
                                    Log.i(
                                        TAG,
                                        "相机焦距到位，用时" + (System.currentTimeMillis() - focalLengthWaitStartTime)
                                    )
                                    break
                                }
                                try {
                                    Thread.sleep(30)
                                } catch (e: InterruptedException) {
                                    isFixGimbal.set(false)
                                    return
                                }
                                if (System.currentTimeMillis() - focalLengthWaitStartTime > 3000) {
                                    Log.i(
                                        TAG,
                                        "相机焦距到位，超时" + (System.currentTimeMillis() - focalLengthWaitStartTime)
                                    )
                                    if (System.currentTimeMillis() > deadLineTime) {
                                        Log.i(
                                            TAG, "已没有剩余时间，放弃纠偏"
                                        );
                                        isFixGimbal.set(false)
                                        return
                                    }
                                    break
                                }
                            }
                        }

                        //需要AI对比时，需要等待第一张无AI辅助的照片拍摄后进入阶段处理
                        if (needAIContrast) {
                            Log.i(TAG, "AI对比 等待第一张无效果照片拍摄")
                            val aiContrastFirstPhotoTime = System.currentTimeMillis();
                            while (isFixGimbal.get()) {
                                if (AiriaDroneStatus.getDroneStatus().isShootingSinglePhoto) {
                                    Thread.sleep(450)
                                    break;
                                } else {
                                    Thread.sleep(20)
                                }
                                if (System.currentTimeMillis() - aiContrastFirstPhotoTime > 2000) {
                                    Log.i(
                                        TAG,
                                        "AI对比 第一张照片等待超时" + (System.currentTimeMillis() - aiContrastFirstPhotoTime)
                                    )
                                    break
                                }
                            }
                            if (isFixGimbal.get() && aeEnable && !spotCheck) {
                                clickNextPointSpotTarget(reachIndex)
                            }
                        }


                        if (beginWhenGimbalReady) {
                            wayPointReachedTime = System.currentTimeMillis();
                        }
                        if (isFixGimbal.get() && isRectifyEnable && (tongdaoTask || labelOfTarget != -1)) {
                            val leftTime =
                                RectifyTime + DetectTime * 2 - (System.currentTimeMillis() - wayPointReachedTime).toInt();
                            Log.i(
                                TAG_2,
                                "onExecutionUpdate:   当前航点：$reachIndex 已完成 可追踪拍照点，开始追踪,容留时间：$leftTime"
                            )
                            if (leftTime < 300) {
                                isFixGimbal.set(false)
                                return
                            }
                            if (waypointMissionCallback != null) {
                                // TODO: 2022/9/27
                                waypointMissionCallback!!.onRectifyTimeOn(
                                    reachIndex,
                                    fastModeEnable,
                                    isRectifyEnable, leftTime
                                )
                            }
                        }

                        isFixGimbal.set(false)

                    }
                })
            }
        }
    }

    fun resetCameraParam() {
        if (isTestTG) {
            //开启手动调光
            AiriaCamera.setExposureMode(
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT,
                CameraExposureMode.MANUAL
            )
        }
    }

    private fun isFocalLengthOK(focalLength: Int): Boolean {
        if (pointSimpleDataList.isNotEmpty()) {
            if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                Log.i(
                    TAG,
                    "当前焦距" + focalLength + "，目标焦距" + pointSimpleDataList[reachIndex].focalLength
                )
                return pointSimpleDataList[reachIndex].shoot &&
                        Math.abs(focalLength - pointSimpleDataList[reachIndex].focalLength) < 8
            }
        }
        return false
    }

    private var waypointMissionExecuteState: WaypointMissionExecuteState? = null
    private val waypointMissionExecuteStateListener: WaypointMissionExecuteStateListener =
        object : WaypointMissionExecuteStateListener {
            override fun onMissionStateUpdate(missionState: WaypointMissionExecuteState?) {
                waypointMissionExecuteState = missionState
                Log.i(TAG, " onMissionStateUpdate $missionState ")
                when (missionState) {
                    WaypointMissionExecuteState.PREPARING -> {
                        Log.i(TAG, "任务状态：开始准备中")
                    }

                    WaypointMissionExecuteState.ENTER_WAYLINE -> {
                        Log.i(TAG, "任务状态：启动了")
                        waypointMissionCallback?.onMissionStart()
                        haveEnterMission = false;
                        isFixGimbal.set(false)
                    }

                    WaypointMissionExecuteState.EXECUTING -> {
                        Log.i(TAG, "任务状态：正式开始")
                        isFixGimbal.set(false)
                        haveEnterMission = true;
                    }

                    WaypointMissionExecuteState.FINISHED -> {
                        Log.i(TAG, "任务状态：结束")
                        isFixGimbal.set(false)
                        haveEnterMission = false;
                        haveFinishMission = true;
                        missionId = "";
                        waypointMissionCallback?.onMissionFinish(null)
                    }

                    WaypointMissionExecuteState.INTERRUPTED -> {
                        Log.i(TAG, "任务状态：暂停")
                        waypointMissionCallback?.onPauseSucceed()
                    }

                    WaypointMissionExecuteState.RECOVERING -> {
                        Log.i(TAG, "任务状态：恢复中")
                    }

                    WaypointMissionExecuteState.RETURN_TO_START_POINT -> {
                        Log.i(TAG, "任务状态：返回起点中")
                    }

                    WaypointMissionExecuteState.READY -> {
                        Log.i(TAG, "任务状态：待命")
                        haveEnterMission = false;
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
        }

    private val calendar = Calendar.getInstance()
    private var facingSun = false
    private var kpPitch = 0.55f
    private fun refreshFacing(lat: Double, lon: Double, head: Double, hour: Int, pitch: Double) {
        var head = head
        var hour = hour
        val year = calendar[Calendar.YEAR]
        val month = calendar[Calendar.MONTH] + 1
        val day = calendar[Calendar.DATE]
        if (hour < 0) {
            hour = calendar[Calendar.HOUR_OF_DAY]
        }
        val minute = calendar[Calendar.MINUTE]
        val second = calendar[Calendar.SECOND]
        Log.e(
            TAG,
            "角" + year + "Y" + month + "M" + day + "D" + hour + "H" + minute + "M" + second + "S"
        )
        val JD0 =
            (365.25 * (year - 1)).toInt() + (30.6001 * (1 + 13)).toInt() + 1 + hour / 24 + 1720981.5
        val JD2: Double
        JD2 = if (month <= 2) {
            (365.25 * (year - 1)).toInt() + (30.6001 * (month + 13)).toInt() + day + hour / 24 + 1720981.5
        } else {
            (365.25 * year).toInt() + (30.6001 * (month + 1)).toInt() + day + hour / 24 + 1720981.5
        }
        val DOY = JD2 - JD0 + 1
        val N0 = 79.6764 + 0.2422 * (year - 1985) - ((year - 1985) / 4.0).toInt()
        val sitar = 2 * Math.PI * (DOY - N0) / 365.2422
        val ED1 =
            0.3723 + 23.2567 * Math.sin(sitar) + 0.1149 * Math.sin(2 * sitar) - 0.1712 * Math.sin(3 * sitar) - 0.758 * Math.cos(
                sitar
            ) + 0.3656 * Math.cos(2 * sitar) + 0.0201 * Math.cos(3 * sitar)
        val ED = ED1 * Math.PI / 180
        val timeZone: Int
        val shangValue = (lon / 15).toInt()
        val yushuValue = Math.abs(lon % 15)
        timeZone = if (yushuValue <= 7.5) {
            shangValue
        } else {
            shangValue + if (lon > 0) 1 else -1
        }
        var dLon = 0.0
        dLon = if (lon >= 0) {
            if (timeZone == -13) {
                lon - (Math.floor((lon * 10 - 75) / 150) + 1) * 15.0
            } else {
                lon - 8 * 15.0 //地球上某一点与其所在时区中心的经度差
            }
        } else {
            if (timeZone == -13) {
                (Math.floor((lon * 10 - 75) / 150) + 1) * 15.0 - lon
            } else {
                timeZone * 15.0 - lon
            }
        }
        val Et =
            0.0028 - 1.9857 * Math.sin(sitar) + 9.9059 * Math.sin(2 * sitar) - 7.0924 * Math.cos(
                sitar
            ) - 0.6882 * Math.cos(2 * sitar)
        val gtdt1 = hour + minute / 60.0 + second / 3600.0 + dLon / 15
        val gtdt = gtdt1 + Et / 60.0
        val dTimeAngle1 = 15.0 * (gtdt - 12)
        val dTimeAngle = dTimeAngle1 * Math.PI / 180
        val latitudeArc = lat * Math.PI / 180
        val HeightAngleArc = Math.asin(
            Math.sin(latitudeArc) * Math.sin(ED) + Math.cos(latitudeArc) * Math.cos(ED) * Math.cos(
                dTimeAngle
            )
        )
        val CosAzimuthAngle =
            (Math.sin(HeightAngleArc) * Math.sin(latitudeArc) - Math.sin(ED)) / Math.cos(
                HeightAngleArc
            ) / Math.cos(latitudeArc)
        val AzimuthAngleArc = Math.acos(CosAzimuthAngle)
        val HeightAngle = HeightAngleArc * 180 / Math.PI
        val ZenithAngle = 90 - HeightAngle
        val AzimuthAngle1 = AzimuthAngleArc * 180 / Math.PI
        var AzimuthAngle = 0.0
        AzimuthAngle = if (dTimeAngle < 0) {
            180 - AzimuthAngle1
        } else {
            180 + AzimuthAngle1
        }
        Log.i(
            TAG, String.format(
                " 角顶：%f 高：%f 方：%f ",
                ZenithAngle,
                HeightAngle,
                AzimuthAngle
            )
        )
        if (head < 0) {
            head += 360.0
        }
        val dissAngle = Math.abs(head - AzimuthAngle).toInt()
        if (dissAngle > 60) {
            kpPitch = 0.5f
            facingSun = false
            Log.e(TAG_2, "顺,角差$dissAngle,kp=$kpPitch")
        } else {
            facingSun = true
            kpPitch = if (pitch > -20) {
                0.92f
            } else if (pitch > -50) {
                0.72f
            } else if (pitch > -70) {
                0.6f
            } else {
                0.5f
            }
            Log.e(TAG_2, "逆,角差$dissAngle,kp=$kpPitch")
        }
    }

    private var lastSTData: STData? = null
    fun clickFirstPointSpotTarget() {
        clickNextPointSpotTarget(0)
    }

    fun setWatchRtk(b: Boolean) {
        watchRTK = b;
    }

    private fun isRTKFail(): Boolean {
        return AiriaDroneStatus.getDroneStatus().rtkPositionSolution != RTKPositioningSolution.FIXED_POINT ||
                !AiriaDroneStatus.getDroneStatus().rtkUsed
    }

    private fun startWatchingRtk() {
        if (!watchRTK) {
            Log.i(TAG_2, "无需rtk监控")
            return
        }
        AiriaThreadPoolManager.execute(Runnable {
            try {
                Thread.sleep(5000)
            } catch (e: InterruptedException) {
                Log.i(TAG_2, "rtk监控线程被中断")
                return@Runnable
            }
            var rtkFailStartTime: Long = 0
            Log.i(TAG_2, "开始rtk监控")
            while (isInMission && watchRTK && !haveFinishMission) {
                if (isRTKFail()) {
                    //rtk异常后，3秒开始暂停任务。如果不持续等3秒，可能会触发太频繁。
                    if (rtkFailStartTime == 0L) {
                        rtkFailStartTime = System.currentTimeMillis()
                    } else if (System.currentTimeMillis() - rtkFailStartTime > 3000) {
                        if (isInMission && !paused) {
                            AudioPlayer.playMaicroVoice(
                                App.getInstance().applicationContext,
                                MaicroVoice.rtk_fail_pause
                            )
                            pauseMission(false)
                            try {
                                Thread.sleep(2000)
                            } catch (e: InterruptedException) {
                                e.printStackTrace()
                                break
                            }
                        }
                    }
                } else {
                    if (paused && !manualPause && rtkFailStartTime != 0L) {
                        AudioPlayer.playMaicroVoice(
                            App.getInstance().applicationContext,
                            MaicroVoice.rtk_ok_resume
                        )
                        resumeMission()
                        rtkFailStartTime = 0
                        try {
                            Thread.sleep(2000)
                        } catch (e: InterruptedException) {
                            e.printStackTrace()
                            break
                        }
                    }
                }
            }
            Log.i(TAG_2, "已退出rtk监控")
        })
    }

    private fun clickNextPointSpotTarget(nextPointIndex: Int) {
        try {
            if (aeEnable && pointSimpleDataList != null && 0 <= nextPointIndex && nextPointIndex < pointSimpleDataList!!.size) {
                val nextPoint = pointSimpleDataList!![nextPointIndex]
                if (nextPoint.shoot) {
                    refreshFacing(
                        nextPoint.lat,
                        nextPoint.lon,
                        nextPoint.head,
                        -1,
                        nextPoint.gimbalPitch
                    )
                    //                    if (lastSTData == null) {
//                        lastSTData = new STData(facingSun, kpPitch);
//                        Log.i(TAG_2, "开始测光" + lastSTData);
//                        EventBus.getDefault().post(lastSTData);
//                    } else {
//                        if (lastSTData.closeTo(facingSun, kpPitch)) {
//                            Log.i(TAG_2, "与上一点共用测光点");
//                        } else {
                    lastSTData = STData(facingSun, kpPitch)
                    Log.i(TAG_2, "开始测光$lastSTData")
                    EventBus.getDefault().post(lastSTData)
                    //                        }
//                    }
                }
            }
        } catch (e: Exception) {
            Log.printErrStackTrace(TAG_2, e, "测光失败")
        }
    }

    fun initWaypointOperator(): Boolean {
        if (AiriaDroneController.isAircraftConnect()) {
            waypointMissionManager = WaypointMissionManager.getInstance()
            waypointMissionManager?.let {
                waypointMissionManager?.clearAllWaylineExecutingInfoListener()
                waypointMissionManager?.clearAllWaypointMissionExecuteStateListener()
                waypointMissionManager?.addWaylineExecutingInfoListener(waylineExecutingInfoListener)
                waypointMissionManager?.addWaypointMissionExecuteStateListener(
                    waypointMissionExecuteStateListener
                )
            }
            if (waypointMissionManager != null) {
                return true
            }
        }
        return false
    }

    fun notifyProgress(description: String, o: Any?) {
        try {
            Log.i(TAG, description + GsonUtil.getJsonString(o))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun onMissionStart() {
        Log.i(TAG, "航点任务开始执行")
        if (waypointMissionCallback != null) {
            waypointMissionCallback!!.onMissionStart()
        }
    }

    fun onMissionFinish(djiError: IDJIError?) {
        val des = "航点任务" + if (djiError == null) "结束" else "异常结束" + djiError.description()
        Log.i(TAG, des)
        if (waypointMissionCallback != null) {
            waypointMissionCallback!!.onMissionFinish(des)
        }
        reset()
    }

    fun resetReachIndex() {
        reachIndex = -1
    }

    fun reset() {
        pointSimpleDataList.clear()
        isFixGimbal.set(false)
        resetReachIndex()
    }

    @get:Synchronized
    var reachIndex = -1
        private set

    fun currentPointIsShootPoint(): Boolean {
        if (pointSimpleDataList != null && !pointSimpleDataList!!.isEmpty()) {
            if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                return pointSimpleDataList[reachIndex].shoot
            }
        }
        return false
    }


    fun currentFocalLengthOfShootPoint(): Int? {
        if (pointSimpleDataList != null && !pointSimpleDataList.isEmpty()) {
            if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                return pointSimpleDataList[reachIndex].focalLength
            }
        }
        return null;
    }

    fun currentCameraSourceOfShootPoint(): CameraVideoStreamSourceType {
        val cameraSource =
            if (pointSimpleDataList != null && !pointSimpleDataList.isEmpty()) {
                if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                    pointSimpleDataList[reachIndex].cameraSource;
                } else {
                    null;
                }
            } else {
                null;
            }
        if (CameraVideoStreamSourceType.ZOOM_CAMERA.name.equals(cameraSource)) {
            return CameraVideoStreamSourceType.ZOOM_CAMERA;
        } else if (CameraVideoStreamSourceType.INFRARED_CAMERA.name.equals(cameraSource)) {
            return CameraVideoStreamSourceType.INFRARED_CAMERA;
        } else {
            return CameraVideoStreamSourceType.WIDE_CAMERA
        }
    }

    val missionState: String
        get() {
            return when (waypointMissionExecuteState) {
                WaypointMissionExecuteState.EXECUTING -> {
                    "任务进行中"
                }

                WaypointMissionExecuteState.INTERRUPTED -> {
                    "任务暂停中"
                }

                WaypointMissionExecuteState.UPLOADING -> {
                    "任务上传中"
                }

                WaypointMissionExecuteState.RECOVERING -> {
                    "任务恢复中"
                }

                WaypointMissionExecuteState.FINISHED -> {
                    "任务已结束"
                }

                WaypointMissionExecuteState.PREPARING -> {
                    "任务准备中"
                }

                WaypointMissionExecuteState.DISCONNECTED -> {
                    "飞机已断连"
                }

                WaypointMissionExecuteState.ENTER_WAYLINE -> {
                    "进入规划航迹"
                }

                WaypointMissionExecuteState.NOT_SUPPORTED -> {
                    "任务不支持"
                }

                WaypointMissionExecuteState.READY -> {
                    "空闲"
                }

                WaypointMissionExecuteState.RETURN_TO_START_POINT -> {
                    "返回起点中"
                }

                else -> "不在任务中"

            }
        }
    val labelOfTarget: Int
        get() {
            return ResultConvertUtil.getLabelFromTag(nameOfTarget)
        }

    fun getLabelOfPoint(pointSimpleData: PointSimpleData?): Int {
        try {
            if (pointSimpleData != null && pointSimpleData.devicePartName != null) {
                return CheckClient.tto(pointSimpleData.devicePartName)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return -1
    }

    val nameOfTarget: String
        get() {
            var result = ""
            try {
                if (pointSimpleDataList != null && !pointSimpleDataList.isEmpty()) {
                    if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                        if (!TextUtils.isEmpty(pointSimpleDataList[reachIndex].devicePartName)) {
                            result = pointSimpleDataList[reachIndex].devicePartName
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return result
        }

    val currentFocalLength: Int
        get() {
            if (!supportZoom()) {
                return -1
            }
            if (pointSimpleDataList != null && !pointSimpleDataList.isEmpty()) {
                if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                    if (pointSimpleDataList[reachIndex].shoot) {
                        val x = pointSimpleDataList[reachIndex].focalLength
                        if (x != null) {
                            return x
                        }
                    }
                }
            }
            return -1
        }
    val currentPointPitch: Double
        get() {
            if (pointSimpleDataList != null && !pointSimpleDataList.isEmpty()) {
                if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                    if (pointSimpleDataList[reachIndex].shoot) {
                        return pointSimpleDataList[reachIndex].gimbalPitch
                    }
                }
            }
            return 0.0
        }

    val currentTaskDataBean: TaskDataBean?
        get() {
            if (isInMission) {
                if (currentTaskDataBeans != null) {
                    var currentMediaName: String? = null
                    var needFindOut = false
                    if (pointSimpleDataList.isNotEmpty()) {
                        if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                            if (pointSimpleDataList[reachIndex].shoot) {
                                currentMediaName = pointSimpleDataList[reachIndex].mediaName
                                needFindOut = true
                            } else {
                                if (0 < reachIndex && pointSimpleDataList[reachIndex - 1].shoot) {
                                    currentMediaName = pointSimpleDataList[reachIndex - 1].mediaName
                                    needFindOut = true
                                }
                            }
                        }
                    }
                    if (needFindOut && currentMediaName != null) {
                        for (taskDataBean in currentTaskDataBeans!!) {
                            if (currentMediaName == taskDataBean.mediaName) {
                                Log.i(
                                    TAG, "当前taskDataBean " +
                                            GsonUtil.getJsonString(taskDataBean)
                                )
                                if (taskDataBean.mediaIndexInDJI > 0) {
                                    Log.i(TAG, "return null taskDataBean because of djiIndex set ")
                                    return null
                                }
                                return taskDataBean
                            }
                        }
                    }
                    Log.i(TAG, "return null taskDataBean because of none suitable found ")
                } else {
                    Log.i(TAG, "return null taskDataBean because of empty taskDataBean list ")
                }
            } else {
                Log.i(TAG, "return null taskDataBean because of not in mission ")
            }
            return null
        }
    val waypointProgress: String
        get() = if (haveFinishMission) {
            "0/0"
        } else {
            (reachIndex + 1).toString() + "/" +
                    if (pointSimpleDataList == null) 0
                    else pointSimpleDataList!!.size
        }

    fun updateWpProgress(reachPointIndex: Int) {
        if (reachPointIndex > reachIndex && pointSimpleDataList != null && !pointSimpleDataList!!.isEmpty()) {
            reachIndex = reachPointIndex
            if (0 <= reachIndex && reachIndex < pointSimpleDataList!!.size) {
                val devicePartName = pointSimpleDataList!![reachIndex].devicePartName
                if (devicePartName != null && pointSimpleDataList!![reachIndex].shoot) {
                    Log.i(TAG, "当前拍照点目标是$devicePartName")
                }
            }
        }
    }

    fun setWaypointMissionCallback(waypointMissionCallback: WaypointMissionCallback?) {
        Log.i(TAG, "setWaypointMissionCallback :$waypointMissionCallback")
        this.waypointMissionCallback = waypointMissionCallback
    }

    fun getWaypointMissionCallback(): WaypointMissionCallback? {
        return waypointMissionCallback;
    }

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

    private fun getFixedHead(target: Double): Double {
        var target = target
        if (target > 180) {
            target = target - 360
        } else if (target < -180) {
            target = 360 + target
        }
        return target
    }

    private fun getPreOrNextShotHead(
        pointSimpleDataList: List<PointSimpleData>?,
        index: Int,
        isPre: Boolean
    ): Double? {
        if (pointSimpleDataList == null || pointSimpleDataList.isEmpty()) {
            return null
        }
        if (index < 0 || index >= pointSimpleDataList.size) {
            return null
        }
        if (isPre) {
            if (index == 0) {
                return null
            }
            for (i in index - 1 downTo 0) {
                if (pointSimpleDataList[i].shoot) {
                    return pointSimpleDataList[i].head
                }
            }
        } else {
            if (index == pointSimpleDataList.size - 1) {
                return null
            }
            for (i in index + 1 until pointSimpleDataList.size) {
                if (pointSimpleDataList[i].shoot) {
                    return pointSimpleDataList[i].head
                }
            }
        }
        return null
    }

    private fun getPreOrNextShotGimbal(
        pointSimpleDataList: List<PointSimpleData>?,
        index: Int,
        isPre: Boolean
    ): Double? {
        if (pointSimpleDataList == null || pointSimpleDataList.isEmpty()) {
            return null
        }
        if (index < 0 || index >= pointSimpleDataList.size) {
            return null
        }
        if (isPre) {
            if (index == 0) {
                return null
            }
            for (i in index - 1 downTo 0) {
                if (pointSimpleDataList[i].shoot) {
                    return pointSimpleDataList[i].gimbalPitch
                }
            }
        } else {
            if (index == pointSimpleDataList.size - 1) {
                return null
            }
            for (i in index + 1 until pointSimpleDataList.size) {
                if (pointSimpleDataList[i].shoot) {
                    return pointSimpleDataList[i].gimbalPitch
                }
            }
        }
        return null
    }

    private fun getPreOrNextTongdaoShotGimbal(
        pointSimpleDataList: List<PointSimpleData>?,
        index: Int,
        isPre: Boolean
    ): Double? {
        if (pointSimpleDataList == null || pointSimpleDataList.isEmpty()) {
            return null
        }
        if (index < 0 || index >= pointSimpleDataList.size) {
            return null
        }
        if (isPre) {
            if (index == 0) {
                return null
            }
            for (i in index - 1 downTo 0) {
                if (pointSimpleDataList[i].isTongdaoPoint) {
                    return pointSimpleDataList[i].gimbalPitch
                }
            }
        } else {
            if (index == pointSimpleDataList.size - 1) {
                return null
            }
            for (i in index + 1 until pointSimpleDataList.size) {
                if (pointSimpleDataList[i].isTongdaoPoint) {
                    return pointSimpleDataList[i].gimbalPitch
                }
            }
        }
        return null
    }

    /**
     * @param points 航点
     * @param taskDataBeans 相关的任务点位记录
     * @param groundAlt 起飞平面海拔，用于相对高度换算
     * @param droneStartYaw 起飞时机头角度
     * @param velocity 飞行速度
     * @param rectifyEnable 纠偏开启
     * @param fastModeEnable 极速模式
     * @param recordVideoEnable 开启录像
     * @param aeEnable 调光
     * @param spot_check 算法调光
     * @param auto_rtl 自动返航
     * @param useNpu 是否使用神经网络芯片来运算
     * @param flyAlt 起飞安全高度
     * @param defectEnable 开启缺陷检测
     * @param isPwModel 是否是配网场景
     * @param isGimbalAlongWayLine 云台是否沿着航线，true对应到点转云台，false对应边飞边转云台
     * @param isHeadAlongWayLine 机头朝向是否沿着航线 ，true对应到点再转机头，false对应边飞边转机头
     * @param needAIContrast 是否需要对比
     *@param executeTongdaoTask 执行通道任务
     */
    fun loadWayPoints(
        points: List<PointSimpleData>,
        taskDataBeans: List<TaskDataBean>?,
        groundAlt: Float,
        droneStartYaw: Int,
        velocity: Float,
        rectifyEnable: Boolean,
        AiHelpTimeInMs: Int,
        fastModeEnable: Boolean,
        recordVideoEnable: Boolean,
        aeEnable: Boolean,
        spot_check: Boolean,
        auto_rtl: Boolean,
        useNpu: Boolean,
        flyAlt: Double,
        defectEnable: Boolean,
        isPwModel: Boolean,
        isHeadAlongWayLine: Boolean,
        isGimbalAlongWayLine: Boolean,
        needAIContrast: Boolean,
        needThermal: Boolean,
        executeTongdaoTask: Boolean
    ): String? {
        if (!initWaypointOperator()) {
            return "航点任务初始化失败，无法获取任务控制器"
        }
        if (points == null || points.size < 2) {
            return "航点数过少，无法加载"
        }
        if (taskDataBeans.isNullOrEmpty()) {
            return "无法正确记录任务航点关联，请联系技术支持"
        }
        tongdaoTask = executeTongdaoTask
        usePwModel = isPwModel

        //调控辅助拍照的容留时间
        DetectTime =
            if (isPwModel)
                if (defectEnable) 1000 else 800
            else
                if (defectEnable) 3500 else 1200
        if (AiHelpTimeInMs > 500) {
            DetectTime = AiHelpTimeInMs;
        }
        Log.i(
            TAG,
            "ga= $groundAlt dy=$droneStartYaw fv $velocity jjpp $rectifyEnable rt $AiHelpTimeInMs rcvd $recordVideoEnable sc $spot_check jjkk $defectEnable pp $isPwModel aic $needAIContrast nt $needThermal"
        );
        this.excessPhotoCount = 0;
        actualExcessPhotoCount = 0;
        this.tmpFlySpeed = velocity;
        this.groundAlt = groundAlt.toDouble()
        var count = 0
        var firstShotPointIndex = -1
        for (point in points) {
            if (firstShotPointIndex < 0 && point.shoot) {
                firstShotPointIndex = count
            }
            point.merged = false
//            if (point.focalLength != null && point.focalLength > 240) {
//                Log.i(TAG, "将V4版焦距转为mm为单位")
//                point.focalLength = point.focalLength / 10
//            }
            Log.i(TAG, "加载路点" + count++ + GsonUtil.getJsonString(point))
        }
        count = 0
        for (dataBean in taskDataBeans!!) {
            Log.i(TAG, "路点提要tS $dataBean")
            Log.i(TAG, "路点提要 " + count++ + GsonUtil.getJsonString(dataBean))
        }
        lastHead = null
        isRectifyEnable = rectifyEnable
        this.fastModeEnable = fastModeEnable
        this.recordVideoEnable = recordVideoEnable;
        this.aeEnable = aeEnable
        this.spotCheck = spot_check
        this.auto_rtl = auto_rtl
        this.useNpu = useNpu
        this.defectEnable = defectEnable
        this.needAIContrast = needAIContrast

        //本次飞的塔对应的taskData筛选出来，航点和任务记录对齐
        if (currentTaskDataBeans != null) {
            currentTaskDataBeans!!.clear()
        }
        currentTaskDataBeans = ArrayList()
        if (taskDataBeans.isNotEmpty()) {
            for (taskDataBean in taskDataBeans) {
                for (point in points) {
                    if (point.shoot && point.mediaName == taskDataBean.mediaName) {
                        currentTaskDataBeans?.add(taskDataBean)
                        //这里修改保留红外的flag后，最后飞完后会同步到数据库里

                        if (CameraVideoStreamSourceType.INFRARED_CAMERA.name == point.cameraSource) {
                            taskDataBean.needThermal = false;
                            taskDataBean.onlyThermal = true;
                        } else if (needThermal) {
                            taskDataBean.needThermal = true
                        }
                        Log.i(TAG, "筛选了taskDataBean ${GsonUtil.getJsonString(taskDataBean)}")
                    }
                }
            }
        }
        var firstShootIndex: Int = 0
        var endShootIndex: Int = 0
        for (i in 0..points.size - 1) {
            if (points[i].shoot) {
                firstShootIndex = i
                break
            }
        }
        for (i in points.size - 1 downTo 0) {
            if (points[i].shoot) {
                endShootIndex = i
                break
            }
        }
        for (i in 0..points.size - 1) {
            if (!points[i].shoot) {
                if (i < firstShotPointIndex) {
                    continue
                }
                val nextHead = getPreOrNextShotHead(points, i, false)
                if (nextHead == null) {
                    val preHead = getPreOrNextShotHead(points, i, true)
                    if (preHead != null) {
                        if (!points.get(i).useOriginalHead) {
                            points[i].adjustedHead = preHead
                            Log.i(
                                TAG,
                                "调整航点" + i + "机头角度" + points[i].head + " --> " + points[i].adjustedHead
                            )
                        } else {
                            Log.i(TAG, "放弃调整航点" + i + "机头角度");
                        }
                    }
                } else {
                    if (!points.get(i).useOriginalHead) {
                        points[i].adjustedHead = nextHead
                        Log.i(
                            TAG,
                            "调整航点" + i + "机头角度" + points[i].head + " --> " + points[i].adjustedHead
                        )
                    } else {
                        Log.i(TAG, "放弃调整航点" + i + "机头角度");
                    }
                }
                if (executeTongdaoTask) {
                    Log.i(TAG, "执行精细巡检任务")
                    if (TextUtils.equals(points[i].devicePartName, "绕障过渡点")) {
                        continue
                    }
                    val nextGimbalPitch = getPreOrNextTongdaoShotGimbal(points, i, false)
                    if (nextGimbalPitch == null) {
                        val preGimbalPitch = getPreOrNextTongdaoShotGimbal(points, i, true)
                        if (preGimbalPitch != null) {
                            if (!points[i].useOriginalGimbalPitch) {
                                Log.i(TAG, "调整航点" + i + "云台角度为" + preGimbalPitch)
                                if (i > firstShootIndex && i < endShootIndex) {
                                    points[i].setGimbalPitch(preGimbalPitch)
                                } else {
                                    points[i].setGimbalPitch(0.0)
                                }
                            } else {
                                if (i > firstShootIndex && i < endShootIndex) {
                                    points[i].setGimbalPitch(preGimbalPitch)
                                } else {
                                    points[i].setGimbalPitch(0.0)
                                }
                                Log.i(TAG, "通道拍照调整航点" + i + "云台角度");
                            }
                        } else {
                            if (i > firstShootIndex && i < endShootIndex) {
                                points[i].setGimbalPitch(preGimbalPitch)
                            } else {
                                points[i].setGimbalPitch(0.0)
                            }
                        }
                    } else {
                        if (!points[i].useOriginalGimbalPitch) {
                            if (i > firstShootIndex && i < endShootIndex) {
                                points[i].setGimbalPitch(nextGimbalPitch)
                            } else {
                                points[i].setGimbalPitch(0.0)
                            }
                            Log.i(TAG, "调整航点" + i + "云台角度为" + nextGimbalPitch)
                        } else {
                            if (i > firstShootIndex && i < endShootIndex) {
                                points[i].setGimbalPitch(nextGimbalPitch)
                            } else {
                                points[i].setGimbalPitch(0.0)
                            }
                            Log.i(TAG, "通道拍照调整航点" + i + "云台角度");
                        }
                    }
                } else {
                    val nextGimbalPitch = getPreOrNextShotGimbal(points, i, false)
                    if (nextGimbalPitch == null) {
                        val preGimbalPitch = getPreOrNextShotGimbal(points, i, true)
                        if (preGimbalPitch != null) {
                            if (!points[i].useOriginalGimbalPitch) {
                                Log.i(TAG, "调整航点" + i + "云台角度为" + preGimbalPitch)
                                points[i].setGimbalPitch(preGimbalPitch)
                            } else {
                                Log.i(TAG, "放弃调整航点" + i + "云台角度");
                            }
                        }
                    } else {
                        if (!points[i].useOriginalGimbalPitch) {
                            points[i].setGimbalPitch(nextGimbalPitch)
                            Log.i(TAG, "调整航点" + i + "云台角度为" + nextGimbalPitch)
                        } else {
                            Log.i(TAG, "放弃调整航点" + i + "云台角度");
                        }
                    }
                }
            }
        }
        val fixedMergedPoints = ArrayList<PointSimpleData>()

        for (i in points.indices) {
            val pointData = points[i]
            if (pointData.merged) {
                //对于合并的单点多拍点位，只保留第一个点位，后续的点位信息合并到第一个点位的subList
                Log.i(TAG, "航点" + i + "被合并了")
                continue
            }

            //开始录像
//            if (recordVideoEnable) {
//                if (i == 0) {
//                    pointData.actionType = 1
//                }
//            }
            nextHead = null

            //最多支持单点4张照片，将nextHead取值在这里设置
            /*if (i < points.size - 1) {
                val nextPoint = points[i + 1]
                if (isSamePosition(pointData, nextPoint) && nextPoint.shoot) {
                    pointData.merged = true
                    nextPoint.merged = true
                    pointData.subPointList = ArrayList()
                    pointData.subPointList.add(nextPoint)
                    pointData.photoCountOfThisPoint =
                        pointData.photoCountOfThisPoint + 1
                    if (i < points.size - 2) {
                        val nextNextPoint = points[i + 2]
                        if (isSamePosition(pointData, nextNextPoint) && nextNextPoint.shoot) {
                            nextNextPoint.merged = true
                            pointData.subPointList.add(nextNextPoint)
                            pointData.photoCountOfThisPoint =
                                pointData.photoCountOfThisPoint + 1
                            nextPoint.photoCountOfThisPoint =
                                nextPoint.photoCountOfThisPoint + 1
                            if (i < points.size - 3) {
                                val nextNextNextPoint = points[i + 3]
                                if (isSamePosition(
                                        pointData,
                                        nextNextNextPoint
                                    ) && nextNextNextPoint.shoot
                                ) {
                                    nextNextNextPoint.merged = true
                                    pointData.subPointList.add(nextNextNextPoint)
                                    pointData.photoCountOfThisPoint =
                                        pointData.photoCountOfThisPoint + 1
                                    nextPoint.photoCountOfThisPoint =
                                        nextPoint.photoCountOfThisPoint + 1
                                    nextNextPoint.photoCountOfThisPoint =
                                        nextNextPoint.photoCountOfThisPoint + 1
                                    if (i < points.size - 4) {
                                        val nextNextNextNextPoint = points[i + 4]
                                        nextHead =
                                            if (nextNextNextNextPoint.adjustedHead != null) nextNextNextNextPoint.adjustedHead else nextNextNextNextPoint.head
                                    }
                                } else {
                                    nextHead =
                                        if (nextNextNextPoint.adjustedHead != null) nextNextNextPoint.adjustedHead else nextNextNextPoint.head
                                }
                            }
                        } else {
                            nextHead =
                                if (nextNextPoint.adjustedHead != null) nextNextPoint.adjustedHead else nextNextPoint.head
                        }
                    }
                } else {
                    nextHead =
                        if (nextPoint.adjustedHead != null) nextPoint.adjustedHead else nextPoint.head
                }
            }*/

            if (pointData.shoot) {
                if (pointData.head != null) {
                    pointData.head =
                        Math.round(if (pointData.adjustedHead != null) pointData.adjustedHead else pointData.head)
                            .toDouble()
                    if (i < points.size - 1) {
                        nextHead =
                            if (points[i + 1].adjustedHead != null) points[i + 1].adjustedHead else points[i + 1].head
                        if (nextHead == null) {
                            nextHead = 0.0
                            Log.i(TAG, (i + 1).toString() + "航点机头角度为空，设置为0")
                        }
                        pointData.isClockWise = getTurnMode(
                            pointData.head.toInt(), (nextHead!!).roundToInt().toInt()
                        )
                    } else {
                        pointData.isClockWise = true
                    }
                }
                if (fastModeEnable) {
                    // 开启了纠偏，并且目标在可识别范围内
                    if (rectifyEnable && CheckClient.tto(pointData.devicePartName) != -1) {
                        if (aeEnable) {
                            pointData.waitTimeBeforeShoot =
                                AETime + RectifyTime + DetectTime * 2
                        } else {
                            pointData.waitTimeBeforeShoot = RectifyTime + DetectTime * 2
                        }
                    } else {
                        if (aeEnable) {
                            pointData.waitTimeBeforeShoot = AETime + 1150;
                        } else {
                            pointData.waitTimeBeforeShoot = RectifyTime
                        }
                    }
                } else {
                    if (rectifyEnable) {
                        if (CheckClient.tto(pointData.devicePartName) != -1) {
                            pointData.waitTimeBeforeShoot = 2500
                        } else {
                            pointData.waitTimeBeforeShoot = RectifyTime
                        }
                    } else {
                        if (aeEnable) {
                            pointData.waitTimeBeforeShoot = AETime + 1150;
                        } else {
                            pointData.waitTimeBeforeShoot = RectifyTime
                        }
                    }
                }
            } else {
                if (pointData.head != null) {
                    pointData.head =
                        Math.round(if (pointData.adjustedHead != null) pointData.adjustedHead else pointData.head)
                            .toDouble()
                    if (i < points.size - 1) {
                        nextHead =
                            if (points[i + 1].adjustedHead != null) points[i + 1].adjustedHead else points[i + 1].head
                        if (nextHead == null) {
                            Log.i(TAG, (i + 1).toString() + "航点机头角度为空，设置为0")
                            nextHead = 0.0
                        }
                        pointData.isClockWise = getTurnMode(
                            pointData.head.toInt(), Math.round(
                                nextHead!!
                            ).toInt()
                        )
                    }
                }
            }

            //结束录像
//            if (recordVideoEnable) {
//                if (i == points.size - 1) {
//                    pointData.actionType = 2
//                }
//            }

            fixedMergedPoints.add(pointData)
        }
        if (fixedMergedPoints.size < 2) {
            return "调整后的航点信息航点数过少，无法加载"
        }

        Log.i(TAG, "调整后的航点信息，数量为  " + fixedMergedPoints.size)
        for (c in fixedMergedPoints.indices) {
            fixedMergedPoints[c].relativeAlt = fixedMergedPoints[c].alt - groundAlt;
            Log.i(
                TAG, "调整后的航点信息,序号" + c +
                        " : " + GsonUtil.toPrettyFormat(fixedMergedPoints[c])
            )
        }
        for (c in fixedMergedPoints.indices) {
            if (TextUtils.equals("安全点", fixedMergedPoints[c].devicePartName)) {
                Log.i(
                    TAG,
                    "调整后的航点信息,序号   安全点信息" + c + " : " + fixedMergedPoints[c].alt
                )
            }
        }
        isUploaded.set(false)
        isStarted.set(false)
        canUploadMission = false;
        isUploadingMission = false;
        pointSimpleDataList.clear()
        pointSimpleDataList.addAll(points)
        missionId = UUID.randomUUID().toString()
            .replace("-", "_")
        AiriaThreadPoolManager.execute {
            kmzPath = TowerKmzUtil.createKmz(
                Environment.getExternalStorageDirectory().absolutePath +
                        "/fczw/kmz",
                null,
                fixedMergedPoints,
                true,
                missionId, flyAlt, velocity.toDouble(),
                isHeadAlongWayLine, isGimbalAlongWayLine,
                needAIContrast, needThermal, "noAction", false
            )

            if (kmzPath != null) {
                missionId = File(kmzPath).name.replace(".kmz", "")
                canUploadMission = true;
                waypointMissionCallback?.onLoadSucceed()
//            if (waypointMissionExecuteState == WaypointMissionExecuteState.READY) {
                uploadMission()
//            }
            } else {
                waypointMissionCallback?.onCommandFail("Kmz航迹生成失败")
            }
        }
        return null
    }

    fun handleMergedPoint() {
        if (0 <= reachIndex && pointSimpleDataList != null && reachIndex < pointSimpleDataList.size - 1) {
            val currentPointSimpleData = pointSimpleDataList[reachIndex]
            if (currentPointSimpleData.merged
                && currentPointSimpleData.shotCount < currentPointSimpleData.photoCountOfThisPoint
                && pointSimpleDataList[reachIndex + 1].merged
                && currentPointSimpleData.isTooCloseTo(pointSimpleDataList[reachIndex + 1])
            ) {
                if (needAIContrast) {
                    actualExcessPhotoCount++;
                    Log.i(TAG_2, "AI对比：单点多拍的点位，处理第" + actualExcessPhotoCount + "张照片")
                    if (actualExcessPhotoCount % 2 == 0) {
                        currentPointSimpleData.shotCount = currentPointSimpleData.shotCount + 1
                        updateWpProgress(reachIndex + 1)
                        excessPhotoCount = actualExcessPhotoCount / 2
                        Log.i(TAG_2, "AI对比：单点多拍的点位，处理第" + excessPhotoCount + "张照片")
                        AiriaThreadPoolManager.execute {
                            handleMissionReachPointProgress(true)
                        }
                    }
                } else {
                    currentPointSimpleData.shotCount = currentPointSimpleData.shotCount + 1
                    updateWpProgress(reachIndex + 1)
                    excessPhotoCount++
                    Log.i(TAG_2, "单点多拍的点位，处理第" + excessPhotoCount + "张照片")
                    AiriaThreadPoolManager.execute {
                        handleMissionReachPointProgress(true)
                    }
                }
            }
        }
    }

    public fun uploadMission() {
        if (!isUploadingMission && !isUploaded.get()) {
            Log.i(TAG, "pushKMZFileToAircraft id = $missionId, kmzPath = $kmzPath ")
            isUploadingMission = true;
            waypointMissionManager?.pushKMZFileToAircraft(
                kmzPath, object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
                    override fun onProgressUpdate(progress: Double?) {
                        progress?.let {
                            var t = pointSimpleDataList.size
                            Log.i(TAG, "pushKMZFileToAircraft progress $progress total $t")
                            var p = Math.min((t * progress / 100.0).toInt(), t - 1)
                            waypointMissionCallback?.uploadProgressChange(p, t)
                        }
                    }

                    override fun onFailure(error: IDJIError) {
                        waypointMissionCallback?.onCommandFail("航迹上传失败，$error")
                    }

                    override fun onSuccess() {
                        Log.i(TAG, "pushKMZFileToAircraft succeed ")
                        isUploaded.set(true)
                        waypointMissionCallback?.onUploadSucceed(missionId)

                        //启动任务前需等待
                        AiriaThreadPoolManager.execute(Runnable {
                            try {
                                Thread.sleep(5000)
                            } catch (e: Exception) {

                            }
                            waypointMissionCallback?.onReadyForStart()
                        })

                    }
                })
            resetReachIndex()
        }
    }

    fun startMission(missionId: String) {
        resetCameraParam()
        waypointMissionManager?.startMission(missionId,
            object : CommonCallbacks.CompletionCallback {
                override fun onFailure(error: IDJIError) {
                    val errorDescription = "航线任务$missionId 启动失败，$error "
                    Log.e(TAG, errorDescription)
                    if (waypointMissionCallback != null) {
                        waypointMissionCallback!!.onCommandFail(errorDescription)
                    }
                }

                override fun onSuccess() {
                    Log.i(TAG, " 航线任务$missionId 启动成功")
                    if (waypointMissionCallback != null) {
                        waypointMissionCallback!!.onStartSucceed()
                    }
                    haveFinishMission = false;
                    startWatchingRtk()
                }
            })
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
//                        if (waypointMissionCallback != null) {
//                            waypointMissionCallback!!.onPauseSucceed()
//                        }
                        isPausingMission.set(false);
                    }

                    override fun onFailure(error: IDJIError) {
                        val errorDescription = "航线任务暂停失败，$error"
                        Log.e(TAG, errorDescription)
                        if (waypointMissionCallback != null) {
                            waypointMissionCallback!!.onCommandFail(errorDescription)
                        }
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
                        manualPause = false;
                        Log.i(TAG, " 航线任务继续成功")
                        if (waypointMissionCallback != null) {
                            waypointMissionCallback!!.onResumeSucceed()
                        }
                        isResumingMission.set(false)
                    }

                    override fun onFailure(error: IDJIError) {
                        val errorDescription = "航线任务继续失败，$error"
                        Log.e(TAG, errorDescription)
                        if (waypointMissionCallback != null) {
                            waypointMissionCallback!!.onCommandFail(errorDescription)
                        }
                        isResumingMission.set(false)
                    }
                })
            }
        }
    }


    fun stopMissionForDetour(missionId: String) {
        if (pointSimpleDataList != null && !pointSimpleDataList.isEmpty()) {
            tmpPointListForDetour.clear();
            tmpReachIndexForDetour = reachIndex + 1;
            if (-1 < tmpReachIndexForDetour && tmpReachIndexForDetour < pointSimpleDataList.size) {
                for (i in tmpReachIndexForDetour until pointSimpleDataList.size) {
                    tmpPointListForDetour.add(pointSimpleDataList.get(i))
                }
            }
            tmpTaskDataBeanList = ArrayList()
            currentTaskDataBeans?.let { tmpTaskDataBeanList?.addAll(it) }
        }
        waypointMissionManager?.stopMission(missionId, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, " 航线任务停止成功")
                if (waypointMissionCallback != null) {
                    waypointMissionCallback!!.onStopSucceed()
                }
            }

            override fun onFailure(error: IDJIError) {
                val errorDescription = "航线任务停止失败，$error"
                Log.e(TAG, errorDescription)
                if (waypointMissionCallback != null) {
                    waypointMissionCallback!!.onCommandFail(errorDescription)
                }
            }
        })
    }

    @RequiresApi(Build.VERSION_CODES.N)
    fun resumeMissionForDetour(): String? {
        if (tmpPointListForDetour == null || tmpPointListForDetour.size < 1) {
            Log.i(TAG, "绕障的续飞航迹为空")
            return "无法绕障,绕障航线为空";
        }
        tmpPointListForDetour.removeIf { pointSimpleData -> "绕障过渡点".equals(pointSimpleData.devicePartName) }
        var prePoint = tmpPointListForDetour.get(0).copy;
        var safeOnePoint = PointSimpleData();
        safeOnePoint.shoot = false
        safeOnePoint.head = AiriaDroneStatus.getDroneStatus().aircraftYaw
        safeOnePoint.lat = AiriaDroneStatus.getDroneStatus().latitude
        safeOnePoint.lon = AiriaDroneStatus.getDroneStatus().longitude
        safeOnePoint.alt =
            if (AiriaDroneStatus.getDroneStatus().absolutAlt == null) (AiriaDroneStatus.getDroneStatus().relativeAlt + 5) else (AiriaDroneStatus.getDroneStatus().absolutAlt + 5);
        safeOnePoint.devicePartName = "绕障过渡点"

        tmpPointListForDetour.add(0, safeOnePoint)
//        if (tmpPointListForDetour.size == 1) {

        prePoint.shoot = false;
        prePoint.devicePartName = "绕障过渡点"
        prePoint.alt = safeOnePoint.alt;
        if (!isSamePosition(safeOnePoint, prePoint)) {
            tmpPointListForDetour.add(1, prePoint)
        }
//        }
        return loadWayPoints(
            tmpPointListForDetour,
            tmpTaskDataBeanList,
            groundAlt.toFloat(),
            AiriaDroneStatus.getDroneStatus().aircraftYaw.toInt(),
            tmpFlySpeed,
            isRectifyEnable,
            -1,
            fastModeEnable,
            recordVideoEnable,
            aeEnable,
            spotCheck,
            auto_rtl,
            useNpu,
            AiriaDroneStatus.getDroneStatus().relativeAlt + 5,
            defectEnable,
            usePwModel,
            false, false, false, false, tongdaoTask
        )
    }

    fun stopMission(missionId: String) {
        if (TextUtils.isEmpty(missionId)) {
            Log.i(TAG, " 航线任务无法停止，missionId为空")
            return
        }
        waypointMissionManager?.stopMission(missionId, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, " 航线任务停止成功")
                if (waypointMissionCallback != null) {
                    waypointMissionCallback!!.onStopSucceed()
                }
                instance.missionId = "";
            }

            override fun onFailure(error: IDJIError) {
                val errorDescription = "航线任务停止失败，$error"
                Log.e(TAG, errorDescription)
                if (waypointMissionCallback != null) {
                    waypointMissionCallback!!.onCommandFail(errorDescription)
                }
            }
        })
    }

    fun notifyMissionStopped(){
        Log.i(TAG, " 通知任务结束 "+missionId + ",missionState:" + missionState)
        if (TextUtils.isEmpty(missionId)) {
            Log.i(TAG, " 无法通知航线任务停止，missionId为空")
            return
        }
//        missionId="";//航线停止成功再置空
        AiriaThreadPoolManager.execute(Runnable {
            try {
                Thread.sleep(2000)
                Log.i(TAG, " 通知任务结束，missionState:" + missionState)
                if (!missionState.equals("任务暂停中") && !missionState.equals("任务进行中") && !missionState.equals("任务恢复中")) {
                    if (waypointMissionCallback != null) {
                        waypointMissionCallback!!.onMissionFinish("根据飞行状态推断航线任务已退出")
                    }
                }
            } catch (e: InterruptedException) {
                e.printStackTrace()
            }
        })

    }

    fun isGimbalOK(gimbalPitch: Double): Boolean {
        if (pointSimpleDataList != null && !pointSimpleDataList.isEmpty()) {
            if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                Log.i(
                    TAG,
                    "云台当前角度" + gimbalPitch + "，目标角度" + pointSimpleDataList[reachIndex].gimbalPitch
                )
                return pointSimpleDataList[reachIndex].shoot &&
                        Math.abs(gimbalPitch - pointSimpleDataList[reachIndex].gimbalPitch) < 5
            }
        }
        return false
    }

    fun isHeadOK(head: Double): Boolean {
        if (pointSimpleDataList != null && !pointSimpleDataList.isEmpty()) {
            if (-1 < reachIndex && reachIndex < pointSimpleDataList.size) {
                Log.i(
                    TAG,
                    "机头当前角度" + head + "，目标角度" + pointSimpleDataList[reachIndex].head
                )
                var diss = head - pointSimpleDataList[reachIndex].head
                if (Math.abs(diss) > 180) {
                    diss = 360 - Math.abs(diss)
                }
                return pointSimpleDataList[reachIndex].shoot && Math.abs(diss) < 5
            }
        }
        return false
    }

    companion object {
        //是否测试调光,测试时为true  ,正常为false，通过配置调光模式，增加演示对比效果
        val isTestTG: Boolean = false
        var paused: Boolean = false
            get() {
                return instance.waypointMissionExecuteState == WaypointMissionExecuteState.INTERRUPTED;
            }

        val instance = WayPointKit()

        public fun isSamePosition(p1: PointSimpleData?, p2: PointSimpleData?): Boolean {
            return p1 != null && p2 != null && GpsUtils.distance(
                p1.lat,
                p1.lon,
                p2.lat,
                p2.lon
            ) <= 0.5 && Math.abs(p1.alt - p2.alt) <= 0.5
        }


        private fun addShootPoint(
            towerShotStrategy: TowerShotStrategy?,
            pointSimpleDataList: MutableList<PointSimpleData>,
            pf: PointSimpleData,
            devicePartName: String
        ) {
            if (towerShotStrategy != null && towerShotStrategy.towerSideShotCount > 1) {
                pf.devicePartName = devicePartName + "1"
                val step = (-24f / towerShotStrategy.towerSideShotCount).toDouble()
                for (i in 1 until towerShotStrategy.towerSideShotCount) {
                    val simpleData = pf.copy
                    simpleData.gimbalPitch = pf.gimbalPitch + i * step
                    simpleData.devicePartName = devicePartName + (i + 1)
                    pointSimpleDataList.add(simpleData)
                }
            } else {
                pf.devicePartName = devicePartName
            }
        }

        @JvmStatic
        fun getClosePwPoints(pointSimpleData: PointSimpleData): List<PointSimpleData> {
            return getClosePwPoints(pointSimpleData, null)
        }

        @JvmStatic
        fun getClosePwPoints(
            pointSimpleData: PointSimpleData,
            towerShotStrategy: TowerShotStrategy?
        ): List<PointSimpleData> {
            val pointSimpleDataList: MutableList<PointSimpleData> = ArrayList()
            pointSimpleDataList.add(pointSimpleData.copy)
            pointSimpleDataList[pointSimpleDataList.size - 1].devicePartName = "塔头上侧"
            val head = pointSimpleData.head
            var sidePitchAngle = -60.0
            if (towerShotStrategy != null && !towerShotStrategy.flyDown) {
                sidePitchAngle = -70.0
            }

            if (towerShotStrategy == null || towerShotStrategy.shootRight) {
                val pr = getP(
                    pointSimpleData, null, getFixAngle(head - 270),
                    sidePitchAngle, getFixAngle(head - 270) - 180, 2.1
                )
                pointSimpleDataList.add(pr)
                addShootPoint(towerShotStrategy, pointSimpleDataList, pr, "塔头右侧")
            }

            if (towerShotStrategy == null || towerShotStrategy.shootFront) {
                val pf = getP(
                    pointSimpleData, null, head, sidePitchAngle,
                    head - 180, 2.1
                )
                pointSimpleDataList.add(pf)
                addShootPoint(towerShotStrategy, pointSimpleDataList, pf, "塔头前侧")
            }
            if (towerShotStrategy == null || towerShotStrategy.shootLeft) {
                val pl = getP(
                    pointSimpleData, null, getFixAngle(head - 90), sidePitchAngle,
                    getFixAngle(head - 90) - 180, 2.1
                )
                pointSimpleDataList.add(pl)
                addShootPoint(towerShotStrategy, pointSimpleDataList, pl, "塔头左侧")
            }
            if (towerShotStrategy == null || towerShotStrategy.shootBack) {
                val pb = getP(
                    pointSimpleData, null, getFixAngle(head - 180), sidePitchAngle,
                    getFixAngle(head - 180) - 180, 2.1
                )
                pointSimpleDataList.add(pb)
                addShootPoint(towerShotStrategy, pointSimpleDataList, pb, "塔头后侧")
            }
            if (towerShotStrategy == null || towerShotStrategy.shootNextTower) {
                val pn = getP(
                    pointSimpleData, 1.0, getFixAngle(head - 180), sidePitchAngle,
                    getFixAngle(head - 180) - 180, 2.1
                )
                pn.devicePartName = "通道"
                pointSimpleDataList.add(pn)
            }
            return pointSimpleDataList
        }

        @JvmStatic
        fun getDiagonalClosePwPoints(
            pointSimpleData: PointSimpleData, towerShotStrategy: TowerShotStrategy?,
            lineTowerTaskData: LineTowerTaskData, isTowerNoOrderIncreasing: Boolean
        ): List<PointSimpleData> {
            val pointSimpleDataList: MutableList<PointSimpleData> = ArrayList()
            if (towerShotStrategy != null && !towerShotStrategy.jump) {
                pointSimpleDataList.add(pointSimpleData.copy)
                pointSimpleDataList[pointSimpleDataList.size - 1].devicePartName = "塔顶位置"
                val currentHead = pointSimpleData.head
                val currentAntiHead = if (currentHead >= 0) currentHead - 180 else currentHead + 180
                var nextTowerDirectionAngle = currentHead
                var nextAntiAngle = currentAntiHead
                var preTowerDirectionAngle = currentAntiHead
                var preAntiAngle = currentHead
                if (towerShotStrategy.towerType == TowerType.nai_zhang_ta.towerType || towerShotStrategy.towerType == TowerType.zhuan_jiao_ta.towerType) {
                    if (lineTowerTaskData.nextTowerDirectionAngle > -199) {
                        nextTowerDirectionAngle = lineTowerTaskData.nextTowerDirectionAngle
                        nextAntiAngle =
                            if (nextTowerDirectionAngle >= 0) nextTowerDirectionAngle - 180 else nextTowerDirectionAngle + 180
                    }
                    if (lineTowerTaskData.preTowerDirectionAngle > -199) {
                        preTowerDirectionAngle = lineTowerTaskData.preTowerDirectionAngle
                        preAntiAngle =
                            if (preTowerDirectionAngle >= 0) preTowerDirectionAngle - 180 else preTowerDirectionAngle + 180
                    }
                }
                Log.i(
                    instance.TAG, "getDiagonalClosePwPoints currentHead:$currentHead " +
                            "currentAntiHead:$currentAntiHead nextTowerDirectionAngle:$nextTowerDirectionAngle " +
                            "preTowerDirectionAngle:$preTowerDirectionAngle"
                )
                val shotDistanceToTowerInM = 2.7
                val pr1 =
                    getP(
                        pointSimpleData,
                        null,
                        getFixAngle(currentHead - 180),
                        if (towerShotStrategy.towerType == TowerType.zhi_xian_ta.towerType) -45.0 else -60.0,
                        currentHead,
                        shotDistanceToTowerInM
                    )
                pr1.devicePartName = "塔头"
                pointSimpleDataList.add(pr1)

                val pr2 =
                    getP(
                        pointSimpleData,
                        null,
                        getFixAngle(currentHead - 180),
                        if (towerShotStrategy.towerType == TowerType.zhi_xian_ta.towerType) -40.0 else -50.0,
                        currentHead,
                        shotDistanceToTowerInM * 2
                    )
                pr2.devicePartName = "塔全貌"
                pointSimpleDataList.add(pr2)
                val keypointGimbalPitch: Double = if (!towerShotStrategy.flyDown) -70.0 else -60.0
                //默认以左前侧来初步计算
                //diffHeadDaoXianSlopAngle获取机头朝向和下基塔方向在平面上的角度差，x轴正方向0度，y轴正方向90度
                var diffHeadDaoXianSlopAngle: Double = TowerAngleSlopDegreeHandler.getInstance()
                    .getSlopeAngleFromHeadAndDirection(currentHead, nextTowerDirectionAngle)
                //diffHeadAntiDaoXianSlopAngle获取机头朝向和上基塔反方向在平面上的角度差
                var diffHeadAntiDaoXianSlopAngle: Double = TowerAngleSlopDegreeHandler.getInstance()
                    .getSlopeAngleFromHeadAndDirection(currentHead, preAntiAngle)
                //diffDaoXianAntiSlopAngle获取下基塔方向和上基塔反方向在平面上的角度差
                var diffDaoXianAntiSlopAngle: Double = TowerAngleSlopDegreeHandler.getInstance()
                    .getSlopeAngleFromHeadAndDirection(nextTowerDirectionAngle, preAntiAngle)
                //默认以机头方向往左转60度飞，如果导线朝向在机头方向的左侧，则按照导线的航向角往左60度飞行
                var headToPosition: Double = TowerAngleSlopDegreeHandler.getInstance()
                    .getFixedIncludedAngle(currentHead - 60)
                var headToShotKeyPoint: Double = TowerAngleSlopDegreeHandler.getInstance()
                    .getFixedIncludedAngle(currentHead + 120)
                val moveDistanceInMeters: Double = shotDistanceToTowerInM * 1.5
                //如果上基塔反方向在机头朝向的左侧，则往左前侧飞时需要先旋转机头至上基塔反方向，再根据上基塔反方向计算飞行方向角度
                if (abs(diffHeadAntiDaoXianSlopAngle) > 90) {
                    headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(preAntiAngle - 60)
                    headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(preAntiAngle + 120)
                }
                //如果下基塔方向在机头朝向的左侧，则往左前侧飞时需要先旋转机头至下基塔方向，再根据下基塔方向计算飞行方向角度
                if (abs(diffHeadDaoXianSlopAngle) > 90) {
                    headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(nextTowerDirectionAngle - 60)
                    headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(nextTowerDirectionAngle + 120)
                }
                //如果上基塔反方向在下基塔方向的左侧，则往左前侧飞时需要先旋转机头至上基塔反方向，再根据上基塔反方向计算飞行方向角度
                if (abs(diffDaoXianAntiSlopAngle) > 90) {
                    headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(preAntiAngle - 60)
                    headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(preAntiAngle + 120)
                }
                //左前侧点位
                if (towerShotStrategy.shootLeftFront) {
                    val pr3 = getP(
                        pointSimpleData, null, headToPosition,
                        keypointGimbalPitch, headToShotKeyPoint, moveDistanceInMeters
                    )
                    pr3.devicePartName = "左侧绝缘子横担"
                    if (towerShotStrategy.towerType == TowerType.zhi_xian_ta.towerType) {
                        pr3.cameraSource = CameraVideoStreamSourceType.ZOOM_CAMERA.name
                        pr3.focalLength = 48
                    }
                    pointSimpleDataList.add(pr3)
                    addShootPoint(towerShotStrategy, pointSimpleDataList, pr3, "左侧绝缘子横担")

                    val pr4 = getP(
                        pointSimpleData, 0.2, headToPosition,
                        -20.0, preTowerDirectionAngle - 10, moveDistanceInMeters
                    )
                    pr4.devicePartName =
                        if (isTowerNoOrderIncreasing) "小号侧通道" else "大号侧通道"
                    pointSimpleDataList.add(pr4)
                }
                //右后侧点位
                if (towerShotStrategy.shootRightBack) {
                    diffHeadDaoXianSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(currentAntiHead, preTowerDirectionAngle)
                    diffHeadAntiDaoXianSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(currentAntiHead, nextAntiAngle)
                    diffDaoXianAntiSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(preTowerDirectionAngle, nextAntiAngle)
                    headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(currentAntiHead - 60)
                    headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(currentAntiHead + 120)
                    if (abs(diffHeadAntiDaoXianSlopAngle) > 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextAntiAngle - 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextAntiAngle + 120)
                    }
                    if (abs(diffHeadDaoXianSlopAngle) > 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(preTowerDirectionAngle - 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(preTowerDirectionAngle + 120)
                    }
                    if (abs(diffDaoXianAntiSlopAngle) > 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextAntiAngle - 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextAntiAngle + 120)
                    }

                    val pr5 = getP(
                        pointSimpleData, null, headToPosition,
                        keypointGimbalPitch, headToShotKeyPoint, moveDistanceInMeters
                    )
                    pr5.devicePartName = "右侧绝缘子横担"
                    if (towerShotStrategy.towerType == TowerType.zhi_xian_ta.towerType) {
                        pr5.cameraSource = CameraVideoStreamSourceType.ZOOM_CAMERA.name
                        pr5.focalLength = 48
                    }
                    pointSimpleDataList.add(pr5)
                    addShootPoint(towerShotStrategy, pointSimpleDataList, pr5, "右侧绝缘子横担")

                    val pr6 = getP(
                        pointSimpleData, 0.2, headToPosition,
                        -20.0, nextTowerDirectionAngle - 10, moveDistanceInMeters
                    )
                    pr6.devicePartName =
                        if (isTowerNoOrderIncreasing) "大号侧通道" else "小号侧通道"
                    pointSimpleDataList.add(pr6)
                }
                //右前侧点位
                if (towerShotStrategy.shootRightFront) {
                    diffHeadDaoXianSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(currentHead, nextTowerDirectionAngle)
                    diffHeadAntiDaoXianSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(currentHead, preAntiAngle)
                    diffDaoXianAntiSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(nextTowerDirectionAngle, preAntiAngle)
                    headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(currentHead + 60)
                    headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(currentHead - 120)
                    if (abs(diffHeadAntiDaoXianSlopAngle) < 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(preAntiAngle + 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(preAntiAngle - 120)
                    }
                    if (abs(diffHeadDaoXianSlopAngle) < 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextTowerDirectionAngle + 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextTowerDirectionAngle - 120)
                    }
                    if (abs(diffDaoXianAntiSlopAngle) < 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(preAntiAngle + 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(preAntiAngle - 120)
                    }

                    val pr3 = getP(
                        pointSimpleData, null, headToPosition,
                        keypointGimbalPitch, headToShotKeyPoint, moveDistanceInMeters
                    )
                    pr3.devicePartName = "右侧绝缘子横担"
                    if (towerShotStrategy.towerType == TowerType.zhi_xian_ta.towerType) {
                        pr3.cameraSource = CameraVideoStreamSourceType.ZOOM_CAMERA.name
                        pr3.focalLength = 48
                    }
                    pointSimpleDataList.add(pr3)
                    addShootPoint(towerShotStrategy, pointSimpleDataList, pr3, "右侧绝缘子横担")

                    val pr4 = getP(
                        pointSimpleData,
                        0.2, headToPosition,
                        -20.0,
                        preTowerDirectionAngle + 10,
                        moveDistanceInMeters
                    )
                    pr4.devicePartName =
                        if (isTowerNoOrderIncreasing) "小号侧通道" else "大号侧通道"
                    pointSimpleDataList.add(pr4)
                }
                //左后侧点位
                if (towerShotStrategy.shootLeftBack) {
                    diffHeadDaoXianSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(currentAntiHead, preTowerDirectionAngle)
                    diffHeadAntiDaoXianSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(currentAntiHead, nextAntiAngle)
                    diffDaoXianAntiSlopAngle = TowerAngleSlopDegreeHandler.getInstance()
                        .getSlopeAngleFromHeadAndDirection(preTowerDirectionAngle, nextAntiAngle)
                    headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(currentAntiHead + 60)
                    headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                        .getFixedIncludedAngle(currentAntiHead - 120)
                    if (abs(diffHeadAntiDaoXianSlopAngle) < 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextAntiAngle + 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextAntiAngle - 120)
                    }
                    if (abs(diffHeadDaoXianSlopAngle) < 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(preTowerDirectionAngle + 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(preTowerDirectionAngle - 120)
                    }
                    if (abs(diffDaoXianAntiSlopAngle) < 90) {
                        headToPosition = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextAntiAngle + 60)
                        headToShotKeyPoint = TowerAngleSlopDegreeHandler.getInstance()
                            .getFixedIncludedAngle(nextAntiAngle - 120)
                    }
                    val pr5 = getP(
                        pointSimpleData, null, headToPosition,
                        keypointGimbalPitch, headToShotKeyPoint, moveDistanceInMeters
                    )
                    pr5.devicePartName = "左侧绝缘子横担"
                    if (towerShotStrategy.towerType == TowerType.zhi_xian_ta.towerType) {
                        pr5.cameraSource = CameraVideoStreamSourceType.ZOOM_CAMERA.name
                        pr5.focalLength = 48
                    }
                    pointSimpleDataList.add(pr5)
                    addShootPoint(towerShotStrategy, pointSimpleDataList, pr5, "左侧绝缘子横担")

                    val pr6 = getP(
                        pointSimpleData, 0.2, headToPosition,
                        -20.0, nextTowerDirectionAngle + 10, moveDistanceInMeters
                    )
                    pr6.devicePartName =
                        if (isTowerNoOrderIncreasing) "大号侧通道" else "小号侧通道"
                    pointSimpleDataList.add(pr6)
                }
            }

            return pointSimpleDataList
        }

        @JvmStatic
        fun getA(flat: Double, flon: Double, tlat: Double, tlon: Double): Double {
            return Geodetic2DArc(
                Geodetic2DPoint(
                    Longitude(flon, Angle.DEGREES),
                    Latitude(flat, Angle.DEGREES)
                ),
                Geodetic2DPoint(
                    Longitude(tlon, Angle.DEGREES),
                    Latitude(tlat, Angle.DEGREES)
                )
            )
                .forwardAzimuth.inDegrees()
        }

        /*
        angle: 目标点位对于当前点位的机头角度值
        head : 目标点位到达后的机头角度值
         */
        fun getP(
            p: PointSimpleData,
            addAlt: Double?,
            angle: Double,
            pitch: Double,
            head: Double,
            distance: Double
        ): PointSimpleData {
            Log.i(
                instance.TAG,
                "getP p: $p addAlt: $addAlt angle: $angle pitch: $pitch head: $head distance:$distance"
            )
            val geodetic2DPoint: Geodetic2DPoint = Geodetic2DArc(
                Geodetic2DPoint(Longitude(p.lon, 1), Latitude(p.lat, 1)),
                distance, Angle(angle, 1)
            ).point2
            val simpleData = p.copy
            if (addAlt != null) {
                simpleData.alt = simpleData.alt + addAlt
                simpleData.gimbalPitch = -22.0
            } else {
                simpleData.gimbalPitch = pitch
            }
            simpleData.head = getFixAngle(head)
            simpleData.lat = geodetic2DPoint.latitudeAsDegrees
            simpleData.lon = geodetic2DPoint.longitudeAsDegrees
            return simpleData
        }

        fun getFixAngle(x: Double): Double {
            if (x > 180) {
                return x - 360
            }
            return if (x < -180) {
                x + 360
            } else x
        }

        fun resumeMission() {
            instance.resumeMission();
        }

        fun pauseMission(manual: Boolean) {
            instance.pauseMission(manual)
        }

        fun stopMission() {
            instance.stopMission(instance.missionId);
        }

        var isInMission: Boolean = false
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


        // 角度标准化函数（转换到[-180°, 180°]范围）
        fun normalizeAngle(angle: Double): Double {
            var normalized = angle % 360.0
            if (normalized >= 180.0) normalized -= 360.0
            if (normalized < -180.0) normalized += 360.0
            return normalized
        }


        /**
         * 计算两个方位角的中线角度（支持跨360度边界的角度处理）
         * @param angleA 角度A（北0度，东90度，西-90度，南±180度）
         * @param angleB 角度B（同上）
         * @param isInner true返回夹角内中线，false返回中线的反向角度
         * @return 标准化后的中线角度（范围[-180°, 180°]）
         */
        fun calculateBisectAngle(angleA: Double, angleB: Double, isInner: Boolean): Double {
            // 标准化输入角度
            val a = normalizeAngle(angleA)
            val b = normalizeAngle(angleB)
            val diff = abs(abs(a - b) - 180)
            if(diff<5){
                val bisectAngle = normalizeAngle(a + 90.0)
                Log.i(instance.TAG,
                    "计算中线角度: 两个角度几乎完全相反，计算中线角度 返回${bisectAngle}"
                )
                return bisectAngle  // 任意方向，这里取原角度+90°作为中线
            }
            // 转换为弧度计算向量和
            val aRad = Math.toRadians(a)
            val bRad = Math.toRadians(b)
            val sumX = Math.cos(aRad) + Math.cos(bRad)  // x轴分量和（东方向为x正方向）
            val sumY = Math.sin(aRad) + Math.sin(bRad)  // y轴分量和（北方向为y正方向）

            // 处理特殊情况：两个角度完全相反（和向量为零）
            if ((sumX == 0.0 && sumY == 0.0)) {
                val bisectAngle = normalizeAngle(a + 90.0)
                Log.i(instance.TAG,
                    "计算中线角度: 两个角度几乎完全相反，计算中线角度 返回${bisectAngle}"
                )
                return bisectAngle  // 任意方向，这里取原角度+90°作为中线
            }

            // 计算中线角度（向量和的方向角）
            var bisectAngle = Math.toDegrees(Math.atan2(sumY, sumX))
            bisectAngle = normalizeAngle(bisectAngle)
            Log.i(
                instance.TAG,
                "计算中线角度: 角度A=$a 角度B=$b 向量和=(x=$sumX, y=$sumY) 中线角度=$bisectAngle"
            )
            // 处理外中线（取反方向）
            if (!isInner) {
                bisectAngle = normalizeAngle(bisectAngle + 180.0)
            }

            return bisectAngle
        }

        /**
         * 计算符合条件的方向角度
         * @param a 角度值1（正北0度，正东90度，正西-90度，正南±180度）
         * @param b 角度值2（同上）
         * @param isLeft true返回左方角度，false返回右方角度
         * @return 符合条件的角度值（角度差≤90度时返回，否则返回null）
         */
        fun getDirectionAngle(a: Double, b: Double, isLeft: Boolean): Double {

            val normA = normalizeAngle(a)
            val normB = normalizeAngle(b)
            val minDiff = normalizeAngle(normA - normB)
//
//            // 角度差超过90度时返回null
//            if (minDiff > 90.0) {
//                Log.w(instance.TAG, "角度差超过90度，a=$a b=$b 标准化后=$normA/$normB 最小夹角=$minDiff")
//                return null
//            }

            // 根据方向选择角度（左方取较小值，右方取较大值）
            return if (isLeft) {
                if (minDiff < 0) normA else normB
            } else {
                if (minDiff < 0) normB else normA

            }
        }


        @JvmStatic
        public fun getDiagonalShotPoint(
            basePoint: PointSimpleData,
            strategy: TowerShotStrategy,
            angles: BaseAngles,
            config: DiagonalShotConfig,
            keypointGimbalPitch: Double,
            isLeft: Boolean,
            isFront: Boolean
        ): PlanPoint {
            val baseDirection =
                if (isFront) getDirectionAngle(
                    angles.nextTowerDirectionAngle,
                    angles.preAntiAngle,
                    isLeft
                ) else getDirectionAngle(
                    angles.preTowerDirectionAngle,
                    angles.nextAntiAngle,
                    !isLeft
                )

            // 计算拍摄点位置和朝向
            var direction = if ((isFront && isLeft) || (!isFront && !isLeft)) 1 else -1
            var headToPosition =
                normalizeAngle(baseDirection + direction * (-config.daoXianAngleOffset))
            var headToShotKeyPoint =
                normalizeAngle(baseDirection + direction * (180 - config.daoXianAngleOffset))

            // 添加绝缘子横担拍摄点
            val shotPoint = getP(
                basePoint,
                null,
                headToPosition,
                keypointGimbalPitch,
                headToShotKeyPoint,
                config.moveDistanceInMeters
            )
            return PlanPoint(
                shotPoint.lat,
                shotPoint.lon,
                headToPosition,
                headToShotKeyPoint,
                config.moveDistanceInMeters
            );
        }

        /**
         * 判断第二个角度是否在第一个角度的左侧（逆时针方向）
         * @param angleA 基准角度（北0度，东90度，西-90度，南±180度）
         * @param angleB 待判断角度（同上）
         * @return true: angleB在angleA左侧（逆时针方向）；false: 在右侧（顺时针方向）
         */
        fun isAngleOnLeft(angleA: Double, angleB: Double): Boolean {
            // 角度标准化函数（转换到[-180°, 180°]范围）

            // 标准化输入角度
            val a = normalizeAngle(angleA)
            val b = normalizeAngle(angleB)

            // 计算原始差值（可能超过360°）
            var diff = b - a

            // 调整差值到[-180°, 180°)范围内
            if (diff > 180.0) diff -= 360.0
            else if (diff <= -180.0) diff += 360.0

            // 差值小于0表示逆时针方向（左侧）
            return diff < 0
        }

        @JvmStatic
        public fun getMiddlePoint(
            basePoint: PointSimpleData,
            strategy: TowerShotStrategy,
            angles: BaseAngles,
            config: DiagonalShotConfig,
            keypointGimbalPitch: Double,
            isLeft: Boolean
        ): PlanPoint {
            // 计算上一个塔方向和下一个塔方向的夹角
            val bisectAngle = calculateBisectAngle(
                angles.nextTowerDirectionAngle,
                angles.preTowerDirectionAngle,
                true
            )
            // 计算中间方向的角度
            val middleAngle = if (isAngleOnLeft(angles.nextTowerDirectionAngle, bisectAngle)) {
                if (isLeft) bisectAngle else bisectAngle + 180
            } else {
                if (isLeft) bisectAngle + 180 else bisectAngle
            }

            // 计算拍摄点的朝向和位置
            val headToPosition = normalizeAngle(middleAngle)
            val headToShotKeyPoint = normalizeAngle(middleAngle + 180)

            // 添加绝缘子横担拍摄点
            val shotPoint = getP(
                basePoint,
                null,
                headToPosition,
                keypointGimbalPitch,
                headToShotKeyPoint,
                config.moveDistanceInMeters
            )
            return PlanPoint(
                shotPoint.lat,
                shotPoint.lon,
                headToPosition,
                headToShotKeyPoint,
                config.moveDistanceInMeters
            );
        }

    }
}