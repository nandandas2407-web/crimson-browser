package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserDb
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.io.File

object DownloadsSheet {
    fun show(context: Context, db: BrowserDb) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 20))
        }
        root.addView(BrowserUiKit.header(context, "Downloads"))

        val listHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), 0)
        }

        fun formatSize(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        }

        fun render() {
            listHost.removeAllViews()
            val items = db.getDownloads()
            if (items.isEmpty()) {
                listHost.addView(TextView(context).apply {
                    text = "No downloads yet. Save a PDF, screenshot, or download a file to see it here."
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    setPadding(0, BrowserUiKit.dp(context, 24), 0, BrowserUiKit.dp(context, 24))
                })
                return
            }
            items.forEach { d ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = BrowserUiKit.cardDrawable(context)
                    setPadding(BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = BrowserUiKit.dp(context, 8) }
                }
                row.addView(TextView(context).apply {
                    text = d.fileName
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                })
                row.addView(TextView(context).apply {
                    text = "${d.status} · ${formatSize(d.sizeBytes)} · ${d.mimeType}"
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                })
                val actions = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, BrowserUiKit.dp(context, 6), 0, 0)
                }
                val file = File(d.filePath)
                actions.addView(BrowserUiKit.actionChip(context, "Open") {
                    if (file.exists()) ShareUtil.openFile(context, file, d.mimeType)
                })
                actions.addView(BrowserUiKit.actionChip(context, "Share") {
                    if (file.exists()) ShareUtil.shareFile(context, file, d.mimeType)
                })
                actions.addView(BrowserUiKit.actionChip(context, "Delete") {
                    if (file.exists()) file.delete()
                    db.removeDownload(d.id)
                    render()
                })
                row.addView(actions)
                listHost.addView(row)
            }
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 380)
            )
        }
        scroll.addView(listHost)
        root.addView(scroll)

        render()
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
