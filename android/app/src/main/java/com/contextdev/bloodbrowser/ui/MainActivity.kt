package com.contextdev.bloodbrowser.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.content.res.Configuration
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
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import com.contextdev.bloodbrowser.data.ExtensionEngine
import com.contextdev.bloodbrowser.data.ExtensionStore
import com.contextdev.bloodbrowser.data.PageSuggestion
import com.contextdev.bloodbrowser.data.SiteLogos
import com.contextdev.bloodbrowser.data.ToolbarPosition
import com.contextdev.bloodbrowser.databinding.ActivityMainBinding
import com.contextdev.bloodbrowser.engine.AdBlocker
import com.contextdev.bloodbrowser.engine.BloodEngineSession
import com.contextdev.bloodbrowser.engine.NativeBlood
import com.contextdev.bloodbrowser.mcp.ConfirmationRequest
import com.contextdev.bloodbrowser.mcp.McpBrowserBridge
import com.contextdev.bloodbrowser.mcp.McpHttpServer
import com.contextdev.bloodbrowser.mcp.McpTabInfo
import com.contextdev.bloodbrowser.mcp.McpToolResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.CountDownLatch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val app by lazy { application as BloodBrowserApp }
    private val prefs by lazy { app.prefs }
    private val db by lazy { app.db }
    private val extensionStore by lazy { ExtensionStore(this) }
    @Volatile private var cachedExtBlockedHosts: Set<String> = emptySet()

    private val tabs = mutableListOf<BrowserTab>()
    private val closedTabs = ArrayDeque<BrowserTab>()
    private val bloodSessions = mutableMapOf<String, BloodEngineSession>()
    private val webViews = mutableMapOf<String, WebView>()
    private val tabErrors = mutableMapOf<String, BrowserErrorModel>()
    private val tabConsoleLogs = mutableMapOf<String, MutableList<String>>()
    private val tabNetworkLogs = mutableMapOf<String, MutableList<String>>()
    private var activeTabId: String = ""
    private var inspectPickerActive: Boolean = false
    private lateinit var errorPageContainer: FrameLayout
    private var mcpBannerView: LinearLayout? = null
    private var mcpBannerText: TextView? = null
    private var mcpServer: McpHttpServer? = null
    private var navJob: kotlinx.coroutines.Job? = null
    private var scrollRenderJob: kotlinx.coroutines.Job? = null
    private var lastRenderedScrollX = -1f
    private var lastRenderedScrollY = -1f

    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var fullscreenCustomView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var findLastMatches = 0

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (fileChooserCallback != null) {
            fileChooserCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
            fileChooserCallback = null
        } else if (uris.isNotEmpty()) {
            val names = uris.joinToString(", ") { it.lastPathSegment ?: it.toString() }
            Toast.makeText(this, "Selected ${uris.size} file(s): $names", Toast.LENGTH_LONG).show()
        }
    }

    private val extensionFilePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Custom Extension"
            val mime = contentResolver.getType(uri).orEmpty().lowercase()
            val isZip = name.endsWith(".zip", true) || mime.contains("zip")
            val ext = if (isZip) {
                contentResolver.openInputStream(uri)?.use { ExtensionEngine.parseZipExtension(it, name) }
            } else {
                val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                ExtensionEngine.parseImport(raw, name)
            }
            if (ext != null) {
                AlertDialog.Builder(this)
                    .setTitle("Install extension?")
                    .setMessage(ExtensionEngine.formatPermissionSummary(ext))
                    .setPositiveButton("Allow & Install") { _, _ ->
                        extensionStore.install(ext)
                        refreshExtensionBlockCache()
                        Toast.makeText(this, "Installed extension: ${ext.name}", Toast.LENGTH_LONG).show()
                        openExtensionsSheet()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                Toast.makeText(this, "Invalid extension ZIP, JSON manifest, or userscript", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to read extension file: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val localFilePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val mime = contentResolver.getType(uri).orEmpty()
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val tab = currentTab()
            if (mime.contains("html") || text.trimStart().startsWith("<")) {
                if (tab.engine == EngineMode.WEBVIEW) {
                    tab.url = "about:blank"
                    tab.title = uri.lastPathSegment ?: "Local HTML"
                    renderActiveTabUi()
                    getOrCreateWebView(tab).loadDataWithBaseURL("https://local.crimson/", text, "text/html", "UTF-8", null)
                } else {
                    val session = getOrCreateBloodSession(tab)
                    tab.url = "https://local.crimson/"
                    tab.title = uri.lastPathSegment ?: "Local HTML"
                    renderActiveTabUi()
                    lifecycleScope.launch {
                        session.setContent(text, "https://local.crimson/")
                        renderBloodFrame(tab, session)
                    }
                }
            } else {
                val escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                val html = "<html><body style='background:#0d1117;color:#f8fafc;font-family:monospace;padding:16px;white-space:pre-wrap;'>$escaped</body></html>"
                tab.url = "https://local.crimson/file"
                tab.title = uri.lastPathSegment ?: "Local File"
                tab.engine = EngineMode.WEBVIEW
                renderActiveTabUi()
                getOrCreateWebView(tab).loadDataWithBaseURL("https://local.crimson/", html, "text/html", "UTF-8", null)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't open file: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val suggestionsAdapter = SuggestionsAdapter { item ->
        hideSuggestions()
        binding.omniboxInput.clearFocus()
        hideKeyboard()
        loadInActiveTab(item.url)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbarPlacement()
        setupEdgeToEdgeInsets()
        setupMcpBanner()
        setupErrorPageContainer()
        setupOmnibox()
        setupBloodViewport()
        setupControls()
        setupBackHandler()
        refreshExtensionBlockCache()
        AdBlocker.loadCachedList(this)
        if (prefs.adBlockAutoUpdate && System.currentTimeMillis() - prefs.adBlockLastUpdatedMs > 24 * 60 * 60 * 1000L) {
            lifecycleScope.launch(Dispatchers.IO) {
                val count = AdBlocker.updateRemoteList(this@MainActivity)
                if (count > 0) {
                    prefs.adBlockLastUpdatedMs = System.currentTimeMillis()
                    prefs.adBlockRemoteCount = count
                }
            }
        }
        restoreOrCreateInitialTab()
        prewarmActiveBloodWorker()
        syncMcpServerState()
        handleIncomingIntent(intent)
    }

    private fun prewarmActiveBloodWorker() {
        if (!NativeBlood.loaded || tabs.isEmpty()) return
        val tab = currentTab()
        if (tab.engine == EngineMode.BLOOD && tab.isNewTab) {
            val session = getOrCreateBloodSession(tab)
            lifecycleScope.launch { session.prewarm() }
        }
    }

    private fun isAppDarkMode(): Boolean {
        val uiMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun updateSystemBarsAppearance(isPrivate: Boolean) {
        val lightIcons = isAppDarkMode() || isPrivate
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !lightIcons
            isAppearanceLightNavigationBars = !lightIcons
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        if (!isTabletLayout && prefs.toolbarPosition == ToolbarPosition.BOTTOM) {
            binding.bottomToolbarSlot.setBackgroundColor(
                if (isPrivate) ContextCompat.getColor(this, R.color.surface_private_bar)
                else ContextCompat.getColor(this, R.color.surface_bar)
            )
        } else {
            binding.bottomToolbarSlot.setBackgroundColor(Color.TRANSPARENT)
        }
    }

    private fun setupEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            val phoneBottomDocked = !isTabletLayout && prefs.toolbarPosition == ToolbarPosition.BOTTOM
            if (phoneBottomDocked) {
                view.setPadding(bars.left, bars.top, bars.right, 0)
                binding.bottomToolbarSlot.setPadding(0, 0, 0, bars.bottom)
            } else {
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                binding.bottomToolbarSlot.setPadding(0, 0, 0, 0)
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.rootContainer)
        updateSystemBarsAppearance(isPrivate = false)
    }

    private fun setupErrorPageContainer() {
        errorPageContainer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }
        val insertIndex = binding.contentFrame.indexOfChild(binding.suggestionsList)
        if (insertIndex >= 0) {
            binding.contentFrame.addView(errorPageContainer, insertIndex)
        } else {
            binding.contentFrame.addView(errorPageContainer)
        }
    }

    private fun showErrorPage(tab: BrowserTab, model: BrowserErrorModel) {
        tabErrors[tab.id] = model
        if (tab.id != activeTabId) return
        binding.bloodViewport.visibility = View.GONE
        binding.webViewRefresh.visibility = View.GONE
        binding.newTabPage.visibility = View.GONE
        errorPageContainer.removeAllViews()
        errorPageContainer.addView(
            ErrorPageView.build(
                context = this,
                model = model,
                canGoBack = tab.canGoBack,
                isPrivate = tab.isPrivate,
                actions = ErrorPageActions(
                    onRetry = {
                        if (model.url == "blood://404") {
                            showErrorPage(tab, ErrorPageMapper.notFound(model.url))
                        } else if (model.url.isNotBlank()) {
                            loadInActiveTab(model.url, bypassSafety = true)
                        }
                    },
                    onOpenInWebView = {
                        tab.engine = EngineMode.WEBVIEW
                        tabErrors.remove(tab.id)
                        if (model.url.isNotBlank() && !model.url.startsWith("blood://")) {
                            loadInActiveTab(model.url, bypassSafety = true)
                        } else {
                            renderActiveTabUi()
                        }
                    },
                    onGoBack = {
                        if (tab.canGoBack) {
                            goBackActiveTab()
                        } else {
                            tabErrors.remove(tab.id)
                            tab.url = ""
                            tab.title = if (tab.isPrivate) "Private tab" else "New tab"
                            renderActiveTabUi()
                        }
                    },
                    onSearchInstead = {
                        val q = model.url.ifBlank { tab.url }
                        val searchUrl = prefs.searchEngine.urlTemplate.replace(
                            "%s",
                            java.net.URLEncoder.encode(q, "UTF-8")
                        )
                        loadInActiveTab(searchUrl, bypassSafety = true)
                    },
                    onGoHome = {
                        tabErrors.remove(tab.id)
                        val home = prefs.homepage
                        if (home == "blood://newtab") {
                            tab.url = ""
                            tab.title = if (tab.isPrivate) "Private tab" else "New tab"
                            renderActiveTabUi()
                        } else {
                            loadInActiveTab(home)
                        }
                    }
                )
            )
        )
        errorPageContainer.visibility = View.VISIBLE
        setLoading(tab, false, 0)
        syncToolbar(tab)
    }

    private fun hideErrorPage() {
        if (!::errorPageContainer.isInitialized) return
        errorPageContainer.visibility = View.GONE
        errorPageContainer.removeAllViews()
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
        ViewCompat.requestApplyInsets(binding.rootContainer)
        if (tabs.isNotEmpty()) updateSystemBarsAppearance(currentTab().isPrivate)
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
        binding.btnOmniboxPlus.setOnClickListener { showPlusQuickMenu() }
        binding.creditFooter.setOnClickListener { loadInActiveTab("https://github.com/nandandas2407-web") }

        // Tablet-only controls (nullable on phone layout)
        binding.btnBack?.setOnClickListener { goBackActiveTab() }
        binding.btnForward?.setOnClickListener { goForwardActiveTab() }
        binding.btnTabletNewTab?.setOnClickListener { createTab("", isPrivate = false, select = true) }
        binding.btnTabletPrivate?.setOnClickListener { createTab("", isPrivate = true, select = true) }
        binding.btnTabletReader?.setOnClickListener { openReaderMode() }
        binding.btnCloseSidePanel?.setOnClickListener { binding.tabletSidePanel?.visibility = View.GONE }

        binding.webViewRefresh.setColorSchemeResources(R.color.blood_red)
        binding.webViewRefresh.setProgressBackgroundColorSchemeResource(R.color.surface_card)
        binding.webViewRefresh.setDistanceToTriggerSync(BrowserUiKit.dp(this, 140))
        binding.webViewRefresh.setOnChildScrollUpCallback { _, _ ->
            val wv = webViews[activeTabId]
            wv != null && (wv.scrollY > 0 || wv.canScrollVertically(-1))
        }
        binding.webViewRefresh.setOnRefreshListener {
            val wv = webViews[activeTabId]
            if (wv != null && wv.scrollY <= 0) {
                wv.reload()
            }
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
        binding.bloodViewport.onTextCommit = { text ->
            val tab = currentTab()
            val session = bloodSessions[tab.id]
            if (session != null && tab.engine == EngineMode.BLOOD && text.isNotEmpty()) {
                lifecycleScope.launch {
                    val frame = session.typeRender(
                        text = text,
                        cssX = -1f,
                        cssY = -1f,
                        clear = false,
                        submit = false
                    )
                    applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = false)
                }
            }
        }
        binding.bloodViewport.onKeyAction = { key ->
            val tab = currentTab()
            val session = bloodSessions[tab.id]
            if (session != null && tab.engine == EngineMode.BLOOD) {
                lifecycleScope.launch {
                    val frame = session.pressRender(key)
                    applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = key == "Enter")
                    if (key == "Enter" || key == "Escape") {
                        binding.bloodViewport.endInlineTextInput()
                    }
                }
            }
        }
        binding.bloodViewport.onTap = { x, y ->
            val tab = currentTab()
            val session = bloodSessions[tab.id]
            if (session != null && tab.engine == EngineMode.BLOOD) {
                if (inspectPickerActive) {
                    inspectPickerActive = false
                    lifecycleScope.launch {
                        val res = session.inspectAt(x, y)
                        showInspectResultDialog(res.data.ifBlank { res.error })
                    }
                } else {
                    navJob?.cancel()
                    setLoading(tab, true, 30)
                    navJob = lifecycleScope.launch {
                        val (sx, sy) = binding.bloodViewport.currentScroll()
                        session.scrollTo(sx, sy)
                        val frame = session.tapRender(x, y)
                        applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = false)
                        if (frame.meta.ok && frame.meta.focusedEditable) {
                            binding.bloodViewport.beginInlineTextInput(frame.meta.focusedType)
                        } else {
                            binding.bloodViewport.endInlineTextInput()
                        }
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
                val moved = kotlin.math.abs(sx - lastRenderedScrollX) > 18f ||
                    kotlin.math.abs(sy - lastRenderedScrollY) > 18f
                if (moved) {
                    scrollRenderJob?.cancel()
                    scrollRenderJob = lifecycleScope.launch {
                        session.scrollTo(sx, sy)
                        val frame = session.render(sx, sy)
                        if (frame.meta.ok && frame.bitmap != null && tab.id == activeTabId) {
                            lastRenderedScrollX = frame.meta.scrollX
                            lastRenderedScrollY = frame.meta.scrollY
                            binding.bloodViewport.setFrame(frame.bitmap, frame.meta, prefs.forceDarkPages)
                        }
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
            val savedActive = prefs.activeTabId
            activeTabId = tabs.firstOrNull { it.id == savedActive }?.id ?: tabs.first().id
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
        tabErrors.remove(tab.id)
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
        prefs.activeTabId = activeTabId
    }

    private fun updateTabBadge() {
        binding.tabCountBadge.text = if (tabs.size > 99) "∞" else tabs.size.toString()
        syncTabletTabStrip()
    }

    private fun syncTabletTabStrip() {
        val strip = binding.tabletTabStrip ?: return
        strip.removeAllViews()
        val padH = BrowserUiKit.dp(this, 12)
        val marginEnd = BrowserUiKit.dp(this, 6)
        tabs.forEach { tab ->
            val active = tab.id == activeTabId
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BrowserUiKit.cardDrawable(this@MainActivity, stroke = active).apply {
                    cornerRadius = BrowserUiKit.dp(this@MainActivity, 10).toFloat()
                    if (tab.isPrivate) setColor(Color.parseColor("#241E38"))
                    if (active) setStroke(
                        BrowserUiKit.dp(this@MainActivity, 2),
                        ContextCompat.getColor(this@MainActivity, R.color.blood_red)
                    )
                }
                setPadding(padH, BrowserUiKit.dp(this@MainActivity, 4), BrowserUiKit.dp(this@MainActivity, 8), BrowserUiKit.dp(this@MainActivity, 4))
                layoutParams = LinearLayout.LayoutParams(
                    BrowserUiKit.dp(this@MainActivity, 192),
                    BrowserUiKit.dp(this@MainActivity, 34)
                ).apply { rightMargin = marginEnd }
            }
            chip.addView(TextView(this).apply {
                text = tab.title.ifBlank { if (tab.isPrivate) "Private tab" else "New tab" }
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
                textSize = 12f
                setPadding(BrowserUiKit.dp(this@MainActivity, 8), 0, BrowserUiKit.dp(this@MainActivity, 2), 0)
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

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun getOrCreateWebView(tab: BrowserTab): WebView {
        return webViews.getOrPut(tab.id) {
            WebView(this).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                isFocusable = true
                isFocusableInTouchMode = true
                setOnTouchListener { v, event ->
                    when (event.action) {
                        android.view.MotionEvent.ACTION_DOWN,
                        android.view.MotionEvent.ACTION_UP -> {
                            if (!v.hasFocus()) v.requestFocus()
                        }
                    }
                    false
                }
                applyWebViewSettings(this, tab)
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest
                    ): WebResourceResponse? {
                        val reqUrl = request.url.toString()
                        val reqHost = AdBlocker.extractHost(reqUrl)
                        val pageHost = tab.currentPageHost.ifBlank { AdBlocker.extractHost(reqUrl).orEmpty() }
                        val extHosts = cachedExtBlockedHosts
                        val extBlocked = !request.isForMainFrame && reqHost != null && extHosts.isNotEmpty() && (
                            extHosts.contains(reqHost) ||
                                extHosts.any { reqHost.endsWith(".$it") }
                        )
                        val blocked = extBlocked || AdBlocker.shouldBlockRequest(
                            url = reqUrl,
                            pageHost = pageHost,
                            isMainFrame = request.isForMainFrame,
                            enabled = prefs.adBlockEnabled,
                            allowlisted = prefs.allowlistedHosts
                        )
                        recordNetworkLog(tab.id, "${if (blocked) "[BLOCKED]" else "[REQ]"} ${request.method} ${reqUrl.take(120)}")
                        if (blocked) {
                            synchronized(tab) { tab.blockedCount += 1 }
                            runOnUiThread { prefs.totalBlocked += 1 }
                            return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url.toString()
                        if (url.startsWith("blood://", ignoreCase = true)) {
                            loadInActiveTab(url)
                            return true
                        }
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
                        tab.currentPageHost = AdBlocker.extractHost(url).orEmpty()
                        synchronized(tab) { tab.blockedCount = 0 }
                        tabNetworkLogs[tab.id]?.clear()
                        tabConsoleLogs[tab.id]?.clear()
                        tabErrors.remove(tab.id)
                        if (tab.id == activeTabId) hideErrorPage()
                        setLoading(tab, true, 15)
                        if (tab.id == activeTabId) syncToolbar(tab)
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        tab.url = url
                        val host = AdBlocker.extractHost(url).orEmpty()
                        tab.currentPageHost = host
                        tab.title = view.title.orEmpty().ifBlank { url }
                        tab.canGoBack = view.canGoBack()
                        tab.canGoForward = view.canGoForward()
                        if (!tabErrors.containsKey(tab.id)) {
                            prefs.pagesLoaded += 1
                            if (!tab.isPrivate) db.addHistory(tab.title, url)
                            if (prefs.adBlockEnabled && (host.isBlank() || !prefs.isHostAllowlisted(host))) {
                                view.evaluateJavascript(AdBlocker.cosmeticHideJs, null)
                            }
                            injectExtensionsIntoWebView(view, url)
                        }
                        setLoading(tab, false, 100)
                        if (tab.id == activeTabId) syncToolbar(tab)
                        persistTabs()
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: WebResourceError
                    ) {
                        if (!request.isForMainFrame) return
                        val errUrl = request.url?.toString().orEmpty().ifBlank { tab.url }
                        tab.url = errUrl
                        showErrorPage(
                            tab,
                            ErrorPageMapper.fromWebViewError(
                                url = errUrl,
                                errorCode = error.errorCode,
                                description = error.description?.toString().orEmpty()
                            )
                        )
                    }

                    override fun onReceivedHttpError(
                        view: WebView,
                        request: WebResourceRequest,
                        errorResponse: WebResourceResponse
                    ) {
                        if (!request.isForMainFrame) return
                        val status = errorResponse.statusCode
                        if (status == 404 || status >= 500) {
                            val errUrl = request.url?.toString().orEmpty().ifBlank { tab.url }
                            tab.url = errUrl
                            showErrorPage(tab, ErrorPageMapper.fromHttpStatus(errUrl, status, "System WebView"))
                        }
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                        val level = consoleMessage.messageLevel().name
                        recordConsoleLog(tab.id, "[$level] ${consoleMessage.message()} (${consoleMessage.lineNumber()})")
                        return super.onConsoleMessage(consoleMessage)
                    }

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
                            val host = SiteLogos.extractHost(request.origin?.toString().orEmpty())
                            val needsCam = request.resources.any { it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }
                            if (needsCam && host.isNotBlank() && !prefs.getSiteSetting(host, "camera", true)) {
                                request.deny()
                                return@runOnUiThread
                            }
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
                        val host = SiteLogos.extractHost(origin)
                        if (host.isNotBlank() && !prefs.getSiteSetting(host, "location", true)) {
                            callback.invoke(origin, false, false)
                            return
                        }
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
                addJavascriptInterface(object {
                    @android.webkit.JavascriptInterface
                    fun saveDataUrl(dataUrl: String, fileName: String, mimeType: String) {
                        runOnUiThread {
                            saveDataUrlDownload(dataUrl, fileName, mimeType, tab.isPrivate)
                        }
                    }

                    @android.webkit.JavascriptInterface
                    fun onError(msg: String) {
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, "Blob download failed: $msg", Toast.LENGTH_LONG).show()
                        }
                    }
                }, "CrimsonDownloadBridge")
                setOnLongClickListener { v ->
                    val wv = v as? WebView ?: return@setOnLongClickListener false
                    val hit = wv.hitTestResult
                    val extra = hit.extra?.trim().orEmpty()
                    if (extra.isBlank()) return@setOnLongClickListener false
                    val canDownload = hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                        hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
                        hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE
                    if (!canDownload) return@setOnLongClickListener false
                    val items = arrayOf("Download / Save", "Open in new tab", "Copy link")
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(extra.take(64))
                        .setItems(items) { _, which ->
                            when (which) {
                                0 -> enqueueSystemDownload(
                                    url = extra,
                                    userAgent = wv.settings.userAgentString.orEmpty(),
                                    disposition = "",
                                    mimeType = com.contextdev.bloodbrowser.data.DownloadHelper.guessMimeType(extra, null),
                                    length = 0L,
                                    referer = tab.url
                                )
                                1 -> createTab(extra, isPrivate = tab.isPrivate, select = true, engine = tab.engine)
                                2 -> {
                                    val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("URL", extra))
                                    Toast.makeText(this@MainActivity, "Link copied", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        .show()
                    true
                }
                setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
                    enqueueSystemDownload(
                        url = url,
                        userAgent = userAgent,
                        disposition = contentDisposition,
                        mimeType = mimeType,
                        length = contentLength,
                        referer = tab.url
                    )
                }
            }
        }
    }

    private fun applyAllWebViewSettings() {
        webViews.forEach { (tabId, wv) ->
            val owner = tabs.firstOrNull { it.id == tabId } ?: return@forEach
            applyWebViewSettings(wv, owner)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun applyWebViewSettings(wv: WebView, tab: BrowserTab) {
        val host = SiteLogos.extractHost(tab.url)
        val siteJs = if (host.isNotBlank()) prefs.getSiteSetting(host, "js", prefs.javascriptEnabled) else prefs.javascriptEnabled
        wv.settings.apply {
            javaScriptEnabled = siteJs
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
            } else {
                userAgentString = WebSettings.getDefaultUserAgent(this@MainActivity)
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, prefs.forceDarkPages)
            }
        }
        val cm = CookieManager.getInstance()
        // Never turn off global cookies when a private tab is active; isolate private tabs per-WebView.
        cm.setAcceptCookie(true)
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
        if (url.equals("blood://newtab", ignoreCase = true)) {
            tabErrors.remove(tab.id)
            hideErrorPage()
            tab.url = ""
            tab.title = if (tab.isPrivate) "Private tab" else "New tab"
            renderActiveTabUi()
            return
        }
        if (url.equals("blood://404", ignoreCase = true)) {
            tab.url = "blood://404"
            tab.title = "404 · Page not found"
            renderActiveTabUi()
            showErrorPage(tab, ErrorPageMapper.notFound("blood://404", tab.engine.label))
            persistTabs()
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
        tabErrors.remove(tab.id)
        hideErrorPage()
        tab.url = url
        tab.currentPageHost = AdBlocker.extractHost(url).orEmpty()
        tab.lastVisited = System.currentTimeMillis()
        renderActiveTabUi()
        if (tab.engine == EngineMode.BLOOD) {
            if (com.contextdev.bloodbrowser.data.DownloadHelper.isDownloadableUrl(url) &&
                !url.endsWith(".html", ignoreCase = true)
            ) {
                enqueueSystemDownload(
                    url = url,
                    userAgent = prefs.customUserAgent,
                    disposition = "",
                    mimeType = com.contextdev.bloodbrowser.data.DownloadHelper.guessMimeType(url, null),
                    length = 0L,
                    referer = tab.url.takeIf { it.startsWith("http") }
                )
                return
            }
            if (!NativeBlood.loaded) {
                // Gracefully explain and fall back to WebView if native lib missing (e.g. x86 emulator)
                Toast.makeText(this, "Blood native arm64 lib unavailable; switching tab to WebView", Toast.LENGTH_LONG).show()
                tab.engine = EngineMode.WEBVIEW
                renderActiveTabUi()
                getOrCreateWebView(tab).loadUrl(url)
                return
            }
            val session = getOrCreateBloodSession(tab)
            navJob?.cancel()
            scrollRenderJob?.cancel()
            lastRenderedScrollX = -1f
            lastRenderedScrollY = -1f
            binding.bloodViewport.clearFrame(dark = isAppDarkMode() || prefs.forceDarkPages || tab.isPrivate)
            binding.bloodViewport.resetScroll()
            binding.bloodViewport.setStatusMessage("Loading $url…")
            setLoading(tab, true, 30)
            navJob = lifecycleScope.launch {
                val frame = session.gotoRender(url, "load")
                applyBloodRenderResult(tab, session, frame, url, recordHistory = true)
            }
        } else {
            val wv = getOrCreateWebView(tab)
            wv.loadUrl(url)
        }
        persistTabs()
    }

    private fun applyBloodRenderResult(
        tab: BrowserTab,
        session: BloodEngineSession,
        frame: com.contextdev.bloodbrowser.engine.BloodRenderResult,
        fallbackUrl: String,
        recordHistory: Boolean
    ) {
        val meta = frame.meta
        if (meta.ok && meta.status in 200..299 &&
            com.contextdev.bloodbrowser.data.DownloadHelper.isDownloadableMime(meta.contentType)
        ) {
            setLoading(tab, false, 100)
            enqueueSystemDownload(
                url = meta.url.ifBlank { fallbackUrl },
                userAgent = prefs.customUserAgent,
                disposition = "",
                mimeType = meta.contentType,
                length = 0L,
                referer = tab.url.takeIf { it.startsWith("http") }
            )
            return
        }
        if (meta.ok && meta.status in 400..599) {
            updateTabFromBlood(tab, meta.url, meta.title, meta.canBack, meta.canForward)
            showErrorPage(
                tab,
                ErrorPageMapper.fromBloodMeta(
                    url = meta.url.ifBlank { fallbackUrl },
                    error = meta.error,
                    errorKind = meta.errorKind,
                    status = meta.status,
                    stderr = session.getLastStderr(),
                    dnsServers = session.lastDnsServers
                )
            )
        } else if (meta.ok && frame.bitmap != null) {
            updateTabFromBlood(tab, meta.url, meta.title, meta.canBack, meta.canForward)
            if (recordHistory) {
                prefs.pagesLoaded += 1
                if (!tab.isPrivate) db.addHistory(tab.title, tab.url)
                recordNetworkLog(
                    tab.id,
                    "[BLOOD] HTTP ${meta.status} · load ${meta.loadMs}ms · render ${meta.renderMs}ms · ${meta.url}"
                )
                injectExtensionsIntoBlood(session, meta.url)
            }
            tabErrors.remove(tab.id)
            if (tab.id == activeTabId) {
                hideErrorPage()
                lastRenderedScrollX = meta.scrollX
                lastRenderedScrollY = meta.scrollY
                binding.bloodViewport.setFrame(frame.bitmap, meta, prefs.forceDarkPages)
            }
            setLoading(tab, false, 100)
        } else {
            showErrorPage(
                tab,
                ErrorPageMapper.fromBloodMeta(
                    url = meta.url.ifBlank { fallbackUrl },
                    error = meta.error.ifBlank { "Blood engine returned an empty frame." },
                    errorKind = meta.errorKind.ifBlank { "render" },
                    status = meta.status,
                    stderr = session.getLastStderr(),
                    dnsServers = session.lastDnsServers
                )
            )
        }
    }

    private suspend fun renderBloodFrame(tab: BrowserTab, session: BloodEngineSession) {
        setLoading(tab, true, 75)
        val (sx, sy) = binding.bloodViewport.currentScroll()
        val frame = session.render(sx, sy)
        applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = false)
    }

    private fun updateTabFromBlood(tab: BrowserTab, url: String, title: String, back: Boolean, fwd: Boolean) {
        if (url.isNotBlank()) {
            tab.url = url
            tab.currentPageHost = AdBlocker.extractHost(url).orEmpty()
        }
        tab.title = title.ifBlank { tab.url }
        tab.canGoBack = back
        tab.canGoForward = fwd
        if (tab.id == activeTabId) syncToolbar(tab)
        persistTabs()
    }

    private fun reloadActiveTab() {
        val tab = currentTab()
        if (tab.isNewTab) return
        if (tab.url.equals("blood://404", ignoreCase = true)) {
            showErrorPage(tab, ErrorPageMapper.notFound("blood://404", tab.engine.label))
            return
        }
        tabErrors.remove(tab.id)
        hideErrorPage()
        if (tab.engine == EngineMode.BLOOD) {
            val session = getOrCreateBloodSession(tab)
            navJob?.cancel()
            scrollRenderJob?.cancel()
            val (sx, sy) = binding.bloodViewport.currentScroll()
            binding.bloodViewport.clearFrame(dark = isAppDarkMode() || prefs.forceDarkPages || tab.isPrivate)
            binding.bloodViewport.setStatusMessage("Reloading ${tab.url}…")
            setLoading(tab, true, 35)
            navJob = lifecycleScope.launch {
                val frame = session.reloadRender(sx, sy, "load")
                applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = false)
            }
        } else {
            renderActiveTabUi()
            webViews[tab.id]?.reload()
        }
    }

    private fun goBackActiveTab() {
        val tab = currentTab()
        tabErrors.remove(tab.id)
        hideErrorPage()
        if (tab.engine == EngineMode.BLOOD) {
            val session = bloodSessions[tab.id] ?: return
            navJob?.cancel()
            setLoading(tab, true, 35)
            navJob = lifecycleScope.launch {
                val frame = session.backRender()
                applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = false)
            }
        } else {
            renderActiveTabUi()
            webViews[tab.id]?.goBack()
        }
    }

    private fun goForwardActiveTab() {
        val tab = currentTab()
        tabErrors.remove(tab.id)
        hideErrorPage()
        if (tab.engine == EngineMode.BLOOD) {
            val session = bloodSessions[tab.id] ?: return
            navJob?.cancel()
            setLoading(tab, true, 35)
            navJob = lifecycleScope.launch {
                val frame = session.forwardRender()
                applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = false)
            }
        } else {
            renderActiveTabUi()
            webViews[tab.id]?.goForward()
        }
    }

    private fun toggleActiveTabEngine() {
        val tab = currentTab()
        tabErrors.remove(tab.id)
        hideErrorPage()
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
        updateSystemBarsAppearance(tab.isPrivate)

        val isPrivateBar = tab.isPrivate
        binding.rootContainer.setBackgroundColor(
            if (isPrivateBar) ContextCompat.getColor(this, R.color.surface_private_bar)
            else ContextCompat.getColor(this, R.color.surface_bg)
        )
        binding.browserToolbar.setBackgroundColor(
            if (isPrivateBar) ContextCompat.getColor(this, R.color.surface_private_bar)
            else ContextCompat.getColor(this, R.color.surface_bar)
        )
        binding.newTabPage.setBackgroundColor(
            if (isPrivateBar) ContextCompat.getColor(this, R.color.surface_private)
            else ContextCompat.getColor(this, R.color.surface_bg)
        )
        binding.privateBanner.visibility = if (isPrivateBar) View.VISIBLE else View.GONE

        val tabError = tabErrors[tab.id]
        if (tabError != null) {
            showErrorPage(tab, tabError)
        } else if (tab.isNewTab) {
            hideErrorPage()
            binding.newTabPage.visibility = View.VISIBLE
            binding.bloodViewport.visibility = View.GONE
            binding.webViewRefresh.visibility = View.GONE
            populateNewTabPage(tab)
        } else if (tab.engine == EngineMode.BLOOD) {
            hideErrorPage()
            binding.newTabPage.visibility = View.GONE
            binding.webViewRefresh.visibility = View.GONE
            binding.bloodViewport.visibility = View.VISIBLE
        } else {
            hideErrorPage()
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
        binding.engineBadge.text = if (tab.engine == EngineMode.BLOOD) {
            val ms = bloodSessions[tab.id]?.lastLoadMs ?: 0L
            if (isTabletLayout && !tab.isNewTab && ms > 0L) "BLOOD · ${ms}ms" else "BLOOD"
        } else {
            "WV"
        }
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
        syncTabletTabStrip()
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
        binding.newTabSearchCard.elevation = BrowserUiKit.dp(this, 4).toFloat()
        binding.statsRow.elevation = BrowserUiKit.dp(this, 3).toFloat()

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
            val logoRes = SiteLogos.forUrl(item.url)
            val iconFrame = FrameLayout(this).apply {
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_logo_tile)
                elevation = BrowserUiKit.dp(this@MainActivity, 4).toFloat()
                val sz = BrowserUiKit.dp(this@MainActivity, 54)
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(logoRes)
                    if (!SiteLogos.isColoredBrandLogo(item.url)) {
                        setColorFilter(item.colorHex)
                    }
                    val p = BrowserUiKit.dp(this@MainActivity, 13)
                    setPadding(p, p, p, p)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                })
            }
            val label = TextView(this).apply {
                text = item.title
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setPadding(0, BrowserUiKit.dp(this@MainActivity, 7), 0, 0)
                setTextColor(
                    if (tab.isPrivate) Color.WHITE
                    else ContextCompat.getColor(this@MainActivity, R.color.text_primary)
                )
            }
            tile.addView(iconFrame)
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
            list.addAll(db.getSuggestions(query, 7))
        } else {
            // Default search bar shows recently used websites first!
            val seen = mutableSetOf<String>()
            db.getHistory("", 8).forEach { h ->
                if (seen.add(h.url)) list.add(PageSuggestion(h.title, h.url))
            }
            if (list.size < 6) {
                db.getSpeedDial().forEach { s ->
                    if (list.size < 6 && seen.add(s.url)) {
                        list.add(PageSuggestion(s.title, s.url, isBookmark = true))
                    }
                }
            }
        }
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
                tabErrors.clear()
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
                onBloodTools = { openBloodTools("Markdown") },
                onInspectElement = { openBloodTools("Inspect") },
                onExtensions = { openExtensionsSheet() },
                onFindInPage = {
                    binding.findBar.visibility = View.VISIBLE
                    binding.findInput.requestFocus()
                    showKeyboard(binding.findInput)
                },
                onBookmarks = { BookmarksSheet.show(this, db) { loadInActiveTab(it) } },
                onHistory = {
                    HistorySheet.show(this, db, { loadInActiveTab(it) }, { clearAllBrowsingData() })
                },
                onDownloads = {
                    DownloadsSheet.show(
                        this,
                        db,
                        onRetry = { entry ->
                            enqueueSystemDownload(
                                url = entry.url,
                                userAgent = prefs.customUserAgent,
                                disposition = "",
                                mimeType = entry.mimeType,
                                length = entry.sizeBytes,
                                referer = currentTab().url.takeIf { it.startsWith("http") }
                            )
                        },
                        onGrabMedia = { showPageMediaDownloader() }
                    )
                },
                onSiteSettings = { showSiteSettingsDialog() },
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
                onPrivacyShield = { showSiteSecurityDialog() },
                onSettings = {
                    SettingsSheet.show(
                        context = this,
                        prefs = prefs,
                        onSettingsChanged = {
                            setupToolbarPlacement()
                            applyAllWebViewSettings()
                            syncMcpServerState()
                            val cur = currentTab()
                            val existing = bloodSessions[cur.id]
                            if (existing != null && existing.spawnedAdBlockEnabled != prefs.adBlockEnabled) {
                                restartBloodSessionsForAdBlock(cur)
                            } else if (existing != null) {
                                lifecycleScope.launch {
                                    existing.setDark(prefs.forceDarkPages)
                                    existing.setScripts(prefs.javascriptEnabled)
                                    renderBloodFrame(cur, existing)
                                }
                            } else if (cur.engine == EngineMode.WEBVIEW && !cur.isNewTab) {
                                webViews[cur.id]?.reload()
                            }
                        },
                        onThemeChanged = { app.applyTheme(it) },
                        onClearAllData = { clearAllBrowsingData() },
                        onOpenExtensions = { openExtensionsSheet() }
                    )
                }
            )
        )
    }

    private fun showSiteSettingsDialog() {
        val tab = currentTab()
        val host = SiteLogos.extractHost(tab.url)
        if (host.isBlank()) {
            Toast.makeText(this, "Open a website first to configure site settings", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = arrayOf("JavaScript", "Ad & tracker blocking", "Camera", "Location")
        val keys = arrayOf("js", "adblock", "camera", "location")
        val defaults = booleanArrayOf(prefs.javascriptEnabled, prefs.adBlockEnabled, true, true)
        val checked = BooleanArray(keys.size) { i -> prefs.getSiteSetting(host, keys[i], defaults[i]) }
        AlertDialog.Builder(this)
            .setTitle("Site settings · $host")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Save") { _, _ ->
                keys.indices.forEach { i -> prefs.setSiteSetting(host, keys[i], checked[i]) }
                applyAllWebViewSettings()
                bloodSessions[tab.id]?.let { s ->
                    lifecycleScope.launch { s.setScripts(checked[0]) }
                }
                Toast.makeText(this, "Updated settings for $host", Toast.LENGTH_SHORT).show()
                reloadActiveTab()
            }
            .setNeutralButton("Reset") { _, _ ->
                prefs.clearSiteSettings(host)
                applyAllWebViewSettings()
                reloadActiveTab()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPlusQuickMenu() {
        val dlg = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(this@MainActivity, 10), 0, BrowserUiKit.dp(this@MainActivity, 20))
        }
        root.addView(BrowserUiKit.header(this, "Upload & Quick Add", "Attach files, open local docs, or install extensions"))
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(this@MainActivity, 16), 0, BrowserUiKit.dp(this@MainActivity, 16), 0)
        }
        fun addRow(iconRes: Int, title: String, sub: String, onClick: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BrowserUiKit.cardDrawable(this@MainActivity)
                elevation = BrowserUiKit.dp(this@MainActivity, 2).toFloat()
                setPadding(BrowserUiKit.dp(this@MainActivity, 14), BrowserUiKit.dp(this@MainActivity, 12), BrowserUiKit.dp(this@MainActivity, 14), BrowserUiKit.dp(this@MainActivity, 12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = BrowserUiKit.dp(this@MainActivity, 8) }
                setOnClickListener { dlg.dismiss(); onClick() }
            }
            row.addView(ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(ContextCompat.getColor(this@MainActivity, R.color.blood_red))
                val sz = BrowserUiKit.dp(this@MainActivity, 24)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply { rightMargin = BrowserUiKit.dp(this@MainActivity, 14) }
            })
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(this).apply {
                text = title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            })
            col.addView(TextView(this).apply {
                text = sub
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            })
            row.addView(col)
            list.addView(row)
        }
        addRow(R.drawable.ic_pdf, "Open local HTML / text file", "Preview local .html, .txt, .json, or .md in a tab") {
            localFilePicker.launch(arrayOf("text/*", "application/json", "*/*"))
        }
        addRow(R.drawable.ic_extension, "Install extension (.zip / .json)", "Load a ZIP package, manifest.json, or .user.js with permission prompt") {
            extensionFilePicker.launch(arrayOf("application/zip", "application/json", "text/*", "application/javascript", "*/*"))
        }
        addRow(R.drawable.ic_guide, "Extensions & AI Build Guide", "Manage 4 built-in extensions or copy the AI agent guide") {
            openExtensionsSheet()
        }
        addRow(R.drawable.ic_inspect, "Inspect Element (DevTools)", "Pick elements, view computed CSS, console & network") {
            openBloodTools("Inspect")
        }
        root.addView(list)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }

    private fun refreshExtensionBlockCache() {
        cachedExtBlockedHosts = ExtensionEngine.extraBlockedHosts(extensionStore.list()).toHashSet()
    }

    private fun openExtensionsSheet() {
        ExtensionsSheet.show(
            context = this,
            store = extensionStore,
            onUploadExtensionFile = {
                extensionFilePicker.launch(arrayOf("application/zip", "application/json", "text/*", "application/javascript", "*/*"))
            },
            onExtensionsChanged = {
                refreshExtensionBlockCache()
                val tab = currentTab()
                if (!tab.isNewTab) reloadActiveTab()
            }
        )
    }

    private fun injectExtensionsIntoWebView(view: WebView, url: String) {
        val active = extensionStore.list().filter { ExtensionEngine.matchesUrl(it, url) }
        active.forEach { ext ->
            val script = ExtensionEngine.buildInjectionScript(ext)
            if (script.isNotBlank()) view.evaluateJavascript(script, null)
        }
    }

    private fun injectExtensionsIntoBlood(session: BloodEngineSession, url: String) {
        val active = extensionStore.list().filter { ExtensionEngine.matchesUrl(it, url) }
        if (active.isEmpty()) return
        val tab = tabs.firstOrNull { bloodSessions[it.id] === session } ?: currentTab()
        lifecycleScope.launch {
            var ranAny = false
            active.forEach { ext ->
                val script = ExtensionEngine.buildInjectionScript(ext)
                if (script.isNotBlank()) {
                    session.eval(script)
                    ranAny = true
                }
            }
            if (ranAny && tab.id == activeTabId) {
                renderBloodFrame(tab, session)
            }
        }
    }

    private fun recordNetworkLog(tabId: String, line: String) {
        val list = tabNetworkLogs.getOrPut(tabId) { mutableListOf() }
        synchronized(list) {
            list.add(line)
            if (list.size > 150) list.removeAt(0)
        }
    }

    private fun recordConsoleLog(tabId: String, line: String) {
        val list = tabConsoleLogs.getOrPut(tabId) { mutableListOf() }
        synchronized(list) {
            list.add(line)
            if (list.size > 150) list.removeAt(0)
        }
    }

    private fun startInspectPicker() {
        val tab = currentTab()
        if (tab.engine == EngineMode.BLOOD) {
            inspectPickerActive = true
            Toast.makeText(this, "Tap any element on the page to inspect it", Toast.LENGTH_LONG).show()
        } else {
            val wv = webViews[tab.id] ?: return
            val js = """
                (function(){
                  if(window.__crimsonInspectOn) return 'already active';
                  window.__crimsonInspectOn = true;
                  var box = document.createElement('div');
                  box.id='__crimson_inspect_box';
                  box.style.cssText='position:fixed;pointer-events:none;border:2px solid #ff4d6a;background:rgba(255,77,106,0.16);z-index:2147483647;display:none;transition:all 80ms;';
                  document.documentElement.appendChild(box);
                  function handler(e){
                    e.preventDefault(); e.stopPropagation();
                    var el = e.target;
                    var r = el.getBoundingClientRect();
                    box.style.display='block';
                    box.style.left=r.left+'px'; box.style.top=r.top+'px';
                    box.style.width=r.width+'px'; box.style.height=r.height+'px';
                    var cs = getComputedStyle(el);
                    var info = '<' + el.tagName.toLowerCase() + (el.id?'#'+el.id:'') + (el.className && typeof el.className==='string'?'.'+el.className.trim().split(/\s+/).slice(0,3).join('.'):'') + '>\n' +
                      'Box: ' + Math.round(r.width) + 'x' + Math.round(r.height) + ' @ (' + Math.round(r.x) + ',' + Math.round(r.y) + ')\n' +
                      'Display: ' + cs.display + ' | Position: ' + cs.position + '\n' +
                      'Color: ' + cs.color + ' | BG: ' + cs.backgroundColor + '\n' +
                      'Font: ' + cs.fontSize + ' ' + cs.fontFamily.split(',')[0] + '\n' +
                      'Padding: ' + cs.padding + ' | Margin: ' + cs.margin;
                    console.log('INSPECT:\n' + info);
                    alert(info);
                    document.removeEventListener('click', handler, true);
                    window.__crimsonInspectOn = false;
                    setTimeout(function(){ box.remove(); }, 1800);
                  }
                  document.addEventListener('click', handler, true);
                  return 'Inspect picker active — tap any element';
                })();
            """.trimIndent()
            wv.evaluateJavascript(js) {
                Toast.makeText(this, "Tap any element on the page to inspect it", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showInspectResultDialog(rawJson: String) {
        val text = try {
            val o = org.json.JSONObject(rawJson)
            if (!o.optBoolean("found", false)) "No element found at tapped position."
            else buildString {
                append("<${o.optString("tag")}")
                if (o.optString("id").isNotBlank()) append("#${o.optString("id")}")
                if (o.optString("class").isNotBlank()) append(".${o.optString("class").replace(" ", ".")}")
                append(">\n\n")
                val r = o.optJSONObject("rect")
                if (r != null) {
                    append("Box: ${r.optDouble("w").toInt()}×${r.optDouble("h").toInt()} @ (${r.optDouble("x").toInt()}, ${r.optDouble("y").toInt()})\n")
                }
                append("Editable: ${o.optBoolean("editable")}\n")
                val attrs = o.optJSONArray("attrs")
                if (attrs != null && attrs.length() > 0) {
                    append("\nAttributes:\n")
                    for (i in 0 until attrs.length()) {
                        val a = attrs.optJSONObject(i) ?: continue
                        append("  ${a.optString("name")}=\"${a.optString("value")}\"\n")
                    }
                }
                if (o.optString("text").isNotBlank()) {
                    append("\nText:\n${o.optString("text")}")
                }
            }
        } catch (_: Exception) {
            rawJson
        }
        val tv = TextView(this).apply {
            this.text = text
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(BrowserUiKit.dp(this@MainActivity, 18), BrowserUiKit.dp(this@MainActivity, 12), BrowserUiKit.dp(this@MainActivity, 18), BrowserUiKit.dp(this@MainActivity, 12))
        }
        AlertDialog.Builder(this)
            .setTitle("Inspect Element")
            .setView(android.widget.ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Copy") { _, _ -> ShareUtil.copyToClipboard(this, "inspect", text) }
            .setNegativeButton("Close", null)
            .show()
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

    private fun openBloodTools(initialTab: String = "Inspect") {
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
            initialTab = initialTab,
            onStartInspectPicker = { startInspectPicker() },
            onInspectSummary = {
                if (session != null) {
                    val info = session.inspectAt(180f, 180f).data
                    buildString {
                        append("Engine: Blood Native (arm64)\n")
                        append("Last load: ${session.lastLoadMs} ms · Render: ${session.lastRenderMs} ms\n")
                        append("Tip: Tap \"Pick Element on Page\" to inspect any exact element.\n\n")
                        append(info)
                    }
                } else {
                    evalWebViewJs(
                        tab,
                        "(function(){var el=document.activeElement||document.body;var r=el.getBoundingClientRect();var cs=getComputedStyle(el);return 'Active: <'+el.tagName.toLowerCase()+'>\\nNodes: '+document.querySelectorAll('*').length+'\\nSize: '+Math.round(r.width)+'x'+Math.round(r.height)+'\\nFont: '+cs.fontSize+' '+cs.fontFamily.split(',')[0]+'\\nColor: '+cs.color+' | BG: '+cs.backgroundColor;})()"
                    ).trim('"').replace("\\n", "\n")
                }
            },
            onConsoleLogs = {
                tabConsoleLogs[tab.id]?.joinToString("\n").orEmpty()
            },
            onNetworkLogs = {
                val logs = tabNetworkLogs[tab.id]?.joinToString("\n").orEmpty()
                if (session != null) {
                    "Blood Timing: load ${session.lastLoadMs} ms · render ${session.lastRenderMs} ms\n\n$logs"
                } else logs
            },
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
        if (!tab.isPrivate) {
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
        }
        Toast.makeText(this, "Saved screenshot: ${f.name}", Toast.LENGTH_SHORT).show()
        ShareUtil.shareFile(this, f, "image/png")
    }

    private fun saveDataUrlDownload(dataUrl: String, suggestedName: String, mimeHint: String, isPrivate: Boolean) {
        val decoded = com.contextdev.bloodbrowser.data.DownloadHelper.decodeDataUrl(dataUrl)
        if (decoded == null) {
            Toast.makeText(this, "Could not decode data download", Toast.LENGTH_SHORT).show()
            return
        }
        val (mime, bytes) = decoded
        val finalMime = if (mimeHint.isNotBlank() && mimeHint != "application/octet-stream") mimeHint else mime
        val name = com.contextdev.bloodbrowser.data.DownloadHelper.resolveFileName(
            url = "https://local/$suggestedName",
            disposition = "attachment; filename=\"$suggestedName\"",
            mimeType = finalMime
        )
        lifecycleScope.launch(Dispatchers.IO) {
            val saved = com.contextdev.bloodbrowser.data.DownloadHelper.saveBytesToDownloads(
                this@MainActivity, bytes, name, finalMime
            )
            runOnUiThread {
                if (saved != null) {
                    if (!isPrivate) {
                        db.addDownload(
                            DownloadEntry(
                                fileName = name,
                                url = "",
                                filePath = saved.absolutePath,
                                mimeType = finalMime,
                                sizeBytes = bytes.size.toLong(),
                                status = "Completed"
                            )
                        )
                    }
                    Toast.makeText(
                        this@MainActivity,
                        if (isPrivate) "Saved privately" else "Saved $name",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(this@MainActivity, "Failed to save $name", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun enqueueSystemDownload(
        url: String,
        userAgent: String,
        disposition: String,
        mimeType: String,
        length: Long,
        referer: String? = null
    ) {
        val tab = currentTab()
        val isPrivate = tab.isPrivate
        val trimmed = url.trim()
        if (trimmed.isBlank()) return

        val finalMime = com.contextdev.bloodbrowser.data.DownloadHelper.guessMimeType(trimmed, mimeType)
        val name = com.contextdev.bloodbrowser.data.DownloadHelper.resolveFileName(trimmed, disposition, finalMime)

        // 1. Handle data: URIs directly
        if (trimmed.startsWith("data:", ignoreCase = true)) {
            saveDataUrlDownload(trimmed, name, finalMime, isPrivate)
            return
        }

        // 2. Handle blob: URIs via WebView JS bridge
        if (trimmed.startsWith("blob:", ignoreCase = true)) {
            val wv = webViews[tab.id]
            if (wv != null) {
                wv.evaluateJavascript(
                    com.contextdev.bloodbrowser.data.DownloadHelper.buildBlobDownloadJs(trimmed, name, finalMime),
                    null
                )
                Toast.makeText(this, "Preparing blob download…", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Blob download requires WebView tab", Toast.LENGTH_LONG).show()
            }
            return
        }

        val ua = userAgent.ifBlank { prefs.customUserAgent.ifBlank { "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36" } }
        val ref = referer?.takeIf { it.startsWith("http") }
        val cookie = try {
            android.webkit.CookieManager.getInstance().getCookie(trimmed)
        } catch (_: Throwable) {
            null
        }
        val expectedPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath + "/$name"
        val rowId = if (!isPrivate) {
            db.addDownload(
                DownloadEntry(
                    fileName = name,
                    url = trimmed,
                    filePath = expectedPath,
                    mimeType = finalMime,
                    sizeBytes = length.coerceAtLeast(0),
                    status = "Downloading 0%"
                )
            )
        } else -1L

        val canHideNotification = androidx.core.content.ContextCompat.checkSelfPermission(
            this, "android.permission.DOWNLOAD_WITHOUT_NOTIFICATION"
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        try {
            val req = DownloadManager.Request(Uri.parse(trimmed)).apply {
                setMimeType(finalMime)
                addRequestHeader("User-Agent", ua)
                if (!ref.isNullOrBlank()) addRequestHeader("Referer", ref)
                if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
                setTitle(if (isPrivate) "Private download" else name)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                setNotificationVisibility(
                    if (isPrivate && canHideNotification) DownloadManager.Request.VISIBILITY_HIDDEN
                    else DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            }
            val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            val dmId = dm.enqueue(req)
            Toast.makeText(
                this,
                if (isPrivate) "Downloading privately" else "Downloading $name",
                Toast.LENGTH_SHORT
            ).show()
            if (rowId > 0L) trackDownloadManagerProgress(dm, dmId, rowId, name)
        } catch (_: Exception) {
            // Fallback to direct HTTP streaming (MediaStore.Downloads on Android 10+)
            startStreamingDownloadFallback(trimmed, name, finalMime, ua, ref, cookie, isPrivate, rowId)
        }
    }

    private fun trackDownloadManagerProgress(dm: DownloadManager, dmId: Long, rowId: Long, name: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            var attempts = 0
            while (attempts < 180) {
                kotlinx.coroutines.delay(1000)
                attempts++
                try {
                    val q = DownloadManager.Query().setFilterById(dmId)
                    dm.query(q)?.use { c ->
                        if (!c.moveToFirst()) return@launch
                        val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val soFar = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val pct = if (total > 0) ((soFar * 100L) / total).toInt().coerceIn(0, 100) else 0
                        when (status) {
                            DownloadManager.STATUS_SUCCESSFUL -> {
                                val size = if (total > 0) total else soFar
                                db.updateDownloadStatus(rowId, "Completed", sizeBytes = size)
                                runOnUiThread {
                                    Toast.makeText(this@MainActivity, "Downloaded $name", Toast.LENGTH_SHORT).show()
                                }
                                return@launch
                            }
                            DownloadManager.STATUS_FAILED -> {
                                db.updateDownloadStatus(rowId, "Failed")
                                return@launch
                            }
                            DownloadManager.STATUS_PAUSED -> {
                                db.updateDownloadStatus(rowId, "Paused $pct%", sizeBytes = if (total > 0) total else null)
                            }
                            else -> {
                                db.updateDownloadStatus(rowId, "Downloading $pct%", sizeBytes = if (total > 0) total else null)
                            }
                        }
                    }
                } catch (_: Throwable) {
                    return@launch
                }
            }
        }
    }

    private fun startStreamingDownloadFallback(
        url: String,
        name: String,
        mime: String,
        ua: String,
        ref: String?,
        cookie: String?,
        isPrivate: Boolean,
        rowId: Long
    ) {
        Toast.makeText(
            this,
            if (isPrivate) "Downloading privately (direct)…" else "Downloading $name (direct)…",
            Toast.LENGTH_SHORT
        ).show()
        lifecycleScope.launch(Dispatchers.IO) {
            val res = com.contextdev.bloodbrowser.data.DownloadHelper.streamToDownloads(
                context = this@MainActivity,
                url = url,
                fileName = name,
                mimeType = mime,
                userAgent = ua,
                referer = ref,
                cookie = cookie
            ) { pct, _, total ->
                if (rowId > 0L) db.updateDownloadStatus(rowId, "Downloading $pct%", sizeBytes = total)
            }
            runOnUiThread {
                res.onSuccess { file ->
                    if (rowId > 0L) db.updateDownloadStatus(rowId, "Completed", sizeBytes = file.length(), filePath = file.absolutePath)
                    Toast.makeText(this@MainActivity, if (isPrivate) "Saved privately" else "Downloaded $name", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    if (rowId > 0L) db.updateDownloadStatus(rowId, "Failed: ${err.message?.take(40) ?: "error"}")
                    Toast.makeText(this@MainActivity, "Download failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showPageMediaDownloader() {
        val tab = currentTab()
        if (tab.isNewTab) {
            Toast.makeText(this, "Open a page with videos or media first", Toast.LENGTH_SHORT).show()
            return
        }
        val showResults: (String) -> Unit = { rawJson ->
            val items = mutableListOf<Pair<String, String>>()
            try {
                val arr = org.json.JSONArray(rawJson)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("url", "").trim()
                    val k = o.optString("kind", "media")
                    if (u.startsWith("http") || u.startsWith("blob:") || u.startsWith("data:")) {
                        items.add(k to u)
                    }
                }
            } catch (_: Exception) {
            }
            if (items.isEmpty()) {
                Toast.makeText(
                    this,
                    "No direct video/audio file found on this page (DRM/encrypted streams cannot be saved directly).",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                val labels = items.map { (k, u) -> "[${k.uppercase()}] ${u.substringAfterLast('/').substringBefore('?').ifBlank { u }.take(56)}" }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("Download media (${items.size})")
                    .setItems(labels) { _, idx ->
                        val (_, mediaUrl) = items[idx]
                        enqueueSystemDownload(
                            url = mediaUrl,
                            userAgent = prefs.customUserAgent,
                            disposition = "",
                            mimeType = com.contextdev.bloodbrowser.data.DownloadHelper.guessMimeType(mediaUrl, null),
                            length = 0L,
                            referer = tab.url
                        )
                    }
                    .setNegativeButton("Close", null)
                    .show()
            }
        }

        if (tab.engine == EngineMode.WEBVIEW) {
            val wv = webViews[tab.id]
            if (wv == null) {
                Toast.makeText(this, "Page not loaded yet", Toast.LENGTH_SHORT).show()
                return
            }
            wv.evaluateJavascript(com.contextdev.bloodbrowser.data.DownloadHelper.EXTRACT_MEDIA_JS) { raw ->
                val unwrapped = try {
                    org.json.JSONTokener(raw ?: "[]").nextValue()?.toString() ?: "[]"
                } catch (_: Exception) {
                    "[]"
                }
                showResults(unwrapped)
            }
        } else {
            val session = bloodSessions[tab.id]
            if (session == null) {
                Toast.makeText(this, "Page not loaded yet", Toast.LENGTH_SHORT).show()
                return
            }
            lifecycleScope.launch {
                val res = session.eval(com.contextdev.bloodbrowser.data.DownloadHelper.EXTRACT_MEDIA_JS)
                val combined = org.json.JSONArray()
                val seen = HashSet<String>()
                runCatching {
                    val arr = org.json.JSONArray(res.data)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val u = o.optString("url")
                        if (u.isNotBlank() && seen.add(u)) combined.put(o)
                    }
                }
                val linksMeta = session.links()
                runCatching {
                    val linksArr = org.json.JSONArray(linksMeta.data)
                    for (i in 0 until linksArr.length()) {
                        val o = linksArr.optJSONObject(i) ?: continue
                        val u = o.optString("url", o.optString("href", ""))
                        if (com.contextdev.bloodbrowser.data.DownloadHelper.isDownloadableUrl(u) && seen.add(u)) {
                            combined.put(org.json.JSONObject().put("url", u).put("kind", "file"))
                        }
                    }
                }
                showResults(combined.toString())
            }
        }
    }

    private fun restartBloodSessionsForAdBlock(activeTab: BrowserTab) {
        val staleIds = bloodSessions.entries
            .filter { it.value.spawnedAdBlockEnabled != prefs.adBlockEnabled }
            .map { it.key }
        staleIds.forEach { id ->
            bloodSessions.remove(id)?.close()
        }
        if (staleIds.contains(activeTab.id) && activeTab.engine == EngineMode.BLOOD && !activeTab.isNewTab) {
            loadInActiveTab(activeTab.url, bypassSafety = true)
        } else if (activeTab.engine == EngineMode.WEBVIEW && !activeTab.isNewTab) {
            webViews[activeTab.id]?.reload()
        }
    }

    private fun showSiteSecurityDialog() {
        PrivacySheet.show(
            context = this,
            prefs = prefs,
            tab = currentTab(),
            onSettingsChanged = {
                applyAllWebViewSettings()
                val cur = currentTab()
                if (bloodSessions.values.any { it.spawnedAdBlockEnabled != prefs.adBlockEnabled }) {
                    restartBloodSessionsForAdBlock(cur)
                } else if (cur.engine == EngineMode.WEBVIEW && !cur.isNewTab) {
                    webViews[cur.id]?.reload()
                }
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
                tabErrors.clear()
                tabs.clear()
                closedTabs.clear()
                clearAllBrowsingData()
                createTab("", isPrivate = false, select = true)
                Toast.makeText(this, "Session burned. Fresh start.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBloodTextInputDialog(
        cssX: Float,
        cssY: Float,
        initialValue: String = "",
        placeholder: String = "",
        inputType: String = "text"
    ) {
        val tab = currentTab()
        val session = bloodSessions[tab.id] ?: run {
            Toast.makeText(this, "Open a page in Blood mode first", Toast.LENGTH_SHORT).show()
            return
        }
        val dlg = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.surface_bg))
            setPadding(
                BrowserUiKit.dp(this@MainActivity, 16),
                BrowserUiKit.dp(this@MainActivity, 12),
                BrowserUiKit.dp(this@MainActivity, 16),
                BrowserUiKit.dp(this@MainActivity, 16)
            )
        }
        root.addView(TextView(this).apply {
            text = if (inputType == "password") "Password field" else if (inputType == "search") "Search field" else "Type into page field"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setPadding(0, 0, 0, BrowserUiKit.dp(this@MainActivity, 8))
        })
        val input = EditText(this).apply {
            hint = placeholder.ifBlank { "Type text here…" }
            setText(initialValue)
            setSelection(text.length)
            background = BrowserUiKit.cardDrawable(this@MainActivity)
            setPadding(
                BrowserUiKit.dp(this@MainActivity, 14),
                BrowserUiKit.dp(this@MainActivity, 12),
                BrowserUiKit.dp(this@MainActivity, 14),
                BrowserUiKit.dp(this@MainActivity, 12)
            )
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            this.inputType = when (inputType.lowercase()) {
                "password" -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                "email" -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                "number" -> android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                "url" -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
                else -> android.text.InputType.TYPE_CLASS_TEXT
            }
        }
        fun submitText(pressEnter: Boolean) {
            val txt = input.text.toString()
            dlg.dismiss()
            setLoading(tab, true, 40)
            navJob?.cancel()
            navJob = lifecycleScope.launch {
                val frame = session.typeRender(
                    text = txt,
                    cssX = cssX,
                    cssY = cssY,
                    clear = initialValue.isNotBlank(),
                    submit = pressEnter
                )
                applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = false)
            }
        }
        input.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                submitText(pressEnter = true)
                true
            } else false
        }
        root.addView(input)
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, BrowserUiKit.dp(this@MainActivity, 12), 0, 0)
        }
        btnRow.addView(BrowserUiKit.actionChip(this, "Paste") {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (clip.isNotEmpty()) {
                input.setText(clip)
                input.setSelection(clip.length)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                BrowserUiKit.dp(this@MainActivity, 42)
            ).apply { rightMargin = BrowserUiKit.dp(this@MainActivity, 8) }
        })
        btnRow.addView(BrowserUiKit.actionChip(this, "Type") { submitText(pressEnter = false) }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                BrowserUiKit.dp(this@MainActivity, 42)
            ).apply { rightMargin = BrowserUiKit.dp(this@MainActivity, 8) }
        })
        btnRow.addView(com.google.android.material.button.MaterialButton(this).apply {
            text = "Go ↵"
            isAllCaps = false
            cornerRadius = BrowserUiKit.dp(this@MainActivity, 12)
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.blood_red))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                BrowserUiKit.dp(this@MainActivity, 42)
            )
            setOnClickListener { submitText(pressEnter = true) }
        })
        root.addView(btnRow)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dlg.show()
        input.postDelayed({
            input.requestFocus()
            showKeyboard(input)
        }, 80)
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

    private fun setupMcpBanner() {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#7F1D1D"))
            setPadding(
                BrowserUiKit.dp(this@MainActivity, 14),
                BrowserUiKit.dp(this@MainActivity, 7),
                BrowserUiKit.dp(this@MainActivity, 10),
                BrowserUiKit.dp(this@MainActivity, 7)
            )
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val dot = View(this).apply {
            background = BrowserUiKit.pillDrawable(Color.parseColor("#4ADE80"))
            val sz = BrowserUiKit.dp(this@MainActivity, 8)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                rightMargin = BrowserUiKit.dp(this@MainActivity, 8)
            }
        }
        val label = TextView(this).apply {
            text = "Agent connected · 127.0.0.1:${prefs.mcpPort}/mcp"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val stopBtn = TextView(this).apply {
            text = "STOP"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = BrowserUiKit.pillDrawable(Color.parseColor("#DC2626"))
            setPadding(
                BrowserUiKit.dp(this@MainActivity, 12),
                BrowserUiKit.dp(this@MainActivity, 5),
                BrowserUiKit.dp(this@MainActivity, 12),
                BrowserUiKit.dp(this@MainActivity, 5)
            )
            setOnClickListener {
                prefs.mcpEnabled = false
                mcpServer?.stop()
                mcpServer = null
                bar.visibility = View.GONE
                Toast.makeText(this@MainActivity, "MCP agent server stopped", Toast.LENGTH_SHORT).show()
            }
        }
        bar.addView(dot)
        bar.addView(label)
        bar.addView(stopBtn)
        mcpBannerView = bar
        mcpBannerText = label
        binding.rootContainer.addView(bar, 0)
    }

    private fun syncMcpServerState() {
        val shouldRun = prefs.mcpEnabled
        val existing = mcpServer
        if (!shouldRun) {
            existing?.stop()
            mcpServer = null
            mcpBannerView?.visibility = View.GONE
            return
        }
        val desiredPort = prefs.mcpPort
        if (existing != null && existing.isRunning() && existing.boundPort == desiredPort) {
            updateMcpBanner(true, existing.sessionCount())
            return
        }
        existing?.stop()
        prefs.ensureMcpToken()
        val srv = McpHttpServer(
            host = "127.0.0.1",
            port = desiredPort,
            tokenProvider = { prefs.ensureMcpToken() },
            bridge = buildMcpBridge(),
            onStateChanged = { running, sessions ->
                runOnUiThread { updateMcpBanner(running, sessions) }
            }
        )
        if (srv.start()) {
            mcpServer = srv
            updateMcpBanner(true, 0)
        } else {
            mcpServer = null
            prefs.mcpEnabled = false
            updateMcpBanner(false, 0)
            Toast.makeText(this, "Could not start MCP server on 127.0.0.1:$desiredPort", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateMcpBanner(running: Boolean, sessions: Int) {
        val bar = mcpBannerView ?: return
        bar.visibility = if (running) View.VISIBLE else View.GONE
        if (running) {
            val port = mcpServer?.boundPort ?: prefs.mcpPort
            mcpBannerText?.text = if (sessions > 0) {
                "Agent connected · 127.0.0.1:$port/mcp ($sessions session${if (sessions == 1) "" else "s"})"
            } else {
                "MCP listening · 127.0.0.1:$port/mcp"
            }
        }
    }

    private fun <T> onUiBlocking(block: () -> T): T {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return block()
        val latch = CountDownLatch(1)
        var result: T? = null
        var err: Throwable? = null
        runOnUiThread {
            try {
                result = block()
            } catch (t: Throwable) {
                err = t
            } finally {
                latch.countDown()
            }
        }
        latch.await()
        err?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun buildMcpBridge(): McpBrowserBridge = object : McpBrowserBridge {
        private fun toInfo(t: BrowserTab): McpTabInfo = McpTabInfo(
            id = t.id,
            title = t.title,
            url = t.url,
            active = t.id == activeTabId,
            isPrivate = t.isPrivate,
            isBlood = t.engine == EngineMode.BLOOD
        )

        private fun requireVisibleBloodSession(): Pair<BrowserTab, BloodEngineSession>? {
            return onUiBlocking {
                val tab = currentTab()
                if (tab.isPrivate) return@onUiBlocking null
                if (tab.engine != EngineMode.BLOOD) {
                    tab.engine = EngineMode.BLOOD
                    renderActiveTabUi()
                }
                tab to getOrCreateBloodSession(tab)
            }
        }

        private fun recreateBloodSession(tab: BrowserTab): BloodEngineSession {
            return onUiBlocking {
                bloodSessions.remove(tab.id)?.close()
                getOrCreateBloodSession(tab)
            }
        }

        override fun listTabs(): List<McpTabInfo> = onUiBlocking {
            tabs.filter { !it.isPrivate }.map { toInfo(it) }
        }

        override fun activeTab(): McpTabInfo? = onUiBlocking {
            tabs.firstOrNull { it.id == activeTabId }?.let { toInfo(it) }
        }

        override fun openTab(url: String?): McpTabInfo = onUiBlocking {
            val tab = createTab(
                url = url?.trim().orEmpty(),
                isPrivate = false,
                select = true,
                engine = EngineMode.BLOOD
            )
            toInfo(tab)
        }

        override fun switchTab(tabId: String): McpTabInfo? = onUiBlocking {
            val tab = tabs.firstOrNull { it.id == tabId && !it.isPrivate } ?: return@onUiBlocking null
            activeTabId = tab.id
            renderActiveTabUi()
            persistTabs()
            toInfo(tab)
        }

        override fun closeTab(tabId: String): Boolean = onUiBlocking {
            val tab = tabs.firstOrNull { it.id == tabId && !it.isPrivate } ?: return@onUiBlocking false
            closeTab(tab)
            true
        }

        override fun gotoUrl(url: String): McpToolResponse {
            if (!NativeBlood.loaded) {
                return McpToolResponse(
                    "Blood native engine unavailable: ${NativeBlood.loadError ?: "arm64-v8a required"}",
                    isError = true
                )
            }
            var (tab, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            onUiBlocking {
                navJob?.cancel()
                scrollRenderJob?.cancel()
                tab.url = url
                tab.currentPageHost = AdBlocker.extractHost(url).orEmpty()
                setLoading(tab, true, 30)
            }
            var res = runBlocking(Dispatchers.IO) { session.gotoRender(url, "load") }
            if (!res.meta.ok && (res.meta.errorKind == "crashed" || res.meta.errorKind == "unavailable")) {
                session = recreateBloodSession(tab)
                res = runBlocking(Dispatchers.IO) { session.gotoRender(url, "load") }
            } else if (!res.meta.ok && res.meta.errorKind == "timeout") {
                res = runBlocking(Dispatchers.IO) { session.gotoRender(url, "domready") }
            }
            onUiBlocking { applyBloodRenderResult(tab, session, res, url, recordHistory = true) }
            return when {
                res.meta.ok && res.meta.status in 400..599 -> {
                    McpToolResponse(
                        "HTTP ${res.meta.status} loading ${res.meta.url.ifBlank { url }}",
                        isError = true
                    )
                }
                res.meta.ok -> {
                    McpToolResponse("Loaded ${res.meta.title.ifBlank { res.meta.url }} (${res.meta.url})")
                }
                else -> {
                    val stderrTail = session.getLastStderr().takeLast(240).trim()
                    val details = buildString {
                        append("Navigation failed for $url")
                        if (res.meta.errorKind.isNotBlank()) append(" [${res.meta.errorKind}]")
                        if (res.meta.status > 0) append(" HTTP ${res.meta.status}")
                        append(": ")
                        append(res.meta.error.ifBlank { "unknown error" })
                        if (stderrTail.isNotBlank()) append(" | stderr: $stderrTail")
                    }
                    McpToolResponse(details, isError = true)
                }
            }
        }

        override fun back(): McpToolResponse {
            val (tab, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            val res = runBlocking(Dispatchers.IO) { session.backRender() }
            onUiBlocking { applyBloodRenderResult(tab, session, res, res.meta.url, recordHistory = false) }
            return if (res.meta.ok) McpToolResponse("Back to ${res.meta.url}")
            else McpToolResponse(res.meta.error.ifBlank { "Back navigation failed" }, isError = true)
        }

        override fun forward(): McpToolResponse {
            val (tab, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            val res = runBlocking(Dispatchers.IO) { session.forwardRender() }
            onUiBlocking { applyBloodRenderResult(tab, session, res, res.meta.url, recordHistory = false) }
            return if (res.meta.ok) McpToolResponse("Forward to ${res.meta.url}")
            else McpToolResponse(res.meta.error.ifBlank { "Forward navigation failed" }, isError = true)
        }

        override fun markdown(mainOnly: Boolean, offset: Int, limit: Int): McpToolResponse {
            val (_, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            val meta = runBlocking(Dispatchers.IO) { session.markdown(mainOnly) }
            if (!meta.ok) return McpToolResponse(meta.error.ifBlank { "Markdown failed" }, isError = true)
            val full = meta.data
            val start = offset.coerceIn(0, full.length)
            val end = (start + limit).coerceAtMost(full.length)
            val slice = full.substring(start, end)
            val tail = if (end < full.length) "\n\n[nextOffset=$end total=${full.length}]" else ""
            return McpToolResponse(slice + tail)
        }

        override fun links(offset: Int, limit: Int): McpToolResponse {
            val (_, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            val meta = runBlocking(Dispatchers.IO) { session.links() }
            if (!meta.ok) return McpToolResponse(meta.error.ifBlank { "Links failed" }, isError = true)
            val full = meta.data
            val start = offset.coerceIn(0, full.length)
            val end = (start + limit).coerceAtMost(full.length)
            return McpToolResponse(full.substring(start, end))
        }

        override fun inspectAt(x: Float, y: Float): String {
            val (_, session) = requireVisibleBloodSession() ?: return "{\"found\":false}"
            val (sx, sy) = onUiBlocking { binding.bloodViewport.currentScroll() }
            return runBlocking(Dispatchers.IO) {
                session.scrollTo(sx, sy)
                session.inspectAt(x, y).data
            }
        }

        override fun click(x: Float, y: Float): McpToolResponse {
            val (tab, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            val (sx, sy) = onUiBlocking { binding.bloodViewport.currentScroll() }
            val res = runBlocking(Dispatchers.IO) {
                session.scrollTo(sx, sy)
                session.tapRender(x, y)
            }
            onUiBlocking { applyBloodRenderResult(tab, session, res, tab.url, recordHistory = false) }
            if (!res.meta.ok) {
                return McpToolResponse(res.meta.error.ifBlank { "Click failed" }, isError = true)
            }
            val focus = if (res.meta.focusedEditable) " · focused <${res.meta.focusedTag}>" else ""
            return McpToolResponse("Clicked ($x, $y) · ${res.meta.url}$focus")
        }

        override fun fill(text: String, x: Float?, y: Float?, clear: Boolean, submit: Boolean): McpToolResponse {
            val (tab, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            val res = runBlocking(Dispatchers.IO) {
                session.typeRender(
                    text = text,
                    cssX = x ?: -1f,
                    cssY = y ?: -1f,
                    clear = clear,
                    submit = submit
                )
            }
            onUiBlocking { applyBloodRenderResult(tab, session, res, tab.url, recordHistory = submit) }
            return if (res.meta.ok) {
                McpToolResponse("Typed ${text.length} chars · ${res.meta.title.ifBlank { res.meta.url }} (${res.meta.url})")
            } else {
                McpToolResponse(res.meta.error.ifBlank { "Typing failed" }, isError = true)
            }
        }

        override fun press(key: String): McpToolResponse {
            val (tab, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            val res = runBlocking(Dispatchers.IO) { session.pressRender(key) }
            onUiBlocking { applyBloodRenderResult(tab, session, res, tab.url, recordHistory = key.equals("Enter", true)) }
            return if (res.meta.ok) {
                McpToolResponse("Pressed $key · ${res.meta.url}")
            } else {
                McpToolResponse(res.meta.error.ifBlank { "Key press failed" }, isError = true)
            }
        }

        override fun scroll(dx: Float, dy: Float): McpToolResponse {
            val (tab, session) = requireVisibleBloodSession()
                ?: return McpToolResponse("No non-private Blood tab available.", isError = true)
            val res = runBlocking(Dispatchers.IO) {
                val moved = session.scroll(dx, dy)
                session.render(moved.scrollX, moved.scrollY)
            }
            onUiBlocking { applyBloodRenderResult(tab, session, res, tab.url, recordHistory = false) }
            return if (res.meta.ok) {
                McpToolResponse("Scrolled to (${res.meta.scrollX.toInt()}, ${res.meta.scrollY.toInt()})")
            } else {
                McpToolResponse(res.meta.error.ifBlank { "Scroll failed" }, isError = true)
            }
        }

        override fun screenshot(): McpToolResponse {
            val bmp = onUiBlocking { binding.bloodViewport.getSnapshot() }
                ?: return McpToolResponse("No rendered Blood frame available yet.", isError = true)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            val b64 = android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
            return McpToolResponse("Blood viewport ${bmp.width}x${bmp.height}", pngBase64 = b64)
        }

        override fun focusedInfo(): Pair<String, String> {
            val session = onUiBlocking {
                val tab = currentTab()
                if (tab.isPrivate) null else bloodSessions[tab.id]
            } ?: return "" to ""
            if (!session.isAlive()) return "" to ""
            val meta = runBlocking(Dispatchers.IO) { session.metadata() }
            return meta.focusedTag to meta.focusedType
        }

        override fun confirmAction(request: ConfirmationRequest): Boolean {
            if (isFinishing || isDestroyed) return false
            val latch = CountDownLatch(1)
            val allowed = java.util.concurrent.atomic.AtomicBoolean(false)
            var shownDialog: AlertDialog? = null
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    latch.countDown()
                    return@runOnUiThread
                }
                try {
                    shownDialog = AlertDialog.Builder(this@MainActivity)
                        .setTitle("Confirm AI Agent Action")
                        .setMessage("${request.action}\n\n${request.reason}\n${request.detail}")
                        .setCancelable(false)
                        .setPositiveButton("Allow") { _, _ ->
                            allowed.set(true)
                            latch.countDown()
                        }
                        .setNegativeButton("Deny") { _, _ ->
                            allowed.set(false)
                            latch.countDown()
                        }
                        .show()
                } catch (_: Throwable) {
                    latch.countDown()
                }
            }
            val answered = try {
                latch.await(55, java.util.concurrent.TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                false
            }
            if (!answered) {
                runOnUiThread {
                    try { shownDialog?.dismiss() } catch (_: Throwable) {}
                }
                return false
            }
            return allowed.get()
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            if (event.isCtrlPressed) {
                when (event.keyCode) {
                    android.view.KeyEvent.KEYCODE_T -> { createTab("", false, true); return true }
                    android.view.KeyEvent.KEYCODE_N -> {
                        createTab("", isPrivate = event.isShiftPressed, select = true)
                        return true
                    }
                    android.view.KeyEvent.KEYCODE_W -> { closeTab(currentTab()); return true }
                    android.view.KeyEvent.KEYCODE_L -> {
                        binding.omniboxInput.requestFocus()
                        binding.omniboxInput.selectAll()
                        showKeyboard(binding.omniboxInput)
                        return true
                    }
                    android.view.KeyEvent.KEYCODE_R -> { reloadActiveTab(); return true }
                    android.view.KeyEvent.KEYCODE_F -> {
                        binding.findBar.visibility = View.VISIBLE
                        binding.findInput.requestFocus()
                        showKeyboard(binding.findInput)
                        return true
                    }
                }
            } else if (event.isAltPressed) {
                when (event.keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { goBackActiveTab(); return true }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { goForwardActiveTab(); return true }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.mcpEnabled && mcpServer?.isRunning() != true) {
            syncMcpServerState()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            mcpServer?.stop()
            mcpServer = null
        }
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

        class VH(val view: LinearLayout, val icon: ImageView, val title: TextView, val sub: TextView) :
            RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    BrowserUiKit.dp(ctx, 14),
                    BrowserUiKit.dp(ctx, 10),
                    BrowserUiKit.dp(ctx, 14),
                    BrowserUiKit.dp(ctx, 10)
                )
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val icon = ImageView(ctx).apply {
                val sz = BrowserUiKit.dp(ctx, 34)
                val p = BrowserUiKit.dp(ctx, 7)
                setPadding(p, p, p, p)
                background = ContextCompat.getDrawable(ctx, R.drawable.bg_logo_tile)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                    rightMargin = BrowserUiKit.dp(ctx, 12)
                }
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val t = TextView(ctx).apply {
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
            }
            val s = TextView(ctx).apply {
                textSize = 11f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            }
            col.addView(t)
            col.addView(s)
            row.addView(icon)
            row.addView(col)
            return VH(row, icon, t, s)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            val ctx = holder.view.context
            if (item.isSearch) {
                holder.icon.setImageResource(R.drawable.ic_search)
                holder.icon.setColorFilter(ContextCompat.getColor(ctx, R.color.blood_red))
            } else {
                val logo = SiteLogos.forUrl(item.url)
                holder.icon.setImageResource(logo)
                if (SiteLogos.isColoredBrandLogo(item.url)) {
                    holder.icon.clearColorFilter()
                } else {
                    holder.icon.setColorFilter(ContextCompat.getColor(ctx, R.color.text_secondary))
                }
            }
            holder.title.text = item.title
            holder.sub.text = if (item.isSearch) "Search with default engine" else SiteLogos.extractHost(item.url)
            holder.view.setOnClickListener { onClick(item) }
        }
    }
}
