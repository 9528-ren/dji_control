package com.airia.drone.m3

/**
 * 离线语音识别引擎抽象。
 *
 * 让 Vosk([SpeechEngine]) 与 sherpa-onnx([SherpaEngine]) 可互换:
 * 上层 [M3WidgetControlActivity] 只依赖本接口, 切换引擎无需改任何业务逻辑
 * (录音/增益/VAD/诊断/回调全部统一), 也保证两套引擎的采集行为可横向对比。
 *
 * 两引擎差异被各自封装:
 *   - Vosk: ShortArray 直送, grammar 语法约束(小模型)或自由识别(大模型)
 *   - sherpa: FloatArray 归一化送, 流式 transducer + 热词(contextual biasing)
 * 但**识别文本最终都交给引擎无关的 [VoiceCommandMatcher]** 做拼音模糊匹配,
 * 因此同音字纠错(上扬→上仰)对两引擎一致生效。
 */
interface AsrEngine {

    /** 引擎名称, 供界面显示与日志 */
    val engineName: String

    /** 已加载模型的目录路径(未加载为 null) */
    val modelPath: String?

    /** 当前已加载模型的简要描述(供界面显示), 未加载返回空串 */
    val modelDesc: String

    interface Callback {
        /** 识别过程中的中间结果 */
        fun onPartial(text: String)
        /** 最终识别文本 */
        fun onResult(text: String)
        /** 一次录音结束后的诊断信息(供界面显示与排障) */
        fun onDiagnostics(info: DiagInfo)
        /** 出错 */
        fun onError(msg: String)
        /** 输入电平(0~1, 增益前的原始幅度), 供界面画音量条 */
        fun onLevel(level: Float)
    }

    /** 一次录音的量化诊断(两引擎共用同一结构, 便于对比) */
    data class DiagInfo(
        val durationMs: Long,          // 实际录音时长
        val voicedMs: Long,            // 其中检测到人声的时长
        val rawPeak: Int,              // 增益前原始峰值
        val rawRms: Double,            // 增益前 RMS
        val gainPeak: Int,             // 增益后峰值
        val clippedSamples: Int,       // 被削波(触及上下限)的采样点数
        val sampleCount: Int,          // 总采样点数
        val finalGain: Float,          // 结束时的自适应增益
        val alternatives: String       // 候选/最终文本原文(排障用)
    )

    fun isModelReady(): Boolean

    /** 加载模型(阻塞, 必须在子线程调用) */
    fun loadModel(grammarWords: List<String>? = null): Boolean

    /** 开始"按住说话"式录音识别, 松手调 [stop] */
    fun start(grammarWords: List<String>, cb: Callback)

    /** 识别录好的单条语音。与 [start] 互斥，在后台线程按录制顺序调用。 */
    fun decodeUtterance(pcm: ShortArray, grammarWords: List<String>): String

    fun stop()

    fun isRecognizing(): Boolean

    fun release()
}
