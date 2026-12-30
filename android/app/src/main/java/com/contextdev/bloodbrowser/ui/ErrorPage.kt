package com.contextdev.bloodbrowser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import com.google.android.material.button.MaterialButton

data class BrowserErrorModel(
    val code: String,
    val title: String,
    val description: String,
    val url: String,
    val details: String,
    val suggestWebView: Boolean = false
)

/**
 * Pure-Kotlin error classifier shared by both Blood native engine and System WebView,
 * plus the built-in `blood://404` default not-found route.
 */
object ErrorPageMapper {

    fun notFound(
        url: String,
        engine: String = "Crimson",
        extraDetails: String = ""
    ): BrowserErrorModel {
        val details = buildString {
            append("Status: 404 Not Found\n")
            append("Engine: ").append(engine).append('\n')
            append("URL: ").append(url)
            if (extraDetails.isNotBlank()) {
                append("\n\n").append(extraDetails.trim())
            }
        }
        return BrowserErrorModel(
            code = "404",
            title = "Page not found",
            description = "The page you tried to open does not exist, may have been moved, or the address might have a typo.",
            url = url,
            details = details,
            suggestWebView = false
        )
    }

    fun fromHttpStatus(
        url: String,
        status: Int,
        engine: String,
        extraDetails: String = ""
    ): BrowserErrorModel {
        val (title, description) = when (status) {
            404 -> return notFound(url, engine, extraDetails)
            401 -> "Sign-in required" to "This page requires authentication before it can be displayed."
            403 -> "Access denied" to "The server refused permission to view this page."
            408 -> "Request timed out" to "The server took too long to respond. Try reloading the page."
            429 -> "Too many requests" to "This site temporarily limited requests from your device. Please wait a moment and retry."
            410 -> "Page permanently removed" to "The resource at this address is no longer available."
            in 500..599 -> "Server error" to "The website encountered an unexpected problem while handling your request."
            else -> "Couldn't load page" to "The server responded with HTTP status $status."
        }
        val details = buildString {
            append("Status: HTTP ").append(status).append('\n')
            append("Engine: ").append(engine).append('\n')
            append("URL: ").append(url)
            if (extraDetails.isNotBlank()) {
                append("\n\n").append(extraDetails.trim())
            }
        }
        return BrowserErrorModel(
            code = status.toString(),
            title = title,
            description = description,
            url = url,
            details = details,
            suggestWebView = engine.equals("Blood", ignoreCase = true) && (status == 403 || status == 429)
        )
    }

    fun fromBloodMeta(
        url: String,
        error: String,
        errorKind: String,
        status: Int = 0,
        stderr: String = "",
        dnsServers: List<String> = emptyList()
    ): BrowserErrorModel {
        val lower = "$errorKind $error".lowercase()
        val extra = buildString {
            append("Engine: Blood native (arm64)\n")
            if (status > 0) append("HTTP status: ").append(status).append('\n')
            if (errorKind.isNotBlank()) append("Error kind: ").append(errorKind).append('\n')
            if (dnsServers.isNotEmpty()) append("DNS servers: ").append(dnsServers.joinToString(", ")).append('\n')
            if (error.isNotBlank()) append("Message: ").append(error.trim()).append('\n')
            if (stderr.isNotBlank()) append("\nWorker stderr:\n").append(stderr.trim())
        }.trim()

        if (status == 404) return notFound(url, "Blood native", extra)
        if (status >= 400) return fromHttpStatus(url, status, "Blood native", extra)

        return when {
            lower.contains("dns") || lower.contains("resolve") || lower.contains("nxdomain") ||
                lower.contains("no such host") || lower.contains("name") && lower.contains("lookup") ->
                BrowserErrorModel(
                    code = "DNS",
                    title = "Site address not found",
                    description = "Crimson couldn't resolve this domain name. Check the spelling, your internet connection, or try opening the page in WebView.",
                    url = url,
                    details = extra,
                    suggestWebView = true
                )

            lower.contains("tls") || lower.contains("ssl") || lower.contains("cert") || lower.contains("handshake") ->
                BrowserErrorModel(
                    code = "TLS",
                    title = "Secure connection failed",
                    description = "Blood's native TLS stack couldn't verify a secure connection to this site. You can retry or switch this tab to System WebView.",
                    url = url,
                    details = extra,
                    suggestWebView = true
                )

            lower.contains("timeout") || lower.contains("timed out") ->
                BrowserErrorModel(
                    code = "TIMEOUT",
                    title = "Connection timed out",
                    description = "The website took too long to respond. Your network may be slow or the site may be busy.",
                    url = url,
                    details = extra,
                    suggestWebView = true
                )

            lower.contains("offline") || lower.contains("unreachable") || lower.contains("network is down") ||
                lower.contains("no route") ->
                BrowserErrorModel(
                    code = "OFFLINE",
                    title = "You appear to be offline",
                    description = "Check your Wi-Fi or mobile data connection, then tap Retry.",
                    url = url,
                    details = extra,
                    suggestWebView = false
                )

            errorKind == "crashed" || errorKind == "unavailable" || lower.contains("worker exited") ->
                BrowserErrorModel(
                    code = "ENGINE",
                    title = "Blood engine restarted",
                    description = "The isolated tab process stopped before finishing this page. Retry with Blood or switch this tab to System WebView.",
                    url = url,
                    details = extra,
                    suggestWebView = true
                )

            else ->
                BrowserErrorModel(
                    code = "ERR",
                    title = "Couldn't load this page",
                    description = error.ifBlank {
                        "Blood couldn't finish loading this page. Try again or switch this tab to System WebView."
                    },
                    url = url,
                    details = extra,
                    suggestWebView = true
                )
        }
    }

