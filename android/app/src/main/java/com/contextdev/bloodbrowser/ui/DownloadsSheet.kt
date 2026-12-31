package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserDb
import com.contextdev.bloodbrowser.data.DownloadEntry
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.io.File

object DownloadsSheet {
    fun show(
        context: Context,
        db: BrowserDb,
        onRetry: ((DownloadEntry) -> Unit)? = null,
        onTogglePause: ((DownloadEntry) -> Unit)? = null,
        onGrabMedia: (() -> Unit)? = null
    ) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 20))
        }
        root.addView(BrowserUiKit.header(context, "Downloads", "Videos, files & media · Private downloads stay hidden"))

        if (onGrabMedia != null) {
            val topActions = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
            }
            topActions.addView(BrowserUiKit.actionChip(context, "Grab video / media on this page") {
                dlg.dismiss()
                onGrabMedia()
            })
            root.addView(topActions)
        }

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
                    text = "No downloads yet. Downloaded files and screenshots appear here with progress, pause, retry, and open controls."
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
                    maxLines = 1
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                })
                val statusLower = d.status.lowercase()
                val progressMatch = Regex("(\\d{1,3})%").find(d.status)
                val progressPct = progressMatch?.groupValues?.get(1)?.toIntOrNull()
                    ?: if (statusLower.contains("complete") || statusLower.contains("saved")) 100 else 0
                row.addView(TextView(context).apply {
                    text = "${d.status} · ${formatSize(d.sizeBytes)} · ${d.mimeType}"
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                })
                if (progressPct in 0..99 || statusLower.contains("download") || statusLower.contains("pause")) {
                    row.addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                        max = 100
                        progress = progressPct.coerceIn(0, 100)
                        isIndeterminate = progressPct == 0 && statusLower.contains("download")
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            BrowserUiKit.dp(context, 6)
                        ).apply { topMargin = BrowserUiKit.dp(context, 6) }
                    })
                }
                val actions = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, BrowserUiKit.dp(context, 6), 0, 0)
                }
                val file = File(d.filePath)
                if (file.exists() && file.length() > 0) {
                    actions.addView(BrowserUiKit.actionChip(context, "Open") {
                        ShareUtil.openFile(context, file, d.mimeType)
                    })
                    actions.addView(BrowserUiKit.actionChip(context, "Share") {
                        ShareUtil.shareFile(context, file, d.mimeType)
                    })
                }
                if (onTogglePause != null && (statusLower.contains("download") || statusLower.contains("pause"))) {
                    val label = if (statusLower.contains("pause")) "Resume" else "Pause"
                    actions.addView(BrowserUiKit.actionChip(context, label) {
                        onTogglePause(d)
                        render()
                    })
                }
                if (onRetry != null && d.url.startsWith("http") && (statusLower.contains("fail") || statusLower.contains("cancel") || !file.exists())) {
                    actions.addView(BrowserUiKit.actionChip(context, "Retry") {
                        onRetry(d)
                        Toast.makeText(context, "Retrying ${d.fileName}…", Toast.LENGTH_SHORT).show()
                        dlg.dismiss()
                    })
                }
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
                BrowserUiKit.dp(context, 420)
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
