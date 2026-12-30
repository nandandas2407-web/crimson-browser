package com.contextdev.bloodbrowser

import com.contextdev.bloodbrowser.ui.ErrorPageMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorPageModelTest {

    @Test
    fun notFoundUses404Badge() {
        val m = ErrorPageMapper.notFound("https://example.com/missing")
        assertEquals("404", m.code)
        assertEquals("Page not found", m.title)
        assertTrue(m.details.contains("404"))
        assertFalse(m.suggestWebView)
    }

    @Test
    fun httpStatusesMapProperly() {
        val forbidden = ErrorPageMapper.fromHttpStatus("https://example.com/admin", 403, "Blood")
        assertEquals("403", forbidden.code)
        assertTrue(forbidden.suggestWebView)

        val serverErr = ErrorPageMapper.fromHttpStatus("https://example.com/boom", 502, "WebView")
        assertEquals("502", serverErr.code)
        assertEquals("Server error", serverErr.title)
        assertFalse(serverErr.suggestWebView)

        val missing = ErrorPageMapper.fromHttpStatus("https://example.com/nope", 404, "Blood")
        assertEquals("404", missing.code)
    }

    @Test
    fun bloodMetaMapsDnsTlsTimeoutCrash() {
        val dns = ErrorPageMapper.fromBloodMeta(
            url = "https://github.com",
            error = "dns lookup failed",
            errorKind = "net",
            dnsServers = listOf("1.1.1.1", "8.8.8.8")
        )
        assertEquals("DNS", dns.code)
        assertTrue(dns.suggestWebView)
        assertTrue(dns.details.contains("1.1.1.1"))

        val tls = ErrorPageMapper.fromBloodMeta("https://expired.badssl.com", "TLS handshake error", "net")
        assertEquals("TLS", tls.code)
        assertTrue(tls.suggestWebView)

        val timeout = ErrorPageMapper.fromBloodMeta("https://slow.example", "request timed out", "timeout")
        assertEquals("TIMEOUT", timeout.code)

        val crash = ErrorPageMapper.fromBloodMeta(
            url = "https://example.com",
            error = "Blood worker exited: EOF",
            errorKind = "crashed",
            stderr = "panic: sample"
        )
        assertEquals("ENGINE", crash.code)
        assertTrue(crash.details.contains("panic: sample"))
    }

    @Test
    fun webViewErrorCodesMapCleanly() {
        assertEquals("DNS", ErrorPageMapper.fromWebViewError("https://bad.invalid", -2, "ERR_NAME_NOT_RESOLVED").code)
        assertEquals("OFFLINE", ErrorPageMapper.fromWebViewError("https://a.test", -6, "ERR_CONNECTION_REFUSED").code)
        assertEquals("TIMEOUT", ErrorPageMapper.fromWebViewError("https://a.test", -8, "ERR_TIMED_OUT").code)
        assertEquals("TLS", ErrorPageMapper.fromWebViewError("https://a.test", -11, "SSL error").code)
    }
}
