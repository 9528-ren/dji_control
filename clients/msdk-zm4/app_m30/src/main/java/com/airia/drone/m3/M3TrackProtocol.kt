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
    enum class Expect { SINGLE, LIST, GET }

    /**
     * 航迹命令动词。
     * @param expect   响应聚合方式
     * @param maxRetry 超时自动重发次数。0 = 严禁自动重发(写操作/飞行动作, 重发有副作用);
     *                 查询类幂等可重发 1 次; ABORT 幂等且重要, 重发 ≤2 次。
     */
    enum class Verb(val text: String, val expect: Expect, val maxRetry: Int, val label: String) {
        HELLO("HELLO", Expect.SINGLE, 1, "握手"),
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
        ABORT("ABORT", Expect.SINGLE, 2, "中止执行"),
        STAT("STAT", Expect.SINGLE, 1, "执行状态"),
        VOICE("VOICE", Expect.SINGLE, 0, "语音脚本"),
        VOICE_LATEST("VOICE_LATEST", Expect.SINGLE, 0, "最新语音指令"),
        WIDGET_LATEST("WIDGET_LATEST", Expect.SINGLE, 0, "最新飞行指令");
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
        val rtkSol: Int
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
        val rtkSol: Int
    )

    /** 采点成功结果(对应 CAPTURE 的 OK 响应) */
    data class CaptureResult(
        val idx: Int,
        val lat: Double,
        val lon: Double,
        val relH: Double,
        val gPitch: Float,
        val rtkSol: Int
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
        data class TrackDetail(val name: String, val total: Int, val points: List<TrackPoint>) : TrackResult()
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
        val name: String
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
                    name = decodeName(parts.getOrNull(5) ?: "")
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
            rtkSol = fields[4].toIntOrNull() ?: 0
        )
    }

    /** 解析 CAPTURE 响应的 OK 字段: <idx>,<lat>,<lon>,<relH>,<gPitch>,<rtkSol> */
    fun parseCapture(fields: List<String>): CaptureResult? {
        if (fields.size < 6) return null
        val idx = fields[0].toIntOrNull() ?: return null
        val lat = fields[1].toDoubleOrNull() ?: return null
        val lon = fields[2].toDoubleOrNull() ?: return null
        return CaptureResult(
            idx = idx, lat = lat, lon = lon,
            relH = fields[3].toDoubleOrNull() ?: 0.0,
            gPitch = fields[4].toFloatOrNull() ?: 0f,
            rtkSol = fields[5].toIntOrNull() ?: 0
        )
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
        val lat = fields[1].toDoubleOrNull() ?: return null
        val lon = fields[2].toDoubleOrNull() ?: return null
        return TrackPoint(
            idx = idx, lat = lat, lon = lon,
            relH = fields[3].toDoubleOrNull() ?: 0.0,
            altEll = fields[4].toDoubleOrNull() ?: 0.0,
            gPitch = fields[5].toFloatOrNull() ?: 0f,
            gYaw = fields[6].toFloatOrNull() ?: 0f,
            dYaw = fields[7].toFloatOrNull() ?: 0f,
            rtkSol = fields[8].toIntOrNull() ?: 0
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
