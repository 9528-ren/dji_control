package com.airia.drone.payload.core

import android.text.TextUtils
import com.airia.drone.payload.core.PlReader.PlFileDownloadCallback
import com.airia.drone.payload.core.PlReader.PointCloudCallback
import com.airia.drone.payload.core.PlReader.TowerInfoCallback
import com.airia.drone.payload.core.PlReader.LineInfoCallback
import com.airia.drone.payload.data.AiriaCMDType
import com.airia.drone.payload.data.PlError
import com.airia.drone.payload.util.PlUtil
import com.tencent.mars.xlog.Log
import java.util.concurrent.CompletableFuture

import cn.maicro.type.MaicroVoice;
import com.fczw.aipatrol.util.AudioPlayer;

import com.airia.drone.application.App
import com.fczw.aipatrol.util.SharedPreferencesUtil
import com.fczw.aipatrol.util.ToastUtils

class PlManager {
    private var mInitialed = false

    private val mPlRwController: PlRwControlInterface
    private val mPlHeartbeatController: PlHeartbeatController

    init {
        if (SharedPreferencesUtil.getPayloadProtocalMop()) {
            mPlRwController = MopRwController()
        } else {
            mPlRwController = PayloadRwController()
        }
        mPlHeartbeatController = PlHeartbeatController()
    }

    private constructor()

    companion object {
        val TAG = "PlManager"

        @JvmField
        val CODE_SUC = 0
        @JvmField
        val CODE_REQ_FAIL = 1
        @JvmField
        val CODE_REQ_TIMEOUT = 2
        @JvmField
        val CODE_REQ_INTERRUPT = 3

        private val REQ_FAIL_DEF = "req_fail_def";
        private val REQ_FAIL_INTERRUPT = "req_fail_interrupt";

        @JvmField
        val BAG_HEAD_LENGTH = 27

        private val sInstance = PlManager()

        @JvmStatic
        fun getInstance() = sInstance

        @JvmStatic
        fun mapError(respContent: String?): Int {
            if (respContent == null) {
                return CODE_REQ_TIMEOUT
            }
            if (REQ_FAIL_DEF.equals(respContent)) {
                return CODE_REQ_FAIL
            }
            if (REQ_FAIL_INTERRUPT.equals(respContent)) {
                return CODE_REQ_INTERRUPT
            }
            return CODE_SUC
        }
    }

    fun getHeartbeatController() = mPlHeartbeatController

    fun init() {
        if (!mInitialed) {
            mInitialed = true

            mPlRwController.init()
            mPlHeartbeatController.init()
            PlReader.registerPointCloudCallback(mInternalPointCloudCallback, true)
            Log.i(TAG, "pl init, suc")
        } else {
            Log.i(TAG, "pl init, invoke ignore, already init")
        }
    }

    private val mInternalPointCloudCallback = object : PointCloudCallback{
        override fun onGetPointCloudSegment(xyz: DynamicFloatArray?, rgb: DynamicFloatArray?) {}

        override fun onReceiveData(code: Int, content: String?) {
            mPlRwController.notifyResp(code, content)
        }
    }

    fun release() {
        Log.i(TAG, "pl release")
        mPlHeartbeatController.release()
        mPlRwController.release()
        
        PlReader.registerPointCloudCallback(mInternalPointCloudCallback, false)

        mInitialed = false
    }

    fun connected() = mPlRwController.connected()

    fun connect() {
        mPlRwController.connect()
    }

    fun disconnect() {
        mPlRwController.disconnect()
    }

