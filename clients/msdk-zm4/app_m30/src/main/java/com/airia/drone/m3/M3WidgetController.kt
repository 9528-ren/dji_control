package com.airia.drone.m3

import dji.v5.ux.gimbal.GimbalTaskPriority
import android.os.Handler
import android.os.Looper
import android.util.Log
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.mop.PipelineDeviceType
import dji.sdk.keyvalue.value.mop.TransmissionControlType
import dji.sdk.keyvalue.value.payload.WidgetType
import dji.sdk.keyvalue.value.payload.WidgetValue
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.DJIPipeLineError
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.payload.PayloadCenter
import dji.v5.manager.aircraft.payload.PayloadIndexType
import dji.v5.manager.interfaces.IPayloadManager
import dji.v5.manager.mop.PipelineManager
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 妙算3 控件控制器 (MOP 通道 8888 + Widget 兜底)
 *
 * 保留全部既有公开 API, 不影响 M3WidgetFloatingService / M3EntryStatusView 等调用方。
 *
 * ==== 延迟与状态准确性优化(2026-11-12) ====
 * 1. 移除 RC 侧周期心跳: 原实现每 2 秒 writeData 一次, 与指令共用 writeLock,
 *    一旦遭遇 TIMEOUT(本链路约每 25 秒一次)会持锁阻塞数十秒, 期间所有按钮指令排队
 *    —— 这是"用一会儿之后延迟变大"的主因。妙算服务端已每 3 秒主动下发 HB,
 *    RC 侧心跳纯属冗余。startHeartbeat/stopHeartbeat 语义改为被动链路监测看门狗。
 *
 * 2. connect 重试循环与指令发送拆分为两个独立线程池, 重连等待期间指令不再被串行阻塞。
 *
 * 3. 连接后预热: MOP RELIABLE 通道首次 writeData 存在建链协商阻塞(实测 24~25 秒),
 *    用预热包一次性吸收, 之后指令实测 144ms。
 *
 * 4. 新增 WARMING_UP 状态: connectPipeline 返回成功仅代表管道已建立, 并不代表数据面
 *    已打通。预热完成前状态横幅显示橙色"链路预热中", 避免绿灯期间点击无效。
 *    预热期间 connected 保持 false, 指令自动走 Widget 兜底, 不会撞上预热占用的 writeLock。
 *
 * 5. 指令送达确认: 仅凭 writeData 返回无错不足以证明送达(实测出现过 RC 报成功、
 *    妙算端完全没有收到指令的情况)。改为等待妙算端回包(OK / ERROR:unknown)作为凭证。
 *    确认失败时不重发、不回落 Widget, 避免飞行动作被执行两次。
 */
object M3WidgetController {
    private const val TAG = "M3WidgetController"
    private const val CHANNEL_ID = 8888

    /** 连续写超时上限: 单次 TIMEOUT 不判死(妙算侧日志证明此时对端链路仍活) */
    private const val WRITE_TIMEOUT_TOLERANCE = 3

    /** 预热最大尝试次数(含首次)。预热失败不代表链路死, 实测失败后指令仍可能正常 */
    private const val WARMUP_MAX_TRIES = 2

    /** 预热重试间隔 */
    private const val WARMUP_RETRY_DELAY_MS = 1500L

    /**
     * 妙算服务端心跳周期。本值必须与服务端 MopCommandServer 的
     * kHeartbeatIntervalMs 保持一致, 否则看门狗误判。
     *
     * 演进: 3000 -> 15000(独立 SendLoop 重构) -> **5000**。
     * 改 5000 的原因: 服务端原实现只在发送队列皆空时才发心跳, 队列被
     * 高频检测框/升级分片占满时心跳被饿死, 35 秒阈值必然触发误判重连。
     * 服务端已改为"心跳按时间独立判定", 并缩短到 5 秒留足余量。
     * 现役合并版载荷(c800bc1) NetPushLoop 实测 HB 周期 5s, 以设备端为准;
     * 若将来切回 15s 心跳的固件, 本值需同步调整。
     */
    private const val SERVER_HB_MS = 5_000L

    /**
     * 链路判死阈值 = 2 个服务端心跳周期 + 5 秒余量。
     *
     * 修正说明: 原值为 12 秒(按服务端 3 秒心跳 × 4 周期设定)。服务端改为 15 秒后,
     * 12 秒阈值必然在每个心跳间隔内触发 —— 实测表现为链路每 12~15 秒被误判中断并重连
     * (日志: "12812ms 无数据, 判定链路中断")。虽然重连很快(约 73ms), 但指令若撞上
     * 重连窗口会退化为 Widget 兜底, 且 ACK 等待可能超时。
     *
     * 取 "2 周期 + 5 秒" 的权衡: 既不误判, 又能在真实断链后尽快恢复。
     * 服务端心跳改 5 秒后本值 = 15 秒(原 35 秒)。实测服务端心跳稳定
     * 4.3~5.1 秒, 15 秒阈值有 3 倍余量; 且服务端已修掉"队列满则心跳饿死",
     * 不会再出现长间隔。缩短阈值让真实断链的恢复更快。
     * 被动监测, 不产生任何写操作。
     */
    private const val RX_DEAD_MS = SERVER_HB_MS * 2 + 5_000L

    /** 看门狗轮询间隔 */
    private const val WATCHDOG_INTERVAL_MS = 1_000L

    /** 指令送达确认等待上限 */
    private const val CMD_ACK_TIMEOUT_MS = 4000L

    enum class ConnState { DISCONNECTED, CONNECTING, WARMING_UP, CONNECTED }

    interface StatusListener {
        fun onStatusChanged(state: ConnState, detail: String)
    }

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

        val isFlightCommand: Boolean
            get() = this != PITCH_UP && this != PITCH_DOWN && this != RECENTER
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    // 原名 heartbeating, 现语义为"链路监测看门狗运行中"
    private val heartbeating = AtomicBoolean(false)
    private val connected = AtomicBoolean(false)
    private val connecting = AtomicBoolean(false)
    private val warming = AtomicBoolean(false)
    private val shouldDisconnect = AtomicBoolean(false)

    // 拆分线程池: 连接重试循环不再阻塞指令发送
    private val connectExecutor = Executors.newSingleThreadExecutor()
    private val cmdExecutor = Executors.newSingleThreadExecutor()
    private val voiceExecutor = Executors.newSingleThreadExecutor()
    private val motionSequence = AtomicInteger(0)

    private val voiceStatusListeners = java.util.concurrent.CopyOnWriteArrayList<(List<String>) -> Unit>()
    private val keywordListening = AtomicBoolean(false)
    private val voiceActionActive = AtomicBoolean(false)
    private val motionLinkEpoch = AtomicInteger(0)
    private val fastMotionSender = FastMotionSender(
        write = { bytes, valid -> writeData(bytes, shouldSend = valid) },
        trace = { VoiceLatencyTrace.event(it) }
    )

    fun setKeywordListening(active: Boolean) { keywordListening.set(active) }
    fun setVoiceActionActive(active: Boolean) { voiceActionActive.set(active) }
    fun registerVoiceStatusListener(listener: (List<String>) -> Unit, register: Boolean) {
        if (register) voiceStatusListeners.addIfAbsent(listener) else voiceStatusListeners.remove(listener)
    }

    // ---- 云端桥接钩子 ----

    private val writeLock = Any()

    // 连续写超时计数(受 writeLock 保护)
    private var writeTimeoutStreak = 0

    // 最近一次成功收到字节的时刻, 由 read 线程更新, 看门狗读取
    @Volatile private var lastRxMs = 0L

    // 妙算端回包(按行)队列, 用于指令送达确认; HB 心跳包不入队
    private val rxQueue = LinkedBlockingQueue<String>()

    /**
     * 接收字节缓冲: 按**字节**累积, 找到 '\n' 后才对该行字节整体用 UTF-8 解码。
     *
     * 修复的缺陷: 原实现为 rxLineBuf.append(String(buf, 0, len)), 即每收到一个 4096
     * 字节包就立刻用平台默认字符集解码再拼字符串。中文 UTF-8 是多字节编码, 若某个汉字
     * 正好跨包边界被切成两半, 前半截会解成乱码且无法与后半截重新拼合 —— 航迹名含中文时
     * 必现, 导致名称错乱、后续 LIST/GET/DEL 全部匹配不上。
     *
     * 改为字节级累积后, 解码只发生在"完整一行"上, 跨包汉字会在整行凑齐后才解码, 不会损坏。
     * 仅 read 线程访问, 无需加锁。
     */
    private val readLifecycle = MopReadLifecycle()

    /** 单行字节上限: 防御异常数据流(长时间无 '\n')导致缓冲无限增长而 OOM */
    private val maxRxLineBytes = 65536

    // ==================== 航迹命令通道(与飞行指令完全隔离) ====================

    /** 航迹响应/事件行队列: 只收 "TRK," 开头的行, 由 dispatchLoop 消费 */
    private val trackQueue = LinkedBlockingQueue<String>()

    /** 在途航迹请求: rid -> 待完成项。由 dispatchLoop 路由响应, 超时由 dispatchLoop 清理 */
    private val pendingTracks = ConcurrentHashMap<Int, PendingTrack>()

    /** 航迹事件监听器(服务端主动推送的 TRK,EVT 行) */
    private val trackListeners = CopyOnWriteArrayList<TrackEventListener>()

    /** 航迹请求串行执行器: 同一时刻只允许一个未完成请求, rid 只是双保险 */
    private val trackExecutor = Executors.newSingleThreadExecutor()
    private val traceExecutor = Executors.newSingleThreadExecutor()

