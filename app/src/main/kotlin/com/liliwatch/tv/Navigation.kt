package com.liliwatch.tv

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.liliwatch.tv.playback.PlaybackSessionManager
import com.liliwatch.tv.data.metadata.KitsuMetadataProvider
import com.liliwatch.tv.data.metadata.KitsuMetadata
import com.liliwatch.tv.data.metadata.TmdbMetadataProvider
import com.liliwatch.tv.data.metadata.matchKitsuMetadata
import com.liliwatch.tv.data.metadata.matchKitsuSeasonMetadata
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.liliwatch.tv.data.local.FavoriteEntity
import com.liliwatch.tv.data.local.HistoryEntity
import com.liliwatch.tv.data.local.SearchHistoryEntity
import com.liliwatch.tv.data.local.LiliWatchDatabase
import com.liliwatch.tv.ui.library.LibraryScreen
import com.liliwatch.tv.ui.components.AnimeSamaConnectionScreen
import com.liliwatch.tv.ui.components.RailDestination
import com.liliwatch.tv.ui.player.Media3PlayerScreen
import com.liliwatch.tv.ui.player.AnimeSamaWebViewScreen
import com.liliwatch.tv.data.catalog.AnimeSamaPlaybackProvider
import com.liliwatch.tv.data.catalog.AnimeSamaHttpClient
import com.liliwatch.tv.data.catalog.AnimeSamaDomainConfig
import com.liliwatch.tv.data.catalog.AnimeSamaDomainResolver
import com.liliwatch.tv.data.catalog.filterAnimeSamaSeasonsForLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.liliwatch.tv.data.catalog.AnimeSamaHtmlConnector
import com.liliwatch.tv.data.catalog.AnimeSamaSeason
import com.liliwatch.tv.data.catalog.AnimeSamaEpisode
import com.liliwatch.tv.data.search.AnimeCatalogAvailability
import com.liliwatch.tv.data.search.AnimeSearchRepository
import com.liliwatch.tv.data.search.RoomAnimeSearchCache
import com.liliwatch.tv.domain.model.Anime
import com.liliwatch.tv.domain.model.Season
import com.liliwatch.tv.domain.model.Episode
import com.liliwatch.tv.domain.model.CatalogRow
import com.liliwatch.tv.domain.model.catalogVersionOption
import java.util.concurrent.CancellationException
import java.io.IOException
import com.liliwatch.tv.ui.details.DetailsScreen
import com.liliwatch.tv.ui.episodes.EpisodesScreen
import com.liliwatch.tv.ui.home.HomeScreen
import com.liliwatch.tv.ui.player.PlayerSelectionScreen
import com.liliwatch.tv.ui.search.SearchScreen
import com.liliwatch.tv.ui.settings.SettingsScreen

