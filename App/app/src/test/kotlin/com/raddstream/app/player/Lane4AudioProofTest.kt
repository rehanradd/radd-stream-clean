package com.raddstream.app.player

import com.raddstream.app.network.models.WireTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane4 audio proof: manual-pick truth, fallback order, label truth. */
class Lane4AudioProofTest {

    private fun row(id: String, language: String?, label: String? = null, selected: Boolean = false, supported: Boolean = true) =
        AudioTrackRow(id, language, label, selected, supported)

    @Test
    fun `urdu first falls back hindi then english`() {
        val englishOnly = listOf(row("en", "eng"), row("ja", "jpn"))
        assertEquals("en", AudioTrackPolicy.pickPreferred(englishOnly, "Urdu", "Hindi"))
        val hindiAndEnglish = listOf(row("en", "eng"), row("hi", "hin"))
        assertEquals("hi", AudioTrackPolicy.pickPreferred(hindiAndEnglish, "Urdu", "Hindi"))
    }

    @Test
    fun `player default and off never fall through to fallback`() {
        val tracks = listOf(
            AudioCandidate("ur", language = "urd", label = "Urdu"),
            AudioCandidate("off", language = null, label = "Off"),
        )
        assertNull(AudioTrackMatcher.match(tracks, "Player default", fallback = "Urdu"))
        assertNull(AudioTrackMatcher.match(tracks, "Off", fallback = "Urdu"))
        assertNull(AudioTrackPolicy.pickPreferredForced(
            listOf(row("ur", "urd")), "Player default", "Urdu",
        ))
    }

    @Test
    fun `selected unsupported hindi does not block supported hindi`() {
        val tracks = listOf(
            AudioCandidate("bad", language = "hin", selected = true, supported = false),
            AudioCandidate("good", language = "hi", supported = true),
        )
        assertEquals("good", AudioTrackMatcher.match(tracks, "Hindi", fallback = "Urdu"))
    }

    @Test
    fun `negated label is not a language claim`() {
        val tracks = listOf(
            AudioCandidate("x", language = null, label = "Non-English"),
            AudioCandidate("y", language = null, label = "English"),
        )
        assertEquals("y", AudioTrackMatcher.match(tracks, "English"))
    }

    @Test
    fun `label code extraction is unambiguous only`() {
        assertEquals("eng", AudioTrackMatcher.languageCodeFromLabel("[EN]"))
        assertEquals("jpn", AudioTrackMatcher.languageCodeFromLabel("Multi Audio (Japanese)"))
        assertEquals("hin", AudioTrackMatcher.languageCodeFromLabel("Audio - Hindi"))
        assertEquals("urd", AudioTrackMatcher.languageCodeFromLabel("Urdu Dubbed"))
        assertNull(AudioTrackMatcher.languageCodeFromLabel("Hin/Eng"))
        assertNull(AudioTrackMatcher.languageCodeFromLabel("Commentary"))
        assertNull(AudioTrackMatcher.languageCodeFromLabel("Audio 1"))
    }

    @Test
    fun `manual language fallback derives from manual pick`() {
        assertEquals("Hindi", LanguageDefaults.fallbackFor("Urdu"))
        assertEquals("Urdu", LanguageDefaults.fallbackFor("hi"))
        assertNull(LanguageDefaults.fallbackFor("English"))
        assertNull(LanguageDefaults.fallbackFor("Player default"))
    }

    @Test
    fun `preferred audio proof accepts hi hin and track objects`() {
        fun option(audio: List<String>, tracks: List<WireTrack> = emptyList()) = QualityOption(
            band = "720p", title = "720p", streamId = "h", playUrl = null,
            sizeBytes = null, backupHandles = emptyList(), playsHere = true,
            resumable = false, copies = 1, audioLanguages = audio,
            audioTracks = tracks, isProviderPage = false,
        )
        val wanted = setOf("Hindi", "Urdu")
        assertTrue(carriesPreferredAudio(option(listOf("hi")), wanted))
        assertTrue(carriesPreferredAudio(option(listOf("urd")), wanted))
        assertTrue(carriesPreferredAudio(option(emptyList(), listOf(WireTrack(language = "hin"))), wanted))
        assertFalse(carriesPreferredAudio(option(listOf("eng")), wanted))
        assertFalse(carriesPreferredAudio(option(listOf("unknown")), wanted))
    }
}
