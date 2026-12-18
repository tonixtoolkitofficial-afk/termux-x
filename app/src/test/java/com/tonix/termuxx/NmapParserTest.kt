package com.tonix.termuxx

import org.junit.Assert.assertEquals
import org.junit.Test

class NmapParserTest {
    private val fixture = """Nmap scan report for router.lan (192.168.1.1)
Host is up (0.0021s latency).
PORT    STATE SERVICE
53/tcp  open  domain
80/tcp  open  http
443/tcp open  https
MAC Address: AA:BB:CC:11:22:33 (TP-Link)

Nmap scan report for 192.168.1.23
PORT   STATE SERVICE
22/tcp open  ssh
"""

    @Test fun parsesPlainText() {
        val hosts = NmapParser.parse(fixture)
        assertEquals(2, hosts.size)
        assertEquals("192.168.1.1", hosts[0].ip)
        assertEquals(3, hosts[0].ports.size)
        assertEquals("TP-Link", hosts[0].vendor)
        assertEquals(1, hosts[1].ports.size)
    }
}
