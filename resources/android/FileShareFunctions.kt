package com.rishadblack.plugins.sylloo_app_native

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import com.nativephp.mobile.bridge.BridgeFunction
import com.nativephp.mobile.bridge.BridgeResponse
import java.io.File

/**
 * The rules of sharing a file (pure, JVM-tested; the PHP twin is `Support\FileRules`): which paths may be shared (only
 * inside one of the app's own folders, or the phone's shared Documents folder; no `..`), the file type sent with it,
 * and the safe name of the copy handed to the other app.
 */
object ShareRules {
    const val DOCUMENTS = "/storage/emulated/0/Documents"
    const val MAX_BYTES = 50L * 1024 * 1024
    private val MIME = Regex("^[a-z0-9][a-z0-9.+-]{0,63}/[a-z0-9][a-z0-9.+*-]{0,126}$")
    private val TYPES = mapOf(
        "pdf" to "application/pdf",
        "json" to "application/json",
        "csv" to "text/csv",
        "txt" to "text/plain",
        "html" to "text/html",
        "htm" to "text/html",
        "xml" to "text/xml",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "zip" to "application/zip",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "xls" to "application/vnd.ms-excel",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    )

    /**
     * The path with `.` and empty parts dropped, or null when it is not absolute, has a `..` part or a NUL character.
     */
    fun normal(path: String?): String? {
        if (path.isNullOrEmpty() || !path.startsWith("/") || path.contains('\u0000')) return null
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." } || parts.isEmpty()) return null

        return "/" + parts.joinToString("/")
    }

    /** Whether [path] is a file below one of [roots] or below the shared Documents folder (never a root itself). */
    fun allowed(path: String?, roots: List<String?>): Boolean {
        val file = normal(path) ?: return false

        return (roots + DOCUMENTS).mapNotNull { normal(it) }.any { file.startsWith("$it/") }
    }

    /** The type the app gave when it looks like one, else the type of the file's extension, else octet-stream. */
    fun mimeType(path: String, given: String?): String {
        val type = given?.trim()?.lowercase()
        if (type != null && MIME.matches(type)) return type

        return TYPES[path.substringAfterLast('/').substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"
    }

    /** A file name made only of letters, digits, `.`, `_` and `-` (at most 100 characters), never empty or hidden. */
    fun safeName(name: String?): String {
        val clean = (name ?: "").substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trimStart('.')
            .takeLast(100)

        return clean.ifEmpty { "file" }
    }

    /** The chooser's title, or null for Android's own. */
    fun title(text: String?): String? = text?.trim()?.take(100)?.ifEmpty { null }
}

/**
 * Share.Send: hand one file the app wrote to another app through Android's share sheet (`ACTION_SEND` in a chooser).
 * Only a file inside the app's own folders or the shared Documents folder ([ShareRules]); it is copied into the app's
 * cache (`sylloo-share/`) and given as a content address of the FileProvider NativePHP's Android shell already declares
 * (`<package>.fileprovider`, cache folder), with a read grant for the chosen app only. Nothing is added to the manifest.
 *
 * The answer comes at once: `started`, `not_set_up` (features.share off), `not_allowed`, `not_found`, `too_big` or
 * `failed`. What the person picks in the sheet is not known (Android does not say).
 */
object FileShareFunctions {
    const val SWITCH = "sylloo_feature_share"
    private const val TAG = "SyllooShare"
    private const val DIR = "sylloo-share"
    private const val KEEP_MS = 24L * 60 * 60 * 1000

    fun roots(context: Context): List<String?> = listOfNotNull(context.dataDir, context.filesDir, context.cacheDir, context.getExternalFilesDir(null)?.parentFile)
        .flatMap { listOf(it.absolutePath, try { it.canonicalPath } catch (e: Exception) { null }) }
        .distinct()

    class Send(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            if (!SyllooFeatures.on(context, SWITCH)) return status("not_set_up")
            val path = parameters["path"] as? String
            val roots = roots(context)

            if (!ShareRules.allowed(path, roots)) return status("not_allowed")

            return try {
                val file = File(path!!)
                // Again on the real path, so a link inside an allowed folder cannot lead out of it.
                if (!file.isFile) return status("not_found")
                if (!ShareRules.allowed(file.canonicalPath, roots)) return status("not_allowed")
                if (file.length() > ShareRules.MAX_BYTES) return status("too_big")

                val folder = File(context.cacheDir, DIR).apply { mkdirs() }
                folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > KEEP_MS }?.forEach { it.deleteRecursively() }
                val copy = File(File(folder, System.currentTimeMillis().toString()).apply { mkdirs() }, ShareRules.safeName(file.name))
                file.copyTo(copy, overwrite = true)

                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
                val send = Intent(Intent.ACTION_SEND)
                    .setType(ShareRules.mimeType(file.name, parameters["mime_type"] as? String))
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = android.content.ClipData.newRawUri(copy.name, uri)
                val chooser = Intent.createChooser(send, ShareRules.title(parameters["title"] as? String))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                val started = SyllooCoordinator.run { _, activity -> activity.startActivity(chooser) }

                status(if (started) "started" else "failed")
            } catch (e: Exception) {
                Log.e(TAG, "Not shared: ${e.javaClass.simpleName}")
                status("failed")
            }
        }
    }

    private fun status(value: String): Map<String, Any> = BridgeResponse.success(mapOf("status" to value))
}
