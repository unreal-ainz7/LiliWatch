package com.liliwatch.tv.data.catalog

import com.liliwatch.tv.domain.model.Anime
import com.liliwatch.tv.domain.model.catalogVersionOption
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.net.URI
import android.util.Log
import java.io.IOException
import java.util.Locale

/**
 * Catalog connector contract reserved for V1 after written authorization.
 */
interface AuthorizedCatalogProvider {
    val providerName: String
    fun listEntries(): List<Anime>
}

@Serializable
data class AnimeSamaSearchEntry(
    val slug: String,
    val title: String,
    val detailUrl: String,
    val posterUrl: String?,
)

@Serializable
data class AnimeSamaSeason(
    val name: String,
    val url: String,
    val language: String = "Inconnue",
    val contentType: String = "Série",
    val seasonNumber: Int? = null,
)

@Serializable
data class AnimeSamaDetails(
    val slug: String,
    val title: String,
    val synopsis: String?,
    val posterUrl: String?,
    val seasons: List<AnimeSamaSeason>,
    val availableLanguages: List<String> = emptyList(),
    val languageSeasonUrls: Map<String, String> = emptyMap(),
    val isFilm: Boolean = false,
    val hasCatalogEpisodes: Boolean = false,
)

@Serializable
data class AnimeSamaSlugMatch(
    val entry: AnimeSamaSearchEntry,
    val details: AnimeSamaDetails,
)

@Serializable
data class AnimeSamaEpisode(
    val number: Int,
    val reference: String?,
)

interface AnimeSamaCatalogSearchSource {
    suspend fun search(query: String): List<AnimeSamaSearchEntry>
    suspend fun getDetails(entry: AnimeSamaSearchEntry): AnimeSamaDetails?
    suspend fun findBySlug(slug: String): AnimeSamaSlugMatch? = null
}

