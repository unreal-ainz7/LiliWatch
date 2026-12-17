package com.liliwatch.tv.data.catalog

import java.util.ArrayDeque
import java.util.concurrent.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeSamaPlaybackProviderTest {
    @Test
    fun listsRealReadersForTheRequestedEpisodeAndPreservesEmptySlots() = runTest {
        val provider = provider(
            """
            <script>
            var epsMeta = {"host1":["Serveur Alpha"],"host2":["Serveur Beta"],"101":["host1"],"201":["host2"]};
            var eps1 = ["lien:101", "", "lien:103"];
            var eps2 = ["lien:201", "lien:202"];
            </script>
            """.trimIndent(),
        )

        val readers = provider.listReaders(SEASON_URL, episodeNumber = 1)

        assertEquals(2, readers.size)
        assertEquals(listOf("101", "201"), readers.map { it.referenceId })
        assertEquals(listOf("Lecteur 1 — Serveur Alpha", "Lecteur 2 — Serveur Beta"), readers.map { it.label })
        assertEquals(listOf("VOSTFR", "VOSTFR"), readers.map { it.language })
        assertEquals(
            listOf("103"),
            provider.listReaders(SEASON_URL, episodeNumber = 3).map { it.referenceId },
        )
    }

    @Test
    fun returnsEmptyListWhenTheEpisodeHasNoReaderReferences() = runTest {
        val provider = provider("""<script>var eps1 = ["", ""];</script>""")

        assertTrue(provider.listReaders(SEASON_URL, episodeNumber = 1).isEmpty())
    }

    @Test
    fun rejectsInvalidSeasonUrlsAndEpisodeNumbersBeforeRequesting() = runTest {
        var requests = 0
        val provider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) {
            requests++
            "<script>var eps1 = [\"lien:1\"];</script>"
        }

        assertFailure<AnimeSamaPlaybackException.InvalidInput> {
            provider.listReaders("https://example.com/catalogue/test/saison1/vostfr/", 1)
        }
        assertFailure<AnimeSamaPlaybackException.InvalidInput> {
            provider.listReaders(SEASON_URL, 0)
        }
        assertEquals(0, requests)
    }

    @Test
    fun reportsParseFailureWhenReaderArraysAreMissing() = runTest {
        val provider = provider("<html>catalogue markup changed</html>")

        assertFailure<AnimeSamaPlaybackException.ParseFailure> {
            provider.listReaders(SEASON_URL, episodeNumber = 1)
        }
    }

    @Test
    fun resolvesDirectMediaReturnedByAnimeSama() = runTest {
        val responses = ArrayDeque(
            listOf(
                SEASON_PAGE,
                """{"u":"https://cdn.example/video.m3u8?key=one"}""",
            ),
        )
        val requestedUrls = mutableListOf<String>()
        val provider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) { url ->
            requestedUrls += url
            responses.removeFirst()
        }

        val source = provider.resolvePlayback(SEASON_URL, 1, reader())

        assertEquals(
            AnimeSamaPlaybackTarget.Media("https://cdn.example/video.m3u8?key=one"),
            source,
        )
        assertTrue(requestedUrls[1].startsWith("$DOMAIN/api/lien.php?"))
        assertTrue(requestedUrls[1].contains("j=session-token"))
        assertTrue(requestedUrls[1].contains("l=101"))
    }

    @Test
    fun extractsAPlayableMediaUrlFromTheSelectedReaderPage() = runTest {
        val responses = ArrayDeque(
            listOf(
                SEASON_PAGE,
                """{"u":"https://player.example/episode/1"}""",
                """<script>sources: [{ file: "https://cdn.example/video.mp4" }]</script>""",
            ),
        )
        val provider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) { responses.removeFirst() }

        assertEquals(
            AnimeSamaPlaybackTarget.Media("https://cdn.example/video.mp4"),
            provider.resolvePlayback(SEASON_URL, 1, reader()),
        )
    }

    @Test
    fun keepsTheRealReaderPageWhenItDoesNotExposeDirectMedia() = runTest {
        val responses = ArrayDeque(
            listOf(
                SEASON_PAGE,
                """{"u":"https://player.example/episode/1"}""",
                "<html>player page</html>",
            ),
        )
        val provider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) { responses.removeFirst() }

        assertEquals(
            AnimeSamaPlaybackTarget.ReaderPage("https://player.example/episode/1"),
            provider.resolvePlayback(SEASON_URL, 1, reader()),
        )
    }

    @Test
    fun rejectsInvalidResolvedUrlsWithoutFetchingThem() = runTest {
        val responses = ArrayDeque(
            listOf(
                SEASON_PAGE,
                """{"u":"javascript:alert(1)"}""",
            ),
        )
        var requests = 0
        val provider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) {
            requests++
            responses.removeFirst()
        }

        assertFailure<AnimeSamaPlaybackException.InvalidInput> {
            provider.resolvePlayback(SEASON_URL, 1, reader())
        }
        assertEquals(2, requests)
    }

    @Test
    fun refusesToResolveAReaderNotPresentOnTheSelectedEpisode() = runTest {
        var requests = 0
        val provider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) {
            requests++
            """<script>var epsJeton = "session-token"; var eps1 = ["lien:999"];</script>"""
        }

        assertFailure<AnimeSamaPlaybackException.InvalidInput> {
            provider.resolvePlayback(SEASON_URL, 1, reader())
        }
        assertEquals(1, requests)
    }

    @Test
    fun preservesHttpFailuresAndCoroutineCancellation() = runTest {
        val httpProvider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) {
            throw AnimeSamaHttpException(429)
        }
        assertFailure<AnimeSamaHttpException> {
            httpProvider.listReaders(SEASON_URL, episodeNumber = 1)
        }

        val cancelledProvider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) {
            throw CancellationException("cancelled")
        }
        assertFailure<CancellationException> {
            cancelledProvider.listReaders(SEASON_URL, episodeNumber = 1)
        }
    }

    @Test
    fun reportsParseFailureWhenResolverResponseHasNoReaderUrl() = runTest {
        val responses = ArrayDeque(
            listOf(
                SEASON_PAGE,
                """{"status":"unavailable"}""",
            ),
        )
        val provider = AnimeSamaPlaybackProvider(DOMAIN_CONFIG) { responses.removeFirst() }

        assertFailure<AnimeSamaPlaybackException.ParseFailure> {
            provider.resolvePlayback(SEASON_URL, 1, reader())
        }
    }

    private fun provider(html: String): AnimeSamaPlaybackProvider =
        AnimeSamaPlaybackProvider(DOMAIN_CONFIG) { html }

    private fun reader() = AnimeSamaReader(
        id = "reader-1-101",
        readerNumber = 1,
        label = "Lecteur 1",
        sourceName = null,
        referenceId = "101",
        language = "VOSTFR",
    )

    private suspend inline fun <reified T : Throwable> assertFailure(
        noinline block: suspend () -> Unit,
    ) {
        try {
            block()
        } catch (failure: Throwable) {
            assertTrue("Expected ${T::class.java.simpleName}, got $failure", failure is T)
            return
        }
        throw AssertionError("Expected ${T::class.java.simpleName}.")
    }

    private companion object {
        const val DOMAIN = "https://anime-sama.tv"
        const val SEASON_URL = "$DOMAIN/catalogue/test/saison1/vostfr/"
        const val SEASON_PAGE =
            """<script>var epsJeton = "session-token"; var eps1 = ["lien:101"];</script>"""
        val DOMAIN_CONFIG = AnimeSamaDomainConfig(DOMAIN)
    }
}
