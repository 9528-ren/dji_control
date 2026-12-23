package com.airia.drone.payload.core

import android.os.Looper
import android.text.TextUtils
import cn.maicro.type.MaicroVoice
import com.airia.drone.application.App
import com.airia.drone.payload.data.AiriaCMDType
import com.airia.drone.payload.data.PlRespDeviceInfo
import com.airia.drone.payload.util.PlUtil
import com.alibaba.fastjson.JSON
import com.fczw.aipatrol.util.AiriaThreadPoolManager
import com.fczw.aipatrol.util.AudioPlayer
import com.fczw.aipatrol.util.ToastUtils
import com.tencent.mars.xlog.Log
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean

class PlHeartbeatController {
    companion object {
        private const val TAG = "PlHeartbeatController"
        private const val HEARTBEAT_INTERVAL = 15_000L
    }

    private val mStarted = AtomicBoolean(false)
    private val mStatusLock: Byte = 0x01
    private val mPlCodeStatusCallbackSet: CopyOnWriteArraySet<PlCodeStatusCallback> = CopyOnWriteArraySet()
    @Volatile
    private var mFutureTask: Future<*>? = null

    private val mPlRespDeviceInfo = PlRespDeviceInfo()
    private var mPlCodeOk = false
    private var mAlgorithmOk = false
    private var mVersionConsistent = false

    fun init() {
        PlManager.getInstance().registerConnectionCallbackSticky(mConnectionCallback, true)
    }

    fun release() {
        PlManager.getInstance().registerConnectionCallbackSticky(mConnectionCallback, false)
        stop()
    }

    private fun start() {
        synchronized(mStatusLock) {
            if (mStarted.compareAndSet(false, true)) {
                Log.i(TAG, "pl heartbeat start")
                mFutureTask = AiriaThreadPoolManager.submit {
                    outer@ while (mStarted.get() && !Thread.currentThread().isInterrupted) {
                        fetchPlInfoSync()

                        val sleepUntil = System.currentTimeMillis() + HEARTBEAT_INTERVAL
                        while (System.currentTimeMillis() < sleepUntil) {
                            if (!mStarted.get() || Thread.currentThread().isInterrupted) {
                                break@outer
                            }
                            try {
                                Thread.sleep(100)
                            } catch (e: InterruptedException) {
                                Log.i(TAG, "pl heartbeat wait interrupted")

                                e.printStackTrace()
                                checkAndSet(false, false, false)
                                mPlRespDeviceInfo.update(null)
                                notifyPlCodeStatusChanged()
                                break@outer
                            }
                        }
                    }
                    Log.i(TAG, "pl heartbeat end")
                }
            }
        }
    }

    private fun stop() {
        synchronized(mStatusLock) {
            Log.i(TAG, "pl heartbeat stop")

            val oldTask = mFutureTask
            mFutureTask = null
            mStarted.set(false)

            // 取消旧任务
            oldTask?.cancel(true)

            if (oldTask != null && !oldTask.isDone) {
                Log.w(TAG, "任务还未结束，当前任务状态是否为已完成：%s", oldTask.isDone)
            }
        }
    }

    private val mConnectionCallback = object : PlManager.PlConnectionCallback {
        override fun onConnectChanged(connected: Boolean, error: String?) {
            Log.i(TAG, "[${Thread.currentThread().id}]onConnectChanged: connected=$connected, error=$error")
            if (connected) {
                start()
            } else {
                stop()
            }
        }
    }

