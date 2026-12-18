package com.example.overlayruler

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Three overlay windows:
 *  - a full-screen, touch-transparent layer that draws the line at any angle,
 *  - a small handle at the centre (drag to move, tap for the menu),
 *  - a small handle at one end (drag to rotate and stretch).
 * Apps underneath stay fully usable everywhere except under the two small handles.
 */
class RulerOverlayService : Service(), CenterHandleView.Listener, EndHandleView.Listener {

    private var windowManager: WindowManager? = null

    private var lineView: RulerView? = null
    private var centerView: CenterHandleView? = null
    private var endView: EndHandleView? = null
    private var centerLp: WindowManager.LayoutParams? = null
    private var endLp: WindowManager.LayoutParams? = null

    // Line state: centre in screen pixels, length in cm, angle in degrees (clockwise).
    private var cx = 0f
    private var cy = 0f
    private var lengthCm = DEFAULT_CM
    private var angleDeg = 0f
    private var lineMode = false

    private var dragStartCx = 0f
    private var dragStartCy = 0f
    private var endStartX = 0f
    private var endStartY = 0f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()

        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission missing; stopping")
            stopSelf()
            return START_NOT_STICKY
        }
        if (lineView == null && !attachWindows()) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        savePrefs()
        removeWindows()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (lineView == null) return
        lengthCm = lengthCm.coerceAtMost(maxCm())
        layoutAll()
    }

    // ------------------------------------------------------------ geometry

    private fun pxPerCm(): Float = resources.displayMetrics.xdpi / 2.54f

    @Suppress("DEPRECATION")
    private fun screenSize(): Point {
        val wm = windowManager ?: (getSystemService(WINDOW_SERVICE) as WindowManager)
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            val p = Point()
            wm.defaultDisplay.getRealSize(p)
            p
        }
    }

    /** Longest allowed line: the screen diagonal. */
    private fun maxCm(): Float {
        val s = screenSize()
        return floor(hypot(s.x.toFloat(), s.y.toFloat()) / pxPerCm()).coerceAtLeast(MIN_CM)
    }

    /** Where the end handle sits (the end of the line in the angle's direction). */
    private fun endPoint(): Pair<Float, Float> {
        val rad = Math.toRadians(angleDeg.toDouble())
        val half = lengthCm * pxPerCm() / 2f
        return Pair(cx + (cos(rad) * half).toFloat(), cy + (sin(rad) * half).toFloat())
    }

    /** Clamp the centre so the handle window (and menu) stays on screen, then place the handles. */
    private fun computePositions() {
        val cv = centerView ?: return
        val ev = endView ?: return
        val clp = centerLp ?: return
        val elp = endLp ?: return
        val s = screenSize()

        clp.width = cv.desiredWidthPx()
        clp.height = cv.desiredHeightPx()
        val halfW = clp.width / 2f
        val hs = cv.handleSizePx
        cx = cx.coerceIn(halfW, max(halfW, s.x - halfW))
        cy = cy.coerceIn(hs / 2f, max(hs / 2f, s.y - clp.height + hs / 2f))
        clp.x = (cx - halfW).roundToInt()
        clp.y = (cy - hs / 2f).roundToInt()

        val (ex, ey) = endPoint()
        val es = ev.sizePx
        elp.x = (ex - es / 2f).roundToInt().coerceIn(0, max(0, s.x - es))
        elp.y = (ey - es / 2f).roundToInt().coerceIn(0, max(0, s.y - es))
    }

    private fun layoutAll() {
        val wm = windowManager ?: return
        computePositions()
        lineView?.setState(cx, cy, lengthCm, angleDeg, lineMode)
        centerView?.setInfo(lengthCm, angleDeg, lineMode)
        try {
            centerView?.let { wm.updateViewLayout(it, centerLp) }
            endView?.let { wm.updateViewLayout(it, endLp) }
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Window not attached", e)
        }
    }

    // ------------------------------------------------------------- windows

    private fun overlayParams(
        w: Int, h: Int, touchable: Boolean, watchOutside: Boolean
    ): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (watchOutside) flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

        return WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun attachWindows(): Boolean {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val s = screenSize()

        lengthCm = prefs.getFloat(KEY_CM, DEFAULT_CM).coerceIn(MIN_CM, maxCm())
        angleDeg = prefs.getFloat(KEY_ANGLE, 0f)
        lineMode = prefs.getBoolean(KEY_LINE, false)
        cx = prefs.getFloat(KEY_CX, s.x / 2f)
        cy = prefs.getFloat(KEY_CY, s.y / 2f)

        val line = RulerView(this)
        val center = CenterHandleView(this).also { it.listener = this }
        val end = EndHandleView(this).also { it.listener = this }

        // Android 12+ lets touches pass through an overlay only if its alpha is at most 0.8.
        val lineLp = overlayParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            touchable = false, watchOutside = false
        ).apply { alpha = 0.8f }

        lineView = line
        centerView = center
        endView = end
        centerLp = overlayParams(center.desiredWidthPx(), center.desiredHeightPx(), true, true)
        endLp = overlayParams(end.sizePx, end.sizePx, true, false)
        computePositions()
        line.setState(cx, cy, lengthCm, angleDeg, lineMode)
        center.setInfo(lengthCm, angleDeg, lineMode)

        return try {
            wm.addView(line, lineLp)       // bottom: the line
            wm.addView(end, endLp)         // above it: end handle
            wm.addView(center, centerLp)   // top: centre handle and menu
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not add overlay windows", e)
            removeWindows()
            false
        }
    }

    private fun removeWindows() {
        val wm = windowManager
        for (v in listOf<View?>(centerView, endView, lineView)) {
            if (v == null) continue
            try {
                wm?.removeView(v)
            } catch (_: IllegalArgumentException) {
            }
        }
        centerView = null
        endView = null
        lineView = null
    }

    private fun savePrefs() {
        if (lineView == null) return
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putFloat(KEY_CM, lengthCm)
            .putFloat(KEY_ANGLE, angleDeg)
            .putFloat(KEY_CX, cx)
            .putFloat(KEY_CY, cy)
            .putBoolean(KEY_LINE, lineMode)
            .apply()
    }

    // ------------------------------------------- CenterHandleView.Listener

    override fun onLayoutNeeded() {
        layoutAll()
        savePrefs()
    }

    override fun onSizeStep(delta: Int) {
        lengthCm = (lengthCm + delta).coerceIn(MIN_CM, maxCm())
        layoutAll()
        savePrefs()
    }

    /** Centre the line on the screen and stretch it edge to edge at the current angle. */
    override fun onFit() {
        val s = screenSize()
        cx = s.x / 2f
        cy = s.y / 2f
        val rad = Math.toRadians(angleDeg.toDouble())
        val c = abs(cos(rad)).toFloat()
        val sn = abs(sin(rad)).toFloat()
        val tx = if (c > 1e-4f) (s.x / 2f) / c else Float.POSITIVE_INFINITY
        val ty = if (sn > 1e-4f) (s.y / 2f) / sn else Float.POSITIVE_INFINITY
        val chordPx = 2f * min(tx, ty)
        lengthCm = (chordPx / pxPerCm()).coerceIn(MIN_CM, maxCm())
        layoutAll()
        savePrefs()
    }

    override fun onToggleMode() {
        lineMode = !lineMode
        layoutAll()
        savePrefs()
    }

    override fun onClose() {
        stopSelf()
    }

    override fun onDragStart() {
        dragStartCx = cx
        dragStartCy = cy
    }

    override fun onDragBy(dx: Int, dy: Int) {
        cx = dragStartCx + dx
        cy = dragStartCy + dy
        layoutAll()
    }

    // ----------------------------------------------- EndHandleView.Listener

    override fun onEndDragStart() {
        val (ex, ey) = endPoint()
        endStartX = ex
        endStartY = ey
    }

    override fun onEndDragBy(dx: Int, dy: Int) {
        val vx = endStartX + dx - cx
        val vy = endStartY + dy - cy
        val dist = hypot(vx, vy)
        if (dist < 1f) return

        var a = Math.toDegrees(atan2(vy.toDouble(), vx.toDouble())).toFloat()
        if (a < 0f) a += 360f
        // Snap to horizontal / vertical / diagonal when close.
        val snapped = (a / 45f).roundToInt() * 45f
        if (abs(a - snapped) < 3f) a = snapped
        angleDeg = a % 360f

        lengthCm = (2f * dist / pxPerCm()).coerceIn(MIN_CM, maxCm())
        layoutAll()
    }

    // --------------------------------------------------------- notification

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
        )

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, RulerOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.notif_stop), stop).build()
            )
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    companion object {
        const val ACTION_STOP = "com.example.overlayruler.STOP"

        private const val TAG = "RulerOverlayService"
        private const val CHANNEL_ID = "ruler_overlay"
        private const val NOTIF_ID = 2001

        // New prefs file: the first version stored ints under other keys.
        private const val PREFS = "ruler_prefs_v2"
        private const val KEY_CM = "length_cm"
        private const val KEY_ANGLE = "angle_deg"
        private const val KEY_CX = "center_x"
        private const val KEY_CY = "center_y"
        private const val KEY_LINE = "line_mode"

        private const val MIN_CM = 3f
        private const val DEFAULT_CM = 10f

        @Volatile
        var running: Boolean = false
            private set
    }
}
