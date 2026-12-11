package com.airia.drone.m3

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

/** Event times are captured before asynchronous file I/O. No audio is recorded. */
internal object VoiceLatencyTrace {
    @Volatile private var file: File? = null
    private val io = Executors.newSingleThreadExecutor { task ->
        Thread(task, "voice-trace-file").apply { isDaemon = true }
    }

    fun init(context: Context) {
        val directory = File(context.getExternalFilesDir(null) ?: context.filesDir, "voice_latency")
        directory.mkdirs()
        file = File(directory, "voice_latency.log")
        event("session.start revision=20261120-phrase200 path=${file?.absolutePath}")
    }

    fun event(message: String) {
        val line = "epoch_ms=${System.currentTimeMillis()} mono_ns=${SystemClock.elapsedRealtimeNanos()} " + message
        Log.i("VoiceLatency", line)
        val target = file ?: return
        io.execute {
            try {
                if (target.length() > 2L * 1024 * 1024) {
                    val old = File(target.parentFile, target.name + ".1")
                    if (old.exists()) old.delete()
                    target.renameTo(old)
                }
                target.appendText(line + "\n", Charsets.UTF_8)
            } catch (error: Throwable) {
                Log.w("VoiceLatency", "file log failed: ${error.message}")
            }
        }
    }
}