    /**
     * RTK 轮询在途去重标志。
     *
     * 单线程执行器是 FIFO: RTK 每 [M3TrackActivity.RTK_POLL_MS] 排一个新任务, 而单次
     * RTK 最坏占用执行线程一整个超时时长。链路慢时(实测往返 >3s)任务产生快于消费,
     * 队列无限积压, 用户的采点/保存会被排在几十个 RTK 之后**永远轮不到**(实测已发生:
     * 点"记录此点"后日志只有 RTK 超时, 一条 CAPTURE 都没发出)。
     * 故此标志保证**同一时刻至多一个 RTK 在途或排队**, 后到的轮询直接丢弃。
     */
    private val rtkInFlight = AtomicBoolean(false)

    /**
     * 在途的**用户主动操作**数(采点/保存/删除/执行/列表/详情等非轮询请求)。
     * 正在等待响应的 RTK 轮询发现该值 >0 时, 立即放弃等待并让路, 使用户操作插队执行。
     */
    private val userOpsPending = AtomicInteger(0)

    /** 航迹分发循环运行标志与线程(与读循环同生命周期) */
    @Volatile private var dispatching = false
    private var dispatchThread: Thread? = null

    /**
     * 各动词的等待超时(ms)。
     *
     * **实测校准(2026-11-17, 两轮)**:
     *   第一轮设 3000ms → 真机往返 3.3s+, 每轮必超时;
     *   第二轮设 8000ms → 仍见响应在超时后 0.4~0.6s 才到(往返约 8.5~9s)。
     * 该链路(MOP over USB-FFS)本就有周期性 writeData TIMEOUT 与建链协商, 时延抖动大。
     * 超时过短的代价是"假失败": 响应晚到时 rid 已从 pendingTracks 移除, 被当 unknown 丢弃,
     * 用户看到的是永远查不到/采不上, 而载荷其实一直在正常回复。
     * 故查询/写类统一给 15s, EXEC 与多行聚合给 20s。
     * **长超时不会堵塞界面**, 因为已有两道保护: RTK 轮询去重(同时至多一个在途) +
     * 用户操作优先(轮询在等待中主动让路), 见 sendTrackRequest。
     */
    private fun trackTimeoutMs(verb: M3TrackProtocol.Verb): Long = when (verb) {
        M3TrackProtocol.Verb.EXEC, M3TrackProtocol.Verb.EXEC_V2 -> 20000L
        M3TrackProtocol.Verb.LIST, M3TrackProtocol.Verb.GET -> 20000L
        else -> 15000L  // HELLO / RTK / BEGIN / CLEAR / STAT / CAPTURE / SAVE / DEL / ABORT
    }

    /** 航迹事件监听接口 */
    interface TrackEventListener {
        fun onTrackEvent(event: M3TrackProtocol.TrackEvent)
    }

    /** 一次在途航迹请求的上下文 */
    private class PendingTrack(
        val rid: Int,
        val verb: M3TrackProtocol.Verb,
        var deadlineMs: Long
    ) {
        // 多行响应(LIST/GET)的聚合缓冲
        val items = ArrayList<M3TrackProtocol.TrackItem>()
        val points = ArrayList<M3TrackProtocol.TrackPoint>()
        var listTotal = 0
        var detailName = ""
        var detailTotal = 0
        var detailFingerprint = ""
        var detailDirty = false
        var detailCount = -1
        var detailOffset = 0
        var malformed = false
        var traceHeader: M3TrackProtocol.TraceHeader? = null
        val tracePoints = ArrayList<M3TrackProtocol.TracePoint>()

        /**
         * 结果与完成标志。**必须先写 result 再写 done**: 二者都是 volatile,
         * 写 result 对写 done 有 happens-before 序, 因此轮询线程一旦看到 done=true,
         * 必然能看到已赋值的 result。若顺序颠倒(或 result 非 volatile), 轮询线程可能
         * 在 done=true 时读到 null, 导致 cb 不触发、UI 按钮永久卡死。
         */
        @Volatile var result: M3TrackProtocol.TrackResult? = null
        @Volatile var done = false
    }

    private var currentDeviceType = PipelineDeviceType.PAYLOAD

    /**
     * MOP 管道要连接的挂载口候选顺序。
     *
     * 3 参数版 connectPipeline(channelId, deviceType, ctlType) 内部硬编码委托为
     * ComponentIndexType.LEFT_OR_MAIN(0), 即永远连主挂载位。M4E 载荷在机体主位可命中;
     * M400 载荷挂在 E3(PORT_3, 枚举值 20003)时 index 0 为空, 飞机侧 MOP 路由直接拒绝
     * (App 收 CONNECTION_REFUSED, 载荷侧永远等不到 accept)。故改用 4 参数重载逐个试连。
     */
    private val MOUNT_INDEX_CANDIDATES = listOf(
        ComponentIndexType.LEFT_OR_MAIN,
        ComponentIndexType.PORT_1,
        ComponentIndexType.PORT_2,
        ComponentIndexType.PORT_3,
        ComponentIndexType.PORT_4,
        ComponentIndexType.UP,
        ComponentIndexType.RIGHT,
        ComponentIndexType.PORT_5,
        ComponentIndexType.PORT_6,
        ComponentIndexType.PORT_7
    )

    /** 本次连接实际命中的挂载口; disconnect 必须用同一 index, 否则拆不掉那条管道 */
    @Volatile private var currentMountIndex: ComponentIndexType = ComponentIndexType.LEFT_OR_MAIN

    /** 上次成功命中的挂载口/设备类型(内存记忆): 重连时优先试, 避免整轮盲扫 */
    @Volatile private var lastGoodMount: ComponentIndexType? = null
    @Volatile private var lastGoodType: PipelineDeviceType? = null

    @Volatile private var lastDetail = "通道 $CHANNEL_ID · 未开始连接"
    private val listeners = CopyOnWriteArrayList<StatusListener>()

    @Volatile private var reading = false
    private var readThread: Thread? = null
    private var watchdogThread: Thread? = null

    // ==================== 状态监听 ====================

    fun registerStatusListener(listener: StatusListener, register: Boolean, sticky: Boolean = true) {
        if (register) {
            if (!listeners.contains(listener)) listeners.add(listener)
            if (sticky) {
                val s = getState()
                val d = lastDetail
                mainHandler.post { listener.onStatusChanged(s, d) }
            }
        } else {
            listeners.remove(listener)
        }
    }

    fun getState(): ConnState = when {
        connected.get() -> ConnState.CONNECTED
        warming.get() -> ConnState.WARMING_UP
        connecting.get() -> ConnState.CONNECTING
        else -> ConnState.DISCONNECTED
    }

    fun isConnecting(): Boolean = connecting.get()

    fun isWarmingUp(): Boolean = warming.get()

    /** 语义已变更为"链路监测看门狗运行中", API 名保持不变以兼容既有调用方 */
    fun isHeartbeatRunning(): Boolean = heartbeating.get()

    private fun publishState(detail: String) {
        lastDetail = detail
        val s = getState()
        mainHandler.post {
            for (l in listeners) {
                try { l.onStatusChanged(s, detail) } catch (e: Throwable) {
                    Log.w(TAG, "listener error: ${e.message}")
                }
            }
        }
    }

    // ==================== 连接管理 ====================

