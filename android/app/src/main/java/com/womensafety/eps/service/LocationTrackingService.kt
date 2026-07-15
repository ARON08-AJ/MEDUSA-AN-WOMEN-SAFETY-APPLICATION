package com.womensafety.eps.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.google.android.gms.maps.model.LatLng
import com.womensafety.eps.R
import com.womensafety.eps.WomenSafetyApplication
import com.womensafety.eps.data.local.SafetyDatabase
import com.womensafety.eps.data.model.RoadSegment
import com.womensafety.eps.data.model.SafetyStatus
import com.womensafety.eps.ui.MainActivity
import kotlinx.coroutines.*

/**
 * Foreground service for continuous location tracking during journey
 */
class LocationTrackingService : Service() {
    
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var trackingJob: Job? = null
    private val database by lazy { SafetyDatabase.getDatabase(applicationContext) }
    private val locationService by lazy { LocationService(applicationContext) }
    private val notifiedSegments = mutableSetOf<String>()
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_TRACKING -> startTracking()
            ACTION_STOP_TRACKING -> stopTracking()
        }
        return START_STICKY
    }
    
    private fun startTracking() {
        val notification = createNotification()
        startForeground(NOTIFICATION_ID, notification)

        if (trackingJob?.isActive == true) return
        notifiedSegments.clear()

        trackingJob = serviceScope.launch {
            locationService.getLocationUpdates().collect { update ->
                val journey = database.journeyStateDao().getActiveJourney()
                if (journey == null) {
                    stopTrackingAndSelf()
                    return@collect
                }

                val segments = database.roadSegmentDao().getAllSegments()
                if (segments.isEmpty()) return@collect

                val safeIndex = journey.currentSegmentIndex.coerceIn(0, segments.lastIndex)
                val currentSegment = segments[safeIndex]
                val userLatLng = LatLng(update.latitude, update.longitude)
                val distanceToEnd = locationService.calculateDistance(userLatLng, currentSegment.getEndLatLng())

                val reachedEnd = distanceToEnd < 50f
                val nextIndex = if (reachedEnd && safeIndex < segments.lastIndex) safeIndex + 1 else safeIndex

                database.journeyStateDao().updateJourneyProgress(
                    journeyId = journey.journeyId,
                    index = nextIndex,
                    lat = update.latitude,
                    lng = update.longitude,
                    timestamp = update.timestamp
                )

                if (nextIndex != safeIndex) {
                    segments.getOrNull(nextIndex)?.let { maybeNotifySegment(it) }
                } else {
                    maybeNotifySegment(currentSegment)
                }

                if (nextIndex >= segments.lastIndex && reachedEnd) {
                    database.journeyStateDao().endJourney(journey.journeyId, System.currentTimeMillis())
                    stopTrackingAndSelf()
                }
            }
        }
    }
    
    private fun stopTracking() {
        trackingJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopTrackingAndSelf() {
        trackingJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun maybeNotifySegment(segment: RoadSegment) {
        val status = segment.safetyStatus
        if (status == SafetyStatus.SAFE || status == SafetyStatus.UNKNOWN) return
        if (!notifiedSegments.add(segment.segmentId)) return

        val title = if (status == SafetyStatus.UNSAFE) {
            "Unsafe area ahead"
        } else {
            "Caution advised"
        }
        val text = segment.roadName.ifBlank { "Safety checkpoint" }

        val notification = NotificationCompat.Builder(this, WomenSafetyApplication.SAFETY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sos)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(segment.segmentId.hashCode(), notification)
    }
    
    private fun createNotification(): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        )
        
        return NotificationCompat.Builder(this, WomenSafetyApplication.LOCATION_CHANNEL_ID)
            .setContentTitle("Journey Active")
            .setContentText("Monitoring your safety route...")
            .setSmallIcon(R.drawable.ic_location)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }
    
    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
    
    companion object {
        const val ACTION_START_TRACKING = "START_TRACKING"
        const val ACTION_STOP_TRACKING = "STOP_TRACKING"
        private const val NOTIFICATION_ID = 1001
    }
}
