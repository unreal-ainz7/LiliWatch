package com.liliwatch.tv.data.catalog

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AnimeSamaDomainTest {
    @Test
    fun resolverReadsThePublishedOfficialDestination() {
        val resolver = resolverWithHtml(
            """
            <a href="https://anime-sama.at">Accéder à Anime-Sama</a>
            <a href="https://anime-sama.si">Accéder à Anime-Sama</a>
            """.trimIndent(),
        )

        assertEquals("https://anime-sama.si", resolver.resolve())
    }

    @Test
    fun resolverUsesTheDestinationNamedByTheOfficialTransferPage() {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val html = if (chain.request().url.host == "anime-sama.pw") {
                    """<a href="https://anime-sama.si">Accéder à Anime-Sama</a>"""
                } else {
                    """
                    <title>Anime-Sama : transfert vers anime-sama.tv</title>
                    <h1>Anime-Sama déménage sur anime-sama.tv</h1>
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

        assertEquals("https://anime-sama.tv", AnimeSamaDomainResolver(client).resolve())
    }

    @Test
    fun resolverRejectsUntrustedOrMissingDestinations() {
        val resolver = resolverWithHtml(
            """<a href="https://anime-sama.com.ro">Accéder à Anime-Sama</a>""",
        )

        assertThrows(IOException::class.java) { resolver.resolve() }
        assertNull(normalizeAnimeSamaBaseUrl("http://anime-sama.si"))
        assertNull(normalizeAnimeSamaBaseUrl("https://anime-sama.pw"))
        assertNull(normalizeAnimeSamaBaseUrl("https://anime-sama.com.ro"))
    }

    @Test
    fun validatedCurrentDomainRewritesPreviouslyCachedTvLinks() {
        val currentBaseUrl = "https://anime-sama.si"

        assertEquals(
            "$currentBaseUrl/catalogue/one-piece/",
            normalizeAnimeSamaDetailUrl(
                "https://anime-sama.tv/catalogue/one-piece/",
                "one-piece",
                currentBaseUrl,
            ),
        )
        assertEquals(
            "$currentBaseUrl/catalogue/one-piece/saison1/vostfr/",
            normalizeAnimeSamaSeasonLanguageUrl(
                "https://anime-sama.tv/catalogue/one-piece/saison1/vostfr/",
                currentBaseUrl,
            ),
        )
    }

    @Test
    fun parsesSearchResultsOnTheResolvedDomain() {
        val results = parseAnimeSamaSearchResults(
            """
            <a href="/catalogue/one-piece/">
              <h2>One Piece</h2>
            </a>
            """.trimIndent(),
            "https://anime-sama.si",
        )

        assertEquals("https://anime-sama.si/catalogue/one-piece/", results.single().detailUrl)
    }

    private fun resolverWithHtml(html: String): AnimeSamaDomainResolver {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(html.toResponseBody())
                    .build()
            }
            .build()
        return AnimeSamaDomainResolver(client)
    }
}
