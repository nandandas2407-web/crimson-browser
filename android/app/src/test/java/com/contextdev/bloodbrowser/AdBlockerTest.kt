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
    }

    @Test
    fun allowsNormalSites() {
        assertFalse(AdBlocker.isBlockedHost("blood-lang.org"))
        assertFalse(AdBlocker.isBlockedHost("example.com"))
        assertFalse(AdBlocker.isBlockedHost("github.com"))
    }
}
