package com.contextdev.bloodbrowser.data

import android.content.Context
import androidx.annotation.DrawableRes
import com.contextdev.bloodbrowser.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class CrimsonExtension(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val description: String = "",
    val author: String = "Community",
    val iconKey: String = "default",
    val matches: List<String> = listOf("*"),
    val permissions: List<String> = listOf("activeTab"),
    val runAt: String = "document_end",
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val css: String = "",
    val js: String = "",
    val blockHosts: List<String> = emptyList()
)

object ExtensionEngine {

    const val MANIFEST_TEMPLATE = """{
  "manifest_version": 1,
  "id": "my-crimson-extension",
  "name": "My Crimson Extension",
  "version": "1.0.0",
  "description": "Describe what your extension does.",
  "author": "Your Name",
  "icon": "speed",
  "matches": ["*"],
  "permissions": ["activeTab", "scripting"],
  "run_at": "document_end",
  "block_hosts": [],
  "css": "/* Optional CSS injected into matching pages */",
  "js": "/* Optional JS executed on matching pages */\nconsole.log('Hello from My Crimson Extension!');"
}"""

    const val AI_AGENT_GUIDE_PROMPT = """Build a complete, valid Crimson Browser (Blood Browser Android) extension JSON file.

REQUIREMENTS:
- Output ONLY valid JSON matching the Crimson Extension Manifest v1 schema below.
- Do NOT use chrome.* or browser.* privileged background APIs; use standard DOM/CSS/JS compatible with both System WebView and the pure Blood JS engine.
- Keep scripts fast, safe, idempotent (guard with window.__ext_<id>), and free of external network calls unless explicitly requested.
- Avoid eval(), Function(), or reading password inputs.

SCHEMA:
{
  "manifest_version": 1,
  "id": "lowercase-kebab-id",
  "name": "Display Name",
  "version": "1.0.0",
  "description": "Concise summary of behavior",
  "author": "Author Name",
  "icon": "reader | dark | cleaner | speed | default",
  "matches": ["*"],                  // or ["github.com", "*.wikipedia.org"]
  "permissions": ["activeTab", "scripting", "styles", "blockHosts"],
  "run_at": "document_end",          // or "document_start"
  "block_hosts": ["tracker.example"],// optional domain blocklist entries
  "css": "/* safe CSS rules */",
  "js": "/* idempotent JS snippet */"
}

MATCHING RULES:
- "*" matches all HTTP/HTTPS pages.
- "example.com" matches example.com and subdomains.
- "*.example.com" matches subdomains of example.com.

COMPATIBILITY TIPS FOR BLOOD ENGINE:
- Use standard document.querySelectorAll, element.style, addEventListener, and URLSearchParams.
- Always guard DOM lookups for null.
- Inject CSS cleanly by creating a <style id="crimson-ext-<id>"> element if not already present.

TASK:
Create an extension that: <DESCRIBE YOUR EXTENSION IDEA HERE>"""

