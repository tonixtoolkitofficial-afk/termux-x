package com.tonix.termuxx

import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Real TCP connect scanner for the local /24 (no root, no nmap needed). */
object NetScan {
    private val quick = intArrayOf(80, 443, 22, 445, 53, 8080)
    private val full = intArrayOf(21, 22, 23, 25, 53, 80, 110, 135, 139, 143, 443, 445, 554, 631, 3306, 3389, 5900, 8080, 8443)
    private val names = mapOf(
        21 to "ftp", 22 to "ssh", 23 to "telnet", 25 to "smtp", 53 to "domain", 80 to "http", 110 to "pop3",
        135 to "msrpc", 139 to "netbios-ssn", 143 to "imap", 443 to "https", 445 to "microsoft-ds", 554 to "rtsp",
        631 to "ipp", 3306 to "mysql", 3389 to "ms-wbt-server", 5900 to "vnc", 8080 to "http-proxy", 8443 to "https-alt"
    )

    private fun tryPort(ip: String, port: Int, timeout: Int): Int {
        // returns latency ms if open, -2 if refused (host alive), -1 otherwise
        val t0 = System.nanoTime()
        return try {
            Socket().use { it.connect(InetSocketAddress(ip, port), timeout) }
            ((System.nanoTime() - t0) / 1_000_000).toInt().coerceAtLeast(0)
        } catch (e: ConnectException) {
            if ((e.message ?: "").contains("refused", true)) -2 else -1
        } catch (e: Exception) { -1 }
    }

    private fun probe(ip: String): Host? {
        var alive = false
        var best = Float.MAX_VALUE
        for (p in quick) {
            val r = tryPort(ip, p, 300)
            if (r >= 0) { alive = true; best = minOf(best, r.toFloat()) }
            else if (r == -2) alive = true
        }
        if (!alive) return null
        val open = ArrayList<Port>()
        for (p in full) {
            val r = tryPort(ip, p, 350)
            if (r >= 0) { open.add(Port(p, "tcp", "open", names[p] ?: "unknown")); best = minOf(best, r.toFloat()) }
        }
        return Host(ip, null, null, null, open, if (best == Float.MAX_VALUE) null else best)
    }

    fun scan(base: String, onProgress: (Int) -> Unit): List<Host> {
        val pool = Executors.newFixedThreadPool(48)
        val res = ConcurrentHashMap<String, Host>()
        val done = AtomicInteger(0)
        val fs = (1..254).map { i ->
            pool.submit {
                val ip = "$base.$i"
                probe(ip)?.let { res[ip] = it }
                onProgress(done.incrementAndGet())
            }
        }
        fs.forEach { try { it.get() } catch (_: Exception) {} }
        pool.shutdown()
        return res.values.sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
    }
}
