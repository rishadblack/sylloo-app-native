package com.rishadblack.plugins.sylloo_app_native

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayRulesTest {
    private val phone = DisplayRules.Screen(0, "Built-in screen", 1080, 2340, builtIn = true)
    private val customer = DisplayRules.Screen(2, "HDMI", 1920, 1080, builtIn = false)
    private val wireless = DisplayRules.Screen(5, "Living room TV", 1280, 720, builtIn = false)

    @Test
    fun picksTheFirstScreenThatIsNotThePhonesOwn() {
        assertEquals(customer, DisplayRules.pick(listOf(phone, customer, wireless)))
        assertEquals(wireless, DisplayRules.pick(listOf(phone, wireless)))
    }

    @Test
    fun hasNoScreenWithoutASecondOne() {
        assertNull(DisplayRules.pick(listOf(phone)))
        assertNull(DisplayRules.pick(emptyList()))
    }

    @Test
    fun checksThePage() {
        assertEquals("ok", DisplayRules.check("<p>Total 120</p>"))
        assertEquals("failed", DisplayRules.check(""))
        assertEquals("failed", DisplayRules.check("   "))
        assertEquals("failed", DisplayRules.check(null))
        assertEquals("too_big", DisplayRules.check("x".repeat(DisplayRules.MAX_BYTES + 1)))
        // Bangla letters are three bytes each: counted in bytes, as the PHP twin counts.
        assertEquals("too_big", DisplayRules.check("ক".repeat(DisplayRules.MAX_BYTES / 3 + 1)))
    }

    @Test
    fun loadsOnlyThePageItself() {
        assertFalse(DisplayRules.blocks("data"))
        assertTrue(DisplayRules.blocks("https"))
        assertTrue(DisplayRules.blocks("file"))
        assertTrue(DisplayRules.blocks("content"))
        assertTrue(DisplayRules.blocks(null))
    }
}
