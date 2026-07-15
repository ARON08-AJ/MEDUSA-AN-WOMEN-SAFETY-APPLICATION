package com.womensafety.eps.data.remote

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BODY
    }

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun buildRetrofit(baseUrl: String): Retrofit {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    private val directionsRetrofit = Retrofit.Builder()
        .baseUrl("https://api.openrouteservice.org/")
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val directionsApiService: DirectionsApiService = directionsRetrofit.create(DirectionsApiService::class.java)

    private val nominatimRetrofit = buildRetrofit("https://nominatim.openstreetmap.org/")

    val geocodeApiService: GeocodeApiService = nominatimRetrofit.create(GeocodeApiService::class.java)

    val reverseGeocodeApiService: ReverseGeocodeApiService =
        nominatimRetrofit.create(ReverseGeocodeApiService::class.java)
}
