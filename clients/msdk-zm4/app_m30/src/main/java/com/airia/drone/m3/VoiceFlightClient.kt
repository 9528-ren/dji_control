package com.airia.drone.m3

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.airia.drone.m3.M3TrackProtocol.TrackResult
import java.util.UUID

/** Send immediately; matching server events provide progress without STATUS polling. */
internal class VoiceFlightClient(private val report: (String) -> Unit) {
    private class Pending(val action: VoiceFlightAction, val id: String, val deadline: Long,
        val onComplete: ((Boolean, String) -> Unit)?) {
        var stage = ""
    }
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var pending: Pending? = null
    val hasPendingAction: Boolean get() = pending != null
    private var disposed = false
    private val statusListener: (List<String>) -> Unit = { fields ->
        main.post {
            val active = pending
            if (active != null && fields.size == 4 && fields[2] == active.id)
                handleStatus(active, fields)
        }
    }

    @Synchronized fun submit(action: VoiceFlightAction, role: Int? = null,
                             onComplete: ((Boolean, String) -> Unit)? = null) {
        if (disposed) return
        main.removeCallbacksAndMessages(null)
        pending?.onComplete?.let { callback -> main.post { callback(false, "已由新的飞行指令接替") } }
        val active = Pending(action, UUID.randomUUID().toString().replace("-", ""),
            SystemClock.elapsedRealtime() + if (action == VoiceFlightAction.PREPARE) 110_000 else 55_000, onComplete)
        pending = active
        M3WidgetController.registerVoiceStatusListener(statusListener, true)
        M3WidgetController.setVoiceActionActive(true)
        Log.i("VoiceFlightClient", "submit action=${action.name} id=${active.id} t=${SystemClock.elapsedRealtime()}")
        VoiceLatencyTrace.event("voice.submit action=${action.name} id=${active.id}")
        // This is safe on the keyword audio thread: no UI message is needed to send.
        val args = listOf(action.name, active.id) + listOfNotNull(role?.toString())
        M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.VOICE_LATEST,
            args, { pending === active }) { result ->
            main.post {
                if (pending !== active) return@post
                when (result) {
                    is TrackResult.Ok -> handleStatus(active, result.fields)
                    is TrackResult.Error -> finish(active, errorMessage(result.code))
                    TrackResult.Timeout -> report("送达回执尚未确认，继续等待本次动作事件")
                    TrackResult.Yielded -> finish(active, "已由新的飞行指令接替")
                    TrackResult.LinkDown -> finish(active, "MOP 已断开，请核对本机状态")
                    else -> finish(active, "脚本回执格式异常")
                }
            }
        }
        main.post {
            if (pending === active) {
                if (active.stage.isEmpty()) report("${action.label}已提交，等待送达确认")
                main.postDelayed({
                    if (pending === active)
                        finish(active, "未确认本次动作完成，请核对飞机及配套妙算程序")
                }, maxOf(0L, active.deadline - SystemClock.elapsedRealtime()))
            }
        }
    }

    @Synchronized fun close() {
        val callback = pending?.onComplete
        pending = null
        main.removeCallbacksAndMessages(null)
        if (callback != null) main.post { callback(false, "飞行请求已关闭") }
        M3WidgetController.setVoiceActionActive(false)
        M3WidgetController.registerVoiceStatusListener(statusListener, false)
    }

    @Synchronized fun dispose() {
        disposed = true
        close()
    }

    private fun handleStatus(active: Pending, fields: List<String>) {
        if (pending !== active) return
        if (fields.size != 4 || fields[0] != "VOICE2" || fields[2] != active.id) {
            finish(active, "妙算语音状态协议不匹配")
            return
        }
        val stage = fields[1]
        if (active.stage == stage) return
        active.stage = stage
        VoiceLatencyTrace.event("voice.status id=${active.id} stage=$stage detail=${fields[3]}")
        when (stage) {
            "PREPARING", "ASCENDING", "DEPARTING" -> report("${active.action.label}已送达，执行中")
            "FAILED" -> finish(active, errorMessage(fields[3]))
            "PREPARED", "READY", "COMPLETE" -> {
                val expected = when (active.action) {
                    VoiceFlightAction.PREPARE -> "PREPARED"
                    VoiceFlightAction.ASCEND -> "READY"
                    VoiceFlightAction.DEPART -> "COMPLETE"
                }
                finish(active, if (stage == expected) active.action.completed else "动作完成状态不符", stage == expected)
            }
            else -> finish(active, "脚本状态异常")
        }
    }

    private fun finish(active: Pending, message: String, success: Boolean = false) {
        val finished = synchronized(this) {
            if (pending !== active) false else {
                pending = null
                M3WidgetController.setVoiceActionActive(false)
                true
            }
        }
        // Rendering stays outside the submission monitor. Old per-request
        // deadline callbacks check identity, so no new request's callback is erased.
        if (finished) {
            report(message)
            active.onComplete?.invoke(success, message)
        }
    }

    private fun errorMessage(code: String): String = when (code) {
        "unknown", "nostore" -> "请更新配套妙算程序"
        "superseded", "interrupted" -> "本次动作已被新指令接替"
        "ground" -> "准备动作需要飞机在地面且电机停止"
        "landed" -> "飞机未在空中或本轮已落地"
        "telemetry" -> "飞控位置、高度或航向数据不可用"
        "mode" -> "飞控当前模式不适合执行脚本"
        "authority" -> "脚本未取得或已失去飞控控制权"
        "flightctrl" -> "飞控模块未就绪"
        "takeoff" -> "自动起飞失败或中断"
        "drift" -> "原地升降时水平偏移超限"
        "joystick" -> "飞控拒绝速度指令"
        "timeout" -> "动作未在规定时间内到位"
        "release" -> "动作已到位，控制权释放需核对"
        else -> "脚本动作失败（$code）"
    }
}
