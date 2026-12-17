package com.tonix.termuxx

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.io.File
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

object Maintenance {
    private val busy = AtomicBoolean(false)

    fun run(state: AppState, force: Boolean = false) {
        val s = state.settings
        if (!force && !s.autoUpdate.value) return
        if (!force && System.currentTimeMillis() - s.lastUpdate.value < 6 * 3600_000L) {
            state.maintenance = "PKG: fresh"
            return
        }
        if (!busy.compareAndSet(false, true)) return
        val cm = state.ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            state.maintenance = "PKG: offline, skipped"; busy.set(false); return
        }
        if (!force && cm.isActiveNetworkMetered && !s.meteredOk.value) {
            state.maintenance = "PKG: metered, skipped"; busy.set(false); return
        }
        state.maintenance = "PKG: updating..."
        val ctx = state.ctx
        Thread {
            val log = File(ctx.filesDir, "logs/maintenance.log").also { it.parentFile?.mkdirs() }
            var code = -1
            val result = try {
                val prefix = File(ctx.filesDir, "usr/bin").absolutePath
                val script = "if command -v pkg >/dev/null 2>&1; then pkg update -y && pkg upgrade -y; else echo 'pkg not found'; exit 127; fi"
                val pb = ProcessBuilder("/system/bin/sh", "-c", script)
                pb.environment()["PATH"] = "$prefix:/system/bin:/system/xbin"
                pb.redirectErrorStream(true)
                val p = pb.start()
                val outText = p.inputStream.bufferedReader().readText()
                code = p.waitFor()
                log.appendText("[${Date()}] exit=$code\n${outText.takeLast(4000)}\n\n")
                when (code) { 0 -> "ready"; 127 -> "no pkg installed"; else -> "failed ($code)" }
            } catch (e: Exception) {
                log.appendText("[${Date()}] error: ${e.message}\n")
                "error"
            }
            if (code == 0) s.lastUpdate.set(System.currentTimeMillis())
            Handler(Looper.getMainLooper()).post {
                state.maintenance = "PKG: $result"
                Toast.makeText(ctx, "Package maintenance: $result", Toast.LENGTH_SHORT).show()
                busy.set(false)
            }
        }.start()
    }
}
