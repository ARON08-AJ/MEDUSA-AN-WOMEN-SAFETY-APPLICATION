package com.womensafety.eps.repository

import android.util.Log
import com.google.android.gms.maps.model.LatLng
import com.womensafety.eps.data.local.JourneyStateDao
import com.womensafety.eps.data.local.RoadSegmentDao
import com.womensafety.eps.data.local.SafetyReportDao
import com.womensafety.eps.data.model.*
import com.womensafety.eps.data.remote.ApiClient
import com.womensafety.eps.data.remote.SegmentResult
import kotlinx.coroutines.flow.Flow
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class SafetyRepository(
    private val context: android.content.Context,
    private val roadSegmentDao: RoadSegmentDao,
    private val safetyReportDao: SafetyReportDao,
    private val journeyStateDao: JourneyStateDao
) {
    
    private val TAG = "SafetyRepository"
    private val llamaService = com.womensafety.eps.service.LlamaInferenceService(context)
    private val reverseGeocodeApi = ApiClient.reverseGeocodeApiService
    
    // ========== Road Segments ==========
    
    fun observeAllSegments(): Flow<List<RoadSegment>> {
        return roadSegmentDao.observeAllSegments()
    }
    
    suspend fun getAllSegments(): List<RoadSegment> {
        return roadSegmentDao.getAllSegments()
    }
    
    suspend fun getSegmentById(segmentId: String): RoadSegment? {
        return roadSegmentDao.getSegmentById(segmentId)
    }
    
    suspend fun saveSegments(segments: List<RoadSegment>) {
        roadSegmentDao.clearAllSegments()
        roadSegmentDao.insertSegments(segments)
    }
    
    suspend fun updateSegmentSafety(
        segmentId: String,
        status: SafetyStatus,
        confidence: Float,
        explanation: String?
    ) {
        roadSegmentDao.updateSegmentSafety(
            segmentId,
            status,
            confidence,
            explanation,
            System.currentTimeMillis()
        )
    }
    
    // ========== Journey Management ==========
    
    suspend fun startNewJourney(routeId: String, segments: List<RoadSegment>): JourneyState {
        // End any existing active journey
        getActiveJourney()?.let { existingJourney ->
            endJourney(existingJourney.journeyId)
        }
        
        // Save segments
        saveSegments(segments)
        
        // Create new journey
        val journey = JourneyState(
            journeyId = UUID.randomUUID().toString(),
            routeId = routeId,
            startTime = System.currentTimeMillis(),
            currentSegmentIndex = 0,
            isActive = true
        )
        
        journeyStateDao.insertJourney(journey)
        return journey
    }
    
    suspend fun getActiveJourney(): JourneyState? {
        return journeyStateDao.getActiveJourney()
    }
    
    fun observeActiveJourney(): Flow<JourneyState?> {
        return journeyStateDao.observeActiveJourney()
    }
    
    suspend fun updateJourneyProgress(
        journeyId: String,
        segmentIndex: Int,
        location: LocationUpdate
    ) {
        journeyStateDao.updateJourneyProgress(
            journeyId,
            segmentIndex,
            location.latitude,
            location.longitude,
            location.timestamp
        )
    }
    
    suspend fun endJourney(journeyId: String) {
        journeyStateDao.endJourney(journeyId, System.currentTimeMillis())
    }
    
    suspend fun setOfflineMode(journeyId: String, isOffline: Boolean) {
        journeyStateDao.setOfflineMode(journeyId, isOffline)
    }

    // ========== Route Generation ==========
    
    suspend fun generateDynamicRoute(origin: LatLng, destination: LatLng, apiKey: String): Result<List<RoadSegment>> {
        return try {
            // ORS expects longitude,latitude format
            val originStr = "${origin.longitude},${origin.latitude}"
            val destStr = "${destination.longitude},${destination.latitude}"
            
            val response = ApiClient.directionsApiService.getDirections(apiKey, originStr, destStr)
            if (response.isSuccessful && response.body() != null) {
                val directions = response.body()!!
                if (directions.features.isNotEmpty()) {
                    val coordinates = directions.features[0].geometry.coordinates
                    
                    // Simple segment grouping: split points into chunks 
                    val segments = mutableListOf<RoadSegment>()
                    val chunkSize = 10
                    
                    for (i in 0 until coordinates.size - 1 step chunkSize) {
                        val startIdx = i
                        val endIdx = minOf(i + chunkSize, coordinates.size - 1)
                        
                        val startPoint = coordinates[startIdx] // format is [longitude, latitude]
                        val endPoint = coordinates[endIdx]
                        
                        segments.add(
                            RoadSegment(
                                segmentId = UUID.randomUUID().toString(),
                                roadName = "Route Segment ${segments.size + 1}",
                                startLat = startPoint[1],
                                startLng = startPoint[0],
                                endLat = endPoint[1],
                                endLng = endPoint[0],
                                segmentOrder = segments.size,
                                estimatedDistance = 150f, // Approx distance
                                safetyStatus = SafetyStatus.UNKNOWN
                            )
                        )
                    }
                    
                    // Clear old segments and save new ones
                    roadSegmentDao.clearAllSegments()
                    saveSegments(segments)
                    
                    Result.success(segments)
                } else {
                                        Result.success(buildFallbackSegments(origin, destination))
                }
            } else {
                Result.success(buildFallbackSegments(origin, destination))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error generating route", e)
            Result.success(buildFallbackSegments(origin, destination))
        }
    }
    
    // ========== Safety Analysis ==========
    
    /**
     * Standalone safety analysis pipeline:
     * 1) Collect local context (reverse geocode)
     * 2) Use on-device model when available
     * 3) Else use direct cloud API from app when configured
     * 4) Always apply deterministic scoring for consistent classification
     */
    suspend fun analyzeRoute(segments: List<RoadSegment>): Result<List<SegmentResult>> {
        return try {
            val results = segments
                .sortedBy { it.segmentOrder }
                .map { segment -> analyzeSegmentStandalone(segment) }

            cacheAnalysisResults(results)
            Result.success(results)
        } catch (e: Exception) {
            Log.e(TAG, "Error analyzing route in standalone engine", e)
            val cachedResults = segments.mapNotNull { segment ->
                getCachedReport(segment.segmentId)?.toSegmentResult()
            }
            if (cachedResults.isNotEmpty()) {
                Result.success(cachedResults)
            } else {
                Result.failure(e)
            }
        }
    }

    private suspend fun analyzeSegmentStandalone(segment: RoadSegment): SegmentResult {
        val contextText = buildSegmentContext(segment)

        val (summary, localKeywords) = llamaService.summarizeAndExtractIfAvailable(contextText)
        val keywords = (localKeywords.ifEmpty { extractRiskKeywords(contextText) })
            .distinct()
            .take(6)

        val riskScore = calculateRiskScore(segment, contextText, keywords)
        val status = when {
            riskScore >= 0.72f -> SafetyStatus.UNSAFE
            riskScore >= 0.45f -> SafetyStatus.CAUTION
            else -> SafetyStatus.SAFE
        }

        val confidence = (0.55f + abs(riskScore - 0.5f) * 0.7f)
            .coerceIn(0.55f, 0.96f)

        val modeLabel = "On-device Kotlin analysis"
        val summaryText = summary.ifBlank {
            "Local analysis found ${keywords.joinToString(", ")} indicators. Stay alert on this segment."
        }

        val explanation = buildString {
            append("$modeLabel analysis completed for ${segment.roadName}. ")
            append("Risk score: ${(riskScore * 100).toInt()}%. ")
            append(
                when (status) {
                    SafetyStatus.UNSAFE -> "This segment has elevated risk signals."
                    SafetyStatus.CAUTION -> "This segment needs caution and active monitoring."
                    else -> "No strong risk indicators were found right now."
                }
            )
        }

        val crimeTypes = keywords.filter {
            it in setOf("harassment", "robbery", "stalking", "assault", "theft", "violence")
        }

        return SegmentResult(
            segmentId = segment.segmentId,
            safetyStatus = status,
            confidence = confidence,
            summary = summaryText,
            keywords = keywords,
            crimeTypes = crimeTypes,
            explanation = explanation,
            sourcesCount = if (contextText.contains("Location:")) 1 else 0
        )
    }

    private fun buildFallbackSegments(origin: LatLng, destination: LatLng): List<RoadSegment> {
        val midLat = (origin.latitude + destination.latitude) / 2.0
        val midLng = (origin.longitude + destination.longitude) / 2.0
        val offsetLat = (destination.longitude - origin.longitude) * 0.08
        val offsetLng = (origin.latitude - destination.latitude) * 0.08

        val points = listOf(
            origin,
            LatLng(midLat + offsetLat, midLng + offsetLng),
            destination
        )

        return points.zipWithNext().mapIndexed { index, pair ->
            val start = pair.first
            val end = pair.second
            val distanceMeters = max(
                120.0,
                haversineMeters(start.latitude, start.longitude, end.latitude, end.longitude)
            )

            RoadSegment(
                segmentId = UUID.randomUUID().toString(),
                roadName = "Local Route Segment ${index + 1}",
                startLat = start.latitude,
                startLng = start.longitude,
                endLat = end.latitude,
                endLng = end.longitude,
                segmentOrder = index,
                estimatedDistance = distanceMeters.toFloat(),
                safetyStatus = SafetyStatus.UNKNOWN
            )
        }
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val radiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val sinLat = kotlin.math.sin(dLat / 2)
        val sinLon = kotlin.math.sin(dLon / 2)
        val a = sinLat * sinLat +
            kotlin.math.cos(Math.toRadians(lat1)) *
            kotlin.math.cos(Math.toRadians(lat2)) *
            sinLon * sinLon
        return radiusKm * 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1.0 - a)) * 1000.0
    }

    private suspend fun buildSegmentContext(segment: RoadSegment): String {
        val midLat = (segment.startLat + segment.endLat) / 2.0
        val midLng = (segment.startLng + segment.endLng) / 2.0

        val locationText = try {
            val response = reverseGeocodeApi.reverseGeocode(
                userAgent = "WomenSafetyEPS/1.0 (standalone)",
                lat = midLat,
                lon = midLng
            )
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                val area = listOfNotNull(
                    body.address?.road,
                    body.address?.suburb,
                    body.address?.city ?: body.address?.town ?: body.address?.village,
                    body.address?.state
                ).joinToString(", ")
                if (area.isBlank()) body.display_name.orEmpty() else area
            } else {
                ""
            }
        } catch (_: Exception) {
            ""
        }

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val dayPhase = if (hour in 18..23 || hour in 0..5) "night" else "day"

        return buildString {
            append("Segment: ${segment.roadName}. ")
            append("Time: $dayPhase. ")
            append("Distance: ${segment.estimatedDistance.toInt()} meters. ")
            if (locationText.isNotBlank()) {
                append("Location: $locationText. ")
            }
            append("Coordinates: ${"%.5f".format(Locale.US, midLat)}, ${"%.5f".format(Locale.US, midLng)}")
        }
    }

    private fun extractRiskKeywords(text: String): List<String> {
        val normalized = text.lowercase(Locale.US)
        val dictionary = listOf(
            "harassment", "stalking", "robbery", "assault", "theft", "violence",
            "isolated", "dark", "deserted", "unlit", "industrial", "highway",
            "police", "hospital", "school", "market", "junction", "station"
        )
        return dictionary.filter { normalized.contains(it) }
    }

    private fun calculateRiskScore(
        segment: RoadSegment,
        contextText: String,
        keywords: List<String>
    ): Float {
        val normalized = contextText.lowercase(Locale.US)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        var score = 0.35f

        if (hour in 18..23 || hour in 0..5) score += 0.15f
        if (segment.estimatedDistance > 800f) score += 0.05f

        val severeSignals = setOf(
            "harassment", "stalking", "robbery", "assault", "theft", "violence",
            "isolated", "deserted", "unlit", "industrial", "highway"
        )
        val cautionSignals = setOf("dark", "junction", "station", "traffic")
        val safeSignals = setOf("police", "hospital", "school", "market", "residential")

        keywords.forEach { keyword ->
            when {
                keyword in severeSignals -> score += 0.08f
                keyword in cautionSignals -> score += 0.04f
                keyword in safeSignals -> score -= 0.05f
            }
        }

        if (normalized.contains("high crime") || normalized.contains("unsafe")) score += 0.1f
        if (normalized.contains("well lit") || normalized.contains("crowded")) score -= 0.08f

        return min(0.95f, max(0.05f, score))
    }

    private fun SafetyReport.toSegmentResult(): SegmentResult = SegmentResult(
        segmentId = segmentId,
        safetyStatus = safetyStatus,
        confidence = confidence,
        summary = summary,
        keywords = keywords,
        crimeTypes = crimeTypes,
        explanation = explanation,
        sourcesCount = sourcesCount
    )
    
    /**
     * Get cached safety report for a segment
     */
    suspend fun getCachedReport(segmentId: String): SafetyReport? {
        val currentTime = System.currentTimeMillis()
        return safetyReportDao.getValidReportForSegment(segmentId, currentTime)
    }
    
    /**
     * Cache analysis results from backend
     */
    private suspend fun cacheAnalysisResults(results: List<com.womensafety.eps.data.remote.SegmentResult>) {
        val reports = results.map { result ->
            SafetyReport(
                reportId = UUID.randomUUID().toString(),
                segmentId = result.segmentId,
                safetyStatus = result.safetyStatus,
                confidence = result.confidence,
                summary = result.summary,
                keywords = result.keywords,
                crimeTypes = result.crimeTypes,
                sourcesCount = result.sourcesCount,
                lastFetchedAt = System.currentTimeMillis(),
                expiresAt = System.currentTimeMillis() + (24 * 60 * 60 * 1000), // 24 hours
                explanation = result.explanation
            )
        }
        
        safetyReportDao.insertReports(reports)
        
        // Update segment statuses
        results.forEach { result ->
            updateSegmentSafety(
                result.segmentId,
                result.safetyStatus,
                result.confidence,
                result.explanation
            )
        }
    }
    
    /**
     * Clean up expired cache data
     */
    suspend fun cleanupExpiredData() {
        val currentTime = System.currentTimeMillis()
        safetyReportDao.deleteExpiredReports(currentTime)
        
        // Delete old completed journeys (older than 7 days)
        val cutoffTime = currentTime - (7 * 24 * 60 * 60 * 1000)
        journeyStateDao.deleteOldJourneys(cutoffTime)
    }
}
