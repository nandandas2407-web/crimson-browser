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
import androidx.core.content.ContextCompat
import com.contextdev.bloodbrowser.R
import kotlin.math.max

/**
 * Hardware-accelerated viewport that renders frames painted directly by Blood Browser's
 * native rasterizer (`libblood_browser.so`) with smooth touch scrolling, fling physics,
 * pinch-to-zoom, tap, double-tap, and long-press input support.
 */
class BloodViewportView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onTap: ((cssX: Float, cssY: Float) -> Unit)? = null
    var onDoubleTap: ((cssX: Float, cssY: Float) -> Unit)? = null
    var onLongPress: ((cssX: Float, cssY: Float) -> Unit)? = null
    var onScrollEnd: ((scrollXCss: Float, scrollYCss: Float) -> Unit)? = null
    var onPullToRefresh: (() -> Unit)? = null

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

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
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
                if (scrollYCss <= 0.5f && distanceY < 0f) {
                    pendingPullOffset += -distanceY
                } else {
                    pendingPullOffset = 0f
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

    private fun screenToCss(sx: Float, sy: Float): Pair<Float, Float> {
        val eff = effectivePxPerCss()
        return (scrollXCss + sx / eff) to (scrollYCss + sy / eff)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        val handled = gestureDetector.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (pendingPullOffset > 120f * resources.displayMetrics.density) {
                pendingPullOffset = 0f
                onPullToRefresh?.invoke()
            } else {
                pendingPullOffset = 0f
                onScrollEnd?.invoke(scrollXCss, scrollYCss)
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
