package com.airia.drone.core

import dji.v5.ux.gimbal.GimbalTaskPriority
import android.os.Handler
import android.os.HandlerThread
import com.airia.drone.data.AiriaDroneStatus
import com.fczw.aipatrol.autopilot.AiProvider
import com.fczw.aipatrol.autopilot.peiwang.PeiWangNavHandler
import com.tencent.mars.xlog.Log
import dji.sdk.keyvalue.key.GimbalKey
import dji.v5.et.create
import dji.v5.et.get

class AiriaGimbalPitchRotateManager {
    companion object {
        private val TAG = "AiriaGimbalPitchRotateManager"
        private val MIN_GIMBAL_PITCH = -90F

        /**
         * 更新目标值
         */
        private val WHAT_UPDATE_TARGET = 0x01
        /**
         * 循环调用rotate
         */
        private val WHAT_ROTATE = 0x02
        /**
         * 停止循环rotate
         */
        private val WHAT_STOP = 0x03

        private var sInstance: AiriaGimbalPitchRotateManager? = null

        fun getInstance(): AiriaGimbalPitchRotateManager {
            if (sInstance == null) {
                synchronized(AiriaGimbalPitchRotateManager::class) {
                    if (sInstance == null) {
                        sInstance = AiriaGimbalPitchRotateManager()
                    }
                }
            }
            return sInstance!!
        }
    }

    private constructor()

    private var mHandlerThread: HandlerThread? = null
    private var mHandler: Handler? = null

    private data class Target(val value:Float?,val generation:Long)
    private var targetGeneration=0L
    private var mPreferGimbalPitch: Float? = null
    private var mStopRotateBySpeed = false

    fun init() {
        Log.i(TAG, "rotate by speed, init")
        mHandlerThread = HandlerThread(TAG)
        mHandlerThread!!.start()
        mHandler = Handler(mHandlerThread!!.looper) {
            if (it.what == WHAT_ROTATE) {
                if(GimbalTaskPriority.isHeld() || targetGeneration!=GimbalTaskPriority.generation()){
                    mPreferGimbalPitch=null;return@Handler true
                }
                if (mPreferGimbalPitch == null) {
                    return@Handler true
                }
                if (!gimbalValid()) {
                    mPreferGimbalPitch = null
                    Log.i(TAG, "rotate by speed, ignore, not connected")
                    return@Handler true
                }
                val crtGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch
                val diff = (mPreferGimbalPitch!! - crtGimbalPitch).toFloat()
                if (Math.abs(diff) < 3) {
                    Log.i(TAG, String.format("rotate by speed, done, prefer: %s, crt: %s", mPreferGimbalPitch!!, crtGimbalPitch))
                    mPreferGimbalPitch = null
                    return@Handler true
                } else {
                    val speed = diff / AiProvider.sRectifyTimeMin
                    Log.i(TAG, String.format("rotate by speed, speed: %s, prefer: %s, crt: %s", speed, mPreferGimbalPitch!!, crtGimbalPitch))
                    val adjustFactor: Float
                    if (AiProvider.sRectifyTimeMin > 0.05) {
                        adjustFactor = 1.4F
                    } else {
                        adjustFactor = 1.0F
                    }
                    AiriaCamera.rotateGimbalBySpeed((speed * adjustFactor).toFloat(), 0F)
                    /*try {
                        Thread.sleep(100)
                    } catch (e: InterruptedException) {
                        Log.i(TAG, "rotate by speed, wait fail: " + e?.localizedMessage)
                    }

                    startRotate()*/
                }
            } else if (it.what == WHAT_UPDATE_TARGET) {
                if (mStopRotateBySpeed) {
                    mPreferGimbalPitch = null
                    return@Handler true
                }
                val target=it.obj as? Target ?: return@Handler true
                if(GimbalTaskPriority.isHeld() || target.generation!=GimbalTaskPriority.generation()){
                    mPreferGimbalPitch=null;return@Handler true
                }
                targetGeneration=target.generation
                mPreferGimbalPitch = target.value
                Log.i(TAG, "rotate by speed, prefer update: " + mPreferGimbalPitch)

                if (mPreferGimbalPitch != null) {
                    startRotate()
                }
            } else if (it.what == WHAT_STOP) {
                mStopRotateBySpeed = it.obj as Boolean
                Log.i(TAG, "rotate by speed, stop rotate by speed: " + mStopRotateBySpeed)
                if (mStopRotateBySpeed) {
                    mPreferGimbalPitch = null
                }
            }
            return@Handler true
        }

        AiriaRcButtonController.registerLeftDialStateCallback(mLeftDialStateCallback, true)
    }

    fun release() {
        Log.i(TAG, "rotate by speed, release")
        AiriaRcButtonController.registerLeftDialStateCallback(mLeftDialStateCallback, false)
        mHandler?.removeCallbacksAndMessages(null)
        mHandlerThread?.quit()
        mStopRotateBySpeed = false
    }

    fun rotateGimbalPitchToFindTower(relativeAngleInDegree: Int?) {
        AiriaFlightController.rotateGimbalPitchToFindTower(relativeAngleInDegree)
    }

    fun rotateGimbalPitchBySpeed(preferGimbalPitch: Int?, relative: Boolean = true) {
        if (!gimbalValid()) {
            Log.i(TAG, "rotate by speed, ignore, not connected")
            return
        }
        val target: Float?
        if (preferGimbalPitch != null) {
            if (relative) {
                val crtGimbalPitch = AiriaDroneStatus.getDroneStatus().gimbalPitch
                target = Math.max(MIN_GIMBAL_PITCH, preferGimbalPitch + crtGimbalPitch.toFloat())
            } else {
                target = Math.max(MIN_GIMBAL_PITCH, preferGimbalPitch.toFloat())
            }
        } else {
            target = null
        }
        updateTarget(target)
    }

    private fun updateStopState(stop: Boolean) {
        mHandler?.apply {
            if (stop) {
                removeMessages(WHAT_ROTATE)
            }
            removeMessages(WHAT_STOP)
            obtainMessage(WHAT_STOP, stop).sendToTarget()
        }
    }

    private fun startRotate() {
        mHandler?.apply {
            if (!hasMessages(WHAT_ROTATE)) {
                obtainMessage(WHAT_ROTATE).sendToTarget()
            }
        }
    }

    private fun updateTarget(target: Float?) {
        mHandler?.apply {
            if (target == null) {
                removeMessages(WHAT_ROTATE)
            }
            removeMessages(WHAT_UPDATE_TARGET)
            obtainMessage(WHAT_UPDATE_TARGET, Target(target,GimbalTaskPriority.generation())).sendToTarget()
        }
    }

    private val mLeftDialStateCallback = object : ((Int) -> Unit) {
        override fun invoke(p1: Int) {
            val gimbalRotatedByUser = (p1 != 0)
            updateStopState(gimbalRotatedByUser)
        }
    }

    private fun gimbalValid() = GimbalKey.KeyConnection.create().get(false)
}