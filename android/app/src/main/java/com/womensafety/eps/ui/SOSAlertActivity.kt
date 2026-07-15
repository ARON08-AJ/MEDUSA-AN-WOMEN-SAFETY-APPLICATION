package com.womensafety.eps.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.womensafety.eps.R
import com.womensafety.eps.databinding.ActivitySosAlertBinding
import com.womensafety.eps.service.SOSManager
import com.womensafety.eps.util.applySystemBarInsets

/**
 * Full-screen SOS Alert Activity that shows countdown and allows cancellation
 */
class SOSAlertActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySosAlertBinding
    private lateinit var sosManager: SOSManager
    private var latitude: Double = 0.0
    private var longitude: Double = 0.0
    private var segmentName: String = ""
    private var safetyStatus: String = ""
    private var triggerReason: String = ""
    private var sosSent = false
    private var pendingSendAfterPermission = false

    private lateinit var backCallback: androidx.activity.OnBackPressedCallback

    private val smsPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingSendAfterPermission) {
            pendingSendAfterPermission = false
            sendSOSOnce()
        } else if (!granted) {
            pendingSendAfterPermission = false
            binding.tvSOSStatus.text = "SMS permission is required to notify contacts."
            binding.tvSOSStatus.setTextColor(ContextCompat.getColor(this, R.color.white))
            binding.btnImSafe.text = "Close"
            binding.btnSendNow.visibility = android.view.View.GONE
            backCallback.isEnabled = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep screen on and bright
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        binding = ActivitySosAlertBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        // Prevent back button during SOS countdown
        backCallback = object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // User must explicitly cancel or let it send
            }
        }
        onBackPressedDispatcher.addCallback(this, backCallback)

        // Get intent extras
        latitude = intent.getDoubleExtra("latitude", 0.0)
        longitude = intent.getDoubleExtra("longitude", 0.0)
        segmentName = intent.getStringExtra("segmentName") ?: "Unknown Location"
        safetyStatus = intent.getStringExtra("safetyStatus") ?: "UNKNOWN"
        triggerReason = intent.getStringExtra("triggerReason") ?: "manual"

        sosManager = SOSManager.getInstance(this)

        setupUI()
        startSOSCountdown()
    }

    private fun setupUI() {
        // Set reason text
        val reasonText = when (triggerReason) {
            "manual" -> "You pressed the SOS button"
            "unsafe_no_ack" -> "You entered an UNSAFE area without acknowledgment"
            "gps_lost" -> "Your GPS signal was lost for an extended period"
            "emergency_button" -> "Emergency button was pressed"
            else -> "Emergency situation detected"
        }
        binding.tvSOSReason.text = reasonText

        // Set location info
        binding.tvLocation.text = "📍 $segmentName"
        binding.tvSafetyStatus.text = "Safety Status: $safetyStatus"
        binding.tvSafetyStatus.setTextColor(
            when (safetyStatus.uppercase()) {
                "UNSAFE" -> ContextCompat.getColor(this, R.color.safety_unsafe)
                "CAUTION" -> ContextCompat.getColor(this, R.color.safety_caution)
                "SAFE" -> ContextCompat.getColor(this, R.color.safety_safe)
                else -> ContextCompat.getColor(this, R.color.text_med)
            }
        )

        // Cancel button
        binding.btnImSafe.setOnClickListener {
            sosManager.cancelSOS()
            finish()
        }

        // Send Now button
        binding.btnSendNow.setOnClickListener {
            sosManager.confirmSOSNow()
        }

        // Update countdown display
        updateCountdownDisplay(SOSManager.COUNTDOWN_SECONDS)
    }

    private fun startSOSCountdown() {
        sosManager.startSOSCountdown(
            reason = triggerReason,
            onTick = { seconds ->
                runOnUiThread {
                    updateCountdownDisplay(seconds)
                }
            },
            onComplete = { wasSent ->
                runOnUiThread {
                    if (wasSent) {
                        backCallback.isEnabled = false // Allow back navigation after SOS is sent
                        binding.tvSOSStatus.text = "🚨 SOS ALERTS SENT!"
                        binding.tvSOSStatus.setTextColor(ContextCompat.getColor(this, R.color.safety_unsafe))
                        binding.btnImSafe.text = "Close"
                        binding.btnSendNow.visibility = android.view.View.GONE

                        // Send the actual SMS
                        sendSOSOnce()

                        // Close after delay
                        Handler(Looper.getMainLooper()).postDelayed({
                            finish()
                        }, 5000)
                    }
                }
            }
        )
    }

    private fun updateCountdownDisplay(seconds: Int) {
        binding.tvCountdown.text = seconds.toString()
        binding.progressCountdown.progress = (seconds * 100) / SOSManager.COUNTDOWN_SECONDS

        // Change color based on urgency
        when {
            seconds <= 3 -> {
                binding.tvCountdown.setTextColor(ContextCompat.getColor(this, R.color.safety_unsafe))
                binding.progressCountdown.progressTintList = ContextCompat.getColorStateList(this, R.color.safety_unsafe)
            }
            seconds <= 6 -> {
                binding.tvCountdown.setTextColor(ContextCompat.getColor(this, R.color.safety_caution))
                binding.progressCountdown.progressTintList = ContextCompat.getColorStateList(this, R.color.safety_caution)
            }
            else -> {
                binding.tvCountdown.setTextColor(ContextCompat.getColor(this, R.color.safety_safe))
                binding.progressCountdown.progressTintList = ContextCompat.getColorStateList(this, R.color.safety_safe)
            }
        }
    }

    private fun sendSOSOnce() {
        if (sosSent) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            pendingSendAfterPermission = true
            binding.tvSOSStatus.text = "Allow SMS permission to notify emergency contacts."
            smsPermissionRequest.launch(Manifest.permission.SEND_SMS)
            return
        }

        sosSent = true
        sosManager.triggerImmediateSOS(
            lat = latitude,
            lng = longitude,
            segmentName = segmentName,
            safetyStatus = safetyStatus,
            reason = triggerReason
        )
    }



    override fun onDestroy() {
        super.onDestroy()
        // Ensure any lingering resources are cleaned up
        sosManager.cancelSOS()
    }
}
