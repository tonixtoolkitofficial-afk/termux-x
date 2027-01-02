package com.tonix.termuxx

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

enum class Screen { Terminal, Projects, Editor, Notepad, Graph, Wifi, Ai, Tools, Settings, About }
enum class Mode { DEV, CYBER }

object Holder {
    var state: AppState? = null
    var requestStorage: (() -> Unit)? = null
}

class AppState(val ctx: Context) {
    val settings = AppSettings(ctx)
    val home = Env.home(ctx).also { it.mkdirs() }
    val projectsDir = File(ctx.filesDir, "projects").also { it.mkdirs() }
    val sessions = mutableStateListOf<TerminalSession>()
    var current by mutableIntStateOf(0)
    var mode by mutableStateOf(if (settings.mode.value == "cyber") Mode.CYBER else Mode.DEV)
    val stack = mutableStateListOf(Screen.Terminal)
    var maintenance by mutableStateOf("PKG: idle")
    var activeProject by mutableStateOf<String?>(null)
    var editorPath by mutableStateOf<String?>(null)
    var editorText by mutableStateOf("")
    var dirty by mutableStateOf(false)
    var hosts by mutableStateOf<List<Host>>(emptyList())
    var aiPrompt by mutableStateOf("")
    var zen by mutableStateOf(false)
    var fullscreen by mutableStateOf(false)
    var guardBack by mutableStateOf(false)
    var bootPreview by mutableStateOf(false)
    var revealTrigger by mutableIntStateOf(0)
    var dangerLine by mutableStateOf<String?>(null)
    var dangerSession: TerminalSession? = null
    private var counter = 0

    init {
        C.accentName = settings.accent.value
        Sfx.init(ctx, settings)
        AiCache.init(ctx)
        CmdHistory.init(ctx)
        Env.repair(ctx)
        Telemetry.start(ctx)
        UsbAccess.init(ctx)
        Storage.links(home)
        startService()
        if (Env.hasBootstrap(ctx) || settings.skipSetup.value) newTab()
    }

    fun startService() {
        try { ctx.startForegroundService(android.content.Intent(ctx, SessionService::class.java)) } catch (_: Exception) {}
    }

    fun restartAll() {
        sessions.toList().forEach { it.dispose() }
        sessions.clear()
        current = 0
        Env.repair(ctx)
        newTab()
        goRoot(Screen.Terminal)
    }

    fun newTab(name: String? = null) {
        counter++
        val n = name ?: "${if (mode == Mode.CYBER) "cyber" else "dev"}-$counter"
        sessions.add(TerminalSession(counter, n, ctx))
        current = sessions.lastIndex
        Maintenance.run(this)
    }

    /** Opens Ubuntu in a tab of its own, or returns to the one already open (e.g. to retry setup). */
    fun openUbuntu() {
        val i = sessions.indexOfFirst { it.ubuntu }
        if (i >= 0) {
            current = i
            if (!sessions[i].running) sessions[i].start()
        } else {
            counter++
            sessions.add(TerminalSession(counter, "ubuntu-$counter", ctx, ubuntu = true))
            current = sessions.lastIndex
        }
        goRoot(Screen.Terminal)
    }

    fun previewReveal() {
        goRoot(Screen.Terminal)
        revealTrigger++
    }

    fun duplicate(i: Int) { newTab(sessions[i].name + "-copy") }

    fun closeTab(i: Int) {
        sessions[i].dispose()
        sessions.removeAt(i)
        if (sessions.isEmpty()) newTab() else current = current.coerceIn(0, sessions.lastIndex)
    }

    fun switchMode(m: Mode) {
        mode = m
        Sfx.themeChange()
        settings.mode.set(if (m == Mode.CYBER) "cyber" else "dev")
        Maintenance.run(this)
    }

    fun go(s: Screen) { if (stack.last() != s) stack.add(s) }

    fun goRoot(s: Screen) {
        stack.clear(); stack.add(Screen.Terminal)
        if (s != Screen.Terminal) stack.add(s)
    }

    fun back(): Boolean {
        if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }
        return false
    }

    fun runInTerminal(cmd: String) {
        sessions.getOrNull(current)?.send(cmd)
        goRoot(Screen.Terminal)
    }
}
