package com.contextdev.bloodbrowser.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.contextdev.bloodbrowser.BloodBrowserApp
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserTab
import com.contextdev.bloodbrowser.data.DownloadEntry
import com.contextdev.bloodbrowser.data.EngineMode
import com.contextdev.bloodbrowser.data.PageSuggestion
import com.contextdev.bloodbrowser.data.ToolbarPosition
import com.contextdev.bloodbrowser.databinding.ActivityMainBinding
import com.contextdev.bloodbrowser.engine.AdBlocker
import com.contextdev.bloodbrowser.engine.BloodEngineSession
import com.contextdev.bloodbrowser.engine.NativeBlood
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val app by lazy { application as BloodBrowserApp }
    private val prefs by lazy { app.prefs }
    private val db by lazy { app.db }

    private val tabs = mutableListOf<BrowserTab>()
    private val closedTabs = ArrayDeque<BrowserTab>()
    private val bloodSessions = mutableMapOf<String, BloodEngineSession>()
    private val webViews = mutableMapOf<String, WebView>()
    private var activeTabId: String = ""

    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var fullscreenCustomView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var findLastMatches = 0

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        fileChooserCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        fileChooserCallback = null
    }

    private val suggestionsAdapter = SuggestionsAdapter { item ->
        hideSuggestions()
        binding.omniboxInput.clearFocus()
        hideKeyboard()
        loadInActiveTab(item.url)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbarPlacement()
        setupOmnibox()
        setupBloodViewport()
        setupControls()
        setupBackHandler()
        restoreOrCreateInitialTab()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val incomingUrl = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { txt ->
                val urlMatch = Regex("https?://\\S+").find(txt)?.value
                urlMatch ?: prefs.resolveInputToUrl(txt)
            }
            else -> null
        } ?: return
        createTab(incomingUrl, isPrivate = false, select = true)
    }

    private fun currentTab(): BrowserTab =
        tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    private val isTabletLayout: Boolean get() = binding.tabletTabStrip != null

    private fun setupToolbarPlacement() {
        if (isTabletLayout) return
        val bar = binding.browserToolbar
        (bar.parent as? ViewGroup)?.removeView(bar)
        if (prefs.toolbarPosition == ToolbarPosition.TOP) {
            binding.topToolbarSlot.addView(bar)
        } else {
            binding.bottomToolbarSlot.addView(bar)
        }
    }

    private fun setupOmnibox() {
        binding.suggestionsList.layoutManager = LinearLayoutManager(this)
        binding.suggestionsList.adapter = suggestionsAdapter

        binding.omniboxInput.setOnEditorActionListener { v, actionId, event ->
            val go = actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (go) {
                val url = prefs.resolveInputToUrl(v.text.toString())
                hideSuggestions()
                v.clearFocus()
                hideKeyboard()
                loadInActiveTab(url)
                true
            } else false
        }

        binding.omniboxInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                updateSuggestions(binding.omniboxInput.text.toString())
            } else {
                hideSuggestions()
            }
        }

        binding.omniboxInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (binding.omniboxInput.hasFocus()) {
                    updateSuggestions(s?.toString().orEmpty())
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.newTabSearchCard.setOnClickListener {
            binding.omniboxInput.requestFocus()
            showKeyboard(binding.omniboxInput)
        }
    }

    private fun setupControls() {
        binding.btnHome.setOnClickListener {
            val home = prefs.homepage
            if (home == "blood://newtab") {
                currentTab().url = ""
                currentTab().title = "New tab"
                renderActiveTabUi()
            } else {
                loadInActiveTab(home)
            }
        }
        binding.btnRefresh.setOnClickListener { reloadActiveTab() }
        binding.btnBurn.setOnClickListener { confirmBurnSession() }
        binding.btnTabs.setOnClickListener { showTabsSheet() }
        binding.btnMenu.setOnClickListener { showMenuSheet() }
        binding.engineBadge.setOnClickListener { toggleActiveTabEngine() }
        binding.btnSiteSecurity.setOnClickListener { showSiteSecurityDialog() }
        binding.addShortcutBtn.setOnClickListener { showAddShortcutDialog() }

        // Tablet-only controls (nullable on phone layout)
        binding.btnBack?.setOnClickListener { goBackActiveTab() }
        binding.btnForward?.setOnClickListener { goForwardActiveTab() }
        binding.btnTabletNewTab?.setOnClickListener { createTab("", isPrivate = false, select = true) }
        binding.btnTabletPrivate?.setOnClickListener { createTab("", isPrivate = true, select = true) }
        binding.btnTabletReader?.setOnClickListener { openReaderMode() }
        binding.btnCloseSidePanel?.setOnClickListener { binding.tabletSidePanel?.visibility = View.GONE }

        binding.webViewRefresh.setOnRefreshListener {
            webViews[activeTabId]?.reload()
            binding.webViewRefresh.postDelayed({ binding.webViewRefresh.isRefreshing = false }, 700)
        }

        // Find in page controls
        binding.findInput.setOnEditorActionListener { v, _, _ ->
            runFindInPage(v.text.toString())
            true
        }
        binding.findInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                runFindInPage(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        binding.findNext.setOnClickListener {
            if (currentTab().engine == EngineMode.WEBVIEW) webViews[activeTabId]?.findNext(true)
        }
        binding.findPrev.setOnClickListener {
            if (currentTab().engine == EngineMode.WEBVIEW) webViews[activeTabId]?.findNext(false)
        }
        binding.findClose.setOnClickListener {
            binding.findBar.visibility = View.GONE
            binding.findInput.setText("")
            webViews[activeTabId]?.clearMatches()
            hideKeyboard()
        }
    }

    private fun setupBloodViewport() {
        binding.bloodViewport.onTap = { x, y ->
            val tab = currentTab()
            val session = bloodSessions[tab.id]
            if (session != null && tab.engine == EngineMode.BLOOD) {
                setLoading(tab, true, 30)
                lifecycleScope.launch {
                    val res = session.tap(x, y)
                    if (res.ok) {
                        updateTabFromBlood(tab, res.url, res.title, res.canBack, res.canForward)
                        renderBloodFrame(tab, session)
                    } else {
                        setLoading(tab, false, 0)
                    }
                }
            }
        }
        binding.bloodViewport.onDoubleTap = { x, y ->
            val tab = currentTab()
            val session = bloodSessions[tab.id]
            if (session != null) {
                lifecycleScope.launch {
                    session.doubleTap(x, y)
                    renderBloodFrame(tab, session)
                }
            }
        }
        binding.bloodViewport.onLongPress = { x, y ->
            showBloodTextInputDialog(x, y)
        }
        binding.bloodViewport.onScrollEnd = { sx, sy ->
            val tab = currentTab()
            val session = bloodSessions[tab.id]
            if (session != null && tab.engine == EngineMode.BLOOD && !tab.isNewTab) {
                lifecycleScope.launch {
                    val frame = session.render(sx, sy)
                    if (frame.meta.ok && frame.bitmap != null) {
                        binding.bloodViewport.setFrame(frame.bitmap, frame.meta, prefs.forceDarkPages)
                    }
                }
            }
        }
        binding.bloodViewport.onPullToRefresh = { reloadActiveTab() }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (fullscreenCustomView != null) {
                    hideFullscreenView()
                    return
                }
                if (binding.findBar.visibility == View.VISIBLE) {
                    binding.findClose.performClick()
                    return
                }
                if (binding.suggestionsList.visibility == View.VISIBLE) {
                    hideSuggestions()
                    return
                }
                val tab = currentTab()
                if (tab.canGoBack) {
                    goBackActiveTab()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun restoreOrCreateInitialTab() {
        val saved = db.loadTabs()
        if (saved.isNotEmpty()) {
            tabs.addAll(saved)
            activeTabId = tabs.first().id
            renderActiveTabUi()
            val t = currentTab()
            if (!t.isNewTab) loadInActiveTab(t.url)
        } else {
            createTab("", isPrivate = false, select = true)
        }
    }

    private fun createTab(
        url: String = "",
        isPrivate: Boolean = false,
        select: Boolean = true,
        engine: EngineMode = prefs.defaultEngine,
        isDesktop: Boolean = false
    ): BrowserTab {
        val tab = BrowserTab(
            id = UUID.randomUUID().toString(),
            url = url,
            title = if (url.isBlank()) (if (isPrivate) "Private tab" else "New tab") else url,
            isPrivate = isPrivate,
            isDesktop = isDesktop,
            engine = engine
        )
        tabs.add(tab)
        if (select) {
            activeTabId = tab.id
            renderActiveTabUi()
            if (!tab.isNewTab) loadInActiveTab(url)
        }
        persistTabs()
        updateTabBadge()
        return tab
    }

    private fun closeTab(tab: BrowserTab) {
        if (!tab.isPrivate) closedTabs.addFirst(tab.copy())
        while (closedTabs.size > 10) closedTabs.removeLast()
        bloodSessions.remove(tab.id)?.close()
        webViews.remove(tab.id)?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
        tabs.removeAll { it.id == tab.id }
        if (tabs.isEmpty()) {
            createTab("", isPrivate = false, select = true)
            return
        }
        if (activeTabId == tab.id) {
            activeTabId = tabs.last().id
            renderActiveTabUi()
        }
        persistTabs()
        updateTabBadge()
    }

    private fun persistTabs() {
        db.saveTabs(tabs)
    }

    private fun updateTabBadge() {
        binding.tabCountBadge.text = if (tabs.size > 99) "∞" else tabs.size.toString()
        syncTabletTabStrip()
    }

    private fun syncTabletTabStrip() {
        val strip = binding.tabletTabStrip ?: return
        strip.removeAllViews()
        val padH = BrowserUiKit.dp(this, 10)
        val marginEnd = BrowserUiKit.dp(this, 4)
        tabs.forEach { tab ->
            val active = tab.id == activeTabId
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BrowserUiKit.cardDrawable(this@MainActivity, stroke = active).apply {
                    if (tab.isPrivate) setColor(Color.parseColor("#241E38"))
                    if (active) setStroke(BrowserUiKit.dp(this@MainActivity, 2), ContextCompat.getColor(this@MainActivity, R.color.blood_red))
                }
                setPadding(padH, BrowserUiKit.dp(this@MainActivity, 4), padH, BrowserUiKit.dp(this@MainActivity, 4))
                layoutParams = LinearLayout.LayoutParams(
                    BrowserUiKit.dp(this@MainActivity, 176),
                    BrowserUiKit.dp(this@MainActivity, 32)
                ).apply { rightMargin = marginEnd }
            }
            chip.addView(TextView(this).apply {
                text = tab.title.ifBlank { "New tab" }
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(
                    if (tab.isPrivate) Color.WHITE
                    else ContextCompat.getColor(this@MainActivity, R.color.text_primary)
                )
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            chip.addView(TextView(this).apply {
                text = "✕"
                textSize = 11f
                setPadding(BrowserUiKit.dp(this@MainActivity, 8), 0, 0, 0)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                setOnClickListener { closeTab(tab) }
            })
            chip.setOnClickListener {
                activeTabId = tab.id
                renderActiveTabUi()
            }
            strip.addView(chip)
        }
    }

    private fun getOrCreateBloodSession(tab: BrowserTab): BloodEngineSession {
        return bloodSessions.getOrPut(tab.id) {
            val (w, h) = binding.bloodViewport.viewportCssSize()
            BloodEngineSession(
                context = this,
                prefs = prefs,
                isPrivate = tab.isPrivate,
                isDesktop = tab.isDesktop,
                viewportW = w,
                viewportH = h,
                scale = binding.bloodViewport.currentRenderScale()
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebView(tab: BrowserTab): WebView {
        return webViews.getOrPut(tab.id) {
            WebView(this).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                applyWebViewSettings(this, tab)
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val reqUrl = request.url.toString()
                        val pageHost = AdBlocker.extractHost(tab.url)
                        if (AdBlocker.shouldBlockUrl(reqUrl, pageHost, prefs.adBlockEnabled, prefs.allowlistedHosts)) {
                            tab.blockedCount += 1
                            prefs.totalBlocked += 1
                            return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url.toString()
                        if (url.startsWith("http://") || url.startsWith("https://")) return false
                        if (prefs.confirmExternalLinks) {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("Open external app?")
                                .setMessage("This page wants to open:\n$url")
                                .setPositiveButton("Open") { _, _ ->
                                    try {
                                        startActivity(Intent(Intent.ACTION_VIEW, request.url))
                                    } catch (_: Exception) {
                                        Toast.makeText(this@MainActivity, "No app found for link", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .setNegativeButton("Cancel", null)
                                .show()
                            return true
                        }
                        return try {
                            startActivity(Intent(Intent.ACTION_VIEW, request.url))
                            true
                        } catch (_: Exception) {
                            true
                        }
                    }

                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                        tab.url = url
                        tab.blockedCount = 0
                        setLoading(tab, true, 15)
                        if (tab.id == activeTabId) syncToolbar(tab)
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        tab.url = url
                        tab.title = view.title.orEmpty().ifBlank { url }
                        tab.canGoBack = view.canGoBack()
                        tab.canGoForward = view.canGoForward()
                        prefs.pagesLoaded += 1
                        if (!tab.isPrivate) db.addHistory(tab.title, url)
                        setLoading(tab, false, 100)
                        if (tab.id == activeTabId) syncToolbar(tab)
                        persistTabs()
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView, newProgress: Int) {
                        if (tab.id == activeTabId) {
                            setLoading(tab, newProgress < 100, newProgress)
                        }
                    }

                    override fun onReceivedTitle(view: WebView, title: String?) {
                        if (!title.isNullOrBlank()) {
                            tab.title = title
                            if (tab.id == activeTabId) syncToolbar(tab)
                        }
                    }

                    override fun onShowFileChooser(
                        webView: WebView?,
                        callback: ValueCallback<Array<Uri>>?,
                        params: FileChooserParams?
                    ): Boolean {
                        fileChooserCallback?.onReceiveValue(null)
                        fileChooserCallback = callback
                        filePickerLauncher.launch(arrayOf("*/*"))
                        return true
                    }

                    override fun onPermissionRequest(request: PermissionRequest) {
                        runOnUiThread {
                            val res = request.resources.joinToString(", ")
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("Site permission")
                                .setMessage("${request.origin} requests access to: $res")
                                .setPositiveButton("Allow") { _, _ -> request.grant(request.resources) }
                                .setNegativeButton("Deny") { _, _ -> request.deny() }
                                .show()
                        }
                    }

                    override fun onGeolocationPermissionsShowPrompt(
                        origin: String,
                        callback: GeolocationPermissions.Callback
                    ) {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Location access")
                            .setMessage("$origin wants to know your location")
                            .setPositiveButton("Allow") { _, _ -> callback.invoke(origin, true, false) }
                            .setNegativeButton("Deny") { _, _ -> callback.invoke(origin, false, false) }
                            .show()
                    }

                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                        if (view == null) return
                        fullscreenCustomView = view
                        fullscreenCallback = callback
                        binding.fullscreenContainer.removeAllViews()
                        binding.fullscreenContainer.addView(view)
                        binding.fullscreenContainer.visibility = View.VISIBLE
                    }

                    override fun onHideCustomView() {
                        hideFullscreenView()
                    }
                }
                setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
                    enqueueSystemDownload(url, userAgent, contentDisposition, mimeType, contentLength)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun applyWebViewSettings(wv: WebView, tab: BrowserTab) {
        wv.settings.apply {
            javaScriptEnabled = prefs.javascriptEnabled
            domStorageEnabled = !tab.isPrivate
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            safeBrowsingEnabled = prefs.safeBrowsingEnabled
            setSupportMultipleWindows(false)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = tab.isDesktop
            loadWithOverviewMode = true
            textZoom = prefs.textZoom
            mixedContentMode = if (prefs.httpsOnly) WebSettings.MIXED_CONTENT_NEVER_ALLOW
            else WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            if (prefs.customUserAgent.isNotBlank()) {
                userAgentString = prefs.customUserAgent
            } else if (tab.isDesktop) {
                userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, prefs.forceDarkPages)
            }
        }
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(!tab.isPrivate)
        cm.setAcceptThirdPartyCookies(wv, !prefs.blockThirdPartyCookies && !tab.isPrivate)
    }

    private fun hideFullscreenView() {
        binding.fullscreenContainer.removeAllViews()
        binding.fullscreenContainer.visibility = View.GONE
        fullscreenCustomView = null
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
    }

    private fun loadInActiveTab(rawUrl: String, bypassSafety: Boolean = false) {
        val url = prefs.resolveInputToUrl(rawUrl)
        val tab = currentTab()
        if (url == "blood://newtab") {
            tab.url = ""
            tab.title = if (tab.isPrivate) "Private tab" else "New tab"
            renderActiveTabUi()
            return
        }
        if (!bypassSafety) {
            val safety = com.contextdev.bloodbrowser.engine.SafeBrowsingGuard.checkUrl(url, prefs.safeBrowsingEnabled)
            if (!safety.isSafe) {
                AlertDialog.Builder(this)
                    .setTitle("Safe Browsing Warning")
                    .setMessage("${safety.reason}\n\nURL: $url")
                    .setPositiveButton("Back to safety", null)
                    .setNegativeButton("Proceed anyway") { _, _ -> loadInActiveTab(url, bypassSafety = true) }
                    .show()
                return
            }
        }
        tab.url = url
        tab.lastVisited = System.currentTimeMillis()
        renderActiveTabUi()
        if (tab.engine == EngineMode.BLOOD) {
            if (!NativeBlood.loaded) {
                // Gracefully explain and fall back to WebView if native lib missing (e.g. x86 emulator)
                Toast.makeText(this, "Blood native arm64 lib unavailable; switching tab to WebView", Toast.LENGTH_LONG).show()
                tab.engine = EngineMode.WEBVIEW
                renderActiveTabUi()
                getOrCreateWebView(tab).loadUrl(url)
                return
            }
            val session = getOrCreateBloodSession(tab)
            binding.bloodViewport.resetScroll()
            binding.bloodViewport.setStatusMessage("Loading $url with Blood engine...")
            setLoading(tab, true, 25)
            lifecycleScope.launch {
                val res = session.goto(url, "settled")
                if (res.ok) {
                    updateTabFromBlood(tab, res.url, res.title, res.canBack, res.canForward)
                    prefs.pagesLoaded += 1
                    if (!tab.isPrivate) db.addHistory(tab.title, tab.url)
                    renderBloodFrame(tab, session)
                } else {
                    binding.bloodViewport.setStatusMessage("Error: ${res.error}")
                    setLoading(tab, false, 0)
                    Toast.makeText(this@MainActivity, res.error.ifBlank { "Failed to load" }, Toast.LENGTH_LONG).show()
                }
            }
        } else {
            val wv = getOrCreateWebView(tab)
            wv.loadUrl(url)
        }
        persistTabs()
    }

    private suspend fun renderBloodFrame(tab: BrowserTab, session: BloodEngineSession) {
        setLoading(tab, true, 75)
        val (sx, sy) = binding.bloodViewport.currentScroll()
        val frame = session.render(sx, sy)
        if (frame.meta.ok && frame.bitmap != null) {
            binding.bloodViewport.setFrame(frame.bitmap, frame.meta, prefs.forceDarkPages)
        } else if (!frame.meta.ok) {
            binding.bloodViewport.setStatusMessage("Render failed: ${frame.meta.error}")
        }
        setLoading(tab, false, 100)
    }

    private fun updateTabFromBlood(tab: BrowserTab, url: String, title: String, back: Boolean, fwd: Boolean) {
        if (url.isNotBlank()) tab.url = url
        tab.title = title.ifBlank { tab.url }
        tab.canGoBack = back
        tab.canGoForward = fwd
        if (tab.id == activeTabId) syncToolbar(tab)
        persistTabs()
    }

    private fun reloadActiveTab() {
        val tab = currentTab()
        if (tab.isNewTab) return
        if (tab.engine == EngineMode.BLOOD) {
            val session = getOrCreateBloodSession(tab)
            setLoading(tab, true, 30)
            lifecycleScope.launch {
                val res = session.reload()
                if (res.ok) {
                    updateTabFromBlood(tab, res.url, res.title, res.canBack, res.canForward)
                    renderBloodFrame(tab, session)
                } else {
                    setLoading(tab, false, 0)
                }
            }
        } else {
            webViews[tab.id]?.reload()
        }
    }

    private fun goBackActiveTab() {
        val tab = currentTab()
        if (tab.engine == EngineMode.BLOOD) {
            val session = bloodSessions[tab.id] ?: return
            lifecycleScope.launch {
                val res = session.back()
                if (res.ok) {
                    updateTabFromBlood(tab, res.url, res.title, res.canBack, res.canForward)
                    renderBloodFrame(tab, session)
                }
            }
        } else {
            webViews[tab.id]?.goBack()
        }
    }

    private fun goForwardActiveTab() {
        val tab = currentTab()
        if (tab.engine == EngineMode.BLOOD) {
            val session = bloodSessions[tab.id] ?: return
            lifecycleScope.launch {
                val res = session.forward()
                if (res.ok) {
                    updateTabFromBlood(tab, res.url, res.title, res.canBack, res.canForward)
                    renderBloodFrame(tab, session)
                }
            }
        } else {
            webViews[tab.id]?.goForward()
        }
    }

    private fun toggleActiveTabEngine() {
        val tab = currentTab()
        tab.engine = if (tab.engine == EngineMode.BLOOD) EngineMode.WEBVIEW else EngineMode.BLOOD
        Toast.makeText(this, "Switched tab to ${tab.engine.label} engine", Toast.LENGTH_SHORT).show()
        if (!tab.isNewTab) {
            loadInActiveTab(tab.url)
        } else {
            renderActiveTabUi()
        }
    }

    private fun renderActiveTabUi() {
        val tab = currentTab()
        if (tab.isPrivate && prefs.blockPrivateScreenshots) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        val isPrivateBar = tab.isPrivate
        binding.browserToolbar.setBackgroundColor(
            if (isPrivateBar) ContextCompat.getColor(this, R.color.surface_private_bar)
            else ContextCompat.getColor(this, R.color.surface_bar)
        )
        binding.newTabPage.setBackgroundColor(
            if (isPrivateBar) ContextCompat.getColor(this, R.color.surface_private)
            else ContextCompat.getColor(this, R.color.surface_bg)
        )
        binding.privateBanner.visibility = if (isPrivateBar) View.VISIBLE else View.GONE

        if (tab.isNewTab) {
            binding.newTabPage.visibility = View.VISIBLE
            binding.bloodViewport.visibility = View.GONE
            binding.webViewRefresh.visibility = View.GONE
            populateNewTabPage(tab)
        } else if (tab.engine == EngineMode.BLOOD) {
            binding.newTabPage.visibility = View.GONE
            binding.webViewRefresh.visibility = View.GONE
            binding.bloodViewport.visibility = View.VISIBLE
        } else {
            binding.newTabPage.visibility = View.GONE
            binding.bloodViewport.visibility = View.GONE
            binding.webViewRefresh.visibility = View.VISIBLE
            val wv = getOrCreateWebView(tab)
            if (wv.parent !== binding.webViewHost) {
                binding.webViewHost.removeAllViews()
                (wv.parent as? ViewGroup)?.removeView(wv)
                binding.webViewHost.addView(wv)
            }
        }
        syncToolbar(tab)
        updateTabBadge()
    }

    private fun syncToolbar(tab: BrowserTab) {
        if (!binding.omniboxInput.hasFocus()) {
            binding.omniboxInput.setText(if (tab.isNewTab) "" else tab.url)
        }
        binding.engineBadge.text = if (tab.engine == EngineMode.BLOOD) "BLOOD" else "WV"
        binding.btnSiteSecurity.setColorFilter(
            when {
                tab.url.startsWith("https://") -> ContextCompat.getColor(this, R.color.secure_green)
                tab.url.startsWith("http://") -> ContextCompat.getColor(this, R.color.warn_amber)
                else -> ContextCompat.getColor(this, R.color.text_secondary)
            }
        )
        binding.btnSiteSecurity.setImageResource(
            if (tab.url.startsWith("https://")) R.drawable.ic_lock else R.drawable.ic_shield
        )
    }

    private fun setLoading(tab: BrowserTab, loading: Boolean, progress: Int) {
        tab.isLoading = loading
        tab.progress = progress
        if (tab.id != activeTabId) return
        binding.loadingProgress.visibility = if (loading) View.VISIBLE else View.GONE
        binding.loadingProgress.progress = progress.coerceIn(0, 100)
    }

    private fun populateNewTabPage(tab: BrowserTab) {
        binding.newTabTitle.text = if (tab.isPrivate) "Private Tab" else "Crimson Browser"
        binding.newTabEngineChip.text = if (tab.engine == EngineMode.BLOOD) "BLOOD" else "WEBVIEW"
        binding.statBlocked.text = prefs.totalBlocked.toString()
        binding.statPages.text = prefs.pagesLoaded.toString()
        binding.statEngineStatus.text = if (NativeBlood.loaded) "Native" else "WebView"

        binding.speedDialGrid.removeAllViews()
        val pad = BrowserUiKit.dp(this, 6)
        db.getSpeedDial().forEach { item ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(pad, BrowserUiKit.dp(this@MainActivity, 10), pad, BrowserUiKit.dp(this@MainActivity, 10))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
            }
            val icon = TextView(this).apply {
                text = item.title.take(1).uppercase()
                textSize = 20f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = BrowserUiKit.pillDrawable(item.colorHex)
                val sz = BrowserUiKit.dp(this@MainActivity, 48)
                layoutParams = LinearLayout.LayoutParams(sz, sz)
            }
            val label = TextView(this).apply {
                text = item.title
                textSize = 11f
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(0, BrowserUiKit.dp(this@MainActivity, 6), 0, 0)
                setTextColor(
                    if (tab.isPrivate) Color.WHITE
                    else ContextCompat.getColor(this@MainActivity, R.color.text_primary)
                )
            }
            tile.addView(icon)
            tile.addView(label)
            tile.setOnClickListener { loadInActiveTab(item.url) }
            tile.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Remove shortcut?")
                    .setMessage(item.title)
                    .setPositiveButton("Remove") { _, _ ->
                        db.removeSpeedDial(item.id)
                        populateNewTabPage(tab)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
                true
            }
            binding.speedDialGrid.addView(tile)
        }
    }

    private fun updateSuggestions(query: String) {
        val list = mutableListOf<PageSuggestion>()
        if (query.isNotBlank()) {
            list.add(
                PageSuggestion(
                    title = "Search ${prefs.searchEngine.label} for \"$query\"",
                    url = prefs.resolveInputToUrl(query),
                    isSearch = true
                )
            )
        }
        list.addAll(db.getSuggestions(query, 6))
        suggestionsAdapter.submit(list)
        binding.suggestionsList.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun hideSuggestions() {
        binding.suggestionsList.visibility = View.GONE
    }

    private fun showTabsSheet() {
        TabsSheet.show(
            context = this,
            tabs = tabs,
            activeTabId = activeTabId,
            canUndoClose = closedTabs.isNotEmpty(),
            onSelect = { tab ->
                activeTabId = tab.id
                renderActiveTabUi()
            },
            onClose = { closeTab(it) },
            onDuplicate = { createTab(it.url, it.isPrivate, true, it.engine, it.isDesktop) },
            onSetGroup = { tab, g ->
                tab.groupName = g
                persistTabs()
            },
            onNewTab = { isPriv -> createTab("", isPrivate = isPriv, select = true) },
            onUndoClose = {
                val restored = closedTabs.pollFirst() ?: return@show
                tabs.add(restored)
                activeTabId = restored.id
                renderActiveTabUi()
                if (!restored.isNewTab) loadInActiveTab(restored.url)
                persistTabs()
            },
            onCloseAll = {
                bloodSessions.values.forEach { it.close() }
                bloodSessions.clear()
                webViews.values.forEach { it.destroy() }
                webViews.clear()
                tabs.clear()
                createTab("", isPrivate = false, select = true)
            }
        )
    }

    private fun showMenuSheet() {
        val tab = currentTab()
        val host = AdBlocker.extractHost(tab.url)
        val adBlockActive = prefs.adBlockEnabled && (host == null || !prefs.isHostAllowlisted(host))
        MenuSheet.show(
            context = this,
            tab = tab,
            bookmarked = db.isBookmarked(tab.url),
            forceDark = prefs.forceDarkPages,
            adBlockActive = adBlockActive,
            cb = MenuCallbacks(
                onBack = { goBackActiveTab() },
                onForward = { goForwardActiveTab() },
                onReload = { reloadActiveTab() },
                onToggleBookmark = {
                    if (db.isBookmarked(tab.url)) {
                        db.removeBookmarkByUrl(tab.url)
                        Toast.makeText(this, "Removed bookmark", Toast.LENGTH_SHORT).show()
                    } else {
                        db.addBookmark(
                            com.contextdev.bloodbrowser.data.Bookmark(title = tab.title, url = tab.url)
                        )
                        Toast.makeText(this, "Bookmarked", Toast.LENGTH_SHORT).show()
                    }
                },
                onShare = { ShareUtil.shareText(this, tab.title, tab.url) },
                onNewTab = { createTab("", isPrivate = false, select = true) },
                onNewPrivateTab = { createTab("", isPrivate = true, select = true) },
                onToggleEngine = { toggleActiveTabEngine() },
                onToggleDesktop = {
                    tab.isDesktop = !tab.isDesktop
                    if (tab.engine == EngineMode.WEBVIEW) {
                        webViews[tab.id]?.let { applyWebViewSettings(it, tab); it.reload() }
                    } else {
                        val (w, h) = binding.bloodViewport.viewportCssSize()
                        bloodSessions[tab.id]?.let { s ->
                            lifecycleScope.launch {
                                s.resize(w, h, binding.bloodViewport.currentRenderScale(), tab.isDesktop, prefs.forceDarkPages)
                                renderBloodFrame(tab, s)
                            }
                        }
                    }
                },
                onReaderMode = { openReaderMode() },
                onBloodTools = { openBloodTools() },
                onFindInPage = {
                    binding.findBar.visibility = View.VISIBLE
                    binding.findInput.requestFocus()
                    showKeyboard(binding.findInput)
                },
                onBookmarks = { BookmarksSheet.show(this, db) { loadInActiveTab(it) } },
                onHistory = {
                    HistorySheet.show(this, db, { loadInActiveTab(it) }, { clearAllBrowsingData() })
                },
                onDownloads = { DownloadsSheet.show(this, db) },
                onSavePdf = { exportPdf() },
                onSaveScreenshot = { exportScreenshot() },
                onAddToReadingList = {
                    if (!tab.isNewTab) {
                        db.addBookmark(
                            com.contextdev.bloodbrowser.data.Bookmark(
                                title = tab.title,
                                url = tab.url,
                                folder = "Reading List",
                                isReadingList = true
                            )
                        )
                        Toast.makeText(this, "Saved to Reading list", Toast.LENGTH_SHORT).show()
                    }
                },
                onAddShortcut = {
                    if (!tab.isNewTab) ShareUtil.pinShortcut(this, tab.title, tab.url)
                },
                onToggleAdBlockForSite = {
                    if (host != null) {
                        val allowed = prefs.toggleHostAllowlist(host)
                        Toast.makeText(
                            this,
                            if (allowed) "Shield paused for $host" else "Shield active for $host",
                            Toast.LENGTH_SHORT
                        ).show()
                        reloadActiveTab()
                    }
                },
                onToggleForceDark = {
                    prefs.forceDarkPages = !prefs.forceDarkPages
                    webViews.values.forEach { applyWebViewSettings(it, currentTab()) }
                    bloodSessions[tab.id]?.let { s ->
                        lifecycleScope.launch {
                            s.setDark(prefs.forceDarkPages)
                            renderBloodFrame(tab, s)
                        }
                    }
                },
                onSettings = {
                    SettingsSheet.show(
                        context = this,
                        prefs = prefs,
                        onSettingsChanged = {
                            setupToolbarPlacement()
                            webViews.values.forEach { applyWebViewSettings(it, currentTab()) }
                            bloodSessions[currentTab().id]?.let { s ->
                                lifecycleScope.launch { s.setScripts(prefs.javascriptEnabled) }
                            }
                        },
                        onThemeChanged = { app.applyTheme(it) },
                        onClearAllData = { clearAllBrowsingData() }
                    )
                }
            )
        )
    }

    private fun openReaderMode() {
        val tab = currentTab()
        if (tab.isNewTab) return
        lifecycleScope.launch {
            val md = if (tab.engine == EngineMode.BLOOD && bloodSessions.containsKey(tab.id)) {
                bloodSessions[tab.id]!!.markdown(mainOnly = true).data
            } else {
                extractTextFromWebView(tab)
            }
            val panel = binding.tabletSidePanel
            if (panel != null) {
                binding.tabletSideTitle?.text = "Reader · ${tab.title.ifBlank { "Article" }}"
                binding.tabletSideContent?.text = md.ifBlank { "No readable article content found." }
                panel.visibility = View.VISIBLE
            } else {
                ReaderSheet.show(this@MainActivity, tab.title, md)
            }
        }
    }

    private fun openBloodTools() {
        val tab = currentTab()
        if (tab.isNewTab) {
            Toast.makeText(this, "Open a web page first", Toast.LENGTH_SHORT).show()
            return
        }
        val session = if (tab.engine == EngineMode.BLOOD) bloodSessions[tab.id] else null
        BloodToolsSheet.show(
            context = this,
            scope = lifecycleScope,
            pageTitle = tab.title,
            pageUrl = tab.url,
            onMarkdown = { session?.markdown(false)?.data ?: extractTextFromWebView(tab) },
            onHtml = { session?.html()?.data ?: evalWebViewJs(tab, "document.documentElement.outerHTML") },
            onLinks = { session?.links()?.data ?: evalWebViewJs(tab, "JSON.stringify([...document.links].map(a=>({text:a.innerText,url:a.href})))") },
            onMetadata = { session?.metadata()?.data ?: evalWebViewJs(tab, "JSON.stringify({title:document.title,url:location.href})") },
            onTables = { session?.tables()?.data ?: "Switch tab to Blood engine for structured table extraction." },
            onExtract = { spec -> session?.extract(spec)?.data ?: "Switch tab to Blood engine for selector-spec extraction." },
            onEval = { js ->
                if (session != null) {
                    val r = session.eval(js)
                    if (r.ok) r.data else "Error: ${r.error}"
                } else {
                    evalWebViewJs(tab, js)
                }
            },
            onOpenUrl = { loadInActiveTab(it) },
            onExportPdf = { exportPdf() },
            onExportPng = { exportScreenshot() }
        )
    }

    private fun runFindInPage(query: String) {
        val tab = currentTab()
        if (query.isBlank()) {
            binding.findCount.text = "0/0"
            webViews[tab.id]?.clearMatches()
            return
        }
        if (tab.engine == EngineMode.WEBVIEW) {
            val wv = webViews[tab.id] ?: return
            wv.setFindListener { active, total, _ ->
                findLastMatches = total
                binding.findCount.text = if (total == 0) "0/0" else "${active + 1}/$total"
            }
            wv.findAllAsync(query)
        } else {
            val session = bloodSessions[tab.id] ?: return
            lifecycleScope.launch {
                val res = session.findText(query)
                binding.findCount.text = "${res.matchCount} hits"
            }
        }
    }

    private fun exportPdf() {
        val tab = currentTab()
        if (tab.isNewTab) return
        val fileName = "${tab.title.ifBlank { "page" }.take(32)}.pdf"
        if (tab.engine == EngineMode.BLOOD && bloodSessions.containsKey(tab.id)) {
            lifecycleScope.launch {
                val bytes = bloodSessions[tab.id]!!.exportPdf("a4")
                if (bytes != null && bytes.isNotEmpty()) {
                    val f = ShareUtil.saveAndShareFile(this@MainActivity, fileName, "application/pdf", bytes)
                    db.addDownload(
                        DownloadEntry(
                            fileName = f.name,
                            url = tab.url,
                            filePath = f.absolutePath,
                            mimeType = "application/pdf",
                            sizeBytes = f.length(),
                            status = "Completed"
                        )
                    )
                    Toast.makeText(this@MainActivity, "Saved PDF: ${f.name}", Toast.LENGTH_LONG).show()
                    ShareUtil.openFile(this@MainActivity, f, "application/pdf")
                } else {
                    Toast.makeText(this@MainActivity, "PDF export failed", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            val pm = getSystemService(PRINT_SERVICE) as android.print.PrintManager
            webViews[tab.id]?.let { wv ->
                pm.print(tab.title.ifBlank { "Blood Page" }, wv.createPrintDocumentAdapter(tab.title), null)
            }
        }
    }

    private fun exportScreenshot() {
        val tab = currentTab()
        val bmp = if (tab.engine == EngineMode.BLOOD) {
            binding.bloodViewport.getSnapshot()
        } else {
            val wv = webViews[tab.id] ?: return
            Bitmap.createBitmap(wv.width.coerceAtLeast(1), wv.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                val c = android.graphics.Canvas(it)
                wv.draw(c)
            }
        } ?: return
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        val f = ShareUtil.saveAndShareFile(this, "${tab.title.ifBlank { "shot" }.take(28)}.png", "image/png", out.toByteArray())
        db.addDownload(
            DownloadEntry(
                fileName = f.name,
                url = tab.url,
                filePath = f.absolutePath,
                mimeType = "image/png",
                sizeBytes = f.length(),
                status = "Completed"
            )
        )
        Toast.makeText(this, "Saved screenshot: ${f.name}", Toast.LENGTH_SHORT).show()
        ShareUtil.shareFile(this, f, "image/png")
    }

    private fun enqueueSystemDownload(
        url: String,
        userAgent: String,
        disposition: String,
        mimeType: String,
        length: Long
    ) {
        try {
            val name = URLUtil.guessFileName(url, disposition, mimeType)
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                addRequestHeader("User-Agent", userAgent)
                setTitle(name)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            }
            val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(req)
            db.addDownload(
                DownloadEntry(
                    fileName = name,
                    url = url,
                    filePath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath + "/$name",
                    mimeType = mimeType,
                    sizeBytes = length.coerceAtLeast(0),
                    status = "Downloading"
                )
            )
            Toast.makeText(this, "Downloading $name", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSiteSecurityDialog() {
        PrivacySheet.show(
            context = this,
            prefs = prefs,
            tab = currentTab(),
            onSettingsChanged = {
                webViews.values.forEach { applyWebViewSettings(it, currentTab()) }
                renderActiveTabUi()
            },
            onBurnAll = { confirmBurnSession() }
        )
    }

    private fun confirmBurnSession() {
        AlertDialog.Builder(this)
            .setTitle("Burn session & data?")
            .setMessage("Closes all tabs and clears browsing history, cookies, cache, and site storage.")
            .setPositiveButton("Burn") { _, _ ->
                binding.root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                bloodSessions.values.forEach { it.close() }
                bloodSessions.clear()
                webViews.values.forEach {
                    it.clearCache(true)
                    it.clearHistory()
                    it.destroy()
                }
                webViews.clear()
                tabs.clear()
                closedTabs.clear()
                clearAllBrowsingData()
                createTab("", isPrivate = false, select = true)
                Toast.makeText(this, "Session burned. Fresh start.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBloodTextInputDialog(cssX: Float, cssY: Float) {
        val tab = currentTab()
        val session = bloodSessions[tab.id] ?: return
        val input = EditText(this).apply { hint = "Type into focused/tapped field" }
        AlertDialog.Builder(this)
            .setTitle("Input text")
            .setView(input)
            .setPositiveButton("Type") { _, _ ->
                lifecycleScope.launch {
                    session.typeAt(cssX, cssY, input.text.toString())
                    renderBloodFrame(tab, session)
                }
            }
            .setNeutralButton("Type + Enter") { _, _ ->
                lifecycleScope.launch {
                    session.typeAt(cssX, cssY, input.text.toString())
                    session.press("Enter")
                    renderBloodFrame(tab, session)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddShortcutDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(this@MainActivity, 20), BrowserUiKit.dp(this@MainActivity, 10), BrowserUiKit.dp(this@MainActivity, 20), 0)
        }
        val titleIn = EditText(this).apply { hint = "Title" }
        val urlIn = EditText(this).apply { hint = "https://..." }
        box.addView(titleIn)
        box.addView(urlIn)
        AlertDialog.Builder(this)
            .setTitle("Add shortcut")
            .setView(box)
            .setPositiveButton("Add") { _, _ ->
                val url = prefs.resolveInputToUrl(urlIn.text.toString())
                val title = titleIn.text.toString().ifBlank { url }
                db.addSpeedDial(title, url, 0xFFB91C1C.toInt())
                populateNewTabPage(currentTab())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun clearAllBrowsingData() {
        db.clearHistory(0)
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        webViews.values.forEach { it.clearCache(true); it.clearHistory() }
        lifecycleScope.launch {
            bloodSessions.values.forEach { it.clearCookies(); it.clearHttpCache() }
        }
        Toast.makeText(this, "Cleared browsing data", Toast.LENGTH_SHORT).show()
    }

    private suspend fun evalWebViewJs(tab: BrowserTab, js: String): String =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val wv = webViews[tab.id]
            if (wv == null) {
                cont.resumeWith(Result.success("WebView not loaded"))
                return@suspendCancellableCoroutine
            }
            wv.evaluateJavascript(js) { res ->
                cont.resumeWith(Result.success(res ?: "null"))
            }
        }

    private suspend fun extractTextFromWebView(tab: BrowserTab): String {
        val raw = evalWebViewJs(tab, "document.body ? document.body.innerText : ''")
        return raw.trim('"').replace("\\n", "\n").replace("\\t", "\t")
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.root.windowToken, 0)
    }

    private fun showKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    override fun onDestroy() {
        super.onDestroy()
        bloodSessions.values.forEach { it.close() }
        bloodSessions.clear()
        webViews.values.forEach { it.destroy() }
        webViews.clear()
    }

    private class SuggestionsAdapter(
        private val onClick: (PageSuggestion) -> Unit
    ) : RecyclerView.Adapter<SuggestionsAdapter.VH>() {
        private var items: List<PageSuggestion> = emptyList()

        fun submit(next: List<PageSuggestion>) {
            items = next
            notifyDataSetChanged()
        }

        class VH(val view: LinearLayout, val title: TextView, val sub: TextView) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(BrowserUiKit.dp(ctx, 16), BrowserUiKit.dp(ctx, 10), BrowserUiKit.dp(ctx, 16), BrowserUiKit.dp(ctx, 10))
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val t = TextView(ctx).apply {
                textSize = 14f
                maxLines = 1
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
            }
            val s = TextView(ctx).apply {
                textSize = 11f
                maxLines = 1
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            }
            row.addView(t)
            row.addView(s)
            return VH(row, t, s)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            val prefix = when {
                item.isSearch -> "⌕ "
                item.isBookmark -> "★ "
                else -> "↺ "
            }
            holder.title.text = prefix + item.title
            holder.sub.text = item.url
            holder.view.setOnClickListener { onClick(item) }
        }
    }
}
