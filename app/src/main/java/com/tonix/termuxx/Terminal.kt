package com.tonix.termuxx

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executors

/** One terminal tab: a real PTY running a login shell, rendered through [Emulator]. */
private val DANGER = Regex("(?i)(rm\\s+(-[a-z]*r[a-z]*f|-[a-z]*f[a-z]*r|--recursive)\\s+(/|~|\\\$HOME|\\*)|mkfs|dd\\s+if=|:\\(\\)\\s*\\{|chmod\\s+-R\\s+7?77\\s+/|>\\s*/dev/(sd|mmc|block)|\\b(shutdown|reboot)\\b)")

class TerminalSession(val id: Int, name: String, private val ctx: Context, val ubuntu: Boolean = false) {
    var name by mutableStateOf(name)
    var cwd by mutableStateOf("~")
    var running by mutableStateOf(false)
    var version by mutableIntStateOf(0)
    var scrollOffset by mutableIntStateOf(0)
    var ctrlOn by mutableStateOf(false)
    var altOn by mutableStateOf(false)
    val history = ArrayList<String>()
    var logging = false
    var composer by mutableStateOf("")
    var cwdAbs: String = ""

    val emu: Emulator = Emulator(24, 80) { write(it.toByteArray()) }

    private var fd = -1
    private var pid = -1
    private var pfd: ParcelFileDescriptor? = null
    private var out: FileOutputStream? = null
    private var logOut: FileOutputStream? = null
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B\\][^\u0007]*\u0007")

    // ---- output pipeline: reader thread -> bounded queue -> UI thread, a few KB per turn so touches and frames never starve
    private val q = java.util.concurrent.LinkedBlockingQueue<ByteArray>(96)
    private val draining = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var exitInfo: Pair<Int, Int>? = null
    private val EOF = ByteArray(0)
    private val drain = Runnable {
        var budget = 96 * 1024
        var changed = false
        while (budget > 0) {
            val c = q.poll() ?: break
            if (c === EOF) {
                val e = exitInfo
                if (e != null && pid == e.first) {
                    running = false
                    info("[process exited with code ${e.second} - press ENTER to restart]")
                }
                changed = true
            } else {
                try { onData(c) } catch (_: Throwable) {}
                budget -= c.size
                changed = true
            }
        }
        if (changed) version++
        if (q.isEmpty()) {
            draining.set(false)
            if (q.isNotEmpty()) scheduleDrain()
        } else main.post(this.drainSelf())
    }

    init {
        logging = Holder.state?.settings?.logSessions?.value == true
        emu.onOsc = { s ->
            if (s == "777;txx;storage") Holder.requestStorage?.invoke()
            if (s == "777;txx;usb") Env.writeUsbList(ctx)
        }
        start()
    }

    private var installing = false

    private fun installUbuntu() {
        if (installing) return
        installing = true
        info("Setting up Ubuntu (first time only). Keep this app open.")
        Thread {
            val error = Ubuntu.install(ctx) { msg -> main.post { info(msg) } }
            main.post {
                installing = false
                if (error == null) { info("Ubuntu is ready."); start() }
                else info("[error] Ubuntu setup failed: $error. Open Ubuntu from the menu to retry.")
            }
        }.start()
    }

    fun start() {
        if (ubuntu && !Ubuntu.ready(ctx)) { installUbuntu(); return }
        try {
            val (cmd, args) = if (ubuntu) Ubuntu.command(ctx).let { it.first() to it.toTypedArray() } else Env.shell(ctx)
            val env = if (ubuntu) Ubuntu.prootEnvArray(ctx) else Env.build(ctx)
            val home = Env.home(ctx)
            home.mkdirs()
            File(Env.prefix(ctx), "tmp").mkdirs()
            Env.installHelpers(ctx)
            Env.installBashrc(ctx)
            val pidOut = IntArray(1)
            val f = Pty.openPty(cmd, home.absolutePath, args, env, pidOut, emu.rows, emu.cols)
            if (f < 0) { info("[error] cannot open a pseudo terminal"); return }
            val p = ParcelFileDescriptor.adoptFd(f)
            pfd = p; fd = f; pid = pidOut[0]
            out = FileOutputStream(p.fileDescriptor)
            running = true
            val myPid = pid
            val ins = FileInputStream(p.fileDescriptor)
            q.clear()
            Thread {
                val buf = ByteArray(8192)
                try {
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        q.put(buf.copyOf(n)) // blocks when the UI is behind: the shell is paused instead of memory growing
                        scheduleDrain()
                    }
                } catch (_: Exception) {}
                val code = Pty.waitFor(myPid)
                exitInfo = myPid to code
                try { q.put(EOF) } catch (_: Exception) {}
                scheduleDrain()
            }.start()
        } catch (e: Throwable) {
            running = false
            info("[error] ${e.message}")
        }
    }

    private fun drainSelf(): Runnable = drain
    private fun scheduleDrain() { if (draining.compareAndSet(false, true)) main.post(drain) }

    private fun onData(b: ByteArray) {
        emu.feed(b, b.size)
        Sfx.output()
        if (logging) {
            try {
                if (logOut == null) {
                    val d = File(ctx.filesDir, "logs").also { it.mkdirs() }
                    logOut = FileOutputStream(File(d, "session-$id.log"), true)
                }
                logOut?.write(ansi.replace(String(b, Charsets.UTF_8), "").replace("\r", "").toByteArray())
            } catch (_: Exception) {}
        } else if (logOut != null) { try { logOut?.close() } catch (_: Exception) {}; logOut = null }
    }

    fun write(b: ByteArray) {
        val o = out ?: return
        writer.execute { try { o.write(b); o.flush() } catch (_: Exception) {} }
    }

    fun sendRaw(s: String) {
        scrollOffset = 0
        if (!running) { restart(); return }
        write(s.toByteArray())
    }

    /** Text typed on the soft keyboard (honours the CTRL / ALT toggles). */
    fun typed(t: String) {
        scrollOffset = 0
        if (!running) { restart(); return }
        var rest = t
        if (ctrlOn && t.isNotEmpty()) {
            val code = t[0].uppercaseChar().code
            if (code in 64..95) { write(byteArrayOf((code - 64).toByte())); rest = t.substring(1) }
            ctrlOn = false
        }
        if (altOn) { write("\u001b".toByteArray()); altOn = false }
        if (rest.isNotEmpty()) write(rest.toByteArray())
    }

    fun ctrlChar(c: Char) {
        val code = c.uppercaseChar().code
        if (code in 64..95) write(byteArrayOf((code - 64).toByte()))
    }

    fun enter() {
        if (!running) { restart(); return }
        val st = Holder.state
        if (st != null && st.settings.confirmDanger.value) {
            val line = emu.cursorLineText()
            if (DANGER.containsMatchIn(line)) { st.dangerSession = this; st.dangerLine = line.trim(); return }
        }
        forceEnter()
    }

    fun forceEnter() {
        scrollOffset = 0
        write("\r".toByteArray())
    }

    fun backspace() { sendRaw("\u007f") }

    fun arrow(c: Char) {
        val mod = if (ctrlOn) 5 else if (altOn) 3 else 0
        val s = when {
            mod != 0 -> "\u001b[1;$mod$c"
            emu.appCursor -> "\u001bO$c"
            else -> "\u001b[$c"
        }
        ctrlOn = false; altOn = false
        sendRaw(s)
    }

    fun send(cmd: String) {
        history.add(cmd)
        if (!running) restart()
        scrollOffset = 0
        write((cmd + "\r").toByteArray())
    }

    fun paste(t: String) {
        if (emu.bracketedPaste) sendRaw("\u001b[200~$t\u001b[201~") else sendRaw(t.replace("\n", "\r"))
    }

    fun interrupt() { sendRaw("\u0003") }
    fun eof() { sendRaw("\u0004") }

    fun clear() {
        emu.clearAll(); scrollOffset = 0; version++
        if (running) write("\u000c".toByteArray())
    }

    fun resize(rows: Int, cols: Int) {
        if (rows == emu.rows && cols == emu.cols) return
        emu.resize(rows, cols)
        if (fd >= 0 && running) Pty.setSize(fd, emu.rows, emu.cols)
        version++
    }

    fun info(s: String) { emu.feed("\r\n$s\r\n"); version++ }

    /** Called when a tab is closed for good: also frees the writer thread and the log file. */
    fun dispose() {
        close()
        try { writer.shutdownNow() } catch (_: Exception) {}
        try { logOut?.close() } catch (_: Exception) {}
        logOut = null
        q.clear()
    }

    fun restart() {
        close()
        emu.feed("\r\n")
        start()
    }

    fun close() {
        try { if (pid > 1) Pty.sendSignal(pid, 9) } catch (_: Throwable) {}
        try { pfd?.close() } catch (_: Exception) {}
        pfd = null; out = null; fd = -1; pid = -1; running = false
    }

    fun refreshCwd() {
        val p = pid
        if (p <= 1) return
        try {
            val t = Os.readlink("/proc/$p/cwd")
            cwdAbs = t
            val h = Env.home(ctx).absolutePath
            cwd = when {
                t == h -> "~"
                t.startsWith("$h/") -> "~" + t.removePrefix(h)
                else -> t
            }
        } catch (_: Exception) {}
    }

    fun text(): String = emu.fullText()
}
