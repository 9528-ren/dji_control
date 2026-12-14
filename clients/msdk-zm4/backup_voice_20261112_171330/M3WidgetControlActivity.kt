package com.airia.drone.m3

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.airia.drone.R
import com.airia.drone.m3.M3WidgetController.ConnState
import com.airia.drone.m3.M3WidgetController.StatusListener
import com.airia.drone.m3.M3WidgetController.WidgetAction
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.manager.datacenter.MediaDataCenter
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.core.widget.fpv.FPVWidget
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 妙算3 控件控制页
 *
 * 相较原实现的修正:
 *  1. 进入页面即发起 MOP 连接(原实现从不 connect, 导致本页状态永远"未连接")
 *  2. 顶部状态横幅按 未连接/连接中/已连接 三态整体换色, 连接状态一目了然
 *  3. 加入无人机图传(FPVWidget)与指令日志区
 *  4. 图传必须显式设置相机源(updateVideoSource), 否则黑屏并显示 NOT_SUPPORTED;
 *     做法与主界面 MainActivity.updateFPVWidgetSource 一致:
 *     注册 AvailableCameraUpdatedListener, 取可用相机列表后设置主路源。
 *
 * 图传与主界面共存说明: FPVWidgetModel 以 putCameraStreamSurface 按 Surface 注册码流,
 * 多个 FPVWidget 可同时存在, 互不覆盖。
 */
