package com.airia.drone.m3

import java.util.concurrent.atomic.AtomicInteger

/**
 * 航迹命令协议编解码(与妙算3 服务端 MopCommandServer::HandleTrackCommand 严格对应)。
 *
 * ==== 协议形态 ====
 * 请求: `TRK,<rid>,<VERB>[,<arg>...]`
 * 响应: `TRK,<rid>,OK,<f...>` / `TRK,<rid>,ERROR:<code>`
 *       多行: `TRK,<rid>,LISTOK,...` + N×`TRK,<rid>,ITEM,...` + `TRK,<rid>,LISTEND`
 *             `TRK,<rid>,GETOK,...`  + N×`TRK,<rid>,PT,...`   + `TRK,<rid>,GETEND`
 * 事件: `TRK,EVT,<state>,<idx>,<total>,<name>` (服务端主动推送, 第2段固定为 EVT)
 *
 * rid 由本端递增生成、服务端原样回显, 用于把响应路由回对应请求,
 * 并丢弃断连重连后才姗姗来迟的陈旧响应。
 *
 * ==== 为什么与 12 条飞行指令隔离 ====
 * 飞行指令走 rxQueue + writeCmdWithAck(只认 OK/ERROR: 前缀、发送前清队列、严禁重发)。
 * 航迹命令一律以 "TRK," 开头, 在读循环入队前分流到独立 trackQueue, 二者互不干扰:
 * 飞行指令的 ACK 语义一行未改。
 */
object M3TrackProtocol {

    /** 响应聚合方式: 单行 / 列表多行 / 详情多行 */
    enum class Expect { SINGLE, LIST, GET, TRACE }

