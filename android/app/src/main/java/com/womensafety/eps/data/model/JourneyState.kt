package com.womensafety.eps.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Tracks the current journey state and progress through segments
 */
@Entity(tableName = "journey_state")
data class JourneyState(
    @PrimaryKey
    val journeyId: String,
    val routeId: String,
    val startTime: Long,
    val endTime: Long? = null,
    val currentSegmentIndex: Int = 0,
    val completedSegments: List<String> = emptyList(),
    val isActive: Boolean = true,
    val isOfflineMode: Boolean = false,
    val lastKnownLat: Double? = null,
    val lastKnownLng: Double? = null,
    val lastLocationUpdate: Long = System.currentTimeMillis()
)

/**
 * Real-time location update during journey
 */
data class LocationUpdate(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val timestamp: Long = System.currentTimeMillis(),
    val speed: Float? = null,
    val bearing: Float? = null
)

/**
 * Segment acknowledgment when user crosses a checkpoint
 */
data class SegmentAcknowledgment(
    val segmentId: String,
    val acknowledgedAt: Long = System.currentTimeMillis(),
    val userLocation: LocationUpdate
)
