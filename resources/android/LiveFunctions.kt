package com.rishadblack.plugins.sylloo_app_native

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nativephp.mobile.bridge.BridgeFunction
import com.nativephp.mobile.bridge.BridgeResponse
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * The rules of the live socket (pure, JVM-tested): the Pusher protocol 7 address of the office's Reverb, which channel
 * names may be joined, the frames sent, how a frame read is understood, and the pause before the next try.
 */
object LiveRules {
    private val HOST = Regex("^[A-Za-z0-9.-]{1,253}$")
    private val KEY = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val CHANNEL = Regex("^private-[A-Za-z0-9_.=@,;-]{1,156}$")

    const val FIRST_PAUSE_MS = 2_000L
    const val LONGEST_PAUSE_MS = 60_000L
    const val PING_EVERY_MS = 30_000L

    /** `wss://host:443/app/<key>?protocol=7…`, or null when a part is not allowed. */
    fun url(scheme: String?, host: String?, port: Number?, key: String?): String? {
        val secure = when (scheme?.lowercase()) {
            "https", "wss", null, "" -> true
            "http", "ws" -> false
            else -> return null
        }
        if (host == null || !HOST.matches(host) || key == null || !KEY.matches(key)) return null
        val p = port?.toInt() ?: if (secure) 443 else 80
        if (p !in 1..65535) return null

        return (if (secure) "wss" else "ws") + "://$host:$p/app/$key?protocol=7&client=sylloo-app-native&version=1.0&flash=false"
    }

    fun channelAllowed(name: String?): Boolean = name != null && CHANNEL.matches(name)

    /** 2 s, 4 s, 8 s … at most a minute. */
    fun pauseMs(attempt: Int): Long {
        val shift = attempt.coerceIn(0, 10)
        return (FIRST_PAUSE_MS shl shift).coerceAtMost(LONGEST_PAUSE_MS)
    }

    fun subscribe(channel: String, auth: String, channelData: String? = null): String {
        val data = JSONObject().put("channel", channel).put("auth", auth)
        if (channelData != null) data.put("channel_data", channelData)
        return JSONObject().put("event", "pusher:subscribe").put("data", data).toString()
    }

    fun pong(): String = JSONObject().put("event", "pusher:pong").put("data", JSONObject()).toString()

    fun ping(): String = JSONObject().put("event", "pusher:ping").put("data", JSONObject()).toString()

    /** One frame read: its event, channel and data as JSON text (Pusher sends the data as a string of JSON). */
    data class Frame(val event: String, val channel: String?, val data: String)

    fun read(text: String): Frame? = try {
        val json = JSONObject(text)
        val event = json.optString("event", "")
        if (event.isEmpty()) {
            null
        } else {
            val raw = json.opt("data")
            val data = when (raw) {
                null, JSONObject.NULL -> "{}"
                is String -> raw
                else -> raw.toString()
            }
            Frame(event, if (json.has("channel")) json.optString("channel") else null, data)
        }
    } catch (e: Exception) {
        null
    }

    /** The socket id of `pusher:connection_established`. */
    fun socketId(frame: Frame): String? = try {
        JSONObject(frame.data).optString("socket_id", "").ifEmpty { null }
    } catch (e: Exception) {
        null
    }

    /** An event of the app (not the protocol's own) on a channel this socket joined. */
    fun isAppEvent(frame: Frame): Boolean =
        frame.channel != null && !frame.event.startsWith("pusher:") && !frame.event.startsWith("pusher_internal:")
}

/**
 * Live.Start / Live.Subscribe / Live.Stop / Live.Status (android-pos-plan.md N4): one socket to the office's Reverb
 * while the app is open. The socket's id goes to PHP as `LiveConnected` (PHP has the channel signed by the office and
 * calls Live.Subscribe); each event of a joined channel goes to PHP as `LiveReceived`; a lost socket is opened again
 * after a growing pause (2 s … 60 s) and says `LiveClosed`. Off unless the app turns `features.live` on.
 */
object LiveFunctions {
    const val SWITCH = "sylloo_feature_live"
    private const val TAG = "SyllooLive"

    private val main = Handler(Looper.getMainLooper())
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder().pingInterval(25, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
    }

    @Volatile private var url: String? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var socketId: String? = null
    @Volatile private var stopped = true
    @Volatile private var attempt = 0
    @Volatile private var openedBefore = false
    private val joined = mutableSetOf<String>()

    private val pinger = object : Runnable {
        override fun run() {
            socket?.send(LiveRules.ping())
            main.postDelayed(this, LiveRules.PING_EVERY_MS)
        }
    }

