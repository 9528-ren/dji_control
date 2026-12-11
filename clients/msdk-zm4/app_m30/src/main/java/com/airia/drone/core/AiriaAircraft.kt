package com.airia.drone.core

import com.airia.drone.data.AiriaDroneStatus
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.BatteryKey
import dji.sdk.keyvalue.value.camera.CameraType
import dji.sdk.keyvalue.value.product.ProductType
import dji.v5.et.create
import dji.v5.et.listen
import java.util.concurrent.atomic.AtomicBoolean

object AiriaAircraft {
    private val isAircraftInit = AtomicBoolean(false)
    private const val TAG = "AiriaAircraft"
    fun init() {
        if (isAircraftInit.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(Runnable {
                while (!AiriaDroneController.isAircraftConnect()) {
                    try {
                        Thread.sleep(1000)
                        Log.d(TAG, "wait aircraft available")
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        isAircraftInit.set(false)
                        return@Runnable
                    }
                }
                AiriaFlightController.init()
                AiriaCamera.init()
                AiriaLTEController.init()
                Log.d(TAG, "监听电池状态")
                BatteryKey.KeyChargeRemainingInPercent.create().listen(this, onChange = {
                    AiriaDroneStatus.copyBatteryChargeRemainingInPercent(it)
                })
                isAircraftInit.set(false)
            })
        }
    }

    @JvmStatic
    fun supportRtk(): Boolean {
        return true
    }

    @JvmStatic
    fun getUseLens(aboutInfra: Boolean): Int {
        if (AiriaDroneController.isAircraftConnect()) {
            when (AiriaDroneController.getProductType()) {
                ProductType.M30_SERIES, ProductType.M300_RTK -> return if (aboutInfra) {
                    1
                } else {
                    0
                }

                else -> 0
            }
        }
        return -1
    }

    @JvmStatic
    fun isM30Series(): Boolean {
        if (AiriaDroneController.isAircraftConnect()) {
            return when (AiriaDroneController.getProductType()) {
                ProductType.M30_SERIES -> true
                else -> false;
            }
        } else {
            return false
        }
    }

    @JvmStatic
    fun isM30T(): Boolean {
        if (AiriaDroneController.isAircraftConnect()) {
            return when (AiriaDroneController.getProductType()) {
                ProductType.M30_SERIES ->
                    AiriaDroneController.getCameraType() == CameraType.M30T

                else -> false;
            }
        } else {
            return false
        }
    }

    @JvmStatic
    fun isM300(): Boolean {
        if (AiriaDroneController.isAircraftConnect()) {
            return when (AiriaDroneController.getProductType()) {
                ProductType.M300_RTK -> true
                else -> false;
            }
        } else {
            return false
        }
    }

    @JvmStatic
    fun isMavic3_Enterprice(): Boolean {
        return if (AiriaDroneController.isAircraftConnect()) {
            when (AiriaDroneController.getProductType()) {
                ProductType.DJI_MAVIC_3_ENTERPRISE_SERIES ->
//                    AiriaDroneController.getCameraType() == CameraType.M3E
                    true

                else -> false;
            }
        } else {
            false
        }
    }

    val isMModel: Boolean
        get() {
            return false
        }
//    @JvmStatic
//    val gimbal: Gimbal?
//        get() = if (aircraft != null) {
//            aircraft.getGimbal()
//        } else {
//            null
//        }

//    @JvmStatic
//    fun getAircraft(): Aircraft? {
//        if (aircraft != null) {
//            return aircraft
//        }
//        val baseProduct: BaseProduct = DJISDKManager.getInstance().getProduct()
//        if (baseProduct is Aircraft) {
//            aircraft = baseProduct as Aircraft
//            return aircraft
//        }
//        return null
//    }

//    fun startDJINetworkRtk() {
//        if (supportRtk()) {
//            AiriaFlightController.startDJINetWorkRtk()
//        } else {
//            Log.d(TAG, "not supportRtk ,can not start DJINetworkRtk ")
//        }
//    }

    fun isP4Serial(): Boolean {
        return false
    }
}