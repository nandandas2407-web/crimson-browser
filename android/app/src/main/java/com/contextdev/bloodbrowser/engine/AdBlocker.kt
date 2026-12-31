package com.contextdev.bloodbrowser.engine

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Filter engine powered by official gorhill/uBlock (uAssetsCDN) filter lists:
 * - uBlock filters – Ads, Privacy, Badware, Quick fixes
 * - EasyList & EasyPrivacy (from uAssetsCDN)
 * - Peter Lowe's Ad & tracking list
 *
 * WebView checks the full O(1) HashSet (~30,000+ domains, 3p-only rules, @@|| exceptions,
 * URL path patterns, and cosmetic CSS hiding). Blood worker receives a compact hot list
 * (`bloodCoreBlockedHosts`, <5 KB JSON) so ProcessBuilder stays well under Linux MAX_ARG_STRLEN.
 */
object AdBlocker {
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

    private val safeNeverBlock = setOf(
        "github.com", "duckduckgo.com", "google.com", "youtube.com", "youtu.be",
        "android.com", "wikipedia.org", "reddit.com", "twitter.com", "x.com",
        "instagram.com", "facebook.com", "whatsapp.com", "netlify.app",
        "cloudflare.com", "jsdelivr.net", "googleapis.com", "gstatic.com",
        "localhost", "broadcasthost"
    )

    private val blockedPathRegex = Regex(
        """(/pagead/|/aclk\?|/adsbygoogle(\.min)?\.js|/gpt/pubads|/adservice/|/adserver/|/doubleclick/|/taboola/|/outbrain/|/popunder(\.min)?\.js|/ads/ga-audiences|/beacon/ad)""",
        RegexOption.IGNORE_CASE
    )

    const val defaultCosmeticCss: String =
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

    @Volatile
    private var bundledCosmeticCss: String = ""

    val cosmeticHideCss: String
        get() = if (bundledCosmeticCss.isNotBlank()) "$defaultCosmeticCss\n$bundledCosmeticCss" else defaultCosmeticCss

    val cosmeticHideJs: String
        get() {
            val escaped = cosmeticHideCss.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ").replace("\r", " ")
            return "(function(){try{var id='crimson-ublock-cosmetic';if(document.getElementById(id))return;" +
                "var s=document.createElement('style');s.id=id;s.textContent='$escaped';" +
                "(document.head||document.documentElement).appendChild(s);}catch(_){}})();"
        }

    private val baseBlockedSet = blockedHosts.toHashSet()
    @Volatile private var dynamicBlockedSet: Set<String> = emptySet()
    @Volatile private var thirdPartyBlockedSet: Set<String> = emptySet()
    @Volatile private var exceptionSet: Set<String> = emptySet()

    // Official gorhill/uBlock Origin uAssetsCDN filter endpoints
    val uBlockFilterSources: List<String> = listOf(
        "https://ublockorigin.github.io/uAssetsCDN/filters/filters.min.txt",
        "https://ublockorigin.github.io/uAssetsCDN/filters/privacy.min.txt",
        "https://ublockorigin.github.io/uAssetsCDN/filters/badware.min.txt",
        "https://ublockorigin.github.io/uAssetsCDN/filters/quick-fixes.min.txt",
        "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext"
    )

    fun extraCount(): Int = dynamicBlockedSet.size + thirdPartyBlockedSet.size
    fun exceptionCount(): Int = exceptionSet.size
    fun totalRuleCount(): Int = baseBlockedSet.size + dynamicBlockedSet.size + thirdPartyBlockedSet.size

    fun bloodCoreBlockedHosts(maxCount: Int = 240): List<String> = blockedHosts.take(maxCount)

    fun allBlockedHosts(maxCount: Int = 25000): List<String> =
        (blockedHosts + dynamicBlockedSet).distinct().take(maxCount)

    fun setDynamicHosts(hosts: Collection<String>) {
        dynamicBlockedSet = hosts
            .map { it.trim().lowercase().trimEnd('.') }
            .filter { it.contains('.') && !it.startsWith('#') && !safeNeverBlock.contains(it) }
            .toHashSet()
    }

    fun setThirdPartyHosts(hosts: Collection<String>) {
        thirdPartyBlockedSet = hosts
            .map { it.trim().lowercase().trimEnd('.') }
            .filter { it.contains('.') && !it.startsWith('#') && !safeNeverBlock.contains(it) }
            .toHashSet()
    }

    fun setExceptionHosts(hosts: Collection<String>) {
        exceptionSet = hosts
            .map { it.trim().lowercase().trimEnd('.') }
            .filter { it.contains('.') }
            .toHashSet()
    }

