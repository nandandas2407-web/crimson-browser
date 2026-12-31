package com.contextdev.bloodbrowser.engine

import android.content.Context
import android.graphics.Bitmap
import com.contextdev.bloodbrowser.data.BrowserPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer

data class BloodPageMeta(
    val ok: Boolean = false,
    val url: String = "",
    val title: String = "",
    val status: Int = 0,
    val contentType: String = "",
    val docW: Float = 0f,
    val docH: Float = 0f,
    val scrollX: Float = 0f,
    val scrollY: Float = 0f,
    val viewW: Float = 0f,
    val viewH: Float = 0f,
    val canBack: Boolean = false,
    val canForward: Boolean = false,
    val historyLen: Long = 0,
    val historyIndex: Long = 0,
    val renderW: Int = 0,
    val renderH: Int = 0,
    val scripts: Boolean = true,
    val dark: Boolean = false,
    val phone: Boolean = true,
    val data: String = "",
    val error: String = "",
    val errorKind: String = "",
    val notes: List<String> = emptyList(),
    val matchCount: Long = 0,
    val focusedEditable: Boolean = false,
    val focusedTag: String = "",
    val focusedType: String = "",
    val focusedValue: String = "",
    val focusedPlaceholder: String = "",
    val loadMs: Long = 0,
    val renderMs: Long = 0
)

data class BloodRenderResult(
    val meta: BloodPageMeta,
    val bitmap: Bitmap?
)

private data class WorkerResponse(
    val meta: BloodPageMeta,
    val pdfBytes: ByteArray? = null,
    val pixelW: Int = 0,
    val pixelH: Int = 0,
    val pixelBytes: ByteArray? = null
)

/**
 * Process-per-tab wrapper around the real Blood Browser native worker (`libblood_browser.so`).
 *
 * Wire protocol (big-endian):
 *   Host -> Worker: u32 len, UTF-8 JSON Command
 *   Worker -> Host: u8 kind, u32 len, payload
 *     kind 0: JSON PageMeta reply (end of response)
 *     kind 1: raw PDF bytes
 *     kind 2: u32 w, u32 h, premultiplied RGBA8 pixels
 */
