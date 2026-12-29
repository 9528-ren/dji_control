package com.airia.drone.m3

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Reads onboard NICs over MOP, so the operator need not know any IP first. */
internal object M3NetworkInfoDialog {
    private val ids = AtomicInteger((SystemClock.elapsedRealtime() % 900_000_000L).toInt())
    private val sender = Executors.newSingleThreadExecutor()
    fun show(context: Context): AlertDialog {
        val handler = Handler(Looper.getMainLooper())
        val pad = (16 * context.resources.displayMetrics.density).toInt()
        val text = TextView(context).apply {
            setPadding(pad, pad, pad, pad); textSize = 14f
            typeface = Typeface.MONOSPACE; setTextIsSelectable(true)
        }
        val scroll = ScrollView(context).apply { addView(text) }
        val dialog = AlertDialog.Builder(context).setTitle("机载网络 / IP")
            .setView(scroll).setPositiveButton("刷新", null)
            .setNeutralButton("复制信息", null).setNegativeButton("关闭", null).create()
        var parser: M3NetworkProtocol? = null
        var saved: String? = null
        var deadline = 0L
        fun finishError(message: String) {
            parser = null; saved = null; text.text = message
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = false
        }
        val watchdog = object : Runnable {
            override fun run() {
                if (!dialog.isShowing || parser == null) return
                if (!M3WidgetController.isPayloadConnected()) finishError("MOP 已断开。请先连接载荷，再刷新。")
                else if (SystemClock.elapsedRealtime() >= deadline)
                    finishError("查询超时：未收到完整网络信息。请确认载荷已更新，然后刷新重试。")
                else handler.postDelayed(this, 500L)
            }
        }
        val listener: (String) -> Unit = { line ->
            handler.post {
                if (dialog.isShowing) {
                    val current = parser
                    if (current != null) try {
                        current.accept(line)?.let { info ->
                            val now = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
                            saved = "妙算机载网络 · $now\n$info"; text.text = saved
                            parser = null; handler.removeCallbacks(watchdog)
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = true
                            Log.i("M3NetworkInfo", "Snapshot received rid=${current.requestId}")
                        }
                    } catch (error: Exception) {
                        handler.removeCallbacks(watchdog)
                        finishError(error.message ?: "网络信息解析失败，请刷新")
                    }
                }
            }
        }
        fun refresh() {
            handler.removeCallbacks(watchdog)
            saved = null
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = false
            if (!M3WidgetController.isPayloadConnected()) {
                finishError("MOP 未连接。请连接飞机和载荷后刷新；此查询不需要 RTK 或互联网。")
                return
            }
            val current = M3NetworkProtocol(ids.updateAndGet { if (it >= 999_999_999) 1 else it + 1 }.toString())
            parser = current; deadline = SystemClock.elapsedRealtime() + 15_000L
            text.text = "正在通过 MOP 查询妙算网卡和 IP…\n显示的是机载电脑信息，不是遥控器地址。"
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            handler.postDelayed(watchdog, 500L)
            sender.execute {
                // Do not let a closed/timed-out dialog enqueue a new request.
                if (SystemClock.elapsedRealtime() < deadline) {
                    val sent = M3WidgetController.bridgeSendLine("NET,${current.requestId},GET")
                    if (!sent) handler.post {
                        if (dialog.isShowing && parser === current) {
                            handler.removeCallbacks(watchdog); finishError("网络查询发送失败：MOP 未连接或写入失败。")
                        }
                    }
                }
            }
        }
        dialog.setOnShowListener {
            M3WidgetController.registerNetworkListener(listener, true)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { refresh() }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                saved?.let { info ->
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("机载网络", info))
                    Toast.makeText(context, "已复制机载网络信息", Toast.LENGTH_SHORT).show()
                }
            }
            refresh()
        }
        dialog.setOnDismissListener {
            parser = null; deadline = 0L
            M3WidgetController.registerNetworkListener(listener, false)
            handler.removeCallbacksAndMessages(null)
        }
        dialog.show()
        return dialog
    }
}
