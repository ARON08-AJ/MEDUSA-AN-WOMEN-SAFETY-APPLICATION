package com.womensafety.eps.data.remote

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface DirectionsApiService {
    @GET("v2/directions/driving-car")
    suspend fun getDirections(
        @Query("api_key") apiKey: String,
        @Query("start") start: String, // format: "longitude,latitude"
        @Query("end") end: String,     // format: "longitude,latitude"
        @Query("alternative_routes") alternatives: Boolean = false
    ): Response<OrsDirectionsResponse>
}

data class OrsDirectionsResponse(
    val features: List<OrsFeature>
)

data class OrsFeature(
    val geometry: OrsGeometry,
    val properties: OrsProperties
)

data class OrsGeometry(
    val coordinates: List<List<Double>> // [longitude, latitude]
)

data class OrsProperties(
    val summary: OrsSummary? = null,
    val segments: List<OrsSegment> = emptyList()
)

data class OrsSummary(
    val distance: Double,
    val duration: Double
)

data class OrsSegment(
    val distance: Double,
    val duration: Double
)
