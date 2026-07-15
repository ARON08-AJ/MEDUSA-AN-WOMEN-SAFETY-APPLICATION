package com.womensafety.eps.features.home.data

import android.content.Context
import com.womensafety.eps.features.home.model.FeaturedSafetyStream
import com.womensafety.eps.features.home.model.SafetyCardItem
import com.womensafety.eps.features.home.model.SafetyHomeFeed
import com.womensafety.eps.features.home.model.SafetyRailSection
import java.util.Locale

interface SafetyHomeRepository {
    suspend fun fetchHomeFeed(): SafetyHomeFeed
}

class DefaultSafetyHomeRepository(
    private val context: Context
) : SafetyHomeRepository {

    override suspend fun fetchHomeFeed(): SafetyHomeFeed {
        val prefs = context.getSharedPreferences("women_safety_prefs", Context.MODE_PRIVATE)
        val username = prefs.getString("username", null).orEmpty().trim()
        val savedArea = getSavedArea(prefs, username)

        return buildLocalFallbackFeed(username, savedArea)
    }

    private fun buildLocalFallbackFeed(username: String, area: String): SafetyHomeFeed {
        val profileLabel = username.takeIf { it.isNotBlank() }
            ?.replaceFirstChar { char ->
                if (char.isLowerCase()) char.titlecase(Locale.getDefault()) else char.toString()
            }
            ?: "there"
        val areaLabel = area.ifBlank { "your area" }

        val featured = FeaturedSafetyStream(
            id = "featured_news",
            title = "Latest safety news for $areaLabel",
            subtitle = "Hello $profileLabel • personalized bulletin",
            description = "Neighborhood advisories, route notes, and emergency actions are grouped for $areaLabel so the first screen stays useful.",
            previewUrl = "",
            badge = "Local"
        )

        val localUpdates = SafetyRailSection(
            id = "local_updates",
            title = "Top updates near $areaLabel",
            items = listOf(
                SafetyCardItem(
                    id = "lu_1",
                    title = "Well-lit route watch",
                    subtitle = "$areaLabel • updated moments ago",
                    cardTint = 0xFFD9F2FF.toInt(),
                    progress = 0.78f,
                    isLive = true
                ),
                SafetyCardItem(
                    id = "lu_2",
                    title = "Transit safety check",
                    subtitle = "$areaLabel • corridor attention",
                    cardTint = 0xFFDDF7E8.toInt(),
                    progress = 0.52f,
                    isLive = false
                ),
                SafetyCardItem(
                    id = "lu_3",
                    title = "Community patrol note",
                    subtitle = "$areaLabel • verified alert",
                    cardTint = 0xFFFFF1D6.toInt(),
                    progress = 0.34f,
                    isLive = false
                )
            )
        )

        val recommendedActions = SafetyRailSection(
            id = "recommended_actions",
            title = "Recommended for you",
            items = listOf(
                SafetyCardItem(
                    id = "ra_1",
                    title = "Safety briefing",
                    subtitle = "Open your route map before leaving",
                    cardTint = 0xFFFDE2E7.toInt(),
                    progress = 0.22f,
                    isLive = false
                ),
                SafetyCardItem(
                    id = "ra_2",
                    title = "Trusted contacts",
                    subtitle = "Share live journey details",
                    cardTint = 0xFFE3E8FF.toInt(),
                    progress = 0.18f,
                    isLive = false
                ),
                SafetyCardItem(
                    id = "ra_3",
                    title = "Emergency trigger",
                    subtitle = "Power + volume shortcut is ready",
                    cardTint = 0xFFFCE7F3.toInt(),
                    progress = 0.12f,
                    isLive = true
                ),
                SafetyCardItem(
                    id = "ra_4",
                    title = "Safe zone radar",
                    subtitle = "View high-attention pockets nearby",
                    cardTint = 0xFFE0F7FA.toInt(),
                    progress = 0.41f,
                    isLive = false
                )
            )
        )

        val newsDigest = SafetyRailSection(
            id = "news_digest",
            title = "News digest for $areaLabel",
            items = listOf(
                SafetyCardItem(
                    id = "nd_1",
                    title = "Route updates",
                    subtitle = "Fresh local guidance is ready",
                    cardTint = 0xFFD9F2FF.toInt(),
                    progress = 0.66f,
                    isLive = true
                ),
                SafetyCardItem(
                    id = "nd_2",
                    title = "Weather + visibility",
                    subtitle = "Check conditions before travel",
                    cardTint = 0xFFDDF7E8.toInt(),
                    progress = 0.28f,
                    isLive = false
                ),
                SafetyCardItem(
                    id = "nd_3",
                    title = "Emergency helplines",
                    subtitle = "Pinned for quick access",
                    cardTint = 0xFFFFE4E6.toInt(),
                    progress = 0.1f,
                    isLive = false
                )
            )
        )

        return SafetyHomeFeed(
            featured = featured,
            rails = listOf(localUpdates, recommendedActions, newsDigest)
        )
    }

    private fun getSavedArea(prefs: android.content.SharedPreferences, username: String): String {
        if (username.isBlank()) return ""
        return prefs.getString("home_area_$username", null)?.trim().orEmpty()
    }
}
