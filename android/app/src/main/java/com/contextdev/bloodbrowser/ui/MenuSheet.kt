package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserTab
import com.contextdev.bloodbrowser.data.EngineMode
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton

object BrowserUiKit {
    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun cardDrawable(context: Context, stroke: Boolean = true): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                ContextCompat.getColor(context, R.color.surface_card_top),
                ContextCompat.getColor(context, R.color.surface_card_bottom)
            )
        ).apply {
            cornerRadius = dp(context, 16).toFloat()
            if (stroke) setStroke(dp(context, 1), ContextCompat.getColor(context, R.color.card_rim))
        }

    fun pillDrawable(color: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = 999f
        }

    fun header(context: Context, title: String, subtitle: String? = null): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 16), dp(context, 20), dp(context, 10))
            // Subtle grab handle
            addView(View(context).apply {
                background = pillDrawable(ContextCompat.getColor(context, R.color.card_rim))
                layoutParams = LinearLayout.LayoutParams(dp(context, 38), dp(context, 4)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(context, 14)
                }
            })
            addView(TextView(context).apply {
                text = title
                textSize = 21f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            })
            if (!subtitle.isNullOrBlank()) {
                addView(TextView(context).apply {
                    text = subtitle
                    textSize = 12f
                    setPadding(0, dp(context, 2), 0, 0)
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                })
            }
        }

    fun actionChip(context: Context, label: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            cornerRadius = dp(context, 12)
            setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6))
            setOnClickListener { onClick() }
        }

    /**
     * Pads a BottomSheetDialog root view above the phone's active gesture/navigation bar
     * and keyboard IME while letting its surface color bleed cleanly edge-to-edge.
     */
    fun applySheetInsets(dlg: BottomSheetDialog, root: View) {
        val baseL = root.paddingLeft
        val baseT = root.paddingTop
        val baseR = root.paddingRight
        val baseB = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val nav = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            v.setPadding(baseL + nav.left, baseT, baseR + nav.right, baseB + nav.bottom)
            insets
        }
        dlg.setOnShowListener {
            dlg.window?.let { w ->
                WindowCompat.setDecorFitsSystemWindows(w, false)
            }
            ViewCompat.requestApplyInsets(root)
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
    val onBookmarks: () -> Unit,
    val onHistory: () -> Unit,
    val onDownloads: () -> Unit,
    val onReaderMode: () -> Unit,
    val onBloodTools: () -> Unit,
    val onInspectElement: () -> Unit,
    val onExtensions: () -> Unit,
    val onUploadFile: () -> Unit,
    val onFindInPage: () -> Unit,
    val onToggleDesktop: () -> Unit,
    val onToggleForceDark: () -> Unit,
    val onToggleAdBlockForSite: () -> Unit,
    val onSavePdf: () -> Unit,
    val onSaveScreenshot: () -> Unit,
    val onAddToReadingList: () -> Unit,
    val onAddShortcut: () -> Unit,
    val onPrivacyShield: () -> Unit,
    val onTypeInPage: () -> Unit,
    val onSettings: () -> Unit
)

