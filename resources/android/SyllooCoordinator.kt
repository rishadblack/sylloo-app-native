package com.rishadblack.plugins.sylloo_app_native

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import com.nativephp.mobile.ui.MainActivity
import com.nativephp.mobile.ui.nativerender.NativeElementBridge
import org.json.JSONObject

/**
 * Sends a job's answer back to PHP as a native event (`#[On(Event::class)]` on a native screen). The payload's keys are
 * the event class's constructor parameters (camelCase).
 */
object SyllooEvents {
    const val NS = "Rishadblack\\SyllooAppNative\\Events\\"

    /** Tries while no native screen session takes events yet (about 5 seconds in all). */
    const val QUEUE_TRIES = 20
    const val QUEUE_RETRY_MS = 250L

    fun send(event: String, payload: JSONObject) {
        val name = if (event.contains("\\")) event else NS + event
        val json = payload.toString()
        Handler(Looper.getMainLooper()).post { deliver(name, json, 0) }
    }

    /**
     * NativePHP's sendNativeEvent, with the queue write tried again while it is dropped: the queue only takes an event
     * while a native screen session is live, so an answer that comes at once (Push.Permission already granted, asked
     * while Sylloo App's Home was still starting) was lost and never reached Laravel. The web sink gets it once.
     */
    private fun deliver(name: String, json: String, attempt: Int) {
        try {
            val queued = NativeElementBridge.postNativeEventToQueue(name, json)

            if (attempt == 0 && !name.startsWith("__")) {
                (MainActivity.instance as? NativeElementBridge.WebEventSink)?.onNativeEvent(name, json)
            }

            if (!queued && attempt + 1 < QUEUE_TRIES) {
                Handler(Looper.getMainLooper()).postDelayed({ deliver(name, json, attempt + 1) }, QUEUE_RETRY_MS)
            } else if (!queued) {
                Log.w("SyllooEvents", "No native screen took $name")
            }
        } catch (e: Throwable) {
            Log.e("SyllooEvents", "Could not send $name: ${e.message}")
        }
    }

    fun payload(id: String?, status: String): JSONObject = JSONObject().apply {
        put("status", status)
        if (id != null) put("id", id)
    }
}

/**
 * The one waiting answer of a kind (pure, JVM-tested): a new wait first answers the one before with [cancel]; an
 * answer goes to the waiting callback once.
 */
class OneAnswer<T> {
    private var callback: ((T) -> Unit)? = null

    @Synchronized
    fun wait(cancel: T, next: (T) -> Unit) {
        val before = callback
        callback = next
        before?.invoke(cancel)
    }

    fun answer(value: T): Boolean {
        val waiting = synchronized(this) { callback.also { callback = null } } ?: return false
        waiting(value)
        return true
    }
}

/**
 * A headless fragment on NativePHP's activity that asks for runtime permissions and starts screens that answer
 * (the camera, the QR scanner, the file chooser), one request of each kind at a time. Launchers are registered in
 * onCreate, as AndroidX requires.
 */
class SyllooCoordinator : Fragment() {

    private lateinit var permissionLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var resultLauncher: ActivityResultLauncher<Intent>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The waiting answers live with the app, not with this fragment: when Android makes the activity again (a
        // Bluetooth scanner connecting, a turn of the screen) a new fragment gets the result, and it must still reach
        // PHP (audit B9: it went to the old fragment's callback, gone, and PHP waited for good).
        permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            PERMISSIONS.answer(granted)
        }

        resultLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            RESULTS.answer(result)
        }
    }

    /**
     * Ask for the permissions not granted yet; the callback gets true when every one is granted.
     */
    fun withPermissions(permissions: Array<String>, callback: (Boolean) -> Unit) {
        val context = requireContext()
        val missing = permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            callback(true)
            return
        }

        val app = context.applicationContext
        PERMISSIONS.wait(emptyMap()) { granted -> callback(missing.all { granted[it] == true || ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED }) }
        permissionLauncher.launch(missing.toTypedArray())
    }

    fun startForResult(intent: Intent, callback: (ActivityResult) -> Unit) {
        RESULTS.wait(ActivityResult(android.app.Activity.RESULT_CANCELED, null), callback)
        resultLauncher.launch(intent)
    }

    companion object {
        private const val TAG = "SyllooCoordinator"

        private val PERMISSIONS = OneAnswer<Map<String, Boolean>>()
        private val RESULTS = OneAnswer<ActivityResult>()

        fun install(activity: FragmentActivity): SyllooCoordinator {
            val manager = activity.supportFragmentManager
            (manager.findFragmentByTag(TAG) as? SyllooCoordinator)?.let { return it }

            val coordinator = SyllooCoordinator()
            manager.beginTransaction().add(coordinator, TAG).commitNowAllowingStateLoss()
            return coordinator
        }

        /**
         * Run on the main thread with the coordinator of NativePHP's activity; false when no activity is open.
         */
        fun run(block: (SyllooCoordinator, FragmentActivity) -> Unit): Boolean {
            val activity = MainActivity.instance ?: return false
            Handler(Looper.getMainLooper()).post {
                try {
                    block(install(activity), activity)
                } catch (e: Throwable) {
                    Log.e(TAG, "Coordinator call failed: ${e.message}", e)
                }
            }
            return true
        }

        fun hasPermission(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
