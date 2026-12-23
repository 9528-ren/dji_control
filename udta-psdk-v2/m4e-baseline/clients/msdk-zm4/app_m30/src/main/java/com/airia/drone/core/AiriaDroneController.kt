package com.airia.drone.core

import android.content.Context
import cn.maicro.type.MaicroVoice
import com.airia.drone.application.App
import com.airia.drone.callback.DroneActionCallback
import com.airia.drone.callback.DroneConnectCallback
import com.airia.drone.data.AiriaDroneStatus
import com.airia.drone.payload.core.PlManager
import com.airia.drone.update.ToolUtil
import com.fczw.aipatrol.util.AudioPlayer
import com.fczw.aipatrol.util.FileUtil
import com.fczw.aipatrol.util.SharedPreferencesUtil
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.ProductKey
import dji.sdk.keyvalue.value.camera.CameraType
import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.sdk.keyvalue.value.product.ProductType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.common.ldm.LDMExemptModule
import dji.v5.common.register.DJISDKInitEvent
import dji.v5.et.cancelListen
import dji.v5.et.create
import dji.v5.et.listen
import dji.v5.manager.SDKManager
import dji.v5.manager.aircraft.simulator.InitializationSettings
import dji.v5.manager.aircraft.simulator.SimulatorManager
import dji.v5.manager.dataprotect.DataProtectionManager
import dji.v5.manager.diagnostic.DJIDeviceHealthInfo
import dji.v5.manager.diagnostic.DJIDeviceHealthInfoChangeListener
import dji.v5.manager.diagnostic.DeviceHealthManager
import dji.v5.manager.diagnostic.WarningLevel
import dji.v5.manager.interfaces.SDKManagerCallback
import dji.v5.manager.ldm.LDMManager
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

object AiriaDroneController {
    private const val TAG = "AiriaDroneController";
    private val isRegistrationInProgress = AtomicBoolean(false)

    private var connect: Boolean? = false
    private var productType: ProductType? = null
    private var cameraType: CameraType? = null;
    private var firmwareVersion: String? = "N/A"
    private val ProductKeyKeyProductType = ProductKey.KeyProductType.create()
    private val FlightControllerKeyKeyConnection = FlightControllerKey.KeyConnection.create()
    private val CameraKeyKeyCameraType = CameraKey.KeyCameraType.create()
    private var sdkManagerInitialized: Boolean? = false
    private var droneConnectCallbackWeakReference: WeakReference<DroneConnectCallback>? = null
    private val healthInfoChangeListener = DJIDeviceHealthInfoChangeListener {
        updateDeviceMessage()
    }

    private fun updateDeviceMessage() {
        for (health: DJIDeviceHealthInfo in DeviceHealthManager.getInstance().currentDJIDeviceHealthInfos) {
            if (health.warningLevel() == WarningLevel.WARNING || health.warningLevel() == WarningLevel.SERIOUS_WARNING) {
                Log.e(
                    TAG,
                    "设备健康状态 title= ${health.title()} level= ${health.warningLevel()} description = ${health.description()} ,code=${health.informationCode()} "
                );
                //飞行中遇到严重告警，播放语音提示
                if (health.warningLevel() == WarningLevel.SERIOUS_WARNING && AiriaDroneStatus.getDroneStatus().onFlying) {
                    playSeriousWarning()
                }
            }
        }
    }

    private var lastSeriousWarningTime = 0L
    private fun playSeriousWarning() {
        if (lastSeriousWarningTime == 0L || (System.currentTimeMillis() - lastSeriousWarningTime > 10_000)) {
            lastSeriousWarningTime = System.currentTimeMillis();
            AudioPlayer.playMaicroVoice(App.getInstance().applicationContext, MaicroVoice.serious_warn,false)
        }
    }

    private object holder {

    }

    @JvmStatic
    fun getProductType(): ProductType {
        return productType ?: ProductType.UNKNOWN
    }

