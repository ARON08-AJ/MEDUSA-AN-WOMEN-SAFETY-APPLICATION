package com.womensafety.eps.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

interface ReverseGeocodeApiService {
    @GET("reverse")
    suspend fun reverseGeocode(
        @Header("User-Agent") userAgent: String,
        @Query("format") format: String = "jsonv2",
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("zoom") zoom: Int = 16,
        @Query("addressdetails") addressDetails: Int = 1
    ): Response<ReverseGeocodeResponse>
}

interface GeocodeApiService {
    @GET("search")
    suspend fun searchPlaces(
        @Header("User-Agent") userAgent: String,
        @Query("format") format: String = "jsonv2",
        @Query("q") query: String,
        @Query("limit") limit: Int = 5,
        @Query("addressdetails") addressDetails: Int = 1
    ): Response<List<NominatimSearchResult>>
}

data class ReverseGeocodeResponse(
    val display_name: String? = null,
    val address: ReverseGeocodeAddress? = null
)

data class NominatimSearchResult(
    @SerializedName("display_name") val displayName: String? = null,
    val name: String? = null,
    val lat: String? = null,
    val lon: String? = null,
    val address: ReverseGeocodeAddress? = null
)

data class ReverseGeocodeAddress(
    val road: String? = null,
    val suburb: String? = null,
    val city: String? = null,
    val town: String? = null,
    val village: String? = null,
    val state: String? = null,
    val postcode: String? = null
)
