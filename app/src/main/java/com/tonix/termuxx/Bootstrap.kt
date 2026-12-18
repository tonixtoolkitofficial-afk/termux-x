package com.tonix.termuxx

import android.content.Context
import android.os.Build
import android.system.Os
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** Downloads the official Termux bootstrap and installs it exactly like the Termux app does. */
object Bootstrap {
    var status by mutableStateOf("")
    var progress by mutableStateOf(0f)
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")

    private const val FALLBACK =
        "https://github.com/termux/termux-packages/releases/download/bootstrap-2026.12.13-r1%2Bapt.android-7/bootstrap-%s.zip"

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
        c.setRequestProperty("User-Agent", "TermuxX/1.0")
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
        return FALLBACK.format(a)
    }

    private fun post(f: () -> Unit) = android.os.Handler(android.os.Looper.getMainLooper()).post(f)

    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

    private fun provision(ctx: Context): Boolean {
        post { status = "Installing git, nmap, curl, openssh..."; progress = 0.95f }
        return try {
            val pb = ProcessBuilder(File(Env.prefix(ctx), "bin/bash").absolutePath, "-c", "pkg update -y && pkg install -y git nmap curl openssh")
            Env.apply(pb, ctx, mapOf("DEBIAN_FRONTEND" to "noninteractive"))
            pb.redirectErrorStream(true)
            val p = pb.start()
            p.inputStream.bufferedReader().forEachLine { l ->
                val t = ansi.replace(l, "").trim()
                if (t.isNotEmpty()) post { status = t.takeLast(80) }
            }
            val code = p.waitFor()
            if (code == 0) File(Env.prefix(ctx), ".txx_tools").writeText("ok")
            code == 0
        } catch (e: Exception) { post { error = "Tools: " + (e.message ?: "failed") }; false }
    }

    fun install(ctx: Context, withTools: Boolean = true, done: (Boolean) -> Unit) {
        if (busy) return
        busy = true; error = ""; progress = 0f; status = "Looking for the latest Termux packages..."
        Thread {
            var ok = false
            try {
                val root = Env.root(ctx)
                val prefix = File(root, "usr")
                val staging = File(root, "usr-staging")
                val zip = File(root, "bootstrap.zip")
                staging.deleteRecursively(); zip.delete()
                val a = arch()
                val url = findUrl(a)
                post { status = "Downloading bootstrap ($a)..." }
                val c = open(url)
                if (c.responseCode != 200) throw RuntimeException("Download failed: HTTP ${c.responseCode}")
                val total = c.contentLengthLong
                c.inputStream.use { ins ->
                    FileOutputStream(zip).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var got = 0L
                        var lastPost = 0L
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            got += n
                            val now = System.currentTimeMillis()
                            if (now - lastPost > 250) {
                                lastPost = now
                                val g = got
                                post {
                                    progress = if (total > 0) (g.toFloat() / total) * 0.7f else 0.3f
                                    status = "Downloading... ${g shr 20} MB" + (if (total > 0) " / ${total shr 20} MB" else "")
                                }
                            }
                        }
                    }
                }
                post { status = "Extracting..."; progress = 0.72f }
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
                            if (entries % 200 == 0) post { status = "Extracting... $entries files"; progress = 0.72f + 0.2f * (entries / 4000f).coerceAtMost(1f) }
                        }
                    }
                }
                if (symlinks.isEmpty()) throw RuntimeException("Bootstrap has no symlinks, download is corrupt")
                post { status = "Linking..."; progress = 0.94f }
                for ((target, link) in symlinks) {
                    try { Os.symlink(target, link) } catch (e: Exception) { /* keep going */ }
                }
                File(staging, "tmp").mkdirs()
                File(staging, ".txx_ok").writeText("ok")
                prefix.deleteRecursively()
                if (!staging.renameTo(prefix)) throw RuntimeException("Could not move staging into place")
                File(root, "home").mkdirs()
                zip.delete()
                ok = true
                if (withTools) provision(ctx)
            } catch (e: Exception) {
                post { error = e.message ?: e.toString() }
            }
            post {
                busy = false
                status = if (ok) "Done" else "Failed"
                progress = if (ok) 1f else 0f
                done(ok)
            }
        }.start()
    }

    var log by mutableStateOf("")

    fun installEssentials(ctx: Context, done: (Boolean) -> Unit) {
        if (busy) return
        busy = true; error = ""; log = ""; progress = 0.05f
        status = "Installing git, nmap, curl, wget..."
        Thread {
            var ok = false
            try {
                File(ctx.cacheDir, "apt/archives/partial").mkdirs()
                val prefix = Env.prefix(ctx)
                val script = "apt-get update 2>&1 && apt-get install -y -o Dpkg::Options::=--force-confdef " +
                    "-o Dpkg::Options::=--force-confold git nmap curl wget openssh 2>&1"
                val pb = ProcessBuilder(File(prefix, "bin/bash").absolutePath, "-c", script)
                Env.applyTo(pb, ctx)
                pb.environment()["DEBIAN_FRONTEND"] = "noninteractive"
                pb.directory(Env.home(ctx))
                pb.redirectErrorStream(true)
                val p = pb.start()
                val br = p.inputStream.bufferedReader()
                val tail = ArrayList<String>()
                var n = 0
                while (true) {
                    val l = br.readLine() ?: break
                    tail.add(l.take(120)); if (tail.size > 10) tail.removeAt(0)
                    n++
                    val txt = tail.joinToString("\n")
                    val pr = (0.05f + n / 400f).coerceAtMost(0.95f)
                    post { log = txt; progress = pr }
                }
                ok = p.waitFor() == 0
                if (ok) File(prefix, ".txx_essentials").writeText("ok")
                else post { error = "apt exited with an error (check your connection and retry)" }
            } catch (e: Exception) {
                post { error = e.message ?: e.toString() }
            }
            post {
                busy = false
                status = if (ok) "Tools ready" else "Tools not installed"
                if (ok) progress = 1f
                done(ok)
            }
        }.start()
    }
}
