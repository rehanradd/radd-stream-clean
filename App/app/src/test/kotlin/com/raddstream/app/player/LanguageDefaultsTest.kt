package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The language defaults (user order 2026-11-06): a stored pick always wins; only a viewer
 * who never chose falls back to their region — and an explicit Off or "Player default" is a
 * stored pick, not a never-chose.
 */
class LanguageDefaultsTest {

    @Test
    fun storedPickBeatsTheRegion() {
        assertEquals("Urdu", LanguageDefaults.effectiveAudioLanguage("Urdu", "desi_dubs"))
        assertEquals("Off", LanguageDefaults.effectiveSubtitleLanguage("Off", "desi_dubs"))
        assertEquals(
            "Player default",
            LanguageDefaults.effectiveAudioLanguage("Player default", "desi_dubs"),
        )
    }

    @Test
    fun blankStoredFallsBackLikeNull() {
        assertEquals("Hindi", LanguageDefaults.effectiveAudioLanguage("  ", "desi_dubs"))
        assertEquals("English", LanguageDefaults.effectiveSubtitleLanguage("", "desi_dubs"))
    }

    @Test
    fun desiDefaultsAreHindiAudioEnglishSubtitles() {
        assertEquals("Hindi", LanguageDefaults.effectiveAudioLanguage(null, "desi_dubs"))
        assertEquals("English", LanguageDefaults.effectiveSubtitleLanguage(null, "desi_dubs"))
        assertEquals("Urdu", LanguageDefaults.effectiveAudioFallback(null, "desi_dubs"))
    }

    @Test
    fun internationalDefaultsAreEnglishAudioNoSubtitleStance() {
        assertEquals("English", LanguageDefaults.effectiveAudioLanguage(null, "international"))
        assertEquals("English", LanguageDefaults.effectiveSubtitleLanguage(null, "international"))
        assertNull(LanguageDefaults.effectiveAudioFallback(null, "international"))
    }

    @Test
    fun eastAsianKeepsOriginalAudioEnglishSubtitles() {
        assertNull(LanguageDefaults.effectiveAudioLanguage(null, "east_asian"))
        assertEquals("English", LanguageDefaults.effectiveSubtitleLanguage(null, "east_asian"))
        assertNull(LanguageDefaults.effectiveAudioFallback(null, "east_asian"))
    }

    @Test
    fun unknownRegionFallsBackToDesi() {
        assertEquals("Hindi", LanguageDefaults.effectiveAudioLanguage(null, "nowhere"))
        assertEquals("English", LanguageDefaults.effectiveSubtitleLanguage(null, "nowhere"))
    }

    @Test
    fun hindiUrduPairFallsBackBothWaysFromTheStoredPick() {
        // Urdu-first on a Hindi-only file, Hindi-first outside the Desi region:
        // the remembered pick carries its pair fallback with it.
        assertEquals("Hindi", LanguageDefaults.effectiveAudioFallback("Urdu", "desi_dubs"))
        assertEquals("Hindi", LanguageDefaults.effectiveAudioFallback("urd", "international"))
        assertEquals("Urdu", LanguageDefaults.effectiveAudioFallback("Hindi", "international"))
        assertEquals("Urdu", LanguageDefaults.effectiveAudioFallback("hi", "east_asian"))
    }

    @Test
    fun explicitNonDesiPickGetsNoUrduFallback() {
        // A stored pick is the whole instruction: no region Urdu may override
        // an explicit English / Tamil / "Player default" choice.
        assertNull(LanguageDefaults.effectiveAudioFallback("English", "desi_dubs"))
        assertNull(LanguageDefaults.effectiveAudioFallback("Tamil", "desi_dubs"))
        assertNull(LanguageDefaults.effectiveAudioFallback("Player default", "desi_dubs"))
    }

    @Test
    fun handPickFallbackComesFromThePickNotTheStoredValue() {
        // The in-session remembered pick: Urdu over stored Hindi must
        // fall back to Hindi, Hindi over stored Urdu to Urdu, and an
        // explicit English/Tamil pick gets no Urdu fallback.
        assertEquals("Hindi", LanguageDefaults.fallbackFor("urd"))
        assertEquals("Urdu", LanguageDefaults.fallbackFor("hi"))
        assertNull(LanguageDefaults.fallbackFor("English"))
        assertNull(LanguageDefaults.fallbackFor("Tamil"))
        assertNull(LanguageDefaults.fallbackFor("Player default"))
        assertNull(LanguageDefaults.fallbackFor(null))

        val hindiOnly = listOf(AudioTrackRow("h", "hin", "Hindi", selected = true))
        assertEquals(
            "h",
            AudioTrackPolicy.pickPreferredForced(
                hindiOnly, "Urdu", LanguageDefaults.fallbackFor("Urdu"),
            ),
        )
        val urduOnly = listOf(AudioTrackRow("u", "urd", "Urdu", selected = true))
        assertEquals(
            "u",
            AudioTrackPolicy.pickPreferredForced(
                urduOnly, "Hindi", LanguageDefaults.fallbackFor("Hindi"),
            ),
        )
        // Explicit English/Tamil is never forced onto Urdu.
        assertNull(
            AudioTrackPolicy.pickPreferredForced(
                urduOnly, "English", LanguageDefaults.fallbackFor("English"),
            ),
        )
        assertNull(
            AudioTrackPolicy.pickPreferredForced(
                urduOnly, "Tamil", LanguageDefaults.fallbackFor("Tamil"),
            ),
        )
    }
}
