package com.womensafety.eps.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface SafetyApiService {

    /**
     * Fetch personalized area-based home feed
     */
    @POST("/api/v1/home-feed")
    suspend fun getHomeFeed(
        @Body request: HomeFeedRequest
    ): Response<HomeFeedResponse>

    /**
     * Search for places and addresses to drive route origin/destination autocomplete
     */
    @GET("/api/v1/geocode")
    suspend fun geocodePlaces(
        @Query("q") query: String,
        @Query("limit") limit: Int = 5
    ): Response<List<GeocodeResult>>
    
    /**
     * Submit route for full analysis
     * Backend will fetch web data, process with LLaMA summaries, 
     * and use DeepSeek for final decision
     */
    @POST("/api/v1/analyze-route")
    suspend fun analyzeRoute(
        @Body request: RouteAnalysisRequest
    ): Response<RouteAnalysisResponse>
    
    /**
     * Fetch web data to be summarized locally
     */
    @POST("/api/v1/scrape-route")
    suspend fun scrapeRoute(
        @Body request: RouteAnalysisRequest
    ): Response<ScrapeRouteResponse>
    
    /**
     * Get cached analysis results for specific segments
     */
    @POST("/api/v1/get-cached-analysis")
    suspend fun getCachedAnalysis(
        @Body request: CachedAnalysisRequest
    ): Response<RouteAnalysisResponse>
    
    /**
     * Submit local AI summary for cloud reasoning
     * Used when device processes content locally
     */
    @POST("/api/v1/submit-local-summary")
    suspend fun submitLocalSummary(
        @Body summary: LocalSummarySubmission
    ): Response<SegmentResult>
    
    /**
     * Health check endpoint
     */
    @GET("/api/v1/health")
    suspend fun healthCheck(): Response<Map<String, String>>
}
