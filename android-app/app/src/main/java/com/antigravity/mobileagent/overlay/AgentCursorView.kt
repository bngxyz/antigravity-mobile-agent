package com.antigravity.mobileagent.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * A small mouse-pointer drawn on screen where the AI is about to touch.
 * The view is square; the pointer tip sits at the view's centre, which is also the centre of
 * the "click" ripple, so positioning the window at (x - size/2, y - size/2) puts the tip at (x, y).
 */
class AgentCursorView(context: Context, private val color: Int) : View(context) {
    private val density = context.resources.displayMetrics.density
    val sizePx: Int = (56 * density).toInt()

    /** 0 = no ripple, 0..1 = ripple expanding and fading. */
    var ripple: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val arrow = Path().apply {
        // Classic pointer, tip at (0, 0), in dp.
        moveTo(0f, 0f)
        lineTo(0f, 19f)
        lineTo(4.6f, 14.6f)
        lineTo(8f, 22f)
        lineTo(11f, 20.6f)
        lineTo(7.6f, 13.4f)
        lineTo(13.5f, 13.4f)
        close()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = this@AgentCursorView.color
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeJoin = Paint.Join.ROUND
        color = 0xFF111111.toInt()
    }
    private val rippleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rippleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        if (ripple > 0f) {
            val r = (6f + 20f * ripple) * density
            val alpha = ((1f - ripple) * 255).toInt().coerceIn(0, 255)
            rippleFill.color = (color and 0x00FFFFFF) or ((alpha / 3) shl 24)
            rippleRing.color = (color and 0x00FFFFFF) or (alpha shl 24)
            canvas.drawCircle(cx, cy, r, rippleFill)
            canvas.drawCircle(cx, cy, r, rippleRing)
        }
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(density, density)
        canvas.drawPath(arrow, fill)
        canvas.restore()
        // Outline drawn in px so the stroke width isn't scaled twice.
        canvas.save()
        canvas.translate(cx, cy)
        val scaled = Path()
        arrow.transform(android.graphics.Matrix().apply { setScale(density, density) }, scaled)
        canvas.drawPath(scaled, outline)
        canvas.restore()
    }
}
