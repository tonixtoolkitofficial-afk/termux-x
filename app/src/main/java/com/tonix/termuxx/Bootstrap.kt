package com.tonix.termuxx

import android.content.Context
import android.os.Build
import android.system.Os
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipInputStream

/**
 * Installs the official Termux bootstrap and the core tools (git, nmap, curl, openssh).
 * Never blocks forever: every step has timeouts, retries, a stall watchdog and a skip option.
 */
object Bootstrap {
    var status by mutableStateOf("")
    var progress by mutableFloatStateOf(0f)
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var step by mutableIntStateOf(0)          // 1 download, 2 extract, 3 tools
    var baseOk by mutableStateOf(false)
    var toolsFailed by mutableStateOf(false)

    @Volatile private var cancelTools = false
    @Volatile private var proc: Process? = null
    @Volatile private var lastPost = 0L

    private const val FALLBACK =
        "https://github.com/termux/termux-packages/releases/download/bootstrap-2026.12.13-r1%2Bapt.android-7/bootstrap-%s.zip"

    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

    private fun arch(): String {
        for (abi in Build.SUPPORTED_ABIS) when (abi) {
            "arm64-v8a" -> return "aarch64"
            "armeabi-v7a" -> return "arm"
            "x86_64" -> return "x86_64"
            "x86" -> return "i686"
        }
        return "aarch64"
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "TermuxX/2.0")
        c.instanceFollowRedirects = true
        return c
    }

    private fun findUrl(a: String): String {
        try {
            val c = open("https://api.github.com/repos/termux/termux-packages/releases?per_page=30")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            if (c.responseCode == 200) {
                val arr = JSONArray(c.inputStream.bufferedReader().readText())
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    if (!r.getString("tag_name").startsWith("bootstrap-")) continue
                    val assets = r.getJSONArray("assets")
                    for (j in 0 until assets.length()) {
                        val s = assets.getJSONObject(j)
                        if (s.getString("name") == "bootstrap-$a.zip") return s.getString("browser_download_url")
                    }
                }
            }
        } catch (_: Exception) {}
        return FALLBACK.replace("%s", a)
    }

    private fun post(f: () -> Unit) { android.os.Handler(android.os.Looper.getMainLooper()).post(f) }

    private fun postStatus(t: String, prog: Float? = null) {
        val n = System.currentTimeMillis()
        if (n - lastPost < 120) return
        lastPost = n
        post { status = t.takeLast(80); if (prog != null) progress = prog }
    }

    // ------------------------------------------------------------------ step 1 + 2
    private fun download(url: String, zip: File) {
        val c = open(url)
        if (c.responseCode != 200) throw RuntimeException("Download failed: HTTP ${c.responseCode}")
        val total = c.contentLengthLong
        c.inputStream.use { ins ->
            FileOutputStream(zip).use { out ->
                val buf = ByteArray(64 * 1024)
                var got = 0L
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    got += n
                    postStatus(
                        "Downloading... ${got shr 20} MB" + (if (total > 0) " / ${total shr 20} MB" else ""),
                        if (total > 0) (got.toFloat() / total) * 0.55f else 0.2f
                    )
                }
                if (total > 0 && got < total) throw RuntimeException("Download was cut short")
            }
        }
    }

    private fun installBase(ctx: Context): Boolean {
        val root = Env.root(ctx)
        val prefix = File(root, "usr")
        val staging = File(root, "usr-staging")
        val zip = File(root, "bootstrap.zip")
        try {
            staging.deleteRecursively(); zip.delete()
            val a = arch()
            post { step = 1; status = "Looking for the latest Termux packages..."; progress = 0.02f }
            val url = findUrl(a)
            var lastErr = ""
            var ok = false
            for (attempt in 1..3) {
                try {
                    post { status = "Downloading bootstrap ($a), attempt $attempt/3..." }
                    zip.delete()
                    download(url, zip)
                    ok = true
                    break
                } catch (e: Exception) {
                    lastErr = e.message ?: e.toString()
                    post { status = "Download problem: $lastErr. Retrying..." }
                    try { Thread.sleep(2500L * attempt) } catch (_: InterruptedException) {}
                }
            }
            if (!ok) throw RuntimeException("Could not download the Termux packages ($lastErr). Check your internet and retry.")
            post { step = 2; status = "Extracting..."; progress = 0.58f }
            val symlinks = ArrayList<Pair<String, String>>()
            var entries = 0
            ZipInputStream(zip.inputStream().buffered()).use { zin ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val e = zin.nextEntry ?: break
                    if (e.name == "SYMLINKS.txt") {
                        val br = BufferedReader(InputStreamReader(zin))
                        while (true) {
                            val line = br.readLine() ?: break
                            val parts = line.split("\u2190")
                            if (parts.size != 2) throw RuntimeException("Malformed symlink line: $line")
                            val np = File(staging, parts[1])
                            np.parentFile?.mkdirs()
                            symlinks.add(parts[0] to np.absolutePath)
                        }
                    } else {
                        val t = File(staging, e.name)
                        if (e.isDirectory) t.mkdirs() else {
                            t.parentFile?.mkdirs()
                            FileOutputStream(t).use { o ->
                                while (true) { val n = zin.read(buf); if (n < 0) break; o.write(buf, 0, n) }
                            }
                            val n = e.name
                            if (n.startsWith("bin/") || n.startsWith("libexec") ||
                                n.startsWith("lib/apt/apt-helper") || n.startsWith("lib/apt/methods")
                            ) Os.chmod(t.absolutePath, 448)
                        }
                        entries++
                        if (entries % 150 == 0) postStatus("Extracting... $entries files", 0.58f + 0.3f * (entries / 4000f).coerceAtMost(1f))
                    }
                }
            }
            if (symlinks.isEmpty()) throw RuntimeException("The download is corrupt (no symlinks). Retry.")
            post { status = "Linking..."; progress = 0.9f }
            for ((target, link) in symlinks) { try { Os.symlink(target, link) } catch (_: Exception) {} }
            File(staging, "tmp").mkdirs()
            File(staging, ".txx_ok").writeText("ok")
            prefix.deleteRecursively()
            if (!staging.renameTo(prefix)) throw RuntimeException("Could not move the files into place")
            File(root, "home").mkdirs()
            zip.delete()
            return true
        } catch (e: Exception) {
            val m = e.message ?: e.toString()
            post { error = m }
            return false
        }
    }

    // ------------------------------------------------------------------ step 3
    private fun runTools(ctx: Context, tStart: Long): Boolean {
        val script = "export DEBIAN_FRONTEND=noninteractive\n" +
            "apt-get update 2>&1 || true\n" +
            "dpkg --configure -a 2>&1 || true\n" +
            "apt-get -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold install git nmap curl openssh 2>&1\n"
        val pb = ProcessBuilder(Env.wrap(ctx, listOf(File(Env.prefix(ctx), "bin/bash").absolutePath, "-c", script)))
        Env.apply(pb, ctx, mapOf("DEBIAN_FRONTEND" to "noninteractive"))
        pb.redirectErrorStream(true)
        pb.redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
        val p = pb.start()
        proc = p
        val lastAt = AtomicLong(System.currentTimeMillis())
        val lastLine = AtomicReference("")
        val reader = Thread {
            try {
                p.inputStream.bufferedReader().forEachLine { l ->
                    val t = ansi.replace(l, "").trim()
                    if (t.isNotEmpty()) {
                        lastLine.set(t)
                        lastAt.set(System.currentTimeMillis())
                        val el = (System.currentTimeMillis() - tStart) / 1000f
                        postStatus(t, 0.92f + 0.07f * (1f - kotlin.math.exp(-el / 100f)))
                    }
                }
            } catch (_: Exception) {}
        }
        reader.start()
        val deadline = System.currentTimeMillis() + 15 * 60 * 1000L
        while (true) {
            if (p.waitFor(1, TimeUnit.SECONDS)) break
            val now = System.currentTimeMillis()
            if (cancelTools) { p.destroyForcibly(); break }
            if (now > deadline || now - lastAt.get() > 240_000L) {
                p.destroyForcibly()
                val ll = lastLine.get()
                post { error = "Tools install stalled at: $ll" }
                return false
            }
            if (now - lastAt.get() > 20_000L) post { status = "Still working... (" + lastLine.get().takeLast(60) + ")" }
        }
        try { reader.join(2000) } catch (_: InterruptedException) {}
        proc = null
        return !cancelTools && p.exitValue() == 0
    }

    private fun provision(ctx: Context): Boolean {
        post { step = 3; progress = 0.92f; error = ""; status = "Installing git, nmap, curl, openssh..." }
        cancelTools = false
        val tStart = System.currentTimeMillis()
        for (attempt in 1..2) {
            post { status = "Installing tools (attempt $attempt/2)..." }
            val ok = try { runTools(ctx, tStart) } catch (e: Exception) { post { error = "Tools: " + (e.message ?: "failed") }; false }
            if (cancelTools) return true // skipped by the user, nothing more to wait for
            if (ok) {
                try { File(Env.prefix(ctx), ".txx_tools").writeText("ok") } catch (_: Exception) {}
                Env.repair(ctx)
                return true
            }
        }
        if (error.isEmpty()) post { error = "Tools install failed. You can retry, or continue and run: pkg install git nmap" }
        return false
    }

    /** Full first-run flow. [done] gets true only when everything finished (or the user skipped the tools). */
    fun install(ctx: Context, withTools: Boolean = true, done: (Boolean) -> Unit) {
        if (busy) return
        busy = true; error = ""; progress = 0f; toolsFailed = false; baseOk = false
        status = "Starting..."
        Thread {
            var all = false
            try {
                val base = if (Env.hasBootstrap(ctx)) true else installBase(ctx)
                if (base) {
                    post { baseOk = true }
                    all = if (withTools) provision(ctx) else true
                    if (!all) post { toolsFailed = true }
                }
            } catch (e: Exception) {
                post { error = e.message ?: e.toString() }
            }
            post {
                busy = false
                status = if (all) "Done" else "Needs attention"
                if (all) progress = 1f
                done(all)
            }
        }.start()
    }

    fun retryTools(ctx: Context, done: (Boolean) -> Unit) {
        if (busy) return
        busy = true; error = ""; toolsFailed = false
        Thread {
            val ok = provision(ctx)
            post {
                busy = false
                toolsFailed = !ok
                status = if (ok) "Done" else "Needs attention"
                if (ok) progress = 1f
                done(ok)
            }
        }.start()
    }

    /** Stops waiting for the tools step (kills the package process) so the app can continue. */
    fun skipTools() {
        cancelTools = true
        try { proc?.destroyForcibly() } catch (_: Exception) {}
    }
}