    fun connect() {
        if (connecting.get() || connected.get() || warming.get()) {
            publishState(
                when (getState()) {
                    ConnState.CONNECTED -> "通道 $CHANNEL_ID · 已连接"
                    ConnState.WARMING_UP -> "通道 $CHANNEL_ID · 链路预热中..."
                    else -> "通道 $CHANNEL_ID · 正在连接..."
                }
            )
            return
        }
        connecting.set(true)
        shouldDisconnect.set(false)
        publishState("通道 $CHANNEL_ID · 正在连接...")

        connectExecutor.execute {
            try {
                PipelineManager.getInstance().init()
            } catch (e: Throwable) {
                Log.w(TAG, "PipelineManager.init(): ${e.message}")
            }
            while (!shouldDisconnect.get()) {
                try {
                    // 重连前先停掉旧读循环: 看门狗判死走 connect() 时旧读线程可能仍在跑
                    // (reading=true), 不清会让 startReadLoop 早退, 新管道沿用旧的半行缓冲
                    // 与陈旧航迹队列, 首行错乱。stopReadLoop 同时递增链路世代并取消在途指令。
                    stopReadLoop()
                    // 重连前先清理可能半关闭的旧管道, 否则通道被占用一直 NOT_READY
                    runCatching {
                        if (PipelineManager.getInstance().pipelines[CHANNEL_ID] != null) {
                            PipelineManager.getInstance().disconnectPipeline(
                                currentMountIndex, CHANNEL_ID, currentDeviceType, TransmissionControlType.STABLE
                            )
                            Thread.sleep(300)
                        }
                    }
                    Log.i(TAG, "MOP connect start, channel=$CHANNEL_ID")
                    // 逐个挂载口 × 两种设备类型试连。旧实现只连 LEFT_OR_MAIN,
                    // 在 M400 这类多口机型上目标口错位, 必然 CONNECTION_REFUSED。
                    var lastError: IDJIError? = null
                    // 命中口记忆: 上次成功的挂载口/设备类型排到候选首位, 重连不再从
                    // LEFT_OR_MAIN 盲扫 10 口×2 类型(M400 载荷在 PORT_3, 前面空口逐个
                    // 失败耗时, 全扫一轮可达数十秒)。仅内存记忆, 进程重启后回默认顺序。
                    val goodMount = lastGoodMount
                    val goodType = lastGoodType
                    val mounts = if (goodMount != null)
                        listOf(goodMount) + MOUNT_INDEX_CANDIDATES.filter { it != goodMount }
                    else MOUNT_INDEX_CANDIDATES
                    val types = if (goodType != null)
                        listOf(goodType) + listOf(PipelineDeviceType.PAYLOAD, PipelineDeviceType.ONBOARD).filter { it != goodType }
                    else listOf(PipelineDeviceType.PAYLOAD, PipelineDeviceType.ONBOARD)
                    for (mountIndex in mounts) {
                        if (shouldDisconnect.get()) break
                        for (deviceType in types) {
                            // 本 SDK 以 error==null 表示成功, 抛异常时绝不能让 error 落到
                            // null —— 那会被当成"连接成功"。用显式 built 标志表达结果。
                            var error: IDJIError? = null
                            var built = false
                            try {
                                error = PipelineManager.getInstance().connectPipeline(
                                    mountIndex, CHANNEL_ID, deviceType, TransmissionControlType.STABLE
                                )
                                built = (error == null)
                            } catch (t: Throwable) {
                                Log.w(TAG, "MOP connectPipeline threw on $mountIndex/$deviceType: ${t.message}")
                                built = false
                            }
                            if (built) {
                                Log.i(TAG, "MOP pipeline built, mountIndex=$mountIndex deviceType=$deviceType, warming up")
                                currentMountIndex = mountIndex
                                currentDeviceType = deviceType
                                lastGoodMount = mountIndex
                                lastGoodType = deviceType
                                connecting.set(false)
                                // 注意: 此时不置 connected —— 管道已建立但数据面尚未打通,
                                // 预热期间指令走 Widget 兜底, 避免撞上预热占用的 writeLock
                                warming.set(true)
                                lastRxMs = System.currentTimeMillis()
                                publishState("通道 $CHANNEL_ID · $mountIndex · $deviceType · 链路预热中(约24秒)")
                                startReadLoop()
                                warmUpLink()
                                return@execute
                            } else {
                                lastError = error
                                Log.w(TAG, "MOP fail ($mountIndex/$deviceType): ${error?.description() ?: "exception"}")
                                if (!shouldDisconnect.get()) {
                                    publishState("通道 $CHANNEL_ID · 重试中($mountIndex/${error?.errorCode() ?: "exception"})")
                                }
                            }
                        }
                    }
                    if (!shouldDisconnect.get()) {
                        val code = lastError?.errorCode()?.toString() ?: "none"
                        publishState("通道 $CHANNEL_ID · 各挂载口均无载荷响应($code), 2秒后重试")
                        Log.w(TAG, "MOP: all ${MOUNT_INDEX_CANDIDATES.size} mount indexes exhausted, last error=$code")
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "MOP not ready: ${e.message}")
                    if (!shouldDisconnect.get()) {
                        publishState("通道 $CHANNEL_ID · MOP 未就绪, 2秒后重试")
                    }
                }
                Thread.sleep(2000)
            }
            connecting.set(false)
            if (!connected.get()) publishState("通道 $CHANNEL_ID · 连接已取消")
        }
    }

    /**
     * 预热链路: 连接建立后立刻发包, 吸收 MOP RELIABLE 通道首次写入的建链协商阻塞
     * (实测 24~25 秒), 使用户随后点击的指令即可低延迟发送(实测 144ms)。
     *
     * 用 HEARTBEAT: 妙算服务端对其特判只回 OK, 不会记为 unknown 指令。
     * 预热失败自动重试; 即便全部失败仍标记为 CONNECTED —— 实测存在预热失败但
     * 后续指令正常的情况, 真正的死链由看门狗在 12 秒内捕获。
     */
    private fun warmUpLink() {
        Thread {
            var ok = false
            var totalCost = 0L
            for (attempt in 1..WARMUP_MAX_TRIES) {
                if (shouldDisconnect.get()) break
                val t0 = System.currentTimeMillis()
                // allowReconnect=false: 预热自身的失败由本方法重试, 不触发外层重连
                ok = writeData("HEARTBEAT\n".toByteArray(), allowReconnect = false)
                val cost = System.currentTimeMillis() - t0
                totalCost += cost
                Log.i(TAG, "warmup try$attempt ok=$ok cost=${cost}ms")
                if (ok) break
                if (attempt < WARMUP_MAX_TRIES) Thread.sleep(WARMUP_RETRY_DELAY_MS)
            }

            warming.set(false)
            // 预热期间用户可能已点"断开": 此时必须保持断开态, 不得回写 connected
            if (shouldDisconnect.get()) {
                Log.i(TAG, "warmup aborted by disconnect request")
                publishState("通道 $CHANNEL_ID · 已断开")
                return@Thread
            }
            lastRxMs = System.currentTimeMillis()
            connected.set(true)
            writeTimeoutStreak = 0

            if (ok) {
                publishState("通道 $CHANNEL_ID · $currentDeviceType · 链路正常(预热${totalCost}ms)")
            } else {
                Log.w(TAG, "warmup not confirmed after $WARMUP_MAX_TRIES tries, mark connected anyway")
                publishState("通道 $CHANNEL_ID · $currentDeviceType · 预热未确认, 首条指令可能较慢")
            }
            // 预热结束后才启动看门狗: 预热期间通道尚未通流, 收不到字节属正常,
            // 过早启动会在预热中途误判"12秒无数据"而触发无谓重连
            startHeartbeat(0)
        }.apply { isDaemon = true; name = "m3-warmup"; start() }
    }

    fun disconnect() {
        shouldDisconnect.set(true)
        connected.set(false)
        connecting.set(false)
        warming.set(false)
        stopHeartbeat()
        stopReadLoop()
        try {
            PipelineManager.getInstance().disconnectPipeline(
                currentMountIndex, CHANNEL_ID, currentDeviceType, TransmissionControlType.STABLE
            )
        } catch (e: Throwable) {
            Log.w(TAG, "disconnect error: ${e.message}")
        }
        Log.i(TAG, "MOP disconnected")
        publishState("通道 $CHANNEL_ID · 已断开")
    }

    fun isPayloadConnected(): Boolean = connected.get()

    @Volatile internal var cloudStatusObserver: ((String) -> Unit)? = null

