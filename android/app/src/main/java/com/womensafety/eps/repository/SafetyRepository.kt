package com.womensafety.eps.repository

import android.util.Log
import com.womensafety.eps.data.local.JourneyStateDao
import com.womensafety.eps.data.local.RoadSegmentDao
import com.womensafety.eps.data.local.SafetyReportDao
import com.womensafety.eps.data.model.*
import com.womensafety.eps.data.remote.ApiClient
import com.womensafety.eps.data.remote.RouteAnalysisRequest
import com.womensafety.eps.data.remote.SegmentData
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import com.google.android.gms.maps.model.LatLng

class SafetyRepository(
    private val context: android.content.Context,
    private val roadSegmentDao: RoadSegmentDao,
    private val safetyReportDao: SafetyReportDao,
    private val journeyStateDao: JourneyStateDao
) {
    
    private val apiService = ApiClient.safetyApiService
    private val TAG = "SafetyRepository"
    private val llamaService = com.womensafety.eps.service.LlamaInferenceService(context)
    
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
                    Result.failure(Exception("Directions API returned no routes or failed status"))
                }
            } else {
                Result.failure(Exception("Directions API call failed: ${response.message()}"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error generating route", e)
            Result.failure(e)
        }
    }
    
    // ========== Safety Analysis ==========
    
    /**
     * Request route analysis from backend
     * Backend will fetch web data and use DeepSeek for final decision
     */
    suspend fun analyzeRoute(segments: List<RoadSegment>): Result<List<SegmentResult>> {
        return try {
            val request = RouteAnalysisRequest(
                routeId = UUID.randomUUID().toString(),
                segments = segments.map { segment ->
                    SegmentData(
                        segmentId = segment.segmentId,
                        roadName = segment.roadName,
                        startLat = segment.startLat,
                        startLng = segment.startLng,
                        endLat = segment.endLat,
                        endLng = segment.endLng,
                        segmentOrder = segment.segmentOrder
                    )
                }
            )
            
            val scrapeResponse = apiService.scrapeRoute(request)
            
            if (scrapeResponse.isSuccessful && scrapeResponse.body() != null) {
                val scrapeData = scrapeResponse.body()!!
                val results = mutableListOf<com.womensafety.eps.data.remote.SegmentResult>()
                
                for (segment in segments) {
                    val webDataList = scrapeData.segment_data[segment.segmentId] ?: emptyList()
                    val webText = webDataList.joinToString("\n") { "${it.title}: ${it.content}" }
                    
                    val (summary, keywords) = if (webText.isNotBlank()) {
                         llamaService.summarizeAndExtract(webText)
                    } else {
                         Pair("No local data available.", emptyList<String>())
                    }
                    
                    val submission = com.womensafety.eps.data.remote.LocalSummarySubmission(
                        segmentId = segment.segmentId,
                        summary = summary,
                        keywords = keywords,
                        crimeTypes = emptyList(),
                        severityHint = null
                    )
                    
                    val reasonResponse = apiService.submitLocalSummary(submission)
                    if (reasonResponse.isSuccessful && reasonResponse.body() != null) {
                        results.add(reasonResponse.body()!!)
                    }
                }
                
                // Cache the results locally
                cacheAnalysisResults(results)
                
                Result.success(results)
            } else {
                Result.failure(Exception("API scrape call failed: ${scrapeResponse.message()}"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error analyzing route", e)
            Result.failure(e)
        }
    }
    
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
