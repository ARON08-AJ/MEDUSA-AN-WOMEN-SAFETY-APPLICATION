package com.womensafety.eps.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

/**
 * API service for user authentication
 */
interface AuthApiService {

    /**
     * Register a new user
     */
    @POST("/api/auth/register")
    suspend fun register(
        @Body request: AuthRequest
    ): Response<AuthResponse>

    /**
     * Login existing user
     */
    @POST("/api/auth/login")
    suspend fun login(
        @Body request: AuthRequest
    ): Response<AuthResponse>

    /**
     * Logout current user
     */
    @POST("/api/auth/logout")
    suspend fun logout(
        @Header("Authorization") token: String
    ): Response<Unit>

    /**
     * Get current user info
     */
    @GET("/api/auth/me")
    suspend fun getCurrentUser(
        @Header("Authorization") token: String
    ): Response<UserInfo>
}

data class AuthRequest(
    val username: String,
    val password: String
)

data class AuthResponse(
    val token: String,
    val username: String
)

data class UserInfo(
    val id: Int,
    val username: String
)
