package com.contextdev.bloodbrowser

import com.contextdev.bloodbrowser.mcp.ConfirmationRequest
import com.contextdev.bloodbrowser.mcp.McpActionGuard
import com.contextdev.bloodbrowser.mcp.McpBrowserBridge
import com.contextdev.bloodbrowser.mcp.McpHttpServer
import com.contextdev.bloodbrowser.mcp.McpTabInfo
import com.contextdev.bloodbrowser.mcp.McpToolResponse
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class McpServerAndGuardTest {

    private class FakeBridge(
        var confirmResult: Boolean = true
    ) : McpBrowserBridge {
        val tabList = mutableListOf(
            McpTabInfo("pub-1", "Start", "https://example.com", active = true, isPrivate = false, isBlood = true),
            McpTabInfo("priv-1", "Secret", "https://secret.example", active = false, isPrivate = true, isBlood = true)
        )
        var currentUrl = "https://example.com"
        var lastTyped = ""
        var lastClicked: Pair<Float, Float>? = null
        var confirmations = mutableListOf<ConfirmationRequest>()
        var nextInspectJson = """{"found":true,"tag":"button","type":"submit","text":"Submit Order","id":"buy","attrs":[]}"""

        override fun listTabs(): List<McpTabInfo> = tabList.toList()
        override fun activeTab(): McpTabInfo? = tabList.firstOrNull { it.active }
        override fun openTab(url: String?): McpTabInfo {
            val t = McpTabInfo("pub-2", "New", url.orEmpty(), active = true, isPrivate = false, isBlood = true)
            tabList.forEachIndexed { idx, old -> tabList[idx] = old.copy(active = false) }
            tabList.add(t)
            return t
        }
        override fun switchTab(tabId: String): McpTabInfo? {
            val found = tabList.firstOrNull { it.id == tabId } ?: return null
            tabList.forEachIndexed { idx, old -> tabList[idx] = old.copy(active = old.id == tabId) }
            return found.copy(active = true)
        }
        override fun closeTab(tabId: String): Boolean = tabList.removeAll { it.id == tabId }
        override fun gotoUrl(url: String): McpToolResponse {
            currentUrl = url
            return McpToolResponse("Loaded $url")
        }
        override fun back(): McpToolResponse = McpToolResponse("Back")
        override fun forward(): McpToolResponse = McpToolResponse("Forward")
        override fun markdown(mainOnly: Boolean, offset: Int, limit: Int): McpToolResponse =
            McpToolResponse("# Results for $lastTyped on $currentUrl")
        override fun links(offset: Int, limit: Int): McpToolResponse =
            McpToolResponse("""[{"text":"Result","href":"https://blood-lang.org"}]""")
        override fun inspectAt(x: Float, y: Float): String = nextInspectJson
        override fun click(x: Float, y: Float): McpToolResponse {
            lastClicked = x to y
            return McpToolResponse("Clicked ($x, $y)")
        }
        override fun fill(text: String, x: Float?, y: Float?, clear: Boolean, submit: Boolean): McpToolResponse {
            lastTyped = text
            return McpToolResponse("Typed $text")
        }
        override fun press(key: String): McpToolResponse = McpToolResponse("Pressed $key")
        override fun scroll(dx: Float, dy: Float): McpToolResponse = McpToolResponse("Scrolled $dx,$dy")
        override fun screenshot(): McpToolResponse = McpToolResponse("shot", pngBase64 = "iVBORw0KGgo=")
        override fun focusedInfo(): Pair<String, String> = "input" to "search"
        override fun confirmAction(request: ConfirmationRequest): Boolean {
            confirmations.add(request)
            return confirmResult
        }
    }

    private fun post(
        port: Int,
        body: String,
        token: String? = null,
        origin: String? = null,
        sessionId: String? = null,
        fetchSite: String? = null,
        path: String = "/mcp"
    ): Triple<Int, String, String?> {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        java.net.Socket("127.0.0.1", port).use { sock ->
            sock.soTimeout = 5000
            val req = buildString {
                append("POST $path HTTP/1.1\r\n")
                append("Host: 127.0.0.1:$port\r\n")
                append("Content-Type: application/json\r\n")
                append("Content-Length: ${bodyBytes.size}\r\n")
                if (token != null) append("Authorization: Bearer $token\r\n")
                if (origin != null) append("Origin: $origin\r\n")
                if (sessionId != null) append("Mcp-Session-Id: $sessionId\r\n")
                if (fetchSite != null) append("Sec-Fetch-Site: $fetchSite\r\n")
                append("Connection: close\r\n\r\n")
            }
            val out = sock.getOutputStream()
            out.write(req.toByteArray(Charsets.ISO_8859_1))
            out.write(bodyBytes)
            out.flush()
            val raw = sock.getInputStream().readBytes().toString(Charsets.UTF_8)
            val head = raw.substringBefore("\r\n\r\n")
            val respBody = raw.substringAfter("\r\n\r\n", "")
            val status = head.lineSequence().firstOrNull()?.split(' ')?.getOrNull(1)?.toIntOrNull() ?: 0
            val sid = head.lineSequence()
                .firstOrNull { it.startsWith("Mcp-Session-Id:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
            return Triple(status, respBody, sid)
        }
    }

    private fun delete(port: Int, token: String, sessionId: String): Int {
        val conn = (URL("http://127.0.0.1:$port/mcp").openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Mcp-Session-Id", sessionId)
        }
        return conn.responseCode
    }

    @Test(expected = SecurityException::class)
    fun nonLoopbackHostIsRejected() {
        val srv = McpHttpServer(host = "0.0.0.0", port = 0, tokenProvider = { "secret" }, bridge = FakeBridge())
        srv.start()
    }

    @Test
    fun tokenAndOriginRejectionAndPrivateTabIsolation() {
        val token = McpActionGuard.generateToken(32)
        val bridge = FakeBridge()
        val srv = McpHttpServer(host = "127.0.0.1", port = 0, tokenProvider = { token }, bridge = bridge)
        assertTrue(srv.start())
        try {
            val port = srv.boundPort
            val initBody = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"test","version":"1"}}}"""

            // Missing token -> 401
            assertEquals(401, post(port, initBody, token = null).first)
            // Wrong token -> 401
            assertEquals(401, post(port, initBody, token = "wrong-token").first)
            // Origin header from web page -> 403
            assertEquals(403, post(port, initBody, token = token, origin = "https://evil.example").first)
            // Cross-site fetch metadata -> 403
            assertEquals(403, post(port, initBody, token = token, fetchSite = "cross-site").first)

            // Valid initialize -> 200 + session id
            val (initCode, _, sid) = post(port, initBody, token = token)
            assertEquals(200, initCode)
            assertNotNull(sid)

            // tools/list excludes cookies and evaluate
            val (_, listJson, _) = post(port, """{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}""", token, sessionId = sid)
            assertTrue(listJson.contains("\"goto\""))
            assertTrue(listJson.contains("\"markdown\""))
            assertTrue(listJson.contains("\"screenshot\""))
            assertFalse(listJson.contains("\"cookies\""))
            assertFalse(listJson.contains("\"evaluate\""))

            // tabs list hides private tab
            val (_, tabsResp, _) = post(port, """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"tabs","arguments":{"action":"list"}}}""", token, sessionId = sid)
            assertTrue(tabsResp.contains("pub-1"))
            assertFalse(tabsResp.contains("priv-1"))

            // Switching to private tab is refused
            val (_, swResp, _) = post(port, """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"tabs","arguments":{"action":"switch","tab":"priv-1"}}}""", token, sessionId = sid)
            assertTrue(JSONObject(swResp).getJSONObject("result").getBoolean("isError"))

            // Make active tab private directly -> page tools refused
            bridge.switchTab("priv-1")
            val (_, mdPriv, _) = post(port, """{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"markdown","arguments":{}}}""", token, sessionId = sid)
            assertTrue(JSONObject(mdPriv).getJSONObject("result").getBoolean("isError"))
            bridge.switchTab("pub-1")

            // Confirmation gate denies submit click and Enter press
            bridge.confirmResult = false
            val (_, clkDenied, _) = post(port, """{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"click","arguments":{"x":120,"y":240}}}""", token, sessionId = sid)
            assertTrue(JSONObject(clkDenied).getJSONObject("result").getBoolean("isError"))
            assertEquals(1, bridge.confirmations.size)

            val (_, enterDenied, _) = post(port, """{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"press","arguments":{"key":"Enter"}}}""", token, sessionId = sid)
            assertTrue(JSONObject(enterDenied).getJSONObject("result").getBoolean("isError"))
            assertEquals(2, bridge.confirmations.size)

            // Full agent flow: open Google -> fill search -> press Enter (approved) -> read markdown
            bridge.confirmResult = true
            post(port, """{"jsonrpc":"2.0","id":8,"method":"tools/call","params":{"name":"goto","arguments":{"url":"https://www.google.com"}}}""", token, sessionId = sid)
            post(port, """{"jsonrpc":"2.0","id":9,"method":"tools/call","params":{"name":"fill","arguments":{"text":"blood browser"}}}""", token, sessionId = sid)
            post(port, """{"jsonrpc":"2.0","id":10,"method":"tools/call","params":{"name":"press","arguments":{"key":"Enter"}}}""", token, sessionId = sid)
            val (_, mdOk, _) = post(port, """{"jsonrpc":"2.0","id":11,"method":"tools/call","params":{"name":"markdown","arguments":{}}}""", token, sessionId = sid)
            assertTrue(mdOk.contains("Untrusted page data"))
            assertTrue(mdOk.contains("blood browser"))

            // DELETE session invalidates it
            assertEquals(204, delete(port, token, sid!!))
            assertEquals(404, post(port, """{"jsonrpc":"2.0","id":12,"method":"tools/list","params":{}}""", token, sessionId = sid).first)
        } finally {
            srv.stop()
        }
    }
}
