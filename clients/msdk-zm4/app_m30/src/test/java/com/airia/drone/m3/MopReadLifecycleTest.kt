package com.airia.drone.m3
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class MopReadLifecycleTest {
    @Test fun stopDuringPauseExitsWithoutUncaughtException() {
        val lifecycle=MopReadLifecycle();val entered=CountDownLatch(1)
        val result=AtomicReference<Boolean>();val uncaught=AtomicReference<Throwable>()
        val thread=Thread { entered.countDown();result.set(lifecycle.pause(30000)) }
        thread.setUncaughtExceptionHandler { _,error -> uncaught.set(error) }
        thread.start();assertTrue(entered.await(2,TimeUnit.SECONDS));thread.interrupt();thread.join(2000)
        assertFalse(thread.isAlive);assertEquals(false,result.get());assertNull(uncaught.get())
    }
    @Test fun obsoleteReaderCannotFinishNewSession() {
        val lifecycle=MopReadLifecycle();val old=lifecycle.begin();lifecycle.invalidate()
        val fresh=lifecycle.begin();assertFalse(lifecycle.current(old));assertTrue(lifecycle.current(fresh))
    }
    @Test fun normalPauseKeepsReaderActive() {
        val lifecycle=MopReadLifecycle();val id=lifecycle.begin()
        assertTrue(lifecycle.pause(1));assertTrue(lifecycle.current(id))
    }
}