    /**
     * 航迹命令动词。
     * @param expect   响应聚合方式
     * @param maxRetry 超时自动重发次数。0 = 严禁自动重发(写操作/飞行动作, 重发有副作用);
     *                 查询类幂等可重发 1 次; ABORT 幂等且重要, 重发 ≤2 次。
     */
    enum class Verb(val text: String, val expect: Expect, val maxRetry: Int, val label: String) {
        TASK_START("TASK_START", Expect.SINGLE, 0, "参数化视觉任务"),
        TASK_SPEED("TASK_SPEED", Expect.SINGLE, 0, "任务调速"),
        ROI_SET("ROI_SET", Expect.SINGLE, 0, "框选目标区域"),
        FOLLOW_RECON_V2("FOLLOW_RECON_V2", Expect.SINGLE, 0, "移动搜索并跟踪人"),
        FOLLOW_RECON("FOLLOW_RECON", Expect.SINGLE, 0, "语音侦察航迹"),
        FOLLOW_DETECT("FOLLOW_DETECT", Expect.SINGLE, 0, "启动视觉检测"),
        FOLLOW_DETECT_STOP("FOLLOW_DETECT_STOP", Expect.SINGLE, 0, "停止视觉检测"),
        UDTA_REVIEW("UDTA_REVIEW", Expect.SINGLE, 0, "读取无人机候选冻结画面"),
        UDTA_REVIEW_CONFIRM("UDTA_REVIEW_CONFIRM", Expect.SINGLE, 0, "确认无人机候选身份"),
        UDTA_SELECT("UDTA_SELECT", Expect.SINGLE, 0, "锁定点选的 UDTA 目标"),
        UDTA_HEALTH("UDTA_HEALTH", Expect.SINGLE, 0, "更新 UDTA 操作保护状态"),
        UDTA_AUTHORIZE("UDTA_AUTHORIZE", Expect.SINGLE, 0, "授权 UDTA 平飞"),
        FOLLOW_START("FOLLOW_START", Expect.SINGLE, 0, "启动人员跟踪"),
        FOLLOW_STOP("FOLLOW_STOP", Expect.SINGLE, 0, "停止人员跟踪"),
        FOLLOW_STAT("FOLLOW_STAT", Expect.SINGLE, 0, "视觉跟踪状态"),
        FOLLOW_PING("FOLLOW_PING", Expect.SINGLE, 0, "视觉跟踪心跳"),
        HELLO("HELLO", Expect.SINGLE, 1, "握手"),
        TRACK_CAPS("TRACK_CAPS", Expect.SINGLE, 1, "航迹功能核对"),
        SESSION("SESSION", Expect.GET, 1, "当前采集点"),
        LOAD_SESSION("LOAD_SESSION", Expect.SINGLE, 0, "加载航迹为当前点集"),
        TRACE("TRACE", Expect.TRACE, 0, "实际飞行轨迹"),
        PHOTO_FLAG("PHOTO_FLAG", Expect.SINGLE, 0, "回放拍照标记"),
        TRACK_RETURN("TRACK_RETURN", Expect.SINGLE, 0, "航迹返航"),
        // RTK 是**高频轮询**动词(每 RTK_POLL_MS 一次), 故 maxRetry=0:
        // 轮询失败无需重试, 下一轮自然会再查。若允许重试, 单轮最坏占用串行执行线程
        // 2×超时时间, 会把用户的采点/保存请求挤到队尾排不上(实测已发生)。
        RTK("RTK", Expect.SINGLE, 0, "RTK状态"),
        BEGIN("BEGIN", Expect.SINGLE, 1, "开始采集"),
        CLEAR("CLEAR", Expect.SINGLE, 1, "清空采集"),
        CAPTURE("CAPTURE", Expect.SINGLE, 0, "采点"),
        SAVE("SAVE", Expect.SINGLE, 0, "保存航迹"),
        LIST("LIST", Expect.LIST, 1, "航迹列表"),
        GET("GET", Expect.GET, 1, "航迹详情"),
        DEL("DEL", Expect.SINGLE, 0, "删除航迹"),
        EXEC("EXEC", Expect.SINGLE, 0, "执行航迹"),
        EXEC_V2("EXEC_V2", Expect.SINGLE, 0, "按参数执行航迹"),
        TRACK_STOP("TRACK_STOP", Expect.SINGLE, 0, "航迹普通停止"),
        ABORT("ABORT", Expect.SINGLE, 2, "中止执行"),
        STAT("STAT", Expect.SINGLE, 0, "执行状态"),
        VOICE("VOICE", Expect.SINGLE, 0, "语音脚本"),
        VOICE_LATEST("VOICE_LATEST", Expect.SINGLE, 0, "最新语音指令"),
        WIDGET_LATEST("WIDGET_LATEST", Expect.SINGLE, 0, "最新飞行指令"),
        // 找箱拍照: BOX_START 有副作用严禁重发; BOX_STAT 每秒轮询兼续租, 无需重试;
        // BOX_STOP 幂等, 保守不重发。
        BOX_START_V2("BOX_START_V2", Expect.SINGLE, 0, "定向目标搜索拍照"),
        BOX_START("BOX_START", Expect.SINGLE, 0, "找箱拍照"),
        BOX_STAT("BOX_STAT", Expect.SINGLE, 0, "找箱状态"),
        BOX_STOP("BOX_STOP", Expect.SINGLE, 0, "停止找箱");
    }

    // ==================== 数据类 ====================

    /** 航迹中的一个航点(对应服务端 PT 行) */
    data class TrackPoint(
        val idx: Int,
        val lat: Double,
        val lon: Double,
        val relH: Double,
        val altEll: Double,
        val gPitch: Float,
        val gYaw: Float,
        val dYaw: Float,
        val rtkSol: Int,
        val takePhoto: Boolean = false,
        val timestampMs: Long = 0
    )

    /** 航迹列表条目(对应服务端 ITEM 行)。pointCount=-1 表示服务端头部不可读/损坏 */
    data class TrackItem(
        val name: String,
        val pointCount: Int,
        val createdAt: Long
    )

    /** RTK 综合状态(对应 RTK 响应) */
    data class TrackRtk(
        val solution: Int,
        val fixed: Boolean,
        val satellites: Int,
        val networkState: Int   // 2=DJI_TRANSFER 传输中; 255=服务端从未收到上报
    ) {
        val networkStateText: String
            get() = when (networkState) {
                0 -> "登录中"; 1 -> "连接中"; 2 -> "传输中"; 3 -> "重连中"
                4 -> "已断开"; 5 -> "停止中"; 6 -> "重启中"; 255 -> "未上报"
                else -> "未知"
            }
    }