    fun builtIns(): List<CrimsonExtension> = listOf(
        CrimsonExtension(
            id = "crimson-reader-boost",
            name = "Crimson Reader Boost",
            version = "1.2.0",
            description = "Improves article readability, constrains line width to 72ch, boosts spacing, and dims sticky promo bars.",
            author = "Crimson Team",
            iconKey = "reader",
            matches = listOf("*"),
            permissions = listOf("styles", "scripting"),
            runAt = "document_end",
            enabled = false,
            builtIn = true,
            css = "article, main { line-height: 1.7 !important; font-size: 105% !important; } " +
                "p { max-width: 72ch; margin-bottom: 1em !important; } " +
                "[class*='sticky-banner'], [class*='promo-bar'], [id*='paywall-banner'] { display: none !important; }",
            js = "(function(){if(window.__crimsonReaderBoost)return;window.__crimsonReaderBoost=true;" +
                "document.querySelectorAll('header,nav').forEach(function(e){if(e.offsetHeight>110)e.style.position='relative';});})();"
        ),
        CrimsonExtension(
            id = "crimson-dark-mode-pro",
            name = "Dark Mode Pro",
            version = "1.1.0",
            description = "Smart OLED-friendly dark mode inverter for stubborn white websites while keeping images and videos natural.",
            author = "Crimson Team",
            iconKey = "dark",
            matches = listOf("*"),
            permissions = listOf("styles"),
            runAt = "document_end",
            enabled = false,
            builtIn = true,
            css = "html { filter: invert(0.92) hue-rotate(180deg) !important; background: #0d1117 !important; } " +
                "img, video, picture, canvas, svg { filter: invert(1) hue-rotate(180deg) !important; }",
            js = ""
        ),
        CrimsonExtension(
            id = "crimson-cookie-cleaner",
            name = "Cookie & Annoyance Cleaner",
            version = "1.3.0",
            description = "Auto-hides intrusive cookie consent overlays, newsletter popups, and chat bubbles, and blocks extra ad/telemetry hosts.",
            author = "Crimson Team",
            iconKey = "cleaner",
            matches = listOf("*"),
            permissions = listOf("styles", "scripting", "blockHosts"),
            runAt = "document_end",
            enabled = true,
            builtIn = true,
            blockHosts = listOf(
                "cdn.cookielaw.org",
                "consent.cookiebot.com",
                "cdn.onesignal.com",
                "js.intercomcdn.com",
                "widget.intercom.io"
            ),
            css = "[id*='cookie-banner'], [class*='cookie-banner'], [id*='cookie-consent'], " +
                "[class*='cookie-consent'], [id*='onetrust'], [class*='onetrust'], " +
                "[class*='newsletter-popup'], [id*='sp_message_container'] { display: none !important; }",
            js = "(function(){if(window.__crimsonCookieCleaner)return;window.__crimsonCookieCleaner=true;" +
                "document.body && (document.body.style.overflow='auto');})();"
        ),
        CrimsonExtension(
            id = "crimson-speed-highlighter",
            name = "Speed & Clean Links",
            version = "1.1.0",
            description = "Strips utm_/fbclid/gclid tracking parameters from page links, enables lazy image loading, and marks external links.",
            author = "Crimson Team",
            iconKey = "speed",
            matches = listOf("*"),
            permissions = listOf("scripting"),
            runAt = "document_end",
            enabled = true,
            builtIn = true,
            css = "a[data-crimson-ext='1']::after { content: ' ↗'; font-size: 0.78em; opacity: 0.55; }",
            js = "(function(){if(window.__crimsonSpeedLinks)return;window.__crimsonSpeedLinks=true;" +
                "var strip=['utm_source','utm_medium','utm_campaign','utm_term','utm_content','fbclid','gclid'];" +
                "document.querySelectorAll('img').forEach(function(i){if(!i.loading)i.loading='lazy';});" +
                "document.querySelectorAll('a[href]').forEach(function(a){try{var u=new URL(a.href,location.href);" +
                "var ch=false;strip.forEach(function(k){if(u.searchParams.has(k)){u.searchParams.delete(k);ch=true;}});" +
                "if(ch)a.href=u.toString();if(u.host&&u.host!==location.host)a.setAttribute('data-crimson-ext','1');}catch(e){}});})();"
        )
    )

    @DrawableRes
    fun iconForKey(key: String): Int = when (key.lowercase()) {
        "reader" -> R.drawable.ic_ext_reader
        "dark" -> R.drawable.ic_ext_dark
        "cleaner" -> R.drawable.ic_ext_cleaner
        "speed" -> R.drawable.ic_ext_speed
        else -> R.drawable.ic_extension
    }

    fun matchesUrl(ext: CrimsonExtension, url: String): Boolean {
        if (!ext.enabled) return false
        if (url.isBlank() || url.startsWith("blood://") || url.startsWith("about:")) return false
        if (ext.matches.isEmpty() || ext.matches.any { it == "*" || it == "<all_urls>" }) return true
        val parsed = try { java.net.URI(url) } catch (_: Exception) { null }
        val scheme = parsed?.scheme?.lowercase() ?: url.substringBefore("://", "https").lowercase()
        val host = parsed?.host?.lowercase() ?: SiteLogos.extractHost(url)
        val pathAndQuery = buildString {
            append(parsed?.rawPath?.ifEmpty { "/" } ?: "/")
            parsed?.rawQuery?.let { append('?').append(it) }
        }
        return ext.matches.any { raw ->
            matchesPattern(raw.trim(), scheme, host, pathAndQuery)
        }
    }

