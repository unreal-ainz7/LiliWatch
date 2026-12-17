package com.liliwatch.tv.data.catalog

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import com.liliwatch.tv.domain.model.catalogVersionOption
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeSamaHtmlConnectorTest {
    @Test
    fun doesNotGuessSeasonRouteWhenCatalogDetailHasNoDeclaredSeasonPanel() = runTest {
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val path = chain.request().url.encodedPath
                requests += path
                val html = """
                    <html><head>
                      <title>Beast Tamer | Anime-Sama</title>
                      <meta property="og:title" content="Beast Tamer | Anime-Sama">
                      <meta name="description" content="Beast Tamer synopsis">
                    </head><body></body></html>
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(html.toResponseBody())
                    .build()
            }
            .build()
        val domain = AnimeSamaDomainConfig(BASE_URL)
        val connector = AnimeSamaHtmlConnector(
            AnimeSamaHttpClient(
                client = client,
                minimumRequestIntervalMs = 0L,
                domainConfig = domain,
            ),
            domain,
        )

        val match = connector.findBySlug("beast-tamer")

        assertNull(match)
        assertEquals(listOf("/catalogue/beast-tamer/"), requests)
    }

    @Test
    fun detectsBeastTamerEpisodesWhenOnlyAlternateEpisodeArrayIsPresent() {
        val episodes = parseAnimeSamaEpisodeReferencesFromHtml(
            """
            <script>
            var eps1 = ["lien:135064", "lien:135067", "lien:135070"];
            </script>
            """.trimIndent(),
        )

        assertEquals(listOf(1, 2, 3), episodes.map { it.number })
        assertEquals("lien:135064", episodes.first().reference)
    }

    @Test
    fun findsEpisodesInLaterNamedEpisodeArrays() {
        val episodes = parseAnimeSamaEpisodeReferencesFromHtml(
            """
            <script>
            var eps1 = ["", ""];
            var eps2 = ["lien:281308", "lien:281309"];
            </script>
            """.trimIndent(),
        )

        assertEquals(listOf(1, 2), episodes.map { it.number })
        assertEquals("lien:281308", episodes.first().reference)
    }

    @Test
    fun findsAndVerifiesAnAnimeFromItsHyphenatedSlug() = runTest {
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val path = chain.request().url.encodedPath
                requests += path
                val html = if (path.endsWith("/saison1/vostfr/")) {
                    """<script>var eps1 = ["lien:episode-1"];</script>"""
                } else {
                    """
                    <html><head>
                      <title>Beast Tamer | Anime-Sama - Catalogue</title>
                      <meta property="og:title" content="Beast Tamer | Anime-Sama">
                      <meta property="og:image" content="https://images.example/beast-tamer.jpg">
                      <meta name="description" content="Beast Tamer synopsis">
                    </head><body>
                      <script>panneauAnime("Saison 1", "saison1/vostfr");</script>
                    </body></html>
                    """.trimIndent()
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(html.toResponseBody())
                    .build()
            }
            .build()
        val domain = AnimeSamaDomainConfig(BASE_URL)
        val httpClient = AnimeSamaHttpClient(
            client = client,
            minimumRequestIntervalMs = 0L,
            domainConfig = domain,
        )
        val connector = AnimeSamaHtmlConnector(httpClient, domain)

        val match = connector.findBySlug("beast-tamer")

        assertEquals("beast-tamer", match?.entry?.slug)
        assertEquals("Beast Tamer", match?.entry?.title)
        assertEquals(true, match?.details?.hasCatalogEpisodes)
        assertEquals(
            listOf(
                "/catalogue/beast-tamer/",
                "/catalogue/beast-tamer/saison1/vostfr/",
            ),
            requests,
        )
    }

    @Test
    fun rejectsInvalidDirectSlugsBeforeMakingARequest() = runTest {
        val requests = AtomicInteger()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requests.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("<html/>".toResponseBody())
                    .build()
            }
            .build()
        val connector = AnimeSamaHtmlConnector(
            AnimeSamaHttpClient(client = client, minimumRequestIntervalMs = 0L),
        )

        assertNull(connector.findBySlug("../beast-tamer"))
        assertEquals(0, requests.get())
    }

    @Test
    fun searchSkipsQueriesShorterThanTwoCharacters() = runTest {
        val connector = AnimeSamaHtmlConnector()

        assertTrue(connector.search("a").isEmpty())
        assertTrue(connector.search("  ").isEmpty())
    }

    @Test
    fun seasonLinkIsNullWhenCatalogHasNoSeasonLink() {
        val document = Jsoup.parse("<html><body><a href='/catalogue/one-piece/scan/'>Scan</a></body></html>", BASE_URL)

        assertNull(findFirstCatalogSeason(document, "one-piece", "$BASE_URL/catalogue/one-piece/"))
    }

    @Test
    fun seasonComesFromCatalogAndSkipsScans() {
        val document = Jsoup.parse(
            """
            <html><body>
              <a href="/catalogue/one-piece/scan/">Scan</a>
              <a href="/catalogue/one-piece/saison2/vostfr/">Saison 2</a>
            </body></html>
            """.trimIndent(),
            BASE_URL,
        )

        val season = findFirstCatalogSeason(document, "one-piece", "$BASE_URL/catalogue/one-piece/")

        assertEquals("$BASE_URL/catalogue/one-piece/saison2/vostfr/", season?.url)
        assertEquals("Saison 2", season?.name)
        assertEquals("VOSTFR", season?.language)
    }

    @Test
    fun parsesOnlyDeclaredSeasonsAndPreservesMissingSeasonNumbers() {
        val document = Jsoup.parse(
            """
            <script>
              panneauAnime("Film 0", "film/vostfr");
              panneauAnime("Saison 3", "saison3/vostfr");
              panneauAnime("Scans couleur", "scan/vostfr");
              panneauAnime("Saison 2", "saison2/vostfr");
            </script>
            """.trimIndent(),
            "$BASE_URL/catalogue/jujutsu-kaisen/",
        )

        val seasons = orderAnimeSamaSeasons(
            parseAnimeSamaCatalogSeasons(
                document,
                "jujutsu-kaisen",
                "$BASE_URL/catalogue/jujutsu-kaisen/",
            ),
        )

        assertEquals(listOf("Saison 2", "Saison 3", "Film 0"), seasons.map { it.name })
        assertEquals(listOf(2, 3, null), seasons.map { it.seasonNumber })
        assertEquals(listOf("Série", "Série", "Film"), seasons.map { it.contentType })
    }

    @Test
    fun ignoresCommentedTemplateSeasonDeclarations() {
        val document = Jsoup.parse(
            """
            <script>
              /* panneauAnime("nom", "saison1/vostfr"); */
              panneauAnime("Saison 1", "saison1/vostfr");
            </script>
            """.trimIndent(),
            "$BASE_URL/catalogue/solo-leveling/",
        )

        val seasons = parseAnimeSamaCatalogSeasons(
            document,
            "solo-leveling",
            "$BASE_URL/catalogue/solo-leveling/",
        )

        assertEquals(1, seasons.size)
        assertEquals("Saison 1", seasons.single().name)
    }

    @Test
    fun episodeParserSkipsEmptySlotsAndKeepsCatalogEpisodeNumbers() {
        val episodes = parseAnimeSamaEpisodeReferences(
            """"lien:episode-1", "", "lien:episode-3", "not-a-catalogue-reference"""",
        )

        assertEquals(listOf(1, 3), episodes.map { it.number })
        assertEquals(listOf("lien:episode-1", "lien:episode-3"), episodes.map { it.reference })
    }

    @Test
    fun parsesRealCatalogEpisodeReferencesFromSeasonHtml() {
        val episodes = parseAnimeSamaEpisodeReferencesFromHtml(
            """<script>var eps1 = ["lien:episode-1", "", "not-an-episode"];</script>""",
        )

        assertEquals(listOf(1), episodes.map { it.number })
        assertEquals("lien:episode-1", episodes.single().reference)
    }

    @Test
    fun parsesSeasonDeclaredByCatalogScriptAndIgnoresScanPanels() {
        val document = Jsoup.parse(
            """
            <script>
              panneauAnime("nom", "url");
              panneauAnime("Scans couleur", "scan/vf");
              panneauAnime("Saga 1 East Blue", "saison1/vostfr");
            </script>
            """.trimIndent(),
            "$BASE_URL/catalogue/one-piece/",
        )

        val season = findFirstCatalogSeason(
            document,
            "one-piece",
            "$BASE_URL/catalogue/one-piece/",
        )

        assertEquals("Saga 1 East Blue", season?.name)
        assertEquals("$BASE_URL/catalogue/one-piece/saison1/vostfr/", season?.url)
    }

    @Test
    fun languageOptionsUseOnlyLinksPresentOnTheSeasonPage() {
        val seasonUrl = "$BASE_URL/catalogue/one-piece/saison1/vostfr/"
        val document = Jsoup.parse(
            """
            <div class="ct-langues">
              <a href="../vostfr"><span>VOSTFR</span></a>
              <a href="../vf"><span>VF</span></a>
              <a href="../vf2"><span>VF2</span></a>
              <a href="../va"><span>VA</span></a>
              <a href="../vkr"><span>VKR</span></a>
            </div>
            """.trimIndent(),
            seasonUrl,
        )

        assertEquals(
            mapOf(
                "VOSTFR" to "$BASE_URL/catalogue/one-piece/saison1/vostfr/",
                "VF" to "$BASE_URL/catalogue/one-piece/saison1/vf/",
                "VA" to "$BASE_URL/catalogue/one-piece/saison1/va/",
                "VKR" to "$BASE_URL/catalogue/one-piece/saison1/vkr/",
            ),
            parseAnimeSamaLanguageUrls(document),
        )
    }

    @Test
    fun seasonOptionsExcludeScansAndResolveAgainstTheActualVersionPage() {
        val seasonUrl = "$BASE_URL/catalogue/one-piece/saison1/vostfr/"
        val document = Jsoup.parse(
            """
            <select aria-label="Changer de saison">
              <option value="/catalogue/one-piece/saison1/vostfr/">Saga 1 East Blue</option>
              <option value="/catalogue/one-piece/scan/vf/">Scans (couleur)</option>
              <option value="/catalogue/one-piece/film/vostfr/">Films</option>
            </select>
            """.trimIndent(),
            seasonUrl,
        )

        val seasons = parseAnimeSamaSeasonOptions(document)

        assertEquals(2, seasons.size)
        assertEquals("Série", seasons[0].contentType)
        assertEquals("Film", seasons[1].contentType)
        assertEquals("$BASE_URL/catalogue/one-piece/saison1/vostfr/", seasons[0].url)
    }

    @Test
    fun languageFilteringDoesNotKeepCatalogFallbackSeasons() {
        val seasons = listOf(
            AnimeSamaSeason("Saga 1", "$BASE_URL/catalogue/one-piece/saison1/vostfr/", "VOSTFR"),
            AnimeSamaSeason("Saga 2", "$BASE_URL/catalogue/one-piece/saison2/vf/", "VF"),
        )

        assertEquals(
            listOf(seasons[1]),
            filterAnimeSamaSeasonsForLanguage(seasons, "VF"),
        )
    }

    @Test
    fun mapsEveryKnownSeasonToTheSelectedLanguageWithoutChangingItsNumber() {
        val sourceSeasons = listOf(
            AnimeSamaSeason(
                "Saison 1",
                "$BASE_URL/catalogue/solo-leveling/saison1/vostfr/",
                "VOSTFR",
                seasonNumber = 1,
            ),
            AnimeSamaSeason(
                "Saison 2",
                "$BASE_URL/catalogue/solo-leveling/saison2/vostfr/",
                "VOSTFR",
                seasonNumber = 2,
            ),
        )

        listOf("vf", "va", "vkr").forEach { language ->
            val seasons = mapAnimeSamaSeasonsForLanguage(
                sourceSeasons,
                "$BASE_URL/catalogue/solo-leveling/saison1/$language/",
            )

            assertEquals(listOf(1, 2), seasons.map { it.seasonNumber })
            assertEquals(listOf("Saison 1", "Saison 2"), seasons.map { it.name })
            assertTrue(seasons.all { it.language == language.uppercase() })
            assertEquals(
                listOf(
                    "$BASE_URL/catalogue/solo-leveling/saison1/$language/",
                    "$BASE_URL/catalogue/solo-leveling/saison2/$language/",
                ),
                seasons.map { it.url },
            )
        }
    }

    @Test
    fun keepsOnlyLanguageRoutesWithRealEpisodeReferences() = runTest {
        val seasonOne = AnimeSamaSeason(
            "Saison 1",
            "$BASE_URL/catalogue/solo-leveling/saison1/vf/",
            "VF",
            seasonNumber = 1,
        )
        val seasonTwo = AnimeSamaSeason(
            "Saison 2",
            "$BASE_URL/catalogue/solo-leveling/saison2/vf/",
            "VF",
            seasonNumber = 2,
        )
        val confirmed = confirmAnimeSamaSeasonsWithEpisodes(
            seasons = listOf(seasonOne, seasonTwo),
            loadedSeasonUrl = seasonOne.url,
            loadedSeasonHtml = """<script>var eps1 = ["lien:ep1"];</script>""",
        ) { url ->
            assertEquals(seasonTwo.url, url)
            """<script>var eps1 = [""];</script>"""
        }

        assertEquals(listOf(seasonOne), confirmed)
    }

    @Test
    fun parsesSearchResultsFromCurrentAnimeSamaMarkup() {
        val html = """
            <a href="https://anime-sama.tv/catalogue/one-piece/" class="asn-search-result">
              <img src="https://cdn.jsdelivr.net/gh/Anime-Sama/IMG@img/contenu/thumb/one-piece.webp" />
              <div><h3 class="asn-search-result-title"><mark>One Piece</mark></h3></div>
            </a>
        """.trimIndent()

        val entries = parseAnimeSamaSearchResults(
            html = html,
            baseUrl = "https://anime-sama.tv",
        )

        assertEquals(1, entries.size)
        assertEquals("one-piece", entries.single().slug)
        assertEquals("One Piece", entries.single().title)
        assertEquals("https://anime-sama.tv/catalogue/one-piece/", entries.single().detailUrl)
    }

    @Test
    fun doesNotTruncateParsedSearchResultsAfterThirtyEntries() {
        val html = (1..35).joinToString(separator = "\n") { number ->
            """<a href="/catalogue/title-$number/"><h3>Title $number</h3></a>"""
        }

        val entries = parseAnimeSamaSearchResults(html, "https://anime-sama.tv")

        assertEquals(35, entries.size)
    }

    @Test
    fun canonicalizesAnimeSamaSearchUrlsWithoutTrailingSlash() {
        val entries = parseAnimeSamaSearchResults(
            html = """
                <a href="https://anime-sama.tv/catalogue/blue-lock" class="asn-search-result">
                  <div><h3 class="asn-search-result-title"><mark>Blue Lock</mark></h3></div>
                </a>
            """.trimIndent(),
            baseUrl = BASE_URL,
        )

        assertEquals("https://anime-sama.tv/catalogue/blue-lock/", entries.single().detailUrl)
    }

    @Test
    fun searchResultsKeepAlternateTitlesForRepositoryMatching() {
        val entries = parseAnimeSamaSearchResults(
            html = """
                <a href="/catalogue/shingeki-no-kyojin/">
                  <h3>Shingeki no Kyojin</h3>
                </a>
            """.trimIndent(),
            baseUrl = BASE_URL,
        )

        assertEquals("shingeki-no-kyojin", entries.single().slug)

        val japaneseEntries = parseAnimeSamaSearchResults(
            html = """
                <a href="/catalogue/shingeki-no-kyojin/">
                  <h3>進撃の巨人</h3>
                </a>
            """.trimIndent(),
            baseUrl = BASE_URL,
        )
        assertEquals("shingeki-no-kyojin", japaneseEntries.single().slug)

        val detailedAlias = parseAnimeSamaSearchResults(
            html = """
                <a href="/catalogue/frieren/">
                  <h3>Frieren: Beyond Journey's End</h3>
                </a>
            """.trimIndent(),
            baseUrl = BASE_URL,
        )
        assertEquals("Frieren: Beyond Journey's End", detailedAlias.single().title)
    }

    @Test
    fun resolvesDeclaredSeasonsFromCatalogUrlsWithoutTrailingSlash() {
        val document = Jsoup.parse(
            """<script>
                panneauAnime("Saison 1", "saison1/vostfr");
                panneauAnime("Saison 2", "saison2/vostfr");
              </script>""".trimIndent(),
            "$BASE_URL/catalogue/one-piece",
        )

        val seasons = parseAnimeSamaCatalogSeasons(
            document,
            "one-piece",
            "$BASE_URL/catalogue/one-piece",
        )

        assertEquals(
            listOf(
                "$BASE_URL/catalogue/one-piece/saison1/vostfr/",
                "$BASE_URL/catalogue/one-piece/saison2/vostfr/",
            ),
            seasons.map { it.url },
        )
    }

    @Test
    fun searchVerificationChecksLaterSeasonsWhenFirstHasNoEpisodes() = runTest {
        val seasons = listOf(
            AnimeSamaSeason("Saison 1", "$BASE_URL/catalogue/blue-lock/saison1/vostfr/", seasonNumber = 1),
            AnimeSamaSeason("Saison 2", "$BASE_URL/catalogue/blue-lock/saison2/vostfr/", seasonNumber = 2),
        )
        val laterSeasonHtml = """<script>var eps1 = ["lien:episode-1"];</script>"""

        val hasEpisodes = hasEpisodeReferencesInAnySeason(
            seasons = seasons,
            firstSeasonHtml = """<script>var eps1 = ["", ""];</script>""",
            loadSeasonHtml = { laterSeasonHtml },
        )

        assertTrue(hasEpisodes)
    }

    @Test
    fun versionOptionsNormalizeSupportedCatalogVersions() {
        assertEquals("VF", catalogVersionOption("vf2"))
        assertEquals("VOSTFR", catalogVersionOption("Vostfr"))
        assertEquals("VA", catalogVersionOption("va"))
        assertEquals("VKR", catalogVersionOption("VKR"))
        assertNull(catalogVersionOption("unknown"))
    }

    @Test
    fun expandsCommonAnimeAbbreviationsBeforeSearch() {
        assertEquals("Jujutsu Kaisen", expandAnimeSearchAlias("JJK"))
        assertEquals("Dragon Ball Z", expandAnimeSearchAlias("dbz"))
        assertEquals("Attack on Titan", expandAnimeSearchAlias("A.O.T"))
        assertEquals("Jujutsu Kaisen Season 2", expandAnimeSearchAlias("JJK Season 2"))
        assertEquals("some unknown title", expandAnimeSearchAlias("some unknown title"))
    }

    private companion object {
        const val BASE_URL = "https://anime-sama.tv"
    }
}
