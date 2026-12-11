package com.airia.drone.core

import com.airia.drone.data.AiriaDroneStatus
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.value.airlink.WlmDongleInfo
import dji.sdk.keyvalue.value.airlink.WlmDongleWorkState
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.manager.aircraft.lte.LTEAuthenticationInfo
import dji.v5.manager.aircraft.lte.LTEAuthenticationInfoListener
import dji.v5.manager.aircraft.lte.LTEDongleInfoListener
import dji.v5.manager.aircraft.lte.LTELinkInfoListener
import dji.v5.manager.aircraft.lte.LTELinkType
import dji.v5.manager.aircraft.lte.LTEManager
import java.util.concurrent.atomic.AtomicBoolean

object AiriaLTEController {
    private object holder {

    }

    private const val TAG = "Patrol@AiriaLTEController"
    private val isLTEInit = AtomicBoolean(false)
    private val FlightControllerKeyKeyConnection = FlightControllerKey.KeyConnection.create()

    private var lteAuthenticationInfo: LTEAuthenticationInfo? = null
    var acWlmDongleInfo: MutableList<WlmDongleInfo> = mutableListOf()
    var rcWlmDongleInfo: MutableList<WlmDongleInfo> = mutableListOf()
    private val lteAuthenticationInfoListener = LTEAuthenticationInfoListener { info ->
        lteAuthenticationInfo = info
        AiriaDroneStatus.copyLTEAuthenticationInfo(lteAuthenticationInfo);
    }
    private val lteLinkInfoListener = LTELinkInfoListener { info ->
        AiriaDroneStatus.copyLTELinkInfo(info)
    }
    private val lteDongleInfoListener = object : LTEDongleInfoListener {
        override fun onLTEAircraftDongleInfoUpdate(aircraftDongleInfos: MutableList<WlmDongleInfo>) {
            Log.i(TAG, "onLTEAircraftDongleInfoUpdate:${aircraftDongleInfos.toString()}")
            acWlmDongleInfo = aircraftDongleInfos
            if (acWlmDongleInfo.isNotEmpty()) {
                AiriaDroneStatus.copyAircraftLTEDongleInfo(acWlmDongleInfo[0].workState)
            }
        }

        override fun onLTERemoteControllerDongleInfoUpdate(remoteControllerDongleInfos: MutableList<WlmDongleInfo>) {
            Log.i(
                TAG,
                "onLTERemoteControllerDongleInfoUpdate:${remoteControllerDongleInfos.toString()}"
            )
            rcWlmDongleInfo = remoteControllerDongleInfos
            if (rcWlmDongleInfo.isNotEmpty()) {
                AiriaDroneStatus.copyRcLTEDongleInfo(rcWlmDongleInfo[0].workState);
            }
        }
    }

    private fun release() {
        try {
            LTEManager.getInstance()
                .removeLTEAuthenticationInfoListener(lteAuthenticationInfoListener)
            LTEManager.getInstance().removeLTELinkInfoListener(lteLinkInfoListener)
            LTEManager.getInstance().removeLTEDongleInfoListener(lteDongleInfoListener)
        } catch (e: Exception) {
            Log.printErrStackTrace(TAG, e, "LTEController release")
        }
    }

    @JvmStatic
    fun init() {
        if (isLTEInit.compareAndSet(false, true)) {
            AiriaThreadPoolManager.execute(Runnable {
                release()
                while (true) {
                    try {
                        Thread.sleep(330)
                        Log.d(TAG, "wait LTEController available")
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        Log.e(TAG, "wait LTEController available interrupt")
                        isLTEInit.set(false)
                        return@Runnable
                    }
                    if (FlightControllerKeyKeyConnection.get() == true) {
                        //注意，根据测试发现这里不能立即进行后续的状态监听，需要等待。否则会有部分接口未能正确执行
                        try {
                            Thread.sleep(1000)
                        } catch (e: Exception) {
                            Thread.currentThread().interrupt()
                            Log.e(TAG, "wait LTEController init interrupt")
                            isLTEInit.set(false)
                            return@Runnable
                        }
                        break
                    }
                }

                LTEManager.getInstance()
                    .addLTEAuthenticationInfoListener(lteAuthenticationInfoListener)
                LTEManager.getInstance().addLTELinkInfoListener(lteLinkInfoListener)
                LTEManager.getInstance().addLTEDongleInfoListener(lteDongleInfoListener)
                while (true) {
                    try {
                        Thread.sleep(330)
                        Log.d(TAG, "wait LTEController available")
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        Log.e(TAG, "wait LTEController available interrupt")
                        isLTEInit.set(false)
                        return@Runnable
                    }
                    if (acWlmDongleInfo.isNotEmpty() && (WlmDongleWorkState.REGISTER_HOME_NETWORK == acWlmDongleInfo[0].workState || WlmDongleWorkState.REGISTER_ROAMING == acWlmDongleInfo[0].workState)) {
                        LTEManager.getInstance().updateLTEAuthenticationInfo(object :
                            CommonCallbacks.CompletionCallback {
                            override fun onSuccess() {
                                Log.i(TAG, "updateLTEAuthenticationInfo onSuccess: ")
                            }

                            override fun onFailure(error: IDJIError) {
                                Log.e(TAG, "updateLTEAuthenticationInfo onFailure: $error")
                            }

                        })
                        if (lteAuthenticationInfo?.isLTEAuthenticated == true) {
                            LTEManager.getInstance().getLTEEnhancedTransmissionType(object :
                                CommonCallbacks.CompletionCallbackWithParam<LTELinkType> {
                                override fun onSuccess(lteLinkType: LTELinkType) {
                                    Log.i(TAG, "getLTEEnhancedTransmissionType:${lteLinkType.name}")
                                    if (lteLinkType != LTELinkType.OCU_SYNC_LTE) {
                                        LTEManager.getInstance().setLTEEnhancedTransmissionType(
                                            LTELinkType.OCU_SYNC_LTE,
                                            object : CommonCallbacks.CompletionCallback {
                                                override fun onSuccess() {
                                                    Log.i(TAG, "开启图传增强成功")
                                                    ToastUtils.setResultToToast("开启图传增强成功！")
                                                }

                                                override fun onFailure(error: IDJIError) {
                                                    Log.i(TAG, "开启图传增强失败:$error")
                                                    ToastUtils.setResultToToast("开启图传增强失败！")
                                                }
                                            })
                                    }
                                }

                                override fun onFailure(error: IDJIError) {
                                    Log.i(TAG, "getLTEEnhancedTransmissionType onFailure:$error")
                                }
                            })
                            break
                        }
                    }

                }
                isLTEInit.set(false)
            })
        }
    }


}