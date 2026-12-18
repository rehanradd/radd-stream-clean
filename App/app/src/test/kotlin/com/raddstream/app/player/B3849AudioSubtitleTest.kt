package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3849: generic Audio 1 merge, Japanese pick, subtitle-sync nonsense. */
class B3849AudioSubtitleTest {

    @Test fun genericAudioRowsDoNotMerge() {
        // Global numbering (Audio 1 / Audio 2) keeps untagged rows apart;
        // dedupe by label must keep both.
        val rows = listOf("Audio 1" to true, "Audio 2" to false)
        val kept = dedupeTrackRows(rows, { it.first }, { it.second }, { true })
        assertEquals(2, kept.size)
    }

    @Test fun japaneseIdentityCanonicalAcrossSpellings() {
        val code = AudioTrackMatcher.canonicalLanguageCode("jpn")
        assertEquals(code, AudioTrackMatcher.canonicalLanguageCode("ja"))
        assertEquals(code, AudioTrackMatcher.canonicalLanguageCode("Japanese"))
        assertEquals("Japanese", AudioTrackMatcher.displayAudioName("ja", "audio_0"))
        assertEquals("Japanese", AudioTrackMatcher.displayAudioName(null, "Japanese"))
    }

    @Test fun trackMapperNumbersGloballyAndSyncAlwaysShown() {
        val vm = File("src/main/kotlin/com/raddstream/app/viewmodel/PlayerViewModel.kt").readText()
        assertTrue(vm.contains("var ordinal = 0"))
        assertFalse(vm.contains("\"Audio \${i + 1}\""))
        val sheets = File("src/main/kotlin/com/raddstream/app/ui/screens/PlayerSheets.kt").readText()
        assertTrue(sheets.contains("if (state.hasSubtitles) SheetRow("))
        assertTrue(sheets.contains("SheetRow(label = stringResource(R.string.player_subtitle_sync")) // 3892 sync always
        assertFalse(PlayerUiState().hasSubtitles)
    }
}
