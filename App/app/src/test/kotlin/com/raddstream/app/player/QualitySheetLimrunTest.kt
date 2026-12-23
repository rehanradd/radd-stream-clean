package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Limrun: HD selected + 360p playing + Data Saver on; size/proven jargon. */
class QualitySheetLimrunTest {
    @Test fun hdPickPlaying360WithDataSaverLabelsActualOnly() {
        val s = PlayerUiState(qualityAuto = false, qualityBand = "HD",
            playingVideoHeight = 360, dataSaver = true)
        assertEquals("360P", s.qualityChoiceLabel)
    }
    @Test fun autoPlaying360LabelsAutoActual() {
        val s = PlayerUiState(qualityAuto = true, qualityBand = "HD",
            playingVideoHeight = 360, dataSaver = true)
        assertEquals("Auto · 360P", s.qualityChoiceLabel)
    }
    @Test fun unknownSizeOmittedFromDetailLine() {
        val o = QualityOption(band = "480p", title = "480p", streamId = "x",
            playUrl = null, sizeBytes = null, backupHandles = emptyList(),
            playsHere = true, resumable = true, copies = 1, isProviderPage = false)
        assertFalse(o.detailLine.contains("Size unknown"))
        assertFalse(o.detailLine.contains("proven"))
    }
}
