package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlowNeverStopPolicyTest {
    @Test fun missingEpisodeSkipsToNextAvailable() {
        assertEquals(3, FlowNeverStopPolicy.nextAvailableEpisode(1, listOf(1, 3, 4)))
        assertEquals("E2 unavailable — playing E3", FlowNeverStopPolicy.episodeSkipNotice(1, 3))
        assertNull(FlowNeverStopPolicy.nextAvailableEpisode(8, listOf(1, 2)))
        assertEquals(5, FlowNeverStopPolicy.previousAvailableEpisode(7, listOf(5, 7)))
    }

    @Test fun missingQualityStepsDownThenUp() {
        assertEquals("720p", FlowNeverStopPolicy.qualityChoice("1080p", listOf("720p", "540p")))
        assertEquals("1080p", FlowNeverStopPolicy.qualityChoice("720p", listOf("1080p")))
    }

    @Test fun missingLanguageUsesFallbackThenAny() {
        assertEquals("Urdu", FlowNeverStopPolicy.languageChoice("Hindi", listOf("Urdu", "English"), listOf("English", "Urdu")))
        assertEquals("English", FlowNeverStopPolicy.languageChoice("Hindi", listOf("Urdu"), listOf("English")))
        assertEquals(
            "Hindi audio not available, playing English",
            FlowNeverStopPolicy.languageNotice("Hindi", "English", "audio"),
        )
        assertNull(FlowNeverStopPolicy.languageNotice("Hindi", "Hindi", "audio"))
    }

    @Test fun liveDeadChannelPlaysNextAliveSameGroup() {
        val channels = listOf("Geo" to "news", "DeadNews" to "news", "ARY" to "news", "Music" to "music")
        val chosen = FlowNeverStopPolicy.liveFallback(
            current = channels[1],
            candidates = channels,
            isAlive = { it.first != "DeadNews" && it.first != "Geo" },
            sameGroup = { a, b -> a.second == b.second },
        )
        assertEquals("ARY", chosen?.first)
        assertEquals("DeadNews unavailable — playing ARY", FlowNeverStopPolicy.liveNotice("DeadNews", "ARY"))
    }

    @Test fun deadEndAlwaysHasNextStep() {
        assertEquals("show_cached", FlowNeverStopPolicy.nextStep(false, true, true))
        assertEquals("show_similar", FlowNeverStopPolicy.nextStep(false, false, true))
        assertEquals("show_trending", FlowNeverStopPolicy.nextStep(false, false, false))
    }
}
