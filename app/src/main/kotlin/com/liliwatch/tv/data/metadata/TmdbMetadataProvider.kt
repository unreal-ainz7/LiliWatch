package com.liliwatch.tv.data.metadata

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class TmdbAnimeMetadata(
    val tmdbId: Long,
    val title: String,
    val originalTitle: String?,
    val synopsis: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val releaseYear: Int?,
    val rating: Double?,
    val ratingCount: Int?,
    val isConfirmedAnime: Boolean,
)

data class TmdbEpisodeMetadata(
    val number: Int,
    val title: String?,
    val synopsis: String?,
    val thumbnailUrl: String?,
    val durationMinutes: Int?,
)

interface TmdbAnimeSearchSource {
    suspend fun searchAnime(query: String, limit: Int = 20): List<TmdbAnimeMetadata>
    suspend fun trendingAnime(limit: Int = 20): List<TmdbAnimeMetadata>
}

class TmdbMetadataProvider(
    private val apiKeySource: suspend () -> String?,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build(),
) : TmdbAnimeSearchSource {
    private val json = Json { ignoreUnknownKeys = true }
    private data class TimedCache<T>(
        val value: T,
        val expiresAt: Long,
    )

    private val showIdCache = ConcurrentHashMap<String, TimedCache<Long>>()
    private val seasonEpisodeCache =
        ConcurrentHashMap<String, TimedCache<Map<Int, TmdbEpisodeMetadata>>>()

    override suspend fun searchAnime(query: String, limit: Int): List<TmdbAnimeMetadata> {
        if (query.isBlank() || apiKeySource().isNullOrBlank()) return emptyList()
        val url = "$TMDB_API_ROOT/search/tv".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("query", query.trim())
            ?.addQueryParameter("language", "fr-FR")
            ?.build()
            ?: return emptyList()
        val body = request(url.toString()) ?: return emptyList()
        return try {
            json.decodeFromString<TmdbSearchPage>(body).results
                .take(limit.coerceIn(1, 20))
                .map(TmdbTvShow::toAnimeMetadata)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SerializationException) {
            emptyList()
        }
    }

    override suspend fun trendingAnime(limit: Int): List<TmdbAnimeMetadata> {
        if (apiKeySource().isNullOrBlank()) return emptyList()
        val url = "$TMDB_API_ROOT/trending/tv/week".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("language", "fr-FR")
            ?.build()
            ?: return emptyList()
        val body = request(url.toString()) ?: return emptyList()
        return try {
            json.decodeFromString<TmdbSearchPage>(body).results
                .filter(TmdbTvShow::isConfirmedAnime)
                .take(limit.coerceIn(1, 20))
                .map(TmdbTvShow::toAnimeMetadata)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SerializationException) {
            emptyList()
        }
    }

    suspend fun episodeThumbnails(
        title: String,
        alternativeTitles: List<String>,
        seasonNumber: Int,
    ): Map<Int, String> = episodeDetails(title, alternativeTitles, seasonNumber)
        .mapNotNull { (number, metadata) ->
            metadata.thumbnailUrl?.let { number to it }
        }
        .toMap()

    suspend fun episodeDetails(
        title: String,
        alternativeTitles: List<String>,
        seasonNumber: Int,
    ): Map<Int, TmdbEpisodeMetadata> {
        if (apiKeySource().isNullOrBlank() || title.isBlank() || seasonNumber < 0) {
            return emptyMap()
        }
        val cacheKey = "${normalizeKitsuTitle(title)}:$seasonNumber"
        cached(seasonEpisodeCache, cacheKey)?.let { return it }

        val showId = findShowId(title, alternativeTitles) ?: return emptyMap()
        val body = request("$TMDB_API_ROOT/tv/$showId/season/$seasonNumber?language=fr-FR")
            ?: return emptyMap()
        var result = try {
            parseTmdbEpisodeMetadata(body)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SerializationException) {
            return emptyMap()
        }
        if (result.values.none { !it.synopsis.isNullOrBlank() }) {
            val englishBody = request(
                "$TMDB_API_ROOT/tv/$showId/season/$seasonNumber?language=en-US",
            )
            if (englishBody != null) {
                result = try {
                    parseTmdbEpisodeMetadata(englishBody)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: SerializationException) {
                    result
                }
            }
        }
        val ttl = if (result.isEmpty()) EMPTY_TMDB_CACHE_TTL_MS else TMDB_CACHE_TTL_MS
        seasonEpisodeCache[cacheKey] = TimedCache(result, System.currentTimeMillis() + ttl)
        return result
    }

    private suspend fun findShowId(title: String, alternativeTitles: List<String>): Long? {
        val cacheKey = normalizeKitsuTitle(title)
        cached(showIdCache, cacheKey)?.let { return it }
        val expectedTitles = (listOf(title) + alternativeTitles)
            .map(::normalizeKitsuTitle)
            .filter(String::isNotBlank)
            .toSet()
        if (expectedTitles.isEmpty()) return null

        for (query in (listOf(title) + alternativeTitles).distinct()) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val body = request("$TMDB_API_ROOT/search/tv?query=$encoded&language=en-US")
                ?: continue
            val page = try {
                json.decodeFromString<TmdbSearchPage>(body)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SerializationException) {
                continue
            }
            val match = matchTmdbTvShow(expectedTitles, page.results)
            if (match != null) {
                showIdCache[cacheKey] = TimedCache(
                    match.id,
                    System.currentTimeMillis() + TMDB_CACHE_TTL_MS,
                )
                return match.id
            }
        }
        return null
    }

    private fun <T> cached(
        cache: ConcurrentHashMap<String, TimedCache<T>>,
        key: String,
    ): T? {
        val entry = cache[key] ?: return null
        if (entry.expiresAt <= System.currentTimeMillis()) {
            cache.remove(key, entry)
            return null
        }
        return entry.value
    }

    private suspend fun request(url: String): String? = withContext(Dispatchers.IO) {
        val apiKey = apiKeySource()?.trim()?.takeIf(String::isNotEmpty) ?: return@withContext null
        val requestUrl = url.toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("api_key", apiKey)
            ?.build()
            ?: return@withContext null
        val request = Request.Builder()
            .url(requestUrl)
            .header("Accept", "application/json")
            .header("User-Agent", "LiliWatch/0.1")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                response.body?.string()?.takeIf(String::isNotBlank)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            null
        }
    }
}

