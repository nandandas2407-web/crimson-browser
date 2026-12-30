package com.contextdev.bloodbrowser

import com.contextdev.bloodbrowser.data.ExtensionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionEngineTest {

    @Test
    fun builtInsIncludeFourWorkingExtensions() {
        val list = ExtensionEngine.builtIns()
        assertEquals(4, list.size)
        assertTrue(list.all { it.builtIn })
        assertTrue(list.any { it.id == "crimson-cookie-cleaner" && it.enabled })
        assertTrue(list.any { it.id == "crimson-speed-highlighter" && it.enabled })
    }

    @Test
    fun urlMatchingSupportsWildcardAndSubdomains() {
        val anyExt = ExtensionEngine.builtIns().first().copy(enabled = true, matches = listOf("*"))
        assertTrue(ExtensionEngine.matchesUrl(anyExt, "https://github.com/context-dot-dev/blood-browser"))
        assertFalse(ExtensionEngine.matchesUrl(anyExt, "blood://404"))

        val ghOnly = anyExt.copy(matches = listOf("*.github.com"))
        assertTrue(ExtensionEngine.matchesUrl(ghOnly, "https://github.com"))
        assertTrue(ExtensionEngine.matchesUrl(ghOnly, "https://gist.github.com/abc"))
        assertFalse(ExtensionEngine.matchesUrl(ghOnly, "https://example.com"))
    }

    @Test
    fun parseImportHandlesJsonManifestAndUserscript() {
        val fromJson = ExtensionEngine.parseImport(ExtensionEngine.MANIFEST_TEMPLATE)
        assertNotNull(fromJson)
        assertEquals("My Crimson Extension", fromJson!!.name)
        assertFalse(fromJson.builtIn)

        val userScript = """
            // ==UserScript==
            // @name Hello Badge
            // @description Adds a greeting
            // @match example.com
            // ==/UserScript==
            console.log('hi');
        """.trimIndent()
        val parsed = ExtensionEngine.parseImport(userScript)
        assertNotNull(parsed)
        assertEquals("Hello Badge", parsed!!.name)
        assertEquals(listOf("example.com"), parsed.matches)
    }
}