class AnimeSamaHtmlConnector(
    private val httpClient: AnimeSamaHttpClient = AnimeSamaHttpClient(),
    private val domainConfig: AnimeSamaDomainConfig = httpClient.domainConfig,
) : AnimeSamaCatalogSearchSource {
    override suspend fun search(query: String): List<AnimeSamaSearchEntry> {
        if (query.trim().length < 2) return emptyList()
        val baseUrl = domainConfig.baseUrl
        val html = httpClient.postForm(
            "$baseUrl/template-php/defaut/fetch.php",
            mapOf("query" to query.trim()),
        ) ?: throw IOException("Anime-Sama returned no search response.")
        if (html.isNullOrBlank()) {
            Log.w("AnimeSama", "Empty search response")
            throw IOException("Anime-Sama returned an empty search response.")
        }
        val entries = parseAnimeSamaSearchResults(html, baseUrl)
        Log.d("AnimeSama", "Search '${query.trim()}': ${entries.size} result(s)")
        return entries
    }

    override suspend fun findBySlug(slug: String): AnimeSamaSlugMatch? {
        val normalizedSlug = slug.trim('/').lowercase(Locale.ROOT)
        if (!Regex("[a-z0-9]+(?:-[a-z0-9]+)*").matches(normalizedSlug)) return null

        val detailUrl = "${domainConfig.baseUrl}/catalogue/$normalizedSlug/"
        val detailHtml = try {
            httpClient.get(detailUrl)?.takeIf(String::isNotBlank)
        } catch (notFound: AnimeSamaHttpException) {
            if (notFound.statusCode == 404) return null
            throw notFound
        } ?: return null
        val document = Jsoup.parse(detailHtml, detailUrl)
        val title = document.selectFirst("meta[property=og:title]")
            ?.attr("content")
            ?.cleanAnimeSamaTitle()
            ?: document.title().cleanAnimeSamaTitle()
        if (title.isBlank() || title.equals("Anime-Sama", ignoreCase = true)) return null

        val entry = AnimeSamaSearchEntry(
            slug = normalizedSlug,
            title = title,
            detailUrl = detailUrl,
            posterUrl = document.selectFirst("meta[property=og:image]")
                ?.attr("content")
                ?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
        )
        val details = getDetailsFromPage(entry, detailUrl, detailHtml) ?: return null
        return details.takeIf { it.hasCatalogEpisodes }?.let { AnimeSamaSlugMatch(entry, it) }
    }

    suspend fun getHomepageEntries(): List<AnimeSamaSearchEntry> =
        search("")

    suspend fun getEpisodes(seasonUrl: String): List<AnimeSamaEpisode> {
        val html = httpClient.get(seasonUrl)
            ?.takeIf { it.isNotBlank() }
            ?: throw IOException("Anime-Sama returned an empty season page.")
        return parseAnimeSamaEpisodeReferencesFromHtml(html)
    }

    suspend fun getSeasonsForLanguage(
        languageUrl: String,
        sourceSeasons: List<AnimeSamaSeason> = emptyList(),
    ): List<AnimeSamaSeason> {
        require(isAnimeSamaCatalogUrl(languageUrl, domainConfig.baseUrl)) {
            "Language page must be an Anime-Sama catalogue URL."
        }
        val normalizedLanguageUrl = normalizeAnimeSamaSeasonLanguageUrl(
            languageUrl,
            domainConfig.baseUrl,
        )
            ?: throw IllegalArgumentException("Language page must point to a catalogue season.")
        val html = httpClient.get(normalizedLanguageUrl) ?: return emptyList()
        if (html.isBlank()) throw IOException("Anime-Sama returned an empty language page.")
        val document = Jsoup.parse(html, languageUrl)
        if (sourceSeasons.isEmpty()) return parseAnimeSamaSeasonOptions(document)

        val languageSeasons = mapAnimeSamaSeasonsForLanguage(
            sourceSeasons,
            normalizedLanguageUrl,
            domainConfig.baseUrl,
        )
        return confirmAnimeSamaSeasonsWithEpisodes(
            seasons = languageSeasons,
            loadedSeasonUrl = normalizedLanguageUrl,
            loadedSeasonHtml = html,
        ) { seasonUrl ->
            httpClient.get(seasonUrl)
        }.let(::orderAnimeSamaSeasons)
    }

    override suspend fun getDetails(entry: AnimeSamaSearchEntry): AnimeSamaDetails? {
        val detailUrl = normalizeAnimeSamaDetailUrl(
            entry.detailUrl,
            entry.slug,
            domainConfig.baseUrl,
        ) ?: return null
        val detailHtml = httpClient.get(detailUrl)
            ?.takeIf { it.isNotBlank() }
            ?: throw IOException("Anime-Sama returned an empty anime page.")
        return getDetailsFromPage(entry, detailUrl, detailHtml)
    }

    private suspend fun getDetailsFromPage(
        entry: AnimeSamaSearchEntry,
        detailUrl: String,
        detailHtml: String,
    ): AnimeSamaDetails? {
        val document = runCatching {
            Jsoup.parse(detailHtml, detailUrl)
        }.getOrNull() ?: return null

        val title = document.selectFirst("meta[property=og:title]")
            ?.attr("content")
            ?.cleanAnimeSamaTitle()
            ?.takeIf { it.isNotEmpty() }
            ?: entry.title
        val synopsis = document.selectFirst("meta[name=description]")
            ?.attr("content")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val posterUrl = document.selectFirst("meta[property=og:image]")
            ?.attr("content")
            ?.takeIf { it.startsWith("https://") }


        val declaredSeasons = orderAnimeSamaSeasons(
            parseAnimeSamaCatalogSeasons(document, entry.slug, detailUrl, domainConfig.baseUrl),
        )
        var resolvedSeasons = declaredSeasons
        var firstSeason = resolvedSeasons.firstOrNull()
        var seasonHtml = firstSeason?.let { loadSeasonHtml(it.url) }

        if (seasonHtml == null ||
            parseAnimeSamaEpisodeReferencesFromHtml(seasonHtml).isEmpty()
        ) {
            val confirmedSeasonRoutes = buildList {
                for (language in listOf("vostfr", "vf", "va", "vkr")) {
                    val knownRoute =
                        "${domainConfig.baseUrl}/catalogue/${entry.slug}/saison1/$language/"
                    val knownRouteHtml = loadSeasonHtml(knownRoute) ?: continue
                    if (parseAnimeSamaEpisodeReferencesFromHtml(knownRouteHtml).isNotEmpty()) {
                        val knownSeason = AnimeSamaSeason(
                            name = "Saison 1",
                            url = knownRoute,
                            language = language.uppercase(),
                            contentType = "Série",
                            seasonNumber = 1,
                        )
                        add(knownSeason)
                        if (seasonHtml == null ||
                            parseAnimeSamaEpisodeReferencesFromHtml(seasonHtml).isEmpty()
                        ) {
                            seasonHtml = knownRouteHtml
                            firstSeason = knownSeason
                        }
                    }
                }
            }
            if (confirmedSeasonRoutes.isNotEmpty()) {
                resolvedSeasons = orderAnimeSamaSeasons(
                    (confirmedSeasonRoutes + resolvedSeasons).distinctBy { it.url },
                )
            }
        }
        val seasonDocument = seasonHtml?.let { html ->
            Jsoup.parse(html, firstSeason?.url ?: detailUrl)
        }
        val declaredLanguageUrls = LinkedHashMap<String, String>()
        resolvedSeasons.forEach { season ->
            catalogVersionOption(season.language)?.let { language ->
                if (language !in declaredLanguageUrls) {
                    declaredLanguageUrls[language] = season.url
                }
            }
        }
        val languageSeasonUrls = declaredLanguageUrls.apply {
            putAll(seasonDocument?.let { parseAnimeSamaLanguageUrls(it, domainConfig.baseUrl) }.orEmpty())
        }
        val selectedLanguage = firstSeason?.url?.let { url ->
            Regex("/(vostfr|vf1|vf2|vf|va|vj|var|vkr|vcn|vqc)(?:/|$)")
                .find(url)
                ?.groupValues
                ?.getOrNull(1)
                ?.uppercase()
        }
        val availableLanguages = languageSeasonUrls.keys.toList()
        val pageSeasons = seasonDocument
            ?.let { parseAnimeSamaSeasonOptions(it, domainConfig.baseUrl) }
            .orEmpty()
        val seasons = orderAnimeSamaSeasons(
            (resolvedSeasons + pageSeasons).filter { season ->
                selectedLanguage == null ||
                    catalogVersionOption(season.language) == catalogVersionOption(selectedLanguage)
            },
        )
        val hasCatalogEpisodes = hasEpisodeReferencesInAnySeason(resolvedSeasons, seasonHtml) {
            url -> loadSeasonHtml(url)
        }

        val isFilm = seasons.any { it.contentType == "Film" } &&
            seasons.none { it.contentType == "Série" }

        return AnimeSamaDetails(
            slug = entry.slug,
            title = title,
            synopsis = synopsis,
            posterUrl = posterUrl,
            seasons = seasons,
            availableLanguages = availableLanguages,
            languageSeasonUrls = languageSeasonUrls,
            isFilm = isFilm,
            hasCatalogEpisodes = hasCatalogEpisodes,
        )
    }

    private suspend fun loadSeasonHtml(url: String): String? {
        return try {
            httpClient.get(url)
                ?.takeIf { it.isNotBlank() }
                ?: throw IOException("Anime-Sama returned an empty season page.")
        } catch (notFound: AnimeSamaHttpException) {
            if (notFound.statusCode == 404) null else throw notFound
        }
    }
}

