package com.airia.drone.m3

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.GimbalKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.et.*
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.abs

/** Read-only listeners and bounded plain-text export. Never issues a DJI action. */
internal class RouteGimbalDiagnostics(context: Context) {
    private val aircraft = KeyTools.createKey(FlightControllerKey.KeyAircraftAttitude)
    private val gimbal = KeyTools.createKey(GimbalKey.KeyGimbalAttitude, ComponentIndexType.LEFT_OR_MAIN)
    private val relative = KeyTools.createKey(GimbalKey.KeyYawRelativeToAircraftHeading, ComponentIndexType.LEFT_OR_MAIN)
    private val mode = KeyTools.createKey(GimbalKey.KeyGimbalMode, ComponentIndexType.LEFT_OR_MAIN)
    private val lock = Any()
    @Volatile private var active = true
    private var aircraftYaw: Double? = null
    private var gimbalYaw: Double? = null
    private var pitch: Double? = null
    private var relativeYaw: Double? = null
    private var modeName = "UNKNOWN"
    private var aircraftAt = 0L
    private var gimbalAt = 0L
    private var relativeAt = 0L
    private var modeAt = 0L
    private var route = "page_open"
    private val directory = File(context.applicationContext.getExternalFilesDir(null)
        ?: context.applicationContext.filesDir, "route_gimbal_diag")
    private val output = File(directory, "gimbal-current.ndjson")
    private val thread = HandlerThread("route-gimbal-diagnostics").apply { start() }
    private val worker = Handler(thread.looper)
    @Volatile private var latest = "等待云台遥测；诊断只记录，不拦截拍照。"
    @Volatile private var fileError = ""

    init {
        try {
            aircraft.listen(this, getOnce = true, onChange = { value -> synchronized(lock) {
                if (active) { aircraftYaw = value?.yaw; aircraftAt = SystemClock.elapsedRealtime() }
            } })
            gimbal.listen(this, getOnce = true, onChange = { value -> synchronized(lock) {
                if (active) { gimbalYaw = value?.yaw; pitch = value?.pitch; gimbalAt = SystemClock.elapsedRealtime() }
            } })
            relative.listen(this, getOnce = true, onChange = { value -> synchronized(lock) {
                if (active) { relativeYaw = value; relativeAt = SystemClock.elapsedRealtime() }
            } })
            mode.listen(this, getOnce = true, onChange = { value -> synchronized(lock) {
                if (active) { modeName = value?.name ?: "UNKNOWN"; modeAt = SystemClock.elapsedRealtime() }
            } })
        } catch (error: Exception) {
            Log.w("RouteGimbalDiag", "listener setup failed; route is unaffected", error)
        }
        worker.post(ticker)
    }

    fun route(state: String, point: Int, detail: String) = synchronized(lock) {
        route = "$state/P$point/$detail"
    }

    fun description(): String = "$latest\n\n诊断只记录，不作为拍照前置条件。\n" +
        "数据年龄表示距上次回调的时间，不能单独证明 SDK 数据失效。\n" +
        "记录：${output.absolutePath}\n$fileError"

    private val ticker: Runnable
        get() = object : Runnable {
            override fun run() {
                if (!active) return
                try { record() } catch (error: Exception) {
                    fileError = "诊断写入失败：${error.message}"
                    Log.w("RouteGimbalDiag", fileError)
                }
                if (active) worker.postDelayed(this, 1000)
            }
        }

    private fun record() {
        val now = SystemClock.elapsedRealtime()
        val row = JSONObject()
        fun number(name: String, value: Double?) { row.put(name, value?.takeIf { it.isFinite() } ?: JSONObject.NULL) }
        fun age(at: Long) = if (at == 0L) -1L else (now - at).coerceAtLeast(0)
        synchronized(lock) {
            row.put("marker", "ROUTE_GIMBAL_DIAG_V1").put("epoch_ms", System.currentTimeMillis())
                .put("elapsed_ms", now).put("route", route).put("mount", "LEFT_OR_MAIN")
                .put("mode", modeName).put("aircraft_callback_age_ms", age(aircraftAt))
                .put("gimbal_callback_age_ms", age(gimbalAt)).put("relative_callback_age_ms", age(relativeAt))
                .put("mode_callback_age_ms", age(modeAt)).put("angle_gate", false)
            val delta = if (gimbalYaw != null && aircraftYaw != null)
                Math.IEEEremainder(gimbalYaw!! - aircraftYaw!!, 360.0) else null
            number("aircraft_yaw", aircraftYaw); number("gimbal_yaw", gimbalYaw)
            number("pitch", pitch); number("yaw_difference", delta); number("sdk_relative_yaw", relativeYaw)
            val disagreement = if (delta != null && relativeYaw != null)
                abs(Math.IEEEremainder(delta - relativeYaw!!, 360.0)) else null
            number("difference_vs_relative", disagreement)
            fun show(value: Double?) = value?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f°", it) } ?: "未知"
            latest = "模式：$modeName\n机头：${show(aircraftYaw)}　云台：${show(gimbalYaw)}\n" +
                "两路航向差：${show(delta)}\nSDK相对机头角度：${show(relativeYaw)}\n" +
                "俯仰：${show(pitch)}　两种算法差：${show(disagreement)}\n" +
                "回调年龄(机头/云台/相对/模式)：${age(aircraftAt)}/${age(gimbalAt)}/${age(relativeAt)}/${age(modeAt)}ms\n$route"
        }
        val line = row.toString()
        Log.i("RouteGimbalDiag", line)
        if (!directory.isDirectory && !directory.mkdirs()) error("不能创建诊断目录")
        if (output.length() >= 2L * 1024 * 1024) {
            File(directory, "gimbal-4.ndjson").delete()
            for (index in 3 downTo 1) {
                val old = File(directory, "gimbal-$index.ndjson")
                if (old.exists() && !old.renameTo(File(directory, "gimbal-${index+1}.ndjson"))) error("诊断轮转失败")
            }
            if (!output.renameTo(File(directory, "gimbal-1.ndjson"))) error("诊断轮转失败")
        }
        output.appendText(line + "\n", Charsets.UTF_8)
    }

    fun close() {
        active = false
        worker.removeCallbacksAndMessages(null)
        for (cancel in listOf<() -> Unit>(
            { aircraft.cancelListen(this) }, { gimbal.cancelListen(this) },
            { relative.cancelListen(this) }, { mode.cancelListen(this) }
        )) try { cancel() } catch (_: Exception) { }
        thread.quitSafely()
    }
}
