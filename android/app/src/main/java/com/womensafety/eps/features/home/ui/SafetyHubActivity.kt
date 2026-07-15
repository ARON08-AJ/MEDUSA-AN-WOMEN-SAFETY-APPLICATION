package com.womensafety.eps.features.home.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.womensafety.eps.designsystem.SafetyTheme
import com.womensafety.eps.designsystem.SafetyTokens
import com.womensafety.eps.features.home.model.FeaturedSafetyStream
import com.womensafety.eps.features.home.model.SafetyCardItem
import com.womensafety.eps.features.home.model.SafetyHomeUiState
import com.womensafety.eps.features.home.model.SafetyRailSection
import com.womensafety.eps.ui.MainActivity

class SafetyHubActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SafetyTheme {
                val homeViewModel: SafetyHomeViewModel = viewModel(factory = SafetyHomeViewModel.Factory(application))
                val uiState by homeViewModel.uiState.collectAsStateWithLifecycle()

                SafetyHubScreen(
                    uiState = uiState,
                    onCardClick = homeViewModel::selectCard,
                    onOpenSafetyMap = {
                        startActivity(Intent(this@SafetyHubActivity, MainActivity::class.java))
                    }
                )
            }
        }
    }
}

@Composable
private fun SafetyHubScreen(
    uiState: SafetyHomeUiState,
    onCardClick: (SafetyCardItem) -> Unit,
    onOpenSafetyMap: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF8FBFF),
                        SafetyTokens.Night950,
                        Color(0xFFEAF4FF)
                    )
                )
            )
    ) {
        val isExpanded = maxWidth >= 840.dp
        val railCardWidth = if (isExpanded) 220.dp else 168.dp

        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = SafetyTokens.AccentCyan)
            }
            return@BoxWithConstraints
        }

        val featured = uiState.featured ?: return@BoxWithConstraints

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = SafetyTokens.Space8),
            verticalArrangement = Arrangement.spacedBy(SafetyTokens.Space5)
        ) {
            item {
                HomeTopBar(
                    areaSummary = featured.subtitle,
                    onOpenSafetyMap = onOpenSafetyMap
                )
            }

            item {
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(animationSpec = tween(650)) +
                        slideInVertically(animationSpec = tween(650), initialOffsetY = { it / 4 })
                ) {
                    HeroSection(
                        featured = featured,
                        isExpanded = isExpanded,
                        onOpenSafetyMap = onOpenSafetyMap
                    )
                }
            }

            items(uiState.rails, key = { it.id }) { section ->
                RailSection(
                    section = section,
                    cardWidth = railCardWidth,
                    selectedId = featured.id,
                    onCardClick = onCardClick
                )
            }
        }
    }
}

@Composable
private fun HomeTopBar(
    areaSummary: String,
    onOpenSafetyMap: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = SafetyTokens.Space6, vertical = SafetyTokens.Space3),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SafetyTokens.Space1)) {
            Text(
                text = "Women Safety EPS",
                style = MaterialTheme.typography.headlineMedium,
                color = SafetyTokens.TextPrimary
            )
            Text(
                text = areaSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = SafetyTokens.TextSecondary
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(SafetyTokens.Space2),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {}) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsNone,
                    contentDescription = "Notifications",
                    tint = SafetyTokens.TextPrimary
                )
            }
            FilledTonalButton(onClick = onOpenSafetyMap) {
                Icon(imageVector = Icons.Rounded.Explore, contentDescription = null)
                Spacer(modifier = Modifier.width(SafetyTokens.Space2))
                Text(text = "Open Map")
            }
        }
    }
}