    fun getCameraType(): CameraType {
        return cameraType ?: CameraType.NOT_SUPPORTED
    }

    @JvmStatic
    fun getDroneModel(): String {
        val model: String
        if (getProductType() == ProductType.DJI_MAVIC_3) {
            model = "御3"
        } else if (getProductType() == ProductType.DJI_MAVIC_3_ENTERPRISE_SERIES) {
            model = if (getCameraType() == CameraType.M3T) {
                "御3T"
            } else if (getCameraType() == CameraType.M3E) {
                "御3E"
            } else if (getCameraType() == CameraType.M3M) {
                "御3M"
            } else {
                "M3行业版系列"
            }
        } else if (getProductType() == ProductType.M30_SERIES) {
            model = if (getCameraType() == CameraType.M30T) {
                "M30T"
            } else if (getCameraType() == CameraType.M30) {
                "M30"
            } else {
                "M30系列"
            }
        } else if (getProductType() == ProductType.M300_RTK) {
            model = "M300 RTK"
        } else if (getProductType() == ProductType.M350_RTK) {
            model = "M350 RTK"
        } else if (getProductType() == ProductType.DJI_MINI_3) {
            model = "Mini 3"
        } else if (getProductType() == ProductType.DJI_MINI_3_PRO) {
            model = "Mini 3 Pro"
        } else {
            model = getProductType().name
        }
//        Log.i(TAG, "getDroneModel $model")
        return model
    }


    fun isOKForDownload(): Boolean {
        if (connect != true) {
            return false
        }
        if (!AiriaCamera.supportDownload()) {
            return false
        }
        if (AiriaDroneStatus.getDroneStatus().onFlying) {
            return false;
        }
        return true;
    }

