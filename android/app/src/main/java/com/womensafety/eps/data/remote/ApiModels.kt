package com.womensafety.eps.data.remote

import com.womensafety.eps.data.model.SafetyStatus

/**
 * API request to analyze route segments
 */
data class RouteAnalysisRequest(
    val routeId: String,
    val segments: List<SegmentData>
)

data class SegmentData(
    val segmentId: String,
    val roadName: String,
    val startLat: Double,
    val startLng: Double,
    val endLat: Double,
    val endLng: Double,
    val segmentOrder: Int
)

/**
 * API response from backend after DeepSeek analysis
 */
data class RouteAnalysisResponse(
    val routeId: String,
    val segmentResults: List<SegmentResult>,
    val processedAt: Long
)

data class SegmentResult(
    val segmentId: String,
    val safetyStatus: SafetyStatus,
    val confidence: Float,
    val summary: String,
    val keywords: List<String>,
    val crimeTypes: List<String>,
    val explanation: String,
    val sourcesCount: Int
)

/**
 * Request to get cached analysis for specific segments
 */
data class CachedAnalysisRequest(
    val segmentIds: List<String>
)

/**
 * Local AI summary to send to backend for final reasoning
 */
data class LocalSummarySubmission(
    val segmentId: String,
    val summary: String,
    val keywords: List<String>,
    val crimeTypes: List<String>,
    val severityHint: String?
)

data class ScrapeRouteResponse(
    val route_id: String,
    val segment_data: Map<String, List<WebData>>
)

data class WebData(
    val source: String,
    val title: String,
    val content: String,
    val url: String? = null
)
