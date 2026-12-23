package com.airia.drone.m3

import java.util.Locale

/** Unit conversion and unknown-data handling for the visible status values. */
internal object DiyuStatusText {
    fun percent(value: Int?): String = value?.takeIf { it in 0..100 }?.let { "$it%" } ?: "--%"
    fun volts(value: Int?): String = value?.takeIf { it > 0 }
        ?.let { String.format(Locale.US, "%.1fV", it / 1000.0) } ?: "--V"
    fun rc(connected: Boolean, value: Int?): String = when {
        !connected -> "RC ×"
        value == null || value !in 0..100 -> "RC --"
        else -> "RC $value%"
    }
    fun satellites(connected: Boolean, count: Int?): String =
        if (!connected) "0" else count?.takeIf { it >= 0 }?.toString() ?: "--"
}
