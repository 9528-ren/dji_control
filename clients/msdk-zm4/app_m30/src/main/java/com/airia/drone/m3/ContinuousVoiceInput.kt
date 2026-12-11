package com.airia.drone.m3

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal const val VOICE_SAMPLE_RATE = 16_000
internal const val VOICE_FRAME_SAMPLES = VOICE_SAMPLE_RATE / 50
internal const val VOICE_PEAK_THRESHOLD = 220
internal const val VOICE_SILENCE_STOP_MS = 200
internal const val VOICE_SILENCE_SAMPLES = VOICE_SAMPLE_RATE * VOICE_SILENCE_STOP_MS / 1000

/** 开启期间保持同一个录音器，完整句子交给一个解码线程按顺序处理。 */
internal class ContinuousVoiceInput(
    private val decode: (ShortArray) -> String,
    private val listener: Listener
) {
    interface Listener {
        fun onLevel(level: Float)
        fun onResult(text: String)
        fun onError(message: String)
        /** 录音器已回收，解码线程已退出。 */
        fun onClosed()
    }

    private val listening = AtomicBoolean(true)
    val isListening: Boolean get() = listening.get()

    private val decoder = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue<Runnable>(2)
    ) { work -> Thread(work, "continuous-voice-decode").apply { isDaemon = true } }

    private val recorderThread = Thread(::record, "continuous-voice-record").apply { isDaemon = true }

    fun start() = recorderThread.start()

    fun stop(): Boolean {
        if (!listening.compareAndSet(true, false)) return false
        decoder.shutdownNow()
        return true
    }

    private fun record() {
        var recorder: AudioRecord? = null
        try {
            if (!isListening) return
            val channel = AudioFormat.CHANNEL_IN_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuffer = AudioRecord.getMinBufferSize(VOICE_SAMPLE_RATE, channel, encoding)
            check(minBuffer > 0) { "16 kHz 录音初始化失败 ($minBuffer)" }
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, VOICE_SAMPLE_RATE,
                channel, encoding, minBuffer * 4
            )
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "无法初始化麦克风" }
            if (!isListening) return
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "无法开启麦克风" }

            val frame = ShortArray(VOICE_FRAME_SAMPLES)
            val buffer = VoiceUtteranceBuffer()
            var levelSamples = 0
            var levelPeak = 0
            while (isListening) {
                val count = recorder.read(frame, 0, frame.size)
                if (!isListening) break
                check(count > 0) { "麦克风读取失败 ($count)" }

                val peak = pcmPeak(frame, 0, count)
                levelPeak = maxOf(levelPeak, peak)
                levelSamples += count
                if (levelSamples >= VOICE_SAMPLE_RATE / 10) {
                    listener.onLevel(levelPeak / 32768f)
                    levelSamples = 0
                    levelPeak = 0
                }
                buffer.accept(frame, count, peak > VOICE_PEAK_THRESHOLD)?.let(::decodeInOrder)
            }
        } catch (error: Throwable) {
            fail("持续语音停止，录音失败：${error.message}", error)
        } finally {
            stop()
            recorder?.let {
                runCatching { if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop() }
                runCatching { it.release() }
            }
            decoder.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS)
            listener.onClosed()
        }
    }

    private fun decodeInOrder(audio: ShortArray) {
        try {
            decoder.execute {
                if (!isListening) return@execute
                try {
                    val start = System.nanoTime()
                    VoiceLatencyTrace.event("asr.phrase200.decode_begin samples=${audio.size}")
                    val text = decode(audio)
                    VoiceLatencyTrace.event("asr.phrase200.decode_end us=${(System.nanoTime()-start)/1000} text=$text")
                    if (isListening) listener.onResult(text)
                } catch (error: Throwable) {
                    fail("持续语音停止，识别失败：${error.message}", error)
                }
            }
        } catch (error: RejectedExecutionException) {
            fail("语音识别积压，持续语音已停止", error)
        }
    }

    private fun fail(message: String, error: Throwable) {
        if (stop()) {
            Log.e("ContinuousVoiceInput", message, error)
            listener.onError(message)
        }
    }
}

/** 按采样数断句，录到声音后才计算连续静音时长。 */
internal class VoiceUtteranceBuffer {
    private val pcm = ShortArray(VOICE_SAMPLE_RATE * 20)
    private val preRoll = ShortArray(VOICE_SAMPLE_RATE / 5)
    private var preRollSize = 0
    private var size = 0
    private var voicedSamples = 0
    private var quietSamples = 0
    private var tooLong = false

    fun accept(frame: ShortArray, count: Int, voiced: Boolean): ShortArray? {
        if (size == 0 && !voiced) {
            saveQuiet(frame, count)
            return null
        }
        if (size == 0) {
            preRoll.copyInto(pcm, endIndex = preRollSize)
            size = preRollSize
        }

        quietSamples = if (voiced) 0 else quietSamples + count
        if (!tooLong) {
            if (count > pcm.size - size) {
                // 丢弃超长整句，等它说完后再开始收下一句。
                tooLong = true
            } else {
                frame.copyInto(pcm, size, endIndex = count)
                size += count
                if (voiced) voicedSamples += count
            }
        }
        if (quietSamples < VOICE_SILENCE_SAMPLES) return null

        // 至少有 100ms 声音，避免单个短脉冲触发解码。
        val utterance = if (!tooLong && voicedSamples >= VOICE_SAMPLE_RATE / 10) pcm.copyOf(size) else null
        size = 0
        voicedSamples = 0
        quietSamples = 0
        tooLong = false
        preRollSize = 0
        saveQuiet(frame, count)
        return utterance
    }

    private fun saveQuiet(frame: ShortArray, count: Int) {
        val take = minOf(count, preRoll.size)
        val keep = minOf(preRollSize, preRoll.size - take)
        preRoll.copyInto(preRoll, 0, preRollSize - keep, preRollSize)
        frame.copyInto(preRoll, keep, count - take, count)
        preRollSize = keep + take
    }
}
