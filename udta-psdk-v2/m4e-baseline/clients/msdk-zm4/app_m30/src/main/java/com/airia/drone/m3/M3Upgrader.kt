package com.airia.drone.m3

import android.util.Base64
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 载荷程序远程升级(App 侧发送端)。
 *
 * 对接载荷侧 MopCommandServer 的 UPG 协议:
 *   UPG,INFO                     -> UPG,I,OK,<md5>,<size>
 *   UPG,BEGIN,<size>,<md5>,<chunk> -> UPG,B,OK
 *   UPG,DATA,<seq>,<base64>      -> UPG,D,<seq>
 *   UPG,END                      -> UPG,E,OK | UPG,E,ERR,<原因>
 *   UPG,ABORT                    -> UPG,X,OK
 * 载荷侧校验整体 MD5 通过后落成 pending, **下次启动**自动替换并 exec,
 * 因此本流程不需要停服务、不需要 SSH。
 *
 * ## 为什么要滑动窗口(这是本模块存在的关键理由)
 * 早期实现"发一片等一个 ACK", 4 MB 程序按 1024 字节分片是 4031 片,
 * 每片往返约 150 ms -> **约 10 分钟**。瓶颈不是带宽而是往返次数。
 * 这里改为一次连续发出 WINDOW 片再统一收 ACK, 把往返摊薄:
 *   窗口 32、分片 3000 字节 -> 1376 片 / 32 ≈ 43 轮往返, 实测量级降到十几秒。
 * 载荷侧按分片位图去重且支持乱序, 因此窗口内乱序到达、个别重传都安全。
 *
 * ## 参数上限的依据(载荷侧硬约束, 不可自行放大)
 * - chunk ∈ [256, 3000]: MopCommandServer 校验 `chunk < 256 || chunk > 3000` 直接回 ERR,range。
 * - 单行总长 ≤ 4096: 载荷 kMaxCommandBytes = 4096, 超出会**丢弃整个缓冲**。
 *   3000 字节 Base64 后 4000 字符, 加 "UPG,DATA,<seq>," 前缀约 4015, 刚好留出余量。
 *   所以 CHUNK 取 3000 是上限附近的安全值, 不要再调大。
 *
 * ## 安全约束
 * - 只在载荷明确回 UPG,E,OK 后才算成功; 任何 ERR 一律中止并 UPG,ABORT。
 * - 升级期间不发送任何飞行指令(由调用方保证入口互斥)。
 * - 传输的是完整二进制 + MD5, 载荷侧校验不符会保留 pending 供排查, 不会误替换。
 */
object M3Upgrader {

    private const val TAG = "M3Upgrader"

    /** 分片原始字节数。上限 3000 由载荷侧校验决定, 见类注释。 */
    private const val CHUNK = 3000

    /** 在途上限: 最多允许多少片已发出但未确认。真正的流水线, 不是分批停等。 */
    private const val WINDOW = 32

    /** 单片 ACK 等待上限。链路抖动时重传, 不是判死。 */
    private const val ACK_TIMEOUT_MS = 3000L

    /** 同一片最多重传次数, 超过则整体失败。 */
    private const val MAX_RETRY = 3

    /** 握手类指令(BEGIN/END/INFO)的等待上限。 */
    private const val CTRL_TIMEOUT_MS = 8000L

