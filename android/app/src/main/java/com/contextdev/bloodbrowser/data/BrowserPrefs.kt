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