class M3WidgetControlActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "M3WidgetControl"
    }

    private lateinit var layoutStatus: LinearLayout
    private lateinit var viewDot: View
    private lateinit var tvStatus: TextView
    private lateinit var tvStatusDetail: TextView
    private lateinit var tvLog: TextView
    private lateinit var scrollLog: ScrollView
    private lateinit var btnHeartbeat: Button
    private lateinit var btnConnect: Button
    private lateinit var fpvWidget: FPVWidget

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private var currentDetail = ""
    private var lastBannerConnected = false

    // 12 个功能控件按分组着色, 与底部图例一一对应
    private val colorFlight = Color.parseColor("#1A73E8")
    private val colorDanger = Color.parseColor("#C5221F")
    private val colorGimbal = Color.parseColor("#B06000")
    private val colorMove = Color.parseColor("#3C4043")
    private val colorHome = Color.parseColor("#7B1FA2")

    // MOP 状态横幅三态配色
    private val bannerDisconnected = Color.parseColor("#C5221F")
    private val bannerConnecting = Color.parseColor("#B06000")
    private val bannerConnected = Color.parseColor("#137333")

    private val statusListener = object : StatusListener {
        override fun onStatusChanged(state: ConnState, detail: String) {
            renderStatus(state, detail)
        }
    }

    /** 图传相机源监听: 与主界面同一套做法 */
    private val cameraUpdatedListener = object : ICameraStreamManager.AvailableCameraUpdatedListener {
        override fun onAvailableCameraUpdated(availableCameraList: MutableList<ComponentIndexType>) {
            runOnUiThread { applyFpvSource(availableCameraList) }
        }

        // 必须显式实现: 该方法是 Java default 方法, Kotlin 匿名对象不会继承默认实现,
        // 不覆写会在 CameraStreamManager 回调时抛 AbstractMethodError 导致崩溃
        override fun onCameraStreamEnableUpdate(
            cameraStreamEnableMap: MutableMap<ComponentIndexType, Boolean>
        ) {
            Log.i(TAG, "onCameraStreamEnableUpdate: $cameraStreamEnableMap")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_m3_widget_control)

        layoutStatus = findViewById(R.id.layout_mop_status)
        viewDot = findViewById(R.id.view_mop_dot)
        tvStatus = findViewById(R.id.tv_m3_status)
        tvStatusDetail = findViewById(R.id.tv_m3_status_detail)
        tvLog = findViewById(R.id.tv_m3_log)
        scrollLog = findViewById(R.id.scroll_m3_log)
        btnHeartbeat = findViewById(R.id.btn_m3_heartbeat)
        btnConnect = findViewById(R.id.btn_m3_connect)
        fpvWidget = findViewById(R.id.widget_m3_fpv)

        applyButtonColors()
        bindActionButtons()
        bindActionBar()

        // 图传: 注册相机源监听, 并立即尝试一次(飞机已连时列表可能已就绪)
        setupFpvSource()

        appendLog("页面就绪, 开始连接 MOP 通道 8888 ...")

        // 修正点1: 进入页面即连接。原实现只有浮窗服务会 connect()。
        M3WidgetController.registerStatusListener(statusListener, true)
        if (!M3WidgetController.isPayloadConnected()) {
            M3WidgetController.connect()
        }
        refreshHeartbeatButton()
    }

    /** 注册相机源监听并做一次即时设置, 避免图传停留在 NOT_SUPPORTED */
    private fun setupFpvSource() {
        try {
            val mgr = MediaDataCenter.getInstance().cameraStreamManager
            mgr.addAvailableCameraUpdatedListener(cameraUpdatedListener)
            appendLog("图传: 已注册相机源监听")
        } catch (e: Throwable) {
            appendLog("图传: 注册相机源监听失败 ${e.message}")
        }
        // 立即尝试: 主相机固定为 LEFT_OR_MAIN(M4E 主相机), 监听回调后会被真实列表覆盖
        fpvWidget.updateVideoSource(ComponentIndexType.LEFT_OR_MAIN)
    }

    private fun applyFpvSource(list: List<ComponentIndexType>?) {
        if (list.isNullOrEmpty()) {
            appendLog("图传: 暂无可用相机源")
            return
        }
        val src = if (list.contains(ComponentIndexType.LEFT_OR_MAIN)) {
            ComponentIndexType.LEFT_OR_MAIN
        } else {
            list[0]
        }
        fpvWidget.updateVideoSource(src)
        appendLog("图传: 相机源已设置 $src (共${list.size}路)")
    }

    /** 12 个控件按钮按功能分组着色 */
    private fun applyButtonColors() {
        mapOf(
            R.id.btn_takeoff to colorFlight,
            R.id.btn_landing to colorDanger,
            R.id.btn_fly_to_target to colorFlight,
            R.id.btn_pitch_up to colorGimbal,
            R.id.btn_pitch_down to colorGimbal,
            R.id.btn_recenter to colorGimbal,
            R.id.btn_move_forward to colorMove,
            R.id.btn_move_backward to colorMove,
            R.id.btn_move_left to colorMove,
            R.id.btn_move_right to colorMove,
            R.id.btn_go_home to colorHome,
            R.id.btn_go_home_rtk to colorHome
        ).forEach { (id, color) ->
            findViewById<Button>(id)?.backgroundTintList = tint(color)
        }

        findViewById<View>(R.id.legend_flight)?.backgroundTintList = tint(colorFlight)
        findViewById<View>(R.id.legend_gimbal)?.backgroundTintList = tint(colorGimbal)
        findViewById<View>(R.id.legend_move)?.backgroundTintList = tint(colorMove)
        findViewById<View>(R.id.legend_home)?.backgroundTintList = tint(colorHome)

        btnConnect.backgroundTintList = tint(Color.parseColor("#1A73E8"))
        findViewById<Button>(R.id.btn_m3_disconnect)?.backgroundTintList = tint(Color.parseColor("#5F6368"))
        btnHeartbeat.backgroundTintList = tint(Color.parseColor("#5F6368"))
        findViewById<Button>(R.id.btn_m3_clear_log)?.backgroundTintList = tint(Color.parseColor("#5F6368"))
        findViewById<Button>(R.id.btn_m3_float)?.backgroundTintList = tint(Color.parseColor("#3C4043"))
        findViewById<Button>(R.id.btn_m3_back)?.backgroundTintList = tint(Color.parseColor("#3C4043"))
    }

    private fun tint(color: Int) = android.content.res.ColorStateList.valueOf(color)

    private fun bindActionButtons() {
        val buttonMap = mapOf(
            R.id.btn_takeoff to WidgetAction.TAKEOFF,
            R.id.btn_landing to WidgetAction.LANDING,
            R.id.btn_pitch_up to WidgetAction.PITCH_UP,
            R.id.btn_pitch_down to WidgetAction.PITCH_DOWN,
            R.id.btn_recenter to WidgetAction.RECENTER,
            R.id.btn_fly_to_target to WidgetAction.FLY_TO_TARGET,
            R.id.btn_move_forward to WidgetAction.MOVE_FORWARD,
            R.id.btn_move_backward to WidgetAction.MOVE_BACKWARD,
            R.id.btn_move_left to WidgetAction.MOVE_LEFT,
            R.id.btn_move_right to WidgetAction.MOVE_RIGHT,
            R.id.btn_go_home to WidgetAction.GO_HOME,
            R.id.btn_go_home_rtk to WidgetAction.GO_HOME_RTK
        )

        for ((viewId, action) in buttonMap) {
            findViewById<Button>(viewId)?.setOnClickListener {
                val via = if (M3WidgetController.isPayloadConnected()) "MOP" else "Widget兜底"
                appendLog("[${action.label}] 发送中 ($via)")
                M3WidgetController.sendWidgetAction(action) { ok, msg ->
                    runOnUiThread {
                        appendLog(if (ok) "[$via] OK $msg" else "[$via] FAIL $msg")
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun bindActionBar() {
        btnConnect.setOnClickListener {
            appendLog("手动发起连接 ...")
            M3WidgetController.connect()
        }
        findViewById<Button>(R.id.btn_m3_disconnect)?.setOnClickListener {
            appendLog("手动断开 MOP")
            M3WidgetController.disconnect()
        }
        btnHeartbeat.setOnClickListener {
            if (M3WidgetController.isHeartbeatRunning()) {
                M3WidgetController.stopHeartbeat()
                appendLog("链路监测已停止")
            } else {
                M3WidgetController.startHeartbeat()
                appendLog("链路监测已启动(被动, 12秒无数据判死)")
            }
            refreshHeartbeatButton()
        }
        findViewById<Button>(R.id.btn_m3_clear_log)?.setOnClickListener {
            tvLog.text = ""
        }
        findViewById<Button>(R.id.btn_m3_float)?.setOnClickListener {
            startService(Intent(this, M3WidgetFloatingService::class.java))
            appendLog("已启动浮窗模式, 本页关闭")
            finish()
        }
        findViewById<Button>(R.id.btn_m3_back)?.setOnClickListener { finish() }
    }

    /** 状态横幅按四态整体换色: 未连接 / 连接中 / 预热中 / 已连接 */
    private fun renderStatus(state: ConnState, detail: String) {
        val (bannerColor, text) = when (state) {
            ConnState.CONNECTED -> bannerConnected to "MOP 已连接"
            // 预热期间数据面尚未打通, 必须与"已连接"区分显示, 否则用户点按钮无反应会误判为故障
            ConnState.WARMING_UP -> bannerConnecting to "链路预热中, 请稍候"
            ConnState.CONNECTING -> bannerConnecting to "MOP 连接中..."
            ConnState.DISCONNECTED -> bannerDisconnected to "MOP 未连接"
        }
        layoutStatus.backgroundTintList = tint(bannerColor)
        tvStatus.text = text
        if (detail.isNotEmpty()) currentDetail = detail
        tvStatusDetail.text = currentDetail

        if (state == ConnState.CONNECTED && !lastBannerConnected) {
            appendLog("MOP 已连接: $detail")
            Toast.makeText(this, "MOP 已连接", Toast.LENGTH_SHORT).show()
        } else if (state == ConnState.WARMING_UP && !lastBannerConnected) {
            appendLog("链路预热中: $detail")
        } else if (state == ConnState.DISCONNECTED && lastBannerConnected) {
            appendLog("MOP 已断开: $detail")
        }
        lastBannerConnected = (state == ConnState.CONNECTED)
        refreshHeartbeatButton()
    }

    private fun refreshHeartbeatButton() {
        val on = M3WidgetController.isHeartbeatRunning()
        btnHeartbeat.text = if (on) "停止监测" else "启动监测"
        btnHeartbeat.backgroundTintList =
            tint(if (on) Color.parseColor("#137333") else Color.parseColor("#5F6368"))
    }

    private fun appendLog(msg: String) {
        Log.i(TAG, msg)
        val line = timeFmt.format(Date()) + "  " + msg + "\n"
        tvLog.append(line)
        scrollLog.post { scrollLog.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        M3WidgetController.registerStatusListener(statusListener, false)
        runCatching {
            MediaDataCenter.getInstance().cameraStreamManager
                .removeAvailableCameraUpdatedListener(cameraUpdatedListener)
        }
        // 注意: 不断开 MOP, 浮窗模式与后台链路可能仍在使用; 由用户显式点"断开"
        super.onDestroy()
    }
}
