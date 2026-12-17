package com.example.poolaimoverlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.core.content.ContextCompat

class AimOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: AimOverlayView? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_UPDATE_STATE) return
            val json = intent.getStringExtra(EXTRA_JSON) ?: intent.getStringExtra("state")
            if (json == null) {
                Log.w(TAG, "UPDATE_STATE broadcast without a \"$EXTRA_JSON\" string extra")
                return
            }
            if (ShotJson.isClear(json)) {
                overlayView?.setShot(null)
                return
            }
            val shot = ShotJson.parse(json)
            if (shot == null) {
                Log.w(TAG, "Ignoring malformed shot JSON")
                return
            }
            overlayView?.setShot(shot)
        }
    }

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

        if (overlayView == null && !attachOverlay()) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this, receiver, IntentFilter(ACTION_UPDATE_STATE), ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        }
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        if (receiverRegistered) {
            try {
                unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
            }
            receiverRegistered = false
        }
        overlayView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        overlayView = null
        super.onDestroy()
    }

    private fun attachOverlay(): Boolean {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = AimOverlayView(this)

        val flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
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

        return try {
            wm.addView(view, lp)
            windowManager = wm
            overlayView = view
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not add overlay window", e)
            false
        }
    }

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
            Intent(this, AimOverlayService::class.java).setAction(ACTION_STOP),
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
        const val ACTION_UPDATE_STATE = "com.example.poolaimoverlay.UPDATE_STATE"
        const val ACTION_STOP = "com.example.poolaimoverlay.STOP"
        const val EXTRA_JSON = "json"

        private const val TAG = "AimOverlayService"
        private const val CHANNEL_ID = "aim_overlay"
        private const val NOTIF_ID = 1001

        @Volatile
        var running: Boolean = false
            private set
    }
}
