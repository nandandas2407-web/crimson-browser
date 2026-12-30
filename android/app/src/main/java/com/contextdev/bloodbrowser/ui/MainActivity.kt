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
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Custom Extension"
            val ext = ExtensionEngine.parseImport(raw, name)
            if (ext != null) {
                extensionStore.install(ext)
                refreshExtensionBlockCache()
                Toast.makeText(this, "Installed extension: ${ext.name}", Toast.LENGTH_LONG).show()
                openExtensionsSheet()
            } else {
                Toast.makeText(this, "Invalid extension JSON or userscript", Toast.LENGTH_LONG).show()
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
        setupErrorPageContainer()
        setupOmnibox()
        setupBloodViewport()
        setupControls()
        setupBackHandler()
        refreshExtensionBlockCache()
        restoreOrCreateInitialTab()
        prewarmActiveBloodWorker()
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
                        val frame = session.tapRender(x, y)
                        applyBloodRenderResult(tab, session, frame, tab.url, recordHistory = false)
                        if (frame.meta.ok && frame.meta.focusedEditable) {
                            showBloodTextInputDialog(
                                cssX = x,
                                cssY = y,
                                initialValue = frame.meta.focusedValue,
                                placeholder = frame.meta.focusedPlaceholder,
                                inputType = frame.meta.focusedType
                            )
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
                        val pageHost = AdBlocker.extractHost(tab.url)
                        val extHosts = cachedExtBlockedHosts
                        val extBlocked = reqHost != null && extHosts.isNotEmpty() && (
                            extHosts.contains(reqHost) ||
                                extHosts.any { reqHost.endsWith(".$it") }
                        )
                        val blocked = extBlocked || AdBlocker.shouldBlockUrl(reqUrl, pageHost, prefs.adBlockEnabled, prefs.allowlistedHosts)
                        recordNetworkLog(tab.id, "${if (blocked) "[BLOCKED]" else "[REQ]"} ${request.method} ${reqUrl.take(120)}")
                        if (blocked) {
                            tab.blockedCount += 1
                            prefs.totalBlocked += 1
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
                        tab.blockedCount = 0
                        tabNetworkLogs[tab.id]?.clear()
                        tabConsoleLogs[tab.id]?.clear()
                        tabErrors.remove(tab.id)
                        if (tab.id == activeTabId) hideErrorPage()
                        setLoading(tab, true, 15)
                        if (tab.id == activeTabId) syncToolbar(tab)
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        tab.url = url
                        tab.title = view.title.orEmpty().ifBlank { url }
                        tab.canGoBack = view.canGoBack()
                        tab.canGoForward = view.canGoForward()
                        if (!tabErrors.containsKey(tab.id)) {
                            prefs.pagesLoaded += 1
                            if (!tab.isPrivate) db.addHistory(tab.title, url)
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
                onBloodTools = { openBloodTools("Markdown") },
                onInspectElement = { openBloodTools("Inspect") },
                onExtensions = { openExtensionsSheet() },
                onUploadFile = { filePickerLauncher.launch(arrayOf("*/*")) },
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
                onPrivacyShield = { showSiteSecurityDialog() },
                onTypeInPage = {
                    val (sx, sy) = binding.bloodViewport.currentScroll()
                    showBloodTextInputDialog(sx + 100f, sy + 120f)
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
                        onClearAllData = { clearAllBrowsingData() },
                        onOpenExtensions = { openExtensionsSheet() }
                    )
                }
            )
        )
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
        addRow(R.drawable.ic_upload, "Upload file", "Choose photos, PDFs, or any file from your device") {
            filePickerLauncher.launch(arrayOf("*/*"))
        }
        addRow(R.drawable.ic_pdf, "Open local HTML / text file", "Preview local .html, .txt, .json, or .md in a tab") {
            localFilePicker.launch(arrayOf("text/*", "application/json", "*/*"))
        }
        addRow(R.drawable.ic_extension, "Install extension file", "Load a Crimson .json manifest or .user.js script") {
            extensionFilePicker.launch(arrayOf("application/json", "text/*", "application/javascript", "*/*"))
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
                extensionFilePicker.launch(arrayOf("application/json", "text/*", "application/javascript", "*/*"))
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
        lifecycleScope.launch {
            active.forEach { ext ->
                val script = ExtensionEngine.buildInjectionScript(ext)
                if (script.isNotBlank()) session.eval(script)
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
