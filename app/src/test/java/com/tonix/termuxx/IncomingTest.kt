package com.tonix.termuxx

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class IncomingTest {
    @Test fun namesCannotEscapeInbox() {
        assertEquals("passwd", Incoming.safeName("../../etc/passwd"))
        assertEquals("bashrc", Incoming.safeName(".bashrc"))
        assertEquals("rf", Incoming.safeName("-rf"))
        assertEquals("shared-file", Incoming.safeName(".."))
        assertEquals("ab.txt", Incoming.safeName("a\nb.txt"))
    }

    @Test fun existingFilesAreKept() {
        val d = Files.createTempDirectory("inbox").toFile()
        assertEquals("a.txt", Incoming.uniqueFile(d, "a.txt").name)
        assertEquals("a-1.txt", Incoming.uniqueFile(d, "a.txt").name)
        d.deleteRecursively()
    }
}
