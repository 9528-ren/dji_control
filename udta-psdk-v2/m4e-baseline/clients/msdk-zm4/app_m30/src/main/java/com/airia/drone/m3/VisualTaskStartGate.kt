package com.airia.drone.m3

import java.util.concurrent.atomic.AtomicLong

/** A delayed SDK camera callback must not launch a superseded/stopped flight task. */
internal class VisualTaskStartGate(private val clock:()->Long) {
    private val epoch=AtomicLong(0)
    fun cancel(){epoch.incrementAndGet()}
    fun begin():()->Boolean {
        val token=epoch.incrementAndGet()
        val deadline=clock()+3500L
        return {epoch.get()==token&&clock()<=deadline}
    }
}
