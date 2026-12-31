package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.contextdev.bloodbrowser.data.BrowserPrefs
import com.contextdev.bloodbrowser.data.BrowserTab
import com.contextdev.bloodbrowser.engine.AdBlocker
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * Dedicated Privacy & Safety Shield dashboard (inspired by Crimson Browser's security-first design).
 */
object PrivacySheet {
    fun show(
        context: Context,
        prefs: BrowserPrefs,
        tab: BrowserTab,
        onSettingsChanged: () -> Unit,
        onBurnAll: () -> Unit
    ) {
        val dlg = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#13111E"))
            setPadding(0, BrowserUiKit.dp(context, 10), 0, BrowserUiKit.dp(context, 22))
        }

        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(BrowserUiKit.dp(context, 20), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 20), BrowserUiKit.dp(context, 12))
        }
        titleRow.addView(TextView(context).apply {
            text = if (tab.isPrivate) "Private Shield" else "Crimson Shield"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        val host = AdBlocker.extractHost(tab.url)
        titleRow.addView(TextView(context).apply {
            text = if (tab.url.startsWith("https://")) "Encrypted HTTPS · ${host ?: "secure"}"
            else if (tab.url.isBlank()) "Protected · Ready to browse"
            else "Warning: Unencrypted HTTP · ${host ?: tab.url}"
            textSize = 12f
            setTextColor(
                if (tab.url.startsWith("http://")) Color.parseColor("#F59E0B")
                else Color.parseColor("#34D399")
            )
        })
        root.addView(titleRow)

        val statsCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E1B2E"))
                cornerRadius = BrowserUiKit.dp(context, 16).toFloat()
                setStroke(BrowserUiKit.dp(context, 1), Color.parseColor("#2E2A44"))
            }
            setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 12))
            }
        }
        fun metric(value: String, label: String, color: Int) {
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(context).apply {
                text = value
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setTextColor(color)
            })
            col.addView(TextView(context).apply {
                text = label
                textSize = 11f
                setTextColor(Color.parseColor("#94A3B8"))
            })
            statsCard.addView(col)
        }
        metric(prefs.totalBlocked.toString(), "Trackers blocked", Color.parseColor("#FF4D6A"))
        metric(prefs.httpsUpgrades.toString(), "HTTPS upgrades", Color.parseColor("#34D399"))
        metric(tab.blockedCount.toString(), "This tab", Color.WHITE)
        root.addView(statsCard)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 340)
            )
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BrowserUiKit.dp(context, 16), 0, BrowserUiKit.dp(context, 16), 0)
        }

        fun toggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1A1728"))
                    cornerRadius = BrowserUiKit.dp(context, 14).toFloat()
                }
                setPadding(BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10), BrowserUiKit.dp(context, 14), BrowserUiKit.dp(context, 10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = BrowserUiKit.dp(context, 8) }
            }
            val labels = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            labels.addView(TextView(context).apply {
                text = title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            labels.addView(TextView(context).apply {
                text = subtitle
                textSize = 11f
                setTextColor(Color.parseColor("#94A3B8"))
            })
            val sw = MaterialSwitch(context).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, v ->
                    onChange(v)
                    onSettingsChanged()
                }
            }
            row.addView(labels)
            row.addView(sw)
            list.addView(row)
        }

        toggleRow("HTTPS-First Mode", "Auto-upgrade http:// connections to HTTPS", prefs.httpsOnly) { prefs.httpsOnly = it }
        toggleRow(
            "Ad & Tracker Blocker (uBlock)",
            "${com.contextdev.bloodbrowser.engine.AdBlocker.totalRuleCount()} rules from gorhill/uBlock + cosmetic hiding",
            prefs.adBlockEnabled
        ) { prefs.adBlockEnabled = it }
        toggleRow("Safe Browsing Guard", "Warns on phishing, punycode, and risky downloads", prefs.safeBrowsingEnabled) { prefs.safeBrowsingEnabled = it }
        toggleRow("Block 3rd-Party Cookies", "Prevents cross-site tracking cookies", prefs.blockThirdPartyCookies) { prefs.blockThirdPartyCookies = it }
        toggleRow("Screenshot Block (FLAG_SECURE)", "Hides private tabs from screenshots & recents", prefs.blockPrivateScreenshots) { prefs.blockPrivateScreenshots = it }
        toggleRow("Do Not Track", "Sends DNT: 1 header on outgoing requests", prefs.doNotTrack) { prefs.doNotTrack = it }
        scroll.addView(list)
        root.addView(scroll)

        val burnBtn = MaterialButton(context).apply {
            text = "Burn Session & Clear All Data"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(ContextCompat.getColor(context, R.color.blood_red))
            cornerRadius = BrowserUiKit.dp(context, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                BrowserUiKit.dp(context, 48)
            ).apply {
                setMargins(BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 12), BrowserUiKit.dp(context, 16), 0)
            }
            setOnClickListener {
                dlg.dismiss()
                onBurnAll()
            }
        }
        root.addView(burnBtn)

        val reportBtn = BrowserUiKit.actionChip(context, "Share Privacy Report") {
            val report = "Crimson Browser Privacy Report\n" +
                "• Trackers blocked: ${prefs.totalBlocked}\n" +
                "• HTTPS upgrades: ${prefs.httpsUpgrades}\n" +
                "• Pages loaded: ${prefs.pagesLoaded}\n" +
                "• HTTPS-First: ${if (prefs.httpsOnly) "ON" else "OFF"}\n" +
                "• Safe Browsing Guard: ${if (prefs.safeBrowsingEnabled) "ON" else "OFF"}"
            ShareUtil.shareText(context, "Crimson Privacy Report", report)
        }
        reportBtn.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(BrowserUiKit.dp(context, 16), BrowserUiKit.dp(context, 8), BrowserUiKit.dp(context, 16), 0)
        }
        root.addView(reportBtn)

        dlg.setContentView(root)
        BrowserUiKit.applySheetInsets(dlg, root)
        dlg.show()
    }
}