    private val running = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)

    /** seq -> 是否已确认。载荷侧也会去重, 这里只用于窗口收敛。 */
    private val acked = ConcurrentHashMap<Int, Boolean>()

    /** 收到的 UPG 响应行, 由 M3WidgetController 的收包分流投递进来。 */
    private val responses = LinkedBlockingQueue<String>()

    @Volatile private var progressCb: ((String) -> Unit)? = null

    /** 是否正在升级。调用方据此禁止飞行指令入口。 */
    fun isRunning(): Boolean = running.get()

    fun cancel() {
        cancelled.set(true)
    }

    /**
     * 收包分流入口: 由 M3WidgetController 在识别到 "UPG," 前缀时调用。
     * 必须与 TRK/飞行 ACK 分队列 —— 否则 writeCmdWithAck 的 clear() 会吞掉升级响应。
     */
    fun onResponseLine(line: String) {
        responses.offer(line)
    }

    /** 升级结果。 */
    sealed class Result {
        object AlreadyLatest : Result()
        object Success : Result()
        data class Failed(val reason: String) : Result()
    }

    /**
     * 执行一次升级(阻塞, 请在后台线程调用)。
     *
     * @param bin 待上传的载荷可执行文件
     * @param send 发送一行(不含换行符)的回调, 由 M3WidgetController 提供
     * @param progress 进度文案回调, 可空
     */
    fun upgrade(
        bin: File,
        send: (String) -> Boolean,
        progress: ((String) -> Unit)? = null
    ): Result {
        if (!running.compareAndSet(false, true)) {
            return Result.Failed("已有一次升级在进行")
        }
        progressCb = progress
        cancelled.set(false)
        acked.clear()
        responses.clear()
        try {
            if (!bin.isFile || bin.length() <= 0) {
                return Result.Failed("升级文件不存在或为空")
            }
            val size = bin.length()
            val md5 = fileMd5(bin)
            report("准备上传 ${size / 1024} KB, md5=${md5.take(8)}")

            // 1) 先问载荷当前版本: 相同则直接跳过, 省掉整趟传输
            send("UPG,INFO")
            val info = awaitPrefix("UPG,I,", CTRL_TIMEOUT_MS)
            if (info != null) {
                val f = info.split(",")
                // UPG,I,OK,<md5>,<size>
                if (f.size >= 4 && f[2] == "OK" && f[3].equals(md5, ignoreCase = true)) {
                    report("载荷已是同一版本, 跳过上传")
                    return Result.AlreadyLatest
                }
            }
            if (cancelled.get()) return Result.Failed("已取消")

            // 2) 开暂存
            val total = ((size + CHUNK - 1) / CHUNK).toInt()
            send("UPG,BEGIN,$size,$md5,$CHUNK")
            val beginResp = awaitExact("UPG,B,OK", CTRL_TIMEOUT_MS)
            if (beginResp == null) {
                return Result.Failed("载荷未接受升级开始(BEGIN 无响应或报错)")
            }
            report("开始传输, 共 $total 片")

            // 3) 真正的滑动窗口: 边发边收, 窗口随 ACK 持续前移。
            //
            // **不要写成"发满一轮 -> 等齐该轮 ACK -> 再发下一轮"**: 那是分批停等,
            // 每轮都要吃一次完整往返, 实测只有约 540 片/分钟(4 MB 要 7 分多钟)。
            // 这里改为: 只要在途数 < WINDOW 就继续发下一片, 每发一片顺手把已到达的
            // ACK 全部排空并推进 base。发送与确认重叠, 往返被摊薄到流水线上。
            RandomAccessFile(bin, "r").use { raf ->
                var base = 0        // 已连续确认到的位置(窗口左沿)
                var next = 0        // 下一个待发送的 seq(窗口右沿)
                val sentAt = HashMap<Int, Long>()   // seq -> 最近发出时刻, 用于超时重发
                val retry = HashMap<Int, Int>()
                var lastPct = -1
                val buf = ByteArray(CHUNK)

                // 排空当前已到达的响应, 推进 base。非阻塞: 有多少收多少。
                fun drain(): String? {
                    while (true) {
                        val line = responses.poll() ?: break
                        if (line.startsWith("UPG,ERR,")) return line
                        if (line.startsWith("UPG,D,")) {
                            val s = line.removePrefix("UPG,D,").trim().toIntOrNull()
                            if (s != null) {
                                acked[s] = true
                                sentAt.remove(s)
                            }
                        }
                    }
                    while (base < total && acked.containsKey(base)) base++
                    return null
                }

                while (base < total) {
                    if (cancelled.get()) {
                        send("UPG,ABORT")
                        return Result.Failed("已取消")
                    }
                    val err = drain()
                    if (err != null) {
                        send("UPG,ABORT")
                        return Result.Failed("载荷报错: ${err.removePrefix("UPG,ERR,")}")
                    }

                    // 在途不足一个窗口 -> 继续发新片, 不等 ACK
                    var sentThisPass = 0
                    while (next < total && next - base < WINDOW) {
                        raf.seek(next.toLong() * CHUNK)
                        val n = raf.read(buf)
                        if (n <= 0) {
                            send("UPG,ABORT")
                            return Result.Failed("读取升级文件失败(seq=$next)")
                        }
                        val payload = if (n == CHUNK) buf else buf.copyOf(n)
                        val b64 = Base64.encodeToString(payload, Base64.NO_WRAP)
                        if (!send("UPG,DATA,$next,$b64")) {
                            send("UPG,ABORT")
                            return Result.Failed("链路发送失败(seq=$next)")
                        }
                        sentAt[next] = System.currentTimeMillis()
                        next++
                        sentThisPass++
                        // 每发几片就排空一次, 让 base 尽快前移腾出窗口
                        if (sentThisPass % 4 == 0) {
                            val e2 = drain()
                            if (e2 != null) {
                                send("UPG,ABORT")
                                return Result.Failed("载荷报错: ${e2.removePrefix("UPG,ERR,")}")
                            }
                        }
                    }

                    // 窗口已满: 等一小会儿让 ACK 到达(不是等齐整轮)
                    if (next - base >= WINDOW || next >= total) {
                        val line = responses.poll(60, TimeUnit.MILLISECONDS)
                        if (line != null) {
                            if (line.startsWith("UPG,ERR,")) {
                                send("UPG,ABORT")
                                return Result.Failed("载荷报错: ${line.removePrefix("UPG,ERR,")}")
                            }
                            if (line.startsWith("UPG,D,")) {
                                val s = line.removePrefix("UPG,D,").trim().toIntOrNull()
                                if (s != null) {
                                    acked[s] = true
                                    sentAt.remove(s)
                                }
                            }
                        }
                    }

                    // 超时重发: 只重发窗口内那些发出后迟迟没确认的片。
                    // 载荷按位图去重, 重复片无害。
                    val now = System.currentTimeMillis()
                    for (seq in base until next) {
                        if (acked.containsKey(seq)) continue
                        val t = sentAt[seq] ?: continue
                        if (now - t < ACK_TIMEOUT_MS) continue
                        val c = (retry[seq] ?: 0) + 1
                        retry[seq] = c
                        if (c > MAX_RETRY) {
                            send("UPG,ABORT")
                            return Result.Failed("分片 $seq 重传 $MAX_RETRY 次仍未确认")
                        }
                        raf.seek(seq.toLong() * CHUNK)
                        val n = raf.read(buf)
                        if (n <= 0) {
                            send("UPG,ABORT")
                            return Result.Failed("读取升级文件失败(seq=$seq)")
                        }
                        val payload = if (n == CHUNK) buf else buf.copyOf(n)
                        val b64 = Base64.encodeToString(payload, Base64.NO_WRAP)
                        if (!send("UPG,DATA,$seq,$b64")) {
                            send("UPG,ABORT")
                            return Result.Failed("链路发送失败(seq=$seq)")
                        }
                        sentAt[seq] = now
                        report("分片 $seq 超时重发($c/$MAX_RETRY)")
                    }

                    val pct = (base * 100L / total).toInt()
                    // 每 2% 报一次: 原来用 pct%5==0 会把非整 5 的进度全过滤掉,
                    // 看起来像"卡住不动", 掩盖了真实进展。
                    if (pct >= lastPct + 2) {
                        lastPct = pct
                        report("传输中 $pct% ($base/$total)")
                    }
                }
            }
            if (cancelled.get()) {
                send("UPG,ABORT")
                return Result.Failed("已取消")
            }

            // 4) 收尾: 载荷校验整体 MD5, 通过才落 pending
            report("校验中...")
            send("UPG,END")
            val endResp = awaitPrefix("UPG,E,", CTRL_TIMEOUT_MS * 2)
                ?: return Result.Failed("载荷未回校验结果(END 超时)")
            if (endResp != "UPG,E,OK") {
                return Result.Failed("载荷校验失败: ${endResp.removePrefix("UPG,E,")}")
            }
            report("上传完成, 重启载荷程序后生效")
            return Result.Success
        } catch (t: Throwable) {
            Log.w(TAG, "upgrade failed", t)
            try { send("UPG,ABORT") } catch (_: Throwable) {}
            return Result.Failed(t.message ?: t.javaClass.simpleName)
        } finally {
            running.set(false)
            progressCb = null
        }
    }

    private fun report(s: String) {
        Log.i(TAG, s)
        progressCb?.invoke(s)
    }

    /** 等一条完全匹配的行; 期间遇到 UPG,ERR 立即返回 null。 */
    private fun awaitExact(want: String, timeoutMs: Long): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val line = responses.poll(150, TimeUnit.MILLISECONDS) ?: continue
            if (line == want) return line
            if (line.startsWith("UPG,ERR,")) {
                Log.w(TAG, "ctrl error: $line")
                return null
            }
        }
        return null
    }

    /** 等一条指定前缀的行(用于带参数的响应)。 */
    private fun awaitPrefix(prefix: String, timeoutMs: Long): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val line = responses.poll(150, TimeUnit.MILLISECONDS) ?: continue
            if (line.startsWith(prefix)) return line
        }
        return null
    }

    private fun fileMd5(f: File): String {
        val md = MessageDigest.getInstance("MD5")
        f.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
