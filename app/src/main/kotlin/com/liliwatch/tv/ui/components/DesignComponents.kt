package com.liliwatch.tv.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Border
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.liliwatch.tv.domain.model.Anime
import com.liliwatch.tv.domain.model.Episode
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliDimens
import com.liliwatch.tv.ui.theme.LiliError
import com.liliwatch.tv.ui.theme.LiliFocusGlow
import com.liliwatch.tv.ui.theme.LiliOnPrimary
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliSecondary
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliSurfaceElevated
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary
import com.liliwatch.tv.ui.theme.LiliTypographyTokens
import com.liliwatch.tv.ui.theme.LiliWatchTheme

fun Modifier.tvFocusable(
    shape: Shape = RoundedCornerShape(LiliDimens.cardRadius),
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) LiliDimens.focusScale else 1f,
        animationSpec = tween(120),
        label = "tv-focus-scale",
    )
    val elevation by animateDpAsState(
        targetValue = if (focused) 10.dp else 0.dp,
        animationSpec = tween(120),
        label = "tv-focus-elevation",
    )

    this
        .onFocusChanged { focused = it.isFocused }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = LiliFocusGlow,
            spotColor = LiliFocusGlow,
        )
        .border(
            width = if (focused) LiliDimens.focusBorder else 0.dp,
            color = if (focused) LiliSecondary else Color.Transparent,
            shape = shape,
        )
}

enum class ActionButtonStyle {
    PRIMARY,
    SECONDARY,
}

@Composable
fun ActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ActionButtonStyle = ActionButtonStyle.PRIMARY,
    enabled: Boolean = true,
) {
    val shape = CircleShape
    val primary = style == ActionButtonStyle.PRIMARY
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(LiliDimens.buttonHeight)
            .tvFocusable(shape),
        shape = ButtonDefaults.shape(shape = shape),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) LiliPrimary else LiliSurfaceElevated,
            contentColor = if (primary) LiliOnPrimary else LiliTextPrimary,
            focusedContainerColor = if (primary) LiliPrimary else LiliSurface,
            focusedContentColor = if (primary) LiliOnPrimary else LiliTextPrimary,
            disabledContainerColor = LiliSurface,
            disabledContentColor = LiliTextSecondary,
        ),
        border = ButtonDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(0.dp, Color.Transparent),
                shape = shape,
            ),
        ),
    ) {
        Text(label, style = LiliTypographyTokens.button)
    }
}

@Composable
fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = CircleShape
    Button(
        onClick = onClick,
        modifier = modifier
            .height(LiliDimens.filterPillHeight)
            .tvFocusable(shape),
        shape = ButtonDefaults.shape(shape = shape),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) LiliSecondary.copy(alpha = 0.16f) else LiliSurface,
            contentColor = if (selected) LiliSecondary else LiliTextSecondary,
            focusedContainerColor = LiliSurfaceElevated,
            focusedContentColor = LiliTextPrimary,
        ),
        border = ButtonDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(0.dp, Color.Transparent),
                shape = shape,
            ),
        ),
    ) {
        Text(label, style = LiliTypographyTokens.secondary)
    }
}

@Composable
fun HeroBanner(
    title: String,
    metadata: String,
    synopsis: String,
    imageUrl: String?,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(500.dp)
            .clip(RoundedCornerShape(LiliDimens.panelRadius))
            .background(LiliSurface),
    ) {
        imageUrl?.takeIf(String::isNotBlank)?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = "Illustration de $title",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            LiliBackground.copy(alpha = 0.93f),
                            LiliBackground.copy(alpha = 0.72f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 54.dp, top = 40.dp, bottom = 40.dp, end = 32.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = LiliTypographyTokens.screenTitle,
                color = LiliTextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (metadata.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = metadata,
                    style = LiliTypographyTokens.secondary,
                    color = LiliTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (synopsis.isNotBlank()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = synopsis,
                    style = LiliTypographyTokens.body,
                    color = LiliTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ActionButton(primaryActionLabel, onPrimaryAction)
                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    ActionButton(
                        label = secondaryActionLabel,
                        onClick = onSecondaryAction,
                        style = ActionButtonStyle.SECONDARY,
                    )
                }
            }
        }
    }
}

