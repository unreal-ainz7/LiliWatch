package com.liliwatch.tv.data.metadata

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class KitsuDiscoveryTest {
    @Test
    fun topRatedUsesRankedKitsuResultsAndRequiresMeaningfulVotes() = kotlinx.coroutines.runBlocking {
        val capturedRequest = AtomicReference<Request?>()
        val provider = KitsuMetadataProvider(
            client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    capturedRequest.set(request)
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(
                            """
                            {
                              "data": [
                                {
                                  "id": "popular",
                                  "attributes": {
                                    "canonicalTitle": "Popular Anime",
                                    "userCount": 1500,
                                    "averageRating": "82.5",
                                    "ratingRank": 10
                                  }
                                },
                                {
                                  "id": "obscure",
                                  "attributes": {
                                    "canonicalTitle": "Obscure Anime",
                                    "userCount": 999,
                                    "averageRating": "99.0",
                                    "ratingRank": 1
                                  }
                                }
                              ]
                            }
                            """.trimIndent().toResponseBody(),
                        )
                        .build()
                }
                .build(),
        )

        val result = provider.discover(KitsuDiscoverySection.TOP_RATED, limit = 1)

        assertEquals(listOf("Popular Anime"), result.map(KitsuMetadata::title))
        assertEquals(8.25, result.single().averageRating!!, 0.0)
        assertNotNull(capturedRequest.get())
        assertEquals("ratingRank", capturedRequest.get()?.url?.queryParameter("sort"))
        assertEquals("categories", capturedRequest.get()?.url?.queryParameter("include"))
        assertEquals("3", capturedRequest.get()?.url?.queryParameter("page[limit]"))
    }

    @Test
    fun discoveryUsesIncludedKitsuCategoriesForGenres() = kotlinx.coroutines.runBlocking {
        val provider = KitsuMetadataProvider(
            client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(
                            """
                            {
                              "data": [{
                                "id": "42",
                                "attributes": {"canonicalTitle": "Sample Anime"},
                                "relationships": {
                                  "categories": {
                                    "data": [{"id": "action", "type": "categories"}]
                                  }
                                }
                              }],
                              "included": [{
                                "id": "action",
                                "type": "categories",
                                "attributes": {"title": "Action"}
                              }]
                            }
                            """.trimIndent().toResponseBody(),
                        )
                        .build()
                }
                .build(),
        )

        val result = provider.discover(
            section = KitsuDiscoverySection.GENRE,
            genreSlug = "action",
        )

        assertEquals(listOf("Action"), result.single().genres)
    }

    @Test
    fun episodeLookupReturnsSynopsisTitleThumbnailAndDuration() = kotlinx.coroutines.runBlocking {
        val provider = KitsuMetadataProvider(
            client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(
                            """
                            {
                              "data": [{
                                "attributes": {
                                  "number": 1,
                                  "canonicalTitle": "The Beginning",
                                  "synopsis": "A short episode description.",
                                  "length": 24,
                                  "thumbnail": {
                                    "large": "https://media.kitsu.io/episodes/1/large.jpg"
                                  }
                                }
                              }]
                            }
                            """.trimIndent().toResponseBody(),
                        )
                        .build()
                }
                .build(),
        )

        val episode = provider.episodes("42").single()

        assertEquals("The Beginning", episode.title)
        assertEquals("A short episode description.", episode.synopsis)
        assertEquals(24, episode.durationMinutes)
        assertEquals("https://media.kitsu.io/episodes/1/large.jpg", episode.thumbnailUrl)
    }
}
