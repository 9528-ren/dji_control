package com.airia.drone.core

import android.graphics.RectF
import cn.maicro.util.Result
import com.airia.drone.data.AiriaDroneStatus
import com.fczw.aipatrol.data.LineTowerTaskData
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.GimbalKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.camera.CameraFocusMode
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.CameraLensType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.gimbal.GimbalAngleRotation
import dji.sdk.keyvalue.value.gimbal.GimbalAngleRotationMode
import dji.v5.et.action
import dji.v5.et.set
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil

object AiriaGridLinePhotoController {

    /*private const val defaultYaw: Double = 36.6 //12.2*3
    private const val defaultPitch: Double = 28.2 // 9.4*3*/
    /**
     * 广角下整个画幅的Yaw和Pitch的角度
     */
    private const val defaultYaw: Double = 72.0 //24*3
    private const val defaultPitch: Double = 55.8 //18.6*3

    private var targetRatios: Double = -1.0
    private var widthCount: Int = -1
    private var heightCount: Int = -1
    var targetCount: Int = -1

    /**
     * 广角位于中心的物体切换到变焦会往右上偏移
     * 识别框的offset为横向右偏移竖向上偏移
     */
    private var offsetYaw: Double = 0.0
    private var offsetPitch: Double = 0.0
    private var centerOffsetYaw: Double = 0.2   //变焦相对于广角往右偏移量
    private var centerOffsetPitch: Double = 0.7 //变焦相对于广角往上偏移量

    private var isTargetCenterOK: Boolean = false
    private var lastDetectTime: Long = 0
    private const val RadiusTolerance = 12.0
    private var heightTolerance: Double = -1.0

    private var stagePrefix = ""
    var rowIndex = -1
    var columnIndex = -1
    var screenWidth: Int = -1
    var screenHeight: Int = -1


    @JvmStatic
    fun resetPhotoIndex() {
        rowIndex = -1
        columnIndex = -1
    }

    @JvmStatic
    fun resetAngleFlag() {
        isSetAngle = false
        targetRatios = -1.0
        widthCount = -1
        heightCount = -1
        targetCount = -1
        isTargetCenterOK = false
        lastDetectTime = 0
        heightTolerance = -1.0
    }

