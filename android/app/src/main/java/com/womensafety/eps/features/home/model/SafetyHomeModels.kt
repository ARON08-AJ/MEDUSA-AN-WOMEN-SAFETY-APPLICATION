package com.womensafety.eps.features.home.model

data class FeaturedSafetyStream(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val previewUrl: String,
    val badge: String
)

data class SafetyCardItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val cardTint: Int,
    val progress: Float,
    val isLive: Boolean
)

data class SafetyRailSection(
    val id: String,
    val title: String,
    val items: List<SafetyCardItem>
)

data class SafetyHomeFeed(
    val featured: FeaturedSafetyStream,
    val rails: List<SafetyRailSection>
)

data class SafetyHomeUiState(
    val isLoading: Boolean = true,
    val featured: FeaturedSafetyStream? = null,
    val rails: List<SafetyRailSection> = emptyList()
)