private fun String.cleanAnimeSamaTitle(): String =
    replace(Regex("""\s*(?:\||-)\s*Anime-Sama.*$""", RegexOption.IGNORE_CASE), "")
        .trim()

internal fun normalizeAnimeSamaDetailUrl(
    url: String,
    slug: String,
    baseUrl: String = animeSamaBaseUrlFromUrl(url)
        ?: AnimeSamaDomainConfig.DEFAULT_BASE_URL,
): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val expectedPath = "/catalogue/${slug.trim('/')}"
    if (uri.scheme != "https" ||
        !isAllowedAnimeSamaHost(uri.host, baseUrl) ||
        !uri.path.trimEnd('/').equals(expectedPath, ignoreCase = true)
    ) {
        return null
    }
    val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return null
    return runCatching {
        URI(baseUri.scheme, null, baseUri.host, baseUri.port, "$expectedPath/", null, null)
            .toASCIIString()
    }.getOrNull()
}

internal suspend fun hasEpisodeReferencesInAnySeason(
    seasons: List<AnimeSamaSeason>,
    firstSeasonHtml: String?,
    loadSeasonHtml: suspend (String) -> String?,
): Boolean {
    for ((index, season) in seasons.withIndex()) {
        val html = if (index == 0) firstSeasonHtml else loadSeasonHtml(season.url)
        if (html != null && parseAnimeSamaEpisodeReferencesFromHtml(html).isNotEmpty()) {
            return true
        }
    }
    return false
}

