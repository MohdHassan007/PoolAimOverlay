package com.example.overlayruler

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Small handle at the end of the line. Drag it to rotate and stretch the line. */
class EndHandleView(context: Context) : View(context) {

    interface Listener {
        fun onEndDragStart()
        fun onEndDragBy(dx: Int, dy: Int)
    }

    var listener: Listener? = null

    private val d = resources.displayMetrics.density
    val sizePx: Int = (40 * d).roundToInt()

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

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragging = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = width / 2f
        canvas.drawCircle(c, height / 2f, 7 * d, ringPaint)
        canvas.drawCircle(c, height / 2f, 2f * d, dotPaint)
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
                    listener?.onEndDragStart()
                }
                if (dragging) listener?.onEndDragBy(dx.roundToInt(), dy.roundToInt())
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
