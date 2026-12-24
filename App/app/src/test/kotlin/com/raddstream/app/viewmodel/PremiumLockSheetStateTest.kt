package com.raddstream.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Premium lock sheet state (24 Dec): OFF/VIP never shows a sheet. */
class PremiumLockSheetStateTest {

    @Test fun `master off hides sheet even when locked`() {
        assertNull(
            PremiumLockSheetState.forLock(
                masterEnabled = false, isVip = false,
                premiumForAll = false, locked = true,
                what = "This title",
            ),
        )
    }

    @Test fun `vip and premium for all hide sheet`() {
        assertNull(
            PremiumLockSheetState.forLock(
                masterEnabled = true, isVip = true,
                premiumForAll = false, locked = true,
                what = "This title",
            ),
        )
        assertNull(
            PremiumLockSheetState.forLock(
                masterEnabled = true, isVip = false,
                premiumForAll = true, locked = true,
                what = "This title",
            ),
        )
    }

    @Test fun `unlocked hides sheet`() {
        assertNull(
            PremiumLockSheetState.forLock(
                masterEnabled = true, isVip = false,
                premiumForAll = false, locked = false,
                what = "This title",
            ),
        )
    }

    @Test fun `locked sheet names free options first`() {
        val state = PremiumLockSheetState.forLock(
            masterEnabled = true, isVip = false,
            premiumForAll = false, locked = true,
            what = "Season 2 Episode 5",
            freeOptions = listOf("720p quality", "720p quality", " "),
        )!!
        assertEquals("Premium", state.title)
        assertEquals(listOf("720p quality"), state.freeOptions)
        assertTrue(state.message.contains("Season 2 Episode 5"))
        assertTrue(state.message.contains("watch free"))
        assertTrue(state.showBuy)
        assertTrue(state.showRestore)
    }

    @Test fun `locked sheet without free options still offers premium`() {
        val state = PremiumLockSheetState.forLock(
            masterEnabled = true, isVip = false,
            premiumForAll = false, locked = true,
            what = "This title",
        )!!
        assertTrue(state.freeOptions.isEmpty())
        assertTrue(state.message.contains("Get Premium"))
    }
}
