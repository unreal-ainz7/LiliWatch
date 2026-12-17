package com.liliwatch.tv.data.catalog

import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class AnimeSamaReader(
    val id: String,
    val readerNumber: Int,
    val label: String,
    val sourceName: String?,
    val referenceId: String,
    val language: String?,
)

sealed interface AnimeSamaPlaybackTarget {
    val url: String

    data class Media(override val url: String) : AnimeSamaPlaybackTarget
    data class ReaderPage(override val url: String) : AnimeSamaPlaybackTarget
}

sealed class AnimeSamaPlaybackException(message: String) : IOException(message) {
    class InvalidInput : AnimeSamaPlaybackException("Invalid Anime-Sama playback input.")
    class ParseFailure : AnimeSamaPlaybackException("Anime-Sama playback data could not be parsed.")
    class UnsupportedSource : AnimeSamaPlaybackException("The selected reader has no usable source.")
}

class AnimeSamaPlaybackProvider internal constructor(
    private val domainConfig: AnimeSamaDomainConfig,
    private val loadPage: suspend (String) -> String?,
) {
    constructor(httpClient: AnimeSamaHttpClient = AnimeSamaHttpClient()) : this(
        domainConfig = httpClient.domainConfig,
        loadPage = httpClient::get,
    )

    suspend fun listReaders(seasonUrl: String, episodeNumber: Int): List<AnimeSamaReader> {
        if (episodeNumber < 1) throw AnimeSamaPlaybackException.InvalidInput()
        val normalizedSeasonUrl = validateSeasonUrl(seasonUrl)
        val html = loadPage(normalizedSeasonUrl)
            ?.takeIf(String::isNotBlank)
            ?: throw AnimeSamaPlaybackException.ParseFailure()
        return readersFromHtml(html, normalizedSeasonUrl, episodeNumber)
    }

    private fun readersFromHtml(
        html: String,
        seasonUrl: String,
        episodeNumber: Int,
    ): List<AnimeSamaReader> {
        val metadata = extractJavaScriptObject(html, "epsMeta")
        val readerArrays = READER_ARRAY.findAll(html)
            .mapNotNull { match ->
                val readerNumber = match.groupValues[1].toIntOrNull()
                    ?.takeIf { it in 1..MAX_READERS }
                    ?: return@mapNotNull null
                readerNumber to match.groupValues[2]
            }
            .toList()
        if (readerArrays.isEmpty()) throw AnimeSamaPlaybackException.ParseFailure()

        val hostNames = parseHostNames(metadata.orEmpty())
        val episodeIndex = episodeNumber - 1
        return readerArrays.mapNotNull { (readerNumber, rawEpisodes) ->
            val referenceId = referenceAt(rawEpisodes, episodeIndex) ?: return@mapNotNull null
            val sourceName = metadata
                ?.let { hostsForReference(it, referenceId) }
                ?.firstNotNullOfOrNull(hostNames::get)
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.take(MAX_SOURCE_NAME_LENGTH)
            AnimeSamaReader(
                id = "reader-$readerNumber-$referenceId",
                readerNumber = readerNumber,
                label = sourceName?.let { "Lecteur $readerNumber — $it" }
                    ?: "Lecteur $readerNumber",
                sourceName = sourceName,
                referenceId = referenceId,
                language = languageFromSeasonUrl(seasonUrl),
            )
        }.distinctBy(AnimeSamaReader::referenceId)
    }

    suspend fun resolvePlayback(
        seasonUrl: String,
        episodeNumber: Int,
        reader: AnimeSamaReader,
    ): AnimeSamaPlaybackTarget {
        if (episodeNumber < 1 ||
            reader.readerNumber !in 1..MAX_READERS ||
            !REFERENCE_ID.matches(reader.referenceId) ||
            reader.id != "reader-${reader.readerNumber}-${reader.referenceId}"
        ) {
            throw AnimeSamaPlaybackException.InvalidInput()
        }
        val normalizedSeasonUrl = validateSeasonUrl(seasonUrl)
        val seasonHtml = loadPage(normalizedSeasonUrl)
            ?.takeIf(String::isNotBlank)
            ?: throw AnimeSamaPlaybackException.ParseFailure()
        val selectedReader = readersFromHtml(seasonHtml, normalizedSeasonUrl, episodeNumber)
            .firstOrNull { it.id == reader.id && it.referenceId == reader.referenceId }
            ?: throw AnimeSamaPlaybackException.InvalidInput()
        val token = extractJavaScriptString(seasonHtml, "epsJeton")
            ?.takeIf { it.isNotBlank() && it.length <= MAX_TOKEN_LENGTH }
            ?: throw AnimeSamaPlaybackException.ParseFailure()

        val apiUrl = domainConfig.baseUrl.toHttpUrlOrNull()
            ?.newBuilder()
            ?.addPathSegments("api/lien.php")
            ?.addQueryParameter("j", token)
            ?.addQueryParameter("l", selectedReader.referenceId)
            ?.build()
            ?.toString()
            ?: throw AnimeSamaPlaybackException.InvalidInput()
        val response = loadPage(apiUrl)
            ?.takeIf(String::isNotBlank)
            ?: throw AnimeSamaPlaybackException.ParseFailure()
        val resolvedUrl = try {
            Json.parseToJsonElement(response)
                .jsonObject["u"]
                ?.jsonPrimitive
                ?.contentOrNull
        } catch (_: IllegalArgumentException) {
            null
        } ?: throw AnimeSamaPlaybackException.ParseFailure()

        val readerUrl = validateRemoteUrl(resolvedUrl)
        if (isMediaUrl(readerUrl)) return AnimeSamaPlaybackTarget.Media(readerUrl)

        val embedHtml = loadPage(readerUrl)
            ?.takeIf(String::isNotBlank)
            ?: throw AnimeSamaPlaybackException.ParseFailure()
        val extractedMediaUrl = MEDIA_SOURCE_PATTERNS.asSequence()
            .flatMap { pattern ->
                pattern.findAll(embedHtml).mapNotNull { it.groupValues.getOrNull(1) }
            }
            .map { it.replace("&amp;", "&").replace("\\/", "/").trim() }
            .mapNotNull { resolveUrl(readerUrl, it) }
            .firstOrNull(::isMediaUrl)
            ?: return AnimeSamaPlaybackTarget.ReaderPage(readerUrl)
        return AnimeSamaPlaybackTarget.Media(validateRemoteUrl(extractedMediaUrl))
    }

    private fun validateSeasonUrl(url: String): String {
        val uri = try {
            URI(url.trim())
        } catch (_: IllegalArgumentException) {
            throw AnimeSamaPlaybackException.InvalidInput()
        } catch (_: URISyntaxException) {
            throw AnimeSamaPlaybackException.InvalidInput()
        }
        if (uri.scheme != "https" ||
            uri.userInfo != null ||
            uri.port !in setOf(-1, 443) ||
            uri.query != null ||
            uri.fragment != null ||
            !isAllowedAnimeSamaHost(uri.host, domainConfig.baseUrl)
        ) {
            throw AnimeSamaPlaybackException.InvalidInput()
        }
        return normalizeAnimeSamaSeasonLanguageUrl(url, domainConfig.baseUrl)
            ?: throw AnimeSamaPlaybackException.InvalidInput()
    }

    private fun validateRemoteUrl(rawUrl: String): String {
        if (rawUrl.length > MAX_URL_LENGTH) throw AnimeSamaPlaybackException.InvalidInput()
        val uri = try {
            URI(rawUrl.trim())
        } catch (_: IllegalArgumentException) {
            throw AnimeSamaPlaybackException.InvalidInput()
        } catch (_: URISyntaxException) {
            throw AnimeSamaPlaybackException.InvalidInput()
        }
        val host = uri.host?.lowercase(Locale.ROOT)
        val portIsValid = when (uri.scheme) {
            "https" -> uri.port in setOf(-1, 443)
            "http" -> uri.port in setOf(-1, 80)
            else -> false
        }
        if (uri.scheme !in setOf("https", "http") ||
            uri.userInfo != null ||
            !portIsValid ||
            host.isNullOrBlank() ||
            host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.contains(':') ||
            IPV4_ADDRESS.matches(host)
        ) {
            throw AnimeSamaPlaybackException.InvalidInput()
        }
        return uri.toASCIIString()
    }

    private fun extractJavaScriptObject(html: String, variable: String): String? =
        Regex("""(?:var|let|const)\s+$variable\s*=\s*(\{.*?\});""", RegexOption.DOT_MATCHES_ALL)
            .find(html)
            ?.groupValues
            ?.getOrNull(1)

    private fun extractJavaScriptString(html: String, variable: String): String? =
        Regex("""(?:var|let|const)\s+$variable\s*=\s*["']([^"']+)["']""")
            .find(html)
            ?.groupValues
            ?.getOrNull(1)

    private fun parseHostNames(metadata: String): Map<String, String> =
        HOST_NAME_ENTRY.findAll(metadata)
            .associate { it.groupValues[1] to it.groupValues[2] }

    private fun hostsForReference(metadata: String, referenceId: String): List<String> {
        val escapedId = Regex.escape(referenceId)
        val hosts = Regex(""""$escapedId"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
            .find(metadata)
            ?.groupValues
            ?.getOrNull(1)
            .orEmpty()
        return HOST_NAME_VALUE.findAll(hosts)
            .map { it.groupValues[1] }
            .toList()
    }

    private fun referenceAt(rawEpisodes: String, episodeIndex: Int): String? {
        val slot = rawEpisodes.split(',').getOrNull(episodeIndex)?.trim() ?: return null
        val reference = EPISODE_REFERENCE.matchEntire(slot)?.groupValues?.getOrNull(1)
            ?: return null
        return reference.takeIf(REFERENCE_ID::matches)
    }

    private fun languageFromSeasonUrl(url: String): String? =
        LANGUAGE_IN_URL.find(url)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)

    private fun isMediaUrl(url: String): Boolean {
        val path = runCatching { URI(url).path.lowercase(Locale.ROOT) }.getOrNull()
            ?: return false
        return MEDIA_EXTENSIONS.any(path::endsWith)
    }

    private fun resolveUrl(baseUrl: String, relativeUrl: String): String? =
        try {
            URI(baseUrl).resolve(relativeUrl).toString()
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: URISyntaxException) {
            null
        }

    private companion object {
        const val MAX_READERS = 8
        const val MAX_SOURCE_NAME_LENGTH = 64
        const val MAX_TOKEN_LENGTH = 2_048
        const val MAX_URL_LENGTH = 8_192

        val REFERENCE_ID = Regex("""\d{1,32}""")
        val IPV4_ADDRESS = Regex("""\d{1,3}(?:\.\d{1,3}){3}""")
        val READER_ARRAY = Regex(
            """(?:var|let|const)\s+eps(\d+)\s*=\s*\[(.*?)\];""",
            RegexOption.DOT_MATCHES_ALL,
        )
        val EPISODE_REFERENCE = Regex("""["']lien:(\d+)["']""")
        val HOST_NAME_ENTRY = Regex(""""([^"]+)"\s*:\s*\["([^"]+)"""")
        val HOST_NAME_VALUE = Regex(""""([^"]+)"""")
        val LANGUAGE_IN_URL = Regex(
            """/(vostfr|vf1|vf2|vf|va|vj|var|vkr|vcn|vqc)(?:/|$)""",
            RegexOption.IGNORE_CASE,
        )
        val MEDIA_EXTENSIONS = setOf(".mp4", ".m3u8")
        val MEDIA_SOURCE_PATTERNS = listOf(
            Regex(
                """sources\s*:\s*\[\s*\{\s*file\s*:\s*['"]([^'"]+)['"]""",
                RegexOption.IGNORE_CASE,
            ),
            Regex(
                """file\s*:\s*['"]([^'"]+\.(?:m3u8|mp4)(?:\?[^'"]*)?)['"]""",
                RegexOption.IGNORE_CASE,
            ),
            Regex(
                """(?:src|file)\s*[:=]\s*['"]([^'"]+\.(?:m3u8|mp4)(?:\?[^'"]*)?)['"]""",
                RegexOption.IGNORE_CASE,
            ),
        )
    }
}
