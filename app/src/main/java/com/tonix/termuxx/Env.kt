package com.tonix.termuxx

import android.content.Context
import android.system.Os
import java.io.File

/** Termux-compatible filesystem layout and shell environment. */
object Env {
    const val ROOT = "/data/data/com.tonix.termuxx/files"

    /** The official packages only work under this path. proot shows our own files there, to them alone. */
    const val GUEST = "/data/data/com.termux/files"

    private fun nativeLib(ctx: Context, name: String) = File(ctx.applicationInfo.nativeLibraryDir, name)

    /** proot needs libtalloc.so.2; Android unpacks it as libtalloc.so, so link the real name to it. */
    private fun prootLibDir(ctx: Context): String {
        val dir = File(ctx.filesDir, "proot-lib").also { it.mkdirs() }
        val link = File(dir, "libtalloc.so.2")
        val target = nativeLib(ctx, "libtalloc.so").absolutePath
        try {
            if (!link.exists() || link.canonicalPath != File(target).canonicalPath) {
                link.delete() // the install folder changes with every app update
                Os.symlink(target, link.absolutePath)
            }
        } catch (_: Exception) {}
        return dir.absolutePath
    }

    fun proot(ctx: Context): String = nativeLib(ctx, "libproot.so").absolutePath

    /** What proot itself needs in its environment. */
    fun prootEnv(ctx: Context): Map<String, String> {
        val m = linkedMapOf(
            "PROOT_LOADER" to nativeLib(ctx, "libproot-loader.so").absolutePath,
            "PROOT_TMP_DIR" to ctx.cacheDir.absolutePath,
            "LD_LIBRARY_PATH" to prootLibDir(ctx) + ":" + ctx.applicationInfo.nativeLibraryDir
        )
        val loader32 = nativeLib(ctx, "libproot-loader32.so")
        if (loader32.exists()) m["PROOT_LOADER_32"] = loader32.absolutePath
        return m
    }

