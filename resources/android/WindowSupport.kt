package com.rishadblack.plugins.sylloo_app_native

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintManager
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * The names of saved files (pure, JVM-tested): no folders, no hidden files, a sane length, an extension from the type.
 */
object WindowFileNames {
    /** A camera photo for an upload is kept this long: the page sends it within the minute it was chosen. */
    const val UPLOAD_KEEP_MS = 60L * 60_000L

    /** The upload photos (name to last change) to delete at [now] (audit: they stayed until Window.Clear). */
    fun staleUploads(files: List<Pair<String, Long>>, now: Long): List<String> =
        files.filter { (_, modified) -> now - modified > UPLOAD_KEEP_MS }.map { it.first }
    fun safe(name: String?, fallback: String = "download"): String {
        val base = (name ?: "").substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001f<>:\"|?*]"), "_")
            .trim().trimStart('.')
        return (if (base.isEmpty()) fallback else base).take(120)
    }

    /** The type and bytes of a `data:` address; null when it is not base64 data or too big (25 MB). */
    fun decodeData(dataUrl: String?): Pair<String, ByteArray>? {
        if (dataUrl == null || !dataUrl.startsWith("data:")) return null
        val comma = dataUrl.indexOf(',')
        if (comma < 0) return null
        val head = dataUrl.substring(5, comma)
        if (!head.endsWith(";base64")) return null
        if (dataUrl.length - comma > 34 * 1024 * 1024) return null
        val mime = head.removeSuffix(";base64").ifEmpty { "application/octet-stream" }
        return try {
            Pair(mime, Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT))
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

/**
 * Uploads in the cloud window: Android's file chooser, with the camera offered beside it for pictures (a page that
 * asks for a photo, `capture`, opens the camera at once).
 */
object WindowFiles {
    fun choose(params: WebChromeClient.FileChooserParams, callback: ValueCallback<Array<Uri>>): Boolean {
        val accepts = params.acceptTypes.filter { it.isNotBlank() }
        val pictures = accepts.isEmpty() || accepts.any { it.startsWith("image/") || it in setOf(".jpg", ".jpeg", ".png", ".webp", ".heic") || it == "*/*" }
        val multiple = params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE

        val started = SyllooCoordinator.run { coordinator, activity ->
            sweepUploads(activity)
            val pick = { cameraFile: File? ->
                val cameraIntent = cameraFile?.let { file ->
                    val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
                    Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                        .putExtra(MediaStore.EXTRA_OUTPUT, uri)
                        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                val intent = if (params.isCaptureEnabled && cameraIntent != null) {
                    cameraIntent
                } else {
                    val content = params.createIntent().apply { if (multiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }
                    Intent.createChooser(content, params.title ?: "").apply {
                        if (cameraIntent != null) putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cameraIntent))
                    }
                }

                try {
                    coordinator.startForResult(intent) { result ->
                        val data = result.data
                        val uris: Array<Uri>? = when {
                            result.resultCode != Activity.RESULT_OK -> null
                            data?.clipData != null -> Array(data.clipData!!.itemCount) { data.clipData!!.getItemAt(it).uri }
                            data?.data != null -> arrayOf(data.data!!)
                            cameraFile != null && cameraFile.length() > 0 -> arrayOf(FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", cameraFile))
                            else -> null
                        }
                        // The camera was offered but not used (another file, or nothing): its empty photo goes now.
                        if (cameraFile != null && uris?.any { it.lastPathSegment == cameraFile.name } != true) cameraFile.delete()
                        callback.onReceiveValue(uris)
                    }
                } catch (e: Exception) {
                    callback.onReceiveValue(null)
                }
            }

            if (!pictures) {
                pick(null)
            } else {
                coordinator.withPermissions(arrayOf(Manifest.permission.CAMERA)) { granted ->
                    val file = if (granted) File(File(activity.cacheDir, "sylloo-uploads").apply { mkdirs() }, "photo-${System.currentTimeMillis()}.jpg") else null
                    pick(file)
                }
            }
        }

        if (!started) callback.onReceiveValue(null)
        return true
    }

    private fun sweepUploads(context: android.content.Context) {
        val files = File(context.cacheDir, "sylloo-uploads").listFiles() ?: return
        val stale = WindowFileNames.staleUploads(files.map { it.name to it.lastModified() }, System.currentTimeMillis()).toSet()
        files.filter { it.name in stale }.forEach { it.delete() }
    }
}

/**
 * Links for the phone's own apps (WindowFilter.opensPhoneApp): one ACTION_VIEW intent, never `intent:` or an app the
 * page names. False when no app takes it (the caller then hands the address to the normal browser).
 */
object WindowExternal {
    fun open(context: Context, url: String): Boolean {
        if (!WindowFilter.opensPhoneApp(url)) return false

        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.selector = null
            intent.component = null
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}

/**
 * Downloads of the cloud window: files of the business go to Downloads with the window's cookies; a page-made file is
 * saved there directly. The app follows the redirects itself (at most [MAX_REDIRECTS]) and sends the cookies only to
 * the page's own origin (WindowFilter.cookieFor): Android's download manager kept the cookie header on a redirect to
 * another host, such as the office's file storage (audit S5).
 */
object WindowDownloads {
    const val MAX_REDIRECTS = 5

    fun download(context: Context, url: String, userAgent: String?, contentDisposition: String?, mimeType: String?, name: String?) {
        val fileName = WindowFileNames.safe(name ?: URLUtil.guessFileName(url, contentDisposition, mimeType))
        val cookie = CookieManager.getInstance().getCookie(url)
        Toast.makeText(context, fileName, Toast.LENGTH_SHORT).show()

        Thread {
            var connection: HttpURLConnection? = null
            try {
                var address = url
                for (hop in 0..MAX_REDIRECTS) {
                    val opened = (URL(address).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        if (!userAgent.isNullOrEmpty()) setRequestProperty("User-Agent", userAgent)
                        if (!cookie.isNullOrEmpty() && WindowFilter.cookieFor(url, address)) setRequestProperty("Cookie", cookie)
                    }
                    connection = opened
                    if (opened.responseCode !in 300..399) break
                    val next = opened.getHeaderField("Location") ?: break
                    opened.disconnect()
                    connection = null
                    address = WindowFilter.redirectTarget(address, next) ?: return@Thread
                }
                val answer = connection ?: return@Thread
                if (answer.responseCode !in 200..299) return@Thread
                val mime = mimeType ?: answer.contentType ?: "application/octet-stream"
                answer.inputStream.use { save(context, fileName, mime, it) }
                Handler(Looper.getMainLooper()).post { Toast.makeText(context, fileName, Toast.LENGTH_SHORT).show() }
            } catch (e: Exception) {
                // Not saved: the page stays as it was.
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    fun saveData(context: Context, dataUrl: String?, name: String?) {
        val (mime, bytes) = WindowFileNames.decodeData(dataUrl) ?: return
        val fileName = WindowFileNames.safe(name)

        Thread {
            try {
                save(context, fileName, mime, bytes.inputStream())
                Handler(Looper.getMainLooper()).post { Toast.makeText(context, fileName, Toast.LENGTH_SHORT).show() }
            } catch (e: Exception) {
                // Not saved: the page stays as it was.
            }
        }.start()
    }

    private fun save(context: Context, fileName: String, mime: String, input: InputStream) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            context.contentResolver.openOutputStream(uri)?.use { input.copyTo(it) }
        } else {
            val folder = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return
            File(folder, fileName).outputStream().use { input.copyTo(it) }
        }
    }
}

/**
 * Printing from the cloud window: Android's print screen (any printer the phone knows, or Save as PDF). The office's
 * print page is loaded in a hidden print-only web view (no scripts of the app, no file access, never leaves the page's
 * host) and dropped after the hand-over.
 */
object WindowPrint {
    fun printWindow(webView: WebView, title: String?, finished: (() -> Unit)? = null) {
        val name = WindowFileNames.safe(title, "Sylloo")
        val manager = webView.context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val inner = webView.createPrintDocumentAdapter(name)
        val adapter = if (finished == null) inner else object : PrintDocumentAdapter() {
            override fun onStart() = inner.onStart()

            override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, signal: CancellationSignal?, callback: LayoutResultCallback?, extras: android.os.Bundle?) =
                inner.onLayout(old, new, signal, callback, extras)

            override fun onWrite(pages: Array<out PageRange>?, file: ParcelFileDescriptor?, signal: CancellationSignal?, callback: WriteResultCallback?) =
                inner.onWrite(pages, file, signal, callback)

            override fun onFinish() {
                inner.onFinish()
                finished()
            }
        }
        manager.print(name, adapter, PrintAttributes.Builder().build())
    }

    fun printPage(context: Context, url: String, title: String?) {
        val printer = WebView(context)
        printer.settings.javaScriptEnabled = true
        printer.settings.allowFileAccess = false
        printer.settings.allowContentAccess = false
        val host = Uri.parse(url).host
        printer.webViewClient = object : WebViewClient() {
            private var printed = false

            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean =
                !request.url.host.equals(host, ignoreCase = true)

            // A crashed print page must not end the app (audit B5).
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                view.destroy()
                return true
            }

            override fun onPageFinished(view: WebView, finishedUrl: String?) {
                if (printed) return
                printed = true
                // Dropped when Android's print screen is done with it (printed, saved or closed), not after a fixed
                // minute while the person may still be choosing a printer (audit B11).
                printWindow(view, title ?: view.title) { Handler(Looper.getMainLooper()).post { view.destroy() } }
            }
        }
        printer.loadUrl(url)
    }
}
