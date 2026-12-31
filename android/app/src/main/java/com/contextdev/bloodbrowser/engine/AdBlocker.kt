package com.contextdev.bloodbrowser.engine

import android.net.Uri

object AdBlocker {
    // Curated compact list of high-volume ad, analytics, and tracker domains.
    // Passed to Blood Browser's native `net.Config.block_hosts` AND checked in WebView.
    val blockedHosts: List<String> = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "ads.google.com",
        "adnxs.com",
        "adsrvr.org",
        "advertising.com",
        "adroll.com",
        "criteo.com",
        "criteo.net",
        "taboola.com",
        "outbrain.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "amazon-adsystem.com",
        "scorecardresearch.com",
        "quantserve.com",
        "hotjar.com",
        "mixpanel.com",
        "segment.io",
        "segment.com",
        "amplitude.com",
        "clarity.ms",
        "bat.bing.com",
        "connect.facebook.net",
        "pixel.facebook.com",
        "analytics.twitter.com",
        "ads-twitter.com",
        "analytics.tiktok.com",
        "mc.yandex.ru",
        "chartbeat.com",
        "chartbeat.net",
        "newrelic.com",
        "nr-data.net",
        "bugsnag.com",
        "sentry.io",
        "branch.io",
        "appsflyer.com",
        "adjust.com",
        "moatads.com",
        "zedo.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "revcontent.com",
        "mgid.com",
        "media.net",
        "demdex.net",
        "omtrdc.net",
        "bluekai.com",
        "krxd.net",
        "exelator.com",
        "tapad.com",
        "rlcdn.com",
        "agkn.com",
        "dotomi.com",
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
        "unityads.unity3d.com",
        "ironsrc.com",
        "applovin.com",
        "coinhive.com",
        "coin-hive.com",
        "cryptoloot.pro",
        "jsecoin.com",
        "minero.cc",
        "webminepool.com",
        "fingerprintjs.com",
        "fpjs.io",
        "fullstory.com",
        "mouseflow.com",
        "crazyegg.com",
        "heapanalytics.com",
        "logrocket.io",
        "luckyorange.com",
        "smartlook.com",
        "pardot.com",
        "marketo.net",
        "hubspot.com",
        // Expanded high-volume ad, telemetry, and fingerprinting domains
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
        "cdn.mxpnl.com",
        "api.mixpanel.com",
        "static.hotjar.com",
        "script.hotjar.com",
        "cdn.segment.com",
        "api.segment.io",
        "cdn.amplitude.com",
        "api.amplitude.com",
        "bat.r.msn.com",
        "c.bing.com",
        "c.msn.com",
        "telemetry.microsoft.com",
        "vortex.data.microsoft.com",
        "metrics.icloud.com",
        "securemetrics.apple.com",
        "adserver.adtech.de",
        "adsafeprotected.com",
        "doubleverify.com",
        "iasds01.com",
        "mookie1.com",
        "everesttech.net",
        "adform.net",
        "adsymptotic.com",
        "crwdcntrl.net",
        "eyeota.net",
        "imrworldwide.com",
        "narrativ.com",
        "nativo.com",
        "onetag-sys.com",
        "outbrainimg.com",
        "pixel.quantserve.com",
        "serving-sys.com",
        "sitescout.com",
        "stickyadstv.com",
        "tribalfusion.com",
        "undertone.com",
        "viglink.com",
        "skimresources.com",
        "adcolony.com",
        "vungle.com",
        "chartboost.com",
        "mopub.com",
        "inmobi.com",
        "fyber.com",
        "tapjoy.com",
        "kargo.com",
        "gumgum.com",
        "dianomi.com",
        "connatix.com",
        "jwpltx.com",
        "innovid.com",
        "braze.com",
        "appboy.com",
        "clevertap.com",
        "moengage.com",
        "onesignal.com",
        "leanplum.com",
        "intercom.io",
        "drift.com",
        "zendesk.com"
    )

    private val baseBlockedSet = blockedHosts.toHashSet()
    @Volatile
    private var dynamicBlockedSet: Set<String> = emptySet()

    fun extraCount(): Int = dynamicBlockedSet.size

    fun allBlockedHosts(maxCount: Int = 5000): List<String> =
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

    /** Fetches and merges a compact EasyList / hosts blocklist into app cache. */
    fun loadCachedList(context: android.content.Context) {
        try {
            val f = java.io.File(context.filesDir, "adblock_extra.txt")
            if (f.exists()) {
                setDynamicHosts(parseFilterList(f.readText()))
            }
        } catch (_: Exception) {
        }
    }

    fun updateRemoteList(
        context: android.content.Context,
        sourceUrl: String = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext"
    ): Int {
        return try {
            val conn = (java.net.URL(sourceUrl).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 12000
                setRequestProperty("User-Agent", "CrimsonBrowser/1.2")
            }
            if (conn.responseCode !in 200..299) return 0
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val parsed = parseFilterList(text)
            if (parsed.isNotEmpty()) {
                val f = java.io.File(context.filesDir, "adblock_extra.txt")
                f.writeText(parsed.joinToString("\n"))
                setDynamicHosts(parsed)
            }
            parsed.size
        } catch (_: Exception) {
            0
        }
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

    fun shouldBlockUrl(url: String?, pageHost: String?, enabled: Boolean, allowlisted: Set<String>): Boolean {
        if (!enabled || url.isNullOrBlank()) return false
        if (pageHost != null && allowlisted.contains(pageHost.lowercase())) return false
        val host = extractHost(url)
        return isBlockedHost(host)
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