    fun startLDMConnect(context: Context, droneConnectCallback: DroneConnectCallback) {
        droneConnectCallbackWeakReference?.clear()
        droneConnectCallbackWeakReference =
            WeakReference<DroneConnectCallback>(droneConnectCallback)
        if (isRegistrationInProgress.compareAndSet(false, true)) {
            SDKManager.getInstance().init(context, object : SDKManagerCallback {
                override fun onRegisterSuccess() {
                    Log.i(TAG, " register succeed " + SDKManager.getInstance().sdkVersion)

                }

                override fun onRegisterFailure(error: IDJIError?) {
                    Log.i(TAG, " register fail , " + error!!.description())
                    SDKManager.getInstance().destroy()
                    sdkManagerInitialized = false
                    isRegistrationInProgress.set(false)
                }

                override fun onProductDisconnect(productId: Int) {
                    Log.i(TAG, " onProductDisconnect  $productId")
                    FlightControllerKeyKeyConnection.cancelListen(holder)
                    ProductKeyKeyProductType.cancelListen(holder)
                    droneConnectCallbackWeakReference?.get()?.onProductDisconnected()
                }

                override fun onProductConnect(productId: Int) {
                    Log.i(TAG, " onProductConnect  $productId")
                    droneConnectCallbackWeakReference?.get()?.onProductConnected()
                    FlightControllerKeyKeyConnection.cancelListen(holder)
                    ProductKeyKeyProductType.cancelListen(holder)
                    FlightControllerKeyKeyConnection
                        .listen(holder, getOnce = true, onChange = {
                            Log.i(TAG, "KeyConnection:$it")
                            connect = it;
                            if (connect ?: false) {
                                AiriaAircraft.init()
                            }
                        })
                    ProductKeyKeyProductType.listen(holder, getOnce = true, onChange = {
                        Log.i(TAG, "无人机类型：KeyProductType:$it")
                        it?.let {
                            productType = it
                            AiriaDroneStatus.copyModel(productType)
                            CameraKeyKeyCameraType.listen(this) {
                                it?.let {
                                    Log.i(TAG, "相机类型：KeyCameraType:$it")
                                    cameraType = it
                                    AiriaDroneStatus.copyCameraType(it)
                                }
                            }
                        }
                    })

                }

                override fun onProductChanged(productId: Int) {
                    Log.i(TAG, "onProductChanged  $productId")
                }

                override fun onInitProcess(event: DJISDKInitEvent?, totalProcess: Int) {
                    Log.i(TAG, "onDatabaseDownloadProgress $event $totalProcess ")
                    if (event == DJISDKInitEvent.INITIALIZE_COMPLETE) {
                        sdkManagerInitialized = true
                        val licensePath: String =
                            LDMManager.getInstance().getLocalLDMLicensePath(context)
                        val assetFileName = "license_com.airia.drone.txt"
                        val license = File(licensePath + assetFileName)
                        Log.i(
                            TAG,
                            "isLDMEnabled " + LDMManager.getInstance().isLDMEnabled + " license exists " + license.exists() + " licensePath " + licensePath
                        )
                        if (!LDMManager.getInstance().isLDMEnabled) {
                            //没有开启LDM,证书无效，将licen se复制到指定目录
                            if (!license.exists() || ToolUtil.isLDMInvalide()) {
                                FileUtil.copyConfgToPath(context, assetFileName, licensePath)
                                SharedPreferencesUtil.setObject(
                                    App.getInstance().applicationContext,
                                    SharedPreferencesUtil.SP_LDM_LICENSE_TIME,
                                    ToolUtil.CertificateValidTime
                                );
                            }
                        }
                        LDMManager.getInstance().enableLDM(
                            context, object : CommonCallbacks.CompletionCallback {
                                override fun onSuccess() {
                                    SDKManager.getInstance().registerApp()
                                    Log.i(
                                        TAG,
                                        " enableLDM succeed " + SDKManager.getInstance().sdkVersion + " isLDMEnabled " + LDMManager.getInstance().isLDMEnabled
                                    )
                                }

                                override fun onFailure(error: IDJIError) {
                                    Log.i(TAG, " enableLDM fail , " + error!!.description())
                                    SDKManager.getInstance().destroy()
                                    sdkManagerInitialized = false
                                    isRegistrationInProgress.set(false)
                                }
                            },
                            LDMExemptModule.RTK,
                            LDMExemptModule.USER_ACCOUNT,
                            LDMExemptModule.LTE,
                            LDMExemptModule.FLY_SAFE,
                            LDMExemptModule.EXPERENCE_IMPROVEMENT
                        )
                    }
                }

                override fun onDatabaseDownloadProgress(current: Long, total: Long) {
                    Log.i(TAG, "onDatabaseDownloadProgress $current $total ")
                }

            })
        }
    }

