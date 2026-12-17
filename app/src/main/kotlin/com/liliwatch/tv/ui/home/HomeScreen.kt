package com.liliwatch.tv.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.liliwatch.tv.domain.model.Anime
import com.liliwatch.tv.domain.model.CatalogRow
import com.liliwatch.tv.ui.components.AnimeArtwork
import com.liliwatch.tv.ui.components.AnimePosterCard
import com.liliwatch.tv.ui.components.RailDestination
import com.liliwatch.tv.ui.components.TvNavigationRail
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliError
import com.liliwatch.tv.ui.theme.LiliFocusBorder
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliSecondary
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliSubtleBorder
import com.liliwatch.tv.ui.theme.LiliSurfaceVariant
import com.liliwatch.tv.ui.theme.LiliTextMuted
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary

@Composable
fun HomeScreen(
    rows: List<CatalogRow>,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMyList: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenCatalog: () -> Unit = {},
    onOpenLocalVideo: () -> Unit = {},
    localPlaybackError: String? = null,
    onAnimeSelected: (String) -> Unit,
) {
    val defaultAnime = remember(rows) { rows.firstOrNull()?.items?.firstOrNull() }
    val heroAnime = remember(defaultAnime) { mutableStateOf(defaultAnime) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(LiliBackground),
    ) {
        TvNavigationRail(
            selected = RailDestination.HOME,
            onSelectHome = {},
            onSelectSearch = onOpenSearch,
            onSelectSettings = onOpenSettings,
            onSelectCatalog = onOpenCatalog,
            onSelectList = onOpenMyList,
            onSelectHistory = onOpenHistory,
        )

        Column(modifier = Modifier.fillMaxSize()) {
            HomeTopBar(
                onOpenSearch = onOpenSearch,
                onOpenLocalVideo = onOpenLocalVideo,
            )
            localPlaybackError?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliError,
                    modifier = Modifier.padding(start = 48.dp, top = 8.dp),
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(key = "hero") {
                    heroAnime.value?.let { featured ->
                        HeroBanner(
                            anime = featured,
                            onOpenDetails = { onAnimeSelected(featured.id) },
                        )
                    }
                }

                if (rows.isEmpty()) {
                    item(key = "empty-catalog") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(LiliSurface)
                                .border(1.dp, LiliSubtleBorder, RoundedCornerShape(20.dp))
                                .padding(horizontal = 36.dp, vertical = 28.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "BIENVENUE DANS LILIWATCH",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LiliSecondary,
                                )
                                Text(
                                    text = "Votre prochaine série commence ici",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = LiliTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Recherchez un titre pour consulter sa fiche et les saisons confirmées au catalogue.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = LiliTextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Button(
                                    onClick = onOpenSearch,
                                    shape = ButtonDefaults.shape(shape = RoundedCornerShape(12.dp)),
                                    colors = ButtonDefaults.colors(
                                        containerColor = LiliPrimary,
                                        contentColor = Color(0xFF001D33),
                                        focusedContainerColor = LiliSecondary,
                                        focusedContentColor = Color(0xFF002023),
                                    ),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(Icons.Filled.Search, contentDescription = null)
                                        Text("Rechercher un anime", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(148.dp)
                                    .clip(CircleShape)
                                    .background(LiliPrimary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = LiliPrimary,
                                    modifier = Modifier.size(72.dp),
                                )
                            }
                        }
                    }
                } else {
                    items(rows, key = { it.id }) { row ->
                        CatalogShelf(
                            title = row.title,
                            items = row.items,
                            onAnimeSelected = onAnimeSelected,
                            onFocused = { anime -> heroAnime.value = anime },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTopBar(
    onOpenSearch: () -> Unit,
    onOpenLocalVideo: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 48.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            onClick = onOpenSearch,
            modifier = Modifier
                .width(520.dp)
                .height(48.dp),
            shape = CardDefaults.shape(shape = RoundedCornerShape(10.dp)),
            colors = CardDefaults.colors(
                containerColor = LiliSurface,
                focusedContainerColor = LiliSurfaceVariant,
            ),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(2.dp, LiliFocusBorder),
                    shape = RoundedCornerShape(10.dp),
                ),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = LiliTextSecondary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "Rechercher un anime",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LiliTextMuted,
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = onOpenLocalVideo,
            colors = ButtonDefaults.colors(
                containerColor = LiliSurface,
                contentColor = LiliTextPrimary,
                focusedContainerColor = LiliPrimary,
                focusedContentColor = LiliBackground,
            ),
        ) {
            Text("Lire un fichier local", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun HeroBanner(
    anime: Anime,
    onOpenDetails: () -> Unit,
) {
    val metadata = buildList {
        anime.releaseYear?.let { add(it.toString()) }
        if (anime.isFilm) add("Film")
        if (anime.genres.isNotEmpty()) add(anime.genres.take(2).joinToString(" · "))
    }.joinToString("  •  ")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(320.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(LiliSurface),
        contentAlignment = Alignment.TopStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(22.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "DISPONIBLE AU CATALOGUE",
                    style = MaterialTheme.typography.labelLarge,
                    color = LiliSecondary,
                )
                Text(
                    text = anime.title,
                    style = MaterialTheme.typography.displaySmall,
                    color = LiliTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metadata.isNotBlank()) {
                    Text(
                        text = metadata,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LiliTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                anime.synopsis?.takeIf(String::isNotBlank)?.let { synopsis ->
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodyLarge,
                        color = LiliTextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onOpenDetails,
                    shape = ButtonDefaults.shape(shape = RoundedCornerShape(12.dp)),
                    colors = ButtonDefaults.colors(
                        containerColor = LiliPrimary,
                        contentColor = Color(0xFF001D33),
                        focusedContainerColor = LiliSecondary,
                        focusedContentColor = Color(0xFF002023),
                    ),
                ) {
                    Text("Voir la fiche", style = MaterialTheme.typography.labelLarge)
                }
            }
            AnimeArtwork(
                anime = anime,
                modifier = Modifier
                    .width(190.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp)),
            )
        }
    }
}

@Composable
private fun CatalogShelf(
    title: String,
    items: List<Anime>,
    onAnimeSelected: (String) -> Unit,
    onFocused: (Anime) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(LiliPrimary),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = LiliTextPrimary,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "${items.size} titres",
                style = MaterialTheme.typography.bodyMedium,
                color = LiliTextMuted,
            )
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
        ) {
            items(items, key = { it.id }) { anime ->
                AnimePosterCard(
                    anime = anime,
                    onClick = { onAnimeSelected(anime.id) },
                    onFocused = { onFocused(anime) },
                )
            }
        }
    }
}
