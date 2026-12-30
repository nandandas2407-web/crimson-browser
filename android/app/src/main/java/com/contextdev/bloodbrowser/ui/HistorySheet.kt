package com.contextdev.bloodbrowser.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserDb
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object HistorySheet {
    fun show(context: Context, db: BrowserDb, onOpen: (String) -> Unit, onClearData: () -> Unit) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 20))
        }
        root.addView(BrowserUiKit.header(context, "History"))

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
        }
        val search = EditText(context).apply {
            hint = "Search history"
            background = BrowserUiKit.cardDrawable(context)
            setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10))
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = BrowserUiKit.dp(context, 8)
            }
        }
        bar.addView(search)
        bar.addView(BrowserUiKit.actionChip(context, "Clear") {
            AlertDialog.Builder(context)
                .setTitle("Clear browsing data")
                .setItems(arrayOf("Last hour", "Last 24 hours", "All history", "History + cookies + cache")) { _, w ->
                    when (w) {
                        0 -> db.clearHistory(System.currentTimeMillis() - 3_600_000L)
                        1 -> db.clearHistory(System.currentTimeMillis() - 86_400_000L)
                        2 -> db.clearHistory(0L)
                        3 -> { dlg.dismiss(); onClearData(); return@setItems }
                    }
                    dlg.dismiss()
                }.show()
        })
        root.addView(bar)

        val listHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), 0)
        }
        val dayFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

        fun render() {
            listHost.removeAllViews()
            val items = db.getHistory(search.text.toString(), 200)
            if (items.isEmpty()) {
                listHost.addView(TextView(context).apply {
                    text = "No browsing history."
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    setPadding(0, BrowserUiKit.dp(context, 24), 0, BrowserUiKit.dp(context, 24))
                })
                return
            }
            var lastDay = ""
            items.forEach { h ->
                val day = dayFmt.format(Date(h.visitedAt))
                if (day != lastDay) {
                    lastDay = day
                    listHost.addView(TextView(context).apply {
                        text = day
                        textSize = 12f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(ContextCompat.getColor(context, R.color.blood_red))
                        setPadding(BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 6))
                    })
                }
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = BrowserUiKit.cardDrawable(context)
                    setPadding(BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = BrowserUiKit.dp(context, 6) }
                }
                val info = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                info.addView(TextView(context).apply {
                    text = h.title
                    textSize = 14f
                    maxLines = 1
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                })
                info.addView(TextView(context).apply {
                    text = "${timeFmt.format(Date(h.visitedAt))} · ${h.url}"
                    textSize = 11f
                    maxLines = 1
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                })
                row.addView(info)
                row.addView(TextView(context).apply {
                    text = "✕"
                    textSize = 14f
                    setPadding(BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 4))
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    setOnClickListener { db.removeHistory(h.id); render() }
                })
                row.setOnClickListener { dlg.dismiss(); onOpen(h.url) }
                listHost.addView(row)
            }
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 400)
            )
        }
        scroll.addView(listHost)
        root.addView(scroll)

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render()
            override fun afterTextChanged(s: Editable?) = Unit
        })

        render()
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
