package com.contextdev.bloodbrowser.data

import android.content.Context
import android.content.SharedPreferences

class BrowserPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("blood_browser_prefs", Context.MODE_PRIVATE)

    var searchEngine: SearchEngine
        get() = SearchEngine.fromId(prefs.getString("search_engine", SearchEngine.DUCKDUCKGO.id))
        set(v) = prefs.edit().putString("search_engine", v.id).apply()

    var defaultEngine: EngineMode
        get() = EngineMode.fromId(prefs.getString("default_engine", EngineMode.BLOOD.id))
        set(v) = prefs.edit().putString("default_engine", v.id).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.fromId(prefs.getString("theme_mode", ThemeMode.SYSTEM.id))
        set(v) = prefs.edit().putString("theme_mode", v.id).apply()

    var toolbarPosition: ToolbarPosition
        get() = ToolbarPosition.fromId(prefs.getString("toolbar_pos", ToolbarPosition.BOTTOM.id))
        set(v) = prefs.edit().putString("toolbar_pos", v.id).apply()

    var homepage: String
        get() = prefs.getString("homepage", "blood://newtab") ?: "blood://newtab"
        set(v) = prefs.edit().putString("homepage", v).apply()

    var adBlockEnabled: Boolean
        get() = prefs.getBoolean("ad_block", true)
        set(v) = prefs.edit().putBoolean("ad_block", v).apply()

    var javascriptEnabled: Boolean
        get() = prefs.getBoolean("js_enabled", true)
        set(v) = prefs.edit().putBoolean("js_enabled", v).apply()

    var httpsOnly: Boolean
        get() = prefs.getBoolean("https_only", true)
        set(v) = prefs.edit().putBoolean("https_only", v).apply()

    var safeBrowsingEnabled: Boolean
        get() = prefs.getBoolean("safe_browsing", true)
        set(v) = prefs.edit().putBoolean("safe_browsing", v).apply()

    var confirmExternalLinks: Boolean
        get() = prefs.getBoolean("confirm_external", true)
        set(v) = prefs.edit().putBoolean("confirm_external", v).apply()

    var doNotTrack: Boolean
        get() = prefs.getBoolean("dnt", true)
        set(v) = prefs.edit().putBoolean("dnt", v).apply()

    var blockThirdPartyCookies: Boolean
        get() = prefs.getBoolean("block_3p_cookies", true)
        set(v) = prefs.edit().putBoolean("block_3p_cookies", v).apply()

    var forceDarkPages: Boolean
        get() = prefs.getBoolean("force_dark_pages", false)
        set(v) = prefs.edit().putBoolean("force_dark_pages", v).apply()

    var blockPrivateScreenshots: Boolean
        get() = prefs.getBoolean("block_private_shots", true)
        set(v) = prefs.edit().putBoolean("block_private_shots", v).apply()

    var saveData: Boolean
        get() = prefs.getBoolean("save_data", false)
        set(v) = prefs.edit().putBoolean("save_data", v).apply()

    var textZoom: Int
        get() = prefs.getInt("text_zoom", 100).coerceIn(50, 200)
        set(v) = prefs.edit().putInt("text_zoom", v.coerceIn(50, 200)).apply()

    var proxyUrl: String
        get() = prefs.getString("proxy_url", "") ?: ""
        set(v) = prefs.edit().putString("proxy_url", v.trim()).apply()

    var customUserAgent: String
        get() = prefs.getString("custom_ua", "") ?: ""
        set(v) = prefs.edit().putString("custom_ua", v.trim()).apply()

    var allowInsecureTls: Boolean
        get() = prefs.getBoolean("insecure_tls", false)
        set(v) = prefs.edit().putBoolean("insecure_tls", v).apply()

    var totalBlocked: Long
        get() = prefs.getLong("total_blocked", 0L)
        set(v) = prefs.edit().putLong("total_blocked", v).apply()

    var httpsUpgrades: Long
        get() = prefs.getLong("https_upgrades", 0L)
        set(v) = prefs.edit().putLong("https_upgrades", v).apply()

    var pagesLoaded: Long
        get() = prefs.getLong("pages_loaded", 0L)
        set(v) = prefs.edit().putLong("pages_loaded", v).apply()

    var allowlistedHosts: Set<String>
        get() = prefs.getStringSet("adblock_allowlist", emptySet())?.toSet() ?: emptySet()
        set(v) = prefs.edit().putStringSet("adblock_allowlist", v).apply()

    fun isHostAllowlisted(host: String): Boolean =
        allowlistedHosts.contains(host.lowercase())

    fun toggleHostAllowlist(host: String): Boolean {
        val h = host.lowercase()
        val next = allowlistedHosts.toMutableSet()
        val allowlisted = if (next.contains(h)) {
            next.remove(h)
            false
        } else {
            next.add(h)
            true
        }
        allowlistedHosts = next
        return allowlisted
    }

    // --- MCP Agent Server (off by default, loopback only) ---
    var mcpEnabled: Boolean
        get() = prefs.getBoolean("mcp_enabled", false)
        set(v) = prefs.edit().putBoolean("mcp_enabled", v).apply()

    var mcpPort: Int
        get() = prefs.getInt("mcp_port", 9222).coerceIn(1024, 65535)
        set(v) = prefs.edit().putInt("mcp_port", v.coerceIn(1024, 65535)).apply()

    var mcpToken: String
        get() = prefs.getString("mcp_token", "") ?: ""
        set(v) = prefs.edit().putString("mcp_token", v.trim()).apply()

    fun ensureMcpToken(): String {
        val cur = mcpToken
        if (cur.length >= 32) return cur
        val fresh = com.contextdev.bloodbrowser.mcp.McpActionGuard.generateToken(32)
        mcpToken = fresh
        return fresh
    }

    fun regenerateMcpToken(): String {
        val fresh = com.contextdev.bloodbrowser.mcp.McpActionGuard.generateToken(32)
        mcpToken = fresh
        return fresh
    }

    // --- Tab restore ---
    var activeTabId: String
        get() = prefs.getString("active_tab_id", "") ?: ""
        set(v) = prefs.edit().putString("active_tab_id", v).apply()

    // --- Per-site settings (JS, ad-block, camera, location) ---
    var siteSettingsJson: String
        get() = prefs.getString("site_settings_json", "{}") ?: "{}"
        set(v) = prefs.edit().putString("site_settings_json", v).apply()

    fun getSiteSetting(host: String, key: String, default: Boolean): Boolean {
        if (host.isBlank()) return default
        return try {
            val root = org.json.JSONObject(siteSettingsJson)
            val site = root.optJSONObject(host.lowercase()) ?: return default
            if (site.has(key)) site.optBoolean(key, default) else default
        } catch (_: Exception) {
            default
        }
    }

    fun setSiteSetting(host: String, key: String, value: Boolean) {
        if (host.isBlank()) return
        val h = host.lowercase()
        val root = try { org.json.JSONObject(siteSettingsJson) } catch (_: Exception) { org.json.JSONObject() }
        val site = root.optJSONObject(h) ?: org.json.JSONObject()
        site.put(key, value)
        root.put(h, site)
        siteSettingsJson = root.toString()
        if (key == "adblock") {
            val next = allowlistedHosts.toMutableSet()
            if (!value) next.add(h) else next.remove(h)
            allowlistedHosts = next
        }
    }

    fun clearSiteSettings(host: String) {
        if (host.isBlank()) return
        val root = try { org.json.JSONObject(siteSettingsJson) } catch (_: Exception) { org.json.JSONObject() }
        root.remove(host.lowercase())
        siteSettingsJson = root.toString()
    }

    // --- Auto-updating ad-block list ---
    var adBlockLastUpdatedMs: Long
        get() = prefs.getLong("adblock_updated_ms", 0L)
        set(v) = prefs.edit().putLong("adblock_updated_ms", v).apply()

    var adBlockRemoteCount: Int
        get() = prefs.getInt("adblock_remote_count", 0)
        set(v) = prefs.edit().putInt("adblock_remote_count", v).apply()

    var adBlockAutoUpdate: Boolean
        get() = prefs.getBoolean("adblock_auto_update", true)
        set(v) = prefs.edit().putBoolean("adblock_auto_update", v).apply()

    // --- Encrypted Sync ---
    var syncEnabled: Boolean
        get() = prefs.getBoolean("sync_enabled", false)
        set(v) = prefs.edit().putBoolean("sync_enabled", v).apply()

    var syncLastAtMs: Long
        get() = prefs.getLong("sync_last_ms", 0L)
        set(v) = prefs.edit().putLong("sync_last_ms", v).apply()

    // --- Password autofill prompt toggle ---
    var passwordAutofillEnabled: Boolean
        get() = prefs.getBoolean("pw_autofill", true)
        set(v) = prefs.edit().putBoolean("pw_autofill", v).apply()

    fun resolveInputToUrl(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return "blood://newtab"
        if (text.startsWith("http://", true) ||
            text.startsWith("https://", true) ||
            text.startsWith("about:", true) ||
            text.startsWith("data:", true) ||
            text.startsWith("blood://", true)
        ) {
            if (httpsOnly && text.startsWith("http://", true) && !isLocalHost(text)) {
                httpsUpgrades += 1
                return "https://" + text.substring(7)
            }
            return text
        }
        val looksLikeHost = !text.contains(' ') &&
            (text.contains('.') || text.startsWith("localhost", true) || text.startsWith("127."))
        if (looksLikeHost) {
            val scheme = if (isLocalHost(text) && !httpsOnly) "http://" else "https://"
            return scheme + text
        }
        val encoded = java.net.URLEncoder.encode(text, "UTF-8")
        return searchEngine.urlTemplate.replace("%s", encoded)
    }

    private fun isLocalHost(text: String): Boolean {
        val cleaned = text.removePrefix("http://").removePrefix("https://").lowercase()
        return cleaned.startsWith("localhost") || cleaned.startsWith("127.") || cleaned.startsWith("10.")
    }
}
