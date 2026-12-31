package com.contextdev.bloodbrowser.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.OverScroller
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import kotlin.math.max

/** Pure coordinate helpers shared by touch dispatch, MCP clicks, and unit tests. */
object ViewportCoords {
    /**
     * Converts a screen-pixel point into viewport-relative CSS coordinates, matching
     * Blood's `web.hit_test` / `page.click_at` contract (`[0..view.w, 0..view.h]`).
     */
    fun screenToViewportCss(
        screenX: Float,
        screenY: Float,
        effectivePxPerCss: Float
    ): Pair<Float, Float> {
        val eff = effectivePxPerCss.coerceAtLeast(0.01f)
        return (screenX / eff).coerceAtLeast(0f) to (screenY / eff).coerceAtLeast(0f)
    }

    /**
     * Converts a screen-pixel point into document-relative CSS coordinates.
     */
    fun screenToDocumentCss(
        screenX: Float,
        screenY: Float,
        scrollXCss: Float,
        scrollYCss: Float,
        effectivePxPerCss: Float
    ): Pair<Float, Float> {
        val (vx, vy) = screenToViewportCss(screenX, screenY, effectivePxPerCss)
        return (scrollXCss + vx) to (scrollYCss + vy)
    }
}

/**
 * Hardware-accelerated viewport that renders frames painted directly by Blood Browser's
 * native rasterizer (`libblood_browser.so`) with smooth touch scrolling, fling physics,
 * pinch-to-zoom, tap, double-tap, long-press, and direct inline IME typing support.
 */
