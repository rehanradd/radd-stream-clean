package com.raddstream.app.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK4740 lane4: pillarbox wrong aspect, duplicate Resume dialog,
 * telemetry late/main-thread. Policy truth + the one-call-site
 * guards that keep each flaw from returning.
 */
class Apk4740PlayerTelemetryTest {

    @Test fun savedAspectAppliesOnceBeforeBundleOnly() {
        assertTrue(PlayerAuditPolicy.shouldApplySavedAspect(hasBundle = false, alreadyApplied = false))
        // New title installed (FIT reset owns aspect): a re-emitted
        // saved ZOOM/FILL must never stomp it into pillarbox/crop.
        assertFalse(PlayerAuditPolicy.shouldApplySavedAspect(hasBundle = true, alreadyApplied = false))
        assertFalse(PlayerAuditPolicy.shouldApplySavedAspect(hasBundle = false, alreadyApplied = true))
        assertFalse(PlayerAuditPolicy.shouldApplySavedAspect(hasBundle = true, alreadyApplied = true))
    }

    @Test fun beaconFlushIsPromptAndOnlyFailureWaits() {
        assertTrue(PlayerAuditPolicy.beaconFlushDue(1, nowMs = 1_000L, lastFailureMs = 0L))
        assertFalse(PlayerAuditPolicy.beaconFlushDue(0, nowMs = 1_000L, lastFailureMs = 0L))
        assertFalse(PlayerAuditPolicy.beaconFlushDue(1, nowMs = 30_000L, lastFailureMs = 1_000L))
        assertTrue(PlayerAuditPolicy.beaconFlushDue(1, nowMs = 61_000L, lastFailureMs = 1_000L))
    }

    private fun src(path: String) = File("src/main/kotlin/com/raddstream/app/$path").readText()

    @Test fun aspectCollectorIsDistinctAndGuarded() {
        val vm = src("viewmodel/PlayerViewModel.kt")
        assertTrue(vm.contains("aspectMode.distinctUntilChanged()"))
        assertTrue(vm.contains("shouldApplySavedAspect("))
        // New-title FIT reset still present (same copy keeps aspect
        // on quality switch; new scope starts FIT).
        assertTrue(vm.contains("aspect = AspectMode.FIXED_WIDTH"))
    }

    @Test fun oneResumeDialogOneClaimButtonsOnly() {
        val screen = src("ui/screens/PlayerScreen.kt")
        assertEquals(1, Regex("ResumeChip\\(").findAll(screen).count())
        val dialogs = src("ui/screens/PlayerDialogs.kt")
        assertFalse(dialogs.contains("clickableNoRipple(onResume)"))
        val vm = src("viewmodel/PlayerViewModel.kt")
        val resolve = vm.substringAfter("fun resolveResume")
        // Offer claimed/cleared before any loadNow in the function.
        assertTrue(resolve.indexOf("resumeOfferMs = null") in 0 until resolve.indexOf("loadNow("))
    }

    @Test fun bufferingBesideTitleCentreClear() {
        val screen = src("ui/screens/PlayerScreen.kt")
        val pill = screen.substringAfter("APK4740: small pill")
        assertTrue(pill.take(600).contains("Alignment.TopStart"))
        assertFalse(pill.take(600).contains("Alignment.TopCenter"))
    }

    @Test fun beaconRecordOffMainAndFlushPoked() {
        val beacon = src("data/PlaybackBeacon.kt")
        assertTrue(beacon.contains("recordExecutor.execute"))
        assertTrue(beacon.contains("flushTrigger?.invoke()"))
        assertTrue(beacon.contains("@Synchronized"))
        val sync = src("sync/SyncAccountRepository.kt")
        assertTrue(sync.contains("PlaybackBeacons.flushTrigger ="))
        assertTrue(sync.contains("beaconFlushDue("))
        assertFalse(sync.contains("lastBeaconFlushMs"))
    }
}
