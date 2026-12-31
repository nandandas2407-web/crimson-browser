package com.contextdev.bloodbrowser.engine

import android.net.Uri

object AdBlocker {
    // High-volume ad, analytics, tracker, and cryptominer domains.
    // Core list stays compact so Blood worker CLI config never approaches Linux MAX_ARG_STRLEN
    // and Blood's linear host_in_list() remains fast. WebView uses the full O(1) HashSet below.
    val blockedHosts: List<String> = listOf(
        // Google / YouTube ads & tracking (preserves core video playback & search)
        "doubleclick.net",
        "static.doubleclick.net",
        "pubads.g.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "cm.g.doubleclick.net",
        "stats.g.doubleclick.net",
        "googlesyndication.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "ade.googlesyndication.com",
        "googleadservices.com",
        "partner.googleadservices.com",
        "pagead.l.google.com",
        "adservice.google.com",
        "ads.google.com",
        "ads.youtube.com",
        "ad.youtube.com",
        "imasdk.googleapis.com",
        "2mdn.net",
        "admob.com",
        "fundingchoicesmessages.google.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        // Major ad networks & mobile pop/redirect networks
        "adnxs.com",
        "adsrvr.org",
        "advertising.com",
        "adroll.com",
        "criteo.com",
        "criteo.net",
        "taboola.com",
        "taboolasyndication.com",
        "outbrain.com",
        "outbrainimg.com",
        "widgets.outbrain.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "amazon-adsystem.com",
        "moatads.com",
        "zedo.com",
        "popads.net",
        "popcash.net",
        "popunder.net",
        "propellerads.com",
        "propellerclick.com",
        "exoclick.com",
        "exosrv.com",
        "syndication.exoclick.com",
        "tsyndicate.com",
        "magsrv.com",
        "realsrv.com",
        "onclkds.com",
        "adsterra.com",
        "monetag.com",
        "hilltopads.com",
        "clickadu.com",
        "admaven.com",
        "yllix.com",
        "bidvertiser.com",
        "infolinks.com",
        "revcontent.com",
        "mgid.com",
        "media.net",
        "carbonads.net",
        "buysellads.com",
        "bidswitch.net",
        "smartadserver.com",
        "sharethrough.com",
        "triplelift.com",
        "indexww.com",
        "33across.com",
        "yieldmo.com",
        "teads.tv",
        "spotxchange.com",
        "flashtalking.com",
        "mathtag.com",
        "turn.com",
        "contextweb.com",
        "lijit.com",
        "sovrn.com",
        "adserver.adtech.de",
        "adsafeprotected.com",
        "doubleverify.com",
        "iasds01.com",
        "mookie1.com",
        "everesttech.net",
        "adform.net",
        "adsymptotic.com",
        "serving-sys.com",
        "sitescout.com",
        "stickyadstv.com",
        "tribalfusion.com",
        "undertone.com",
        "viglink.com",
        "skimresources.com",
        "kargo.com",
        "gumgum.com",
        "dianomi.com",
        "connatix.com",
        "innovid.com",
        "nativo.com",
        "narrativ.com",
        "onetag-sys.com",
        // Mobile ad SDKs
        "unityads.unity3d.com",
        "ironsrc.com",
        "applovin.com",
        "adcolony.com",
        "vungle.com",
        "chartboost.com",
        "mopub.com",
        "inmobi.com",
        "fyber.com",
        "tapjoy.com",
        // Trackers, analytics, telemetry & fingerprinting
        "scorecardresearch.com",
        "quantserve.com",
        "pixel.quantserve.com",
        "hotjar.com",
        "static.hotjar.com",
        "script.hotjar.com",
        "mixpanel.com",
        "cdn.mxpnl.com",
        "api.mixpanel.com",
        "segment.io",
        "api.segment.io",
        "segment.com",
        "cdn.segment.com",
        "amplitude.com",
        "cdn.amplitude.com",
        "api.amplitude.com",
        "clarity.ms",
        "bat.bing.com",
        "bat.r.msn.com",
        "c.bing.com",
        "c.msn.com",
        "telemetry.microsoft.com",
        "vortex.data.microsoft.com",
        "metrics.icloud.com",
        "securemetrics.apple.com",
        "connect.facebook.net",
        "pixel.facebook.com",
        "an.facebook.com",
        "tr.facebook.com",
        "analytics.twitter.com",
        "ads-twitter.com",
        "analytics.tiktok.com",
        "mc.yandex.ru",
        "chartbeat.com",
        "chartbeat.net",
        "newrelic.com",
        "nr-data.net",
        "bugsnag.com",
        "branch.io",
        "appsflyer.com",
        "adjust.com",
        "demdex.net",
        "omtrdc.net",
        "bluekai.com",
        "krxd.net",
        "exelator.com",
        "tapad.com",
        "rlcdn.com",
        "agkn.com",
        "dotomi.com",
        "crwdcntrl.net",
        "eyeota.net",
        "imrworldwide.com",
        "ads.yahoo.com",
        "analytics.yahoo.com",
        "gemini.yahoo.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "snap.licdn.com",
        "tr.snapchat.com",
        "sc-static.net",
        "ct.pinterest.com",
        "analytics.pinterest.com",
        "ads.reddit.com",
        "alb.reddit.com",
        "pixel.redditmedia.com",
        "events.redditmedia.com",
        "ads.spotify.com",
        "log.spotify.com",
        "pixel.wp.com",
        "stats.wp.com",
        "jwpltx.com",
        "braze.com",
        "appboy.com",
        "clevertap.com",
        "moengage.com",
        "onesignal.com",
        "leanplum.com",
        "pardot.com",
        "marketo.net",
        "fingerprintjs.com",
        "fpjs.io",
        "fullstory.com",
        "mouseflow.com",
        "crazyegg.com",
        "heapanalytics.com",
        "logrocket.io",
        "luckyorange.com",
        "smartlook.com",
        // Cryptominers
        "coinhive.com",
        "coin-hive.com",
        "cryptoloot.pro",
        "jsecoin.com",
        "minero.cc",
        "webminepool.com"
    )

