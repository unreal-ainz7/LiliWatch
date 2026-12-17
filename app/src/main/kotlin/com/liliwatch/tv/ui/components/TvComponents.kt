package com.liliwatch.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.util.Locale
import kotlin.math.roundToInt
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.liliwatch.tv.R
import com.liliwatch.tv.domain.model.Anime
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliDimens
import com.liliwatch.tv.ui.theme.LiliFocusBorder
import com.liliwatch.tv.ui.theme.LiliNavigationBackground
import com.liliwatch.tv.ui.theme.LiliOnPrimary
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliPrimaryContainer
import com.liliwatch.tv.ui.theme.LiliSecondary
import com.liliwatch.tv.ui.theme.LiliSubtleBorder
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliSurfaceElevated
import com.liliwatch.tv.ui.theme.LiliSurfaceVariant
import com.liliwatch.tv.ui.theme.LiliTextMuted
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary
import com.liliwatch.tv.ui.theme.LiliTypographyTokens

enum class RailDestination {
    HOME,
    SEARCH,
    CATALOG,
    LIST,
    HISTORY,
    SETTINGS,
}

/**
 * Icon-first navigation rail that reveals the focused destination without crowding the screen.
 */
@Composable
fun TvNavigationRail(
    selected: RailDestination,
    onSelectHome: () -> Unit,
    onSelectSearch: () -> Unit,
    onSelectSettings: () -> Unit,
    onSelectList: () -> Unit = {},
    onSelectHistory: () -> Unit = {},
    onSelectCatalog: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val railExpanded = true

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(LiliDimens.navigationWidth)
            .background(LiliNavigationBackground)
            .border(width = 1.dp, color = LiliSubtleBorder.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(
                    horizontal = if (railExpanded) 7.dp else 4.dp,
                    vertical = 6.dp,
                ),
            ) {
                Box(
                    modifier = Modifier
                        .size(if (railExpanded) 38.dp else 34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(LiliPrimary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.app_name),
                        tint = LiliOnPrimary,
                        modifier = Modifier.size(21.dp),
                    )
                }
                if (railExpanded) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = LiliTypographyTokens.navigation.copy(fontWeight = FontWeight.Bold),
                        color = LiliTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                RailNavItem(
                    destination = RailDestination.HOME,
                    label = stringResource(R.string.navigation_home),
                    expanded = railExpanded,
                    isSelected = selected == RailDestination.HOME,
                    onClick = onSelectHome,
                    onFocusChanged = {},
                )
                RailNavItem(
                    destination = RailDestination.SEARCH,
                    label = stringResource(R.string.navigation_search),
                    expanded = railExpanded,
                    isSelected = selected == RailDestination.SEARCH,
                    onClick = onSelectSearch,
                    onFocusChanged = {},
                )
                RailNavItem(
                    destination = RailDestination.CATALOG,
                    label = stringResource(R.string.navigation_catalog),
                    expanded = railExpanded,
                    isSelected = selected == RailDestination.CATALOG,
                    onClick = onSelectCatalog,
                    onFocusChanged = {},
                )
                RailNavItem(
                    destination = RailDestination.LIST,
                    label = stringResource(R.string.navigation_my_list),
                    expanded = railExpanded,
                    isSelected = selected == RailDestination.LIST,
                    onClick = onSelectList,
                    onFocusChanged = {},
                )
                RailNavItem(
                    destination = RailDestination.HISTORY,
                    label = stringResource(R.string.navigation_history),
                    expanded = railExpanded,
                    isSelected = selected == RailDestination.HISTORY,
                    onClick = onSelectHistory,
                    onFocusChanged = {},
                )
                RailNavItem(
                    destination = RailDestination.SETTINGS,
                    label = stringResource(R.string.navigation_settings),
                    expanded = railExpanded,
                    isSelected = selected == RailDestination.SETTINGS,
                    onClick = onSelectSettings,
                    onFocusChanged = {},
                )
            }
        }
    }
}

