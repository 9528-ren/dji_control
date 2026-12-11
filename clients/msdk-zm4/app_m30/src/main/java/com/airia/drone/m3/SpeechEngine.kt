package com.airia.drone.m3

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

// 统一引擎接口后, Vosk 的回调与诊断复用 AsrEngine 中的定义。
// 文件内别名, 保持本文件其余代码对 Callback/DiagInfo 的既有写法不变。
private typealias Callback = AsrEngine.Callback
private typealias DiagInfo = AsrEngine.DiagInfo

/**
 * 离线语音识别引擎 (Vosk) —— 方案A(配合 VoiceCommandMatcher 拼音模糊匹配)
 *
 * ==== 支持两种模型结构 ====
 * Vosk 模型有两种互不兼容的解码图组织方式, 本类同时兼容:
 *   A. 小模型(vosk-model-small-cn-0.22): graph/ 下为 HCLr.fst + Gr.fst + disambig_tid.int
 *      —— G(语言模型)与 HCL 分离, 因此支持 grammar 语法约束(运行时替换 G)。
 *   B. 大模型(vosk-model-cn-0.22): graph/ 下为预编译的 HCLG.fst(约 546MB)
 *      —— HCL 与 G 已合并编译, **无法在运行时替换 G, 故不支持 grammar 约束**,
 *         只能自由识别, 由上层 VoiceCommandMatcher 做词表匹配。
 *
 * 加载优先级: 大模型 > 小模型(声学能力更强, 自由识别准确率显著高于小模型的约束识别)。
 * 若大模型加载失败(内存不足等), 自动回落小模型, 不让语音功能整体不可用。
 *
 * ==== 增益策略(重要修正) ====
 * 遥控器内置麦实测电平偏低(人声 RMS 约 -51 dBFS), 但**固定倍率增益有削波风险**:
 * 若使用者说得响或离得近(峰值接近 -10 dBFS), 固定 ×6 会顶穿 short 上限被硬截断,
 * 削波后的波形会让识别率断崖下降。故改为:
 *   - 自适应增益: 依据滑动峰值估计动态调整, 把信号抬到目标电平附近
 *   - tanh 软削波: 超限时平滑压缩而非硬截断, 保留波形形状
 *   - 完整诊断输出: 原始峰值/增益后峰值/削波采样点数/时长/候选词及置信度,
 *     便于事后判断识别失败是声学问题还是词表问题
 *
 * 本音频前端与 [SherpaEngine] 逐行一致, 仅"送识别器"一步不同(Vosk 收 ShortArray)。
 */
class SpeechEngine(private val context: Context) : AsrEngine {

    companion object {
        private const val TAG = "SpeechEngine"
        private const val SAMPLE_RATE = VOICE_SAMPLE_RATE

        /** 单次录音最长时长(大模型解码较慢, 放宽到 20 秒) */
        private const val MAX_RECORD_MS = 20_000L

        /** 语音活动静音判停 */
        private const val SILENCE_STOP_MS = 1000L

        /** 起音门限: 实测底噪峰值约 55~90, 留足余量避免把底噪当语音 */
        private const val VOICE_THRESHOLD = VOICE_PEAK_THRESHOLD

        /**
         * 最短语音时长。之前设得过短导致 0.5 秒就断句, 声学上下文不足;
         * 低于此值即使检测到静音也继续录, 给短指令(如"上仰")留足尾音。
         */
        private const val MIN_UTTERANCE_MS = 700L

        /** 模型目录名, 按优先级排列 */
        private val MODEL_DIRS = listOf(
            "vosk-model-cn-0.22",            // 大模型(优先)
            "vosk-model-small-cn-0.22"       // 小模型(回落)
        )

        /** 小模型(支持 grammar)的必需文件 */
        private val REQUIRED_SMALL = listOf(
            "am/final.mdl", "conf/model.conf", "conf/mfcc.conf",
            "graph/Gr.fst", "graph/HCLr.fst", "graph/disambig_tid.int",
            "graph/phones/word_boundary.int",
            "ivector/final.ie", "ivector/final.dubm", "ivector/final.mat",
            "ivector/global_cmvn.stats", "ivector/online_cmvn.conf"
        )

        /** 大模型(预编译 HCLG, 不支持 grammar)的必需文件 */
        private val REQUIRED_LARGE = listOf(
            "am/final.mdl", "conf/model.conf", "conf/mfcc.conf",
            "graph/HCLG.fst", "graph/phones/word_boundary.int",
            "ivector/final.ie", "ivector/final.dubm", "ivector/final.mat",
            "ivector/global_cmvn.stats", "ivector/online_cmvn.conf"
        )
    }

