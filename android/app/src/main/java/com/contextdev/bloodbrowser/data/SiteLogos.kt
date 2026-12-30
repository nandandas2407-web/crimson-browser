package com.contextdev.bloodbrowser.data

import androidx.annotation.DrawableRes
import com.contextdev.bloodbrowser.R
import java.net.URI

/**
 * Maps known website URLs/domains to distinct crisp SVG vector brand logos
 * so every Speed Dial shortcut and Recent Site entry shows its own recognizable mark.
 */
object SiteLogos {

    @DrawableRes
    fun forUrl(url: String): Int {
        val host = extractHost(url)
        return when {
            host.contains("blood-lang.org") -> R.drawable.logo_blood_lang
            host.contains("github.com") || host.contains("github.io") -> R.drawable.logo_github
            host.contains("example.com") || host.contains("example.org") -> R.drawable.logo_example
            host.contains("wikipedia.org") -> R.drawable.logo_wikipedia
            host.contains("ycombinator.com") -> R.drawable.logo_hackernews
            host.contains("duckduckgo.com") -> R.drawable.logo_duckduckgo
            host.contains("developer.mozilla.org") || host.contains("mozilla.org") -> R.drawable.logo_mdn
            host.contains("context.dev") -> R.drawable.logo_context
            host.contains("google.") -> R.drawable.logo_google
            host.contains("youtube.com") || host.contains("youtu.be") -> R.drawable.logo_youtube
            host.contains("reddit.com") -> R.drawable.logo_reddit
            host.contains("stackoverflow.com") -> R.drawable.logo_stackoverflow
            url.startsWith("blood://") -> R.drawable.logo_blood_lang
            else -> R.drawable.ic_globe
        }
    }

    fun isColoredBrandLogo(url: String): Boolean {
        return forUrl(url) != R.drawable.ic_globe
    }

    fun extractHost(raw: String): String {
        return try {
            val normalized = if (raw.contains("://")) raw else "https://$raw"
            (URI(normalized).host ?: raw).lowercase().removePrefix("www.")
        } catch (_: Exception) {
            raw.lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/').removePrefix("www.")
        }
    }
}
