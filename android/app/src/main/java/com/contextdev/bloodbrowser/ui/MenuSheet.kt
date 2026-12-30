package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserTab
import com.contextdev.bloodbrowser.data.EngineMode
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton

object BrowserUiKit {
    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun cardDrawable(context: Context, stroke: Boolean = true): GradientDrawable =
        GradientDrawable().apply {
            setColor(ContextCompat.getColor(context, R.color.surface_card))
            cornerRadius = dp(context, 14).toFloat()
            if (stroke) setStroke(dp(context, 1), ContextCompat.getColor(context, R.color.divider))
        }

    fun pillDrawable(color: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = 999f
        }

    fun header(context: Context, title: String, subtitle: String? = null): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 16), dp(context, 20), dp(context, 8))
            addView(TextView(context).apply {
                text = title
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            })
            if (!subtitle.isNullOrBlank()) {
                addView(TextView(context).apply {
                    text = subtitle
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                })
            }
        }

    fun actionChip(context: Context, label: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6))
            setOnClickListener { onClick() }
        }

    /**
     * Pads a BottomSheetDialog root view above the phone's active gesture/navigation bar
     * and keyboard IME while letting its surface color bleed cleanly edge-to-edge.
     */
    fun applySheetInsets(dlg: BottomSheetDialog, root: android.view.View) {
        val baseL = root.paddingLeft
        val baseT = root.paddingTop
        val baseR = root.paddingRight
        val baseB = root.paddingBottom
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val nav = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout() or
                    androidx.core.view.WindowInsetsCompat.Type.ime()
            )
            v.setPadding(baseL + nav.left, baseT, baseR + nav.right, baseB + nav.bottom)
            insets
        }
        dlg.setOnShowListener {
            dlg.window?.let { w ->
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
            }
            androidx.core.view.ViewCompat.requestApplyInsets(root)
        }
    }
}

data class MenuCallbacks(
    val onBack: () -> Unit,
    val onForward: () -> Unit,
    val onReload: () -> Unit,
    val onToggleBookmark: () -> Unit,
    val onShare: () -> Unit,
    val onNewTab: () -> Unit,
    val onNewPrivateTab: () -> Unit,
    val onToggleEngine: () -> Unit,
    val onToggleDesktop: () -> Unit,
    val onReaderMode: () -> Unit,
    val onBloodTools: () -> Unit,
    val onFindInPage: () -> Unit,
    val onBookmarks: () -> Unit,
    val onHistory: () -> Unit,
    val onDownloads: () -> Unit,
    val onSavePdf: () -> Unit,
    val onSaveScreenshot: () -> Unit,
    val onAddToReadingList: () -> Unit,
    val onAddShortcut: () -> Unit,
    val onToggleAdBlockForSite: () -> Unit,
    val onToggleForceDark: () -> Unit,
    val onPrivacyShield: () -> Unit,
    val onSettings: () -> Unit
)

object MenuSheet {
    fun show(
        context: Context,
        tab: BrowserTab,
        bookmarked: Boolean,
        forceDark: Boolean,
        adBlockActive: Boolean,
        cb: MenuCallbacks
    ) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 22))
        }

        // Top nav strip with high-contrast 48dp touch targets
        val nav = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(
                BrowserUiKit.dp(context, 12),
                BrowserUiKit.dp(context, 6),
                BrowserUiKit.dp(context, 12),
                BrowserUiKit.dp(context, 10)
            )
        }
        val rippleAttr = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, rippleAttr, true)
        fun navBtn(label: String, desc: String, enabled: Boolean = true, action: () -> Unit) {
            nav.addView(TextView(context).apply {
                text = label
                contentDescription = desc
                textSize = 22f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                alpha = if (enabled) 1f else 0.28f
                isEnabled = enabled
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                setBackgroundResource(rippleAttr.resourceId)
                layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 48), 1f)
                setOnClickListener { dlg.dismiss(); action() }
            })
        }
        navBtn("←", "Back", tab.canGoBack, cb.onBack)
        navBtn("→", "Forward", tab.canGoForward, cb.onForward)
        navBtn(if (bookmarked) "★" else "☆", "Bookmark", !tab.isNewTab, cb.onToggleBookmark)
        navBtn("↗", "Share", !tab.isNewTab, cb.onShare)
        navBtn("↻", "Reload", true, cb.onReload)
        root.addView(nav)

        root.addView(android.view.View(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.divider))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 1)
            ).apply {
                setMargins(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 10))
            }
        })

        val scroll = ScrollView(context)
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(context, 14), 0, BrowserUiKit.dp(context, 14), 0)
        }

        val grid = GridLayout(context).apply {
            columnCount = 3
            useDefaultMargins = false
        }

        val items = listOf(
            "New tab" to cb.onNewTab,
            "Private tab" to cb.onNewPrivateTab,
            (if (tab.engine == EngineMode.BLOOD) "Use WebView" else "Use Blood") to cb.onToggleEngine,
            "Bookmarks" to cb.onBookmarks,
            "History" to cb.onHistory,
            "Downloads" to cb.onDownloads,
            "Reader mode" to cb.onReaderMode,
            "Crimson tools" to cb.onBloodTools,
            "Find in page" to cb.onFindInPage,
            (if (tab.isDesktop) "Mobile site" else "Desktop site") to cb.onToggleDesktop,
            (if (forceDark) "Light pages" else "Dark pages") to cb.onToggleForceDark,
            (if (adBlockActive) "Shield: ON" else "Shield: OFF") to cb.onToggleAdBlockForSite,
            "Save PDF" to cb.onSavePdf,
            "Screenshot" to cb.onSaveScreenshot,
            "Read later" to cb.onAddToReadingList,
            "Add shortcut" to cb.onAddShortcut,
            "Privacy shield" to cb.onPrivacyShield,
            "Settings" to cb.onSettings
        )

        val pad = BrowserUiKit.dp(context, 6)
        items.forEach { (label, action) ->
            val cell = TextView(context).apply {
                text = label
                textSize = 12f
                gravity = Gravity.CENTER
                maxLines = 2
                setTextColor(
                    if (label == "Crimson tools") ContextCompat.getColor(context, R.color.blood_red)
                    else ContextCompat.getColor(context, R.color.text_primary)
                )
                background = BrowserUiKit.cardDrawable(context)
                setPadding(BrowserUiKit.dp(context, 8), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 8), BrowserUiKit.dp(context, 14))
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = GridLayout.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(pad, pad, pad, pad)
                }
                layoutParams = lp
                setOnClickListener { dlg.dismiss(); action() }
            }
            grid.addView(cell)
        }
        body.addView(grid)
        body.addView(TextView(context).apply {
            text = "Active engine: ${tab.engine.label} · Blocked on tab: ${tab.blockedCount}" +
                (if (tab.isPrivate) " · Private" else "")
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            setPadding(0, BrowserUiKit.dp(context, 12), 0, BrowserUiKit.dp(context, 4))
        })
        scroll.addView(body)
        root.addView(scroll)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