    @JvmStatic
    fun gridLineCaptureAction(
        isTask: Boolean,
        lineTowerTaskData: LineTowerTaskData?,
        currentDirection: String
    ) {
        stagePrefix = "网格拍照"
        AiriaFlightController.hoverAircraft()
        AiriaRcButtonController.setFocusMode(CameraFocusMode.AFC)
        try {
            Thread.sleep(500)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return
        }
        val eachPitch = defaultPitch / targetCount
        val eachYaw = defaultYaw / targetCount
        Log.i(TAG, "$stagePrefix widthCount : $widthCount heightCount :$heightCount")
        Log.i(TAG, "$stagePrefix eachYaw : $eachYaw eachPitch :$eachPitch")
        if (setTargetRatiosZoomSource(targetRatios)) {
            for (i in 0 until heightCount) {
                rowIndex++
                for (j in 0 until widthCount) {
                    columnIndex = j
                    Log.i(TAG, "$stagePrefix i : $i j :$j")
                    Log.i(TAG, "$stagePrefix rowIndex : $rowIndex columnIndex :$columnIndex")
                    val beforePitch = AiriaDroneStatus.getDroneStatus().gimbalPitch
                    val beforeYaw = AiriaDroneStatus.getDroneStatus().gimbalYaw
                    Log.i(TAG, "$stagePrefix beforePitch : $beforePitch beforeYaw :$beforeYaw")
                    if (j == 0) {
                        if (i == 0) {
                            if (rotateGimbal(
                                    (offsetPitch /* + centerOffsetPitch*/ + ((heightCount.toDouble() / 2) - 0.5) * eachPitch).toFloat(),
                                    (offsetYaw/* + centerOffsetYaw */ - ((widthCount.toDouble() / 2) - 0.5) * eachYaw).toFloat()
                                )
                            ) {
                                try {
                                    Thread.sleep(500)
                                } catch (e: InterruptedException) {
                                    Thread.currentThread().interrupt()
                                    return
                                }
                                val afterPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch
                                val afterYaw = AiriaDroneStatus.getDroneStatus().gimbalYaw
                                Log.i(
                                    TAG,
                                    "$stagePrefix afterPitch : $afterPitch afterYaw :$afterYaw"
                                )
                                Log.i(
                                    TAG,
                                    "$stagePrefix realRotatePitch : ${afterPitch - beforePitch} realRotateYaw :${afterYaw - beforeYaw}"
                                )
                                takePhotoAction(isTask, lineTowerTaskData, currentDirection)
                            }
                        } else {
                            if (rotateGimbal(
                                    -eachPitch.toFloat(),
                                    -(eachYaw * (widthCount - 1)).toFloat()
                                )
                            ) {
                                try {
                                    Thread.sleep(500)
                                } catch (e: InterruptedException) {
                                    Thread.currentThread().interrupt()
                                    return
                                }
                                val afterPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch
                                val afterYaw = AiriaDroneStatus.getDroneStatus().gimbalYaw
                                Log.i(
                                    TAG,
                                    "$stagePrefix afterPitch : $afterPitch afterYaw :$afterYaw"
                                )
                                Log.i(
                                    TAG,
                                    "$stagePrefix realRotatePitch : ${afterPitch - beforePitch} realRotateYaw :${afterYaw - beforeYaw}"
                                )
                                takePhotoAction(isTask, lineTowerTaskData, currentDirection)
                            }
                        }
                    } else {
                        if (rotateGimbal(null, eachYaw.toFloat())) {
                            try {
                                Thread.sleep(500)
                            } catch (e: InterruptedException) {
                                Thread.currentThread().interrupt()
                                return
                            }
                            val afterPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch
                            val afterYaw = AiriaDroneStatus.getDroneStatus().gimbalYaw
                            Log.i(TAG, "$stagePrefix afterPitch : $afterPitch afterYaw :$afterYaw")
                            Log.i(
                                TAG,
                                "$stagePrefix realRotatePitch : ${afterPitch - beforePitch} realRotateYaw :${afterYaw - beforeYaw}"
                            )
                            takePhotoAction(isTask, lineTowerTaskData, currentDirection)
                        }
                    }

                }
            }
            AiriaRcButtonController.gimbalCenter()
            AiriaCamera.setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA)
        }
    }

    @JvmStatic
    fun takePhotoAction(
        isTask: Boolean,
        lineTowerTaskData: LineTowerTaskData?,
        currentDirection: String
    ) {
        var result = AiriaCamera.shootPhotoSync()
        if (result != null) {
            Log.i(TAG, "takePhotoAction 第一遍尝试拍照失败")
            try {
                Thread.sleep(2500)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
            result = AiriaCamera.shootPhotoSync()
            if (result == null) {
                if (isTask) {
                    lineTowerTaskData?.updatePhotoInfoList(
                        0,
                        rowIndex,
                        columnIndex,
                        AiriaDroneStatus.getDroneStatus().aircraftYaw,
                        currentDirection,
                        widthCount,
                        towerPanoramaRect,
                        0, 0, null
                    )
                }
            } else {
                Log.i(TAG, "takePhotoAction 第二遍尝试拍照失败")
            }
        } else {
            if (isTask) {
                lineTowerTaskData?.updatePhotoInfoList(
                    0,
                    rowIndex,
                    columnIndex,
                    AiriaDroneStatus.getDroneStatus().aircraftYaw,
                    currentDirection,
                    widthCount,
                    towerPanoramaRect,
                    0, 0, null
                )
            }
        }

    }

    @JvmStatic
    fun rotateGimbal(rotatePitch: Float?, rotateYaw: Float?): Boolean {
        var targetPitch: Double = AiriaDroneStatus.getDroneStatus().gimbalPitch
        var targetYaw: Double = AiriaDroneStatus.getDroneStatus().gimbalYaw
        var isRotated = false
        var count = 3
        var result: String? = "旋转失败"
        while (count-- > 0) {
            try {
                val completableFuture = CompletableFuture<String?>()
                val rotation = GimbalAngleRotation()
                rotation.mode = GimbalAngleRotationMode.RELATIVE_ANGLE
                rotation.duration = 0.1
                rotation.pitchIgnored = true
                rotatePitch?.let {
                    rotation.pitch = rotatePitch.toDouble()
                    rotation.pitchIgnored = false
                    targetPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch + rotatePitch
                }
                rotation.yawIgnored = true
                rotateYaw?.let {
                    rotation.yaw = rotateYaw.toDouble()
                    rotation.yawIgnored = false
                    targetYaw = AiriaDroneStatus.getDroneStatus().gimbalYaw + rotateYaw
                }
                rotation.rollIgnored = true
                KeyTools.createKey(
                    GimbalKey.KeyRotateByAngle,
                    ComponentIndexType.LEFT_OR_MAIN
                ).action(rotation, onSuccess = {
                    Log.i(TAG, "云台角度矫正pitch=$rotatePitch yaw=$rotateYaw 发送成功")
                    completableFuture.complete(null)
                }, onFailure = {
                    Log.i(TAG, "云台角度矫正pitch=$rotatePitch yaw=$rotateYaw 发送失败," + it.errorCode())
                    completableFuture.complete(it.errorCode())
                })
                result = completableFuture.get(2, TimeUnit.SECONDS)
                if (result == null) {
                    var count = 100
                    do {
                        try {
                            Thread.sleep(20)
                            if (abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < 1 && abs(
                                    AiriaDroneStatus.getDroneStatus().gimbalYaw - targetYaw
                                ) < 1
                            ) {
                                Log.i(TAG, "云台角度矫正pitch=$rotatePitch yaw=$rotateYaw 成功")
                                isRotated = true
                                return true
                            }
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                            break
                        }
                    } while (count-- > 0)
                    if (!isRotated) {
                        Log.i(TAG, "云台角度矫正pitch=$rotatePitch yaw=$rotateYaw 失败")
                    }
                } else {
                    Thread.sleep(2000)
                }
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                break
            }
        }
        return isRotated
    }

    var isSetAngle = false

    @JvmStatic
    fun setAngle(
        results: List<Result>?,
        ratios: Double,
        target: Int,
        width: Int,
        height: Int
    ): Boolean {
        stagePrefix = "设置拍摄网格角度"
        if (isSetAngle) {
            return true
        }
        AiriaFlightController.hoverAircraft()
        if (results == null || results.isEmpty()) {
            Log.i(TAG, "$stagePrefix 未识别到，刹住 ")
            return false
        } else {
            var haveTarget = false
            var closedTowerHeadResult: Result? = null
            for (result in results) {
                Log.i(TAG, "$stagePrefix result:$result")
                if (result.label == target && result.isTargetRectCrossCenterXOfView(width)) {
                    haveTarget = true
                    if (closedTowerHeadResult == null) {
                        closedTowerHeadResult = result
                    } else if (result.notOnEdgeAndCloserToBottomThan(closedTowerHeadResult, width)) {
                        closedTowerHeadResult = result
                    }
                }
            }
            if (closedTowerHeadResult == null) {
                Log.i(TAG, "$stagePrefix 未识别到目标，刹住 ")
                return false
            }
            Log.i(TAG, stagePrefix + " 当前 " + if (haveTarget) "，识别到了目标" else "，未识别目标")
            if (haveTarget) {
                val xD = closedTowerHeadResult.centerX - width / 2
                val yD = height / 2 - closedTowerHeadResult.centerY
                setTargetAngle(
                    ratios,
                    closedTowerHeadResult.width,
                    closedTowerHeadResult.height,
                    width,
                    height,
                    /*xD,
                    yD*/
                    0f, 0f
                )
                isSetAngle = true
                return true
            }
        }
        return false
    }

    @JvmStatic
    fun setTargetCount(ratios: Double) {
        targetRatios = ratios
        targetCount = targetRatios.toInt() + 1
        Log.i(TAG, "$stagePrefix 当前 targetRatios :$targetRatios targetCount :$targetCount")
    }

    @JvmStatic
    fun setTargetAngle(
        ratios: Double,
        rectWidth: Float,
        rectHeight: Float,
        width: Int,
        height: Int,
        xOffset: Float,
        yOffSet: Float
    ) {
        stagePrefix = "设置目标角度"
        screenWidth = width
        screenHeight = height
        val xScale = rectWidth / screenWidth
        val yScale = rectHeight / screenHeight
        offsetYaw = defaultYaw * (xOffset / screenWidth)
        offsetPitch = defaultPitch * (yOffSet / screenHeight)
        Log.i(TAG, "$stagePrefix 当前 rectWidth :$rectWidth , rectHeight :$rectHeight ")
        Log.i(TAG, "$stagePrefix 当前 xScale :$xScale , yScale :$yScale ")
        Log.i(TAG, "$stagePrefix 当前 xOffset :$xOffset , yOffSet :$yOffSet ")
        Log.i(TAG, "$stagePrefix 当前 offsetYaw :$offsetYaw , offSetPitch :$offsetPitch ")
        targetRatios = ratios
        targetCount = targetRatios.toInt() + 1
        val realWidth = xScale * targetCount
        val realHeight = yScale * targetCount
        if (targetCount % 2 == 1) {
            widthCount = if (ceil(realWidth).toInt() % 2 == 1) {
                if (ceil(realWidth).toInt() > targetCount) targetCount else {
                    if (ceil(realWidth) - realWidth < 0.1) ceil(realWidth).toInt() + 1
                    else ceil(realWidth).toInt()
                }
            } else {
                if (ceil(realWidth).toInt() + 1 > targetCount) targetCount else ceil(realWidth).toInt() + 1
            }
            heightCount = if (ceil(realHeight).toInt() % 2 == 1) {
                if (ceil(realHeight).toInt() > targetCount) targetCount else {
                    if (ceil(realHeight) - realHeight < 0.1) ceil(realHeight).toInt() + 1
                    else ceil(realHeight).toInt()
                }
            } else {
                if (ceil(realHeight).toInt() + 1 > targetCount) targetCount else ceil(realHeight).toInt() + 1
            }
        } else {
            widthCount = if (ceil(realWidth).toInt() % 2 == 1) {
                if (ceil(realWidth).toInt() + 1 > targetCount) targetCount else ceil(realWidth).toInt() + 1
            } else {
                if (ceil(realWidth).toInt() > targetCount) targetCount else {
                    if (ceil(realWidth) - realWidth < 0.1) ceil(realWidth).toInt() + 1
                    else ceil(realWidth).toInt()
                }
            }
            heightCount = if (ceil(realHeight).toInt() % 2 == 1) {
                if (ceil(realHeight).toInt() + 1 > targetCount) targetCount else ceil(realHeight).toInt() + 1
            } else {
                if (ceil(realHeight).toInt() > targetCount) targetCount else {
                    if (ceil(realHeight) - realHeight < 0.1) ceil(realHeight).toInt() + 1
                    else ceil(realHeight).toInt()
                }
            }
        }
        /*targetCount = targetRatios.toInt() + 1
        widthCount = ceil(xScale * targetCount).toInt()
        heightCount = ceil(yScale * targetCount).toInt()*/
        Log.i(TAG, "$stagePrefix 当前 targetRatios :$targetRatios targetCount :$targetCount")
        Log.i(TAG, "$stagePrefix 当前 realWidth :$realWidth realHeight :$realHeight")
        Log.i(TAG, "$stagePrefix 当前 widthCount :$widthCount heightCount :$heightCount")
    }

    private var towerPanoramaRect: RectF = RectF()

    @JvmStatic
    fun setTargetRatiosZoomSource(ratios: Double): Boolean {
        val completableFuture = CompletableFuture<Boolean>()
        var error: String? = null
        KeyTools.createCameraKey(
            CameraKey.KeyCameraVideoStreamSource,
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_DEFAULT
        ).set(CameraVideoStreamSourceType.ZOOM_CAMERA, {
            Log.i(TAG, "ZOOM_CAMERA success ")
            KeyTools.createCameraKey(
                CameraKey.KeyCameraZoomRatios,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_ZOOM
            ).set(ratios, onSuccess = {
                Log.i(TAG, "设置 CameraZoomRatios $ratios 成功")
                completableFuture.complete(true)

            }, onFailure = {
                Log.i(TAG, "设置 CameraZoomRatios $ratios fail:${it.errorCode()}")
                error = "设置 CameraZoomRatios 失败:" + it.errorCode()
                completableFuture.complete(false)
            })
        }) {
            error = "设置 ZOOM_CAMERA 失败:" + it.errorCode()
            completableFuture.complete(false)
            Log.i(TAG, "ZOOM_CAMERA error $it")
        }
        try {
            if (!completableFuture.get()) {
                Log.e(TAG, "setTargetRatiosZoomSource :$error")
                return false
            } else {
                var count = 100
                while (count-- > 0) {
                    if (abs(AiriaCamera.getZoomRatio() - ratios) < 0.3) {
                        Thread.sleep(100)
                        break
                    } else {
                        Log.i(TAG, "等待设置焦距倍数到位,当前为${AiriaCamera.getZoomRatio()}")
                    }
                    Thread.sleep(100)
                }
                return true
            }
        } catch (e: Exception) {
            Thread.currentThread().interrupt()
            Log.printErrStackTrace(TAG, e, error)
            return false
        }
    }

    @JvmStatic
    fun getNowTowerDirection(step: Int, currentDirection: String): String {
        when (step) {
            1 -> {
                val aircraftYaw = AiriaDroneStatus.getDroneStatus().aircraftYaw
                return if (-45 <= aircraftYaw && aircraftYaw <= 45) {
                    "N"
                } else if (aircraftYaw in 45.0..135.0) {
                    "E"
                } else if (-135 <= aircraftYaw && aircraftYaw <= -45) {
                    "W"
                } else {
                    "S"
                }
            }
            2 -> {
                when (currentDirection) {
                    "N" -> {
                        return "E"
                    }
                    "E" -> {
                        return "S"
                    }
                    "S" -> {
                        return "W"
                    }
                    "W" -> {
                        return "N"
                    }
                }
            }
            3 -> {
                when (currentDirection) {
                    "N" -> {
                        return "S"
                    }
                    "E" -> {
                        return "W"
                    }
                    "S" -> {
                        return "N"
                    }
                    "W" -> {
                        return "E"
                    }
                }
            }
            4 -> {
                when (currentDirection) {
                    "N" -> {
                        return "w"
                    }
                    "E" -> {
                        return "N"
                    }
                    "S" -> {
                        return "E"
                    }
                    "W" -> {
                        return "S"
                    }
                }
            }
        }
        return "W"
    }

    private const val TAG = "Patrol@JiJian@AiriaGridLinePhotoController"


}