    // URL path patterns used for first-party or proxied ad/tracking payloads.
    private val blockedPathRegex = Regex(
        """(/pagead/|/aclk\?|/adsbygoogle(\.min)?\.js|/gpt/pubads|/adservice/|/adserver/|/doubleclick/|/taboola/|/outbrain/|/popunder(\.min)?\.js|/ads/ga-audiences|/beacon/ad)""",
        RegexOption.IGNORE_CASE
    )

    /** Cosmetic CSS injected into WebView pages to collapse empty/blocked ad boxes. */
    const val cosmeticHideCss: String =
        "ins.adsbygoogle," +
            "[id^=\"div-gpt-ad\"]," +
            "[id^=\"google_ads_iframe\"]," +
            "[data-ad-slot]," +
            "[data-google-query-id]," +
            "[id^=\"taboola-\"]," +
            ".taboola-container," +
            ".OUTBRAIN," +
            ".outbrain," +
            ".mgid," +
            ".ad-container," +
            ".ad-banner," +
            ".ad-slot," +
            ".ad-wrapper," +
            ".sponsored-ad," +
            ".native-ad," +
            "iframe[src*=\"doubleclick\"]," +
            "iframe[src*=\"googlesyndication\"]," +
            "iframe[src*=\"taboola\"]," +
            "iframe[src*=\"outbrain\"]" +
            "{display:none!important;visibility:hidden!important;height:0!important;min-height:0!important;max-height:0!important;overflow:hidden!important;}"

    val cosmeticHideJs: String by lazy {
        val escaped = cosmeticHideCss.replace("\\", "\\\\").replace("'", "\\'")
        "(function(){try{var id='crimson-cosmetic-adblock';if(document.getElementById(id))return;" +
            "var s=document.createElement('style');s.id=id;s.textContent='$escaped';" +
            "(document.head||document.documentElement).appendChild(s);}catch(_){}})();"
    }

    private val baseBlockedSet = blockedHosts.toHashSet()
    @Volatile
    private var dynamicBlockedSet: Set<String> = emptySet()

    fun extraCount(): Int = dynamicBlockedSet.size

    fun totalRuleCount(): Int = (baseBlockedSet.size + dynamicBlockedSet.size)

    /**
     * Compact domain list strictly capped for Blood worker `argv[1]` JSON so ProcessBuilder
     * stays well under Linux MAX_ARG_STRLEN (128 KB) and linear host_in_list() remains fast.
     */
    fun bloodCoreBlockedHosts(maxCount: Int = 240): List<String> =
        blockedHosts.take(maxCount)

    fun allBlockedHosts(maxCount: Int = 25000): List<String> =
        (blockedHosts + dynamicBlockedSet).distinct().take(maxCount)

    fun setDynamicHosts(hosts: Collection<String>) {
        dynamicBlockedSet = hosts
            .map { it.trim().lowercase().trimEnd('.') }
            .filter { it.contains('.') && !it.startsWith('#') }
            .toHashSet()
    }

