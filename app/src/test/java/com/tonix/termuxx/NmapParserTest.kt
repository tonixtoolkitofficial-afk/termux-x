package com.tonix.termuxx

import org.junit.Assert.assertEquals
import org.junit.Test

class NmapParserTest {
    @Test fun parsesPlainText() {
        val hosts = NmapParser.parse(SAMPLE_SCAN)
        assertEquals(6, hosts.size)
        assertEquals("192.168.1.1", hosts[0].ip)
        assertEquals(3, hosts[0].ports.size)
        assertEquals("TP-Link", hosts[0].vendor)
    }
}