internal suspend fun confirmAnimeSamaSeasonsWithEpisodes(
    seasons: List<AnimeSamaSeason>,
    loadedSeasonUrl: String,
    loadedSeasonHtml: String,
    loadSeasonHtml: suspend (String) -> String?,
): List<AnimeSamaSeason> =
    seasons.mapNotNull { season ->
        val html = if (season.url == loadedSeasonUrl) {
            loadedSeasonHtml
        } else {
            loadSeasonHtml(season.url)
        }
        season.takeIf {
            !html.isNullOrBlank() &&
                parseAnimeSamaEpisodeReferencesFromHtml(html).isNotEmpty()
        }
    }

internal fun parseAnimeSamaSearchResults(
    html: String,
    baseUrl: String,
): List<AnimeSamaSearchEntry> {
    val document = Jsoup.parse(html, baseUrl)

    return document.select("a[href*=/catalogue/]")
        .mapNotNull { link ->
            val href = link.attr("href").trim()
            val title = link.selectFirst("h2, h3, strong")
                ?.text()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: link.text().trim().takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null

            val absoluteUrl = link.absUrl("href").ifBlank { "$baseUrl$href" }
            val uri = runCatching { URI(absoluteUrl) }.getOrNull() ?: return@mapNotNull null
            if (!isAllowedAnimeSamaHost(uri.host, baseUrl)) return@mapNotNull null

            val pathParts = uri.path.split("/").filter { it.isNotEmpty() }
            val catalogueIndex = pathParts.indexOf("catalogue")
            val slug = pathParts.getOrNull(catalogueIndex + 1)?.trim().orEmpty()
            if (slug.isEmpty()) return@mapNotNull null

            val detailUrl = normalizeAnimeSamaDetailUrl(absoluteUrl, slug, baseUrl)
                ?: return@mapNotNull null
            val posterUrl = link.selectFirst("img[src]")
                ?.absUrl("src")
                ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

            AnimeSamaSearchEntry(
                slug = slug,
                title = title,
                detailUrl = detailUrl,
                posterUrl = posterUrl,
            )
        }
        .distinctBy { it.slug }
        .take(30)
}

internal fun findFirstCatalogSeason(
    document: Document,
    slug: String,
    detailUrl: String,
): AnimeSamaSeason? = parseAnimeSamaCatalogSeasons(document, slug, detailUrl).firstOrNull()

internal fun orderAnimeSamaSeasons(seasons: List<AnimeSamaSeason>): List<AnimeSamaSeason> =
    seasons.distinctBy { it.url }
        .sortedWith(
            compareBy<AnimeSamaSeason> { it.contentType != "Série" }
                .thenBy { it.seasonNumber ?: Int.MAX_VALUE },
        )

internal fun parseAnimeSamaEpisodeReferences(raw: String): List<AnimeSamaEpisode> =
    Regex(""""([^"]*)"|'([^']*)'""")
        .findAll(raw)
        .mapIndexedNotNull { index, match ->
            val reference = match.groupValues.getOrNull(1)
                ?.takeIf { it.isNotEmpty() }
                ?: match.groupValues.getOrNull(2)
                    ?.takeIf { it.isNotEmpty() }
                ?: return@mapIndexedNotNull null
            reference.trim()
                .takeIf { it.startsWith("lien:") }
                ?.let { AnimeSamaEpisode(number = index + 1, reference = it) }
        }
        .toList()

