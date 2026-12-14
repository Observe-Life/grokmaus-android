package com.grokmaus.android.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

class ModernScanOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val boxSizePx = 252f * density
    private val cornerRadiusPx = 26f * density
    private val bracketLenPx = 28f * density

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 0, 0, 0)
    }
    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = Color.argb(70, 255, 255, 255)
    }
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frameRect = RectF()
    private val bracketPath = Path()

    private var scanFraction = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2100L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener {
            scanFraction = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val left = (w - boxSizePx) / 2f
        val top = (h - boxSizePx) * 0.44f
        frameRect.set(left, top, left + boxSizePx, top + boxSizePx)

        // Dimmed surrounding mask with rounded transparent window
        canvas.drawRect(0f, 0f, w, h, maskPaint)
        canvas.drawRoundRect(frameRect, cornerRadiusPx, cornerRadiusPx, clearPaint)
        canvas.drawRoundRect(frameRect, cornerRadiusPx, cornerRadiusPx, borderPaint)

        // 4 clean rounded corner arcs/brackets
        val r = cornerRadiusPx
        val b = bracketLenPx
        bracketPath.reset()
        // Top-Left
        bracketPath.moveTo(frameRect.left, frameRect.top + b)
        bracketPath.lineTo(frameRect.left, frameRect.top + r)
        bracketPath.quadTo(frameRect.left, frameRect.top, frameRect.left + r, frameRect.top)
        bracketPath.lineTo(frameRect.left + b, frameRect.top)
        // Top-Right
        bracketPath.moveTo(frameRect.right - b, frameRect.top)
        bracketPath.lineTo(frameRect.right - r, frameRect.top)
        bracketPath.quadTo(frameRect.right, frameRect.top, frameRect.right, frameRect.top + r)
        bracketPath.lineTo(frameRect.right, frameRect.top + b)
        // Bottom-Right
        bracketPath.moveTo(frameRect.right, frameRect.bottom - b)
        bracketPath.lineTo(frameRect.right, frameRect.bottom - r)
        bracketPath.quadTo(frameRect.right, frameRect.bottom, frameRect.right - r, frameRect.bottom)
        bracketPath.lineTo(frameRect.right - b, frameRect.bottom)
        // Bottom-Left
        bracketPath.moveTo(frameRect.left + b, frameRect.bottom)
        bracketPath.lineTo(frameRect.left + r, frameRect.bottom)
        bracketPath.quadTo(frameRect.left, frameRect.bottom, frameRect.left, frameRect.bottom - r)
        bracketPath.lineTo(frameRect.left, frameRect.bottom - b)
        canvas.drawPath(bracketPath, cornerPaint)

        // Smooth scanning light beam inside frame
        val pad = 16f * density
        val beamY = frameRect.top + pad + (frameRect.height() - pad * 2f) * scanFraction
        beamPaint.shader = LinearGradient(
            frameRect.left + pad,
            beamY,
            frameRect.right - pad,
            beamY,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(220, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        beamPaint.strokeWidth = 2.5f * density
        canvas.drawLine(frameRect.left + pad, beamY, frameRect.right - pad, beamY, beamPaint)
    }
}