@Composable
private fun HeroSection(
    featured: FeaturedSafetyStream,
    isExpanded: Boolean,
    onOpenSafetyMap: () -> Unit
) {
    val containerModifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = SafetyTokens.Space6)

    if (isExpanded) {
        Row(
            modifier = containerModifier,
            horizontalArrangement = Arrangement.spacedBy(SafetyTokens.Space5)
        ) {
            HeroBriefingCard(
                featured = featured,
                onOpenSafetyMap = onOpenSafetyMap,
                modifier = Modifier.weight(1f)
            )
            QuickHighlightsPanel(
                modifier = Modifier.width(280.dp)
            )
        }
    } else {
        Column(
            modifier = containerModifier,
            verticalArrangement = Arrangement.spacedBy(SafetyTokens.Space4)
        ) {
            HeroBriefingCard(
                featured = featured,
                onOpenSafetyMap = onOpenSafetyMap
            )
            QuickHighlightsPanel(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun HeroBriefingCard(
    featured: FeaturedSafetyStream,
    onOpenSafetyMap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(SafetyTokens.HeroAspectRatio)
            .shadow(elevation = 16.dp, shape = RoundedCornerShape(SafetyTokens.RadiusXL))
            .clip(RoundedCornerShape(SafetyTokens.RadiusXL)),
        color = SafetyTokens.Night900
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0x140EA5E9),
                                Color(0xCCFFFFFF)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(SafetyTokens.Space6),
                verticalArrangement = Arrangement.spacedBy(SafetyTokens.Space3)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SafetyTokens.Space2)
                ) {
                    AssistChip(
                        onClick = {},
                        label = { Text(text = featured.badge) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Campaign,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = SafetyTokens.AccentBlue,
                            labelColor = Color(0xFF031724),
                            leadingIconContentColor = Color(0xFF031724)
                        )
                    )
                    Text(
                        text = featured.subtitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = SafetyTokens.TextSecondary
                    )
                }

                Text(
                    text = featured.title,
                    style = MaterialTheme.typography.displayLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = SafetyTokens.TextPrimary
                )

                Text(
                    text = featured.description,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = SafetyTokens.TextSecondary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(SafetyTokens.Space3),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(onClick = onOpenSafetyMap) {
                        Icon(imageVector = Icons.Rounded.Shield, contentDescription = null)
                        Spacer(modifier = Modifier.width(SafetyTokens.Space2))
                        Text(text = "Open Map")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickHighlightsPanel(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Color(0xFFFFFFFF),
        shape = RoundedCornerShape(SafetyTokens.RadiusL)
    ) {
        Column(
            modifier = Modifier.padding(SafetyTokens.Space5),
            verticalArrangement = Arrangement.spacedBy(SafetyTokens.Space4)
        ) {
            Text(
                text = "Local briefing",
                style = MaterialTheme.typography.titleLarge,
                color = SafetyTokens.TextPrimary
            )

            HighlightRow(label = "Area updates", value = "Fresh")
            HighlightRow(label = "Map status", value = "Ready")
            HighlightRow(label = "SOS path", value = "One tap")

            HorizontalDivider(color = Color(0x334D648F))

            Text(
                text = "The home screen now focuses on nearby advisories and fast actions instead of looping video.",
                style = MaterialTheme.typography.bodyMedium,
                color = SafetyTokens.TextSecondary
            )
        }
    }
}

@Composable
private fun HighlightRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = SafetyTokens.TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = SafetyTokens.AccentAmber,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun RailSection(
    section: SafetyRailSection,
    cardWidth: androidx.compose.ui.unit.Dp,
    selectedId: String,
    onCardClick: (SafetyCardItem) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(SafetyTokens.Space3)
    ) {
        Text(
            text = section.title,
            style = MaterialTheme.typography.headlineMedium,
            color = SafetyTokens.TextPrimary,
            modifier = Modifier.padding(horizontal = SafetyTokens.Space6)
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(SafetyTokens.Space3),
            contentPadding = PaddingValues(horizontal = SafetyTokens.Space6)
        ) {
            items(section.items, key = { it.id }) { card ->
                SafetyRailCard(
                    item = card,
                    isSelected = card.id == selectedId,
                    width = cardWidth,
                    onClick = { onCardClick(card) }
                )
            }
        }
    }
}

@Composable
private fun SafetyRailCard(
    item: SafetyCardItem,
    isSelected: Boolean,
    width: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "livePulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "liveAlpha"
    )

    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.04f else 1f,
        animationSpec = tween(durationMillis = 240),
        label = "cardScale"
    )

    Surface(
        modifier = Modifier
            .width(width)
            .height(196.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(SafetyTokens.RadiusL))
            .clickable(onClick = onClick),
        color = Color(item.cardTint),
        shape = RoundedCornerShape(SafetyTokens.RadiusL)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0x1AFFFFFF),
                                Color(0xCCFFFFFF)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(SafetyTokens.Space4),
                verticalArrangement = Arrangement.spacedBy(SafetyTokens.Space2)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SafetyTokens.Space2)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsNone,
                        contentDescription = null,
                        tint = SafetyTokens.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = SafetyTokens.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = SafetyTokens.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (item.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { item.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = SafetyTokens.AccentCyan,
                        trackColor = Color(0x4DB8C1D9)
                    )
                }
            }

            if (item.isLive) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(SafetyTokens.Space3)
                        .alpha(pulseAlpha),
                    shape = RoundedCornerShape(SafetyTokens.RadiusM),
                    color = Color(0xFF0EA5E9)
                ) {
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = SafetyTokens.Space3, vertical = SafetyTokens.Space1)
                    )
                }
            }
        }
    }
}
