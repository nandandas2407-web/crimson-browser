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
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserDb
import com.google.android.material.bottomsheet.BottomSheetDialog

object BookmarksSheet {
    fun show(context: Context, db: BrowserDb, onOpen: (String) -> Unit) {
        val dlg = BottomSheetDialog(context)
        var readingOnly = false
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 20))
        }
        root.addView(BrowserUiKit.header(context, "Bookmarks & Reading List"))

        val search = EditText(context).apply {
            hint = "Search bookmarks"
            background = BrowserUiKit.cardDrawable(context)
            setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10))
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
            }
        }
        root.addView(search)

        val filterRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
        }
        val listHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), 0)
        }

        fun render() {
            listHost.removeAllViews()
            val items = db.getBookmarks(search.text.toString(), readingOnly)
            if (items.isEmpty()) {
                listHost.addView(TextView(context).apply {
                    text = if (readingOnly) "Reading list is empty." else "No bookmarks yet."
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    setPadding(0, BrowserUiKit.dp(context, 24), 0, BrowserUiKit.dp(context, 24))
                })
                return
            }
            items.forEach { b ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = BrowserUiKit.cardDrawable(context)
                    setPadding(BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = BrowserUiKit.dp(context, 8) }
                }
                val info = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                info.addView(TextView(context).apply {
                    text = b.title
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    maxLines = 1
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                })
                info.addView(TextView(context).apply {
                    text = "${b.folder} · ${b.url}"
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
                    setOnClickListener {
                        db.removeBookmark(b.id)
                        render()
                    }
                })
                row.setOnClickListener { dlg.dismiss(); onOpen(b.url) }
                listHost.addView(row)
            }
        }

        filterRow.addView(BrowserUiKit.actionChip(context, "All") { readingOnly = false; render() })
        filterRow.addView(BrowserUiKit.actionChip(context, "Reading list") { readingOnly = true; render() })
        filterRow.addView(BrowserUiKit.actionChip(context, "Export") {
            ShareUtil.shareText(context, "Blood Browser Bookmarks", db.exportBookmarksJson())
        })
        filterRow.addView(BrowserUiKit.actionChip(context, "Import") {
            val input = EditText(context).apply { hint = "Paste exported JSON" }
            AlertDialog.Builder(context)
                .setTitle("Import bookmarks JSON")
                .setView(input)
                .setPositiveButton("Import") { _, _ ->
                    try {
                        val n = db.importBookmarksJson(input.text.toString())
                        Toast.makeText(context, "Imported $n bookmarks", Toast.LENGTH_SHORT).show()
                        render()
                    } catch (e: Exception) {
                        Toast.makeText(context, "Invalid JSON: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        })
        root.addView(filterRow)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 380)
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