    /** 航迹执行状态(对应 STAT 响应) */
    data class TrackStatus(
        val state: String,      // IDLE/RUN/DONE/ABORT/ERR
        val name: String,
        val curIdx: Int,
        val total: Int,
        val rtkSol: Int,
        val detail: String = "-",
        val returnReady: Boolean = false,
        val nav: Navigation? = null,
        val replaySpeed: Double? = null,
        val runId: String = "-",
        val upSpeed:Double?=null,val downSpeed:Double?=null,
        val rtkTolerance:Double?=null,val gpsTolerance:Double?=null,
        val targetValid:Boolean=false,val targetLat:Double=0.0,val targetLon:Double=0.0,
        val targetHeight:Double=0.0,val targetDistance:Double=0.0,val heightError:Double=0.0,
        val controlReleased:Boolean=false,val velocityFresh:Boolean=false,
        val groundSpeed:Double=0.0,val verticalSpeed:Double=0.0
    )

    data class Navigation(
        val fresh: Boolean, val rtkFresh: Boolean, val satellites: Int,
        val flightStatus: Int, val heightValid: Boolean, val relativeHeight: Double,
        val lat: Double, val lon: Double, val altitude: Double, val yaw: Double,
        val mode: Int, val rtkAgeMs: Long, val positionAgeMs: Long,
        val attitudeAgeMs: Long, val networkState: Int
    ) {
        val gpsReady: Boolean get() = fresh && satellites >= 10 && heightValid &&
            validCoordinates(lat,lon) && kotlin.math.abs(lat)>=1e-4 && kotlin.math.abs(lon)>=1e-4
    }
    data class CaptureResult(
        val idx: Int, val lat: Double, val lon: Double, val relH: Double,
        val gPitch: Float, val rtkSol: Int, val point: TrackPoint? = null,
        val fingerprint: String = ""
    )
    data class TracePoint(
        val sequence: Int, val elapsedMs: Long, val lat: Double, val lon: Double,
        val relativeHeight: Double, val altitude: Double, val yaw: Double,
        val rtkSol: Int, val phase: String, val target: Int
    )
    data class TraceHeader(
        val runId: String, val name: String, val fingerprint: String,
        val offset: Int, val count: Int, val total: Int, val finished: Boolean,
        val truncated: Boolean, val state: String, val detail: String
    )

    /** 一次航迹请求的最终结果(回调给 UI) */
    sealed class TrackResult {
        /** 单行 OK 响应, fields 为 OK 之后的字段 */
        data class Ok(val fields: List<String>) : TrackResult()
        /** 服务端返回 ERROR:<code> */
        data class Error(val code: String) : TrackResult()
        /** LIST 聚合结果 */
        data class TrackList(val total: Int, val items: List<TrackItem>) : TrackResult()
        /** GET 聚合结果 */
        data class TrackDetail(val name: String, val total: Int, val points: List<TrackPoint>, val fingerprint: String = "", val dirty: Boolean = false) : TrackResult()
        data class TraceData(val header: TraceHeader, val points: List<TracePoint>) : TrackResult()
        /** 链路未连接(请求未发出) */
        object LinkDown : TrackResult()
        /** 等待响应超时 */
        object Timeout : TrackResult()
        /**
         * 本次请求主动让路给用户的实际操作(仅后台轮询类会产生)。
         *
         * **不是失败**: 链路正常, 只是为让用户点击的采点/保存立即得到执行而放弃本次轮询。
         * UI 侧应保持上一次的显示值不变, **不得**显示成 "RTK: --" 之类的错误态,
         * 否则界面会在用户操作时闪烁, 让人误以为链路断了。
         */
        object Yielded : TrackResult()
    }

