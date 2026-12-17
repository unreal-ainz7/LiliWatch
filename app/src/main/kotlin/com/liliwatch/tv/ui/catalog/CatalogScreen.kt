package com.liliwatch.tv.ui.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.liliwatch.tv.data.catalog.AnimeDiscoveryLoadResult
import com.liliwatch.tv.domain.model.CatalogRow
import com.liliwatch.tv.ui.components.AnimePosterCard
import com.liliwatch.tv.ui.components.RailDestination
import com.liliwatch.tv.ui.components.TvNavigationRail
import com.liliwatch.tv.ui.components.TvScreenHeader
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliTextMuted
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary
import kotlinx.serialization.SerializationException
import kotlinx.coroutines.CancellationException
import java.io.IOException

@Composable
fun CatalogScreen(
    onOpenHome: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenMyList: () -> Unit,
    onOpenHistory: () -> Unit,
    onBack: () -> Unit,
    onAnimeSelected: (String) -> Unit,
    isTmdbConfigured: Boolean,
    loadCatalog: suspend () -> AnimeDiscoveryLoadResult,
) {
    var refreshAttempt by rememberSaveable { mutableStateOf(0) }
    var result by remember { mutableStateOf<AnimeDiscoveryLoadResult?>(null) }
    var loadError by remember { mutableStateOf(false) }
    val sectionLabels = mapOf(
        "trending" to "Tendances Kitsu",
        "tmdb-trending" to "Tendances TMDB",
        "popular" to "Les plus populaires",
        "top-rated" to "Les mieux notés",
        "current-season" to "Cette saison",
        "recently-updated" to "Récemment mis à jour",
        "upcoming" to "À venir",
        "genre-action" to "Action",
        "genre-adventure" to "Aventure",
        "genre-comedy" to "Comédie",
        "genre-drama" to "Drame",
        "genre-fantasy" to "Fantastique",
        "genre-romance" to "Romance",
        "genre-sci-fi" to "Science-fiction",
    )

    LaunchedEffect(refreshAttempt) {
        loadError = false
        try {
            result = loadCatalog()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            loadError = true
        } catch (_: SerializationException) {
            loadError = true
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(LiliBackground),
    ) {
        TvNavigationRail(
            selected = RailDestination.CATALOG,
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
                .padding(start = 38.dp, end = 44.dp, top = 26.dp, bottom = 22.dp),
        ) {
            TvScreenHeader(
                title = "Catalogue",
                subtitle = if (isTmdbConfigured) {
                    "Tendances, nouveautés et sélections d’anime"
                } else {
                    "Découverte anime propulsée par Kitsu"
                },
                onBack = onBack,
            )
            Spacer(Modifier.height(14.dp))

            if (!isTmdbConfigured) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(LiliSurface)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            "Plus de découverte avec TMDB",
                            style = MaterialTheme.typography.titleSmall,
                            color = LiliTextPrimary,
                        )
                        Text(
                            "Kitsu reste disponible. Ajoutez une clé TMDB pour les tendances et métadonnées supplémentaires.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LiliTextSecondary,
                        )
                    }
                    Button(
                        onClick = onOpenSettings,
                        colors = ButtonDefaults.colors(
                            containerColor = LiliPrimary,
                            contentColor = LiliTextPrimary,
                        ),
                        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
                    ) {
                        Text("Configurer")
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            when {
                result == null && !loadError -> {
                    Text(
                        "Chargement des sélections…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = LiliTextSecondary,
                        modifier = Modifier.padding(vertical = 28.dp),
                    )
                }
                loadError || result?.rows.isNullOrEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            if (loadError) {
                                "Le catalogue n’a pas pu être chargé."
                            } else {
                                "Aucun titre n’est disponible pour le moment."
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = LiliTextPrimary,
                        )
                        Text(
                            "Vérifiez la connexion puis réessayez. Les sélections Kitsu restent indépendantes de TMDB.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LiliTextSecondary,
                        )
                        Button(
                            onClick = { refreshAttempt++ },
                            colors = ButtonDefaults.colors(
                                containerColor = LiliPrimary,
                                contentColor = LiliTextPrimary,
                            ),
                        ) {
                            Text("Réessayer")
                        }
                    }
                }
                else -> {
                    val loaded = requireNotNull(result)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 26.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        if (loaded.unavailableSections.isNotEmpty()) {
                            item(key = "partial-error") {
                                Text(
                                    "Indisponibles : " + loaded.unavailableSections
                                        .mapNotNull(sectionLabels::get)
                                        .sorted()
                                        .joinToString(", ") +
                                        ". Le reste du catalogue reste disponible.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LiliTextMuted,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            }
                        }

                        items(loaded.rows, key = { it.id }) { row ->
                            CatalogShelf(
                                row = row,
                                onAnimeSelected = onAnimeSelected,
                            )
                        }
                    }

                }
            }
        }
    }
}

@Composable
private fun CatalogShelf(
    row: CatalogRow,
    onAnimeSelected: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(
            text = row.title,
            style = MaterialTheme.typography.titleLarge,
            color = LiliTextPrimary,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
        ) {
            items(row.items, key = { anime -> anime.id }) { anime ->
                AnimePosterCard(
                    anime = anime,
                    onClick = { onAnimeSelected(anime.id) },
                    statusLabel = listOfNotNull(
                        anime.releaseYear?.toString(),
                        anime.rating?.takeIf { it > 0.0 }?.let { it.toString() },
                    ).joinToString(" · ").ifBlank { "Anime" },
                )
            }
        }

    }
}
