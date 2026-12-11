package com.airia.drone.core

import android.text.TextUtils
import android.util.SparseArray
import com.airia.drone.callback.DroneActionCallback
import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.data.AiriaRcStickMoveData
import com.airia.drone.payload.core.PlReader
import com.fczw.aipatrol.data.PsdkData
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.rtk.CoordinateSystem
import dji.sdk.keyvalue.key.*
import dji.sdk.keyvalue.value.common.EmptyMsg
import dji.sdk.keyvalue.value.flightcontroller.*
import dji.sdk.keyvalue.value.mop.PipelineDeviceType
import dji.sdk.keyvalue.value.mop.TransmissionControlType
import dji.sdk.keyvalue.value.rtkbasestation.RTKReferenceStationSource
import dji.sdk.keyvalue.value.rtkbasestation.RTKServiceState
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.DJIPipeLineError
import dji.v5.common.error.IDJIError
import dji.v5.et.*
import dji.v5.manager.aircraft.perception.PerceptionManager
import dji.v5.manager.aircraft.perception.listener.PerceptionInformationListener
import dji.v5.manager.aircraft.rtk.RTKCenter
import dji.v5.manager.aircraft.rtk.RTKLocationInfoListener
import dji.v5.manager.aircraft.rtk.RTKSystemStateListener
import dji.v5.manager.aircraft.rtk.network.INetworkServiceInfoListener
import dji.v5.manager.aircraft.rtk.station.ConnectedRTKStationInfo
import dji.v5.manager.aircraft.rtk.station.ConnectedRTKStationInfoListener
import dji.v5.manager.aircraft.virtualstick.VirtualStickManager
import dji.v5.manager.interfaces.IRTKCenter
import dji.v5.manager.mop.DataResult
import dji.v5.manager.mop.Pipeline
import dji.v5.manager.mop.PipelineManager
import dji.v5.ux.accessory.RTKUtil
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

object AiriaFlightController {

    private object holder {

    }

    private const val TAG = "Patrol@AiriaFlightController"
    private const val TAG_RTK = "Patrol@RTK"
    private var mRtk: IRTKCenter? = null
    private val isFcInit = AtomicBoolean(false)
    val droneActionCallbackSparseArray: SparseArray<DroneActionCallback> =
        SparseArray<DroneActionCallback>()
    private val rtkLocationInfoCallbackSparseArray: SparseArray<RTKLocationInfoListener> =
        SparseArray<RTKLocationInfoListener>()
    private val rtkSystemStateCallbackSparseArray: SparseArray<RTKSystemStateListener> =
        SparseArray<RTKSystemStateListener>()
    private val networkServiceStateCallbackSparseArray: SparseArray<INetworkServiceInfoListener> =
        SparseArray<INetworkServiceInfoListener>()

    private var currentSpeedLevel: Double = 0.7
    private var speedControlOn = false

    private var onVirtualStickEnabledListener: (() -> Unit)? = null

    fun setOnVirtualStickEnabledListener(listener: (() -> Unit)?) {
        onVirtualStickEnabledListener = listener
    }

    private val FlightControllerKeyKeyConnection = FlightControllerKey.KeyConnection.create()
    private val FlightControllerKeyKeyAircraftLocation3D =
        FlightControllerKey.KeyAircraftLocation3D.create()
    private val FlightControllerKeyKeyAltitude = FlightControllerKey.KeyAltitude.create()
    private val FlightControllerKeyKeyAreMotorsOn = FlightControllerKey.KeyAreMotorsOn.create()
    private val RemoteControllerKeyKeyBatteryInfo = RemoteControllerKey.KeyBatteryInfo.create()
    private val RemoteControllerKeyKeyFlightModeSwitchState =
        RemoteControllerKey.KeyFlightModeSwitchState.create()
    private val FlightControllerKeyKeyRemoteControllerFlightMode =
        FlightControllerKey.KeyRemoteControllerFlightMode.create()
    private val RemoteControllerKeyKeyGoHomeButtonDown =
        RemoteControllerKey.KeyGoHomeButtonDown.create()
    private val RemoteControllerKeyKeyCustomButton2Down =
        RemoteControllerKey.KeyCustomButton2Down.create()
    private val RemoteControllerKeyKeyCustomButton3Down =
        RemoteControllerKey.KeyCustomButton3Down.create()
    private val RemoteControllerKeyKeyCustomButton1Down =
        RemoteControllerKey.KeyCustomButton1Down.create()
    private val RemoteControllerKeyKeyControlMode = RemoteControllerKey.KeyControlMode.create()
    private val RemoteControllerKeyKeyStickLeftHorizontal =
        RemoteControllerKey.KeyStickLeftHorizontal.create()
    private val RemoteControllerKeyKeyStickLeftVertical =
        RemoteControllerKey.KeyStickLeftVertical.create()
    private val RemoteControllerKeyKeyStickRightHorizontal =
        RemoteControllerKey.KeyStickRightHorizontal.create()
    private val RemoteControllerKeyKeyStickRightVertical =
        RemoteControllerKey.KeyStickRightVertical.create()
    private val FlightControllerKeyKeyIsFlying = FlightControllerKey.KeyIsFlying.create()
    private val FlightControllerKeyKeyFCFlightMode = FlightControllerKey.KeyFCFlightMode.create()
    private val FlightControllerKeyKeyAircraftAttitude =
        FlightControllerKey.KeyAircraftAttitude.create()
    private val FlightControllerKeyKeyAircraftVelocity =
        FlightControllerKey.KeyAircraftVelocity.create()
    private val RtkMobileStationKeyKeyRTKTakeoffAltitudeInfo =
        RtkMobileStationKey.KeyRTKTakeoffAltitudeInfo.create()
    private val RtkMobileStationKeyKeyRTKSatelliteCount =
        RtkMobileStationKey.KeyRTKSatelliteCount.create()
    private val ProductKeyKeyFirmwareVersion = ProductKey.KeyFirmwareVersion.create()
    private val FlightControllerKeyKeyFirmwareVersion =
        FlightControllerKey.KeyFirmwareVersion.create()
    private val FlightControllerKeyKeySerialNumber = FlightControllerKey.KeySerialNumber.create()
    private val FlightControllerKeyKeyCompassCalibrationStatus =
        FlightControllerKey.KeyCompassCalibrationStatus.create()
    private val AirLinkKeyKeyVideoDataRate = AirLinkKey.KeyVideoDataRate.create()
    private val AirLinkKeyKeyFrequencyInterference = AirLinkKey.KeyFrequencyInterference.create()
    private val FlightControllerKeyKeyStartGoHome = FlightControllerKey.KeyStartGoHome.create()
    private val FlightControllerKeyKeyStopGoHome = FlightControllerKey.KeyStopGoHome.create()
    private val FlightControllerKeyKeyStopLanding = FlightControllerKey.KeyStopAutoLanding.create()
    private val FlightControllerKeyKeyGoHomeHeight = FlightControllerKey.KeyGoHomeHeight.create()
    private val FlightControllerKeyKeyStartTakeoff = FlightControllerKey.KeyStartTakeoff.create()
    private val BatteryKeyKeyChargeRemainingInPercent =
        BatteryKey.KeyChargeRemainingInPercent.create()
    private val AirLinkKeyKeySignalQuality = AirLinkKey.KeySignalQuality.create()
    private val FlightControllerKeyKeyWindSpeed = FlightControllerKey.KeyWindSpeed.create()
    private val FlightControllerKeyKeyHomeLocation = FlightControllerKey.KeyHomeLocation.create()
    private val FlightControllerKeyKeyAircraftTotalFlightDuration =
        FlightControllerKey.KeyAircraftTotalFlightDuration.create()
    private val FlightControllerKeyKeyAircraftTotalFlightDistance =
        FlightControllerKey.KeyAircraftTotalFlightDistance.create()
    private val FlightControllerKeyKeyAircraftTotalFlightTimes =
        FlightControllerKey.KeyAircraftTotalFlightTimes.create()
    private val FlightControllerKeyKeyDistanceLimitEnabled =
        FlightControllerKey.KeyDistanceLimitEnabled.create()
    private val FlightControllerKeyKeyDistanceLimit = FlightControllerKey.KeyDistanceLimit.create()
    private val FlightControllerKeyKeyGoHomeStatus = FlightControllerKey.KeyGoHomeStatus.create()
    private val KeyLowBatteryRTHEnabledStatus = FlightControllerKey.KeyLowBatteryRTHEnabled.create()
    private val KeyFlightControlCurrentAuthority =
        FlightControllerKey.KeyFlightControlCurrentAuthority.create()
    private val KeyFlightControlAuthorityChangeReason =
        FlightControllerKey.KeyFlightControlAuthorityChangeReason.create()
    private val perceptionInformationListener = PerceptionInformationListener {
        AiriaDroneStatus.copyAircraftPerceptionInfo(it)
    }

