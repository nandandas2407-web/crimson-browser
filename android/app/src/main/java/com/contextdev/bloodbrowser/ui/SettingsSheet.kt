package com.contextdev.bloodbrowser.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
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
        onClearAllData: () -> Unit
    ) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 20))
        }
        root.addView(BrowserUiKit.header(context, "Settings", "Blood Browser Android"))

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 520)
            )
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 16))
        }

        fun section(title: String) {
            list.addView(TextView(context).apply {
                text = title
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.blood_red))
                setPadding(BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 14), 0, BrowserUiKit.dp(context, 6))
            })
        }

        fun toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BrowserUiKit.cardDrawable(context)
                setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = BrowserUiKit.dp(context, 6) }
            }
            val labels = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            labels.addView(TextView(context).apply {
                text = title
                textSize = 14f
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

        fun picker(title: String, value: String, onClick: (TextView) -> Unit) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BrowserUiKit.cardDrawable(context)
                setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = BrowserUiKit.dp(context, 6) }
            }
            row.addView(TextView(context).apply {
                text = title
                textSize = 14f
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val valView = TextView(context).apply {
                text = value
                textSize = 13f
                setTextColor(ContextCompat.getColor(context, R.color.blood_red))
            }
            row.addView(valView)
            row.setOnClickListener { onClick(valView) }
            list.addView(row)
        }

        section("General")
        picker("Search engine", prefs.searchEngine.label) { v ->
            val items = SearchEngine.entries.map { it.label }.toTypedArray()
            AlertDialog.Builder(context).setTitle("Search engine").setItems(items) { _, i ->
                prefs.searchEngine = SearchEngine.entries[i]
                v.text = prefs.searchEngine.label
                onSettingsChanged()
            }.show()
        }
        picker("Default engine", prefs.defaultEngine.label) { v ->
            val items = EngineMode.entries.map { "${it.label} (${if (it == EngineMode.BLOOD) "Native Blood engine" else "System WebView"})" }.toTypedArray()
            AlertDialog.Builder(context).setTitle("Default engine").setItems(items) { _, i ->
                prefs.defaultEngine = EngineMode.entries[i]
                v.text = prefs.defaultEngine.label
                onSettingsChanged()
            }.show()
        }
        picker("Address bar position", prefs.toolbarPosition.label) { v ->
            val items = ToolbarPosition.entries.map { it.label }.toTypedArray()
            AlertDialog.Builder(context).setTitle("Address bar position").setItems(items) { _, i ->
                prefs.toolbarPosition = ToolbarPosition.entries[i]
                v.text = prefs.toolbarPosition.label
                onSettingsChanged()
            }.show()
        }
        picker("Homepage", prefs.homepage) { v ->
            val input = EditText(context).apply { setText(prefs.homepage) }
            AlertDialog.Builder(context).setTitle("Homepage").setView(input)
                .setPositiveButton("Save") { _, _ ->
                    prefs.homepage = input.text.toString().ifBlank { "blood://newtab" }
                    v.text = prefs.homepage
                }.setNegativeButton("Cancel", null).show()
        }

        section("Appearance & Reading")
        picker("Theme", prefs.themeMode.label) { v ->
            val items = ThemeMode.entries.map { it.label }.toTypedArray()
            AlertDialog.Builder(context).setTitle("Theme").setItems(items) { _, i ->
                prefs.themeMode = ThemeMode.entries[i]
                v.text = prefs.themeMode.label
                onThemeChanged(prefs.themeMode)
            }.show()
        }
        toggle("Force dark web pages", "Applies dark color scheme to websites", prefs.forceDarkPages) { prefs.forceDarkPages = it }

        val zoomCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = BrowserUiKit.cardDrawable(context)
            setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = BrowserUiKit.dp(context, 6) }
        }
        val zoomLabel = TextView(context).apply {
            text = "Text zoom: ${prefs.textZoom}%"
            textSize = 14f
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        }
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
        zoomCard.addView(zoomLabel)
        zoomCard.addView(zoomBar)
        list.addView(zoomCard)

        section("Privacy & Security")
        toggle("Ad & tracker blocker", "Blocks known ad/analytics domains in both engines", prefs.adBlockEnabled) { prefs.adBlockEnabled = it }
        toggle("HTTPS-only mode", "Upgrades http:// links to https:// automatically", prefs.httpsOnly) { prefs.httpsOnly = it }
        toggle("JavaScript", "Allow websites to run scripts", prefs.javascriptEnabled) { prefs.javascriptEnabled = it }
        toggle("Do Not Track", "Send DNT: 1 header with requests", prefs.doNotTrack) { prefs.doNotTrack = it }
        toggle("Block third-party cookies", "Strict cross-site cookie policy in WebView mode", prefs.blockThirdPartyCookies) { prefs.blockThirdPartyCookies = it }
        toggle("Block screenshots in private tabs", "Enables FLAG_SECURE for incognito tabs", prefs.blockPrivateScreenshots) { prefs.blockPrivateScreenshots = it }
        toggle("Data saver", "Signals reduced data usage to Blood engine", prefs.saveData) { prefs.saveData = it }

        section("Network & Advanced")
        picker("Proxy (HTTP/HTTPS/SOCKS5)", prefs.proxyUrl.ifBlank { "None" }) { v ->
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
        picker("Custom User-Agent", prefs.customUserAgent.ifBlank { "Default" }) { v ->
            val input = EditText(context).apply { setText(prefs.customUserAgent) }
            AlertDialog.Builder(context).setTitle("Custom User-Agent").setView(input)
                .setPositiveButton("Save") { _, _ ->
                    prefs.customUserAgent = input.text.toString()
                    v.text = prefs.customUserAgent.ifBlank { "Default" }
                    onSettingsChanged()
                }.setNegativeButton("Cancel", null).show()
        }
        toggle("Allow insecure TLS (dev only)", "Ignore invalid certificates in Blood engine", prefs.allowInsecureTls) { prefs.allowInsecureTls = it }

        list.addView(BrowserUiKit.actionChip(context, "Clear all browsing data") {
            AlertDialog.Builder(context)
                .setTitle("Clear all browsing data?")
                .setMessage("Deletes history, cookies, cache, and site storage.")
                .setPositiveButton("Clear") { _, _ -> dlg.dismiss(); onClearAllData() }
                .setNegativeButton("Cancel", null).show()
        })

        section("About")
        list.addView(TextView(context).apply {
            text = "Crimson Browser v1.0.0\nBuilt for Android Phone & Tablet (API 28+)\nNative engine: ${NativeBlood.version()}\nNative ready: ${NativeBlood.loaded}\n\nSafety note: The bundled Blood engine is pre-alpha and unaudited. For sensitive banking or login sessions, switch that tab to the hardened WebView engine pill."
            textSize = 12f
            background = BrowserUiKit.cardDrawable(context)
            setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 12))
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        })

        scroll.addView(list)
        root.addView(scroll)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
