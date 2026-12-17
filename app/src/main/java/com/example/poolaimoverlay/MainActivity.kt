package com.example.poolaimoverlay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var btnPermission: MaterialButton
    private lateinit var btnToggle: MaterialButton
    private lateinit var btnDemo: MaterialButton

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        btnPermission = findViewById(R.id.btnPermission)
        btnToggle = findViewById(R.id.btnToggle)
        btnDemo = findViewById(R.id.btnDemo)

        btnPermission.setOnClickListener { openOverlaySettings() }

        btnToggle.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                openOverlaySettings()
            } else if (AimOverlayService.running) {
                stopService(Intent(this, AimOverlayService::class.java))
                it.postDelayed({ refreshUi() }, 300)
            } else {
                ContextCompat.startForegroundService(this, Intent(this, AimOverlayService::class.java))
                it.postDelayed({ refreshUi() }, 400)
            }
        }

        btnDemo.setOnClickListener { sendDemoShot() }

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
        val running = AimOverlayService.running
        btnPermission.isEnabled = !granted
        btnToggle.setText(if (running) R.string.btn_stop else R.string.btn_start)
        btnDemo.isEnabled = granted && running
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

    private fun sendDemoShot() {
        if (!AimOverlayService.running) {
            Toast.makeText(this, R.string.toast_start_first, Toast.LENGTH_SHORT).show()
            return
        }
        val dm = resources.displayMetrics
        val json = ShotJson.demoJson(dm.widthPixels, dm.heightPixels)
        sendBroadcast(
            Intent(AimOverlayService.ACTION_UPDATE_STATE)
                .setPackage(packageName)
                .putExtra(AimOverlayService.EXTRA_JSON, json)
        )
    }
}
