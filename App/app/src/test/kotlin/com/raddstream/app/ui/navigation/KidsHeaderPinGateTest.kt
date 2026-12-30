package com.raddstream.app.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Kids Home header doors (Downloads/Profile): both routes are denied
 * by the kids route gate, so a direct navigate was popped straight
 * back to Home and the taps looked dead. A kids-mode tap must raise
 * the existing exit-PIN gate instead (never dead, never direct), the
 * waiting door may open only once the PIN has turned kids mode off,
 * and non-kids taps open their door exactly as before.
 */
class KidsHeaderPinGateTest {

    @Test
    fun kidsDownloadsTapRaisesPinGateNotDirectNavigation() {
        assertEquals(
            KidsHeaderTap.PinGate(KidsHeaderDoor.Downloads),
            kidsHeaderTap(kidsMode = true, door = KidsHeaderDoor.Downloads),
        )
        // The gate is load-bearing: the route itself stays denied in
        // kids mode, so opening it directly would bounce Home again.
        assertFalse(kidsRouteAllowed(KidsHeaderDoor.Downloads.route))
        assertEquals(Screen.Downloads.route, KidsHeaderDoor.Downloads.route)
    }

    @Test
    fun kidsProfileTapRaisesPinGateNotDirectNavigation() {
        assertEquals(
            KidsHeaderTap.PinGate(KidsHeaderDoor.Profile),
            kidsHeaderTap(kidsMode = true, door = KidsHeaderDoor.Profile),
        )
        assertFalse(kidsRouteAllowed(KidsHeaderDoor.Profile.route))
        assertEquals(Screen.Profile.route, KidsHeaderDoor.Profile.route)
    }

    @Test
    fun nonKidsHeaderTapsOpenDirectlyUnchanged() {
        assertEquals(
            KidsHeaderTap.Open(KidsHeaderDoor.Downloads),
            kidsHeaderTap(kidsMode = false, door = KidsHeaderDoor.Downloads),
        )
        assertEquals(
            KidsHeaderTap.Open(KidsHeaderDoor.Profile),
            kidsHeaderTap(kidsMode = false, door = KidsHeaderDoor.Profile),
        )
    }

    @Test
    fun pendingDoorOpensOnlyAfterPinTurnsKidsModeOff() {
        // Wrong PIN / gate still up: kids mode on, nothing proceeds.
        assertNull(kidsPendingDoor(KidsHeaderDoor.Downloads, kidsMode = true))
        assertNull(kidsPendingDoor(KidsHeaderDoor.Profile, kidsMode = true))
        // Correct PIN: kids mode off, the tapped door proceeds.
        assertEquals(
            KidsHeaderDoor.Downloads,
            kidsPendingDoor(KidsHeaderDoor.Downloads, kidsMode = false),
        )
        assertEquals(
            KidsHeaderDoor.Profile,
            kidsPendingDoor(KidsHeaderDoor.Profile, kidsMode = false),
        )
        // Cancel / plain banner exit clears the pending door, so a
        // later exit opens nothing.
        assertNull(kidsPendingDoor(null, kidsMode = false))
        assertNull(kidsPendingDoor(null, kidsMode = true))
    }
}
