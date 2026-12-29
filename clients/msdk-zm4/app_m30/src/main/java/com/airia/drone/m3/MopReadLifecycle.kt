package com.airia.drone.m3

import java.util.concurrent.atomic.AtomicInteger

/** A stopped reader cannot clear the state of a replacement reader. */
internal class MopReadLifecycle {
    private val generation = AtomicInteger()
    fun begin(): Int = generation.incrementAndGet()
    fun invalidate() { generation.incrementAndGet() }
    fun current(session: Int): Boolean = generation.get() == session
    fun pause(ms: Long): Boolean = try {
        Thread.sleep(ms)
        true
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    }
}
