//package com.maicro.autopilot.stage.Manual
//
//import android.app.Activity
//import android.content.Context
//import android.text.TextUtils
//import cn.maicro.type.MaicroVoice
//import cn.maicro.util.Result
//import com.airia.drone.callback.CameraCallback
//import com.airia.drone.callback.DroneActionCallback
//import com.airia.drone.core.AiriaCamera
//import com.airia.drone.core.AiriaCamera.Companion.shootPhotoSyncBetter
//import com.airia.drone.core.AiriaDroneController
//import com.airia.drone.core.AiriaDroneController.isInSimulation
//import com.airia.drone.core.AiriaFlightController
//import com.airia.drone.core.AiriaFlightController.hover
//import com.airia.drone.core.AiriaFlightController.startSpeedController
//import com.airia.drone.data.AiriaDroneStatus
//import com.fczw.aipatrol.autopilot.AiProvider
//import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler
//import com.fczw.aipatrol.autopilot.peiwang.stage.FlyStage
//import com.fczw.aipatrol.data.PointSimpleData
//import com.fczw.aipatrol.util.AiriaThreadPoolManager
//import com.fczw.aipatrol.util.AudioPlayer
//import com.fczw.aipatrol.util.ToastUtils
//import com.tencent.mars.xlog.Log
//import java.util.concurrent.atomic.AtomicBoolean
//
///**
// * @ClassName ManualPointCollection
// * @Description 手动补拍塔号牌阶段：C2添加安全点，拍照添加拍照点
// * @Date 2024/07/19 13:57
// */
//class ManualShotTowerNoStage(
//    private val context: Context
//) : FlyStage {
//    private val TAG = "ManualShotTowerNoStage"
//    private var pointSimpleDataList: MutableList<PointSimpleData> = ArrayList();
//    private var isFinish = AtomicBoolean(false)
//
//    private var overTowerNoConfirmDialog: OverTowerNoConfirmDialog? = null
//
//    @Throws(Exception::class)
//    override fun enter() {
//        isFinish.set(false)
//        AiProvider.isSpeedControlWorked=false
//        Log.i(TAG, "进入手动补拍塔号牌阶段" + Thread.currentThread().id)
//        Thread.sleep(300) //多等一会，isSpeedControlWorke状态不同步
//        AiriaFlightController.disableVirtualStick()
//
//        addC2Listener()
//        addCameraListener()
//
//        ToastUtils.setResultToToast("可以开始手动补点了！")
//    }
//
//    @Throws(Exception::class)
//    override fun update(
//        results: MutableList<Result?>,
//        width: Int,
//        height: Int,
//        detectCostTime: Long
//    ) {
//        if (isFinish.get()) {
//            done()
//        }
//    }
//
//    override fun needDrawAIResult(): Boolean {
//        return false
//    }
//
//    override fun getTargetName(): List<String> {
//        return ArrayList<String>()
//    }
//
//    @Throws(Exception::class)
//    override fun done() {
//        removeListener()
//        //重新获取虚拟遥控控制权
//        val r = startSpeedController()
//        AiProvider.isSpeedControlWorked=true
//        Log.i(TAG, "startSpeedController=$r")
//        if ("成功" != r) {
//            throw InterruptedException("启动速度控制失败，$r")
//        }
//
//        Log.i(TAG, "退出手动补拍塔号牌阶段")
//
//    }
//
//    fun removeListener() {
//        removeC2Listener()
//        removeCameraListener()
//    }
//
//    private fun addC2Listener() {
//        AiriaDroneController.setDroneActionCallback(5, object : DroneActionCallback {
//            override fun motorStart() {
//                //ignore
//            }
//
//            override fun motorOff() {
//                //ignore
//            }
//
//            override fun onCB2Down() {
//                val pointSimpleData: PointSimpleData? = currentPointSimpleData
//                if (pointSimpleData != null) {
//                    pointSimpleData.devicePartName = "安全点"
//                    pointSimpleData.shoot = false
//                    pointSimpleData.cameraSource = ""
//                    pointSimpleData.focalLength = 0
//                    pointSimpleDataList!!.add(pointSimpleData)
//                    if (!isInSimulation()) {
//                        pointSimpleData.alt = AiriaDroneStatus.getDroneStatus().absolutAlt
//                        ToastUtils.setResultToToast("记录了海拔高度:" + pointSimpleData.alt)
//                    } else {
//                        pointSimpleData.alt = AiriaDroneStatus.getDroneStatus().relativeAlt
//                        ToastUtils.setResultToToast("记录了起飞高度:" + pointSimpleData.alt)
//                    }
//                }
//            }
//        })
//    }
//
//    private fun addCameraListener() {
//        AiriaCamera.setCameraShootCallback(5, object : CameraCallback {
//            override fun shooting() {
//
//            }
//
//            override fun onNewPhoto(
//                mediaIndex: Int,
//                fileSize: Long,
//                timeCreated: String,
//                imageType: Int,
//                dirNo: Int,
//                fileNo: Int
//            ) {
//                //Todo 需要跟飞行照片绑定
//                Log.i(TAG, "onCB3Down:" + Thread.currentThread().id)
//                AiriaThreadPoolManager.execute(Runnable {
//                    hover()
//                    recordPhotoPoint()
//                    showNoticeDialog()
//                })
//
//            }
//
//            override fun onNewThermalPhoto(
//                mediaIndex: Int,
//                fileSize: Long,
//                timeCreated: String,
//                imageType: Int,
//                dirNo: Int,
//                fileNo: Int
//            ) {
//            }
//        })
//    }
//
//    private fun removeCameraListener() {
//        AiriaCamera.setCameraShootCallback(5,null)
//    }
//
//    private fun showNoticeDialog() {
//        val activity = context as Activity
//        activity.runOnUiThread {
//            if (overTowerNoConfirmDialog != null && overTowerNoConfirmDialog!!.isShowing()) {
//                overTowerNoConfirmDialog!!.dismiss()
//            }
//            val displayMetrics = context.getResources().displayMetrics
//            val sScreenWidth = displayMetrics.widthPixels
//            val sScreenHeight = displayMetrics.heightPixels
//            overTowerNoConfirmDialog = OverTowerNoConfirmDialog(
//                context,
//                (sScreenWidth * 0.7f).toInt(),
//                (sScreenHeight * 0.34f).toInt(),
//                object : OverTowerNoConfirmDialog.OnDialogButtonClickCallback {
//                    override fun onConfirmClick() {
//                        Log.i(TAG, "OverTowerNoConfirmDialog onConfirmClick")
//                        isFinish.set(true)
//                    }
//
//                    override fun onNegativeClick() {
//                        Log.i(TAG, "OverTowerNoConfirmDialog onNegativeClick")
//                    }
//                })
//            overTowerNoConfirmDialog!!.show()
//        }
//
//    }
//
//    private fun recordPhotoPoint() {
//        val devicePartName = "塔号牌"
//        //确认后记录航点
//        savePhotoPoint(devicePartName)
//        //执行拍照
//        PeiWangNavHandler.getInstance().onBeforeShoot(devicePartName)
//        var result: String? = null
//        try {
//            result = shootPhotoSyncBetter()
//            if (result != null) {
//                PeiWangNavHandler.getInstance().callForAlert(
//                    MaicroVoice.ai_shoot_fail,
//                    MaicroVoice.ai_shoot_fail.description
//                )
//                return
//            }
//        } catch (e: InterruptedException) {
//            Log.printErrStackTrace(TAG, e, "recordPhotoPoint")
//        }
//    }
//
//    private fun savePhotoPoint(devicePartName: String?) {
//        val pointSimpleData = currentPointSimpleData
//        if (pointSimpleData != null) {
//            if (!isInSimulation()) {
//                pointSimpleData.alt = AiriaDroneStatus.getDroneStatus().absolutAlt
//                ToastUtils.setResultToToast("记录了海拔高度:" + pointSimpleData.alt)
//            } else {
//                pointSimpleData.alt = AiriaDroneStatus.getDroneStatus().relativeAlt
//                ToastUtils.setResultToToast("记录了起飞高度:" + pointSimpleData.alt)
//            }
//            pointSimpleData.shoot = true
//            if (!TextUtils.isEmpty(devicePartName)) {
//                pointSimpleData.devicePartName = devicePartName
//            }
//
//            pointSimpleDataList.add(pointSimpleData)
//        }
//    }
//
//    private val currentPointSimpleData: PointSimpleData?
//        get() {
//            val airiaDroneStatus = AiriaDroneStatus.getCopyDroneStatus()
//            if (!airiaDroneStatus.onFlying) {
//                AudioPlayer.playMaicroVoice(context, MaicroVoice.no_record_on_ground, false)
//                return null
//            }
//            val pointSimpleData = PointSimpleData()
//            pointSimpleData.lat = airiaDroneStatus.latitude
//            pointSimpleData.lon = airiaDroneStatus.longitude
//            if (airiaDroneStatus.absolutAlt != null) {
//                pointSimpleData.alt = airiaDroneStatus.absolutAlt
//            } else {
//                pointSimpleData.alt = airiaDroneStatus.relativeAlt
//            }
//            pointSimpleData.gimbalPitch = airiaDroneStatus.gimbalPitch
//            var tmpAngle = airiaDroneStatus.aircraftYaw + airiaDroneStatus.gimbalYawRelative
//            if (tmpAngle > 180) {
//                tmpAngle = tmpAngle - 360
//            } else if (tmpAngle < -180) {
//                tmpAngle = tmpAngle + 360
//            }
//            pointSimpleData.head = tmpAngle
//            pointSimpleData.mediaName = ""
//            pointSimpleData.focalLength = AiriaCamera.getFocalLength()
//            pointSimpleData.cameraSource = airiaDroneStatus.cameraVideoStreamSourceType.name
//            return pointSimpleData
//        }
//
//
//    private fun removeC2Listener() {
//        AiriaDroneController.setDroneActionCallback(5, null)
//    }
//
//    fun setDone() {
//        isFinish.set(true)
//    }
//
//    override fun isDone(): Boolean {
//        return isFinish.get()
//    }
//
//    override fun onExit() {}
//    override fun backVisionFlyTower(): Boolean {
//        return false
//    }
//
//    fun getAllPoints(): List<PointSimpleData> {
//        return pointSimpleDataList
//
//    }
//}
