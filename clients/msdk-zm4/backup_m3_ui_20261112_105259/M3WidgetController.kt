package com.airia.drone.m3

import android.os.Handler
import android.os.Looper
import android.util.Log
import dji.sdk.keyvalue.value.mop.PipelineDeviceType
import dji.sdk.keyvalue.value.mop.TransmissionControlType
import dji.sdk.keyvalue.value.payload.WidgetType
import dji.sdk.keyvalue.value.payload.WidgetValue
import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.aircraft.payload.PayloadCenter
import dji.v5.manager.aircraft.payload.PayloadIndexType
import dji.v5.manager.interfaces.IPayloadManager
import dji.v5.manager.mop.PipelineManager
import java.util.concurrent.atomic.AtomicBoolean

object M3WidgetController {
    private const val TAG = "M3WidgetController"
    private const val CHANNEL_ID = 8888

    enum class WidgetAction(val index: Int, val cmd: String, val label: String) {
        TAKEOFF(0, "TAKEOFF", "起飞"),
        LANDING(1, "LANDING", "降落"),
        PITCH_UP(2, "PITCH_UP", "上仰"),
        PITCH_DOWN(3, "PITCH_DOWN", "下俯"),
        RECENTER(4, "RECENTER", "回中"),
        FLY_TO_TARGET(5, "FLY_TO_TARGET", "飞往目标"),
        MOVE_FORWARD(6, "MOVE_FORWARD", "前进"),
        MOVE_BACKWARD(7, "MOVE_BACKWARD", "后退"),
        MOVE_LEFT(8, "MOVE_LEFT", "左移"),
        MOVE_RIGHT(9, "MOVE_RIGHT", "右移"),
        GO_HOME(10, "GO_HOME", "返航"),
        GO_HOME_RTK(11, "GO_HOME_RTK", "RTK返航");
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val heartbeating = AtomicBoolean(false)
    private val connected = AtomicBoolean(false)
    private val connecting = AtomicBoolean(false)
    private val shouldDisconnect = AtomicBoolean(false)
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val writeLock = Any()
    private var currentDeviceType = PipelineDeviceType.PAYLOAD

    fun connect() {
        if (connecting.get() || connected.get()) return
        connecting.set(true)
        shouldDisconnect.set(false)
        executor.execute {
            // 初始化 MOP 管道系统
            try {
                Log.i(TAG, "PipelineManager.init()")
                PipelineManager.getInstance().init()
            } catch (e: Throwable) {
                Log.w(TAG, "PipelineManager.init(): ${e.message}")
            }
            while (!shouldDisconnect.get()) {
                try {
                    Log.i(TAG, "MOP connect start, channel=$CHANNEL_ID")
                    for (deviceType in listOf(PipelineDeviceType.PAYLOAD, PipelineDeviceType.ONBOARD)) {
                        val error = PipelineManager.getInstance().connectPipeline(
                            CHANNEL_ID, deviceType, TransmissionControlType.STABLE
                        )
                        if (error == null) {
                            Log.i(TAG, "MOP connected! deviceType=$deviceType")
                            currentDeviceType = deviceType
                            connected.set(true)
                            connecting.set(false)
                            startHeartbeat(2000)
                            return@execute
                        } else {
                            Log.w(TAG, "MOP fail ($deviceType): ${error.description()}")
                        }
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "MOP not ready: ${e.message}")
                }
                Thread.sleep(2000)
            }
            connecting.set(false)
        }
    }

    fun disconnect() {
        shouldDisconnect.set(true)
        connected.set(false)
        stopHeartbeat()
        try {
            PipelineManager.getInstance().disconnectPipeline(
                CHANNEL_ID, currentDeviceType, TransmissionControlType.STABLE
            )
        } catch (e: Throwable) {}
        Log.i(TAG, "MOP disconnected")
    }

    fun isPayloadConnected(): Boolean {
        return connected.get()
    }

    private fun getPayloadManager(): IPayloadManager? {
        return try {
            val map = PayloadCenter.getInstance().payloadManager
            for (type in listOf(PayloadIndexType.LEFT_OR_MAIN, PayloadIndexType.UP)) {
                map[type]?.let { return it }
            }
            null
        } catch (e: Exception) { null }
    }

    private fun writeData(data: ByteArray): Boolean {
        synchronized(writeLock) {
            val pipeline = PipelineManager.getInstance().pipelines[CHANNEL_ID]
            if (pipeline == null) return false
            val result = pipeline.writeData(data)
            if (result?.error != null) {
                Log.w(TAG, "writeData fail: ${result.error?.description()}")
                connected.set(false)
                if (!shouldDisconnect.get()) connect()
                return false
            }
            return true
        }
    }

    fun sendWidgetAction(action: WidgetAction, callback: ((Boolean, String) -> Unit)? = null) {
        Log.i(TAG, "sendCmd: ${action.label}")

        // 优先走 MOP 管道
        if (connected.get()) {
            executor.execute {
                val data = (action.cmd + "\n").toByteArray(Charsets.UTF_8)
                val ok = writeData(data)
                mainHandler.post {
                    if (ok) callback?.invoke(true, "${action.label}指令已发送(MOP)")
                    else sendViaWidget(action, callback)
                }
            }
        } else {
            // MOP 没连上, fallback 到 setWidgetValue
            sendViaWidget(action, callback)
        }
    }

    private fun sendViaWidget(action: WidgetAction, callback: ((Boolean, String) -> Unit)? = null) {
        val pm = getPayloadManager()
        if (pm == null) {
            callback?.invoke(false, "Payload未连接")
            return
        }
        Log.i(TAG, "sendViaWidget: ${action.label}(index=${action.index})")
        val widgetValue = WidgetValue(WidgetType.BUTTON, action.index, 1)
        pm.setWidgetValue(widgetValue, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, "widget ${action.label} success")
                mainHandler.post { callback?.invoke(true, "${action.label}指令已发送(Widget)") }
                // 自动释放按钮
                mainHandler.postDelayed({ releaseWidgetButton(pm, action) }, 100)
            }
            override fun onFailure(error: dji.v5.common.error.IDJIError) {
                Log.e(TAG, "widget ${action.label} fail: ${error.description()}")
                mainHandler.post { callback?.invoke(false, "${action.label}失败:${error.description()}") }
            }
        })
    }

    private fun releaseWidgetButton(pm: IPayloadManager, action: WidgetAction) {
        val releaseValue = WidgetValue(WidgetType.BUTTON, action.index, 0)
        pm.setWidgetValue(releaseValue, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {}
            override fun onFailure(error: dji.v5.common.error.IDJIError) {}
        })
    }

    fun startHeartbeat(intervalMs: Long = 2000) {
        if (heartbeating.compareAndSet(false, true)) {
            Log.i(TAG, "heartbeat started")
            Thread {
                while (heartbeating.get() && !shouldDisconnect.get()) {
                    if (connected.get()) {
                        writeData("HEARTBEAT\n".toByteArray())
                    }
                    try { Thread.sleep(intervalMs) } catch (e: Exception) { break }
                }
            }.start()
        }
    }

    fun stopHeartbeat() {
        if (heartbeating.compareAndSet(true, false)) {
            Log.i(TAG, "heartbeat stopped")
        }
    }
}
