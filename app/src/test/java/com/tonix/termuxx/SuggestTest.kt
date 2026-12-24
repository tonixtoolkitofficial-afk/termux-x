package com.tonix.termuxx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SuggestTest {
    init { Suggest.commands = listOf("git", "gdb", "ls", "python", "pkg", "wget", "curl", "nmap", "nano", "cd") }

    private fun labels(text: String, hist: List<String> = emptyList(), cwd: File? = null, home: File? = null) =
        Suggest.suggest(text, hist, cwd, home).map { it.label }

    @Test fun partialDownloadGivesWordAndCommands() {
        val l = labels("downl")
        assertTrue(l.contains("download"))
        assertTrue(l.contains("wget"))
    }

    @Test fun typoIsCorrected() {
        assertTrue(labels("gti").contains("git"))
        assertTrue(labels("pyhton").contains("python"))
    }

    @Test fun subcommandsAndFlags() {
        assertTrue(labels("git ch").contains("checkout"))
        assertTrue(labels("pkg ins").contains("install"))
        assertTrue(labels("nmap -s").contains("-sV"))
    }

    @Test fun emptyShowsRecentHistory() {
        assertEquals(listOf("ls -la", "git status"), labels("", listOf("git status", "ls -la")))
    }

    @Test fun pathCompletionUsesRealFiles() {
        val tmp = java.nio.file.Files.createTempDirectory("sg").toFile()
        File(tmp, "downloads").mkdirs()
        File(tmp, "notes.txt").writeText("x")
        assertTrue(labels("cd ~/dow", home = tmp, cwd = tmp).contains("~/downloads/"))
        assertTrue(labels("cat no", cwd = tmp).contains("notes.txt"))
        tmp.deleteRecursively()
    }

    @Test fun applyReplacesLastWordOnly() {
        assertEquals("git checkout ", Suggest.apply("git ch", Sug("checkout", "checkout", false, 'o')))
        assertEquals("download ", Suggest.apply("downl", Sug("download", "download", false, 'w')))
        assertEquals("cd ~/downloads/", Suggest.apply("cd ~/dow", Sug("~/downloads/", "~/downloads/", false, 'p')))
        assertEquals("ls -la", Suggest.apply("l", Sug("ls -la", "ls -la", true, 'h')))
    }

    @Test fun downloadsKeywordJumpsToSdcardDownload() {
        for (q in listOf("dl", "downl", "downloads", "cd dow", "cd Down")) {
            assertTrue("jump for '$q'", labels(q).contains("cd /sdcard/Download"))
        }
        assertEquals("cd /sdcard/Download", Suggest.apply("dl", Sug("cd /sdcard/Download", "cd /sdcard/Download", true, 'j')))
    }
}
