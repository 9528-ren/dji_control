package com.airia.drone.m3

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 离线语音识别引擎 (sherpa-onnx SenseVoice) —— 方案C
 *
 * ==== 为什么还要第三个引擎 ====
 * 方案A Vosk(拼音模糊匹配)与方案B sherpa 流式 zipformer(热词)各有短板:
 *   - Vosk 小模型词表受限, 大模型加载慢且识别仍偏字面
 *   - 流式 zipformer-14M 模型小, 声学鲁棒性有限, 且热词只对"词表内可编码"的词生效
 *     (实测 "rtk返航" 因含词表外 token 导致**整批 54 个热词被静默跳过**)
 * SenseVoice 是**非自回归多语种大模型**(int8 约 239MB), 声学鲁棒性与中文准确率
 * 明显优于 14M 流式模型, 且不依赖热词表 —— 从根本上绕开"热词全有或全无"这个坑。
 *
 * ==== 与前两个引擎的本质差异(决定了本类的结构) ====
 * 非自回归 = 一次前向出全部结果, **没有流式中间结果**:
 *   - 流式: acceptWaveform → while(isReady) decode → getResult (边录边出字)
 *   - 离线: 先累积**整段**音频 → acceptWaveform(全部) → decode(一次) → getResult
 * 因此本类**不能**在录音过程中产出 onPartial, 只能录完再识别。
 * 代价是松手后有几百毫秒~2秒的解码延迟; 收益是准确率。
 * 这个延迟已如实反映在 [modelDesc] 与诊断的 decodeMs 中, 不隐瞒。
 *
 * ==== 不支持热词(重要, 别踩坑) ====
 * OfflineRecognizer.createStream() **无热词参数**(对比 OnlineRecognizer.createStream(String));
 * OfflineRecognizerConfig 虽有 hotwordsFile 字段, 但热词仅对 transducer + modified_beam_search
 * 生效, SenseVoice 走 CTC/非自回归解码, 热词无效。
 * 所以本引擎的"同音字纠错"完全依赖引擎无关的 [VoiceCommandMatcher] 拼音模糊匹配,
 * 这也是三引擎共用的最后一道防线, 对本引擎尤其关键。
 *
 * ==== 音频前端(原始直通, 与另两引擎**不同**) ====
 * 本引擎刻意**不**套用 Vosk/流式 sherpa 的音频加工链。那两个引擎面向的是 25MB 级小模型,
 * 需要"自适应增益(最高16倍) + tanh 软削波"来把弱信号抬到可用范围; 但 SenseVoice 是
 * 229MB 大模型, 增益会把底噪一并放大、削波会把大振幅语音波形压扁失真, 反而让模型看到
 * 训练分布外的信号形态 —— 这正是此前"不如 Python 参考实现准"的根因。
 *
 * 故本引擎与 Python 参考实现(sherpa-onnx CLI)对齐: 录音后**仅做 int16→float32 线性归一化**
 * (除以 32768), 不增益、不削波、不补尾静音, 直接把原始波形整段送识别器。
 *
 * 仅保留两点与另两引擎一致, 以保证可横向对比:
 *   - 电平 VAD 断句参数(VOICE_THRESHOLD/SILENCE_STOP_MS 等同值) —— 只决定"何时停止录音",
 *     不改动送模型的波形;
 *   - 刻意不引入 sherpa 自带的 Silero VAD, 避免多一个变量让差异无法归因于引擎本身。
 * 诊断字段结构也与另两引擎一致, 但 gainPeak/clippedSamples/finalGain 恒为中性值
 * (rawPeak/0/1.0), 见 buildDiag。
 *
 * ==== SenseVoice 输出后处理 ====
 * 该模型可能输出 `<|zh|><|NEUTRAL|><|Speech|><|woitn|>` 之类语种/情感/事件标签。
 * sherpa-onnx 多数版本已在 native 层剥离, 但不同版本行为不一致, 故这里再做一次
 * 幂等剥离(纯字符串处理, 对已剥离的文本无副作用), 避免标签污染拼音匹配。
 */
class SenseVoiceEngine(private val context: Context) : AsrEngine {

