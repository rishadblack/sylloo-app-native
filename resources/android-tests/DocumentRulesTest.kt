package com.rishadblack.plugins.sylloo_app_native

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentRulesTest {
    @Test
    fun keepsOnlyRealLookingTypes() {
        assertEquals(listOf("application/json"), DocumentRules.mimeTypes(listOf("application/json")))
        assertEquals(listOf("application/json", "text/*"), DocumentRules.mimeTypes(listOf(" Application/JSON ", "text/*", "application/json", "nope", 7, null)))
        assertEquals(listOf("*/*"), DocumentRules.mimeTypes(emptyList()))
        assertEquals(listOf("*/*"), DocumentRules.mimeTypes(listOf("../../x", "")))
        assertEquals(DocumentRules.MAX_TYPES, DocumentRules.mimeTypes((1..30).map { "application/x$it" }).size)
    }

    @Test
    fun capsTheSize() {
        assertTrue(DocumentRules.fits(-1))
        assertTrue(DocumentRules.fits(5L * 1024 * 1024))
        assertFalse(DocumentRules.fits(5L * 1024 * 1024 + 1))
    }

    @Test
    fun namesTheCopy() {
        assertEquals("1700000000000-stock_list.json", DocumentRules.copyName("stock list.json", 1_700_000_000_000))
        assertEquals("1700000000000-passwd", DocumentRules.copyName("../etc/passwd", 1_700_000_000_000))
        assertEquals("1700000000000-file", DocumentRules.copyName(null, 1_700_000_000_000))
    }
}