    internal fun sendCloudStatusQuery(line: String, isCurrent: () -> Boolean) {
        writeData((line + "\n").toByteArray(Charsets.UTF_8), allowReconnect = false) {
            connected.get() && isCurrent()
        }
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

    // ==================== 接收排空 + 被动链路监测 ====================

    /**
     * 持续 readData 排空入向数据。妙算端每 3 秒回一次 HB, 若不消费,
     * SDK 接收缓冲积满会关闭通道。同时按行解析回包供送达确认使用,
     * 并记录最后收包时刻供看门狗判活。
     *
     * 循环条件不依赖 connected: 预热阶段 connected 仍为 false, 但服务端 HB 已在下发,
     * 此时若不排空会导致缓冲积满而断链。
     */
    private fun startReadLoop() {
        if (reading) return
        reading = true
        // 重置字节缓冲: 重连会重新进入本方法。若不清空, 上一条连接遗留的半行
        // (无 '\n' 结尾)会与新连接的首包拼接, 导致首行错乱。
        val readSession = readLifecycle.begin()
        // 清空航迹队列里的陈旧行: 上一条连接遗留的 TRK 响应/事件若不清, 会与新连接混淆
        trackQueue.clear()
        // 分发循环随读循环一起启动(而非仅发请求时才启动): 执行航迹期间服务端会主动推
        // EVT 事件, 即使 App 没发起请求也必须有人消费 trackQueue, 否则队列堆积。
        startDispatchLoop()
        readThread = Thread {
            // Session-local buffers prevent a late SDK read from corrupting a new connection.
            var rxBytes = ByteArray(8192)
            var rxLen = 0
            fun growRxBuffer(needed: Int) {
                var size = rxBytes.size
                while (size < needed) size *= 2
                rxBytes = rxBytes.copyOf(size)
            }
            val buf = ByteArray(4096)
            var drainCount = 0L
            while (reading && !shouldDisconnect.get() && readLifecycle.current(readSession)) {
                val pipeline = try {
                    PipelineManager.getInstance().pipelines[CHANNEL_ID]
                } catch (e: Throwable) { null }
                if (pipeline == null) {
                    if (!readLifecycle.pause(50)) break
                    continue
                }
                val res = try {
                    pipeline.readData(buf)
                } catch (t: Throwable) { null }
                if (!readLifecycle.current(readSession) || Thread.currentThread().isInterrupted) break
                val len = res?.length ?: -1
                if (len > 0) {
                    drainCount++
                    lastRxMs = System.currentTimeMillis()

                    // 字节级累积(见 rxBytes 注释): 解码推迟到整行凑齐, 跨包汉字不会损坏
                    if (rxLen + len > rxBytes.size) growRxBuffer(rxLen + len)
                    System.arraycopy(buf, 0, rxBytes, rxLen, len)
                    rxLen += len

                    // 逐字节找 '\n'(0x0A), 每凑齐一行才对这一行的字节做 UTF-8 解码
                    var search = 0
                    var lineStart = 0
                    while (search < rxLen && readLifecycle.current(readSession)) {
                        if (rxBytes[search] == 0x0A.toByte()) {
                            val line = String(rxBytes, lineStart, search - lineStart,
                                Charsets.UTF_8).trim()
                            if (line.isNotEmpty()) cloudStatusObserver?.invoke(line)
                            if (line.isNotEmpty() && line != "HB" && !line.startsWith("TRK,cloud-")) {
                                // 协议分流(关键): 航迹响应/事件走独立队列, 由 dispatchLoop 消费;
                                // 其余行照旧进 rxQueue 供飞行指令 ACK 使用。
                                // 二者若共用一个队列, writeCmdWithAck 发送前的 clear() 会吞掉
                                // 在途的航迹数据, 且航迹多行响应会干扰 OK/ERROR: 前缀判定。
                                if (line.startsWith("NET,")) {
                                    networkListeners.forEach { listener ->
                                        try { listener(line) } catch (error: Exception) {
                                            Log.w(TAG, "Network response listener failed", error)
                                        }
                                    }
                                } else if(line.startsWith("RFRAME,")){
                                    mainHandler.post{visualListeners.forEach{try{it(line)}catch(_:Throwable){}}}
                                } else if(line.startsWith("VDET,")){
                                    visualFrame(line)
                                    // 任务期间载荷抑制 DET、只发 VDET; 主页面叠加层也要画,
                                    // 否则任务中目标在视野内却看不到框, 退出任务 DET 恢复才又有框。
                                    DetectionOverlay.parseVdet(line)?.let { s ->
                                        detListener?.let { l -> l.onDetection(s) }
                                    }
                                } else if (line.startsWith("TRK,")) {
                                    trackQueue.offer(line)
                                } else if (line.startsWith("UPG,")) {
                                    // 升级响应独立分流: 分片 ACK 量大(上千条),
                                    // 混入 rxQueue 会被 writeCmdWithAck 的 clear() 吞掉,
                                    // 也会干扰飞行指令的 OK/ERROR: 前缀判定。
                                    M3Upgrader.onResponseLine(line)
                                } else if (line.startsWith("DET,")) {
                                    // 检测框(自旧版移植): 即刻解析交叠加层, 不入队。
                                    // 每帧量大, 排队只会积压延迟框; 也不进 rxQueue 干扰 ACK。
                                    DetectionOverlay.parse(line)?.let { s ->
                                        detListener?.let { l -> l.onDetection(s) }
                                    }
                                } else if (line.startsWith("RTK,")) {
                                    // 载荷 1Hz 主动上报: RTK,<解状态>,<是否固定>,<星数>,<网络状态>
                                    // 与 DET 同样不入队(高频状态, 排队只会显示过期值)。
                                    parseRtkLine(line)?.let { st ->
                                        rtkListener?.let { l -> l.onRtkStatus(st) }
                                    }
                                } else if (line.startsWith("MAP,")) {
                                    // 建图响应: 独立分流, 不干扰飞行 ACK 判定。
                                    mapListener?.let { l -> l.onMapResponse(line) }
                                } else if (line.startsWith("REC,")) {
                                    // 录制响应: 独立分流, 不干扰飞行 ACK 判定。
                                    recListener?.let { l -> l.onRecResponse(line) }
                                } else {
                                    rxQueue.offer(line)
                                }
                            }
                            lineStart = search + 1
                        }
                        search++
                    }
                    // 丢弃已消费的字节, 未凑齐的半行留在缓冲头部等待后续包
                    if (lineStart > 0) {
                        val remain = rxLen - lineStart
                        if (remain > 0) {
                            System.arraycopy(rxBytes, lineStart, rxBytes, 0, remain)
                        }
                        rxLen = remain
                    }
                    // 溢出防御: 长时间收不到 '\n' 说明数据流异常, 丢弃而非无限增长
                    if (rxLen > maxRxLineBytes) {
                        Log.w(TAG, "rx buffer overflow ($rxLen bytes without newline), dropped")
                        rxLen = 0
                    }
                } else {
                    val ec = res?.error?.errorCode()
                    // 仅在链路已确立(connected)时, 通道关闭才判死并重连;
                    // 预热期间 NOT_READY 属正常过渡态
                    if (connected.get() &&
                        (ec == DJIPipeLineError.CLOSED || ec == DJIPipeLineError.NOT_CONNECTED)) {
                        Log.w(TAG, "read loop: channel closed ($ec), trigger reconnect")
                        connected.set(false)
                        publishState("通道 $CHANNEL_ID · 链路中断, 正在重连")
                        if (!shouldDisconnect.get()) connect()
                        break
                    }
                    if (!readLifecycle.pause(20)) break
                }
            }
            if (readLifecycle.current(readSession)) reading = false
            Log.i(TAG, "read loop exit, drained=$drainCount")
        }.apply { isDaemon = true; name = "m3-mop-read"; start() }
    }

    private fun stopReadLoop() {
        readLifecycle.invalidate()
        motionLinkEpoch.incrementAndGet()
        fastMotionSender.cancelAll()
        reading = false
        readThread?.interrupt()
        readThread = null
        // 分发循环与读循环同生命周期: 读循环停则分发循环也停
        stopDispatchLoop()
    }

    // ==================== 航迹命令通道 ====================

    /**
     * 航迹事件监听注册(register=true) / 注销(false)。
     * 监听器接收服务端主动推送的 TRK,EVT 行(航迹执行进度 RUN/DONE/ABORT/RTKLOSS/ERR)。
     */
    fun registerTrackListener(listener: TrackEventListener, register: Boolean) {
        if (register) {
            if (!trackListeners.contains(listener)) trackListeners.add(listener)
        } else {
            trackListeners.remove(listener)
        }
    }

    /**
     * 发送一条航迹命令并等待响应(异步)。
     *
     * 与飞行指令([sendWidgetAction])完全隔离:
     *  - 不走 Widget 兜底(航迹命令无对应控件, 且带参数无法用按钮索引表达),
     *    未连接直接回 [M3TrackProtocol.TrackResult.LinkDown];
     *  - 不触碰 rxQueue / writeCmdWithAck, 飞行指令的 ACK 语义一行未改;
     *  - 走独立 trackQueue + dispatchLoop, 支持多行响应聚合与事件推送。
     *
     * 重试策略见 [M3TrackProtocol.Verb.maxRetry]: 查询类幂等可重发, 写类/EXEC 严禁自动重发
     * (服务端可能已执行, 重发会导致重复采集/重复起飞航迹)。
     *
     * @param verb   命令动词
     * @param args   参数(名称类需先经 M3TrackProtocol.encodeName)
     * @param cb     结果回调(在 trackExecutor 线程触发, UI 侧需自行切主线程)
     */
    private val visualListeners=java.util.concurrent.CopyOnWriteArrayList<(String)->Unit>()
    private val visualLatest=java.util.concurrent.atomic.AtomicReference<String?>(null)
    private val visualPosted=AtomicBoolean(false)
    private val visualOpSequence=java.util.concurrent.atomic.AtomicLong(0)
    fun registerVisualListener(listener:(String)->Unit,register:Boolean){if(register)visualListeners.addIfAbsent(listener) else visualListeners.remove(listener)}
    private fun visualFrame(line:String){
        visualLatest.set(line)
        if(visualPosted.compareAndSet(false,true))mainHandler.post{
            visualPosted.set(false);visualLatest.getAndSet(null)?.let{value->visualListeners.forEach{try{it(value)}catch(_:Throwable){}}}
        }
    }
    fun isVoiceMotionActive(): Boolean = voiceActionActive.get()

    fun sendTrackRequest(
        verb: M3TrackProtocol.Verb,
        args: List<String> = emptyList(),
        cb: (M3TrackProtocol.TrackResult) -> Unit
    ) = sendTrackRequest(verb, args, { true }, cb)

    fun sendTrackRequest(
        verb: M3TrackProtocol.Verb,
        args: List<String>,
        isCurrent: () -> Boolean,
        cb: (M3TrackProtocol.TrackResult) -> Unit
    ) {
        if(verb in listOf(M3TrackProtocol.Verb.BOX_STOP,M3TrackProtocol.Verb.FOLLOW_STOP,M3TrackProtocol.Verb.FOLLOW_DETECT_STOP,M3TrackProtocol.Verb.TRACK_STOP,M3TrackProtocol.Verb.ABORT))M3CloudStatusRelay.cancelPendingVisualStart()
        val motionToken = if (verb == M3TrackProtocol.Verb.EXEC || verb == M3TrackProtocol.Verb.EXEC_V2 || verb == M3TrackProtocol.Verb.TRACK_STOP ||
            verb == M3TrackProtocol.Verb.TRACK_RETURN || verb == M3TrackProtocol.Verb.FOLLOW_START || verb == M3TrackProtocol.Verb.FOLLOW_RECON || verb == M3TrackProtocol.Verb.WIDGET_LATEST ||
            (verb == M3TrackProtocol.Verb.VOICE_LATEST && args.firstOrNull() != "STATUS"))
            motionSequence.incrementAndGet() else null
        val visualToken=if(verb in listOf(M3TrackProtocol.Verb.FOLLOW_RECON,M3TrackProtocol.Verb.FOLLOW_DETECT,M3TrackProtocol.Verb.FOLLOW_START,M3TrackProtocol.Verb.FOLLOW_STOP,M3TrackProtocol.Verb.FOLLOW_DETECT_STOP))visualOpSequence.incrementAndGet() else visualOpSequence.get()
        val isVisual=verb in listOf(M3TrackProtocol.Verb.FOLLOW_RECON,M3TrackProtocol.Verb.FOLLOW_DETECT,M3TrackProtocol.Verb.FOLLOW_START,M3TrackProtocol.Verb.FOLLOW_STOP,M3TrackProtocol.Verb.FOLLOW_DETECT_STOP,M3TrackProtocol.Verb.FOLLOW_STAT,M3TrackProtocol.Verb.FOLLOW_PING)
        val shouldSend = { isCurrent() && (motionToken == null || motionSequence.get() == motionToken) && (!isVisual || visualOpSequence.get()==visualToken) }
        if (!connected.get()) {
            cb(M3TrackProtocol.TrackResult.LinkDown)
            return
        }
        val isRoute=verb==M3TrackProtocol.Verb.EXEC || verb==M3TrackProtocol.Verb.EXEC_V2 || verb==M3TrackProtocol.Verb.TRACK_RETURN
        val wasRouteHeld=GimbalTaskPriority.isRouteHeld()
        val routeGeneration=if(isRoute)GimbalTaskPriority.beginTask() else null
        val wasFollowHeld=GimbalTaskPriority.isFollowHeld()
        val followGeneration=if(verb==M3TrackProtocol.Verb.FOLLOW_START||verb==M3TrackProtocol.Verb.FOLLOW_RECON)GimbalTaskPriority.beginFollowTask() else null
        val statusGeneration=motionSequence.get()
        startDispatchLoop()

        // Speech actions never queue behind response waiting or status polls.
        if (verb == M3TrackProtocol.Verb.RTK &&
            (keywordListening.get() || voiceActionActive.get())) {
            cb(M3TrackProtocol.TrackResult.Yielded)
            return
        }
        if (motionToken != null || verb == M3TrackProtocol.Verb.STAT || isVisual) {
            val epoch = motionLinkEpoch.get()
            val valid = { connected.get() && motionLinkEpoch.get() == epoch && shouldSend() }
            val rid = M3TrackProtocol.nextRid()
            val bytes = (M3TrackProtocol.build(rid, verb, args) + "\n").toByteArray(Charsets.UTF_8)
            val foreground = motionToken != null
            if (foreground) userOpsPending.incrementAndGet()
            try {
                fastMotionSender.send(rid, bytes, valid, trackTimeoutMs(verb)) { result ->
                    try {
                        if(followGeneration!=null && result is M3TrackProtocol.TrackResult.Error && !wasFollowHeld)GimbalTaskPriority.finishFollowTask(followGeneration)
                        if(followGeneration!=null && result !is M3TrackProtocol.TrackResult.Ok && GimbalTaskPriority.isFollowHeld()) {
                            mainHandler.postDelayed({if(connected.get() && motionSequence.get()==statusGeneration && visualOpSequence.get()==visualToken)
                                sendTrackRequest(M3TrackProtocol.Verb.FOLLOW_STAT){_ -> }},250)
                        }
                        // Page closure cancels its own polling. Reconcile here as well,
                        // so an uncertain/rejected START cannot strand a local gimbal lease.
                        if(verb in listOf(M3TrackProtocol.Verb.FOLLOW_STOP,M3TrackProtocol.Verb.FOLLOW_DETECT_STOP) && result is M3TrackProtocol.TrackResult.Ok) {
                            mainHandler.postDelayed({if(connected.get() && motionSequence.get()==statusGeneration && visualOpSequence.get()==visualToken)
                                sendTrackRequest(M3TrackProtocol.Verb.FOLLOW_STAT){_ -> }},300)
                        }
                        if(verb==M3TrackProtocol.Verb.FOLLOW_STAT && visualToken==visualOpSequence.get() && statusGeneration==motionSequence.get() && result is M3TrackProtocol.TrackResult.Ok)
                            GimbalTaskPriority.setFollowHeld(result.fields.getOrNull(3)=="1")
                        if(motionToken!=null && followGeneration==null && statusGeneration==motionSequence.get() && result is M3TrackProtocol.TrackResult.Ok)GimbalTaskPriority.setFollowHeld(false)
                        if(routeGeneration!=null && result is M3TrackProtocol.TrackResult.Error && !wasRouteHeld)
                            GimbalTaskPriority.finishTask(routeGeneration)
                        if(routeGeneration!=null && result !is M3TrackProtocol.TrackResult.Ok && GimbalTaskPriority.isHeld()) {
                            // Delivery can be uncertain. Reconcile once, rather than allowing
                            // an old background correction to compete with a still-running route.
                            mainHandler.postDelayed({if(connected.get() && motionSequence.get()==statusGeneration && GimbalTaskPriority.isHeld())
                                sendTrackRequest(M3TrackProtocol.Verb.STAT){_ -> }},250)
                        }
                        if(routeGeneration==null && followGeneration==null && motionToken!=null && statusGeneration==motionSequence.get() &&
                            result is M3TrackProtocol.TrackResult.Ok)
                            GimbalTaskPriority.setHeld(false) // Explicit new flight action supersedes the route.

                        if(verb==M3TrackProtocol.Verb.STAT && statusGeneration==motionSequence.get() && result is M3TrackProtocol.TrackResult.Ok)
                            M3TrackProtocol.parseStatus(result.fields)?.let{GimbalTaskPriority.setHeld(it.state in listOf("RUN","RETURN"))}
                        cb(result)
                    } finally { if (foreground) userOpsPending.decrementAndGet() }
                }
            } catch (error: Throwable) {
                if (foreground) userOpsPending.decrementAndGet()
                if(routeGeneration!=null && !wasRouteHeld)GimbalTaskPriority.finishTask(routeGeneration)
                if(followGeneration!=null && !wasFollowHeld)GimbalTaskPriority.finishFollowTask(followGeneration)
                cb(M3TrackProtocol.TrackResult.LinkDown)
            }
            return
        }

        // ---- 排队前处理: 轮询去重 + 用户操作计数 ----
        val isPoll = (verb == M3TrackProtocol.Verb.RTK)
        val foreground = !isPoll && verb != M3TrackProtocol.Verb.TRACE
        if (isPoll) {
            // 已有一个 RTK 在途或排队 → 直接丢弃本次轮询(幂等状态查询, 丢一次无害)。
            // 不做这一步的话, 链路偏慢时轮询任务产生快于消费, 会堵死整个串行队列。
            if (!rtkInFlight.compareAndSet(false, true)) {
                Log.d(TAG, "track RTK poll dropped: previous still in flight")
                cb(M3TrackProtocol.TrackResult.Yielded)
                return
            }
        }
        // 在入队时就递增(而非任务启动时), 这样**正在等待响应的** RTK 能立刻看到并让路,
        // 用户操作无需等当前这次 RTK 超时。
        if (foreground) userOpsPending.incrementAndGet()

        val executor = if (verb == M3TrackProtocol.Verb.VOICE_LATEST ||
            verb == M3TrackProtocol.Verb.WIDGET_LATEST) voiceExecutor else if (verb == M3TrackProtocol.Verb.TRACE) traceExecutor else trackExecutor
        try {
            executor.execute {
                var registered: PendingTrack? = null
                try {
                    if (!shouldSend()) {
                        cb(M3TrackProtocol.TrackResult.Yielded)
                        return@execute
                    }
                    val timeoutMs = trackTimeoutMs(verb)
                    var attempt = 0
                    // rid 在整个请求生命周期内复用: 重试时不换 rid, 否则第一次超时的迟到
                    // 响应到达时 pendingTracks 里已无该 rid, 会被 dispatchLoop 当作
                    // "unknown" 丢弃; 而第二次重试的新 rid 的响应可能还没到, 两次都超时。
                    val rid = M3TrackProtocol.nextRid()
                    val req = M3TrackProtocol.build(rid, verb, args)
                    val pending = PendingTrack(rid, verb, System.currentTimeMillis() + timeoutMs)
                    pendingTracks[rid] = pending
                    registered = pending

                    while (attempt <= verb.maxRetry) {
                        attempt++
                        // 重试时重置完成标志与结果, 复用同一 pending 对象
                        pending.done = false
                        pending.result = null
                        pending.items.clear();pending.points.clear();pending.tracePoints.clear()
                        pending.traceHeader=null;pending.malformed=false;pending.detailCount=-1
                        pending.deadlineMs = System.currentTimeMillis() + timeoutMs

                        if (!connected.get()) {
                            pendingTracks.remove(rid)
                            cb(M3TrackProtocol.TrackResult.LinkDown)
                            return@execute
                        }
                        // **发送前**再查一次让路: 执行器是 FIFO, 排队的 RTK 可能正好
                        // 排在用户操作前面。若不在发送前检查, 它会先占一次链路写入才让路,
                        // 既浪费带宽又把用户操作再往后推。
                        if (isPoll && userOpsPending.get() > 0) {
                            Log.i(TAG, "track RTK yielding before send (user op queued)")
                            pendingTracks.remove(rid)
                            cb(M3TrackProtocol.TrackResult.Yielded)
                            return@execute
                        }
                        Log.i(TAG, "track send rid=$rid verb=$verb args=$args")
                        writeData((req + "\n").toByteArray(Charsets.UTF_8), shouldSend = shouldSend)
                        if (!shouldSend()) {
                            pendingTracks.remove(rid)
                            cb(M3TrackProtocol.TrackResult.Yielded)
                            return@execute
                        }

                        // 阻塞等待 dispatchLoop 置位 done(done=true 时 result 必已可见,
                        // 见 finishTrack 的 volatile 写序)
                        val deadline = pending.deadlineMs
                        while (!pending.done && System.currentTimeMillis() < deadline) {
                            if (!shouldSend()) {
                                pendingTracks.remove(rid)
                                cb(M3TrackProtocol.TrackResult.Yielded)
                                return@execute
                            }
                            // **让路**: 轮询等待期间若有用户操作在排队, 立即放弃本次轮询,
                            // 释放串行执行线程让用户操作马上执行。这是修复"点了采点没反应"
                            // 的关键 —— 否则用户操作要等当前 RTK 跑完整个超时才开始。
                            if (isPoll && userOpsPending.get() > 0) {
                                Log.i(TAG, "track RTK yielding to pending user op")
                                pendingTracks.remove(rid)
                                cb(M3TrackProtocol.TrackResult.Yielded)
                                return@execute
                            }
                            try { Thread.sleep(50) } catch (e: InterruptedException) { break }
                        }
                        if (pending.done) {
                            pendingTracks.remove(rid)
                            cb(pending.result ?: M3TrackProtocol.TrackResult.Timeout)
                            return@execute
                        }
                        // 未收到响应: 查询类可重试(同 rid), 写类不重试直接报超时
                        Log.w(TAG, "track $verb timeout (attempt $attempt/${verb.maxRetry + 1})")
                    }
                    pendingTracks.remove(rid)
                    cb(M3TrackProtocol.TrackResult.Timeout)
                } catch (error: Throwable) {
                    val failed = registered
                    if (failed != null) pendingTracks.remove(failed.rid, failed)
                    Log.e(TAG, "track $verb request failed: ${error.message}")
                    cb(M3TrackProtocol.TrackResult.LinkDown)
                } finally {
                    // 标志必须在所有路径(含 return@execute 与异常)复位,
                    // 否则一次异常就让 RTK 轮询永久停摆 / 让路机制永久生效。
                    if (isPoll) rtkInFlight.set(false) else if (foreground) userOpsPending.decrementAndGet()
                }
            }
        } catch (e: Throwable) {
            // 执行器已关闭等异常: 必须回滚计数, 否则计数器永久泄漏
            if (isPoll) rtkInFlight.set(false) else if (foreground) userOpsPending.decrementAndGet()
            Log.e(TAG, "track $verb submit failed: ${e.message}")
            cb(M3TrackProtocol.TrackResult.LinkDown)
        }
    }

    /**
     * 航线/路由协议的通用请求方法(供 M3RouteClient.java 调用)。
     *
     * 与航迹(TRK)协议和飞行指令(12条)均隔离: 走独立前缀 "ROUTE,", 响应不入 rxQueue
     * 也不入 trackQueue, 而是通过 callback 直接回传给调用方。
     *
     * @param id        请求 ID(由 RouteWire.newId() 生成)
     * @param operation 操作名(如 ROUTE_HELLO / ROUTE_STATUS / 具体动作)
     * @param callback  Java SAM 接口, 兼容 Java lambda (received, body) -> {...}
     */
    @JvmStatic
    fun sendRouteRequest(id: String, operation: String, callback: RouteCallback) {
        if (!connected.get()) {
            callback.onResponse(false, "NOT_SENT:MOP未连接")
            return
        }
        cmdExecutor.execute {
            val req = "ROUTE,$id,$operation\n"
            writeData(req.toByteArray(Charsets.UTF_8))

            // 等待响应: ROUTE 响应格式为 ROUTE,<id>,<body>
            // 由于读循环目前只按 TRK, 分流, ROUTE 响应会进入 rxQueue。
            // 这里轮询 rxQueue 匹配本请求的响应行。
            val deadline = System.currentTimeMillis() + 5000L
            while (System.currentTimeMillis() < deadline) {
                val line = rxQueue.poll(200, TimeUnit.MILLISECONDS) ?: continue
                if (line.startsWith("ROUTE,$id,")) {
                    val body = line.removePrefix("ROUTE,$id,")
                    callback.onResponse(true, body)
                    return@execute
                }
                // 不是本请求的响应, 放回队列头部(LinkedBlockingQueue 无 offerFirst, 重新 offer)
                rxQueue.offer(line)
            }
            callback.onResponse(false, "timeout")
        }
    }

    /** 启动航迹分发循环(幂等): 从 trackQueue 取行, 按 rid 路由或转发事件 */
    private fun startDispatchLoop() {
        if (dispatching) return
        dispatching = true
        dispatchThread = Thread {
            while (dispatching) {
                val line = try {
                    trackQueue.poll(200, TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) { null }
                if (line == null) {
                    // 空转时顺带清理已超时的在途请求(防止 dispatch 线程错过 EVT 后永久挂起)
                    evictExpiredTracks()
                    continue
                }
                handleTrackLine(line)
            }
        }.apply { isDaemon = true; name = "m3-track-dispatch"; start() }
    }

    private fun stopDispatchLoop() {
        dispatching = false
        dispatchThread?.interrupt()
        dispatchThread = null
    }

    /** 解析一行 TRK 文本并路由 */
    private fun handleTrackLine(line: String) {
        if(line.startsWith("TRK,TASK_EVT,")){return}
        if(line.startsWith("TRK,BOX_EVT,")){mainHandler.post{visualListeners.forEach{try{it(line)}catch(_:Throwable){}}};return}
        if(line.startsWith("TRK,FOLLOW_EVT,")){
            val fields=line.split(',');val phase=fields.getOrNull(2).orEmpty()
            if(!phase.startsWith("DETECT_"))GimbalTaskPriority.setFollowHeld(phase in listOf("TRACKING","HOLD","COAST","RECON_TURN","RECON_AIM","RECON_VIDEO_WAIT","RECON_ADVANCE","RECON_SEARCH","RECON_SWEEP","RECON_LOCKED"))
            mainHandler.post{visualListeners.forEach{try{it(line)}catch(_:Throwable){}}};return
        }
        if (line.startsWith("TRK,VOICE_EVT,")) {
            val fields = line.split(',').drop(2)
            if (fields.size == 4 && fields[0] == "VOICE2") {
                for (listener in voiceStatusListeners) {
                    try { listener(fields) } catch (error: Throwable) {
                        Log.w(TAG, "voice status listener failed: ${error.message}")
                    }
                }
            }
            return
        }
        when (val parsed = M3TrackProtocol.parseLine(line)) {
            is M3TrackProtocol.TrackLine.Evt -> {
                GimbalTaskPriority.setHeld(parsed.event.state in listOf("RUN","RETURN"))
                // 事件推送: 无监听者时直接丢弃(trackQueue 若无人消费会堆积)
                for (l in trackListeners) {
                    try { l.onTrackEvent(parsed.event) } catch (e: Throwable) {
                        Log.w(TAG, "track event listener error: ${e.message}")
                    }
                }
            }
            is M3TrackProtocol.TrackLine.Resp -> {
                val fastResult = when {
                    parsed.seg2 == "OK" -> M3TrackProtocol.TrackResult.Ok(parsed.rest)
                    parsed.seg2.startsWith("ERROR:") ->
                        M3TrackProtocol.TrackResult.Error(parsed.seg2.removePrefix("ERROR:"))
                    else -> null
                }
                if (fastResult != null && fastMotionSender.complete(parsed.rid, fastResult)) return
                val p = pendingTracks[parsed.rid]
                if (p == null) {
                    // rid 不在在途表: 多半是断连重连后姗姗来迟的陈旧响应, 丢弃
                    Log.d(TAG, "track resp for unknown rid=${parsed.rid}, dropped")
                    return
                }
                routeTrackResp(p, parsed.seg2, parsed.rest)
            }
            M3TrackProtocol.TrackLine.Bad -> {
                Log.w(TAG, "bad track line: $line")
            }
        }
    }

    /** 把响应分发到对应的在途请求, 处理单行与多行聚合 */
    private fun routeTrackResp(
        p: PendingTrack,
        seg2: String,
        rest: List<String>
    ) {
        // ERROR:<code>
        if (seg2.startsWith("ERROR:")) {
            finishTrack(p, M3TrackProtocol.TrackResult.Error(seg2.removePrefix("ERROR:")))
            return
        }
        when (seg2) {
            "OK" -> {
                // 单行成功
                finishTrack(p, M3TrackProtocol.TrackResult.Ok(rest))
            }
            "LISTOK" -> {
                // rest = <total>,<off>,<ret>; 进入收 ITEM 模式
                p.listTotal = rest.getOrNull(0)?.toIntOrNull() ?: 0
            }
            "ITEM" -> {
                M3TrackProtocol.parseItem(rest)?.let { p.items.add(it) }
            }
            "LISTEND" -> {
                finishTrack(p, M3TrackProtocol.TrackResult.TrackList(p.listTotal, ArrayList(p.items)))
            }
            "GETOK" -> {
                // rest = <name>,<total>,<off>,<ret>
                p.detailName = M3TrackProtocol.decodeName(rest.getOrNull(0) ?: "")
                p.detailTotal = rest.getOrNull(1)?.toIntOrNull() ?: -1
                p.detailOffset = rest.getOrNull(2)?.toIntOrNull() ?: -1
                p.detailCount = rest.getOrNull(3)?.toIntOrNull() ?: -1
                p.detailFingerprint = rest.getOrNull(4) ?: ""
                p.detailDirty = rest.getOrNull(5)=="1"
            }
            "PT" -> {
                val point=M3TrackProtocol.parsePoint(rest)
                if (point==null || point.idx!=p.detailOffset+p.points.size+1) p.malformed=true
                else p.points.add(point)
            }
            "GETEND" -> {
                if (p.malformed || p.detailTotal !in 0..200 || p.detailCount!=p.points.size)
                    finishTrack(p,M3TrackProtocol.TrackResult.Error("point_payload"))
                else finishTrack(p, M3TrackProtocol.TrackResult.TrackDetail(
                    p.detailName, p.detailTotal, ArrayList(p.points),p.detailFingerprint,p.detailDirty))
            }
            "TRACEOK" -> {
                p.traceHeader=M3TrackProtocol.parseTraceHeader(rest)
                if (p.traceHeader==null) p.malformed=true
            }
            "TP" -> {
                val point=M3TrackProtocol.parseTracePoint(rest)
                val header=p.traceHeader
                if (point==null || header==null || point.sequence!=header.offset+p.tracePoints.size ||
                    (p.tracePoints.lastOrNull()?.elapsedMs ?: -1)>point.elapsedMs) p.malformed=true
                else p.tracePoints.add(point)
            }
            "TRACEEND" -> {
                val header=p.traceHeader
                if (p.malformed || header==null || header.count!=p.tracePoints.size)
                    finishTrack(p,M3TrackProtocol.TrackResult.Error("trace_payload"))
                else finishTrack(p,M3TrackProtocol.TrackResult.TraceData(header,ArrayList(p.tracePoints)))
            }
            else -> {
                Log.w(TAG, "unknown track resp seg2=$seg2 rid=${p.rid}")
            }
        }
    }

    /** 置位完成并回调(幂等: done 已置位则忽略重复完成) */
    /**
     * 置位完成并存放结果(幂等: done 已置位则忽略重复完成)。
     *
     * **顺序不可颠倒**: 先写 p.result 再写 p.done。二者都是 volatile, 写 result
     * 对写 done 存在 happens-before 序, 因此等待线程一旦观察到 done=true, 必然
     * 能读到已赋值的 result。若先置 done, 等待线程可能在 result 仍为 null 时退出,
     * 导致回调不触发、UI 按钮永久卡在"进行中"。
     */
    private fun finishTrack(p: PendingTrack, result: M3TrackProtocol.TrackResult) {
        if (p.done) return
        p.result = result
        p.done = true
    }

    /** 清理超时的在途请求(回 Timeout 并从表移除), 防止 dispatch 线程错过响应后永久挂起 */
    private fun evictExpiredTracks() {
        if (pendingTracks.isEmpty()) return
        val now = System.currentTimeMillis()
        val it = pendingTracks.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            val p = e.value
            if (!p.done && now > p.deadlineMs) {
                finishTrack(p, M3TrackProtocol.TrackResult.Timeout)
                it.remove()
            }
        }
    }

    // ==================== 发送 ====================

    /**
     * @param allowReconnect 为 false 时(预热场景)写失败只返回结果, 不触发重连,
     *                       由调用方自行决定重试策略, 避免预热失败引发重连风暴。
     */
    private fun writeData(
        data: ByteArray, allowReconnect: Boolean = true, shouldSend: () -> Boolean = { true }
    ): Boolean {
        val queuedNs = System.nanoTime()
        synchronized(writeLock) {
            if (!shouldSend()) return false
            val pipeline = PipelineManager.getInstance().pipelines[CHANNEL_ID]
            if (pipeline == null) return false
            val beginNs = System.nanoTime()
            VoiceLatencyTrace.event("transport.native_begin lock_us=${(beginNs - queuedNs) / 1000} cmd=${String(data, Charsets.UTF_8).trim()}")
            val result = pipeline.writeData(data)
            VoiceLatencyTrace.event("transport.native_end call_us=${(System.nanoTime() - beginNs) / 1000}")
            val err = result?.error
            if (err == null) {
                writeTimeoutStreak = 0
                return true
            }
            val ec = err.errorCode()
            if (ec == DJIPipeLineError.TIMEOUT) {
                // 瞬时超时: 容忍, 连续超阈值才判定链路死亡
                writeTimeoutStreak++
                Log.w(TAG, "writeData TIMEOUT streak=$writeTimeoutStreak/$WRITE_TIMEOUT_TOLERANCE")
                if (writeTimeoutStreak < WRITE_TIMEOUT_TOLERANCE) return false
            } else {
                writeTimeoutStreak = 0
                Log.w(TAG, "writeData fail: ${err.description()}")
            }
            if (allowReconnect) {
                connected.set(false)
                publishState("通道 $CHANNEL_ID · 发送失败($ec), 正在重连")
                if (!shouldDisconnect.get()) connect()
            }
            return false
        }
    }

    /**
     * 云端桥接下行注入: 把网页经中转下发的一条指令原样写入 MOP。
     * 复用 writeData 的写锁/超时容忍/重连逻辑; 载荷的 OK/ERROR 回包会经
     * rawLineListener 上行回网页, 故这里不做应用层 ACK 等待(避免与本地指令抢 rxQueue)。
     * 仅在链路已连接时发送。
     */
    private val networkListeners = CopyOnWriteArrayList<(String) -> Unit>()

    fun registerNetworkListener(listener: (String) -> Unit, register: Boolean) {
        if (register) networkListeners.addIfAbsent(listener) else networkListeners.remove(listener)
    }

    fun bridgeSendLine(line: String): Boolean {
        if (!connected.get()) return false
        val text = if (line.endsWith("\n")) line else line + "\n"
        return writeData(text.toByteArray(Charsets.UTF_8))
    }

    // ==================== 检测框(自旧版移植: 载荷经 MOP 送坐标, App 自绘) ====================

    /** 检测快照监听。回调在 MOP 收包线程, 实现方只做 postInvalidate, 勿阻塞。 */
    interface DetectionListener {
        fun onDetection(s: DetectionOverlay.Snapshot)
    }

    @Volatile private var detListener: DetectionListener? = null

    fun setDetectionListener(l: DetectionListener?) {
        detListener = l
    }

    /**
     * 开启/关闭载荷检测。走 VIS 独立前缀, 与飞行指令 ACK 完全隔离。
     * @param pos 相机挂载位, M4E 集成相机用 1(主位)
     * @param source 码流源, M4E 可见光必须用 1(传 0 会被拒 rc=0xE0)
     * 不等 ACK: 只负责发出, 响应由检测/状态路径处理。
     * 走轻量直写(sendUpgradeLine): 不进 writeData 的语音延迟追踪,
     * 避免高频 VIS,STAT 轮询把整行内容刷进 logcat 并拖慢写锁。
     */
    fun sendVisionStart(pos: Int = 1, source: Int = 1): Boolean =
        sendUpgradeLine("VIS,START,$pos,$source")

    fun sendVisionStop(): Boolean = sendUpgradeLine("VIS,STOP")

    fun sendVisionStat(): Boolean = sendUpgradeLine("VIS,STAT")

    /**
     * 指令发送 + 应用层送达确认。
     *
     * 仅凭 writeData 返回无错**不足以证明送达**: 实测出现过 writeData 报成功、
     * 而妙算端完全没有收到该指令的情况(假成功)。妙算端对每条已识别指令都会回 "OK\n"、
     * 对未知指令回 "ERROR:unknown\n"(见 MopCommandServer.cc DispatchCommand),
     * 因此以收到回包作为送达凭证, 超时即视为未送达。
     *
     * 安全约束: 本方法**只发一次, 不重试**。指令可能已在妙算端执行而仅回包丢失,
     * 重发会导致飞行动作被执行两次。
     */
    private fun writeCmdWithAck(data: ByteArray, shouldSend: () -> Boolean = { true }): Boolean {
        rxQueue.clear()   // 丢弃陈旧回包, 避免与本次指令误配
        if (!connected.get()) return false

        writeData(data, shouldSend = shouldSend)

        val deadline = System.currentTimeMillis() + CMD_ACK_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (!shouldSend()) return false
            val line = rxQueue.poll(200, TimeUnit.MILLISECONDS)
            if (line != null) {
                if (line.startsWith("OK")) return true
                if (line.startsWith("ERROR:")) {
                    Log.w(TAG, "cmd rejected by payload: $line")
                    return false
                }
                // 其它内容继续等待
            }
            if (!connected.get()) return false
        }
        Log.w(TAG, "cmd ack timeout ${CMD_ACK_TIMEOUT_MS}ms, treat as NOT delivered")
        return false
    }

