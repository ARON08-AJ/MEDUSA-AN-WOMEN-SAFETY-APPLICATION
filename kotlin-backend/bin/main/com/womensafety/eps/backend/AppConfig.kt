package com.womensafety.eps.backend

import java.nio.file.Path
import java.nio.file.Paths

object AppConfig {
    private fun env(name: String): String? = System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }

    private fun env(name: String, default: String): String = env(name) ?: default

    val appName: String = env("APP_NAME", "Women Safety EPS Backend")
    val port: Int = env("PORT", "8000").toIntOrNull() ?: 8000
    val apiVersion: String = env("API_VERSION", "v1")
    val cacheExpiryHours: Long = env("CACHE_EXPIRY_HOURS", "24").toLongOrNull() ?: 24L
    val maxSearchResults: Int = env("MAX_SEARCH_RESULTS", "10").toIntOrNull() ?: 10
    val sqlitePath: Path = resolveSqlitePath()
    val websiteDir: String? = env("WEBSITE_DIR")
    val nvidiaApiKey: String = env("NVIDIA_API_KEY") ?: ""
    val nvidiaBaseUrl: String = env("NVIDIA_BASE_URL", "https://integrate.api.nvidia.com/v1")
    val nvidiaAnalysisModel: String = env("NVIDIA_ANALYSIS_MODEL", "deepseek-ai/deepseek-v3.2")
    val nvidiaWebModel: String = env("NVIDIA_WEB_MODEL", "meta/llama-3.3-70b-instruct")
    val orsBaseUrl: String = env("ORS_BASE_URL", "https://api.openrouteservice.org")
    val orsApiKey: String = env("ORS_API_KEY") ?: ""
    val mailjetApiKey: String = env("MAILJET_API_KEY") ?: ""
    val mailjetSecretKey: String = env("MAILJET_SECRET_KEY") ?: ""
    val mailjetFromEmail: String = env("MAILJET_FROM_EMAIL", "krishkanthkrce@gmail.com")
    val mailjetFromName: String = env("MAILJET_FROM_NAME", "Women Safety EPS - Emergency Alert")
    val userAgent: String = env("USER_AGENT", "WomenSafetyEPS/1.0")
    val allowedOrigins: String = env("ALLOWED_ORIGINS", "*")

    private fun resolveSqlitePath(): Path {
        val explicit = env("SQLITE_PATH")
        if (!explicit.isNullOrBlank()) {
            return Paths.get(explicit).toAbsolutePath().normalize()
        }

        val databaseUrl = env("DATABASE_URL")
        if (!databaseUrl.isNullOrBlank() && databaseUrl.startsWith("sqlite:///")) {
            return Paths.get(databaseUrl.removePrefix("sqlite:///"))
                .toAbsolutePath()
                .normalize()
        }
        if (!databaseUrl.isNullOrBlank() && databaseUrl.startsWith("sqlite://")) {
            return Paths.get(databaseUrl.removePrefix("sqlite://"))
                .toAbsolutePath()
                .normalize()
        }

        return Paths.get("women_safety.db").toAbsolutePath().normalize()
    }
}