internal fun parseAnimeSamaEpisodeReferencesFromHtml(html: String): List<AnimeSamaEpisode> {
    val episodeArrays = Regex(
        """var\s+eps(\d+)\s*=\s*\[(.*?)\];""",
        RegexOption.DOT_MATCHES_ALL,
    ).findAll(html)
        .mapNotNull { match ->
            val episodeArrayNumber = match.groupValues.getOrNull(1)?.toIntOrNull()
            val rawEpisodes = match.groupValues.getOrNull(2).orEmpty()
            val episodes = parseAnimeSamaEpisodeReferences(rawEpisodes)
            episodeArrayNumber?.let { episodes.takeIf { it.isNotEmpty() } }
        }
        .toList()

    return episodeArrays
        .firstOrNull()
        ?: emptyList()
}

internal fun parseAnimeSamaCatalogSeasons(
    document: Document,
    slug: String,
    detailUrl: String,
    baseUrl: String = animeSamaBaseUrlFromUrl(detailUrl)
        ?: AnimeSamaDomainConfig.DEFAULT_BASE_URL,
): List<AnimeSamaSeason> {
    val scriptSource = stripJavaScriptComments(
        document.select("script").joinToString("\n") { it.data() },
    )
    val panelSeasons = Regex(
        """panneauAnime\s*\(\s*["']([^"']+)["']\s*,\s*["']([^"']+)["']\s*\)""",
        RegexOption.IGNORE_CASE,
    ).findAll(scriptSource)
        .mapNotNull { match ->
            val name = match.groupValues[1].trim()
            val path = match.groupValues[2].trim().trim('/')
            val language = Regex("/(vostfr|vf1|vf2|vf|va|vj|var|vkr|vcn|vqc)$", RegexOption.IGNORE_CASE)
                .find(path)
                ?.groupValues
                ?.getOrNull(1)
                ?.uppercase()
                ?: return@mapNotNull null
            val route = path.substringBeforeLast('/')
            if (route.startsWith("scan", ignoreCase = true)) {
                return@mapNotNull null
            }
            val url = runCatching {
                URI(normalizeAnimeSamaDetailUrl(detailUrl, slug, baseUrl) ?: return@runCatching null)
                    .resolve("$path/")
                    .toString()
            }.getOrNull() ?: return@mapNotNull null
            val uri = runCatching { URI(url) }.getOrNull() ?: return@mapNotNull null
            if (uri.scheme != "https" ||
                !isAllowedAnimeSamaHost(uri.host, baseUrl) ||
                "/catalogue/$slug/" !in uri.path.lowercase()
            ) {
                return@mapNotNull null
            }
            val contentType = when {
                route.startsWith("film", ignoreCase = true) -> "Film"
                route.startsWith("oav", ignoreCase = true) -> "OAV"
                else -> "Série"
            }
            val seasonNumber = Regex("""(?:^|/)saison(\d+)(?:/|$)""", RegexOption.IGNORE_CASE)
                .find(path)
                ?.groupValues
                ?.getOrNull(1)
                ?.toIntOrNull()
            AnimeSamaSeason(
                name = name,
                url = url,
                language = language,
                contentType = contentType,
                seasonNumber = seasonNumber,
            )
        }
        .toList()

    val linkedSeasons = document.select("a[href]")
        .mapNotNull { link ->
            val url = normalizeAnimeSamaSeasonLanguageUrl(link.absUrl("href"), baseUrl)
                ?: return@mapNotNull null
            val lowerUrl = url.lowercase()
            if ("/scan/" in lowerUrl ||
                !(
                    lowerUrl.contains("/$slug/saison") ||
                        lowerUrl.contains("/$slug/film") ||
                        lowerUrl.contains("/$slug/oav")
                    )
            ) {
                return@mapNotNull null
            }

            val contentType = when {
                "/film/" in lowerUrl -> "Film"
                "/oav/" in lowerUrl -> "OAV"
                else -> "Série"
            }
            val path = runCatching { URI(url).path }.getOrNull().orEmpty()
            val seasonNumber = Regex("/saison(\\d+)(?:/|$)", RegexOption.IGNORE_CASE)
                .find(path)
                ?.groupValues
                ?.getOrNull(1)
                ?.toIntOrNull()
            val name = link.text().trim().ifBlank {
                when {
                    contentType == "Film" -> "Film"
                    contentType == "OAV" -> "OAV"
                    seasonNumber != null -> "Saison $seasonNumber"
                    else -> return@mapNotNull null
                }
            }
            val language = Regex("/(vostfr|vf1|vf2|vf|va|vj|var|vkr|vcn|vqc)(?:/|$)")
                .find(lowerUrl)
                ?.groupValues
                ?.getOrNull(1)
                ?.uppercase()
                ?: "Inconnue"

            AnimeSamaSeason(
                name = name,
                url = url,
                language = language,
                contentType = contentType,
                seasonNumber = seasonNumber,
            )
        }
        .distinctBy { it.url }
    return (panelSeasons + linkedSeasons)
        .distinctBy { it.url }
}