    companion object {
        private const val TAG = "SenseVoiceEngine"
        private const val SAMPLE_RATE = VOICE_SAMPLE_RATE

        // ---- 仅保留断句/时长参数(与另两引擎同值, 便于横向对比) ----
        // 注意: 这里**没有** TARGET_PEAK / GAIN_MIN / GAIN_MAX / PEAK_SMOOTH / TAIL_SILENCE_S,
        // 因为 SenseVoice 走原始直通, 不做增益、不削波、不补尾静音(见采集循环注释)。
        // 若将来要为小模型加回增益, 不要直接加在这个引擎里 —— 那正是此前准确率劣化的原因。
        private const val MAX_RECORD_MS = 20_000L
        private const val SILENCE_STOP_MS = 1000L
        private const val VOICE_THRESHOLD = VOICE_PEAK_THRESHOLD
        private const val MIN_UTTERANCE_MS = 700L

        /**
         * 解码线程数。
         *
         * Python 参考实现 `from_sense_voice` 默认 `num_threads=1`; 这里给 2 是因为遥控器
         * 为多核 ARM 且离线解码在松手后同步进行, 线程数只影响**速度不影响准确率**
         * (greedy_search 结果与线程数无关), 故不必为对齐而降为 1。
         */
        private const val NUM_THREADS = 2
        private const val FEATURE_DIM = 80

        /**
         * 短于此时长的音频不送解码: SenseVoice 对过短输入会输出空串或无意义标签。
         * 取 0.3s = 4800 个采样点。
         *
         * 用整数运算而非 `(SAMPLE_RATE * 0.3).toInt()`: 两种写法都能通过编译
         * (Kotlin 的 const 初始化允许基本类型转换调用, 已实测构建通过), 但整数式
         * 是纯粹的编译期常量表达式, 不依赖求值器对浮点转换的处理, 意图也更直白。
         */
        private const val MIN_DECODE_SAMPLES = SAMPLE_RATE * 3 / 10

        /** 模型目录名(按优先级), 内含 model.int8.onnx + tokens.txt */
        private val MODEL_DIRS = listOf(
            "sensevoice-model",
            "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17"
        )

        /** 模型文件名, int8 优先(遥控器内存与速度考量) */
        private val MODEL_NAMES = listOf("model.int8.onnx", "model.onnx")

        /**
         * 语种固定 zh。SenseVoice 支持 auto/zh/en/ja/ko/yue, 但短指令(2~4字)下
         * auto 容易误判语种导致识别崩坏; 遥控器语音指令全为中文, 故锁定 zh。
         */
        private const val LANGUAGE = "zh"

        /** SenseVoice 特殊标签剥离: `<|zh|>` `<|NEUTRAL|>` `<|Speech|>` `<|woitn|>` 等 */
        private val TAG_PATTERN = Regex("<\\|[^|>]*\\|>")
    }

    override val engineName: String = "SenseVoice"

    private var recognizer: OfflineRecognizer? = null

    /**
     * 录音循环是否继续。置 false 表示"松手", 循环退出后进入补尾静音 + 整段解码。
     * **不代表本次识别已结束** —— 离线引擎在解码阶段仍在工作, 故不能拿它当"忙"标志。
     */
    private val recognizing = AtomicBoolean(false)

    /**
     * 本次识别是否仍在进行(录音中 **或** 解码中)。
     *
     * 这是给上层的唯一"忙"信号: [isRecognizing] 返回它, 界面据此禁止重复按住说话、
     * 禁止切换引擎。若误用 [recognizing](松手即变 false), 解码的 1~2 秒内用户再按一次
     * 就会并发两个 native stream, 轻则结果错乱重则崩溃。
     */
    private val busy = AtomicBoolean(false)

    /**
     * 原生资源是否已释放。解码线程在进入 native 调用前必须检查它,
     * 否则 [release] 之后仍在跑的解码会访问已释放对象(use-after-free)。
     */
    @Volatile private var released = false

    /**
     * 保护"解码"与"释放 recognizer"互斥。
     * 仅靠 released 标志不足: 检查通过后 release 仍可能插进来。
     * 用同一把锁把两者串起来, 才能保证释放绝不会发生在解码中途。
     */
    private val nativeLock = Any()

    private var recordThread: Thread? = null

    override var modelPath: String? = null
        private set

    /** 模型文件大小(MB), 供界面显示, 让用户知道为何加载比另两个引擎慢 */
    private var modelSizeMb = 0L

    /** 最近一次解码耗时(ms), 离线引擎的关键体验指标 */
    @Volatile
    private var lastDecodeMs = -1L