    /** 服务端主动推送的航迹事件 */
    data class TrackEvent(
        val state: String,      // RUN/DONE/ABORT/RTKLOSS/ERR
        val idx: Int,
        val total: Int,
        val name: String,
        val detail: String = "-",
        val runId: String = "-"
    )

    /** 一行 TRK 文本的解析结果 */
    sealed class TrackLine {
        data class Resp(val rid: Int, val seg2: String, val rest: List<String>) : TrackLine()
        data class Evt(val event: TrackEvent) : TrackLine()
        object Bad : TrackLine()
    }

    // ==================== rid 生成 ====================

    private val ridGen = AtomicInteger(1)

    /** 生成下一个请求 ID(正整数; 回绕到 0 时再取一次, 因为 0 保留给解析失败的兜底) */
    fun nextRid(): Int {
        while (true) {
            val v = ridGen.getAndIncrement() and 0x7FFFFFFF
            if (v != 0) return v
        }
    }

    // ==================== 请求构造 ====================

    /** 构造请求行(不含末尾 '\n')。名称类参数应先经 [encodeName] */
    fun build(rid: Int, verb: Verb, args: List<String> = emptyList()): String {
        val sb = StringBuilder("TRK,").append(rid).append(',').append(verb.text)
        for (a in args) sb.append(',').append(a)
        return sb.toString()
    }

    // ==================== 名称校验与转义 ====================

    /** 名称字节上限(与服务端 TrackStore::kNameMaxBytes 一致) */
    const val NAME_MAX_BYTES = 24