private fun stripJavaScriptComments(source: String): String {
    val output = StringBuilder(source.length)
    var quote: Char? = null
    var escaped = false
    var lineComment = false
    var blockComment = false
    var index = 0

    while (index < source.length) {
        val current = source[index]
        val next = source.getOrNull(index + 1)

        when {
            lineComment -> {
                if (current == '\n' || current == '\r') {
                    lineComment = false
                    output.append(current)
                } else {
                    output.append(' ')
                }
            }
            blockComment -> {
                if (current == '*' && next == '/') {
                    output.append("  ")
                    blockComment = false
                    index++
                } else {
                    output.append(if (current == '\n' || current == '\r') current else ' ')
                }
            }
            quote != null -> {
                output.append(current)
                when {
                    escaped -> escaped = false
                    current == '\\' -> escaped = true
                    current == quote -> quote = null
                }
            }
            current == '\'' || current == '"' || current == '`' -> {
                quote = current
                output.append(current)
            }
            current == '/' && next == '/' -> {
                output.append("  ")
                lineComment = true
                index++
            }
            current == '/' && next == '*' -> {
                output.append("  ")
                blockComment = true
                index++
            }
            else -> output.append(current)
        }
        index++
    }

    return output.toString()
}

internal fun parseAnimeSamaLanguageUrls(
    document: Document,
    baseUrl: String = animeSamaBaseUrlFromUrl(document.baseUri())
        ?: AnimeSamaDomainConfig.DEFAULT_BASE_URL,
): Map<String, String> =
    document.select(".ct-langues a[href]")
        .mapNotNull { link ->
            val label = link.selectFirst("span")?.text()?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: link.text().trim()
            val language = catalogVersionOption(label) ?: return@mapNotNull null
            val url = normalizeAnimeSamaSeasonLanguageUrl(link.absUrl("href"), baseUrl)
                ?: return@mapNotNull null
            language to url
        }
        .distinctBy { it.first }
        .toMap(LinkedHashMap())

internal fun parseAnimeSamaSeasonOptions(
    document: Document,
    baseUrl: String = animeSamaBaseUrlFromUrl(document.baseUri())
        ?: AnimeSamaDomainConfig.DEFAULT_BASE_URL,
): List<AnimeSamaSeason> =
    document.select("select.ct-select-saison option, select[aria-label=Changer de saison] option")
        .mapNotNull { option ->
            val rawHref = option.absUrl("value").ifBlank {
                option.attr("value").trim()
            }
            val href = normalizeAnimeSamaSeasonLanguageUrl(rawHref, baseUrl)
                ?: return@mapNotNull null
            val name = option.text().trim()
            val lowerHref = href.lowercase()
            val lowerName = name.lowercase()
            if (name.isBlank() ||
                "/scan/" in lowerHref ||
                "scan" in lowerName
            ) {
                null
            } else {
                val contentType = when {
                    "/film/" in lowerHref || lowerName.startsWith("film") -> "Film"
                    "/oav/" in lowerHref || lowerName.startsWith("oav") -> "OAV"
                    else -> "Série"
                }
                val language = Regex("/(vostfr|vf1|vf2|vf|va|vj|var|vkr|vcn|vqc)(?:/|$)")
                    .find(lowerHref)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.uppercase()
                    ?: "Inconnue"
                AnimeSamaSeason(
                    name = name,
                    url = href,
                    language = language,
                    contentType = contentType,
                    seasonNumber = Regex("/saison(\\d+)(?:/|$)", RegexOption.IGNORE_CASE)
                        .find(lowerHref)
                        ?.groupValues
                        ?.getOrNull(1)
                        ?.toIntOrNull(),
                )
            }
        }
        .distinctBy { it.url }
        .take(40)

