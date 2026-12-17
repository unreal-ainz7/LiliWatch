package com.liliwatch.tv.data.search

import com.liliwatch.tv.data.catalog.AnimeSamaCatalogSearchSource
import com.liliwatch.tv.data.catalog.AnimeSamaDetails
import com.liliwatch.tv.data.catalog.AnimeSamaSearchEntry
import com.liliwatch.tv.data.catalog.AnimeSamaSlugMatch
import com.liliwatch.tv.data.metadata.KitsuEpisodeMetadata
import com.liliwatch.tv.data.metadata.KitsuMetadata
import com.liliwatch.tv.data.metadata.MetadataProvider
import com.liliwatch.tv.data.metadata.TmdbAnimeMetadata
import com.liliwatch.tv.data.metadata.TmdbAnimeSearchSource
import com.liliwatch.tv.data.metadata.normalizeAnimeTitle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AnimeSearchRepositoryTest {
    @Test
    fun prefersAShortExactAlternativeTitleInSearchResults() = runTest {
        val metadata = anime(
            "beast-tamer",
            "Yuusha Party wo Tsuihou Sareta Beast Tamer",
            "TV",
            listOf("Beast Tamer"),
        )
        val kitsu = FakeMetadataProvider(mapOf("beast tamer" to listOf(metadata)))
        val catalog = FakeCatalogSource(searchFailure = IOException("offline"))

        val result = repository(kitsu, catalog).search("Beast tamer").toList().last()

        assertEquals("Beast Tamer", result.candidates.single().anime.title)
        assertEquals(AnimeCatalogAvailability.CHECK_FAILED, result.candidates.single().availability)
        assertNull(result.candidates.single().anime.releaseYear)
        assertNull(result.candidates.single().anime.synopsis)
    }

    @Test
    fun usesActualAnimeSamaUrlAndOnlyOpensVerifiedAvailability() = runTest {
        val metadata = anime("aot", "Attack on Titan", "TV", listOf("Shingeki no Kyojin"))
        val kitsu = FakeMetadataProvider(mapOf("attack on titan" to listOf(metadata)))
        val catalog = FakeCatalogSource(
            entries = listOf(
                AnimeSamaSearchEntry(
                    slug = "confirmed-catalog-slug",
                    title = "Attack on Titan",
                    detailUrl = "https://anime-sama.tv/catalogue/confirmed-catalog-slug/",
                    posterUrl = null,
                ),
            ),
        )
        val states = repository(kitsu, catalog).search("A.O.T").toList()

        assertEquals(listOf("Attack on Titan"), kitsu.queries)
        assertEquals(listOf("A.O.T"), catalog.queries)
        assertEquals(AnimeSearchPhase.COMPLETE, states.last().phase)
        val verified = states.last().candidates.single()
        assertEquals(AnimeCatalogAvailability.AVAILABLE, verified.availability)
        assertEquals("as:confirmed-catalog-slug", verified.anime.id)
        assertEquals(
            "https://anime-sama.tv/catalogue/confirmed-catalog-slug/",
            verified.catalogEntry?.detailUrl,
        )
        assertTrue(states.any { state ->
            state.candidates.any { it.availability == AnimeCatalogAvailability.VERIFYING }
        })
    }

    @Test
    fun searchesBothProvidersEvenWhenKitsuHasNoMatchingTitle() = runTest {
        val kitsu = FakeMetadataProvider(
            mapOf("unknown anime" to listOf(anime("other", "A Different Series", "TV", emptyList()))),
        )
        val catalog = FakeCatalogSource()

        val result = repository(kitsu, catalog).search("Unknown Anime").toList().last()

        assertEquals(AnimeSearchPhase.COMPLETE, result.phase)
        assertEquals("Aucun titre correspondant trouvé sur Kitsu.", result.message)
        assertEquals(listOf("Unknown Anime"), catalog.queries)
    }

    @Test
    fun usesConfirmedTmdbAnimeWhenKitsuHasNoMatchingTitle() = runTest {
        val kitsu = FakeMetadataProvider(emptyMap())
        val catalog = FakeCatalogSource()
        val tmdb = FakeTmdbSearchSource(
            searchResults = listOf(
                TmdbAnimeMetadata(
                    tmdbId = 987,
                    title = "Ninja Kamui",
                    originalTitle = "Ninja Kamui",
                    synopsis = "A former ninja seeks revenge.",
                    posterUrl = "https://image.tmdb.org/t/p/w500/poster.jpg",
                    backdropUrl = null,
                    releaseYear = 2024,
                    rating = 8.1,
                    ratingCount = 500,
                    isConfirmedAnime = true,
                ),
            ),
        )

        val result = repository(kitsu, catalog, tmdbSearchSource = tmdb)
            .search("Ninja Kamui")
            .toList()
            .last()

        assertEquals(AnimeSearchPhase.COMPLETE, result.phase)
        assertEquals("tmdb:987", result.candidates.single().anime.id)
        assertEquals(AnimeCatalogAvailability.NOT_VERIFIED, result.candidates.single().availability)
        assertEquals(8.1, result.candidates.single().anime.rating!!, 0.0)
    }

    @Test
    fun emitsFastTmdbResultsWhileKitsuIsStillSearching() = runTest {
        val kitsu = FakeMetadataProvider(emptyMap(), requestDelayMs = 1_000)
        val catalog = FakeCatalogSource()
        val tmdb = FakeTmdbSearchSource(
            searchResults = listOf(
                TmdbAnimeMetadata(
                    tmdbId = 987,
                    title = "Ninja Kamui",
                    originalTitle = "Ninja Kamui",
                    synopsis = null,
                    posterUrl = null,
                    backdropUrl = null,
                    releaseYear = 2024,
                    rating = 8.1,
                    ratingCount = 500,
                    isConfirmedAnime = true,
                ),
            ),
        )

        val states = repository(kitsu, catalog, tmdbSearchSource = tmdb)
            .search("Ninja Kamui")
            .toList()
        val firstResults = states.first { it.candidates.isNotEmpty() }

        assertEquals(AnimeSearchPhase.SEARCHING_KITSU, firstResults.phase)
        assertEquals("tmdb:987", firstResults.candidates.single().anime.id)
        assertTrue(firstResults.message.orEmpty().contains("TMDB"))
    }

    @Test
    fun surfacesKitsuNetworkErrorsInsteadOfReportingNoResults() = runTest {
        val kitsu = FakeMetadataProvider(emptyMap(), failure = IOException("offline"))
        val catalog = FakeCatalogSource()

        val result = repository(kitsu, catalog).search("Blue Lock").toList().last()

        assertEquals(AnimeSearchPhase.ERROR, result.phase)
        assertTrue(result.message.orEmpty().contains("Kitsu"))
    }

    @Test
    fun keepsAnimeSamaResultsWhenKitsuIsUnavailable() = runTest {
        val kitsu = FakeMetadataProvider(emptyMap(), failure = IOException("offline"))
        val entry = AnimeSamaSearchEntry(
            slug = "beast-tamer",
            title = "Beast Tamer",
            detailUrl = "https://anime-sama.tv/catalogue/beast-tamer/",
            posterUrl = "https://cdn.example/beast-tamer.webp",
        )
        val catalog = FakeCatalogSource(entries = listOf(entry))

        val result = repository(kitsu, catalog).search("Beast Tamer").toList().last()

        assertEquals(AnimeSearchPhase.COMPLETE, result.phase)
        assertEquals(AnimeCatalogAvailability.AVAILABLE, result.candidates.single().availability)
        assertEquals("as:beast-tamer", result.candidates.single().anime.id)
        assertEquals(entry.detailUrl, result.candidates.single().catalogEntry?.detailUrl)
        assertTrue(result.message.orEmpty().contains("Kitsu"))
        assertEquals(AnimeSearchFailureKind.NETWORK, result.failure?.kind)
    }

    @Test
    fun keepsKitsuCandidatesWhenAnimeSamaSearchFails() = runTest {
        val metadata = anime("blue-lock", "Blue Lock", "TV", emptyList())
        val kitsu = FakeMetadataProvider(mapOf("blue lock" to listOf(metadata)))
        val catalog = FakeCatalogSource(searchFailure = IOException("offline"))

        val states = repository(kitsu, catalog).search("Blue Lock").toList()
        val result = states.last()

        assertTrue(states.any { state ->
            state.candidates.any { it.availability == AnimeCatalogAvailability.VERIFYING }
        })
        assertEquals(AnimeSearchPhase.COMPLETE, result.phase)
        assertEquals(AnimeCatalogAvailability.CHECK_FAILED, result.candidates.single().availability)
    }

    @Test
    fun searchesKitsuAndAnimeSamaConcurrently() = runTest {
        val metadata = anime("blue-lock", "Blue Lock", "TV", emptyList())
        val kitsu = FakeMetadataProvider(
            mapOf("blue lock" to listOf(metadata)),
            requestDelayMs = 1_000,
        )
        val catalog = FakeCatalogSource(searchDelayMs = 1_000)
        val search = async {
            repository(kitsu, catalog).search("Blue Lock").toList()
        }

        runCurrent()

        assertEquals(listOf("Blue Lock"), kitsu.queries)
        assertEquals(listOf("Blue Lock"), catalog.queries)
        search.await()
    }

    @Test
    fun doesNotRepeatAnimeSamaSearchWithAliasAfterConnectionFailure() = runTest {
        val metadata = anime("aot", "Attack on Titan", "TV", listOf("Shingeki no Kyojin"))
        val kitsu = FakeMetadataProvider(mapOf("attack on titan" to listOf(metadata)))
        val catalog = FakeCatalogSource(searchFailure = IOException("offline"))

        val result = repository(kitsu, catalog).search("A.O.T").toList().last()

        assertEquals(listOf("A.O.T"), catalog.queries)
        assertEquals(AnimeSearchPhase.COMPLETE, result.phase)
        assertEquals(AnimeCatalogAvailability.CHECK_FAILED, result.candidates.single().availability)
        assertEquals(AnimeSearchFailureKind.NETWORK, result.failure?.kind)
    }

    @Test
    fun retriesAnimeSamaUsingHyphenatedKitsuTitleWhenTextSearchMisses() = runTest {
        val metadata = anime("blue-lock", "Blue Lock", "TV", emptyList())
        val entry = AnimeSamaSearchEntry(
            slug = "blue-lock",
            title = "Blue Lock",
            detailUrl = "https://anime-sama.tv/catalogue/blue-lock/",
            posterUrl = null,
        )
        val kitsu = FakeMetadataProvider(mapOf("blue lock" to listOf(metadata)))
        val catalog = FakeCatalogSource(
            responses = mapOf(
                "blue lock" to emptyList(),
                "blue-lock" to listOf(entry),
            ),
        )

        val result = repository(kitsu, catalog).search("Blue Lock").toList().last()

        assertEquals(listOf("Blue Lock", "blue-lock"), catalog.queries)
        assertEquals(AnimeCatalogAvailability.AVAILABLE, result.candidates.single().availability)
        assertEquals("https://anime-sama.tv/catalogue/blue-lock/", result.candidates.single().catalogEntry?.detailUrl)
        assertEquals("jujutsu-kaisen", animeSamaSearchQuery("Jujutsu Kaisen"))
    }

    @Test
    fun usesCachedDirectSlugSuccessAlongsideCatalogSearchFailure() = runTest {
        val cache = MemorySearchCache()
        val metadata = anime("beast-tamer", "Beast Tamer", "TV", emptyList())
        val entry = AnimeSamaSearchEntry(
            slug = "beast-tamer",
            title = "Beast Tamer",
            detailUrl = "https://anime-sama.tv/catalogue/beast-tamer/",
            posterUrl = null,
        )
        val details = AnimeSamaDetails(
            slug = entry.slug,
            title = entry.title,
            synopsis = null,
            posterUrl = null,
            seasons = emptyList(),
            hasCatalogEpisodes = true,
        )
        val kitsu = FakeMetadataProvider(mapOf("beast tamer" to listOf(metadata)))
        val catalog = FakeCatalogSource(
            directMatches = mapOf("beast-tamer" to AnimeSamaSlugMatch(entry, details)),
            searchFailure = IOException("search endpoint returned an empty response"),
        )
        val searchRepository = repository(kitsu, catalog, cache)

        val result = searchRepository.search("Beast tamer").toList().last()
        val cachedResult = repository(kitsu, catalog, cache).search("Beast tamer").toList().last()

        assertEquals(listOf("beast-tamer"), catalog.slugQueries)
        assertEquals(listOf("Beast tamer", "Beast tamer"), catalog.queries)
        assertEquals(AnimeSearchPhase.COMPLETE, result.phase)
        assertEquals(AnimeCatalogAvailability.AVAILABLE, result.candidates.single().availability)
        assertEquals("as:beast-tamer", result.candidates.single().anime.id)
        assertNull(result.candidates.single().anime.releaseYear)
        assertNull(result.candidates.single().anime.synopsis)
        assertEquals(AnimeCatalogAvailability.AVAILABLE, cachedResult.candidates.single().availability)
    }

    @Test
    fun keepsVerifiedPartialResultsWhenOneCatalogDetailsRequestFails() = runTest {
        val quest = anime("dragon-quest", "Dragon Quest", "TV", emptyList())
        val builders = anime("dragon-quest-builders", "Dragon Quest Builders", "TV", emptyList())
        val entries = listOf(
            AnimeSamaSearchEntry(
                slug = "dragon-quest",
                title = "Dragon Quest",
                detailUrl = "https://anime-sama.tv/catalogue/dragon-quest/",
                posterUrl = null,
            ),
            AnimeSamaSearchEntry(
                slug = "dragon-quest-builders",
                title = "Dragon Quest Builders",
                detailUrl = "https://anime-sama.tv/catalogue/dragon-quest-builders/",
                posterUrl = null,
            ),
        )
        val kitsu = FakeMetadataProvider(mapOf("dragon quest" to listOf(quest, builders)))
        val catalog = FakeCatalogSource(
            entries = entries,
            detailFailures = setOf("dragon-quest-builders"),
        )

        val result = repository(kitsu, catalog).search("Dragon Quest").toList().last()

        assertEquals(AnimeSearchPhase.COMPLETE, result.phase)
        assertEquals(
            AnimeCatalogAvailability.AVAILABLE,
            result.candidates.single { it.anime.kitsuId == "dragon-quest" }.availability,
        )
        assertEquals(
            AnimeCatalogAvailability.CHECK_FAILED,
            result.candidates.single { it.anime.kitsuId == "dragon-quest-builders" }.availability,
        )
    }

    @Test
    fun fallsBackToDeepSearchWhenHyphenatedCatalogUrlIsNotConfirmed() = runTest {
        val metadata = anime("beast-tamer", "Beast Tamer", "TV", emptyList())
        val entry = AnimeSamaSearchEntry(
            slug = "beast-tamer",
            title = "Beast Tamer",
            detailUrl = "https://anime-sama.tv/catalogue/beast-tamer/",
            posterUrl = null,
        )
        val kitsu = FakeMetadataProvider(mapOf("beast tamer" to listOf(metadata)))
        val catalog = FakeCatalogSource(entries = listOf(entry))

        val result = repository(kitsu, catalog).search("Beast tamer").toList().last()

        assertEquals(listOf("beast-tamer"), catalog.slugQueries)
        assertEquals(listOf("Beast tamer"), catalog.queries)
        assertEquals(AnimeCatalogAvailability.AVAILABLE, result.candidates.single().availability)
    }

    @Test
    fun cachesKitsuResultsAndVerifiedAvailabilityAcrossRepositoryInstances() = runTest {
        val cache = MemorySearchCache()
        val metadata = anime("blue-lock", "Blue Lock", "TV", emptyList())
        val kitsu = FakeMetadataProvider(mapOf("blue lock" to listOf(metadata)))
        val catalog = FakeCatalogSource(
            entries = listOf(
                AnimeSamaSearchEntry(
                    slug = "blue-lock-catalog",
                    title = "Blue Lock",
                    detailUrl = "https://anime-sama.tv/catalogue/blue-lock-catalog/",
                    posterUrl = null,
                ),
            ),
        )
        repository(kitsu, catalog, cache).search("Blue Lock").toList()

        val cachedResult = repository(kitsu, catalog, cache).search("Blue Lock").toList().last()

        assertEquals(1, kitsu.queries.size)
        assertEquals(1, catalog.queries.size)
        assertEquals(AnimeCatalogAvailability.AVAILABLE, cachedResult.candidates.single().availability)
    }

    @Test
    fun expiresNegativeKitsuAndAnimeSamaCacheEntries() = runTest {
        val cache = MemorySearchCache()
        val emptyKitsu = FakeMetadataProvider(mapOf("unknown anime" to emptyList()))
        val emptyCatalog = FakeCatalogSource()

        repository(emptyKitsu, emptyCatalog, cache).search("Unknown Anime").toList()
        repository(emptyKitsu, emptyCatalog, cache).search("Unknown Anime").toList()
        assertEquals(1, emptyKitsu.queries.size)
        cache.now += 3 * 60 * 1000L
        repository(emptyKitsu, emptyCatalog, cache).search("Unknown Anime").toList()
        assertEquals(2, emptyKitsu.queries.size)

        val metadata = anime("blue-lock", "Blue Lock", "TV", emptyList())
        val kitsu = FakeMetadataProvider(mapOf("blue lock" to listOf(metadata)))
        val catalog = FakeCatalogSource()
        repository(kitsu, catalog, cache).search("Blue Lock").toList()
        repository(kitsu, catalog, cache).search("Blue Lock").toList()
        assertEquals(2, catalog.queries.size)
        cache.now += 11 * 60 * 1000L
        repository(kitsu, catalog, cache).search("Blue Lock").toList()
        assertEquals(4, catalog.queries.size)
    }

    @Test
    fun deduplicatesConcurrentSearchesForTheSameNormalizedQuery() = runTest {
        val metadata = anime("one-piece", "One Piece", "TV", emptyList())
        val kitsu = FakeMetadataProvider(
            mapOf("one piece" to listOf(metadata)),
            requestDelayMs = 50,
        )
        val catalog = FakeCatalogSource(
            entries = listOf(
                AnimeSamaSearchEntry(
                    slug = "one-piece-confirmed",
                    title = "One Piece",
                    detailUrl = "https://anime-sama.tv/catalogue/one-piece-confirmed/",
                    posterUrl = null,
                ),
            ),
        )
        val repository = repository(kitsu, catalog)

        val first = async { repository.search("One Piece").toList() }
        val second = async { repository.search("one-piece").toList() }
        runCurrent()
        val results = awaitAll(first, second)

        assertEquals(1, kitsu.queries.size)
        assertEquals(1, catalog.queries.size)
        assertTrue(results.all { it.last().phase == AnimeSearchPhase.COMPLETE })
    }

    @Test
    fun verifiesOnlyTheBoundedCatalogShortlist() = runTest {
        val metadata = anime("aot", "Attack on Titan", "TV", emptyList())
        val entries = (1..5).map { season ->
            AnimeSamaSearchEntry(
                slug = "attack-on-titan-season-$season",
                title = "Attack on Titan Season $season",
                detailUrl = "https://anime-sama.tv/catalogue/attack-on-titan-season-$season/",
                posterUrl = null,
            )
        }
        val kitsu = FakeMetadataProvider(mapOf("attack on titan" to listOf(metadata)))
        val catalog = FakeCatalogSource(entries = entries)

        val result = repository(kitsu, catalog).search("Attack on Titan").toList().last()

        assertEquals(AnimeSearchPhase.COMPLETE, result.phase)
        assertEquals(3, catalog.detailRequests.get())
    }

    @Test
    fun cancellationOfAnObsoleteSearchAllowsTheLatestQueryToFinish() = runTest {
        val kitsu = FakeMetadataProvider(
            responses = mapOf(
                "new anime" to listOf(anime("new", "New Anime", "TV", emptyList())),
            ),
            blockedQuery = "old anime",
        )
        val catalog = FakeCatalogSource(
            entries = listOf(
                AnimeSamaSearchEntry(
                    slug = "new-anime-confirmed",
                    title = "New Anime",
                    detailUrl = "https://anime-sama.tv/catalogue/new-anime-confirmed/",
                    posterUrl = null,
                ),
            ),
        )
        val repository = repository(kitsu, catalog)
        val obsolete = async { repository.search("Old Anime").toList() }
        runCurrent()
        obsolete.cancel()
        obsolete.join()

        val latest = repository.search("New Anime").toList().last()

        assertEquals(AnimeSearchPhase.COMPLETE, latest.phase)
        assertEquals("new", latest.candidates.single().anime.kitsuId)
        assertEquals(listOf("Old Anime", "New Anime"), catalog.queries)
    }

    @Test
    fun duplicateSearchContinuesIfItsFirstSubscriberIsCancelled() = runTest {
        val metadata = anime("new", "New Anime", "TV", emptyList())
        val kitsu = FakeMetadataProvider(
            responses = mapOf("new anime" to listOf(metadata)),
            blockedQuery = "New Anime",
        )
        val catalog = FakeCatalogSource(
            entries = listOf(
                AnimeSamaSearchEntry(
                    slug = "new-anime-confirmed",
                    title = "New Anime",
                    detailUrl = "https://anime-sama.tv/catalogue/new-anime-confirmed/",
                    posterUrl = null,
                ),
            ),
        )
        val repository = repository(kitsu, catalog)
        val owner = async { repository.search("New Anime").toList() }
        runCurrent()
        val follower = async { repository.search("New Anime").toList() }
        runCurrent()
        kitsu.blockedQuery = null
        owner.cancel()
        owner.join()

        val latest = follower.await().last()

        assertEquals(AnimeSearchPhase.COMPLETE, latest.phase)
        assertEquals(2, kitsu.queries.size)
        assertEquals(1, catalog.queries.size)
    }

    private fun repository(
        kitsu: FakeMetadataProvider,
        catalog: FakeCatalogSource,
        cache: MemorySearchCache = MemorySearchCache(),
        tmdbSearchSource: TmdbAnimeSearchSource? = null,
    ) = AnimeSearchRepository(
        metadataProvider = kitsu,
        catalogProvider = catalog,
        cache = cache,
        nowMillis = { cache.now },
        tmdbSearchSource = tmdbSearchSource,
    )

    private fun anime(
        id: String,
        title: String,
        subtype: String,
        alternatives: List<String>,
    ) = KitsuMetadata(
        kitsuId = id,
        title = title,
        alternativeTitles = alternatives,
        synopsis = null,
        genres = emptyList(),
        subtype = subtype,
    )

    private class FakeMetadataProvider(
        private val responses: Map<String, List<KitsuMetadata>>,
        private val failure: Exception? = null,
        private val requestDelayMs: Long = 0,
        var blockedQuery: String? = null,
    ) : MetadataProvider {
        val queries = mutableListOf<String>()

        override val sourceName: String = "test-kitsu"

        override suspend fun search(title: String): KitsuMetadata? =
            searchAll(title).firstOrNull()

        override suspend fun searchAll(title: String): List<KitsuMetadata> {
            synchronized(queries) { queries += title }
            if (title.equals(blockedQuery, ignoreCase = true)) awaitCancellation()
            if (requestDelayMs > 0) delay(requestDelayMs)
            failure?.let { throw it }
            return responses[normalizeAnimeTitle(title)].orEmpty()
        }

        override suspend fun episodes(kitsuId: String): List<KitsuEpisodeMetadata> = emptyList()
    }

    private class FakeTmdbSearchSource(
        private val searchResults: List<TmdbAnimeMetadata> = emptyList(),
    ) : TmdbAnimeSearchSource {
        override suspend fun searchAnime(query: String, limit: Int): List<TmdbAnimeMetadata> =
            searchResults.take(limit)

        override suspend fun trendingAnime(limit: Int): List<TmdbAnimeMetadata> =
            searchResults.take(limit)
    }

    private class FakeCatalogSource(
        private val entries: List<AnimeSamaSearchEntry> = emptyList(),
        private val details: Map<String, AnimeSamaDetails> = emptyMap(),
        private val searchFailure: IOException? = null,
        private val responses: Map<String, List<AnimeSamaSearchEntry>> = emptyMap(),
        private val searchDelayMs: Long = 0,
        private val directMatches: Map<String, AnimeSamaSlugMatch> = emptyMap(),
        private val detailFailures: Set<String> = emptySet(),
    ) : AnimeSamaCatalogSearchSource {
        val queries = mutableListOf<String>()
        val slugQueries = mutableListOf<String>()
        val detailRequests = AtomicInteger()

        override suspend fun findBySlug(slug: String): AnimeSamaSlugMatch? {
            slugQueries += slug
            return directMatches[slug]
        }

        override suspend fun search(query: String): List<AnimeSamaSearchEntry> {
            queries += query
            if (searchDelayMs > 0) delay(searchDelayMs)
            searchFailure?.let { throw it }
            val key = query.trim().lowercase().replace(Regex("\\s+"), " ")
            return responses[key] ?: entries
        }

        override suspend fun getDetails(entry: AnimeSamaSearchEntry): AnimeSamaDetails? {
            detailRequests.incrementAndGet()
            if (entry.slug in detailFailures) throw IOException("details unavailable")
            return details[entry.slug] ?: AnimeSamaDetails(
                slug = entry.slug,
                title = entry.title,
                synopsis = null,
                posterUrl = entry.posterUrl,
                seasons = emptyList(),
                hasCatalogEpisodes = true,
            )
        }
    }

    private class MemorySearchCache : AnimeSearchCache {
        private val values = mutableMapOf<String, Pair<String, Long>>()
        var now: Long = 1_000L

        override suspend fun get(key: String, now: Long): String? =
            values[key]?.takeIf { it.second > now }?.first

        override suspend fun put(key: String, payload: String, expiresAt: Long) {
            values[key] = payload to expiresAt
        }

        override suspend fun remove(key: String) {
            values.remove(key)
        }
    }

}