class BloodEngineSession(
    private val context: Context,
    private val prefs: BrowserPrefs,
    private val isPrivate: Boolean,
    private val isDesktop: Boolean,
    private var viewportW: Float,
    private var viewportH: Float,
    private var scale: Float
) {
    companion object {
        // Keep Blood worker argv[1] compact (<5 KB JSON) to avoid Linux MAX_ARG_STRLEN / E2BIG
        // and keep Blood's linear host_in_list() scan fast. WebView uses the full HashSet.
        private val cachedBlockHosts: JSONArray get() = JSONArray(AdBlocker.bloodCoreBlockedHosts())
    }

    private val lock = Any()
    private var process: Process? = null
    private var tx: DataOutputStream? = null
    private var rx: DataInputStream? = null
    private val stderrLock = Any()
    private val stderrBuf = StringBuilder()
    @Volatile private var stderrThread: Thread? = null
    @Volatile var lastDnsServers: List<String> = emptyList()
        private set
    @Volatile var spawnedAdBlockEnabled: Boolean = prefs.adBlockEnabled
        private set

    val isAvailable: Boolean get() = NativeBlood.loaded
    fun isAlive(): Boolean = process?.isAlive == true

    suspend fun prewarm() = withContext(Dispatchers.IO) {
        if (isAvailable) ensureProcess()
    }

    fun getLastStderr(): String = synchronized(stderrLock) { stderrBuf.toString().trim() }

    private fun appendStderr(chunk: String) = synchronized(stderrLock) {
        stderrBuf.append(chunk)
        if (stderrBuf.length > 2048) {
            stderrBuf.delete(0, stderrBuf.length - 2048)
        }
    }

    private fun clearStderr() = synchronized(stderrLock) {
        stderrBuf.setLength(0)
    }

    private val fallbackHostMap = LinkedHashMap<String, String>()

    private fun buildHostRules(): String = synchronized(lock) {
        fallbackHostMap.entries.joinToString(",") { (h, ip) -> "MAP $h $ip" }
    }

    private fun resolveHostViaAndroid(url: String): Pair<String, String>? {
        val host = AdBlocker.extractHost(url)?.trim()?.lowercase()?.trimEnd('.') ?: return null
        if (host.isBlank() || host == "localhost" || host.matches(Regex("""\d+\.\d+\.\d+\.\d+"""))) return null
        return try {
            val addrs = java.net.InetAddress.getAllByName(host)
            val v4 = addrs.firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }
            val any = v4 ?: addrs.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            val ip = any?.hostAddress?.substringBefore('%')?.trim().orEmpty()
            if (ip.isBlank()) null else {
                val formatted = if (ip.contains(':')) "[$ip]" else ip
                host to formatted
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveSystemDnsServers(): List<String> {
        val v4 = mutableListOf<String>()
        val v6 = mutableListOf<String>()
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            val network = cm?.activeNetwork
            val props = if (network != null) cm.getLinkProperties(network) else null
            props?.dnsServers?.forEach { addr ->
                val raw = addr.hostAddress?.substringBefore('%')?.trim().orEmpty()
                val low = raw.lowercase()
                if (raw.isEmpty() || raw == "127.0.0.1" || raw == "::1" || low.startsWith("fe80:")) return@forEach
                if (raw.contains(':')) v6.add(raw) else v4.add(raw)
            }
        } catch (_: Throwable) {
        }
        return (v4 + v6 + listOf("1.1.1.1", "8.8.8.8")).distinct().take(4)
    }

    private fun ensureProcess(): Boolean = synchronized(lock) {
        val p = process
        if (p != null && p.isAlive && tx != null && rx != null) return true
        val bin = NativeBlood.binaryPath ?: return false
        val caBundle = CaBundleExporter.ensureBundle(context)
        val dnsServers = resolveSystemDnsServers()
        lastDnsServers = dnsServers
        clearStderr()
        val cacheDir = if (isPrivate) "" else File(context.cacheDir, "blood-http").apply { mkdirs() }.absolutePath
        val profileDir = if (isPrivate) "" else File(context.filesDir, "blood-profile").apply { mkdirs() }.absolutePath
        val ua = prefs.customUserAgent.ifBlank {
            if (isDesktop) {
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/151.0.0.0 Safari/537.36 blood-browser/0.1"
            } else {
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/151.0.0.0 Mobile Safari/537.36 blood-browser/0.1"
            }
        }
        val adBlockOn = prefs.adBlockEnabled
        spawnedAdBlockEnabled = adBlockOn
        val hostRules = buildHostRules()
        val cfg = JSONObject().apply {
            put("width", viewportW.toDouble())
            put("height", viewportH.toDouble())
            put("scale", scale.toDouble())
            put("phone", !isDesktop)
            put("dark", prefs.forceDarkPages)
            put("scripts", prefs.javascriptEnabled)
            put("visuals", true)
            put("less_data", prefs.saveData)
            put("user_agent", ua)
            put("accept_language", "en-US,en;q=0.9")
            put("cache_dir", cacheDir)
            put("profile_dir", profileDir)
            put("font_dirs", JSONArray().apply {
                put("/system/fonts")
                put(File(context.filesDir, "fonts").absolutePath)
            })
            put("dns_servers", JSONArray(dnsServers))
            if (hostRules.isNotBlank()) {
                put("host_rules", hostRules)
            }
            if (caBundle != null) {
                put("ca_files", JSONArray().apply { put(caBundle) })
            }
            put("proxy_url", prefs.proxyUrl)
            put("insecure", prefs.allowInsecureTls)
            put("dnt", prefs.doNotTrack)
            if (adBlockOn) {
                put("block_hosts", cachedBlockHosts)
            }
        }
        return try {
            val pb = ProcessBuilder(bin, cfg.toString())
            pb.environment()["HOME"] = context.filesDir.absolutePath
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            val started = pb.start()
            val errStream = started.errorStream
            stderrThread = Thread({
                try {
                    val buf = ByteArray(1024)
                    while (true) {
                        val n = errStream.read(buf)
                        if (n <= 0) break
                        appendStderr(String(buf, 0, n, Charsets.UTF_8))
                    }
                } catch (_: Throwable) {
                }
            }, "crimson-blood-stderr").apply {
                isDaemon = true
                start()
            }
            process = started
            tx = DataOutputStream(BufferedOutputStream(started.outputStream, 64 * 1024))
            rx = DataInputStream(BufferedInputStream(started.inputStream, 256 * 1024))
            true
        } catch (t: Throwable) {
            appendStderr("spawn failed: ${t.message}")
            false
        }
    }

    private fun execRaw(cmd: JSONObject): WorkerResponse = synchronized(lock) {
        if (!ensureProcess()) {
            val details = getLastStderr().ifBlank { NativeBlood.loadError ?: "arm64-v8a required" }
            return WorkerResponse(
                BloodPageMeta(
                    ok = false,
                    error = "Blood native engine is not available on this device/ABI ($details).",
                    errorKind = "unavailable"
                )
            )
        }
        val out = tx ?: return WorkerResponse(BloodPageMeta(ok = false, error = "worker stdin closed"))
        val inp = rx ?: return WorkerResponse(BloodPageMeta(ok = false, error = "worker stdout closed"))
        return try {
            val payload = cmd.toString().toByteArray(Charsets.UTF_8)
            out.writeInt(payload.size)
            out.write(payload)
            out.flush()

            var pdf: ByteArray? = null
            var pw = 0
            var ph = 0
            var px: ByteArray? = null
            while (true) {
                val kind = inp.readUnsignedByte()
                val len = inp.readInt()
                if (len < 0 || len > 128 * 1024 * 1024) {
                    return WorkerResponse(BloodPageMeta(ok = false, error = "invalid frame size: $len"))
                }
                when (kind) {
                    0 -> {
                        val buf = ByteArray(len)
                        inp.readFully(buf)
                        val meta = parseMeta(String(buf, Charsets.UTF_8))
                        return WorkerResponse(meta, pdf, pw, ph, px)
                    }
                    1 -> {
                        val buf = ByteArray(len)
                        inp.readFully(buf)
                        pdf = buf
                    }
                    2 -> {
                        if (len < 8) return WorkerResponse(BloodPageMeta(ok = false, error = "short pixel frame"))
                        pw = inp.readInt()
                        ph = inp.readInt()
                        val need = len - 8
                        val existing = reusablePixels
                        val buf = if (existing != null && existing.size >= need) existing else ByteArray(need).also { reusablePixels = it }
                        inp.readFully(buf, 0, need)
                        px = buf
                    }
                    else -> {
                        val skip = ByteArray(len)
                        inp.readFully(skip)
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            WorkerResponse(BloodPageMeta(ok = false, error = "unexpected EOF"))
        } catch (t: Throwable) {
            try { stderrThread?.join(150) } catch (_: Throwable) {}
            val stderr = getLastStderr()
            destroyLocked()
            val msg = buildString {
                append("Blood worker exited: ${t.message ?: t.javaClass.simpleName}")
                if (stderr.isNotBlank()) append("\n$stderr")
            }
            WorkerResponse(BloodPageMeta(ok = false, error = msg, errorKind = "crashed"))
        }
    }

    private fun exec(cmd: JSONObject): BloodPageMeta = execRaw(cmd).meta

    private var reusableBitmap: Bitmap? = null
    private var reusablePixels: ByteArray? = null
    @Volatile var lastLoadMs: Long = 0
        private set
    @Volatile var lastRenderMs: Long = 0
        private set

    private fun decodeRenderResult(res: WorkerResponse): BloodRenderResult {
        if (res.meta.loadMs > 0) lastLoadMs = res.meta.loadMs
        if (res.meta.renderMs > 0) lastRenderMs = res.meta.renderMs
        val px = res.pixelBytes
        if (!res.meta.ok || res.meta.status in 400..599 || px == null || res.pixelW <= 0 || res.pixelH <= 0) {
            return BloodRenderResult(res.meta, null)
        }
        val expected = res.pixelW * res.pixelH * 4
        if (px.size < expected) return BloodRenderResult(res.meta, null)
        val existing = reusableBitmap
        val bmp = if (existing != null && !existing.isRecycled && existing.width == res.pixelW && existing.height == res.pixelH) {
            existing
        } else {
            Bitmap.createBitmap(res.pixelW, res.pixelH, Bitmap.Config.ARGB_8888).also { reusableBitmap = it }
        }
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(px, 0, expected))
        return BloodRenderResult(res.meta, bmp)
    }

    suspend fun typeRender(
        text: String,
        cssX: Float = -1f,
        cssY: Float = -1f,
        clear: Boolean = true,
        submit: Boolean = false
    ): BloodRenderResult = withContext(Dispatchers.IO) {
        decodeRenderResult(execRaw(JSONObject().apply {
            put("cmd", "type_render")
            put("x", cssX.toDouble())
            put("y", cssY.toDouble())
            put("text", text)
            put("clear", clear)
            put("submit", submit)
        }))
    }

    suspend fun inspectAt(cssX: Float, cssY: Float): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "inspect_at")
            put("x", cssX.toDouble())
            put("y", cssY.toDouble())
        })
    }

    suspend fun goto(url: String, wait: String = "load"): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "goto")
            put("url", url)
            put("wait", wait)
            put("timeout_ms", 20000)
        })
    }

    suspend fun gotoRender(url: String, wait: String = "load"): BloodRenderResult = withContext(Dispatchers.IO) {
        val first = decodeRenderResult(execRaw(JSONObject().apply {
            put("cmd", "goto_render")
            put("url", url)
            put("wait", wait)
            put("timeout_ms", 20000)
        }))
        val dnsFailed = !first.meta.ok && (
            first.meta.errorKind.equals("dns", ignoreCase = true) ||
                first.meta.error.contains("no address found", ignoreCase = true)
            )
        if (!dnsFailed) return@withContext first

        val resolved = resolveHostViaAndroid(url) ?: return@withContext first
        val added = synchronized(lock) {
            val prev = fallbackHostMap[resolved.first]
            fallbackHostMap[resolved.first] = resolved.second
            prev != resolved.second
        }
        if (!added) return@withContext first
        synchronized(lock) { destroyLocked() }
        decodeRenderResult(execRaw(JSONObject().apply {
            put("cmd", "goto_render")
            put("url", url)
            put("wait", wait)
            put("timeout_ms", 20000)
        }))
    }

    suspend fun setContent(html: String, url: String = "about:blank"): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "set_content")
            put("html", html)
            put("url", url)
        })
    }

    suspend fun reload(wait: String = "load"): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "reload")
            put("wait", wait)
        })
    }

    suspend fun reloadRender(scrollX: Float = 0f, scrollY: Float = 0f, wait: String = "load"): BloodRenderResult =
        withContext(Dispatchers.IO) {
            decodeRenderResult(execRaw(JSONObject().apply {
                put("cmd", "reload_render")
                put("wait", wait)
                put("scroll_x", scrollX.toDouble())
                put("scroll_y", scrollY.toDouble())
            }))
        }

    suspend fun back(): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply { put("cmd", "back") })
    }

    suspend fun backRender(): BloodRenderResult = withContext(Dispatchers.IO) {
        decodeRenderResult(execRaw(JSONObject().apply { put("cmd", "back_render") }))
    }

    suspend fun forward(): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply { put("cmd", "forward") })
    }

    suspend fun forwardRender(): BloodRenderResult = withContext(Dispatchers.IO) {
        decodeRenderResult(execRaw(JSONObject().apply { put("cmd", "forward_render") }))
    }

    suspend fun stop(): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply { put("cmd", "stop") })
    }

    suspend fun resize(w: Float, h: Float, dpr: Float, desktop: Boolean, dark: Boolean): BloodPageMeta =
        withContext(Dispatchers.IO) {
            viewportW = w
            viewportH = h
            scale = dpr
            exec(JSONObject().apply {
                put("cmd", "resize")
                put("width", w.toDouble())
                put("height", h.toDouble())
                put("scale", dpr.toDouble())
                put("phone", !desktop)
                put("dark", dark)
            })
        }

    suspend fun setDark(dark: Boolean): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "set_dark")
            put("dark", dark)
        })
    }

    suspend fun setScripts(enabled: Boolean): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "set_scripts")
            put("enabled", enabled)
        })
    }

    suspend fun render(scrollX: Float, scrollY: Float, fullPage: Boolean = false): BloodRenderResult =
        withContext(Dispatchers.IO) {
            decodeRenderResult(execRaw(JSONObject().apply {
                put("cmd", "render")
                put("scroll_x", scrollX.toDouble())
                put("scroll_y", scrollY.toDouble())
                put("full_page", fullPage)
            }))
        }

    suspend fun tap(cssX: Float, cssY: Float): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "tap")
            put("x", cssX.toDouble())
            put("y", cssY.toDouble())
        })
    }

    suspend fun tapRender(cssX: Float, cssY: Float): BloodRenderResult = withContext(Dispatchers.IO) {
        decodeRenderResult(execRaw(JSONObject().apply {
            put("cmd", "tap_render")
            put("x", cssX.toDouble())
            put("y", cssY.toDouble())
        }))
    }

    suspend fun doubleTap(cssX: Float, cssY: Float): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "double_tap")
            put("x", cssX.toDouble())
            put("y", cssY.toDouble())
        })
    }

    suspend fun scroll(dx: Float, dy: Float): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "scroll")
            put("dx", dx.toDouble())
            put("dy", dy.toDouble())
        })
    }

    suspend fun scrollTo(scrollX: Float, scrollY: Float): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "scroll_to")
            put("scroll_x", scrollX.toDouble())
            put("scroll_y", scrollY.toDouble())
        })
    }

    suspend fun typeAt(cssX: Float, cssY: Float, text: String): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "type")
            put("x", cssX.toDouble())
            put("y", cssY.toDouble())
            put("text", text)
        })
    }

    suspend fun press(key: String): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "press")
            put("key", key)
        })
    }

    suspend fun pressRender(key: String): BloodRenderResult = withContext(Dispatchers.IO) {
        decodeRenderResult(execRaw(JSONObject().apply {
            put("cmd", "press_render")
            put("key", key)
        }))
    }

    suspend fun eval(js: String): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "eval")
            put("js", js)
        })
    }

    suspend fun html(): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply { put("cmd", "html") })
    }

    suspend fun markdown(mainOnly: Boolean = true): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "markdown")
            put("main_only", mainOnly)
        })
    }

    suspend fun text(mainOnly: Boolean = false): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "text")
            put("main_only", mainOnly)
        })
    }

    suspend fun links(): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply { put("cmd", "links") })
    }

    suspend fun metadata(): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply { put("cmd", "metadata") })
    }

    suspend fun tables(): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply { put("cmd", "tables") })
    }

    suspend fun extract(specJson: String): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "extract")
            put("spec", specJson)
        })
    }

    suspend fun findText(query: String): BloodPageMeta = withContext(Dispatchers.IO) {
        exec(JSONObject().apply {
            put("cmd", "find_text")
            put("query", query)
        })
    }

    suspend fun exportPdf(paper: String = "a4"): ByteArray? = withContext(Dispatchers.IO) {
        val res = execRaw(JSONObject().apply {
            put("cmd", "pdf")
            put("paper", paper)
        })
        if (!res.meta.ok) null else res.pdfBytes
    }

    suspend fun clearCookies() = withContext(Dispatchers.IO) {
        if (process?.isAlive == true) exec(JSONObject().apply { put("cmd", "clear_cookies") })
    }

    suspend fun clearHttpCache() = withContext(Dispatchers.IO) {
        if (process?.isAlive == true) exec(JSONObject().apply { put("cmd", "clear_http") })
    }

    private fun destroyLocked() {
        try { tx?.close() } catch (_: Throwable) {}
        try { rx?.close() } catch (_: Throwable) {}
        try { process?.destroyForcibly() } catch (_: Throwable) {}
        tx = null
        rx = null
        process = null
        stderrThread = null
        reusableBitmap?.let { if (!it.isRecycled) it.recycle() }
        reusableBitmap = null
        reusablePixels = null
    }

    fun close() = synchronized(lock) {
        try {
            val out = tx
            if (out != null && process?.isAlive == true) {
                val quit = """{"cmd":"quit"}""".toByteArray(Charsets.UTF_8)
                out.writeInt(quit.size)
                out.write(quit)
                out.flush()
            }
        } catch (_: Throwable) {
        }
        destroyLocked()
    }

    private fun parseMeta(raw: String): BloodPageMeta {
        return try {
            val o = JSONObject(raw)
            val notesArr = o.optJSONArray("notes")
            val notes = mutableListOf<String>()
            if (notesArr != null) {
                for (i in 0 until notesArr.length()) notes.add(notesArr.optString(i))
            }
            BloodPageMeta(
                ok = o.optBoolean("ok", false),
                url = o.optString("url", ""),
                title = o.optString("title", ""),
                status = o.optInt("status", 0),
                contentType = o.optString("content_type", ""),
                docW = o.optDouble("doc_w", 0.0).toFloat(),
                docH = o.optDouble("doc_h", 0.0).toFloat(),
                scrollX = o.optDouble("scroll_x", 0.0).toFloat(),
                scrollY = o.optDouble("scroll_y", 0.0).toFloat(),
                viewW = o.optDouble("view_w", 0.0).toFloat(),
                viewH = o.optDouble("view_h", 0.0).toFloat(),
                canBack = o.optBoolean("can_back", false),
                canForward = o.optBoolean("can_forward", false),
                historyLen = o.optLong("history_len", 0),
                historyIndex = o.optLong("history_index", 0),
                renderW = o.optInt("render_w", 0),
                renderH = o.optInt("render_h", 0),
                scripts = o.optBoolean("scripts", true),
                dark = o.optBoolean("dark", false),
                phone = o.optBoolean("phone", true),
                data = o.optString("data", ""),
                error = o.optString("error", ""),
                errorKind = o.optString("error_kind", ""),
                notes = notes,
                matchCount = o.optLong("match_count", 0),
                focusedEditable = o.optBoolean("focused_editable", false),
                focusedTag = o.optString("focused_tag", ""),
                focusedType = o.optString("focused_type", ""),
                focusedValue = o.optString("focused_value", ""),
                focusedPlaceholder = o.optString("focused_placeholder", ""),
                loadMs = o.optLong("load_ms", 0),
                renderMs = o.optLong("render_ms", 0)
            )
        } catch (e: Exception) {
            BloodPageMeta(ok = false, error = e.message ?: "invalid JSON from engine")
        }
    }
}
