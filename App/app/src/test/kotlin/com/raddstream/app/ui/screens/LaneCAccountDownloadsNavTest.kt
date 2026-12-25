package com.raddstream.app.ui.screens

import com.raddstream.app.ui.navigation.bottomNavLabelMinFontSize
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.viewmodel.DownloadsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane C (25 Dec): account truncated, Downloads empty extras,
 * bottom-nav label floor that could never shrink. */
class LaneCAccountDownloadsNavTest {

    @Test
    fun accountLinesShowRecordedDatesOnly() {
        val lines = profileAccountDetailLines(
            createdAt = 1_700_000_000.0,
            vipUntil = 1_900_000_000.0,
            isVip = true,
        )
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("Member since "))
        assertTrue(lines[1].startsWith("Premium until "))
        // Missing/invalid dates paint nothing, never invented.
        assertTrue(
            profileAccountDetailLines(null, 0.0, isVip = false).isEmpty(),
        )
        assertTrue(
            profileAccountDetailLines(
                Double.NaN, Double.NaN, isVip = true,
            ).isEmpty(),
        )
        // Free account never claims a premium-until date.
        assertEquals(
            1,
            profileAccountDetailLines(
                1_700_000_000.0, 1_900_000_000.0, isVip = false,
            ).size,
        )
    }

    @Test
    fun downloadsEmptyExtrasOnlyWhenTrulyEmptyAndLoaded() {
        assertTrue(
            showDownloadsEmptyExtras(
                DownloadsUiState(isLoading = false),
            ),
        )
        assertFalse(
            showDownloadsEmptyExtras(
                DownloadsUiState(isLoading = true),
            ),
        )
        assertFalse(
            showDownloadsEmptyExtras(
                DownloadsUiState(isLoading = false, loadError = "x"),
            ),
        )
    }

    @Test
    fun navLabelFloorIsBelowStartSizeSoShrinkCanFire() {
        // Start size is 12sp effective; floor must be under it.
        assertTrue(bottomNavLabelMinFontSize(1f).value < brandSp(12).value)
        assertEquals(brandSp(9).value, bottomNavLabelMinFontSize(1f).value, 0.01f)
        assertEquals(
            brandSp(9).value,
            bottomNavLabelMinFontSize(1.6f).value * 1.6f,
            0.01f,
        )
    }
}
