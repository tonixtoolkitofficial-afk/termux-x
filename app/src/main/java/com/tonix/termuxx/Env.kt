package com.tonix.termuxx

import android.content.Context
import android.system.Os
import java.io.File

/** Termux-compatible filesystem layout and shell environment. */
object Env {
    const val ROOT = "/data/data/com.termux/files"

    fun root(ctx: Context): File {
        val c = File(ROOT)
        return try {
            if (c.exists() && c.canonicalPath == ctx.filesDir.canonicalPath) c else ctx.filesDir
        } catch (e: Exception) { ctx.filesDir }
    }

    fun prefix(ctx: Context) = File(root(ctx), "usr")
    fun home(ctx: Context) = File(root(ctx), "home")
    fun hasBootstrap(ctx: Context) = File(prefix(ctx), "bin/bash").exists() && File(prefix(ctx), ".txx_ok").exists()

    fun build(ctx: Context): Array<String> {
        val r = root(ctx).absolutePath
        val prefix = "$r/usr"
        val m = LinkedHashMap<String, String>()
        m["HOME"] = "$r/home"
        m["PREFIX"] = prefix
        m["TMPDIR"] = "$prefix/tmp"
        m["PATH"] = "$r/home/.txx/bin:$prefix/bin"
        m["TERM"] = "xterm-256color"
        m["COLORTERM"] = "truecolor"
        m["LANG"] = "en_US.UTF-8"
        m["TERMUX_VERSION"] = "0.118.3"
        m["TERMUX_APP_PACKAGE_MANAGER"] = "apt"
        m["TERMUX__PREFIX"] = prefix
        m["TERMUX__ROOTFS"] = r
        m["TERMUX__HOME"] = "$r/home"
        m["TERMUX_APP__PACKAGE_NAME"] = "com.termux"
        m["TERMUX_APP__DATA_DIR"] = r.removeSuffix("/files")
        val lib = File(prefix, "lib/libtermux-exec.so")
        if (lib.exists()) m["LD_PRELOAD"] = lib.absolutePath
        for (k in listOf(
            "ANDROID_ROOT", "ANDROID_DATA", "ANDROID_I18N_ROOT", "ANDROID_ART_ROOT", "ANDROID_RUNTIME_ROOT",
            "ANDROID_TZDATA_ROOT", "BOOTCLASSPATH", "EXTERNAL_STORAGE", "ANDROID_STORAGE", "DEX2OATBOOTCLASSPATH"
        )) System.getenv(k)?.let { m[k] = it }
        if (!hasBootstrap(ctx)) {
            m["PATH"] = "$r/home/.txx/bin:$prefix/bin:/system/bin:/system/xbin"
            m.remove("LD_PRELOAD")
        }
        return m.map { "${it.key}=${it.value}" }.toTypedArray()
    }

    /** Returns (program, argv) for a login shell. Falls back to Android's sh when no bootstrap is installed. */
    fun shell(ctx: Context): Pair<String, Array<String>> {
        val prefix = prefix(ctx)
        val login = File(prefix, "bin/login")
        val bash = File(prefix, "bin/bash")
        return when {
            hasBootstrap(ctx) && login.exists() -> login.absolutePath to arrayOf("-login")
            hasBootstrap(ctx) && bash.exists() -> bash.absolutePath to arrayOf("-bash")
            else -> "/system/bin/sh" to arrayOf("-sh")
        }
    }

    /** Small helper commands that talk to the app through terminal escape sequences. */
    fun applyTo(pb: ProcessBuilder, ctx: Context) {
        val m = pb.environment()
        m.clear()
        for (kv in build(ctx)) {
            val i = kv.indexOf('=')
            if (i > 0) m[kv.substring(0, i)] = kv.substring(i + 1)
        }
    }

    /** Runs on every launch: re-applies permissions and folders so the environment is always runnable. */
    fun repair(ctx: Context) {
        try {
            File(ctx.cacheDir, "apt/archives/partial").mkdirs()
            home(ctx).mkdirs()
            if (!hasBootstrap(ctx)) return
            val p = prefix(ctx)
            File(p, "tmp").mkdirs()
            for (d in listOf("bin", "libexec", "lib/apt/methods")) {
                File(p, d).walkTopDown().filter { it.isFile }.forEach { f ->
                    if (!f.canExecute()) try { android.system.Os.chmod(f.absolutePath, 448) } catch (_: Exception) {}
                }
            }
            val h = File(p, "lib/apt/apt-helper")
            if (h.exists() && !h.canExecute()) try { android.system.Os.chmod(h.absolutePath, 448) } catch (_: Exception) {}
            installHelpers(ctx)
        } catch (_: Exception) {}
    }

    fun installHelpers(ctx: Context) {
        try {
            val dir = File(home(ctx), ".txx/bin").also { it.mkdirs() }
            val sh = if (hasBootstrap(ctx)) File(prefix(ctx), "bin/sh").absolutePath else "/system/bin/sh"
            val f = File(dir, "termux-setup-storage")
            f.writeText(
                "#!$sh\n" +
                "printf '\\033]777;txx;storage\\007'\n" +
                "mkdir -p \"\$HOME/storage\"\n" +
                "for p in shared: downloads:Download dcim:DCIM pictures:Pictures music:Music movies:Movies documents:Documents; do\n" +
                "  n=\${p%%:*}; t=\${p#*:}\n" +
                "  ln -sfn \"/storage/emulated/0/\$t\" \"\$HOME/storage/\$n\"\n" +
                "done\n" +
                "echo 'Storage shortcuts are in ~/storage. Allow the permission dialog if it appears.'\n"
            )
            f.setExecutable(true, false)
            android.system.Os.chmod(f.absolutePath, 493)
            val bash = if (hasBootstrap(ctx)) File(prefix(ctx), "bin/bash").absolutePath else "/system/bin/sh"
            val r = File(dir, "txx-run-tool")
            r.writeText(ToolStore.runScript(bash))
            android.system.Os.chmod(r.absolutePath, 493)
        } catch (_: Exception) {}
    }

    fun apply(pb: ProcessBuilder, ctx: Context, extra: Map<String, String> = emptyMap()) {
        val env = pb.environment()
        env.clear()
        for (kv in build(ctx)) {
            val i = kv.indexOf('=')
            if (i > 0) env[kv.substring(0, i)] = kv.substring(i + 1)
        }
        env.putAll(extra)
        pb.directory(home(ctx))
    }

    /** Verifies the environment on launch: directories, exec bits, core tools. Returns true when healthy. */
    fun repair(ctx: Context): Boolean {
        val p = prefix(ctx)
        try { File(p, "tmp").mkdirs(); home(ctx).mkdirs() } catch (_: Exception) {}
        if (!File(p, ".txx_ok").exists()) return false
        try {
            for (d in listOf("bin", "libexec", "lib/apt/methods")) {
                File(p, d).walkTopDown().filter { it.isFile && !it.canExecute() }.forEach {
                    try { Os.chmod(it.absolutePath, 448) } catch (_: Exception) {}
                }
            }
            val helper = File(p, "lib/apt/apt-helper")
            if (helper.exists() && !helper.canExecute()) Os.chmod(helper.absolutePath, 448)
        } catch (_: Exception) {}
        val ok = File(p, "bin/pkg").exists() && File(p, "bin/apt").exists() && File(p, "bin/bash").exists()
        if (!ok) File(p, ".txx_ok").delete()
        return ok
    }
}
