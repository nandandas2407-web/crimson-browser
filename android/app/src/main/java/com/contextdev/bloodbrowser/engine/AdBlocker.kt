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
        "hubspot.com"
    )

    private val blockedSet = blockedHosts.toHashSet()

    fun isBlockedHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        var current = host.lowercase().trimEnd('.')
        while (current.isNotEmpty()) {
            if (blockedSet.contains(current)) return true
            val dot = current.indexOf('.')
            if (dot < 0) break
            current = current.substring(dot + 1)
        }
        return false
    }

    fun shouldBlockUrl(url: String?, pageHost: String?, enabled: Boolean, allowlisted: Set<String>): Boolean {
        if (!enabled || url.isNullOrBlank()) return false
        if (pageHost != null && allowlisted.contains(pageHost.lowercase())) return false
        val host = try { Uri.parse(url).host } catch (_: Exception) { null }
        return isBlockedHost(host)
    }

    fun extractHost(url: String?): String? =
        if (url.isNullOrBlank()) null
        else try { Uri.parse(url).host?.lowercase() } catch (_: Exception) { null }
}