    /** Runs [argv] inside proot. Paths under our own usr/ and home/ are rewritten to their guest names. */
    fun wrap(ctx: Context, argv: List<String>): List<String> {
        val host = root(ctx).absolutePath
        // Termux's apt keeps its downloads in the app's cache folder.
        File(ctx.cacheDir, "apt/archives/partial").mkdirs()
        // The whole /data/data/com.termux folder must be ours, not just files/: with the original
        // Termux installed it is another app's private folder, and dpkg fails with "Permission denied".
        val guestData = GUEST.removeSuffix("/files")
        val fakeData = File(ctx.filesDir, "guest-data")
        File(fakeData, "files").mkdirs()
        File(fakeData, "cache").mkdirs()
        val cmd = mutableListOf(
            nativeLib(ctx, "libproot.so").absolutePath,
            "-b", "${fakeData.absolutePath}:$guestData",
            "-b", "$host:$GUEST",
            "-b", "${ctx.cacheDir.absolutePath}:$guestData/cache",
            // Real device nodes, not proot's own emulated ones: USB-adapter and Wi-Fi tools
            // (airmon-ng, wifite, nmcli, rfkill...) open /dev/bus/usb and /dev/rfkill directly.
            "-b", "/dev",
            "-b", "/sys",
            "-b", "/proc",
            "-w", "$GUEST/home",
            "$GUEST/usr/bin/env",
            "-u", "LD_LIBRARY_PATH"
        )
        // Set inside proot only: the Android linker must not try to preload it into proot itself.
        if (File(prefix(ctx), "lib/libtermux-exec.so").exists()) cmd.add("LD_PRELOAD=$GUEST/usr/lib/libtermux-exec.so")
        argv.forEach { cmd.add(if (it.startsWith("$host/")) GUEST + it.removePrefix(host) else it) }
        return cmd
    }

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
        val installed = hasBootstrap(ctx)
        val r = if (installed) GUEST else root(ctx).absolutePath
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
        m["TERMUX_APP__PACKAGE_NAME"] = ctx.packageName
        m["TERMUX_APP__DATA_DIR"] = r.removeSuffix("/files")
        if (installed) {
            m["PROOT_LOADER"] = nativeLib(ctx, "libproot-loader.so").absolutePath
            val loader32 = nativeLib(ctx, "libproot-loader32.so")
            if (loader32.exists()) m["PROOT_LOADER_32"] = loader32.absolutePath
            m["PROOT_TMP_DIR"] = ctx.cacheDir.absolutePath
            m["LD_LIBRARY_PATH"] = prootLibDir(ctx) + ":" + ctx.applicationInfo.nativeLibraryDir
        }
        for (k in listOf(
            "ANDROID_ROOT", "ANDROID_DATA", "ANDROID_I18N_ROOT", "ANDROID_ART_ROOT", "ANDROID_RUNTIME_ROOT",
            "ANDROID_TZDATA_ROOT", "BOOTCLASSPATH", "EXTERNAL_STORAGE", "ANDROID_STORAGE", "DEX2OATBOOTCLASSPATH"
        )) System.getenv(k)?.let { m[k] = it }
        if (!installed) m["PATH"] = "$r/home/.txx/bin:$prefix/bin:/system/bin:/system/xbin"
        return m.map { "${it.key}=${it.value}" }.toTypedArray()
    }

    /** Returns (program, argv) for a login shell. Falls back to Android's sh when no bootstrap is installed. */
    fun shell(ctx: Context): Pair<String, Array<String>> {
        val prefix = prefix(ctx)
        val login = File(prefix, "bin/login")
        val bash = File(prefix, "bin/bash")
        fun inside(vararg argv: String): Pair<String, Array<String>> {
            val cmd = wrap(ctx, argv.toList())
            return cmd.first() to cmd.toTypedArray()
        }
        return when {
            hasBootstrap(ctx) && login.exists() -> inside(login.absolutePath)
            hasBootstrap(ctx) && bash.exists() -> inside(bash.absolutePath, "-l")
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

    /** The attached USB devices, written where the termux-usb helper reads them. */
    fun writeUsbList(ctx: Context) {
        try {
            val um = ctx.getSystemService(Context.USB_SERVICE) as android.hardware.usb.UsbManager
            val list = org.json.JSONArray()
            um.deviceList.keys.sorted().forEach { list.put(it) }
            File(home(ctx), ".txx").mkdirs()
            File(home(ctx), ".txx/usb.json").writeText(list.toString(2).replace("\\/", "/") + "\n")
        } catch (_: Exception) {}
    }

    /**
     * The packaged termux-usb talks to the Termux:API app, which refuses other app ids with a
     * permission error. This one comes first on PATH and asks TERMUX X itself. Listing only.
     */
    private fun installUsbHelper(dir: File, sh: String) {
        val f = File(dir, "termux-usb")
        f.writeText(
            "#!$sh\n" +
            "if [ \"\$1\" != \"-l\" ]; then\n" +
            "  echo 'TERMUX X supports only: termux-usb -l (list devices). Opening a device needs root and a driver.' >&2\n" +
            "  exit 1\n" +
            "fi\n" +
            "rm -f \"\$HOME/.txx/usb.json\"\n" +
            "printf '\\033]777;txx;usb\\007' > /dev/tty\n" +
            "for i in 1 2 3 4 5 6 7 8 9 10; do\n" +
            "  [ -s \"\$HOME/.txx/usb.json\" ] && exec cat \"\$HOME/.txx/usb.json\"\n" +
            "  sleep 0.3\n" +
            "done\n" +
            "echo 'No answer from TERMUX X. Run this in a TERMUX X terminal tab.' >&2\n" +
            "exit 1\n"
        )
        f.setExecutable(true, true)
    }

    fun installHelpers(ctx: Context) {
        try {
            val dir = File(home(ctx), ".txx/bin").also { it.mkdirs() }
            val sh = if (hasBootstrap(ctx)) "$GUEST/usr/bin/sh" else "/system/bin/sh"
            installUsbHelper(dir, sh)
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
            val bash = if (hasBootstrap(ctx)) "$GUEST/usr/bin/bash" else "/system/bin/sh"
            val r = File(dir, "txx-run-tool")
            r.writeText(ToolStore.runScript(bash))
            android.system.Os.chmod(r.absolutePath, 493)
        } catch (_: Exception) {}
    }

    /** Keywords `dl` and `downloads` jump straight to /sdcard/Download. Managed block, the rest of ~/.bashrc is untouched. */
    fun installBashrc(ctx: Context) {
        if (!hasBootstrap(ctx)) return
        try {
            val f = File(home(ctx), ".bashrc")
            val start = "# >>> termux-x >>>"
            val end = "# <<< termux-x <<<"
            val block = start + "\nalias dl='cd /sdcard/Download'\nalias downloads='cd /sdcard/Download'\n" + end + "\n"
            val cur = if (f.exists()) f.readText() else ""
            val i = cur.indexOf(start)
            val j = cur.indexOf(end)
            val next = if (i >= 0 && j > i) cur.substring(0, i) + block + cur.substring(j + end.length).trimStart('\n')
            else cur + (if (cur.isNotEmpty() && !cur.endsWith("\n")) "\n" else "") + block
            if (next != cur) f.writeText(next)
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
}

/** Whether the app has been granted access to a specific attached USB device. */
object UsbAccess {
    private var manager: android.hardware.usb.UsbManager? = null

    fun init(ctx: Context) {
        manager = ctx.getSystemService(Context.USB_SERVICE) as android.hardware.usb.UsbManager
    }

    /** True once the user has approved the permission dialog for [deviceName] (e.g. "/dev/bus/usb/001/002"). */
    fun granted(ctx: Context, deviceName: String): Boolean {
        val um = manager ?: return false
        val dev = um.deviceList.values.firstOrNull { it.deviceName == deviceName } ?: return false
        return um.hasPermission(dev)
    }
}
