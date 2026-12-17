package com.liliwatch.tv.data.search

import androidx.compose.ui.graphics.Color
import com.liliwatch.tv.data.catalog.AnimeSamaCatalogSearchSource
import com.liliwatch.tv.data.catalog.AnimeSamaDetails
import com.liliwatch.tv.data.catalog.AnimeSamaHttpException
import com.liliwatch.tv.data.catalog.AnimeSamaSearchEntry
import com.liliwatch.tv.data.catalog.AnimeSamaSlugMatch
import com.liliwatch.tv.data.catalog.expandAnimeSearchAlias
import com.liliwatch.tv.data.metadata.KitsuMetadata
import com.liliwatch.tv.data.metadata.MetadataProvider
import com.liliwatch.tv.data.metadata.TmdbAnimeMetadata
import com.liliwatch.tv.data.metadata.TmdbAnimeSearchSource
import com.liliwatch.tv.data.metadata.normalizeAnimeTitle
import com.liliwatch.tv.data.metadata.rankKitsuMetadata
import com.liliwatch.tv.data.metadata.scoreAnimeTitle
import com.liliwatch.tv.domain.model.Anime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.selects.select
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

interface AnimeSearchCache {
    suspend fun get(key: String, now: Long): String?
    suspend fun put(key: String, payload: String, expiresAt: Long)
    suspend fun remove(key: String)
}

enum class AnimeCatalogAvailability {
    VERIFYING,
    AVAILABLE,
    NO_EPISODES,
    NOT_FOUND,
    NOT_VERIFIED,
    CHECK_FAILED,
}

enum class AnimeSearchPhase {
    IDLE,
    SEARCHING_KITSU,
    VERIFYING_ANIME_SAMA,
    COMPLETE,
    ERROR,
}

data class AnimeSearchCandidate(
    val anime: Anime,
    val availability: AnimeCatalogAvailability,
    val matchScore: Int,
    val catalogEntry: AnimeSamaSearchEntry? = null,
)

data class AnimeSearchState(
    val phase: AnimeSearchPhase,
    val candidates: List<AnimeSearchCandidate> = emptyList(),
    val message: String? = null,
    val failure: AnimeSearchFailure? = null,
)

private sealed interface SearchAttempt<out T> {
    data class Success<T>(val value: T) : SearchAttempt<T>
    data class Failure(val error: Exception) : SearchAttempt<Nothing>
}

private sealed interface InitialProviderResult {
    data class Kitsu(val attempt: SearchAttempt<List<KitsuMetadata>>) : InitialProviderResult
    data class Tmdb(val attempt: SearchAttempt<List<TmdbAnimeMetadata>>) : InitialProviderResult
}

private suspend fun <T> captureSearchAttempt(
    search: suspend () -> T,
): SearchAttempt<T> =
    try {
        SearchAttempt.Success(search())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: IOException) {
        SearchAttempt.Failure(error)
    } catch (error: SerializationException) {
        SearchAttempt.Failure(error)
    }

