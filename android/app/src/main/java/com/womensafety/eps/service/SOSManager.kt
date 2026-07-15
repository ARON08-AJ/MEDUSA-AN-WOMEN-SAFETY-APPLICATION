package com.womensafety.eps.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import com.womensafety.eps.R
import com.womensafety.eps.ui.SOSAlertActivity

/**
 * Manages SOS alerts including countdown, alarm sound, and triggering
 */
@SuppressLint("StaticFieldLeak")
class SOSManager private constructor(private val context: Context) {

    companion object {
        const val CHANNEL_ID = "sos_channel"
        const val NOTIFICATION_ID = 9999
        const val ACTION_CANCEL_SOS = "com.womensafety.eps.CANCEL_SOS"
        const val ACTION_CONFIRM_SOS = "com.womensafety.eps.CONFIRM_SOS"
        const val COUNTDOWN_SECONDS = 10

        @Volatile
        private var INSTANCE: SOSManager? = null

        fun getInstance(context: Context): SOSManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SOSManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var countdownCallback: ((Int) -> Unit)? = null
    private var onSOSCompleted: ((Boolean) -> Unit)? = null
    private var countdownRunnable: Runnable? = null
    private var currentCountdown = COUNTDOWN_SECONDS
    private var isSOSActive = false

    private val TAG = "SOSManager"

    init {
        vibrator = context.getSystemService(Vibrator::class.java)
        createNotificationChannel()
    }

    /**
     * Start SOS countdown with callback for UI updates
     */
    fun startSOSCountdown(
        reason: String,
        onTick: (seconds: Int) -> Unit,
        onComplete: (wasSent: Boolean) -> Unit
    ) {
        if (isSOSActive) return

        isSOSActive = true
        currentCountdown = COUNTDOWN_SECONDS
        countdownCallback = onTick
        onSOSCompleted = onComplete

        // Show notification
        showSOSNotification()

        // Start alarm
        playAlarmSound()
        startVibration()

        // Wake up device
        wakeUpScreen()

        // Start countdown
        countdownRunnable = object : Runnable {
            override fun run() {
                if (!isSOSActive) return

                countdownCallback?.invoke(currentCountdown)

                if (currentCountdown <= 0) {
                    // Time's up - send SOS
                    executeSOS()
                } else {
                    currentCountdown--
                    handler.postDelayed(this, 1000)
                }
            }
        }
        countdownRunnable?.let { handler.post(it) }

        Log.i(TAG, "SOS countdown started: $reason")
    }

    /**
     * Cancel the ongoing SOS countdown
     */
    fun cancelSOS() {
        if (!isSOSActive) return

        isSOSActive = false
        countdownRunnable?.let { handler.removeCallbacks(it) }

        stopAlarmSound()
        stopVibration()
        cancelNotification()

        onSOSCompleted?.invoke(false)

        Log.i(TAG, "SOS cancelled by user")
    }

    /**
     * Confirm and immediately send SOS
     */
    fun confirmSOSNow() {
        if (!isSOSActive) return

        countdownRunnable?.let { handler.removeCallbacks(it) }
        executeSOS()
    }

    private fun executeSOS() {
        if (!isSOSActive) return

        isSOSActive = false
        stopAlarmSound()
        stopVibration()

        // Notify completion
        onSOSCompleted?.invoke(true)

        Log.i(TAG, "SOS executed - sending alerts")
    }

    /**
     * Trigger immediate SOS without countdown
     */
    fun triggerImmediateSOS(
        lat: Double,
        lng: Double,
        segmentName: String,
        safetyStatus: String,
        reason: String
    ) {
        // Start the SMS service
        val intent = Intent(context, EmergencySMSService::class.java).apply {
            action = EmergencySMSService.ACTION_SEND_SOS
            putExtra(EmergencySMSService.EXTRA_LATITUDE, lat)
            putExtra(EmergencySMSService.EXTRA_LONGITUDE, lng)
            putExtra(EmergencySMSService.EXTRA_SEGMENT_NAME, segmentName)
            putExtra(EmergencySMSService.EXTRA_SAFETY_STATUS, safetyStatus)
            putExtra(EmergencySMSService.EXTRA_TRIGGER_REASON, reason)
        }
        context.startService(intent)

        // Show confirmation notification
        showSentNotification()
    }

    private fun playAlarmSound() {
        try {
            // Use alarm sound
            val alarmUri: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

            mediaPlayer = MediaPlayer().apply {
                setDataSource(context, alarmUri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error playing alarm sound", e)
        }
    }

    private fun stopAlarmSound() {
        mediaPlayer?.apply {
            if (isPlaying) {
                stop()
            }
            release()
        }
        mediaPlayer = null
    }

    private fun startVibration() {
        vibrator?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val pattern = longArrayOf(0, 500, 200, 500)
                it.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                it.vibrate(longArrayOf(0, 500, 200, 500), 0)
            }
        }
    }

    private fun stopVibration() {
        vibrator?.cancel()
    }

    private fun wakeUpScreen() {
        try {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "WomenSafety:SOSAlert"
            )
            wakeLock.acquire(10 * 1000) // 10 seconds
        } catch (e: Exception) {
            Log.e(TAG, "Error waking screen", e)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "SOS Emergency"
            val descriptionText = "Emergency SOS alerts"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun showSOSNotification() {
        // Cancel intent
        val cancelIntent = Intent(context, SOSReceiver::class.java).apply {
            action = ACTION_CANCEL_SOS
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context, 0, cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Confirm intent
        val confirmIntent = Intent(context, SOSReceiver::class.java).apply {
            action = ACTION_CONFIRM_SOS
        }
        val confirmPendingIntent = PendingIntent.getBroadcast(
            context, 1, confirmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sos)
            .setContentTitle("🚨 SOS EMERGENCY")
            .setContentText("Sending alerts in $COUNTDOWN_SECONDS seconds...")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .addAction(R.drawable.ic_cancel, "I'M SAFE", cancelPendingIntent)
            .addAction(R.drawable.ic_send, "SEND NOW", confirmPendingIntent)
            .setFullScreenIntent(
                PendingIntent.getActivity(
                    context, 0,
                    Intent(context, SOSAlertActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                ),
                true
            )
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun showSentNotification() {
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sos)
            .setContentTitle("🚨 SOS Sent")
            .setContentText("Emergency contacts have been notified")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID + 1, notification)
    }

    private fun cancelNotification() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
    }

    /**
     * Broadcast receiver for notification actions
     */
    class SOSReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_CANCEL_SOS -> SOSManager.getInstance(context).cancelSOS()
                ACTION_CONFIRM_SOS -> SOSManager.getInstance(context).confirmSOSNow()
            }
        }
    }
}