    private fun fetchPlInfoSync() {
        // 如果：
        // 1. 接口超时：盒子未启动；
        // 2. 接口响应，但算法版本为空，算法未启动；
        // 3. 接口响应，但版本不一致；
        if (Thread.currentThread().isInterrupted) {
            Log.i(TAG, "fetchPlInfoSync: thread interrupted, return")
            return
        }
        Log.i(TAG, "fetchPlInfoSync: start")
        val crtTimeS = System.currentTimeMillis().toString()
        var res = PlManager.getInstance().sendSync(AiriaCMDType.CMD_30.CMDType, crtTimeS.toByteArray(StandardCharsets.UTF_8), /* object : PlManager.SyncCmdWaitCallback {
            override fun onWait() {
                if (!mStarted.get()) {
                    Log.i(TAG, "fetchPlInfoSync: call interrupt")
                    Thread.currentThread().interrupt()
                }
            }
        } */null, 10_000L)
        Log.i(TAG, "fetchPlInfoSync: end: %s", res)


        // 盒子（机载）状态：
        // 绿色：接口请求成功；
        // 橙色：接口成功后，出现一次不成功；
        // 红色：一开始就不成功，或者接口成功后，大于一次不成功；
        // 算法状态：
        // 绿色：接口请求成功，且版本字段不为空；
        // 橙色：接口请求成功后，出现一次版本字段为空；
        // 红色：其他情况（接口请求失败、接口请求成功，大于一次版本字段为空）；
        val plCodeOk = PlManager.mapError(res) == PlManager.CODE_SUC
        var plDeviceInfoGot = false
        var algorithmOk = false
        var versionConsistent = false
        if (plCodeOk) {
            try {
                val plRespDeviceInfo = JSON.parseObject(res, PlRespDeviceInfo::class.java)
                algorithmOk = !TextUtils.isEmpty(plRespDeviceInfo?.algorithm)
                versionConsistent = PlUtil.checkVersionConsistency(plRespDeviceInfo?.version, plRespDeviceInfo?.algorithm)
                mPlRespDeviceInfo.update(plRespDeviceInfo)

                plDeviceInfoGot = true
            } catch (e: Exception) {
                Log.e(TAG, "fetchPlInfoSync: parse resp error: %s", e.message)
            }
        }
        if (!plDeviceInfoGot) {
            mPlRespDeviceInfo.update(null)
        }

        checkAndSet(plCodeOk, algorithmOk, versionConsistent)

        notifyPlCodeStatusChanged()
    }

    // 检查并且赋值
    private fun checkAndSet(plCodeOk: Boolean, algorithmOk: Boolean, versionConsistent: Boolean) {
        var showPlToast = false
        var showAlgorithmToast = false
        if (plCodeOk != mPlCodeOk) {
            mPlCodeOk = plCodeOk
            if (!plCodeOk) {
                showPlToast = true
            }
        }
        if (algorithmOk != mAlgorithmOk) {
            mAlgorithmOk = algorithmOk
            if (!algorithmOk) {
                showAlgorithmToast = true
            }
        }
        if (versionConsistent != mVersionConsistent) {
            mVersionConsistent = versionConsistent
        }
        if (showPlToast) {
            ToastUtils.setResultToToast("盒子状态异常")
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), MaicroVoice.modeling_pl_error);
            return
        }
        if (showAlgorithmToast) {
            ToastUtils.setResultToToast("算法状态异常")
            AudioPlayer.playMaicroVoice(App.getInstance().getApplication(), MaicroVoice.modeling_algorithm_error);
        }
    }

    fun registerPlCodeStatusCallbackSticky(callback: PlCodeStatusCallback, register: Boolean) {
        if (register) {
            callback.onPlCodeStatusChanged(mPlCodeOk, mAlgorithmOk, mVersionConsistent, mPlRespDeviceInfo)
            mPlCodeStatusCallbackSet.add(callback)
        } else {
            mPlCodeStatusCallbackSet.remove(callback)
        }
    }

    private fun notifyPlCodeStatusChanged() {
        Log.i(TAG, "notifyPlCodeStatusChanged: plCodeOk=$mPlCodeOk, algorithmOk=$mAlgorithmOk, versionConsistent=$mVersionConsistent")
        mPlCodeStatusCallbackSet.forEach {
            it.onPlCodeStatusChanged(mPlCodeOk, mAlgorithmOk, mVersionConsistent, mPlRespDeviceInfo)
        }
    }

    interface PlCodeStatusCallback {
        fun onPlCodeStatusChanged(plCodeOk: Boolean, algorithmOk: Boolean, versionConsistent: Boolean, plRespDeviceInfo: PlRespDeviceInfo?)
    }
}