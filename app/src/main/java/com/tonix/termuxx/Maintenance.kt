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
        val ctx = state.ctx
        if (!force && !s.autoUpdate.value) return
        if (!Env.hasBootstrap(ctx)) { state.maintenance = "PKG: environment not installed"; return }
        if (!force && System.currentTimeMillis() - s.lastUpdate.value < 6 * 3600_000L) {
            state.maintenance = "PKG: fresh"
            return
        }
        if (!busy.compareAndSet(false, true)) return
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            state.maintenance = "PKG: offline, skipped"; busy.set(false); return
        }
        if (!force && cm.isActiveNetworkMetered && !s.meteredOk.value) {
            state.maintenance = "PKG: metered, skipped"; busy.set(false); return
        }
        state.maintenance = "PKG: updating..."
        Thread {
            val log = File(ctx.filesDir, "logs/maintenance.log").also { it.parentFile?.mkdirs() }
            var code = -1
            val result = try {
                Env.repair(ctx)
                val pb = ProcessBuilder(File(Env.prefix(ctx), "bin/bash").absolutePath, "-c", "pkg update -y && pkg upgrade -y")
                Env.apply(pb, ctx, mapOf("DEBIAN_FRONTEND" to "noninteractive"))
                pb.redirectErrorStream(true)
                val p = pb.start()
                val outText = p.inputStream.bufferedReader().readText()
                code = p.waitFor()
                log.appendText("[${Date()}] exit=$code\n${outText.takeLast(4000)}\n\n")
                if (code == 0) "ready" else "failed ($code)"
            } catch (e: Exception) {
                log.appendText("[${Date()}] error: ${e.message}\n")
                "error"
            }
            if (code == 0) s.lastUpdate.set(System.currentTimeMillis())
            Handler(Looper.getMainLooper()).post {
                state.maintenance = "PKG: $result"
                if (force) Toast.makeText(ctx, "Package maintenance: $result", Toast.LENGTH_SHORT).show()
                busy.set(false)
            }
        }.start()
    }
}
