package com.airia.drone.m3

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.airia.drone.R
import com.airia.drone.application.App
import com.airia.drone.core.AiriaDroneController
import com.airia.drone.m3.VoiceCommandMatcher.Aircraft
import com.airia.drone.m3.VoiceCommandMatcher.Match
import com.airia.drone.m3.M3WidgetController.ConnState
import com.airia.drone.m3.M3WidgetController.StatusListener
import com.airia.drone.m3.M3WidgetController.WidgetAction
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.product.ProductType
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
        private const val VOICE_AIRCRAFT_NUMBER = "voice_aircraft_number"
    }

    /**
     * 语音引擎三选一。
     *
     * 三者的取舍(界面上按此顺序循环切换):
     * - [VOSK]      : Vosk 小/大模型, 加载最快, 靠拼音模糊匹配纠正同音字, 准确率一般
     * - [SHERPA]    : sherpa-onnx 流式 zipformer-14M, **支持热词**(事前引导), 边录边出字;
     *                 但热词必须能被词表编码, 混入不可编码词会导致**整批热词被静默跳过**
     * - [SENSEVOICE]: sherpa-onnx 离线 SenseVoice(约239MB), 中文准确率最高、不依赖热词表;
     *                 代价是非自回归 → **无流式中间结果**, 松手后需等整段解码(数百ms~2s)
     *
     * 三者音频前端(增益/削波/断句/诊断)完全一致, 差异只在识别环节,
     * 因此同一句话可在三引擎间横向对比, 识别结果最终都交给 [VoiceCommandMatcher]。
     */
    private enum class VoiceEngineKind(val btnLabel: String, val btnColor: String, val logName: String) {
        VOSK("引擎:Vosk", "#137333", "Vosk(拼音匹配)"),
        SHERPA("引擎:sherpa", "#1A73E8", "sherpa-onnx(流式热词)"),
        SENSEVOICE("引擎:SenseVoice", "#B06000", "SenseVoice(离线大模型)");

        /** 循环切换的下一个 */
        fun next(): VoiceEngineKind {
            val v = values()
            return v[(ordinal + 1) % v.size]
        }
    }

    /**
     * 引擎偏好缺失时的**默认引擎**。
     *
     * 定为 SenseVoice: 实测准确率最高(229MB 大模型 + 原始直通音频, 已与 Python 参考
     * 实现对齐), 用户确认这是最合适的引擎。代价是首次加载需数秒(模型 239MB),
     * 界面已有"加载中, 需数秒"的提示文案覆盖这一点。
     *
     * 注意: 该常量只影响"从未选过引擎"的新装用户; 已保存过偏好的用户仍按其选择恢复,
     * 不会被强行改引擎。若 SenseVoice 模型文件缺失导致加载失败, loadModel 会返回 false
     * 并提示"请检查模型目录是否就位", 此时可手动切回另两个引擎(模型较小, 已在设备上)。
     */
    private val DEFAULT_ENGINE_KIND = VoiceEngineKind.SENSEVOICE

    private lateinit var layoutStatus: LinearLayout
    private lateinit var viewDot: View
    private lateinit var tvStatus: TextView
    private lateinit var tvStatusDetail: TextView
    private lateinit var tvLog: TextView
    private lateinit var scrollLog: ScrollView
    private lateinit var btnHeartbeat: Button
    private lateinit var btnConnect: Button
    private lateinit var fpvWidget: FPVWidget
    private lateinit var pilotUi: DiyuPilotUi

    // ---- 检测框叠加 ----
    private lateinit var detOverlay: DetectionOverlay
    private lateinit var btnDetect: Button
    /** 是否已请求载荷开启检测, 避免每次状态变化都重复下发 VIS,START。 */
    @Volatile private var visionRequested = false
    /** 用户的检测开关意愿。默认开(保持既有行为); 关掉后即使重连也不自动开启。 */
    @Volatile private var detectEnabled = true

    // ---- 建图(三维重建)开关 ----
    private lateinit var btnMap: Button
    private lateinit var btnMapSave: Button
    @Volatile private var mapEnabled = false
    /** 最近一次 MAP,STAT 上报的地图点数, 显示在按钮上证明当前有点。 */
    @Volatile private var mapPointCount = 0
    private val mapStatHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val mapStatTick = object : Runnable {
        override fun run() {
            if (mapEnabled) {
                M3WidgetController.sendMapStat()
                mapStatHandler.postDelayed(this, 2000L)
            }
        }
    }

    // ---- 语音 ----
    private lateinit var btnVoiceHold: Button
    private lateinit var btnVoiceContinuous: Button
    private lateinit var btnVoiceLoad: Button
    private lateinit var btnVoiceHighRisk: Button
    private lateinit var barVoiceLevel: ProgressBar
    private lateinit var tvVoiceResult: TextView
    private var speechEngine: AsrEngine? = null
    @Volatile private var continuousVoice: ContinuousVoiceInput? = null
    private val voiceFlight by lazy {
        VoiceFlightClient { message ->
            tvVoiceResult.text = "语音脚本: $message"
            appendLog("语音脚本: $message")
        }
    }
    private var aiVoiceArmed = false
    private val aiPlanner by lazy {
        M3AiPlanner(this, ::armAiDictation, { voiceAircraft?.label ?: "本机" }, ::submitAiStep)
    }
    @Volatile private var modelLoading = false

    /**
     * 语音引擎选择(三态), 持久化保存。
     * 默认 Vosk 以保持与历史版本一致的开箱行为(不要求用户先下载 239MB 离线模型)。
     */
    private var engineKind = VoiceEngineKind.VOSK

    /**
     * 离线引擎松手后正在解码。
     *
     * SenseVoice 为非自回归模型, 松手后需要整段解码才出结果(数百ms~2s), 期间界面
     * 若无提示会被误认为"没反应/卡死", 故用此标志在松手瞬间切换到"识别中…"文案。
     * 流式引擎松手即出结果, 不会置位。
     */
    @Volatile private var offlineDecoding = false

    private lateinit var btnVoiceEngine: Button
    @Volatile private var voiceAircraft: Aircraft? = null
    @Volatile private var voiceSession = 0
    /** 等待二次确认的高危指令 */
    private var pendingConfirm: Match.NeedConfirm? = null

    /**
     * 语音是否允许触发**受保护**的高危指令(当前仅"飞往目标"一项)。
     *
     * **默认关闭**: 实测语音识别准确率尚未达标(小模型下"云台上仰"曾被识别成"向右"等),
     * 装机状态下一次误识别就会让飞机自主飞走。必须由使用者在确认识别稳定后手动开启。
     * 关闭期间语音仍可触发云台类安全指令, 受保护指令只提示不下发。
     *
     * **注意: 起飞/降落/返航/RTK返航 均不受本开关管辖** —— 按使用者明确要求, 这四条
     * 喊出即执行, 无二次确认也无开关拦截(见 VoiceCommandMatcher.highRisk)。
     * 因此本开关关闭时, 语音"起飞""返航"依然会真实下发, 不要误以为它能兜住全部危险动作。
     */
    private var voiceHighRiskEnabled = false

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
        // 本页现在是 App 启动后唯一的首页(AppCompatActivity, 不走 BaseActivity 的登记逻辑)。
        // 必须手动登记到 App 的活动栈: App.removeActivity 在栈空时会 System.exit(0),
        // 启动页 finish 后若不登记会直接把整个进程杀掉。
        App.getInstance().addActivity(this)
        setContentView(R.layout.activity_m3_widget_control)
        VoiceLatencyTrace.init(applicationContext)

        layoutStatus = findViewById(R.id.layout_mop_status)
        viewDot = findViewById(R.id.view_mop_dot)
        tvStatus = findViewById(R.id.tv_m3_status)
        tvStatusDetail = findViewById(R.id.tv_m3_status_detail)
        tvLog = findViewById(R.id.tv_m3_log)
        scrollLog = findViewById(R.id.scroll_m3_log)
        btnHeartbeat = findViewById(R.id.btn_m3_heartbeat)
        btnConnect = findViewById(R.id.btn_m3_connect)
        fpvWidget = findViewById(R.id.widget_m3_fpv)
        detOverlay = findViewById(R.id.diyu_det_overlay)
        btnDetect = findViewById(R.id.btn_m3_detect)
        // 检测开关: 开=发 VIS,START 并允许重连自动开启; 关=发 VIS,STOP 清框。
        btnDetect.setOnClickListener {
            detectEnabled = !detectEnabled
            if (detectEnabled) {
                val ok = M3WidgetController.sendVisionStart(1, 1)
                visionRequested = ok
                appendLog(if (ok) "已请求开启目标检测" else "开启检测失败(链路未就绪)")
            } else {
                M3WidgetController.sendVisionStop()
                visionRequested = false
                detOverlay.clear()
                appendLog("已请求关闭目标检测")
            }
            refreshDetectButton()
        }
        refreshDetectButton()
        setupDetection()

        // 建图开关: 开=MAP,START(初始化新地图); 关=MAP,STOP(载荷自动保存PCD再终止)。
        btnMap = findViewById(R.id.btn_m3_map)
        btnMapSave = findViewById(R.id.btn_m3_map_save)
        btnMap.setOnClickListener {
            mapEnabled = !mapEnabled
            if (mapEnabled) {
                val ok = M3WidgetController.sendMapStart()
                appendLog(if (ok) "已请求开启建图" else "开启建图失败(链路未就绪)")
                if (!ok) mapEnabled = false
                mapStatHandler.removeCallbacks(mapStatTick)
                mapStatHandler.postDelayed(mapStatTick, 1000L)
            } else {
                mapStatHandler.removeCallbacks(mapStatTick)
                M3WidgetController.sendMapStop()
                appendLog("已请求关闭建图(自动保存)")
            }
            refreshMapButton()
        }
        btnMapSave.setOnClickListener {
            val ok = M3WidgetController.sendMapSave()
            appendLog(if (ok) "已请求保存地图" else "保存地图失败(链路未就绪)")
        }
        M3WidgetController.setMapListener(object : M3WidgetController.MapListener {
            override fun onMapResponse(line: String) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    appendLog("建图: $line")
                    when {
                        line.startsWith("MAP,OK,START") -> { mapEnabled = true; refreshMapButton() }
                        line.startsWith("MAP,OK,STOP") -> {
                            mapEnabled = false
                            mapStatHandler.removeCallbacks(mapStatTick)
                            val n = line.substringAfterLast(",").toIntOrNull() ?: 0
                            Toast.makeText(this@M3WidgetControlActivity,
                                "建图已关闭, 自动保存 $n 点", Toast.LENGTH_SHORT).show()
                            refreshMapButton()
                        }
                        line.startsWith("MAP,OK,STAT,") -> {
                            // MAP,OK,STAT,<running>,<frames>,<points>
                            val parts = line.trim().split(",")
                            if (parts.size >= 5) {
                                mapPointCount = parts[4].toIntOrNull() ?: 0
                                refreshMapButton()
                            }
                        }
                        line.startsWith("MAP,OK,SAVE,") ->
                            Toast.makeText(this@M3WidgetControlActivity,
                                "地图已保存 ${line.substringAfterLast(",")} 点", Toast.LENGTH_SHORT).show()
                        line.startsWith("MAP,ERR") -> {
                            mapEnabled = false
                            mapStatHandler.removeCallbacks(mapStatTick)
                            refreshMapButton()
                        }
                    }
                }
            }
        })
        refreshMapButton()

        btnVoiceHold = findViewById(R.id.btn_voice_hold)
        btnVoiceContinuous = addContinuousVoiceButton()
        btnVoiceLoad = findViewById(R.id.btn_voice_load)
        btnVoiceHighRisk = findViewById(R.id.btn_voice_highrisk)
        btnVoiceEngine = findViewById(R.id.btn_voice_engine)
        barVoiceLevel = findViewById(R.id.bar_voice_level)
        tvVoiceResult = findViewById(R.id.tv_voice_result)

        applyButtonColors()
        bindActionButtons()
        bindActionBar()
        setupVoice()
        findViewById<Button>(R.id.btn_voice_ai).setOnClickListener {
            aiVoiceArmed = false
            aiPlanner.show()
        }
        pilotUi = DiyuPilotUi(this, savedInstanceState)
        VoiceLatencyTrace.event("ui.zhongke_yuyi.rcplus2.rtk_auto.start")

        // 图传: 注册相机源监听, 并立即尝试一次(飞机已连时列表可能已就绪)
        setupFpvSource()

        appendLog("页面就绪, 开始连接 MOP 通道 8888 ...")

        // 修正点1: 进入页面即连接。原实现只有浮窗服务会 connect()。
        M3WidgetController.registerStatusListener(statusListener, true)
        if (!M3WidgetController.isPayloadConnected()) {
            M3WidgetController.connect()
        }
        // 常驻: 前台服务把进程钉住, 任务被划掉后已建好的 MOP 管道仍存活,
        // 下次打开 App 直接复用, 不再重复付一次 15~25 秒的首包协商(预热)
        M3MopKeepAliveService.start(this)
        refreshHeartbeatButton()
    }

    /** 注册相机源监听并做一次即时设置, 避免图传停留在 NOT_SUPPORTED */
    /** M400 机身没有云台相机, 只能看 FPV; M4E 仍使用主相机 */
    private fun isMatrice400(): Boolean =
        AiriaDroneController.getProductType() == ProductType.DJI_MATRICE_400

    private fun setupFpvSource() {
        try {
            val mgr = MediaDataCenter.getInstance().cameraStreamManager
            mgr.addAvailableCameraUpdatedListener(cameraUpdatedListener)
            appendLog("图传: 已注册相机源监听")
        } catch (e: Throwable) {
            appendLog("图传: 注册相机源监听失败 ${e.message}")
        }
        // 立即尝试: M400 无相机只能取 FPV; M4E/其它仍按主相机 LEFT_OR_MAIN, 监听回调后按真实列表再校正
        val initial = if (isMatrice400()) ComponentIndexType.FPV else ComponentIndexType.LEFT_OR_MAIN
        fpvWidget.updateVideoSource(initial)
        appendLog("图传: 初始相机源 $initial (机型=${AiriaDroneController.getProductType()})")
    }

    private fun applyFpvSource(list: List<ComponentIndexType>?) {
        if (isMatrice400()) {
            // M400 只有 FPV, 不走相机源选择逻辑
            fpvWidget.updateVideoSource(ComponentIndexType.FPV)
            appendLog("图传: M400 仅 FPV, 相机源设为 FPV (可用${list?.size ?: 0}路)")
            return
        }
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
            stopContinuousVoice()
            appendLog("手动断开 MOP")
            M3WidgetController.disconnect()
            // 用户明确不要链路时才撤销常驻, 否则进程会一直保留
            M3MopKeepAliveService.stop(this)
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
        findViewById<Button>(R.id.btn_m3_track)?.setOnClickListener {
            startActivity(Intent(this, M3TrackActivity::class.java))
        }
        findViewById<Button>(R.id.btn_m3_upgrade)?.setOnClickListener { onUpgradeClicked() }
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

    // ==================== 检测框(载荷检测 + App 自绘) ====================

    /**
     * 接线检测: 注册快照监听 + 链路就绪后请求载荷开启检测。
     *
     * 为什么监听状态而不是直接发 VIS,START: 拉流要等 MOP 预热完成(约 24 秒),
     * 预热期间发指令载荷收不到。故在 CONNECTED 时才下发, 且用 visionRequested
     * 去重 —— 状态回调会多次触发, 重复下发无意义。
     */
    private fun setupDetection() {
        M3WidgetController.setDetectionListener(object : M3WidgetController.DetectionListener {
            override fun onDetection(s: DetectionOverlay.Snapshot) {
                // 收包线程 -> 只做快照替换与 postInvalidate, 不碰其他 UI
                detOverlay.update(s)
            }
        })

        // 载荷 1Hz 上报的 RTK 星数与解状态 -> 刷新顶部状态栏已有的 RTK 文本。
        // 为什么不用 MSDK 自己读: 载荷订阅的 POSITION_FUSED 已含星数, 走 MOP
        // 一条约 20B 可忽略, 且与 Pilot 看到的是同一份飞机数据。
        // 注意: DiyuPilotUi 内的 DiyuNetworkRtkAutoStart 也在写同一个 TextView
        // (它显示"RTK 待配置/就绪"等文案)。这里只在**拿到载荷上报**时覆盖为
        // 带星数的文案, 保留它的点击跳转设置能力。
        M3WidgetController.setRtkListener(object : M3WidgetController.RtkListener {
            override fun onRtkStatus(st: M3WidgetController.RtkStatus) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val v = findViewById<android.widget.TextView>(R.id.diyu_rtk_signal)
                        ?: return@runOnUiThread
                    val quality = when {
                        st.fixed -> "FIX"
                        st.solution > 0 -> "S$st.solution"
                        else -> "无解"
                    }
                    v.text = "星${st.satellites} $quality"
                    v.contentDescription =
                        "可见卫星 ${st.satellites} 颗，解状态 $quality，网络状态 ${st.netState}"
                    v.setTextColor(
                        when {
                            st.fixed -> android.graphics.Color.parseColor("#4CAF50")
                            st.satellites > 0 -> android.graphics.Color.parseColor("#FFB300")
                            else -> android.graphics.Color.parseColor("#B8C3CF")
                        }
                    )
                }
            }
        })

        M3WidgetController.registerStatusListener(object : M3WidgetController.StatusListener {
            override fun onStatusChanged(state: ConnState, detail: String) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (state == ConnState.CONNECTED) {
                        // 尊重用户开关: 关掉检测后重连也不自动开启。
                        if (detectEnabled && !visionRequested) {
                            visionRequested = true
                            // M4E: 挂载位 1(=PAYLOAD_PORT_NO1), 码流源必须用机型专用值
                            // DJI_LIVEVIEW_CAMERA_SOURCE_M4E_VIS=1(可见光)。
                            // 传 DEFAULT(0) 会被拒: 实测 StartImageStream rc=0xE0 参数无效。
                            val ok = M3WidgetController.sendVisionStart(1, 1)
                            appendLog(if (ok) "已请求开启目标检测" else "开启检测失败(链路未就绪)")
                            if (!ok) visionRequested = false
                            refreshDetectButton()
                        }
                    } else {
                        // 断链: 清框并允许重连后再次请求
                        visionRequested = false
                        detOverlay.clear()
                    }
                }
            }
        }, true)
    }

    // ==================== 载荷程序升级 ====================

    /**
     * 升级包固定路径。用固定路径而非文件选择器: 遥控器上翻目录很麻烦,
     * 且升级包本就由 adb push 放到约定位置, 固定路径更少误操作。
     * 放 /sdcard 根目录, 无需额外存储权限(应用已有外部存储读写)。
     */
    private val upgradeBinPath = "/sdcard/m3_payload.bin"

    /** 升级进行中标志: 用于按钮禁用与飞行入口互斥。 */
    @Volatile private var upgrading = false

    private fun onUpgradeClicked() {
        if (upgrading) {
            appendLog("升级正在进行, 请等待完成")
            return
        }
        if (!M3WidgetController.isPayloadConnected()) {
            appendLog("升级失败: MOP 未连接, 请先连接并等预热完成")
            return
        }
        val bin = java.io.File(upgradeBinPath)
        if (!bin.isFile || bin.length() <= 0) {
            appendLog("升级失败: 未找到升级包 $upgradeBinPath")
            appendLog("请先推送: adb push m3_widget_gimbal $upgradeBinPath")
            return
        }
        // 二次确认: 升级会替换载荷程序, 且生效需重启载荷, 期间链路会断。
        AlertDialog.Builder(this)
            .setTitle("升级载荷程序?")
            .setMessage(
                "升级包: $upgradeBinPath\n" +
                "大小: ${bin.length() / 1024} KB\n\n" +
                "传输完成后**重启载荷程序才生效**。\n" +
                "升级期间请勿操作飞行指令。\n\n" +
                "确认飞机在地面、桨叶区域无人后继续。"
            )
            .setNegativeButton("取消", null)
            .setPositiveButton("开始升级") { _, _ -> startUpgrade(bin) }
            .show()
    }

    private fun startUpgrade(bin: java.io.File) {
        upgrading = true
        val btn = findViewById<Button>(R.id.btn_m3_upgrade)
        btn?.isEnabled = false
        btn?.text = "升级中..."
        appendLog("开始升级载荷程序(${bin.length() / 1024} KB)")
        val t0 = System.currentTimeMillis()
        Thread {
            val result = M3WidgetController.upgradePayload(bin) { msg ->
                // appendLog 直接操作 UI, 必须切回主线程
                runOnUiThread { if (!isFinishing && !isDestroyed) appendLog(msg) }
            }
            val cost = System.currentTimeMillis() - t0
            runOnUiThread {
                upgrading = false
                btn?.isEnabled = true
                btn?.text = "升级载荷"
                if (isFinishing || isDestroyed) return@runOnUiThread
                when (result) {
                    is M3Upgrader.Result.AlreadyLatest ->
                        appendLog("载荷已是同一版本, 无需升级 (耗时 ${cost}ms)")
                    is M3Upgrader.Result.Success -> {
                        appendLog("升级传输完成, 耗时 ${cost / 1000}.${(cost % 1000) / 100} 秒")
                        appendLog("请重启载荷程序使新程序生效")
                    }
                    is M3Upgrader.Result.Failed ->
                        appendLog("升级失败: ${result.reason} (耗时 ${cost}ms)")
                }
            }
        }.apply { isDaemon = true; name = "m3-upgrade"; start() }
    }

    // ==================== 语音 ====================

    private fun addContinuousVoiceButton(): Button =
        findViewById(R.id.btn_voice_continuous)

    private fun armAiDictation(): Boolean {
        if (!btnVoiceHold.isEnabled || speechEngine?.isRecognizing() == true || continuousVoice != null) {
            Toast.makeText(this, "请先就绪语音引擎并停止当前录音", Toast.LENGTH_SHORT).show()
            return false
        }
        aiVoiceArmed = true
        pendingConfirm = null
        tvVoiceResult.text = "AI 录入：按住说话，松手预览文字"
        return true
    }

    private fun submitAiStep(step: M3AiStep, report: (Boolean, String) -> Unit): Boolean {
        if (!M3WidgetController.isPayloadConnected() || voiceFlight.hasPendingAction) return false
        if (step == M3AiStep.STATUS) {
            M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.VOICE_LATEST, listOf("STATUS")) { result ->
                runOnUiThread {
                    val message = when (result) {
                        is M3TrackProtocol.TrackResult.Ok -> "载荷状态：" + result.fields.drop(1).joinToString(" · ")
                        is M3TrackProtocol.TrackResult.Error -> "查询失败：" + result.code
                        else -> "未收到有效的载荷状态回执。"
                    }
                    report(result is M3TrackProtocol.TrackResult.Ok, message)
                }
            }
        } else {
            val action = VoiceFlightAction.valueOf(step.name)
            val role = if (step == M3AiStep.DEPART) voiceAircraft?.number else null
            if (step == M3AiStep.DEPART && role !in 1..3) {
                Toast.makeText(this, "请先长按引擎按钮设置本机为 1～3 号机", Toast.LENGTH_SHORT).show()
                return false
            }
            voiceFlight.submit(action, role, report)
        }
        return true
    }

    private fun setupVoice() {
        // 读取上次选择的引擎, 保证重启后一致。
        // 默认 [DEFAULT_ENGINE_KIND] = SenseVoice(用户确认其准确率最合适);
        // 兼容旧版本的布尔键 use_sherpa: 老用户升级后不至于被重置。
        val pref = getSharedPreferences("voice_pref", MODE_PRIVATE)
        val aircraftNumber = pref.getInt(VOICE_AIRCRAFT_NUMBER, 0)
        voiceAircraft = Aircraft.entries.firstOrNull { it.number == aircraftNumber }
        // M400 在本机队中固定作为 3 号机: 从未设置过机号的遥控器直接落到 3 号机,
        // 使 "3号机升高/出发" 这类带机号的口令能在 M400 上生效。
        // 已显式设置过机号的仍以用户选择为准(长按引擎按钮可改)。
        if (voiceAircraft == null && isMatrice400()) {
            voiceAircraft = Aircraft.THREE
            appendLog("语音: M400 默认使用 3 号机")
        }
        if (pref.getInt("phrase200_migration", 0) < 1) {
            pref.edit().putString("engine_kind", VoiceEngineKind.SENSEVOICE.name)
                .putInt("phrase200_migration", 1).apply()
        }
        val saved = pref.getString("engine_kind", null)
        engineKind = if (saved != null) {
            // valueOf 对未知/脏值会抛异常, 用 runCatching 兜底回退默认值
            runCatching { VoiceEngineKind.valueOf(saved) }.getOrDefault(DEFAULT_ENGINE_KIND)
        } else if (pref.getBoolean("use_sherpa", false)) {
            VoiceEngineKind.SHERPA
        } else {
            DEFAULT_ENGINE_KIND
        }
        Log.i(TAG, "voice engine restored: $engineKind (legacy use_sherpa=${pref.getBoolean("use_sherpa", false)})")
        createEngine()
        refreshVoiceInputButtons()
        btnVoiceContinuous.setOnClickListener { toggleContinuousVoice() }

        btnVoiceEngine.setOnClickListener { toggleEngine() }
        btnVoiceEngine.setOnLongClickListener {
            chooseVoiceAircraft()
            true
        }
        btnVoiceLoad.setOnClickListener { loadModel() }

        // 语音高危指令开关: 默认关闭, 需用户主动开启并二次确认
        btnVoiceHighRisk.setOnClickListener {
            if (!voiceHighRiskEnabled) {
                AlertDialog.Builder(this)
                    .setTitle("开启语音高危指令?")
                    .setMessage("开启后, 语音说出\"飞往目标\"会真实下发执行。\n\n" +
                        "语音识别存在误识别可能, 误触发后果严重。请确认识别稳定后再开启。\n\n" +
                        "注意: \"起飞\"\"降落\"\"返航\"\"RTK返航\"不受本开关管辖, " +
                        "无论开关状态如何, 语音喊出即直接执行。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("我已了解, 开启") { _, _ ->
                        voiceHighRiskEnabled = true
                        refreshHighRiskButton()
                        appendLog("语音: 高危指令开关已【开启】")
                        Toast.makeText(this, "语音高危指令已开启", Toast.LENGTH_LONG).show()
                    }
                    .show()
            } else {
                voiceHighRiskEnabled = false
                refreshHighRiskButton()
                appendLog("语音: 高危指令开关已【关闭】")
            }
        }
        refreshHighRiskButton()

        // 按住说话: DOWN 开始录音, UP/CANCEL 停止。
        btnVoiceHold.setOnTouchListener { _, ev ->
            if (continuousVoice != null) return@setOnTouchListener true
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startListening()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    stopListening(cancelled = ev.actionMasked == MotionEvent.ACTION_CANCEL && voiceAircraft != null)
                    true
                }
                else -> false
            }
        }

        // 进入页面即异步加载模型, 省去手动点击
        if (hasRecordPermission()) loadModel() else requestRecordPermission()
    }

    private fun chooseVoiceAircraft() {
        if (continuousVoice != null) {
            Toast.makeText(this, "请先停止持续语音", Toast.LENGTH_SHORT).show()
            return
        }
        if (speechEngine?.isRecognizing() == true || offlineDecoding) {
            Toast.makeText(this, "请等本次语音识别结束", Toast.LENGTH_SHORT).show()
            return
        }
        val choices = listOf(null) + Aircraft.entries
        val labels = choices.map { it?.label ?: "单机" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("本机编号")
            .setSingleChoiceItems(labels, choices.indexOf(voiceAircraft)) { dialog, index ->
                voiceAircraft = choices[index]
                voiceSession++
                pendingConfirm = null
                getSharedPreferences("voice_pref", MODE_PRIVATE).edit()
                    .putInt(VOICE_AIRCRAFT_NUMBER, voiceAircraft?.number ?: 0)
                    .apply()
                refreshEngineButton()
                appendLog("语音: 本机设为${labels[index]}")
                dialog.dismiss()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun hasRecordPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestRecordPermission() {
        appendLog("语音: 需要录音权限")
        tvVoiceResult.text = "语音: 需要录音权限"
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2001)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2001) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                appendLog("语音: 录音权限已授予, 开始加载模型")
                loadModel()
            } else {
                appendLog("语音: 录音权限被拒绝, 语音不可用")
                tvVoiceResult.text = "语音: 无录音权限"
                refreshVoiceInputButtons()
            }
        }
    }

    private fun refreshHighRiskButton() {
        btnVoiceHighRisk.text = if (voiceHighRiskEnabled) "高危:开" else "高危:关"
        // 开启用醒目红色, 提醒当前处于危险模式
        btnVoiceHighRisk.backgroundTintList =
            tint(if (voiceHighRiskEnabled) Color.parseColor("#C5221F") else Color.parseColor("#5F6368"))
    }

    /** 检测开关外观: 开=绿(与"已连接"同语义), 关=灰。 */
    private fun refreshDetectButton() {
        btnDetect.text = if (detectEnabled) "目标检测:开" else "目标检测:关"
        btnDetect.backgroundTintList =
            tint(if (detectEnabled) Color.parseColor("#137333") else Color.parseColor("#5F6368"))
    }

    private fun refreshMapButton() {
        btnMap.text = if (mapEnabled) "建图:开 ${mapPointCount}点" else "建图:关"
        btnMap.backgroundTintList =
            tint(if (mapEnabled) Color.parseColor("#1A73E8") else Color.parseColor("#5F6368"))
    }

    private fun loadModel() {
        val eng = speechEngine ?: return
        if (eng.isModelReady() || modelLoading) return
        modelLoading = true
        btnVoiceLoad.isEnabled = false
        refreshVoiceInputButtons()
        // 文案如实说明加载耗时, 否则用户以为卡死:
        // Vosk 小模型秒级/大模型 10~20 秒, sherpa 流式 int8 约 1~3 秒,
        // SenseVoice 离线约 239MB, 在遥控器上需数秒(明显慢于流式模型)
        tvVoiceResult.text = if (engineKind == VoiceEngineKind.SENSEVOICE) {
            "语音: SenseVoice 离线模型(239MB)加载中, 需数秒..."
        } else {
            "语音: ${eng.engineName} 模型加载中..."
        }
        appendLog("语音: 开始加载模型 [${eng.engineName}]")
        // 模型加载涉及文件IO与native初始化, 必须放子线程, 否则阻塞主线程导致ANR
        Thread {
            val t0 = System.currentTimeMillis()
            val ok = eng.loadModel(VoiceCommandMatcher.grammarWords)
            val cost = System.currentTimeMillis() - t0
            runOnUiThread {
                if (speechEngine !== eng || isDestroyed) {
                    eng.release()
                    return@runOnUiThread
                }
                modelLoading = false
                btnVoiceLoad.isEnabled = true
                refreshVoiceInputButtons()
                if (ok) {
                    tvVoiceResult.text = "语音: 就绪 (${eng.engineName}·${eng.modelDesc})"
                    appendLog("语音: ${eng.engineName} 加载成功 [${eng.modelDesc}] 耗时${cost}ms 路径=${eng.modelPath}")
                } else {
                    tvVoiceResult.text = "语音: ${eng.engineName} 模型加载失败"
                    appendLog("语音: ${eng.engineName} 模型加载失败(耗时${cost}ms), 请检查模型目录是否就位")
                }
            }
        }.apply { isDaemon = true; name = "model-load"; start() }
    }

    /** 按 [engineKind] 创建对应引擎实例(切换时先释放旧的) */
    private fun createEngine() {
        speechEngine?.release()
        speechEngine = when (engineKind) {
            VoiceEngineKind.VOSK -> SpeechEngine(this)
            VoiceEngineKind.SHERPA -> SherpaEngine(this)
            VoiceEngineKind.SENSEVOICE -> SenseVoiceEngine(this)
        }
        refreshEngineButton()
    }

    /**
     * 引擎切换: 三态循环 Vosk → sherpa → SenseVoice → Vosk。
     * 录音中或解码中禁止切换, 否则重建引擎会打断当前采集, 或让离线解码的原生对象被提前释放。
     */
    private fun toggleEngine() {
        if (continuousVoice != null) {
            Toast.makeText(this, "请先停止持续语音", Toast.LENGTH_SHORT).show()
            return
        }
        if (modelLoading) {
            Toast.makeText(this, "请等模型加载完成", Toast.LENGTH_SHORT).show()
            return
        }
        val eng = speechEngine
        if (eng?.isRecognizing() == true) {
            Toast.makeText(this, "正在识别, 请松开后再切换引擎", Toast.LENGTH_SHORT).show()
            return
        }
        if (offlineDecoding) {
            Toast.makeText(this, "离线模型正在解码, 请稍候再切换", Toast.LENGTH_SHORT).show()
            return
        }
        val next = engineKind.next()
        voiceSession++
        engineKind = next
        getSharedPreferences("voice_pref", MODE_PRIVATE).edit()
            .putString("engine_kind", next.name)
            .apply()
        appendLog("语音: 切换引擎 → ${next.logName}")
        // SenseVoice 模型约 239MB, 加载耗时明显长于另两者, 先给用户预期
        if (next == VoiceEngineKind.SENSEVOICE) {
            Toast.makeText(this, "SenseVoice 离线模型约 239MB, 加载需数秒, 请耐心等待", Toast.LENGTH_LONG).show()
        }
        createEngine()
        // 切换后旧模型已随 release 卸载, 需重新加载
        refreshVoiceInputButtons()
        tvVoiceResult.text = "语音: 引擎已切换, 加载中..."
        if (hasRecordPermission()) loadModel()
    }

    private fun refreshEngineButton() {
        val aircraftLabel = voiceAircraft?.label ?: "单机"
        btnVoiceEngine.text = "${engineKind.btnLabel} · $aircraftLabel"
        btnVoiceEngine.contentDescription = "${engineKind.btnLabel}，本机$aircraftLabel。长按设置本机编号"
        // Vosk 绿 / sherpa 蓝 / SenseVoice 橙, 一眼区分当前引擎
        btnVoiceEngine.backgroundTintList = tint(Color.parseColor(engineKind.btnColor))
    }

    private fun refreshVoiceInputButtons() {
        val input = continuousVoice
        val listening = input?.isListening == true
        val ready = input == null && !modelLoading &&
            speechEngine?.isModelReady() == true && hasRecordPermission()
        btnVoiceHold.isEnabled = ready
        btnVoiceContinuous.isEnabled = listening || ready
        btnVoiceContinuous.isSelected = listening
        btnVoiceContinuous.text = if (listening) "停止语音" else "持续说话"
        btnVoiceContinuous.backgroundTintList = tint(if (listening) colorDanger else colorFlight)
    }

    private fun toggleContinuousVoice() {
        if (aiVoiceArmed) {
            Toast.makeText(this, "AI 录入请使用按住说话，或打开 AI 规划取消", Toast.LENGTH_SHORT).show()
            return
        }
        if (continuousVoice != null) {
            stopContinuousVoice()
            return
        }
        val engine = speechEngine ?: return
        if (!engine.isModelReady() || modelLoading) return
        if (!hasRecordPermission()) { requestRecordPermission(); return }
        if (engine.isRecognizing()) {
            Toast.makeText(this, "请等本次语音识别结束", Toast.LENGTH_SHORT).show()
            return
        }

        val words = if (voiceAircraft == null) VoiceCommandMatcher.grammarWords
            else VoiceCommandMatcher.multiAircraftWords + VoiceFlightMatcher.hints
        val session = ++voiceSession
        pendingConfirm = null
        offlineDecoding = false
        val listener = object : ContinuousVoiceInput.Listener {
            override fun onLevel(level: Float) = runOnUiThread {
                if (session == voiceSession && continuousVoice?.isListening == true) {
                    barVoiceLevel.progress = (level * 100).toInt().coerceIn(0, 100)
                }
            }

            override fun onResult(text: String) = runOnUiThread {
                if (session == voiceSession && continuousVoice?.isListening == true &&
                    !isFinishing && !isDestroyed) {
                    handleVoiceText(text, continuous = true)
                }
            }

            override fun onError(message: String) = runOnUiThread {
                if (session != voiceSession || isFinishing || isDestroyed) return@runOnUiThread
                voiceSession++
                pendingConfirm = null
                tvVoiceResult.text = "语音: $message"
                appendLog("语音: $message")
                refreshVoiceInputButtons()
            }

            override fun onClosed() = runOnUiThread {
                continuousVoice = null
                M3WidgetController.setKeywordListening(false)
                if (speechEngine === engine) {
                    barVoiceLevel.progress = 0
                    refreshVoiceInputButtons()
                } else {
                    // 页面销毁时等后台解码退出，再释放模型。
                    engine.release()
                }
            }
        }
        val input = ContinuousVoiceInput({ engine.decodeUtterance(it, words) }, listener)
        continuousVoice = input
        M3WidgetController.setKeywordListening(true)
        refreshVoiceInputButtons()
        tvVoiceResult.text = "持续语音：整句识别，连续安静200ms后发送识别"
        appendLog("语音: 整句持续收音已开启，静音断句200ms")
        VoiceLatencyTrace.event("asr.phrase200.start engine=${engine.engineName}")
        input.start()
    }

    private fun stopContinuousVoice() {
        if (continuousVoice?.stop() != true) return
        M3WidgetController.setKeywordListening(false)
        voiceSession++
        pendingConfirm = null
        barVoiceLevel.progress = 0
        refreshVoiceInputButtons()
        tvVoiceResult.text = "语音: 持续收音已停止"
        appendLog("语音: 持续收音已停止")
    }

    private fun startListening() {
        val eng = speechEngine ?: return
        if (!eng.isModelReady()) {
            appendLog("语音: 模型未就绪")
            Toast.makeText(this, "模型未就绪, 请先加载", Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasRecordPermission()) { requestRecordPermission(); return }
        if (eng.isRecognizing()) {
            appendLog("语音: 正在识别，请等待本次结果")
            return
        }

        val session = ++voiceSession
        val aircraft = voiceAircraft
        val aiDictation = aiVoiceArmed
        aiVoiceArmed = false

        btnVoiceHold.text = if (aiDictation) "松开预览" else "松开发送"
        btnVoiceHold.backgroundTintList = tint(Color.parseColor("#C5221F"))
        barVoiceLevel.progress = 0
        tvVoiceResult.text = "语音: 聆听中..."
        // 每次开始录音前复位, 避免上次离线解码的"识别中…"状态残留到本次
        offlineDecoding = false
        appendLog("语音: 开始录音")

        val callback = object : AsrEngine.Callback {
            override fun onPartial(text: String) {
                // 仅流式引擎会回调(离线 SenseVoice 非自回归, 无中间结果)
                if (text.isNotEmpty()) runOnUiThread {
                    if (session == voiceSession) tvVoiceResult.text = "语音: …$text"
                }
            }
            override fun onResult(text: String) {
                runOnUiThread {
                    if (session != voiceSession || isFinishing || isDestroyed) return@runOnUiThread
                    offlineDecoding = false
                    if (aiDictation) {
                        tvVoiceResult.text = "AI 录入：核对文字后生成计划"
                        aiPlanner.show(text)
                    } else {
                        handleVoiceText(text)
                    }
                }
            }
            override fun onError(msg: String) {
                runOnUiThread {
                    if (session != voiceSession) return@runOnUiThread
                    offlineDecoding = false
                    tvVoiceResult.text = "语音: 错误"
                    appendLog("语音: 错误 $msg")
                }
            }
            override fun onLevel(level: Float) {
                barVoiceLevel.progress = (level * 100).toInt().coerceIn(0, 100)
            }
            override fun onDiagnostics(info: AsrEngine.DiagInfo) {
                // 诊断信息上屏: 识别失败时据此区分是"没录到人声"、"削波"还是"词表不匹配"
                runOnUiThread {
                    appendLog(
                        "语音诊断: 时长${info.durationMs}ms 人声${info.voicedMs}ms " +
                        "原始峰值${info.rawPeak} 增益${"%.1f".format(info.finalGain)}x " +
                        "增益后峰值${info.gainPeak} 削波${info.clippedSamples}/${info.sampleCount}"
                    )
                    if (info.voicedMs < 150) {
                        appendLog("  提示: 人声过短(${info.voicedMs}ms), 可能没采到声音")
                    }
                    if (info.clippedSamples > info.sampleCount / 20) {
                        appendLog("  提示: 削波比例偏高, 说明音量过大或增益过高")
                    }
                    if (info.alternatives.isNotEmpty()) {
                        appendLog("  候选: ${info.alternatives}")
                    }
                }
            }
        }
        when {
            aiDictation && eng is SpeechEngine -> eng.startFullUtterance(callback)
            aiDictation -> eng.start(emptyList(), callback)
            aircraft == null -> eng.start(VoiceCommandMatcher.grammarWords, callback)
            eng is SpeechEngine -> eng.startFullUtterance(callback)
            else -> eng.start(VoiceCommandMatcher.multiAircraftWords + VoiceFlightMatcher.hints, callback)
        }
    }

    private fun stopListening(cancelled: Boolean = false) {
        if (cancelled) {
            voiceSession++
            pendingConfirm = null
            offlineDecoding = false
        }
        val eng = speechEngine
        // 顺序关键: 先 stop() 再查 isRecognizing()。
        // 离线引擎的 isRecognizing() 覆盖"录音中或解码中", 松手后若仍为 true,
        // 说明确实进入了整段解码, 才需要提示; 若 start() 当初被拒(快速连按/模型未加载),
        // 此刻为 false, **绝不能**置标志 —— 否则解码永不发生, 标志无人清除,
        // 界面会永久卡在"识别中…"且无法再切换引擎。
        eng?.stop()
        if (cancelled) {
            tvVoiceResult.text = "语音: 已取消"
        } else if (engineKind == VoiceEngineKind.SENSEVOICE && eng?.isRecognizing() == true) {
            offlineDecoding = true
            tvVoiceResult.text = "语音: 识别中…(离线模型解码, 约1~2秒)"
            appendLog("语音: 松手, 等待 SenseVoice 整段解码")
        }
        btnVoiceHold.text = "按住说话"
        btnVoiceHold.backgroundTintList = tint(Color.parseColor("#137333"))
    }

    /** 识别文本 → 匹配指令 → 高危二次确认 → 下发 */
    private fun handleVoiceText(text: String, continuous: Boolean = false) {
        if (text.isBlank()) {
            tvVoiceResult.text = "语音: 未识别到内容"
            return
        }
        appendLog("语音识别: \"$text\"")
        VoiceLatencyTrace.event("asr.phrase200.result text=$text")
        val aircraft = voiceAircraft
        val script = VoiceFlightMatcher.match(text)
        if (script != null) {
            pendingConfirm = null
            when {
                aircraft == null -> {
                    tvVoiceResult.text = "语音: 请先长按引擎按钮设置本机编号"
                    appendLog("语音脚本: 当前未设置本机编号")
                }
                script.target != null && script.target != aircraft -> {
                    tvVoiceResult.text = "语音: 本句呼叫${script.target.label}"
                    appendLog("语音脚本: 本句呼叫${script.target.label}，本机${aircraft.label}保持当前状态")
                }
                else -> {
                    if (script.corrected) appendLog("语音脚本: 近音匹配「$text」→「${script.target?.label ?: script.action.label}」")
                    voiceFlight.submit(script.action)
                }
            }
            return
        }
        if (VoiceFlightMatcher.isReturnHome(text)) {
            pendingConfirm = null
            tvVoiceResult.text = "语音: 执行「返航」"
            VoiceLatencyTrace.event("voice.return_home phrase=true")
            dispatchAction(WidgetAction.GO_HOME, "语音")
            return
        }
        val match = if (continuous || aircraft != null) {
            VoiceCommandMatcher.matchForAircraft(text, aircraft, pendingConfirm)
        } else {
            VoiceCommandMatcher.match(text, pendingConfirm?.action)
        }
        when (val m = match) {
            is Match.Execute -> {
                pendingConfirm = null
                // 拼音模糊命中时明确标注, 便于现场确认方案A(同音字纠正)是否生效
                if (m.fuzzy) {
                    appendLog("语音: 拼音纠正命中 —— 听到\"$text\" → 指令「${m.action.label}」(词表别名:${m.matchedAlias})")
                }
                // 语音触发受保护指令的安全护栏: 开关关闭时只提示不下发。
                // 注意 TAKEOFF/LANDING 已不在 highRisk 内(喊出即执行), 不会走到这里。
                if (VoiceCommandMatcher.isHighRisk(m.action) && !voiceHighRiskEnabled) {
                    tvVoiceResult.text = "语音: 「${m.action.label}」已拦截(高危未开启)"
                    appendLog("语音: 拦截高危指令 [${m.action.label}] —— 语音高危开关未开启, 未下发")
                    Toast.makeText(this, "高危指令「${m.action.label}」已被拦截。如需语音触发, 请点\"高危\"按钮开启", Toast.LENGTH_LONG).show()
                    return
                }
                tvVoiceResult.text = "语音: 执行「${m.action.label}」"
                val from = if (aircraft == null) "语音" else "语音·${m.target?.label ?: "全体"}"
                dispatchAction(m.action, from)
            }
            is Match.NeedConfirm -> {
                if (m.fuzzy) {
                    appendLog("语音: 拼音纠正命中 —— 听到\"$text\" → 指令「${m.action.label}」(词表别名:${m.matchedAlias})")
                }
                // 高危指令即使需确认, 也先过开关
                if (!voiceHighRiskEnabled) {
                    tvVoiceResult.text = "语音: 「${m.action.label}」已拦截(高危未开启)"
                    appendLog("语音: 拦截高危指令 [${m.action.label}] —— 语音高危开关未开启")
                    Toast.makeText(this, "高危指令「${m.action.label}」已被拦截(高危开关未开启)", Toast.LENGTH_LONG).show()
                    return
                }
                pendingConfirm = m
                val prefix = m.target?.label.orEmpty()
                tvVoiceResult.text = "语音: 确认执行「${m.action.label}」? 说\"${prefix}确认\"或\"${prefix}取消\""
                appendLog("语音: 高危指令待确认 [${m.action.label}]")
                Toast.makeText(this, "高危指令「${m.action.label}」, 请说\"${prefix}确认\"执行", Toast.LENGTH_LONG).show()
            }
            is Match.ConfirmWord -> {
                val act = pendingConfirm?.action
                pendingConfirm = null
                if (m.confirmed && act != null) {
                    if (!voiceHighRiskEnabled) {
                        tvVoiceResult.text = "语音: 「${act.label}」已拦截(高危未开启)"
                        appendLog("语音: 确认阶段拦截高危指令 [${act.label}]")
                        return
                    }
                    tvVoiceResult.text = "语音: 已确认, 执行「${act.label}」"
                    dispatchAction(act, "语音确认")
                } else {
                    tvVoiceResult.text = "语音: 已取消"
                    appendLog("语音: 用户取消待确认指令")
                }
            }
            is Match.OtherAircraft -> {
                pendingConfirm = null
                tvVoiceResult.text = "语音: 指令发给${m.target.label}"
                appendLog("语音: 本机${aircraft?.label}，略过${m.target.label}的指令")
            }
            is Match.None -> {
                tvVoiceResult.text = "语音: 未匹配「$text」"
                appendLog("语音: \"$text\" 未匹配任何指令")
            }
            Match.Empty -> {
                tvVoiceResult.text = "语音: 未识别到内容"
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::pilotUi.isInitialized) pilotUi.onResume()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::pilotUi.isInitialized) pilotUi.enterFullscreen()
    }

    override fun onBackPressed() {
        if (::pilotUi.isInitialized && pilotUi.handleBack()) return
        super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::pilotUi.isInitialized) pilotUi.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onLowMemory() {
        if (::pilotUi.isInitialized) pilotUi.onLowMemory()
        super.onLowMemory()
    }

    override fun onPause() {
        if (::pilotUi.isInitialized) pilotUi.onPause()
        stopContinuousVoice()
        super.onPause()
    }

    override fun onStop() {
        if (voiceAircraft != null && continuousVoice == null) stopListening(cancelled = true)
        super.onStop()
    }

    /** 语音与按钮共用的下发入口 */
    private fun dispatchAction(action: WidgetAction, from: String) {
        if (action.isFlightCommand) voiceFlight.close()
        val via = if (M3WidgetController.isPayloadConnected()) "MOP" else "Widget兜底"
        appendLog("[$from·${action.label}] 发送中 ($via)")
        M3WidgetController.sendWidgetAction(action) { ok, msg ->
            runOnUiThread {
                appendLog(if (ok) "[$via] OK $msg" else "[$via] FAIL $msg")
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        if (::pilotUi.isInitialized) pilotUi.onDestroy()
        voiceFlight.dispose()
        stopContinuousVoice()
        val engine = speechEngine
        speechEngine = null
        if (continuousVoice == null) engine?.release()
        M3WidgetController.registerStatusListener(statusListener, false)
        // 检测监听必须注销: 它持有 detOverlay(进而持有本 Activity),
        // 不注销会让页面销毁后仍被收包线程引用 -> 泄漏且可能崩。
        M3WidgetController.setDetectionListener(null)
        // RTK 监听同理: 回调里 findViewById 持有本 Activity, 必须注销。
        M3WidgetController.setRtkListener(null)
        M3WidgetController.setMapListener(null)
        mapStatHandler.removeCallbacks(mapStatTick)
        runCatching {
            MediaDataCenter.getInstance().cameraStreamManager
                .removeAvailableCameraUpdatedListener(cameraUpdatedListener)
        }
        // 注意: 不断开 MOP, 浮窗模式与后台链路可能仍在使用; 由用户显式点"断开"
        App.getInstance().removeActivity(this)
        super.onDestroy()
    }
}
