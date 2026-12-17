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
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import kotlin.math.max

class RulerOverlayService : Service(), RulerView.Listener {

    private var windowManager: WindowManager? = null
    private var view: RulerView? = null
    private var params: WindowManager.LayoutParams? = null

    private var lengthCm = DEFAULT_CM
    private var dragStartX = 0
    private var dragStartY = 0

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
        if (view == null && !attachRuler()) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        savePrefs()
        view?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        view = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val v = view ?: return
        lengthCm = lengthCm.coerceAtMost(maxCm(v))
        v.setLengthCm(lengthCm)
        applyLayout()
    }

    // ------------------------------------------------------------ window

    private fun attachRuler(): Boolean {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val dm = resources.displayMetrics

        val v = RulerView(this)
        lengthCm = prefs.getInt(KEY_CM, DEFAULT_CM).coerceIn(MIN_CM, maxCm(v))
        v.setLengthCm(lengthCm)
        v.setLineMode(prefs.getBoolean(KEY_LINE, false))
        v.listener = this

        // Touchable (so it can be tapped and dragged) but never steals keyboard focus.
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

        val lp = WindowManager.LayoutParams(
            v.desiredWidthPx(),
            v.desiredHeightPx(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(KEY_X, (dm.widthPixels - width) / 2)
            y = prefs.getInt(KEY_Y, dm.heightPixels / 4)
        }
        clamp(lp)

        return try {
            wm.addView(v, lp)
            windowManager = wm
            view = v
            params = lp
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not add ruler window", e)
            false
        }
    }

    private fun clamp(lp: WindowManager.LayoutParams) {
        val dm = resources.displayMetrics
        lp.x = lp.x.coerceIn(0, max(0, dm.widthPixels - lp.width))
        lp.y = lp.y.coerceIn(0, max(0, dm.heightPixels - lp.height))
    }

    private fun maxCm(v: RulerView): Int {
        val dm = resources.displayMetrics
        return ((dm.widthPixels - v.padPx) / v.pxPerCm).toInt().coerceAtLeast(MIN_CM)
    }

    private fun applyLayout() {
        val v = view ?: return
        val lp = params ?: return
        lp.width = v.desiredWidthPx()
        lp.height = v.desiredHeightPx()
        clamp(lp)
        windowManager?.updateViewLayout(v, lp)
    }

    private fun savePrefs() {
        val lp = params ?: return
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putInt(KEY_CM, lengthCm)
            .putInt(KEY_X, lp.x)
            .putInt(KEY_Y, lp.y)
            .putBoolean(KEY_LINE, view?.lineMode ?: false)
            .apply()
    }

    // ------------------------------------------------- RulerView.Listener

    override fun onLayoutNeeded() = applyLayout()

    override fun onSizeStep(delta: Int) {
        val v = view ?: return
        lengthCm = (lengthCm + delta).coerceIn(MIN_CM, maxCm(v))
        v.setLengthCm(lengthCm)
        applyLayout()
        savePrefs()
    }

    override fun onToggleMode() {
        val v = view ?: return
        v.setLineMode(!v.lineMode)
        applyLayout()
        savePrefs()
    }

    override fun onClose() {
        stopSelf()
    }

    override fun onDragStart() {
        val lp = params ?: return
        dragStartX = lp.x
        dragStartY = lp.y
    }

    override fun onDragBy(dx: Int, dy: Int) {
        val v = view ?: return
        val lp = params ?: return
        lp.x = dragStartX + dx
        lp.y = dragStartY + dy
        clamp(lp)
        windowManager?.updateViewLayout(v, lp)
    }

    // ------------------------------------------------------ notification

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
        private const val PREFS = "ruler_prefs"
        private const val KEY_CM = "length_cm"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"
        private const val KEY_LINE = "line_mode"
        private const val MIN_CM = 3
        private const val DEFAULT_CM = 15

        @Volatile
        var running: Boolean = false
            private set
    }
}
