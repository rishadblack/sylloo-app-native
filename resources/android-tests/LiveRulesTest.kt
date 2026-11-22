package com.rishadblack.plugins.sylloo_app_native

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test

class LiveRulesTest {
    @Test
    fun theSocketClosesAMinuteAfterTheAppLeavesTheScreen() {
        assertEquals(60_000L, LiveRules.BACKGROUND_CLOSE_MS)
        assertTrue(LiveRules.BACKGROUND_CLOSE_MS > LiveRules.PING_EVERY_MS)
    }
    @Test
    fun buildsThePusherAddress() {
        assertEquals(
            "wss://ws.sylloo.app:443/app/abc?protocol=7&client=sylloo-app-native&version=1.0&flash=false",
            LiveRules.url("https", "ws.sylloo.app", 443, "abc")
        )
        assertEquals("ws://localtest.me:8080/app/k1?protocol=7&client=sylloo-app-native&version=1.0&flash=false", LiveRules.url("http", "localtest.me", 8080, "k1"))
        assertTrue(LiveRules.url(null, "ws.sylloo.app", null, "abc")!!.startsWith("wss://ws.sylloo.app:443/"))
    }

    @Test
    fun refusesOddAddresses() {
        assertNull(LiveRules.url("ftp", "ws.sylloo.app", 443, "abc"))
        assertNull(LiveRules.url("https", "ws.sylloo.app/evil", 443, "abc"))
        assertNull(LiveRules.url("https", "ws.sylloo.app", 70000, "abc"))
        assertNull(LiveRules.url("https", "ws.sylloo.app", 443, "a b"))
        assertNull(LiveRules.url("https", null, 443, "abc"))
    }

    @Test
    fun sendsTheBusinessAddressAsOrigin() {
        assertEquals("https://shop.sylloo.app", LiveRules.origin("https://Shop.sylloo.app"))
        assertEquals("http://new.localtest.me:8088", LiveRules.origin(" http://new.localtest.me:8088 "))
        assertNull(LiveRules.origin("https://shop.sylloo.app/path"))
        assertNull(LiveRules.origin("javascript:alert(1)"))
        assertNull(LiveRules.origin("https://a b"))
        assertNull(LiveRules.origin(null))
    }

    @Test
    fun allowsOnlyPrivateChannels() {
        assertTrue(LiveRules.channelAllowed("private-pos.terminal.01JABC"))
        assertFalse(LiveRules.channelAllowed("pos.terminal.1"))
        assertFalse(LiveRules.channelAllowed("private-a b"))
        assertFalse(LiveRules.channelAllowed(null))
    }

    @Test
    fun pausesLongerEachTryUpToAMinute() {
        assertEquals(2_000L, LiveRules.pauseMs(0))
        assertEquals(4_000L, LiveRules.pauseMs(1))
        assertEquals(32_000L, LiveRules.pauseMs(4))
        assertEquals(60_000L, LiveRules.pauseMs(5))
        assertEquals(60_000L, LiveRules.pauseMs(99))
    }

    @Test
    fun readsFrames() {
        val established = LiveRules.read("{\"event\":\"pusher:connection_established\",\"data\":\"{\\\"socket_id\\\":\\\"123.456\\\",\\\"activity_timeout\\\":30}\"}")!!
        assertEquals("123.456", LiveRules.socketId(established))
        assertFalse(LiveRules.isAppEvent(established))

        val command = LiveRules.read("{\"event\":\".update_event\",\"channel\":\"private-pos.terminal.7\",\"data\":\"{\\\"action\\\":\\\"lock\\\"}\"}")!!
        assertTrue(LiveRules.isAppEvent(command))
        assertEquals("lock", JSONObject(command.data).getString("action"))

        val objectData = LiveRules.read("{\"event\":\"x\",\"channel\":\"private-a\",\"data\":{\"a\":1}}")!!
        assertEquals(1, JSONObject(objectData.data).getInt("a"))

        assertNull(LiveRules.read("not json"))
        assertNull(LiveRules.read("{\"data\":1}"))
    }

    @Test
    fun writesFrames() {
        val frame = JSONObject(LiveRules.subscribe("private-pos.terminal.7", "key:sig"))
        assertEquals("pusher:subscribe", frame.getString("event"))
        assertEquals("key:sig", frame.getJSONObject("data").getString("auth"))
        assertFalse(frame.getJSONObject("data").has("channel_data"))
        assertEquals("pusher:pong", JSONObject(LiveRules.pong()).getString("event"))
    }
}
