package com.rishadblack.plugins.sylloo_app_native

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareRulesTest {
    private val roots = listOf("/data/user/0/pos.sylloo.app", "/storage/emulated/0/Android/data/pos.sylloo.app", null)

    @Test
    fun allowsFilesInsideTheAppsFoldersAndDocuments() {
        assertTrue(ShareRules.allowed("/data/user/0/pos.sylloo.app/app_storage/persisted_data/storage/app/z-report.pdf", roots))
        assertTrue(ShareRules.allowed("/storage/emulated/0/Android/data/pos.sylloo.app/files/sale.csv", roots))
        assertTrue(ShareRules.allowed("/storage/emulated/0/Documents/Sylloo/stock.json", roots))
        assertTrue(ShareRules.allowed("/storage/emulated/0/Documents/./stock.json", roots))
        assertTrue(ShareRules.allowed("/storage/emulated/0/Documents/stock.json", emptyList()))
    }

    @Test
    fun refusesEverythingElse() {
        assertFalse(ShareRules.allowed("/data/user/0/pos.sylloo.app/../other.app/secret.db", roots))
        assertFalse(ShareRules.allowed("/storage/emulated/0/Documents/../DCIM/a.jpg", roots))
        assertFalse(ShareRules.allowed("/data/user/0/other.app/files/a.pdf", roots))
        assertFalse(ShareRules.allowed("/data/user/0/pos.sylloo.app.evil/a.pdf", roots))
        assertFalse(ShareRules.allowed("/storage/emulated/0/Download/a.pdf", roots))
        assertFalse(ShareRules.allowed("/storage/emulated/0/Documents", roots))
        assertFalse(ShareRules.allowed("/data/user/0/pos.sylloo.app", roots))
        assertFalse(ShareRules.allowed("relative/a.pdf", roots))
        assertFalse(ShareRules.allowed("/storage/emulated/0/Documents/a\u0000.pdf", roots))
        assertFalse(ShareRules.allowed("", roots))
        assertFalse(ShareRules.allowed(null, roots))
    }

    @Test
    fun normalisesPaths() {
        assertEquals("/a/b/c.txt", ShareRules.normal("//a/./b//c.txt"))
        assertNull(ShareRules.normal("/a/../b"))
        assertNull(ShareRules.normal("/"))
    }

    @Test
    fun picksTheFileType() {
        assertEquals("application/pdf", ShareRules.mimeType("/x/z-report.PDF", null))
        assertEquals("application/json", ShareRules.mimeType("/x/stock.json", ""))
        assertEquals("text/csv", ShareRules.mimeType("/x/a.csv", "not a type"))
        assertEquals("image/png", ShareRules.mimeType("/x/a.bin", "Image/PNG"))
        assertEquals("application/octet-stream", ShareRules.mimeType("/x/noext", null))
    }

    @Test
    fun makesSafeNamesAndTitles() {
        assertEquals("z-report_2026.pdf", ShareRules.safeName("z-report 2026.pdf"))
        assertEquals("passwd", ShareRules.safeName("../../etc/passwd"))
        assertEquals("env", ShareRules.safeName(".env"))
        assertEquals("file", ShareRules.safeName(null))
        assertEquals("file", ShareRules.safeName("..."))
        assertEquals("____.txt", ShareRules.safeName("রসিদ.txt"))
        assertEquals(100, ShareRules.safeName("a".repeat(300)).length)
        assertEquals("Send the report", ShareRules.title("  Send the report "))
        assertNull(ShareRules.title("   "))
        assertNull(ShareRules.title(null))
    }
}