    override val modelDesc: String
        get() {
            if (recognizer == null) return ""
            val dec = if (lastDecodeMs >= 0) "·解码${lastDecodeMs}ms" else ""
            return "离线SenseVoice·${modelSizeMb}MB$dec·无热词"
        }

    // ==================== 模型加载 ====================

    override fun isModelReady(): Boolean = recognizer != null

    /**
     * 加载模型(阻塞, 必须在子线程调用)。
     *
     * 注意: 239MB int8 模型在遥控器上加载需数秒(远慢于 14M 流式模型的 1~3 秒),
     * 界面需如实提示, 否则用户会以为卡死。
     *
     * [grammarWords] 对本引擎**无效**(SenseVoice 不支持热词), 仅为满足 [AsrEngine] 接口签名;
     * 同音字纠错由 [VoiceCommandMatcher] 承担。这里显式忽略并记日志, 避免误以为已注入。
     */
    override fun loadModel(grammarWords: List<String>?): Boolean {
        if (recognizer != null) return true
        // release() 之后禁止再加载: 加载常被放在异步线程, 界面销毁后回调仍可能到达,
        // 此时重新载入会让 239MB 原生模型永远没人释放。
        if (released) {
            Log.w(TAG, "loadModel ignored: engine already released")
            return false
        }
        if (!grammarWords.isNullOrEmpty()) {
            Log.i(TAG, "SenseVoice 不支持热词, 忽略传入的 ${grammarWords.size} 个词" +
                    "(同音字纠错由 VoiceCommandMatcher 拼音匹配承担)")
        }
        val dir = locateModelDir() ?: run {
            Log.e(TAG, "no SenseVoice model dir found")
            return false
        }
        val model = firstExisting(dir, MODEL_NAMES) ?: return failMissing(dir, "model.int8.onnx")
        val tok = File(dir, "tokens.txt").takeIf { it.exists() && it.length() > 0 }
            ?: return failMissing(dir, "tokens.txt")

        modelSizeMb = model.length() / 1024 / 1024
        val t0 = System.currentTimeMillis()
        return try {
            // 全部用"无参构造 + 属性赋值", 不依赖 Kotlin 具名参数顺序:
            // 这些 config 类字段极多(OfflineModelConfig 有 23 个), 位置参数极易写错。
            val sv = OfflineSenseVoiceModelConfig()
            sv.model = model.absolutePath
            sv.language = LANGUAGE
            sv.useInverseTextNormalization = true
            // qnnConfig 保持默认(空串=不启用高通 QNN 加速, 走 CPU)

            val modelConfig = OfflineModelConfig()
            modelConfig.senseVoice = sv
            modelConfig.tokens = tok.absolutePath
            modelConfig.numThreads = NUM_THREADS
            modelConfig.debug = false
            modelConfig.provider = "cpu"
            // 不设 modelingUnit/bpeVocab: 那是热词分词用的, SenseVoice 不走热词路径

            val featConfig = FeatureConfig()
            featConfig.sampleRate = SAMPLE_RATE
            featConfig.featureDim = FEATURE_DIM

            val config = OfflineRecognizerConfig()
            config.featConfig = featConfig
            config.modelConfig = modelConfig
            // 非自回归模型只有 greedy_search 一条路径, maxActivePaths 无意义
            config.decodingMethod = "greedy_search"
            config.maxActivePaths = 1

            // 用绝对文件路径(/sdcard 或 filesDir), 故 assetManager 传 null
            val rec = OfflineRecognizer(null, config)
            // 赋值必须持锁并复检 released: 加载在子线程进行(数秒), 期间界面可能已销毁
            // 并调用 release()。若直接赋值, 这个刚建好的原生对象就没人持有引用去释放,
            // 239MB 内存永久泄漏。故发现已释放时当场就地销毁并返回失败。
            synchronized(nativeLock) {
                if (released) {
                    try { rec.release() } catch (e: Throwable) {}
                    throw IllegalStateException("引擎在加载期间已释放")
                }
                recognizer = rec
            }
            modelPath = dir.absolutePath
            val cost = System.currentTimeMillis() - t0
            Log.i(TAG, "SenseVoice model loaded: $dir cost=${cost}ms size=${modelSizeMb}MB " +
                    "threads=$NUM_THREADS lang=$LANGUAGE")
            true
        } catch (e: Throwable) {
            Log.e(TAG, "SenseVoice model load FAILED: ${e.javaClass.simpleName}: ${e.message}", e)
            recognizer = null
            false
        }
    }

