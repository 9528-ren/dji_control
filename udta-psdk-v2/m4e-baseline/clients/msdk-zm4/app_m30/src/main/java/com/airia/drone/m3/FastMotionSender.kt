package com.airia.drone.m3

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** One SDK writer. Receipts and timeouts never occupy its execution thread. */
internal class FastMotionSender(
    private val write: (ByteArray, () -> Boolean) -> Boolean,
    private val trace: (String) -> Unit = {}
) {
    private class Pending(
        val valid: () -> Boolean,
        val callback: (M3TrackProtocol.TrackResult) -> Unit
    ) {
        val completed = AtomicBoolean(false)
        @Volatile var timeout: ScheduledFuture<*>? = null
    }

    private val pending = ConcurrentHashMap<Int, Pending>()
    private val writer = Executors.newSingleThreadExecutor { task ->
        Thread(task, "m3-motion-write").apply { isDaemon = true; priority = 8 }
    }
    private val timer = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "m3-motion-timeout").apply { isDaemon = true }
    }

    fun send(rid: Int, bytes: ByteArray, valid: () -> Boolean,
             timeoutMs: Long, callback: (M3TrackProtocol.TrackResult) -> Unit) {
        val task = Pending(valid, callback)
        check(pending.putIfAbsent(rid, task) == null) { "duplicate rid $rid" }
        val queued = System.nanoTime()
        trace("motion.enqueue rid=$rid bytes=${bytes.size}")
        // Cancel only when delivery is not yet confirmed; never retransmit motion.
        task.timeout = timer.schedule({
            complete(rid, if (valid()) M3TrackProtocol.TrackResult.Timeout
                     else M3TrackProtocol.TrackResult.Yielded)
        }, timeoutMs, TimeUnit.MILLISECONDS)
        writer.execute {
            if (task.completed.get()) return@execute
            if (!valid()) {
                complete(rid, M3TrackProtocol.TrackResult.Yielded)
                return@execute
            }
            trace("motion.writer_begin rid=$rid queue_us=${(System.nanoTime() - queued) / 1000}")
            try {
                val written = write(bytes) { !task.completed.get() && valid() }
                trace("motion.writer_end rid=$rid written=$written")
                if (!written) complete(rid, if (valid()) M3TrackProtocol.TrackResult.LinkDown
                                       else M3TrackProtocol.TrackResult.Yielded)
                // Successful write is not proof of delivery: keep its callback
                // in the map, and immediately free the writer for the next command.
            } catch (error: Throwable) {
                trace("motion.writer_error rid=$rid ${error.javaClass.simpleName}:${error.message}")
                complete(rid, M3TrackProtocol.TrackResult.LinkDown)
            }
        }
    }

    fun complete(rid: Int, result: M3TrackProtocol.TrackResult): Boolean {
        val task = pending.remove(rid) ?: return false
        if (!task.completed.compareAndSet(false, true)) return false
        task.timeout?.cancel(false)
        val actual = if (task.valid()) result else M3TrackProtocol.TrackResult.Yielded
        trace("motion.receipt rid=$rid result=${actual.javaClass.simpleName}")
        try { task.callback(actual) } catch (error: Throwable) {
            trace("motion.callback_error rid=$rid ${error.message}")
        }
        return true
    }

    fun cancelAll() {
        for (rid in pending.keys) complete(rid, M3TrackProtocol.TrackResult.LinkDown)
    }

    internal fun shutdownForTest() {
        cancelAll()
        writer.shutdownNow()
        timer.shutdownNow()
    }
}
