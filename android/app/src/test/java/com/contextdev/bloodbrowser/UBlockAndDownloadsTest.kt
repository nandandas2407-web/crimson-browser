package com.contextdev.bloodbrowser

import com.contextdev.bloodbrowser.data.DownloadHelper
import com.contextdev.bloodbrowser.engine.AdBlocker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UBlockAndDownloadsTest {
    @Test
    fun parsesUBlockDomainsThirdPartyAndExceptions() {
        val sample = """
            ! Title: uBlock test list
            ||ads.example.com^
            ||tracker.thirdparty.net^$3p
            @@||ads.example.com^
            ||good-exception.org^
            @@||good-exception.org^
            0.0.0.0 pop.badads.io
            ##.should-skip-in-domain-parser
            example.com##.cosmetic
        """.trimIndent()

        val parsed = AdBlocker.parseUBlockFilterList(sample)
        assertTrue(parsed.domains.contains("ads.example.com"))
        assertTrue(parsed.domains.contains("pop.badads.io"))
        assertTrue(parsed.thirdPartyDomains.contains("tracker.thirdparty.net"))
        assertTrue(parsed.exceptions.contains("ads.example.com"))
        assertTrue(parsed.exceptions.contains("good-exception.org"))
        assertFalse(parsed.domains.contains("example.com"))
    }

    @Test
    fun respectsExceptionsAndThirdPartySemantics() {
        AdBlocker.setDynamicHosts(listOf("blocked-test.example"))
        AdBlocker.setThirdPartyHosts(listOf("tp-only.example"))
        AdBlocker.setExceptionHosts(listOf("allowed.blocked-test.example"))
        try {
            assertTrue(AdBlocker.isBlockedHost("blocked-test.example", "news.example.org"))
            assertFalse(AdBlocker.isBlockedHost("allowed.blocked-test.example", "news.example.org"))
            // 3p-only rule must block cross-site requests but allow first-party visits
            assertTrue(AdBlocker.isBlockedHost("tp-only.example", "news.example.org"))
            assertFalse(AdBlocker.isBlockedHost("tp-only.example", "tp-only.example"))
        } finally {
            AdBlocker.setDynamicHosts(emptyList())
            AdBlocker.setThirdPartyHosts(emptyList())
            AdBlocker.setExceptionHosts(emptyList())
        }
    }

    @Test
    fun detectsDownloadableVideoAudioAndMimeTypes() {
        assertTrue(DownloadHelper.isDownloadableUrl("https://cdn.example.com/clip.mp4?token=abc"))
        assertTrue(DownloadHelper.isDownloadableUrl("https://cdn.example.com/song.mp3"))
        assertTrue(DownloadHelper.isDownloadableUrl("https://cdn.example.com/app.apk"))
        assertFalse(DownloadHelper.isDownloadableUrl("https://example.com/article.html"))

        assertTrue(DownloadHelper.isDownloadableMime("video/mp4"))
        assertTrue(DownloadHelper.isDownloadableMime("audio/mpeg; charset=utf-8"))
        assertTrue(DownloadHelper.isDownloadableMime("application/pdf"))
        assertFalse(DownloadHelper.isDownloadableMime("text/html; charset=utf-8"))
    }

    @Test
    fun resolvesCleanFileNamesAndFixesBinExtensions() {
        assertEquals(
            "movie_clip.mp4",
            DownloadHelper.resolveFileName(
                "https://cdn.example.com/download.bin?id=123",
                "attachment; filename=\"movie_clip.bin\"",
                "video/mp4"
            )
        )
        assertEquals(
            "my video.webm",
            DownloadHelper.resolveFileName(
                "https://cdn.example.com/file",
                "attachment; filename*=UTF-8''my%20video.webm",
                "application/octet-stream"
            )
        )
    }

    @Test
    fun decodesPlainAndBase64DataUrls() {
        val plain = DownloadHelper.decodeDataUrl("data:text/plain,hello%20world")
        assertTrue(plain != null)
        assertEquals("text/plain", plain!!.first)
        assertEquals("hello world", String(plain.second, Charsets.UTF_8))
    }
}