    private val KeyToFOcclusionWarningEnable =
        FlightAssistantKey.KeyToFOcclusionWarningEnable.create()

    private val AirLinkKeyKeyUpLinkQualityRaw = AirLinkKey.KeyUpLinkQualityRaw.create()

    private val AirLinkKeyKeyDownLinkQualityRaw = AirLinkKey.KeyDownLinkQualityRaw.create()


    val bagHead = 26


    private val data_write = ByteArray(65535)

    //private var executorService: ExecutorService = AiriaThreadPoolManager.getExecutorService(1, "read")
    private var executorServiceWrite: ExecutorService =
        AiriaThreadPoolManager.getExecutorService(1, "write")
    private var executorServiceW: ExecutorService =
        AiriaThreadPoolManager.getExecutorService(1, "W")

    val write_id = 4399


    private var pipelineWrite: Pipeline? = null

    private var isMopConnectWrite = false

    private var mop_bagid: Long = 0

    private val MopSendMaxLength = 1024


    private fun release() {
        try {
            FlightControllerKeyKeyConnection.cancelListen(holder)
            FlightControllerKeyKeyAircraftLocation3D.cancelListen(holder)
            FlightControllerKeyKeyAltitude.cancelListen(holder)
            FlightControllerKeyKeyAreMotorsOn.cancelListen(holder)
            RemoteControllerKeyKeyBatteryInfo.cancelListen(holder)
            RemoteControllerKeyKeyFlightModeSwitchState.cancelListen(holder)
            FlightControllerKeyKeyRemoteControllerFlightMode.cancelListen(holder)
            RemoteControllerKeyKeyGoHomeButtonDown.cancelListen(holder)
            RemoteControllerKeyKeyCustomButton2Down.cancelListen(holder)
            RemoteControllerKeyKeyCustomButton3Down.cancelListen(holder)
            RemoteControllerKeyKeyCustomButton1Down.cancelListen(holder)
            RemoteControllerKeyKeyControlMode.cancelListen(holder)
            RemoteControllerKeyKeyStickLeftHorizontal.cancelListen(holder)
            RemoteControllerKeyKeyStickLeftVertical.cancelListen(holder)
            RemoteControllerKeyKeyStickRightHorizontal.cancelListen(holder)
            RemoteControllerKeyKeyStickRightVertical.cancelListen(holder)
            FlightControllerKeyKeyIsFlying.cancelListen(holder)
            FlightControllerKeyKeyFCFlightMode.cancelListen(holder)
            FlightControllerKeyKeyAircraftAttitude.cancelListen(holder)
            FlightControllerKeyKeyAircraftVelocity.cancelListen(holder)
            RtkMobileStationKeyKeyRTKTakeoffAltitudeInfo.cancelListen(holder)
            RtkMobileStationKeyKeyRTKSatelliteCount.cancelListen(holder)
            ProductKeyKeyFirmwareVersion.cancelListen(holder)
            FlightControllerKeyKeyFirmwareVersion.cancelListen(holder)
            FlightControllerKeyKeySerialNumber.cancelListen(holder)
            FlightControllerKeyKeyCompassCalibrationStatus.cancelListen(holder)
            AirLinkKeyKeyVideoDataRate.cancelListen(holder)
            BatteryKeyKeyChargeRemainingInPercent.cancelListen(holder)
            AirLinkKeyKeyFrequencyInterference.cancelListen(holder)
            FlightControllerKeyKeyStartGoHome.cancelListen(holder)
            FlightControllerKeyKeyStopGoHome.cancelListen(holder)
            FlightControllerKeyKeyStopLanding.cancelListen(holder)
            FlightControllerKeyKeyGoHomeHeight.cancelListen(holder)
            FlightControllerKeyKeyStartTakeoff.cancelListen(holder)
            AirLinkKeyKeySignalQuality.cancelListen(holder)
            FlightControllerKeyKeyWindSpeed.cancelListen(holder)
            FlightControllerKeyKeyHomeLocation.cancelListen(holder)
            FlightControllerKeyKeyAircraftTotalFlightDuration.cancelListen(holder)
            FlightControllerKeyKeyAircraftTotalFlightDistance.cancelListen(holder)
            FlightControllerKeyKeyAircraftTotalFlightTimes.cancelListen(holder)
            FlightControllerKeyKeyDistanceLimitEnabled.cancelListen(holder)
            FlightControllerKeyKeyDistanceLimit.cancelListen(holder)
            FlightControllerKeyKeyGoHomeStatus.cancelListen(holder)
            KeyLowBatteryRTHEnabledStatus.cancelListen(holder)
            KeyFlightControlCurrentAuthority.cancelListen(holder)
            KeyFlightControlAuthorityChangeReason.cancelListen(holder)
            PerceptionManager.getInstance()
                .removePerceptionInformationListener(perceptionInformationListener)
            AirLinkKeyKeyUpLinkQualityRaw.cancelListen(holder)
            AirLinkKeyKeyDownLinkQualityRaw.cancelListen(holder)
            KeyToFOcclusionWarningEnable.cancelListen(holder)
        } catch (e: Exception) {
            Log.printErrStackTrace(TAG, e, "AiriaFlightController release")
        }
    }

    fun setDroneActionCallback(key: Int, droneActionCallback: DroneActionCallback?) {
        if (droneActionCallback != null) {
            droneActionCallbackSparseArray.append(key, droneActionCallback)
        } else {
            droneActionCallbackSparseArray.remove(key)
        }
    }

    fun setRTKLocationInfoCallback(key: Int, callback: RTKLocationInfoListener?) {
        if (callback != null) {
            rtkLocationInfoCallbackSparseArray.append(key, callback)
        } else {
            rtkLocationInfoCallbackSparseArray.remove(key)
        }
    }

    fun setRTKSystemStateCallback(key: Int, callback: RTKSystemStateListener?) {
        if (callback != null) {
            rtkSystemStateCallbackSparseArray.append(key, callback)
        } else {
            rtkSystemStateCallbackSparseArray.remove(key)
        }
    }

    @JvmStatic
    fun setNetworkServiceStateCallback(key: Int, callback: INetworkServiceInfoListener?) {
        if (callback != null) {
            networkServiceStateCallbackSparseArray.append(key, callback)
        } else {
            networkServiceStateCallbackSparseArray.remove(key)
        }
    }

