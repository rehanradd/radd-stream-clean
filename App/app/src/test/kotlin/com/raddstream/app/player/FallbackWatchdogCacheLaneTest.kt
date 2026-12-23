package com.raddstream.app.player

import com.raddstream.app.data.PlaybackBeacon
import com.raddstream.app.network.models.WireQualityOption
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.recipe.AutoRacePolicy
import com.raddstream.app.player.recipe.RecipePlan
import com.raddstream.app.player.recipe.RecipeRunner
import com.raddstream.app.player.recipe.raceRecipeWaves
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fallback/watchdog/cache lane (24 Dec 2026): Auto ceiling 720 on
 * every path (arm/paint/seed/crown/store/refresh/next), silent
 * fallback timing, cache poisoning fallthrough, watchdog honesty,
 * anonymous beacon fields. Sole above-ceiling copy still plays
 * honestly; manual/settings bands stay exact.
 */
class FallbackWatchdogCacheLaneTest {

    private val rungs = listOf("2160p", "1080p", "720p", "480p")

    @Test fun `resolver caps auto staged and autoDefault at 720 beside allowed rung`() {
        // Staged server winner 1080, no auto default supplied (arm/next).
        val staged = resolveStartBandDetailed(
            stagedStartBand = "1080p", stagedAuto = true, defaultBand = "auto",
            rungBands = rungs, defaultBandSet = true, autoDefaultBand = null,
            stagedExplicit = false,
        )
        assertEquals("720p", staged.band)
        assertTrue(staged.auto)
        // A caller-supplied 1080 auto default (tablet legacy) caps too.
        val supplied = resolveStartBandDetailed(
            stagedStartBand = null, stagedAuto = true, defaultBand = "auto",
            rungBands = rungs, defaultBandSet = true, autoDefaultBand = "1080p",
            stagedExplicit = false,
        )
        assertEquals("720p", supplied.band)
        // resolveStagedStart on Wi-Fi (no Data Saver cap) still caps.
        val wifi = resolveStagedStart(
            stagedStartBand = "2160p", stagedAuto = true, stagedExplicit = false,
            defaultBand = "auto", defaultBandSet = true, autoDefaultBand = null,
            rungBands = rungs, dataSaver = false, onWifi = true,
        )
        assertEquals("720p", wifi.band)
        // Sole above-ceiling ladder: honest fallback, never stranded.
        val sole = resolveStartBandDetailed(
            stagedStartBand = "1080p", stagedAuto = true, defaultBand = "auto",
            rungBands = listOf("2160p", "1080p"), defaultBandSet = true,
            autoDefaultBand = null, stagedExplicit = false,
        )
        assertEquals("1080p", sole.band)
        // Manual tap and Settings default stay exact above ceiling.
        val manual = resolveStartBandDetailed(
            stagedStartBand = "1080p", stagedAuto = false, defaultBand = "auto",
            rungBands = rungs, defaultBandSet = true, autoDefaultBand = null,
            stagedExplicit = true,
        )
        assertEquals("1080p", manual.band)
        assertFalse(manual.auto)
        val settings = resolveStartBandDetailed(
            stagedStartBand = null, stagedAuto = true, defaultBand = "1080p",
            rungBands = rungs, defaultBandSet = true, autoDefaultBand = null,
            stagedExplicit = false,
        )
        assertEquals("1080p", settings.band)
        assertFalse(settings.auto)
    }

    @Test fun `locked auto winner never moves whole video`() {
        val director = AutoQualityDirector()
        val ladder = rungs.map { LadderRung(it, "h-$it") }
        director.configure(ladder, "720p", auto = true)
        director.lock()
        repeat(20) { director.push(50_000_000L, 1_000L, it * 1_000L) }
        assertEquals("720p", director.targetBand())
        assertFalse(director.isEnabled())
    }

    private fun option(band: String, playsHere: Boolean) = QualityOption(
        band = band, title = band, streamId = "h-$band", playUrl = null,
        sizeBytes = null, backupHandles = emptyList(), playsHere = playsHere,
        resumable = false, copies = 1, isProviderPage = false,
    )

    @Test fun `autoOption non playable pointer falls to capped playable rung`() {
        val ladder = LadderForScope(
            options = listOf(
                option("2160p", playsHere = true),
                option("720p", playsHere = false),
                option("480p", playsHere = true),
            ),
            autoBand = "720p",
            downloadOnlyBands = emptyList(),
        )
        assertEquals("480p", ladder.autoOption?.band)
        assertEquals("480p", ladder.effectiveAutoBand)
    }

    @Test fun `race candidates clamp caller cap to 720 and keep lowest above fallback`() {
        val recipe = WireRecipe(
            recipeId = "r1", band = "1080p", protocol = "progressive",
            qualityOptions = listOf("480p", "720p", "1080p", "2160p")
                .map { WireQualityOption(band = it) },
        )
        // Caller passing 1080 (or null) must not race above 720
        // in parallel at all; above-ceiling is sequential fallback.
        for (cap in listOf(1080, null)) {
            val heights = AutoRacePolicy.heights(
                AutoRacePolicy.candidates(listOf(recipe), "480p", maxHeight = cap),
            )
            assertEquals("cap=$cap", listOf(720, 480), heights)
        }
        // Data Saver cap 600: only 480 races.
        val saver = AutoRacePolicy.heights(
            AutoRacePolicy.candidates(listOf(recipe), "480p", maxHeight = 600),
        )
        assertEquals(listOf(480), saver)
        // Sequential fallback names the lowest above-ceiling band.
        val fallback = AutoRacePolicy.aboveCeilingFallback(listOf(recipe), 720)
        assertEquals(listOf(1080), fallback.map { it.height })
        assertEquals(
            listOf(720),
            AutoRacePolicy.aboveCeilingFallback(listOf(recipe), 600).map { it.height },
        )
        // Crown: ready 480 beats ready 1080 fallback.
        val ready480and1080 = listOf(
            AutoRacePolicy.Candidate(recipe, "480p", 480, 0) to "480p",
            AutoRacePolicy.Candidate(recipe, "1080p", 1080, 0) to "1080p",
        )
        assertEquals(
            "480p",
            AutoRacePolicy.crown(ready480and1080, maxHeight = 720)?.first?.band,
        )
    }

