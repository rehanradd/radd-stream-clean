package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class B3634PlayerLaneCTest {
    @Test fun media3SelectionIsCheckmarkTruth() {
        val rows = listOf(
            AudioTrackRow("hi", "hin", "Hindi", selected = false, supported = true),
            AudioTrackRow("en", "eng", "English", selected = true, supported = true),
        )
        // 3856: actual selection is truth — intent Hindi while English
        // actually plays must check English, never lie Hindi.
        assertEquals("en", reconcileSelectedTrackId("hi", rows))
        // Unsupported intent Media3 can never honour: reported truth.
        val unsupported = rows.map { if (it.id == "hi") it.copy(supported = false) else it }
        assertEquals("en", reconcileSelectedTrackId("hi", unsupported))
        // Stale intent from a previous file: reported truth.
        assertEquals("en", reconcileSelectedTrackId("gone", rows))
        // Off: nothing selected stays null, never re-adopted.
        assertNull(reconcileSelectedTrackId(null, rows.map { it.copy(selected = false) }))
        // Custom overlay is invisible to Media3: intent stands.
        assertEquals("bundle-sub-0", reconcileSelectedTrackId("bundle-sub-0", rows, customOverlayLoaded = true))
    }

    @Test fun forcedPickNamesHindiEvenWhenAnotherTrackPlays() {
        // Signal master: hi(default)/te/ta, no Korean; Hindi must be
        // the forced pick regardless of which row Media3 selected.
        val signal = listOf(
            AudioTrackRow("g1-t0", "hi", "Hindi", selected = false),
            AudioTrackRow("g2-t0", "te", "Telugu", selected = true),
            AudioTrackRow("g3-t0", "ta", "Tamil", selected = false),
        )
        assertEquals("g1-t0", AudioTrackPolicy.pickPreferredForced(signal, "Hindi", "Urdu"))
        // Dragon: hi/en/ja/ta/te with Japanese playing -> Hindi.
        val dragon = listOf(
            AudioTrackRow("a", "hi", "Hindi"), AudioTrackRow("b", "en", "English"),
            AudioTrackRow("c", "ja", "Japanese", selected = true),
            AudioTrackRow("d", "ta", "Tamil"), AudioTrackRow("e", "te", "Telugu"),
        )
        assertEquals("a", AudioTrackPolicy.pickPreferredForced(dragon, "Hindi", "Urdu"))
        // No Hindi/Urdu/English: no forced pick (default only if exists).
        val koreanOnly = listOf(AudioTrackRow("k", "ko", "Korean", selected = true))
        assertNull(AudioTrackPolicy.pickPreferredForced(koreanOnly, "Hindi", "Urdu"))
        // Label is actual language, not muxer label.
        assertEquals("Hindi", AudioTrackMatcher.displayAudioName("hi", "Korean"))
        assertEquals("Japanese", AudioTrackMatcher.displayAudioName("ja", "Hindi"))
    }

    @Test fun dedupeKeepsPlayableHindi() {
        val rows = listOf(
            AudioTrackRow("hi-bad", "hin", "Hindi", supported = false),
            AudioTrackRow("hi-ok", "hin", "Hindi", supported = true),
            AudioTrackRow("en", "eng", "English", supported = true),
        )
        val out = dedupeTrackRows(rows, { it.label ?: "" }, { it.selected }, { it.supported })
        assertEquals(listOf("hi-ok", "en"), out.map { it.id })
    }

    @Test fun volumeSwipeSpans200AndBrightness100() {
        val v = GestureMapper.onVerticalDrag(ScreenZone.LEFT, -800f, 800f, GestureSettings())
        assertTrue(v is DragCommand.VolumeDelta && v.fractionPerSwipe == 2f)
        val b = GestureMapper.onVerticalDrag(ScreenZone.RIGHT, -800f, 800f, GestureSettings())
        assertTrue(b is DragCommand.BrightnessDelta && b.fractionPerSwipe == 1f)
        assertEquals(
            DragCommand.None,
            GestureMapper.onVerticalDrag(ScreenZone.LEFT, -800f, 800f, GestureSettings(lockGestures = true)),
        )
    }

    @Test fun aspectCycleVisitsEveryMode() {
        var mode = AspectMode.FIT
        val seen = mutableListOf<AspectMode>()
        repeat(AspectMode.entries.size) { seen += mode; mode = AspectMode.nextOf(mode) }
        assertEquals(AspectMode.entries.toList(), seen)
        assertEquals(AspectMode.FIT, mode)
    }
}
