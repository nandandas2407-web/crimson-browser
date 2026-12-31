package com.contextdev.bloodbrowser.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserTab
import com.google.android.material.bottomsheet.BottomSheetDialog

object TabsSheet {
    fun show(
        context: Context,
        tabs: List<BrowserTab>,
        activeTabId: String,
        canUndoClose: Boolean,
        onSelect: (BrowserTab) -> Unit,
        onClose: (BrowserTab) -> Unit,
        onDuplicate: (BrowserTab) -> Unit,
        onSetGroup: (BrowserTab, String) -> Unit,
        onNewTab: (isPrivate: Boolean) -> Unit,
        onUndoClose: () -> Unit,
        onCloseAll: () -> Unit
    ) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 20))
        }
        val normalCount = tabs.count { !it.isPrivate }
        val privateCount = tabs.count { it.isPrivate }
        root.addView(BrowserUiKit.header(context, "Tabs", "$normalCount open · $privateCount private"))

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 10))
        }
        actions.addView(BrowserUiKit.actionChip(context, "+ Tab") { dlg.dismiss(); onNewTab(false) })
        actions.addView(BrowserUiKit.actionChip(context, "+ Private") { dlg.dismiss(); onNewTab(true) }.apply {
            (layoutParams as? LinearLayout.LayoutParams)?.leftMargin = BrowserUiKit.dp(context, 8)
        })
        if (canUndoClose) {
            actions.addView(BrowserUiKit.actionChip(context, "Undo") { dlg.dismiss(); onUndoClose() })
        }
        actions.addView(BrowserUiKit.actionChip(context, "Close all") { dlg.dismiss(); onCloseAll() })
        root.addView(actions)

        val searchBox = EditText(context).apply {
            hint = "Search tabs by title, URL, or group"
            background = BrowserUiKit.cardDrawable(context)
            setSingleLine(true)
            setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10))
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
            }
        }
        root.addView(searchBox)

        val groups = listOf("All", "Private") + tabs.map { it.groupName.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        var selectedGroup = "All"
        val chipScroll = android.widget.HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8))
        }
        val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        chipScroll.addView(chipRow)
        root.addView(chipScroll)

        val scroll = ScrollView(context)
        val grid = GridLayout(context).apply {
            columnCount = 2
            setPadding(BrowserUiKit.dp(context, 12), 0, BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 12))
        }
        val margin = BrowserUiKit.dp(context, 6)

        fun renderTabs() {
            grid.removeAllViews()
            val q = searchBox.text.toString().trim().lowercase()
            val filtered = tabs.filter { t ->
                val groupOk = when (selectedGroup) {
                    "All" -> true
                    "Private" -> t.isPrivate
                    else -> t.groupName.equals(selectedGroup, ignoreCase = true)
                }
                val qOk = q.isEmpty() ||
                    t.title.lowercase().contains(q) ||
                    t.url.lowercase().contains(q) ||
                    t.groupName.lowercase().contains(q)
                groupOk && qOk
            }
            filtered.forEach { tab ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = BrowserUiKit.cardDrawable(context, stroke = true).apply {
                    if (tab.isPrivate) setColor(Color.parseColor("#241E38"))
                    if (tab.id == activeTabId) {
                        setStroke(BrowserUiKit.dp(context, 2), ContextCompat.getColor(context, R.color.blood_red))
                    }
                }
                setPadding(BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 12))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = GridLayout.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(margin, margin, margin, margin)
                }
            }
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(TextView(context).apply {
                text = (if (tab.isPrivate) "Incognito · " else "") + tab.engine.label +
                    (if (tab.groupName.isNotBlank()) " · ${tab.groupName}" else "")
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                setTextColor(
                    if (tab.isPrivate) Color.parseColor("#C4B5FD")
                    else ContextCompat.getColor(context, R.color.blood_red)
                )
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            top.addView(TextView(context).apply {
                text = "✕"
                textSize = 14f
                setPadding(BrowserUiKit.dp(context, 6), 0, 0, 0)
                setTextColor(if (tab.isPrivate) Color.WHITE else ContextCompat.getColor(context, R.color.text_secondary))
                setOnClickListener { dlg.dismiss(); onClose(tab) }
            })
            card.addView(top)

            card.addView(TextView(context).apply {
                text = tab.title.ifBlank { "New tab" }
                textSize = 14f
                maxLines = 2
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (tab.isPrivate) Color.WHITE else ContextCompat.getColor(context, R.color.text_primary))
                setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 4))
            })
            card.addView(TextView(context).apply {
                text = tab.url.ifBlank { "blood://newtab" }
                textSize = 11f
                maxLines = 1
                setTextColor(if (tab.isPrivate) Color.parseColor("#CBD5E1") else ContextCompat.getColor(context, R.color.text_secondary))
            })
            card.setOnClickListener { dlg.dismiss(); onSelect(tab) }
            card.setOnLongClickListener {
                val opts = arrayOf("Duplicate tab", "Set tab group", "Close tab")
                AlertDialog.Builder(context)
                    .setTitle(tab.title.ifBlank { "Tab" })
                    .setItems(opts) { _, which ->
                        when (which) {
                            0 -> { dlg.dismiss(); onDuplicate(tab) }
                            1 -> {
                                val input = EditText(context).apply {
                                    hint = "Group name (e.g. Work, Reading)"
                                    setText(tab.groupName)
                                }
                                AlertDialog.Builder(context)
                                    .setTitle("Tab group")
                                    .setView(input)
                                    .setPositiveButton("Save") { _, _ ->
                                        onSetGroup(tab, input.text.toString().trim())
                                        dlg.dismiss()
                                    }
                                    .setNegativeButton("Cancel", null)
                                    .show()
                            }
                            2 -> { dlg.dismiss(); onClose(tab) }
                        }
                    }.show()
                true
            }
            grid.addView(card)
            }
        }
        groups.forEach { g ->
            chipRow.addView(BrowserUiKit.actionChip(context, g) {
                selectedGroup = g
                renderTabs()
            })
        }
        searchBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderTabs()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        renderTabs()
        scroll.addView(grid)
        root.addView(scroll)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
