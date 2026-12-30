package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlin.math.max

/**
 * Clean, distraction-free Reader Mode powered directly by Blood Browser's
 * `extract.markdown(main_only: true)` engine with word count, reading time estimate,
 * and 4 palettes: Light, Sepia, Midnight, and OLED Black.
 */
object ReaderSheet {
    fun show(context: Context, title: String, markdownContent: String) {
        val dlg = BottomSheetDialog(context)
        var fontSize = 17f
        var themeIdx = 1 // Default to warm Sepia

        val words = markdownContent.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        val minutes = max(1, (words + 199) / 200)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 20))
        }
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 10))
        }
        val titleView = TextView(context).apply {
            text = title.ifBlank { "Reader View" }
            textSize = 23f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setPadding(0, 0, 0, BrowserUiKit.dp(context, 4))
        }
        val metaView = TextView(context).apply {
            text = "$minutes min read · $words words · Extracted via Blood Markdown"
            textSize = 12f
            setTypeface(Typeface.SERIF, Typeface.ITALIC)
            setPadding(0, 0, 0, BrowserUiKit.dp(context, 14))
        }
        val bodyView = TextView(context).apply {
            text = markdownContent.ifBlank { "No readable article content found on this page." }
            textSize = fontSize
            setLineSpacing(0f, 1.48f)
            setTextIsSelectable(true)
            setTypeface(Typeface.SERIF, Typeface.NORMAL)
        }

        val themeNames = arrayOf("Light", "Sepia", "Midnight", "OLED")
        fun applyPalette() {
            val (bg, fg, sub) = when (themeIdx) {
                0 -> Triple(Color.WHITE, Color.parseColor("#1E293B"), Color.parseColor("#64748B"))
                1 -> Triple(Color.parseColor("#F6EFE1"), Color.parseColor("#3E3222"), Color.parseColor("#78654C"))
                2 -> Triple(Color.parseColor("#0D1117"), Color.parseColor("#E6EDF3"), Color.parseColor("#8B949E"))
                else -> Triple(Color.BLACK, Color.parseColor("#E5E5E5"), Color.parseColor("#9CA3AF"))
            }
            root.setBackgroundColor(bg)
            titleView.setTextColor(fg)
            metaView.setTextColor(sub)
            bodyView.setTextColor(fg)
        }

        bar.addView(BrowserUiKit.actionChip(context, "A-") {
            fontSize = (fontSize - 2f).coerceAtLeast(13f)
            bodyView.textSize = fontSize
        })
        bar.addView(BrowserUiKit.actionChip(context, "A+") {
            fontSize = (fontSize + 2f).coerceAtMost(28f)
            bodyView.textSize = fontSize
        })
        val themeBtn = BrowserUiKit.actionChip(context, themeNames[themeIdx]) {}
        themeBtn.setOnClickListener {
            themeIdx = (themeIdx + 1) % themeNames.size
            themeBtn.text = themeNames[themeIdx]
            applyPalette()
        }
        bar.addView(themeBtn)
        bar.addView(BrowserUiKit.actionChip(context, "Share") {
            ShareUtil.shareText(context, title, markdownContent)
        })
        root.addView(bar)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 520)
            )
            setPadding(BrowserUiKit.dp(context, 22), BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 22), BrowserUiKit.dp(context, 24))
        }
        val inner = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(titleView)
        inner.addView(metaView)
        inner.addView(bodyView)
        scroll.addView(inner)
        root.addView(scroll)

        applyPalette()
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
