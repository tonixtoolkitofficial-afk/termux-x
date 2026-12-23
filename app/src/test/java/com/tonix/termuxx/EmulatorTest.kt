package com.tonix.termuxx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmulatorTest {
    @Test fun printsAndWraps() {
        val e = Emulator(3, 5)
        e.feed("hello world")
        assertEquals("hello", e.screen[0].text())
        assertEquals(" worl", e.screen[1].text())
        assertEquals("d", e.screen[2].text())
    }

    @Test fun crlfAndScrollback() {
        val e = Emulator(2, 10)
        e.feed("a\r\nb\r\nc")
        assertEquals(1, e.scrollback.size)
        assertEquals("a", e.scrollback.first().text())
        assertEquals("b", e.screen[0].text())
        assertEquals("c", e.screen[1].text())
    }

    @Test fun cursorMoveAndErase() {
        val e = Emulator(3, 10)
        e.feed("abcdef\u001b[1;3H\u001b[K")
        assertEquals("ab", e.screen[0].text())
        e.feed("\u001b[2J")
        assertEquals("", e.screen[0].text())
    }

    @Test fun colorsAndSgr() {
        val e = Emulator(2, 10)
        e.feed("\u001b[31mR\u001b[0mN\u001b[38;2;1;2;3mT")
        assertEquals(Emulator.palette(1), e.screen[0].fg[0])
        assertEquals(0, e.screen[0].fg[1])
        assertEquals((0xFF shl 24) or (1 shl 16) or (2 shl 8) or 3, e.screen[0].fg[2])
    }

    @Test fun utf8() {
        val e = Emulator(2, 10)
        e.feed("é€")
        assertEquals("é€", e.screen[0].text())
    }

    @Test fun cursorPositionReport() {
        var out = ""
        val e = Emulator(5, 10) { out = it }
        e.feed("ab\u001b[6n")
        assertEquals("\u001b[1;3R", out)
    }

    @Test fun altScreenRestores() {
        val e = Emulator(3, 10)
        e.feed("main")
        e.feed("\u001b[?1049h")
        e.feed("alt")
        assertEquals("alt", e.screen[0].text())
        e.feed("\u001b[?1049l")
        assertEquals("main", e.screen[0].text())
    }

    @Test fun resizeKeepsContent() {
        val e = Emulator(4, 10)
        e.feed("one\r\ntwo\r\nthree")
        e.resize(3, 12)
        assertTrue(e.fullText().contains("three"))
        assertEquals(3, e.rows)
    }

    @Test fun zoomResizeNeverBreaksAndScrollbackKeepsItsOwnWidth() {
        val e = Emulator(10, 40)
        val r = java.util.Random(7)
        for (round in 0 until 200) {
            e.feed("line $round with some text to fill the row and wrap around the screen a bit\r\n")
            if (round % 3 == 0) e.resize(5 + r.nextInt(40), 10 + r.nextInt(120)) // pinch zoom in and out
            assertTrue(e.cx in 0 until e.cols)
            assertTrue(e.cy in 0 until e.rows)
            assertEquals(e.rows, e.screen.size)
            for (abs in 0 until e.totalLines()) {
                val l = e.lineAt(abs)
                val n = minOf(e.cols, l.cols) // the renderer must bound by the line's own width
                for (c in 0 until n) l.ch[c]
            }
        }
        // content typed after a resize still lands on screen
        e.feed("done")
        assertTrue(e.fullText().contains("done"))
    }
}