    data class ParsedUBlockList(
        val domains: Set<String>,
        val thirdPartyDomains: Set<String>,
        val exceptions: Set<String>
    )

    /** Parses uBlock Origin / ABP rules (`||domain^`, `$3p`, `@@||domain^`), hosts files, or bare domains. */
    fun parseUBlockFilterList(raw: String, maxDomains: Int = 30000): ParsedUBlockList {
        val domains = LinkedHashSet<String>()
        val tpDomains = LinkedHashSet<String>()
        val exceptions = LinkedHashSet<String>()
        raw.lineSequence().forEach { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith('#') || t.startsWith('!') || t.startsWith('[')) return@forEach
            if (t.contains("##") || t.contains("#@#") || t.contains("#?#")) return@forEach
            when {
                t.startsWith("@@||") -> {
                    val rest = t.removePrefix("@@||")
                    val opts = rest.substringAfter('$', "").lowercase()
                    if (opts.contains("domain=") || opts.contains("badfilter") || opts.contains("document")) return@forEach
                    val end = rest.indexOfAny(charArrayOf('^', '/', '$', '*'))
                    val cand = cleanDomain(if (end >= 0) rest.substring(0, end) else rest)
                    if (cand != null) exceptions.add(cand)
                }
                t.startsWith("||") -> {
                    if (domains.size + tpDomains.size >= maxDomains) return@forEach
                    val rest = t.removePrefix("||")
                    val dollar = rest.indexOf('$')
                    val body = if (dollar >= 0) rest.substring(0, dollar) else rest
                    val opts = if (dollar >= 0) rest.substring(dollar + 1).lowercase() else ""
                    if (opts.contains("domain=") || opts.contains("badfilter") ||
                        opts.contains("redirect=") || opts.contains("csp=") || opts.contains("removeparam=")
                    ) return@forEach
                    if (body.endsWith("^") && !body.contains('/')) {
                        val cand = cleanDomain(body.dropLast(1))
                        if (cand != null && !safeNeverBlock.contains(cand)) {
                            if (opts.contains("3p") || opts.contains("third-party")) tpDomains.add(cand)
                            else domains.add(cand)
                        }
                    }
                }
                t.startsWith("0.0.0.0 ") || t.startsWith("127.0.0.1 ") -> {
                    if (domains.size >= maxDomains) return@forEach
                    val cand = cleanDomain(t.substringAfter(' ').substringBefore('#'))
                    if (cand != null && !safeNeverBlock.contains(cand)) domains.add(cand)
                }
                t.contains(' ') -> {
                    if (domains.size >= maxDomains) return@forEach
                    val parts = t.split(Regex("\\s+"))
                    if (parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1")) {
                        val cand = cleanDomain(parts[1])
                        if (cand != null && !safeNeverBlock.contains(cand)) domains.add(cand)
                    }
                }
                else -> {
                    if (domains.size >= maxDomains) return@forEach
                    val cand = cleanDomain(t)
                    if (cand != null && !safeNeverBlock.contains(cand)) domains.add(cand)
                }
            }
        }
        return ParsedUBlockList(domains, tpDomains, exceptions)
    }

    fun parseFilterList(raw: String, maxDomains: Int = 25000): Set<String> =
        parseUBlockFilterList(raw, maxDomains).domains

    private fun cleanDomain(raw: String): String? {
        val d = raw.trim().lowercase().trimEnd('.')
        if (d.length !in 4..253) return null
        if (!d.contains('.') || d.contains('/') || d.contains('*') || d.contains(' ') || d.contains(':')) return null
        if (d.startsWith('.') || d.startsWith('-')) return null
        if (d == "localhost" || d == "broadcasthost") return null
        return d
    }

    /** Loads offline bundled gorhill/uBlock assets first, then overlays cached remote updates. */
    fun loadCachedList(context: Context) {
        val mergedDomains = HashSet<String>()
        val mergedTp = HashSet<String>()
        val mergedEx = HashSet<String>()
        try {
            val am = context.assets
            runCatching {
                am.open("ublock/ublock_domains.txt").bufferedReader().useLines { lines ->
                    lines.forEach { l -> cleanDomain(l)?.let { mergedDomains.add(it) } }
                }
            }
            runCatching {
                am.open("ublock/ublock_3p_domains.txt").bufferedReader().useLines { lines ->
                    lines.forEach { l -> cleanDomain(l)?.let { mergedTp.add(it) } }
                }
            }
            runCatching {
                am.open("ublock/ublock_exceptions.txt").bufferedReader().useLines { lines ->
                    lines.forEach { l -> cleanDomain(l)?.let { mergedEx.add(it) } }
                }
            }
            runCatching {
                bundledCosmeticCss = am.open("ublock/ublock_cosmetic.css").bufferedReader().use { it.readText() }.trim()
            }
        } catch (_: Exception) {
        }
        try {
            val f = File(context.filesDir, "adblock_extra.txt")
            if (f.exists()) {
                val parsed = parseUBlockFilterList(f.readText(), maxDomains = 30000)
                mergedDomains.addAll(parsed.domains)
                mergedTp.addAll(parsed.thirdPartyDomains)
                mergedEx.addAll(parsed.exceptions)
            }
            val tp = File(context.filesDir, "adblock_3p.txt")
            if (tp.exists()) tp.bufferedReader().useLines { lines -> lines.forEach { l -> cleanDomain(l)?.let { mergedTp.add(it) } } }
            val ex = File(context.filesDir, "adblock_exceptions.txt")
            if (ex.exists()) ex.bufferedReader().useLines { lines -> lines.forEach { l -> cleanDomain(l)?.let { mergedEx.add(it) } } }
        } catch (_: Exception) {
        }
        mergedDomains.removeAll(mergedEx)
        mergedTp.removeAll(mergedEx)
        setDynamicHosts(mergedDomains)
        setThirdPartyHosts(mergedTp)
        setExceptionHosts(mergedEx)
    }

    /** Updates filter rules directly from official gorhill/uBlock uAssetsCDN + Peter Lowe's list. */
    fun updateRemoteList(context: Context, sourceUrl: String? = null): Int {
        val urls = if (sourceUrl.isNullOrBlank()) uBlockFilterSources else listOf(sourceUrl)
        val mergedDomains = LinkedHashSet<String>()
        val mergedTp = LinkedHashSet<String>()
        val mergedEx = LinkedHashSet<String>()
        for (url in urls) {
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 9000
                    readTimeout = 15000
                    setRequestProperty("User-Agent", "CrimsonBrowser-uBlock/1.2")
                }
                if (conn.responseCode in 200..299) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val parsed = parseUBlockFilterList(text, maxDomains = 30000)
                    mergedDomains.addAll(parsed.domains)
                    mergedTp.addAll(parsed.thirdPartyDomains)
                    mergedEx.addAll(parsed.exceptions)
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
        }
        if (mergedDomains.isNotEmpty()) {
            mergedDomains.removeAll(mergedEx)
            mergedTp.removeAll(mergedEx)
            try {
                atomicWrite(File(context.filesDir, "adblock_extra.txt"), mergedDomains.joinToString("\n"))
                atomicWrite(File(context.filesDir, "adblock_3p.txt"), mergedTp.joinToString("\n"))
                atomicWrite(File(context.filesDir, "adblock_exceptions.txt"), mergedEx.joinToString("\n"))
            } catch (_: Exception) {
            }
            // Merge with bundled assets so offline lists are never lost
            loadCachedList(context)
        }
        return mergedDomains.size + mergedTp.size
    }

    private fun atomicWrite(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }

    private fun matchesSet(host: String, set: Set<String>): Boolean {
        if (set.isEmpty()) return false
        var current = host
        while (current.isNotEmpty()) {
            if (set.contains(current)) return true
            val dot = current.indexOf('.')
            if (dot < 0) break
            current = current.substring(dot + 1)
        }
        return false
    }

    fun isExceptionHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return matchesSet(host.lowercase().trimEnd('.'), exceptionSet)
    }

    fun isThirdParty(reqHost: String, pageHost: String?): Boolean {
        if (pageHost.isNullOrBlank()) return false
        val r = reqHost.lowercase().trimEnd('.')
        val p = pageHost.lowercase().trimEnd('.')
        if (r == p) return false
        return !(r.endsWith(".$p") || p.endsWith(".$r"))
    }

    fun isBlockedHost(host: String?, pageHost: String? = null): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase().trimEnd('.')
        if (matchesSet(h, exceptionSet)) return false
        if (matchesSet(h, baseBlockedSet) || matchesSet(h, dynamicBlockedSet)) return true
        if (isThirdParty(h, pageHost) && matchesSet(h, thirdPartyBlockedSet)) return true
        return false
    }

    fun isBlockedAdPath(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return blockedPathRegex.containsMatchIn(url)
    }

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
        if (isBlockedHost(host, pageHost)) return true
        return isBlockedAdPath(url)
    }

    fun shouldBlockUrl(url: String?, pageHost: String?, enabled: Boolean, allowlisted: Set<String>): Boolean =
        shouldBlockRequest(url, pageHost, isMainFrame = false, enabled = enabled, allowlisted = allowlisted)

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            Uri.parse(url).host?.lowercase()
        } catch (_: Exception) {
            try { java.net.URI(url).host?.lowercase() } catch (_: Exception) { null }
        }
    }
}
