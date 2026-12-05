package com.glowcall.lightoverlay.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.glowcall.lightoverlay.model.OverlayConfig
import com.glowcall.lightoverlay.model.OverlayMode
import com.glowcall.lightoverlay.util.ColorMath
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Renders the video-call light overlay (Ring Frame, Studio Top Bar, or Full Soft Tint).
 * Uses a cached quarter-resolution offscreen bitmap for ring/top-bar feathering so
 * redraws stay allocation-free and smooth over live video calls.
 */
class ScreenLightView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var config: OverlayConfig = OverlayConfig()
    private var lightActive: Boolean = true

    private var cachedBitmap: Bitmap? = null
    private var lastRenderKey: RenderKey? = null

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destRect = Rect()

    private data class RenderKey(
        val width: Int,
        val height: Int,
        val mode: OverlayMode,
        val colorWithAlpha: Int,
        val thicknessDp: Float,
        val softness: Float
    )

    init {
        setWillNotDraw(false)
    }

    fun updateState(newConfig: OverlayConfig, active: Boolean) {
        if (config == newConfig && lightActive == active) return
        config = newConfig
        lightActive = active
        visibility = if (active) VISIBLE else GONE
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) {
            recycleCache()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        recycleCache()
    }

    private fun recycleCache() {
        cachedBitmap?.recycle()
        cachedBitmap = null
        lastRenderKey = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!lightActive || width <= 0 || height <= 0) return

        val rgb = config.resolvedRgb()
        val alpha = config.effectiveAlpha()
        val colorWithAlpha = ColorMath.withAlpha(rgb, alpha)

        if (config.mode == OverlayMode.FULL_TINT) {
            canvas.drawColor(colorWithAlpha)
            return
        }

        val key = RenderKey(
            width = width,
            height = height,
            mode = config.mode,
            colorWithAlpha = colorWithAlpha,
            thicknessDp = config.thicknessDp,
            softness = config.softness
        )

        if (cachedBitmap == null || lastRenderKey != key) {
            rebuildBitmap(key)
            lastRenderKey = key
        }

        cachedBitmap?.let { bmp ->
            destRect.set(0, 0, width, height)
            canvas.drawBitmap(bmp, null, destRect, bitmapPaint)
        }
    }

    private fun rebuildBitmap(key: RenderKey) {
        val scale = 0.25f
        val bw = max(32, (key.width * scale).roundToInt())
        val bh = max(32, (key.height * scale).roundToInt())

        val bitmap = cachedBitmap?.takeIf { it.width == bw && it.height == bh }
            ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also {
                cachedBitmap?.recycle()
                cachedBitmap = it
            }

        bitmap.eraseColor(Color.TRANSPARENT)
        val offscreen = Canvas(bitmap)
        val density = resources.displayMetrics.density
        val thicknessPx = (key.thicknessDp * density * scale).coerceAtLeast(4f)

        when (key.mode) {
            OverlayMode.RING_FRAME -> drawRingFrame(offscreen, bw.toFloat(), bh.toFloat(), thicknessPx, key)
            OverlayMode.TOP_BAR -> drawTopBar(offscreen, bw.toFloat(), bh.toFloat(), thicknessPx, key)
            OverlayMode.TOP_BOTTOM_BARS -> drawTopBottomBars(offscreen, bw.toFloat(), bh.toFloat(), thicknessPx, key)
            OverlayMode.FULL_TINT -> Unit
        }
    }

    private fun drawRingFrame(
        canvas: Canvas,
        bw: Float,
        bh: Float,
        thicknessPx: Float,
        key: RenderKey
    ) {
        val maxInset = minOf(bw, bh) * 0.42f
        val inset = thicknessPx.coerceAtMost(maxInset)
        val featherRadius = (inset * 0.95f * key.softness).coerceAtLeast(0f)

        // Extend the outer boundary by featherRadius so the outer edges remain at full
        // luminance while only the inner boundary softens into the video call center.
        val outerRect = RectF(-featherRadius, -featherRadius, bw + featherRadius, bh + featherRadius)
        val innerRect = RectF(inset, inset, bw - inset, bh - inset)
        val innerCorner = (18f * resources.displayMetrics.density * 0.25f)
            .coerceAtMost(minOf(innerRect.width(), innerRect.height()) * 0.35f)

        val path = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(outerRect, Path.Direction.CW)
            addRoundRect(innerRect, innerCorner, innerCorner, Path.Direction.CW)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = key.colorWithAlpha
            style = Paint.Style.FILL
            if (featherRadius >= 1.5f) {
                maskFilter = BlurMaskFilter(featherRadius, BlurMaskFilter.Blur.NORMAL)
            }
        }
        canvas.drawPath(path, paint)
    }

    private fun drawTopBar(
        canvas: Canvas,
        bw: Float,
        bh: Float,
        thicknessPx: Float,
        key: RenderKey
    ) {
        // Studio top bar sits thicker near the front camera and fades gently downward.
        val barHeight = (thicknessPx * 2.4f).coerceIn(bw * 0.12f, bh * 0.55f)
        val solidStop = (0.45f * (1f - key.softness * 0.75f)).coerceIn(0.08f, 0.7f)
        drawHorizontalGlowBar(canvas, bw, startY = 0f, endY = barHeight, key.colorWithAlpha, solidStop)
    }

    private fun drawTopBottomBars(
        canvas: Canvas,
        bw: Float,
        bh: Float,
        thicknessPx: Float,
        key: RenderKey
    ) {
        // Dual horizontal bars at top and bottom keep the middle call area unobstructed.
        val barHeight = (thicknessPx * 2.0f).coerceIn(bw * 0.10f, bh * 0.40f)
        val solidStop = (0.45f * (1f - key.softness * 0.75f)).coerceIn(0.08f, 0.7f)

        drawHorizontalGlowBar(canvas, bw, startY = 0f, endY = barHeight, key.colorWithAlpha, solidStop)
        val bottomTop = (bh - barHeight).coerceAtLeast(bh * 0.55f)
        drawHorizontalGlowBar(canvas, bw, startY = bh, endY = bottomTop, key.colorWithAlpha, solidStop)
    }

    private fun drawHorizontalGlowBar(
        canvas: Canvas,
        bw: Float,
        startY: Float,
        endY: Float,
        colorWithAlpha: Int,
        solidStop: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, startY,
                0f, endY,
                intArrayOf(colorWithAlpha, colorWithAlpha, Color.TRANSPARENT),
                floatArrayOf(0f, solidStop, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val top = minOf(startY, endY)
        val bottom = maxOf(startY, endY)
        canvas.drawRect(0f, top, bw, bottom, paint)
    }
}
