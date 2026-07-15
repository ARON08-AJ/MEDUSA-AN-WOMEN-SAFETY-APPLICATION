package com.womensafety.eps.backend

data class AuthRequest(
    val username: String = "",
    val password: String = ""
)

data class AuthResponse(
    val token: String,
    val username: String
)

data class UserInfo(
    val id: Int,
    val username: String
)

data class ContactDto(
    val id: String,
    val name: String,
    val phone: String = "",
    val email: String = ""
)

data class ContactRequest(
    val name: String = "",
    val phone: String = "",
    val email: String = ""
)

enum class SafetyStatus {
    SAFE,
    CAUTION,
    UNSAFE,
    UNKNOWN
}

data class SegmentData(
    val segmentId: String = "",
    val roadName: String = "",
    val startLat: Double = 0.0,
    val startLng: Double = 0.0,
    val endLat: Double = 0.0,
    val endLng: Double = 0.0,
    val segmentOrder: Int = 0
)

data class RouteAnalysisRequest(
    val routeId: String = "",
    val segments: List<SegmentData> = emptyList()
)

data class CachedAnalysisRequest(
    val segmentIds: List<String> = emptyList()
)

data class LocalSummarySubmission(
    val segmentId: String = "",
    val summary: String = "",
    val keywords: List<String> = emptyList(),
    val crimeTypes: List<String> = emptyList(),
    val severityHint: String? = null
)

data class HomeFeedRequest(
    val area: String? = null,
    val username: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val maxResults: Int = 6
)

data class HomeFeedItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val cardTint: Int,
    val progress: Float = 0f,
    val isLive: Boolean = false
)

data class HomeFeedSection(
    val id: String,
    val title: String,
    val items: List<HomeFeedItem>
)

data class HomeFeedFeatured(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val previewUrl: String = "",
    val badge: String = "Live"
)

data class HomeFeedResponse(
    val featured: HomeFeedFeatured,
    val rails: List<HomeFeedSection>,
    val updatedAt: Long,
    val sourceArea: String? = null
)

data class GeocodeResult(
    val name: String,
    val region: String? = null,
    val lat: Double,
    val lng: Double,
    val displayName: String? = null
)

data class ReverseGeocodeResult(
    val road: String = "",
    val suburb: String = "",
    val city: String = "",
    val state: String = "",
    val displayName: String = ""
)

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String
)

data class SearchResponse(
    val query: String,
    val results: List<SearchResult>
)

data class WebData(
    val source: String,
    val title: String,
    val content: String,
    val url: String? = null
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

data class RouteAnalysisResponse(
    val routeId: String,
    val segmentResults: List<SegmentResult>,
    val processedAt: Long
)

data class ScrapeRouteResponse(
    val routeId: String,
    val segmentData: Map<String, List<WebData>>
)

data class AnalyzeRequest(
    val roadName: String = "Unknown Road",
    val webData: List<WebData> = emptyList(),
    val poiData: Map<String, Int> = emptyMap(),
    val segmentId: String = "unknown",
    val travelHour: Int = -1
)

data class PlacesBulkRequest(
    val coords: List<List<Double>> = emptyList()
)

data class BulkPoiMetrics(
    val barsAndPubs: Int = 0,
    val alcoholShops: Int = 0,
    val policeStations: Int = 0,
    val hospitals: Int = 0
)

data class PoiEntry(
    val name: String,
    val phone: String = "",
    val distanceM: Int = 0,
    val website: String = ""
)

data class NearbyPoisResponse(
    val police: List<PoiEntry> = emptyList(),
    val hospitals: List<PoiEntry> = emptyList(),
    val restaurants: List<PoiEntry> = emptyList(),
    val shops: List<PoiEntry> = emptyList()
)

data class SosEmailRequest(
    val lat: Double? = null,
    val lng: Double? = null,
    val locationName: String = "Unknown location",
    val safetyStatus: String = "UNKNOWN",
    val reason: String = "SOS triggered",
    val offlineSince: String? = null,
    val journeyStart: String? = null,
    val avgPaceMinKm: Double? = null,
    val suspiciousActivity: List<String> = emptyList(),
    val contacts: List<ContactDto> = emptyList(),
    val tripDistanceKm: Double = 0.0
)

data class EmailError(
    val email: String,
    val error: String
)

data class SosEmailResponse(
    val sent: Int,
    val emails: List<String>,
    val errors: List<EmailError>
)

data class HealthResponse(
    val status: String,
    val database: String,
    val aiService: String
)
