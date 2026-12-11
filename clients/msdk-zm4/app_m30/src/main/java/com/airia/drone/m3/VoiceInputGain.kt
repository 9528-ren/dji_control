package com.airia.drone.m3

import kotlin.math.abs

internal fun pcmPeak(pcm: ShortArray, start: Int, end: Int): Int {
    var peak = 0
    for (index in start until end) peak = maxOf(peak, abs(pcm[index].toInt()))
    return peak
}

/** Vosk 和 sherpa 流式模型共用的自适应增益与软削波。 */
internal class VoiceInputGain {
    companion object {
        private const val TARGET_PEAK = 8000.0f
        private const val PEAK_SMOOTH = 0.15f
        private const val SOFT_CLIP_START = 26000.0
        private const val SOFT_CLIP_RANGE = 32767.0 - SOFT_CLIP_START
    }

    private var peakEstimate = 0.0f
    var factor = 6.0f
        private set
    var peak = 0
        private set
    var clippedSamples = 0
        private set

    fun update(rawPeak: Int) {
        if (rawPeak <= 0) return
        peakEstimate += PEAK_SMOOTH * (rawPeak - peakEstimate)
        if (peakEstimate > 1f) factor = (TARGET_PEAK / peakEstimate).coerceIn(1.0f, 16.0f)
    }

    fun applyTo(pcm: ShortArray, start: Int, end: Int) {
        for (index in start until end) {
            val amplified = pcm[index] * factor
            if (amplified > Short.MAX_VALUE || amplified < Short.MIN_VALUE) clippedSamples++
            val magnitude = abs(amplified).toDouble()
            val shaped = if (magnitude > SOFT_CLIP_START) {
                val compressed = SOFT_CLIP_START +
                    SOFT_CLIP_RANGE * Math.tanh((magnitude - SOFT_CLIP_START) / SOFT_CLIP_RANGE)
                Math.copySign(compressed, amplified.toDouble()).toInt().toShort()
            } else {
                amplified.toInt().toShort()
            }
            peak = maxOf(peak, abs(shaped.toInt()))
            pcm[index] = shaped
        }
    }

    fun applyToUtterance(pcm: ShortArray) {
        for (start in pcm.indices step VOICE_FRAME_SAMPLES) {
            val end = minOf(start + VOICE_FRAME_SAMPLES, pcm.size)
            update(pcmPeak(pcm, start, end))
            applyTo(pcm, start, end)
        }
    }
}