    override val engineName: String = "Vosk"

    private var model: Model? = null
    private val recognizing = AtomicBoolean(false)
    @Volatile private var recordThread: Thread? = null

    override var modelPath: String? = null
        private set

    /** 当前模型是否支持 grammar 语法约束(仅小模型支持) */
    var grammarConstrained: Boolean = false
        private set

    /** 当前模型是否为大模型(供界面显示与日志) */
    var isLargeModel: Boolean = false
        private set

    override val modelDesc: String
        get() {
            if (model == null) return ""
            val kind = if (isLargeModel) "大模型" else "小模型"
            val mode = if (grammarConstrained) "语法约束" else "自由识别+词表匹配"
            return "$kind·$mode"
        }

    // ==================== 模型加载 ====================

    override fun isModelReady(): Boolean = model != null

    /**
     * 加载模型(阻塞, 小模型约 0.5 秒, 大模型约 10~20 秒, 必须在子线程调用)。
     * 大模型失败时自动回落小模型。
     */
    override fun loadModel(grammarWords: List<String>?): Boolean {
        if (model != null) return true
        LibVosk.setLogLevel(LogLevel.WARNINGS)

        // 依次尝试: 大模型优先, 失败则回落小模型
        for (dirName in MODEL_DIRS) {
            val path = locateModel(dirName) ?: continue
            val large = isLargeModelDir(File(path))
            val t0 = System.currentTimeMillis()
            try {
                val m = Model(path)
                model = m
                modelPath = path
                isLargeModel = large
                // 大模型是预编译 HCLG, 无法替换 G, 直接判定不支持 grammar;
                // 小模型才试探一次
                grammarConstrained = if (large) false else probeGrammar(m, grammarWords)
                val cost = System.currentTimeMillis() - t0
                Log.i(TAG, "model loaded: $path  large=$large grammar=$grammarConstrained cost=${cost}ms")
                return true
            } catch (e: Throwable) {
                Log.e(TAG, "model load FAILED ($path): ${e.javaClass.simpleName}: ${e.message}")
                model = null
                // 继续尝试下一个候选(大模型常见失败原因是内存不足)
            }
        }
        Log.e(TAG, "no usable model found/loaded")
        return false
    }

    /** 试探语法约束模式是否可用; 不可用则退回自由识别 */
    private fun probeGrammar(m: Model, words: List<String>?): Boolean {
        if (words.isNullOrEmpty()) return false
        return try {
            val r = Recognizer(m, SAMPLE_RATE.toFloat(), buildGrammarJson(words))
            r.close()
            true
        } catch (e: Throwable) {
            Log.w(TAG, "grammar mode unavailable, fallback to free decoding: ${e.message}")
            false
        }
    }

    /**
     * Vosk grammar JSON: 字符串数组, 末位必须是 "[unk]" 以容纳词表外语音。
     * 仅对小模型有效。
     */
    private fun buildGrammarJson(words: List<String>): String {
        val arr = JSONArray()
        words.forEach { arr.put(it) }
        arr.put("[unk]")
        return arr.toString()
    }

    /** 在多个查找路径中定位指定名字的模型目录 */
    private fun locateModel(dirName: String): String? {
        val candidates = listOf(
            File(context.filesDir, dirName),                    // 内部存储
            File(context.getExternalFilesDir(null), dirName),   // App 私有外部目录(免权限)
            File("/sdcard/$dirName"),                           // adb push, 便于迭代
            File("/sdcard/Download/$dirName")
        )
        for (c in candidates) {
            if (isValidModelDir(c)) {
                Log.i(TAG, "model located: ${c.absolutePath}")
                return c.absolutePath
            }
        }
        // assets 内置兜底(正式打包时可用)
        unpackFromAssets(dirName)?.let { return it }
        candidates.forEach { Log.w(TAG, "not a valid model dir: ${it.absolutePath}") }
        return null
    }

    private fun isValidModelDir(dir: File): Boolean {
        if (!dir.isDirectory) return false
        // 两种结构任一满足即可
        val small = REQUIRED_SMALL.all { File(dir, it).exists() }
        val large = REQUIRED_LARGE.all { File(dir, it).exists() }
        return small || large
    }

    private fun isLargeModelDir(dir: File): Boolean =
        File(dir, "graph/HCLG.fst").exists()

    /** 从 assets 解压模型到内部存储; 未内置时返回 null */
    private fun unpackFromAssets(dirName: String): String? {
        return try {
            val list = context.assets.list("") ?: return null
            if (!list.contains(dirName)) return null
            val target = File(context.filesDir, dirName)
            if (isValidModelDir(target)) return target.absolutePath
            copyAssetDir(dirName, target)
            if (isValidModelDir(target)) target.absolutePath else null
        } catch (e: Throwable) {
            Log.w(TAG, "assets unpack failed: ${e.message}")
            null
        }
    }

