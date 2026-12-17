package com.liliwatch.tv.data.catalog

import androidx.compose.ui.graphics.Color
import com.liliwatch.tv.data.metadata.KitsuDiscoverySection
import com.liliwatch.tv.data.metadata.KitsuMetadata
import com.liliwatch.tv.data.metadata.KitsuMetadataProvider
import com.liliwatch.tv.data.metadata.TmdbAnimeMetadata
import com.liliwatch.tv.data.metadata.TmdbAnimeSearchSource
import com.liliwatch.tv.domain.model.Anime
import com.liliwatch.tv.domain.model.CatalogRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.util.Calendar

data class AnimeDiscoveryLoadResult(
    val rows: List<CatalogRow>,
    val unavailableSections: Set<String>,
)

class AnimeDiscoveryRepository(
    private val kitsu: KitsuMetadataProvider,
    private val tmdb: TmdbAnimeSearchSource,
) {
    private val kitsuRequestLimit = Semaphore(4)

    private data class SectionRequest(
        val id: String,
        val title: String,
        val load: suspend () -> List<KitsuMetadata>,
    )

    suspend fun load(): AnimeDiscoveryLoadResult = coroutineScope {
        val (season, seasonYear) = currentSeason(Calendar.getInstance())
        val tmdbLoad = async { safelyLoad { tmdb.trendingAnime() } }
        val requests = listOf(
            SectionRequest("trending", "Tendances", { kitsu.discover(KitsuDiscoverySection.TRENDING) }),
            SectionRequest("popular", "Les plus populaires", { kitsu.discover(KitsuDiscoverySection.POPULAR) }),
            SectionRequest("top-rated", "Les mieux notés", { kitsu.discover(KitsuDiscoverySection.TOP_RATED) }),
            SectionRequest(
                "current-season",
                "Cette saison · ${season.replaceFirstChar { it.uppercaseChar() }} $seasonYear",
                { kitsu.discover(KitsuDiscoverySection.CURRENT_SEASON, season, seasonYear) },
            ),
            SectionRequest(
                "recently-updated",
                "Récemment mis à jour",
                { kitsu.discover(KitsuDiscoverySection.RECENTLY_UPDATED) },
            ),
            SectionRequest("upcoming", "À venir", { kitsu.discover(KitsuDiscoverySection.UPCOMING) }),
        ) + GENRES.map { (slug, label) ->
            SectionRequest(
                "genre-$slug",
                label,
                { kitsu.discover(KitsuDiscoverySection.GENRE, genreSlug = slug) },
            )
        }

        val results = requests.map { request ->
            async {
                Triple(
                    request.id,
                    request.title,
                    kitsuRequestLimit.withPermit { safelyLoad(request.load) },
                )
            }
        }.map { it.await() }
        val rows = mutableListOf<CatalogRow>()
        val unavailable = mutableSetOf<String>()
        results.forEach { (id, title, result) ->
            when (result) {
                is Result.Success -> {
                    val items = result.value.map { it.toAnime() }
                    if (items.isNotEmpty()) rows += CatalogRow(id, title, items)
                }
                is Result.Failure -> unavailable += id
            }
        }

        when (val tmdbResult = tmdbLoad.await()) {
            is Result.Success -> {
                val items = tmdbResult.value.map { it.toAnime() }
                if (items.isNotEmpty()) rows.add(1, CatalogRow("tmdb-trending", "Tendances TMDB", items))
            }
            is Result.Failure -> unavailable += "tmdb-trending"
        }
        AnimeDiscoveryLoadResult(rows, unavailable)
    }

    private suspend fun <T> safelyLoad(load: suspend () -> T): Result<T> =
        try {
            Result.Success(load())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            Result.Failure(error)
        } catch (error: SerializationException) {
            Result.Failure(error)
        }

    private fun currentSeason(date: Calendar): Pair<String, Int> =
        when (date.get(Calendar.MONTH) + 1) {
            in 1..3 -> "winter"
            in 4..6 -> "spring"
            in 7..9 -> "summer"
            else -> "fall"
        } to date.get(Calendar.YEAR)

    private fun KitsuMetadata.toAnime(): Anime =
        Anime(
            id = "kitsu:$kitsuId",
            title = title,
            alternativeTitles = alternativeTitles,
            synopsis = synopsis,
            genres = genres,
            releaseYear = releaseYear,
            accentColor = discoveryAccent(kitsuId.hashCode()),
            seasons = emptyList(),
            posterUrl = posterUrl,
            kitsuId = kitsuId,
            japaneseTitle = japaneseTitle,
            format = subtype,
            status = status,
            rating = averageRating,
            ratingCount = userCount,
            popularityRank = popularityRank,
        )

    private fun TmdbAnimeMetadata.toAnime(): Anime =
        Anime(
            id = "tmdb:$tmdbId",
            title = title,
            alternativeTitles = listOfNotNull(originalTitle),
            synopsis = synopsis,
            genres = listOf("Animation"),
            releaseYear = releaseYear,
            accentColor = discoveryAccent(tmdbId.hashCode()),
            seasons = emptyList(),
            posterUrl = posterUrl,
            rating = rating,
            ratingCount = ratingCount,
            tmdbId = tmdbId,
            backdropUrl = backdropUrl,
        )

    private fun discoveryAccent(seed: Int): Color =
        DISCOVERY_ACCENTS[seed.ushr(1) % DISCOVERY_ACCENTS.size]

    private sealed interface Result<out T> {
        data class Success<T>(val value: T) : Result<T>
        data class Failure(val error: Exception) : Result<Nothing>
    }

    companion object {
        private val GENRES = listOf(
            "action" to "Action",
            "adventure" to "Aventure",
            "comedy" to "Comédie",
            "drama" to "Drame",
            "fantasy" to "Fantastique",
            "romance" to "Romance",
            "sci-fi" to "Science-fiction",
        )
        private val DISCOVERY_ACCENTS = listOf(
            Color(0xFF49C7B5),
            Color(0xFF4A90E2),
            Color(0xFFFFB45C),
            Color(0xFFB88CFF),
        )
    }
}
