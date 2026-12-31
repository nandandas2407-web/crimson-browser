package com.contextdev.bloodbrowser.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

/**
 * Shared media/file download detection, filename sanitization, data:/blob: decoding,
 * and direct HTTP streaming fallback for both WebView and Blood tabs.
 */
object DownloadHelper {
    private val downloadableExtensions = setOf(
        // Video
        "mp4", "mkv", "webm", "mov", "m4v", "avi", "3gp", "flv", "ts", "wmv", "ogv",
        // Audio
        "mp3", "m4a", "wav", "flac", "ogg", "aac", "opus", "wma",
        // Archives & packages
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "apk", "xapk", "apks", "dmg", "iso",
        // Documents & data
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "epub", "mobi", "txt", "json"
    )

    private val extToMime = mapOf(
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo",
        "3gp" to "video/3gpp",
        "ts" to "video/mp2t",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "wav" to "audio/wav",
        "flac" to "audio/flac",
        "ogg" to "audio/ogg",
        "aac" to "audio/aac",
        "opus" to "audio/opus",
        "pdf" to "application/pdf",
        "zip" to "application/zip",
        "apk" to "application/vnd.android.package-archive",
        "epub" to "application/epub+zip",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "gif" to "image/gif"
    )

    /** JS injected in WebView or evaluated in Blood to collect direct <video>, <source>, <audio>, and media links. */
    const val EXTRACT_MEDIA_JS: String =
        "(function(){var seen={},out=[];function add(u,k){if(!u||seen[u])return;seen[u]=1;out.push({url:u,kind:k});}" +
            "document.querySelectorAll('video').forEach(function(v){add(v.currentSrc||v.src,'video');v.querySelectorAll('source').forEach(function(s){add(s.src,'video');});});" +
            "document.querySelectorAll('audio').forEach(function(a){add(a.currentSrc||a.src,'audio');a.querySelectorAll('source').forEach(function(s){add(s.src,'audio');});});" +
            "document.querySelectorAll('a[href]').forEach(function(a){var h=a.href||'';if(/\\.(mp4|mkv|webm|mov|m4v|mp3|m4a|wav|flac|ogg|aac|pdf|zip|apk)(\\?|#|$)/i.test(h))add(h,'file');});" +
            "return JSON.stringify(out.slice(0,40));})();"

    /** JS helper to convert a blob: URL inside WebView to a data: URL and hand it to CrimsonDownloadBridge. */
    fun buildBlobDownloadJs(blobUrl: String, suggestedName: String, mimeType: String): String {
        val safeUrl = blobUrl.replace("\\", "\\\\").replace("'", "\\'")
        val safeName = suggestedName.replace("\\", "\\\\").replace("'", "\\'")
        val safeMime = mimeType.replace("\\", "\\\\").replace("'", "\\'")
        return "(function(){try{fetch('$safeUrl').then(function(r){return r.blob();}).then(function(b){" +
            "var fr=new FileReader();fr.onloadend=function(){if(window.CrimsonDownloadBridge){" +
            "window.CrimsonDownloadBridge.saveDataUrl(fr.result,'$safeName',b.type||'$safeMime');}};" +
            "fr.readAsDataURL(b);}).catch(function(e){if(window.CrimsonDownloadBridge){" +
            "window.CrimsonDownloadBridge.onError(String(e));}});}catch(e){" +
            "if(window.CrimsonDownloadBridge){window.CrimsonDownloadBridge.onError(String(e));}}})();"
    }

    fun isDownloadableMime(mimeType: String?): Boolean {
        val m = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (m.isEmpty()) return false
        if (m.startsWith("video/") || m.startsWith("audio/")) return true
        return m in setOf(
            "application/octet-stream",
            "application/pdf",
            "application/zip",
            "application/x-zip-compressed",
            "application/x-rar-compressed",
            "application/x-7z-compressed",
            "application/x-tar",
            "application/gzip",
            "application/vnd.android.package-archive",
            "application/epub+zip",
            "application/force-download"
        )
    }

