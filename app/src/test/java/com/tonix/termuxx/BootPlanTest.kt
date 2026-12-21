package com.tonix.termuxx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BootPlanTest {
    private val info = SysInfo("Test Phone", "android 14", "arm64-v8a", 8, 6000, 3000, 80, 30f)

    @Test fun wholeCyclesAndOrderedLines() {
        for (d in listOf(5f, 10f, 14f, 30f, 120f)) for (loop in listOf(false, true)) {
            val p = BootPlan(d, loop, info)
            assertTrue("cycles for $d/$loop", p.cycles >= 2)
            assertTrue(p.lines.isNotEmpty())
            for (i in 1 until p.lines.size) assertTrue(p.lines[i].t >= p.lines[i - 1].t)
            assertTrue(p.lines.last().t <= p.logEnd + 0.001f)
            assertTrue(p.brandEnd > p.logEnd && p.total > p.brandEnd)
            if (!loop) assertEquals(d, p.total, 0.01f)
        }
    }

    @Test fun countAtIsMonotonic() {
        val p = BootPlan(10f, false, info)
        assertEquals(0, p.countAt(0f))
        assertEquals(p.lines.size, p.countAt(1e9f))
        var prev = 0
        var t = 0f
        while (t < p.logEnd) { val c = p.countAt(t); assertTrue(c >= prev); prev = c; t += 0.05f }
    }

    @Test fun glitchOnlyInBrandWindow() {
        val p = BootPlan(10f, false, info)
        var t = 0f
        while (t < p.logEnd - 0.01f) { assertEquals(0f, p.glitchAt(t), 0f); t += 0.05f }
        assertTrue(p.glitchAt(p.logEnd + 0.05f) > 0f)
    }
}