    @Test fun `wave keeps initial band over server wave band`() = runBlocking {
        val first = RecipePlan(
            recipes = listOf(WireRecipe(recipeId = "a", band = "480p")),
            band = "480p", hasMoreRecipes = true, totalRecipes = 6,
        )
        val wave = RecipePlan(
            recipes = listOf(WireRecipe(recipeId = "b", band = "1080p")),
            band = "1080p", hasMoreRecipes = false, totalRecipes = 6,
        )
        val outcome = raceRecipeWaves(
            initialPlan = first,
            runner = RecipeRunner(),
            firstAttempt = { RecipeRunner.MintAttempt.AllFailed(emptyList()) },
            fetchNextWave = { wave },
        )
        // Manual/Auto seed band survives wave 2; mint itself may fail
        // in this unit harness, the plan band is the assertion.
        assertEquals("480p", outcome.plan.band)
    }

    @Test fun `mid play watchdog ignores jitter and seek does not instant stall`() {
        val watchdog = MidPlayStallWatchdog()
        watchdog.noteProgress(10_000L, 0L)
        // 1 ms jitter is not progress: stall clock keeps running.
        watchdog.noteProgress(10_001L, 6_000L)
        assertTrue(watchdog.isStalled(12_000L))
        // Real advance clears it.
        watchdog.noteProgress(11_000L, 12_100L)
        assertFalse(watchdog.isStalled(12_200L))
        // Seek in flight: grace expiry alone is not a stall; the
        // stall budget runs from the seek, not the pre-seek frame.
        val seeking = MidPlayStallWatchdog()
        seeking.noteProgress(5_000L, 0L)
        seeking.noteSeek(11_000L)
        assertFalse(seeking.isStalled(16_500L))
        assertTrue(seeking.isStalled(23_500L))
    }

    @Test fun `beacon validation rejects unclosed fields and url stream id`() {
        fun beacon(
            streamId: String = "handle-1", band: String = "720p",
            outcome: String = "played", error: String? = null, net: String = "wifi",
        ) = PlaybackBeacon(
            sid = "sid-1", streamId = streamId, band = band, brBps = 3_000_000L,
            bytesTotal = 10L, loadMsTotal = 10L, ttfbMs = 5L, stalls = 0,
            rebufferMs = 0L, outcome = outcome, error = error, net = net,
        )
        assertTrue(PlaybackBeacon.fromJsonString(beacon().toJsonString()) != null)
        assertNull(PlaybackBeacon.fromJsonString(
            beacon(streamId = "https://host.example/file.mp4?token=x").toJsonString()))
        assertNull(PlaybackBeacon.fromJsonString(
            beacon(outcome = "played at host.example").toJsonString()))
        assertNull(PlaybackBeacon.fromJsonString(
            beacon(error = "403 from host.example").toJsonString()))
        assertNull(PlaybackBeacon.fromJsonString(
            beacon(net = "carrier-name").toJsonString()))
        assertNull(PlaybackBeacon.fromJsonString(
            beacon(band = "720p host.example").toJsonString()))
        // Recorder maps an unclosed error code to unknown, never raw.
        val recorder = PlaybackBeaconRecorder(nowMs = { 0L }, newSid = { "sid-2" })
        recorder.start("handle-1", "720p", 3_000_000L, "wifi")
        recorder.noteError("403 https://host.example/x")
        assertEquals("unknown", recorder.finishCurrent()?.error)
    }

    @Test fun `error actions never show during silent wave`() {
        val wave = PlayerUiState(
            connectionError = "offline", isOffline = true, autoWavePending = true,
        )
        assertFalse(wave.showConnectionActions)
        assertFalse(wave.showOfflineActions)
        val done = PlayerUiState(connectionError = "offline")
        assertTrue(done.showConnectionActions)
        val offline = PlayerUiState(isOffline = true)
        assertTrue(offline.showOfflineActions)
        // Playing/buffering copies never show failure actions.
        assertFalse(PlayerUiState(
            connectionError = "x", isBuffering = true).showConnectionActions)
    }

    @Test fun `cache poison eviction decision is parse before first frame only`() {
        assertTrue(PlaybackCache.shouldEvictPoison(
            errorClass = "parse", beforeFirstFrame = true, localCopy = false))
        assertFalse(PlaybackCache.shouldEvictPoison(
            errorClass = "parse", beforeFirstFrame = false, localCopy = false))
        assertFalse(PlaybackCache.shouldEvictPoison(
            errorClass = "parse", beforeFirstFrame = true, localCopy = true))
        assertFalse(PlaybackCache.shouldEvictPoison(
            errorClass = "network", beforeFirstFrame = true, localCopy = false))
        assertFalse(PlaybackCache.shouldEvictPoison(
            errorClass = "decode", beforeFirstFrame = true, localCopy = false))
    }
}
