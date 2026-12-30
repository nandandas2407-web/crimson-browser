package com.contextdev.bloodbrowser.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.CrimsonExtension
import com.contextdev.bloodbrowser.data.ExtensionEngine
import com.contextdev.bloodbrowser.data.ExtensionStore
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * Full Chrome/Mozilla-style Extensions Manager with:
 * - 4 pre-installed working extensions (toggleable live)
 * - Upload / Install `.json`, `.js`, or `.user.js` extension file
 * - Paste-to-install JSON manifest editor
 * - Built-in "Create Extension Guide" sheet with copyable AI Agent prompt
 */
object ExtensionsSheet {

    fun show(
        context: Context,
        store: ExtensionStore,
        onUploadExtensionFile: () -> Unit,
        onExtensionsChanged: () -> Unit
    ) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 18))
        }
        val activeCount = store.list().count { it.enabled }
        val subtitleView = TextView(context)
        root.addView(BrowserUiKit.header(context, "Extensions", "$activeCount active · Chrome / Blood compatible"))

        // Action bar: + Upload, Paste JSON, AI Guide
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 10))
        }
        actions.addView(MaterialButton(context).apply {
            text = "+ Upload"
            isAllCaps = false
            textSize = 12f
            cornerRadius = BrowserUiKit.dp(context, 12)
            setBackgroundColor(ContextCompat.getColor(context, R.color.blood_red))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 42), 1f).apply {
                rightMargin = BrowserUiKit.dp(context, 6)
            }
            setOnClickListener {
                dlg.dismiss()
                onUploadExtensionFile()
            }
        })
        actions.addView(BrowserUiKit.actionChip(context, "Paste JSON") {
            showPasteInstaller(context, store, onExtensionsChanged) { dlg.dismiss(); show(context, store, onUploadExtensionFile, onExtensionsChanged) }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 42), 1f).apply {
                rightMargin = BrowserUiKit.dp(context, 6)
            }
        })
        actions.addView(BrowserUiKit.actionChip(context, "AI Guide") {
            showGuideSheet(context)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 42), 1f)
        })
        root.addView(actions)
        root.addView(subtitleView.apply { visibility = android.view.View.GONE })

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 460)
            )
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 12))
        }

        fun render() {
            list.removeAllViews()
            store.list().forEach { ext ->
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = BrowserUiKit.cardDrawable(context)
                    elevation = BrowserUiKit.dp(context, 3).toFloat()
                    setPadding(
                        BrowserUiKit.dp(context, 14),
                        BrowserUiKit.dp(context, 12),
                        BrowserUiKit.dp(context, 14),
                        BrowserUiKit.dp(context, 12)
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = BrowserUiKit.dp(context, 10) }
                }
                val topRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                topRow.addView(ImageView(context).apply {
                    setImageResource(ExtensionEngine.iconForKey(ext.iconKey))
                    val sz = BrowserUiKit.dp(context, 40)
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                        rightMargin = BrowserUiKit.dp(context, 12)
                    }
                })
                val titleCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                titleCol.addView(TextView(context).apply {
                    text = ext.name
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                })
                titleCol.addView(TextView(context).apply {
                    text = "v${ext.version} · ${ext.author}" + (if (ext.builtIn) " · Built-in" else " · Custom")
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                })
                topRow.addView(titleCol)
                topRow.addView(MaterialSwitch(context).apply {
                    isChecked = ext.enabled
                    setOnCheckedChangeListener { _, checked ->
                        store.setEnabled(ext.id, checked)
                        onExtensionsChanged()
                        Toast.makeText(
                            context,
                            "${ext.name} ${if (checked) "enabled" else "disabled"}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                })
                card.addView(topRow)

                card.addView(TextView(context).apply {
                    text = ext.description
                    textSize = 12f
                    setLineSpacing(0f, 1.3f)
                    setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    setPadding(0, BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 8))
                })

                val metaRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                metaRow.addView(TextView(context).apply {
                    text = "Perms: ${ext.permissions.joinToString(", ")} · Match: ${ext.matches.joinToString(", ")}"
                    textSize = 10f
                    setTextColor(ContextCompat.getColor(context, R.color.blood_red))
                    background = GradientDrawable().apply {
                        setColor(ContextCompat.getColor(context, R.color.blood_red_soft))
                        cornerRadius = 999f
                    }
                    setPadding(BrowserUiKit.dp(context, 9), BrowserUiKit.dp(context, 3), BrowserUiKit.dp(context, 9), BrowserUiKit.dp(context, 3))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                metaRow.addView(TextView(context).apply {
                    text = "Inspect"
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                    setPadding(BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 4), BrowserUiKit.dp(context, 4))
                    setOnClickListener { showExtensionDetails(context, ext) }
                })
                if (!ext.builtIn) {
                    metaRow.addView(TextView(context).apply {
                        text = "Remove"
                        textSize = 11f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor("#EF4444"))
                        setPadding(BrowserUiKit.dp(context, 8), BrowserUiKit.dp(context, 4), 0, BrowserUiKit.dp(context, 4))
                        setOnClickListener {
                            store.remove(ext.id)
                            onExtensionsChanged()
                            render()
                        }
                    })
                }
                card.addView(metaRow)
                list.addView(card)
            }

            // Build-your-own CTA banner at bottom
            val guideCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = BrowserUiKit.cardDrawable(context)
                elevation = BrowserUiKit.dp(context, 2).toFloat()
                setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14))
                setOnClickListener { showGuideSheet(context) }
            }
            guideCard.addView(TextView(context).apply {
                text = "Build a Crimson / Blood Extension with AI"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.blood_red))
            })
            guideCard.addView(TextView(context).apply {
                text = "Tap to open the full developer guide, manifest schema, and a one-tap copyable prompt you can give directly to any AI agent."
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                setPadding(0, BrowserUiKit.dp(context, 4), 0, 0)
            })
            list.addView(guideCard)
        }

        render()
        scroll.addView(list)
        root.addView(scroll)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }

    private fun showExtensionDetails(context: Context, ext: CrimsonExtension) {
        val code = buildString {
            append("ID: ${ext.id}\n")
            append("Version: ${ext.version}\n")
            append("Run at: ${ext.runAt}\n")
            append("Matches: ${ext.matches.joinToString(", ")}\n")
            append("Permissions: ${ext.permissions.joinToString(", ")}\n")
            if (ext.blockHosts.isNotEmpty()) append("Block hosts: ${ext.blockHosts.joinToString(", ")}\n")
            if (ext.css.isNotBlank()) append("\n--- CSS ---\n${ext.css}\n")
            if (ext.js.isNotBlank()) append("\n--- JS ---\n${ext.js}\n")
        }
        val tv = TextView(context).apply {
            text = code
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
            setPadding(BrowserUiKit.dp(context, 18), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 18), BrowserUiKit.dp(context, 12))
        }
        AlertDialog.Builder(context)
            .setTitle(ext.name)
            .setView(ScrollView(context).apply { addView(tv) })
            .setPositiveButton("Copy code") { _, _ ->
                ShareUtil.copyToClipboard(context, ext.name, code)
                Toast.makeText(context, "Copied extension source", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showPasteInstaller(
        context: Context,
        store: ExtensionStore,
        onChanged: () -> Unit,
        onInstalled: () -> Unit
    ) {
        val input = EditText(context).apply {
            hint = "Paste Crimson Extension JSON or .user.js code"
            setText(ExtensionEngine.MANIFEST_TEMPLATE)
            typeface = Typeface.MONOSPACE
            textSize = 11f
            minLines = 10
            gravity = Gravity.TOP or Gravity.START
        }
        AlertDialog.Builder(context)
            .setTitle("Install Extension from Code")
            .setView(input)
            .setPositiveButton("Install") { _, _ ->
                val ext = ExtensionEngine.parseImport(input.text.toString())
                if (ext != null) {
                    store.install(ext)
                    onChanged()
                    Toast.makeText(context, "Installed: ${ext.name}", Toast.LENGTH_SHORT).show()
                    onInstalled()
                } else {
                    Toast.makeText(context, "Invalid JSON manifest or script", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showGuideSheet(context: Context) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.surface_bg))
            setPadding(0, BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 20))
        }
        root.addView(BrowserUiKit.header(context, "Extension Developer Guide", "Copy and hand straight to any AI coding agent"))

        val copyRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 10))
        }
        copyRow.addView(MaterialButton(context).apply {
            text = "Copy AI Agent Prompt"
            isAllCaps = false
            textSize = 12f
            cornerRadius = BrowserUiKit.dp(context, 12)
            setBackgroundColor(ContextCompat.getColor(context, R.color.blood_red))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 44), 1f).apply {
                rightMargin = BrowserUiKit.dp(context, 8)
            }
            setOnClickListener {
                ShareUtil.copyToClipboard(context, "Crimson Extension AI Prompt", ExtensionEngine.AI_AGENT_GUIDE_PROMPT)
                Toast.makeText(context, "Copied full AI Agent prompt!", Toast.LENGTH_SHORT).show()
            }
        })
        copyRow.addView(BrowserUiKit.actionChip(context, "Copy Template") {
            ShareUtil.copyToClipboard(context, "Crimson Extension Manifest", ExtensionEngine.MANIFEST_TEMPLATE)
            Toast.makeText(context, "Copied manifest template!", Toast.LENGTH_SHORT).show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, BrowserUiKit.dp(context, 44), 1f)
        })
        root.addView(copyRow)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 430)
            )
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), 0)
        }
        val box = TextView(context).apply {
            background = BrowserUiKit.cardDrawable(context)
            setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 14))
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setLineSpacing(0f, 1.3f)
            setTextIsSelectable(true)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            text = ExtensionEngine.AI_AGENT_GUIDE_PROMPT + "\n\n--- STARTER TEMPLATE ---\n\n" + ExtensionEngine.MANIFEST_TEMPLATE
        }
        scroll.addView(box)
        root.addView(scroll)
        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
