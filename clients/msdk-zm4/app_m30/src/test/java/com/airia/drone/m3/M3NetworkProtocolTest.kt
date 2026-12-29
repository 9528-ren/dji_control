package com.airia.drone.m3

import org.junit.Assert.*
import org.junit.Test

class M3NetworkProtocolTest {
    private fun started() = M3NetworkProtocol("42").also {
        assertNull(it.accept("NET,42,BEGIN,1,1"))
        assertNull(it.accept("NET,42,IFACE,eth0,1,1,1500,aa:bb:cc:dd:ee:ff,192.168.42.1"))
    }
    @Test fun completesOnlyWhenAllRowsConfirmed() {
        val p = started()
        assertNull(p.accept("NET,42,ADDR,eth0,4,192.168.42.140,24,192.168.42.255"))
        assertFalse(p.completed)
        val result = p.accept("NET,42,END,2")!!
        assertTrue(result.contains("192.168.42.140/24"))
        assertTrue(result.contains("192.168.42.1"))
        assertTrue(p.completed)
        assertNull(p.accept("NET,42,END,2"))
    }
    @Test fun staleRefreshRepliesCannotCompleteCurrentRequest() {
        val p = started()
        assertNull(p.accept("NET,41,END,1"))
        assertFalse(p.completed)
        assertNotNull(p.accept("NET,42,END,1"))
    }
    @Test(expected = IllegalArgumentException::class) fun missingRowsAreNotShownAsSuccess() {
        started().accept("NET,42,END,2")
    }
    @Test(expected = IllegalArgumentException::class) fun payloadErrorIsReported() {
        M3NetworkProtocol("42").accept("NET,42,ERROR,interfaces_errno_13")
    }
    @Test(expected = IllegalArgumentException::class) fun interfaceBeforeBeginIsRejected() {
        M3NetworkProtocol("42").accept("NET,42,IFACE,eth0,1,1,1500,,")
    }
    @Test fun ipv6ScopeAndInterfaceEscapingRoundTrip() {
        val p = M3NetworkProtocol("42")
        p.accept("NET,42,BEGIN,1,1")
        p.accept("NET,42,IFACE,test%2Ca,1,0,1500,,")
        p.accept("NET,42,ADDR,test%2Ca,6,fe80::1%25test%2Ca,64,")
        val result = p.accept("NET,42,END,2")!!
        assertTrue(result.contains("test,a"))
        assertTrue(result.contains("fe80::1%test,a/64"))
    }
}