    fun extensionFromUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val clean = url.substringBefore('#').substringBefore('?')
        val lastSeg = clean.substringAfterLast('/', "")
        val dot = lastSeg.lastIndexOf('.')
        if (dot <= 0 || dot == lastSeg.length - 1) return ""
        return lastSeg.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun isDownloadableUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val ext = extensionFromUrl(url)
        return ext in downloadableExtensions
    }

    fun guessMimeType(url: String?, fallbackMime: String?): String {
        val cleanFallback = fallbackMime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (cleanFallback.isNotEmpty() && cleanFallback != "application/octet-stream" && cleanFallback != "*/*") {
            return cleanFallback
        }
        val ext = extensionFromUrl(url)
        extToMime[ext]?.let { return it }
        return try {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        } catch (_: Throwable) {
            "application/octet-stream"
        }
    }

    /** Produces a clean, filesystem-safe filename, fixing `.bin` when MIME or URL reveals the real extension. */
    fun resolveFileName(url: String, disposition: String?, mimeType: String?): String {
        val disp = disposition.orEmpty()
        var name = ""
        // RFC 5987 filename*=UTF-8''...
        val rfc = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')([^;\r\n]+)""").find(disp)
        if (rfc != null) {
            name = runCatching { URLDecoder.decode(rfc.groupValues[1].trim().trim('"'), "UTF-8") }.getOrDefault("")
        }
        if (name.isBlank()) {
            val std = Regex("""filename\s*=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE).find(disp)
            if (std != null) name = std.groupValues[1].trim()
        }
        if (name.isBlank()) {
            val seg = url.substringBefore('#').substringBefore('?').substringAfterLast('/', "")
            name = runCatching { URLDecoder.decode(seg, "UTF-8") }.getOrDefault(seg)
        }
        name = name.replace(Regex("""[\\/:*?"<>|\r\n]+"""), "_").trim().trim('.')
        if (name.isBlank()) name = "download_${System.currentTimeMillis()}"

        val resolvedMime = guessMimeType(url, mimeType)
        val desiredExt = extToMime.entries.firstOrNull { it.value == resolvedMime }?.key
            ?: runCatching { MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime) }.getOrNull()
        val currentExt = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (currentExt.isEmpty() || currentExt == name.lowercase(Locale.ROOT) || currentExt == "bin") {
            if (!desiredExt.isNullOrBlank()) {
                val base = if (currentExt == "bin") name.dropLast(4) else name
                name = "$base.$desiredExt"
            }
        }
        if (name.length > 140) {
            val ext = name.substringAfterLast('.', "")
            name = if (ext.isNotEmpty() && ext.length <= 8) "${name.take(128)}.$ext" else name.take(140)
        }
        return name
    }

    /** Writes raw bytes (e.g., from a data:/blob: URL) to Downloads/CrimsonBrowser and returns the resulting path. */
    fun saveBytesToDownloads(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): File? {
        return try {
            val safeMime = mimeType.ifBlank { "application/octet-stream" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, safeMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    val approx = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), fileName)
                    return approx
                }
            }
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
            val outFile = uniqueFile(dir, fileName)
            FileOutputStream(outFile).use { it.write(bytes) }
            outFile
        } catch (_: Exception) {
            null
        }
    }

    /** Decodes a data: URI (base64 or percent-encoded) into bytes and MIME type. */
    fun decodeDataUrl(dataUrl: String): Pair<String, ByteArray>? {
        if (!dataUrl.startsWith("data:", ignoreCase = true)) return null
        val comma = dataUrl.indexOf(',')
        if (comma < 0) return null
        val meta = dataUrl.substring(5, comma)
        val payload = dataUrl.substring(comma + 1)
        val isBase64 = meta.contains(";base64", ignoreCase = true)
        val mime = meta.substringBefore(';').trim().ifBlank { "application/octet-stream" }
        val bytes = try {
            if (isBase64) Base64.decode(payload, Base64.DEFAULT)
            else URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
        } catch (_: Throwable) {
            return null
        }
        return mime to bytes
    }

    /** Direct HTTP/HTTPS streaming fallback with cookies, Referer, User-Agent, and live progress callback. */
    fun streamToDownloads(
        context: Context,
        url: String,
        fileName: String,
        mimeType: String,
        userAgent: String,
        referer: String?,
        cookie: String?,
        onProgress: (percent: Int, written: Long, total: Long) -> Unit
    ): Result<File> {
        var conn: HttpURLConnection? = null
        var mediaUri: Uri? = null
        var outStream: OutputStream? = null
        var targetFile: File? = null
        return try {
            var currentUrl = url
            var redirects = 0
            while (redirects < 6) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    if (userAgent.isNotBlank()) setRequestProperty("User-Agent", userAgent)
                    if (!referer.isNullOrBlank()) setRequestProperty("Referer", referer)
                    if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) return Result.failure(IllegalStateException("Redirect missing Location"))
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    c.disconnect()
                    return Result.failure(IllegalStateException("HTTP $code from server"))
                }
                conn = c
                break
            }
            val active = conn ?: return Result.failure(IllegalStateException("Too many redirects"))
            val total = active.contentLengthLong.coerceAtLeast(0L)
            val finalMime = guessMimeType(currentUrl, active.contentType ?: mimeType)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, finalMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                mediaUri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (mediaUri != null) {
                    outStream = context.contentResolver.openOutputStream(mediaUri)
                    targetFile = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), fileName)
                }
            }
            if (outStream == null) {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
                val f = uniqueFile(dir, fileName)
                targetFile = f
                outStream = FileOutputStream(f)
            }

            val buf = ByteArray(32 * 1024)
            var written = 0L
            var lastPct = -1
            active.inputStream.use { inp ->
                outStream.use { out ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        written += n
                        if (total > 0) {
                            val pct = ((written * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct && (pct - lastPct >= 5 || pct == 100)) {
                                lastPct = pct
                                onProgress(pct, written, total)
                            }
                        }
                    }
                    out.flush()
                }
            }

            if (mediaUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                context.contentResolver.update(mediaUri, done, null, null)
            }
            Result.success(targetFile ?: File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), fileName))
        } catch (t: Throwable) {
            if (mediaUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { context.contentResolver.delete(mediaUri, null, null) }
            }
            Result.failure(t)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (f.exists() && i < 100) {
            f = File(dir, "${base}_($i)$ext")
            i++
        }
        return f
    }
}