@Composable
fun AnimeLandscapeCard(
    anime: Anime,
    onClick: () -> Unit,
    progress: Float? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(LiliDimens.cardRadius)
    Card(
        onClick = onClick,
        modifier = modifier
            .width(LiliDimens.landscapeCardWidth)
            .height(LiliDimens.landscapeCardHeight)
            .tvFocusable(shape),
        shape = CardDefaults.shape(shape = shape),
        colors = CardDefaults.colors(containerColor = LiliSurface),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(0.dp, Color.Transparent),
                shape = shape,
            ),
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimeArtwork(anime, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, LiliBackground.copy(alpha = 0.92f)),
                        ),
                    ),
            )
            Text(
                text = anime.title,
                style = LiliTypographyTokens.secondary,
                color = LiliTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
            )
            progress?.takeIf(Float::isFinite)?.let { value ->
                ProgressTrack(
                    fraction = value,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
fun SectionRow(
    title: String,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = title,
            style = LiliTypographyTokens.sectionTitle,
            color = LiliTextPrimary,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(LiliDimens.cardGap),
            contentPadding = PaddingValues(end = LiliDimens.safeEnd),
            content = content,
        )
    }
}

@Composable
fun EpisodeRow(
    episode: Episode,
    onClick: () -> Unit,
    progress: Float? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(LiliDimens.cardRadius)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(184.dp)
            .tvFocusable(shape),
        shape = CardDefaults.shape(shape = shape),
        colors = CardDefaults.colors(
            containerColor = LiliSurface,
            focusedContainerColor = LiliSurfaceElevated,
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(0.dp, Color.Transparent),
                shape = shape,
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val posterUrl = episode.posterUrl ?: episode.fallbackPosterUrls.firstOrNull()
            Box(
                modifier = Modifier
                    .width(246.dp)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(LiliSurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (!posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = "Épisode ${episode.number}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "ÉP ${episode.number}",
                        style = LiliTypographyTokens.sectionTitle,
                        color = LiliTextSecondary,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Épisode ${episode.number} · ${episode.title}",
                    style = LiliTypographyTokens.sectionTitle,
                    color = LiliTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                episode.durationMinutes?.let { duration ->
                    Text(
                        text = "$duration min",
                        style = LiliTypographyTokens.secondary,
                        color = LiliTextSecondary,
                    )
                }
                if (episode.summary.isNotBlank()) {
                    Text(
                        text = episode.summary,
                        style = LiliTypographyTokens.secondary,
                        color = LiliTextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                progress?.takeIf(Float::isFinite)?.let { value ->
                    ProgressTrack(fraction = value)
                }
            }
        }
    }
}

@Composable
fun StatusPanel(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    isError: Boolean = false,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(LiliDimens.panelRadius))
            .background(LiliSurface)
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        title?.let {
            Text(
                text = it,
                style = LiliTypographyTokens.sectionTitle,
                color = if (isError) LiliError else LiliTextPrimary,
            )
        }
        Text(
            text = message,
            style = LiliTypographyTokens.body,
            color = LiliTextSecondary,
        )
        if (actionLabel != null && onAction != null) {
            ActionButton(actionLabel, onAction)
        }
    }
}

@Composable
fun LoadingState(
    message: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LiliLoadingIndicator(tint = LiliSecondary)
        Spacer(Modifier.height(18.dp))
        Text(message, style = LiliTypographyTokens.body, color = LiliTextSecondary)
    }
}

@Composable
fun ErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Une erreur est survenue",
) {
    StatusPanel(
        title = title,
        message = message,
        actionLabel = "Réessayer",
        onAction = onRetry,
        isError = true,
        modifier = modifier,
    )
}

