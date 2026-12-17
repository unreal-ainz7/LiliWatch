package com.liliwatch.tv.data.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbMetadataProviderTest {
    @Test
    fun matchesOnlyExactNormalizedAnimeTitles() {
        val blackClover = TmdbTvShow(
            id = 1,
            name = "Black Clover",
            originalName = "ブラッククローバー",
        )
        val blackTorch = TmdbTvShow(
            id = 2,
            name = "Black Torch",
        )

        assertEquals(
            blackTorch,
            matchTmdbTvShow(setOf("black torch"), listOf(blackClover, blackTorch)),
        )
        assertNull(matchTmdbTvShow(setOf("black torch"), listOf(blackClover)))
    }

    @Test
    fun parsesOnlyEpisodesWithValidStillPaths() {
        val images = parseTmdbEpisodeImages(
            """
            {
              "episodes": [
                {"episode_number": 1, "still_path": "/episode-one.jpg"},
                {"episode_number": 2, "still_path": null},
                {"episode_number": 3, "still_path": "https://invalid.example/fake.jpg"}
              ]
            }
            """.trimIndent(),
        )

        assertEquals(
            mapOf(1 to "https://image.tmdb.org/t/p/w500/episode-one.jpg"),
            images,
        )
    }

    @Test
    fun confirmsAnimeOnlyWithAnimationAndJapaneseOriginEvidence() {
        val japaneseAnimation = TmdbTvShow(
            id = 1,
            originalLanguage = "ja",
            genreIds = listOf(16),
        )
        val japaneseDrama = TmdbTvShow(
            id = 2,
            originalLanguage = "ja",
            genreIds = listOf(18),
        )
        val nonJapaneseAnimation = TmdbTvShow(
            id = 3,
            originalLanguage = "en",
            originCountry = listOf("US"),
            genreIds = listOf(16),
        )

        assertEquals(true, japaneseAnimation.isConfirmedAnime())
        assertEquals(false, japaneseDrama.isConfirmedAnime())
        assertEquals(false, nonJapaneseAnimation.isConfirmedAnime())
    }

    @Test
    fun parsesEpisodeTitleSynopsisThumbnailAndRuntime() {
        val episodes = parseTmdbEpisodeMetadata(
            """
            {
              "episodes": [{
                "episode_number": 2,
                "name": "The Next Step",
                "overview": "A short episode summary.",
                "still_path": "/episode-two.jpg",
                "runtime": 23
              }]
            }
            """.trimIndent(),
        )

        assertEquals(
            TmdbEpisodeMetadata(
                number = 2,
                title = "The Next Step",
                synopsis = "A short episode summary.",
                thumbnailUrl = "https://image.tmdb.org/t/p/w500/episode-two.jpg",
                durationMinutes = 23,
            ),
            episodes[2],
        )
    }
}