@Composable
fun SideNav(
    selected: RailDestination,
    onSelect: (RailDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    TvNavigationRail(
        selected = selected,
        onSelectHome = { onSelect(RailDestination.HOME) },
        onSelectSearch = { onSelect(RailDestination.SEARCH) },
        onSelectCatalog = { onSelect(RailDestination.CATALOG) },
        onSelectList = { onSelect(RailDestination.LIST) },
        onSelectHistory = { onSelect(RailDestination.HISTORY) },
        onSelectSettings = { onSelect(RailDestination.SETTINGS) },
        modifier = modifier,
    )
}

@Composable
private fun RailNavItem(
    destination: RailDestination,
    label: String,
    expanded: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bgColor = when {
        focused -> LiliSurfaceVariant
        isSelected -> LiliSecondary.copy(alpha = 0.14f)
        else -> Color.Transparent
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .tvFocusable(RoundedCornerShape(16.dp))
            .onFocusChanged {
                focused = it.isFocused
                onFocusChanged(it.isFocused)
            },
        shape = CardDefaults.shape(shape = RoundedCornerShape(16.dp)),
        colors = CardDefaults.colors(
            containerColor = bgColor,
            focusedContainerColor = LiliSurfaceVariant,
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(0.dp, Color.Transparent),
                shape = RoundedCornerShape(16.dp),
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (expanded && (focused || isSelected)) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded && (focused || isSelected)) {
                Arrangement.spacedBy(10.dp)
            } else {
                Arrangement.Center
            },
        ) {
            RailDestinationIcon(
                destination = destination,
                label = label,
                tint = if (focused || isSelected) LiliSecondary else LiliTextSecondary,
            )
            AnimatedVisibility(
                visible = expanded && (focused || isSelected),
                enter = fadeIn(tween(100)),
                exit = fadeOut(tween(80)),
            ) {
                Text(
                    text = label,
                    style = LiliTypographyTokens.navigation,
                    color = if (focused || isSelected) LiliSecondary else LiliTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RailDestinationIcon(
    destination: RailDestination,
    label: String,
    tint: Color,
) {
    when (destination) {
        RailDestination.HOME -> Icon(
            imageVector = Icons.Filled.Home,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        RailDestination.SEARCH -> Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        RailDestination.SETTINGS -> Icon(
            imageVector = Icons.Filled.Settings,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        RailDestination.CATALOG -> Canvas(
            Modifier.size(22.dp).semantics { contentDescription = label },
        ) {
            val gap = 3.dp.toPx()
            val cell = (size.minDimension - gap) / 2f
            for (row in 0..1) {
                for (column in 0..1) {
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(column * (cell + gap), row * (cell + gap)),
                        size = androidx.compose.ui.geometry.Size(cell, cell),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                    )
                }
            }
        }
        RailDestination.LIST -> Canvas(
            Modifier.size(22.dp).semantics { contentDescription = label },
        ) {
            val bookmark = Path().apply {
                moveTo(size.width * 0.25f, size.height * 0.12f)
                lineTo(size.width * 0.75f, size.height * 0.12f)
                lineTo(size.width * 0.75f, size.height * 0.88f)
                lineTo(size.width * 0.5f, size.height * 0.68f)
                lineTo(size.width * 0.25f, size.height * 0.88f)
                close()
            }
            drawPath(bookmark, tint)
        }
        RailDestination.HISTORY -> Canvas(
            Modifier.size(22.dp).semantics { contentDescription = label },
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val strokeWidth = 2.dp.toPx()
            drawCircle(
                color = tint,
                radius = size.minDimension * 0.39f,
                center = center,
                style = Stroke(strokeWidth),
            )
            drawLine(
                color = tint,
                start = center,
                end = Offset(center.x, size.height * 0.27f),
                strokeWidth = strokeWidth,
            )
            drawLine(
                color = tint,
                start = center,
                end = Offset(size.width * 0.68f, size.height * 0.58f),
                strokeWidth = strokeWidth,
            )
        }
    }
}

/**
 * TV-friendly header with clear Back button and title.
 */
@Composable
fun TvScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (onBack != null) {
            Button(
                onClick = onBack,
                shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
                colors = ButtonDefaults.colors(
                    containerColor = LiliSurfaceElevated,
                    contentColor = LiliTextPrimary,
                    focusedContainerColor = LiliPrimaryContainer,
                    focusedContentColor = LiliTextPrimary,
                ),
                border = ButtonDefaults.border(
                    focusedBorder = Border(
                        border = BorderStroke(2.dp, LiliFocusBorder),
                        shape = RoundedCornerShape(10.dp),
                    ),
                ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        modifier = Modifier.size(18.dp),
                    )
                    Text(text = "Retour", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = LiliTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun GenrePill(
    text: String,
    accentColor: Color = LiliPrimary,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.padding(vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = accentColor,
            maxLines = 1,
        )
    }
}

@Composable
fun AnimeRatingStars(
    rating: Double?,
    source: String? = null,
    modifier: Modifier = Modifier,
) {
    val value = rating?.takeIf(Double::isFinite)?.coerceIn(0.0, 10.0) ?: return
    val filledStars = (value / 2.0).roundToInt().coerceIn(0, 5)
    val formattedRating = String.format(Locale.getDefault(), "%.1f/10", value)
    Row(
        modifier = modifier.semantics {
            contentDescription = buildString {
                append("Note ")
                append(formattedRating)
                source?.takeIf(String::isNotBlank)?.let { append(" · $it") }
            }
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = "★".repeat(filledStars),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = Color(0xFFFFC857),
            maxLines = 1,
        )
        Text(
            text = "☆".repeat(5 - filledStars),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = LiliTextMuted,
            maxLines = 1,
        )
        Text(
            text = formattedRating,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = LiliTextPrimary,
            maxLines = 1,
        )
        source?.takeIf(String::isNotBlank)?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = LiliTextMuted,
                maxLines = 1,
            )
        }
    }
}

/**
 * Stylized layered poster artwork used for cards and detail hero sections until real posters exist.
 */
@Composable
fun StylizedPosterArtwork(
    anime: Anime,
    modifier: Modifier = Modifier,
    showMonogram: Boolean = true,
) {
    val initials = remember(anime.title) {
        anime.title
            .split(" ", "'")
            .filter { it.length > 2 }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { anime.title.take(2).uppercase() }
    }

    Box(
        modifier = modifier.background(anime.accentColor),
    ) {
        Box(
            modifier = Modifier
                .size(130.dp)
                .align(Alignment.TopEnd)
                .offset(x = 34.dp, y = (-28).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
        )
        Box(
            modifier = Modifier
                .size(92.dp)
                .align(Alignment.BottomStart)
                .offset(x = (-24).dp, y = 24.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.25f)),
        )
        if (showMonogram) {
            Text(
                text = initials,
                fontSize = 36.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.22f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp),
            )
        }
    }
}

@Composable
fun AnimeArtwork(
    anime: Anime,
    modifier: Modifier = Modifier,
) {
    var imageLoadFailed by remember(anime.id, anime.posterUrl) { mutableStateOf(false) }
    var imageLoading by remember(anime.id, anime.posterUrl) {
        mutableStateOf(!anime.posterUrl.isNullOrBlank())
    }
    Box(modifier = modifier) {
        ArtworkNotFound(
            label = "Affiche introuvable",
            modifier = Modifier.fillMaxSize(),
        )
        if (imageLoading) {
            ArtworkLoadingPlaceholder(Modifier.fillMaxSize())
        }
        val posterUrl = anime.posterUrl
        if (!posterUrl.isNullOrBlank() && !imageLoadFailed) {
            AsyncImage(
                model = posterUrl,
                contentDescription = "Affiche de ${anime.title}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { imageLoading = false },
                onError = {
                    imageLoading = false
                    imageLoadFailed = true
                },
            )
        }
    }
}

@Composable
fun ArtworkNotFound(
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(LiliSurfaceVariant)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(30.dp)) {
            val iconColor = LiliTextMuted
            val strokeWidth = 2.dp.toPx()
            drawRoundRect(
                color = iconColor,
                topLeft = Offset(size.width * 0.12f, size.height * 0.16f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.76f, size.height * 0.68f),
                cornerRadius = CornerRadius(3.dp.toPx()),
                style = Stroke(strokeWidth),
            )
            drawCircle(
                color = iconColor,
                radius = size.minDimension * 0.07f,
                center = Offset(size.width * 0.37f, size.height * 0.39f),
            )
            val landscape = Path().apply {
                moveTo(size.width * 0.2f, size.height * 0.72f)
                lineTo(size.width * 0.43f, size.height * 0.5f)
                lineTo(size.width * 0.57f, size.height * 0.63f)
                lineTo(size.width * 0.68f, size.height * 0.52f)
                lineTo(size.width * 0.8f, size.height * 0.72f)
            }
            drawPath(landscape, iconColor, style = Stroke(strokeWidth))
            drawLine(
                color = iconColor,
                start = Offset(size.width * 0.18f, size.height * 0.84f),
                end = Offset(size.width * 0.82f, size.height * 0.16f),
                strokeWidth = strokeWidth,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = LiliTypographyTokens.navigation,
            color = LiliTextMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Streaming-style poster card with clear focus feedback.
 */
@Composable
fun AnimePosterCard(
    anime: Anime,
    onClick: () -> Unit,
    onFocused: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    statusLabel: String? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    val footerBg = if (isFocused) LiliSurfaceVariant else LiliSurface
    val cardShape = RoundedCornerShape(LiliDimens.cardRadius)

    Card(
        onClick = onClick,
        modifier = modifier
            .width(LiliDimens.posterWidth)
            .height(LiliDimens.posterHeight + 88.dp)
            .tvFocusable(cardShape)
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) {
                    onFocused?.invoke()
                }
            },
        shape = CardDefaults.shape(shape = cardShape),
        colors = CardDefaults.colors(
            containerColor = footerBg,
            focusedContainerColor = LiliSurfaceVariant,
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, LiliSubtleBorder.copy(alpha = 0.6f)),
                shape = cardShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(0.dp, Color.Transparent),
                shape = cardShape,
            ),
        ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(LiliDimens.posterHeight),
            ) {
                AnimeArtwork(
                    anime = anime,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.58f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = statusLabel ?: if (anime.seasons.isNotEmpty()) {
                            "${anime.seasons.size} saisons"
                        } else {
                            "Anime"
                        },
                        style = LiliTypographyTokens.navigation,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = anime.genres.firstOrNull().orEmpty(),
                    style = LiliTypographyTokens.navigation,
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(footerBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = anime.title,
                    style = LiliTypographyTokens.secondary,
                    color = LiliTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
