package com.tonix.termuxx

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * An Ubuntu userland in its own terminal tab. It is started by proot directly, not from inside the
 * Termux shell, because a proot cannot be stacked on the one that already runs that shell.
 */
object Ubuntu {
    private const val BASE = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/"

    fun rootfs(ctx: Context) = File(ctx.filesDir, "distros/ubuntu")
    fun ready(ctx: Context) = File(rootfs(ctx), ".txx_ok").exists()

    private fun arch() = when (Build.SUPPORTED_ABIS.firstOrNull()) {
        "arm64-v8a" -> "arm64"
        "armeabi-v7a" -> "armhf"
        "x86_64" -> "amd64"
        else -> null
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 30000
        c.readTimeout = 60000
        check(c.responseCode == 200) { "HTTP ${c.responseCode} for $url" }
        return c
    }

    /** Downloads, verifies and unpacks Ubuntu. Call off the main thread. Returns null or an error. */
    @Synchronized
    fun install(ctx: Context, log: (String) -> Unit): String? {
        if (ready(ctx)) return null
        val dir = File(ctx.filesDir, "distros").also { it.mkdirs() }
        val tarball = File(ctx.cacheDir, "ubuntu-base.tar.gz")
        val tmp = File(dir, "ubuntu.part")
        return try {
            val arch = arch() ?: return "this processor is not supported"
            log("Looking up the latest Ubuntu 24.04 image...")
            val sums = open(BASE + "SHA256SUMS").inputStream.bufferedReader().readText()
            val pattern = Regex("""^([0-9a-f]{64}) [ *](ubuntu-base-24\.04(\.\d+)?-base-$arch\.tar\.gz)$""", RegexOption.MULTILINE)
            val pick = pattern.findAll(sums).lastOrNull() ?: return "no image found for $arch"
            val (sha, name) = pick.destructured

            log("Downloading $name (about 30 MB)...")
            val digest = MessageDigest.getInstance("SHA-256")
            open(BASE + name).inputStream.use { src ->
                tarball.outputStream().use { out ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            if (digest.digest().joinToString("") { "%02x".format(it) } != sha) return "download is damaged (checksum mismatch)"

            log("Unpacking...")
            remove(tmp)
            tmp.mkdirs()
            val pb = ProcessBuilder(Env.proot(ctx), "--link2symlink", "-0", "/system/bin/tar", "-xzf", tarball.absolutePath, "-C", tmp.absolutePath)
            pb.environment().putAll(Env.prootEnv(ctx))
            pb.redirectErrorStream(true)
            val p = pb.start()
            val output = p.inputStream.bufferedReader().readText()
            val code = p.waitFor()
            if (!File(tmp, "usr/bin/bash").exists()) return "unpack failed ($code): ${output.takeLast(300)}"

            configure(ctx, tmp)
            remove(rootfs(ctx))
            check(tmp.renameTo(rootfs(ctx))) { "could not move the files into place" }
            File(rootfs(ctx), ".txx_ok").writeText(name)
            null
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        } finally {
            tarball.delete()
        }
    }

    /** Deletes a tree without ever following a symlink out of it. */
    private fun remove(f: File) {
        val link = try { android.system.OsConstants.S_ISLNK(android.system.Os.lstat(f.absolutePath).st_mode) } catch (_: Exception) { return }
        if (!link && f.isDirectory) f.listFiles()?.forEach { remove(it) }
        f.delete()
    }

    private fun configure(ctx: Context, root: File) {
        val etc = File(root, "etc")
        // The image ships without a resolver; use the phone's, with public ones as a fallback.
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val dns = cm.getLinkProperties(cm.activeNetwork)?.dnsServers?.mapNotNull { it.hostAddress?.takeIf { a -> '%' !in a } } ?: emptyList()
        File(etc, "resolv.conf").apply { delete() }.writeText((dns + "8.8.8.8" + "1.1.1.1").distinct().joinToString("") { "nameserver $it\n" })
        File(etc, "hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        // apt's unprivileged download user cannot work without real root.
        File(etc, "apt/apt.conf.d").mkdirs()
        File(etc, "apt/apt.conf.d/99termuxx").writeText("APT::Sandbox::User \"root\";\n")
    }

    fun prootEnvArray(ctx: Context): Array<String> = Env.prootEnv(ctx).map { "${it.key}=${it.value}" }.toTypedArray()

    fun command(ctx: Context): List<String> {
        val root = rootfs(ctx)
        val cmd = mutableListOf(
            Env.proot(ctx), "--link2symlink", "-0", "-r", root.absolutePath,
            "-b", "/dev", "-b", "/proc", "-b", "/sys",
            "-b", "${File(root, "tmp").absolutePath}:/dev/shm"
        )
        if (File("/sdcard").canRead()) cmd.addAll(listOf("-b", "/sdcard"))
        cmd.addAll(listOf(
            "-w", "/root", "/usr/bin/env", "-i", "HOME=/root", "USER=root", "TERM=xterm-256color", "LANG=C.UTF-8", "TMPDIR=/tmp",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin", "/bin/bash", "-l"
        ))
        return cmd
    }
}
