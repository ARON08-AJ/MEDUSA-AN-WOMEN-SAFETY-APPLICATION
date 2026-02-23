package com.womensafety.eps.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.android.gms.maps.model.LatLng

/**
 * Represents a virtual path segment on an unsafe road
 * This acts as a software-based checkpoint for continuous monitoring
 */
@Entity(tableName = "road_segments")
data class RoadSegment(
    @PrimaryKey
    val segmentId: String,
    val roadName: String,
    val startLat: Double,
    val startLng: Double,
    val endLat: Double,
    val endLng: Double,
    val segmentOrder: Int, // Position in the route sequence
    val estimatedDistance: Float, // in meters
    val safetyStatus: SafetyStatus = SafetyStatus.UNKNOWN,
    val confidence: Float = 0f, // 0.0 to 1.0
    val lastUpdated: Long = System.currentTimeMillis(),
    val explanation: String? = null,
    val isCached: Boolean = true
) {
    fun getStartLatLng(): LatLng = LatLng(startLat, startLng)
    fun getEndLatLng(): LatLng = LatLng(endLat, endLng)
}

enum class SafetyStatus {
    SAFE,       // Green - This segment is safe
    CAUTION,    // Yellow - Exercise caution here
    UNSAFE,     // Red - Avoid this segment if possible
    UNKNOWN     // Gray - Not yet analyzed
}
