package com.tonix.termuxx

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.OutputStream
import java.util.concurrent.Executors

const val ECHO = "\u2063"

class TerminalSession(val id: Int, name: String, private val home: File) {
    var name by mutableStateOf(name)
    var cwd by mutableStateOf("~")
    val lines = mutableStateListOf<String>()
    var tail by mutableStateOf("")
    var running by mutableStateOf(false)
    val history = ArrayList<String>()

    private var proc: Process? = null
    private var out: OutputStream? = null
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007")
    private val marker = "\u0001TXPWD:"
    private val pwdCmd = "printf '\\001TXPWD:%s\\n' \"\$PWD\"\n"
    private var partial = ""

    init { start() }

    fun start() {
        try {
            home.mkdirs()
            val prefix = File(home.parentFile, "usr")
            val tmp = File(home, "tmp").also { it.mkdirs() }
            val pb = ProcessBuilder("/system/bin/sh")
            val env = pb.environment()
            env["HOME"] = home.absolutePath
            env["PREFIX"] = prefix.absolutePath
            env["TMPDIR"] = tmp.absolutePath
            env["TERM"] = "xterm-256color"
            env["LANG"] = "en_US.UTF-8"
            env["PATH"] = listOf(File(prefix, "bin").absolutePath, "/system/bin", "/system/xbin", "/vendor/bin").joinToString(":")
            pb.directory(home)
            pb.redirectErrorStream(true)
            val p = pb.start()
            proc = p
            out = p.outputStream
            running = true
            cwd = "~"
            append("[TERMUX X] session '$name' online  |  sh  |  HOME=${home.absolutePath}")
            append("[TERMUX X] try: ls, cd storage, termux-setup-storage, ai <question>")
            val o = p.outputStream
            writer.execute {
                try { o.write(("ll() { ls -la \"\$@\"; }\n" + pwdCmd).toByteArray()); o.flush() } catch (_: Exception) {}
            }
            Thread {
                val buf = ByteArray(4096)
                try {
                    val ins = p.inputStream
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        val s = String(buf, 0, n, Charsets.UTF_8)
                        main.post { feed(s) }
                    }
                } catch (_: Exception) {}
                main.post { if (proc === p) { running = false; append("[process exited - type a command to restart]") } }
            }.start()
        } catch (e: Exception) {
            running = false
            append("[error] cannot start shell: ${e.message}")
        }
    }

    private fun updateCwd(p: String) {
        val h = home.absolutePath
        cwd = when {
            p == h -> "~"
            p.startsWith("$h/") -> "~" + p.removePrefix(h)
            else -> p
        }
    }

    private fun feed(raw: String) {
        val text = ansi.replace(partial + raw, "").replace("\r\n", "\n").replace("\r", "")
        val parts = text.split("\n")
        for (i in 0 until parts.size - 1) {
            val l = parts[i]
            if (l.startsWith(marker)) updateCwd(l.removePrefix(marker)) else append(l)
        }
        partial = parts.last()
        tail = if (partial.startsWith("\u0001")) "" else partial
    }

    private fun append(l: String) {
        lines.add(l)
        if (lines.size > 4000) lines.subList(0, 500).clear()
    }

    fun info(s: String) = append(s)

    fun prompt(): String = "$cwd $"

    fun send(cmd: String) {
        history.add(cmd)
        append(ECHO + prompt() + " " + cmd)
        if (!running) start()
        val o = out
        writer.execute {
            try { o?.write((cmd + "\n" + pwdCmd).toByteArray()); o?.flush() }
            catch (e: Exception) { main.post { append("[write failed] ${e.message}") } }
        }
    }

    fun interrupt() { append("^C"); close(); partial = ""; tail = ""; start() }
    fun eof() { try { out?.close() } catch (_: Exception) {} }
    fun clear() { lines.clear(); tail = ""; partial = "" }
    fun close() { try { proc?.destroy() } catch (_: Exception) {}; proc = null; running = false }
    fun text(): String = (lines.joinToString("\n") + (if (tail.isNotEmpty()) "\n$tail" else "")).replace(ECHO, "")
}