    fun startConnect(context: Context, droneConnectCallback: DroneConnectCallback) {
        if (isRegistrationInProgress.compareAndSet(false, true)) {
            droneConnectCallbackWeakReference?.clear()
            droneConnectCallbackWeakReference =
                WeakReference<DroneConnectCallback>(droneConnectCallback)
            SDKManager.getInstance().init(context, object : SDKManagerCallback {
                override fun onRegisterSuccess() {
                    Log.i(TAG, " register succeed " + SDKManager.getInstance().sdkVersion)
                    DataProtectionManager.getInstance().enableMSDKLog(true)
                    Log.i(TAG, "MSDK logPath:${DataProtectionManager.getInstance().msdkLogPath} ");
                }

                override fun onRegisterFailure(error: IDJIError?) {
                    Log.i(TAG, " register fail , " + error!!.description())
                    SDKManager.getInstance().destroy()
                    sdkManagerInitialized = false
                    isRegistrationInProgress.set(false)
                }

                override fun onProductDisconnect(productId: Int) {
                    Log.i(TAG, " onProductDisconnect  $productId")
                    FlightControllerKeyKeyConnection.cancelListen(holder)
                    ProductKeyKeyProductType.cancelListen(holder)
                    droneConnectCallbackWeakReference?.get()?.onProductDisconnected()
                    DeviceHealthManager.getInstance()
                        .removeDJIDeviceHealthInfoChangeListener(healthInfoChangeListener)

                }

                override fun onProductConnect(productId: Int) {
                    Log.i(TAG, " onProductConnect  $productId")
                    droneConnectCallbackWeakReference?.get()?.onProductConnected()
                    FlightControllerKeyKeyConnection.cancelListen(holder)
                    ProductKeyKeyProductType.cancelListen(holder)
                    FlightControllerKeyKeyConnection
                        .listen(holder, getOnce = true, onChange = {
                            Log.i(TAG, "KeyConnection:$it")
                            connect = it;
                            if (connect ?: false) {
                                PlManager.getInstance().connect()
                                AiriaAircraft.init()
                            } else {
                                PlManager.getInstance().disconnect()
                            }
                        })
                    ProductKeyKeyProductType.listen(holder, getOnce = true, onChange = {
                        Log.i(TAG, "无人机类型：KeyProductType:$it")
                        it?.let {
                            productType = it
                            AiriaDroneStatus.copyModel(productType)
                            CameraKeyKeyCameraType.listen(this) {
                                it?.let {
                                    Log.i(TAG, "相机类型：KeyCameraType:$it")
                                    cameraType = it
                                    AiriaDroneStatus.copyCameraType(it)
                                }
                            }
                        }
                    })


                    //监听设备健康状态
                    DeviceHealthManager.getInstance()
                        .addDJIDeviceHealthInfoChangeListener(healthInfoChangeListener)

                }

                override fun onProductChanged(productId: Int) {
                    Log.i(TAG, "onProductChanged  $productId")
                }

                override fun onInitProcess(event: DJISDKInitEvent?, totalProcess: Int) {
                    Log.i(TAG, "onDatabaseDownloadProgress $event $totalProcess ")
                    if (event == DJISDKInitEvent.INITIALIZE_COMPLETE) {
                        sdkManagerInitialized = true
                        SDKManager.getInstance().registerApp()
                    }
                }

                override fun onDatabaseDownloadProgress(current: Long, total: Long) {
                    Log.i(TAG, "onDatabaseDownloadProgress $current $total ")
                }

            })
        }
    }

    @JvmStatic
    fun isAircraftConnect(): Boolean {
        return connect ?: false;
    }

    @JvmStatic
    fun isSDKManagerInitialized(): Boolean {
        return sdkManagerInitialized ?: false;
    }

    @JvmStatic
    fun setDroneActionCallback(key: Int, droneActionCallback: DroneActionCallback?) {
        AiriaFlightController.setDroneActionCallback(key, droneActionCallback)
    }

    fun isInSimulation(): Boolean {
        return SimulatorManager.getInstance().isSimulatorEnabled
    }

    fun startSimulation(latitude: Double, longitude: Double) {
        if (!isAircraftConnect()) {
            Log.i(TAG, "飞机未连接，无法开启仿真")
            return
        }
        SimulatorManager.getInstance().enableSimulator(
            InitializationSettings.createInstance(LocationCoordinate2D(latitude, longitude), 20),
            object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    Log.i(TAG, "开启仿真成功")
                }

                override fun onFailure(error: IDJIError) {
                    Log.i(TAG, "开启仿真失败," + error.description())
                }
            })
    }

    fun stopSimulation() {
        SimulatorManager.getInstance()
            .disableSimulator(object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    Log.i(TAG, "关闭仿真成功")
                }

                override fun onFailure(error: IDJIError) {
                    Log.i(TAG, "关闭仿真失败，" + error.description())
                }
            })
    }

    fun supportDisplayModeChange(): Boolean {
        return productType == ProductType.M30_SERIES || productType == ProductType.M300_RTK || productType == ProductType.DJI_MAVIC_3_ENTERPRISE_SERIES
    }

    @JvmStatic
    fun destroy() {
        droneConnectCallbackWeakReference?.clear()
        isRegistrationInProgress.set(false)
    }
}