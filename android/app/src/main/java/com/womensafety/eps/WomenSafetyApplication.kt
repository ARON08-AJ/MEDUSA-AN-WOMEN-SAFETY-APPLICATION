package com.womensafety.eps

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class WomenSafetyApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val locationChannel = NotificationChannel(
                LOCATION_CHANNEL_ID,
                "Location Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Continuous location tracking notifications"
            }

            val safetyChannel = NotificationChannel(
                SAFETY_CHANNEL_ID,
                "Safety Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Safety warnings and alerts"
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(locationChannel)
            notificationManager.createNotificationChannel(safetyChannel)
        }
    }

    companion object {
        const val LOCATION_CHANNEL_ID = "location_tracking_channel"
        const val SAFETY_CHANNEL_ID = "safety_alert_channel"
    }
}
