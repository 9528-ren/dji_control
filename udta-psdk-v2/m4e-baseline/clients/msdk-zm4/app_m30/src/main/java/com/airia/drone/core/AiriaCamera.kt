package com.airia.drone.core

import dji.v5.ux.gimbal.GimbalTaskPriority
import android.graphics.RectF
import android.util.SparseArray
import android.widget.TextView
import androidx.lifecycle.MutableLiveData
import com.airia.drone.application.App
import com.airia.drone.callback.CameraCallback
import com.airia.drone.callback.TaskDataCallback
import com.airia.drone.core.AiriaFlightController.droneActionCallbackSparseArray
import com.airia.drone.data.AiriaDroneStatus
import com.fczw.aipatrol.autopilot.AiProvider
import com.fczw.aipatrol.autopilot.manualhelp.data.AiriaGunLunOperateData
import com.fczw.aipatrol.data.LineTowerTaskData
import com.fczw.aipatrol.data.TaskDataBean
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.DayNightUtil
import com.fczw.aipatrol.util.FileUtil
import com.fczw.aipatrol.util.GsonUtil
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.CameraKey.KeyCameraVideoStreamSourceRange
import dji.sdk.keyvalue.key.DJIKey
import dji.sdk.keyvalue.key.GimbalKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.camera.*
import dji.sdk.keyvalue.value.common.*
import dji.sdk.keyvalue.value.file.FileListRequestTimeOrderType
import dji.sdk.keyvalue.value.gimbal.CtrlInfo
import dji.sdk.keyvalue.value.gimbal.GimbalAngleRotation
import dji.sdk.keyvalue.value.gimbal.GimbalAngleRotationMode
import dji.sdk.keyvalue.value.gimbal.GimbalSpeedRotation
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.et.*
import dji.v5.manager.datacenter.media.*
import dji.v5.utils.common.LogUtils
import dji.v5.ux.core.base.DJISDKModel
import io.reactivex.rxjava3.core.Single
import java.io.*
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class AiriaCamera {


    companion object {

        //        private var zoomLens: Lens? = null
//        private var mGimbal: Gimbal? = null
        private var cameraType: CameraType? = null
        private var zoomType = -1
        private var focalLengthStep = 0
        private var cameraConnect = false;
        private var gimbalConnect = false;

        val focalLengthDecription: String
            get() = "焦距:" + focalLength
        private val isCameranit = AtomicBoolean(false)
        private val cameraCallbackSparseArray: SparseArray<CameraCallback> =
            SparseArray<CameraCallback>()

        //        private val gimbalCallbackSparseArray: SparseArray<GimbalState.Callback> =
//            SparseArray<GimbalState.Callback>()
        private const val TAG = "Patrol@AiriaCamera"
        private const val TAG_2 = "Patrol@AiriaCamera_XXX"
        private const val TAG_JIJIAN = "Patrol@JiJian@AiriaCamera"
        private const val M3_ZERO_YAW_CENTER_DURATION = 0.18
        private const val M3_ZERO_YAW_CENTER_CONFIRM_TOLERANCE = 1.8f
        private const val M3_ZERO_YAW_CENTER_CROSS_CONFIRM_TOLERANCE = 2.2f
        private val CameraKeyKeyConnection = CameraKey.KeyConnection.create()
        private val GimbalKeyKeyConnection = GimbalKey.KeyConnection.create()
        private var CameraKeyKeyCameraVideoStreamSource: DJIKey<CameraVideoStreamSourceType?>? =
            null
        private var CameraVideoStreamSourceRange: DJIKey<MutableList<CameraVideoStreamSourceType>>? =
            null
        private var CameraKeyKeyIsShootingPhoto: DJIKey<Boolean?>? = null
        private var CameraKeyKeyCameraType: DJIKey<CameraType?>? = null
        private var CameraKeyKeyCameraMode: DJIKey<CameraMode?>? = null
        private var CameraKeyKeyIsRecording: DJIKey<Boolean?>? = null
        private var CameraKeyKeyCameraZoomFocalLength: DJIKey<Int?>? = null
        private var CameraKeyKeyCameraHybridZoomFocalLength: DJIKey<Int?>? = null
        private var CameraKeyKeySuperResolutionInfo: DJIKey<SuperResolutionInfo?>? = null

        private var CameraKeyKeyExposureSettings: DJIKey<CameraExposureSettings?>? = null
        private var CameraKeyKeyCameraFocusState: DJIKey<CameraFocusState?>? = null
        private var CameraKeyKeyCameraMeteringMode: DJIKey<CameraMeteringMode?>? = null
        private var CameraKeyKeyNewlyGeneratedMediaFile: DJIKey<GeneratedMediaFileInfo?>? = null
        private var CameraKeyKeyCameraStorageInfoState: DJIKey<CameraStorageStateMsg?>? = null
        private var CameraKeyCameraStorageInfos: DJIKey<CameraStorageInfos?>? = null

        private var GimbalKeyKeyGimbalAttitude: DJIKey<Attitude?>? = null
        private var GimbalKeyKeyYawRelativeToAircraftHeading: DJIKey<Double?>? = null
        private var GimbalKeyKeyLaserMeasureInformation: DJIKey<LaserMeasureInformation?>? = null

        private var GimbalKeyKeyRotateBySpeed =
            KeyTools.createKey(GimbalKey.KeyRotateBySpeed, ComponentIndexType.LEFT_OR_MAIN)
        private var GimbalKeyKeyRotateByAngle =
            KeyTools.createKey(GimbalKey.KeyRotateByAngle, ComponentIndexType.LEFT_OR_MAIN)
        private var CameraKeyKeyLinkZoomEnabled = CameraKey.KeyLinkZoomEnabled.createCamera(
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_THERMAL
        )
        private var CameraKeyKeyStartShootPhotoLENS_ZOOM = KeyTools.createCameraKey(
            CameraKey.KeyStartShootPhoto,
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_ZOOM
        )
        private var CameraKeyKeyAELockEnabledLENS_ZOOM = KeyTools.createCameraKey(
            CameraKey.KeyAELockEnabled,
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_ZOOM
        )
        private var CameraKeyKeyCameraFocusModeLENS_ZOOM = KeyTools.createCameraKey(
            CameraKey.KeyCameraFocusMode,
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_ZOOM
        )

        private var CameraKeyKeyThermalZoomRatios = KeyTools.createCameraKey(
            CameraKey.KeyThermalZoomRatios,
            ComponentIndexType.LEFT_OR_MAIN,
            CameraLensType.CAMERA_LENS_THERMAL
        )


        val GIMBAL_PITCH_MAX = 35f
        val GIMBAL_PITCH_MIN = -90f

        fun setCameraShootCallback(key: Int, cameraCallback: CameraCallback?) {
            if (cameraCallback == null) {
                cameraCallbackSparseArray.remove(key)
            } else {
                cameraCallbackSparseArray.append(key, cameraCallback)
                Log.i(TAG, "此时监听拍照的回调数量  " + cameraCallbackSparseArray.size())
            }
        }

        @JvmStatic
        fun setPhotoAspectRatio(photoRatio: PhotoRatio) {
            KeyTools.createCameraKey(
                CameraKey.KeyPhotoRatio,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_ZOOM
            ).set(photoRatio,
                onSuccess = {
                    Log.i(TAG, "set cameraPhotoAspectRatio to $photoRatio succeed")
                }, onFailure = {
                    Log.i(TAG, "set cameraPhotoAspectRatio to $photoRatio fail," + it.errorCode())
                })
        }


        @JvmStatic
        fun setPhotoSaveType(saveCurrent: Boolean, vararg photoType: LiveViewSourceCameraType) {
            val tmp = CameraStreamSettingsMsg(
                saveCurrent,
                if (photoType == null || photoType.isEmpty())
                    ArrayList<LiveViewSourceCameraType>()
                else
                    photoType.asList()
            )
            KeyTools.createCameraKey(
                CameraKey.KeyCaptureCameraStreamInfoSettings,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).set(tmp,
                onSuccess = {
                    Log.i(TAG, "set CameraStreamInfoSettings to $tmp succeed")
                }, onFailure = {
                    Log.i(TAG, "set CameraStreamInfoSettings to $tmp fail," + it.errorCode())
                })
        }


        @JvmStatic
        fun getCameraType(): CameraType {
            return if (cameraType == null) {
                CameraType.NOT_SUPPORTED;
            } else {
                cameraType as CameraType;
            }
        }

        @JvmStatic
        fun init() {
            if (isCameranit.compareAndSet(false, true)) {
                AiriaThreadPoolManager.execute(Runnable {
                    while (!gimbalConnect || !cameraConnect) {
                        try {
                            Thread.sleep(1000)
                            cameraConnect = CameraKeyKeyConnection.get() ?: false;
                            gimbalConnect = GimbalKeyKeyConnection.get() ?: false;
                            Log.d(TAG, "wait camera and gimbal available")
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                            isCameranit.set(false)
                            return@Runnable
                        }
                    }
                    isRotatingGimbal.set(false)
                    Log.d(TAG, "监听相机状态")

                    CameraVideoStreamSourceRange?.cancelListen(this)
                    CameraVideoStreamSourceRange = KeyTools.createKey(
                        KeyCameraVideoStreamSourceRange,
                        ComponentIndexType.LEFT_OR_MAIN
                    )
                    CameraVideoStreamSourceRange!!.listen(this, getOnce = true, onChange = {
                        val supportThermal =
                            it?.contains(CameraVideoStreamSourceType.INFRARED_CAMERA) ?: false
                        Log.i(TAG, "support thermal: $supportThermal")
                        AiriaDroneStatus.copySupportThermal(supportThermal)
                    })

                    CameraKeyKeyIsShootingPhoto?.cancelListen(this)
                    CameraKeyKeyIsShootingPhoto = KeyTools.createCameraKey(
                        CameraKey.KeyIsShootingPhoto,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    )
                    CameraKeyKeyIsShootingPhoto?.listen(this, getOnce = true, onChange = {
                        Log.i(TAG, "相机拍照状态:$it")
                        if (!AiriaDroneStatus.getDroneStatus().isShootingSinglePhoto && it == true) {
                            for (i in 0 until cameraCallbackSparseArray.size()) {
                                if (cameraCallbackSparseArray.valueAt(i) != null) {
                                    cameraCallbackSparseArray.valueAt(i).shooting()
                                }
                            }
                        }
                        AiriaDroneStatus.copyCameraShooting(it ?: false)
                    })

                    CameraKeyKeyCameraType?.cancelListen(this)
                    CameraKeyKeyCameraType = KeyTools
                        .createCameraKey(
                            CameraKey.KeyCameraType,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_DEFAULT
                        );
                    cameraType = CameraKeyKeyCameraType?.get();
                    Log.d(TAG, "相机类型$cameraType")

                    CameraKeyKeyCameraMode?.cancelListen(this)
                    CameraKeyKeyCameraMode = KeyTools.createCameraKey(
                        CameraKey.KeyCameraMode,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    )
                    CameraKeyKeyCameraMode?.listen(this, getOnce = true, onChange = { it ->
                        Log.i(TAG, "CameraMode change $it")
                        AiriaDroneStatus.copyCameraMode(it)
                        CameraKeyKeyCameraStorageInfoState?.get(onSuccess = { cameraStorageStateMsg ->
                            cameraStorageStateMsg?.storageInfos?.forEach { cameraStorageState ->
                                AiriaDroneStatus.copyCameraStorageState(cameraStorageState)
                                if (droneActionCallbackSparseArray.size() > 0) {
                                    for (i in 0 until droneActionCallbackSparseArray.size()) {
                                        droneActionCallbackSparseArray.valueAt(i)
                                            .onPhotoVideoSwitch()
                                    }
                                }
                            }
                        }, onFailure = { cameraStorageStateMsg ->
                            Log.i(TAG, "获取到CameraStorageState失败，$cameraStorageStateMsg")
                        })
                        CameraKeyCameraStorageInfos?.get(onSuccess = { cameraStorageInfos ->
                            cameraStorageInfos?.cameraStorageInfoList?.forEach { cameraStorageInfo ->
                                AiriaDroneStatus.copyCameraStorageInfo(cameraStorageInfo)
                                if (droneActionCallbackSparseArray.size() > 0) {
                                    for (i in 0 until droneActionCallbackSparseArray.size()) {
                                        droneActionCallbackSparseArray.valueAt(i)
                                            .onPhotoVideoSwitch()
                                    }
                                }
                            }
                        }, onFailure = { cameraStorageInfos ->
                            Log.i(TAG, "获取到CameraStorageInfo失败，$cameraStorageInfos")
                        })

                    })

                    CameraKeyKeyIsRecording?.cancelListen(this)
                    CameraKeyKeyIsRecording = KeyTools.createCameraKey(
                        CameraKey.KeyIsRecording,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    )
                    CameraKeyKeyIsRecording?.listen(this, getOnce = true, onChange = {
                        Log.i(TAG, "相机录像状态 $it")
                        AiriaDroneStatus.copyCameraIsRecording(it)
                    })

                    CameraKeyKeyExposureSettings?.cancelListen(this)
                    CameraKeyKeyExposureSettings =
                        KeyTools.createCameraKey(
                            CameraKey.KeyExposureSettings,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_DEFAULT
                        )
                    CameraKeyKeyExposureSettings?.listen(this, getOnce = true, onChange = {
                        AiriaDroneStatus.copyExposureSettings(it)
                    })


                    CameraKeyKeyCameraFocusState?.cancelListen(this)
                    CameraKeyKeyCameraFocusState = KeyTools.createCameraKey(
                        CameraKey.KeyCameraFocusState,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    )
                    CameraKeyKeyCameraFocusState?.listen(this, getOnce = true, onChange = {
                        AiriaDroneStatus.copyFocusState(it)
                    })


                    CameraKeyKeyCameraMeteringMode?.cancelListen(this)
                    CameraKeyKeyCameraMeteringMode =
                        KeyTools.createCameraKey(
                            CameraKey.KeyCameraMeteringMode,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_DEFAULT
                        )
                    CameraKeyKeyCameraMeteringMode?.listen(this, getOnce = true, onChange = {
                        AiriaDroneStatus.copyMeteringMode(it)
                    })


                    CameraKeyKeyNewlyGeneratedMediaFile?.cancelListen(this)
                    CameraKeyKeyNewlyGeneratedMediaFile = KeyTools.createCameraKey(
                        CameraKey.KeyNewlyGeneratedMediaFile,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    )
                    CameraKeyKeyNewlyGeneratedMediaFile?.listen(this, getOnce = true, onChange = {
                        it?.let {
                            AiriaDroneStatus.copyNewGeneratedMediaFileInfo(it)
                            val index: Int = it.index
                            val dcfType: DCFCameraType = it.dcf_type
                            val fileSize: Long = it.fileSize?.toLong() ?: 0
                            val timeCreate: String = it.createTime?.toString() ?: "N/A"
                            val dirNo: Int = it.dir_no
                            val fileNo: Int = it.file_no
                            Thread.currentThread().priority = Thread.MAX_PRIORITY
                            Log.i(TAG, "check@@ 3" + Thread.currentThread().toString())
                            AiriaThreadPoolManager.execute {
                                Log.i(TAG, "check@@ 4" + Thread.currentThread().toString())
                                Thread.currentThread().priority = Thread.MAX_PRIORITY
                                for (i in 0 until cameraCallbackSparseArray.size()) {
                                    //目前暂时不处理红外照片，如有项目需要，需要修改TaskDataBean来做单点多张的记录
                                    if (cameraCallbackSparseArray.valueAt(i) != null) {
                                        if (dcfType != DCFCameraType.INFRARED) {
                                            Log.i(
                                                "调用onNewPhoto参数",
                                                "   " + i + "  index=" + index + " fileSize=" + fileSize +
                                                        " timeCreate=" + timeCreate + " getType=" + getType(
                                                    dcfType
                                                ) +
                                                        " dirNo=" + dirNo + "  fileNo=" + fileNo
                                            )
                                            if (getType(dcfType) < 1) {
                                                return@execute
                                            }
                                            cameraCallbackSparseArray.valueAt(i).onNewPhoto(
                                                index,
                                                fileSize,
                                                timeCreate,
                                                getType(dcfType),
                                                dirNo,
                                                fileNo
                                            )
                                        } else {
                                            Log.i(
                                                "调用onNewPhoto参数onNewThermalPhoto",
                                                "   " + i + "  index=" + index + " fileSize=" + fileSize +
                                                        " timeCreate=" + timeCreate + " getType=" + getType(
                                                    dcfType
                                                ) +
                                                        " dirNo=" + dirNo + "  fileNo=" + fileNo
                                            )
                                            if (getType(dcfType) < 1) {
                                                return@execute
                                            }
                                            cameraCallbackSparseArray.valueAt(i).onNewThermalPhoto(
                                                index,
                                                fileSize,
                                                timeCreate,
                                                getType(dcfType),
                                                dirNo,
                                                fileNo
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    })

                    refreshCameraSupported()


                    CameraKeyKeyCameraStorageInfoState?.cancelListen(this)
                    CameraKeyKeyCameraStorageInfoState =
                        KeyTools.createCameraKey(
                            CameraKey.KeyCameraStorageInfoState,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_DEFAULT
                        )
                    CameraKeyKeyCameraStorageInfoState?.listen(this, getOnce = true, onChange = {
                        it?.storageInfos?.forEach { cameraStorageState ->
                            AiriaDroneStatus.copyCameraStorageState(cameraStorageState)
                            if (droneActionCallbackSparseArray.size() > 0) {
                                for (i in 0 until droneActionCallbackSparseArray.size()) {
                                    droneActionCallbackSparseArray.valueAt(i).onPhotoVideoSwitch()
                                }
                            }
                        }
                    })
                    CameraKeyCameraStorageInfos?.cancelListen(this)
                    CameraKeyCameraStorageInfos =
                        KeyTools.createCameraKey(
                            CameraKey.KeyCameraStorageInfos,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_DEFAULT
                        )
                    CameraKeyCameraStorageInfos?.listen(this, getOnce = true, onChange = {
                        it?.cameraStorageInfoList?.forEach { cameraStorageInfo ->
                            AiriaDroneStatus.copyCameraStorageInfo(cameraStorageInfo)
                            if (droneActionCallbackSparseArray.size() > 0) {
                                for (i in 0 until droneActionCallbackSparseArray.size()) {
                                    droneActionCallbackSparseArray.valueAt(i).onPhotoVideoSwitch()
                                }
                            }
                        }
                    })
                    KeyTools.createCameraKey(
                        CameraKey.KeyCaptureCameraStreamInfoSettings,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    ).get(onSuccess = {
                        it?.let {
                            Log.i(TAG, "获取到CameraStreamInfoSettings：$it")
                        }
                    }, onFailure = {
                        Log.i(TAG, "获取到CameraStreamInfoSettings失败，$it")
                    })
                    Log.d(TAG, "监听云台状态")


                    GimbalKeyKeyGimbalAttitude?.cancelListen(this)
                    GimbalKeyKeyGimbalAttitude = KeyTools.createKey(
                        GimbalKey.KeyGimbalAttitude,
                        ComponentIndexType.LEFT_OR_MAIN
                    )
                    GimbalKeyKeyGimbalAttitude?.listen(this, getOnce = true, onChange = {
                        AiriaDroneStatus.copyGimbalPitch(it)
                    })



                    GimbalKeyKeyYawRelativeToAircraftHeading?.cancelListen(this)
                    GimbalKeyKeyYawRelativeToAircraftHeading = KeyTools.createKey(
                        GimbalKey.KeyYawRelativeToAircraftHeading,
                        ComponentIndexType.LEFT_OR_MAIN
                    )
                    GimbalKeyKeyYawRelativeToAircraftHeading?.listen(
                        this,
                        getOnce = true,
                        onChange = {
                            AiriaDroneStatus.copyGimbalYawRelative(it)
                        })

                    if (supportLaser()) {
                        KeyTools.createCameraKey(
                            CameraKey.KeyLaserWorkMode,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_DEFAULT
                        ).get(onSuccess = {
                            it?.let {
                                Log.i(TAG, "get laserWorkMode: ${it.name}")
                            }
                        }, onFailure = {
                            Log.i(TAG, "get laserWorkMode fail: $it")
                        })

                        KeyTools.createCameraKey(
                            CameraKey.KeyLaserMeasureEnabled,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_DEFAULT
                        ).set(true, onSuccess = {
                            Log.i(TAG, "set LaserMeasureEnabled true succeed")
                        }, onFailure = {
                            Log.i(TAG, "set LaserMeasureEnabled true fail: $it")
                        })

                        GimbalKeyKeyLaserMeasureInformation?.cancelListen(this)
                        GimbalKeyKeyLaserMeasureInformation = KeyTools.createCameraKey(
                            CameraKey.KeyLaserMeasureInformation,
                            ComponentIndexType.LEFT_OR_MAIN,
                            CameraLensType.CAMERA_LENS_DEFAULT
                        )
                        GimbalKeyKeyLaserMeasureInformation?.listen(
                            this,
                            getOnce = true,
                            onChange = {
                                AiriaDroneStatus.copyLaserMeasureInformation(it)
                            })
                    }

                    isCameranit.set(false)
                })
            } else {
                Log.e(TAG, "can not init camera")
            }
        }

        private val isRotatingGimbal = AtomicBoolean(false)

        fun getType(dcfCameraType: DCFCameraType): Int {
            return when (dcfCameraType) {
                DCFCameraType.ZOOM -> 1
                DCFCameraType.WIDE, DCFCameraType.VISIBLE -> 2
                DCFCameraType.INFRARED -> 3
                DCFCameraType.SUPER_RESOLUTION -> 4
                else -> 0
            }
        }

        @JvmStatic
        fun forceRotateGimbal(absolutePitch: Float) {
            val routeGimbalGeneration=GimbalTaskPriority.generation()
            if(GimbalTaskPriority.isHeld())return

            Log.i(TAG_2, "云台角度矫正pitch=$absolutePitch")
            if (abs(absolutePitch - AiriaDroneStatus.getDroneStatus().gimbalPitch) < 1) {
                Log.i(TAG_2, "云台角度无需矫正")
                return
            }
            if (!gimbalConnect) {
                Log.e(TAG_2, "云台未连接")
                return
            }

            if (AiriaGunLunOperateData.getInstance().isLeftDialValid) {
                Log.i(TAG_2, "forceRotateGimbal 人工在调云台,程序控制云台暂缓")
                return
            }

            if (isRotatingGimbal.compareAndSet(false, true)) {
                var rotation = GimbalAngleRotation();
                rotation.mode = GimbalAngleRotationMode.ABSOLUTE_ANGLE;
                rotation.duration = 0.1
                rotation.pitch = absolutePitch.toDouble()
                rotation.rollIgnored = true
                rotation.yawIgnored = true
                if(GimbalTaskPriority.isHeld() || GimbalTaskPriority.generation()!=routeGimbalGeneration){isRotatingGimbal.set(false);return}
                GimbalKeyKeyRotateByAngle?.action(rotation, onSuccess = {
                    Log.i(TAG_2, "云台角度矫正pitch=$absolutePitch" + "成功")
                    isRotatingGimbal.set(false)
                }, onFailure = {
                    Log.i(TAG_2, "云台角度矫正pitch=$absolutePitch" + "失败," + it.errorCode())
                    isRotatingGimbal.set(false)
                })
            }
        }

        @JvmStatic
        fun rotateGimbal(targetPitch: Float?, targetYaw: Float?, relative: Boolean) {
            val routeGimbalGeneration=GimbalTaskPriority.generation()
            if(GimbalTaskPriority.isHeld())return

//            if (AiriaDroneStatus.getDroneStatus().isShootingSinglePhoto) {
//                Log.i(TAG_2, "正在拍照，不可执行云台角度旋转 p=$targetPitch y=$targetYaw")
//                return
//            }
            if (!gimbalConnect) {
                Log.e(TAG_2, "云台未连接")
                return
            }
            if (AiriaGunLunOperateData.getInstance().isLeftDialValid) {
                Log.i(TAG_2, "forceRotateGimbal 人工在调云台,程序控制云台暂缓")
                return
            }

            targetPitch?.let {
                if (!relative && Math.abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < 1) {
                    Log.i(TAG_2, "无需云台角度旋转 p=$targetPitch y=$targetYaw")
                    return
                } else {
                    Log.i(TAG_2, "尝试云台角度旋转 p=$targetPitch y=$targetYaw")
                }
            }
            if (isRotatingGimbal.compareAndSet(false, true)) {

                var rotation = GimbalAngleRotation();
                rotation.mode = GimbalAngleRotationMode.ABSOLUTE_ANGLE
                if (relative) {
                    rotation.mode = GimbalAngleRotationMode.RELATIVE_ANGLE
                }
                rotation.duration = 0.1
                rotation.pitchIgnored = true
                targetPitch?.let {
                    rotation.pitch = targetPitch.toDouble()
                    rotation.pitchIgnored = false
                }
                rotation.yawIgnored = true
                targetYaw?.let {
                    rotation.yaw = targetYaw.toDouble()
                    rotation.yawIgnored = false
                }
                rotation.rollIgnored = true
                if(GimbalTaskPriority.isHeld() || GimbalTaskPriority.generation()!=routeGimbalGeneration){isRotatingGimbal.set(false);return}
                GimbalKeyKeyRotateByAngle.action(rotation, onSuccess = {
                    Log.i(TAG_2, "云台角度矫正pitch=$targetPitch yaw=$targetYaw" + "执行成功")
                    isRotatingGimbal.set(false)
                }, onFailure = {
                    Log.i(
                        TAG_2,
                        "云台角度矫正pitch=$targetPitch yaw=$targetYaw 执行失败," + it.errorCode()
                    )
                    isRotatingGimbal.set(false)
                })
            }
        }

        private val MAVIC_SERIES_GIMBAL_YAW_RANGE_LIMIT = 20
        private val GIMBAL_YAW_ERROR_OUT_OF_RANGE_LIMIT =
            "SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE"

        @JvmStatic
        fun rotateGimbalOnceSync(
            rotatePitch: Float?,
            rotateYawRelative: Float?,
            relative: Boolean,
            tolerance: Float
        ): String? {
            val routeGimbalGeneration=GimbalTaskPriority.generation()
            if(GimbalTaskPriority.isHeld())return "航线任务正在控制云台"

            var yawErrorDes: String? = null
            var errorDes: String? = "云台调整失败"
            if (!gimbalConnect) {
                errorDes = "云台未连接"
                Log.e(TAG_2, "云台未连接")
                return errorDes
            }
            val maviceSeries =
                (AiriaDroneStatus.getDroneStatus().model?.toLowerCase()?.contains("mavic")) ?: false
            val gimbalYawRangeLimit =
                if (maviceSeries) MAVIC_SERIES_GIMBAL_YAW_RANGE_LIMIT else 361/*无限制*/

            var targetPitch: Double = AiriaDroneStatus.getDroneStatus().gimbalPitch
            var targetYaw: Double = AiriaDroneStatus.getDroneStatus().gimbalYawRelative
            var isRotated = false

            try {
                val completableFuture = CompletableFuture<String?>()
                val rotation = GimbalAngleRotation()
                rotation.mode = GimbalAngleRotationMode.ABSOLUTE_ANGLE
                if (relative) {
                    rotation.mode = GimbalAngleRotationMode.RELATIVE_ANGLE
                }
                rotation.duration = 0.1
                rotation.pitchIgnored = true
                rotatePitch?.let {
                    rotation.pitch = rotatePitch.toDouble()
                    rotation.pitchIgnored = false
                    if (relative) {
                        targetPitch += it.toDouble()
                    } else {
                        targetPitch = it.toDouble()
                    }
                }
                rotation.yawIgnored = true
                rotateYawRelative?.let {
                    rotation.yaw = rotateYawRelative.toDouble()
                    rotation.yawIgnored = false
                    val targetYawBefore = targetYaw
                    if (relative) {
                        targetYaw += it.toDouble()
                    } else {
                        targetYaw = it.toDouble()
                    }
                    if (Math.abs(targetYaw) > (gimbalYawRangeLimit - 1/*tolerance*/)) {
                        Log.i(
                            TAG_2,
                            "云台角度矫正pitch=$targetPitch yaw=$targetYaw 发送失败, 超过yaw可转动范围"
                        )
                        yawErrorDes = GIMBAL_YAW_ERROR_OUT_OF_RANGE_LIMIT
                        rotation.yawIgnored = true
                        targetYaw = targetYawBefore
                    }
                }
                rotation.rollIgnored = true
                if(GimbalTaskPriority.isHeld() || GimbalTaskPriority.generation()!=routeGimbalGeneration){isRotatingGimbal.set(false);return "航线任务正在控制云台"}
                GimbalKeyKeyRotateByAngle.action(rotation, onSuccess = {
                    Log.i(TAG_2, "云台角度矫正pitch=$targetPitch yaw=$targetYaw 发送成功")
                    completableFuture.complete(null)
                }, onFailure = {
                    Log.i(
                        TAG_2,
                        "云台角度矫正pitch=$targetPitch yaw=$targetYaw 发送失败," + it.errorCode()
                    )
                    completableFuture.complete(it.errorCode())
                })
                errorDes = completableFuture.get(2, TimeUnit.SECONDS)
                if (errorDes == null) {
                    var count = 100
                    do {
                        try {
                            Thread.sleep(20)
                            if (abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch) < tolerance &&
                                abs(AiriaDroneStatus.getDroneStatus().gimbalYawRelative - targetYaw) < tolerance
                            ) {
                                Log.i(
                                    TAG_2,
                                    "云台角度矫正pitch=$targetPitch yaw=$targetYaw 成功"
                                )
                                isRotated = true
                                break
                            }
                        } catch (e: InterruptedException) {
                            errorDes = "云台调整中断"
                            Log.i(TAG_2, "云台角度中断")
                            Thread.currentThread().interrupt()
                            break
                        }
                    } while (count-- > 0)

                    if (!isRotated) {
                        Log.i(TAG_2, "云台角度矫正pitch=$targetPitch yaw=$targetYaw 失败")
                        errorDes = "云台调整失败"
                    } else {
                    }
                }
            } catch (e: Exception) {
                errorDes = "云台调整中断"
                Log.i(TAG_2, "云台角度中断1")
                Thread.currentThread().interrupt()
            }
            return (yawErrorDes ?: errorDes)
        }

        @JvmStatic
        fun rotateGimbalSync(
            rotatePitch: Float?,
            rotateYaw: Float?,
            relative: Boolean,
            tolerance: Float
        ): String? {
            val routeGimbalGeneration=GimbalTaskPriority.generation()
            if(GimbalTaskPriority.isHeld())return "航线任务正在控制云台"

            var errorDes: String? = "云台调整失败"
            if (!gimbalConnect) {
                errorDes = "云台未连接"
                Log.e(TAG_2, "云台未连接")
                return errorDes
            }

            if (AiriaGunLunOperateData.getInstance().isLeftDialValid) {
                Log.i(TAG_2, "rotateGimbalSync 人工在调云台,程序控制云台暂缓")
                errorDes = "人工在调云台,程序控制云台暂缓"
                return errorDes
            }
            Log.i(
                TAG_2,
                "rotateGimbalSync  rotatePitch=$rotatePitch rotateYaw=$rotateYaw relative=$relative tolerance=$tolerance  current pitch=${AiriaDroneStatus.getDroneStatus().gimbalPitch} aircraftYaw=${AiriaDroneStatus.getDroneStatus().aircraftYaw} current yawrelative=${AiriaDroneStatus.getDroneStatus().gimbalYawRelative}"
            )
            val m3ZeroYawCenterMode = isM3ZeroYawCenterMode(rotateYaw, relative)
            var targetPitch: Double = AiriaDroneStatus.getDroneStatus().gimbalPitch
            var targetYaw: Double =
                AiriaDroneStatus.getDroneStatus().aircraftYaw + AiriaDroneStatus.getDroneStatus().gimbalYawRelative
            var firstTargetYaw = targetYaw
            val initialYawRelative = AiriaDroneStatus.getDroneStatus().gimbalYawRelative
            var isRotated = false
            rotatePitch?.let {
                if (relative) {
                    targetPitch += it.toDouble()
                } else {
                    targetPitch = it.toDouble()
                }
            }
            rotateYaw?.let {
                if (relative) {
                    targetYaw += it.toDouble()
                    firstTargetYaw =
                        getFixedIncludedAngle(AiriaDroneStatus.getDroneStatus().gimbalYawRelative + it.toDouble() + AiriaDroneStatus.getDroneStatus().aircraftYaw);
                } else {
                    targetYaw = it.toDouble()
                    firstTargetYaw =
                        getFixedIncludedAngle(it.toDouble() + AiriaDroneStatus.getDroneStatus().aircraftYaw);

                }
            }
            Log.i(
                TAG_2,
                "开始云台矫正rotateGimbalSync  targetPitch=$targetPitch  firstTargetYaw=$firstTargetYaw  aircraftYaw=${AiriaDroneStatus.getDroneStatus().aircraftYaw}  gimbalYawRelative=${AiriaDroneStatus.getDroneStatus().gimbalYawRelative}"
            )
            val yawConfirmTolerance = if (m3ZeroYawCenterMode) {
                val absInitialYawRelative = abs(initialYawRelative.toFloat())
                val m3YawTolerance = when {
                    absInitialYawRelative > 4.0f -> 2.0f
                    absInitialYawRelative > 2.0f -> M3_ZERO_YAW_CENTER_CONFIRM_TOLERANCE
                    else -> M3_ZERO_YAW_CENTER_CONFIRM_TOLERANCE
                }
                max(tolerance, m3YawTolerance)
            } else {
                min(tolerance, 1.5f)
            }
            if (m3ZeroYawCenterMode) {
                Log.i(TAG_2, "rotateGimbalSync M3 yaw-center mode, initialYawRelative=$initialYawRelative yawConfirmTolerance=$yawConfirmTolerance")
            }
            var count = 2
            while (count-- > 0) {
                try {
                    if (AiriaGunLunOperateData.getInstance().isLeftDialValid) {
                        Log.i(TAG_2, "rotateGimbalSync 人工在调云台,程序控制云台暂缓")
                        errorDes = "人工在调云台,程序控制云台暂缓"
                        return errorDes
                    }

                    val completableFuture = CompletableFuture<String?>()
                    val rotation = GimbalAngleRotation()
                    rotation.mode = GimbalAngleRotationMode.ABSOLUTE_ANGLE
                    rotation.duration = if (m3ZeroYawCenterMode) {
                        M3_ZERO_YAW_CENTER_DURATION
                    } else {
                        0.1
                    }
                    rotation.pitchIgnored = true
                    rotatePitch?.let {
                        rotation.pitch = targetPitch
                        rotation.pitchIgnored = false

                    }
                    rotation.yawIgnored = true
                    rotateYaw?.let {
                        val currentYawRelative = AiriaDroneStatus.getDroneStatus().gimbalYawRelative.toFloat()

                        val yawCommand = if (m3ZeroYawCenterMode) {
                            -currentYawRelative.toDouble()
                        } else {
                            getFixedIncludedAngle(firstTargetYaw - AiriaDroneStatus.getDroneStatus().aircraftYaw - AiriaDroneStatus.getDroneStatus().gimbalYawRelative)
                        }

                        if (m3ZeroYawCenterMode) {
                            Log.i(TAG_2, "rotateGimbalSync M3 yaw-center command, currentYawRelative=$currentYawRelative yawCommand=$yawCommand duration=${rotation.duration}")
                        }

                        rotation.yaw = yawCommand
                        rotation.yawIgnored = false

                    }
                    rotation.rollIgnored = true
                    if(GimbalTaskPriority.isHeld() || GimbalTaskPriority.generation()!=routeGimbalGeneration){isRotatingGimbal.set(false);return "航线任务正在控制云台"}
                    GimbalKeyKeyRotateByAngle.action(rotation, onSuccess = {
                        Log.i(
                            TAG_2,
                            "云台角度矫正pitch=${rotation.pitch} yaw=${rotation.yaw} 发送成功"
                        )
                        completableFuture.complete(null)
                    }, onFailure = {
                        Log.i(
                            TAG_2,
                            "云台角度矫正pitch=${rotation.pitch} yaw=${rotation.yaw} 发送失败," + it.errorCode()
                        )
                        completableFuture.complete(it.errorCode())
                    })
                    errorDes = completableFuture.get(2, TimeUnit.SECONDS)
                    if (errorDes == null) {
                        var count = 25
                        do {
                            try {
                                Thread.sleep(100)

                                val currentPitchError = if (rotatePitch == null) 0f else abs(AiriaDroneStatus.getDroneStatus().gimbalPitch - targetPitch).toFloat()

                                val currentYawRelative = AiriaDroneStatus.getDroneStatus().gimbalYawRelative.toFloat()

                                val currentYawAbsErrorByAngle = abs(
                                    getFixedIncludedAngle(
                                        getFixedIncludedAngle(
                                            AiriaDroneStatus.getDroneStatus().gimbalYawRelative +
                                                    AiriaDroneStatus.getDroneStatus().aircraftYaw
                                        ) - firstTargetYaw
                                    )
                                ).toFloat()

                                val crossedZero = m3ZeroYawCenterMode && (initialYawRelative * currentYawRelative < 0f)

                                // M3 边飞边转时，pitch 允许略宽一点，避免 yaw 已可接受但被 pitch 的小过冲卡死
                                val pitchConfirmTolerance = if (AiriaAircraft.isMavic3_Enterprice()) {
                                    max(tolerance, 1.5f)
                                } else {
                                    tolerance
                                }

                                val pitchOk = rotatePitch == null || currentPitchError < pitchConfirmTolerance

                                val yawOk = if (m3ZeroYawCenterMode) {
                                    // M3 回中直接看 yawRelative 是否接近 0，不再依赖 aircraftYaw + firstTargetYaw
                                    abs(currentYawRelative) < yawConfirmTolerance ||
                                            (crossedZero && abs(currentYawRelative) < M3_ZERO_YAW_CENTER_CROSS_CONFIRM_TOLERANCE)
                                } else {
                                    rotateYaw == null || currentYawAbsErrorByAngle < yawConfirmTolerance
                                }

                                if (m3ZeroYawCenterMode && crossedZero && !yawOk) {
                                    Log.i(TAG_2, "rotateGimbalSync M3 yaw-center crossed zero, continue confirm yawRelative=$currentYawRelative")
                                }

                                if (pitchOk && yawOk) {
                                    Log.i(TAG_2, "云台角度矫正pitch=${rotation.pitch} yaw=${rotation.yaw} 执行确认 成功" +
                                                " pitchError=$currentPitchError yawRelative=$currentYawRelative crossedZero=$crossedZero")
                                    isRotated = true
                                    break
                                }
                            } catch (e: InterruptedException) {
                                errorDes = "云台调整中断"
                                Log.i(TAG_2, "云台角度中断")
                                Thread.currentThread().interrupt()
                                break
                            }
                        } while (count-- > 0)

                        if (!isRotated) {
                            if (m3ZeroYawCenterMode) {
                                val currentYawRelative = AiriaDroneStatus.getDroneStatus().gimbalYawRelative
                                val currentYawError = getAbsoluteYawError(firstTargetYaw)
                                val crossedZero = initialYawRelative * currentYawRelative < 0
                                if (currentYawError <= M3_ZERO_YAW_CENTER_CONFIRM_TOLERANCE ||
                                    (crossedZero && currentYawError <= M3_ZERO_YAW_CENTER_CROSS_CONFIRM_TOLERANCE)) {
                                    Log.i(TAG_2, "M3云台yaw回中接受当前结果 currentYawError=$currentYawError crossedZero=$crossedZero currentYawRelative=$currentYawRelative")
                                    break
                                }
                            }
                            Log.i(
                                TAG_2,
                                "云台角度矫正pitch=${rotation.pitch} yaw=${rotation.yaw} 执行确认 失败 ，当前 pitch=${AiriaDroneStatus.getDroneStatus().gimbalPitch} yaw=${AiriaDroneStatus.getDroneStatus().aircraftYaw} yawrelative=${AiriaDroneStatus.getDroneStatus().gimbalYawRelative}"
                            )
                            errorDes = "云台角度矫正失败"
                        } else {
                            break
                        }
                    } else {
                        // yaw 超出旋转设计范围
                        if (errorDes == "SDK_SERVICE_GIMBAL_ROTATE_YAW_OUT_OF_RANGE") {
                            break
                        }
                        Thread.sleep(800)
                    }
                } catch (e: Exception) {
                    errorDes = "云台调整中断"
                    Log.i(TAG_2, "云台角度中断1")
                    Thread.currentThread().interrupt()
                    break
                }
            }
            return errorDes
        }

        fun getFixedIncludedAngle(angle: Double): Double {
            if (angle > 180) {
                return (angle - 360).toFloat().toDouble()
            } else if (angle < -180) {
                return (angle + 360).toFloat().toDouble()
            }
            return angle
        }

        private fun isM3ZeroYawCenterMode(rotateYaw: Float?, relative: Boolean): Boolean {
            return !relative && rotateYaw != null && abs(rotateYaw) < 0.01f && AiriaAircraft.isMavic3_Enterprice()
        }

        private fun getAbsoluteYawError(firstTargetYaw: Double): Double {
            return abs(
                getFixedIncludedAngle(
                    getFixedIncludedAngle(
                        AiriaDroneStatus.getDroneStatus().gimbalYawRelative +
                                AiriaDroneStatus.getDroneStatus().aircraftYaw
                    ) - firstTargetYaw
                )
            )
        }

        @JvmStatic
        fun rotateGimbalOnceSync(
            rotatePitch: Float?,
            rotateYawRelative: Float?,
            relative: Boolean
        ): String? {
            return rotateGimbalOnceSync(rotatePitch, rotateYawRelative, relative, 1.0F)
        }


        @JvmStatic
        fun rotateGimbalSync(
            rotatePitch: Float?,
            rotateYawRelative: Float?,
            relative: Boolean
        ): String? {
            return rotateGimbalSync(rotatePitch, rotateYawRelative, relative, 1.0F)
        }

        @JvmStatic
        fun rotateGimbalPreciselySync(
            rotatePitch: Float?,
            rotateYawRelative: Float?,
            relative: Boolean
        ): String? {
            return rotateGimbalSync(rotatePitch, rotateYawRelative, relative, 0.5F)
        }


        private const val DEFAULT_VELOCITY_FACTOR = 10.0f

        /**
         * pitch:云台旋转的俯仰角度。正数是往上旋转，负数是往下旋转
         * yaw:云台旋转的偏航角度。正数是往右旋转，负数是往左旋转
         * roll:云台旋转的横滚角度。正数是往右旋转，负数是往左旋转
         */
        @JvmStatic
        fun rotateGimbalBySpeed(
            targetPitch: Float?,
            targetYaw: Float?,
            ignoreVelocity: Boolean = false
        ) {
            val routeGimbalGeneration=GimbalTaskPriority.generation()
            if(GimbalTaskPriority.isHeld())return

            if (!gimbalConnect) {
                Log.e(TAG_2, "Speed云台角度矫正 云台未连接")
                return
            }
            if (AiriaGunLunOperateData.getInstance().isLeftDialValid) {
                Log.i(TAG_2, "rotateGimbalBySpeed 人工在调云台,程序控制云台暂缓")
                return
            }
            if (isRotatingGimbal.compareAndSet(false, true)) {
                val rotation = GimbalSpeedRotation()
                targetPitch?.let {
                    rotation.pitch =
                        targetPitch.toDouble() / (if (ignoreVelocity) 1.0F else DEFAULT_VELOCITY_FACTOR)
                }
                targetYaw?.let {
                    rotation.yaw =
                        targetYaw.toDouble() / (if (ignoreVelocity) 1.0F else DEFAULT_VELOCITY_FACTOR)
                }
                rotation.roll = 0.0
                rotation.ctrlInfo = CtrlInfo()
                // 单位：0.1度/秒，范围：[-359.9, 359.9]
                if(GimbalTaskPriority.isHeld() || GimbalTaskPriority.generation()!=routeGimbalGeneration){isRotatingGimbal.set(false);return}
                GimbalKeyKeyRotateBySpeed?.action(rotation, onSuccess = {
                    Log.i(TAG_2, "Speed云台角度矫正pitch=$targetPitch yaw=$targetYaw" + "成功")
                    isRotatingGimbal.set(false)
                }, onFailure = {
                    Log.i(
                        TAG_2,
                        "Speed云台角度矫正pitch=$targetPitch yaw=$targetYaw 失败," + it.errorCode()
                    )
                    isRotatingGimbal.set(false)
                })
            }
        }


        @JvmStatic
        fun resetFromDownload() {
            Log.i(TAG, "退出下载状态")
            MediaManager.getInstance()?.let {
                /*MediaManager.getInstance().disable(object : CommonCallbacks.CompletionCallback {
                    override fun onFailure(error: IDJIError) {
                        Log.i(TAG, "退出下载状态1失败，" + error.description())
                    }

                    override fun onSuccess() {
                        Log.i(TAG, "退出下载状态1成功")
                    }
                })*/
                MediaManager.getInstance()
                    .removeMediaFileListStateListener(mediaFileListStateListener)
            }
            KeyTools.createCameraKey(
                CameraKey.KeyExitPlayback,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).action(onSuccess = {
                Log.i(TAG, "退出下载状态2成功")
            }, onFailure = {
                Log.i(TAG, "退出下载状态2失败，" + it.errorCode())
            })
        }

        private var maxFocalLength: Int? = null
        private var minFocalLength: Int? = null

        private fun refreshCameraSupported() {
            try {
                CameraKeyKeyCameraVideoStreamSource?.cancelListen(this)
                CameraKeyKeyCameraVideoStreamSource =
                    CameraKey.KeyCameraVideoStreamSource?.create();
                CameraKeyKeyCameraVideoStreamSource?.listen(this) {
                    AiriaDroneStatus.copyCameraVideoStreamSource(it)

                    if (AiProvider.getINSTANCE().isAiNavGo) {
                        AiriaThreadPoolManager.execute {
                            //设置自动调光参数
                            //必须到当前镜头下才能设置成功
                            setAutoDiming()
                        }
                    }

                }
                setCameraVideoStreamSource(CameraVideoStreamSourceType.WIDE_CAMERA)
                Thread.sleep(300)
            } catch (e: Exception) {
                Log.printErrStackTrace(TAG, e, "初始化图传来源")
            }
            setAELockEnable(false);

            KeyTools.createCameraKey(
                CameraKey.KeyExposureCompensation,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).get(
                onFailure = { Log.e(TAG, "相机ev获取失败，" + it.errorCode()) },
                onSuccess = { Log.i(TAG, "相机ev获取成功，为 $it") })

            KeyTools.createCameraKey(
                CameraKey.KeyCameraMeteringMode,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).get(
                onSuccess = {
                    Log.i(TAG, "相机测光模式获取成功 $it")
                    AiriaDroneStatus.copyMeteringMode(it)
                },
                onFailure = { Log.e(TAG, "相机测光模式获取失败，" + it.errorCode()) }
            )
            KeyTools.createCameraKey(
                CameraKey.KeyCameraFocusRingValue,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).get(
                onSuccess = { Log.i(TAG, "相机frv $it") },
                onFailure = { Log.e(TAG, "相机frv获取失败，" + it.errorCode()) }
            )

            Log.i(TAG, "使用相机控制变焦")
            CameraKeyKeyCameraHybridZoomFocalLength?.cancelListen(this)
            CameraKeyKeyCameraHybridZoomFocalLength =
                KeyTools.createCameraKey(
                    CameraKey.KeyCameraHybridZoomFocalLength,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_ZOOM
                )
            CameraKeyKeyCameraHybridZoomFocalLength?.listen(this, getOnce = true, onChange = {
                Log.i(TAG, "混合焦距：$it")
                it?.let {
                    focalLength = (it / 10f).roundToInt() ?: 24
                    zoomRatio = hybridZoomLength2Ratio(it)
                }
            })
            CameraKeyKeyCameraZoomFocalLength?.cancelListen(this)
            CameraKeyKeyCameraZoomFocalLength = KeyTools.createCameraKey(
                CameraKey.KeyCameraZoomFocalLength,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_ZOOM
            )
            CameraKeyKeyCameraZoomFocalLength?.listen(this, getOnce = true, onChange = {
                Log.i(TAG, "焦距：$it")
                focalLength = it ?: 24
                zoomRatio = focalLength / 24.0
            })
        }

        /**
         * 5倍焦距"maxArea":{"left":0,"top":0.0019304156303405762,"right":1,"bottom":1}
         * 拍照范围，指目标范围在广角画面上的占比框 [l,t,r,b]范围为[0-1,0-1,0-1,0-1]
         */
        @Throws(InterruptedException::class)
        fun startSuperResolutionCapture(captureAreaRectF: RectF, zoomRatios: Double): String? {
            var completableFuture = CompletableFuture<String?>()
            val description = StringBuilder();
            description.append("矩阵拍照，切换至广角")
            Log.i(TAG, "开始$description")
            CameraKey.KeyCameraVideoStreamSource?.create()?.get({ it ->
                if (it != CameraVideoStreamSourceType.WIDE_CAMERA) {
                    CameraKey.KeyCameraVideoStreamSource?.create()
                        ?.set(CameraVideoStreamSourceType.WIDE_CAMERA,
                            onSuccess = {
                                description.append("成功")
                                completableFuture.complete(null)
                            },
                            onFailure = {
                                description.append("失败，").append("$it");
                                completableFuture.complete(it.toString())
                            })
                } else {
                    description.append("成功")
                    completableFuture.complete(null)
                }
            }) {
                description.append("失败，").append("$it")
                completableFuture.complete(it.toString())
            }
            try {
                if (null != completableFuture.get()) {
                    Log.e(TAG, description.toString())
                    return description.toString();
                } else {
                    Log.i(TAG, description.toString())
                }
                Thread.sleep(200)
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                Log.printErrStackTrace(TAG, e, description.toString())
                throw InterruptedIOException("矩阵拍照，切换至广角过程中被中断")
            }

            completableFuture = CompletableFuture<String?>();
            description.setLength(0);
            description.append("矩阵拍照，设置变焦倍数$zoomRatios")
            Log.i(TAG, "开始$description")
            CameraKeyKeyCameraHybridZoomFocalLength?.set(
                hybridZoomRatio2Length(zoomRatios),
                onSuccess = {
                    description.append("成功")
                    completableFuture.complete(null)
                },
                onFailure = {
                    description.append("失败，").append("$it");
                    completableFuture.complete(it.toString())
                })
            try {
                if (null != completableFuture.get(5, TimeUnit.SECONDS)) {
                    Log.e(TAG, description.toString())
                    return description.toString();
                } else {
                    Log.i(TAG, description.toString())
                    var count = 100
                    while (count-- > 0) {
                        if (abs(zoomRatio - zoomRatios) < 0.3) {
                            Thread.sleep(100)
                            break
                        } else {
                            //每隔500毫秒主动更新一次，避免焦距更新未监听到
                            if (count % 5 == 0) {
                                CameraKeyKeyCameraHybridZoomFocalLength?.get(
                                    {
                                        if (it != null) {
                                            Log.i(TAG, "更新焦距倍数$it")
                                            zoomRatio = hybridZoomLength2Ratio(it)
                                            focalLength = (zoomRatio * 24).toInt();
                                        };
                                    }
                                ) {
                                    Log.e(TAG, "获取焦距倍数失败 $it")
                                }
                            }
                            Log.i(TAG, "等待设置焦距倍数到位,当前为$zoomRatio")
                        }
                        Thread.sleep(100)
                    }
                }
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                Log.printErrStackTrace(TAG, e, description.toString());
                throw InterruptedIOException("矩阵拍照，设置变焦倍数过程中被中断")
            }

            completableFuture = CompletableFuture<String?>();
            description.setLength(0);
            description.append("设置矩阵拍照模式")
            Log.i(TAG, "开始$description")
            KeyTools.createCameraKey(
                CameraKey.KeyCameraMode, ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).set(CameraMode.PHOTO_SUPER_RESOLUTION,
                onSuccess = {
                    description.append("成功")
                    completableFuture.complete(null)
                },
                onFailure = {
                    description.append("失败，").append("$it")
                    completableFuture.complete(it.toString())
                })
            try {
                if (null != completableFuture.get()) {
                    Log.i(TAG, description.toString())
                    return description.toString();
                } else {
                    Log.i(TAG, description.toString())
                }
                Thread.sleep(200)
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                Log.printErrStackTrace(TAG, e, description.toString());
                throw InterruptedIOException("设置矩阵拍照模式过程中被中断")
            }

            completableFuture = CompletableFuture<String?>();
            description.setLength(0)
            description.append("设置矩阵拍照抓捕范围").append(captureAreaRectF.toString())
            Log.i(TAG, "开始$description")
            KeyTools.createCameraKey(
                CameraKey.KeySuperResolutionCaptureArea,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).set(DoubleRect4Sides(
                captureAreaRectF.left.toDouble(),
                captureAreaRectF.top.toDouble(),
                captureAreaRectF.right.toDouble(),
                captureAreaRectF.bottom.toDouble()
            ), onSuccess = {
                description.append("成功")
                completableFuture.complete(null)
            },
                onFailure = {
                    description.append("失败，").append("$it")
                    completableFuture.complete(it.toString())
                })

            try {
                if (null != completableFuture.get()) {
                    Log.i(TAG, description.toString())
                    return description.toString();
                } else {
                    Log.i(TAG, description.toString())
                }
                Thread.sleep(1000)
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                Log.printErrStackTrace(TAG, e, description.toString());
                throw InterruptedIOException("设置矩阵拍照抓捕范围过程中被中断")
            }

            completableFuture = CompletableFuture<String?>()
            description.setLength(0)
            description.append("启动矩阵拍照")
            Log.i(TAG, "开始$description")
            KeyTools.createCameraKey(
                CameraKey.KeyStartShootPhoto,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).action(
                onSuccess = {
                    description.append("成功")
                    completableFuture.complete(null)
                },
                onFailure = {
                    description.append("失败，").append("$it")
                    completableFuture.complete(it.toString())
                })

            try {
                if (null != completableFuture.get()) {
                    Log.i(TAG, description.toString())
                    return description.toString();
                } else {
                    Log.i(TAG, description.toString())
                }
                Thread.sleep(200)
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                Log.printErrStackTrace(TAG, e, description.toString());
                throw InterruptedIOException("启动矩阵拍照过程中被中断")
            }

            completableFuture = CompletableFuture<String?>()
            CameraKeyKeySuperResolutionInfo?.cancelListen(this)
            CameraKeyKeySuperResolutionInfo = KeyTools.createCameraKey(
                CameraKey.KeySuperResolutionInfo,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            )
            CameraKeyKeySuperResolutionInfo?.listen(this, getOnce = true, onChange = {
                Log.i(TAG, "矩阵拍照进度信息$it")
                it?.let {
                    superResolutionProgress = it.progress
                    if (it.progress >= 100) {
                        completableFuture.complete(null)
                    }
                }
            })
            try {
                val result = completableFuture.get()
                Thread.sleep(1000)
                return if (result == null) {
                    Log.i(TAG, "矩阵拍照完成")
                    null
                } else {
                    "矩阵拍照异常"
                }
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                Log.printErrStackTrace(TAG, e, "等待矩阵拍照完成")
                KeyTools.createCameraKey(
                    CameraKey.KeyStopShootPhoto,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_DEFAULT
                ).action(
                    onSuccess = {
                        Log.i(TAG, "结束矩阵拍照成功")
                    },
                    onFailure = {
                        Log.i(TAG, "结束矩阵拍照失败")
                    })
                throw InterruptedIOException("等待矩阵拍照完成过程中被中断")
            }

        }

        fun setFocalLengthByMultipleSync(multiple: Double) {
            Log.i(TAG, "开始设置焦距倍数$multiple")
            val completableFuture = CompletableFuture<String?>();
            CameraKeyKeyCameraHybridZoomFocalLength?.set(
                hybridZoomRatio2Length(multiple),
                onSuccess = {
                    completableFuture.complete("成功")
                },
                onFailure = {
                    completableFuture.complete("失败，原因是$it")
                })
            try {
                val result = completableFuture.get(10, TimeUnit.SECONDS);
                Log.i(TAG, "设置焦距倍数$multiple$result")
                if (result.equals("成功")) {
                    var count = 100;
                    while (count-- > 0) {
                        if (abs(zoomRatio - multiple) < 0.5) {
                            break;
                        } else {
                            //每隔500毫秒主动更新一次，避免焦距更新未监听到
                            if (count % 5 == 0) {
                                CameraKeyKeyCameraHybridZoomFocalLength?.get(
                                    {
                                        if (it != null) {
                                            Log.i(TAG, "更新焦距倍数$it")
                                            zoomRatio = hybridZoomLength2Ratio(it)
                                            focalLength = (zoomRatio * 24).toInt();

                                        };
                                    }
                                ) {
                                    Log.e(TAG, "获取焦距倍数失败 $it")
                                }
                            }
                            Log.i(TAG, "等待设置焦距倍数到位,当前为$zoomRatio")
                        }
                        Thread.sleep(100)
                    }
                    Log.i(TAG, "焦距倍数,当前为$zoomRatio")
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (e1: Exception) {
                Log.printErrStackTrace(TAG, e1, "设置焦距倍数")
            }
        }

        fun setFocalLengthByMultiple(multiple: Double) {
            Log.i(TAG, "尝试 设置变焦倍数$multiple")
            CameraKeyKeyCameraHybridZoomFocalLength?.set(
                hybridZoomRatio2Length(multiple),
                onSuccess = {
                    Log.i(TAG, "设置变焦倍数$multiple 成功")
                },
                onFailure = {
                    Log.i(TAG, "设置变焦倍数$multiple 失败,$it ")
                })
        }

        private val displayModeArray: Array<ThermalDisplayMode> = arrayOf<ThermalDisplayMode>(
            ThermalDisplayMode.VISUAL_ONLY,
            ThermalDisplayMode.THERMAL_ONLY,
            ThermalDisplayMode.PIP
        )
        private val meteringModeArray: Array<CameraMeteringMode> =
            arrayOf<CameraMeteringMode>(
                CameraMeteringMode.AVERAGE,
                CameraMeteringMode.CENTER,
                CameraMeteringMode.REGION
            )

        private val cameraVideoSourceTypeArray: Array<CameraVideoStreamSourceType> = arrayOf(
            CameraVideoStreamSourceType.ZOOM_CAMERA,
            CameraVideoStreamSourceType.INFRARED_CAMERA,
            CameraVideoStreamSourceType.WIDE_CAMERA
        )

        fun getNextVideoSourceType(videoStreamSourceType: CameraVideoStreamSourceType?): CameraVideoStreamSourceType {
            return if (videoStreamSourceType == null) {
                cameraVideoSourceTypeArray[0]
            } else {
                for (i in cameraVideoSourceTypeArray.indices) {
                    if (videoStreamSourceType === cameraVideoSourceTypeArray[i]) {
                        return cameraVideoSourceTypeArray[(i + 1) % cameraVideoSourceTypeArray.size]
                    }
                }
                cameraVideoSourceTypeArray[0]
            }
        }

        fun getNextDisplayMode(displayMode: ThermalDisplayMode?): ThermalDisplayMode {
            return if (displayMode == null) {
                displayModeArray[0]
            } else {
                for (i in displayModeArray.indices) {
                    if (displayMode === displayModeArray[i]) {
                        return displayModeArray[(i + 1) % displayModeArray.size]
                    }
                }
                displayModeArray[0]
            }
        }

        fun getNextMeteringMode(meteringMode: CameraMeteringMode?): CameraMeteringMode {
            return if (meteringMode == null) {
                meteringModeArray[0]
            } else {
                for (i in meteringModeArray.indices) {
                    if (meteringMode === meteringModeArray[i]) {
                        return meteringModeArray[(i + 1) % meteringModeArray.size]
                    }
                }
                meteringModeArray[0]
            }
        }

        fun setFocusMode(cameraFocusMode: CameraFocusMode) {
            CameraKeyKeyCameraFocusModeLENS_ZOOM?.set(cameraFocusMode, {
                Log.i(TAG, " set $cameraFocusMode success ")
            }) {
                Log.i(TAG, "set $cameraFocusMode error $it")
            }
        }

        @Throws(InterruptedException::class)
        @JvmStatic
        fun setFocusModeSync(cameraFocusMode: CameraFocusMode): String? {
            var result: String? = "超时"
            Log.i(TAG, "setFocusModeSync cameraFocusMode:$cameraFocusMode")
            if (cameraFocusMode == AiriaDroneStatus.getDroneStatus().focusMode) {
                result = null
                return result
            }
            try {
                var count = 3
                while (count-- > 0) {
                    val completableFuture = CompletableFuture<String?>()
                    CameraKeyKeyCameraFocusModeLENS_ZOOM.set(cameraFocusMode, onSuccess = {
                        Log.i(TAG, " setFocusModeSync 调整对焦模式执行成功")
                        completableFuture.complete(null)
                    }, onFailure = {
                        Log.e(TAG, " setFocusModeSync 调整对焦模式执行失败，" + it.errorCode())
                        completableFuture.complete("调整对焦模式执行失败,$it")
                    })
                    result = completableFuture.get(3, TimeUnit.SECONDS)
                    if (result == null) {
                        break
                    } else {
                        Thread.sleep(1500)
                    }

                }
                if (result == null) {
                    var count = 100
                    do {
                        if (AiriaDroneStatus.getDroneStatus().focusMode == cameraFocusMode) {
                            Log.i(TAG, "setFocusModeSync 调整对焦模式 SUCCESSFUL")
                            Thread.sleep(50)
                            break
                        }
                        Thread.sleep(20)
                    } while (count-- > 0)
                }
            } catch (e: Exception) {
                throw InterruptedException("调整对焦模式执行失败")
            }
            return result
        }

        @JvmStatic
        fun setFitThermalPalette(currentLon: Double, currentLat: Double) {
            val cameraThermalPalette = getThermalPalette()
            val isDay = DayNightUtil.judgeDayOrNight(
                (System.currentTimeMillis() / 1000).toInt(),
                currentLon,
                currentLat
            )
            Log.i(
                TAG,
                "setThermalPalette isDay :$isDay cameraThermalPalette: $cameraThermalPalette"
            )
            val sourceType = AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType
            if (isDay == 1 && cameraThermalPalette != CameraThermalPalette.IRONBOW1) {
                if (sourceType != CameraVideoStreamSourceType.INFRARED_CAMERA) {
                    if (setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.INFRARED_CAMERA)) {
                        setThermalPaletteSync(CameraThermalPalette.IRONBOW1) //白天铁红
                        setCameraVideoStreamSource(sourceType)
                    }
                } else {
                    setThermalPaletteSync(CameraThermalPalette.IRONBOW1)
                }
            }
            if (isDay == 2 && cameraThermalPalette != CameraThermalPalette.RED_HOT) {
                if (sourceType != CameraVideoStreamSourceType.INFRARED_CAMERA) {
                    if (setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.INFRARED_CAMERA)) {
                        setThermalPaletteSync(CameraThermalPalette.RED_HOT)//夜间描红
                        setCameraVideoStreamSource(sourceType)
                    }
                } else {
                    setThermalPaletteSync(CameraThermalPalette.RED_HOT)
                }
            }
        }

        @JvmStatic
        fun setThermalZoomRatios(ratios: Double) {
            CameraKeyKeyThermalZoomRatios.set(ratios, {
                Log.i(TAG, " setThermalZoomRatios $ratios success ")
            }) {
                Log.i(TAG, "setThermalZoomRatios $ratios error $it")
            }
        }

        @JvmStatic
        fun setThermalPalette(cameraThermalPalette: CameraThermalPalette) {
            KeyTools.createCameraKey(
                CameraKey.KeyThermalPalette,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_THERMAL
            ).set(cameraThermalPalette, {
                Log.i(TAG, " setThermalPalette $cameraThermalPalette success ")
            }) {
                Log.i(TAG, "setThermalPalette $cameraThermalPalette error $it")
            }
        }

        @JvmStatic
        fun setCameraVideoStreamSourceSync(cameraVideoStreamSourceType: CameraVideoStreamSourceType): Boolean {
            val completableFuture = CompletableFuture<Boolean>()
            CameraKey.KeyCameraVideoStreamSource?.create()?.set(cameraVideoStreamSourceType,
                onSuccess = {
                    Log.i(
                        TAG,
                        "set cameraVideoStreamSource to $cameraVideoStreamSourceType succeed"
                    )
                    completableFuture.complete(true)
                }, onFailure = {
                    Log.i(
                        TAG, "set cameraVideoStreamSource to $cameraVideoStreamSourceType fail ,"
                                + it.errorCode()
                    )
                    completableFuture.complete(false)
                })
            return try {
                completableFuture.get(3, TimeUnit.SECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            } catch (e1: Exception) {
                Log.printErrStackTrace(TAG, e1, "setCameraVideoStreamSourceSync")
                false
            }
        }

        @JvmStatic
        fun setThermalPaletteSync(cameraThermalPalette: CameraThermalPalette): Boolean {
            val completableFuture = CompletableFuture<Boolean>()
            KeyTools.createCameraKey(
                CameraKey.KeyThermalPalette,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_THERMAL
            ).set(cameraThermalPalette, {
                Log.i(TAG, " setThermalPalette $cameraThermalPalette success ")
                completableFuture.complete(true)
            }) {
                Log.i(TAG, "setThermalPalette $cameraThermalPalette error $it")
                completableFuture.complete(false)
            }
            return try {
                completableFuture.get(3, TimeUnit.SECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            } catch (e1: Exception) {
                Log.printErrStackTrace(TAG, e1, "setThermalPaletteSync")
                false
            }
        }

        @JvmStatic
        fun getThermalPalette(): CameraThermalPalette {
            val completableFuture = CompletableFuture<CameraThermalPalette>()
            KeyTools.createCameraKey(
                CameraKey.KeyThermalPalette,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_THERMAL
            ).get({
                Log.i(TAG, " getThermalPalette $it success ")
                if (it != null) {
                    completableFuture.complete(it)
                } else {
                    completableFuture.complete(CameraThermalPalette.UNKNOWN)
                }
            }) {
                Log.i(TAG, " getThermalPalette  error $it")
                completableFuture.complete(CameraThermalPalette.UNKNOWN)
            }
            return try {
                completableFuture.get(3, TimeUnit.SECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                CameraThermalPalette.UNKNOWN
            } catch (e1: Exception) {
                Log.printErrStackTrace(TAG, e1, "getThermalPalette")
                CameraThermalPalette.UNKNOWN
            }
        }

        fun zoomIn(i: Double) {
            setFocalLengthByMultiple(min(zoomRatio + i, 35.0))
        }

        fun zoomInSync(i: Double) {
            val tmpRatio = min(zoomRatio + i, 35.0);
            val startTime = System.currentTimeMillis();
            Log.i(
                TAG,
                "开始设置焦距倍数" + tmpRatio + ",相比原来增大" + (tmpRatio - zoomRatio) + "倍"
            )
            val completableFuture = CompletableFuture<String?>();
            CameraKeyKeyCameraHybridZoomFocalLength?.set(
                hybridZoomRatio2Length(tmpRatio),
                onSuccess = {
                    completableFuture.complete("成功")
                },
                onFailure = {
                    completableFuture.complete("失败，原因是$it")
                })
            try {
                val result = completableFuture.get(10, TimeUnit.SECONDS);
                Log.i(TAG, "设置焦距倍数$tmpRatio$result")
                if (result.equals("成功")) {
                    var count = 100;
                    while (count-- > 0) {
                        if (abs(zoomRatio - tmpRatio) < 0.3) {
                            break;
                        } else {
                            //每隔500毫秒主动更新一次，避免焦距更新未监听到
                            if (count % 5 == 0) {
                                CameraKeyKeyCameraHybridZoomFocalLength?.get(
                                    {
                                        if (it != null) {
                                            Log.i(TAG, "更新焦距倍数$it")
                                            zoomRatio = hybridZoomLength2Ratio(it)
                                            focalLength = (zoomRatio * 24).toInt();

                                        };
                                    }
                                ) {
                                    Log.e(TAG, "获取焦距倍数失败 $it")
                                }
                            }
                            Log.i(TAG, "等待设置焦距倍数到位,当前为$zoomRatio")
                        }
                        Thread.sleep(100)
                    }
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (e1: Exception) {
                Log.printErrStackTrace(TAG, e1, "设置焦距倍数")
            }
            Log.i(
                TAG,
                "设置焦距倍数到位" + tmpRatio + ",用时" + (System.currentTimeMillis() - startTime)
            )
        }

        fun zoomInPreciselySync(i: Double) {
            val tmpRatio = min(zoomRatio + i, 35.0);
            val startTime = System.currentTimeMillis();
            Log.i(
                TAG,
                "开始设置焦距倍数" + tmpRatio + ",相比原来增大" + (tmpRatio - zoomRatio) + "倍"
            )
            val completableFuture = CompletableFuture<String?>();
            CameraKeyKeyCameraHybridZoomFocalLength?.set(
                hybridZoomRatio2Length(tmpRatio),
                onSuccess = {
                    completableFuture.complete("成功")
                },
                onFailure = {
                    completableFuture.complete("失败，原因是$it")
                })
            try {
                val result = completableFuture.get(10, TimeUnit.SECONDS);
                Log.i(TAG, "设置焦距倍数$tmpRatio$result")
                if (result.equals("成功")) {
                    var count = 100;
                    while (count-- > 0) {
                        if (abs(zoomRatio - tmpRatio) < 0.6) {
                            break;
                        } else {
                            //每隔500毫秒主动更新一次，避免焦距更新未监听到
                            if (count % 5 == 0) {
                                CameraKeyKeyCameraHybridZoomFocalLength?.get(
                                    {
                                        if (it != null) {
                                            Log.i(TAG, "更新焦距倍数$it")
                                            zoomRatio = hybridZoomLength2Ratio(it)
                                            focalLength = (zoomRatio * 24).toInt();

                                        };
                                    }
                                ) {
                                    Log.e(TAG, "获取焦距倍数失败 $it")
                                }
                            }
                            Log.i(TAG, "等待设置焦距倍数到位,当前为$zoomRatio")
                        }
                        Thread.sleep(100)
                    }
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (e1: Exception) {
                Log.printErrStackTrace(TAG, e1, "设置焦距倍数")
            }
            Log.i(
                TAG,
                "设置焦距倍数到位" + tmpRatio + ",用时" + (System.currentTimeMillis() - startTime)
            )
        }

        fun zoomOutSync(i: Double) {
            val tmpRatio = max(zoomRatio - i, 2.0)
            val startTime = System.currentTimeMillis()
            Log.i(
                TAG,
                "开始设置焦距倍数" + tmpRatio + ",相比原来缩小" + (zoomRatio - tmpRatio) + "倍"
            )
            val completableFuture = CompletableFuture<String?>();
            CameraKeyKeyCameraHybridZoomFocalLength?.set(
                hybridZoomRatio2Length(tmpRatio),
                onSuccess = {
                    completableFuture.complete("成功")
                },
                onFailure = {
                    completableFuture.complete("失败，原因是$it")
                })
            try {
                val result = completableFuture.get(10, TimeUnit.SECONDS);
                Log.i(TAG, "设置焦距倍数$tmpRatio$result")
                if (result.equals("成功")) {
                    var count = 100;
                    while (count-- > 0) {
                        if (abs(zoomRatio - tmpRatio) < 0.3) {
                            break;
                        } else {
                            //每隔500毫秒主动更新一次，避免焦距更新未监听到
                            if (count % 5 == 0) {
                                CameraKeyKeyCameraHybridZoomFocalLength?.get(
                                    {
                                        if (it != null) {
                                            Log.i(TAG, "更新焦距倍数$it")
                                            zoomRatio = hybridZoomLength2Ratio(it)
                                            focalLength = (zoomRatio * 24).toInt();
                                        };
                                    }
                                ) {
                                    Log.e(TAG, "获取焦距倍数失败 $it")
                                }
                            }
                            Log.i(TAG, "等待设置焦距倍数到位,当前为$zoomRatio")
                        }
                        Thread.sleep(100)
                    }
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (e1: Exception) {
                Log.printErrStackTrace(TAG, e1, "设置焦距倍数")
            }
            Log.i(
                TAG,
                "设置焦距倍数到位" + tmpRatio + ",用时" + (System.currentTimeMillis() - startTime)
            )
        }

        fun zoomOut(i: Double) {
            setFocalLengthByMultiple(max(zoomRatio - i, 2.0));
        }

        fun resetZoom(des: Double) {
            setFocalLengthByMultiple(des)
        }

        private var focalLength = 24
        private var zoomRatio = 2.0
        var superResolutionProgress = 0

        @JvmStatic
        fun getFocalLength(): Int {
            if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.WIDE_CAMERA) {
                return 24
            }
            return focalLength
        }

        @JvmStatic
        fun getZoomRatio(): Double {
            if (AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType == CameraVideoStreamSourceType.WIDE_CAMERA) {
                return 1.0
            }
            return zoomRatio
        }


        @JvmStatic
        fun supportZoom(): Boolean {
            return zoomType > 0
        }

        @JvmStatic
        fun supportDownload(): Boolean {
            return cameraConnect
        }

        fun switchToNextCameraVideoStreamSource() {
            KeyTools.createCameraKey(
                CameraKey.KeyCameraVideoStreamSource,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).get()?.let { it ->
                Log.i(TAG, " getCameraVideoStreamSource = $it")
                KeyTools.createCameraKey(
                    CameraKey.KeyCameraVideoStreamSource,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_DEFAULT
                ).set(getNextVideoSourceType(it), onSuccess = {
                    Log.i(TAG, " setCameraVideoStreamSource = $it 成功")
                }, onFailure = {
                    Log.i(TAG, " setCameraVideoStreamSource = $it fail," + it.errorCode())
                })
            }
        }


        //获取曝光模式
        @JvmStatic
        fun getExposureMode(
            cameraIndex: ComponentIndexType,
            lensType: CameraLensType
        ): Single<CameraExposureMode> {
            return DJISDKModel.getInstance().getValue(
                KeyTools.createCameraKey(
                    CameraKey.KeyExposureMode, cameraIndex, lensType
                )
            )
        }

        //设置曝光模式
        @JvmStatic
        fun setExposureMode(
            cameraIndex: ComponentIndexType,
            lensType: CameraLensType,
            cameraExposureMode: CameraExposureMode
        ) {
            KeyTools.createCameraKey(
                CameraKey.KeyExposureMode, cameraIndex, lensType
            ).set(cameraExposureMode,
                onSuccess = {
                    Log.i(
                        TAG,
                        "set cameraExposureMode to $cameraExposureMode succeed"
                    )
                }, onFailure = {

                    Log.i(
                        TAG,
                        "set cameraExposureMode to $cameraExposureMode fail ," + it.errorCode()
                    )
                })
        }

        //设置曝光模式
        @JvmStatic
        fun setExposureModeSync(
            cameraIndex: ComponentIndexType,
            lensType: CameraLensType,
            cameraExposureMode: CameraExposureMode
        ) {
            var count = 3;
            var result: String? = "超时"
            while (count-- > 0) {
                try {
                    val completableFuture = CompletableFuture<String?>()
                    KeyTools.createCameraKey(
                        CameraKey.KeyExposureMode, cameraIndex, lensType
                    ).set(cameraExposureMode,
                        onSuccess = {
                            Log.i(
                                TAG,
                                "set cameraExposureMode to $cameraExposureMode succeed"
                            )
                            completableFuture.complete(null)
                        }, onFailure = {

                            Log.i(
                                TAG,
                                "set cameraExposureMode to $cameraExposureMode fail ," + it.errorCode()
                            )
                            completableFuture.complete(it.toString())
                        })

                    result = completableFuture.get(3, TimeUnit.SECONDS);
                    if (result == null) {
                        break;
                    } else {
                        Thread.sleep(1500)
                    }
                } catch (e: InterruptedException) {
                    Log.printErrStackTrace(TAG, e, "setPhotoResolutionSync")
                    Thread.currentThread().interrupt();
                } catch (e: Exception) {
                    Log.printErrStackTrace(TAG, e, "setPhotoResolutionSync")
                    break
                }
            }
        }

        //获取测光模式
        @JvmStatic
        fun getMeteringMode(
            cameraIndex: ComponentIndexType,
            lensType: CameraLensType
        ): Single<CameraMeteringMode> {
            return DJISDKModel.getInstance().getValue(
                KeyTools.createCameraKey(
                    CameraKey.KeyCameraMeteringMode, cameraIndex, lensType
                )
            )
        }

        //设置测光模式
        @JvmStatic
        fun setMeteringMode(
            cameraIndex: ComponentIndexType,
            lensType: CameraLensType,
            cameraMeteringMode: CameraMeteringMode
        ) {
            KeyTools.createCameraKey(
                CameraKey.KeyCameraMeteringMode, cameraIndex, lensType
            ).set(cameraMeteringMode,
                onSuccess = {
                    Log.i(
                        TAG,
                        "set cameraMeteringMode to $cameraMeteringMode succeed"
                    )
                }, onFailure = {

                    Log.i(
                        TAG,
                        "set cameraMeteringMode to $cameraMeteringMode fail ," + it.errorCode()
                    )
                })
        }

        //设置测光模式
        @JvmStatic
        fun setMeteringModeSync(
            cameraIndex: ComponentIndexType,
            lensType: CameraLensType,
            cameraMeteringMode: CameraMeteringMode
        ) {
            var count = 3;
            var result: String? = "超时"
            while (count-- > 0) {
                try {
                    val completableFuture = CompletableFuture<String?>()

                    KeyTools.createCameraKey(
                        CameraKey.KeyCameraMeteringMode, cameraIndex, lensType
                    ).set(cameraMeteringMode,
                        onSuccess = {
                            Log.i(
                                TAG,
                                "set cameraMeteringMode to $cameraMeteringMode succeed"
                            )
                        }, onFailure = {

                            Log.i(
                                TAG,
                                "set cameraMeteringMode to $cameraMeteringMode fail ," + it.errorCode()
                            )
                        })
                    result = completableFuture.get(3, TimeUnit.SECONDS);
                    if (result == null) {
                        break;
                    } else {
                        Thread.sleep(1500)
                    }
                } catch (e: InterruptedException) {
                    Log.printErrStackTrace(TAG, e, "setPhotoResolutionSync")
                    Thread.currentThread().interrupt();
                } catch (e: Exception) {
                    Log.printErrStackTrace(TAG, e, "setPhotoResolutionSync")
                    break
                }
            }
        }


        fun switchToNextMeteringMode() {
            KeyTools.createCameraKey(
                CameraKey.KeyCameraMeteringMode,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_ZOOM
            ).get()?.let {
                Log.i(TAG, " getMeteringMode = $it")
                KeyTools.createCameraKey(
                    CameraKey.KeyCameraMeteringMode,
                    ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_ZOOM
                ).set(getNextMeteringMode(it), onFailure = {
                    Log.e(TAG, " getMeteringMode = $it 失败，" + it.errorCode())
                }, onSuccess = {
                    Log.i(TAG, " getMeteringMode = $it 成功")

                })
            }
        }

        @JvmStatic
        fun setShootModeAsync() {
            CameraKeyKeyCameraMode?.set(CameraMode.PHOTO_NORMAL, onSuccess = {
                Log.i(TAG, " 设置拍照模式成功")
            }, onFailure = {
                Log.e(TAG, " 设置拍照模式失败，" + it.errorCode())
            })
        }

        @JvmStatic
        fun setVideoModeAsync() {
            CameraKeyKeyCameraMode?.set(CameraMode.VIDEO_NORMAL, onSuccess = {
                Log.i(TAG, " 设置录像模式成功")
            }, onFailure = {
                Log.e(TAG, " 设置录像模式失败，" + it.errorCode())
            })
        }

        @JvmStatic
        fun setVideoModeSync(): String? {
            var count = 3;
            var result: String? = "超时"
            while (count-- > 0) {
                try {
                    val completableFuture = CompletableFuture<String?>()
                    CameraKeyKeyCameraMode?.set(CameraMode.VIDEO_NORMAL, onSuccess = {
                        Log.i(TAG, " 设置录像模式成功")
                        completableFuture.complete(null)
                    }, onFailure = {
                        Log.e(TAG, " 设置录像模式失败，" + it.errorCode())
                        completableFuture.complete(it.toString())
                    })
                    result = completableFuture.get(3, TimeUnit.SECONDS);
                    if (result == null) {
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
        fun startRecordSync(): String? {
            var count = 3;
            var result: String? = "超时"
            while (count-- > 0) {
                try {
                    val completableFuture = CompletableFuture<String?>()
                    KeyTools.createCameraKey(
                        CameraKey.KeyStartRecord,
                        ComponentIndexType.LEFT_OR_MAIN,
                        CameraLensType.CAMERA_LENS_DEFAULT
                    ).action(onSuccess = {
                        Log.i(TAG, " 开始录像成功")
                        completableFuture.complete(null)
                    }, onFailure = {
                        Log.e(TAG, " 开始录像失败，" + it.errorCode())
                        completableFuture.complete(it.toString())
                    })
                    result = completableFuture.get(3, TimeUnit.SECONDS);
                    if (result == null) {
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
        fun stopRecordAsync() {
            KeyTools.createCameraKey(
                CameraKey.KeyStopRecord,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).action(onSuccess = {
                Log.i(TAG, " 结束录像成功")
            }, onFailure = {
                Log.e(TAG, " 结束录像失败，" + it.errorCode())
            })
        }

        @JvmStatic
        fun setShootModeSync(): String? {
            var count = 3;
            var result: String? = "超时"
            while (count-- > 0) {
                try {
                    val completableFuture = CompletableFuture<String?>()
                    CameraKeyKeyCameraMode?.set(CameraMode.PHOTO_NORMAL, onSuccess = {
                        Log.i(TAG, " 设置拍照模式成功")
                        completableFuture.complete(null)
                    }, onFailure = {
                        Log.e(TAG, " 设置拍照模式失败，" + it.errorCode())
                        completableFuture.complete(it.toString())
                    })
                    result = completableFuture.get(3, TimeUnit.SECONDS);
                    if (result == null) {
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
        fun shootPhotoSync(): String? {
            Log.i(TAG, " shootPhotoSync 开始拍照")
            var count = 3
            var result: String? = "超时"
            while (count-- > 0) {
                try {
                    val completableFuture = CompletableFuture<String?>()
                    CameraKeyKeyStartShootPhotoLENS_ZOOM.action(onSuccess = {
                        Log.i(TAG, " shootPhotoSync 拍照成功")
                        completableFuture.complete(null)
                    }, onFailure = {
                        Log.e(TAG, " shootPhotoSync 拍照失败，" + it.errorCode())
                        completableFuture.complete(it.toString())
                    })
                    result = completableFuture.get(3, TimeUnit.SECONDS)
                    if (result == null) {
                        break
                    } else {
                        Thread.sleep(1500)
                    }
                } catch (e: Exception) {
                    Thread.currentThread().interrupt();
                    break
                }
            }
            if (result == null) {
                var count = 100
                do {
                    try {
                        Thread.sleep(20)
                        if (!AiriaDroneStatus.getDroneStatus().isShootingSinglePhoto) {
                            Log.i(TAG, "shootPhotoSync isShootingSinglePhoto false")
                            try {
                                Thread.sleep(500)
                            } catch (e: InterruptedException) {
                                Thread.currentThread().interrupt()
                            }
                            break
                        }
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                } while (count-- > 0)
            }
            Log.i(TAG, " shootPhotoSync 拍照结束")
            return result
        }

        private val aeLocked = AtomicBoolean(false)
        fun getIsAEDealing(): Boolean {
            return isAEDealing.get()
        }

        private val isAEDealing = AtomicBoolean(false)

        @JvmStatic
        fun setAELockEnable(enable: Boolean) {
            if (isAEDealing.compareAndSet(false, true)) {
                Log.i(TAG, "setAELock $enable start")
                val completableFuture = CompletableFuture<String?>()
                CameraKeyKeyAELockEnabledLENS_ZOOM.set(enable, onSuccess = {
                    Log.i(TAG, "setAELock $enable succeed ")
                    aeLocked.set(enable)
                    completableFuture.complete(null)
                }, onFailure = {
                    Log.i(TAG, "setAELock $enable fail, " + it.errorCode())
                    completableFuture.complete(it.toString())
                })
                try {
                    completableFuture.get(300, TimeUnit.MILLISECONDS)
                    if (!enable && !aeLocked.get()) {
                        try {
                            Thread.sleep(200)
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                        }
                    }
                } catch (e: Exception) {
                    Thread.currentThread().interrupt()
                }
                isAEDealing.set(false)
            }
        }

        fun setMF() {
            Log.i(TAG, "set focus mode to MF start")
            setFocusMode(CameraFocusMode.MANUAL)
        }

        fun setAFC() {
            Log.i(TAG, "set focus mode to AFC start")
            setFocusMode(CameraFocusMode.AFC)
        }

        fun setAF() {
            Log.i(TAG, "set focus mode to AFC start")
            setFocusMode(CameraFocusMode.AF)
        }

        fun setAFAndFocus() {
            Log.i(TAG, "set focus mode to AF start")
            setFocusMode(CameraFocusMode.AF)
            CameraKeyKeyCameraFocusModeLENS_ZOOM?.set(CameraFocusMode.AF, {
                Log.i(TAG, " set focus mode to AF success ")
                KeyTools.createCameraKey(
                    CameraKey.KeyCameraFocusTarget, ComponentIndexType.LEFT_OR_MAIN,
                    CameraLensType.CAMERA_LENS_ZOOM
                ).set(DoublePoint2D(0.5, 0.5), {
                    Log.i(TAG, "AF focus  success ")
                }, {
                    Log.i(TAG, "AF focus  fail $it ")
                })
            }) {
                Log.i(TAG, "set focus mode to AF error $it")
            }
        }

        private val isNotOkForDownload: Boolean
            get() {
                return !(cameraConnect && MediaManager.getInstance() != null)
            }

        @JvmStatic
        fun setCameraVideoStreamSource(cameraVideoStreamSourceType: CameraVideoStreamSourceType) {
            if (cameraVideoStreamSourceType == AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType) {
                return
            }
            CameraKey.KeyCameraVideoStreamSource?.create()?.set(cameraVideoStreamSourceType,
                onSuccess = {
                    Log.i(
                        TAG,
                        "set cameraVideoStreamSource to $cameraVideoStreamSourceType succeed"
                    )
                }, onFailure = {
                    Log.i(
                        TAG, "set cameraVideoStreamSource to $cameraVideoStreamSourceType fail ,"
                                + it.errorCode()
                    )
                })

        }


        @JvmStatic
        fun download(
            startMediaIndex: Int,
            endMediaIndex: Int,
            photoCount: Int,
            photoFolderPath: String,
            taskDataCallback: TaskDataCallback?,
            fileIndexArrayString: String?
        ): Boolean {

            Log.i(TAG_JIJIAN, "开始准备下载,照片数量$photoCount")
            taskDataCallback?.downloadProgress(-1, -1)
            val photoFolder: File = File(photoFolderPath)
            if (photoFolder.exists() && photoFolder.isDirectory) {
                val imageFiles = photoFolder.listFiles { dir, name ->
                    name.lowercase(Locale.getDefault()).contains(".jpg")
                }
                if (imageFiles != null && imageFiles.size >= photoCount) {
                    Log.i(TAG_JIJIAN, "目录下照片数量$photoCount,已经下载完成")
                    var count = 0
                    FileUtil.sortFilesByName(imageFiles);
                    imageFiles.forEach { file ->
                        file?.let {
                            taskDataCallback?.downloadProgress(
                                (++count).coerceAtMost(photoCount),
                                photoCount,
                            )
                            taskDataCallback?.onSingleFileDownload(
                                file.name,
                                photoFolder.absolutePath
                            )
                        }
                    }
                    return true
                }
            }

            if (isNotOkForDownload) {
                Log.e(TAG_JIJIAN, " camera not available，download return ,下载失败 ")
                if (taskDataCallback != null) {
                    taskDataCallback.downloadProgress(-4, -4)
                }
                return false
            }
            val countDownLatch1 = CountDownLatch(1)

            val enterDownloadMode = AtomicBoolean(false)
            val mediaManager: MediaManager = MediaManager.getInstance()
            if (mediaManager == null) {
                Log.e(TAG_JIJIAN, " mediaManager==null 下载失败")
                return false
            }
            mediaManager.enable(object : CommonCallbacks.CompletionCallback {
                override fun onFailure(error: IDJIError) {
                    enterDownloadMode.set(false)
                    countDownLatch1.countDown()
                }

                override fun onSuccess() {
                    enterDownloadMode.set(true)
                    countDownLatch1.countDown()
                }
            })
            try {
                countDownLatch1.await(6, TimeUnit.SECONDS)
                if (!enterDownloadMode.get()) {
                    Log.e(TAG_JIJIAN, "下载模式进入失败")
                    return false
                } else {
                    Thread.sleep(1000)
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.e(TAG_JIJIAN, "下载模式进入等待中断")
                return false
            }
            try {
                Thread.sleep(2000)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.e(TAG_JIJIAN, "下载模式进入成功后等待中断")
                exitDownload()
                return false
            }

            AiriaMediaManager.setDownload(true)
            val fetchMediaListSucceed = AtomicBoolean(false)
            val refreshMediaFileListCountDown = CountDownLatch(2);
            mediaManager.addMediaFileListStateListener { mediaFileListState ->
                if (mediaFileListState == MediaFileListState.UP_TO_DATE) {
                    refreshMediaFileListCountDown.countDown();
                }
            }
            Log.i(TAG_JIJIAN, "  pullMediaFileListFromCamera start ")
            mediaManager.pullMediaFileListFromCamera(
                PullMediaFileListParam.Builder().filter(MediaFileFilter.PHOTO).build(),
                object : CommonCallbacks.CompletionCallback {
                    override fun onFailure(error: IDJIError) {
                        Log.i(
                            TAG_JIJIAN,
                            " pullMediaFileListFromCamera fail," + error.description()
                        )
                        fetchMediaListSucceed.set(false)
                        refreshMediaFileListCountDown.countDown();
                        refreshMediaFileListCountDown.countDown();

                    }

                    override fun onSuccess() {
                        Log.i(TAG_JIJIAN, "  pullMediaFileListFromCamera succeed ")
                        fetchMediaListSucceed.set(true)
                        refreshMediaFileListCountDown.countDown();
                    }
                })
            try {
                if (!refreshMediaFileListCountDown.await(300, TimeUnit.SECONDS)) {
                    Log.i(TAG_JIJIAN, "  pullMediaFileListFromCamera timeout ")
                    taskDataCallback?.downloadProgress(0, -1)
                    Log.e(TAG_JIJIAN, "refresh SDCardFileListSnapshot fail,下载失败")
                    AiriaMediaManager.setDownload(false)
                    return false
                } else {
                    if (!fetchMediaListSucceed.get()) {
                        taskDataCallback?.downloadProgress(0, -1)
                        Log.e(TAG_JIJIAN, "refresh SDCardFileListSnapshot fail,下载失败")
                        AiriaMediaManager.setDownload(false)
                        exitDownload()
                        return false
                    }
                }
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                exitDownload()
                return false;
            }
            val targetMediaFiles: MutableList<MediaFile> = ArrayList<MediaFile>()

            val djiMedias: List<MediaFile> = mediaManager.mediaFileListData.data;
            if (null != djiMedias) {
                if (djiMedias.isNotEmpty()) {
                    Log.i(
                        TAG_JIJIAN, "Total Media files:" + djiMedias.size + ",firstIndex=" +
                                djiMedias[0].fileIndex + ",lastIndex="
                                + djiMedias[djiMedias.size - 1].fileIndex
                    )

                    for (i in djiMedias.indices) {
                        val media: MediaFile = djiMedias[i]
                        if (media.fileType == MediaFileType.PHOTO_FOLDER) {
                            Log.i(
                                TAG_JIJIAN,
                                "+矩阵照片主文件：name=" + media.fileName + ",index=" + media.fileIndex + ",fileType=" +
                                        media.fileType + ",subIndex=" + media.segSubIndex + ","
                            )
                            targetMediaFiles.add(media)
                        }

                        if (fileIndexArrayString != null) {
                            if (fileIndexArrayString.contains(media.fileIndex.toString())) {
                                Log.e(
                                    TAG_JIJIAN,
                                    "选中第" + (targetMediaFiles.size + 1) + "张图片" + media.getFileName() + ",大小" + media.getFileSize()
                                )
                                targetMediaFiles.add(media)
                            }
                        } else {
                            if (media.fileIndex <= endMediaIndex && media.fileIndex >= startMediaIndex) {
                                if (media.fileName.lowercase().contains("_z.jpg")) {
                                    Log.e(
                                        TAG_JIJIAN,
                                        "选中第" + (targetMediaFiles.size + 1) + "张图片" + media.getFileName() + ",大小" + media.getFileSize()
                                    )
                                    targetMediaFiles.add(media)
                                }
                            }
                        }
                    }
                    Log.i(TAG_JIJIAN, "筛选照片数" + targetMediaFiles.size)
                } else {
                    Log.i(TAG_JIJIAN, "No Media in SD Card")
                }
            } else {
                Log.e(TAG_JIJIAN, "null SDCardFileListSnapshot ")
            }
            if (targetMediaFiles.isEmpty()) {
                Log.e(TAG_JIJIAN, "empty targetMediaFileList,下载失败")
                if (taskDataCallback != null) {
                    taskDataCallback.downloadProgress(0, 0)
                }

                AiriaMediaManager.setDownload(false)
                exitDownload()
                return true
            }
            sortFilesByName(targetMediaFiles);
            val totalSize = targetMediaFiles.size
            if (taskDataCallback != null) {
                taskDataCallback.downloadProgress(0, totalSize)
            }
            var i = 0
            while (i < targetMediaFiles.size) {
                val mediaFile: MediaFile = targetMediaFiles[i]
                val folder = File(photoFolderPath)
                FileUtil.createDir(photoFolderPath)
                val dstFile = File(photoFolderPath + mediaFile.fileName)
                if (dstFile.exists() && dstFile.length() / 1000 == mediaFile.getFileSize() / 1000) {
                    Log.i(TAG_JIJIAN, mediaFile.getFileName().toString() + "已存在，跳过")
                    if (taskDataCallback != null) {
                        taskDataCallback.downloadProgress(i + 1, totalSize)
                        taskDataCallback.onSingleFileDownload(
                            mediaFile.fileName,
                            folder.absolutePath
                        )
                    }
                    i++
                    continue
                }
                if (!folder.exists()) {
                    folder.mkdirs();
                }
                val countDownLatch3 = CountDownLatch(1)
                val download = AtomicBoolean(false)
                val startDownloadTime = AtomicLong(0)
                val mediaPath = folder.absolutePath + "/" + targetMediaFiles.get(i).fileName;
                val bos: BufferedOutputStream =
                    BufferedOutputStream(FileOutputStream(mediaPath))
//                folder, mediaName,
                mediaFile.pullOriginalMediaFileFromCamera(0, object : MediaFileDownloadListener {
                    override fun onStart() {
                        Log.i(
                            TAG_JIJIAN, java.lang.String.format(
                                Locale.CHINESE,
                                "开始下载%s，保存为%s，文件大小%.2fMB",
                                mediaFile.getFileName(), mediaPath,
                                mediaFile.getFileSize() * 1.0 / (1024 * 1024)
                            )
                        )
                        startDownloadTime.set(System.currentTimeMillis())
                    }

//                  override  fun onRateUpdate(total: Long, current: Long, persize: Long) {
//                        val speed = (persize * 1.0 / (1024 * 1024)).toFloat()
//                        val totalf = (total * 1.0 / (1024 * 1024)).toFloat()
//                        Log.i(
//                            TAG, String.format(
//                                Locale.CHINESE,
//                                "fetchFileData onRateUpdate:  %.2f MB/s", speed
//                            )
//                        )
//                        if (taskDataCallback != null) {
//                            taskDataCallback.downloadSpeed(totalf, speed)
//                        }
//                    }

                    override fun onRealtimeDataUpdate(data: ByteArray, position: Long) {
                        try {
                            bos.write(data, 0, data.size)
                            bos.flush()
                        } catch (e: IOException) {
                            LogUtils.e("MediaFile", "write error" + e.message)
                        }
                    }

                    override fun onProgress(total: Long, current: Long) {}

                    override fun onFinish() {
                        download.set(true)
                        Log.i(
                            TAG_JIJIAN, java.lang.String.format(
                                Locale.CHINESE,
                                "完成下载%s，共花了%.1f秒",
                                mediaFile.getFileName(),
                                (System.currentTimeMillis() - startDownloadTime.get()) * 1.0 / 1000
                            )
                        )
                        countDownLatch3.countDown()
                    }

                    override fun onFailure(djiError: IDJIError) {
                        download.set(false)
                        Log.e(
                            TAG_JIJIAN,
                            mediaFile.getFileName()
                                .toString() + "下载失败," + djiError.description()
                        )
                        countDownLatch3.countDown()
                    }
                })
                try {
                    countDownLatch3.await(120, TimeUnit.SECONDS)
                    if (!download.get()) {
                        Log.e(TAG_JIJIAN, "download mediaFile fail")
                        if (isNotOkForDownload) {
                            AiriaMediaManager.setDownload(false)
                            exitDownload();
                            return false
                        }
                        i--
                    } else {
                        if (taskDataCallback != null) {
                            taskDataCallback.downloadProgress(i + 1, totalSize)
                            taskDataCallback.onSingleFileDownload(
                                targetMediaFiles.get(i).fileName,
                                folder.absolutePath
                            );
                        }
                    }
                    Thread.sleep(3000)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    Log.e(TAG_JIJIAN, "download mediaFile interrupt，下载失败")
                    mediaFile.stopPullOriginalMediaFileFromCamera(object :
                        CommonCallbacks.CompletionCallback {
                        override fun onFailure(error: IDJIError) {
                            Log.i(TAG_JIJIAN, "中断下载照片失败," + error.description())
                        }

                        override fun onSuccess() {
                            Log.i(TAG_JIJIAN, "中断下载照片成功")
                        }
                    })
                    AiriaMediaManager.setDownload(false)
                    exitDownload();
                    return false
                }
                i++
            }
            AiriaMediaManager.setDownload(false)
            exitDownload()
            return true

        }

        @JvmStatic
        fun downloadSD(
            dCIMFile: File,
            photoInfoList: List<LineTowerTaskData.PhotoInfo>,
            photoCount: Int,
            photoFolderPath: String,
            taskDataCallback: TaskDataCallback?,
        ): Boolean {
            Log.i(TAG_JIJIAN, "downloadSD 开始准备下载SD,照片数量$photoCount")
            taskDataCallback?.downloadProgress(-1, -1)
            val photoFolder = File(photoFolderPath)
            if (photoFolder.exists() && photoFolder.isDirectory) {
                val imageFiles = photoFolder.listFiles { _, name ->
                    name.lowercase(Locale.getDefault()).contains(".jpg")
                }
                if (imageFiles != null && imageFiles.size >= photoCount) {
                    Log.i(TAG_JIJIAN, "downloadSD SD目录下照片数量$photoCount,已经下载完成")
                    var count = 0
                    FileUtil.sortFilesByName(imageFiles);
                    imageFiles.forEach { file ->
                        file?.let {
                            taskDataCallback?.downloadProgress(
                                (++count).coerceAtMost(photoCount),
                                photoCount
                            )
                            taskDataCallback?.onSingleFileDownload(
                                file.name,
                                photoFolder.absolutePath
                            )
                        }
                    }
                    return true
                }
            }
            val targetMediaFiles: MutableList<File> = ArrayList<File>()
            photoInfoList.forEach { photoInfo ->
                Log.i(TAG_JIJIAN, "downloadSD photoInfo:" + GsonUtil.getJsonString(photoInfo))
                val dirFile = dCIMFile.listFiles().find { it.name.endsWith(photoInfo.dirNo) }
                Log.i(TAG_JIJIAN, "downloadSD dirFile:" + dirFile?.name)
                if (dirFile != null) {
                    Log.i(TAG_JIJIAN, "downloadSD superNo:" + photoInfo.superNo)
                    if (photoInfo.superNo != null) {
                        val superFile =
                            dirFile.listFiles().find { it.name.endsWith(photoInfo.superNo) }
                        Log.i(TAG_JIJIAN, "downloadSD superFile:" + superFile?.name)
                        if (superFile != null) {
                            val targetFile =
                                superFile.listFiles().find { it.name.endsWith(photoInfo.fileNo) }
                            Log.i(TAG_JIJIAN, "downloadSD super-targetFile:$targetFile")
                            if (targetFile != null) {
                                targetMediaFiles.add(targetFile)
                            }
                        }
                    } else {
                        val targetFile =
                            dirFile.listFiles().find { it.name.endsWith(photoInfo.fileNo) }
                        Log.i(TAG_JIJIAN, "downloadSD targetFile:$targetFile")
                        if (targetFile != null) {
                            targetMediaFiles.add(targetFile)
                        }
                    }
                }
            }
            if (targetMediaFiles.isEmpty()) {
                Log.e(TAG_JIJIAN, "downloadSD SD empty targetMediaFileList,下载失败")
                taskDataCallback?.downloadProgress(0, 0)
                AiriaMediaManager.setDownload(false)
                return true
            }
            val totalSize = targetMediaFiles.size
            taskDataCallback?.downloadProgress(0, totalSize)

            var i = 0
            while (i < targetMediaFiles.size) {
                val mediaFile: File = targetMediaFiles[i]
                val folder = File(photoFolderPath)
                FileUtil.createDir(photoFolderPath)
                val dstFile = File(photoFolderPath + mediaFile.name)
                Log.e(TAG_JIJIAN, "downloadSD dstFile:$dstFile")
                if (dstFile.exists() && dstFile.length() / 1000 == mediaFile.length() / 1000) {
                    Log.i(TAG_JIJIAN, mediaFile.name.toString() + "已存在，跳过")
                    if (taskDataCallback != null) {
                        taskDataCallback.downloadProgress(i + 1, totalSize)
                        taskDataCallback.onSingleFileDownload(mediaFile.name, folder.absolutePath)
                    }
                    i++
                    continue
                }
                if (!folder.exists()) {
                    folder.mkdirs()
                }
                val result = FileUtil.copyFile(mediaFile.path, dstFile.path)
                Log.e(TAG_JIJIAN, "downloadSD copyFile result:$result")
                if (result) {
                    if (taskDataCallback != null) {
                        taskDataCallback.downloadProgress(i + 1, totalSize)
                        taskDataCallback.onSingleFileDownload(
                            targetMediaFiles[i].name,
                            folder.absolutePath
                        )
                    }
                }
                i++
            }
            AiriaMediaManager.setDownload(false)
            return true

        }

        fun sortFilesByName(mediaFiles: List<MediaFile>?) {
            if (mediaFiles != null && mediaFiles.size > 1) {
                try {
                    Collections.sort(
                        mediaFiles
                    ) { o1, o2 -> o1.fileIndex - o2.fileIndex }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }


        fun exitDownload() {
            AiriaThreadPoolManager.execute(object : Runnable {
                override fun run() {
                    val mediaManager: MediaManager = MediaManager.getInstance()
                    if (mediaManager == null) {
                        Log.e(TAG, " mediaManager==null 无法终止下载")
                        return;
                    }
                    var count = 3;
                    while (count-- > 0) {
                        val completableFuture = CompletableFuture<String?>()
                        mediaManager.disable(object : CommonCallbacks.CompletionCallback {
                            override fun onFailure(error: IDJIError) {
                                Log.e(TAG, " 退出下载模式失败" + error.description())
                                completableFuture.complete(error.description())
                            }

                            override fun onSuccess() {
                                Log.e(TAG, " 终止下载成功")
                                completableFuture.complete(null)
                            }
                        })
                        try {
                            if (null == completableFuture.get(3, TimeUnit.SECONDS)) {
                                break;
                            }
                        } catch (e: Exception) {
                            Thread.currentThread().interrupt()
                            break;
                        }
                    }
                }

            })
        }

        @JvmStatic
        fun downloadAfterShot(
            taskDataBean: TaskDataBean
        ): String {
            val prefix = "尝试单张下载：";
            if (isNotOkForDownload) {
                Log.e(TAG, " camera not available，download return 下载失败 ")
                return "$prefix 当前不允许下载"
            }
            if (taskDataBean == null || !taskDataBean.isShot || taskDataBean.isDownloaded || taskDataBean.mediaIndexInDJI <= 0) {
                Log.e(TAG, " 目标数据为空， download return 下载失败 ")
                return "$prefix 未指定有效数据，无法下载"
            }
            FileUtil.printLongText(
                TAG,
                "$prefix 具体下载记录为：" + GsonUtil.toPrettyFormat(taskDataBean)
            )
            val mediaManager: MediaManager = MediaManager.getInstance()
            if (mediaManager == null) {
                Log.e(TAG, "$prefix  mediaManager==null 下载失败")
                return "$prefix mediaManager==null，无法下载"
            }
            var refreshMediaFileListCountDown = CountDownLatch(2);
            val fetchMediaListSucceed = AtomicBoolean(false)
            val tmpMediaFileListStateListener =
                MediaFileListStateListener { mediaFileListState ->
                    Log.i(TAG, "$prefix  MediaFileListState onUpdate $mediaFileListState ")
                    if (mediaFileListState == MediaFileListState.UP_TO_DATE) {
                        refreshMediaFileListCountDown.countDown();
                    }
                }
            mediaManager.addMediaFileListStateListener(tmpMediaFileListStateListener)
            mediaManager.pullMediaFileListFromCamera(
                PullMediaFileListParam.Builder().filter(MediaFileFilter.PHOTO).orderType(
                    FileListRequestTimeOrderType.NEW_FIRST
                ).mediaFileIndex(taskDataBean.mediaIndexInDJI)
                    .count(1).build(),
                object : CommonCallbacks.CompletionCallback {
                    override fun onFailure(error: IDJIError) {
                        Log.e(
                            TAG,
                            "$prefix  pullMediaFileListFromCamera fail," + error.description()
                        )
                        fetchMediaListSucceed.set(false)
                        refreshMediaFileListCountDown.countDown();
                        refreshMediaFileListCountDown.countDown();
                    }

                    override fun onSuccess() {
                        Log.i(TAG, "$prefix   pullMediaFileListFromCamera succeed ")
                        fetchMediaListSucceed.set(true)
                        refreshMediaFileListCountDown.countDown();
                    }
                })
            try {
                if (!refreshMediaFileListCountDown.await(25, TimeUnit.SECONDS)) {
                    mediaManager.stopPullMediaFileListFromCamera()
                }
                mediaManager.removeMediaFileListStateListener(tmpMediaFileListStateListener)
                if (fetchMediaListSucceed.get()) {
                    val djiMedias: List<MediaFile> = mediaManager.mediaFileListData.data;
                    if (!djiMedias.isNullOrEmpty()) {
                        val mediaFile = djiMedias.get(0)
                        Log.i(TAG, "$prefix  查询到了文件 ${mediaFile.fileName} ")
                        val targetMediaName = taskDataBean.mediaName.replace(
                            ".JPG",
                            ""
                        ) + mediaFile.fileName
                            .substring(3, 25) + ".JPG";


                        val folder = File(taskDataBean.folderPath);
                        if (!folder.exists()) {
                            folder.mkdirs();
                        }
                        val tmpFile = File(folder.absolutePath + "/" + targetMediaName)
                        if (tmpFile.isFile && tmpFile.exists()) {
                            if (tmpFile.length() == taskDataBean.fileSize) {
                                Log.i(TAG, "$prefix 发现已下载文件 ${tmpFile.name} ")
                                return ""
                            }
                        }
//                        val countDownLatch3 = CountDownLatch(1)
                        val downloadCompletableFuture = CompletableFuture<String>()
                        val download = AtomicBoolean(false)
                        val startDownloadTime = AtomicLong(0)
                        var bos: BufferedOutputStream =
                            BufferedOutputStream(FileOutputStream(folder.absolutePath + "/" + targetMediaName))
                        mediaFile
                            .pullOriginalMediaFileFromCamera(0, object : MediaFileDownloadListener {
                                override fun onStart() {
                                    Log.i(
                                        TAG, java.lang.String.format(
                                            Locale.CHINESE,
                                            "开始下载%s，保存为%s，文件大小%.2fMB",
                                            mediaFile.getFileName(),
                                            folder.toString() + targetMediaName,
                                            mediaFile.getFileSize() * 1.0 / (1024 * 1024)
                                        )
                                    )
                                    startDownloadTime.set(System.currentTimeMillis())
                                }

                                override fun onRealtimeDataUpdate(data: ByteArray, position: Long) {
                                    try {
                                        bos.write(data, 0, data.size)
                                        bos.flush()
                                    } catch (e: IOException) {
                                        Log.printErrStackTrace(TAG, e, " write media file error ")
                                    }
                                }

                                override fun onProgress(total: Long, current: Long) {}

                                override fun onFinish() {
                                    download.set(true)
                                    Log.i(
                                        TAG, java.lang.String.format(
                                            Locale.CHINESE,
                                            "完成下载%s，共花了%.1f秒",
                                            mediaFile.getFileName(),
                                            (System.currentTimeMillis() - startDownloadTime.get()) * 1.0 / 1000
                                        )
                                    )
                                    downloadCompletableFuture.complete(null)
                                }

                                override fun onFailure(djiError: IDJIError) {
                                    download.set(false)
                                    Log.e(
                                        TAG,
                                        prefix + mediaFile.fileName + "下载失败," + djiError.description()
                                    )
                                    downloadCompletableFuture.complete(djiError.toString())

                                }
                            })
                        try {
                            downloadCompletableFuture.get(30, TimeUnit.SECONDS)
                            if (!download.get()) {
                                Log.e(TAG, "download mediaFile fail")
                                if (isNotOkForDownload) {
                                    AiriaMediaManager.setDownload(false)
                                    return "$prefix ${mediaFile.fileName} 下载失败,当前不允许下载"
                                } else {
                                    return "$prefix ${mediaFile.fileName} 下载失败，执行失败"
                                }
                            } else {
                                return "";
                            }
                        } catch (e: Exception) {
                            mediaFile.stopPullOriginalMediaFileFromCamera(object :
                                CommonCallbacks.CompletionCallback {
                                override fun onSuccess() {
                                }

                                override fun onFailure(error: IDJIError) {
                                }
                            })
                            Log.printErrStackTrace(TAG, e, "$prefix   等待下载 fail ")
                            if (e is InterruptedException) {
                                Thread.currentThread().interrupt()
                            }
                            return "$prefix 等待下载时发生异常1"
                        }
                    } else {
                        Log.e(TAG, "$prefix  拉取不到文件")
                        return "$prefix 拉取不到文件 "
                    }
                } else {
                    return "$prefix 拉取照片时发生异常"
                }
            } catch (e: Exception) {
                mediaManager.stopPullMediaFileListFromCamera()
                Log.printErrStackTrace(TAG, e, "$prefix   pullMediaFileListFromCamera fail ")
                if (e is InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                return "$prefix 等待下载时发生异常2"
            }
        }

        @JvmStatic
        fun download(
            taskDataBeanList: List<TaskDataBean>?,
            taskDataCallback: TaskDataCallback?
        ): Boolean {
            if (isNotOkForDownload) {
                Log.e(TAG, " camera not available，download return 下载失败 ")
                if (taskDataCallback != null) {
                    taskDataCallback.downloadProgress(-4, -4)
                }
                return false
            }
            if (taskDataBeanList == null || taskDataBeanList.isEmpty()) {
                Log.e(TAG, " 目标数据为空， download return 下载失败 ")
                if (taskDataCallback != null) {
                    taskDataCallback.downloadProgress(-2, -2)
                }
                return false
            }
            FileUtil.printLongText(
                TAG, "开始准备下载,条目记录的数量"
                        + taskDataBeanList.size
            )
            FileUtil.printLongText(
                TAG,
                "具体下载记录为：" + GsonUtil.toPrettyFormat(taskDataBeanList)
            )
            if (taskDataCallback != null) {
                taskDataCallback.downloadProgress(-1, -1)
            }
            val countDownLatch1 = CountDownLatch(1)
            val enterDownloadMode = AtomicBoolean(false)
            val mediaManager: MediaManager = MediaManager.getInstance()
            if (mediaManager == null) {
                Log.e(TAG, " mediaManager==null 下载失败")
                return false
            }
            /*mediaManager.enable(object : CommonCallbacks.CompletionCallback {
                override fun onFailure(error: IDJIError) {
                    enterDownloadMode.set(false)
                    countDownLatch1.countDown()
                }

                override fun onSuccess() {
                    enterDownloadMode.set(true)
                    countDownLatch1.countDown()
                }
            })
            try {
                countDownLatch1.await(6, TimeUnit.SECONDS)
                if (!enterDownloadMode.get()) {
                    Log.e(TAG, "下载模式进入失败")
                    return false
                } else {
                    Thread.sleep(1000)
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.e(TAG, "下载模式进入等待中断")
                return false
            }
            try {
                Thread.sleep(2000)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                Log.e(TAG, "下载模式进入成功后等待中断")
                return false
            }*/

            AiriaMediaManager.setDownload(true)
            val mediaIndexInvolved: MutableList<Int> = ArrayList()
            var firstMediaFileIndex = 0;
            var lastMediaFileIndex = 0;
            for (taskDataBean in taskDataBeanList) {
                if (taskDataBean.getMediaIndexInDJI() > -1) {
                    if (firstMediaFileIndex == 0 || firstMediaFileIndex > taskDataBean.mediaIndexInDJI) {
                        firstMediaFileIndex = taskDataBean.mediaIndexInDJI
                    }
                    if (lastMediaFileIndex == 0 || lastMediaFileIndex < taskDataBean.mediaIndexInDJI) {
                        lastMediaFileIndex = taskDataBean.mediaIndexInDJI
                    }
                    mediaIndexInvolved.add(taskDataBean.getMediaIndexInDJI())
                }
            }
            val targetMediaFiles: MutableList<MediaFile> = ArrayList<MediaFile>()
            val folderPathListForEachPhoto: MutableList<String> = ArrayList()
            val newNameListForEachPhoto: MutableList<String> = ArrayList()
            val downloadTaskDataBeanList: MutableList<TaskDataBean?> = ArrayList<TaskDataBean?>()
            val fetchMediaListSucceed = AtomicBoolean(false)
            val pullMediaFileListFromCameraStartTime = System.currentTimeMillis();
            var refreshMediaFileListCountDown = CountDownLatch(2);
            mediaManager.addMediaFileListStateListener(object : MediaFileListStateListener {
                override fun onUpdate(mediaFileListState: MediaFileListState?) {
                    if (mediaFileListState == MediaFileListState.UP_TO_DATE) {
                        refreshMediaFileListCountDown.countDown();
                    }
                }
            })
            Log.i(
                TAG,
                " pullMediaFileListFromCamera start $firstMediaFileIndex $lastMediaFileIndex"
            )
            // 这里缩小下载区间为任务里的到尾照片index开始，从新往旧计数，总数为任务照片数+3，缩小范围将大幅减少拉取照片列表时间
            // 需要注意的是，sd卡里的mediaFileIndex并不是连续的，且无一致规律。
            // pullMediaFileListFromCamera接口指定的mediaFileIndex必须对应上照片 或者为-1
            mediaManager.pullMediaFileListFromCamera(
                PullMediaFileListParam.Builder().filter(MediaFileFilter.PHOTO).orderType(
                    FileListRequestTimeOrderType.NEW_FIRST
                ).mediaFileIndex(lastMediaFileIndex)
                    .count(lastMediaFileIndex - firstMediaFileIndex + 3).build(),
                object : CommonCallbacks.CompletionCallback {
                    override fun onFailure(error: IDJIError) {
                        Log.i(TAG, " pullMediaFileListFromCamera fail," + error.description())
                        fetchMediaListSucceed.set(false)
                        refreshMediaFileListCountDown.countDown();
                        refreshMediaFileListCountDown.countDown();

                    }

                    override fun onSuccess() {
                        Log.i(TAG, "  pullMediaFileListFromCamera succeed ")
                        fetchMediaListSucceed.set(true)
                        refreshMediaFileListCountDown.countDown();
                    }
                })
            try {
                if (!refreshMediaFileListCountDown.await(60, TimeUnit.SECONDS)) {
                    Log.i(TAG, "  pullMediaFileListFromCamera timeout ")
                    if (taskDataCallback != null) {
                        taskDataCallback.downloadProgress(0, -1)
                    }
                    Log.e(TAG, "refresh SDCardFileListSnapshot fail,下载失败")
                    AiriaMediaManager.setDownload(false)
                    return false
                } else {
                    if (!fetchMediaListSucceed.get()) {
                        if (taskDataCallback != null) {
                            taskDataCallback.downloadProgress(0, -1)
                        }
                        Log.e(TAG, "refresh SDCardFileListSnapshot fail,下载失败")
                        AiriaMediaManager.setDownload(false)
                        return false
                    }
                }
            } catch (e: Exception) {
                Thread.currentThread().interrupt()
                return false;
            }
            val pullMediaFileListFromCameraCostTime =
                System.currentTimeMillis() - pullMediaFileListFromCameraStartTime;
            Log.i(
                TAG,
                "pullMediaFileListFromCamera end .拉取列表耗时 ${pullMediaFileListFromCameraCostTime / 1000} 秒 ${pullMediaFileListFromCameraCostTime % 1000}毫秒"
            )
            // 由于从新到旧，所以反转一下
            val djiMedias: List<MediaFile> = mediaManager.mediaFileListData.data.asReversed();
            if (null != djiMedias) {
                if (!djiMedias.isEmpty()) {
                    Log.i(
                        TAG, "Total Media files:" + djiMedias.size + ",firstIndex=" +
                                djiMedias[0].fileIndex + ",lastIndex="
                                + djiMedias[djiMedias.size - 1].fileIndex
                    )
//              这里是因为返回的 mediaFile 列表是从新到旧，但航点顺序是先后顺序的，对应筛选的照片需要从旧到新排列
//                  sortFilesByName(djiMedias);
                    for (i in djiMedias.indices) {
                        //大疆V5飞机在SD卡生成的照片MediaFile命名格式有两种：
                        // 手动拍:     DJI_20221027143651_0005_T.JPG
                        // 航点任务拍照:DJI_20221220144702_0001_T_地线-直通塔.JPG
                        val media: MediaFile = djiMedias[i]
                        if (mediaIndexInvolved.contains(media.fileIndex)) {
                            val index = mediaIndexInvolved.indexOf(media.fileIndex)
                            val taskDataBean: TaskDataBean = taskDataBeanList[index]

                            //红外照片一般会在对应可见光照片前面一张,这里需要注意红外照片的下载和上传应该是在可见光照片处理之前完成。
                            if (taskDataBean.needThermal && i >= 1) {
                                var thermalMediaFile = djiMedias[i - 1];
                                if (!thermalMediaFile.fileName.contains("_T") && i >= 2) {
                                    thermalMediaFile = djiMedias[i - 2];
                                    Log.e(
                                        TAG,
                                        "放弃筛选的首选待选照片 ${thermalMediaFile.fileName}"
                                    )
                                }
                                if (thermalMediaFile.fileName.contains("_T")) {
                                    val targetMediaName = taskDataBean.mediaName.replace(
                                        ".JPG",
                                        ""
                                    ) + thermalMediaFile.fileName
                                        .substring(3, 25).replace("_", App.APPEND_STR) + ".JPG";
                                    Log.e(
                                        TAG,
                                        "选中第" + (targetMediaFiles.size + 1) + "张图片" + thermalMediaFile.getFileName()
                                                + ",大小" + thermalMediaFile.getFileSize() + ",目标名称 $targetMediaName"
                                    )
                                    targetMediaFiles.add(thermalMediaFile)
                                    folderPathListForEachPhoto.add(taskDataBean.getFolderPath())
                                    newNameListForEachPhoto.add(targetMediaName)
                                    val tmp = taskDataBean.getSimpleCopy("2");
                                    downloadTaskDataBeanList.add(tmp)
                                } else {
                                    Log.e(
                                        TAG, "放弃筛选的待选照片 ${thermalMediaFile.fileName}"
                                    )
                                }
                            }
                            if (taskDataBean.repeatedTimes > 0) {
                                //这里repeatTime是指一个点一个镜头重拍的次数，目前用于AI效果对比时会多拍1张。
                                // AI对比默认不需要红外照片，所以这里暂不予处理
                                var count: Int = taskDataBean.repeatedTimes
                                while (count > 0) {
                                    if (i - count < 0) {
                                        break
                                    }
                                    val tMedia: MediaFile = djiMedias[i - count]
                                    val targetMediaName = taskDataBean.mediaName.replace(
                                        ".JPG",
                                        ""
                                    ) + tMedia.fileName
                                        .substring(3, 25).replace("_", App.APPEND_STR) + ".JPG";
                                    Log.e(
                                        TAG,
                                        "选中第" + (targetMediaFiles.size + 1) + "张图片" + tMedia.getFileName()
                                                + ",大小" + tMedia.getFileSize() + ",目标名称" + targetMediaName
                                    )

                                    targetMediaFiles.add(tMedia)
                                    folderPathListForEachPhoto.add(taskDataBean.getFolderPath())
                                    newNameListForEachPhoto.add(targetMediaName)
                                    val tmp = taskDataBean.getSimpleCopy("1");
                                    downloadTaskDataBeanList.add(tmp)
                                    count--
                                }
                            }
                            Log.e(
                                TAG,
                                "选中第" + (targetMediaFiles.size + 1) + "张图片" + media.getFileName()
                                        + ",大小" + media.getFileSize() + ",目标名称" + taskDataBean.getMediaName()
                            )
                            targetMediaFiles.add(media)
                            folderPathListForEachPhoto.add(taskDataBean.getFolderPath())
                            newNameListForEachPhoto.add(
                                taskDataBean.mediaName.replace(
                                    ".JPG",
                                    ""
                                ) + media.fileName
                                    .substring(3, 25).replace("_", App.APPEND_STR) + ".JPG"
                            )
                            downloadTaskDataBeanList.add(taskDataBean)
                        }
                    }
                    Log.i(TAG, "筛选照片数" + targetMediaFiles.size)
                } else {
                    Log.i(TAG, "No Media in SD Card")
                }
            } else {
                Log.e(TAG, "null SDCardFileListSnapshot ")
            }
            if (targetMediaFiles.isEmpty()) {
                Log.e(TAG, "empty targetMediaFileList,下载失败")
                if (taskDataCallback != null) {
                    taskDataCallback.downloadProgress(0, 0)
                }
                AiriaMediaManager.setDownload(false)
                return true
            }
            val totalSize = targetMediaFiles.size
            if (taskDataCallback != null) {
                taskDataCallback.downloadProgress(0, totalSize)
            }
            var i = 0
            while (i < targetMediaFiles.size) {
                val mediaFile: MediaFile = targetMediaFiles[i]
                val folder = File(folderPathListForEachPhoto[i])
                FileUtil.createDir(folderPathListForEachPhoto[i])
                val mediaName = newNameListForEachPhoto[i]
                val dstFile = File(folderPathListForEachPhoto[i] + newNameListForEachPhoto[i])
                if (dstFile.exists() && dstFile.length() / 1000 == mediaFile.getFileSize() / 1000) {
                    Log.i(TAG, mediaName + "已存在，跳过")
                    downloadTaskDataBeanList[i]?.setDownloaded(true)
                    if (taskDataCallback != null) {
                        Log.i(TAG, mediaName + "已存在，开始上传");
                        taskDataCallback.onSingleFileDownloadWithTaskData(
                            mediaName, folder.getAbsolutePath(),
                            downloadTaskDataBeanList[i]
                        );
                        taskDataCallback.downloadProgress(i + 1, totalSize)
                    }
                    i++
                    continue
                }
                if (!folder.exists()) {
                    folder.mkdirs();
                }
                val countDownLatch3 = CountDownLatch(1)
                val download = AtomicBoolean(false)
                val startDownloadTime = AtomicLong(0)
                var bos: BufferedOutputStream =
                    BufferedOutputStream(FileOutputStream(folder.absolutePath + "/" + mediaName))
//                folder, mediaName,
                mediaFile.pullOriginalMediaFileFromCamera(0, object : MediaFileDownloadListener {
                    override fun onStart() {
                        Log.i(
                            TAG, java.lang.String.format(
                                Locale.CHINESE,
                                "开始下载%s，保存为%s，文件大小%.2fMB",
                                mediaFile.getFileName(), folder.toString() + File.separator + mediaName,
                                mediaFile.getFileSize() * 1.0 / (1024 * 1024)
                            )
                        )
                        startDownloadTime.set(System.currentTimeMillis())
                    }

                    override fun onRealtimeDataUpdate(data: ByteArray, position: Long) {
                        try {
                            bos.write(data, 0, data.size)
                            bos.flush()
                        } catch (e: IOException) {
                            LogUtils.e("MediaFile", "write error" + e.message)
                        }
                    }

                    override fun onProgress(total: Long, current: Long) {}

                    override fun onFinish() {
                        download.set(true)
                        Log.i(
                            TAG, java.lang.String.format(
                                Locale.CHINESE,
                                "完成下载%s，共花了%.1f秒",
                                mediaFile.getFileName(),
                                (System.currentTimeMillis() - startDownloadTime.get()) * 1.0 / 1000
                            )
                        )
                        countDownLatch3.countDown()
                    }

                    override fun onFailure(djiError: IDJIError) {
                        download.set(false)
                        Log.e(
                            TAG,
                            mediaFile.getFileName()
                                .toString() + "下载失败," + djiError.description()
                        )
                        countDownLatch3.countDown()
                    }
                })
                try {
                    countDownLatch3.await(120, TimeUnit.SECONDS)
                    if (!download.get()) {
                        Log.e(TAG, "download mediaFile fail")
                        if (isNotOkForDownload) {
                            AiriaMediaManager.setDownload(false)
                            return false
                        }
                        i--
                    } else {
                        downloadTaskDataBeanList[i]?.setDownloaded(true)
                        if (taskDataCallback != null) {
                            Log.i(TAG, mediaFile.getFileName() + "已下载完成，开始上传");
                            taskDataCallback.onSingleFileDownloadWithTaskData(
                                newNameListForEachPhoto.get(i), folder.getAbsolutePath(),
                                downloadTaskDataBeanList.get(i)
                            );
                            taskDataCallback.onSingleFileDownload(mediaName, folder.absolutePath);
                            taskDataCallback.downloadProgress(i + 1, totalSize)
                        }
                    }
                    Thread.sleep(3000)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    Log.e(TAG, "download mediaFile interrupt，下载失败")
                    mediaFile.stopPullOriginalMediaFileFromCamera(object :
                        CommonCallbacks.CompletionCallback {
                        override fun onFailure(error: IDJIError) {
                            Log.i(TAG, "中断下载照片失败," + error.description())
                        }

                        override fun onSuccess() {
                            Log.i(TAG, "中断下载照片成功")
                        }
                    })
                    AiriaMediaManager.setDownload(false)
                    return false
                }
                i++
            }
            AiriaMediaManager.setDownload(false)
            return true
        }

        var mediaFileListRefreshed: Boolean? = null
        var mediaFileListData = MutableLiveData<MediaFileListData>()
        var mediaFileListStateListener = MediaFileListStateListener {
            fun onUpdate(mediaFileListState: MediaFileListState) {
                mediaFileListState.let {
                    mediaFileListRefreshed?.let {
                        mediaFileListRefreshed =
                            (mediaFileListState == MediaFileListState.UP_TO_DATE)
                        if (mediaFileListRefreshed ?: false) {
                            mediaFileListData.value = MediaManager.getInstance().mediaFileListData
                            mediaFileListData.value?.let {
                                var djiMedias: List<MediaFile> = it.data;
                                if (!djiMedias.isEmpty()) {
                                    Log.i(
                                        TAG,
                                        "Total Media files size:" + djiMedias.size + ",firstIndex=" +
                                                djiMedias[0].fileIndex + ",lastIndex="
                                                + djiMedias[djiMedias.size - 1].fileIndex
                                    )
                                    for (i in djiMedias.size - 3 until djiMedias.size) {
                                        val mediaFile: MediaFile = djiMedias[i]
                                        val stringBuilder = StringBuilder()
                                        stringBuilder.append("拉到了新照片")
                                            .append(mediaFile.getFileName())
                                            .append(" ").append(mediaFile.date.toString())
                                        if (mediaFile.resolution != null) {
                                            stringBuilder.append("  resolution:")
                                                .append(mediaFile.resolution.name)
                                        }
                                        Log.i(TAG, stringBuilder.toString())
                                    }
                                } else {
                                    Log.i(TAG, "No Media in SD Card")
                                }
                            }
                        }
                    }
                }
            }
        }

        fun refreshMediaFilelist() {
            val mediaManager: MediaManager = MediaManager.getInstance()
            if (mediaManager == null) {
                Log.e(TAG, " mediaManager==null 下载失败")
                return
            }
            mediaFileListData.value = MediaManager.getInstance().mediaFileListData
            mediaManager.removeMediaFileListStateListener(mediaFileListStateListener)
            mediaManager.addMediaFileListStateListener(mediaFileListStateListener)
            mediaFileListRefreshed = null;
            mediaManager.pullMediaFileListFromCamera(PullMediaFileListParam.Builder().build(),
                object : CommonCallbacks.CompletionCallback {
                    override fun onFailure(error: IDJIError) {
                        Log.e(TAG, " 刷新媒体列表失败," + error.description())
                    }

                    override fun onSuccess() {
                        mediaFileListRefreshed = false;
                    }
                })
        }

        fun reset() {
            isCameranit.set(false)
        }

        fun resetGimbal() {
            val des = "云台重置"
            rotateGimbal(-90f, 0f, false);
        }

        @JvmStatic
        fun resetGimbalDown() {
            val routeGimbalGeneration=GimbalTaskPriority.generation()
            if(GimbalTaskPriority.isHeld())return

            if (abs(AiriaDroneStatus.getDroneStatus().gimbalPitch + 90) < 3) {
                return
            }
            val des = "云台重置"
            val rotation = GimbalAngleRotation()
            rotation.mode = GimbalAngleRotationMode.ABSOLUTE_ANGLE
            rotation.duration = 0.1
            rotation.pitch = -90.0
            rotation.rollIgnored = true
            rotation.yawIgnored = true
            if(GimbalTaskPriority.isHeld() || GimbalTaskPriority.generation()!=routeGimbalGeneration){isRotatingGimbal.set(false);return}
            GimbalKeyKeyRotateByAngle?.set(rotation, {
                Log.d(TAG, "收到回复->" + des + "执行成功")
            }) {
                Log.e(TAG, "收到回复->" + des + "执行失败" + it.errorCode())
            }
        }

        fun setMeterCenter(): Boolean {
            val countDownLatch = CountDownLatch(1)
            val setMeteringModeSucceed = AtomicBoolean(false)
            KeyTools.createCameraKey(
                CameraKey.KeyCameraMeteringMode,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).set(CameraMeteringMode.CENTER, {
                Log.i(TAG, "AE_XXX 设置为中央测光")
                AiriaDroneStatus.copyMeteringMode(CameraMeteringMode.CENTER)
                setMeteringModeSucceed.set(true)
                countDownLatch.countDown()
            }) {
                setMeteringModeSucceed.set(false)
                ToastUtils.setResultToToast("设置中央测光失败，" + it.errorCode())
                countDownLatch.countDown()
            }
            try {
                countDownLatch.await(3, TimeUnit.SECONDS)
                if (setMeteringModeSucceed.get()) {
                    try {
                        Thread.sleep(2500)
                    } catch (e: InterruptedException) {
                        e.printStackTrace()
                        return false
                    }
                }
            } catch (e: InterruptedException) {
                e.printStackTrace()
                return false
            }
            return true
        }

        @Throws(InterruptedException::class)
        @JvmStatic
        fun focusTargetSync(x: Double, y: Double): String? {
            var result: String? = "超时"
            Log.i(TAG, "focusTargetSync x:$x y:$y")
            try {
                var count = 3
                while (count-- > 0) {
                    val completableFuture = CompletableFuture<String?>()
                    CameraKey.KeyCameraFocusTarget.create().set(DoublePoint2D(x, y), onSuccess = {
                        Log.i(TAG, " focusTargetSync 对焦执行成功")
                        completableFuture.complete(null)
                    }, onFailure = {
                        Log.e(TAG, " focusTargetSync 对焦执行失败，" + it.errorCode())
                        completableFuture.complete("对焦执行失败,$it")
                    })
                    result = completableFuture.get(3, TimeUnit.SECONDS)
                    if (result == null) {
                        break
                    } else {
                        Thread.sleep(1500)
                    }

                }
                if (result == null) {
                    var count = 100
                    var focusStatus = CameraFocusState.UNKNOWN
                    do {
                        if (AiriaDroneStatus.getDroneStatus().focusStatus == CameraFocusState.SUCCESSFUL) {
                            focusStatus = CameraFocusState.SUCCESSFUL
                        }
                        if (focusStatus == CameraFocusState.SUCCESSFUL && AiriaDroneStatus.getDroneStatus().focusStatus == CameraFocusState.IDLE) {
                            Log.i(TAG, "focusTargetSync SUCCESSFUL")
                            Thread.sleep(50)
                            break
                        }
                        Thread.sleep(20)
                    } while (count-- > 0)
                }
            } catch (e: Exception) {
                throw InterruptedException("对焦执行失败")
            }
            return result
        }


        @Throws(InterruptedException::class)
        @JvmStatic
        fun shootPhotoSyncBetter(): String? {
            var result: String? = "超时"
            try {
                var count = 3
                while (count-- > 0) {
                    val completableFuture = CompletableFuture<String?>()
                    CameraKeyKeyStartShootPhotoLENS_ZOOM.action(onSuccess = {
                        Log.i(TAG, " shootPhotoSyncBetter 拍照执行成功")
                        completableFuture.complete(null)
                    }, onFailure = {
                        Log.e(TAG, " shootPhotoSyncBetter 拍照执行失败，" + it.errorCode())
                        completableFuture.complete("拍照执行失败,$it")
                    })
                    result = completableFuture.get(3, TimeUnit.SECONDS)
                    if (result == null) {
                        break
                    } else {
                        Thread.sleep(1500)
                    }

                }
                if (result == null) {
                    var count = 100
                    do {
                        Thread.sleep(20)
                        if (!AiriaDroneStatus.getDroneStatus().isShootingSinglePhoto) {
                            Log.i(TAG, "shootPhotoSyncBetter isShootingSinglePhoto false")
                            Thread.sleep(100)
                            break
                        }
                    } while (count-- > 0)
                }
            } catch (e: Exception) {
                throw InterruptedException("拍照执行失败")
            }
            return result
        }

        @JvmStatic
        fun themalZoomTogether(tv: TextView) {
            var on = false
            if ("开启 联动 变焦".equals(tv.text)) {
                on = true
            }
            CameraKeyKeyLinkZoomEnabled.set(on, onSuccess = {
                Log.i(TAG, "set LinkZoomEnabled $on succeed")
                tv.post { tv.text = if (on) "关闭 联动 变焦" else "开启 联动 变焦" }
            }, onFailure = { idjiError ->
                Log.i(TAG, "set LinkZoomEnabled $on fail , $idjiError")
                CameraKeyKeyLinkZoomEnabled.get(onSuccess = {
                    it?.let {
                        tv.post { tv.text = if (it) "关闭 联动 变焦" else "开启 联动 变焦" }
                    }
                }, onFailure = {
                    Log.i(TAG, "get LinkZoomEnabled fail , $idjiError")
                })
            })
        }

        //设置照片分辨率
//        SIZE_DEFAULT	默认类型，对应Pilot上的4K。
//        SIZE_LARGE	大照片类型，对于Pilot上的8K。
        @JvmStatic
        fun setPhotoSize(
            cameraIndex: ComponentIndexType,
            lensType: CameraLensType,
            photoSize: PhotoSize
        ) {
            //createCameraKey 调用会，导致7倍变焦拍照卡屏
//            KeyTools.createCameraKey(
//                CameraKey.KeyPhotoSize, cameraIndex, lensType
            KeyTools.createKey(
                CameraKey.KeyPhotoSize, 0, cameraIndex.value(), lensType.value(), 0
            ).set(photoSize,
                onSuccess = {
                    Log.i(
                        TAG,
                        "set setPhotoResolution to $photoSize succeed"
                    )
                }, onFailure = {

                    Log.i(
                        TAG,
                        "set setPhotoResolution to $photoSize fail ," + it.errorCode()
                    )
                })
        }

        //设置照片分辨率
//        SIZE_DEFAULT	默认类型，对应Pilot上的4K。
//        SIZE_LARGE	大照片类型，对于Pilot上的8K。
        @JvmStatic
        fun setPhotoSizeSync(
            cameraIndex: ComponentIndexType,
            lensType: CameraLensType,
            photoSize: PhotoSize
        ) {
            var count = 3;
            var result: String? = "超时"
            while (count-- > 0) {
                try {
                    val completableFuture = CompletableFuture<String?>()
                    //createCameraKey 调用会，导致7倍变焦拍照卡屏
//            KeyTools.createCameraKey(
//                CameraKey.KeyPhotoSize, cameraIndex, lensType
                    KeyTools.createKey(
                        CameraKey.KeyPhotoSize, 0, cameraIndex.value(), lensType.value(), 0
                    ).set(photoSize,
                        onSuccess = {
                            Log.i(
                                TAG,
                                "set setPhotoResolution to $photoSize succeed"
                            )
                            completableFuture.complete(null)
                        }, onFailure = {

                            Log.i(
                                TAG,
                                "set setPhotoResolution to $photoSize fail ," + it.errorCode()
                            )
                            completableFuture.complete(it.toString())
                        })

                    result = completableFuture.get(3, TimeUnit.SECONDS);
                    if (result == null) {
                        break;
                    } else {
                        Thread.sleep(1500)
                    }
                } catch (e: InterruptedException) {
                    Log.printErrStackTrace(TAG, e, "setPhotoResolutionSync interrupt")
                    Thread.currentThread().interrupt()
                } catch (e: Exception) {
                    Log.printErrStackTrace(TAG, e, "setPhotoResolutionSync")
                    break
                }
            }

        }

        //初始化AI导航需要的相机参数
        fun initAICameraParam() {
            //经测试8k分辨率，变焦7倍以上拍照卡死，msdk5.8.0偶现，msdk5.9.2,msdk5.10.0必现
            //设置照片分辨率8k
            //8k拍照模式， 塔上设备和塔号牌变焦图传会卡顿，暂不启用 by dml20241115
            setPhotoSizeSync(
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_WIDE,
                PhotoSize.SIZE_DEFAULT
            )
            setCameraVideoStreamSourceSync(CameraVideoStreamSourceType.WIDE_CAMERA)
        }

        //自动调光参数设置
        fun setAutoDiming() {
            //必须当前镜头下设置才生效， 非当前镜头参数设置不成功
            //设置曝光模式自动
            setExposureMode(
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT,
                CameraExposureMode.PROGRAM
            )
            //设置测光模式为AVERAGE
            setMeteringMode(
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT,
                CameraMeteringMode.AVERAGE
            )

        }

        //是否支持激光测距
        fun supportLaser(): Boolean {
            when (getCameraType()) {
                CameraType.M4E -> return true
                CameraType.M4T -> return true
                CameraType.M30 -> return true
                CameraType.M30T -> return true
                CameraType.ZENMUSE_H20 -> return true
                CameraType.ZENMUSE_H20T -> return true
                CameraType.ZENMUSE_XTS -> return true
                CameraType.ZENMUSE_H30 -> return true
                CameraType.ZENMUSE_H30T -> return true
                else -> return false
            }
        }



        //重置相机参数，注意重置完成后会处于广角状态
        @JvmStatic
        fun resetCameraSync() {
            Log.i(TAG_2, " try to reset camera setting ")
            val completableFuture = CompletableFuture<String?>()
            KeyTools.createCameraKey(
                CameraKey.KeyResetCameraSetting,
                ComponentIndexType.LEFT_OR_MAIN,
                CameraLensType.CAMERA_LENS_DEFAULT
            ).action(
                onSuccess =
                {
                    Log.i(TAG_2, " reset camera setting succeed")
                    completableFuture.complete(null)
                }, onFailure =
                {
                    Log.i(TAG_2, " reset camera setting fail : $it")
                    completableFuture.complete(it.toString())
                })

            try {
                completableFuture.get(5, TimeUnit.SECONDS)
            } catch (e: Exception) {
                Log.i(TAG_2, " reset camera setting fail : $e")
            }
        }

        fun hybridZoomLength2Ratio(hybirdZoomFocalLength: Int): Double {
            return hybirdZoomFocalLength.toDouble() / 240;
        }

        fun hybridZoomRatio2Length(hybirdZoomRatio: Double): Int {
            return (hybirdZoomRatio * 240).toInt()
        }

    }


}