    private val rtkLocationInfoListener: RTKLocationInfoListener = RTKLocationInfoListener {
        AiriaDroneStatus.copyRtkInfo(it);
    }

    private var rtkSystemStateListener: RTKSystemStateListener = RTKSystemStateListener {
        AiriaDroneStatus.copyRtkSystemInfo(it)
    }


    private val networkServiceInfoListener: INetworkServiceInfoListener =
        object : INetworkServiceInfoListener {
            override fun onServiceStateUpdate(state: RTKServiceState?) {
                state?.let {
                    AiriaDroneStatus.copyRtkNetWork(it)
                    try {
                        if (networkServiceStateCallbackSparseArray.size() > 0) {
                            for (i in 0 until networkServiceStateCallbackSparseArray.size()) {
                                networkServiceStateCallbackSparseArray.valueAt(i)
                                    .onServiceStateUpdate(it)
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }

            override fun onErrorCodeUpdate(code: IDJIError?) {
                code?.let {
                    Log.e(TAG, "rtk网络数据错误，" + it.errorCode())
                }
            }
        }

    private val connectedRTKStationInfoListener: ConnectedRTKStationInfoListener =
        object : ConnectedRTKStationInfoListener {
            override fun onUpdate(newValue: ConnectedRTKStationInfo?) {
                Log.i(TAG, " ConnectedRTKStationInfo onUpdate: $newValue ")
            }
        }

    val isPressingGoHome = AtomicBoolean(false);
    fun startDeterminateGoHomeOrNot(isPressingGoHome: AtomicBoolean) {
        if (isPressingGoHome.get()) {
            AiriaThreadPoolManager.execute(Runnable {
                Log.i(TAG, "返航键按下了")
                var count = 0;
                while (isPressingGoHome.get()) {
                    try {
                        if (count > 30) {
                            startGoHome();
                            break;
                        }
                        Thread.sleep(50)
                        count++;
                    } catch (e: InterruptedException) {
                        break;
                    }
                }
            })
        }
    }

    @JvmStatic
    fun init() {
        if (isFcInit.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(Runnable {
                release()
                while (true) {
                    try {
                        Thread.sleep(330)
                        Log.d(TAG, "wait flightController available")
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        Log.e(TAG, "wait flightController available interrupt")
                        isFcInit.set(false)
                        return@Runnable
                    }
                    if (FlightControllerKeyKeyConnection.get() == true) {
                        //注意，根据测试发现这里不能立即进行后续的状态监听，需要等待。否则会有部分接口未能正确执行
                        try {
                            Thread.sleep(1000)
                        } catch (e: Exception) {
                            Thread.currentThread().interrupt()
                            Log.e(TAG, "wait flightController init interrupt")
                            isFcInit.set(false)
                            return@Runnable
                        }
                        break
                    }
                }

                Log.i(TAG, "监听飞控状态")
                FlightControllerKeyKeyAircraftLocation3D.listen(holder, getOnce = true, onChange = {
                    AiriaDroneStatus.copyDroneLocation(it)
                })
                FlightControllerKeyKeyAltitude.listen(holder, getOnce = true, onChange = {
                    AiriaDroneStatus.copyDroneRelativeAlt(it)
                })
                FlightControllerKeyKeyAreMotorsOn.listen(holder, getOnce = true, onChange = {
                    try {
                        if (it == true && !AiriaDroneStatus.getDroneStatus().armed) {
                            if (droneActionCallbackSparseArray.size() > 0) {
                                for (i in 0 until droneActionCallbackSparseArray.size()) {
                                    droneActionCallbackSparseArray.valueAt(i).motorStart()
                                }
                            }
                        } else if (it == false && AiriaDroneStatus.getDroneStatus().armed) {
                            if (droneActionCallbackSparseArray.size() > 0) {
                                for (i in 0 until droneActionCallbackSparseArray.size()) {
                                    droneActionCallbackSparseArray.valueAt(i).motorOff()
                                }
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    AiriaDroneStatus.copyMotorState(it)
                })

                RemoteControllerKeyKeyBatteryInfo.listen(holder, getOnce = true, onChange = {
                    it?.let {
                        AiriaDroneStatus.copyRcBattery(it?.batteryPercent);
                    }
                })
                RemoteControllerKeyKeyFlightModeSwitchState.listen(holder,
                    getOnce = true,
                    onChange = {
                        it?.let {
                            AiriaDroneStatus.copyRCFlightSwitchMode(it)
                        }
                    })


                FlightControllerKeyKeyRemoteControllerFlightMode.listen(holder,
                    getOnce = true,
                    onChange = {
                        it?.let {
                            AiriaDroneStatus.copyRemoteControllerFlightMode(it)
                        }
                    })
                KeyFlightControlCurrentAuthority.listen(holder, getOnce = true, onChange = {
                    it?.let {
                        AiriaDroneStatus.copyFlightControlCurrentAuthority(it)
                    }
                })
                KeyFlightControlAuthorityChangeReason.listen(holder, getOnce = true, onChange = {
                    it?.let {
                        AiriaDroneStatus.copyFlightControlAuthorityChangeReason(it)
                    }
                })

                KeyToFOcclusionWarningEnable.listen(holder, getOnce = true, onChange = {
                    it?.let {
                        AiriaDroneStatus.copyToFOcclusionWarningEnable(it)
                    }
                })

                RemoteControllerKeyKeyGoHomeButtonDown.listen(holder, onChange = {
                    it?.let {
                        // TODO: 监控返航键按下，并根据按下的持续时间判断是否返航，暂时不生效。
                        isPressingGoHome.set(it)
//                        startDeterminateGoHomeOrNot(isPressingGoHome)
                    }
                })

                //todo 给采点模式使用，用于采集安全点或过度点
                RemoteControllerKeyKeyCustomButton2Down.listen(holder, onChange = {
                    it?.let {
                        Log.i(TAG, " c2 按下了 $it")
                        if (it) {
                            if (droneActionCallbackSparseArray.size() > 0) {
                                for (i in 0 until droneActionCallbackSparseArray.size()) {
                                    droneActionCallbackSparseArray.valueAt(i).onCB2Down()
                                }
                            }
                        }
                    }
                })
                RemoteControllerKeyKeyCustomButton3Down.listen(holder, onChange = {
                    it?.let {
                        Log.i(TAG, " c3 按下了 $it")
                        if (it) {
                            if (droneActionCallbackSparseArray.size() > 0) {
                                for (i in 0 until droneActionCallbackSparseArray.size()) {
                                    droneActionCallbackSparseArray.valueAt(i).onCB3Down()
                                }
                            }
                        }
                    }
                })
                RemoteControllerKeyKeyCustomButton1Down.listen(holder, onChange = {
                    it?.let {
                        Log.i(TAG, " c1 按下了 $it")
                        if (it) {
                            if (droneActionCallbackSparseArray.size() > 0) {
                                for (i in 0 until droneActionCallbackSparseArray.size()) {
                                    droneActionCallbackSparseArray.valueAt(i).onCB1Down()
                                }
                            }
                        }
                    }
                })
                refreshStickControlMode()
                RemoteControllerKeyKeyStickLeftHorizontal.listen(holder, onChange = {
                    it?.let { AiriaRcStickMoveData.getInstance().leftH = it.toFloat(); }
                })

                RemoteControllerKeyKeyStickLeftVertical.listen(holder, onChange = {
                    it?.let { AiriaRcStickMoveData.getInstance().leftV = it.toFloat(); }
                })

                RemoteControllerKeyKeyStickRightHorizontal.listen(holder, onChange = {
                    it?.let { AiriaRcStickMoveData.getInstance().rightH = it.toFloat(); }
                })

                RemoteControllerKeyKeyStickRightVertical.listen(holder, onChange = {
                    it?.let { AiriaRcStickMoveData.getInstance().rightV = it.toFloat(); }
                })

                FlightControllerKeyKeyIsFlying.listen(holder, onChange = {
                    AiriaDroneStatus.copyFlying(it)
                })
                FlightControllerKeyKeyFCFlightMode.listen(holder, onChange = {
                    AiriaDroneStatus.copyFlightMode(it)
                })
                FlightControllerKeyKeyAircraftAttitude.listen(holder, onChange = {
                    AiriaDroneStatus.copyAircraftAttitude(it)
                })
                FlightControllerKeyKeyAircraftVelocity.listen(holder, onChange = {
                    AiriaDroneStatus.copyAircraftVelocity3D(it)
                })
                mRtk = RTKCenter.getInstance()
                if (mRtk != null) {
                    Log.i(TAG, "监听RTK状态")
                    RtkMobileStationKeyKeyRTKTakeoffAltitudeInfo.listen(
                        holder,
                        getOnce = true,
                        onChange = {
                            AiriaDroneStatus.copyTakeoffAlt(it)
                        })

                    mRtk?.removeRTKLocationInfoListener(rtkLocationInfoListener)
                    mRtk?.addRTKLocationInfoListener(rtkLocationInfoListener)
                    mRtk?.removeRTKSystemStateListener(rtkSystemStateListener)
                    mRtk?.addRTKSystemStateListener(rtkSystemStateListener)
                    Log.i(TAG, "监听RTK网络状态")
                    mRtk?.qxrtkManager?.removeNetworkRTKServiceInfoListener(
                        networkServiceInfoListener
                    )
                    mRtk?.qxrtkManager?.addNetworkRTKServiceInfoListener(
                        networkServiceInfoListener
                    )
                    mRtk?.cmccrtkManager?.removeNetworkRTKServiceInfoListener(
                        networkServiceInfoListener
                    )
                    mRtk?.cmccrtkManager?.addNetworkRTKServiceInfoListener(
                        networkServiceInfoListener
                    )
                    RtkMobileStationKeyKeyRTKSatelliteCount.listen(holder, onChange = {
                        AiriaDroneStatus.copyRTKSatelliteCount(it)
                    })
//                    if (!BuildConfig.DEBUG) {
//                        try {
//                            Thread.sleep(5000)
//                            Log.d(TAG, "wait flightController available")
//                        } catch (e: InterruptedException) {
//                            Thread.currentThread().interrupt()
//                            isFcInit.set(false)
//                            return@Runnable
//                        }
//                        startDJINetWorkRtk()
//                    }
                }


                BatteryKeyKeyChargeRemainingInPercent.listen(holder, getOnce = true, onChange = {
                    AiriaDroneStatus.copyBatteryChargeRemainingInPercent(it)
                })

                ProductKeyKeyFirmwareVersion.get(onSuccess = {
                    AiriaDroneStatus.copyFv(it ?: "")
                }, onFailure = {
                    Log.i(TAG, "FirmwareVersion 获取失败," + it.errorCode())
                })
                FlightControllerKeyKeyFirmwareVersion.listen(holder, getOnce = true, onChange = {
                    AiriaDroneStatus.copyFcFirmwareVersion(it)
                })
                FlightControllerKeyKeySerialNumber.get(onSuccess = {
                    AiriaDroneStatus.copySn(it ?: "")
                }, onFailure = {
                    Log.i(TAG, "SN 获取失败," + it.errorCode())
                })

                FlightControllerKeyKeyCompassCalibrationStatus.listen(holder, onChange = {
                    AiriaDroneStatus.copyCompassCalibrationState(it)
                })

                AirLinkKeyKeyVideoDataRate.listen(holder, onChange = {
                    it?.let {
                        AiriaDroneStatus.copyVideoDataRate(it)
                    }
                })
                AirLinkKeyKeyFrequencyInterference.listen(holder) {
                    AiriaDroneStatus.copyFrequencyInterference(it)
                }
                AirLinkKeyKeySignalQuality.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copySignalQuality(it)
                    }
                }
                FlightControllerKeyKeyWindSpeed.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copyWindSpeed(it)
                    }
                }
                FlightControllerKeyKeyHomeLocation.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copyHomeLocation(it)
                    }
                }
                FlightControllerKeyKeyAircraftTotalFlightDuration.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copyAircraftTotalFlightDuration(it)
                    }
                }
                FlightControllerKeyKeyAircraftTotalFlightDistance.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copyAircraftTotalFlightDistance(it)
                    }
                }
                FlightControllerKeyKeyAircraftTotalFlightTimes.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copyAircraftTotalFlightTimes(it)
                    }
                }
                FlightControllerKeyKeyDistanceLimitEnabled.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copyAircraftDistanceLimitEnabled(it)
                    }
                }
                FlightControllerKeyKeyDistanceLimit.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copyAircraftDistanceLimit(it)
                    }
                }
                PerceptionManager.getInstance()
                    .addPerceptionInformationListener(perceptionInformationListener)
                FlightControllerKeyKeyGoHomeStatus.listen(this) {
                    it?.let {
                        AiriaDroneStatus.copyGoHomeState(it)
                    }
                }
                KeyLowBatteryRTHEnabledStatus.listen(this) {
                    it?.let {
                        Log.e("Patrol@BatterySettingsFragment", "  " + it)
                        Log.i("智能返航开启状态", "  " + it)
                    }
                }
                AirLinkKeyKeyUpLinkQualityRaw.listen(holder, onChange = {
                    it?.let {
                        AiriaDroneStatus.copyUpLinkQualityRaw(it)
                    }
                })
                AirLinkKeyKeyDownLinkQualityRaw.listen(holder, onChange = {
                    it?.let {
                        AiriaDroneStatus.copyDownLinkQualityRaw(it)
                    }
                })
                isFcInit.set(false)
            })
        }
    }


    fun resumeWriteConnect(boolean: Boolean) {
        executorServiceWrite.execute {
            while (boolean) {
                //Log.i(TAG_flyline, " 正在重新连接！！！ ")
                val error = PipelineManager.getInstance().connectPipeline(
                    write_id,
                    PipelineDeviceType.ONBOARD,
                    TransmissionControlType.STABLE
                )
                if (error == null) {
                    //Log.i(TAG_flyline, "Connect Success $write_id")
                    Thread.sleep(500)
                    isMopConnectWrite = true
                    pipelineWrite = PipelineManager.getInstance().pipelines[write_id]
                    readDataStable(write_id)
                    isMopConnectWrite = false
                } else {
                    Thread.sleep(500)
                    isMopConnectWrite = false
                    Log.i(TAG, "Connect Fail:$error")
                }

                //Log.i(TAG_flyline, "添加$write_id 端口" + PipelineManager.getInstance().pipelines.keys)
            }
            Thread.sleep(20)

        }
    }

    fun readDataStable(id: Int) {
        var needBreak = false
        while (true) {
            //Log.i(TAG_flyline, "readDataStable")
            val currentTime = System.currentTimeMillis()
            val result = pipelineWrite?.readData(data_write) ?: DataResult()
            val len = result.length
            //Log.i(TAG_flyline, " 有效长度$len " + " 耗时 " + (System.currentTimeMillis() - currentTime))
            if (len > 0) {
                //var time = "Receive time：${getTimeNow()}"
                Log.i(
                    TAG,
                    "收到MOP有效数据长度：$len" + "  " + /*bytesToHexStringNoReverse(data_write.copyOfRange(0, len)) +*/ " 耗时 " + (System.currentTimeMillis() - currentTime)
                )
                //getStringParse(data_write.copyOfRange(0, len), "MOP")
                try {
                    PlReader.parseData(data_write.copyOfRange(0, len))
                } catch (e: Exception) {
                    e.printStackTrace()
                    Log.i(
                        TAG,
                        "当前字段解析失败" + e.message  /*+ bytesToHexStringNoReverse(data_write.copyOfRange(0, len))*/
                    )
                }

            } else if (len == 0) {
                Log.e(TAG, "can not read anything $id")
            } else {
                Log.e(TAG, "mop error，result=$result")
                if (!result.error.errorCode().equals(DJIPipeLineError.TIMEOUT)) {
                    Log.i(TAG, "没超时$id" + DJIPipeLineError.TIMEOUT)
                    //resumeWriteConnect(true)
                    //disconnectMop()
                    needBreak = true
                }
            }
            Thread.sleep(20)
            if (needBreak) {
                break
            }
        }
    }

    /**
     * 命令类型和命令内容合并
     * bytes:命令类型
     * bytes2:命令内容
     */
    @JvmStatic
    @JvmOverloads
    fun getDocTypeAndBagContent(
        doctypeMain: ByteArray,
        bagcontent: ByteArray? = null,
        isShowToast: Boolean = true
    ) {
        Log.i(
            TAG,
            " 发送命令：${bytesToHexStringNoReverse(doctypeMain)} 内容为：${
                if (bagcontent == null) "空" else getString(
                    bagcontent,
                    "UTF-8"
                )
            }"
        )
        var doctype = reverseByteArray(doctypeMain)
        var requestAll = ArrayList<PsdkData>()
        var totalbagconcent: ByteArray
        if (bagcontent == null) {
            totalbagconcent = doctype
            Log.i(TAG, " getDocTypeAndBagContent 当前请求只包含请求头")
        } else {
            totalbagconcent = ByteArray(doctype.size + bagcontent.size)
            System.arraycopy(doctype, 0, totalbagconcent, 0, doctype.size)
            System.arraycopy(bagcontent, 0, totalbagconcent, doctype.size, bagcontent.size)
        }

        if (totalbagconcent.size < MopSendMaxLength) {
            val psdkData1 = PsdkData()
            psdkData1.setBagnum(0)
            psdkData1.setBagid(mop_bagid)
            psdkData1.setBaglength(bagHead + totalbagconcent.size)
            psdkData1.bagcontent = totalbagconcent
            requestAll.add(psdkData1)
            mop_bagid++
        } else {
            val count = totalbagconcent.size / MopSendMaxLength + 1
            for (j in 0 until count) {
                Log.i(TAG, "第几个子包 $j")
                val psdkData1 = PsdkData()
                psdkData1.setBagnum(count)
                psdkData1.setBagid(mop_bagid)
                if (j == count - 1) {
                    psdkData1.setBaglength(bagHead + totalbagconcent.size - j * (MopSendMaxLength - bagHead))
                    psdkData1.bagcontent = totalbagconcent.copyOfRange(
                        j * (MopSendMaxLength - bagHead),
                        totalbagconcent.size
                    )
                } else {
                    psdkData1.setBaglength(MopSendMaxLength)
                    psdkData1.bagcontent = totalbagconcent.copyOfRange(
                        j * (MopSendMaxLength - bagHead),
                        (j + 1) * (MopSendMaxLength - bagHead)
                    )
                }
                psdkData1.setBagoffest(j)
                requestAll.add(psdkData1)
                mop_bagid++
            }
        }
        //sendObsdkOrPsdkMsg(requestAll)
        for (i in requestAll) {
            sendData(end(i.getall()), isShowToast)
        }
    }

    fun end(stringBytes: ByteArray): ByteArray {
        val nullTerminatedBytes = ByteArray(stringBytes.size + 1)
        System.arraycopy(stringBytes, 0, nullTerminatedBytes, 0, stringBytes.size)
        nullTerminatedBytes[stringBytes.size] = 0
        return nullTerminatedBytes
    }

    @JvmStatic
    fun bytesToHexStringNoReverse(bytes: ByteArray): String {
        val hexStringBuilder = java.lang.StringBuilder()
        for (b in bytes) {
            hexStringBuilder.append(String.format("%02X", b))
        }
        return hexStringBuilder.toString()
    }

    // 倒转字节数组的方法
    fun reverseByteArray(array: ByteArray): ByteArray {
        val length = array.size
        val reversedArray = ByteArray(length)
        for (i in 0 until length) {
            reversedArray[i] = array[length - 1 - i]
        }
        return reversedArray
    }

    @JvmStatic
    fun getString(bytes: ByteArray, charsetName: String): String {
        return String(bytes, Charset.forName(charsetName))
    }

    /**
     * Converts a short value to a byte array.
     *
     * @param value The short value to convert.
     * @return A byte array representing the short value.
     */
    @JvmStatic
    fun shortToBytes(value: Short): ByteArray {
        return byteArrayOf(
            ((value.toInt() shr 8) and 0xFF).toByte(),
            (value.toInt() and 0xFF).toByte()
        )
    }

    @JvmStatic
    fun intToByteArray(n: Int): ByteArray {
        return ByteBuffer.allocate(Integer.SIZE / java.lang.Byte.SIZE).putInt(n).array()
    }

    fun sendData(bytes: ByteArray, isShowToast: Boolean) {
        executorServiceW.execute {
            if (PipelineManager.getInstance().pipelines[write_id] == null) {
                ToastUtils.setResultToToast("当前管道未连接，请稍后重试")
                Log.i(TAG, "sendData调用")
                return@execute
            }
            val start = System.currentTimeMillis()
            val pipeline = PipelineManager.getInstance().pipelines[write_id]
            //Log.i(TAG_flyline, "开始时间$start")
            val result = pipeline?.writeData(bytes)
            if (result?.error == null) {
//                if (isShowToast){
//                    ToastUtils.setResultToToast("发送成功")
//                }
                Log.i(TAG, "发送成功$result" + (System.currentTimeMillis() - start))
            } else {
                if (isShowToast) {
                    ToastUtils.setResultToToast("发送失败$result")
                }
                Log.i(TAG, "发送失败$result")
            }
        }
    }

    @JvmStatic
    public fun refreshStickControlMode() {
        RemoteControllerKeyKeyControlMode.get(onSuccess = {
            Log.i(TAG, "Stick ControlMode $it ")
            it?.let {
                AiriaRcStickMoveData.getInstance().rcControlMode = it;
            }
        }, onFailure = {
            Log.i(TAG, "Stick ControlMode error $it ")
        })
    }

    fun setRTKMaintainAccuracyEnabled(enable: Boolean) {
        mRtk?.setRTKMaintainAccuracyEnabled(enable, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {

            }

            override fun onFailure(error: IDJIError) {

            }

        })
    }

    fun getRTKMaintainAccuracyEnabled() {
        mRtk?.getRTKMaintainAccuracyEnabled(object :
            CommonCallbacks.CompletionCallbackWithParam<Boolean> {
            override fun onSuccess(t: Boolean?) {
                Log.i(TAG, "rtk维持精度开关获取成功，为$t")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(TAG, "rtk维持精度开关获取失败，" + error.description())
            }

        })
    }

    fun setAircraftRTKModuleEnabled(boolean: Boolean) {
        mRtk?.setAircraftRTKModuleEnabled(boolean, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, "rtk开关成功设置为$boolean")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(TAG, "rtk开关未能设置为$boolean ," + error.description())
            }
        })
    }

    fun getAircraftRTKModuleEnabled(): Boolean? {
        if (mRtk == null) {
            return null
        }
        var enable: Boolean? = null
        val completableFuture = CompletableFuture<Boolean?>()

        mRtk?.getAircraftRTKModuleEnabled(object :
            CommonCallbacks.CompletionCallbackWithParam<Boolean> {
            override fun onSuccess(t: Boolean?) {
                Log.i(TAG, "rtk开关获取成功为$t")
                completableFuture.complete(t)
            }

            override fun onFailure(error: IDJIError) {
                Log.i(TAG, "rtk开关获取成功失败，" + error.description())
                completableFuture.complete(null)
            }
        })
        try {
            enable = completableFuture.get(3, TimeUnit.SECONDS);
        } catch (e: Exception) {
            Log.i(TAG, "rtk开关获取过程中被中断")
        }
        return enable
    }


    fun setRTKReferenceStationSource(source: RTKReferenceStationSource) {
        mRtk?.setRTKReferenceStationSource(source, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, "成功设置rtk来源为$source")
            }

            override fun onFailure(error: IDJIError) {
                Log.i(TAG, "设置rtk来源为$source 失败" + error.description())
            }

        })
    }

    fun startGoHome() {

        FlightControllerKeyKeyStartGoHome.action(onSuccess = {
            Log.i(TAG, "开始返航执行成功")
        }, onFailure = {
            Log.e(TAG, "开始返航执行失败，" + it.errorCode())
        })
    }

    fun stopGoHome(result: OperationResult?) {
        FlightControllerKeyKeyStopGoHome.action(onSuccess = {
            Log.i(TAG, "停止GoHome执行成功")
            result?.succeed()
        }, onFailure = {
            Log.e(TAG, "停止GoHome执行失败，" + it.errorCode())
            result?.failed(it.errorCode())
        })
    }

    fun stopLanding(result: OperationResult?) {
        FlightControllerKeyKeyStopLanding.action(onSuccess = {
            Log.i(TAG, "停止自动着落执行成功")
            result?.succeed()
        }, onFailure = {
            Log.e(TAG, "停止自动着落执行失败，" + it.errorCode())
            result?.failed(it.errorCode())
        })
    }

    interface OperationResult {
        fun succeed()
        fun failed(str: String)
    }

    @JvmStatic
    fun setGoHomeHeightInM(gohomeHeight: Int) {

        FlightControllerKeyKeyGoHomeHeight.set(gohomeHeight, onSuccess = {
            Log.i(TAG, "设置返航高度$gohomeHeight 成功")
        }, onFailure = {
            Log.i(TAG, "设置返航高度$gohomeHeight 失败，$it")
        })
    }

    @JvmStatic
    fun startDJINetWorkRtk() {
        if (AiriaDroneStatus.getDroneStatus().rtkUsed) {
            Log.w(TAG, "rtk正常使用中，无需重新连接rtk")
            return
        }
        if (mRtk == null) {
            Log.e(TAG, "rtk无法获取到，请稍后再试")
            return
        }
        try {
            Log.i(
                TAG,
                "auto cmcc ${mRtk?.cmccrtkManager} qxrtk ${mRtk?.qxrtkManager} customRtk ${mRtk?.customRTKManager} ，请稍后再试"
            )
        } catch (e: Exception) {
            Log.printErrStackTrace(TAG, e, "rtk控制模块异常")
        }
        mRtk?.setAircraftRTKModuleEnabled(true, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG_RTK, "auto setRtkEnable true succeed ")
                mRtk?.getRTKReferenceStationSource(object :
                    CommonCallbacks.CompletionCallbackWithParam<RTKReferenceStationSource> {
                    override fun onSuccess(t: RTKReferenceStationSource?) {
                        Log.i(
                            TAG_RTK, "auto getRTKReferenceStationSource succeed  ${t?.name} "
                        )
                        t?.let {
                            when (t) {

                                RTKReferenceStationSource.BASE_STATION -> {
                                    ToastUtils.setResultToToast("上一次使用基站RTK，继续使用")
                                }

                                RTKReferenceStationSource.NTRIP_NETWORK_SERVICE -> {
                                    ToastUtils.setResultToToast("上一次使用CMCC RTK，继续使用")
                                    mRtk?.cmccrtkManager?.stopNetworkRTKService(object :
                                        CommonCallbacks.CompletionCallback {
                                        override fun onSuccess() {
                                            Log.i(
                                                TAG, "auto startCMCCNetworkService stop onSuccess "
                                            )
                                            mRtk?.cmccrtkManager?.startNetworkRTKService(
                                                CoordinateSystem.WGS84,
                                                object : CommonCallbacks.CompletionCallback {
                                                    override fun onSuccess() {
                                                        Log.i(
                                                            TAG,
                                                            "auto startCMCCNetworkService start onSuccess "
                                                        )
                                                    }

                                                    override fun onFailure(error: IDJIError) {
                                                        Log.e(
                                                            TAG,
                                                            "auto startCMCCNetworkService start onFailure : $error"
                                                        )
                                                    }
                                                })
                                        }

                                        override fun onFailure(error: IDJIError) {
                                            Log.e(
                                                TAG,
                                                "auto stopQXNetworkService stop onFailure : $error"
                                            )
                                        }
                                    })
                                }

                                RTKReferenceStationSource.QX_NETWORK_SERVICE -> {
                                    ToastUtils.setResultToToast("上一次使用QX RTK，继续使用")
                                    mRtk?.qxrtkManager?.stopNetworkRTKService(object :
                                        CommonCallbacks.CompletionCallback {
                                        override fun onSuccess() {
                                            Log.i(TAG, "auto stopQXNetworkService stop onSuccess ")
                                            mRtk?.qxrtkManager?.startNetworkRTKService(
                                                CoordinateSystem.WGS84,
                                                object : CommonCallbacks.CompletionCallback {
                                                    override fun onSuccess() {
                                                        Log.i(
                                                            TAG,
                                                            "auto startQXNetworkService start onSuccess :"
                                                        )
                                                    }

                                                    override fun onFailure(error: IDJIError) {
                                                        Log.e(
                                                            TAG,
                                                            "auto startQXNetworkService start onFailure  $error"
                                                        )
                                                    }
                                                })
                                        }

                                        override fun onFailure(error: IDJIError) {
                                            Log.e(
                                                TAG,
                                                "auto stopQXNetworkService stop onFailure  $error"
                                            )
                                        }
                                    })
                                    mRtk?.qxrtkManager?.startNetworkRTKService(CoordinateSystem.WGS84,
                                        object : CommonCallbacks.CompletionCallback {
                                            override fun onSuccess() {
                                                Log.i(
                                                    TAG_RTK,
                                                    "auto startNetworkService WGS84 succeed "
                                                )
                                            }

                                            override fun onFailure(error: IDJIError) {
                                                Log.e(
                                                    TAG_RTK,
                                                    "auto startNetworkService WGS84 fail, " + error.description()
                                                )
                                            }

                                        })
                                }

                                RTKReferenceStationSource.CUSTOM_NETWORK_SERVICE -> {

                                    val rtkCustomNetworkSetting =
                                        RTKUtil.getRtkCustomNetworkSetting()
                                    if (rtkCustomNetworkSetting != null) {
                                        ToastUtils.setResultToToast("上一次使用自定义RTK，继续使用")
                                        mRtk?.customRTKManager?.stopNetworkRTKService(object :
                                            CommonCallbacks.CompletionCallback {
                                            override fun onSuccess() {
                                                mRtk?.customRTKManager?.startNetworkRTKService(
                                                    CoordinateSystem.WGS84,
                                                    object : CommonCallbacks.CompletionCallback {
                                                        override fun onSuccess() {
                                                            Log.i(
                                                                TAG_RTK,
                                                                "auto startCustomRTK WGS84 succeed "
                                                            )
                                                        }

                                                        override fun onFailure(error: IDJIError) {
                                                            Log.e(
                                                                TAG_RTK,
                                                                "auto startCustomRTK WGS84 fail, " + error.description()
                                                            )
                                                        }

                                                    })
                                            }

                                            override fun onFailure(error: IDJIError) {
                                                Log.e(
                                                    TAG,
                                                    "auto startCustomNetworkRTKService stop onFailure  $error"
                                                )
                                            }
                                        })


                                    } else {
                                        ToastUtils.setResultToToast("上一次使用自定义 RTK，但是配置未读取到，请手动启用RTK")
                                    }
                                }

                                else -> {
                                    ToastUtils.setResultToToast("无法自动使用RTK，请手动启用RTK")
                                }
                            }
                        }
                    }

                    override fun onFailure(error: IDJIError) {
                        Log.e(
                            TAG_RTK,
                            "auto getRTKReferenceStationSource fail, " + error.description()
                        )
                    }

                })

            }

            override fun onFailure(error: IDJIError) {
                Log.e(TAG_RTK, "auto setRtkEnable true fail, " + error.description())

            }
        })

    }


    @Throws(InterruptedException::class)
    @JvmStatic
    fun enableVirtualStick(): Boolean {
        val completableFuture = CompletableFuture<Boolean?>()
        VirtualStickManager.getInstance()
            .enableVirtualStick(object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    Log.i(TAG, "enableVirtualStick succeed")
                    completableFuture.complete(true)
                    onVirtualStickEnabledListener?.invoke()
                }

                override fun onFailure(error: IDJIError) {
                    Log.i(TAG, "enableVirtualStick fail,$error")
                    completableFuture.complete(false)
                }
            })
        try {
            val result = completableFuture.get(6, TimeUnit.SECONDS)
            if (result != null) {
                speedControlOn = result
            }
        } catch (e: Exception) {
            throw InterruptedException(if (TextUtils.isEmpty(e.message)) "开启速度控制发生了未知错误" else e.message);
        }
        return speedControlOn
    }

    @Throws(InterruptedException::class)
    @JvmStatic
    fun enableVirtualStickGETResult(): String {
        val completableFuture = CompletableFuture<String?>()
        var result: String;
        VirtualStickManager.getInstance()
            .enableVirtualStick(object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    Log.i(TAG, "enableVirtualStick succeed")
                    completableFuture.complete("success")
                    onVirtualStickEnabledListener?.invoke()
                }

                override fun onFailure(error: IDJIError) {
                    Log.i(TAG, "enableVirtualStick fail,$error")
                    completableFuture.complete(error.errorCode())
                }
            })
        try {
            result = completableFuture.get(6, TimeUnit.SECONDS).toString()
            if (result != "success") {
                speedControlOn = false
            }
        } catch (e: Exception) {
            throw InterruptedException(if (TextUtils.isEmpty(e.message)) "开启速度控制发生了未知错误" else e.message);
        }
        return result
    }

    @JvmStatic
    fun disableVirtualStick(): Boolean {
        hoverAircraft()
        Log.i(TAG, "disableVirtualStick 当前模式 " + AiriaDroneStatus.getDroneStatus().fcFlightMode)
        if (FCFlightMode.JOYSTICK != AiriaDroneStatus.getDroneStatus().fcFlightMode) {
            return true
        }
        val completableFuture = CompletableFuture<Boolean?>()
        VirtualStickManager.getInstance()
            .disableVirtualStick(object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    Log.i(TAG, "disableVirtualStick succeed")
                    speedControlOn = false
                    completableFuture.complete(false)
                }

                override fun onFailure(error: IDJIError) {
                    Log.i(TAG, "disableVirtualStick fail," + error.errorCode())
                    completableFuture.complete(null)

                }
            })
        try {
            val r = completableFuture.get(2, TimeUnit.SECONDS)
            if (r != null) {
                speedControlOn = r;
            }
        } catch (e: Exception) {
            Thread.currentThread().interrupt()
        }
        return speedControlOn
    }

    @JvmStatic
    fun disableVirtualStickAsync() {
        hoverAircraft()
        if (FCFlightMode.JOYSTICK != AiriaDroneStatus.getDroneStatus().fcFlightMode) {
            return
        }
        VirtualStickManager.getInstance()
            .disableVirtualStick(object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    Log.i(TAG, "disableVirtualStickAsync succeed")
                    speedControlOn = false
                }

                override fun onFailure(error: IDJIError) {
                    Log.i(TAG, "disableVirtualStickAsync fail," + error.errorCode())
                }
            })
    }

    @JvmStatic
    fun setSpeedLevel(speedLevel: Double) {
        Log.e(TAG, "设置kp为 $speedLevel")
        VirtualStickManager.getInstance().speedLevel = speedLevel
        currentSpeedLevel = speedLevel
    }

    @JvmStatic
    fun getSpeedLevel() = currentSpeedLevel

    @JvmStatic
    fun setSpeed(flyRight: Double, flyFront: Double, rotateHeadClockWise: Double, flyUp: Double) {
        setRightPosition((flyRight / 15f * 660f).toInt(), (flyFront / 15f * 660f).toInt())
        setLeftPosition((rotateHeadClockWise / 100f * 660f).toInt(), (flyUp / 4f * 660f).toInt())
    }


    fun setLeftPosition(horizontal: Int, vertical: Int) {
        // 水平杆角速度顺时针 [-660,660]=[-100,100]*speedLevel
        //竖直杆朝上[-660,660]=[-4,4]*speedLevel
        VirtualStickManager.getInstance().leftStick.horizontalPosition = horizontal
        VirtualStickManager.getInstance().leftStick.verticalPosition = vertical
    }

    fun setRightPosition(horizontal: Int, vertical: Int) {
        //水平杆朝右 [-660,660]=[-15,15]*speedLevel
        //竖直杆朝前[-660,660]=[-15,15]*speedLevel
        VirtualStickManager.getInstance().rightStick.horizontalPosition = horizontal
        VirtualStickManager.getInstance().rightStick.verticalPosition = vertical
    }

    @JvmStatic
    fun hover() {
        Log.i(TAG, "hover")
        setSpeed(0.0, 0.0, 0.0, 0.0)
    }

    fun stopRtk() {
        mRtk?.qxrtkManager?.stopNetworkRTKService(object : CommonCallbacks.CompletionCallback {

            override fun onSuccess() {
                Log.i(TAG_RTK, "stopNetworkService WGS84 succeed ")

            }

            override fun onFailure(error: IDJIError) {
                Log.e(TAG_RTK, "stopNetworkService fail, " + error.description())
            }
        })
    }

    @JvmStatic
    fun takeoff(): String? {
        try {
            Thread.sleep(2000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return "被中断"
        }
        Log.i(TAG, "getDroneStatus :" + AiriaDroneStatus.getDroneStatus().toString())
        if (AiriaDroneStatus.getDroneStatus().onFlying) {
            return null
        }
        val stringBuilder = StringBuilder()
        val completableFuture = CompletableFuture<String?>()

        FlightControllerKeyKeyStartTakeoff.action(EmptyMsg(), {
            completableFuture.complete(null)
        }) {
            Log.i(TAG, "KeyStartTakeoff fail: " + it.errorCode())
            stringBuilder.append(it.errorCode())
            completableFuture.complete(it.toString())
        }
        try {
            completableFuture.get(2, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Thread.currentThread().interrupt()
            return "被中断"
        }
        if (stringBuilder.isNotEmpty()) {
            stringBuilder.append(",").append("请手动起飞后再试")
            return stringBuilder.toString()
        }
        var count = 12
        while (abs(AiriaDroneStatus.getDroneStatus().relativeAlt - 1.2) > 0.3 && count-- > 0) {
            try {
                Thread.sleep(500)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return "被中断"
            }
        }
        try {
            Thread.sleep(1000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return "被中断"
        }
        return null
    }

    @Throws(InterruptedException::class)
    @JvmStatic
    fun startSpeedController(): String? {
        Log.i(TAG, "注意：切换速度的时候有可能出现速度控制切换不成功")
        if (FCFlightMode.JOYSTICK == AiriaDroneStatus.getDroneStatus().fcFlightMode) {
            return null
        }

        if (RemoteControllerFlightMode.P != AiriaDroneStatus.getDroneStatus().rcFlightMode) {
            return "启动速度控制模式失败,遥控器挡位模式非定位模式"
        }
        //多次启动虚拟摇杆,避免单次启动失败
        hoverAircraft()
        var enableTimes = 3
        while (enableTimes > 0) {
            if (FCFlightMode.JOYSTICK == AiriaDroneStatus.getDroneStatus().fcFlightMode) {
                Log.i(TAG, "enableVirtualStick JOYSTICK success $enableTimes")
                return null
            }
            val result = enableVirtualStickGETResult()
            val isSuccess = result == "success"
            enableTimes--
            if (isSuccess) {
                break
            } else if (enableTimes == 0) {
                return "启动速度控制模式失败"
            } else if (result == "CONTROL_AUTH_RC_NOT_P_MODE") {
                return "启动速度控制模式失败,遥控器挡位模式非定位模式"
            }
            Thread.sleep(2000)
        }
        var count = 50
        while (count-- > 0 && FCFlightMode.JOYSTICK != AiriaDroneStatus.getDroneStatus().fcFlightMode) {
            setSpeed(0.06, 0.0, 0.0, 0.0)
            try {
                Thread.sleep(60)
            } catch (e: InterruptedException) {
                hoverAircraft()
                throw e
            }
        }

        if (FCFlightMode.JOYSTICK != AiriaDroneStatus.getDroneStatus().fcFlightMode) {
            return "启动速度控制模式失败,飞行模式:" + AiriaDroneStatus.getDroneStatus().fcFlightMode
        }
        hoverAircraft()
        Log.i(TAG, "startVirtualControl success , start everything")
        return null
    }


    @JvmStatic
    fun hoverAircraft() {
        setControlDataOfDistance(0.0, 0.0, 0.0, 0.0)
    }

    private var lastRotateGimbalPitchTime: Long = 0

    @JvmStatic
    fun rotateGimbalPitchToFindTower(relativeAngleInDegree: Int?) {
        if (relativeAngleInDegree == null) {
            return
        }
        if (lastRotateGimbalPitchTime > 0 && System.currentTimeMillis() - lastRotateGimbalPitchTime < 1000) {
            return
        }
        lastRotateGimbalPitchTime = System.currentTimeMillis()
        Log.i(TAG, stagePrefix + "云台调整" + relativeAngleInDegree.toFloat())
        val diff = -90 - AiriaDroneStatus.getDroneStatus().gimbalPitch
        if (abs(diff) < 1) {
            return
        }
        AiriaCamera.rotateGimbal(
            relativeAngleInDegree.toDouble().coerceAtLeast(diff).toFloat(), null, true
        )
    }

    /**
     * 该方法用于侧边找塔
     */
    @JvmStatic
    fun rotateGimbalPitchToFindTowerSync(relativeAngleInDegree: Int?) {
        if (relativeAngleInDegree == null) {
            return
        }
        if (lastRotateGimbalPitchTime > 0 && System.currentTimeMillis() - lastRotateGimbalPitchTime < 1000) {
            return
        }
        lastRotateGimbalPitchTime = System.currentTimeMillis()
        //侧边找塔，存在到达-90，需要云台往上抬得情况  bydml20240726
//        Log.i(TAG, stagePrefix + "云台调整" + relativeAngleInDegree.toFloat())
//        val diff = -90 - AiriaDroneStatus.getDroneStatus().gimbalPitch
//        if (abs(diff) < 1) {
//            return
//        }
        AiriaCamera.rotateGimbal(
            relativeAngleInDegree.toFloat(),
            null, true
        )
    }


    @JvmStatic
    fun isGimbalDown(): Boolean {
        return abs(AiriaDroneStatus.getDroneStatus().gimbalPitch + 90) < 1
    }

    private var stagePrefix = ""

    @JvmStatic
    fun setControlDataOfDistance(
        pitchDistance: Double, rollDistance: Double, yawAngle: Double, throttleDistance: Double
    ) {
        setControlDataOfDistance(pitchDistance, rollDistance, yawAngle, throttleDistance, false)
    }

    @JvmStatic
    fun setControlDataOfDistance(
        pitchDistance: Double,
        rollDistance: Double,
        yawAngle: Double,
        throttleDistance: Double,
        ignoreKp: Boolean
    ) {
        Log.d(
            TAG,
            "预设速度设置为$pitchDistance,$rollDistance,$yawAngle,$throttleDistance,kp:$currentSpeedLevel"
        )
        var currentAircraftHeight = AiriaDroneStatus.getDroneStatus().relativeAlt;
        var pitch = getVelocityByDistance(pitchDistance, ignoreKp)
        var roll = getVelocityByDistance(rollDistance, ignoreKp)
        var yaw = (if (ignoreKp) yawAngle else (currentSpeedLevel * yawAngle))
        var throttle = getVerticalVelocityByDistance(throttleDistance, ignoreKp)

        // TODO: 这里限速较严格，可以调整，但是需要谨慎测试
        //这里是为了保证安全，强制在低空限制水平移动速度
        var horizontalLimit = when {
            /*currentAircraftHeight > 35 -> 12
            currentAircraftHeight > 20 -> 10
            currentAircraftHeight > 15 -> 7
            currentAircraftHeight > 12 -> 6
            currentAircraftHeight > 8 -> 5
            currentAircraftHeight > 5 -> 4*/
            else -> 10
        }


        if (abs(pitch) > horizontalLimit) {
            pitch = horizontalLimit * pitch / abs(pitch)
        }

        if (abs(roll) > horizontalLimit) {
            roll = horizontalLimit * roll / abs(roll)
        }
        if (abs(throttle) > 3) {
            throttle = 3 * throttle / abs(throttle)
        }
        if (abs(yaw) > 60) {
            yaw = if (yaw > 0) 60.0 else -60.0
        }
        Log.i(TAG, " 执行速度设置为 $pitch,$roll,$yaw,$throttle")
        setSpeed(pitch, roll, yaw, throttle)
    }

    private fun getVelocityByDistance(distance: Double, ignoreKp: Boolean = false): Double {
        if (ignoreKp) {
            return distance
        } else {
            return if (abs(currentSpeedLevel * distance) > 15) {
                15 * distance / abs(distance)
            } else currentSpeedLevel.toFloat() * distance
        }
    }

    private fun getVerticalVelocityByDistance(distance: Double, ignoreKp: Boolean = false): Double {
        if (ignoreKp) {
            return distance
        } else {
            return if (abs(currentSpeedLevel * distance) > 4) {
                4 * distance / abs(distance)
            } else currentSpeedLevel * distance
        }
    }


}