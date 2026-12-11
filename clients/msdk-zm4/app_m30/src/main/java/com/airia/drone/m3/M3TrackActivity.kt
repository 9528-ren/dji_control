package com.airia.drone.m3

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.airia.drone.R
import com.airia.drone.m3.M3WidgetController.ConnState
import com.airia.drone.m3.M3WidgetController.StatusListener
import com.airia.drone.m3.M3WidgetController.TrackEventListener
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.manager.datacenter.MediaDataCenter
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.core.widget.fpv.FPVWidget

/**
 * 航迹管理页: 查看 / 删除 / 添加(采点) / 执行。
 *
 * ==== 设计要点 ====
 *
 * 1. 与 M3WidgetControlActivity 共用同一个 MOP 连接(M3WidgetController 是 object 单例),
 *    不重复 connect/disconnect; 仅注册自己的 StatusListener 与 TrackEventListener。
 *
 * 2. 采点存服务端会话缓冲, App 掉线不丢; 重连后 BEGIN 恢复计数显示。
 *
 * 3. 执行态以服务端为唯一真源: EVT 事件驱动进度条, STAT 用于重连后同步。
 *    断连期间 UI 显示"链路重连中, 任务由机载端继续",绝不自动重发 EXEC。
 *
 * 4. 高危门控: 执行按钮仅在 RTK=FIXED 时 enabled; 点击弹 AlertDialog 要求手动输入
 *    航迹名才允许执行(防误触); 删除弹单次确认。
 *
 * 5. 图传: FPVWidget 多实例并存安全(控制页注释已说明), 采点必须能边看图传边点。
 */
class M3TrackActivity : AppCompatActivity(), StatusListener, TrackEventListener {

    companion object {
        private const val TAG = "M3Track"
        /** RTK 状态轮询间隔(ms) */
        private const val RTK_POLL_MS = 3000L
        /** EVT 静默告警阈值(ms): 超过此时间没收到 EVT 且链路 CONNECTED, 显示"进度未知" */
        private const val EVT_SILENT_WARN_MS = 15_000L
    }

    // ---- 控件 ----
    private lateinit var layoutStatus: View
    private lateinit var viewDot: View
    private lateinit var tvConn: TextView
    private lateinit var tvConnDetail: TextView
    private lateinit var tvRtk: TextView
    private lateinit var fpvWidget: FPVWidget
    private lateinit var rvTracks: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var btnRefresh: Button
    private lateinit var btnCapture: Button
    private lateinit var tvCapCount: TextView
    private lateinit var btnCapClear: Button
    private lateinit var btnCapSave: Button
    private lateinit var layoutProgress: View
    private lateinit var pbExec: ProgressBar
    private lateinit var tvProgress: TextView
    private lateinit var btnAbort: Button

    // ---- 状态 ----
    private val mainHandler = Handler(Looper.getMainLooper())
    private var adapter: TrackAdapter? = null
    /** 当前采集会话的点数(服务端为准, 本地仅作展示缓存) */
    private var sessionCount = 0
    /** RTK 固定解: 控制执行按钮可用性 */
    private var rtkFixed = false
    /** 上次收到 EVT 的时间戳(ms), 用于静默告警 */
    @Volatile private var lastEvtMs = 0L
    /** 是否正在执行航迹(服务端为真源, 这里只是 UI 缓存) */
    private var executing = false

    // ==================== 生命周期 ====================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_m3_track)

        bindViews()
        setupFpv()
        setupList()
        setupCapture()
        setupProgress()

        // 注册 MOP 状态与航迹事件监听
        M3WidgetController.registerStatusListener(this, true)
        M3WidgetController.registerTrackListener(this, true)

        // 立即刷新一次状态与列表
        onStatusChanged(M3WidgetController.getState(), "")
        refreshList()
        pollRtkOnce()

