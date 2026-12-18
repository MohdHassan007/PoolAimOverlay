package com.example.overlayruler

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.floor

/**
 * Full-screen, touch-transparent layer that draws the line (or ruler with ticks)
 * centred on (cx, cy), rotated by angleDeg. It never receives touches.
 */
class RulerView(context: Context) : View(context) {

    private val d = resources.displayMetrics.density

    /** Physical pixels per centimetre, from the screen's reported density. */
    private val pxPerCm: Float = resources.displayMetrics.xdpi / 2.54f

    private var cx = 0f
    private var cy = 0f
    private var lengthCm = 10f
    private var angleDeg = 0f
    private var lineMode = false

    private var ticks = FloatArray(0)
    private var ticksFor = -1f

    private val accent = Color.argb(225, 255, 193, 7) // translucent amber

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * d
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
    }
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
        textSize = 9 * d
        textAlign = Paint.Align.CENTER
    }

    fun setState(cx: Float, cy: Float, lengthCm: Float, angleDeg: Float, lineMode: Boolean) {
        this.cx = cx
        this.cy = cy
        this.lengthCm = lengthCm
        this.angleDeg = angleDeg
        this.lineMode = lineMode
        if (ticksFor != lengthCm) rebuildTicks()
        invalidate()
    }

    private fun rebuildTicks() {
        ticksFor = lengthCm
        val mm = floor(lengthCm * 10f).toInt()
        val arr = FloatArray((mm + 1) * 4)
        for (i in 0..mm) {
            val x = i * pxPerCm / 10f
            val h = when {
                i % 10 == 0 -> 11f
                i % 5 == 0 -> 8f
                else -> 5f
            } * d
            arr[i * 4] = x
            arr[i * 4 + 1] = 0f
            arr[i * 4 + 2] = x
            arr[i * 4 + 3] = h
        }
        ticks = arr
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val len = lengthCm * pxPerCm

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        canvas.translate(-len / 2f, 0f)

        // The line itself: one thin stroke whose thickness never changes.
        canvas.drawLine(0f, 0f, len, 0f, linePaint)

        if (!lineMode) {
            canvas.drawLines(ticks, tickPaint)
            val whole = floor(lengthCm).toInt()
            for (cm in 1..whole) {
                canvas.drawText(cm.toString(), cm * pxPerCm, 20 * d, numberPaint)
            }
        }
        canvas.restore()
    }
}
