package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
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
 * Full Crimson DevTools & Inspect Element sheet:
 * - Inspect (live element picker / computed box + attributes + styles)
 * - Console (captured console logs + interactive JS Eval REPL)
 * - Network (live request log + load/render timing telemetry)
 * - HTML / DOM, Markdown, Links, Meta, Tables, CSS Extract, PDF & PNG export.
 */
object BloodToolsSheet {
    fun show(
        context: Context,
        scope: CoroutineScope,
        pageTitle: String,
        pageUrl: String,
        initialTab: String = "Inspect",
        onStartInspectPicker: () -> Unit = {},
        onInspectSummary: suspend () -> String = { "" },
        onConsoleLogs: () -> String = { "" },
        onNetworkLogs: () -> String = { "" },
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
            setPadding(0, BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 18))
        }
        root.addView(BrowserUiKit.header(context, "Crimson DevTools", pageUrl.ifBlank { "No page loaded" }))

        val tabScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val tabsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
        }
        tabScroll.addView(tabsRow)
        root.addView(tabScroll)

        val inspectActionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
            visibility = View.GONE
        }
        inspectActionRow.addView(MaterialButton(context).apply {
            text = "Pick Element on Page"
            isAllCaps = false
            textSize = 12f
            cornerRadius = BrowserUiKit.dp(context, 12)
            setBackgroundColor(ContextCompat.getColor(context, R.color.blood_red))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 42)
            )
            setOnClickListener {
                dlg.dismiss()
                onStartInspectPicker()
            }
        })
        root.addView(inspectActionRow)

        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
            visibility = View.GONE
        }
        val queryInput = EditText(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 42), 1f)
            background = BrowserUiKit.cardDrawable(context)
            setPadding(BrowserUiKit.dp(context, 12), 0, BrowserUiKit.dp(context, 12), 0)
            textSize = 13f
            isSingleLine = true
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        val runBtn = MaterialButton(context).apply {
            text = "Run"
            isAllCaps = false
            cornerRadius = BrowserUiKit.dp(context, 12)
            setBackgroundColor(ContextCompat.getColor(context, R.color.blood_red))
            setTextColor(Color.WHITE)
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
                BrowserUiKit.dp(context, 340)
            )
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), 0)
        }
        val outText = TextView(context).apply {
            background = BrowserUiKit.cardDrawable(context)
            elevation = BrowserUiKit.dp(context, 2).toFloat()
            setPadding(
                BrowserUiKit.dp(context, 14),
                BrowserUiKit.dp(context, 12),
                BrowserUiKit.dp(context, 14),
                BrowserUiKit.dp(context, 12)
            )
            typeface = Typeface.MONOSPACE
            textSize = 11.5f
            setLineSpacing(0f, 1.3f)
            setTextIsSelectable(true)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            text = "Loading…"
        }
        outScroll.addView(outText)
        root.addView(outScroll)

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 16), 0)
        }
        footer.addView(BrowserUiKit.actionChip(context, "Copy") {
            ShareUtil.copyToClipboard(context, "devtools", outText.text.toString())
        })
        footer.addView(BrowserUiKit.actionChip(context, "Share") {
            ShareUtil.shareText(context, pageTitle, outText.text.toString())
        })
        footer.addView(BrowserUiKit.actionChip(context, "PDF") { dlg.dismiss(); onExportPdf() })
        footer.addView(BrowserUiKit.actionChip(context, "PNG") { dlg.dismiss(); onExportPng() })
        root.addView(footer)

        var currentMode = initialTab
        fun load(mode: String) {
            currentMode = mode
            inspectActionRow.visibility = if (mode == "Inspect") View.VISIBLE else View.GONE
            inputRow.visibility = if (mode == "Console" || mode == "Extract") View.VISIBLE else View.GONE
            if (mode == "Console") {
                queryInput.hint = "document.querySelectorAll('a').length"
                if (queryInput.text.isBlank()) queryInput.setText("document.title")
            } else if (mode == "Extract") {
                queryInput.hint = "{\"headings\":\"h1, h2\"}"
                if (queryInput.text.isBlank()) queryInput.setText("{\"headings\":\"h1, h2\",\"links\":\"a@href\"}")
            }
            outText.text = "Running $mode…"
            scope.launch {
                val res = when (mode) {
                    "Inspect" -> onInspectSummary()
                    "Console" -> {
                        val logs = onConsoleLogs()
                        val evalRes = onEval(queryInput.text.toString())
                        buildString {
                            if (logs.isNotBlank()) append("--- Console Output ---\n$logs\n\n")
                            append("> ${queryInput.text}\n$evalRes")
                        }
                    }
                    "Network" -> onNetworkLogs().ifBlank { "No requests captured for this tab yet." }
                    "DOM" -> onHtml()
                    "Markdown" -> onMarkdown()
                    "Links" -> onLinks()
                    "Meta" -> onMetadata()
                    "Tables" -> onTables()
                    "Extract" -> onExtract(queryInput.text.toString())
                    else -> ""
                }
                outText.text = res.ifBlank { "(empty)" }
            }
        }

        runBtn.setOnClickListener { load(currentMode) }
        listOf("Inspect", "DOM", "Console", "Network", "Markdown", "Links", "Meta", "Tables", "Extract").forEach { mode ->
            tabsRow.addView(BrowserUiKit.actionChip(context, mode) { load(mode) }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    BrowserUiKit.dp(context, 38)
                ).apply { rightMargin = BrowserUiKit.dp(context, 6) }
            })
        }

        load(initialTab)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
