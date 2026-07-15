package com.womensafety.eps.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.*
import com.google.android.gms.maps.model.LatLng
import com.womensafety.eps.data.model.LocationUpdate
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class LocationService(private val context: Context) {
    
    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)
    
    private val locationRequest = LocationRequest.Builder(
        Priority.PRIORITY_HIGH_ACCURACY,
        5000L // Update every 5 seconds during journey
    ).apply {
        setMinUpdateIntervalMillis(2000L) // Fastest update: 2 seconds
        setWaitForAccurateLocation(true)
        setMaxUpdateDelayMillis(10000L)
    }.build()
    
    /**
     * Get current location once
     */
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(): Location? {
        if (!hasLocationPermission()) return null
        
        return try {
            suspendCancellableCoroutine { continuation ->
                fusedLocationClient.lastLocation
                    .addOnSuccessListener { location -> continuation.resume(location) }
                    .addOnFailureListener { continuation.resume(null) }
            }
        } catch (e: Exception) {
            null
        }
    }
    
    /**
     * Get continuous location updates as Flow
     */
    @SuppressLint("MissingPermission")
    fun getLocationUpdates(): Flow<LocationUpdate> = callbackFlow {
        if (!hasLocationPermission()) {
            close(SecurityException("Location permission not granted"))
            return@callbackFlow
        }
        
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { location ->
                    val update = LocationUpdate(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        accuracy = location.accuracy,
                        timestamp = location.time,
                        speed = if (location.hasSpeed()) location.speed else null,
                        bearing = if (location.hasBearing()) location.bearing else null
                    )
                    trySend(update)
                }
            }
        }
        
        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            callback,
            Looper.getMainLooper()
        )
        
        awaitClose {
            fusedLocationClient.removeLocationUpdates(callback)
        }
    }
    
    /**
     * Calculate distance between two points in meters
     */
    fun calculateDistance(start: LatLng, end: LatLng): Float {
        val results = FloatArray(1)
        Location.distanceBetween(
            start.latitude,
            start.longitude,
            end.latitude,
            end.longitude,
            results
        )
        return results[0]
    }
    
    /**
     * Check if user is within a segment
     */
    fun isWithinSegment(
        userLocation: LatLng,
        segmentStart: LatLng,
        segmentEnd: LatLng,
        threshold: Float = 50f // 50 meters tolerance
    ): Boolean {
        val distanceToStart = calculateDistance(userLocation, segmentStart)
        val distanceToEnd = calculateDistance(userLocation, segmentEnd)
        val segmentLength = calculateDistance(segmentStart, segmentEnd)
        
        // Check if user is approximately on the line segment
        return (distanceToStart + distanceToEnd) <= (segmentLength + threshold)
    }
    
    private fun hasLocationPermission(): Boolean {
        return ActivityCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }
}

