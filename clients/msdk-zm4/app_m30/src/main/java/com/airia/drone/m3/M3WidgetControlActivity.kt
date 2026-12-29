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
import dji.sdk.keyvalue.value.common.CameraLensType
import dji.v5.et.*
import dji.v5.ux.visualcamera.zoom.FocalZoomWidget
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
        SENSEVOICE("引擎:SenseVoice", "#B06000", "SenseVoice(离线大模型)"),
        TENCENT("引擎:腾讯", "#7B1FA2", "腾讯云实时识别(在线)");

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
    private var networkInfoDialog: AlertDialog? = null

    // ---- 检测框叠加(自旧版移植) ----
    private lateinit var detOverlay: DetectionOverlay
    private lateinit var btnDetect: Button
    /** 是否已请求载荷开启检测, 避免每次状态变化都重复下发 VIS,START。 */
    @Volatile private var visionRequested = false
    /** 用户的检测开关意愿。默认开; 关掉后即使重连也不自动开启。 */
    @Volatile private var detectEnabled = true

    // ---- 建图(三维重建)开关(自旧树移植) ----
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

    // ---- 数据录制(IMU/RTK/姿态/点云时标, 供雷达重建) ----
    private lateinit var btnRec: Button
    @Volatile private var recEnabled = false
    /** 最近一次 REC,STAT 上报的已录秒数, 显示在按钮上。 */
    @Volatile private var recElapsedSec = 0
    private val recStatHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val recStatTick = object : Runnable {
        override fun run() {
            if (recEnabled) {
                M3WidgetController.sendRecStat()
                recStatHandler.postDelayed(this, 2000L)
            }
        }
    }

    // ---- Pilot 同款相机控件: 变焦条 + 圆形快门(自带快门声) ----
    // 镜头不手动切: 倍率 1.0=广角流, >1.0 自动切变焦流(监听倍率键驱动)。
    private lateinit var focalZoomWidget: FocalZoomWidget
    private lateinit var shootPhotoWidget: dji.v5.ux.cameracore.widget.cameracapture.shootphoto.ShootPhotoWidget
    /** 当前图传相机源 */
    @Volatile private var fpvSource: ComponentIndexType = ComponentIndexType.LEFT_OR_MAIN
    private val lensHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingLens: dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType? = null
    private var lensListenerOwner: Any? = null
    /** 倍率监听当前绑在哪个相机索引; 相机源变化后要换绑, 否则变焦条驱动不了新相机 */
    @Volatile private var lensBoundCamera: ComponentIndexType? = null
    private val lensSwitchRunnable = Runnable {
        val target = pendingLens ?: return@Runnable
        pendingLens = null
        val owner = lensListenerOwner ?: return@Runnable
        dji.sdk.keyvalue.key.CameraKey.KeyCameraVideoStreamSource
            .createCamera(fpvSource)
            .set(target,
                { appendLog("镜头: 已切到 ${if (target == dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType.WIDE_CAMERA) "广角" else "变焦"}") },
                { e -> appendLog("镜头: 切换失败 ${e.errorCode()}") })
    }

    // ---- 语音 ----
    private lateinit var btnVoiceHold: Button
    private lateinit var btnVoiceContinuous: Button
    private lateinit var btnVoiceAircraftShortcut: Button
    private lateinit var btnVoiceLoad: Button
    private lateinit var btnVoiceHighRisk: Button
    private lateinit var barVoiceLevel: ProgressBar
    private lateinit var tvVoiceResult: TextView
    private var speechEngine: AsrEngine? = null
    @Volatile private var continuousVoice: ContinuousVoiceInput? = null
    private var aiVoiceArmed = false
    private val aiPlanner by lazy {
        M3AiPlanner(this, ::armAiDictation, { voiceAircraft?.label ?: "本机" }, ::submitAiStep)
    }
    private val voiceFlight by lazy {
        VoiceFlightClient { message ->
            tvVoiceResult.text = "语音脚本: $message"
            appendLog("语音脚本: $message")
        }
    }
    private var voiceGimbalDiagnostics:RouteGimbalDiagnostics?=null
    private val voiceRouteTrackListener=object:M3WidgetController.TrackEventListener {
        override fun onTrackEvent(event:M3TrackProtocol.TrackEvent) {voiceGimbalDiagnostics?.route(event.state,event.idx,event.detail)}
    }
    private val voiceRoute by lazy {
        VoiceRouteClient(
            send={verb,args,current,reply->M3WidgetController.sendTrackRequest(verb,args,current){result->runOnUiThread{if(current())reply(result)}}},
            connected={M3WidgetController.isPayloadConnected()},
            parameters={
                val key=M3TrackActivity::class.java.name.removePrefix(packageName+".")
                val pref=getSharedPreferences(key,MODE_PRIVATE)
                TrackMotionSettings.parse(listOf("route_speed" to "1.0","route_up" to "1.0","route_down" to "0.5","route_rtk_tol" to "0.3","route_gps_tol" to "0.5").map{pref.getString(it.first,it.second) ?: it.second})
            },
            beforeExecute={
                if(voiceFlight.isStopPending()){runOnUiThread{tvVoiceResult.text="语音: 停止请求尚未确认，航线未发送"};false}
                else {voiceFlight.close();true}
            },
            report={message->runOnUiThread{tvVoiceResult.text="语音航线: $message";appendLog("语音航线: $message");Log.i("VoiceRoute","VOICE_ROUTE_PTT_V1 $message")}}
        )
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
    private lateinit var btnBridgeDrone: Button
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
            if(state==ConnState.DISCONNECTED)voiceRoute.cancel()
            renderStatus(state, detail)
            // 检测(自旧版移植): 链路就绪且用户开着开关时请求开启; 断链清框。
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (state == ConnState.CONNECTED) {
                    if (detectEnabled && !visionRequested) {
                        visionRequested = true
                        // M4E: 挂载位1, 码流源必须用1(可见光), 传0会被拒 rc=0xE0
                        val ok = M3WidgetController.sendVisionStart(1, 1)
                        appendLog(if (ok) "已请求开启目标检测" else "开启检测失败(链路未就绪)")
                        if (!ok) visionRequested = false
                        refreshDetectButton()
                    }
                } else {
                    visionRequested = false
                    if (::detOverlay.isInitialized) detOverlay.clear()
                }
            }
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
        findViewById<Button>(R.id.btn_m3_network).setOnClickListener {
            if (networkInfoDialog?.isShowing != true) networkInfoDialog = M3NetworkInfoDialog.show(this)
        }
        fpvWidget = findViewById(R.id.widget_m3_fpv)

        // ---- 检测开关与叠加层(自旧版移植) ----
        detOverlay = findViewById(R.id.diyu_det_overlay)
        btnDetect = findViewById(R.id.btn_m3_detect)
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
        M3WidgetController.setDetectionListener(object : M3WidgetController.DetectionListener {
            override fun onDetection(s: DetectionOverlay.Snapshot) {
                // 收包线程 -> 只做快照替换与 postInvalidate
                detOverlay.update(s)
            }
        })
        // 任务中点选人员框 → 确认 → 跳跟踪页接管(FOLLOW_START 换目标 + 心跳续租都在跟踪页)。
        detOverlay.onBoxTap = { b, s ->
            if (!isFinishing && !isDestroyed) {
                AlertDialog.Builder(this)
                    .setTitle("跟踪这个人？")
                    .setMessage("目标 #${b.id} · 置信度 ${b.conf}%\n确认后进入跟踪页，按当前参数开始跟踪；跟踪中再点其他框可换目标。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("跟踪") { _, _ ->
                        startActivity(Intent(this, VisualFollowActivity::class.java)
                            .putExtra("follow_epoch", s.epoch)
                            .putExtra("follow_id", b.id))
                    }
                    .show()
            }
        }

        // RTK 顶栏只由 DiyuTopBar 的 DJI MSDK 状态源更新。
        // 不在这里用 MOP/PSDK 1Hz 状态覆盖，避免两路异步状态争写造成闪跳。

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

        // 录制开关: 开=REC,START(载荷自动联动建图); 关=REC,STOP(自动导出点云)。
        btnRec = findViewById(R.id.btn_m3_rec)
        btnRec.setOnClickListener {
            recEnabled = !recEnabled
            if (recEnabled) {
                val ok = M3WidgetController.sendRecStart()
                appendLog(if (ok) "已请求开始录制" else "开始录制失败(链路未就绪)")
                if (!ok) recEnabled = false
                recStatHandler.removeCallbacks(recStatTick)
                recStatHandler.postDelayed(recStatTick, 1000L)
            } else {
                recStatHandler.removeCallbacks(recStatTick)
                M3WidgetController.sendRecStop()
                appendLog("已请求停止录制(自动保存点云)")
            }
            refreshRecButton()
        }
        M3WidgetController.setRecListener(object : M3WidgetController.RecListener {
            override fun onRecResponse(line: String) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    appendLog("录制: $line")
                    when {
                        line.startsWith("REC,OK,START") -> {
                            recEnabled = true
                            // 载荷联动开启了建图, 同步建图按钮状态与轮询
                            if (!mapEnabled) {
                                mapEnabled = true
                                mapStatHandler.removeCallbacks(mapStatTick)
                                mapStatHandler.postDelayed(mapStatTick, 1000L)
                                refreshMapButton()
                            }
                            refreshRecButton()
                        }
                        line.startsWith("REC,OK,STOP") -> {
                            recEnabled = false
                            recStatHandler.removeCallbacks(recStatTick)
                            // REC,OK,STOP,<rows>,<points>
                            val parts = line.trim().split(",")
                            val rows = parts.getOrNull(3)?.toIntOrNull() ?: 0
                            val pts = parts.getOrNull(4)?.toIntOrNull() ?: 0
                            mapEnabled = false
                            mapStatHandler.removeCallbacks(mapStatTick)
                            refreshMapButton()
                            Toast.makeText(this@M3WidgetControlActivity,
                                "录制已停止: $rows 行数据, $pts 个地图点", Toast.LENGTH_LONG).show()
                            refreshRecButton()
                        }
                        line.startsWith("REC,OK,STAT,") -> {
                            // REC,OK,STAT,<running>,<rows>,<elapsed_s>,<dir>
                            val parts = line.trim().split(",")
                            if (parts.size >= 6) {
                                recEnabled = parts[3] == "1"
                                recElapsedSec = parts[5].toIntOrNull() ?: 0
                                if (!recEnabled) recStatHandler.removeCallbacks(recStatTick)
                                refreshRecButton()
                            }
                        }
                        line.startsWith("REC,ERR") -> {
                            recEnabled = false
                            recStatHandler.removeCallbacks(recStatTick)
                            refreshRecButton()
                        }
                    }
                }
            }
        })
        refreshRecButton()

        // ---- Pilot 同款相机控件: 变焦条 + 圆形快门 ----
        // 圆形快门 ShootPhotoWidget 自带快门声(CameraActionSound)与拍照状态动画,
        // 与 Pilot 完全一致。镜头由倍率自动驱动(1.0广角 / >1.0变焦)。
        focalZoomWidget = findViewById(R.id.widget_focal_zoom)
        shootPhotoWidget = findViewById(R.id.widget_shoot_photo)
        focalZoomWidget.updateCameraSource(fpvSource, CameraLensType.CAMERA_LENS_ZOOM)
        shootPhotoWidget.updateCameraSource(fpvSource, CameraLensType.CAMERA_LENS_ZOOM)
        setupAutoLens()

        btnVoiceHold = findViewById(R.id.btn_voice_hold)
        btnVoiceContinuous = addContinuousVoiceButton()
        btnVoiceLoad = findViewById(R.id.btn_voice_load)
        btnVoiceHighRisk = findViewById(R.id.btn_voice_highrisk)
        btnVoiceEngine = findViewById(R.id.btn_voice_engine)
        btnBridgeDrone = findViewById(R.id.btn_bridge_drone)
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
        bindFlightShortcutButtons()
        pilotUi = DiyuPilotUi(this, savedInstanceState)
        VoiceLatencyTrace.event("ui.zhongke_yuyi.rcplus2.rtk_auto.start")
        VoiceLatencyTrace.event("ui.zhongke_yuyi.topbar_values.20261124.start")

        // 图传: 注册相机源监听, 并立即尝试一次(飞机已连时列表可能已就绪)
        setupFpvSource()

        appendLog("页面就绪, 开始连接 MOP 通道 8888 ...")

        // 修正点1: 进入页面即连接。原实现只有浮窗服务会 connect()。
        M3WidgetController.registerStatusListener(statusListener, true)
        if (!M3WidgetController.isPayloadConnected()) {
            M3WidgetController.connect()
        }
        M3MopKeepAliveService.start(this)
        refreshHeartbeatButton()
    }

    /** 注册相机源监听并做一次即时设置, 避免图传停留在 NOT_SUPPORTED */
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
        // 立即先挂主云台流: M400 已挂 H30T 云台, 与 M4E 一样取主相机即云台画面。
        // 有没有云台以监听回调的可用列表为准: 无云台时 applyFpvSource 会回退机身 FPV。
        fpvWidget.updateVideoSource(ComponentIndexType.LEFT_OR_MAIN)
        appendLog("图传: 初始相机源 LEFT_OR_MAIN (机型=${AiriaDroneController.getProductType()})")
    }

    /**
     * 倍率驱动自动切镜头: 监听混合变焦焦距键(1.0x=24mm 基准),
     * 倍率≈1.0 用广角流, >1.0 用变焦流。防抖 600ms 避免拖动变焦条时频繁切流。
     * 图传 FPVWidgetModel 监听 KeyCameraVideoStreamSource, 切流后画面自动跟随。
     */
    private fun setupAutoLens() {
        val owner = Any()
        lensListenerOwner = owner
        lensBoundCamera = fpvSource
        val key = dji.sdk.keyvalue.key.CameraKey.KeyCameraHybridZoomFocalLength
            .createCamera(fpvSource, CameraLensType.CAMERA_LENS_ZOOM)
        // 与 AiriaCamera 同款 SDK 扩展监听(dji.v5.et.*)
        key.listen(owner, getOnce = false, onChange = { v ->
            if (v == null) return@listen
            val ratio = v / 24.0
            val want = if (ratio <= 1.05)
                dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType.WIDE_CAMERA
            else
                dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType.ZOOM_CAMERA
            val cur = com.airia.drone.data.AiriaDroneStatus.getDroneStatus().cameraVideoStreamSourceType
            if (want == cur || want == pendingLens) return@listen
            pendingLens = want
            lensHandler.removeCallbacks(lensSwitchRunnable)
            lensHandler.postDelayed(lensSwitchRunnable, 600)
        })
    }

    /** 相机源变化后把倍率监听换绑到新相机(先取消旧绑定), 保持变焦条可用 */
    private fun rebindAutoLens() {
        val bound = lensBoundCamera ?: return
        if (bound == fpvSource) return
        val owner = lensListenerOwner
        if (owner != null) {
            runCatching {
                dji.sdk.keyvalue.key.CameraKey.KeyCameraHybridZoomFocalLength
                    .createCamera(bound, CameraLensType.CAMERA_LENS_ZOOM)
                    .cancelListen(owner)
            }
        }
        setupAutoLens()
    }

    private fun applyFpvSource(list: List<ComponentIndexType>?) {
        // 云台相机(含 M400 的 H30T)与机身 FPV 的区分: 除 FPV/VISION_ASSIST/
        // AGGREGATION/UNKNOWN 之外都是云台相机。接了云台就优先拉云台流,
        // 一路云台都没有才回退机身 FPV。
        val gimbals = list?.filter {
            it !in listOf(
                ComponentIndexType.FPV,
                ComponentIndexType.VISION_ASSIST,
                ComponentIndexType.AGGREGATION,
                ComponentIndexType.UNKNOWN
            )
        } ?: emptyList()
        val src = when {
            gimbals.contains(ComponentIndexType.LEFT_OR_MAIN) -> ComponentIndexType.LEFT_OR_MAIN
            gimbals.isNotEmpty() -> gimbals.first()
            else -> ComponentIndexType.FPV
        }
        fpvWidget.updateVideoSource(src)
        fpvSource = src
        // 变焦条与快门跟随真实相机源; 镜头切换后 LensControlWidget 会改
        // KeyCameraVideoStreamSource, FPVWidgetModel 监听该键自动切换图传画面。
        if (::focalZoomWidget.isInitialized && src != ComponentIndexType.FPV) {
            focalZoomWidget.updateCameraSource(src, CameraLensType.CAMERA_LENS_ZOOM)
            shootPhotoWidget.updateCameraSource(src, CameraLensType.CAMERA_LENS_ZOOM)
        }
        rebindAutoLens()
        val names = list?.joinToString(",") { it.name } ?: "无"
        appendLog("图传: 相机源 $src · 可用[$names] · 云台${gimbals.size}路")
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
            M3MopKeepAliveService.start(this)
        }
        findViewById<Button>(R.id.btn_m3_disconnect)?.setOnClickListener {
            stopContinuousVoice()
            appendLog("手动断开 MOP")
            M3WidgetController.disconnect()
            // 用户明确不要链路时停掉云桥接
            M3MopKeepAliveService.stop(this)
        }
        btnHeartbeat.setOnClickListener {
            if (M3WidgetController.isHeartbeatRunning()) {
                M3WidgetController.stopHeartbeat()
                appendLog("链路监测已停止")
            } else {
                M3WidgetController.startHeartbeat()
                appendLog("链路监测已启动(被动, 15秒无数据判死)")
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

    // ==================== 载荷程序升级(自旧树移植) ====================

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

    /** Same row and height as press-to-talk; use the existing MOP script client. */
    private fun bindFlightShortcutButtons() {
        val row = findViewById<LinearLayout>(R.id.layout_voice)
        val density = resources.displayMetrics.density
        val height = btnVoiceHold.layoutParams.height.takeIf { it > 0 }
            ?: (44 * density + 0.5f).toInt()
        val gap = (2 * density + 0.5f).toInt()
        val padding = (4 * density + 0.5f).toInt()
        val shortcuts = LinearLayout(this).apply {
            tag = "VOICE_FLIGHT_SHORTCUTS_V1"
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            layoutParams = LinearLayout.LayoutParams(0, height, 3f)
        }
        val actions = listOf(
            VoiceFlightAction.PREPARE, VoiceFlightAction.ASCEND, VoiceFlightAction.DEPART,
            VoiceFlightAction.FORM_FRONT, VoiceFlightAction.FORM_VERTICAL,
            VoiceFlightAction.FORM_ORIGIN
        )
        for (action in actions) {
            val button = Button(this, null, 0, R.style.M3ActionButton).apply {
                tag = "voice_flight_shortcut_${action.name}"
                text = if (action == VoiceFlightAction.ASCEND)
                    voiceAircraft?.label ?: "设机号" else action.label
                contentDescription = if (action == VoiceFlightAction.ASCEND)
                    "${voiceAircraft?.label ?: "本机"}升高1米" else "${action.label}，仅控制本机"
                textSize = 13f
                isAllCaps = false
                includeFontPadding = false
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(padding, 0, padding, 0)
                setSingleLine(true)
                setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, TypedValue.COMPLEX_UNIT_SP)
                backgroundTintList = tint(colorFlight)
                layoutParams = LinearLayout.LayoutParams(0, height, 1f).apply {
                    marginStart = gap
                    marginEnd = gap
                }
                setOnClickListener { dispatchFlightShortcut(action) }
            }
            if (action == VoiceFlightAction.ASCEND) btnVoiceAircraftShortcut = button
            shortcuts.addView(button)
        }
        row.addView(shortcuts, row.indexOfChild(btnVoiceHold) + 1)
        Log.i(TAG, "VOICE_FLIGHT_SHORTCUTS_V1 ready role=${voiceAircraft?.number ?: 0}")
    }

    private fun dispatchFlightShortcut(action: VoiceFlightAction) {
        val aircraft = voiceAircraft
        if (aircraft == null) {
            tvVoiceResult.text = "快捷按键: 请先设置本机编号"
            chooseVoiceAircraft()
            return
        }
        voiceRoute.cancel()
        pendingConfirm = null
        appendLog("快捷按键: ${aircraft.label} ${action.label}")
        VoiceLatencyTrace.event("ui.flight_shortcut action=${action.name} role=${aircraft.number}")
        voiceFlight.submit(action, aircraft.number)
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
            voiceAircraft = Aircraft.ONE
        }
        val cloudAircraft = M3CloudStatusRelay.configuredAircraft(this)
        btnBridgeDrone.text = cloudAircraft?.let { "机号(网页控制):$it 号" } ?: "网页连接待配置"
        btnBridgeDrone.setOnClickListener {
            val message = cloudAircraft?.let { "此遥控器绑定网页 $it 号机" } ?: "请先配置网页连接"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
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
                    voiceRoute.cancel()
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

    /** 检测开关外观(自旧版移植): 开=绿, 关=灰。 */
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

    private fun refreshRecButton() {
        btnRec.text = if (recEnabled) "录制:开 ${recElapsedSec}s" else "录制:关"
        // 录制中用红色醒目提示(与高危按钮同色系, 表示正在写数据)
        btnRec.backgroundTintList =
            tint(if (recEnabled) Color.parseColor("#C5221F") else Color.parseColor("#5F6368"))
    }

    private fun refreshHighRiskButton() {
        btnVoiceHighRisk.text = if (voiceHighRiskEnabled) "高危:开" else "高危:关"
        // 开启用醒目红色, 提醒当前处于危险模式
        btnVoiceHighRisk.backgroundTintList =
            tint(if (voiceHighRiskEnabled) Color.parseColor("#C5221F") else Color.parseColor("#5F6368"))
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
            VoiceEngineKind.TENCENT -> TencentAsrEngine(this)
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
        if (next == VoiceEngineKind.TENCENT) {
            Toast.makeText(this, "腾讯引擎走云端识别, 需遥控器有外网; 无网请切回离线引擎", Toast.LENGTH_LONG).show()
        }
        createEngine()
        // 切换后旧模型已随 release 卸载, 需重新加载
        refreshVoiceInputButtons()
        tvVoiceResult.text = "语音: 引擎已切换, 加载中..."
        if (hasRecordPermission()) loadModel()
    }

    private fun refreshEngineButton() {
        val aircraftLabel = voiceAircraft?.label ?: "单机"
        if (::btnVoiceAircraftShortcut.isInitialized) {
            btnVoiceAircraftShortcut.text = voiceAircraft?.label ?: "设机号"
            btnVoiceAircraftShortcut.contentDescription = "${voiceAircraft?.label ?: "本机"}升高1米"
        }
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
            Toast.makeText(this, "AI 录入请使用按住说话", Toast.LENGTH_SHORT).show()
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
            else VoiceCommandMatcher.multiAircraftWords + VoiceFlightMatcher.hints + VoiceReconMatcher.hints + VoiceSafeReturnMatcher.hints + VoiceObjectSearchMatcher.hints + VoicePersonSearchMatcher.hints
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

    private fun armAiDictation(): Boolean {
        if (!btnVoiceHold.isEnabled || speechEngine?.isRecognizing() == true || continuousVoice != null) {
            Toast.makeText(this, "请先加载语音模型并结束当前录音", Toast.LENGTH_SHORT).show()
            return false
        }
        aiVoiceArmed = true
        pendingConfirm = null
        tvVoiceResult.text = "AI 录入：按住说话，松手预览文字"
        return true
    }

    private fun submitAiStep(step: M3AiStep, report: (Boolean, String) -> Unit): Boolean {
        if (!M3WidgetController.isPayloadConnected() || voiceFlight.hasPendingAction) return false
        val gimbal = when (step) {
            M3AiStep.RECENTER -> WidgetAction.RECENTER
            M3AiStep.PITCH_UP -> WidgetAction.PITCH_UP
            M3AiStep.PITCH_DOWN -> WidgetAction.PITCH_DOWN
            else -> null
        }
        if (gimbal != null) {
            M3WidgetController.sendCloudGimbal(gimbal, { !isFinishing && !isDestroyed }) { accepted ->
                runOnUiThread { report(accepted, if (accepted) "云台指令已受理" else "未收到云台回执") }
            }
            return true
        }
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
            return true
        }

        val action = VoiceFlightAction.valueOf(step.name)
        val aircraftNumber = voiceAircraft?.number ?: 0
        if ((action.isFormation || action == VoiceFlightAction.DEPART) && aircraftNumber !in 1..3) {
            Toast.makeText(this, "请先长按引擎按钮设置本机编号", Toast.LENGTH_SHORT).show()
            return false
        }
        return voiceFlight.submit(action, aircraftNumber, report)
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
        voiceRoute.cancel() // A newer utterance cancels an older catalog lookup.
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
            else -> eng.start(VoiceCommandMatcher.multiAircraftWords + VoiceFlightMatcher.hints + VoiceReconMatcher.hints + VoiceSafeReturnMatcher.hints + VoiceObjectSearchMatcher.hints + VoicePersonSearchMatcher.hints, callback)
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
        voiceRoute.cancel() // Final ASR result also invalidates any older route lookup.
        val personIntent=VoicePersonSearchMatcher.parse(text)
        if(personIntent!=null){
            pendingConfirm=null
            val c=personIntent.command
            when {
                c==null -> {tvVoiceResult.text="人员搜索: ${personIntent.error}";appendLog(tvVoiceResult.text.toString())}
                aircraft==null -> {tvVoiceResult.text="人员搜索: 请先设置本机编号"}
                c.aircraft!=aircraft.number -> {tvVoiceResult.text="人员搜索: 呼叫${c.aircraft}号机，本机保持当前状态"}
                c.stop -> M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.FOLLOW_STOP){r->runOnUiThread{tvVoiceResult.text=if(r is M3TrackProtocol.TrackResult.Ok)"停止人员跟踪已提交" else "停止回执未确认"}}
                !M3WidgetController.isPayloadConnected() -> {tvVoiceResult.text="人员搜索: MOP未连接"}
                voiceFlight.isStopPending() -> {tvVoiceResult.text="人员搜索: 停止请求尚未确认"}
                else -> {
                    voiceFlight.close()
                    startActivity(Intent(this,VisualFollowActivity::class.java)
                        .putExtra("person_search_v2",true).putExtra("person_search_heading",c.heading)
                        .putExtra("person_search_limit",c.limit).putExtra("person_search_speed",c.speed)
                        .putExtra("voice_recon_direction","${c.heading}°"))
                }
            }
            return // A bearing or target phrase never falls through into numeric flight stages.
        }
        val objectIntent=VoiceObjectSearchMatcher.parse(text)
        if(objectIntent!=null){
            pendingConfirm=null
            val c=objectIntent.command
            when {
                c==null -> {tvVoiceResult.text="目标搜索: ${objectIntent.error}";appendLog(tvVoiceResult.text.toString())}
                aircraft==null -> {tvVoiceResult.text="目标搜索: 请先设置本机编号"}
                c.aircraft!=aircraft.number -> {tvVoiceResult.text="目标搜索: 本句呼叫${c.aircraft}号机，本机保持当前状态"}
                c.stop -> finishBoxSearch()
                else -> startObjectSearch(c)
            }
            return // Never reinterpret target or bearing numerals as a flight-script index.
        }
        val parsed = VoiceFlightMatcher.parse(text)
        if(parsed.script?.action!=VoiceFlightAction.STOP && VoiceSafeReturnMatcher.claims(text)){
            pendingConfirm=null
            val safety=VoiceSafeReturnMatcher.parse(text)
            if(safety.aircraft==null){tvVoiceResult.text="安全返航: ${safety.error}";appendLog(tvVoiceResult.text.toString())}
            else {appendLog("VOICE_SAFE_RETURN_V1 target=${safety.aircraft}");voiceRoute.returnHome(safety.aircraft,aircraft?.number?:0)}
            return // Safety phrases, including rejected ones, never become ASCEND.
        }
        if (parsed.script?.action != VoiceFlightAction.STOP && VoiceReconMatcher.claims(text)) {
            pendingConfirm=null
            if(continuous){tvVoiceResult.text="语音侦察: 请按住说话，说机号＋侦察＋方向";return}
            val recon=VoiceReconMatcher.parse(text)
            val command=recon.command
            when {
                command==null -> {tvVoiceResult.text="语音侦察: ${recon.error}";appendLog(tvVoiceResult.text.toString())}
                aircraft==null -> {tvVoiceResult.text="语音侦察: 请先长按引擎设置本机编号"}
                command.aircraft!=aircraft.number -> {tvVoiceResult.text="语音侦察: 本句呼叫${command.aircraft}号机，本机保持当前状态"}
                !M3WidgetController.isPayloadConnected() -> {tvVoiceResult.text="语音侦察: MOP未连接，未执行"}
                voiceFlight.isStopPending() -> {tvVoiceResult.text="语音侦察: 停止请求未确认，未执行"}
                else -> {
                    voiceFlight.close()
                    appendLog("VOICE_RECON_PTT_V1 ${command.aircraft}号机 ${command.direction}向；沿用当前跟踪参数")
                    startActivity(Intent(this,VisualFollowActivity::class.java)
                        .putExtra("voice_recon_heading",command.heading).putExtra("voice_recon_direction",command.direction))
                }
            }
            return // Even invalid reconnaissance phrases never become numbered ASCEND.
        }
        if (!continuous && parsed.script?.action != VoiceFlightAction.STOP && RouteVoiceMatcher.claims(text)) {
            pendingConfirm=null
            voiceRoute.submit(text,aircraft?.number ?: 0)
            return // A route phrase never falls back to numbered ASCEND.
        }
        if (parsed.rejection != null) {
            pendingConfirm = null
            tvVoiceResult.text = "语音: ${parsed.rejection}"
            appendLog("语音: ${parsed.rejection}")
            return
        }
        val script = parsed.script
        if (script != null) {
            pendingConfirm = null
            when {
                aircraft == null && (script.action != VoiceFlightAction.STOP || script.target != null) -> {
                    tvVoiceResult.text = "语音: 请先长按引擎按钮设置本机编号"
                    appendLog("语音脚本: 当前未设置本机编号")
                }
                script.target != null && script.target != aircraft -> {
                    tvVoiceResult.text = "语音: 本句呼叫${script.target.label}"
                    appendLog("语音脚本: 本句呼叫${script.target.label}，本机${aircraft?.label ?: "未设编号"}保持当前状态")
                }
                else -> {
                    if (script.corrected) appendLog("语音脚本: 近音匹配「$text」→「${script.target?.label ?: script.action.label}」")
                    voiceFlight.submit(script.action, aircraft?.number ?: 0)
                }
            }
            return
        }
        if (parsed.returnHome) {
            pendingConfirm = null
            if (parsed.target != null && parsed.target != aircraft) {
                tvVoiceResult.text = "语音: 本句呼叫${parsed.target.label}，请核对本机编号"
                return
            }
            tvVoiceResult.text = "语音: 执行「返航」"
            VoiceLatencyTrace.event("voice.return_home phrase=true")
            dispatchAction(WidgetAction.GO_HOME, "语音")
            return
        }
        // Identical matching and dispatch for press-to-talk and continuous ASR.
        val match = VoiceCommandMatcher.matchForAircraft(text, aircraft, pendingConfirm)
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
            is Match.BoxPhoto -> {
                pendingConfirm = null
                if (m.target != null && aircraft != null && m.target != aircraft) {
                    tvVoiceResult.text = "语音: 本句呼叫${m.target.label}"
                    appendLog("语音找箱: 本句呼叫${m.target.label}，本机${aircraft.label}略过")
                } else if (!Regex("[东西南北]|罗盘|航向|[0-9０-９]+\\s*[度°]|点钟").containsMatchIn(m.raw)) {
                    // 非AI"拍箱子"不带方向=执行已保存「箱子」固定航迹(与网页同语义); 带方向仍走搜索流程
                    appendLog("语音找箱: 无方向口令，走已保存「箱子」固定航迹")
                    voiceRoute.submitBox(m.raw, m.target?.number ?: aircraft?.number ?: 0, aircraft?.number ?: 0)
                } else {
                    tvVoiceResult.text="方向搜索未解析，请说一号机器前往东偏南20度拍摄箱子"
                }
            }
            is Match.BoxStop -> {
                pendingConfirm = null
                if (m.target != null && aircraft != null && m.target != aircraft) {
                    tvVoiceResult.text = "语音: 本句呼叫${m.target.label}"
                } else {
                    stopBoxSearchByVoice()
                }
            }
            is Match.OtherAircraft -> {
                pendingConfirm = null
                tvVoiceResult.text = "语音: 指令发给${m.target.label}"
                appendLog("语音: 本机${aircraft?.label}，略过${m.target.label}的指令")
            }
            is Match.None -> {
                // 兜底分支: "打开界面"类口令。只 startActivity 打开跟踪界面 + 提示,
                // **不下发飞控**: 不发 FOLLOW_START、不请求检测、不自动锁定目标。
                // 位置必须在安全返航/侦察/航线/返航等 claims 与全部飞控口令之后,
                // 保证不抢走已有口令。
                val page = VoiceCommandMatcher.matchPage(text)
                if (page != null) {
                    pendingConfirm = null
                    tvVoiceResult.text = "语音: 打开「${page.label}」, 请手动点选目标"
                    appendLog("语音: 打开「${page.label}」(只开界面, 未下发任何飞控指令)")
                    Toast.makeText(this, "已打开跟踪界面，请手动点选目标", Toast.LENGTH_SHORT).show()
                    when (page) {
                        VoiceCommandMatcher.PageCommand.OPEN_TRACK ->
                            startActivity(Intent(this, VisualFollowActivity::class.java))
                    }
                    return
                }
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
        try{voiceGimbalDiagnostics=RouteGimbalDiagnostics(applicationContext)}catch(e:Exception){Log.w("RouteGimbalDiag","diagnostics unavailable",e)}
        M3WidgetController.registerTrackListener(voiceRouteTrackListener,true)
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
        voiceGimbalDiagnostics?.close();voiceGimbalDiagnostics=null
        M3WidgetController.registerTrackListener(voiceRouteTrackListener,false)
        voiceRoute.cancel()
        if (::pilotUi.isInitialized) pilotUi.onPause()
        stopContinuousVoice()
        super.onPause()
    }

    override fun onStop() {
        if (voiceAircraft != null && continuousVoice == null) stopListening(cancelled = true)
        super.onStop()
    }

    // ==================== 语音找箱拍照 ====================
    // 每秒 BOX_STAT 轮询兼续租；页面销毁停止轮询，载荷租约超时自动刹停。
    private var boxPoller: java.util.concurrent.ScheduledExecutorService? = null
    @Volatile private var boxSearchActive = false
    @Volatile private var boxStartAccepted = false
    @Volatile private var boxStartMs = 0L

    private fun startObjectSearch(c:VoiceObjectSearchMatcher.Command) {
        if(boxSearchActive){tvVoiceResult.text="目标搜索: 已有任务，请先停止";return}
        if(!M3WidgetController.isPayloadConnected()){tvVoiceResult.text="目标搜索: MOP未连接";return}
        if(voiceFlight.isStopPending()){tvVoiceResult.text="目标搜索: 停止请求尚未确认";return}
        boxSearchActive=true;boxStartAccepted=false;boxStartMs=System.currentTimeMillis()
        tvVoiceResult.text="目标搜索: 核对机载功能 ${c.aircraft}号机 ${c.heading}° ${c.target}"
        M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.TRACK_CAPS){caps -> runOnUiThread {
            if(!boxSearchActive)return@runOnUiThread
            if(caps !is M3TrackProtocol.TrackResult.Ok || "target_search_photo_v2" !in caps.fields){
                boxSearchActive=false;tvVoiceResult.text="目标搜索: 机载尚未更新新版接口，未下发";return@runOnUiThread
            }
            voiceFlight.close()
            // Keep the native lease alive from submission until the terminal state.
            startBoxPolling()
            val args=listOf(c.heading.toString(),c.limit.toString(),c.speed.toString(),c.targetClass.toString())
            appendLog("OBJECT_SEARCH_V2 aircraft=${c.aircraft} heading=${c.heading} class=${c.targetClass} limit=${c.limit} speed=${c.speed}")
            M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.BOX_START_V2,args){r -> runOnUiThread {
                if(!boxSearchActive)return@runOnUiThread
                if(r is M3TrackProtocol.TrackResult.Ok){
                    boxStartAccepted=true
                    tvVoiceResult.text="目标搜索: 机载已受理 ${c.target}，等待进度"
                }else{
                    val reason=if(r is M3TrackProtocol.TrackResult.Error)r.code else "回执超时"
                    tvVoiceResult.text="目标搜索: $reason，已请求停止，不自动重试"
                    finishBoxSearch()
                }
            }}
        }}
    }

    private fun startBoxPolling() {
        stopBoxPolling()
        val ex = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()
        boxPoller = ex
        ex.scheduleWithFixedDelay({
            if (System.currentTimeMillis() - boxStartMs > 240_000L) {
                runOnUiThread {
                    tvVoiceResult.text = "找箱: 超时, 已停止"
                    appendLog("语音找箱: 超过240s兜底超时, BOX_STOP")
                }
                finishBoxSearch()
                return@scheduleWithFixedDelay
            }
            val acceptedAtQuery=boxStartAccepted
            M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.BOX_STAT) { r ->
                if(!acceptedAtQuery || !boxSearchActive)return@sendTrackRequest
                if (r is M3TrackProtocol.TrackResult.Ok) {
                    val f = r.fields
                    if (f.size >= 2 && f[0] == "BOX") {
                        val state = f[1]
                        runOnUiThread { tvVoiceResult.text = "找箱: $state" }
                        if (state in setOf("SUCCESS", "NOT_FOUND", "FAILED", "STOPPED")) {
                            val msg = when (state) {
                                "SUCCESS" -> "目标搜索: 相机已受理并恢复空闲（未核对照片文件）"
                                "NOT_FOUND" -> "目标搜索: 未找到指定目标"
                                "FAILED" -> "找箱: 任务失败"
                                else -> "找箱: 已停止"
                            }
                            runOnUiThread {
                                tvVoiceResult.text = msg
                                appendLog("$msg ${f.drop(2).joinToString(",")}")
                                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                            }
                            finishBoxSearch()
                        }
                    }
                }
            }
        }, 1000, 1000, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    private fun finishBoxSearch() {
        boxSearchActive = false
        boxStartAccepted = false
        stopBoxPolling()
        M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.BOX_STOP) { }
    }

    private fun stopBoxPolling() {
        boxPoller?.shutdownNow()
        boxPoller = null
    }

    private fun stopBoxSearchByVoice() {
        if (!boxSearchActive) {
            tvVoiceResult.text = "语音: 当前没有找箱任务"
            return
        }
        tvVoiceResult.text = "语音: 停止找箱"
        appendLog("语音找箱: 用户喊停, BOX_STOP")
        finishBoxSearch()
    }

    /** 语音与按钮共用的下发入口 */
    private fun dispatchAction(action: WidgetAction, from: String) {
        voiceRoute.cancel()
        if (action.isFlightCommand && voiceFlight.isStopPending()) {
            tvVoiceResult.text = "语音: 停止请求尚未确认，暂不发送新的飞行动作"
            appendLog("[$from] 停止请求未确认，${action.label}未发送")
            return
        }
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
        networkInfoDialog?.dismiss()
        networkInfoDialog = null
        if (::pilotUi.isInitialized) pilotUi.onDestroy()
        voiceRoute.cancel()
        voiceFlight.dispose()
        stopContinuousVoice()
        val engine = speechEngine
        speechEngine = null
        if (continuousVoice == null) engine?.release()
        M3WidgetController.registerStatusListener(statusListener, false)
        // 检测监听必须注销: 它持有 detOverlay(进而持有本 Activity)
        M3WidgetController.setDetectionListener(null)
        // RTK/建图监听同理: 回调里 findViewById 持有本 Activity, 必须注销。
        M3WidgetController.setRtkListener(null)
        M3WidgetController.setMapListener(null)
        M3WidgetController.setRecListener(null)
        // 停止找箱轮询；不主动 BOX_STOP，页面销毁后由载荷租约超时刹停。
        stopBoxPolling()
        mapStatHandler.removeCallbacks(mapStatTick)
        // 只停 UI 轮询, 不发 REC,STOP: 录制由载荷独立落盘, 退出页面不中断采集。
        recStatHandler.removeCallbacks(recStatTick)
        // 倍率自动切镜头: 取消防抖与键监听
        lensHandler.removeCallbacks(lensSwitchRunnable)
        lensListenerOwner?.let {
            dji.sdk.keyvalue.key.CameraKey.KeyCameraHybridZoomFocalLength
                .createCamera(fpvSource, CameraLensType.CAMERA_LENS_ZOOM).cancelListen(it)
        }
        runCatching {
            MediaDataCenter.getInstance().cameraStreamManager
                .removeAvailableCameraUpdatedListener(cameraUpdatedListener)
        }
        M3MopKeepAliveService.stop(this)
        App.getInstance().removeActivity(this)
        super.onDestroy()
    }
}