    fun fromWebViewError(url: String, errorCode: Int, description: String): BrowserErrorModel {
        val details = buildString {
            append("Engine: System WebView\n")
            append("Error code: ").append(errorCode).append('\n')
            append("Description: ").append(description.ifBlank { "Unknown error" }).append('\n')
            append("URL: ").append(url)
        }
        return when (errorCode) {
            -2 -> // WebViewClient.ERROR_HOST_LOOKUP
                BrowserErrorModel(
                    code = "DNS",
                    title = "Site address not found",
                    description = "Check the web address for typos or make sure your device is connected to the internet.",
                    url = url,
                    details = details
                )
            -6, -7 -> // ERROR_CONNECT, ERROR_IO
                BrowserErrorModel(
                    code = "OFFLINE",
                    title = "Can't reach this site",
                    description = "The connection was refused or interrupted. Check your network and try again.",
                    url = url,
                    details = details
                )
            -8 -> // ERROR_TIMEOUT
                BrowserErrorModel(
                    code = "TIMEOUT",
                    title = "Connection timed out",
                    description = "The server took too long to respond. Try reloading the page.",
                    url = url,
                    details = details
                )
            -11 -> // ERROR_FAILED_SSL_HANDSHAKE
                BrowserErrorModel(
                    code = "TLS",
                    title = "Secure connection failed",
                    description = "A trusted HTTPS connection couldn't be established with this server.",
                    url = url,
                    details = details
                )
            else ->
                BrowserErrorModel(
                    code = "ERR",
                    title = "Couldn't load this page",
                    description = description.ifBlank { "The page couldn't be loaded." },
                    url = url,
                    details = details
                )
        }
    }
}

data class ErrorPageActions(
    val onRetry: () -> Unit,
    val onOpenInWebView: () -> Unit,
    val onGoBack: () -> Unit,
    val onSearchInstead: () -> Unit,
    val onGoHome: () -> Unit
)

object ErrorPageView {

    fun build(
        context: Context,
        model: BrowserErrorModel,
        canGoBack: Boolean,
        isPrivate: Boolean,
        actions: ErrorPageActions
    ): View {
        val bgColor = if (isPrivate) ContextCompat.getColor(context, R.color.surface_private)
        else ContextCompat.getColor(context, R.color.surface_bg)
        val primaryText = if (isPrivate) Color.WHITE
        else ContextCompat.getColor(context, R.color.text_primary)
        val secondaryText = if (isPrivate) Color.parseColor("#A5B4FC")
        else ContextCompat.getColor(context, R.color.text_secondary)
        val red = ContextCompat.getColor(context, R.color.blood_red)
        val redSoft = if (isPrivate) Color.parseColor("#3B0D19")
        else ContextCompat.getColor(context, R.color.blood_red_soft)
        val cardColor = if (isPrivate) Color.parseColor("#1E1B2E")
        else ContextCompat.getColor(context, R.color.surface_card)
        val dividerColor = if (isPrivate) Color.parseColor("#312E4F")
        else ContextCompat.getColor(context, R.color.divider)

        val scroll = ScrollView(context).apply {
            setBackgroundColor(bgColor)
            isFillViewport = true
        }

        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(
                BrowserUiKit.dp(context, 24),
                BrowserUiKit.dp(context, 32),
                BrowserUiKit.dp(context, 24),
                BrowserUiKit.dp(context, 32)
            )
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val maxW = BrowserUiKit.dp(context, 520)
            val screenW = context.resources.displayMetrics.widthPixels
            val cardW = (screenW - BrowserUiKit.dp(context, 48)).coerceAtMost(maxW)
            layoutParams = LinearLayout.LayoutParams(cardW, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        // Large display code badge
        val badge = TextView(context).apply {
            text = model.code
            textSize = if (model.code.length <= 3) 40f else 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(red)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(redSoft)
                cornerRadius = BrowserUiKit.dp(context, 20).toFloat()
            }
            setPadding(
                BrowserUiKit.dp(context, 28),
                BrowserUiKit.dp(context, 12),
                BrowserUiKit.dp(context, 28),
                BrowserUiKit.dp(context, 12)
            )
        }
        card.addView(badge)

        card.addView(TextView(context).apply {
            text = model.title
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(primaryText)
            gravity = Gravity.CENTER
            setPadding(0, BrowserUiKit.dp(context, 18), 0, BrowserUiKit.dp(context, 8))
        })

        card.addView(TextView(context).apply {
            text = model.description
            textSize = 14f
            setTextColor(secondaryText)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.35f)
            setPadding(BrowserUiKit.dp(context, 8), 0, BrowserUiKit.dp(context, 8), BrowserUiKit.dp(context, 16))
        })