internal fun normalizeAnimeSamaSeasonLanguageUrl(
    url: String,
    baseUrl: String = animeSamaBaseUrlFromUrl(url)
        ?: AnimeSamaDomainConfig.DEFAULT_BASE_URL,
): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val path = uri.path.trimEnd('/')
    val validRoute = Regex(
        """/catalogue/[^/]+/(?:saison\d+|film|oav)/(?:vostfr|vf1|vf2|vf|va|vj|var|vkr|vcn|vqc)""",
        RegexOption.IGNORE_CASE,
    )
    if (uri.scheme != "https" ||
        !isAllowedAnimeSamaHost(uri.host, baseUrl) ||
        !validRoute.matches(path)
    ) {
        return null
    }
    val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return null
    return runCatching {
        URI(baseUri.scheme, null, baseUri.host, baseUri.port, "$path/", null, null)
            .toASCIIString()
    }.getOrNull()
}

private fun isAnimeSamaCatalogUrl(
    url: String,
    baseUrl: String = animeSamaBaseUrlFromUrl(url)
        ?: AnimeSamaDomainConfig.DEFAULT_BASE_URL,
): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    return uri.scheme == "https" &&
        isAllowedAnimeSamaHost(uri.host, baseUrl) &&
        uri.path.startsWith("/catalogue/")
}

internal fun filterAnimeSamaSeasonsForLanguage(
    seasons: List<AnimeSamaSeason>,
    requestedLanguage: String,
): List<AnimeSamaSeason> =
    seasons.filter { catalogVersionOption(it.language) == requestedLanguage }

internal fun mapAnimeSamaSeasonsForLanguage(
    sourceSeasons: List<AnimeSamaSeason>,
    languageUrl: String,
    baseUrl: String = animeSamaBaseUrlFromUrl(languageUrl)
        ?: AnimeSamaDomainConfig.DEFAULT_BASE_URL,
): List<AnimeSamaSeason> {
    val normalizedLanguageUrl = normalizeAnimeSamaSeasonLanguageUrl(languageUrl, baseUrl)
        ?: return emptyList()
    val languageUri = runCatching { URI(normalizedLanguageUrl) }.getOrNull() ?: return emptyList()
    val targetLanguage = languageUri.path
        .trimEnd('/')
        .substringAfterLast('/')
        .uppercase()
    val languagePattern = Regex(
        "/(vostfr|vf1|vf2|vf|va|vj|var|vkr|vcn|vqc)$",
        RegexOption.IGNORE_CASE,
    )
    val targetCatalog = languageUri.path.split('/').filter { it.isNotEmpty() }.take(2)

    return sourceSeasons.mapNotNull { season ->
        val sourceUrl = normalizeAnimeSamaSeasonLanguageUrl(season.url, baseUrl)
            ?: return@mapNotNull null
        val sourceUri = runCatching { URI(sourceUrl) }.getOrNull() ?: return@mapNotNull null
        val sourcePath = sourceUri.path.trimEnd('/')
        val sourceMatch = languagePattern.find(sourcePath) ?: return@mapNotNull null
        if (sourceUri.host != languageUri.host ||
            sourcePath.split('/').filter { it.isNotEmpty() }.take(2) != targetCatalog
        ) {
            return@mapNotNull null
        }
        val targetPath = sourcePath.removeSuffix(sourceMatch.value) + "/${targetLanguage.lowercase()}/"
        val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return@mapNotNull null
        val targetUrl = runCatching {
            URI(baseUri.scheme, null, baseUri.host, baseUri.port, targetPath, null, null)
                .toASCIIString()
        }.getOrNull()
            ?.let { normalizeAnimeSamaSeasonLanguageUrl(it, baseUrl) }
            ?: return@mapNotNull null
        val targetSeasonLanguage = targetLanguage
        season.copy(url = targetUrl, language = targetSeasonLanguage)
    }.distinctBy { it.url }
}
