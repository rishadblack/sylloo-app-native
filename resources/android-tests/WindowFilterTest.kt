package com.rishadblack.plugins.sylloo_app_native

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cloud window's filter against the shared cases (`tests/Fixtures/window-cases.json`, copied here by the build
 * hook): the same file the PHP rules (WindowRules::mayShow, WindowSession::decide) are tested with.
 */
class WindowFilterTest {

    private fun cases(): JSONArray {
        val text = javaClass.classLoader!!.getResource("window-cases.json")!!.readText()
        return JSONObject(text).getJSONArray("cases")
    }

    private fun list(array: JSONArray): List<String> = (0 until array.length()).map { array.getString(it) }

    @Test
    fun aDownloadSendsTheCookiesOnlyToThePagesOwnOrigin() {
        val page = "https://demo.sylloo.app/member/files/7"
        assertTrue(WindowFilter.cookieFor(page, "https://demo.sylloo.app/member/files/7/raw"))
        assertTrue(WindowFilter.cookieFor(page, "https://DEMO.sylloo.app:443/x"))
        assertFalse(WindowFilter.cookieFor(page, "https://files.example-storage.com/b/7?sig=x"))
        assertFalse(WindowFilter.cookieFor(page, "http://demo.sylloo.app/member/files/7"))
        assertFalse(WindowFilter.cookieFor(page, "https://demo.sylloo.app:8443/x"))
        assertFalse(WindowFilter.cookieFor(page, "https://demo.sylloo.app.evil.test/x"))

        assertEquals("https://demo.sylloo.app/member/raw/7", WindowFilter.redirectTarget(page, "/member/raw/7"))
        assertEquals("https://s3.example.com/b?x=1", WindowFilter.redirectTarget(page, "https://s3.example.com/b?x=1"))
        assertNull(WindowFilter.redirectTarget(page, "http://s3.example.com/b"))
        assertNull(WindowFilter.redirectTarget(page, "file:///etc/hosts"))
        assertNull(WindowFilter.redirectTarget(page, "https://user:pw@s3.example.com/b"))
    }

    @Test
    fun aLostRendererIsReplacedAtMostThreeTimesAMinute() {
        assertTrue(WindowFilter.mayRecover(emptyList(), 100_000L))
        assertTrue(WindowFilter.mayRecover(listOf(10_000L, 50_000L, 90_000L), 100_000L))
        assertFalse(WindowFilter.mayRecover(listOf(50_000L, 60_000L, 90_000L), 100_000L))
    }

    @Test
    fun looseCharactersAreEscapedOnlyAfterTheHost() {
        assertEquals("https://a.test/x?q=%7Ca%7D", WindowFilter.escapeLoose("https://a.test/x?q=|a}"))
        assertEquals("https://evil.test|a.test/x", WindowFilter.escapeLoose("https://evil.test|a.test/x"))
        // A backslash is never escaped: a browser reads it as "/", which would move the host.
        assertEquals("https://evil.test\\@a.test/x", WindowFilter.escapeLoose("https://evil.test\\@a.test/x"))
        assertFalse(WindowFilter.mayShow("https://evil.test\\@demo.sylloo.app/member", listOf("demo.sylloo.app"), listOf("/member"), false))
    }

    @Test
    fun agreesWithThePhpRulesOnEveryCase() {
        val all = cases()
        assertTrue(all.length() > 10)

        for (i in 0 until all.length()) {
            val case = all.getJSONObject(i)
            val name = case.getString("name")
            val url = case.getString("url")
            val hosts = list(case.getJSONArray("hosts"))
            val paths = list(case.getJSONArray("paths"))
            val allowHttp = case.getBoolean("allow_http")
            val officePort = case.optInt("office_port", 0)

            assertEquals(name, case.getBoolean("show"), WindowFilter.mayShow(url, hosts, paths, allowHttp, officePort))
            assertEquals(name, case.getString("decide").uppercase(), WindowFilter.decide(url, hosts, paths, allowHttp, false, officePort).name)
            assertEquals("$name (redirect)", case.getString("decide_redirect").uppercase(), WindowFilter.decide(url, hosts, paths, allowHttp, true, officePort).name)
        }
    }

    @Test
    fun countsTheAnswerToThePagesSignOutAsTheSignOut() {
        val hosts = listOf("new.practice.sylloo.app", "new.sylloo.app")
        val paths = listOf("/member")
        val toSignIn = WindowFilter.decide("https://new.practice.sylloo.app/member/login", hosts, paths, false, true)
        val elsewhere = WindowFilter.decide("https://login.example.com/member/login", hosts, paths, false, true)

        assertEquals(WindowDecision.ENDED, toSignIn)
        assertEquals(WindowDecision.LEAVE, elsewhere)

        // Right after the Sign out was sent, its answer (the sign-in page, or another address) is the sign-out.
        assertEquals(WindowDecision.SIGN_OUT, WindowFilter.afterSignOut(toSignIn, 300L))
        assertEquals(WindowDecision.SIGN_OUT, WindowFilter.afterSignOut(elsewhere, 300L))
        assertEquals(WindowDecision.SHOW, WindowFilter.afterSignOut(WindowDecision.SHOW, 300L))
        assertEquals(WindowDecision.BLOCK, WindowFilter.afterSignOut(WindowDecision.BLOCK, 300L))

        // No Sign out sent, or too long ago: unchanged.
        assertEquals(WindowDecision.ENDED, WindowFilter.afterSignOut(toSignIn, null))
        assertEquals(WindowDecision.ENDED, WindowFilter.afterSignOut(toSignIn, WindowFilter.SIGN_OUT_ANSWER_MS + 1))
        assertEquals(WindowDecision.LEAVE, WindowFilter.afterSignOut(elsewhere, -5L))
    }

    @Test
    fun limitsPageScriptsToTheBusinessOrigins() {
        assertEquals(setOf("https://demo.sylloo.app"), WindowFilter.origins(listOf("DEMO.sylloo.app", ""), false))
        assertEquals(setOf("https://demo.sylloo.app", "http://demo.sylloo.app"), WindowFilter.origins(listOf("demo.sylloo.app"), true))
    }

    @Test
    fun opensThePhonesOwnAppOnlyForCallsMailMessagesMapsAndWhatsApp() {
        for (url in listOf("tel:+8801711000000", "mailto:hr@example.com", "sms:+8801711000000", "geo:23.8,90.4", "https://wa.me/8801711000000", "https://api.whatsapp.com/send?phone=880")) {
            assertTrue(url, WindowFilter.opensPhoneApp(url))
        }
        for (url in listOf("http://wa.me/880", "https://example.com/wa.me", "https://wa.me.example.com/x", "intent://scan#Intent;end", "javascript:alert(1)", "file:///sdcard/x", "", null)) {
            assertEquals(url ?: "null", false, WindowFilter.opensPhoneApp(url))
        }
    }
}