internal fun matchTmdbTvShow(
    expectedTitles: Set<String>,
    candidates: List<TmdbTvShow>,
): TmdbTvShow? = candidates.firstOrNull { candidate ->
    listOfNotNull(candidate.name, candidate.originalName)
        .any { normalizeKitsuTitle(it) in expectedTitles }
}

internal fun TmdbTvShow.isConfirmedAnime(): Boolean =
    TMDB_ANIMATION_GENRE_ID in genreIds && hasJapaneseSignal()

internal fun TmdbTvShow.hasJapaneseSignal(): Boolean =
    originalLanguage == "ja" || originCountry.any { it.equals("JP", ignoreCase = true) }

private fun TmdbTvShow.toAnimeMetadata() = TmdbAnimeMetadata(
    tmdbId = id,
    title = name?.takeIf(String::isNotBlank) ?: originalName.orEmpty(),
    originalTitle = originalName?.takeIf(String::isNotBlank),
    synopsis = overview?.takeIf(String::isNotBlank),
    posterUrl = posterPath?.let { "$TMDB_IMAGE_BASE$it" },
    backdropUrl = backdropPath?.let { "$TMDB_IMAGE_ORIGINAL_BASE$it" },
    releaseYear = firstAirDate?.take(4)?.toIntOrNull(),
    rating = voteAverage,
    ratingCount = voteCount,
    isConfirmedAnime = isConfirmedAnime(),
)

internal fun parseTmdbEpisodeImages(json: String): Map<Int, String> {
    return parseTmdbEpisodeMetadata(json).mapNotNull { (number, episode) ->
        episode.thumbnailUrl?.let { number to it }
    }.toMap()
}

internal fun parseTmdbEpisodeMetadata(json: String): Map<Int, TmdbEpisodeMetadata> {
    val season = TMDB_JSON.decodeFromString<TmdbSeasonDetails>(json)
    return season.episodes.mapNotNull { episode ->
        val number = episode.episodeNumber ?: return@mapNotNull null
        val thumbnailUrl = episode.stillPath
            ?.takeIf { it.matches(TMDB_IMAGE_PATH) }
            ?.let { "$TMDB_IMAGE_BASE$it" }
        number to TmdbEpisodeMetadata(
            number = number,
            title = episode.name?.trim()?.takeIf(String::isNotEmpty),
            synopsis = episode.overview?.trim()?.takeIf(String::isNotEmpty),
            thumbnailUrl = thumbnailUrl,
            durationMinutes = episode.runtime?.takeIf { it > 0 },
        )
    }.toMap()
}

@Serializable
internal data class TmdbSearchPage(
    val results: List<TmdbTvShow> = emptyList(),
)

@Serializable
internal data class TmdbTvShow(
    val id: Long,
    val name: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    val popularity: Double? = null,
)

@Serializable
internal data class TmdbSeasonDetails(
    val episodes: List<TmdbEpisode> = emptyList(),
)

@Serializable
internal data class TmdbEpisode(
    @SerialName("episode_number") val episodeNumber: Int? = null,
    @SerialName("still_path") val stillPath: String? = null,
    val name: String? = null,
    val overview: String? = null,
    val runtime: Int? = null,
)

private const val TMDB_IMAGE_BASE = "https://image.tmdb.org/t/p/w500"
private val TMDB_IMAGE_PATH =
    Regex("""/[A-Za-z0-9_-]+\.(?:jpg|jpeg|png|webp)""", RegexOption.IGNORE_CASE)

private const val TMDB_API_ROOT = "https://api.themoviedb.org/3"
private const val TMDB_ANIMATION_GENRE_ID = 16
private const val TMDB_IMAGE_ORIGINAL_BASE = "https://image.tmdb.org/t/p/original"
private const val TMDB_CACHE_TTL_MS = 180L * 24L * 60L * 60L * 1000L
private const val EMPTY_TMDB_CACHE_TTL_MS = 60L * 60L * 1000L
private val TMDB_JSON = Json { ignoreUnknownKeys = true }
