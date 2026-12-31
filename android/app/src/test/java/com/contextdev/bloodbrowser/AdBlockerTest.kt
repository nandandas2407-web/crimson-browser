package com.contextdev.bloodbrowser

import com.contextdev.bloodbrowser.engine.AdBlocker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockerTest {
    @Test
    fun blocksKnownTrackerDomainsAndSubdomains() {
        assertTrue(AdBlocker.isBlockedHost("doubleclick.net"))
        assertTrue(AdBlocker.isBlockedHost("ad.doubleclick.net"))
        assertTrue(AdBlocker.isBlockedHost("www.google-analytics.com"))
        assertTrue(AdBlocker.isBlockedHost("adsterra.com"))
        assertTrue(AdBlocker.isBlockedHost("monetag.com"))
        assertTrue(AdBlocker.isBlockedHost("ads.youtube.com"))
        assertTrue(AdBlocker.isBlockedHost("securepubads.g.doubleclick.net"))
    }

    @Test
    fun allowsNormalSitesAndRemovedFalsePositives() {
        assertFalse(AdBlocker.isBlockedHost("blood-lang.org"))
        assertFalse(AdBlocker.isBlockedHost("example.com"))
        assertFalse(AdBlocker.isBlockedHost("github.com"))
        assertFalse(AdBlocker.isBlockedHost("duckduckgo.com"))
        assertFalse(AdBlocker.isBlockedHost("sentry.io"))
        assertFalse(AdBlocker.isBlockedHost("hubspot.com"))
        assertFalse(AdBlocker.isBlockedHost("zendesk.com"))
        assertFalse(AdBlocker.isBlockedHost("intercom.io"))
    }

    @Test
    fun bloodCoreBlockedHostsStaysCompactForArgv() {
        val core = AdBlocker.bloodCoreBlockedHosts()
        assertTrue(core.isNotEmpty())
        assertTrue(core.size <= 240)
        val estimatedJsonBytes = core.sumOf { it.length + 3 } + 64
        assertTrue("Blood argv block_hosts must stay well below 128KB MAX_ARG_STRLEN", estimatedJsonBytes < 8192)
    }

    @Test
    fun shouldBlockRequestProtectsMainFrameAndBlocksAdPaths() {
        assertFalse(
            AdBlocker.shouldBlockRequest(
                url = "https://doubleclick.net/test",
                pageHost = "doubleclick.net",
                isMainFrame = true,
                enabled = true,
                allowlisted = emptySet()
            )
        )
        assertTrue(
            AdBlocker.shouldBlockRequest(
                url = "https://example.com/pagead/ads?client=ca-pub-123",
                pageHost = "example.com",
                isMainFrame = false,
                enabled = true,
                allowlisted = emptySet()
            )
        )
        assertTrue(
            AdBlocker.shouldBlockRequest(
                url = "https://cdn.example.net/js/adsbygoogle.js",
                pageHost = "news.example.org",
                isMainFrame = false,
                enabled = true,
                allowlisted = emptySet()
            )
        )
        assertFalse(
            AdBlocker.shouldBlockRequest(
                url = "https://example.com/pagead/ads",
                pageHost = "example.com",
                isMainFrame = false,
                enabled = true,
                allowlisted = setOf("example.com")
            )
        )
    }

    @Test
    fun cosmeticHideCssIncludesCommonAdContainers() {
        assertTrue(AdBlocker.cosmeticHideCss.contains("ins.adsbygoogle"))
        assertTrue(AdBlocker.cosmeticHideCss.contains("div-gpt-ad"))
        assertTrue(AdBlocker.cosmeticHideJs.contains("crimson-cosmetic-adblock"))
    }
}
