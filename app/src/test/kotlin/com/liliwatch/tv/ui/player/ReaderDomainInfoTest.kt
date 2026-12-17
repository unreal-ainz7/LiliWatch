package com.liliwatch.tv.ui.player

import com.liliwatch.tv.data.catalog.AnimeSamaPlaybackTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderDomainInfoTest {
    @Test
    fun exposesOnlyTheHostForDirectMedia() {
        val info = readerDomainInfo(
            AnimeSamaPlaybackTarget.Media(
                "https://CDN.Example/video.m3u8?token=private",
            ),
        )

        assertEquals(ReaderDomainInfo("Flux vidéo", "cdn.example"), info)
    }

    @Test
    fun identifiesReaderPagesWithoutExposingTheirPath() {
        val info = readerDomainInfo(
            AnimeSamaPlaybackTarget.ReaderPage("https://player.example/episode/123"),
        )

        assertEquals(ReaderDomainInfo("Lecteur web", "player.example"), info)
    }

    @Test
    fun returnsNoDomainForAnInvalidTarget() {
        assertNull(readerDomainInfo(AnimeSamaPlaybackTarget.ReaderPage("not a url")))
    }
}