    // todo 增加连接检测
    // todo 增加取消
    /**
     * 发送同步命令，并等待响应
     * @return 是否得到响应（false: 超时）
     */
    fun sendSync(doctypeMain: ByteArray, bagcontent: ByteArray? = null, /*等待期间用户仍能进行周期性任务*/waitCallback: PlManager.SyncCmdWaitCallback? = null, timeout: Long = 15_000L): String? {
        val docTypeMainInt = PlUtil.binaryBytesToInt(PlUtil.reverseByteArray(doctypeMain))
        val needSync = AiriaCMDType.syncCmd(docTypeMainInt)
        if (needSync) {
            Log.i(TAG, "[%s]send sync, start", docTypeMainInt)
        }

        val startTime = System.currentTimeMillis()
        val resFuture = CompletableFuture<String>()
        send(doctypeMain, bagcontent, object : ((PlError) -> Unit) {
            override fun invoke(error: PlError) {
                if (error != PlError.SUC) {
                    resFuture.complete(REQ_FAIL_DEF)
                }
            }
        }, object : ((String?) -> Unit) {
            override fun invoke(content: String?) {
                resFuture.complete(content)
            }
        })
        if (needSync) {
            var respContent: String? = null
            val endTime = startTime + timeout
            while (System.currentTimeMillis() < endTime) {
                // todo 待优化
                respContent = resFuture.getNow(null)
                if (respContent != null) {
                    if (REQ_FAIL_DEF.equals(respContent)) {
                        Log.i(TAG, "[%s]send sync, end: req fail", docTypeMainInt)
                    } else {
                        Log.i(TAG, "[%s]send sync, end: suc, cost: %s", docTypeMainInt, (System.currentTimeMillis() - startTime))
                    }
                    break
                } else {
                    try {
                        Thread.sleep(50)
                        //Log.i(TAG, "[%s]send sync, wait", docTypeMainInt)
                        waitCallback?.onWait()
                    } catch (e: Exception) {
                        // 先看看响应是否已经回来了(数据可能已发送成功)
                        respContent = resFuture.getNow(null)
                        if (respContent != null) {
                            // 响应已到，正常处理，不要因为中断而丢弃有效响应
                            if (REQ_FAIL_DEF.equals(respContent)) {
                                Log.i(TAG, "[%s]send sync, end: req fail", docTypeMainInt)
                            } else {
                                Log.i(TAG, "[%s]send sync, end: suc, cost: %s", docTypeMainInt, (System.currentTimeMillis() - startTime))
                            }
                            break
                        } else {
                            Log.i(TAG, "[%s]send sync, wait error: %s", docTypeMainInt, e?.localizedMessage)
                            return REQ_FAIL_INTERRUPT
                        }
                    }
                }
            }
            if (respContent == null) {
                Log.i(TAG, "[%s]send sync, end: timeout", docTypeMainInt)
            }
            return respContent
        }
        return null
    }

    fun sendRaw(raw: ByteArray,
             reqCallback: ((PlError) -> Unit)? = null,
             respCallback: ((String?) -> Unit)? = null) {
        mPlRwController.writeRaw(raw, reqCallback, respCallback)
    }

    fun send(doctypeMain: ByteArray, bagcontent: ByteArray? = null,
             reqCallback: ((PlError) -> Unit)? = null,
             respCallback: ((String?) -> Unit)? = null) {
        mPlRwController.write(doctypeMain, bagcontent, reqCallback, respCallback)
    }

    fun registerConnectionCallbackSticky(callback: PlManager.PlConnectionCallback, register: Boolean) {
        mPlRwController.registerConnectionCallbackSticky(callback, register)
    }

    fun registerPointCloudCallback(callback: PointCloudCallback, register: Boolean) {
        PlReader.registerPointCloudCallback(callback, register)
    }

    fun registerTowerInfoCallback(callback: TowerInfoCallback, register: Boolean) {
        PlReader.registerTowerInfoCallback(callback, register)
    }

    fun registerLineInfoCallback(callback: LineInfoCallback, register: Boolean) {
        PlReader.registerLineInfoCallback(callback, register)
    }

    fun registerFileDownloadCallback(callback: PlFileDownloadCallback, register: Boolean) {
        PlReader.registerFileDownloadCallback(callback, register)
    }

    fun ready(checkRtk: Boolean): Boolean {
        if (!connected()) {
            ToastUtils.setResultToToast("盒子未连接")
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), MaicroVoice.pl_invalid);
            return false
        }
        if (checkRtk && !mPlRwController.rtkConnected()) {
            ToastUtils.setResultToToast("盒子RTK未连接")
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), MaicroVoice.pl_rtk_invalid);
            return false
        }
        return true
    }

    interface PlConnectionCallback {
        fun onConnectChanged(connected: Boolean, error: String?)
    }

    interface SyncCmdWaitCallback {
        fun onWait()
    }
}