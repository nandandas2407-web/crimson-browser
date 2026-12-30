package com.contextdev.bloodbrowser

import com.contextdev.bloodbrowser.engine.SafeBrowsingGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeBrowsingGuardTest {
    @Test
    fun flagsCredentialPhishingAndPunycodeHomographs() {
        assertFalse(SafeBrowsingGuard.checkUrl("https://paypal.com@evil.example/login").isSafe)
        assertFalse(SafeBrowsingGuard.checkUrl("https://xn--pple-43d.com/").isSafe)
    }

    @Test
    fun flagsDangerousSchemesAndRawHttpIp() {
        assertFalse(SafeBrowsingGuard.checkUrl("javascript:alert(1)").isSafe)
        assertFalse(SafeBrowsingGuard.checkUrl("http://203.0.113.10/login").isSafe)
        assertFalse(SafeBrowsingGuard.checkUrl("https://example.com/setup.exe").isSafe)
    }

    @Test
    fun allowsNormalHttpsAndLoopbackDevUrls() {
        assertTrue(SafeBrowsingGuard.checkUrl("https://github.com/nandandas2407-web/crimson-browser").isSafe)
        assertTrue(SafeBrowsingGuard.checkUrl("http://localhost:8080/app").isSafe)
        assertTrue(SafeBrowsingGuard.checkUrl("http://127.0.0.1:3000").isSafe)
    }
}
