package com.airia.drone.m3

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 离线语音识别引擎 (sherpa-onnx) —— 方案B
 *
 * ==== 为什么要有它 ====
 * Vosk(方案A靠拼音模糊匹配纠正同音字)是"事后补救": 模型已经选错字, 再靠拼音掰回来。
 * sherpa-onnx 支持**热词(hotwords / contextual biasing)**: 在解码阶段就给候选词表加分,
 * 从声学-语言联合层面直接倾向输出"上仰"而非"上扬", 是"事前引导", 理论上比事后补救更稳。
 *
 * ==== 模型 ====
 * sherpa-onnx-streaming-zipformer-zh-14M-2023-02-23 (流式 transducer, int8, 约25MB)
 *   - 建模单元 = cjkchar(单汉字), 实测 tokens.txt 5507/5539 行为单汉字, 0 个 BPE 子词
 *   - 只有 transducer 模型支持热词, 且必须 decodingMethod="modified_beam_search"
 *     (greedy_search 会**静默忽略**热词 —— 这是最常见的"热词不生效"原因)
 *   - modelingUnit 必须显式设为 "cjkchar", 否则热词无法被正确分词(issue #2307 高发坑)
 *
 * ==== 音频前端 ====
 * 与 [SpeechEngine](Vosk版)**逐行一致**: 同样的自适应增益、tanh软削波、VAD断句、诊断字段。
 * 唯一差异在"送识别器"这一步:
 *   - Vosk: ShortArray 直送 recognizer.acceptWaveForm(buf, n)  (n=样本数)
 *   - sherpa: FloatArray 归一化到 ±1 送 stream.acceptWaveform(floats, SAMPLE_RATE) (第二参=采样率!)
 * 保持前端一致, 两引擎的识别差异才可归因于"引擎本身"而非"采集差异"。
 */
class SherpaEngine(private val context: Context) : AsrEngine {

    companion object {
        private const val TAG = "SherpaEngine"
        private const val SAMPLE_RATE = VOICE_SAMPLE_RATE
        private const val MAX_RECORD_MS = 20_000L
        private const val SILENCE_STOP_MS = 1000L
        private const val VOICE_THRESHOLD = VOICE_PEAK_THRESHOLD
        private const val MIN_UTTERANCE_MS = 700L

        /** sherpa 解码线程数(遥控器为多核, 给2; 过大反而因调度增加延迟) */
        private const val NUM_THREADS = 2

        /** 热词加权分: 官方中文 demo 用 2.0, 过高会误触发词表外内容 */
        private const val HOTWORDS_SCORE = 2.0f

        /** 模型目录名(按优先级), 内含 encoder/decoder/joiner int8 onnx + tokens.txt */
        private val MODEL_DIRS = listOf(
            "sherpa-zh-14M",
            "sherpa-onnx-streaming-zipformer-zh-14M-2023-02-23"
        )

        /** transducer 三件套 + 词表, int8 优先 */
        private val ENC = listOf("encoder-epoch-99-avg-1.int8.onnx", "encoder-epoch-99-avg-1.onnx")
        private val DEC = listOf("decoder-epoch-99-avg-1.int8.onnx", "decoder-epoch-99-avg-1.onnx")
        private val JOI = listOf("joiner-epoch-99-avg-1.int8.onnx", "joiner-epoch-99-avg-1.onnx")
    }

    override val engineName: String = "sherpa-onnx"

    private var recognizer: OnlineRecognizer? = null
    private val recognizing = AtomicBoolean(false)
    @Volatile private var recordThread: Thread? = null

    override var modelPath: String? = null
        private set

    /** tokens.txt 的 token 集合, 加载时读入, 用于校验热词能否被编码 */
    private var modelTokens: Set<String> = emptySet()

    /**
     * 已通过词表校验的热词行。加载时算好, 每次 createStream 直接复用,
     * 避免每次录音都重算, 也让 [modelDesc] 在加载后就能显示真实词数。
     */
    private var validatedHotwords: List<String> = emptyList()

    /** 实际生效的热词数, 供界面显示 */
    private var activeHotwordCount = 0

    /** 上次校验所用的词表指纹, 用于判断词表是否变化(避免每次录音重复校验) */
    private var lastRequestedWords: List<String> = emptyList()

    override val modelDesc: String
        get() = if (recognizer != null) "流式zipformer·热词${activeHotwordCount}词" else ""

    // ==================== 模型加载 ====================

    override fun isModelReady(): Boolean = recognizer != null

    override fun loadModel(grammarWords: List<String>?): Boolean {
        if (recognizer != null) return true
        val dir = locateModelDir() ?: run {
            Log.e(TAG, "no sherpa model dir found")
            return false
        }
        val enc = firstExisting(dir, ENC) ?: return failMissing(dir, "encoder")
        val dec = firstExisting(dir, DEC) ?: return failMissing(dir, "decoder")
        val joi = firstExisting(dir, JOI) ?: return failMissing(dir, "joiner")
        val tok = File(dir, "tokens.txt").takeIf { it.exists() } ?: return failMissing(dir, "tokens.txt")

        // 先读词表, 后续校验热词是否可编码全靠它
        modelTokens = loadTokens(tok)

        val t0 = System.currentTimeMillis()
        return try {
            val modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = enc.absolutePath,
                    decoder = dec.absolutePath,
                    joiner = joi.absolutePath
                ),
                tokens = tok.absolutePath,
                numThreads = NUM_THREADS,
                debug = false,
                provider = "cpu",
                // 关键: 必须显式声明建模单元, 否则热词分词错误 → 静默不生效
                modelingUnit = "cjkchar"
            )
            val featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80)
            val config = OnlineRecognizerConfig(
                featConfig = featConfig,
                modelConfig = modelConfig,
                // 关键: 热词仅在 modified_beam_search 下生效, greedy_search 会忽略
                decodingMethod = "modified_beam_search",
                maxActivePaths = 4,
                hotwordsScore = HOTWORDS_SCORE,
                enableEndpoint = true
            )
            // 用绝对文件路径(/sdcard 或 filesDir), 故 assetManager 传 null
            val rec = OnlineRecognizer(assetManager = null, config = config)
            recognizer = rec
            modelPath = dir.absolutePath
            // 加载阶段就校验并缓存热词, 使 modelDesc 立刻能显示真实词数
            // (原实现在 start() 才统计, 导致加载后界面显示"热词0词"的假象)
            prepareHotwords(grammarWords)
            val cost = System.currentTimeMillis() - t0
            Log.i(TAG, "sherpa model loaded: $dir cost=${cost}ms threads=$NUM_THREADS " +
                    "hotwordsScore=$HOTWORDS_SCORE tokens=${modelTokens.size} hotwords=$activeHotwordCount")
            true
        } catch (e: Throwable) {
            Log.e(TAG, "sherpa model load FAILED: ${e.javaClass.simpleName}: ${e.message}", e)
            recognizer = null
            false
        }
    }

    private fun failMissing(dir: File, what: String): Boolean {
        Log.e(TAG, "sherpa model incomplete in ${dir.absolutePath}: missing $what")
        return false
    }

    private fun firstExisting(dir: File, names: List<String>): File? =
        names.map { File(dir, it) }.firstOrNull { it.exists() && it.length() > 0 }

    /** 在多个路径中定位含 transducer 三件套的模型目录 */
    private fun locateModelDir(): File? {
        val candidates = ArrayList<File>()
        for (name in MODEL_DIRS) {
            candidates += File(context.filesDir, name)
            candidates += File(context.getExternalFilesDir(null), name)
            candidates += File("/sdcard/$name")
            candidates += File("/sdcard/Download/$name")
        }
        for (c in candidates) {
            if (isValidDir(c)) {
                Log.i(TAG, "sherpa model located: ${c.absolutePath}")
                return c
            }
        }
        // assets 兜底(若打包内置)
        for (name in MODEL_DIRS) {
            unpackFromAssets(name)?.let { if (isValidDir(File(it))) return File(it) }
        }
        candidates.forEach { Log.w(TAG, "not a sherpa model dir: ${it.absolutePath}") }
        return null
    }

    private fun isValidDir(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return firstExisting(dir, ENC) != null &&
                firstExisting(dir, DEC) != null &&
                firstExisting(dir, JOI) != null &&
                File(dir, "tokens.txt").exists()
    }

    private fun unpackFromAssets(dirName: String): String? {
        return try {
            val list = context.assets.list("") ?: return null
            if (!list.contains(dirName)) return null
            val target = File(context.filesDir, dirName)
            if (isValidDir(target)) return target.absolutePath
            copyAssetDir(dirName, target)
            if (isValidDir(target)) target.absolutePath else null
        } catch (e: Throwable) {
            Log.w(TAG, "sherpa assets unpack failed: ${e.message}")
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

    /**
     * 读取 tokens.txt(格式 "token id") 得到 token 集合。
     * 读取失败时返回空集, 由 [prepareHotwords] 走"零热词"降级(仍有方案A拼音匹配兜底)。
     */
    private fun loadTokens(f: File): Set<String> {
        return try {
            val set = HashSet<String>(8192)
            f.useLines { lines ->
                for (l in lines) {
                    // 行格式为 "token id", 取最后一个空格之前的部分作为 token
                    val t = l.substringBeforeLast(' ', l).trim()
                    if (t.isNotEmpty()) set.add(t)
                }
            }
            set
        } catch (e: Throwable) {
            Log.e(TAG, "load tokens.txt failed: ${e.message}")
            emptySet()
        }
    }

    /**
     * 按模型词表校验热词, 只保留**每个 token 都能编码**的词。
     *
     * ==== 为什么必须逐词校验(实测教训) ====
     * sherpa-onnx 的 CreateStream 对热词编码是"全有或全无": 只要有一个词含词表外的 token,
     * 就会放弃**整批**热词并告警 "Encode hotwords failed, skipping"。
     *
     * 实测踩坑: 词表里含 "rtk返航"/"rtk回家", 而本模型 tokens.txt 只有 26 个**单个大写字母**
     * token(A~Z), 既无 "rtk" 也无小写字母 → 编码失败 → 52 个本来正常的热词被一并跳过。
     * 表现为: 热词看似已注入(日志 hotwords=54词), 实际全程零热词生效,
     * "上仰"从未被正确识别过(只出现 云台上/云台上府/明台上映/太上府/云台上下 等错字)。
     *
     * 因此这里模拟 sherpa 的分词规则(汉字逐字成 token, 连续 ASCII 作为一个 token)逐词验证,
     * 剔除任何不可编码的词, 保证剩余热词真正生效。被剔除的词由 [VoiceCommandMatcher]
     * 的字面/拼音通道继续兜底, 不会失去识别能力。
     */
    private fun prepareHotwords(words: List<String>?) {
        // 记录本次词表指纹(归一化+排序后比较), 供 start() 判断是否需要重新校验
        lastRequestedWords = (words ?: emptyList())
            .map { VoiceCommandMatcher.normalize(it) }
            .filter { it.isNotEmpty() }.distinct().sorted()
        if (words.isNullOrEmpty()) {
            validatedHotwords = emptyList()
            activeHotwordCount = 0
            return
        }
        val ok = ArrayList<String>()
        val rejected = ArrayList<String>()
        for (w in words) {
            val nw = VoiceCommandMatcher.normalize(w)
            if (nw.isEmpty()) continue
            // 纯英文词(yes/ok/takeoff 等): cjkchar 模型无法分词, 交由匹配器字面通道处理
            if (!nw.any { it.code in 0x4E00..0x9FFF }) continue
            if (isEncodable(nw)) ok.add(nw) else rejected.add(w)
        }
        validatedHotwords = ok.distinct()
        activeHotwordCount = validatedHotwords.size
        if (modelTokens.isEmpty()) {
            Log.e(TAG, "tokens.txt 未加载成功, 热词全部禁用(仅靠拼音匹配)")
        } else if (rejected.isNotEmpty()) {
            Log.w(TAG, "剔除不可编码热词 ${rejected.size} 个(其 token 不在词表, 若传入会导致整批热词被跳过): " +
                    rejected.joinToString(", "))
        }
        Log.i(TAG, "hotwords validated: 生效 ${validatedHotwords.size} 词, 剔除 ${rejected.size} 词")
    }

    /**
     * 判断一个词能否被本模型编码: 汉字逐字查表, 连续 ASCII(字母/数字)整体作为一个 token 查表。
     * 与 sherpa csrc/utils.cc EncodeBase 的分词行为一致。
     */
    private fun isEncodable(s: String): Boolean {
        if (modelTokens.isEmpty()) return false
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c.code in 0x4E00..0x9FFF || c.code in 0x3400..0x4DBF) {
                if (!modelTokens.contains(c.toString())) return false
                i++
            } else {
                // 连续 ASCII 段作为一个 token(如 "rtk" 整体查表, 不会拆成 r/t/k)。
                // 边界用 0x80 而非 0x4E00: normalize 只保留 a-z/0-9/CJK基本区/CJK扩展A,
                // 若用 0x4E00 会把扩展A汉字(0x3400~0x4DBF)误并入英文 token。
                var j = i
                while (j < s.length && s[j].code < 0x80) j++
                if (j == i) return false          // 防御: 无法归类的字符, 判定不可编码
                if (!modelTokens.contains(s.substring(i, j))) return false
                i = j
            }
        }
        return true
    }

    // ==================== 录音 + 识别 ====================

    private fun createStream(rec: OnlineRecognizer, grammarWords: List<String>): OnlineStream {
        val fingerprint = grammarWords.map { VoiceCommandMatcher.normalize(it) }
            .filter { it.isNotEmpty() }.distinct().sorted()
        if (fingerprint != lastRequestedWords) prepareHotwords(grammarWords)
        val stream = rec.createStream(validatedHotwords.joinToString("\n"))
        Log.i(TAG, "stream created, hotwords=${activeHotwordCount}词(已校验可编码)")
        return stream
    }

    private fun finishStream(rec: OnlineRecognizer, stream: OnlineStream): String {
        stream.acceptWaveform(FloatArray((SAMPLE_RATE * 0.6).toInt()), SAMPLE_RATE)
        stream.inputFinished()
        while (rec.isReady(stream)) rec.decode(stream)
        return rec.getResult(stream).text
    }

    override fun decodeUtterance(pcm: ShortArray, grammarWords: List<String>): String {
        val rec = checkNotNull(recognizer) { "sherpa 模型未加载" }
        val stream = createStream(rec, grammarWords)
        try {
            VoiceInputGain().applyToUtterance(pcm)
            stream.acceptWaveform(FloatArray(pcm.size) { pcm[it] / 32768.0f }, SAMPLE_RATE)
            return finishStream(rec, stream)
        } finally {
            stream.release()
        }
    }

    override fun start(grammarWords: List<String>, cb: AsrEngine.Callback) {
        if (isRecognizing()) {
            cb.onError("正在识别中, 请勿重复触发")
            return
        }
        val rec = recognizer ?: run { cb.onError("sherpa 模型未加载"); return }
        recognizing.set(true)

        recordThread = Thread {
            var recorder: AudioRecord? = null
            var stream: OnlineStream? = null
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

                // 热词随流创建时注入(每条流独立), 避免全局 config 落盘。
                // 直接用加载阶段已通过词表校验的 validatedHotwords, 不再现场过滤 ——
                // 因为混入任一不可编码词会导致 sherpa 放弃整批热词("Encode hotwords failed, skipping")。
                // 仅当词表指纹变化时才重新校验(prepareHotwords 内部会更新指纹)。
                stream = createStream(rec, grammarWords)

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

                // ---- 诊断与自适应增益状态(与 Vosk 版一致) ----
                var rawPeak = 0
                var sumSquares = 0.0
                var sampleCount = 0
                val gain = VoiceInputGain()
                var voicedSamples = 0
                var lastText = ""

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

                    // --- 自适应增益 ---
                    gain.update(blockPeak)

                    // --- VAD 断句(基于原始电平) ---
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

                    // --- 施加增益 + tanh 软削波, 同时转 FloatArray 归一化 ---
                    gain.applyTo(buf, 0, n)
                    val floats = FloatArray(n) { buf[it] / 32768.0f }

                    // --- 送 sherpa 流式解码 ---
                    // 注意: 第二参是采样率(16000), 不是样本数(与 Vosk 相反)
                    stream.acceptWaveform(floats, SAMPLE_RATE)
                    while (rec.isReady(stream)) rec.decode(stream)
                    val partial = rec.getResult(stream).text
                    if (partial.isNotEmpty() && partial != lastText) {
                        lastText = partial
                        cb.onPartial(partial)
                    }
                }

                // --- 收尾: 补尾静音 + inputFinished, 逼出最后一段 ---
                val finalText = finishStream(rec, stream)
                if (finalText.isNotEmpty()) lastText = finalText
                if (finalText.isNotEmpty()) cb.onResult(finalText)

                val dur = System.currentTimeMillis() - startTime
                val rms = if (sampleCount > 0) Math.sqrt(sumSquares / sampleCount) else 0.0
                val diag = AsrEngine.DiagInfo(
                    durationMs = dur,
                    voicedMs = voicedSamples.toLong() * 1000L / SAMPLE_RATE,
                    rawPeak = rawPeak,
                    rawRms = rms,
                    gainPeak = gain.peak,
                    clippedSamples = gain.clippedSamples,
                    sampleCount = sampleCount,
                    finalGain = gain.factor,
                    alternatives = "sherpa final=\"$finalText\" hotwords=${activeHotwordCount}"
                )
                Log.i(TAG, "diag: dur=${diag.durationMs}ms voiced=${diag.voicedMs}ms " +
                        "rawPeak=$rawPeak rawRms=${"%.1f".format(rms)} gain=${"%.2f".format(gain.factor)} " +
                        "gainPeak=${gain.peak} clipped=${gain.clippedSamples}/$sampleCount")
                cb.onDiagnostics(diag)

            } catch (e: Throwable) {
                Log.e(TAG, "sherpa recognize error", e)
                cb.onError("${e.javaClass.simpleName}: ${e.message}")
            } finally {
                try { stream?.release() } catch (e: Throwable) {}
                try {
                    recorder?.let {
                        if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                        it.release()
                    }
                } catch (e: Throwable) {}
                recognizing.set(false)
                Log.i(TAG, "sherpa record loop exit")
            }
        }.apply { isDaemon = true; name = "sherpa-engine" }
        recordThread?.start()
    }

    override fun stop() {
        recognizing.set(false)
        recordThread?.interrupt()
    }

    override fun isRecognizing(): Boolean = recognizing.get() || recordThread?.isAlive == true

    override fun release() {
        stop()
        try { recognizer?.release() } catch (e: Throwable) {}
        recognizer = null
    }
}