    private fun failMissing(dir: File, what: String): Boolean {
        Log.e(TAG, "SenseVoice model incomplete in ${dir.absolutePath}: missing $what")
        return false
    }

    private fun firstExisting(dir: File, names: List<String>): File? =
        names.map { File(dir, it) }.firstOrNull { it.exists() && it.length() > 0 }

    /** 在多个路径中定位含 model*.onnx + tokens.txt 的模型目录 */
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
                Log.i(TAG, "SenseVoice model located: ${c.absolutePath}")
                return c
            }
        }
        for (name in MODEL_DIRS) {
            unpackFromAssets(name)?.let { if (isValidDir(File(it))) return File(it) }
        }
        candidates.forEach { Log.w(TAG, "not a SenseVoice model dir: ${it.absolutePath}") }
        return null
    }

    private fun isValidDir(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return firstExisting(dir, MODEL_NAMES) != null &&
                File(dir, "tokens.txt").let { it.exists() && it.length() > 0 }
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
            Log.w(TAG, "SenseVoice assets unpack failed: ${e.message}")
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

    /** 剥离 SenseVoice 的语种/情感/事件标签, 幂等: 已剥离的文本原样返回 */
    private fun stripTags(s: String): String {
        if (s.isEmpty() || s.indexOf('<') < 0) return s
        return TAG_PATTERN.replace(s, "").trim()
    }

    // ==================== 录音 + 识别 ====================

    private fun decodePcm(audio: FloatArray): String? = synchronized(nativeLock) {
        val rec = recognizer
        if (released || rec == null) return@synchronized null
        val start = System.currentTimeMillis()
        val stream = rec.createStream()
        val raw = try {
            stream.acceptWaveform(audio, SAMPLE_RATE)
            rec.decode(stream)
            rec.getResult(stream).text
        } finally {
            runCatching { stream.release() }
        }
        lastDecodeMs = System.currentTimeMillis() - start
        raw
    }

    override fun decodeUtterance(pcm: ShortArray, grammarWords: List<String>): String {
        val audio = FloatArray(pcm.size) { pcm[it] / 32768.0f }
        val raw = checkNotNull(decodePcm(audio)) { "SenseVoice 模型未就绪" }
        return stripTags(raw)
    }

    /**
     * 开始"按住说话"式录音, 松手调 [stop] 后**整段一次解码**。
     *
     * 与流式引擎的行为差异(务必知晓):
     *   - 录音期间只回调 onLevel(画音量条), **不会有 onPartial**(非自回归无中间结果)
     *   - onResult 在松手后延迟几百毫秒~2秒才到(解码耗时), 已计入诊断 decodeMs
     * [grammarWords] 参数对本引擎无效(不支持热词), 仅为满足接口。
     */
    override fun start(grammarWords: List<String>, cb: AsrEngine.Callback) {
        // 用 busy(录音中或解码中)而非 recognizing(松手即 false)做互斥:
        // 否则离线解码的 1~2 秒内再按一次, 会并发两个 native stream 导致结果错乱甚至崩溃。
        // CAS 保证并发调用下只有一个能进入, 不会出现两个录音线程抢同一个麦克风。
        if (!busy.compareAndSet(false, true)) {
            cb.onError("正在识别中, 请勿重复触发")
            return
        }
        if (recognizer == null || released) {
            busy.set(false)
            cb.onError("SenseVoice 模型未加载")
            return
        }
        recognizing.set(true)

        recordThread = Thread {
            var recorder: AudioRecord? = null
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

                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IllegalStateException("startRecording 未进入录音态")
                }

                // 预分配整段缓冲。20s × 16kHz = 320000 个 float = 1.28MB, 可接受。
                // 不再预留尾静音空间: 原始直通模式下不补尾静音(见下方注释)。
                val capSamples = (MAX_RECORD_MS * SAMPLE_RATE / 1000).toInt() + SAMPLE_RATE
                val pcm = FloatArray(capSamples)
                var pcmLen = 0
                var truncated = false

                val frameShorts = minBuf / 2
                val buf = ShortArray(frameShorts)
                val startTime = System.currentTimeMillis()
                var lastVoiceMs = startTime
                var firstVoiceMs = 0L
                var everHeardVoice = false

                // ---- 诊断状态 ----
                // 保留电平统计仅用于诊断与音量条; **不再参与任何音频加工**。
                var rawPeak = 0
                var sumSquares = 0.0
                var sampleCount = 0
                var voicedSamples = 0

                while (recognizing.get()) {
                    val n = recorder.read(buf, 0, buf.size)
                    if (n <= 0) continue

                    // --- 原始电平统计(仅诊断/音量条用) ---
                    var blockPeak = 0
                    for (i in 0 until n) {
                        val a = if (buf[i] < 0) -buf[i].toInt() else buf[i].toInt()
                        if (a > blockPeak) blockPeak = a
                        sumSquares += a.toDouble() * a.toDouble()
                    }
                    sampleCount += n
                    if (blockPeak > rawPeak) rawPeak = blockPeak
                    cb.onLevel((blockPeak.toFloat() / 32768f).coerceIn(0f, 1f))

                    // --- VAD 断句(仅决定何时停止录音, 不改动波形) ---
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

                    // --- 原始直通: int16 → float32 线性归一化, **不施加任何增益/削波** ---
                    //
                    // 这是与 Python 参考实现(sherpa-onnx 2.0.1 CLI)对齐的关键一步:
                    // 参考实现读 wav 后直接 accept_waveform, 音频未经任何加工。
                    // 之前这里叠了"自适应增益(最高16倍) + tanh 软削波", 那是为 Vosk/14M
                    // **小模型**设计的补偿手段; 对 229MB 的 SenseVoice 是纯劣化 ——
                    // 增益会把底噪一起放大 16 倍, 削波会把大振幅语音波形压扁失真,
                    // 两者都让模型看到它从未在训练集里见过的信号形态。
                    val room = pcm.size - pcmLen
                    if (room <= 0) {
                        truncated = true
                        Log.w(TAG, "pcm buffer full at ${pcmLen} samples, 丢弃后续音频")
                        break
                    }
                    val take = if (n <= room) n else room.also { truncated = true }
                    for (i in 0 until take) {
                        pcm[pcmLen + i] = buf[i] / 32768.0f
                    }
                    pcmLen += take
                }

                val dur = System.currentTimeMillis() - startTime

                // --- 过短保护: 不送解码, 直接报"录音过短" ---
                // 用 if/else 而非提前 return: 本块位于 Thread SAM lambda 内,
                // 提前返回需依赖隐式标签, 可读性与编译稳定性都不如显式分支。
                if (pcmLen < MIN_DECODE_SAMPLES) {
                    Log.w(TAG, "audio too short: ${pcmLen} samples (< $MIN_DECODE_SAMPLES), skip decode")
                    cb.onDiagnostics(buildDiag(dur, voicedSamples, rawPeak, sumSquares, sampleCount,
                        "过短未解码 samples=$pcmLen"))
                    cb.onError("录音过短(${pcmLen * 1000 / SAMPLE_RATE}ms), 请按住说完整指令")
                } else {
                    // **不再补尾静音**: Python 参考实现是把 wav 原样喂进去, wav 尾部本就没有
                    // 人为补的静音。补 0.6s 静音会让模型看到训练分布外的尾部能量,
                    // 属于不必要的加工, 故移除以对齐参考行为。

                    val audio = if (pcmLen == pcm.size) pcm else pcm.copyOf(pcmLen)
                    Log.i(TAG, "decoding ${audio.size} samples (${audio.size * 1000 / SAMPLE_RATE}ms)...")
                    val raw = decodePcm(audio)

                    if (raw == null) {
                        Log.w(TAG, "decode skipped: engine released during recording")
                        cb.onError("引擎已释放, 本次识别取消")
                    } else {
                        val decodeMs = lastDecodeMs
                        val finalText = stripTags(raw)
                        Log.i(TAG, "decode done: ${decodeMs}ms raw=\"$raw\" final=\"$finalText\"")
                        if (finalText.isNotEmpty()) cb.onResult(finalText)
                        else cb.onError("未识别到内容(解码 ${decodeMs}ms, 原始输出=\"${raw}\")")

                        val alt = "sensevoice final=\"$finalText\" raw=\"$raw\" decode=${decodeMs}ms" +
                                (if (truncated) " TRUNCATED" else "")
                        cb.onDiagnostics(buildDiag(dur, voicedSamples, rawPeak, sumSquares, sampleCount, alt))
                    }
                }

            } catch (e: Throwable) {
                Log.e(TAG, "SenseVoice recognize error", e)
                cb.onError("${e.javaClass.simpleName}: ${e.message}")
            } finally {
                // 解码流已在锁内的局部 try/finally 中释放, 此处只需回收录音器
                try {
                    recorder?.let {
                        if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                        it.release()
                    }
                } catch (e: Throwable) {}
                recognizing.set(false)
                // busy 必须在最后复位(含异常路径), 否则一次失败就让界面永久"识别中"
                busy.set(false)
                Log.i(TAG, "SenseVoice record loop exit")
            }
        }.apply { isDaemon = true; name = "sensevoice-engine"; start() }
    }

    /**
     * 统一构造诊断信息, 与另两个引擎字段口径一致(便于三引擎横向对比)。
     *
     * 本引擎是**原始直通**, 不施加增益也不削波, 故 gainPeak 恒等于 rawPeak、
     * clippedSamples 恒为 0、finalGain 恒为 1.0 —— 填这些中性值是为了让三引擎的
     * 诊断日志字段对齐可比, 而不是省略字段。
     */
    private fun buildDiag(
        dur: Long, voicedSamples: Int, rawPeak: Int, sumSquares: Double,
        sampleCount: Int, alternatives: String
    ): AsrEngine.DiagInfo {
        val rms = if (sampleCount > 0) Math.sqrt(sumSquares / sampleCount) else 0.0
        val diag = AsrEngine.DiagInfo(
            durationMs = dur,
            voicedMs = voicedSamples.toLong() * 1000L / SAMPLE_RATE,
            rawPeak = rawPeak,
            rawRms = rms,
            gainPeak = rawPeak,      // 直通: 增益后峰值 == 原始峰值
            clippedSamples = 0,      // 直通: 不削波
            sampleCount = sampleCount,
            finalGain = 1.0f,        // 直通: 增益恒为 1
            alternatives = alternatives
        )
        Log.i(TAG, "diag: dur=${diag.durationMs}ms voiced=${diag.voicedMs}ms " +
                "rawPeak=$rawPeak rawRms=${"%.1f".format(rms)} passthrough=true " +
                "samples=$sampleCount")
        return diag
    }

    override fun stop() {
        // 只表示"松手, 停止采集"。不 interrupt 录音线程 —— 离线引擎必须让它跑完
        // "补尾静音 + 整段解码"才能出结果, 打断会导致松手后永远拿不到 onResult。
        // 也不在此处清空 recordThread: 该引用要留给 release() 用于 join,
        // 提前置空会让 release 等不到线程结束(曾导致 join 成为死代码)。
        recognizing.set(false)
    }

    /**
     * 是否正在识别 = 录音中 **或** 解码中。
     *
     * 必须返回 busy 而非 recognizing: 离线引擎松手后 recognizing 立即为 false,
     * 但解码还要 1~2 秒。上层据此禁止重复按住与切换引擎, 若漏掉解码窗口就会并发。
     */
    override fun isRecognizing(): Boolean = busy.get()

    override fun release() {
        // 先取走原生引用再置空: 之后 start() 会因 recognizer==null / released 直接拒绝,
        // 而后台线程仍持有引用, 才能真正释放这 239MB 的原生模型(否则会永久泄漏)。
        val rec = recognizer
        recognizer = null
        released = true
        stop()
        val t = recordThread
        recordThread = null
        lastDecodeMs = -1L
        busy.set(false)
        if (rec == null) return

        // 关键: **不能在调用线程 join** —— release() 通常由主线程 onDestroy 调用,
        // 而解码可能还需 1~2 秒, 主线程 join 会直接造成 ANR。
        // 交给后台线程: 先等录音线程自然结束(它会持 nativeLock 完成或跳过解码),
        // 再持同一把锁释放原生对象。nativeLock + released 双重保证不与解码交叉。
        Thread {
            try { t?.join(5000) } catch (e: Throwable) {}
            synchronized(nativeLock) {
                try {
                    rec.release()
                } catch (e: Throwable) {
                    Log.w(TAG, "native recognizer release failed: ${e.message}")
                }
            }
            Log.i(TAG, "recognizer released")
        }.apply { isDaemon = true; name = "sensevoice-release"; start() }
    }
}
