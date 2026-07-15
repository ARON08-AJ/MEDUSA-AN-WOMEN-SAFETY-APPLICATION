package com.womensafety.eps.data.remote

import com.google.gson.annotations.SerializedName
import com.womensafety.eps.data.model.SafetyStatus

/**
 * API request to analyze route segments
 */
data class RouteAnalysisRequest(
    @SerializedName("route_id") val routeId: String,
    @SerializedName("segments") val segments: List<SegmentData>
)

data class SegmentData(
    @SerializedName("segment_id") val segmentId: String,
    @SerializedName("road_name") val roadName: String,
    @SerializedName("start_lat") val startLat: Double,
    @SerializedName("start_lng") val startLng: Double,
    @SerializedName("end_lat") val endLat: Double,
    @SerializedName("end_lng") val endLng: Double,
    @SerializedName("segment_order") val segmentOrder: Int
)

/**
 * API response from backend after DeepSeek analysis
 */
data class RouteAnalysisResponse(
    @SerializedName("route_id") val routeId: String,
    @SerializedName("segment_results") val segmentResults: List<SegmentResult>,
    @SerializedName("processed_at") val processedAt: Long
)

data class SegmentResult(
    @SerializedName("segment_id") val segmentId: String,
    @SerializedName("safety_status") val safetyStatus: SafetyStatus,
    @SerializedName("confidence") val confidence: Float,
    @SerializedName("summary") val summary: String,
    @SerializedName("keywords") val keywords: List<String>,
    @SerializedName("crime_types") val crimeTypes: List<String>,
    @SerializedName("explanation") val explanation: String,
    @SerializedName("sources_count") val sourcesCount: Int
)

/**
 * Request to get cached analysis for specific segments
 */
data class CachedAnalysisRequest(
    @SerializedName("segment_ids") val segmentIds: List<String>
)

/**
 * Local AI summary to send to backend for final reasoning
 */
data class LocalSummarySubmission(
    @SerializedName("segment_id") val segmentId: String,
    @SerializedName("summary") val summary: String,
    @SerializedName("keywords") val keywords: List<String>,
    @SerializedName("crime_types") val crimeTypes: List<String>,
    @SerializedName("severity_hint") val severityHint: String?
)

data class HomeFeedRequest(
    @SerializedName("area") val area: String? = null,
    @SerializedName("username") val username: String? = null,
    @SerializedName("latitude") val latitude: Double? = null,
    @SerializedName("longitude") val longitude: Double? = null,
    @SerializedName("max_results") val maxResults: Int = 6
)

data class HomeFeedResponse(
    @SerializedName("featured") val featured: HomeFeedFeatured,
    @SerializedName("rails") val rails: List<HomeFeedSection>,
    @SerializedName("updated_at") val updatedAt: Long,
    @SerializedName("source_area") val sourceArea: String? = null
)

data class HomeFeedFeatured(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String,
    @SerializedName("subtitle") val subtitle: String,
    @SerializedName("description") val description: String,
    @SerializedName("preview_url") val previewUrl: String = "",
    @SerializedName("badge") val badge: String = "Live"
)

data class HomeFeedSection(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String,
    @SerializedName("items") val items: List<HomeFeedItem>
)

data class HomeFeedItem(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String,
    @SerializedName("subtitle") val subtitle: String,
    @SerializedName("card_tint") val cardTint: Int,
    @SerializedName("progress") val progress: Float = 0f,
    @SerializedName("is_live") val isLive: Boolean = false
)

data class GeocodeResult(
    @SerializedName("name") val name: String,
    @SerializedName("region") val region: String? = null,
    @SerializedName("lat") val lat: Double,
    @SerializedName("lng") val lng: Double,
    @SerializedName("display_name") val displayName: String? = null
)

data class ScrapeRouteResponse(
    @SerializedName("route_id") val routeId: String,
    @SerializedName("segment_data") val segmentData: Map<String, List<WebData>>
)

data class WebData(
    val source: String,
    val title: String,
    val content: String,
    val url: String? = null
)
