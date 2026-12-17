package com.liliwatch.tv.ui.search

import androidx.compose.ui.graphics.Color
import com.liliwatch.tv.data.catalog.AnimeSamaSearchEntry
import com.liliwatch.tv.data.search.AnimeCatalogAvailability
import com.liliwatch.tv.data.search.AnimeSearchCandidate
import com.liliwatch.tv.domain.model.Anime
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchScreenCandidateKeyTest {
    @Test
    fun duplicateCatalogEntriesShareOnePresentationKey() {
        val duplicate = candidate(slug = "bleach", animeId = "as:bleach")

        assertEquals(
            listOf("anime-sama:bleach"),
            listOf(duplicate, duplicate).distinctBy(AnimeSearchCandidate::presentationKey)
                .map(AnimeSearchCandidate::presentationKey),
        )
    }

    @Test
    fun differentCatalogSlugsRemainDistinctEvenWhenAnimeIdsMatch() {
        val candidates = listOf(
            candidate(slug = "bleach", animeId = "as:bleach"),
            candidate(slug = "bleach-movie", animeId = "as:bleach"),
        )

        assertEquals(
            listOf("anime-sama:bleach", "anime-sama:bleach-movie"),
            candidates.map(AnimeSearchCandidate::presentationKey),
        )
    }

    private fun candidate(slug: String, animeId: String): AnimeSearchCandidate {
        val entry = AnimeSamaSearchEntry(
            slug = slug,
            title = "Bleach",
            detailUrl = "https://anime-sama.tv/catalogue/$slug/",
            posterUrl = null,
        )
        return AnimeSearchCandidate(
            anime = Anime(
                id = animeId,
                title = "Bleach",
                alternativeTitles = emptyList(),
                synopsis = null,
                genres = emptyList(),
                releaseYear = null,
                accentColor = Color.Blue,
                seasons = emptyList(),
            ),
            availability = AnimeCatalogAvailability.AVAILABLE,
            matchScore = 100,
            catalogEntry = entry,
        )
    }
}
