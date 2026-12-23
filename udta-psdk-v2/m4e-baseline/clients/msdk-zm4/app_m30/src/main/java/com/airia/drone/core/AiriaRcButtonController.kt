package com.airia.drone.core

import dji.v5.ux.gimbal.GimbalTaskPriority
import com.fczw.aipatrol.autopilot.AiProvider
import com.fczw.aipatrol.autopilot.manualhelp.data.AiriaGunLunOperateData
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.GimbalKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.key.RemoteControllerKey
import dji.sdk.keyvalue.value.camera.CameraFocusMode
import dji.sdk.keyvalue.value.camera.CameraMeteringMode
import dji.sdk.keyvalue.value.camera.ThermalDisplayMode
import dji.sdk.keyvalue.value.common.CameraLensType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.common.DoublePoint2D
import dji.sdk.keyvalue.value.gimbal.GimbalMode
import dji.sdk.keyvalue.value.gimbal.GimbalResetType
import dji.sdk.keyvalue.value.remotecontroller.RcButtonAction
import dji.sdk.keyvalue.value.remotecontroller.RcCustomizableButton
import dji.v5.et.action
import dji.v5.et.cancelListen
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.et.listen
import dji.v5.et.set
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object AiriaRcButtonController {
    private var mLeftDialStateCallback: ((Int) -> Unit)? = null

    private var mLstLeftDialState: Int = 0

    private object holder {

    }

    private val RemoteControllerKeyKeyCustomButton1Down =
        RemoteControllerKey.KeyCustomButton1Down.create()
    private val RemoteControllerKeyKeyCustomButton2Down =
        RemoteControllerKey.KeyCustomButton2Down.create()
    private val RemoteControllerKeyKeyCustomButton3Down =
        RemoteControllerKey.KeyCustomButton3Down.create()
    private val RemoteControllerKeyKeyFiveDimensionPressedStatus =
        RemoteControllerKey.KeyFiveDimensionPressedStatus.create()
    private val RemoteControllerKeyKeyPauseButtonDown =
        RemoteControllerKey.KeyPauseButtonDown.create()

    private var customButtonActionTempForbidden = false

    @JvmStatic
    fun registerLeftDialStateCallback(callback: ((Int) -> Unit), register: Boolean) {
        mLeftDialStateCallback = if (register) {
            callback
        } else {
            null
        }
    }

    @JvmStatic
    fun tempForbiddenCustomButtonAction(forbidden: Boolean) {
        customButtonActionTempForbidden = forbidden
        Log.i(TAG, "update custom button action forbidden state: $forbidden")
    }

    @JvmStatic
    fun listenRcButtonDown() {
        RemoteControllerKeyKeyCustomButton1Down.cancelListen(holder)
        RemoteControllerKeyKeyCustomButton2Down.cancelListen(holder)
        RemoteControllerKeyKeyCustomButton3Down.cancelListen(holder)
        RemoteControllerKeyKeyFiveDimensionPressedStatus.cancelListen(holder)
        RemoteControllerKeyKeyCustomButton1Down.listen(holder) { button1down ->
            if (button1down == true) {
                KeyTools.createKey(
                    RemoteControllerKey.KeyRcFetchCustomButtonConfig,
                    ComponentIndexType.LEFT_OR_MAIN
                ).action(RcCustomizableButton.CUSTOM_BUTTON_C1, { it1 ->
                    Log.i(TAG, "KeyCustomButton1Down action get success :${it1.buttonAction}")
                    actionButton(it1.buttonAction)
                }) { it2 ->
                    Log.i(TAG, "KeyCustomButton1Down action get error :${it2}")
                }
            }
        }

        RemoteControllerKeyKeyCustomButton2Down.listen(holder) { button2down ->
            if (button2down == true) {
                KeyTools.createKey(
                    RemoteControllerKey.KeyRcFetchCustomButtonConfig,
                    ComponentIndexType.LEFT_OR_MAIN
                ).action(RcCustomizableButton.CUSTOM_BUTTON_C2, { it1 ->
                    Log.i(TAG, "KeyCustomButton2Down action get success :${it1.buttonAction}")
                    actionButton(it1.buttonAction)
                }) { it2 ->
                    Log.i(TAG, "KeyCustomButton2Down action get error :${it2}")
                }
            }
        }

        RemoteControllerKeyKeyCustomButton3Down.listen(holder) { button3down ->
            if (button3down == true) {
                KeyTools.createKey(
                    RemoteControllerKey.KeyRcFetchCustomButtonConfig,
                    ComponentIndexType.LEFT_OR_MAIN
                ).action(RcCustomizableButton.CUSTOM_BUTTON_C3, { it1 ->
                    Log.i(TAG, "KeyCustomButton3Down action get success :${it1.buttonAction}")
                    actionButton(it1.buttonAction)
                }) { it2 ->
                    Log.i(TAG, "KeyCustomButton3Down action get error :${it2}")
                }
            }
        }

        RemoteControllerKeyKeyFiveDimensionPressedStatus.listen(holder) { fdPressedStatus ->
            fdPressedStatus?.let {
                if (it.upwards == true) {
                    KeyTools.createKey(
                        RemoteControllerKey.KeyRcFetchCustomButtonConfig,
                        ComponentIndexType.LEFT_OR_MAIN
                    ).action(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_UP, { it1 ->
                        Log.i(
                            TAG,
                            "fdPressedStatus FIVE_D_UP action success :${it1.buttonAction}"
                        )
                        actionButton(it1.buttonAction)
                    }) { it2 ->
                        Log.i(TAG, "fdPressedStatus FIVE_D_UP action error :${it2}")
                    }
                }
                if (it.downwards == true) {
                    KeyTools.createKey(
                        RemoteControllerKey.KeyRcFetchCustomButtonConfig,
                        ComponentIndexType.LEFT_OR_MAIN
                    ).action(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_DOWN, { it1 ->
                        Log.i(
                            TAG,
                            "fdPressedStatus FIVE_D_DOWN action success :${it1.buttonAction}"
                        )
                        actionButton(it1.buttonAction)
                    }) { it2 ->
                        Log.i(TAG, "fdPressedStatus FIVE_D_DOWN action error :${it2}")
                    }
                }
                if (it.leftwards == true) {
                    KeyTools.createKey(
                        RemoteControllerKey.KeyRcFetchCustomButtonConfig,
                        ComponentIndexType.LEFT_OR_MAIN
                    ).action(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_LEFT, { it1 ->
                        Log.i(
                            TAG,
                            "fdPressedStatus FIVE_D_LEFT action success :${it1.buttonAction}"
                        )
                        actionButton(it1.buttonAction)
                    }) { it2 ->
                        Log.i(TAG, "fdPressedStatus FIVE_D_LEFT action error :${it2}")
                    }
                }
                if (it.rightwards == true) {
                    KeyTools.createKey(
                        RemoteControllerKey.KeyRcFetchCustomButtonConfig,
                        ComponentIndexType.LEFT_OR_MAIN
                    ).action(RcCustomizableButton.CUSTOM_BUTTON_FIVE_D_RIGHT, { it1 ->
                        Log.i(
                            TAG,
                            "fdPressedStatus FIVE_D_RIGHT action success :${it1.buttonAction}"
                        )
                        actionButton(it1.buttonAction)
                    }) { it2 ->
                        Log.i(TAG, "fdPressedStatus FIVE_D_RIGHT action error :${it2}")
                    }
                }
            }
        }
    }

    @JvmStatic
    fun listenGunLunOperation() {
        RemoteControllerKey.KeyRightDial.create().listen(holder, false) {
            Log.i(TAG, "右边滚轮拨动 控制云台的偏航行为 范围[-660,660]   $it")
            if (it != null) {
                AiriaGunLunOperateData.getInstance().rightDial = it.toFloat()
            };
        }
        RemoteControllerKey.KeyLeftDial.create().listen(holder, false) { value ->
            Log.i(TAG, "左边滚轮拨动 控制云台的俯仰行为 范围[-660,660]   $value")
            value?.let {
                if (it != null) {
                    AiriaGunLunOperateData.getInstance().leftDial = it.toFloat()
                }

                var nowValue = it
                if (nowValue > 0) {
                    nowValue = 1
                } else if (nowValue < 0) {
                    nowValue = -1
                }
                if (nowValue != mLstLeftDialState) {
                    mLstLeftDialState = nowValue
                    mLeftDialStateCallback?.invoke(mLstLeftDialState)
                }
            }
        }
        val b = RemoteControllerKey.KeyScrollWheel.create().canListen()
        if (b) {
            Log.i(TAG, "相机镜头变焦滚轮可以监听")
            RemoteControllerKey.KeyScrollWheel.create().listen(holder, false) {
                Log.i(TAG, "相机镜头变焦滚轮拨动  控制相机镜头变焦$it")
            }
        } else {
            Log.i(TAG, "相机镜头变焦滚轮不可以监听")
        }
    }

    @JvmStatic
    fun listenPauseButtonDown() {
        RemoteControllerKeyKeyPauseButtonDown.listen(holder, false) {
            it?.let {
                Log.i(TAG, "急停按钮：$it")
                if (it && AiProvider.getINSTANCE().isAiNavGo) {
                    Log.i(TAG, "急停按钮并且飞行模式处于JOYSTICK，退出速度控制模式")
                    AiProvider.getINSTANCE().stopAiNavPatrol(null)
                }
            }
        }
    }

    private fun actionButton(rcButtonAction: RcButtonAction) {
        if(GimbalTaskPriority.isHeld() && rcButtonAction.name.startsWith("GIMBAL"))return
        if (customButtonActionTempForbidden) {
            Log.i(TAG, "custom button action forbidden")
            return
        }
        when (rcButtonAction) {
            RcButtonAction.CUSTOM100 -> {
                KeyTools.createCameraKey(
                    CameraKey.KeyCameraZoomRatios,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_ZOOM
                ).get()?.let { it ->
                    if (it < 198) {
                        KeyTools.createCameraKey(
                            CameraKey.KeyCameraZoomRatios,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_ZOOM
                        ).set(it + 2.0, onSuccess = {
                            Log.i(TAG, "放大 CameraZoomRatios $it to ${it + 2.0} 成功")
                        }, onFailure = {
                            Log.i(TAG, "放大 CameraZoomRatios fail," + it.errorCode())
                        })
                    } else if (it < 200) {
                        KeyTools.createCameraKey(
                            CameraKey.KeyCameraZoomRatios,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_ZOOM
                        ).set(it + 1.0, onSuccess = {
                            Log.i(TAG, "放大 CameraZoomRatios $it to ${it + 1.0} 成功")
                        }, onFailure = {
                            Log.i(TAG, "放大 CameraZoomRatios fail," + it.errorCode())
                        })
                    }
                }
            }

            RcButtonAction.CUSTOM101 -> {
                KeyTools.createCameraKey(
                    CameraKey.KeyCameraZoomRatios,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_ZOOM
                ).get()?.let { it ->
                    if (it > 4) {
                        KeyTools.createCameraKey(
                            CameraKey.KeyCameraZoomRatios,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_ZOOM
                        ).set(it - 2.0, onSuccess = {
                            Log.i(TAG, "缩小 CameraZoomRatios $it to ${it - 2.0} 成功")
                        }, onFailure = {
                            Log.i(TAG, "缩小 CameraZoomRatios fail:" + it.errorCode())
                        })
                    } else if (it > 1) {
                        KeyTools.createCameraKey(
                            CameraKey.KeyCameraZoomRatios,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_ZOOM
                        ).set(it - 1.0, onSuccess = {
                            Log.i(TAG, "缩小 CameraZoomRatios $it to ${it - 1.0} 成功")
                        }, onFailure = {
                            Log.i(TAG, "缩小 CameraZoomRatios fail:" + it.errorCode())
                        })
                    }
                }
            }

            RcButtonAction.EVADD -> {
                KeyTools.createCameraKey(
                    CameraKey.KeyExposureCompensation,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_DEFAULT
                ).get()?.let { currentEv ->
                    KeyTools.createCameraKey(
                        CameraKey.KeyExposureCompensationRange,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    ).get()?.let { evs ->
                        evs.forEachIndexed { index, ev ->
                            if (ev.equals(currentEv) && index < evs.size - 1) {
                                KeyTools.createCameraKey(
                                    CameraKey.KeyExposureCompensation,
                                    ComponentIndexType.LEFT_OR_MAIN,
                                    CameraLensType.CAMERA_LENS_DEFAULT
                                ).set(evs[index + 1], {
                                    Log.i(TAG, "add EV $ev to ${evs[index + 1]}")
                                }) {
                                    Log.e(TAG, "add EV error: $it")
                                }
                            }
                        }
                    }
                }
            }

            RcButtonAction.EVMINUS -> {
                KeyTools.createCameraKey(
                    CameraKey.KeyExposureCompensation,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_DEFAULT
                ).get()?.let { currentEv ->
                    KeyTools.createCameraKey(
                        CameraKey.KeyExposureCompensationRange,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    ).get()?.let { evs ->
                        evs.forEachIndexed { index, ev ->
                            if (ev.equals(currentEv) && index > 0) {
                                KeyTools.createCameraKey(
                                    CameraKey.KeyExposureCompensation,
                                    ComponentIndexType.LEFT_OR_MAIN,
                                    CameraLensType.CAMERA_LENS_DEFAULT
                                ).set(evs[index - 1], {
                                    Log.i(TAG, "minus EV $ev to ${evs[index - 1]}")
                                }) {
                                    Log.e(TAG, "minus EV error: $it")
                                }
                            }
                        }
                    }
                }
            }

            RcButtonAction.IR_CUT -> {
                CameraKey.KeyIRCutEnabled.create().get({ enable ->
                    enable?.let {
                        CameraKey.KeyIRCutEnabled.create().set(!it, {
                            Log.i(TAG, "夜景模式 IRCutEnabled set ${!it} success ")
                            if (!it) {
                                ToastUtils.setResultToToast("夜景模式开启")
                            } else {
                                ToastUtils.setResultToToast("夜景模式关闭")
                            }
                        }) { error ->
                            Log.i(TAG, "夜景模式 IRCutEnabled set error $error")
                        }
                    }
                }) {
                    Log.i(TAG, "夜景模式 IRCutEnabled get error $it")
                }
            }

            RcButtonAction.CENTERMETERING -> {
                KeyTools.createCameraKey(
                    CameraKey.KeyCameraMeteringMode,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_DEFAULT
                ).set(CameraMeteringMode.CENTER, {
                    Log.i(TAG, "相机中央测光 success ")
                }) {
                    Log.i(TAG, "相机中央测光 error $it")
                }
            }

            RcButtonAction.CENTERFOCUS -> {
                centerFocus()
            }

            RcButtonAction.AELOCK -> {
                KeyTools.createCameraKey(
                    CameraKey.KeyAELockEnabled,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_ZOOM
                ).get()?.let { it ->
                    KeyTools.createCameraKey(
                        CameraKey.KeyAELockEnabled,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_ZOOM
                    ).set(!it, onSuccess = {
                        Log.i(TAG, "setAELock $it to ${!it} 成功")
                    }, onFailure = {
                        Log.i(TAG, "setAELock fail," + it.errorCode())
                    })
                }
            }

            RcButtonAction.AFMF -> {
                changeFocusMode()
            }

            RcButtonAction.CUSTOM103 -> {
                KeyTools.createCameraKey(
                    CameraKey.KeyThermalDisplayMode,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_THERMAL
                ).set(ThermalDisplayMode.THERMAL_ONLY, {
                    Log.i(TAG, "切换红外显示模式 成功")
                }) {
                    Log.i(TAG, "切换红外显示模式 fail," + it.errorCode())
                }
            }

            RcButtonAction.SWITCHWIDEZOOM -> {

            }

            RcButtonAction.SWITCHIRANDVL -> {

            }

            RcButtonAction.PALETTE_SWITCH -> {

            }

            RcButtonAction.FFC -> {

            }

            RcButtonAction.TEMPERATUREALERT -> {

            }

            RcButtonAction.CAMERASETTING -> {

            }

            RcButtonAction.PLAYBACK -> {

            }

            RcButtonAction.GIMBALCENTER -> {
                gimbalCenter()
            }

            RcButtonAction.GIMBALDOWN -> {
                gimbalDown()
            }

            RcButtonAction.GIMBALDOWNCENTER -> {
                GimbalKey.KeyGimbalCurrentAttitude.create().get()?.let {
                    if (abs(it.attitude.pitch + 90) < 3) {
                        gimbalCenter()
                    } else {
                        gimbalDown()
                    }
                }
            }

            RcButtonAction.GIMBALPITCH -> {
                GimbalKey.KeyGimbalReset.create().action(GimbalResetType.ONLY_PITCH, {
                    Log.i(TAG, "云台俯仰回中 成功")
                }) {
                    Log.i(TAG, "云台俯仰回中 fail," + it.errorCode())
                }
            }

            RcButtonAction.GIMBALPITCHDOWM -> {
                GimbalKey.KeyGimbalReset.create().action(GimbalResetType.PITCH_UP_OR_DOWN, {
                    Log.i(TAG, "云台俯仰向下 成功")
                }) {
                    Log.i(TAG, "云台俯仰向下 fail," + it.errorCode())
                }
            }

            RcButtonAction.GIMBALPITCHCENTERDOWN -> {
                GimbalKey.KeyGimbalCurrentAttitude.create().get()?.let {
                    if (abs(it.attitude.pitch + 90) < 3) {
                        GimbalKey.KeyGimbalReset.create().action(GimbalResetType.ONLY_PITCH, {
                            Log.i(TAG, "云台俯仰回中 成功")
                        }) {
                            Log.i(TAG, "云台俯仰回中 fail," + it.errorCode())
                        }
                    } else {
                        GimbalKey.KeyGimbalReset.create().action(GimbalResetType.PITCH_UP_OR_DOWN, {
                            Log.i(TAG, "云台俯仰向下 成功")
                        }) {
                            Log.i(TAG, "云台俯仰向下 fail," + it.errorCode())
                        }
                    }
                }
            }

            RcButtonAction.GIMBALMODE -> {
                GimbalKey.KeyGimbalMode.create().get()?.let {
                    when (it) {
                        GimbalMode.FREE -> {
                            GimbalKey.KeyGimbalMode.create().set(GimbalMode.YAW_FOLLOW, {
                                Log.i(TAG, "云台跟随模式切换 成功")
                            }) {
                                Log.i(TAG, "云台跟随模式切换 fail," + it.errorCode())
                            }
                        }

                        GimbalMode.YAW_FOLLOW -> {
                            GimbalKey.KeyGimbalMode.create().set(GimbalMode.FREE, {
                                Log.i(TAG, "云台自由模式切换 成功")
                            }) {
                                Log.i(TAG, "云台自由模式切换 fail," + it.errorCode())
                            }
                        }

                        else -> {
                            GimbalKey.KeyGimbalMode.create().set(GimbalMode.YAW_FOLLOW, {
                                Log.i(TAG, "云台跟随模式切换 成功")
                            }) {
                                Log.i(TAG, "云台跟随模式切换 fail," + it.errorCode())
                            }
                        }
                    }
                }

            }

            RcButtonAction.GIMBAL_YAW_RECENTER -> {
                GimbalKey.KeyGimbalReset.create().action(GimbalResetType.ONLY_YAW, {
                    Log.i(TAG, "云台偏航回中 成功")
                }) {
                    Log.i(TAG, "云台偏航回中 fail," + it.errorCode())
                }
            }

            RcButtonAction.BEACONON -> {

            }

            RcButtonAction.FOREARM -> {

            }

            RcButtonAction.UPDATEHOMEDRONE -> {

            }

            RcButtonAction.UPDATEHOMERC -> {

            }

            RcButtonAction.LIVEVIEWEXPAND -> {

            }

            RcButtonAction.SWITCHGIMBALFPV -> {

            }

            RcButtonAction.MAPSWITCH -> {

            }

            RcButtonAction.CLOSEDOWNVPS -> {

            }

            RcButtonAction.FULLSCREEN -> {

            }

            RcButtonAction.PINPOINTADD -> {

            }

            RcButtonAction.PINPOINTDELETE -> {

            }

            RcButtonAction.PINPOINT_NEXT -> {

            }

            RcButtonAction.PINPOINT_PREVIOUS -> {

            }

            RcButtonAction.LOOK_AT -> {

            }

            RcButtonAction.UNKNOWN -> {

            }

            else -> {}
        }
    }

    @JvmStatic
    fun gimbalCenter(): Boolean {
        if(GimbalTaskPriority.isHeld())return false
        val completableFuture = CompletableFuture<Boolean>()
        GimbalKey.KeyGimbalReset.create().action(GimbalResetType.PITCH_YAW, {
            Log.i(TAG, "云台回中 成功")
            completableFuture.complete(true)
        }) {
            Log.i(TAG, "云台回中 fail," + it.errorCode())
            completableFuture.complete(false)
        }
        try {
            return completableFuture.get(2, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Thread.currentThread().interrupt()
        }
        return false
    }

    @JvmStatic
    fun gimbalDown(): Boolean {
        if(GimbalTaskPriority.isHeld())return false
        val completableFuture = CompletableFuture<Boolean>()
        GimbalKey.KeyGimbalReset.create()
            .action(GimbalResetType.PITCH_UP_OR_DOWN_WITH_YAW_CENTER, {
                Log.i(TAG, "云台向下 成功")
                completableFuture.complete(true)
            }) {
                Log.i(TAG, "云台向下 fail," + it.errorCode())
                completableFuture.complete(false)
            }
        try {
            return completableFuture.get(2, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Thread.currentThread().interrupt()
        }
        return false
    }

    @JvmStatic
    fun gimbalYawCenterSync(): Boolean? {
        if(GimbalTaskPriority.isHeld())return false
        val routeGimbalGeneration=GimbalTaskPriority.generation()
        var count = 3;
        var result: Boolean? = null
        while (count-- > 0) {
            if(GimbalTaskPriority.isHeld() || GimbalTaskPriority.generation()!=routeGimbalGeneration)return false
            try {
                val completableFuture=CompletableFuture<Boolean>()
                GimbalKey.KeyGimbalReset.create().action(GimbalResetType.ONLY_YAW, {
                    Log.i(TAG, "云台偏航回中 成功")
                    completableFuture.complete(true)
                }) {
                    Log.i(TAG, "云台偏航回中 fail," + it.errorCode())
                    completableFuture.complete(false)
                }
                result = completableFuture.get(3, TimeUnit.SECONDS);
                if (result != null && result) {
                    break;
                } else {
                    Thread.sleep(1500)
                }
            } catch (e: Exception) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return result
    }

    @JvmStatic
    fun gimbalYawCenter(): Boolean {
        if(GimbalTaskPriority.isHeld())return false
        val completableFuture = CompletableFuture<Boolean>()
        GimbalKey.KeyGimbalReset.create().action(GimbalResetType.ONLY_YAW, {
            Log.i(TAG, "云台偏航回中 成功")
            completableFuture.complete(true)
        }) {
            Log.i(TAG, "云台偏航回中 fail," + it.errorCode())
            completableFuture.complete(false)
        }
        try {
            return completableFuture.get(2, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Thread.currentThread().interrupt()
        }
        return false
    }

    @JvmStatic
    fun changeFocusMode() {
        KeyTools.createCameraKey(
            CameraKey.KeyCameraFocusMode,
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_DEFAULT
        ).get()?.let {
            if (it == CameraFocusMode.MANUAL) {
                setFocusMode(CameraFocusMode.AF)
            } else {
                setFocusMode(CameraFocusMode.MANUAL)
            }
        }
    }

    @JvmStatic
    fun centerFocus(): Boolean {
        val completableFuture = CompletableFuture<Boolean>()
        KeyTools.createCameraKey(
            CameraKey.KeyCameraFocusTarget,
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_DEFAULT
        ).set(DoublePoint2D(0.5, 0.5), {
            Log.i(TAG, "中央点对焦 success ")
            completableFuture.complete(true)
        }) {
            Log.i(TAG, "中央点对焦 error $it")
            completableFuture.complete(false)
        }
        try {
            return completableFuture.get(2, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Thread.currentThread().interrupt()
        }
        return false
    }

    @JvmStatic
    fun setFocusMode(cameraFocusMode: CameraFocusMode): Boolean {
        val completableFuture = CompletableFuture<Boolean>()
        KeyTools.createCameraKey(
            CameraKey.KeyCameraFocusMode,
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_DEFAULT
        ).set(cameraFocusMode, {
            Log.i(TAG, "${cameraFocusMode.name} success ")
            completableFuture.complete(true)
        }) {
            Log.i(TAG, "${cameraFocusMode.name} error $it")
            completableFuture.complete(false)
        }
        try {
            return completableFuture.get(2, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Thread.currentThread().interrupt()
        }
        return false
    }

    private const val TAG = "Patrol@AiriaRcButtonController"
}