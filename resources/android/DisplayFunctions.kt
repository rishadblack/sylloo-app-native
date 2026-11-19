package com.rishadblack.plugins.sylloo_app_native

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.nativephp.mobile.bridge.BridgeFunction
import com.nativephp.mobile.bridge.BridgeResponse
import com.nativephp.mobile.ui.MainActivity
import java.io.ByteArrayInputStream

/**
 * The rules of the second screen (pure, JVM-tested): which display gets the page (the first presentation display that
 * is not the phone's own screen) and whether a page may be shown (not empty, at most [MAX_BYTES]; the PHP twin checks
 * the same in `SecondScreen`).
 */
object DisplayRules {
    const val MAX_BYTES = 2 * 1024 * 1024

    /** A display as the rules see it: its id and whether it is the device's own screen. */
    data class Screen(val id: Int, val name: String, val width: Int, val height: Int, val builtIn: Boolean)

    /** The display the page goes to, or null when there is no second screen. */
    fun pick(screens: List<Screen>): Screen? = screens.firstOrNull { !it.builtIn }

    /** `ok`, `failed` (empty) or `too_big`. */
    fun check(html: String?): String = when {
        html.isNullOrBlank() -> "failed"
        html.toByteArray(Charsets.UTF_8).size > MAX_BYTES -> "too_big"
        else -> "ok"
    }

    /** Only the page itself loads: every other address (network, files, content) answers empty. */
    fun blocks(scheme: String?): Boolean = scheme != "data"
}

/**
 * Display.Screens / Display.Show / Display.Hide (android-pos-plan.md §7.3, D6): the app's page on the device's second
 * screen through Android's Presentation API (a POS terminal's customer display, an HDMI or wireless screen). One
 * Presentation on NativePHP's activity holds a web view with script, network, file and content access off; a new
 * page is loaded into it as it comes. When the screen goes away, or the activity stops, it is dismissed and made again
 * on the next Show. Off unless the app turns `features.display` on; needs no permission and no manifest line.
 */
object DisplayFunctions {
    const val SWITCH = "sylloo_feature_display"
    private const val TAG = "SyllooDisplay"

    private val main = Handler(Looper.getMainLooper())
    private var presentation: Presentation? = null
    private var web: WebView? = null

    fun screens(context: Context): List<DisplayRules.Screen> {
        val manager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return emptyList()

        return manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).map { display ->
            val mode = display.mode
            DisplayRules.Screen(display.displayId, display.name ?: "", mode.physicalWidth, mode.physicalHeight, display.displayId == Display.DEFAULT_DISPLAY)
        }
    }

    class Screens(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            if (!SyllooFeatures.on(context, SWITCH)) return BridgeResponse.success(mapOf("status" to "not_set_up", "screens" to emptyList<Any>()))

            val list = screens(context).filter { !it.builtIn }.map { mapOf("id" to it.id, "name" to it.name, "width" to it.width, "height" to it.height) }

            return BridgeResponse.success(mapOf("status" to "listed", "screens" to list))
        }
    }

    class Show(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            if (!SyllooFeatures.on(context, SWITCH)) return status("not_set_up")
            val html = parameters["html"] as? String
            val checked = DisplayRules.check(html)
            if (checked != "ok") return status(checked)

            val target = DisplayRules.pick(screens(context)) ?: return status("no_screen")
            val manager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return status("failed")
            val display = manager.getDisplay(target.id) ?: return status("no_screen")

            main.post { showOn(display, html!!) }

            return status("shown")
        }
    }

    class Hide(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            main.post { dismiss() }

            return status("hidden")
        }
    }

    /** Main thread: the page on that display, in the Presentation already there or a new one. */
    private fun showOn(display: Display, html: String) {
        try {
            val current = presentation
            if (current == null || !current.isShowing || current.display.displayId != display.displayId) {
                dismiss()
                val activity = MainActivity.instance ?: run {
                    Log.w(TAG, "No activity to show the second screen from")
                    return
                }
                val made = Screen(activity, display)
                made.show()
                presentation = made
                web = made.page
            }

            web?.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        } catch (e: WindowManager.InvalidDisplayException) {
            Log.w(TAG, "The second screen went away")
            dismiss()
        } catch (e: Throwable) {
            Log.e(TAG, "Not shown: ${e.javaClass.simpleName}")
            dismiss()
        }
    }

    private fun dismiss() {
        try {
            presentation?.dismiss()
        } catch (e: Throwable) {
            Log.w(TAG, "Dismiss failed: ${e.message}")
        }
        try {
            web?.destroy()
        } catch (e: Throwable) {
            Log.w(TAG, "Web view not destroyed: ${e.message}")
        }
        presentation = null
        web = null
    }

    private fun status(value: String): Map<String, Any> = BridgeResponse.success(mapOf("status" to value))

    /** The Presentation: one locked-down web view filling the screen. Dismissed with the activity. */
    private class Screen(context: Context, display: Display) : Presentation(context, display) {
        lateinit var page: WebView

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            page = WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = false
                    blockNetworkLoads = true
                    allowFileAccess = false
                    allowContentAccess = false
                    domStorageEnabled = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    textZoom = 100
                    setGeolocationEnabled(false)
                }
                setBackgroundColor(Color.BLACK)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        if (DisplayRules.blocks(request.url.scheme)) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
                }
            }
            setContentView(page)
        }
    }
}
