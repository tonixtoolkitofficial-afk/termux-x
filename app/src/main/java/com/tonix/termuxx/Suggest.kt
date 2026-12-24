package com.tonix.termuxx

import android.content.Context
import java.io.File
import kotlin.math.abs
import kotlin.math.min

/** One suggestion. kind: c command, w word, h history line, p path, o option, f spelling fix. */
data class Sug(val label: String, val insert: String, val replaceAll: Boolean, val kind: Char)

/** Persistent list of commands sent from the composer. */
object CmdHistory {
    val list = ArrayList<String>()
    private var file: File? = null

    @Synchronized fun init(ctx: Context) {
        file = File(ctx.filesDir, "cmd_history.txt")
        try { list.clear(); list.addAll(file!!.readLines().filter { it.isNotBlank() }.takeLast(300)) } catch (_: Exception) {}
    }

    @Synchronized fun add(cmd: String) {
        val c = cmd.trim()
        if (c.isEmpty()) return
        list.remove(c)
        list.add(c)
        while (list.size > 300) list.removeAt(0)
        try { file?.writeText(list.joinToString("\n")) } catch (_: Exception) {}
    }

    @Synchronized fun clear() {
        list.clear()
        try { file?.delete() } catch (_: Exception) {}
    }
}

/** Command, option, path and spelling suggestions. Pure Kotlin so it is unit tested. */
object Suggest {
    @Volatile var commands: List<String> = emptyList()
    @Volatile private var scannedAt = 0L

    val words = listOf(
        "download", "downloads", "downloader", "upload", "uploads", "install", "installed", "uninstall", "update", "upgrade",
        "remove", "delete", "search", "repository", "network", "password", "directory", "folder", "file", "files", "script",
        "server", "client", "connect", "connection", "address", "interface", "package", "packages", "python", "javascript",
        "terminal", "session", "process", "system", "storage", "permission", "permissions", "environment", "variable",
        "command", "history", "backup", "restore", "compress", "extract", "archive", "encrypt", "decrypt", "private", "public",
        "secure", "security", "wireless", "adapter", "monitor", "scan", "target", "gateway", "router", "hostname", "version",
        "configure", "configuration", "execute", "editor", "browser", "message", "request", "response", "status", "website",
        "domain", "service", "firewall", "proxy", "payload", "report", "output", "input", "error", "warning", "success",
        "failed", "finished", "complete", "continue", "manual", "setup", "compile", "build", "debug", "release", "branch",
        "commit", "merge", "clone", "fetch", "remote", "origin", "master", "main", "token", "username", "database", "memory",
        "battery", "device", "kernel", "driver", "library", "module", "function", "project", "workspace", "documents",
        "pictures", "music", "movies", "internet", "speed", "latency", "bandwidth", "packet", "protocol", "certificate"
    )

    val aliases: Map<String, List<String>> = mapOf(
        "download" to listOf("wget", "curl -LO", "git clone", "pkg install"),
        "install" to listOf("pkg install", "pip install", "npm install"),
        "update" to listOf("pkg update", "git pull"),
        "upgrade" to listOf("pkg upgrade"),
        "remove" to listOf("pkg uninstall", "rm -r"),
        "delete" to listOf("rm -r", "rm"),
        "search" to listOf("pkg search", "grep -r", "find ."),
        "scan" to listOf("nmap -sV", "nmap -sn", "ping -c 4"),
        "edit" to listOf("nano", "vim"),
        "list" to listOf("ls -la", "pkg list-installed"),
        "copy" to listOf("cp -r"),
        "move" to listOf("mv"),
        "network" to listOf("ip a", "ifconfig", "ping -c 4", "nmap -sn"),
        "server" to listOf("python -m http.server 8080"),
        "clone" to listOf("git clone"),
        "storage" to listOf("cd ~/storage/shared", "termux-setup-storage"),
        "permission" to listOf("chmod +x", "chmod 755")
    )

    private val flags: Map<String, List<String>> = mapOf(
        "ls" to listOf("-la", "-lh", "-R", "-a"),
        "nmap" to listOf("-sV", "-sC", "-sn", "-sT", "-p-", "-A", "-O", "-T4", "-Pn", "--top-ports", "-oX"),
        "curl" to listOf("-O", "-L", "-LO", "-o", "-s", "-k", "-I"),
        "wget" to listOf("-O", "-c", "-q", "--no-check-certificate"),
        "rm" to listOf("-r", "-rf", "-i"),
        "cp" to listOf("-r", "-v"),
        "grep" to listOf("-r", "-i", "-n", "-v"),
        "python" to listOf("-m", "-c", "--version"),
        "git" to listOf("--version", "--help"),
        "pkg" to listOf("-y")
    )

    private val subs: Map<String, List<String>> = mapOf(
        "git" to listOf("clone", "status", "pull", "push", "commit", "add", "checkout", "branch", "log", "diff", "init", "remote", "stash", "merge", "fetch", "reset"),
        "pkg" to listOf("install", "update", "upgrade", "uninstall", "search", "list-installed", "show", "files", "reinstall"),
        "apt" to listOf("install", "update", "upgrade", "remove", "search", "list", "show"),
        "pip" to listOf("install", "uninstall", "list", "show", "freeze"),
        "npm" to listOf("install", "run", "start", "init", "update")
    )

    private val pathCommands = setOf(
        "cd", "ls", "cat", "nano", "vi", "vim", "rm", "cp", "mv", "mkdir", "touch", "less", "head", "tail",
        "chmod", "source", "python", "node", "bash", "sh", "stat", "file", "du", "tar", "unzip", "zip"
    )

