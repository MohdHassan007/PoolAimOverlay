package com.example.overlayruler

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A very thin, translucent ruler line with mm/cm ticks. Tap it to open a small
 * menu (smaller / bigger / close); drag it to move it.
 */
class RulerView(context: Context) : View(context) {

    interface Listener {
        /** The view's desired size changed (menu opened/closed). */
        fun onLayoutNeeded()
        fun onSizeStep(delta: Int)
        fun onClose()
        fun onDragStart()
        fun onDragBy(dx: Int, dy: Int)
        fun onToggleMode()
    }

    var listener: Listener? = null

    private val d = resources.displayMetrics.density

    /** Physical pixels per centimetre, from the screen's reported density. */
    val pxPerCm: Float = resources.displayMetrics.xdpi / 2.54f
    val padPx: Int = (12 * d).roundToInt()

    var lengthCm: Int = 15
        private set
    var menuOpen: Boolean = false
        private set

    /** false = ruler with ticks and numbers, true = just a plain thin line. */
    var lineMode: Boolean = false
        private set

    // Geometry (px). The line stays at the same height in both modes.
    private val lineY = 6 * d
    private val rulerH: Float get() = (if (lineMode) 22 else 28) * d
    private val menuTop: Float get() = rulerH + 4 * d
    private val menuH = 44 * d
    private val btnW = 52 * d
    private val labelW = 68 * d
    private val modeW = 64 * d
    private val menuW = btnW * 3 + labelW + modeW

    private val accent = Color.argb(175, 255, 193, 7) // translucent amber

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
    private val menuBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 28, 28, 30)
    }
    private val symbolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 24 * d
        textAlign = Paint.Align.CENTER
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 14 * d
        textAlign = Paint.Align.CENTER
    }

    private val rect = RectF()
    private var ticks = FloatArray(0)

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragging = false

    init {
        rebuildTicks()
    }

    fun setLengthCm(cm: Int) {
        lengthCm = cm
        rebuildTicks()
        invalidate()
    }

    fun setMenuOpen(open: Boolean) {
        if (menuOpen == open) return
        menuOpen = open
        invalidate()
    }

    fun setLineMode(on: Boolean) {
        if (lineMode == on) return
        lineMode = on
        invalidate()
    }

    fun desiredWidthPx(): Int {
        val ruler = lengthCm * pxPerCm + padPx
        return max(ruler, if (menuOpen) menuW else 0f).roundToInt()
    }

    fun desiredHeightPx(): Int =
        (if (menuOpen) menuTop + menuH else rulerH).roundToInt()

    private fun rebuildTicks() {
        val mm = lengthCm * 10
        val arr = FloatArray((mm + 1) * 4)
        for (i in 0..mm) {
            val x = i * pxPerCm / 10f
            val h = when {
                i % 10 == 0 -> 11f
                i % 5 == 0 -> 8f
                else -> 5f
            } * d
            arr[i * 4] = x
            arr[i * 4 + 1] = lineY
            arr[i * 4 + 2] = x
            arr[i * 4 + 3] = lineY + h
        }
        ticks = arr
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // The ruler: one thin line, small ticks, tiny cm numbers.
        canvas.drawLine(0f, lineY, lengthCm * pxPerCm, lineY, linePaint)
        if (!lineMode) {
            canvas.drawLines(ticks, tickPaint)
            val numberY = lineY + 20 * d
            for (cm in 1..lengthCm) {
                canvas.drawText(cm.toString(), cm * pxPerCm, numberY, numberPaint)
            }
        }

        if (menuOpen) {
            rect.set(0f, menuTop, menuW, menuTop + menuH)
            canvas.drawRoundRect(rect, 12 * d, 12 * d, menuBgPaint)

            val midY = menuTop + menuH / 2
            val symbolY = midY - (symbolPaint.descent() + symbolPaint.ascent()) / 2
            val labelY = midY - (labelPaint.descent() + labelPaint.ascent()) / 2

            canvas.drawText("\u2212", btnW / 2, symbolY, symbolPaint)
            canvas.drawText("$lengthCm cm", btnW + labelW / 2, labelY, labelPaint)
            canvas.drawText("+", btnW + labelW + btnW / 2, symbolY, symbolPaint)
            // Shows the mode you will switch TO.
            canvas.drawText(
                if (lineMode) "Ruler" else "Line",
                btnW * 2 + labelW + modeW / 2, labelY, labelPaint
            )
            canvas.drawText("\u00D7", btnW * 2 + labelW + modeW + btnW / 2, symbolY, symbolPaint)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = e.rawX
                downRawY = e.rawY
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downRawX
                val dy = e.rawY - downRawY
                if (!dragging && hypot(dx, dy) > slop) {
                    dragging = true
                    listener?.onDragStart()
                }
                if (dragging) listener?.onDragBy(dx.roundToInt(), dy.roundToInt())
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) handleTap(e.x, e.y)
                dragging = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                return true
            }
            MotionEvent.ACTION_OUTSIDE -> {
                // Tap somewhere else on screen: tuck the menu away.
                if (menuOpen) {
                    setMenuOpen(false)
                    listener?.onLayoutNeeded()
                }
                return false
            }
        }
        return super.onTouchEvent(e)
    }

    private fun handleTap(x: Float, y: Float) {
        if (menuOpen && y >= menuTop) {
            if (y > menuTop + menuH) return
            when {
                x < btnW -> listener?.onSizeStep(-1)
                x >= btnW + labelW && x < btnW * 2 + labelW -> listener?.onSizeStep(+1)
                x >= btnW * 2 + labelW && x < btnW * 2 + labelW + modeW -> listener?.onToggleMode()
                x >= btnW * 2 + labelW + modeW && x <= menuW -> listener?.onClose()
            }
            return
        }
        setMenuOpen(!menuOpen)
        listener?.onLayoutNeeded()
    }
}