    /** Parses hosts-file lines (`0.0.0.0 example.com`), EasyList (`||example.com^`), or bare domains. */
    fun parseFilterList(raw: String, maxDomains: Int = 25000): Set<String> {
        val out = LinkedHashSet<String>()
        raw.lineSequence().forEach { line ->
            if (out.size >= maxDomains) return@forEach
            val t = line.trim()
            if (t.isEmpty() || t.startsWith('#') || t.startsWith('!') || t.startsWith('[')) return@forEach
            val domain = when {
                t.startsWith("||") -> {
                    val rest = t.removePrefix("||")
                    val end = rest.indexOfAny(charArrayOf('^', '/', '$', '*'))
                    val cand = if (end >= 0) rest.substring(0, end) else rest
                    cand.lowercase()
                }
                t.startsWith("0.0.0.0 ") || t.startsWith("127.0.0.1 ") -> {
                    t.substringAfter(' ').substringBefore('#').trim().lowercase()
                }
                t.contains(' ') -> {
                    val parts = t.split(Regex("\\s+"))
                    if (parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1")) {
                        parts[1].lowercase()
                    } else ""
                }
                else -> t.lowercase()
            }
            if (domain.length in 4..253 &&
                domain.contains('.') &&
                !domain.contains('/') &&
                !domain.contains('*') &&
                !domain.startsWith('.') &&
                domain != "localhost" &&
                domain != "broadcasthost"
            ) {
                out.add(domain)
            }
        }
        return out
    }

    /** Loads cached remote filter list into the O(1) WebView HashSet. */
    fun loadCachedList(context: android.content.Context) {
        try {
            val f = java.io.File(context.filesDir, "adblock_extra.txt")
            if (f.exists()) {
                setDynamicHosts(parseFilterList(f.readText()))
            }
        } catch (_: Exception) {
        }
    }

    private val defaultFilterSources = listOf(
        "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
        "https://adaway.org/hosts.txt"
    )

    fun updateRemoteList(
        context: android.content.Context,
        sourceUrl: String? = null
    ): Int {
        val urls = if (sourceUrl.isNullOrBlank()) defaultFilterSources else listOf(sourceUrl)
        val merged = LinkedHashSet<String>()
        for (url in urls) {
            try {
                val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 12000
                    setRequestProperty("User-Agent", "CrimsonBrowser/1.2")
                }
                if (conn.responseCode in 200..299) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    merged.addAll(parseFilterList(text, maxDomains = 25000 - merged.size))
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
            if (merged.size >= 25000) break
        }
        if (merged.isNotEmpty()) {
            try {
                val tmp = java.io.File(context.filesDir, "adblock_extra.txt.tmp")
                val target = java.io.File(context.filesDir, "adblock_extra.txt")
                tmp.writeText(merged.joinToString("\n"))
                if (!tmp.renameTo(target)) {
                    target.writeText(merged.joinToString("\n"))
                    tmp.delete()
                }
            } catch (_: Exception) {
            }
            setDynamicHosts(merged)
        }
        return merged.size
    }

    fun isBlockedHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        var current = host.lowercase().trimEnd('.')
        val extra = dynamicBlockedSet
        while (current.isNotEmpty()) {
            if (baseBlockedSet.contains(current) || extra.contains(current)) return true
            val dot = current.indexOf('.')
            if (dot < 0) break
            current = current.substring(dot + 1)
        }
        return false
    }

    fun isBlockedAdPath(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return blockedPathRegex.containsMatchIn(url)
    }

    /** Preferred check for WebView shouldInterceptRequest — never blocks intentional main-frame loads. */
    fun shouldBlockRequest(
        url: String?,
        pageHost: String?,
        isMainFrame: Boolean,
        enabled: Boolean,
        allowlisted: Set<String>
    ): Boolean {
        if (!enabled || isMainFrame || url.isNullOrBlank()) return false
        if (!pageHost.isNullOrBlank() && allowlisted.contains(pageHost.lowercase().trimEnd('.'))) return false
        val host = extractHost(url)
        if (isBlockedHost(host)) return true
        return isBlockedAdPath(url)
    }

    fun shouldBlockUrl(url: String?, pageHost: String?, enabled: Boolean, allowlisted: Set<String>): Boolean {
        return shouldBlockRequest(url, pageHost, isMainFrame = false, enabled = enabled, allowlisted = allowlisted)
    }

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            Uri.parse(url).host?.lowercase()
        } catch (_: Exception) {
            // Pure-JVM fallback when android.net.Uri is not mocked
            try { java.net.URI(url).host?.lowercase() } catch (_: Exception) { null }
        }
    }
}
