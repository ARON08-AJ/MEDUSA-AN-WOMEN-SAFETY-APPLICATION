package com.womensafety.eps.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telephony.SmsManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.womensafety.eps.R
import com.womensafety.eps.data.local.SafetyDatabase
import com.womensafety.eps.data.model.EmergencyContact
import com.womensafety.eps.data.model.SOSEvent
import kotlinx.coroutines.*
import java.util.UUID

/**
 * Service for sending emergency SMS messages
 */
class EmergencySMSService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val TAG = "EmergencySMSService"

    companion object {
        const val ACTION_SEND_SOS = "com.womensafety.eps.SEND_SOS"
        const val EXTRA_LATITUDE = "latitude"
        const val EXTRA_LONGITUDE = "longitude"
        const val EXTRA_SEGMENT_NAME = "segment_name"
        const val EXTRA_SAFETY_STATUS = "safety_status"
        const val EXTRA_TRIGGER_REASON = "trigger_reason"
        private const val SMS_NOTIFICATION_ID = 9988
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SEND_SOS -> {
                val lat = intent.getDoubleExtra(EXTRA_LATITUDE, 0.0)
                val lng = intent.getDoubleExtra(EXTRA_LONGITUDE, 0.0)
                val segmentName = intent.getStringExtra(EXTRA_SEGMENT_NAME) ?: "Unknown"
                val safetyStatus = intent.getStringExtra(EXTRA_SAFETY_STATUS) ?: "UNKNOWN"
                val triggerReason = intent.getStringExtra(EXTRA_TRIGGER_REASON) ?: "manual"

                serviceScope.launch {
                    startForegroundNotification()
                    try {
                        sendEmergencySMS(lat, lng, segmentName, safetyStatus, triggerReason)
                    } finally {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf(startId)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        createChannelIfNeeded()

        val notification = NotificationCompat.Builder(this, SOSManager.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sos)
            .setContentTitle("Sending SOS alerts")
            .setContentText("Notifying emergency contacts...")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                SMS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
            )
        } else {
            startForeground(SMS_NOTIFICATION_ID, notification)
        }
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                SOSManager.CHANNEL_ID,
                "SOS Emergency",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Emergency SOS alerts"
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private suspend fun sendEmergencySMS(
        lat: Double,
        lng: Double,
        segmentName: String,
        safetyStatus: String,
        triggerReason: String
    ) {
        try {
            val db = SafetyDatabase.getDatabase(applicationContext)
            val contacts = db.emergencyContactDao().getAllActiveContacts()

            if (contacts.isEmpty()) {
                Log.w(TAG, "No emergency contacts configured")
                return
            }

            // Create SOS Event
            val eventId = UUID.randomUUID().toString()
            val event = SOSEvent(
                eventId = eventId,
                triggerReason = triggerReason,
                locationLat = lat,
                locationLng = lng,
                segmentName = segmentName,
                safetyStatus = safetyStatus
            )
            db.sosEventDao().insertEvent(event)

            // Build SOS message
            val message = buildSOSMessage(lat, lng, segmentName, safetyStatus, triggerReason)
            val mapsLink = "https://www.google.com/maps?q=$lat,$lng"
            val fullMessage = "$message\n\n🗺️ Location: $mapsLink\n⏰ Time: ${getCurrentTime()}"

            // Send SMS to all contacts
            var successCount = 0
            val smsManager = getSystemService(SmsManager::class.java)

            contacts.forEach { contact ->
                if (contact.phone.isNotBlank()) {
                    try {
                        // Split long messages
                        val parts = smsManager.divideMessage(fullMessage)
                        if (parts.size > 1) {
                            smsManager.sendMultipartTextMessage(
                                contact.phone,
                                null,
                                parts,
                                null,
                                null
                            )
                        } else {
                            smsManager.sendTextMessage(
                                contact.phone,
                                null,
                                fullMessage,
                                null,
                                null
                            )
                        }
                        successCount++
                        Log.i(TAG, "SOS SMS sent to ${contact.name} at ${contact.phone}")
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to send SMS to ${contact.name}", e)
                    }
                }
            }

            // Update event
            db.sosEventDao().updateEvent(
                event.copy(
                    contactsNotified = successCount,
                    smsSent = successCount > 0
                )
            )

            // Broadcast result
            val resultIntent = Intent("com.womensafety.eps.SOS_SENT").apply {
                putExtra("event_id", eventId)
                putExtra("contacts_notified", successCount)
                putExtra("sms_sent", successCount > 0)
            }
            sendBroadcast(resultIntent)

        } catch (e: Exception) {
            Log.e(TAG, "Error sending emergency SMS", e)
        }
    }

    private fun buildSOSMessage(
        lat: Double,
        lng: Double,
        segmentName: String,
        safetyStatus: String,
        triggerReason: String
    ): String {
        val reasonText = when (triggerReason) {
            "manual" -> "I triggered an emergency SOS"
            "unsafe_no_ack" -> "I entered an unsafe area without acknowledgment"
            "gps_lost" -> "My GPS signal was lost for an extended period"
            "emergency_button" -> "Emergency button was pressed"
            else -> "Emergency situation detected"
        }

        val statusEmoji = when (safetyStatus.uppercase()) {
            "UNSAFE" -> "🚨"
            "CAUTION" -> "⚠️"
            "SAFE" -> "✅"
            else -> "📍"
        }

        return buildString {
            append("🚨 EMERGENCY SOS 🚨\n\n")
            append("$reasonText\n\n")
            append("📍 Location: $segmentName\n")
            append("🛡️ Area Status: $statusEmoji $safetyStatus\n")
            append("📍 Coordinates: ${String.format("%.5f", lat)}, ${String.format("%.5f", lng)}")
        }
    }

    private fun getCurrentTime(): String {
        val sdf = java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", java.util.Locale.getDefault())
        return sdf.format(java.util.Date())
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
