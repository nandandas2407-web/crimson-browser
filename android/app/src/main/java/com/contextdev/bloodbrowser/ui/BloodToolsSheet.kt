package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Exposes Blood Browser's signature built-in engine tools on Android:
 * Markdown, HTML source, Links, Metadata, Tables, Structured CSS Extract, JS Eval Console, and PDF/PNG export.
 */
object BloodToolsSheet {
    fun show(
        context: Context,
        scope: CoroutineScope,
        pageTitle: String,
        pageUrl: String,
        onMarkdown: suspend () -> String,
        onHtml: suspend () -> String,
        onLinks: suspend () -> String,
        onMetadata: suspend () -> String,
        onTables: suspend () -> String,
        onExtract: suspend (spec: String) -> String,
        onEval: suspend (js: String) -> String,
        onOpenUrl: (String) -> Unit,
        onExportPdf: () -> Unit,
        onExportPng: () -> Unit
    ) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 16))
        }
        root.addView(BrowserUiKit.header(context, "Blood Tools", pageUrl.ifBlank { "No page loaded" }))

        val tabScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val tabsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
        }
        tabScroll.addView(tabsRow)
        root.addView(tabScroll)

        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
            visibility = android.view.View.GONE
        }
        val queryInput = EditText(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 42), 1f)
            background = BrowserUiKit.cardDrawable(context)
            setPadding(BrowserUiKit.dp(context, 12), 0, BrowserUiKit.dp(context, 12), 0)
            textSize = 13f
            isSingleLine = true
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        }
        val runBtn = MaterialButton(context).apply {
            text = "Run"
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                BrowserUiKit.dp(context, 42)
            ).apply { leftMargin = BrowserUiKit.dp(context, 8) }
        }
        inputRow.addView(queryInput)
        inputRow.addView(runBtn)
        root.addView(inputRow)

        val outScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 320)
            )
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), 0)
        }
        val outText = TextView(context).apply {
            background = BrowserUiKit.cardDrawable(context)
            setPadding(BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 12))
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextIsSelectable(true)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            text = "Loading Markdown..."
        }
        outScroll.addView(outText)
        root.addView(outScroll)

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 16), 0)
        }
        footer.addView(BrowserUiKit.actionChip(context, "Copy") {
            ShareUtil.copyToClipboard(context, "output", outText.text.toString())
        })
        footer.addView(BrowserUiKit.actionChip(context, "Share") {
            ShareUtil.shareText(context, pageTitle, outText.text.toString())
        })
        footer.addView(BrowserUiKit.actionChip(context, "PDF") { dlg.dismiss(); onExportPdf() })
        footer.addView(BrowserUiKit.actionChip(context, "PNG") { dlg.dismiss(); onExportPng() })
        root.addView(footer)

        fun load(mode: String) {
            inputRow.visibility = if (mode == "Eval" || mode == "Extract") android.view.View.VISIBLE else android.view.View.GONE
            if (mode == "Eval") {
                queryInput.hint = "document.title"
                if (queryInput.text.isBlank()) queryInput.setText("document.title")
            } else if (mode == "Extract") {
                queryInput.hint = "{\"headings\":\"h1, h2\"}"
                if (queryInput.text.isBlank()) queryInput.setText("{\"headings\":\"h1, h2\",\"links\":\"a@href\"}")
            }
            outText.text = "Running $mode..."
            scope.launch {
                val res = when (mode) {
                    "Markdown" -> onMarkdown()
                    "HTML" -> onHtml()
                    "Links" -> onLinks()
                    "Meta" -> onMetadata()
                    "Tables" -> onTables()
                    "Extract" -> onExtract(queryInput.text.toString())
                    "Eval" -> onEval(queryInput.text.toString())
                    else -> ""
                }
                outText.text = res.ifBlank { "(empty)" }
            }
        }

        var currentMode = "Markdown"
        runBtn.setOnClickListener { load(currentMode) }
        listOf("Markdown", "HTML", "Links", "Meta", "Tables", "Extract", "Eval").forEach { mode ->
            tabsRow.addView(BrowserUiKit.actionChip(context, mode) {
                currentMode = mode
                load(mode)
            })
        }

        load("Markdown")
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
