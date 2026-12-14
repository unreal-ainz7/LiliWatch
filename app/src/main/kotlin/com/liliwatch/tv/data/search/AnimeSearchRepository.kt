package com.liliwatch.tv.data.search

import androidx.compose.ui.graphics.Color
import com.liliwatch.tv.data.catalog.AnimeSamaCatalogSearchSource
import com.liliwatch.tv.data.catalog.AnimeSamaHttpException
import com.liliwatch.tv.data.catalog.AnimeSamaSearchEntry
import com.liliwatch.tv.data.catalog.AnimeSamaSlugMatch
import com.liliwatch.tv.data.catalog.expandAnimeSearchAlias
import com.liliwatch.tv.data.metadata.KitsuMetadata
import com.liliwatch.tv.data.metadata.MetadataProvider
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
)

private sealed interface SearchAttempt<out T> {
    data class Success<T>(val value: T) : SearchAttempt<T>
    data class Failure(val error: Exception) : SearchAttempt<Nothing>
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
                message = "Vérification de l’URL Anime-Sama…",
            ),
        )

        val directSlugMatch = try {
            catalogProvider.findBySlug(animeSamaSearchQuery(userQuery))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            null
        }

        emit(
            AnimeSearchState(
                AnimeSearchPhase.SEARCHING_KITSU,
                message = "Recherche sur Kitsu et Anime-Sama…",
            ),
        )
        val (kitsuAttempt, catalogAttempt) = coroutineScope {
            val kitsuSearch = async {
                captureSearchAttempt { loadKitsuResults(canonicalQuery) }
            }
            val catalogSearch = async {
                if (directSlugMatch != null) {
                    SearchAttempt.Success(listOf(directSlugMatch.entry))
                } else {
                    captureSearchAttempt { loadCatalogResults(userQuery) }
                }
            }
            kitsuSearch.await() to catalogSearch.await()
        }
        if (kitsuAttempt is SearchAttempt.Failure && directSlugMatch == null) {
            val message = when {
                catalogAttempt is SearchAttempt.Failure ->
                    "Kitsu et Anime-Sama n’ont pas répondu. Vérifie la connexion puis réessaie."
                else ->
                    "Kitsu n’a pas répondu. Vérifie la connexion puis réessaie."
            }
            emit(AnimeSearchState(phase = AnimeSearchPhase.ERROR, message = message))
            return@flow
        }
        val kitsuResults = (kitsuAttempt as? SearchAttempt.Success)?.value.orEmpty()
        val catalogSearchFailed = catalogAttempt is SearchAttempt.Failure
        val initialCatalogEntries = (catalogAttempt as? SearchAttempt.Success)?.value.orEmpty()

        var matches = rankKitsuMetadata(canonicalQuery, kitsuResults)
        if (matches.isEmpty() &&
            directSlugMatch == null &&
            normalizeAnimeTitle(userQuery) != normalizeAnimeTitle(canonicalQuery)
        ) {
            matches = try {
                rankKitsuMetadata(userQuery, loadKitsuResults(userQuery))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.ERROR,
                        message = "Kitsu est indisponible. Vérifie la connexion puis réessaie.",
                    ),
                )
                return@flow
            } catch (_: SerializationException) {
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.ERROR,
                        message = "Kitsu est indisponible. Vérifie la connexion puis réessaie.",
                    ),
                )
                return@flow
            }
        }
        matches = matches.take(MAX_KITSU_CANDIDATES)
        if (matches.isEmpty()) {
            if (directSlugMatch != null) {
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.COMPLETE,
                        candidates = listOf(directSlugMatch.toCandidate()),
                        message = "Anime confirmé sur Anime-Sama.",
                    ),
                )
                return@flow
            }
            emit(
                AnimeSearchState(
                    phase = AnimeSearchPhase.COMPLETE,
                    message = "Aucun titre correspondant trouvé sur Kitsu.",
                ),
            )
            return@flow
        }

        val candidateStates = LinkedHashMap<String, AnimeSearchCandidate>()
        matches.forEach { match ->
            candidateStates[match.metadata.kitsuId] = match.toCandidate(
                availability = AnimeCatalogAvailability.VERIFYING,
            )
        }
        emit(
            AnimeSearchState(
                phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                candidates = candidateStates.values.toList(),
                message = "Titres identifiés sur Kitsu; vérification du catalogue Anime-Sama…",
            ),
        )

        val directKitsuId = directSlugMatch?.let { directMatch ->
            matches.maxByOrNull { match ->
                bestTitleScore(directMatch.entry.title, match.metadata)
            }?.takeIf { match ->
                bestTitleScore(directMatch.entry.title, match.metadata) >= MIN_CATALOG_MATCH_SCORE
            }?.metadata?.kitsuId
        }
        if (directSlugMatch != null && directKitsuId == null) {
            emit(
                AnimeSearchState(
                    phase = AnimeSearchPhase.COMPLETE,
                    candidates = listOf(directSlugMatch.toCandidate()),
                    message = "Anime confirmé sur Anime-Sama.",
                ),
            )
            return@flow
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
                    candidates = candidateStates.values.distinctBy { it.catalogEntry?.slug ?: it.anime.id },
                ),
            )
            return@flow
        }

        emit(
            AnimeSearchState(
                phase = AnimeSearchPhase.VERIFYING_ANIME_SAMA,
                candidates = candidateStates.values.toList(),
                message = "Vérification des correspondances Anime-Sama…",
            ),
        )

        var catalogEntries = initialCatalogEntries
        var rankedEntries = rankCatalogEntries(catalogEntries, pendingMatches)
        if (rankedEntries.isEmpty()) {
            val fallbackTitle = preferredCatalogQuery(
                userQuery,
                canonicalQuery,
                pendingMatches.first().metadata,
            )
            val fallbackQuery = animeSamaSearchQuery(fallbackTitle)
            if (catalogSearchFailed ||
                catalogSearchKey(fallbackQuery) != catalogSearchKey(userQuery)
            ) {
                catalogEntries = try {
                    loadCatalogResults(fallbackQuery)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: IOException) {
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.ERROR,
                            candidates = candidateStates.values.toList(),
                            message = "La recherche Anime-Sama a échoué. Réessaie dans un instant.",
                        ),
                    )
                    return@flow
                } catch (_: SerializationException) {
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.ERROR,
                            candidates = candidateStates.values.toList(),
                            message = "La réponse Anime-Sama n’a pas pu être lue. Réessaie.",
                        ),
                    )
                    return@flow
                }
                rankedEntries = rankCatalogEntries(catalogEntries, pendingMatches)
            }
        }

        if (rankedEntries.isEmpty()) {
            pendingMatches.forEach { match ->
                candidateStates[match.metadata.kitsuId] = match.toCandidate(
                    availability = if (catalogEntries.isEmpty()) {
                        AnimeCatalogAvailability.NOT_FOUND
                    } else {
                        AnimeCatalogAvailability.NOT_VERIFIED
                    },
                )
            }
            emit(
                AnimeSearchState(
                    phase = AnimeSearchPhase.COMPLETE,
                    candidates = candidateStates.values.toList(),
                    message = "Aucun résultat Anime-Sama suffisamment fiable n’a été confirmé.",
                ),
            )
            return@flow
        }

        val entriesToVerify = rankedEntries.take(MAX_CATALOG_VERIFICATIONS)
        if (entriesToVerify.isEmpty()) {
            pendingMatches.forEach { match ->
                candidateStates[match.metadata.kitsuId] = match.toCandidate(
                    availability = AnimeCatalogAvailability.NOT_VERIFIED,
                )
            }
            emit(
                AnimeSearchState(
                    phase = AnimeSearchPhase.COMPLETE,
                    candidates = candidateStates.values.toList(),
                    message = "Kitsu a identifié des titres, mais aucun résultat Anime-Sama ne correspond assez sûrement.",
                ),
            )
            return@flow
        }

        for (rankedEntry in entriesToVerify) {
            val details = try {
                directSlugMatch
                    ?.takeIf { it.entry.slug == rankedEntry.entry.slug }
                    ?.details
                    ?: catalogProvider.getDetails(rankedEntry.entry)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (notFound: AnimeSamaHttpException) {
                val match = rankedEntry.kitsuMatch
                if (notFound.statusCode == 404) {
                    candidateStates[match.metadata.kitsuId] = match.toCandidate(
                        availability = AnimeCatalogAvailability.NOT_FOUND,
                    )
                    writeMapping(match.metadata, AnimeCatalogAvailability.NOT_FOUND, null)
                } else {
                    candidateStates[match.metadata.kitsuId] = match.toCandidate(
                        availability = AnimeCatalogAvailability.CHECK_FAILED,
                    )
                    emit(
                        AnimeSearchState(
                            phase = AnimeSearchPhase.ERROR,
                            candidates = candidateStates.values.toList(),
                            message = "La fiche Anime-Sama n’a pas pu être vérifiée.",
                        ),
                    )
                    return@flow
                }
                continue
            } catch (_: IOException) {
                val match = rankedEntry.kitsuMatch
                candidateStates[match.metadata.kitsuId] = match.toCandidate(
                    availability = AnimeCatalogAvailability.CHECK_FAILED,
                )
                emit(
                    AnimeSearchState(
                        phase = AnimeSearchPhase.ERROR,
                        candidates = candidateStates.values.toList(),
                        message = "La vérification Anime-Sama a échoué. Réessaie dans un instant.",
                    ),
                )
                return@flow
            }
            val match = rankedEntry.kitsuMatch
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
                availability = AnimeCatalogAvailability.NOT_VERIFIED,
            )
        }
        emit(
            AnimeSearchState(
                phase = AnimeSearchPhase.COMPLETE,
                candidates = candidateStates.values.distinctBy { it.catalogEntry?.slug ?: it.anime.id },
                message = "Vérification du catalogue terminée.",
            ),
        )
    }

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
    ): AnimeSearchCandidate {
        val metadata = this.metadata
        val id = entry?.let { "as:${it.slug}" } ?: "kitsu:${metadata.kitsuId}"
        val anime = Anime(
            id = id,
            title = metadata.title,
            alternativeTitles = metadata.alternativeTitles,
            synopsis = metadata.synopsis.orEmpty(),
            genres = metadata.genres,
            releaseYear = metadata.releaseYear ?: 0,
            accentColor = SEARCH_ACCENTS[metadata.kitsuId.hashCode().ushr(1) % SEARCH_ACCENTS.size],
            seasons = emptyList(),
            posterUrl = metadata.posterUrl ?: entry?.posterUrl,
            kitsuId = metadata.kitsuId,
            catalogPosterUrl = entry?.posterUrl,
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
            synopsis = details.synopsis.orEmpty(),
            genres = emptyList(),
            releaseYear = 0,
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

    private fun mappingKey(kitsuId: String) = "anime-sama:mapping:v1:$kitsuId"

    private companion object {
        const val MAX_KITSU_CANDIDATES = 8
        const val MAX_CATALOG_VERIFICATIONS = 3
        const val MIN_CATALOG_MATCH_SCORE = 55
        const val KITSU_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
        const val EMPTY_KITSU_CACHE_TTL_MS = 2L * 60L * 1000L
        const val AVAILABLE_MAPPING_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        const val NEGATIVE_MAPPING_TTL_MS = 6L * 60L * 60L * 1000L
        const val NEGATIVE_CATALOG_CACHE_TTL_MS = 10L * 60L * 1000L
        const val CATALOG_SEARCH_CACHE_TTL_MS = 30L * 60L * 1000L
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
