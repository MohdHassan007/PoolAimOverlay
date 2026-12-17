package com.example.poolaimoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/** Transparent view that draws the table, balls and predicted shot lines. */
class AimOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var shot: ShotInput? = null
    private var prediction: ShotPrediction? = null

    private val density = resources.displayMetrics.density
    private val path = Path()

    private fun stroke(color: Int, widthDp: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        this.color = color
        strokeWidth = widthDp * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val tablePaint = stroke(Color.argb(140, 255, 255, 255), 2f)
    private val ballPaint = stroke(Color.argb(160, 200, 200, 200), 1.5f)
    private val cueBallPaint = stroke(Color.WHITE, 2f)
    private val aimPaint = stroke(Color.argb(230, 255, 255, 255), 2.5f)
    private val ghostPaint = stroke(Color.argb(240, 255, 235, 59), 2.5f)
    private val objectPaint = stroke(Color.argb(240, 255, 152, 0), 3f)
    private val cuePaint = stroke(Color.argb(240, 0, 229, 255), 2.5f).apply {
        pathEffect = DashPathEffect(floatArrayOf(14f * density, 10f * density), 0f)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(240, 255, 235, 59)
    }

    /** Pass null to clear. Call on the main thread. */
    fun setShot(input: ShotInput?) {
        shot = input
        prediction = input?.let { PhysicsEngine.predict(it) }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = shot ?: return
        val p = prediction ?: return
        val r = s.radius.toFloat()

        // Table bounds
        val t = s.table
        canvas.drawRect(t.left.toFloat(), t.top.toFloat(), t.right.toFloat(), t.bottom.toFloat(), tablePaint)

        // Object balls and the cue ball
        for (b in s.balls) canvas.drawCircle(b.x.toFloat(), b.y.toFloat(), r, ballPaint)
        canvas.drawCircle(s.cueBall.x.toFloat(), s.cueBall.y.toFloat(), r, cueBallPaint)

        // Main aim line (cue ball -> Ghost Ball, or cushion bounces on a miss)
        drawPolyline(canvas, p.aimPath, aimPaint)

        if (p.hit) {
            // Object ball trajectory with cushion rebounds
            drawPolyline(canvas, p.objectPath, objectPaint)
            // Dashed cue ball deflection / rebound line
            drawPolyline(canvas, p.cuePath, cuePaint)
            // Ghost Ball
            p.ghostBall?.let {
                canvas.drawCircle(it.x.toFloat(), it.y.toFloat(), r, ghostPaint)
                canvas.drawCircle(it.x.toFloat(), it.y.toFloat(), 2.5f * density, dotPaint)
            }
        }
    }

    private fun drawPolyline(canvas: Canvas, pts: List<Vec2>, paint: Paint) {
        if (pts.size < 2) return
        path.reset()
        path.moveTo(pts[0].x.toFloat(), pts[0].y.toFloat())
        for (i in 1 until pts.size) path.lineTo(pts[i].x.toFloat(), pts[i].y.toFloat())
        canvas.drawPath(path, paint)
    }
}
