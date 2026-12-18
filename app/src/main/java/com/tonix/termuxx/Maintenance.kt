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
        if (!Env.hasBootstrap(ctx)) { state.maintenance = "PKG: not installed"; return }
        val needEssentials = !File(Env.prefix(ctx), ".txx_essentials").exists()
        if (!force && !needEssentials && System.currentTimeMillis() - s.lastUpdate.value < 6 * 3600_000L) {
            state.maintenance = "PKG: fresh"
            return
        }
        if (!busy.compareAndSet(false, true)) return
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            state.maintenance = "PKG: offline"; busy.set(false); return
        }
        if (!force && cm.isActiveNetworkMetered && !s.meteredOk.value) {
            state.maintenance = "PKG: metered, skipped"; busy.set(false); return
        }
        state.maintenance = "PKG: updating..."
        Thread {
            val log = File(ctx.filesDir, "logs/maintenance.log").also { it.parentFile?.mkdirs() }
            var code = -1
            val result = try {
                File(ctx.cacheDir, "apt/archives/partial").mkdirs()
                val opts = "-y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold"
                val extra = if (needEssentials) " && apt-get install $opts git nmap curl wget openssh" else ""
                val script = "apt-get update && apt-get $opts dist-upgrade$extra"
                val pb = ProcessBuilder(File(Env.prefix(ctx), "bin/bash").absolutePath, "-c", script)
                Env.applyTo(pb, ctx)
                pb.environment()["DEBIAN_FRONTEND"] = "noninteractive"
                pb.directory(Env.home(ctx))
                pb.redirectErrorStream(true)
                val p = pb.start()
                val outText = p.inputStream.bufferedReader().readText()
                code = p.waitFor()
                log.appendText("[${Date()}] exit=$code\n${outText.takeLast(4000)}\n\n")
                if (code == 0 && needEssentials) File(Env.prefix(ctx), ".txx_essentials").writeText("ok")
                when (code) { 0 -> "ready"; else -> "failed ($code)" }
            } catch (e: Exception) {
                log.appendText("[${Date()}] error: ${e.message}\n")
                "error"
            }
            if (code == 0) s.lastUpdate.set(System.currentTimeMillis())
            Handler(Looper.getMainLooper()).post {
                state.maintenance = "PKG: $result"
                if (force || code != 0) Toast.makeText(ctx, "Package maintenance: $result", Toast.LENGTH_SHORT).show()
                busy.set(false)
            }
        }.start()
    }
}