        // 启动 RTK 轮询
        mainHandler.postDelayed(rtkPollRunnable, RTK_POLL_MS)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        M3WidgetController.registerStatusListener(this, false)
        M3WidgetController.registerTrackListener(this, false)
        try {
            MediaDataCenter.getInstance().cameraStreamManager
                .removeAvailableCameraUpdatedListener(cameraListener)
        } catch (e: Throwable) {}
        super.onDestroy()
    }

    // ==================== 视图绑定 ====================

    private fun bindViews() {
        layoutStatus = findViewById(R.id.layout_track_status)
        viewDot = findViewById(R.id.view_track_dot)
        tvConn = findViewById(R.id.tv_track_conn)
        tvConnDetail = findViewById(R.id.tv_track_conn_detail)
        tvRtk = findViewById(R.id.tv_rtk_status)
        fpvWidget = findViewById(R.id.widget_track_fpv)
        rvTracks = findViewById(R.id.rv_tracks)
        tvEmpty = findViewById(R.id.tv_track_empty)
        btnRefresh = findViewById(R.id.btn_track_refresh)
        btnCapture = findViewById(R.id.btn_track_capture)
        tvCapCount = findViewById(R.id.tv_cap_count)
        btnCapClear = findViewById(R.id.btn_cap_clear)
        btnCapSave = findViewById(R.id.btn_cap_save)
        layoutProgress = findViewById(R.id.layout_track_progress)
        pbExec = findViewById(R.id.pb_track_exec)
        tvProgress = findViewById(R.id.tv_track_progress)
        btnAbort = findViewById(R.id.btn_track_abort)

        btnRefresh.setOnClickListener { refreshList() }
    }

    // ==================== 图传 ====================

    private val cameraListener = object : ICameraStreamManager.AvailableCameraUpdatedListener {
        override fun onAvailableCameraUpdated(list: MutableList<ComponentIndexType>) {
            runOnUiThread {
                if (!list.isNullOrEmpty()) {
                    fpvWidget.updateVideoSource(list[0])
                }
            }
        }
        override fun onCameraStreamEnableUpdate(map: MutableMap<ComponentIndexType, Boolean>) {}
    }

    private fun setupFpv() {
        try {
            MediaDataCenter.getInstance().cameraStreamManager
                .addAvailableCameraUpdatedListener(cameraListener)
        } catch (e: Throwable) {
            Log.w(TAG, "fpv listener register failed: ${e.message}")
        }
        fpvWidget.updateVideoSource(ComponentIndexType.LEFT_OR_MAIN)
    }

    // ==================== 航迹列表 ====================

    private fun setupList() {
        adapter = TrackAdapter(
            onDetail = { showDetailDialog(it) },
            onDelete = { confirmDelete(it) },
            onExec = { confirmExec(it) }
        )
        rvTracks.layoutManager = LinearLayoutManager(this)
        rvTracks.adapter = adapter
    }

    private fun refreshList() {
        if (!M3WidgetController.isPayloadConnected()) {
            tvEmpty.visibility = View.VISIBLE
            tvEmpty.text = "MOP 未连接\n无法加载航迹列表"
            return
        }
        M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.LIST) { result ->
            mainHandler.post {
                when (result) {
                    is M3TrackProtocol.TrackResult.TrackList -> {
                        adapter?.submit(result.items)
                        tvEmpty.visibility = if (result.items.isEmpty()) View.VISIBLE else View.GONE
                        if (result.items.isEmpty()) tvEmpty.text = "暂无航迹\n请先采集并保存"
                    }
                    is M3TrackProtocol.TrackResult.Error -> {
                        Toast.makeText(this, "列表失败: ${result.code}", Toast.LENGTH_SHORT).show()
                    }
                    is M3TrackProtocol.TrackResult.LinkDown -> {
                        tvEmpty.visibility = View.VISIBLE
                        tvEmpty.text = "MOP 未连接"
                    }
                    is M3TrackProtocol.TrackResult.Timeout -> {
                        Toast.makeText(this, "列表超时", Toast.LENGTH_SHORT).show()
                    }
                    else -> {}
                }
            }
        }
    }

    // ==================== 详情弹窗 ====================

    private fun showDetailDialog(item: M3TrackProtocol.TrackItem) {
        M3WidgetController.sendTrackRequest(
            M3TrackProtocol.Verb.GET,
            listOf(M3TrackProtocol.encodeName(item.name))
        ) { result ->
            mainHandler.post {
                when (result) {
                    is M3TrackProtocol.TrackResult.TrackDetail -> {
                        val sb = StringBuilder()
                        sb.appendLine("航迹: ${result.name}")
                        sb.appendLine("总点数: ${result.total}")
                        sb.appendLine()
                        for (p in result.points) {
                            sb.appendLine("#${p.idx}  lat=${String.format("%.7f", p.lat)}" +
                                    "  lon=${String.format("%.7f", p.lon)}" +
                                    "  relH=${String.format("%.1f", p.relH)}m" +
                                    "  pitch=${String.format("%.1f", p.gPitch)}°" +
                                    "  rtk=${p.rtkSol}")
                        }
                        AlertDialog.Builder(this)
                            .setTitle("航迹详情")
                            .setMessage(sb.toString())
                            .setPositiveButton("关闭", null)
                            .show()
                    }
                    is M3TrackProtocol.TrackResult.Error -> {
                        Toast.makeText(this, "详情失败: ${result.code}", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        Toast.makeText(this, "获取详情失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // ==================== 删除确认 ====================

    private fun confirmDelete(item: M3TrackProtocol.TrackItem) {
        AlertDialog.Builder(this)
            .setTitle("删除航迹")
            .setMessage("确定删除「${item.name}」(${item.pointCount} 点)?\n此操作不可撤销。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ -> doDelete(item) }
            .show()
    }

    private fun doDelete(item: M3TrackProtocol.TrackItem) {
        M3WidgetController.sendTrackRequest(
            M3TrackProtocol.Verb.DEL,
            listOf(M3TrackProtocol.encodeName(item.name))
        ) { result ->
            mainHandler.post {
                when (result) {
                    is M3TrackProtocol.TrackResult.Ok -> {
                        Toast.makeText(this, "已删除「${item.name}」", Toast.LENGTH_SHORT).show()
                        refreshList()
                    }
                    is M3TrackProtocol.TrackResult.Error -> {
                        Toast.makeText(this, "删除失败: ${result.code}", Toast.LENGTH_SHORT).show()
                    }
                    else -> Toast.makeText(this, "删除失败", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ==================== 执行高危确认 ====================

    private fun confirmExec(item: M3TrackProtocol.TrackItem) {
        if (!rtkFixed) {
            Toast.makeText(this, "RTK 非固定解, 不允许执行航迹", Toast.LENGTH_LONG).show()
            return
        }
        if (executing) {
            Toast.makeText(this, "已有航迹在执行中, 请先中止", Toast.LENGTH_SHORT).show()
            return
        }
        // 高危二次确认: 要求手动输入航迹名, 防止误触
        val input = EditText(this).apply {
            hint = "请输入航迹名以确认执行"
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("执行航迹(高危)")
            .setMessage("即将执行「${item.name}」(${item.pointCount} 点)。\n\n" +
                    "飞机会自动飞往各航点并转动云台。\n" +
                    "请确保场地空旷、桨叶已装、电量充足。\n\n" +
                    "输入航迹名确认:")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("执行") { _, _ ->
                val typed = input.text.toString().trim()
                if (typed != item.name) {
                    Toast.makeText(this, "名称不匹配, 已取消执行", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                doExec(item)
            }
            .show()
    }

    private fun doExec(item: M3TrackProtocol.TrackItem) {
        M3WidgetController.sendTrackRequest(
            M3TrackProtocol.Verb.EXEC,
            listOf(M3TrackProtocol.encodeName(item.name))
        ) { result ->
            mainHandler.post {
                when (result) {
                    is M3TrackProtocol.TrackResult.Ok -> {
                        executing = true
                        layoutProgress.visibility = View.VISIBLE
                        tvProgress.text = "准备中..."
                        pbExec.progress = 0
                        Toast.makeText(this, "航迹执行已下发", Toast.LENGTH_SHORT).show()
                    }
                    is M3TrackProtocol.TrackResult.Error -> {
                        Toast.makeText(this, "执行被拒: ${result.code}", Toast.LENGTH_LONG).show()
                    }
                    else -> Toast.makeText(this, "执行请求失败", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ==================== 采点 ====================

    private fun setupCapture() {
        btnCapture.setOnClickListener { doCapture() }
        btnCapClear.setOnClickListener {
            M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.CLEAR) { r ->
                mainHandler.post {
                    sessionCount = 0
                    updateCapCount()
                    when (r) {
                        is M3TrackProtocol.TrackResult.Ok ->
                            Toast.makeText(this, "采集已清空", Toast.LENGTH_SHORT).show()
                        else -> Toast.makeText(this, "清空失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        btnCapSave.setOnClickListener { promptSaveName() }
        updateCapCount()
    }

    private fun doCapture() {
        if (!M3WidgetController.isPayloadConnected()) {
            Toast.makeText(this, "MOP 未连接, 无法采点", Toast.LENGTH_SHORT).show()
            return
        }
        M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.CAPTURE) { result ->
            mainHandler.post {
                when (result) {
                    is M3TrackProtocol.TrackResult.Ok -> {
                        sessionCount = result.fields.getOrNull(0)?.toIntOrNull() ?: (sessionCount + 1)
                        updateCapCount()
                        // 成功也要落日志: 该链路时延大且曾出现"响应晚到被丢弃",
                        // 无日志时无法区分"没发出/发出没回/回了但超时"三种情况
                        Log.i(TAG, "capture OK: idx=${result.fields.getOrNull(0)} " +
                                "lat=${result.fields.getOrNull(1)} lon=${result.fields.getOrNull(2)} " +
                                "relH=${result.fields.getOrNull(3)} rtkSol=${result.fields.getOrNull(5)}")
                        Toast.makeText(this, "采点 #${sessionCount} 成功", Toast.LENGTH_SHORT).show()
                    }
                    is M3TrackProtocol.TrackResult.Error -> {
                        Log.w(TAG, "capture REJECTED by server: code=${result.code}")
                        val msg = when (result.code) {
                            "rtk" -> "RTK 非固定解, 拒绝采点"
                            "pos" -> "无法获取位置"
                            "full" -> "采集已满(${M3TrackProtocol.NAME_MAX_BYTES}点上限)"
                            "height" -> "相对高度超出合理范围"
                            else -> "采点失败: ${result.code}"
                        }
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                    is M3TrackProtocol.TrackResult.LinkDown -> {
                        Log.w(TAG, "capture not sent: MOP link down")
                        Toast.makeText(this, "MOP 未连接", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        Log.w(TAG, "capture TIMEOUT: no response within wait window " +
                                "(链路慢时响应可能晚到, 见 'resp for unknown rid' 日志)")
                        Toast.makeText(this, "采点超时", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun promptSaveName() {
        if (sessionCount <= 0) {
            Toast.makeText(this, "尚未采集任何航点", Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(this).apply {
            hint = "航迹名称(1-${M3TrackProtocol.NAME_MAX_BYTES}字符, 禁 ,|%空格/.\\)"
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("保存航迹")
            .setMessage("当前已采 $sessionCount 个点。\n请输入航迹名称:")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val name = input.text.toString().trim()
                if (!M3TrackProtocol.isValidName(name)) {
                    Toast.makeText(this, "名称不合法(长度/禁用字符)", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                doSave(name)
            }
            .show()
    }

    private fun doSave(name: String) {
        M3WidgetController.sendTrackRequest(
            M3TrackProtocol.Verb.SAVE,
            listOf(M3TrackProtocol.encodeName(name))
        ) { result ->
            mainHandler.post {
                when (result) {
                    is M3TrackProtocol.TrackResult.Ok -> {
                        Toast.makeText(this, "航迹「$name」已保存", Toast.LENGTH_SHORT).show()
                        sessionCount = 0
                        updateCapCount()
                        refreshList()
                    }
                    is M3TrackProtocol.TrackResult.Error -> {
                        val msg = when (result.code) {
                            "exists" -> "同名航迹已存在"
                            "badname" -> "名称不合法"
                            "empty" -> "采集为空"
                            "io" -> "存储写入失败"
                            else -> "保存失败: ${result.code}"
                        }
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                    else -> Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun updateCapCount() {
        tvCapCount.text = "已采 $sessionCount 点"
        btnCapSave.isEnabled = sessionCount > 0 && M3WidgetController.isPayloadConnected()
        btnCapture.isEnabled = M3WidgetController.isPayloadConnected()
        btnCapClear.isEnabled = sessionCount > 0 && M3WidgetController.isPayloadConnected()
    }

    // ==================== 执行进度与中止 ====================

    private fun setupProgress() {
        btnAbort.setOnClickListener {
            M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.ABORT) { result ->
                mainHandler.post {
                    when (result) {
                        is M3TrackProtocol.TrackResult.Ok -> {
                            Toast.makeText(this, "中止指令已发送", Toast.LENGTH_SHORT).show()
                        }
                        else -> Toast.makeText(this, "中止失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun updateProgress(state: String, cur: Int, total: Int, name: String) {
        if (total > 0) {
            pbExec.max = total
            pbExec.progress = cur.coerceIn(0, total)
        }
        tvProgress.text = "$cur/$total · $state" + if (name.isNotEmpty()) " · $name" else ""

        when (state) {
            "RUN" -> {
                executing = true
                layoutProgress.visibility = View.VISIBLE
                btnAbort.isEnabled = true
            }
            "DONE" -> {
                executing = false
                tvProgress.text = "$cur/$total · 完成 · $name"
                btnAbort.isEnabled = false
                Toast.makeText(this, "航迹执行完成", Toast.LENGTH_SHORT).show()
            }
            "ABORT" -> {
                executing = false
                tvProgress.text = "$cur/$total · 已中止 · $name"
                btnAbort.isEnabled = false
                Toast.makeText(this, "航迹已中止于第 $cur 点", Toast.LENGTH_LONG).show()
            }
            "ERR" -> {
                executing = false
                tvProgress.text = "$cur/$total · 出错 · $name"
                btnAbort.isEnabled = false
                Toast.makeText(this, "航迹执行出错", Toast.LENGTH_LONG).show()
            }
            "IDLE" -> {
                executing = false
                layoutProgress.visibility = View.GONE
            }
        }
    }

    // ==================== RTK 轮询 ====================

    private val rtkPollRunnable = object : Runnable {
        override fun run() {
            pollRtkOnce()
            mainHandler.postDelayed(this, RTK_POLL_MS)
        }
    }

    private fun pollRtkOnce() {
        if (!M3WidgetController.isPayloadConnected()) {
            tvRtk.text = "RTK: --"
            tvRtk.setTextColor(Color.parseColor("#5F6368"))
            rtkFixed = false
            refreshExecButtonState()
            return
        }
        M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.RTK) { result ->
            mainHandler.post {
                when {
                    result is M3TrackProtocol.TrackResult.Ok -> {
                        val rtk = M3TrackProtocol.parseRtk(result.fields)
                        if (rtk != null) {
                            rtkFixed = rtk.fixed
                            val label = if (rtk.fixed) "RTK: 固定解 ★${rtk.satellites}"
                                        else "RTK: ${if (rtk.solution == 0) "无" else "浮点"}(${rtk.satellites}★)"
                            tvRtk.text = label
                            tvRtk.setTextColor(
                                Color.parseColor(if (rtk.fixed) "#137333" else "#B06000"))
                        } else {
                            tvRtk.text = "RTK: 解析失败"
                            tvRtk.setTextColor(Color.parseColor("#C5221F"))
                            rtkFixed = false
                        }
                    }
                    // 让路: 链路正常, 只是本次轮询为用户操作(采点/保存/执行)让位。
                    // **必须保持上次的显示与 rtkFixed 不变** —— 若在这里把 rtkFixed 清成
                    // false, 原本已固定解的状态会被误判为"不可执行", 直接禁掉执行按钮,
                    // 同时界面会闪成 "RTK: --" 让人误以为链路断了。
                    result is M3TrackProtocol.TrackResult.Yielded -> { /* 静默保持现状 */ }
                    else -> {
                        tvRtk.text = "RTK: --"
                        tvRtk.setTextColor(Color.parseColor("#5F6368"))
                        rtkFixed = false
                    }
                }
                refreshExecButtonState()
            }
        }
    }

    /** 执行按钮的可用性由 RTK 固定解 + 非执行中 共同决定 */
    private fun refreshExecButtonState() {
        // 列表里的执行按钮由 adapter 内部根据 sane 控制; 这里只影响全局状态提示
        // (实际执行入口在 adapter 的 onExec → confirmExec, 那里再判 rtkFixed)
    }

    // ==================== StatusListener: MOP 状态变化 ====================

    override fun onStatusChanged(state: ConnState, detail: String) {
        mainHandler.post {
            val (color, text) = when (state) {
                ConnState.CONNECTED -> Color.parseColor("#137333") to "MOP 已连接"
                ConnState.WARMING_UP -> Color.parseColor("#B06000") to "链路预热中"
                ConnState.CONNECTING -> Color.parseColor("#B06000") to "连接中"
                ConnState.DISCONNECTED -> Color.parseColor("#C5221F") to "MOP 未连接"
            }
            layoutStatus.backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            tvConn.text = text
            tvConnDetail.text = detail
            updateCapCount()
            // 断连时若正在执行, 显示提示但不自动中止(服务端仍在跑)
            if (state != ConnState.CONNECTED && executing) {
                tvProgress.text = "${tvProgress.text} · 链路重连中, 任务由机载端继续"
            }
            // 重连后同步执行状态
            if (state == ConnState.CONNECTED) {
                syncExecStatus()
            }
        }
    }

    /** 重连后向服务端查询当前执行状态, 避免 UI 与服务端失联 */
    private fun syncExecStatus() {
        M3WidgetController.sendTrackRequest(M3TrackProtocol.Verb.STAT) { result ->
            mainHandler.post {
                if (result is M3TrackProtocol.TrackResult.Ok) {
                    val st = M3TrackProtocol.parseStatus(result.fields)
                    if (st != null) {
                        updateProgress(st.state, st.curIdx, st.total, st.name)
                    }
                }
            }
        }
    }

    // ==================== TrackEventListener: 服务端主动推送 ====================

    override fun onTrackEvent(event: M3TrackProtocol.TrackEvent) {
        lastEvtMs = System.currentTimeMillis()
        mainHandler.post {
            updateProgress(event.state, event.idx, event.total, event.name)
        }
    }
}
