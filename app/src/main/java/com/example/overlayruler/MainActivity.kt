package com.example.overlayruler

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var btnPermission: MaterialButton
    private lateinit var btnToggle: MaterialButton

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        btnPermission = findViewById(R.id.btnPermission)
        btnToggle = findViewById(R.id.btnToggle)

        btnPermission.setOnClickListener { openOverlaySettings() }

        btnToggle.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                openOverlaySettings()
            } else if (RulerOverlayService.running) {
                stopService(Intent(this, RulerOverlayService::class.java))
                it.postDelayed({ refreshUi() }, 300)
            } else {
                ContextCompat.startForegroundService(this, Intent(this, RulerOverlayService::class.java))
                it.postDelayed({ refreshUi() }, 400)
            }
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun refreshUi() {
        val granted = Settings.canDrawOverlays(this)
        val running = RulerOverlayService.running
        btnPermission.isEnabled = !granted
        btnToggle.setText(if (running) R.string.btn_stop else R.string.btn_start)
        statusText.setText(
            when {
                !granted -> R.string.status_no_permission
                running -> R.string.status_running
                else -> R.string.status_stopped
            }
        )
    }

    private fun openOverlaySettings() {
        startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        )
    }
}