class BloodViewportView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    var onTap: ((viewportCssX: Float, viewportCssY: Float) -> Unit)? = null
    var onDoubleTap: ((viewportCssX: Float, viewportCssY: Float) -> Unit)? = null
    var onLongPress: ((viewportCssX: Float, viewportCssY: Float) -> Unit)? = null
    var onScrollEnd: ((scrollXCss: Float, scrollYCss: Float) -> Unit)? = null
    var onPullToRefresh: (() -> Unit)? = null
    /** Called when the soft keyboard commits text directly onto a focused Blood field. */
    var onTextCommit: ((text: String) -> Unit)? = null
    /** Called when the soft or hardware keyboard emits Backspace, Delete, Enter, arrows, etc. */
    var onKeyAction: ((key: String) -> Unit)? = null
    private var inlineEditingActive = false
    private var inlineInputTypeHint = "text"
    private var composingText = ""

    private var frameBitmap: Bitmap? = null
    private var frameScrollX = 0f
    private var frameScrollY = 0f
    private var docWidthCss = 390f
    private var docHeightCss = 760f
    private var scrollXCss = 0f
    private var scrollYCss = 0f
    private var zoomFactor = 1f
    private var renderScale = computeOptimalRenderScale()
    private var statusMessage: String? = null

    private fun computeOptimalRenderScale(): Float {
        val dm = resources.displayMetrics
        val base = dm.density.coerceIn(1.15f, 1.75f)
        val cssW = (dm.widthPixels / dm.density.coerceAtLeast(1f)).coerceAtLeast(320f)
        val cssH = (dm.heightPixels * 0.85f / dm.density.coerceAtLeast(1f)).coerceAtLeast(480f)
        val maxPixels = 1_400_000f
        val projected = (cssW * base) * (cssH * base)
        return if (projected > maxPixels) {
            (base * kotlin.math.sqrt(maxPixels / projected)).coerceAtLeast(1.0f)
        } else {
            base
        }
    }

    private val bgPaint = Paint().apply { color = ContextCompat.getColor(context, R.color.surface_bg) }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val scrollbarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 120, 130, 145) }
    private val msgPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            14f,
            resources.displayMetrics
        )
    }
    private val drawMatrix = Matrix()
    private val scroller = OverScroller(context)
    private var pendingPullOffset = 0f
    private var gestureStartedAtTop = false
    private val pullThresholdPx: Float get() = 140f * resources.displayMetrics.density

    private val pullBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface_card)
        setShadowLayer(12f, 0f, 4f, Color.argb(90, 0, 0, 0))
    }
    private val pullRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.blood_red)
        style = Paint.Style.STROKE
        strokeWidth = 3f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                gestureStartedAtTop = false
                pendingPullOffset = 0f
                zoomFactor = (zoomFactor * detector.scaleFactor).coerceIn(0.6f, 3.5f)
                clampScroll()
                invalidate()
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                if (!scroller.isFinished) scroller.abortAnimation()
                // Only allow pull-to-refresh when a fresh gesture BEGINS at the very top of the page.
                gestureStartedAtTop = scrollYCss <= 0.5f
                pendingPullOffset = 0f
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val (cx, cy) = screenToCss(e.x, e.y)
                onTap?.invoke(cx, cy)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val (cx, cy) = screenToCss(e.x, e.y)
                zoomFactor = if (zoomFactor > 1.25f) 1f else 1.75f
                clampScroll()
                onDoubleTap?.invoke(cx, cy)
                invalidate()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                val (cx, cy) = screenToCss(e.x, e.y)
                onLongPress?.invoke(cx, cy)
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                val eff = effectivePxPerCss()
                if (distanceY > 0.5f || scrollYCss > 0.5f) {
                    // User scrolled downward or away from top: never trigger refresh in this gesture.
                    gestureStartedAtTop = false
                    pendingPullOffset = 0f
                } else if (
                    gestureStartedAtTop &&
                    scrollYCss <= 0.5f &&
                    distanceY < 0f &&
                    kotlin.math.abs(distanceY) > kotlin.math.abs(distanceX) * 1.4f
                ) {
                    pendingPullOffset = (pendingPullOffset + -distanceY).coerceAtMost(pullThresholdPx * 1.35f)
                }
                scrollXCss += distanceX / eff
                scrollYCss += distanceY / eff
                clampScroll()
                invalidate()
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                // Cancel pull-to-refresh on fast fling gestures.
                pendingPullOffset = 0f
                gestureStartedAtTop = false
                val eff = effectivePxPerCss()
                val maxXPx = (maxScrollXCss() * eff).toInt()
                val maxYPx = (maxScrollYCss() * eff).toInt()
                scroller.fling(
                    (scrollXCss * eff).toInt(),
                    (scrollYCss * eff).toInt(),
                    (-velocityX).toInt(),
                    (-velocityY).toInt(),
                    0,
                    maxXPx,
                    0,
                    maxYPx
                )
                postInvalidateOnAnimation()
                return true
            }
        }
    )

    fun currentRenderScale(): Float = renderScale

    fun currentScroll(): Pair<Float, Float> = scrollXCss to scrollYCss

    fun viewportCssSize(): Pair<Float, Float> {
        val d = resources.displayMetrics.density.coerceAtLeast(1f)
        val w = (if (width > 0) width else resources.displayMetrics.widthPixels) / d
        val h = (if (height > 0) height else (resources.displayMetrics.heightPixels * 0.78f).toInt()) / d
        return w to h
    }

    fun setDarkBackground(dark: Boolean) {
        bgPaint.color = if (dark) Color.rgb(13, 17, 23) else ContextCompat.getColor(context, R.color.surface_bg)
        msgPaint.color = if (dark) Color.rgb(148, 163, 184) else ContextCompat.getColor(context, R.color.text_secondary)
        invalidate()
    }

    fun setStatusMessage(msg: String?) {
        statusMessage = msg
        invalidate()
    }

    fun clearFrame(dark: Boolean = false) {
        frameBitmap = null
        frameScrollX = 0f
        frameScrollY = 0f
        statusMessage = null
        setDarkBackground(dark)
    }

    fun setFrame(bitmap: Bitmap?, meta: BloodPageMeta, dark: Boolean) {
        frameBitmap?.let { if (it !== bitmap && !it.isRecycled) it.recycle() }
        frameBitmap = bitmap
        frameScrollX = meta.scrollX
        frameScrollY = meta.scrollY
        docWidthCss = max(meta.docW, meta.viewW.coerceAtLeast(1f))
        docHeightCss = max(meta.docH, meta.viewH.coerceAtLeast(1f))
        statusMessage = null
        bgPaint.color = if (dark) Color.rgb(15, 23, 42) else Color.WHITE
        clampScroll()
        invalidate()
    }

    fun resetScroll() {
        scrollXCss = 0f
        scrollYCss = 0f
        zoomFactor = 1f
        invalidate()
    }

    fun getSnapshot(): Bitmap? = frameBitmap

    private fun effectivePxPerCss(): Float =
        resources.displayMetrics.density.coerceAtLeast(1f) * zoomFactor

    private fun maxScrollXCss(): Float {
        val viewW = width / effectivePxPerCss()
        return max(0f, docWidthCss - viewW)
    }

    private fun maxScrollYCss(): Float {
        val viewH = height / effectivePxPerCss()
        return max(0f, docHeightCss - viewH)
    }

    private fun clampScroll() {
        scrollXCss = scrollXCss.coerceIn(0f, maxScrollXCss())
        scrollYCss = scrollYCss.coerceIn(0f, maxScrollYCss())
    }

    private fun screenToCss(sx: Float, sy: Float): Pair<Float, Float> =
        ViewportCoords.screenToViewportCss(sx, sy, effectivePxPerCss())

    fun beginInlineTextInput(inputTypeHint: String = "text") {
        inlineEditingActive = true
        inlineInputTypeHint = inputTypeHint.lowercase()
        composingText = ""
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.restartInput(this)
        imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    fun endInlineTextInput() {
        inlineEditingActive = false
        composingText = ""
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }

    fun isInlineEditing(): Boolean = inlineEditingActive

    override fun onCheckIsTextEditor(): Boolean = inlineEditingActive

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        if (!inlineEditingActive) return null
        outAttrs.inputType = when (inlineInputTypeHint) {
            "password" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            "email" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            "url" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            "number", "tel" -> InputType.TYPE_CLASS_NUMBER
            "search" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        outAttrs.imeOptions = if (inlineInputTypeHint == "search") {
            EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        } else {
            EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        return object : BaseInputConnection(this, false) {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val next = text?.toString().orEmpty()
                val common = composingText.commonPrefixWith(next).length
                val deletes = composingText.length - common
                repeat(deletes) { onKeyAction?.invoke("Backspace") }
                if (next.length > common) onTextCommit?.invoke(next.substring(common))
                composingText = next
                return true
            }

            override fun finishComposingText(): Boolean {
                composingText = ""
                return true
            }

            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val next = text?.toString().orEmpty()
                if (composingText.isNotEmpty()) {
                    val common = composingText.commonPrefixWith(next).length
                    val deletes = composingText.length - common
                    repeat(deletes) { onKeyAction?.invoke("Backspace") }
                    if (next.length > common) onTextCommit?.invoke(next.substring(common))
                    composingText = ""
                } else if (next.isNotEmpty()) {
                    if (next.contains('\n')) {
                        val parts = next.split('\n')
                        parts.forEachIndexed { idx, part ->
                            if (part.isNotEmpty()) onTextCommit?.invoke(part)
                            if (idx < parts.lastIndex) onKeyAction?.invoke("Enter")
                        }
                    } else {
                        onTextCommit?.invoke(next)
                    }
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                repeat(beforeLength.coerceAtLeast(0)) { onKeyAction?.invoke("Backspace") }
                repeat(afterLength.coerceAtLeast(0)) { onKeyAction?.invoke("Delete") }
                composingText = ""
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    handleAndroidKey(event)
                }
                return true
            }

            override fun performEditorAction(editorAction: Int): Boolean {
                if (editorAction == EditorInfo.IME_ACTION_GO ||
                    editorAction == EditorInfo.IME_ACTION_SEARCH ||
                    editorAction == EditorInfo.IME_ACTION_DONE ||
                    editorAction == EditorInfo.IME_ACTION_SEND
                ) {
                    composingText = ""
                    onKeyAction?.invoke("Enter")
                    return true
                }
                return super.performEditorAction(editorAction)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (inlineEditingActive && handleAndroidKey(event)) return true
        return super.onKeyDown(keyCode, event)
    }

    private fun handleAndroidKey(event: KeyEvent): Boolean {
        val mapped = when (event.keyCode) {
            KeyEvent.KEYCODE_DEL -> "Backspace"
            KeyEvent.KEYCODE_FORWARD_DEL -> "Delete"
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "Enter"
            KeyEvent.KEYCODE_TAB -> "Tab"
            KeyEvent.KEYCODE_ESCAPE -> "Escape"
            KeyEvent.KEYCODE_DPAD_LEFT -> "ArrowLeft"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "ArrowRight"
            KeyEvent.KEYCODE_DPAD_UP -> "ArrowUp"
            KeyEvent.KEYCODE_DPAD_DOWN -> "ArrowDown"
            KeyEvent.KEYCODE_MOVE_HOME -> "Home"
            KeyEvent.KEYCODE_MOVE_END -> "End"
            else -> null
        }
        if (mapped != null) {
            composingText = ""
            onKeyAction?.invoke(mapped)
            return true
        }
        val unicode = event.unicodeChar
        if (unicode > 0 && !event.isCtrlPressed && !event.isAltPressed) {
            onTextCommit?.invoke(String(Character.toChars(unicode)))
            return true
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        val handled = gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_UP -> {
                if (gestureStartedAtTop && pendingPullOffset >= pullThresholdPx && scrollYCss <= 0.5f) {
                    pendingPullOffset = 0f
                    gestureStartedAtTop = false
                    invalidate()
                    onPullToRefresh?.invoke()
                } else {
                    pendingPullOffset = 0f
                    gestureStartedAtTop = false
                    invalidate()
                    onScrollEnd?.invoke(scrollXCss, scrollYCss)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pendingPullOffset = 0f
                gestureStartedAtTop = false
                invalidate()
            }
        }
        return handled || super.onTouchEvent(event)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            val eff = effectivePxPerCss()
            scrollXCss = scroller.currX / eff
            scrollYCss = scroller.currY / eff
            clampScroll()
            postInvalidateOnAnimation()
            if (scroller.isFinished) {
                onScrollEnd?.invoke(scrollXCss, scrollYCss)
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        clampScroll()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val bmp = frameBitmap
        if (bmp != null && !bmp.isRecycled) {
            val eff = effectivePxPerCss()
            val scaleRatio = eff / renderScale
            val dx = (frameScrollX - scrollXCss) * eff
            val dy = (frameScrollY - scrollYCss) * eff
            drawMatrix.reset()
            drawMatrix.postScale(scaleRatio, scaleRatio)
            drawMatrix.postTranslate(dx, dy)
            canvas.drawBitmap(bmp, drawMatrix, bitmapPaint)
        } else if (!statusMessage.isNullOrBlank()) {
            val padPx = (28f * resources.displayMetrics.density).toInt()
            val textW = (width - padPx * 2).coerceAtLeast(120)
            val msg = statusMessage!!
            val layout = StaticLayout.Builder
                .obtain(msg, 0, msg.length, msgPaint, textW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.25f)
                .build()
            canvas.save()
            canvas.translate(padPx.toFloat(), ((height - layout.height) / 2f).coerceAtLeast(padPx.toFloat()))
            layout.draw(canvas)
            canvas.restore()
        }

        // Pull-to-refresh visual indicator pill (only visible during intentional top pull)
        if (gestureStartedAtTop && pendingPullOffset > 12f * resources.displayMetrics.density) {
            val d = resources.displayMetrics.density
            val progress = (pendingPullOffset / pullThresholdPx).coerceIn(0f, 1f)
            val cx = width / 2f
            val cy = (20f * d + pendingPullOffset * 0.42f).coerceAtMost(84f * d)
            val radius = 19f * d
            canvas.drawCircle(cx, cy, radius, pullBgPaint)
            val arcR = 10f * d
            pullRingPaint.color = if (progress >= 1f) {
                ContextCompat.getColor(context, R.color.blood_red)
            } else {
                ContextCompat.getColor(context, R.color.text_secondary)
            }
            canvas.drawArc(
                cx - arcR, cy - arcR, cx + arcR, cy + arcR,
                -90f, progress * 310f, false, pullRingPaint
            )
        }

        // Scrollbar indicator
        val viewHCss = height / effectivePxPerCss()
        if (docHeightCss > viewHCss + 8f) {
            val thumbFrac = (viewHCss / docHeightCss).coerceIn(0.06f, 0.9f)
            val thumbH = (height * thumbFrac).coerceAtLeast(36f)
            val progress = (scrollYCss / maxScrollYCss().coerceAtLeast(1f)).coerceIn(0f, 1f)
            val top = progress * (height - thumbH)
            val barW = 4f * resources.displayMetrics.density
            canvas.drawRoundRect(
                width - barW - 4f,
                top,
                width - 4f,
                top + thumbH,
                barW,
                barW,
                scrollbarPaint
            )
        }
    }
}
