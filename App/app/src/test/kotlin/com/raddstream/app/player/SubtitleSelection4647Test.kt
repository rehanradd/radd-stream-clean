package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4647 Limrun: Detail showed an Urdu subtitle, player showed
 * English captions / Off. Roots: (1) the exact Urdu external file
 * lost to the native chain fallback (Urdu->Hindi->English) because
 * the bundle loader stood down on ANY native Select; (2) an
 * installed override under a disabled text renderer read Off and
 * the same-track shortcut never re-enabled it.
 */
class SubtitleSelection4647Test {

    private fun row(id: String, language: String?, label: String? = null) =
        AudioTrackRow(id, language = language, label = label)

    @Test
    fun urduBundleBeatsNativeEnglishFallback() {
        val native = listOf(row("g0-t0", "en", "English"))
        val bundle = listOf(row("bundle-sub-0", "ur", "Urdu"))
        // The old native decide alone crowns English for Urdu pref...
        assertEquals(
            SubtitleTrackDecision.Select("g0-t0"),
            SubtitleTrackPolicy.decide(native, "Urdu"),
        )
        // ...but across sources the exact Urdu file must win.
        assertTrue(SubtitleTrackPolicy.bundleBeatsNative(native, bundle, "Urdu"))
        assertTrue(SubtitleTrackPolicy.bundleBeatsNative(native, bundle, "urd"))
        assertTrue(SubtitleTrackPolicy.bundleBeatsNative(native, bundle, "ur-PK"))
    }

    @Test
    fun urduBundleBeatsNativeHindiPairButNotNativeUrdu() {
        val bundle = listOf(row("bundle-sub-0", "urd", "Urdu"))
        assertTrue(
            SubtitleTrackPolicy.bundleBeatsNative(
                listOf(row("g0-t0", "hi", "Hindi")), bundle, "Urdu",
            ),
        )
        // Tie: native Urdu owns it, no overlay fetch.
        assertFalse(
            SubtitleTrackPolicy.bundleBeatsNative(
                listOf(row("g0-t0", "ur", "Urdu")), bundle, "Urdu",
            ),
        )
    }

    @Test
    fun hindiBundleBeatsNativeEnglishForUrduPreference() {
        // Chain order across sources, not only exact: Urdu pref,
        // Hindi external (rank 1) beats English native (rank 2).
        assertTrue(
            SubtitleTrackPolicy.bundleBeatsNative(
                listOf(row("g0-t0", "en", "English")),
                listOf(row("bundle-sub-0", "hi", "Hindi")),
                "Urdu",
            ),
        )
        // Mirror: Hindi pref, Urdu bundle beats English native.
        assertTrue(
            SubtitleTrackPolicy.bundleBeatsNative(
                listOf(row("g0-t0", "en", "English")),
                listOf(row("bundle-sub-0", "ur", "Urdu")),
                "Hindi",
            ),
        )
    }

    @Test
    fun englishDefaultStillWinsAndUrduAbsentFallsToEnglish() {
        val native = listOf(row("g0-t0", "ur", "Urdu"), row("g0-t1", "en", "English"))
        // English default: native English selected, bundle Urdu
        // (not in the English chain) never beats it.
        assertEquals(
            SubtitleTrackDecision.Select("g0-t1"),
            SubtitleTrackPolicy.decide(native, "English"),
        )
        assertFalse(
            SubtitleTrackPolicy.bundleBeatsNative(
                native, listOf(row("bundle-sub-0", "ur", "Urdu")), "English",
            ),
        )
        // Urdu pref, Urdu absent everywhere: English fallback stands
        // (APK4643 chain), bundle English does not beat native English.
        assertFalse(
            SubtitleTrackPolicy.bundleBeatsNative(
                listOf(row("g0-t0", "en", "English")),
                listOf(row("bundle-sub-0", "en", "English")),
                "Urdu",
            ),
        )
        // No native rows at all: bundle exact loads.
        assertTrue(
            SubtitleTrackPolicy.bundleBeatsNative(
                emptyList(), listOf(row("bundle-sub-0", "ur", "Urdu")), "Urdu",
            ),
        )
        // Off / Player default: no chain, bundle never auto-loads.
        assertFalse(
            SubtitleTrackPolicy.bundleBeatsNative(
                emptyList(), listOf(row("bundle-sub-0", "ur", "Urdu")), "Off",
            ),
        )
        assertEquals(emptyList<String>(), SubtitleTrackPolicy.chainCodes("Off"))
        assertEquals(listOf("urd", "hin", "eng"), SubtitleTrackPolicy.chainCodes("Urdu"))
        assertEquals(listOf("hin", "urd", "eng"), SubtitleTrackPolicy.chainCodes("hi"))
    }

    @Test
    fun labelOnlyUrduBundleRowRanksExact() {
        // External row with no tag, label names the language.
        assertEquals(
            0,
            SubtitleTrackPolicy.rowChainRank(row("b0", null, "Urdu"), "Urdu"),
        )
        assertTrue(
            SubtitleTrackPolicy.bundleBeatsNative(
                listOf(row("g0-t0", "en", "English")),
                listOf(row("b0", null, "Urdu")),
                "Urdu",
            ),
        )
    }

    @Test
    fun offRendererMismatchForcesWrite() {
        // Disabled renderer + selecting Urdu: must write (re-enable).
        assertTrue(SubtitleTrackPolicy.textRendererMismatch(true, true))
        // Enabled renderer + Off pick: must write (disable).
        assertTrue(SubtitleTrackPolicy.textRendererMismatch(false, false))
        // Settled states: shortcut may skip.
        assertFalse(SubtitleTrackPolicy.textRendererMismatch(false, true))
        assertFalse(SubtitleTrackPolicy.textRendererMismatch(true, false))
    }

    @Test
    fun nativeUrduSelectedForUrduPreferenceOverEnglish() {
        val rows = listOf(
            row("g0-t0", "en", "English").copy(selected = true),
            row("g0-t1", "ur", "Urdu"),
        )
        assertEquals(
            SubtitleTrackDecision.Select("g0-t1"),
            SubtitleTrackPolicy.decide(rows, "Urdu"),
        )
    }
}