class AnimeSearchRepository(
    private val metadataProvider: MetadataProvider,
    private val catalogProvider: AnimeSamaCatalogSearchSource,
    private val cache: AnimeSearchCache,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val tmdbSearchSource: TmdbAnimeSearchSource? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<AnimeSearchState>>()

    fun search(query: String): Flow<AnimeSearchState> = flow {
        val trimmedQuery = query.trim()
        if (trimmedQuery.length < 2) {
            emit(AnimeSearchState(AnimeSearchPhase.IDLE))
            return@flow
        }

        val canonicalQuery = expandAnimeSearchAlias(trimmedQuery)
        val requestKey = normalizeAnimeTitle(canonicalQuery)
        val completion = CompletableDeferred<AnimeSearchState>()
        val existing = inFlight.putIfAbsent(requestKey, completion)
        if (existing != null) {
            emit(AnimeSearchState(AnimeSearchPhase.SEARCHING_KITSU))
            try {
                emit(existing.await())
            } catch (cancelled: CancellationException) {
                currentCoroutineContext().ensureActive()
                emitAll(search(trimmedQuery))
            }
            return@flow
        }

        try {
            searchOnce(trimmedQuery, canonicalQuery).collect { state ->
                if (state.phase == AnimeSearchPhase.COMPLETE || state.phase == AnimeSearchPhase.ERROR) {
                    completion.complete(state)
                }
                emit(state)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            inFlight.remove(requestKey, completion)
            if (!completion.isCompleted) {
                completion.completeExceptionally(CancellationException("Anime search was cancelled."))
            }
        }
    }

    private fun searchOnce(
        userQuery: String,
        canonicalQuery: String,
    ): Flow<AnimeSearchState> = flow {
        emit(
            AnimeSearchState(
                AnimeSearchPhase.SEARCHING_KITSU,
                message = "Recherche simultanée Kitsu + Anime-Sama…",
            ),
        )
        coroutineScope {
            val kitsuSearch = async {
                captureSearchAttempt { loadKitsuResults(canonicalQuery) }
            }
            val catalogSearch = async {
                captureSearchAttempt { loadCatalogResults(userQuery) }
            }
            val directSlugSearch = async {
                captureSearchAttempt { loadDirectSlugMatch(userQuery) }
            }
            val tmdbSearch = async {
                captureSearchAttempt {
                    tmdbSearchSource?.searchAnime(canonicalQuery).orEmpty()
                }
            }

            var earlyTmdbCandidates = emptyList<AnimeSearchCandidate>()
            val kitsuAttempt = when (
                val firstResult = select<InitialProviderResult> {
                    kitsuSearch.onAwait { InitialProviderResult.Kitsu(it) }
                    tmdbSearch.onAwait { InitialProviderResult.Tmdb(it) }
                }
            ) {
                is InitialProviderResult.Kitsu -> firstResult.attempt
                is InitialProviderResult.Tmdb -> {
                    earlyTmdbCandidates =
                        (firstResult.attempt as? SearchAttempt.Success)?.value.orEmpty()
                            .filter(TmdbAnimeMetadata::isConfirmedAnime)
                            .map { it.toSearchCandidate(userQuery) }
                    if (earlyTmdbCandidates.isNotEmpty()) {
                        emit(
                            AnimeSearchState(
                                phase = AnimeSearchPhase.SEARCHING_KITSU,
                                candidates = earlyTmdbCandidates,
                                message = "Premiers résultats TMDB; recherche Kitsu en cours…",
                            ),
                        )
                    }
                    kitsuSearch.await()
                }
            }
            if (kitsuAttempt is SearchAttempt.Failure) {
                val directAttempt = directSlugSearch.await()
                val catalogAttempt = catalogSearch.await()
                val directMatch = (directAttempt as? SearchAttempt.Success)?.value
                val tmdbCandidates = readyTmdbCandidates(tmdbSearch, emptyList(), userQuery)
                val catalogEntries =
                    (catalogAttempt as? SearchAttempt.Success)?.value.orEmpty()
                        .filterNot { it.slug == directMatch?.entry?.slug }
                val animeSamaCandidates = verifyCatalogOnlyEntries(catalogEntries)
                if (directMatch != null) {
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.COMPLETE,
                            candidates = (listOf(directMatch.toCandidate()) +
                                animeSamaCandidates + tmdbCandidates)
                                .distinctBy { it.catalogEntry?.slug ?: it.anime.id },
                            message = if (animeSamaCandidates.isEmpty() && tmdbCandidates.isEmpty()) {
                                "Anime confirmé sur Anime-Sama; Kitsu est indisponible."
                            } else {
                                "Résultats trouvés malgré l’indisponibilité de Kitsu."
                            },
                        ),
                    )
                } else if (animeSamaCandidates.isNotEmpty() || tmdbCandidates.isNotEmpty()) {
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.COMPLETE,
                            candidates = (animeSamaCandidates + tmdbCandidates)
                                .distinctBy { it.catalogEntry?.slug ?: it.anime.id },
                            message = if (animeSamaCandidates.isNotEmpty()) {
                                "Kitsu est indisponible; résultats Anime-Sama vérifiés."
                            } else {
                                "Résultats TMDB; la disponibilité Anime-Sama n’est pas vérifiée."
                            },
                            failure = kitsuAttempt.error.toKitsuSearchFailure(),
                        ),
                    )
                } else {
                    val message = if (catalogAttempt is SearchAttempt.Failure) {
                        "Kitsu et Anime-Sama n’ont pas répondu. Vérifie la connexion puis réessaie."
                    } else {
                        "Kitsu n’a pas répondu. Vérifie la connexion puis réessaie."
                    }
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.ERROR,
                            message = message,
                            failure = if (catalogAttempt is SearchAttempt.Failure) {
                                catalogAttempt.error.toAnimeSamaSearchFailure()
                            } else {
                                kitsuAttempt.error.toKitsuSearchFailure()
                            },
                        ),
                    )
                }
                return@coroutineScope
            }

            val kitsuResults = (kitsuAttempt as SearchAttempt.Success).value
            var matches = rankKitsuMetadata(canonicalQuery, kitsuResults)
            if (matches.isEmpty() &&
                normalizeAnimeTitle(userQuery) != normalizeAnimeTitle(canonicalQuery)
            ) {
                matches = try {
                    rankKitsuMetadata(userQuery, loadKitsuResults(userQuery))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: IOException) {
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.ERROR,
                            message = "Kitsu est indisponible. Vérifie la connexion puis réessaie.",
                            failure = error.toKitsuSearchFailure(),
                        ),
                    )
                    return@coroutineScope
                } catch (error: SerializationException) {
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.ERROR,
                            message = "Kitsu est indisponible. Vérifie la connexion puis réessaie.",
                            failure = error.toKitsuSearchFailure(),
                        ),
                    )
                    return@coroutineScope
                }
            }
            matches = matches.take(MAX_KITSU_CANDIDATES).map { match ->
                val metadata = match.metadata
                val preferredTitle = preferredDisplayTitle(userQuery, metadata)
                match.copy(
                    metadata = metadata.copy(
                        title = preferredTitle,
                        alternativeTitles = (
                            listOf(metadata.title) + metadata.alternativeTitles
                            )
                            .filter(String::isNotBlank)
                            .filterNot { normalizeAnimeTitle(it) == normalizeAnimeTitle(preferredTitle) }
                            .distinct(),
                    ),
                )
            }

            val candidateStates = LinkedHashMap<String, AnimeSearchCandidate>()
            earlyTmdbCandidates.forEach { candidateStates[it.anime.id] = it }
            matches.forEach { match ->
                candidateStates[match.metadata.kitsuId] = match.toCandidate(
                    availability = AnimeCatalogAvailability.VERIFYING,
                    displayTitle = preferredDisplayTitle(userQuery, match.metadata),
                )
            }
            mergeReadyTmdbCandidates(
                search = tmdbSearch,
                candidates = candidateStates,
                kitsu = matches.map { it.metadata },
                query = userQuery,
            )
            if (candidateStates.isNotEmpty()) {
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                        candidates = candidateStates.values.toList(),
                        message = "Titres identifiés sur Kitsu; vérification du catalogue Anime-Sama…",
                    ),
                )
            }

            val directAttempt = directSlugSearch.await()
            val directSlugMatch = (directAttempt as? SearchAttempt.Success)?.value
            val catalogAttempt = catalogSearch.await()
            val catalogSearchFailed = catalogAttempt is SearchAttempt.Failure
            val initialCatalogEntries = (catalogAttempt as? SearchAttempt.Success)?.value.orEmpty()
            val candidateCountBeforeTmdb = candidateStates.size
            mergeReadyTmdbCandidates(
                search = tmdbSearch,
                candidates = candidateStates,
                kitsu = matches.map { it.metadata },
                query = userQuery,
            )
            if (candidateStates.size > candidateCountBeforeTmdb) {
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                        candidates = candidateStates.values.toList(),
                        message = "Résultats complémentaires TMDB; disponibilité en cours de vérification…",
                    ),
                )
            }

            if (matches.isEmpty()) {
                if (directSlugMatch != null) {
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.COMPLETE,
                            candidates = listOf(directSlugMatch.toCandidate()) +
                                readyTmdbCandidates(tmdbSearch, emptyList(), userQuery),
                            message = "Anime confirmé sur Anime-Sama.",
                        ),
                    )
                } else {
                    val catalogOnlyCandidates = mutableListOf<AnimeSearchCandidate>()
                    for (entry in (initialCatalogEntries + listOfNotNull(directSlugMatch?.entry))
                        .distinctBy { it.slug }
                        .take(MAX_CATALOG_VERIFICATIONS)
                    ) {
                        val details = try {
                            catalogProvider.getDetails(entry)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (notFound: AnimeSamaHttpException) {
                            if (notFound.statusCode == 404) {
                                catalogOnlyCandidates += catalogEntryToCandidate(
                                    entry = entry,
                                    details = null,
                                    availability = AnimeCatalogAvailability.NOT_FOUND,
                                )
                            } else {
                                catalogOnlyCandidates += catalogEntryToCandidate(
                                    entry = entry,
                                    details = null,
                                    availability = AnimeCatalogAvailability.CHECK_FAILED,
                                )
                            }
                            continue
                        } catch (_: IOException) {
                            catalogOnlyCandidates += catalogEntryToCandidate(
                                entry = entry,
                                details = null,
                                availability = AnimeCatalogAvailability.CHECK_FAILED,
                            )
                            continue
                        } catch (_: SerializationException) {
                            catalogOnlyCandidates += catalogEntryToCandidate(
                                entry = entry,
                                details = null,
                                availability = AnimeCatalogAvailability.CHECK_FAILED,
                            )
                            continue
                        }
                        val availability = when {
                            details == null -> AnimeCatalogAvailability.NOT_FOUND
                            details.hasCatalogEpisodes -> AnimeCatalogAvailability.AVAILABLE
                            else -> AnimeCatalogAvailability.NO_EPISODES
                        }
                        catalogOnlyCandidates += catalogEntryToCandidate(
                            entry = entry,
                            details = details,
                            availability = availability,
                        )
                    }
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.COMPLETE,
                            candidates = catalogOnlyCandidates +
                                readyTmdbCandidates(tmdbSearch, emptyList(), userQuery),
                            message = if (catalogOnlyCandidates.isEmpty()) {
                                if (tmdbSearch.isCompleted &&
                                    (tmdbSearch.await() as? SearchAttempt.Success)?.value.orEmpty().isNotEmpty()
                                ) {
                                    "Aucun titre Kitsu correspondant; résultats TMDB affichés séparément."
                                } else {
                                    "Aucun titre correspondant trouvé sur Kitsu."
                                }
                            } else {
                                "Résultats confirmés directement depuis Anime-Sama."
                            },
                        ),
                    )
                }

                return@coroutineScope
            }

            val directKitsuId = directSlugMatch?.let { directMatch ->
                matches.maxByOrNull { match ->
                    bestTitleScore(directMatch.entry.title, match.metadata)
                }?.takeIf { match ->
                    bestTitleScore(directMatch.entry.title, match.metadata) >= MIN_CATALOG_MATCH_SCORE
                }?.metadata?.kitsuId
            }
            val pendingMatches = mutableListOf<com.liliwatch.tv.data.metadata.KitsuTitleMatch>()
            for (match in matches) {
                val mapping = if (match.metadata.kitsuId == directKitsuId) {
                    null
                } else {
                    readMapping(match.metadata.kitsuId)
                }
                if (mapping == null) {
                    pendingMatches += match
                } else {
                    candidateStates[match.metadata.kitsuId] = match.toCandidate(
                        availability = mapping.availability,
                        entry = mapping.entry,
                    )
                }
            }

            if (pendingMatches.isEmpty()) {
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.COMPLETE,
                        candidates = candidateStates.values.distinctBy {
                            it.catalogEntry?.slug ?: it.anime.id
                        },
                    ),
                )
                return@coroutineScope
            }

            emit(
                AnimeSearchState(
                    phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                    candidates = candidateStates.values.toList(),
                    message = "Vérification des correspondances Anime-Sama…",
                ),
            )

            var catalogEntries = (initialCatalogEntries + listOfNotNull(directSlugMatch?.entry))
                .distinctBy { it.slug }
            var rankedEntries = rankCatalogEntries(catalogEntries, pendingMatches)
            var catalogCheckFailed = catalogSearchFailed
            var catalogFailure = (catalogAttempt as? SearchAttempt.Failure)?.error
            if (rankedEntries.isEmpty() && !catalogSearchFailed) {
                val fallbackTitle = preferredCatalogQuery(
                    userQuery,
                    canonicalQuery,
                    pendingMatches.first().metadata,
                )
                val fallbackQuery = animeSamaSearchQuery(fallbackTitle)
                if (catalogSearchKey(fallbackQuery) != catalogSearchKey(userQuery)) {
                    try {
                        catalogEntries = loadCatalogResults(fallbackQuery)
                        catalogCheckFailed = false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: IOException) {
                        catalogCheckFailed = true
                        catalogFailure = error
                    } catch (error: SerializationException) {
                        catalogCheckFailed = true
                        catalogFailure = error
                    }
                    rankedEntries = rankCatalogEntries(catalogEntries, pendingMatches)
                }
            }

            if (rankedEntries.isEmpty()) {
                pendingMatches.forEach { match ->
                    candidateStates[match.metadata.kitsuId] = match.toCandidate(
                        availability = when {
                            catalogCheckFailed -> AnimeCatalogAvailability.CHECK_FAILED
                            catalogEntries.isEmpty() -> AnimeCatalogAvailability.NOT_FOUND
                            else -> AnimeCatalogAvailability.NOT_VERIFIED
                        },
                    )
                }
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.COMPLETE,
                        candidates = candidateStates.values.toList(),
                        message = if (catalogCheckFailed) {
                            "La vérification Anime-Sama a échoué. Les titres identifiés restent disponibles."
                        } else {
                            "Aucun résultat Anime-Sama suffisamment fiable n’a été confirmé."
                        },
                        failure = catalogFailure?.toAnimeSamaSearchFailure(),
                    ),
                )
                return@coroutineScope
            }

            for (rankedEntry in rankedEntries.take(MAX_CATALOG_VERIFICATIONS)) {
                val match = rankedEntry.kitsuMatch
                val details = try {
                    directSlugMatch
                        ?.takeIf { it.entry.slug == rankedEntry.entry.slug }
                        ?.details
                        ?: catalogProvider.getDetails(rankedEntry.entry)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (notFound: AnimeSamaHttpException) {
                    if (notFound.statusCode == 404) {
                        candidateStates[match.metadata.kitsuId] = match.toCandidate(
                            availability = AnimeCatalogAvailability.NOT_FOUND,
                        )
                        writeMapping(match.metadata, AnimeCatalogAvailability.NOT_FOUND, null)
                    } else {
                        candidateStates[match.metadata.kitsuId] = match.toCandidate(
                            availability = AnimeCatalogAvailability.CHECK_FAILED,
                        )
                    }
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                            candidates = candidateStates.values.toList(),
                            message = "Vérification Anime-Sama en cours…",
                        ),
                    )
                    continue
                } catch (_: IOException) {
                    candidateStates[match.metadata.kitsuId] = match.toCandidate(
                        availability = AnimeCatalogAvailability.CHECK_FAILED,
                    )
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                            candidates = candidateStates.values.toList(),
                            message = "Vérification Anime-Sama en cours…",
                        ),
                    )
                    continue
                } catch (_: SerializationException) {
                    candidateStates[match.metadata.kitsuId] = match.toCandidate(
                        availability = AnimeCatalogAvailability.CHECK_FAILED,
                    )
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                            candidates = candidateStates.values.toList(),
                            message = "Vérification Anime-Sama en cours…",
                        ),
                    )
                    continue
                }
                val availability = when {
                    details == null -> AnimeCatalogAvailability.NOT_FOUND
                    details.hasCatalogEpisodes -> AnimeCatalogAvailability.AVAILABLE
                    else -> AnimeCatalogAvailability.NO_EPISODES
                }
                val confirmedEntry = rankedEntry.entry.takeIf { details != null }
                candidateStates[match.metadata.kitsuId] = match.toCandidate(availability, confirmedEntry)
                writeMapping(match.metadata, availability, confirmedEntry)
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                        candidates = candidateStates.values.toList(),
                        message = "Vérification Anime-Sama en cours…",
                    ),
                )
            }

            val unmatchedCandidates = pendingMatches.filter { match ->
                candidateStates[match.metadata.kitsuId]?.availability == AnimeCatalogAvailability.VERIFYING
            }
            unmatchedCandidates.forEach { match ->
                candidateStates[match.metadata.kitsuId] = match.toCandidate(
                    availability = if (catalogCheckFailed) {
                        AnimeCatalogAvailability.CHECK_FAILED
                    } else {
                        AnimeCatalogAvailability.NOT_VERIFIED
                    },
                )
            }
            mergeReadyTmdbCandidates(
                search = tmdbSearch,
                candidates = candidateStates,
                kitsu = matches.map { it.metadata },
                query = userQuery,
            )
            emit(
                AnimeSearchState(
                    phase = AnimeSearchPhase.COMPLETE,
                    candidates = candidateStates.values.distinctBy {
                        it.catalogEntry?.slug ?: it.anime.id
                    },
                    message = "Vérification du catalogue terminée.",
                ),
            )
        }
    }

    private suspend fun verifyCatalogOnlyEntries(
        entries: List<AnimeSamaSearchEntry>,
    ): List<AnimeSearchCandidate> {
        val candidates = mutableListOf<AnimeSearchCandidate>()
        for (entry in entries.distinctBy(AnimeSamaSearchEntry::slug).take(MAX_CATALOG_VERIFICATIONS)) {
            val details = try {
                catalogProvider.getDetails(entry)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AnimeSamaHttpException) {
                candidates += catalogEntryToCandidate(
                    entry = entry,
                    details = null,
                    availability = if (error.statusCode == 404) {
                        AnimeCatalogAvailability.NOT_FOUND
                    } else {
                        AnimeCatalogAvailability.CHECK_FAILED
                    },
                )
                continue
            } catch (_: IOException) {
                candidates += catalogEntryToCandidate(
                    entry = entry,
                    details = null,
                    availability = AnimeCatalogAvailability.CHECK_FAILED,
                )
                continue
            } catch (_: SerializationException) {
                candidates += catalogEntryToCandidate(
                    entry = entry,
                    details = null,
                    availability = AnimeCatalogAvailability.CHECK_FAILED,
                )
                continue
            }
            val availability = when {
                details == null -> AnimeCatalogAvailability.NOT_FOUND
                details.hasCatalogEpisodes -> AnimeCatalogAvailability.AVAILABLE
                else -> AnimeCatalogAvailability.NO_EPISODES
            }
            candidates += catalogEntryToCandidate(entry, details, availability)
        }
        return candidates
    }

    private suspend fun readyTmdbCandidates(
        search: kotlinx.coroutines.Deferred<SearchAttempt<List<TmdbAnimeMetadata>>>,
        kitsu: List<KitsuMetadata>,
        query: String,
    ): List<AnimeSearchCandidate> {
        if (!search.isCompleted) return emptyList()
        val results = (search.await() as? SearchAttempt.Success)?.value.orEmpty()
        return results.mapNotNull { metadata ->
            val hasExactKitsuMatch = kitsu.any { candidate ->
                val exactTitle = (listOf(candidate.title, candidate.japaneseTitle) +
                    candidate.alternativeTitles)
                    .filterNotNull()
                    .any { kitsuTitle ->
                        listOfNotNull(metadata.title, metadata.originalTitle)
                            .any { tmdbTitle ->
                                normalizeAnimeTitle(kitsuTitle) == normalizeAnimeTitle(tmdbTitle)
                            }
                    }
                exactTitle &&
                    candidate.releaseYear != null &&
                    metadata.releaseYear != null &&
                    candidate.releaseYear == metadata.releaseYear
            }
            if (hasExactKitsuMatch || !metadata.isConfirmedAnime) return@mapNotNull null
            metadata.toSearchCandidate(query)
        }
    }

    private suspend fun mergeReadyTmdbCandidates(
        search: kotlinx.coroutines.Deferred<SearchAttempt<List<TmdbAnimeMetadata>>>,
        candidates: MutableMap<String, AnimeSearchCandidate>,
        kitsu: List<KitsuMetadata>,
        query: String,
    ) {
        if (!search.isCompleted) return
        val results = (search.await() as? SearchAttempt.Success)?.value.orEmpty()
        results.forEach { metadata ->
            val matchingKitsu = kitsu.firstOrNull { candidate ->
                val exactTitle = (listOf(candidate.title, candidate.japaneseTitle) +
                    candidate.alternativeTitles)
                    .filterNotNull()
                    .any { kitsuTitle ->
                        listOfNotNull(metadata.title, metadata.originalTitle)
                            .any { tmdbTitle ->
                                normalizeAnimeTitle(kitsuTitle) == normalizeAnimeTitle(tmdbTitle)
                            }
                    }
                exactTitle &&
                    candidate.releaseYear != null &&
                    metadata.releaseYear != null &&
                    candidate.releaseYear == metadata.releaseYear
            }
            if (matchingKitsu != null) {
                candidates.remove("tmdb:${metadata.tmdbId}")
                val current = candidates[matchingKitsu.kitsuId] ?: return@forEach
                candidates[matchingKitsu.kitsuId] = current.copy(
                    anime = current.anime.copy(
                        synopsis = current.anime.synopsis ?: metadata.synopsis,
                        posterUrl = current.anime.posterUrl ?: metadata.posterUrl,
                        backdropUrl = metadata.backdropUrl ?: current.anime.backdropUrl,
                        rating = current.anime.rating ?: metadata.rating,
                        ratingCount = current.anime.ratingCount ?: metadata.ratingCount,
                        tmdbId = metadata.tmdbId,
                    ),
                )
            } else if (metadata.isConfirmedAnime) {
                val candidate = metadata.toSearchCandidate(query)
                candidates[candidate.anime.id] = candidate
            }
        }
    }

    private fun TmdbAnimeMetadata.toSearchCandidate(query: String): AnimeSearchCandidate {
        val anime = Anime(
            id = "tmdb:$tmdbId",
            title = title,
            alternativeTitles = listOfNotNull(originalTitle).filterNot {
                normalizeAnimeTitle(it) == normalizeAnimeTitle(title)
            },
            synopsis = synopsis,
            genres = listOf("Animation"),
            releaseYear = releaseYear,
            accentColor = SEARCH_ACCENTS[tmdbId.hashCode().ushr(1) % SEARCH_ACCENTS.size],
            seasons = emptyList(),
            posterUrl = posterUrl,
            rating = rating,
            ratingCount = ratingCount,
            tmdbId = tmdbId,
            backdropUrl = backdropUrl,
        )
        return AnimeSearchCandidate(
            anime = anime,
            availability = AnimeCatalogAvailability.NOT_VERIFIED,
            matchScore = scoreAnimeTitle(query, title),
        )
    }

    private suspend fun loadDirectSlugMatch(query: String): AnimeSamaSlugMatch? {
        val slug = animeSamaSearchQuery(query).takeIf {
            it.length in 1..MAX_DIRECT_SLUG_LENGTH &&
                DIRECT_SLUG_PATTERN.matches(it)
        } ?: return null
        val key = directSlugKey(slug)
        val cached = cache.get(key, nowMillis())
        if (cached != null) {
            try {
                val match = json.decodeFromString<CachedDirectSlugLookup>(cached).match
                if (match == null || match.isConfirmedSlugMatch(slug)) return match
            } catch (_: SerializationException) {
                // Discard malformed cached entries and retry the bounded lookup.
            }
            cache.remove(key)
        }

        val match = catalogProvider.findBySlug(slug)
            ?.takeIf { it.isConfirmedSlugMatch(slug) }
        val ttl = if (match == null) {
            NEGATIVE_DIRECT_SLUG_CACHE_TTL_MS
        } else {
            DIRECT_SLUG_CACHE_TTL_MS
        }
        cache.put(
            key = key,
            payload = json.encodeToString(CachedDirectSlugLookup(match)),
            expiresAt = nowMillis() + ttl,
        )
        return match
    }

    private fun AnimeSamaSlugMatch.isConfirmedSlugMatch(expectedSlug: String): Boolean =
        entry.slug.equals(expectedSlug, ignoreCase = true) &&
            details.slug.equals(expectedSlug, ignoreCase = true) &&
            details.hasCatalogEpisodes

    private suspend fun loadKitsuResults(query: String): List<KitsuMetadata> {
        val key = "kitsu-search:v1:${normalizeAnimeTitle(query)}"
        val cached = cache.get(key, nowMillis())
        if (cached != null) {
            return try {
                json.decodeFromString<List<KitsuMetadata>>(cached)
            } catch (invalidCache: SerializationException) {
                cache.remove(key)
                metadataProvider.searchAll(query).also { saveKitsuResults(key, it) }
            }
        }
        return metadataProvider.searchAll(query).also { saveKitsuResults(key, it) }
    }

    private suspend fun loadCatalogResults(query: String): List<AnimeSamaSearchEntry> {
        val key = "anime-sama:search:v2:${catalogSearchKey(query)}"
        val cached = cache.get(key, nowMillis())
        if (cached != null) {
            try {
                return json.decodeFromString<List<AnimeSamaSearchEntry>>(cached)
            } catch (_: SerializationException) {
                cache.remove(key)
            }
        }

        val results = catalogProvider.search(query)
        val ttl = if (results.isEmpty()) {
            NEGATIVE_CATALOG_CACHE_TTL_MS
        } else {
            CATALOG_SEARCH_CACHE_TTL_MS
        }
        cache.put(
            key = key,
            payload = json.encodeToString(results),
            expiresAt = nowMillis() + ttl,
        )
        return results
    }

    private suspend fun saveKitsuResults(key: String, results: List<KitsuMetadata>) {
        val ttl = if (results.isEmpty()) EMPTY_KITSU_CACHE_TTL_MS else KITSU_CACHE_TTL_MS
        cache.put(
            key = key,
            payload = json.encodeToString(results),
            expiresAt = nowMillis() + ttl,
        )
    }

    private suspend fun readMapping(kitsuId: String): CachedAnimeSamaMapping? {
        val key = mappingKey(kitsuId)
        val payload = cache.get(key, nowMillis()) ?: return null
        return try {
            json.decodeFromString<CachedAnimeSamaMapping>(payload)
        } catch (invalidCache: SerializationException) {
            cache.remove(key)
            null
        }
    }

    private suspend fun writeMapping(
        metadata: KitsuMetadata,
        availability: AnimeCatalogAvailability,
        entry: AnimeSamaSearchEntry?,
    ) {
        if (availability == AnimeCatalogAvailability.NO_EPISODES ||
            availability == AnimeCatalogAvailability.CHECK_FAILED ||
            availability == AnimeCatalogAvailability.NOT_VERIFIED ||
            availability == AnimeCatalogAvailability.VERIFYING
        ) {
            cache.remove(mappingKey(metadata.kitsuId))
            return
        }
        val ttl = if (availability == AnimeCatalogAvailability.AVAILABLE) {
            AVAILABLE_MAPPING_TTL_MS
        } else {
            NEGATIVE_MAPPING_TTL_MS
        }
        val mapping = CachedAnimeSamaMapping(
            kitsuId = metadata.kitsuId,
            canonicalTitle = metadata.title,
            alternativeTitles = metadata.alternativeTitles,
            entry = entry,
            availability = availability,
            verifiedAt = nowMillis(),
        )
        cache.put(
            key = mappingKey(metadata.kitsuId),
            payload = json.encodeToString(mapping),
            expiresAt = nowMillis() + ttl,
        )
    }

    private fun preferredCatalogQuery(
        userQuery: String,
        canonicalQuery: String,
        metadata: KitsuMetadata,
    ): String =
        (listOf(metadata.title) + metadata.alternativeTitles)
            .filter(String::isNotBlank)
            .sortedWith(
                compareByDescending<String> {
                    maxOf(
                        scoreAnimeTitle(userQuery, it),
                        scoreAnimeTitle(canonicalQuery, it),
                    )
                }.thenBy(String::length),
            )
            .firstOrNull()
            ?: canonicalQuery

    private fun catalogSearchKey(query: String): String =
        query.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")

    private fun preferredDisplayTitle(query: String, metadata: KitsuMetadata): String {
        val normalizedQuery = normalizeAnimeTitle(query)
        if (normalizedQuery.isBlank()) return metadata.title
        val titles = (listOf(metadata.title) + metadata.alternativeTitles)
            .filter(String::isNotBlank)
            .distinctBy { normalizeAnimeTitle(it) }
        val exactAlternative = titles
            .filterNot { normalizeAnimeTitle(it) == normalizeAnimeTitle(metadata.title) }
            .firstOrNull { normalizeAnimeTitle(it) == normalizedQuery }
        if (exactAlternative != null) return exactAlternative
        val exactCanonical = titles.firstOrNull {
            normalizeAnimeTitle(it) == normalizedQuery
        }
        return exactCanonical ?: metadata.title
    }

    private fun bestTitleScore(title: String, metadata: KitsuMetadata): Int =
        (listOf(metadata.title) + metadata.alternativeTitles)
            .maxOfOrNull { scoreAnimeTitle(title, it) }
            ?: 0

    private fun rankCatalogEntries(
        entries: List<AnimeSamaSearchEntry>,
        matches: List<com.liliwatch.tv.data.metadata.KitsuTitleMatch>,
    ): List<RankedCatalogEntry> =
        entries.mapNotNull { entry ->
            val bestMatch = matches.maxWithOrNull(
                compareBy<com.liliwatch.tv.data.metadata.KitsuTitleMatch> {
                    bestTitleScore(entry.title, it.metadata)
                }.thenBy { it.score }
                    .thenBy { it.metadata.releaseYear ?: 0 },
            ) ?: return@mapNotNull null
            val score = bestTitleScore(entry.title, bestMatch.metadata)
            if (score < MIN_CATALOG_MATCH_SCORE) null else RankedCatalogEntry(entry, bestMatch, score)
        }.distinctBy { it.entry.slug }
            .sortedWith(
                compareByDescending<RankedCatalogEntry> { it.score }
                    .thenByDescending { it.kitsuMatch.score },
            )

    private fun com.liliwatch.tv.data.metadata.KitsuTitleMatch.toCandidate(
        availability: AnimeCatalogAvailability,
        entry: AnimeSamaSearchEntry? = null,
        displayTitle: String? = null,
    ): AnimeSearchCandidate {
        val metadata = this.metadata
        val id = entry?.let { "as:${it.slug}" } ?: "kitsu:${metadata.kitsuId}"
        val anime = Anime(
            id = id,
            title = displayTitle ?: metadata.title,
            alternativeTitles = metadata.alternativeTitles,
            synopsis = metadata.synopsis,
            genres = metadata.genres,
            releaseYear = metadata.releaseYear,
            accentColor = SEARCH_ACCENTS[metadata.kitsuId.hashCode().ushr(1) % SEARCH_ACCENTS.size],
            seasons = emptyList(),
            posterUrl = metadata.posterUrl ?: entry?.posterUrl,
            kitsuId = metadata.kitsuId,
            catalogPosterUrl = entry?.posterUrl,
            japaneseTitle = metadata.japaneseTitle,
            format = metadata.subtype,
            status = metadata.status,
            rating = metadata.averageRating,
            ratingCount = metadata.userCount,
            popularityRank = metadata.popularityRank,
        )
        return AnimeSearchCandidate(
            anime = anime,
            availability = availability,
            matchScore = score,
            catalogEntry = entry,
        )
    }

    private fun AnimeSamaSlugMatch.toCandidate(): AnimeSearchCandidate {
        val anime = Anime(
            id = "as:${entry.slug}",
            title = details.title,
            alternativeTitles = emptyList(),
            synopsis = details.synopsis,
            genres = emptyList(),
            releaseYear = null,
            accentColor = SEARCH_ACCENTS[entry.slug.hashCode().ushr(1) % SEARCH_ACCENTS.size],
            seasons = emptyList(),
            posterUrl = details.posterUrl ?: entry.posterUrl,
            catalogPosterUrl = entry.posterUrl,
        )
        return AnimeSearchCandidate(
            anime = anime,
            availability = AnimeCatalogAvailability.AVAILABLE,
            matchScore = 100,
            catalogEntry = entry,
        )
    }

    private fun catalogEntryToCandidate(
        entry: AnimeSamaSearchEntry,
        details: AnimeSamaDetails?,
        availability: AnimeCatalogAvailability,
    ): AnimeSearchCandidate {
        val anime = Anime(
            id = if (availability == AnimeCatalogAvailability.AVAILABLE) {
                "as:${entry.slug}"
            } else {
                "catalog:${entry.slug}"
            },
            title = details?.title ?: entry.title,
            alternativeTitles = emptyList(),
            synopsis = details?.synopsis,
            genres = emptyList(),
            releaseYear = null,
            accentColor = SEARCH_ACCENTS[entry.slug.hashCode().ushr(1) % SEARCH_ACCENTS.size],
            seasons = emptyList(),
            posterUrl = details?.posterUrl ?: entry.posterUrl,
            catalogPosterUrl = entry.posterUrl,
        )
        return AnimeSearchCandidate(
            anime = anime,
            availability = availability,
            matchScore = 70,
            catalogEntry = entry.takeIf {
                availability == AnimeCatalogAvailability.AVAILABLE
            },
        )
    }

    private data class RankedCatalogEntry(
        val entry: AnimeSamaSearchEntry,
        val kitsuMatch: com.liliwatch.tv.data.metadata.KitsuTitleMatch,
        val score: Int,
    )

    @Serializable
    private data class CachedAnimeSamaMapping(
        val kitsuId: String,
        val canonicalTitle: String,
        val alternativeTitles: List<String>,
        val entry: AnimeSamaSearchEntry?,
        val availability: AnimeCatalogAvailability,
        val verifiedAt: Long,
    )

    @Serializable
    private data class CachedDirectSlugLookup(
        val match: AnimeSamaSlugMatch?,
    )

    private fun mappingKey(kitsuId: String) = "anime-sama:mapping:v3:$kitsuId"
    private fun directSlugKey(slug: String) = "anime-sama:slug:v3:$slug"

    private companion object {
        const val MAX_KITSU_CANDIDATES = 8
        const val MAX_CATALOG_VERIFICATIONS = 3
        const val MIN_CATALOG_MATCH_SCORE = 55
        const val MAX_DIRECT_SLUG_LENGTH = 80
        const val KITSU_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
        const val EMPTY_KITSU_CACHE_TTL_MS = 2L * 60L * 1000L
        const val AVAILABLE_MAPPING_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        const val NEGATIVE_MAPPING_TTL_MS = 6L * 60L * 60L * 1000L
        const val NEGATIVE_CATALOG_CACHE_TTL_MS = 10L * 60L * 1000L
        const val CATALOG_SEARCH_CACHE_TTL_MS = 30L * 60L * 1000L
        const val DIRECT_SLUG_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
        const val NEGATIVE_DIRECT_SLUG_CACHE_TTL_MS = 10L * 60L * 1000L
        val DIRECT_SLUG_PATTERN = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
        val SEARCH_ACCENTS = listOf(
            Color(0xFF6366F1),
            Color(0xFF14B8A6),
            Color(0xFFF59E0B),
            Color(0xFFA855F7),
        )
    }
}

internal fun animeSamaSearchQuery(title: String): String =
    normalizeAnimeTitle(title).replace(' ', '-').trim('-')
