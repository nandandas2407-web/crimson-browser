package com.contextdev.bloodbrowser.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserPrefs
import com.contextdev.bloodbrowser.data.EngineMode
import com.contextdev.bloodbrowser.data.SearchEngine
import com.contextdev.bloodbrowser.data.ThemeMode
import com.contextdev.bloodbrowser.data.ToolbarPosition
import com.contextdev.bloodbrowser.engine.NativeBlood
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.materialswitch.MaterialSwitch

object SettingsSheet {
    fun show(
        context: Context,
        prefs: BrowserPrefs,
        onSettingsChanged: () -> Unit,
        onThemeChanged: (ThemeMode) -> Unit,
        onClearAllData: () -> Unit,
        onOpenExtensions: () -> Unit = {}
    ) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 20))
        }
        root.addView(BrowserUiKit.header(context, "Settings", "Crimson Browser · Elevated Material 3"))

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 540)
            )
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 16))
        }

        fun iconBadge(@DrawableRes iconRes: Int, accentHex: String): ImageView {
            val accent = Color.parseColor(accentHex)
            val softBg = Color.argb(40, Color.red(accent), Color.green(accent), Color.blue(accent))
            return ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(accent)
                background = GradientDrawable().apply {
                    setColor(softBg)
                    cornerRadius = BrowserUiKit.dp(context, 11).toFloat()
                    setStroke(BrowserUiKit.dp(context, 1), Color.argb(65, Color.red(accent), Color.green(accent), Color.blue(accent)))
                }
                val pad = BrowserUiKit.dp(context, 8)
                setPadding(pad, pad, pad, pad)
                val sz = BrowserUiKit.dp(context, 38)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                    rightMargin = BrowserUiKit.dp(context, 12)
                }
            }
        }

        fun section(title: String) {
            list.addView(TextView(context).apply {
                text = title.uppercase()
                textSize = 11f
                letterSpacing = 0.08f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.blood_red))
                setPadding(BrowserUiKit.dp(context, 6), BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 8))
            })
        }

        fun toggle(
            @DrawableRes iconRes: Int,
            accentHex: String,
            title: String,
            subtitle: String,
            checked: Boolean,
            onChange: (Boolean) -> Unit
        ) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BrowserUiKit.cardDrawable(context)
                elevation = BrowserUiKit.dp(context, 2).toFloat()
                setPadding(
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 11),
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 11)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = BrowserUiKit.dp(context, 8) }
            }
            row.addView(iconBadge(iconRes, accentHex))
            val labels = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = BrowserUiKit.dp(context, 8)
                }
            }
            labels.addView(TextView(context).apply {
                text = title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            })
            labels.addView(TextView(context).apply {
                text = subtitle
                textSize = 11f
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            })
            val sw = MaterialSwitch(context).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, isChecked ->
                    onChange(isChecked)
                    onSettingsChanged()
                }
            }
            row.addView(labels)
            row.addView(sw)
            list.addView(row)
        }

        fun picker(
            @DrawableRes iconRes: Int,
            accentHex: String,
            title: String,
            value: String,
            onClick: (TextView) -> Unit
        ) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BrowserUiKit.cardDrawable(context)
                elevation = BrowserUiKit.dp(context, 2).toFloat()
                setPadding(
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 12)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = BrowserUiKit.dp(context, 8) }
            }
            row.addView(iconBadge(iconRes, accentHex))
            row.addView(TextView(context).apply {
                text = title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val valView = TextView(context).apply {
                text = value
                textSize = 12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(ContextCompat.getColor(context, R.color.blood_red))
                setPadding(BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 4), 0)
            }
            row.addView(valView)
            row.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(ContextCompat.getColor(context, R.color.text_secondary))
                val sz = BrowserUiKit.dp(context, 18)
                layoutParams = LinearLayout.LayoutParams(sz, sz)
            })
            row.setOnClickListener { onClick(valView) }
            list.addView(row)
        }

        section("General")
        picker(R.drawable.ic_search, "#3B82F6", "Search engine", prefs.searchEngine.label) { v ->
            val items = SearchEngine.entries.map { it.label }.toTypedArray()
            AlertDialog.Builder(context).setTitle("Search engine").setItems(items) { _, i ->
                prefs.searchEngine = SearchEngine.entries[i]
                v.text = prefs.searchEngine.label
                onSettingsChanged()
            }.show()
        }
        picker(R.drawable.ic_engine_chip, "#FF4D6A", "Default engine", prefs.defaultEngine.label) { v ->
            val items = EngineMode.entries.map {
                "${it.label} (${if (it == EngineMode.BLOOD) "Native Blood engine" else "System WebView"})"
            }.toTypedArray()
            AlertDialog.Builder(context).setTitle("Default engine").setItems(items) { _, i ->
                prefs.defaultEngine = EngineMode.entries[i]
                v.text = prefs.defaultEngine.label
                onSettingsChanged()
            }.show()
        }
        picker(R.drawable.ic_extension, "#8B5CF6", "Extensions", "Manage & Guide") {
            dlg.dismiss()
            onOpenExtensions()
        }
        picker(R.drawable.ic_toolbar_pos, "#06B6D4", "Address bar position", prefs.toolbarPosition.label) { v ->
            val items = ToolbarPosition.entries.map { it.label }.toTypedArray()
            AlertDialog.Builder(context).setTitle("Address bar position").setItems(items) { _, i ->
                prefs.toolbarPosition = ToolbarPosition.entries[i]
                v.text = prefs.toolbarPosition.label
                onSettingsChanged()
            }.show()
        }
        picker(R.drawable.ic_home, "#10B981", "Homepage", prefs.homepage) { v ->
            val input = EditText(context).apply { setText(prefs.homepage) }
            AlertDialog.Builder(context).setTitle("Homepage").setView(input)
                .setPositiveButton("Save") { _, _ ->
                    prefs.homepage = input.text.toString().ifBlank { "blood://newtab" }
                    v.text = prefs.homepage
                }.setNegativeButton("Cancel", null).show()
        }

        section("Appearance & Reading")
        picker(R.drawable.ic_theme_palette, "#EC4899", "Theme", prefs.themeMode.label) { v ->
            val items = ThemeMode.entries.map { it.label }.toTypedArray()
            AlertDialog.Builder(context).setTitle("Theme").setItems(items) { _, i ->
                prefs.themeMode = ThemeMode.entries[i]
                v.text = prefs.themeMode.label
                onThemeChanged(prefs.themeMode)
            }.show()
        }
        toggle(R.drawable.ic_dark_mode, "#7C3AED", "Force dark web pages", "Applies dark color scheme to websites", prefs.forceDarkPages) {
            prefs.forceDarkPages = it
        }

        val zoomCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = BrowserUiKit.cardDrawable(context)
            elevation = BrowserUiKit.dp(context, 2).toFloat()
            setPadding(BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = BrowserUiKit.dp(context, 8) }
        }
        val zoomHead = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        zoomHead.addView(iconBadge(R.drawable.ic_text_zoom, "#F59E0B"))
        val zoomLabel = TextView(context).apply {
            text = "Text zoom: ${prefs.textZoom}%"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        }
        zoomHead.addView(zoomLabel)
        val zoomBar = SeekBar(context).apply {
            max = 150
            progress = prefs.textZoom - 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + 50
                    zoomLabel.text = "Text zoom: $v%"
                    if (fromUser) { prefs.textZoom = v; onSettingsChanged() }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        zoomCard.addView(zoomHead)
        zoomCard.addView(zoomBar)
        list.addView(zoomCard)

        section("Privacy & Security")
        toggle(
            R.drawable.ic_shield,
            "#EF4444",
            "Ad & tracker blocker (uBlock)",
            "${com.contextdev.bloodbrowser.engine.AdBlocker.totalRuleCount()} rules · ${com.contextdev.bloodbrowser.engine.AdBlocker.exceptionCount()} exceptions (gorhill/uBlock)",
            prefs.adBlockEnabled
        ) { prefs.adBlockEnabled = it }
        toggle(R.drawable.ic_https_lock, "#10B981", "HTTPS-only mode", "Upgrades http:// links to https:// automatically", prefs.httpsOnly) { prefs.httpsOnly = it }
        toggle(R.drawable.ic_safe_browse, "#14B8A6", "Safe Browsing guard", "Warns on phishing, punycode & risky downloads", prefs.safeBrowsingEnabled) { prefs.safeBrowsingEnabled = it }
        toggle(R.drawable.ic_external_link, "#0EA5E9", "Confirm external apps", "Ask before opening tel:, mailto:, or intent://", prefs.confirmExternalLinks) { prefs.confirmExternalLinks = it }
        toggle(R.drawable.ic_javascript, "#F59E0B", "JavaScript", "Allow websites to run scripts", prefs.javascriptEnabled) { prefs.javascriptEnabled = it }
        toggle(R.drawable.ic_dnt, "#6366F1", "Do Not Track", "Send DNT: 1 header with requests", prefs.doNotTrack) { prefs.doNotTrack = it }
        toggle(R.drawable.ic_cookie, "#D97706", "Block third-party cookies", "Strict cross-site cookie policy in WebView mode", prefs.blockThirdPartyCookies) { prefs.blockThirdPartyCookies = it }
        toggle(R.drawable.ic_eye_off, "#A855F7", "Block private screenshots", "Enables FLAG_SECURE for incognito tabs", prefs.blockPrivateScreenshots) { prefs.blockPrivateScreenshots = it }
        toggle(R.drawable.ic_data_saver, "#22C55E", "Data saver", "Signals reduced data usage to Blood engine", prefs.saveData) { prefs.saveData = it }
        toggle(R.drawable.ic_https_lock, "#0EA5E9", "Password manager autofill", "Use Android Credential Manager to save & fill logins", prefs.passwordAutofillEnabled) { prefs.passwordAutofillEnabled = it }
        toggle(R.drawable.ic_refresh, "#10B981", "Auto-update uBlock filters", "Refreshes gorhill/uBlock uAssetsCDN lists daily", prefs.adBlockAutoUpdate) { prefs.adBlockAutoUpdate = it }
        picker(R.drawable.ic_shield, "#EF4444", "Update uBlock filters now", "${com.contextdev.bloodbrowser.engine.AdBlocker.totalRuleCount()} rules") { v ->
            v.text = "Updating…"
            Thread {
                val count = com.contextdev.bloodbrowser.engine.AdBlocker.updateRemoteList(context)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (count > 0) {
                        prefs.adBlockLastUpdatedMs = System.currentTimeMillis()
                        prefs.adBlockRemoteCount = count
                    }
                    v.text = "${com.contextdev.bloodbrowser.engine.AdBlocker.totalRuleCount()} rules"
                    android.widget.Toast.makeText(
                        context,
                        if (count > 0) "uBlock lists updated (${com.contextdev.bloodbrowser.engine.AdBlocker.totalRuleCount()} total rules)"
                        else "Using bundled offline uBlock lists",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }.start()
        }

        section("AI Agent (MCP Server)")
        toggle(
            R.drawable.ic_devtools,
            "#EF4444",
            "Enable local MCP server",
            "Streamable HTTP on 127.0.0.1:${prefs.mcpPort}/mcp (use adb forward). Off by default.",
            prefs.mcpEnabled
        ) { enabled ->
            if (enabled) prefs.ensureMcpToken()
            prefs.mcpEnabled = enabled
        }
        picker(R.drawable.ic_proxy, "#3B82F6", "MCP loopback port", prefs.mcpPort.toString()) { v ->
            val input = EditText(context).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setText(prefs.mcpPort.toString())
            }
            AlertDialog.Builder(context)
                .setTitle("MCP port (127.0.0.1 only)")
                .setView(input)
                .setPositiveButton("Save") { _, _ ->
                    val p = input.text.toString().toIntOrNull()
                    if (p != null && p in 1024..65535) {
                        prefs.mcpPort = p
                        v.text = p.toString()
                        onSettingsChanged()
                    }
                }.setNegativeButton("Cancel", null).show()
        }
        picker(R.drawable.ic_safe_browse, "#8B5CF6", "MCP bearer token", prefs.mcpToken.take(10).ifBlank { "Not generated" } + if (prefs.mcpToken.length > 10) "…" else "") { v ->
            val token = prefs.ensureMcpToken()
            val setupCmd = "adb forward tcp:${prefs.mcpPort} tcp:${prefs.mcpPort}\n" +
                "URL: http://127.0.0.1:${prefs.mcpPort}/mcp\n" +
                "Header: Authorization: Bearer $token"
            AlertDialog.Builder(context)
                .setTitle("MCP Bearer Token")
                .setMessage(setupCmd)
                .setPositiveButton("Copy token") { _, _ ->
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("MCP Token", token))
                    android.widget.Toast.makeText(context, "Token copied", android.widget.Toast.LENGTH_SHORT).show()
                }
                .setNeutralButton("Regenerate") { _, _ ->
                    val fresh = prefs.regenerateMcpToken()
                    v.text = fresh.take(10) + "…"
                    onSettingsChanged()
                    android.widget.Toast.makeText(context, "Token rotated", android.widget.Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Close", null)
                .show()
        }

        section("Network & Advanced")
        picker(R.drawable.ic_proxy, "#06B6D4", "Proxy (HTTP/SOCKS5)", prefs.proxyUrl.ifBlank { "None" }) { v ->
            val input = EditText(context).apply {
                hint = "socks5://127.0.0.1:1080 or http://host:8080"
                setText(prefs.proxyUrl)
            }
            AlertDialog.Builder(context).setTitle("Blood engine proxy").setView(input)
                .setPositiveButton("Save") { _, _ ->
                    prefs.proxyUrl = input.text.toString()
                    v.text = prefs.proxyUrl.ifBlank { "None" }
                    onSettingsChanged()
                }.setNegativeButton("Cancel", null).show()
        }
        picker(R.drawable.ic_user_agent, "#64748B", "Custom User-Agent", prefs.customUserAgent.ifBlank { "Default" }) { v ->
            val input = EditText(context).apply { setText(prefs.customUserAgent) }
            AlertDialog.Builder(context).setTitle("Custom User-Agent").setView(input)
                .setPositiveButton("Save") { _, _ ->
                    prefs.customUserAgent = input.text.toString()
                    v.text = prefs.customUserAgent.ifBlank { "Default" }
                    onSettingsChanged()
                }.setNegativeButton("Cancel", null).show()
        }
        toggle(R.drawable.ic_warning, "#F97316", "Allow insecure TLS (dev)", "Ignore invalid certificates in Blood engine", prefs.allowInsecureTls) { prefs.allowInsecureTls = it }

        picker(R.drawable.ic_trash, "#EF4444", "Clear all browsing data", "Wipe") {
            AlertDialog.Builder(context)
                .setTitle("Clear all browsing data?")
                .setMessage("Deletes history, cookies, cache, and site storage.")
                .setPositiveButton("Clear") { _, _ -> dlg.dismiss(); onClearAllData() }
                .setNegativeButton("Cancel", null).show()
        }

        section("About")
        val aboutRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            background = BrowserUiKit.cardDrawable(context)
            elevation = BrowserUiKit.dp(context, 2).toFloat()
            setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14))
        }
        aboutRow.addView(iconBadge(R.drawable.ic_info, "#FF4D6A"))
        val aboutCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        aboutCol.addView(TextView(context).apply {
            text = "Crimson Browser v1.1.0\nCreated by nandandas2407-web\nGitHub: github.com/nandandas2407-web\n\nBuilt for Android Phone & Tablet (API 28+)\nNative engine: ${NativeBlood.version()}\nNative ready: ${NativeBlood.loaded}\n\nSafety note: The bundled Blood engine is pre-alpha and unaudited. For sensitive banking or login sessions, switch that tab to the hardened WebView engine pill."
            textSize = 12f
            setLineSpacing(0f, 1.3f)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        })
        aboutCol.addView(BrowserUiKit.actionChip(context, "Open GitHub (@nandandas2407-web)") {
            dlg.dismiss()
            try {
                context.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://github.com/nandandas2407-web")
                    )
                )
            } catch (_: Exception) {
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                BrowserUiKit.dp(context, 40)
            ).apply { topMargin = BrowserUiKit.dp(context, 10) }
        })
        aboutRow.addView(aboutCol)
        list.addView(aboutRow)

        scroll.addView(list)
        root.addView(scroll)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
