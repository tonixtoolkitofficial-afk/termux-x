package com.tonix.termuxx

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Installs the real bootstrap on a device and checks that packages work under our own app id. */
@RunWith(AndroidJUnit4::class)
class PkgTest {
    @Test fun pkgWorks() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val latch = CountDownLatch(1)
        var ok = false
        Bootstrap.install(ctx, true) { ok = it; latch.countDown() }
        assertTrue("setup timed out: ${Bootstrap.status}", latch.await(20, TimeUnit.MINUTES))
        if (!ok) diagnose(ctx)
        assertTrue("setup failed: ${Bootstrap.error} ${Bootstrap.status}", ok)

        // The same login shell the terminal tab starts.
        val (program, argv) = Env.shell(ctx)
        val pb = ProcessBuilder(listOf(program) + argv.drop(1))
        Env.apply(pb, ctx)
        pb.redirectErrorStream(true)
        val p = pb.start()
        p.outputStream.use {
            val d = '$'
            it.write(
                ("pkg update -y && pkg upgrade -y && pkg install -y nmap python sl && " +
                    "nmap -sT -p 1-100 127.0.0.1 && python -c 'import sqlite3,ssl,ctypes;print(6*7)' && " +
                    "python -m venv ${d}HOME/v && ${d}HOME/v/bin/pip install --quiet six && " +
                    "git clone --depth 1 https://github.com/octocat/Hello-World ${d}HOME/hw && " +
                    "test -x ${d}PREFIX/bin/sl && echo TXX-${d}((40+2))\nexit\n").toByteArray()
            )
        }
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out.takeLast(3000).lines().forEach { Log.i("TXXTEST", it) }
        assertTrue(out.takeLast(1500), out.contains("TXX-42"))
        compat(ctx)
    }

    /** Runs the everyday-Termux checklist from the login shell and requires every line to pass. */
    private fun compat(ctx: android.content.Context) {
        val script = InstrumentationRegistry.getInstrumentation().context.assets.open("compat.sh").readBytes()
        java.io.File(Env.home(ctx), "compat.sh").writeBytes(script)
        val (program, argv) = Env.shell(ctx)
        val pb = ProcessBuilder(listOf(program) + argv.drop(1))
        Env.apply(pb, ctx)
        pb.redirectErrorStream(true)
        val p = pb.start()
        p.outputStream.use { it.write("bash ~/compat.sh\nexit\n".toByteArray()) }
        val lines = ArrayList<String>()
        // Stop at CHK-DONE: a daemon left running would otherwise keep the session open.
        val reader = p.inputStream.bufferedReader()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.startsWith("CHK")) { lines.add(line); Log.i("TXXCHK", line) }
            if (line == "CHK-DONE") break
        }
        p.destroy()
        assertTrue(lines.joinToString("\n"), lines.any { it == "CHK-DONE" } && lines.none { it.startsWith("CHK FAIL") })
    }

    /** Prints what proot and apt say, so a CI failure can be read from the log. */
    private fun diagnose(ctx: android.content.Context) {
        val d = '$'
        val script = "echo PATH=${d}PATH HOME=${d}HOME; apt-get update 2>&1 | tail -n 8; echo UPDATE=${d}{PIPESTATUS[0]}; " +
            "apt-get -y install nmap python 2>&1 | grep -E '^(E|W|dpkg)|rror|annot|enied|not found' | head -n 20; " +
            "echo INSTALL=${d}{PIPESTATUS[0]}"
        val pb = ProcessBuilder(Env.wrap(ctx, listOf(java.io.File(Env.prefix(ctx), "bin/bash").absolutePath, "-c", script)))
        Env.apply(pb, ctx, mapOf("DEBIAN_FRONTEND" to "noninteractive"))
        pb.redirectErrorStream(true)
        val p = pb.start()
        val out = p.inputStream.bufferedReader().readText() + "exit=" + p.waitFor()
        out.takeLast(3500).lines().forEach { Log.i("TXXTEST", it) }
    }

    /** Ubuntu in its own tab: download, unpack, then apt works as it would on a PC. */
    @Test fun ubuntuWorks() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val error = Ubuntu.install(ctx) { Log.i("TXXCHK", "CHK ubuntu: $it") }
        assertTrue("install: $error", error == null)
        val pb = ProcessBuilder(Ubuntu.command(ctx))
        pb.environment().clear()
        pb.environment().putAll(Env.prootEnv(ctx))
        pb.redirectErrorStream(true)
        val p = pb.start()
        p.outputStream.use {
            val d = '$'
            it.write(("export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get install -y python3 git && " +
                "python3 -c 'print(6*7)' && git --version && . /etc/os-release && echo ${d}ID-OK-${d}((40+2))\nexit\n").toByteArray())
        }
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out.takeLast(1500).lines().forEach { Log.i("TXXCHK", "CHK ubuntu> $it") }
        assertTrue(out.takeLast(1500), out.contains("ubuntu-OK-42"))
    }

    /** The helper's list file is valid JSON, also with nothing plugged in. */
    @Test fun usbListIsWritten() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        Env.writeUsbList(ctx)
        val text = java.io.File(Env.home(ctx), ".txx/usb.json").readText()
        org.json.JSONArray(text)
    }
}
