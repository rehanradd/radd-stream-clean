package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** Cards redesign (24 Dec 2026): plain data note per quality card. */
class DetailQualityCardNoteTest {
    @Test fun autoNamesNetChange() =
        assertEquals("Changes with your net", qualityCardDataNote("auto", isAuto = true))

    @Test fun lowBandsNameDataSaving() {
        assertEquals("Uses less data", qualityCardDataNote("480p", isAuto = false))
        assertEquals("Uses less data", qualityCardDataNote("360p", isAuto = false))
    }

    @Test fun highBandsNameDataCost() {
        assertEquals("Best picture · uses more data", qualityCardDataNote("1080p", isAuto = false))
        assertEquals("Good picture · good for most phones", qualityCardDataNote("720p", isAuto = false))
    }
}