        if (model.url.isNotBlank()) {
            card.addView(TextView(context).apply {
                text = model.url
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(primaryText)
                setTextIsSelectable(true)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.MIDDLE
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = BrowserUiKit.dp(context, 12).toFloat()
                    setStroke(BrowserUiKit.dp(context, 1), dividerColor)
                }
                setPadding(
                    BrowserUiKit.dp(context, 14),
                    BrowserUiKit.dp(context, 10),
                    BrowserUiKit.dp(context, 14),
                    BrowserUiKit.dp(context, 10)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = BrowserUiKit.dp(context, 20)
                }
            })
        }

        // Primary action row
        val primaryRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = BrowserUiKit.dp(context, 10)
            }
        }

        primaryRow.addView(MaterialButton(context).apply {
            text = "Retry"
            isAllCaps = false
            setBackgroundColor(red)
            setTextColor(Color.WHITE)
            cornerRadius = BrowserUiKit.dp(context, 12)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                BrowserUiKit.dp(context, 46)
            ).apply {
                rightMargin = if (model.suggestWebView) BrowserUiKit.dp(context, 10) else 0
            }
            setOnClickListener { actions.onRetry() }
        })

        if (model.suggestWebView) {
            primaryRow.addView(
                MaterialButton(
                    context,
                    null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle
                ).apply {
                    text = "Open in WebView"
                    isAllCaps = false
                    setTextColor(red)
                    cornerRadius = BrowserUiKit.dp(context, 12)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        BrowserUiKit.dp(context, 46)
                    )
                    setOnClickListener { actions.onOpenInWebView() }
                }
            )
        }
        card.addView(primaryRow)

        // Secondary navigation chips
        val navRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = BrowserUiKit.dp(context, 18)
            }
        }
        fun smallAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
            navRow.addView(TextView(context).apply {
                text = label
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                alpha = if (enabled) 1f else 0.4f
                isEnabled = enabled
                setTextColor(secondaryText)
                setPadding(
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 8),
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 8)
                )
                setOnClickListener { onClick() }
            })
        }
        smallAction("Go back", canGoBack, actions.onGoBack)
        smallAction("Search instead", model.url.isNotBlank(), actions.onSearchInstead)
        smallAction("Home", true, actions.onGoHome)
        card.addView(navRow)

        // Collapsible technical details
        if (model.details.isNotBlank()) {
            val detailsBox = TextView(context).apply {
                text = model.details
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(secondaryText)
                setTextIsSelectable(true)
                visibility = View.GONE
                background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = BrowserUiKit.dp(context, 12).toFloat()
                    setStroke(BrowserUiKit.dp(context, 1), dividerColor)
                }
                setPadding(
                    BrowserUiKit.dp(context, 14),
                    BrowserUiKit.dp(context, 12),
                    BrowserUiKit.dp(context, 14),
                    BrowserUiKit.dp(context, 12)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = BrowserUiKit.dp(context, 8)
                }
            }
            val toggle = TextView(context).apply {
                text = "Technical details ▸"
                textSize = 12f
                setTextColor(secondaryText)
                setPadding(
                    BrowserUiKit.dp(context, 8),
                    BrowserUiKit.dp(context, 6),
                    BrowserUiKit.dp(context, 8),
                    BrowserUiKit.dp(context, 6)
                )
                setOnClickListener {
                    val show = detailsBox.visibility != View.VISIBLE
                    detailsBox.visibility = if (show) View.VISIBLE else View.GONE
                    text = if (show) "Technical details ▾" else "Technical details ▸"
                }
            }
            card.addView(toggle)
            card.addView(detailsBox)
        }

        card.addView(TextView(context).apply {
            text = "Crimson Browser · Default error page · github.com/nandandas2407-web"
            textSize = 11f
            setTextColor(secondaryText)
            alpha = 0.7f
            setPadding(0, BrowserUiKit.dp(context, 24), 0, 0)
        })

        outer.addView(card)
        scroll.addView(outer)
        return scroll
    }
}