private data class MenuTile(
    val label: String,
    @DrawableRes val iconRes: Int,
    val highlight: Boolean = false,
    val onClick: () -> Unit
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
            setPadding(0, BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 20))
        }

        // Grab handle
        root.addView(View(context).apply {
            background = BrowserUiKit.pillDrawable(ContextCompat.getColor(context, R.color.card_rim))
            layoutParams = LinearLayout.LayoutParams(
                BrowserUiKit.dp(context, 38),
                BrowserUiKit.dp(context, 4)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = BrowserUiKit.dp(context, 8)
            }
        })

        // Top nav strip with distinct SVG icons
        val nav = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(
                BrowserUiKit.dp(context, 12),
                BrowserUiKit.dp(context, 4),
                BrowserUiKit.dp(context, 12),
                BrowserUiKit.dp(context, 8)
            )
        }
        val rippleAttr = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, rippleAttr, true)
        fun navBtn(@DrawableRes iconRes: Int, desc: String, enabled: Boolean = true, tint: Int? = null, action: () -> Unit) {
            nav.addView(ImageView(context).apply {
                setImageResource(iconRes)
                contentDescription = desc
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                val p = BrowserUiKit.dp(context, 12)
                setPadding(p, p, p, p)
                alpha = if (enabled) 1f else 0.28f
                isEnabled = enabled
                setColorFilter(tint ?: ContextCompat.getColor(context, R.color.text_primary))
                setBackgroundResource(rippleAttr.resourceId)
                layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 48), 1f)
                setOnClickListener { dlg.dismiss(); action() }
            })
        }
        navBtn(R.drawable.ic_back, "Back", tab.canGoBack, action = cb.onBack)
        navBtn(R.drawable.ic_forward, "Forward", tab.canGoForward, action = cb.onForward)
        navBtn(
            R.drawable.ic_star,
            "Bookmark",
            !tab.isNewTab,
            tint = if (bookmarked) Color.parseColor("#F59E0B") else null,
            action = cb.onToggleBookmark
        )
        navBtn(R.drawable.ic_share, "Share", !tab.isNewTab, action = cb.onShare)
        navBtn(R.drawable.ic_refresh, "Reload", true, action = cb.onReload)
        root.addView(nav)

        root.addView(View(context).apply {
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

        // Perfectly balanced 7×3 = 21 items with unique SVG icons!
        val items = listOf(
            MenuTile("New tab", R.drawable.ic_add, onClick = cb.onNewTab),
            MenuTile("Private tab", R.drawable.ic_incognito, onClick = cb.onNewPrivateTab),
            MenuTile(
                if (tab.engine == EngineMode.BLOOD) "Use WebView" else "Use Blood",
                R.drawable.ic_swap_engine,
                onClick = cb.onToggleEngine
            ),
            MenuTile("Bookmarks", R.drawable.ic_bookmark, onClick = cb.onBookmarks),
            MenuTile("History", R.drawable.ic_history, onClick = cb.onHistory),
            MenuTile("Downloads", R.drawable.ic_download, onClick = cb.onDownloads),
            MenuTile("Reader mode", R.drawable.ic_reader, onClick = cb.onReaderMode),
            MenuTile("Crimson tools", R.drawable.ic_devtools, highlight = true, onClick = cb.onBloodTools),
            MenuTile("Inspect", R.drawable.ic_inspect, highlight = true, onClick = cb.onInspectElement),
            MenuTile("Extensions", R.drawable.ic_extension, highlight = true, onClick = cb.onExtensions),
            MenuTile("Upload file", R.drawable.ic_upload, onClick = cb.onUploadFile),
            MenuTile("Find in page", R.drawable.ic_find, onClick = cb.onFindInPage),
            MenuTile(
                if (tab.isDesktop) "Mobile site" else "Desktop site",
                if (tab.isDesktop) R.drawable.ic_mobile else R.drawable.ic_desktop,
                onClick = cb.onToggleDesktop
            ),
            MenuTile(
                if (forceDark) "Light pages" else "Dark pages",
                R.drawable.ic_dark_mode,
                onClick = cb.onToggleForceDark
            ),
            MenuTile(
                if (adBlockActive) "Shield: ON" else "Shield: OFF",
                R.drawable.ic_shield,
                onClick = cb.onToggleAdBlockForSite
            ),
            MenuTile("Save PDF", R.drawable.ic_pdf, onClick = cb.onSavePdf),
            MenuTile("Screenshot", R.drawable.ic_screenshot, onClick = cb.onSaveScreenshot),
            MenuTile("Read later", R.drawable.ic_reading_list, onClick = cb.onAddToReadingList),
            MenuTile("Type in page", R.drawable.ic_keyboard, onClick = cb.onTypeInPage),
            MenuTile("Privacy shield", R.drawable.ic_safe_browse, onClick = cb.onPrivacyShield),
            MenuTile("Settings", R.drawable.ic_settings, onClick = cb.onSettings)
        )

        val pad = BrowserUiKit.dp(context, 5)
        items.forEach { item ->
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = BrowserUiKit.cardDrawable(context)
                elevation = BrowserUiKit.dp(context, 2).toFloat()
                setPadding(
                    BrowserUiKit.dp(context, 6),
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 6),
                    BrowserUiKit.dp(context, 11)
                )
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = GridLayout.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(pad, pad, pad, pad)
                }
                setOnClickListener { dlg.dismiss(); item.onClick() }
            }
            val color = if (item.highlight) ContextCompat.getColor(context, R.color.blood_red)
            else ContextCompat.getColor(context, R.color.text_primary)
            cell.addView(ImageView(context).apply {
                setImageResource(item.iconRes)
                setColorFilter(color)
                val sz = BrowserUiKit.dp(context, 20)
                layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                    bottomMargin = BrowserUiKit.dp(context, 6)
                }
            })
            cell.addView(TextView(context).apply {
                text = item.label
                textSize = 11f
                setTypeface(null, if (item.highlight) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(color)
            })
            grid.addView(cell)
        }
        body.addView(grid)
        body.addView(TextView(context).apply {
            text = "Engine: ${tab.engine.label} · Blocked: ${tab.blockedCount}" +
                (if (tab.isPrivate) " · Private" else "") + " · by nandandas2407-web"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            setPadding(0, BrowserUiKit.dp(context, 12), 0, BrowserUiKit.dp(context, 2))
        })
        scroll.addView(body)
        root.addView(scroll)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
