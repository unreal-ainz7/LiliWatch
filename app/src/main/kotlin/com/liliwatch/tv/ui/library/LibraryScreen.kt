package com.liliwatch.tv.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.liliwatch.tv.domain.model.Anime
import com.liliwatch.tv.ui.components.AnimeArtwork
import com.liliwatch.tv.ui.components.AnimePosterCard
import com.liliwatch.tv.ui.components.RailDestination
import com.liliwatch.tv.ui.components.TvNavigationRail
import com.liliwatch.tv.ui.components.TvScreenHeader
import com.liliwatch.tv.ui.theme.LiliFocusBorder
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliSurfaceVariant
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    title: String,
    destination: RailDestination,
    items: List<Anime>,
    historyViewedAtByAnimeId: Map<String, Long> = emptyMap(),
    onOpenHome: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMyList: () -> Unit,
    onOpenHistory: () -> Unit,
    onAnimeSelected: (String) -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize()) {
        TvNavigationRail(
            selected = destination,
            onSelectHome = onOpenHome,
            onSelectSearch = onOpenSearch,
            onSelectSettings = onOpenSettings,
            onSelectCatalog = onOpenCatalog,
            onSelectList = onOpenMyList,
            onSelectHistory = onOpenHistory,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TvScreenHeader(
                title = title,
                subtitle = if (destination == RailDestination.HISTORY) {
                    "Animes consultés récemment"
                } else {
                    null
                },
            )
            if (items.isEmpty()) {
                Text(
                    text = "Aucun élément enregistré pour le moment",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LiliTextSecondary,
                )
            } else if (destination == RailDestination.HISTORY) {
                Text(
                    text = "La progression par épisode et le temps restant ne sont pas encore enregistrés.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextSecondary,
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(items, key = Anime::id) { anime ->
                        HistoryCard(
                            anime = anime,
                            viewedAt = historyViewedAtByAnimeId[anime.id],
                            onClick = { onAnimeSelected(anime.id) },
                        )
                    }
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp),
                ) {
                    items(items, key = { it.id }) { anime ->
                        AnimePosterCard(
                            anime = anime,
                            onClick = { onAnimeSelected(anime.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(
    anime: Anime,
    viewedAt: Long?,
    onClick: () -> Unit,
) {
    val viewedDate = viewedAt?.let {
        SimpleDateFormat("d MMM yyyy · HH:mm", Locale.getDefault()).format(Date(it))
    } ?: "Date indisponible"

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(144.dp),
        shape = CardDefaults.shape(shape = RoundedCornerShape(14.dp)),
        colors = CardDefaults.colors(
            containerColor = LiliSurface,
            focusedContainerColor = LiliSurfaceVariant,
        ),
        scale = CardDefaults.scale(focusedScale = 1.02f),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = androidx.compose.foundation.BorderStroke(2.dp, LiliFocusBorder),
                shape = RoundedCornerShape(14.dp),
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(112.dp)
                    .height(124.dp)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                AnimeArtwork(anime, Modifier.fillMaxSize())
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = anime.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = LiliTextPrimary,
                    maxLines = 1,
                )
                Text(
                    text = "Fiche consultée · $viewedDate",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextSecondary,
                    maxLines = 1,
                )
                Text(
                    text = "Sélectionnez pour revoir les saisons confirmées.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LiliTextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}