@Composable
fun LiliWatchNavigation() {
    val context = LocalContext.current
    val domainPreferences = remember(context) {
        context.getSharedPreferences("anime_sama", Context.MODE_PRIVATE)
    }
    val animeSamaDomainConfig = remember(context) {
        AnimeSamaDomainConfig(
            domainPreferences.getString(
                AnimeSamaDomainConfig.PREFERENCE_KEY,
                AnimeSamaDomainConfig.DEFAULT_BASE_URL,
            ) ?: AnimeSamaDomainConfig.DEFAULT_BASE_URL,
        )
    }
    var domainStartupState by remember {
        mutableStateOf(AnimeSamaStartupState.CONNECTING)
    }
    var domainStartupError by remember { mutableStateOf<String?>(null) }
    var domainRetry by remember { mutableStateOf(0) }
    var continueWithSavedDomain by remember { mutableStateOf(false) }

    LaunchedEffect(animeSamaDomainConfig, domainRetry) {
        domainStartupState = AnimeSamaStartupState.CONNECTING
        domainStartupError = null
        continueWithSavedDomain = false
        try {
            val resolvedBaseUrl = withContext(Dispatchers.IO) {
                AnimeSamaDomainResolver().resolve()
            }
            animeSamaDomainConfig.update(resolvedBaseUrl)
            domainPreferences.edit()
                .putString(AnimeSamaDomainConfig.PREFERENCE_KEY, resolvedBaseUrl)
                .apply()
            domainStartupState = AnimeSamaStartupState.CONNECTED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            Log.w("AnimeSamaDomain", "Could not resolve the current Anime-Sama domain.", error)
            domainStartupError = error.message
                ?.takeIf { it.isNotBlank() }
                ?: "Le site relais n’a pas répondu."
            domainStartupState = AnimeSamaStartupState.FAILED
        }
    }

    if (domainStartupState == AnimeSamaStartupState.CONNECTING) {
        AnimeSamaConnectionScreen(
            isConnecting = true,
            currentDomain = animeSamaDomainConfig.baseUrl,
        )
        return
    }
    if (domainStartupState == AnimeSamaStartupState.FAILED && !continueWithSavedDomain) {
        AnimeSamaConnectionScreen(
            isConnecting = false,
            currentDomain = animeSamaDomainConfig.baseUrl,
            errorMessage = "Vérification du domaine impossible : ${domainStartupError.orEmpty()}",
            onRetry = { domainRetry++ },
            onContinueWithCurrentDomain = { continueWithSavedDomain = true },
        )
        return
    }

    val sessionManager = remember { PlaybackSessionManager() }
    val metadataProvider = remember { KitsuMetadataProvider() }
    val tmdbMetadataProvider = remember {
        TmdbMetadataProvider(BuildConfig.TMDB_READ_ACCESS_TOKEN)
    }
    val animeSamaHttpClient = remember(animeSamaDomainConfig) {
        AnimeSamaHttpClient(domainConfig = animeSamaDomainConfig)
    }
    val animeSamaConnector = remember(animeSamaHttpClient) {
        AnimeSamaHtmlConnector(animeSamaHttpClient, animeSamaDomainConfig)
    }
    val animeSamaPlaybackProvider = remember(animeSamaHttpClient) {
        AnimeSamaPlaybackProvider(animeSamaHttpClient)
    }
    val database = remember(context) { LiliWatchDatabase.create(context) }
    val libraryDao = remember(database) { database.libraryDao() }
    val searchHistoryDao = remember(database) { database.searchHistoryDao() }
    val searchRepository = remember(metadataProvider, animeSamaConnector, libraryDao) {
        AnimeSearchRepository(
            metadataProvider = metadataProvider,
            catalogProvider = animeSamaConnector,
            cache = RoomAnimeSearchCache(libraryDao),
        )
    }
    val favoriteIds by libraryDao.favoriteIds().collectAsState(initial = emptyList())
    val historyIds by libraryDao.historyIds().collectAsState(initial = emptyList())
    val recentSearches by searchHistoryDao.searchHistory().collectAsState(initial = emptyList())
    val backStack = rememberNavBackStack(HomeRoute)
    var realCatalog by remember { mutableStateOf(emptyMap<String, Anime>()) }
    var realEntries by remember {
        mutableStateOf(emptyMap<String, com.liliwatch.tv.data.catalog.AnimeSamaSearchEntry>())
    }
    var catalogSeasonsByAnime by remember {
        mutableStateOf(emptyMap<String, List<AnimeSamaSeason>>())
    }
    val homeRows = remember(realCatalog) {
        realCatalog.values.toList()
            .takeIf { it.isNotEmpty() }
            ?.let { listOf(CatalogRow("recently-verified", "Animes vérifiés récemment", it)) }
            .orEmpty()
    }

    fun switchTopLevel(target: NavKey) {
        if (backStack.lastOrNull() == target) return
        while (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
        if (target != HomeRoute) {
            backStack.add(target)
        }
    }

    NavDisplay(
        backStack = backStack,
        onBack = {
            if (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
        },
        entryProvider = entryProvider {
            entry<HomeRoute> {
                HomeScreen(
                    rows = homeRows,
                    onOpenSearch = { switchTopLevel(SearchRoute) },
                    onOpenSettings = { switchTopLevel(SettingsRoute) },
                    onOpenMyList = { switchTopLevel(MyListRoute) },
                    onOpenHistory = { switchTopLevel(HistoryRoute) },
                    onAnimeSelected = { animeId -> backStack.add(DetailsRoute(animeId)) },
                )
            }

            entry<SearchRoute> {
                SearchScreen(
                    onOpenHome = { switchTopLevel(HomeRoute) },
                    onOpenSettings = { switchTopLevel(SettingsRoute) },
                    onBack = { backStack.removeLastOrNull() },
                    onAnimeSelected = { animeId ->
                        backStack.add(DetailsRoute(animeId))
                    },
                    onSearch = { query ->
                        searchRepository.search(query).onEach { state ->
                            if (state.candidates.isNotEmpty()) {
                                realCatalog = realCatalog + state.candidates.associate {
                                    it.anime.id to it.anime
                                }
                                realEntries = realEntries + state.candidates
                                    .mapNotNull { candidate ->
                                        candidate.catalogEntry?.let { candidate.anime.id to it }
                                    }
                                    .toMap()
                            }
                        }
                    },
                    recentQueries = recentSearches.map(SearchHistoryEntity::query),
                    onHistorySelected = { query ->
                        CoroutineScope(Dispatchers.IO).launch {
                            searchHistoryDao.touch(query, System.currentTimeMillis())
                        }
                    },
                    onHistoryRemoved = { query ->
                        CoroutineScope(Dispatchers.IO).launch {
                            searchHistoryDao.delete(query)
                        }
                    },
                    onHistoryCleared = {
                        CoroutineScope(Dispatchers.IO).launch {
                            searchHistoryDao.clear()
                        }
                    },
                    onQueryCommitted = { query ->
                        CoroutineScope(Dispatchers.IO).launch {
                            searchHistoryDao.put(query, System.currentTimeMillis())
                        }
                    },
                )
            }
            entry<DetailsRoute> { route ->
                val anime = remember(route.animeId, realCatalog) {
                    realCatalog[route.animeId]
                }
                var detailsStatus by remember(route.animeId) { mutableStateOf<String?>(null) }
                val detailsScope = rememberCoroutineScope()
                var languageLoadJob by remember(route.animeId) { mutableStateOf<Job?>(null) }
                LaunchedEffect(route.animeId) {
                    val entry = realEntries[route.animeId]
                    val current = realCatalog[route.animeId]
                    if (entry != null && current != null && current.seasons.isEmpty()) {
                        detailsStatus = "Chargement des saisons et des épisodes…"
                        try {
                            val details = withContext(Dispatchers.IO) {
                                animeSamaConnector.getDetails(entry)
                            }
                            if (details == null) {
                                detailsStatus = "La fiche n’a pas pu être chargée. Réessaie plus tard."
                                return@LaunchedEffect
                            }
                            val sourceSeasons = details.seasons.filter { it.contentType != "Scan" }
                            catalogSeasonsByAnime = catalogSeasonsByAnime +
                                (route.animeId to sourceSeasons)
                            val kitsuMatches = withContext(Dispatchers.IO) {
                                metadataProvider.searchAll(current.title)
                            }
                            val mainKitsu = matchKitsuMetadata(current.title, kitsuMatches)
                            val episodesBySeason = sourceSeasons.mapIndexed { seasonIndex, season ->
                                val kitsu = resolveKitsuSeason(
                                    animeTitle = current.title,
                                    season = season,
                                    candidates = kitsuMatches,
                                    metadataProvider = metadataProvider,
                                )
                                val episodeData = if (seasonIndex == 0) {
                                    withContext(Dispatchers.IO) {
                                        animeSamaConnector.getEpisodes(season.url)
                                    }
                                } else {
                                    emptyList()
                                }
                                val catalogEpisodes = if (seasonIndex == 0) {
                                    withContext(Dispatchers.IO) {
                                        buildEpisodeArtwork(
                                            title = current.title,
                                            alternativeTitles = current.alternativeTitles +
                                                mainKitsu?.alternativeTitles.orEmpty(),
                                            season = season,
                                            episodes = episodeData,
                                            kitsuId = kitsu?.kitsuId,
                                            catalogPosterUrl = current.catalogPosterUrl,
                                            seasonNumber = season.seasonNumber,
                                            metadataProvider = metadataProvider,
                                            tmdbMetadataProvider = tmdbMetadataProvider,
                                        )
                                    }
                                } else {
                                    emptyList()
                                }
                                val seasonId = catalogSeasonId(route.animeId, season.url)
                                Season(
                                    id = seasonId,
                                    number = season.seasonNumber ?: seasonIndex + 1,
                                    title = season.name,
                                    episodes = catalogEpisodes.map { episode ->
                                        episode.copy(id = "$seasonId:e${episode.number}")
                                    },
                                    sourceUrl = season.url,
                                    language = season.language,
                                    contentType = season.contentType,
                                    kitsuId = kitsu?.kitsuId,
                                    sourceSeasonNumber = season.seasonNumber,
                                )
                            }
                            realCatalog = realCatalog + (route.animeId to current.copy(
                                title = details.title,
                                synopsis = details.synopsis ?: current.synopsis,
                                alternativeTitles = current.alternativeTitles.ifEmpty {
                                    mainKitsu?.alternativeTitles.orEmpty()
                                },
                                genres = current.genres.ifEmpty { mainKitsu?.genres.orEmpty() },
                                seasons = episodesBySeason,
                                posterUrl = mainKitsu?.posterUrl ?: details.posterUrl ?: current.posterUrl,
                                catalogPosterUrl = details.posterUrl ?: current.catalogPosterUrl,
                                availableLanguages = details.availableLanguages,
                                languageSeasonUrls = details.languageSeasonUrls,
                                isFilm = details.isFilm,
                                kitsuId = mainKitsu?.kitsuId ?: current.kitsuId,
                            ))
                            detailsStatus = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            detailsStatus = "Une erreur est survenue pendant le chargement de la fiche."
                        }
                    }
                }
                val isFavorite = route.animeId in favoriteIds
                DetailsScreen(
                    anime = anime,
                    onBack = { backStack.removeLastOrNull() },
                    metadataProvider = metadataProvider,
                    isFavorite = isFavorite,
                    detailsStatus = detailsStatus,
                    onToggleFavorite = {
                        CoroutineScope(Dispatchers.IO).launch {
                            if (isFavorite) {
                                libraryDao.removeFavorite(route.animeId)
                            } else {
                                libraryDao.setFavorite(
                                    FavoriteEntity(route.animeId, System.currentTimeMillis()),
                                )
                            }
                        }
                    },
                    onViewed = {
                        CoroutineScope(Dispatchers.IO).launch {
                            libraryDao.markViewed(
                                HistoryEntity(route.animeId, System.currentTimeMillis()),
                            )
                        }
                    },
                    onLanguageChanged = { language ->
                        val current = realCatalog[route.animeId] ?: return@DetailsScreen
                        val requestedVersion = language.uppercase()
                        val languageUrl = current.languageSeasonUrls[requestedVersion]
                        if (languageUrl == null) {
                            detailsStatus = "Aucune URL de catalogue confirmée pour $requestedVersion."
                            return@DetailsScreen
                        }
                        languageLoadJob?.cancel()
                        languageLoadJob = null
                        val currentVersion = current.seasons.firstOrNull()
                            ?.language
                            ?.let(::catalogVersionOption)
                        if (currentVersion == requestedVersion) {
                            detailsStatus = null
                            return@DetailsScreen
                        }

                        detailsStatus = "Chargement de la version $requestedVersion…"
                        languageLoadJob = detailsScope.launch {
                            try {
                                val sourceSeasons = catalogSeasonsByAnime[route.animeId].orEmpty()
                                val seasons = withContext(Dispatchers.IO) {
                                    animeSamaConnector.getSeasonsForLanguage(
                                        languageUrl = languageUrl,
                                        sourceSeasons = sourceSeasons,
                                    )
                                }
                                val matchingSeasons = filterAnimeSamaSeasonsForLanguage(
                                    seasons,
                                    requestedVersion,
                                )
                                if (matchingSeasons.isEmpty()) {
                                    detailsStatus = "Aucune saison confirmée pour la version $requestedVersion."
                                    return@launch
                                }
                                val updatedSeasons = matchingSeasons.mapIndexed { seasonIndex, season ->
                                    val seasonNumber = season.seasonNumber ?: seasonIndex + 1
                                    val kitsuId = current.seasons.firstOrNull {
                                        it.number == seasonNumber && it.contentType == season.contentType
                                    }?.kitsuId
                                    val episodeData = if (seasonIndex == 0) {
                                        withContext(Dispatchers.IO) {
                                            animeSamaConnector.getEpisodes(season.url)
                                        }
                                    } else {
                                        emptyList()
                                    }
                                    val catalogEpisodes = if (seasonIndex == 0) {
                                        withContext(Dispatchers.IO) {
                                            buildEpisodeArtwork(
                                                title = current.title,
                                                alternativeTitles = current.alternativeTitles,
                                                season = season,
                                                episodes = episodeData,
                                                kitsuId = kitsuId,
                                                catalogPosterUrl = current.catalogPosterUrl,
                                                seasonNumber = season.seasonNumber,
                                                metadataProvider = metadataProvider,
                                                tmdbMetadataProvider = tmdbMetadataProvider,
                                            )
                                        }
                                    } else {
                                        emptyList()
                                    }
                                    val seasonId = catalogSeasonId(route.animeId, season.url)
                                    Season(
                                        id = seasonId,
                                        number = seasonNumber,
                                        title = season.name,
                                        episodes = catalogEpisodes.map { episode ->
                                            episode.copy(id = "$seasonId:e${episode.number}")
                                        },
                                        sourceUrl = season.url,
                                        language = season.language,
                                        contentType = season.contentType,
                                        kitsuId = kitsuId,
                                        sourceSeasonNumber = season.seasonNumber,
                                    )
                                }
                                realCatalog = realCatalog + (
                                    route.animeId to current.copy(
                                        seasons = updatedSeasons,
                                        isFilm = updatedSeasons.any { it.contentType == "Film" } &&
                                            updatedSeasons.none { it.contentType == "Série" },
                                    )
                                )
                                detailsStatus = null
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                detailsStatus = "Impossible de charger la version $requestedVersion."
                            }
                        }
                    },
                    onSelectSeason = { seasonId ->
                        backStack.add(
                            EpisodesRoute(
                                animeId = route.animeId,
                                initialSeasonId = seasonId,
                            ),
                        )
                    },
                )
            }
            entry<EpisodesRoute> { route ->
                val anime = remember(route.animeId, realCatalog) {
                    realCatalog[route.animeId]
                }
                EpisodesScreen(
                    anime = anime,
                    initialSeasonId = route.initialSeasonId,
                    onBack = { backStack.removeLastOrNull() },
                    onEpisodeSelected = { seasonId, episodeId ->
                        backStack.add(
                            PlayerSelectionRoute(
                                animeId = route.animeId,
                                seasonId = seasonId,
                                episodeId = episodeId,
                            ),
                        )
                    },
                    onLoadSeason = { season ->
                        val current = realCatalog[route.animeId]
                        val sourceUrl = season.sourceUrl
                        if (current != null && sourceUrl != null) {
                            val episodeData = withContext(Dispatchers.IO) {
                                animeSamaConnector.getEpisodes(sourceUrl)
                            }
                            val episodes = withContext(Dispatchers.IO) {
                                buildEpisodeArtwork(
                                    title = current.title,
                                    alternativeTitles = current.alternativeTitles,
                                    season = AnimeSamaSeason(
                                        name = season.title,
                                        url = sourceUrl,
                                        language = season.language,
                                        contentType = season.contentType,
                                        seasonNumber = season.sourceSeasonNumber,
                                    ),
                                    episodes = episodeData,
                                    kitsuId = season.kitsuId,
                                    catalogPosterUrl = current.catalogPosterUrl,
                                    seasonNumber = season.sourceSeasonNumber,
                                    metadataProvider = metadataProvider,
                                    tmdbMetadataProvider = tmdbMetadataProvider,
                                ).map { it.copy(id = "${season.id}:e${it.number}") }
                            }
                            val updatedSeasons = current.seasons.map {
                                if (it.id == season.id) it.copy(episodes = episodes) else it
                            }
                            realCatalog = realCatalog + (
                                route.animeId to current.copy(seasons = updatedSeasons)
                                )
                        }
                    },
                )
            }
            entry<PlayerSelectionRoute> { route ->
                val anime = remember(route.animeId, realCatalog) {
                    realCatalog[route.animeId]
                }
                val season = remember(anime, route.seasonId) {
                    anime?.seasons?.firstOrNull { it.id == route.seasonId }
                }
                val episode = remember(season, route.episodeId) {
                    season?.episodes?.firstOrNull { it.id == route.episodeId }
                }
                val options = emptyList<com.liliwatch.tv.domain.model.PlayerOption>()
                PlayerSelectionScreen(
                    animeTitle = anime?.title ?: "Anime inconnu",
                    seasonTitle = season?.title ?: "Saison",
                    episodeTitle = episode?.title ?: "Épisode",
                    options = options,
                    sessionManager = sessionManager,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenTestPlayback = {
                        backStack.add(
                            TestPlaybackRoute(
                                url = "https://storage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                                directMp4 = true,
                            ),
                        )
                    },
                    seasonUrl = season?.sourceUrl,
                    episodeNumber = episode?.number ?: 1,
                    playbackProvider = animeSamaPlaybackProvider,
                    onPlaybackResolved = { url, directMp4 ->
                        backStack.add(
                            TestPlaybackRoute(
                                url = url,
                                directMp4 = directMp4,
                                animeTitle = anime?.title,
                                seasonTitle = season?.title,
                                episodeNumber = episode?.number,
                                animeId = route.animeId,
                                seasonId = route.seasonId,
                                episodeId = episode?.id,
                            ),
                        )
                    },
                )
            }
            entry<TestPlaybackRoute> { route ->
                if (route.directMp4) {
                    val playerAnime = route.animeId?.let(realCatalog::get)
                    val playerSeason = playerAnime?.seasons?.firstOrNull {
                        it.id == route.seasonId
                    }
                    val playerEpisode = playerSeason?.episodes?.firstOrNull {
                        it.id == route.episodeId
                    }
                    val episodeIndex = playerSeason?.episodes?.indexOfFirst {
                        it.id == playerEpisode?.id
                    } ?: -1
                    fun openAdjacentEpisode(target: Episode?) {
                        val animeId = route.animeId ?: return
                        val seasonId = route.seasonId ?: return
                        if (target == null) return
                        backStack.removeLastOrNull()
                        backStack.removeLastOrNull()
                        backStack.add(
                            PlayerSelectionRoute(
                                animeId = animeId,
                                seasonId = seasonId,
                                episodeId = target.id,
                            ),
                        )
                    }
                    Media3PlayerScreen(
                        onBack = { backStack.removeLastOrNull() },
                        streamUrl = route.url,
                        animeTitle = route.animeTitle,
                        seasonTitle = route.seasonTitle,
                        episodeNumber = route.episodeNumber,
                        onPreviousEpisode = if (episodeIndex > 0) {
                            { openAdjacentEpisode(playerSeason?.episodes?.getOrNull(episodeIndex - 1)) }
                        } else {
                            null
                        },
                        onNextEpisode = if (episodeIndex >= 0 &&
                            episodeIndex < (playerSeason?.episodes?.lastIndex ?: -1)
                        ) {
                            { openAdjacentEpisode(playerSeason?.episodes?.getOrNull(episodeIndex + 1)) }
                        } else {
                            null
                        },
                    )
                } else {
                    AnimeSamaWebViewScreen(
                        url = route.url,
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
            }
            entry<SettingsRoute> {
                SettingsScreen(
                    onOpenHome = { switchTopLevel(HomeRoute) },
                    onOpenSearch = { switchTopLevel(SearchRoute) },
                    onBack = { backStack.removeLastOrNull() },
                )
            }
            entry<MyListRoute> {
                LibraryScreen(
                    title = "Ma liste",
                    destination = RailDestination.LIST,
                    items = favoriteIds.mapNotNull { realCatalog[it] },
                    onOpenHome = { switchTopLevel(HomeRoute) },
                    onOpenSearch = { switchTopLevel(SearchRoute) },
                    onOpenSettings = { switchTopLevel(SettingsRoute) },
                    onOpenMyList = {},
                    onOpenHistory = { switchTopLevel(HistoryRoute) },
                    onAnimeSelected = { animeId -> backStack.add(DetailsRoute(animeId)) },
                )
            }
            entry<HistoryRoute> {
                LibraryScreen(
                    title = "Historique",
                    destination = RailDestination.HISTORY,
                    items = historyIds.mapNotNull { realCatalog[it] },
                    onOpenHome = { switchTopLevel(HomeRoute) },
                    onOpenSearch = { switchTopLevel(SearchRoute) },
                    onOpenSettings = { switchTopLevel(SettingsRoute) },
                    onOpenMyList = { switchTopLevel(MyListRoute) },
                    onOpenHistory = {},
                    onAnimeSelected = { animeId -> backStack.add(DetailsRoute(animeId)) },
                )
            }
        },
    )
}

private enum class AnimeSamaStartupState {
    CONNECTING,
    CONNECTED,
    FAILED,
}

private suspend fun resolveKitsuSeason(
    animeTitle: String,
    season: AnimeSamaSeason,
    candidates: List<KitsuMetadata>,
    metadataProvider: KitsuMetadataProvider,
): KitsuMetadata? {
    matchKitsuSeasonMetadata(
        animeTitle = animeTitle,
        seasonNumber = season.seasonNumber,
        seasonTitle = season.name,
        contentType = season.contentType,
        candidates = candidates,
    )?.let { return it }

    val seasonQuery = when {
        season.contentType == "Film" -> {
            val filmNumber = Regex("\\d+").find(season.name)?.value
            if (filmNumber != null) "$animeTitle $filmNumber" else "$animeTitle ${season.name}"
        }
        season.seasonNumber != null -> "$animeTitle Season ${season.seasonNumber}"
        else -> "$animeTitle ${season.name}"
    }
    val directMatches = withContext(Dispatchers.IO) {
        metadataProvider.searchAll(seasonQuery)
    }
    return matchKitsuSeasonMetadata(
        animeTitle = animeTitle,
        seasonNumber = season.seasonNumber,
        seasonTitle = season.name,
        contentType = season.contentType,
        candidates = directMatches,
        directSeasonSearch = true,
    )
}

private suspend fun buildEpisodeArtwork(
    title: String,
    alternativeTitles: List<String>,
    season: AnimeSamaSeason,
    episodes: List<AnimeSamaEpisode>,
    kitsuId: String?,
    catalogPosterUrl: String?,
    seasonNumber: Int?,
    metadataProvider: KitsuMetadataProvider,
    tmdbMetadataProvider: TmdbMetadataProvider,
): List<Episode> {
    if (episodes.isEmpty()) return emptyList()

    val kitsuThumbnails = kitsuId?.let { id ->
        withContext(Dispatchers.IO) {
            metadataProvider.episodes(id)
        }.mapNotNull { item ->
            item.thumbnailUrl?.let { item.number to it }
        }.toMap()
    }.orEmpty()
    val tmdbThumbnails = if (season.contentType == "Série" &&
        seasonNumber != null &&
        episodes.any { it.number !in kitsuThumbnails }
    ) {
        tmdbMetadataProvider.episodeThumbnails(
            title = title,
            alternativeTitles = alternativeTitles,
            seasonNumber = seasonNumber,
        )
    } else {
        emptyMap()
    }

    return episodes.map { episode ->
        val kitsuThumbnail = kitsuThumbnails[episode.number]
        val tmdbThumbnail = tmdbThumbnails[episode.number]
        val primaryThumbnail = kitsuThumbnail ?: tmdbThumbnail
        val fallbackThumbnails = buildList {
            if (kitsuThumbnail != null) tmdbThumbnail?.let(::add)
            catalogPosterUrl?.let(::add)
        }.filterNot { it == primaryThumbnail }.distinct()

        Episode(
            id = "episode:${episode.number}",
            number = episode.number,
            title = "Épisode ${episode.number}",
            sourceReference = episode.reference,
            posterUrl = primaryThumbnail,
            fallbackPosterUrls = fallbackThumbnails,
        )
    }
}

private fun catalogSeasonId(animeId: String, seasonUrl: String): String =
    "$animeId:${seasonUrl.substringAfter("/catalogue/").trim('/').replace('/', '-')}"