    fun refreshCommands(dirs: List<File>) {
        val set = java.util.TreeSet<String>()
        for (d in dirs) {
            val names = d.list() ?: continue
            for (n in names) {
                if (n.startsWith(".")) continue
                val f = File(d, n)
                if (!f.isDirectory && f.canExecute()) set.add(n)
            }
        }
        commands = set.toList()
        scannedAt = System.currentTimeMillis()
    }

    fun refreshCommandsIfStale(ctx: Context) {
        if (System.currentTimeMillis() - scannedAt < 30_000L && commands.isNotEmpty()) return
        refreshCommands(listOf(File(Env.prefix(ctx), "bin"), File(Env.home(ctx), ".txx/bin"), File("/system/bin")))
    }

    /** Optimal string alignment distance (insert, delete, substitute, swap adjacent). */
    fun dist(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var v = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = min(v, d[i - 2][j - 2] + 1)
            d[i][j] = v
        }
        return d[a.length][b.length]
    }

    private fun pathSuggestions(cur: String, cwd: File?, home: File?): List<Sug> {
        val expanded = if (cur.startsWith("~")) (home?.absolutePath ?: "") + cur.removePrefix("~") else cur
        val slash = expanded.lastIndexOf('/')
        val dirPart = if (slash >= 0) expanded.substring(0, slash + 1) else ""
        val namePart = if (slash >= 0) expanded.substring(slash + 1) else expanded
        val dir: File = when {
            dirPart.isEmpty() -> cwd
            dirPart.startsWith("/") -> File(dirPart)
            else -> if (cwd != null) File(cwd, dirPart) else null
        } ?: return emptyList()
        val names = dir.list() ?: return emptyList()
        val shown = if (cur.contains('/')) cur.substring(0, cur.lastIndexOf('/') + 1) else ""
        return names
            .filter { it.startsWith(namePart, ignoreCase = true) && (namePart.startsWith(".") || !it.startsWith(".")) }
            .sorted().take(8)
            .map { n ->
                val ins = shown + n + (if (File(dir, n).isDirectory) "/" else "")
                Sug(ins, ins, false, 'p')
            }
    }

    const val DOWNLOADS_CMD = "cd /sdcard/Download"

    private fun isDownloadsKeyword(t: String): Boolean =
        t == "dl" || (t.length >= 3 && ("downloads".startsWith(t) || "download".startsWith(t)))

    fun suggest(text: String, history: List<String>, cwd: File?, home: File?, limit: Int = 10): List<Sug> {
        val out = LinkedHashMap<String, Sug>()
        fun add(s: Sug) { out.putIfAbsent(s.kind + s.label, s) }
        if (text.isBlank()) {
            history.asReversed().distinct().take(8).forEach { add(Sug(it, it, true, 'h')) }
            return out.values.take(limit)
        }
        val endsSpace = text.last().isWhitespace()
        val toks = text.trim().split(Regex("\\s+"))
        val cur = if (endsSpace) "" else toks.last()
        val idx = if (endsSpace) toks.size else toks.size - 1
        val first = toks.first()
        val lc = cur.lowercase()
        val typed = text.trimStart().lowercase()
        // Dedicated jump: dl / downloads / cd dow...  ->  cd /sdcard/Download
        val tl = text.trim().lowercase()
        val cdDl = toks.size == 2 && toks[0].lowercase() == "cd" && toks[1].length >= 2 &&
            ("downloads".startsWith(toks[1].lowercase()) || "download".startsWith(toks[1].lowercase()))
        if (isDownloadsKeyword(tl) || cdDl) add(Sug(DOWNLOADS_CMD, DOWNLOADS_CMD, true, 'j'))
        history.asReversed().distinct()
            .filter { it.lowercase().startsWith(typed) && it.length > text.trim().length }
            .take(3).forEach { add(Sug(it, it, true, 'h')) }
        if (idx == 0) {
            commands.filter { it.lowercase().startsWith(lc) }
                .sortedWith(compareBy({ it.length }, { it })).take(6).forEach { add(Sug(it, it, false, 'c')) }
            if (lc.length >= 2) {
                words.filter { it.startsWith(lc) && it != lc }.take(4).forEach { add(Sug(it, it, false, 'w')) }
                for ((k, v) in aliases) if (k.startsWith(lc)) v.forEach { add(Sug(it, it, false, 'c')) }
                val pool = commands + words
                pool.filter { abs(it.length - lc.length) <= 2 && dist(lc, it.lowercase()) in 1..2 }
                    .sortedBy { dist(lc, it.lowercase()) }.take(4).forEach { add(Sug(it, it, false, 'f')) }
            }
        } else {
            if (cur.startsWith("-")) flags[first]?.filter { it.startsWith(cur) }?.forEach { add(Sug(it, it, false, 'o')) }
            else if (idx == 1) subs[first]?.filter { it.startsWith(lc) }?.forEach { add(Sug(it, it, false, 'o')) }
            if (cur.contains('/') || cur.startsWith("~") || cur.startsWith(".") || first in pathCommands) {
                pathSuggestions(cur, cwd, home).forEach { add(it) }
            }
            if (lc.length >= 3) words.filter { it.startsWith(lc) && it != lc }.take(3).forEach { add(Sug(it, it, false, 'w')) }
            if (idx == 1 && lc.length >= 2) subs[first]?.filter { dist(lc, it) in 1..2 }?.forEach { add(Sug(it, it, false, 'f')) }
        }
        return out.values.take(limit)
    }

    /** Text after choosing [s]: replaces the last word (or the whole line for history entries). */
    fun apply(text: String, s: Sug): String {
        if (s.replaceAll) return s.insert
        val base = if (text.isEmpty() || text.last().isWhitespace()) text else text.substring(0, text.lastIndexOfAny(charArrayOf(' ', '\t')) + 1)
        return base + s.insert + (if (s.insert.endsWith("/")) "" else " ")
    }
}
