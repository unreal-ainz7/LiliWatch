package com.liliwatch.tv.ui.search

import android.database.sqlite.SQLiteException
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import com.liliwatch.tv.data.search.AnimeCatalogAvailability
import com.liliwatch.tv.data.search.AnimeSearchCandidate
import com.liliwatch.tv.data.search.AnimeSearchPhase
import com.liliwatch.tv.data.search.AnimeSearchState
import com.liliwatch.tv.ui.components.AnimeArtwork
import com.liliwatch.tv.ui.components.AnimeRatingStars
import com.liliwatch.tv.ui.components.LiliLoadingIndicator
import com.liliwatch.tv.ui.components.RailDestination
import com.liliwatch.tv.ui.components.TvNavigationRail
import com.liliwatch.tv.ui.components.TvScreenHeader
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliFocusBorder
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliPrimaryContainer
import com.liliwatch.tv.ui.theme.LiliSubtleBorder
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliSurfaceElevated
import com.liliwatch.tv.ui.theme.LiliSurfaceVariant
import com.liliwatch.tv.ui.theme.LiliTextMuted
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException

@Composable
fun SearchScreen(
    onOpenHome: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCatalog: () -> Unit,
    onBack: () -> Unit,
    onAnimeSelected: (String) -> Unit,
    onSearch: (String) -> kotlinx.coroutines.flow.Flow<AnimeSearchState>,
    recentQueries: List<String> = emptyList(),
    onHistorySelected: (String) -> Unit = {},
    onHistoryRemoved: (String) -> Unit = {},
    onHistoryCleared: () -> Unit = {},
    onQueryCommitted: (String) -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    var showOtherCandidates by rememberSaveable(query) { mutableStateOf(false) }
    var isFieldFocused by remember { mutableStateOf(false) }
    var searchState by remember { mutableStateOf(AnimeSearchState(AnimeSearchPhase.IDLE)) }
    var resultsQuery by rememberSaveable { mutableStateOf("") }
    var retryAttempt by remember { mutableIntStateOf(0) }
    var focusedResultId by rememberSaveable(query) { mutableStateOf<String?>(null) }
    var resultIndex by rememberSaveable(query) { mutableIntStateOf(0) }
    var resultOffset by rememberSaveable(query) { mutableIntStateOf(0) }
    val resultListState = rememberLazyGridState(
        initialFirstVisibleItemIndex = resultIndex,
        initialFirstVisibleItemScrollOffset = resultOffset,
    )
    val searchFieldFocusRequester = remember { FocusRequester() }
    val resultFocusRequester = remember { FocusRequester() }
    var lastQueryAtListTop by rememberSaveable { mutableStateOf(query) }
    val candidates = searchState.candidates.distinctBy(AnimeSearchCandidate::presentationKey)
    val availableCandidates = candidates.filter {
        it.availability == AnimeCatalogAvailability.AVAILABLE
    }
    val otherCandidates = candidates.filter {
        it.availability != AnimeCatalogAvailability.AVAILABLE
    }
    val displayedCandidates = if (showOtherCandidates) candidates else availableCandidates
    val providerFailure = searchState.failure
    val isSearching = searchState.phase == AnimeSearchPhase.SEARCHING_KITSU ||
        searchState.phase == AnimeSearchPhase.VERIFYING_ANIME_SAMA
    val searchFailed = searchState.phase == AnimeSearchPhase.ERROR

    LaunchedEffect(query, retryAttempt) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.length < 2) {
            searchState = AnimeSearchState(AnimeSearchPhase.IDLE)
            resultsQuery = ""
            return@LaunchedEffect
        }
        searchState = AnimeSearchState(
            phase = AnimeSearchPhase.SEARCHING_KITSU,
            candidates = searchState.candidates,
            message = "Recherche des titres sur Kitsu…",
        )
        delay(350)
        try {
            onSearch(trimmedQuery).collect { state ->
                if (state.candidates.isNotEmpty()) {
                    resultsQuery = trimmedQuery
                }
                val keepPreviousCandidates = state.candidates.isEmpty() &&
                    searchState.candidates.isNotEmpty() &&
                    (state.phase == AnimeSearchPhase.SEARCHING_KITSU ||
                        state.phase == AnimeSearchPhase.VERIFYING_ANIME_SAMA)
                searchState = if (keepPreviousCandidates) {
                    state.copy(candidates = searchState.candidates)
                } else {
                    state
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            searchState = AnimeSearchState(
                phase = AnimeSearchPhase.ERROR,
                message = "La recherche a échoué. Vérifie ta connexion puis réessaie.",
            )
        } catch (_: SerializationException) {
            searchState = AnimeSearchState(
                phase = AnimeSearchPhase.ERROR,
                message = "Les résultats reçus n’ont pas pu être lus. Réessaie.",
            )
        } catch (_: SQLiteException) {
            searchState = AnimeSearchState(
                phase = AnimeSearchPhase.ERROR,
                message = "Le cache local est indisponible. Réessaie dans un instant.",
            )
        }
    }

    LaunchedEffect(query) {
        if (lastQueryAtListTop != query) {
            resultListState.scrollToItem(0)
            lastQueryAtListTop = query
        }
    }

    LaunchedEffect(resultListState.firstVisibleItemIndex, resultListState.firstVisibleItemScrollOffset) {
        resultIndex = resultListState.firstVisibleItemIndex
        resultOffset = resultListState.firstVisibleItemScrollOffset
    }

    LaunchedEffect(Unit) {
        searchFieldFocusRequester.requestFocus()
    }

    val headerSubtitle = when {
        query.trim().length < 2 -> "Kitsu découvre · Anime-Sama vérifie la disponibilité"
        isSearching && candidates.isNotEmpty() && resultsQuery != query.trim() ->
            "Recherche en cours · résultats précédents conservés"
        providerFailure != null && candidates.isNotEmpty() ->
            "Résultats partiels · vérification d’un fournisseur indisponible"
        searchFailed && candidates.isNotEmpty() -> "Résultats partiels · vérification interrompue"
        searchFailed -> "Recherche indisponible"
        searchState.phase == AnimeSearchPhase.VERIFYING_ANIME_SAMA ->
            "Candidats identifiés · disponibilité en cours de vérification"
        isSearching -> "Recherche des titres…"
        else -> "Titres découverts avec leur disponibilité réelle"
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(LiliBackground),
    ) {
        TvNavigationRail(
            selected = RailDestination.SEARCH,
            onSelectHome = onOpenHome,
            onSelectSearch = {},
            onSelectSettings = onOpenSettings,
            onSelectCatalog = onOpenCatalog,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(LiliBackground)
                .padding(horizontal = 36.dp, vertical = 28.dp),
        ) {
            TvScreenHeader(
                title = "Rechercher un anime",
                subtitle = headerSubtitle,
                onBack = onBack,
            )

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(LiliSurface)
                        .border(
                            width = if (isFieldFocused) 2.dp else 1.dp,
                            color = if (isFieldFocused) LiliFocusBorder else LiliSubtleBorder,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 18.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = if (isFieldFocused) LiliPrimary else LiliTextMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Titre d’anime",
                                style = MaterialTheme.typography.bodyLarge,
                                color = LiliTextMuted,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = LiliTextPrimary),
                            cursorBrush = SolidColor(LiliPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFieldFocusRequester)
                                .onPreviewKeyEvent { event ->
                                    if (
                                        event.type == KeyEventType.KeyDown &&
                                        event.key == Key.DirectionDown &&
                                        candidates.isNotEmpty()
                                    ) {
                                        resultFocusRequester.requestFocus()
                                        true
                                    } else if (
                                        event.type == KeyEventType.KeyDown &&
                                        event.key == Key.Enter &&
                                        query.trim().isNotEmpty()
                                    ) {
                                        onQueryCommitted(query.trim())
                                        true
                                    } else {
                                        false
                                    }
                                }
                                .onFocusChanged { isFieldFocused = it.isFocused },
                        )
                    }
                }

                if (query.isNotEmpty()) {
                    Button(
                        onClick = { query = "" },
                        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
                        colors = ButtonDefaults.colors(
                            containerColor = LiliSurfaceElevated,
                            contentColor = LiliTextPrimary,
                            focusedContainerColor = LiliPrimaryContainer,
                            focusedContentColor = LiliTextPrimary,
                        ),
                    ) {
                        Text(text = "Effacer", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = when {
                        availableCandidates.isNotEmpty() ->
                            "${availableCandidates.size} disponible${if (availableCandidates.size == 1) "" else "s"} sur Anime-Sama"
                        candidates.isNotEmpty() && isSearching ->
                            "${otherCandidates.size} correspondance${if (otherCandidates.size == 1) "" else "s"} en vérification"
                        candidates.isNotEmpty() ->
                            "Aucune disponibilité confirmée · ${otherCandidates.size} correspondance${if (otherCandidates.size == 1) "" else "s"}"
                        else -> "0 résultat"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = LiliTextSecondary,
                )
                if (isSearching) {
                    LiliLoadingIndicator(modifier = Modifier.size(24.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (candidates.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(LiliSurface)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        query.trim().length < 2 -> Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (recentQueries.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Recherches recentes",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = LiliTextPrimary,
                                    )
                                    Button(
                                        onClick = onHistoryCleared,
                                        colors = ButtonDefaults.colors(
                                            containerColor = LiliSurfaceElevated,
                                            contentColor = LiliTextSecondary,
                                            focusedContainerColor = LiliPrimaryContainer,
                                            focusedContentColor = LiliTextPrimary,
                                        ),
                                    ) {
                                        Text("Tout effacer")
                                    }
                                }
                                recentQueries.take(12).forEach { recentQuery ->
                                    Card(
                                        onClick = {
                                            onHistorySelected(recentQuery)
                                            query = recentQuery
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = CardDefaults.shape(shape = RoundedCornerShape(10.dp)),
                                        colors = CardDefaults.colors(
                                            containerColor = LiliSurfaceElevated,
                                            focusedContainerColor = LiliSurfaceVariant,
                                        ),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = recentQuery,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = LiliTextPrimary,
                                            )
                                            Button(
                                                onClick = { onHistoryRemoved(recentQuery) },
                                                colors = ButtonDefaults.colors(
                                                    containerColor = LiliSurface,
                                                    contentColor = LiliTextSecondary,
                                                    focusedContainerColor = LiliPrimaryContainer,
                                                    focusedContentColor = LiliTextPrimary,
                                                ),
                                            ) {
                                                Text("Supprimer")
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "Saisis au moins 2 caractères pour lancer la recherche.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = LiliTextSecondary,
                                )
                            }
                        }
                        isSearching -> LiliLoadingIndicator(
                            label = searchState.message ?: "Recherche en cours…",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        searchFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = searchState.message
                                    ?: "La recherche a échoué. Vérifie ta connexion puis réessaie.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = LiliTextSecondary,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            RetryButton(onClick = { retryAttempt++ })
                        }
                        else -> Text(
                            text = searchState.message ?: "Aucun titre trouvé pour « $query ».",
                            style = MaterialTheme.typography.bodyLarge,
                            color = LiliTextSecondary,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isSearching) {
                        Text(
                            text = searchState.message
                                ?: "Les candidats s’affichent pendant la vérification…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LiliTextSecondary,
                        )
                    }
                    if (providerFailure != null && !searchFailed) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(LiliSurface)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = searchState.message ?: "Résultats partiels.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LiliTextSecondary,
                                )
                                Text(
                                    text = providerFailure.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LiliTextMuted,
                                )
                            }
                            RetryButton(onClick = { retryAttempt++ })
                        }
                    }
                    if (searchFailed) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(LiliSurface)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = searchState.message ?: "La vérification est incomplète.",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = LiliTextSecondary,
                            )
                            RetryButton(onClick = { retryAttempt++ })
                        }
                    }
                    if (otherCandidates.isNotEmpty()) {
                        Button(
                            onClick = { showOtherCandidates = !showOtherCandidates },
                            modifier = if (displayedCandidates.isEmpty()) {
                                Modifier.focusRequester(resultFocusRequester)
                            } else {
                                Modifier
                            },
                            shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
                            colors = ButtonDefaults.colors(
                                containerColor = LiliSurfaceElevated,
                                contentColor = LiliTextSecondary,
                                focusedContainerColor = LiliPrimaryContainer,
                                focusedContentColor = LiliTextPrimary,
                            ),
                        ) {
                            Text(
                                text = if (showOtherCandidates) {
                                    "Masquer les autres correspondances"
                                } else {
                                    "Afficher les autres correspondances (${otherCandidates.size})"
                                },
                            )
                        }
                    }
                    if (displayedCandidates.isEmpty()) {
                        Text(
                            text = if (isSearching) {
                                "Aucun titre confirmé pour le moment. Les autres correspondances restent consultables."
                            } else {
                                "Aucun titre disponible n’a été confirmé. Les correspondances Kitsu/TMDB restent consultables."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = LiliTextSecondary,
                        )
                    } else {
                        LazyVerticalGrid(
                            state = resultListState,
                            columns = GridCells.Adaptive(minSize = 176.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(
                                items = displayedCandidates,
                                key = { _, candidate -> candidate.presentationKey() },
                            ) { index, candidate ->
                                AnimatedVisibility(
                                    visible = true,
                                    enter = fadeIn(
                                        animationSpec = tween(
                                            durationMillis = 180,
                                            delayMillis = index.coerceAtMost(5) * 28,
                                        ),
                                    ) + scaleIn(
                                        initialScale = 0.96f,
                                        animationSpec = tween(durationMillis = 180),
                                    ),
                                ) {
                                    SearchResultCard(
                                        candidate = candidate,
                                        focusRequester = resultFocusRequester.takeIf {
                                            candidate.presentationKey() ==
                                                displayedCandidates.firstOrNull()?.presentationKey()
                                        },
                                        isFocused = focusedResultId == candidate.presentationKey(),
                                        onFocused = { focusedResultId = candidate.presentationKey() },
                                        onClick = {
                                            val submitted = query.trim()
                                            if (submitted.isNotEmpty()) onQueryCommitted(submitted)
                                            onAnimeSelected(candidate.anime.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    candidate: AnimeSearchCandidate,
    focusRequester: FocusRequester?,
    isFocused: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    val anime = candidate.anime
    val statusColor = when (candidate.availability) {
        AnimeCatalogAvailability.AVAILABLE -> Color(0xFF8BD6B1)
        AnimeCatalogAvailability.VERIFYING -> LiliPrimary
        AnimeCatalogAvailability.NO_EPISODES,
        AnimeCatalogAvailability.NOT_FOUND,
        AnimeCatalogAvailability.NOT_VERIFIED,
        AnimeCatalogAvailability.CHECK_FAILED,
        -> LiliTextMuted
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged { if (it.isFocused) onFocused() },
        shape = CardDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = CardDefaults.colors(
            containerColor = LiliSurface,
            focusedContainerColor = LiliSurfaceVariant,
        ),
        scale = CardDefaults.scale(focusedScale = 1.025f),
        border = CardDefaults.border(
            border = Border(
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    LiliSubtleBorder.copy(alpha = 0.7f),
                ),
                shape = RoundedCornerShape(12.dp),
            ),
            focusedBorder = Border(
                border = androidx.compose.foundation.BorderStroke(2.5.dp, LiliFocusBorder),
                shape = RoundedCornerShape(12.dp),
            ),
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                AnimeArtwork(anime = anime, modifier = Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(statusColor.copy(alpha = 0.88f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = candidate.availability.displayLabel(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF081219),
                        maxLines = 1,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = anime.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = LiliTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AnimeRatingStars(
                        rating = anime.rating,
                        source = anime.ratingSource,
                    )
                    anime.releaseYear?.let { year ->
                        Text(
                            text = year.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isFocused) LiliTextPrimary else LiliTextMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RetryButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(
            containerColor = LiliPrimaryContainer,
            contentColor = LiliTextPrimary,
            focusedContainerColor = LiliPrimary,
            focusedContentColor = LiliBackground,
        ),
    ) {
        Text("Réessayer")
    }
}

private fun AnimeCatalogAvailability.displayLabel(): String = when (this) {
    AnimeCatalogAvailability.VERIFYING -> "Vérification en cours"
    AnimeCatalogAvailability.AVAILABLE -> "Disponible sur Anime-Sama"
    AnimeCatalogAvailability.NO_EPISODES -> "Aucun épisode disponible"
    AnimeCatalogAvailability.NOT_FOUND -> "Introuvable sur Anime-Sama"
    AnimeCatalogAvailability.NOT_VERIFIED -> "Disponibilité non vérifiée"
    AnimeCatalogAvailability.CHECK_FAILED -> "Vérification échouée"
}

internal fun AnimeSearchCandidate.presentationKey(): String =
    catalogEntry?.slug?.let { "anime-sama:$it" }
        ?: catalogEntries.firstOrNull()?.slug?.let { "anime-sama:$it" }
        ?: anime.id
