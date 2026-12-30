package com.contextdev.bloodbrowser.engine

import java.net.URI

data class SafetyCheck(
    val isSafe: Boolean,
    val reason: String = "",
    val severity: String = "low"
)

/**
 * Lightweight on-device Safe Browsing & phishing guard for Crimson Browser.
 * Runs locally with zero cloud telemetry before navigating in either Blood or WebView engine.
 */
object SafeBrowsingGuard {
    private val suspiciousSchemes = setOf("javascript", "vbscript", "file", "content")
    private val riskyTlds = setOf(".zip", ".mov", ".tk", ".ml", ".ga", ".cf", ".gq")
    private val malwareExtensions = setOf(".exe", ".scr", ".bat", ".cmd", ".ps1", ".vbs", ".msi")

    fun checkUrl(rawUrl: String, enabled: Boolean = true): SafetyCheck {
        if (!enabled || rawUrl.isBlank() || rawUrl.startsWith("blood://") || rawUrl == "about:blank") {
            return SafetyCheck(true)
        }
        val trimmed = rawUrl.trim()
        val colon = trimmed.indexOf(':')
        if (colon > 0) {
            val scheme = trimmed.substring(0, colon).lowercase()
            if (suspiciousSchemes.contains(scheme)) {
                return SafetyCheck(
                    isSafe = false,
                    reason = "Blocked potentially dangerous URL scheme: $scheme://",
                    severity = "high"
                )
            }
        }
        val uri = try { URI(trimmed) } catch (_: Exception) { return SafetyCheck(true) }
        val host = uri.host?.lowercase().orEmpty()
        val userInfo = uri.rawUserInfo.orEmpty()
        val path = uri.path?.lowercase().orEmpty()

        // Classic credential-in-URL phishing (e.g. https://paypal.com@evil.example/)
        if (userInfo.isNotEmpty() && !host.startsWith("127.") && host != "localhost") {
            return SafetyCheck(
                isSafe = false,
                reason = "This URL embeds login info before '@' which is commonly used for phishing (actual host: $host).",
                severity = "high"
            )
        }
        // Punycode IDN homograph warning
        if (host.contains("xn--")) {
            return SafetyCheck(
                isSafe = false,
                reason = "This domain uses internationalized punycode ($host), which can imitate legitimate websites.",
                severity = "medium"
            )
        }
        // Direct executable download warning
        if (malwareExtensions.any { path.endsWith(it) }) {
            return SafetyCheck(
                isSafe = false,
                reason = "This link points directly to an executable file ($path).",
                severity = "medium"
            )
        }
        // Unencrypted public IP address warning
        if (uri.scheme?.equals("http", true) == true &&
            host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) &&
            !host.startsWith("127.") && !host.startsWith("10.") && !host.startsWith("192.168.")
        ) {
            return SafetyCheck(
                isSafe = false,
                reason = "Unencrypted HTTP connection to a raw public IP address ($host).",
                severity = "medium"
            )
        }
        // High-abuse TLD combined with security-sensitive keywords
        if (riskyTlds.any { host.endsWith(it) } &&
            (host.contains("login") || host.contains("bank") || host.contains("verify") || host.contains("wallet"))
        ) {
            return SafetyCheck(
                isSafe = false,
                reason = "Suspicious domain combination ($host) commonly associated with phishing.",
                severity = "high"
            )
        }
        return SafetyCheck(true)
    }

    fun isExternalScheme(url: String): Boolean {
        val lower = url.lowercase()
        return !(lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("about:") ||
            lower.startsWith("data:") ||
            lower.startsWith("blood://"))
    }
}