    private fun copyAssetDir(assetPath: String, target: File) {
        val children = context.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            target.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            }
            return
        }
        target.mkdirs()
        for (c in children) copyAssetDir("$assetPath/$c", File(target, c))
    }

    // ==================== 录音 + 识别 ====================

    /**
     * 开始"按住说话"式录音识别。松手时调 [stop]。
     * @param grammarWords 语法约束词表(仅小模型生效); 大模型忽略并走自由识别
     */
    override fun start(grammarWords: List<String>, cb: Callback) =
        startRecognition(grammarWords, cb, fullUtterance = false)

    fun startFullUtterance(cb: Callback) =
        startRecognition(emptyList(), cb, fullUtterance = true)

    override fun decodeUtterance(pcm: ShortArray, grammarWords: List<String>): String {
        val m = checkNotNull(model) { "Vosk 模型未加载" }
        // 持续收音用自由解码，保留机号和词表外内容供整句匹配。
        val recognizer = Recognizer(m, SAMPLE_RATE.toFloat())
        try {
            recognizer.setMaxAlternatives(3)
            VoiceInputGain().applyToUtterance(pcm)
            val frame = ShortArray(VOICE_FRAME_SAMPLES)
            val utterance = StringBuilder()
            for (start in pcm.indices step frame.size) {
                if (Thread.currentThread().isInterrupted) return ""
                val end = minOf(start + frame.size, pcm.size)
                pcm.copyInto(frame, startIndex = start, endIndex = end)
                if (recognizer.acceptWaveForm(frame, end - start)) {
                    val text = parseText(recognizer.result)
                    if (text.isNotEmpty()) utterance.append(text).append(' ')
                }
            }
            return utterance.append(parseText(recognizer.finalResult)).toString().trim()
        } finally {
            recognizer.close()
        }
    }

    private fun startRecognition(grammarWords: List<String>, cb: Callback, fullUtterance: Boolean) {
        if (isRecognizing()) {
            cb.onError("正在识别中, 请勿重复触发")
            return
        }
        val m = model ?: run { cb.onError("模型未加载"); return }
        recognizing.set(true)

        recordThread = Thread {
            var recorder: AudioRecord? = null
            var recognizer: Recognizer? = null
            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) throw IllegalStateException("getMinBufferSize=$minBuf, 不支持16kHz单声道")

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, minBuf * 4
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioRecord 初始化失败 state=${recorder.state}")
                }

                // 保留整句中的机号。只有动作的约束词表可能丢掉机号。
                recognizer = if (grammarConstrained && !fullUtterance) {
                    Recognizer(m, SAMPLE_RATE.toFloat(), buildGrammarJson(grammarWords))
                } else {
                    Recognizer(m, SAMPLE_RATE.toFloat())
                }
                recognizer.setMaxAlternatives(3)

                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IllegalStateException("startRecording 未进入录音态")
                }

                val frameShorts = minBuf / 2
                val buf = ShortArray(frameShorts)
                val startTime = System.currentTimeMillis()
                var lastVoiceMs = startTime
                var firstVoiceMs = 0L
                var everHeardVoice = false

                // ---- 诊断与自适应增益状态 ----
                var rawPeak = 0
                var sumSquares = 0.0
                var sampleCount = 0
                val gain = VoiceInputGain()
                var voicedSamples = 0
                var lastAlternatives = ""
                val utterance = if (fullUtterance) StringBuilder() else null

                while (recognizing.get()) {
                    val n = recorder.read(buf, 0, buf.size)
                    if (n <= 0) continue

                    // --- 原始电平统计(增益前) ---
                    var blockPeak = 0
                    for (i in 0 until n) {
                        val a = if (buf[i] < 0) -buf[i].toInt() else buf[i].toInt()
                        if (a > blockPeak) blockPeak = a
                        sumSquares += a.toDouble() * a.toDouble()
                    }
                    sampleCount += n
                    if (blockPeak > rawPeak) rawPeak = blockPeak
                    cb.onLevel((blockPeak.toFloat() / 32768f).coerceIn(0f, 1f))

                    // --- 自适应增益: 依据滑动峰值估计, 把信号抬到目标电平 ---
                    gain.update(blockPeak)

                    // --- 语音活动与断句判定(基于原始电平) ---
                    val now = System.currentTimeMillis()
                    val elapsed = now - startTime
                    if (blockPeak > VOICE_THRESHOLD) {
                        lastVoiceMs = now
                        voicedSamples += n
                        if (!everHeardVoice) { everHeardVoice = true; firstVoiceMs = now }
                    } else if (everHeardVoice
                        && elapsed - (firstVoiceMs - startTime) > MIN_UTTERANCE_MS
                        && now - lastVoiceMs > SILENCE_STOP_MS) {
                        Log.i(TAG, "silence stop: elapsed=${elapsed}ms voiced=${voicedSamples * 1000 / SAMPLE_RATE}ms")
                        break
                    }
                    if (elapsed > MAX_RECORD_MS) {
                        Log.i(TAG, "max duration reached")
                        break
                    }

                    // --- 施加增益 + tanh 软削波 ---
                    gain.applyTo(buf, 0, n)

                    // --- 送识别器 ---
                    val utteranceEnd = recognizer.acceptWaveForm(buf, n)
                    if (utteranceEnd) {
                        val raw = recognizer.result
                        lastAlternatives = raw
                        val t = parseText(raw)
                        if (t.isNotEmpty()) {
                            if (utterance == null) cb.onResult(t)
                            else utterance.append(t).append(' ')
                        }
                    } else {
                        cb.onPartial(parseText(recognizer.partialResult))
                    }
                }

                // --- 收尾结果 ---
                val finalRaw = recognizer.finalResult
                if (finalRaw.isNotEmpty()) lastAlternatives = finalRaw
                val finalText = parseText(finalRaw)
                val result = utterance?.append(finalText)?.toString()?.trim() ?: finalText
                if (result.isNotEmpty()) cb.onResult(result)

                val dur = System.currentTimeMillis() - startTime
                val rms = if (sampleCount > 0) Math.sqrt(sumSquares / sampleCount) else 0.0
                val diag = DiagInfo(
                    durationMs = dur,
                    voicedMs = voicedSamples.toLong() * 1000L / SAMPLE_RATE,
                    rawPeak = rawPeak,
                    rawRms = rms,
                    gainPeak = gain.peak,
                    clippedSamples = gain.clippedSamples,
                    sampleCount = sampleCount,
                    finalGain = gain.factor,
                    alternatives = lastAlternatives
                )
                Log.i(TAG, "diag: dur=${diag.durationMs}ms voiced=${diag.voicedMs}ms " +
                        "rawPeak=$rawPeak(${dbfs(rawPeak.toDouble())}) rawRms=${"%.1f".format(rms)}(${dbfs(rms)}) " +
                        "gain=${"%.2f".format(gain.factor)} gainPeak=${gain.peak} clipped=${gain.clippedSamples}/$sampleCount")
                Log.i(TAG, "alternatives=$lastAlternatives")
                cb.onDiagnostics(diag)

            } catch (e: Throwable) {
                Log.e(TAG, "recognize error", e)
                cb.onError("${e.javaClass.simpleName}: ${e.message}")
            } finally {
                try { recognizer?.close() } catch (e: Throwable) {}
                try {
                    recorder?.let {
                        if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                        it.release()
                    }
                } catch (e: Throwable) {}
                recognizing.set(false)
                Log.i(TAG, "record loop exit")
            }
        }.apply { isDaemon = true; name = "speech-engine" }
        recordThread?.start()
    }

    private fun dbfs(v: Double): String =
        if (v > 0) "%.1f".format(20 * Math.log10(v / 32768.0)) + "dBFS" else "-inf"

    override fun stop() {
        recognizing.set(false)
        recordThread?.interrupt()
    }

    override fun isRecognizing(): Boolean = recognizing.get() || recordThread?.isAlive == true

    /**
     * Vosk 返回 JSON: {"text":"..."} 或 {"alternatives":[{"text":..,"confidence":..},..]}
     * 取置信度最高的一条。
     */
    private fun parseText(json: String?): String {
        if (json.isNullOrEmpty()) return ""
        return try {
            val o = JSONObject(json)
            val alt = o.optJSONArray("alternatives")
            if (alt != null && alt.length() > 0) {
                var best = alt.getJSONObject(0)
                var bestConf = best.optDouble("confidence", 0.0)
                for (i in 1 until alt.length()) {
                    val cur = alt.getJSONObject(i)
                    val c = cur.optDouble("confidence", 0.0)
                    if (c > bestConf) { bestConf = c; best = cur }
                }
                best.optString("text", "").trim()
            } else {
                o.optString("text", "").trim()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "parse result failed: ${e.message}")
            json.trim()
        }
    }

    override fun release() {
        stop()
        try { model?.close() } catch (e: Throwable) {}
        model = null
    }
}
