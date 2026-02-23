package com.womensafety.eps.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Cached safety report from backend analysis
 */
@Entity(tableName = "safety_reports")
data class SafetyReport(
    @PrimaryKey
    val reportId: String,
    val segmentId: String,
    val safetyStatus: SafetyStatus,
    val confidence: Float,
    val summary: String, // LLaMA summarized content
    val keywords: List<String> = emptyList(),
    val crimeTypes: List<String> = emptyList(),
    val severity: String? = null,
    val sourcesCount: Int = 0,
    val lastFetchedAt: Long,
    val expiresAt: Long, // Cache expiration time
    val explanation: String
)

/**
 * Web source information used for analysis
 */
data class WebSource(
    val url: String,
    val title: String,
    val snippet: String,
    val publishedDate: String? = null,
    val source: String // "duckduckgo", "wikipedia", "crime_data"
)

/**
 * Local AI summary result (from LLaMA 3.2 - 1B)
 */
data class LocalAISummary(
    val segmentId: String,
    val rawContent: String,
    val summary: String,
    val keywords: List<String>,
    val crimeTypes: List<String>,
    val severityHint: String?, // "high", "medium", "low"
    val processedAt: Long = System.currentTimeMillis()
)