    internal fun matchesPattern(patternRaw: String, scheme: String, host: String, pathAndQuery: String): Boolean {
        val pattern = patternRaw.trim()
        if (pattern.isEmpty() || pattern == "*" || pattern == "<all_urls>") return true
        val hasScheme = pattern.contains("://")
        val schemePart = if (hasScheme) pattern.substringBefore("://").lowercase() else "*"
        if (schemePart != "*" && schemePart != scheme) return false

        val rest = if (hasScheme) pattern.substringAfter("://") else pattern
        val slashIdx = rest.indexOf('/')
        val hostPattern = (if (slashIdx >= 0) rest.substring(0, slashIdx) else rest).lowercase().substringBefore(':')
        val pathPattern = if (slashIdx >= 0) rest.substring(slashIdx) else "/*"

        val hostOk = when {
            hostPattern.isEmpty() || hostPattern == "*" -> true
            hostPattern.startsWith("*.") -> {
                val suffix = hostPattern.removePrefix("*.")
                host == suffix || host.endsWith(".$suffix")
            }
            else -> host == hostPattern || host.endsWith(".$hostPattern")
        }
        if (!hostOk) return false
        if (pathPattern.isEmpty() || pathPattern == "/*" || pathPattern == "*") return true
        val regex = Regex("^" + pathPattern.split('*').joinToString(".*") { Regex.escape(it) } + "$")
        return regex.matches(pathAndQuery)
    }

    fun buildInjectionScript(ext: CrimsonExtension): String {
        val sb = StringBuilder()
        if (ext.css.isNotBlank()) {
            val cssEsc = JSONObject.quote(ext.css)
            val idEsc = JSONObject.quote("crimson-ext-css-${ext.id}")
            sb.append("(function(){var id=$idEsc;if(!document.getElementById(id)){")
            sb.append("var s=document.createElement('style');s.id=id;s.textContent=$cssEsc;")
            sb.append("(document.head||document.documentElement).appendChild(s);}})();")
        }
        if (ext.js.isNotBlank()) {
            sb.append("\ntry{").append(ext.js).append("}catch(e){console.warn('[Ext:${ext.name}]',e);}")
        }
        return sb.toString()
    }

    fun extraBlockedHosts(exts: List<CrimsonExtension>): List<String> =
        exts.filter { it.enabled }.flatMap { it.blockHosts }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

