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
        assertTrue("setup failed: ${Bootstrap.error} ${Bootstrap.status}", ok)

        // The same login shell the terminal tab starts.
        val (program, argv) = Env.shell(ctx)
        val pb = ProcessBuilder(listOf(program) + argv.drop(1))
        Env.apply(pb, ctx)
        pb.redirectErrorStream(true)
        val p = pb.start()
        p.outputStream.use {
            val d = '$'
            it.write("pkg update -y && pkg install -y sl && test -x ${d}PREFIX/bin/sl && git --version && echo TXX-${d}((40+2))\nexit\n".toByteArray())
        }
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out.takeLast(3000).lines().forEach { Log.i("TXXTEST", it) }
        assertTrue(out.takeLast(1500), out.contains("TXX-42"))
    }
}
