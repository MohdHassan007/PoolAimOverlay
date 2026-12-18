package com.example.overlayruler

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Small touchable handle at the centre of the line. Drag it to move the line,
 * tap it to open a menu: shorter / longer / Fit / Line-Ruler / hide.
 */
class CenterHandleView(context: Context) : View(context) {

    interface Listener {
        /** Desired size changed (menu opened/closed). */
        fun onLayoutNeeded()
        fun onSizeStep(delta: Int)
        fun onFit()
        fun onToggleMode()
        fun onClose()
        fun onDragStart()
        fun onDragBy(dx: Int, dy: Int)
    }

    var listener: Listener? = null

    private val d = resources.displayMetrics.density

    val handleSizePx: Float = 40 * d

    private val menuGap = 4 * d
    private val rowH = 44 * d
    private val menuH = rowH * 2
    private val btnW = 52 * d
    private val labelW = 76 * d
    private val fitW = 64 * d
    private val menuW = btnW * 2 + labelW + fitW

    var menuOpen: Boolean = false
        private set

    private var lengthCm = 10f
    private var angleDeg = 0f
    private var lineMode = false

    private val accent = Color.argb(225, 255, 193, 7)

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
        style = Paint.Style.FILL
    }
    private val menuBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(225, 28, 28, 30)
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
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 255, 255, 255)
        textSize = 11 * d
        textAlign = Paint.Align.CENTER
    }

    private val rect = RectF()

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragging = false

    fun setInfo(lengthCm: Float, angleDeg: Float, lineMode: Boolean) {
        this.lengthCm = lengthCm
        this.angleDeg = angleDeg
        this.lineMode = lineMode
        invalidate()
    }

    fun setMenuOpen(open: Boolean) {
        if (menuOpen == open) return
        menuOpen = open
        invalidate()
    }

    fun desiredWidthPx(): Int = (if (menuOpen) max(handleSizePx, menuW) else handleSizePx).roundToInt()

    fun desiredHeightPx(): Int =
        (if (menuOpen) handleSizePx + menuGap + menuH else handleSizePx).roundToInt()

    private fun baseline(p: Paint, centerY: Float) = centerY - (p.descent() + p.ascent()) / 2f

    private fun lengthText(): String =
        if (abs(lengthCm - lengthCm.roundToInt()) < 0.05f) "${lengthCm.roundToInt()} cm"
        else String.format(Locale.US, "%.1f cm", lengthCm)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val hx = width / 2f
        val hy = handleSizePx / 2f
        canvas.drawCircle(hx, hy, 9 * d, ringPaint)
        canvas.drawCircle(hx, hy, 2.5f * d, dotPaint)

        if (!menuOpen) return

        val left = (width - menuW) / 2f
        val top = handleSizePx + menuGap
        rect.set(left, top, left + menuW, top + menuH)
        canvas.drawRoundRect(rect, 12 * d, 12 * d, menuBgPaint)

        // Row 1: - | length + angle | + | Fit
        val y1 = top + rowH / 2f
        canvas.drawText("\u2212", left + btnW / 2f, baseline(symbolPaint, y1), symbolPaint)
        canvas.drawText(lengthText(), left + btnW + labelW / 2f, y1 - 2 * d, labelPaint)
        canvas.drawText(
            "${angleDeg.roundToInt() % 360}\u00B0",
            left + btnW + labelW / 2f, y1 + 14 * d, subPaint
        )
        canvas.drawText("+", left + btnW + labelW + btnW / 2f, baseline(symbolPaint, y1), symbolPaint)
        canvas.drawText("Fit", left + btnW * 2 + labelW + fitW / 2f, baseline(labelPaint, y1), labelPaint)

        // Row 2: mode switch (shows the mode you will switch TO) | hide
        val y2 = top + rowH + rowH / 2f
        canvas.drawText(
            if (lineMode) "Ruler" else "Line",
            left + menuW / 4f, baseline(labelPaint, y2), labelPaint
        )
        canvas.drawText("\u00D7", left + menuW * 3f / 4f, baseline(symbolPaint, y2), symbolPaint)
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
        val menuTop = handleSizePx + menuGap
        if (menuOpen && y >= menuTop) {
            if (y > menuTop + menuH) return
            val lx = x - (width - menuW) / 2f
            if (lx < 0f || lx > menuW) return
            if (y < menuTop + rowH) {
                when {
                    lx < btnW -> listener?.onSizeStep(-1)
                    lx < btnW + labelW -> Unit
                    lx < btnW * 2 + labelW -> listener?.onSizeStep(+1)
                    else -> listener?.onFit()
                }
            } else {
                if (lx < menuW / 2f) listener?.onToggleMode() else listener?.onClose()
            }
            return
        }
        if (y <= handleSizePx) {
            setMenuOpen(!menuOpen)
            listener?.onLayoutNeeded()
        }
    }
}