    fun sendWidgetAction(action: WidgetAction, callback: ((Boolean, String) -> Unit)? = null) {
        if(!action.isFlightCommand && GimbalTaskPriority.isHeld()) {
            mainHandler.post{callback?.invoke(false,"自动任务正在控制云台，请先停止航线或目标跟踪")}
            return
        }
        val gimbalGeneration=GimbalTaskPriority.generation()
        if (action.isFlightCommand && connected.get()) {
            sendTrackRequest(M3TrackProtocol.Verb.WIDGET_LATEST, listOf(action.cmd)) { result ->
                if (result == M3TrackProtocol.TrackResult.Yielded) return@sendTrackRequest
                val ok = result is M3TrackProtocol.TrackResult.Ok
                val message = when (result) {
                    is M3TrackProtocol.TrackResult.Ok -> "${action.label} 已确认送达"
                    is M3TrackProtocol.TrackResult.Error -> if (result.code == "unknown")
                        "请更新配套妙算 3 程序以启用最新指令优先" else "${action.label} 被拒绝(${result.code})"
                    M3TrackProtocol.TrackResult.LinkDown -> "MOP 已断开，请核对本机状态"
                    else -> "${action.label} 未确认送达，请核对本机状态"
                }
                mainHandler.post { callback?.invoke(ok, message) }
            }
            return
        }
        val token = if (action.isFlightCommand) motionSequence.incrementAndGet() else null
        val shouldSend = { if(action.isFlightCommand) token==null || motionSequence.get()==token
            else !GimbalTaskPriority.isHeld() && GimbalTaskPriority.generation()==gimbalGeneration }
        Log.i(TAG, "sendCmd: ${action.label}")
        if (!connected.get()) {
            // MOP 未就绪(含预热期间): 未通过 MOP 发出任何数据, 回落 Widget 是安全的
            sendViaWidget(action, callback)
            return
        }
        // 独立线程池: 不再与 connect 重试循环互相阻塞
        cmdExecutor.execute {
            if (!shouldSend()) return@execute
            val t0 = System.currentTimeMillis()
            val data = (action.cmd + "\n").toByteArray(Charsets.UTF_8)
            val acked = writeCmdWithAck(data, shouldSend)
            val cost = System.currentTimeMillis() - t0
            Log.i(TAG, "sendCmd ${action.label} acked=$acked cost=${cost}ms")
            mainHandler.post {
                if (!shouldSend()) return@post
                if (acked) {
                    callback?.invoke(true, "${action.label} 已确认送达(${cost}ms)")
                } else {
                    // 不重发、不回落 Widget: 指令可能已执行, 重发会导致动作执行两次
                    callback?.invoke(false, "${action.label} 未确认送达, 为安全未重发")
                }
            }
        }
    }

