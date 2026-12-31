package com.contextdev.bloodbrowser

import com.contextdev.bloodbrowser.data.EncryptedSync
import com.contextdev.bloodbrowser.data.ExtensionEngine
import com.contextdev.bloodbrowser.engine.AdBlocker
import com.contextdev.bloodbrowser.engine.ViewportCoords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ViewportAndFeaturesTest {

    @Test
    fun viewportCoordsStayViewportRelativeAfterScrolling() {
        val (vx, vy) = ViewportCoords.screenToViewportCss(300f, 600f, effectivePxPerCss = 2f)
        assertEquals(150f, vx, 0.01f)
        assertEquals(300f, vy, 0.01f)

        val (dx, dy) = ViewportCoords.screenToDocumentCss(300f, 600f, scrollXCss = 10f, scrollYCss = 1200f, effectivePxPerCss = 2f)
        assertEquals(160f, dx, 0.01f)
        assertEquals(1500f, dy, 0.01f)
    }

    @Test
    fun extensionUrlMatchingRespectsSchemeHostAndPath() {
        assertTrue(ExtensionEngine.matchesPattern("*://*.google.com/search*", "https", "www.google.com", "/search?q=blood"))
        assertFalse(ExtensionEngine.matchesPattern("https://*.google.com/search*", "http", "www.google.com", "/search?q=blood"))
        assertFalse(ExtensionEngine.matchesPattern("*://*.google.com/search*", "https", "www.google.com", "/maps"))
        assertTrue(ExtensionEngine.matchesPattern("<all_urls>", "https", "example.com", "/"))
    }

    @Test
    fun zipExtensionParsesManifestAndRejectsPathTraversal() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(
                """{
                  "manifest_version": 3,
                  "name": "Demo ZIP Ext",
                  "version": "1.2.3",
                  "permissions": ["activeTab"],
                  "content_scripts": [{
                    "matches": ["https://*.example.com/*"],
                    "css": ["style.css"],
                    "js": ["content.js"]
                  }]
                }""".toByteArray()
            )
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("style.css"))
            zos.write("body { color: crimson; }".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("content.js"))
            zos.write("console.log('hi');".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("../evil.js"))
            zos.write("bad()".toByteArray())
            zos.closeEntry()
        }
        val ext = ExtensionEngine.parseZipExtension(ByteArrayInputStream(baos.toByteArray()))
        assertNotNull(ext)
        assertEquals("Demo ZIP Ext", ext!!.name)
        assertTrue(ext.css.contains("crimson"))
        assertTrue(ext.js.contains("console.log"))
        assertFalse(ext.js.contains("bad()"))
        assertTrue(ExtensionEngine.formatPermissionSummary(ext).contains("activeTab"))
    }

    @Test
    fun adBlockerParsesHostsAndEasyListSyntax() {
        val list = AdBlocker.parseFilterList(
            """
            # Comment line
            ! EasyList header
            0.0.0.0 ads.test-example.com
            127.0.0.1 localhost
            ||tracker-example.org^
            bare-analytics.net
            """.trimIndent()
        )
        assertTrue(list.contains("ads.test-example.com"))
        assertTrue(list.contains("tracker-example.org"))
        assertTrue(list.contains("bare-analytics.net"))
        assertFalse(list.contains("localhost"))
    }

    @Test
    fun encryptedSyncRoundTripsAndRejectsWrongPassphrase() {
        val secretPayload = EncryptedSync.buildPayload("""[{"title":"Blood","url":"https://blood-lang.org"}]""", "{}")
        val encrypted = EncryptedSync.encrypt(secretPayload, "correct-horse-battery")
        assertFalse(encrypted.contains("blood-lang.org"))
        val decrypted = EncryptedSync.decrypt(encrypted, "correct-horse-battery")
        assertTrue(decrypted.contains("blood-lang.org"))

        var failed = false
        try {
            EncryptedSync.decrypt(encrypted, "wrong-passphrase")
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
    }
}
