package com.rishadblack.plugins.sylloo_app_native

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.nativephp.mobile.bridge.BridgeFunction
import com.nativephp.mobile.bridge.BridgeResponse
import org.json.JSONObject
import java.io.File

/**
 * The rules of opening a document (pure, JVM-tested): which file types the chooser may filter on, the size cap, and the
 * name of the app's copy.
 */
object DocumentRules {
    const val MAX_BYTES = 5L * 1024 * 1024
    const val MAX_TYPES = 10
    private val MIME = Regex("^[a-z0-9*][a-z0-9.+-]{0,63}/[a-z0-9*][a-z0-9.+*-]{0,126}$")

    /** The types the app gave that look like types (at most [MAX_TYPES]), or `*` / `*` when none does. */
    fun mimeTypes(values: List<Any?>): List<String> {
        val types = values.mapNotNull { (it as? String)?.trim()?.lowercase() }
            .filter { MIME.matches(it) }
            .distinct()
            .take(MAX_TYPES)

        return types.ifEmpty { listOf("*/*") }
    }

    /** Whether [size] bytes may be copied (an unknown size, -1, is checked while copying). */
    fun fits(size: Long): Boolean = size <= MAX_BYTES

    /** The copy's file name: a time stamp and the safe original name (`1700000000000-stock.json`). */
    fun copyName(name: String?, nowMs: Long): String = "$nowMs-" + ShareRules.safeName(name)
}

/**
 * Documents.Open: Android's file chooser (Storage Access Framework, `ACTION_OPEN_DOCUMENT`, filtered on the app's types)
 * lets the person pick one file; its bytes are copied into the app's own folder (`files/sylloo_documents/`, at most
 * [DocumentRules.MAX_BYTES]) and the answer comes as the event `DocumentPicked` (`picked` with the copy's `path`, `name`
 * and `size`; `cancelled`; `failed` with `reason` `too_big` or `unreadable`). No storage permission: the chooser gives a
 * read grant of that one file only, for this once. Off unless the app turns `features.documents` on.
 */
object DocumentFunctions {
    const val SWITCH = "sylloo_feature_documents"
    private const val TAG = "SyllooDocuments"
    private const val DIR = "sylloo_documents"

    fun folder(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    class Open(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            if (!SyllooFeatures.on(context, SWITCH)) return BridgeResponse.success(mapOf("status" to "not_set_up"))
            val id = parameters["id"] as? String
            val types = DocumentRules.mimeTypes(NoticeRules.list(parameters["mime_types"]))

            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(if (types.size == 1) types[0] else "*/*")
            if (types.size > 1) intent.putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())

            val started = SyllooCoordinator.run { coordinator, _ ->
                coordinator.startForResult(intent) { result ->
                    val uri = result.data?.data
                    if (result.resultCode != Activity.RESULT_OK || uri == null) {
                        SyllooEvents.send("DocumentPicked", SyllooEvents.payload(id, "cancelled"))
                    } else {
                        // The copy off the main thread; the grant of the picked file lasts while the app runs.
                        Thread { SyllooEvents.send("DocumentPicked", copy(context, id, uri)) }.start()
                    }
                }
            }

            return BridgeResponse.success(mapOf("status" to if (started) "asking" else "failed"))
        }
    }

    private fun copy(context: Context, id: String?, uri: Uri): JSONObject {
        var target: File? = null

        return try {
            var name: String? = null
            var size = -1L
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameAt = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeAt = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameAt >= 0 && !cursor.isNull(nameAt)) name = cursor.getString(nameAt)
                    if (sizeAt >= 0 && !cursor.isNull(sizeAt)) size = cursor.getLong(sizeAt)
                }
            }
            if (!DocumentRules.fits(size)) return SyllooEvents.payload(id, "failed").put("reason", "too_big").put("name", name ?: JSONObject.NULL)

            val file = File(folder(context), DocumentRules.copyName(name, System.currentTimeMillis()))
            target = file
            var total = 0L
            val input = context.contentResolver.openInputStream(uri) ?: return SyllooEvents.payload(id, "failed").put("reason", "unreadable")
            input.use { stream ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        if (!DocumentRules.fits(total)) {
                            output.close()
                            file.delete()
                            return SyllooEvents.payload(id, "failed").put("reason", "too_big").put("name", name ?: JSONObject.NULL)
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }

            SyllooEvents.payload(id, "picked")
                .put("path", file.absolutePath)
                .put("name", (name ?: file.name).take(200))
                .put("size", total)
        } catch (e: Exception) {
            Log.e(TAG, "Not copied: ${e.javaClass.simpleName}")
            target?.delete()
            SyllooEvents.payload(id, "failed").put("reason", "unreadable")
        }
    }
}