@Composable
fun EmptyState(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    StatusPanel(
        title = "Rien à afficher",
        message = message,
        actionLabel = actionLabel,
        onAction = onAction,
        modifier = modifier,
    )
}

@Composable
private fun ProgressTrack(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val progress = fraction.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp),
    ) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(
            color = LiliTextSecondary.copy(alpha = 0.42f),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = LiliSecondary,
            size = Size(size.width * progress, size.height),
            cornerRadius = radius,
        )
    }
}

private val PreviewAnime = Anime(
    id = "preview",
    title = "Sample anime",
    alternativeTitles = emptyList(),
    synopsis = null,
    genres = listOf("Adventure"),
    releaseYear = 2026,
    accentColor = Color(0xFF24445C),
    seasons = emptyList(),
)

private val PreviewEpisode = Episode(
    id = "preview-episode",
    number = 1,
    title = "Le début de l'aventure",
    durationMinutes = 24,
    summary = "Une nouvelle aventure commence.",
)

@Preview(name = "LiliWatch — TV 1080p", widthDp = 1920, heightDp = 1080, showBackground = true)
@Composable
private fun SharedComponentsPreview() {
    LiliWatchTheme {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(LiliBackground),
        ) {
            SideNav(
                selected = RailDestination.HOME,
                onSelect = {},
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = LiliDimens.safeStart, end = LiliDimens.safeEnd, top = 40.dp),
                verticalArrangement = Arrangement.spacedBy(LiliDimens.sectionGap),
            ) {
                HeroBanner(
                    title = "LiliWatch",
                    metadata = "Anime · Séries · Films",
                    synopsis = "Retrouve tes animes et reprends ta lecture depuis le salon.",
                    imageUrl = null,
                    primaryActionLabel = "Voir les épisodes",
                    onPrimaryAction = {},
                    secondaryActionLabel = "Ma liste",
                    onSecondaryAction = {},
                    modifier = Modifier.height(460.dp),
                )
                SectionRow("Découvrir") {
                    items(4) { index ->
                        AnimeLandscapeCard(
                            anime = PreviewAnime.copy(title = "Aventure ${index + 1}"),
                            onClick = {},
                            progress = if (index == 0) 0.42f else null,
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "LiliWatch — cartes TV 1080p", widthDp = 1920, heightDp = 1080, showBackground = true)
@Composable
private fun SharedCardsPreview() {
    LiliWatchTheme {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(LiliBackground)
                .padding(54.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimePosterCard(
                anime = PreviewAnime,
                onClick = {},
                statusLabel = "Disponible",
            )
            EpisodeRow(
                episode = PreviewEpisode,
                onClick = {},
                progress = 0.38f,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Preview(name = "LiliWatch — états TV 1080p", widthDp = 1920, heightDp = 1080, showBackground = true)
@Composable
private fun SharedStatesPreview() {
    LiliWatchTheme {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(LiliBackground)
                .padding(54.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                FilterPill("Tendances", selected = true, onClick = {})
                ActionButton("Continuer", onClick = {})
                ActionButton(
                    "Réglages",
                    onClick = {},
                    style = ActionButtonStyle.SECONDARY,
                )
                LoadingState(
                    message = "Chargement des animes…",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(
                modifier = Modifier.weight(2f),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                StatusPanel(
                    title = "Chargement",
                    message = "Les informations du catalogue apparaîtront ici.",
                )
                StatusPanel(
                    title = "Connexion indisponible",
                    message = "Vérifie ta connexion puis réessaie.",
                    actionLabel = "Réessayer",
                    onAction = {},
                    isError = true,
                )
                EmptyState(
                    message = "Ta liste est vide pour le moment.",
                    actionLabel = "Explorer le catalogue",
                    onAction = {},
                )
            }
        }
    }
}