    fun parseImport(raw: String, fallbackName: String = "Custom Extension"): CrimsonExtension? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        // 1. JSON Crimson Extension Manifest
        if (trimmed.startsWith("{")) {
            return try {
                val o = JSONObject(trimmed)
                val name = o.optString("name").ifBlank { fallbackName }
                val id = o.optString("id").ifBlank {
                    name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-') + "-" + UUID.randomUUID().toString().take(4)
                }
                CrimsonExtension(
                    id = id,
                    name = name,
                    version = o.optString("version", "1.0.0"),
                    description = o.optString("description", "Imported Crimson extension"),
                    author = o.optString("author", "Custom"),
                    iconKey = o.optString("icon", "default"),
                    matches = o.optJSONArray("matches")?.toStringList()?.ifEmpty { listOf("*") } ?: listOf("*"),
                    permissions = o.optJSONArray("permissions")?.toStringList() ?: listOf("activeTab", "scripting"),
                    runAt = o.optString("run_at", "document_end"),
                    enabled = o.optBoolean("enabled", true),
                    builtIn = false,
                    css = o.optString("css", ""),
                    js = o.optString("js", ""),
                    blockHosts = o.optJSONArray("block_hosts")?.toStringList() ?: emptyList()
                )
            } catch (_: Exception) {
                null
            }
        }
        // 2. Userscript (.user.js) or plain JS snippet
        var name = fallbackName.removeSuffix(".user.js").removeSuffix(".js")
        var desc = "Imported JavaScript userscript"
        var version = "1.0.0"
        val matches = mutableListOf<String>()
        Regex("//\\s*@(\\w+)\\s+(.+)").findAll(trimmed).forEach { m ->
            when (m.groupValues[1].lowercase()) {
                "name" -> name = m.groupValues[2].trim()
                "description" -> desc = m.groupValues[2].trim()
                "version" -> version = m.groupValues[2].trim()
                "match", "include" -> matches.add(m.groupValues[2].trim())
            }
        }
        return CrimsonExtension(
            id = "script-" + UUID.randomUUID().toString().take(8),
            name = name,
            version = version,
            description = desc,
            author = "Userscript",
            iconKey = "speed",
            matches = if (matches.isEmpty()) listOf("*") else matches,
            permissions = listOf("scripting"),
            runAt = "document_end",
            enabled = true,
            builtIn = false,
            js = trimmed
        )
    }

    /**
     * Parses a `.zip` extension archive containing a `manifest.json` (Crimson v1 or WebExtension MV2/MV3)
     * plus referenced content script `.js` and `.css` files. Rejects path traversal and oversized entries.
     */
    fun parseZipExtension(input: java.io.InputStream, fallbackName: String = "ZIP Extension"): CrimsonExtension? {
        val maxEntryBytes = 512 * 1024
        val maxTotalBytes = 4 * 1024 * 1024
        var total = 0
        val files = LinkedHashMap<String, String>()
        java.util.zip.ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val rawName = entry.name.replace('\\', '/').trimStart('/')
                    if (rawName.contains("..") || rawName.startsWith('/')) {
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }
                    val ext = rawName.substringAfterLast('.', "").lowercase()
                    if (ext == "json" || ext == "js" || ext == "css") {
                        val buf = java.io.ByteArrayOutputStream()
                        val tmp = ByteArray(4096)
                        var readBytes = 0
                        while (true) {
                            val n = zis.read(tmp)
                            if (n <= 0) break
                            readBytes += n
                            total += n
                            if (readBytes > maxEntryBytes || total > maxTotalBytes) {
                                return null
                            }
                            buf.write(tmp, 0, n)
                        }
                        files[rawName] = String(buf.toByteArray(), Charsets.UTF_8)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val manifestKey = files.keys.firstOrNull { it == "manifest.json" }
            ?: files.keys.firstOrNull { it.endsWith("/manifest.json") }
            ?: return null
        val prefix = if (manifestKey.contains('/')) manifestKey.substringBeforeLast('/') + "/" else ""
        val manifest = try { JSONObject(files[manifestKey] ?: return null) } catch (_: Exception) { return null }

        val name = manifest.optString("name").ifBlank { fallbackName }
        val id = manifest.optString("id").ifBlank {
            name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-') + "-" + UUID.randomUUID().toString().take(4)
        }
        val permissions = mutableListOf<String>()
        manifest.optJSONArray("permissions")?.toStringList()?.let { permissions.addAll(it) }
        manifest.optJSONArray("host_permissions")?.toStringList()?.let { permissions.addAll(it) }

        val matches = mutableListOf<String>()
        manifest.optJSONArray("matches")?.toStringList()?.let { matches.addAll(it) }
        val cssParts = mutableListOf<String>()
        val jsParts = mutableListOf<String>()
        manifest.optString("css").takeIf { it.isNotBlank() }?.let { cssParts.add(it) }
        manifest.optString("js").takeIf { it.isNotBlank() }?.let { jsParts.add(it) }
        var runAt = manifest.optString("run_at", "document_end")

        val contentScripts = manifest.optJSONArray("content_scripts")
        if (contentScripts != null) {
            for (i in 0 until contentScripts.length()) {
                val cs = contentScripts.optJSONObject(i) ?: continue
                cs.optJSONArray("matches")?.toStringList()?.let { matches.addAll(it) }
                if (i == 0 && cs.has("run_at")) runAt = cs.optString("run_at", runAt)
                cs.optJSONArray("css")?.toStringList()?.forEach { rel ->
                    val content = files[prefix + rel.trimStart('/')] ?: files[rel.trimStart('/')]
                    if (!content.isNullOrBlank()) cssParts.add(content)
                }
                cs.optJSONArray("js")?.toStringList()?.forEach { rel ->
                    val content = files[prefix + rel.trimStart('/')] ?: files[rel.trimStart('/')]
                    if (!content.isNullOrBlank()) jsParts.add(content)
                }
            }
        }

        return CrimsonExtension(
            id = id,
            name = name,
            version = manifest.optString("version", "1.0.0"),
            description = manifest.optString("description", "ZIP extension"),
            author = manifest.optString("author", "ZIP Package"),
            iconKey = manifest.optString("icon", "default"),
            matches = matches.distinct().ifEmpty { listOf("*") },
            permissions = permissions.distinct().ifEmpty { listOf("activeTab", "scripting") },
            runAt = runAt,
            enabled = true,
            builtIn = false,
            css = cssParts.joinToString("\n"),
            js = jsParts.joinToString("\n"),
            blockHosts = manifest.optJSONArray("block_hosts")?.toStringList() ?: emptyList()
        )
    }

    fun formatPermissionSummary(ext: CrimsonExtension): String = buildString {
        append("Name: ").append(ext.name).append(" v").append(ext.version).append('\n')
        append("Sites: ").append(ext.matches.joinToString(", ")).append('\n')
        append("Permissions: ").append(ext.permissions.ifEmpty { listOf("none") }.joinToString(", "))
        if (ext.blockHosts.isNotEmpty()) {
            append("\nBlocks hosts: ").append(ext.blockHosts.size)
        }
        if (ext.js.isNotBlank()) {
            append("\n• Can run JavaScript on matching pages")
        }
        if (ext.css.isNotBlank()) {
            append("\n• Can restyle matching pages with CSS")
        }
    }

    private fun JSONArray.toStringList(): List<String> {
        val out = mutableListOf<String>()
        for (i in 0 until length()) {
            val s = optString(i).trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }
}

class ExtensionStore(context: Context) {
    private val file = File(context.filesDir, "crimson_extensions.json")
    private var cache: MutableList<CrimsonExtension>? = null

    fun list(): List<CrimsonExtension> {
        cache?.let { return it.toList() }
        val loaded = loadFromDisk().toMutableList()
        // Ensure built-ins are always present (keeping user's enabled toggle!)
        val byId = loaded.associateBy { it.id }
        val merged = mutableListOf<CrimsonExtension>()
        ExtensionEngine.builtIns().forEach { bi ->
            val existing = byId[bi.id]
            merged.add(if (existing != null) bi.copy(enabled = existing.enabled) else bi)
        }
        loaded.filter { !it.builtIn }.forEach { merged.add(it) }
        cache = merged
        return merged.toList()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val current = list().toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx >= 0) {
            current[idx] = current[idx].copy(enabled = enabled)
            cache = current
            saveToDisk(current)
        }
    }

    fun install(ext: CrimsonExtension) {
        val current = list().toMutableList()
        current.removeAll { it.id == ext.id && !it.builtIn }
        current.add(ext.copy(builtIn = false))
        cache = current
        saveToDisk(current)
    }

    fun remove(id: String) {
        val current = list().toMutableList()
        current.removeAll { it.id == id && !it.builtIn }
        cache = current
        saveToDisk(current)
    }

    fun resetBuiltIns() {
        val custom = list().filter { !it.builtIn }
        val next = (ExtensionEngine.builtIns() + custom).toMutableList()
        cache = next
        saveToDisk(next)
    }

    private fun loadFromDisk(): List<CrimsonExtension> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            val out = mutableListOf<CrimsonExtension>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ext = ExtensionEngine.parseImport(o.toString(), o.optString("name", "Extension")) ?: continue
                out.add(ext.copy(builtIn = o.optBoolean("built_in", false)))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToDisk(items: List<CrimsonExtension>) {
        try {
            val arr = JSONArray()
            items.forEach { e ->
                arr.put(JSONObject().apply {
                    put("id", e.id)
                    put("name", e.name)
                    put("version", e.version)
                    put("description", e.description)
                    put("author", e.author)
                    put("icon", e.iconKey)
                    put("matches", JSONArray(e.matches))
                    put("permissions", JSONArray(e.permissions))
                    put("run_at", e.runAt)
                    put("enabled", e.enabled)
                    put("built_in", e.builtIn)
                    put("css", e.css)
                    put("js", e.js)
                    put("block_hosts", JSONArray(e.blockHosts))
                })
            }
            file.writeText(arr.toString(2))
        } catch (_: Exception) {
        }
    }
}