    private fun off(context: Context): Boolean = !SyllooFeatures.on(context, SWITCH)

    class Start(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            if (off(context)) return mapOf("status" to "not_set_up")
            val address = LiveRules.url(parameters["scheme"] as? String, parameters["host"] as? String, parameters["port"] as? Number, parameters["key"] as? String)
                ?: return BridgeResponse.error("INVALID_PARAMETERS", "Not an allowed socket address")

            synchronized(LiveFunctions) {
                val id = socketId
                if (!stopped && address == url && id != null) {
                    // Already open: PHP (a new screen, a new run) signs the channel again.
                    SyllooEvents.send("LiveConnected", JSONObject().put("socketId", id).put("reconnected", false))
                    return mapOf("status" to "connected", "socket_id" to id)
                }
                closeSocket()
                url = address
                stopped = false
                attempt = 0
                openedBefore = false
                open()
            }

            return mapOf("status" to "connecting")
        }
    }

    class Subscribe(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            if (off(context)) return mapOf("status" to "not_set_up")
            val channel = parameters["channel"] as? String
            val auth = parameters["auth"] as? String
            if (!LiveRules.channelAllowed(channel) || auth.isNullOrBlank() || auth.length > 512) {
                return BridgeResponse.error("INVALID_PARAMETERS", "Not an allowed channel")
            }
            val live = socket ?: return mapOf("status" to "not_connected")
            val sent = live.send(LiveRules.subscribe(channel!!, auth, parameters["channel_data"] as? String))
            if (sent) synchronized(joined) { joined.add(channel) }

            return mapOf("status" to if (sent) "sent" else "not_connected")
        }
    }

    class Stop(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            synchronized(LiveFunctions) {
                stopped = true
                closeSocket()
                url = null
            }
            return mapOf("status" to "stopped")
        }
    }

    class Status(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            if (off(context)) return mapOf("status" to "not_set_up")
            val id = socketId
            val state = when {
                stopped -> "stopped"
                id != null -> "connected"
                else -> "connecting"
            }
            return mapOf("status" to state, "socket_id" to (id ?: ""), "channels" to synchronized(joined) { joined.toList() })
        }
    }

    private fun open() {
        val address = url ?: return
        socket = client.newWebSocket(Request.Builder().url(address).build(), Listener())
    }

    private fun closeSocket() {
        main.removeCallbacks(pinger)
        socket?.close(1000, null)
        socket = null
        socketId = null
        synchronized(joined) { joined.clear() }
    }

    private fun tryAgainLater(reason: String) {
        synchronized(this) {
            main.removeCallbacks(pinger)
            socket = null
            socketId = null
            synchronized(joined) { joined.clear() }
            if (stopped) return
            SyllooEvents.send("LiveClosed", JSONObject().put("reason", reason))
            val pause = LiveRules.pauseMs(attempt++)
            main.postDelayed({ synchronized(this) { if (!stopped && socket == null) open() } }, pause)
        }
    }

    private class Listener : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (webSocket !== socket) return
            val frame = LiveRules.read(text) ?: return

            when {
                frame.event == "pusher:connection_established" -> {
                    val id = LiveRules.socketId(frame) ?: return
                    socketId = id
                    attempt = 0
                    main.removeCallbacks(pinger)
                    main.postDelayed(pinger, LiveRules.PING_EVERY_MS)
                    SyllooEvents.send("LiveConnected", JSONObject().put("socketId", id).put("reconnected", openedBefore))
                    openedBefore = true
                }
                frame.event == "pusher:ping" -> webSocket.send(LiveRules.pong())
                frame.event == "pusher:error" -> Log.w(TAG, "Socket error: ${frame.data}")
                frame.event == "pusher_internal:subscription_succeeded" ->
                    SyllooEvents.send("LiveJoined", JSONObject().put("channel", frame.channel ?: "").put("joined", true))
                frame.event == "pusher:subscription_error" -> {
                    synchronized(joined) { joined.remove(frame.channel) }
                    SyllooEvents.send("LiveJoined", JSONObject().put("channel", frame.channel ?: "").put("joined", false))
                }
                LiveRules.isAppEvent(frame) -> synchronized(joined) {
                    if (frame.channel in joined) {
                        SyllooEvents.send("LiveReceived", JSONObject().put("event", frame.event).put("channel", frame.channel).put("data", frame.data))
                    }
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (webSocket === socket) tryAgainLater("closed")
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.i(TAG, "Socket lost: ${t.message}")
            if (webSocket === socket) tryAgainLater("failed")
        }
    }
}