    internal fun sendCloudGimbal(
        action: WidgetAction,
        isCurrent: () -> Boolean,
        callback: (Boolean) -> Unit
    ) {
        require(action == WidgetAction.PITCH_UP || action == WidgetAction.PITCH_DOWN || action == WidgetAction.RECENTER)
        val data = (action.cmd + "\n").toByteArray(Charsets.UTF_8)
        val canSend = { connected.get() && isCurrent() }
        cmdExecutor.execute {
            callback(canSend() && writeCmdWithAck(data, canSend))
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

    // ==================== 链路监测看门狗 ====================

    /**
     * 启动被动链路监测。
     *
     * 注意: 本方法**不再发送任何心跳数据**(原实现每 2 秒 writeData 一次, 与指令争锁,
     * 是延迟的主因)。改为监测 read 线程记录的 lastRxMs —— 妙算服务端每 3 秒主动下发 HB,
     * 因此超过 [RX_DEAD_MS] 收不到任何字节即可判定链路已死。
     *
     * @param intervalMs 兼容旧签名, 已忽略(看门狗固定按 [WATCHDOG_INTERVAL_MS] 轮询)
     */
    fun startHeartbeat(intervalMs: Long = 2000) {
        if (heartbeating.compareAndSet(false, true)) {
            Log.i(TAG, "link watchdog started (passive, rx-dead=${RX_DEAD_MS}ms)")
            watchdogThread = Thread {
                while (heartbeating.get() && !shouldDisconnect.get()) {
                    if (connected.get() && !warming.get()) {
                        val silent = System.currentTimeMillis() - lastRxMs
                        if (silent > RX_DEAD_MS) {
                            Log.w(TAG, "link watchdog: no rx for ${silent}ms, declare dead")
                            connected.set(false)
                            publishState("通道 $CHANNEL_ID · ${silent}ms 无数据, 判定链路中断, 正在重连")
                            if (!shouldDisconnect.get()) connect()
                            break
                        }
                    }
                    try { Thread.sleep(WATCHDOG_INTERVAL_MS) } catch (e: Exception) { break }
                }
            }.apply { isDaemon = true; name = "m3-watchdog"; start() }
        }
    }

    fun stopHeartbeat() {
        if (heartbeating.compareAndSet(true, false)) {
            Log.i(TAG, "link watchdog stopped")
            watchdogThread?.interrupt()
            watchdogThread = null
        }
    }

    // ==================== 载荷程序升级(发送端在 M3Upgrader, 自旧树移植) ====================

    /**
     * 升级专用发送出口: 把一行 UPG 协议文本发给载荷。
     *
     * 与飞行指令的区别:
     * - **不做 writeCmdWithAck**: 那套"只发一次不重发"的约束是为飞行动作设的
     *   (重发会让动作执行两次)。升级分片是幂等的(载荷按位图去重), 可以重传,
     *   确认由 M3Upgrader 自己按 UPG,D,<seq> 收敛。
     * - allowReconnect=false: 升级中途链路断了应整体失败并 ABORT,
     *   不要在传输过程中触发重连(重连会换会话, 暂存状态就丢了)。
     */
    internal fun sendUpgradeLine(line: String): Boolean {
        if (!connected.get()) return false
        val bytes = (line + "\n").toByteArray(Charsets.UTF_8)
        // **不走 writeData**: 它每包调用两次 VoiceLatencyTrace.event, 而该方法会把
        // 整行内容拼进字符串再 Log.i。升级分片单行约 4 KB, 1376 片 × 2 次 ≈ 11 MB
        // 日志, logcat 同步写入成为主要瓶颈(实测约 600 ms/片, 1.6 片/秒)。
        // 语音延迟追踪只对飞行指令有意义, 升级数据不需要, 这里直接写管道。
        val waitStart = System.nanoTime()
        synchronized(writeLock) {
            val lockUs = (System.nanoTime() - waitStart) / 1000
            val pipeline = PipelineManager.getInstance().pipelines[CHANNEL_ID] ?: return false
            val t0 = System.nanoTime()
            val result = pipeline.writeData(bytes)
            val callUs = (System.nanoTime() - t0) / 1000
            // 只打耗时, 不打内容: 定位瓶颈用, 且避免 4 KB 内容进 logcat。
            // 每 64 片打一次, 足够看出量级又不刷屏。
            upgWriteCount++
            if (upgWriteCount % 64 == 1 || callUs > 200_000 || lockUs > 200_000) {
                Log.i(TAG, "upg write n=$upgWriteCount bytes=${bytes.size} lock_us=$lockUs call_us=$callUs")
            }
            val err = result?.error ?: return true
            // 升级期间不触发重连: 换会话会丢掉载荷侧暂存状态, 应整体失败并 ABORT。
            Log.w(TAG, "upgrade write fail: ${err.errorCode()}")
            return false
        }
    }

    /** 升级写入计数, 仅用于抽样打印耗时。 */
    private var upgWriteCount = 0

    /**
     * 执行一次载荷程序升级。**阻塞调用, 请放后台线程**。
     *
     * @param bin 新版载荷可执行文件
     * @param progress 进度文案(主线程回调由调用方自行 post)
     */
    fun upgradePayload(
        bin: java.io.File,
        progress: ((String) -> Unit)? = null
    ): M3Upgrader.Result {
        if (!connected.get()) {
            return M3Upgrader.Result.Failed("MOP 未连接")
        }
        return M3Upgrader.upgrade(bin, { sendUpgradeLine(it) }, progress)
    }

    // ==================== RTK 星数与解状态(载荷 1Hz 主动上报, 自旧树移植) ====================

    /**
     * 载荷上报的 RTK 状态。
     * @param solution PSDK 解状态原始值(0=无解, 数值越大定位质量越好)
     * @param fixed 是否已固定解(RTK FIX)
     * @param satellites 可见卫星数
     * @param netState 网络 RTK 状态原始值
     */
    data class RtkStatus(
        val solution: Int,
        val fixed: Boolean,
        val satellites: Int,
        val netState: Int
    )

    /** RTK 状态监听。回调在 MOP 收包线程, 实现方需自行切主线程更新 UI。 */
    interface RtkListener {
        fun onRtkStatus(st: RtkStatus)
    }

    @Volatile private var rtkListener: RtkListener? = null

    fun setRtkListener(l: RtkListener?) {
        rtkListener = l
    }

    /** 解析 RTK,<sol>,<fixed>,<sat>,<net>; 字段不足或非法则返回 null。 */
    private fun parseRtkLine(line: String): RtkStatus? {
        val f = line.trim().split(",")
        if (f.size < 5 || f[0] != "RTK") return null
        return try {
            RtkStatus(
                solution = f[1].toInt(),
                fixed = f[2].toInt() != 0,
                satellites = f[3].toInt(),
                netState = f[4].toInt()
            )
        } catch (e: NumberFormatException) {
            null
        }
    }

    // ==================== 建图(三维重建)开关(自旧树移植) ====================

    /** 建图响应监听。回调在 MOP 收包线程, 实现方需切主线程更新 UI。 */
    interface MapListener {
        fun onMapResponse(line: String)
    }

    @Volatile private var mapListener: MapListener? = null

    fun setMapListener(l: MapListener?) {
        mapListener = l
    }

    /** 开启建图。config 留空用载荷默认 cfg/pm3d_m4e.yaml。 */
    fun sendMapStart(config: String = ""): Boolean =
        sendUpgradeLine(if (config.isEmpty()) "MAP,START" else "MAP,START,$config")

    fun sendMapStop(): Boolean = sendUpgradeLine("MAP,STOP")

    fun sendMapStat(): Boolean = sendUpgradeLine("MAP,STAT")

    fun sendMapSave(path: String = ""): Boolean =
        sendUpgradeLine(if (path.isEmpty()) "MAP,SAVE" else "MAP,SAVE,$path")

    // ==================== 数据录制(IMU/RTK/姿态/点云时标) ====================

    /** 录制响应监听。回调在 MOP 收包线程, 实现方需切主线程更新 UI。
     *  行格式: REC,OK,START,<dir> / REC,OK,STOP,<rows>,<points> /
     *          REC,OK,STAT,<0/1>,<rows>,<elapsed_s>,<dir> / REC,ERR,<reason> */
    interface RecListener {
        fun onRecResponse(line: String)
    }

    @Volatile private var recListener: RecListener? = null

    fun setRecListener(l: RecListener?) {
        recListener = l
    }

    /** 开始录制。baseDir 留空用载荷默认 track/recordings; 建图未开时载荷自动联动。 */
    fun sendRecStart(baseDir: String = ""): Boolean =
        sendUpgradeLine(if (baseDir.isEmpty()) "REC,START" else "REC,START,$baseDir")

    /** 停止录制; 建图在运行则载荷自动导出点云到录制目录。 */
    fun sendRecStop(): Boolean = sendUpgradeLine("REC,STOP")

    fun sendRecStat(): Boolean = sendUpgradeLine("REC,STAT")
}