    /**
     * 名称合法性: 非空、UTF-8 字节数 ≤ [NAME_MAX_BYTES]、不含会破坏行协议或文件解析的字符。
     * 禁用: 控制字符 与 `,` `|` `%` 空格 `/` `\` `.`。
     * 允许中文: UTF-8 字节 ≥ 0x80, 不与上述 ASCII 分隔符冲突。
     * 与服务端 TrackStore::IsValidName 完全一致, App 端先校验可避免无谓往返。
     */
    fun isValidName(name: String): Boolean {
        if (name.isEmpty()) return false
        val bytes = name.toByteArray(Charsets.UTF_8)
        if (bytes.size > NAME_MAX_BYTES) return false
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c < 0x20 || c == 0x7F) return false
            when (c) {
                // , | % 空格 / \ .
                0x2C, 0x7C, 0x25, 0x20, 0x2F, 0x5C, 0x2E -> return false
                else -> {}
            }
        }
        return true
    }

    /** 百分号转义(与服务端 EncodeName 一致) */
    fun encodeName(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '%' -> sb.append("%25")
                ',' -> sb.append("%2C")
                '\n' -> sb.append("%0A")
                '\r' -> sb.append("%0D")
                '|' -> sb.append("%7C")
                ' ' -> sb.append("%20")
                '/' -> sb.append("%2F")
                '.' -> sb.append("%2E")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** 百分号解码(与服务端 DecodeName 一致) */
    fun decodeName(enc: String): String {
        val sb = StringBuilder(enc.length)
        var i = 0
        while (i < enc.length) {
            val c = enc[i]
            if (c == '%' && i + 2 < enc.length) {
                val v = enc.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) {
                    sb.append(v.toChar())
                    i += 3
                    continue
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    // ==================== 响应解析 ====================

    /** 解析一行 TRK 文本。非 TRK 行或格式不合法返回 [TrackLine.Bad] */
    fun parseLine(line: String): TrackLine {
        if (!line.startsWith("TRK,")) return TrackLine.Bad
        val parts = line.split(",")
        if (parts.size < 3) return TrackLine.Bad
        if (parts[1] == "EVT") {
            return TrackLine.Evt(
                TrackEvent(
                    state = parts[2],
                    idx = parts.getOrNull(3)?.toIntOrNull() ?: 0,
                    total = parts.getOrNull(4)?.toIntOrNull() ?: 0,
                    name = decodeName(parts.getOrNull(5) ?: ""), detail = parts.getOrNull(6) ?: "-", runId=parts.getOrNull(7) ?: "-"
                )
            )
        }
        val rid = parts[1].toIntOrNull() ?: return TrackLine.Bad
        val rest = if (parts.size > 3) parts.subList(3, parts.size) else emptyList()
        return TrackLine.Resp(rid, parts[2], rest)
    }

    /** 解析 RTK 响应的 OK 字段: <sol>,<fixed01>,<sat>,<netState> */
    fun parseRtk(fields: List<String>): TrackRtk? {
        if (fields.size < 4) return null
        val sol = fields[0].toIntOrNull() ?: return null
        return TrackRtk(
            solution = sol,
            fixed = fields[1] == "1",
            satellites = fields[2].toIntOrNull() ?: 0,
            networkState = fields[3].toIntOrNull() ?: 255
        )
    }

    /** 解析 STAT 响应的 OK 字段: <state>,<name>,<idx>,<total>,<rtkSol> */
    fun parseStatus(fields: List<String>): TrackStatus? {
        if (fields.size < 5) return null
        return TrackStatus(
            state = fields[0],
            name = decodeName(fields[1]),
            curIdx = fields[2].toIntOrNull() ?: 0,
            total = fields[3].toIntOrNull() ?: 0,
            rtkSol = fields[4].toIntOrNull() ?: 0,
            detail = fields.getOrNull(5) ?: "-",
            returnReady = fields.getOrNull(6) == "1",
            nav = if (fields.size >= 22) parseNavigation(fields) else null,
            replaySpeed=fields.getOrNull(22)?.toDoubleOrNull()?.takeIf{it.isFinite()},
            runId=fields.getOrNull(23) ?: "-",
            upSpeed=finite(fields.getOrNull(24)),downSpeed=finite(fields.getOrNull(25)),
            rtkTolerance=finite(fields.getOrNull(26)),gpsTolerance=finite(fields.getOrNull(27)),
            targetValid=fields.getOrNull(28)=="1" && (28..33).all{finite(fields.getOrNull(it))!=null},
            targetLat=finite(fields.getOrNull(29)) ?: 0.0,targetLon=finite(fields.getOrNull(30)) ?: 0.0,
            targetHeight=finite(fields.getOrNull(31)) ?: 0.0,targetDistance=finite(fields.getOrNull(32)) ?: 0.0,
            heightError=finite(fields.getOrNull(33)) ?: 0.0,controlReleased=fields.getOrNull(34)=="1",
            velocityFresh=fields.getOrNull(35)=="1" && finite(fields.getOrNull(36))!=null && finite(fields.getOrNull(37))!=null,
            groundSpeed=finite(fields.getOrNull(36)) ?: 0.0,verticalSpeed=finite(fields.getOrNull(37)) ?: 0.0
        )
    }

    fun validCoordinates(lat: Double,lon: Double): Boolean = lat.isFinite() && lon.isFinite() &&
        lat in -90.0..90.0 && lon in -180.0..180.0 &&
        !(kotlin.math.abs(lat)<1e-6 && kotlin.math.abs(lon)<1e-6)

    private fun finite(value: String?): Double? = value?.toDoubleOrNull()?.takeIf { it.isFinite() }
    private fun parseNavigation(f: List<String>): Navigation? {
        if (f.size<22 || f[7] !in listOf("0","1") || f[8] !in listOf("0","1")) return null
        return Navigation(f[7]=="1",f[8]=="1",f[9].toIntOrNull() ?: return null,
            f[10].toIntOrNull() ?: return null,f[11]=="1",finite(f[12]) ?: return null,
            finite(f[13]) ?: return null,finite(f[14]) ?: return null,finite(f[15]) ?: return null,
            finite(f[16]) ?: return null,f[17].toIntOrNull() ?: return null,
            f[18].toLongOrNull() ?: return null,f[19].toLongOrNull() ?: return null,
            f[20].toLongOrNull() ?: return null,f[21].toIntOrNull() ?: return null)
    }
    fun parseCapture(f: List<String>): CaptureResult? {
        if (f.size<6) return null
        val idx=f[0].toIntOrNull()?.takeIf { it in 1..200 } ?: return null
        val lat=finite(f[1]) ?: return null; val lon=finite(f[2]) ?: return null
        if (!validCoordinates(lat,lon)) return null
        val height=finite(f[3]) ?: return null; val pitch=finite(f[4])?.toFloat() ?: return null
        val sol=f[5].toIntOrNull() ?: return null
        val point=if (f.size>=12) TrackPoint(idx,lat,lon,height,finite(f[6]) ?: return null,
            pitch,finite(f[7])?.toFloat() ?: return null,finite(f[8])?.toFloat() ?: return null,
            sol,false,f[9].toLongOrNull()?.takeIf { it>0 } ?: return null) else null
        return CaptureResult(idx,lat,lon,height,pitch,sol,point,f.getOrNull(11) ?: "")
    }
    fun parseTraceHeader(f: List<String>): TraceHeader? {
        if (f.size!=10) return null
        val offset=f[3].toIntOrNull() ?: return null;val count=f[4].toIntOrNull() ?: return null
        val total=f[5].toIntOrNull() ?: return null
        if (offset !in 0..36000 || count !in 0..128 || total !in 0..36000 || offset+count>total ||
            f[6] !in listOf("0","1") || f[7] !in listOf("0","1")) return null
        if (f[0]!="-" && !Regex("[0-9]+_[0-9]+_[0-9]+").matches(f[0])) return null
        return TraceHeader(f[0],decodeName(f[1]),f[2],offset,count,total,f[6]=="1",f[7]=="1",f[8],f[9])
    }
    fun parseTracePoint(f: List<String>): TracePoint? {
        if (f.size!=10) return null
        val sequence=f[0].toIntOrNull()?.takeIf { it in 0..35999 } ?: return null
        val ms=f[1].toLongOrNull()?.takeIf { it>=0 } ?: return null
        val lat=finite(f[2]) ?: return null;val lon=finite(f[3]) ?: return null
        if (!validCoordinates(lat,lon)) return null
        return TracePoint(sequence,ms,lat,lon,finite(f[4]) ?: return null,
            finite(f[5]) ?: return null,finite(f[6]) ?: return null,
            f[7].toIntOrNull()?.takeIf { it in 0..255 } ?: return null,f[8],f[9].toIntOrNull() ?: return null)
    }

    /** 解析 ITEM 行字段: <name>,<n>,<ctime> */
    fun parseItem(fields: List<String>): TrackItem? {
        if (fields.size < 3) return null
        return TrackItem(
            name = decodeName(fields[0]),
            pointCount = fields[1].toIntOrNull() ?: -1,
            createdAt = fields[2].toLongOrNull() ?: 0L
        )
    }

    /** 解析 PT 行字段: <idx>,<lat>,<lon>,<relH>,<altEll>,<gPitch>,<gYaw>,<dYaw>,<rtkSol> */
    fun parsePoint(fields: List<String>): TrackPoint? {
        if (fields.size < 9) return null
        val idx = fields[0].toIntOrNull() ?: return null
        val lat = finite(fields[1]) ?: return null
        val lon = finite(fields[2]) ?: return null
        if (!validCoordinates(lat,lon)) return null
        return TrackPoint(
            idx = idx, lat = lat, lon = lon,
            relH = finite(fields[3]) ?: return null,
            altEll = finite(fields[4]) ?: return null,
            gPitch = fields[5].toFloatOrNull() ?: 0f,
            gYaw = fields[6].toFloatOrNull() ?: 0f,
            dYaw = fields[7].toFloatOrNull() ?: 0f,
            rtkSol = fields[8].toIntOrNull() ?: 0,
            takePhoto = fields.getOrNull(9) == "1",
            timestampMs = fields.getOrNull(10)?.toLongOrNull() ?: 0
        )
    }

    /** 秒级 epoch 转可读时间(供 UI 显示), 0 或异常返回 "--" */
    fun formatEpoch(sec: Long): String {
        if (sec <= 0) return "--"
        return try {
            val sdf = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            sdf.format(java.util.Date(sec * 1000L))
        } catch (e: Throwable) {
            "--"
        }
    }
}
