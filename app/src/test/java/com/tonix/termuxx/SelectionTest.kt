package com.tonix.termuxx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionTest {
    @Test fun wordUnderFinger() {
        val e = Emulator(3, 20)
        e.feed("hello world foo")
        val w = wordAt(e, 0 to 7)
        assertEquals((0 to 6) to (0 to 10), w)
        assertEquals("world", selectionText(e, w!!.first, w.second))
    }

    @Test fun blankHasNoWord() {
        val e = Emulator(3, 20)
        e.feed("ab")
        assertNull(wordAt(e, 0 to 10))
    }

    @Test fun multiLineSelectionAndReverseDrag() {
        val e = Emulator(3, 20)
        e.feed("one\r\ntwo\r\nthree")
        assertEquals("one\ntwo\nthree", selectionText(e, 0 to 0, 2 to 4))
        assertEquals("one\ntwo\nthree", selectionText(e, 2 to 4, 0 to 0))
    }
}
