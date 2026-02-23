package com.womensafety.eps.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.womensafety.eps.R
import com.womensafety.eps.WomenSafetyApplication
import com.womensafety.eps.ui.MainActivity
import kotlinx.coroutines.*

/**
 * Foreground service for continuous location tracking during journey
 */
class LocationTrackingService : Service() {
    
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var trackingJob: Job? = null
    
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
        
        trackingJob = serviceScope.launch {
            // Location tracking logic will be handled by ViewModel
            // This service just maintains foreground state
        }
    }
    
    private fun stopTracking() {
        trackingJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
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
