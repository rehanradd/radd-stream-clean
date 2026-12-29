package com.raddstream.app.player.recipe

import com.raddstream.app.data.CacheGeneration
import com.raddstream.app.data.formatLocalResume
import com.raddstream.app.data.parseLocalResume
import com.raddstream.app.data.parseLocalResumeEvent
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.player.Coverage
import com.raddstream.app.player.EpisodeCoverage
import com.raddstream.app.player.EpisodeOffsets
import com.raddstream.app.player.LearnedOffsetStore
import com.raddstream.app.player.PlayTarget
import com.raddstream.app.player.StartResolution
import com.raddstream.app.player.LadderRung
import com.raddstream.app.player.PlaybackBundle
import com.raddstream.app.player.PlaybackInfo
import com.raddstream.app.player.PlaybackRendition
import com.raddstream.app.player.PrintInfo
import com.raddstream.app.player.SessionInfo
import com.raddstream.app.player.bundleLadderRungs
import com.raddstream.app.player.retargetedToRung
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch C coherence: warm identity, bounded expiry, resume tombstones. */
class BatchCMintExpiryResumeTest {

    @After
    fun tearDown() {
        PrewarmBatchShelf.clear()
        CacheGeneration.current = null
        CacheGeneration.purging.set(false)
    }

    private fun reusable(
        mintedAtMs: Long = 1_000_000L,
        nowMs: Long = 1_030_000L,
        mintTtlSeconds: Long? = 300L,
        inlineTransfer: Boolean = false,
        entryScopeKey: String? = null,
        wantedScopeKey: String? = null,
        winnerAudioLanguages: List<String>? = null,
        winnerAudioTruth: String? = null,
        wantedAudioLanguages: List<String>? = null,
        winnerSubtitleLanguages: List<String>? = null,
        winnerSubtitleTruth: String? = null,
        wantedSubtitleLanguage: String? = null,
        winnerProtocol: String? = null,
        planProtocol: String? = null,
        winnerCopyId: Long? = null,
        planCopyIds: List<Long?>? = null,
    ): Boolean = mintWarmJoinReusable(
        entryReleaseId = 7, entryBand = "480p",
        printReleaseId = 7, planBand = "480p",
        winnerRecipeId = "a", planRecipeIds = listOf("a", "b"),
        mintedAtMs = mintedAtMs, mintTtlSeconds = mintTtlSeconds,
        nowMs = nowMs, inlineTransfer = inlineTransfer,
        exactRecipeId = if (inlineTransfer) "a" else null,
        entryScopeKey = entryScopeKey, wantedScopeKey = wantedScopeKey,
        winnerAudioLanguages = winnerAudioLanguages,
        winnerAudioTruth = winnerAudioTruth,
        wantedAudioLanguages = wantedAudioLanguages,
        winnerSubtitleLanguages = winnerSubtitleLanguages,
        winnerSubtitleTruth = winnerSubtitleTruth,
        wantedSubtitleLanguage = wantedSubtitleLanguage,
        winnerProtocol = winnerProtocol, planProtocol = planProtocol,
        winnerCopyId = winnerCopyId, planCopyIds = planCopyIds,
    )

    @Test
    fun warmKeyNamesScopeAudioSubtitleProtocolCopy() {
        val base = mintWarmKey(
            7, "720p", listOf("a"), scopeKey = "w9/s1e2",
            audioKey = "hin", subtitleKey = "urd",
            protocolCopyKey = "hls/copy:5",
        )
        assertFalse(base == mintWarmKey(
            7, "720p", listOf("a"), scopeKey = "w9/s1e3",
            audioKey = "hin", subtitleKey = "urd",
            protocolCopyKey = "hls/copy:5",
        ))
        assertFalse(base == mintWarmKey(
            7, "720p", listOf("a"), scopeKey = "w9/s1e2",
            audioKey = "eng", subtitleKey = "urd",
            protocolCopyKey = "hls/copy:5",
        ))
        assertFalse(base == mintWarmKey(
            7, "720p", listOf("a"), scopeKey = "w9/s1e2",
            audioKey = "hin", subtitleKey = "eng",
            protocolCopyKey = "hls/copy:5",
        ))
        assertFalse(base == mintWarmKey(
            7, "720p", listOf("a"), scopeKey = "w9/s1e2",
            audioKey = "hin", subtitleKey = "urd",
            protocolCopyKey = "progressive/copy:6",
        ))
        assertEquals("p3/s1e2", mintWarmScopeKey(9L, 3, 1, 2))
        assertEquals("p3/s0e0", mintWarmScopeKey(null, 3, null, null))
        assertEquals("w9/s1e2", mintWarmScopeKey(9L, null, 1, 2))
        assertNull(mintWarmScopeKey(null, null, 1, 2))
    }

    @Test
    fun wrongScopeLanguageNoSubtitleProtocolCopyNeverJoin() {
        assertTrue(reusable())
        assertFalse(reusable(
            entryScopeKey = "w9/s1e2", wantedScopeKey = "w9/s1e3"))
        assertTrue(reusable(
            entryScopeKey = "w9/s1e2", wantedScopeKey = "w9/s1e2"))
        // Wrong-language winner, and proven no audio.
        assertFalse(reusable(
            winnerAudioLanguages = listOf("English"),
            wantedAudioLanguages = listOf("Hindi"),
        ))
        assertFalse(reusable(
            winnerAudioTruth = "proven_none",
            wantedAudioLanguages = listOf("Hindi"),
        ))
        assertTrue(reusable(
            winnerAudioLanguages = listOf("Hindi", "English"),
            wantedAudioLanguages = listOf("hin"),
        ))
        // Unknown audio truth still joins.
        assertTrue(reusable(wantedAudioLanguages = listOf("Hindi")))
        // Proven no subtitles, and proven other-language only.
        assertFalse(reusable(
            winnerSubtitleTruth = "manifest_proven_none",
            wantedSubtitleLanguage = "Urdu",
        ))
        assertFalse(reusable(
            winnerSubtitleLanguages = listOf("French"),
            wantedSubtitleLanguage = "Urdu",
        ))
        // Chain language joins; unknown truth joins.
        assertTrue(reusable(
            winnerSubtitleLanguages = listOf("Hindi"),
            wantedSubtitleLanguage = "Urdu",
        ))
        assertTrue(reusable(wantedSubtitleLanguage = "Urdu"))
        // Subtitles off: proven-none is fine.
        assertTrue(reusable(
            winnerSubtitleTruth = "proven_none",
            wantedSubtitleLanguage = "Off",
        ))
        assertFalse(reusable(
            winnerProtocol = "hls", planProtocol = "progressive"))
        assertFalse(reusable(
            winnerCopyId = 5L, planCopyIds = listOf(6L, 7L)))
        assertTrue(reusable(
            winnerCopyId = 5L, planCopyIds = listOf(5L, 7L)))
    }

    @Test
    fun unknownTtlBoundedAndRollbackNeverFresh() {
        // Inline transfer past the bounded default TTL misses,
        // even with no server TTL named.
        assertFalse(reusable(
            mintTtlSeconds = null, inlineTransfer = true,
            nowMs = 1_000_000L +
                MintedRecipe.DEFAULT_MINT_TTL_SECONDS * 1000L,
        ))
        assertTrue(reusable(
            mintTtlSeconds = null, inlineTransfer = true,
            nowMs = 1_000_000L + 120_000L,
        ))
        // Clock rollback: mint stamped in the future.
        assertFalse(reusable(nowMs = 999_999L))
        assertFalse(reusable(nowMs = 999_999L, inlineTransfer = true))
    }

    @Test
    fun mintedExpiryStampedAndMonotonicAge() {
        val minted = MintedRecipe(
            recipe = WireRecipe(mintTtlSeconds = null),
            fileUrl = "https://cdn.invalid/media",
            headers = emptyMap(),
            mintedAtMs = 1_000_000L,
            mintedAtElapsedMs = 50_000L,
        )
        assertEquals(
            MintedRecipe.DEFAULT_MINT_TTL_SECONDS,
            minted.effectiveTtlSeconds(),
        )
        assertEquals(
            1_000L + MintedRecipe.DEFAULT_MINT_TTL_SECONDS,
            minted.expiresAtEpochSeconds(),
        )
        // Rollback wall clock with no monotonic proof refreshes.
        assertTrue(minted.requiresRefresh(999_000L))
        // Monotonic age decides when both stamps exist, even
        // while the wall clock sits before the mint stamp.
        assertFalse(minted.requiresRefresh(999_000L, 60_000L))
        assertTrue(minted.requiresRefresh(
            999_000L,
            50_000L + MintedRecipe.DEFAULT_MINT_TTL_SECONDS * 1000L,
        ))
    }

    @Test
    fun shelf304RespectsGrantedTtlAndNeverResurrects() {
        val entry = PrewarmBatchShelf.Entry(
            unitId = 11L,
            recipes = listOf(WireRecipe(recipeId = "r1", rank = 1)),
            recommendedRecipeId = "r1",
            hasMoreRecipes = false,
            totalRecipes = 1,
            serverTimeSeconds = 1_000L,
            expiresAtMs = 30_000L,
            grantedTtlMs = 30_000L,
            storedAtMs = 0L,
        )
        PrewarmBatchShelf.put(1L, entry, nowMs = 0L)
        // Caller naming the old hardcoded 120 s cannot extend
        // past the granted 30 s.
        assertEquals(1, PrewarmBatchShelf.refresh(
            listOf(1L), nowMs = 20_000L, ttlMs = 120_000L))
        assertNotNull(PrewarmBatchShelf.get(1L, nowMs = 49_999L))
        assertNull(PrewarmBatchShelf.get(1L, nowMs = 50_000L))
        // Expired entries are not resurrected by a late 304.
        PrewarmBatchShelf.put(2L, entry.copy(
            unitId = 12L, expiresAtMs = 10_000L), nowMs = 0L)
        assertEquals(0, PrewarmBatchShelf.refresh(
            listOf(2L), nowMs = 20_000L))
        assertNull(PrewarmBatchShelf.get(2L, nowMs = 20_000L))
        // Rollback read is not fresh.
        PrewarmBatchShelf.put(3L, entry.copy(
            unitId = 13L, expiresAtMs = 100_000L,
            storedAtMs = 50_000L), nowMs = 50_000L)
        assertNull(PrewarmBatchShelf.get(3L, nowMs = 40_000L))
        // ETag row extends by its granted TTL only.
        PrewarmBatchShelf.putEtag("k", "etag", nowMs = 0L, ttlMs = 30_000L)
        assertTrue(PrewarmBatchShelf.refreshEtag("k", nowMs = 20_000L))
        assertEquals("etag", PrewarmBatchShelf.etagFor("k", 49_999L))
        assertNull(PrewarmBatchShelf.etagFor("k", 50_000L))
    }

    @Test
    fun ladderExpiryCarriedBundleRungRendition() {
        val bundle = PlaybackBundle(
            renditions = listOf(
                PlaybackRendition(
                    rank = 1,
                    print = PrintInfo(resolution = "720p"),
                    playback = PlaybackInfo(
                        playUrl = "https://catalog.example/api/v1/stream?id=h1",
                        streamId = "h1",
                        expiresAt = 2_000L,
                    ),
                ),
            ),
        )
        val rung = bundleLadderRungs(bundle).single()
        assertEquals(2_000L, rung.expiresAtEpochSeconds)
        assertTrue(rung.isExpired(2_000_000L))
        assertFalse(rung.isExpired(1_999_000L))
        val retargeted = bundle.renditions.single()
            .retargetedToRung(rung, "https://cdn.invalid/x")
        assertEquals(2_000L, retargeted.playback.expiresAt)
        val auto = PlaybackBundle.forAutoLadder(
            "Title",
            listOf(LadderRung(
                band = "720p", streamId = "h1",
                expiresAtEpochSeconds = 3_000L,
            )),
        ) { handle -> "https://catalog.example/api/v1/stream?id=$handle" }
        assertEquals(3_000L, auto.renditions.single().playback.expiresAt)
        // Session rollback is stale, never fresh.
        val sessionBundle = PlaybackBundle(
            session = SessionInfo(issuedAt = 2_000L, expiresIn = 600L),
        )
        assertTrue(sessionBundle.isStale(1_999_000L))
        assertFalse(sessionBundle.isStale(2_100_000L))
    }

    @Test
    fun resumeTombstoneAndPackComposition() {
        val tombstone = formatLocalResume(0L, 2_000L)
        assertNull(parseLocalResume(tombstone))
        val event = parseLocalResumeEvent(tombstone)
        assertNotNull(event)
        assertEquals(0L, event!!.positionMs)
        assertEquals(2_000L, event.updatedAtMs)
        // Pack initial offset plus episode-relative resume.
        assertEquals(
            1_500_000L,
            EpisodeOffsets.packResumeStartMs(1_200_000L, 300_000L),
        )
        assertEquals(
            1_200_000L,
            EpisodeOffsets.packResumeStartMs(1_200_000L, null),
        )
        assertEquals(
            0L,
            EpisodeOffsets.packResumeStartMs(-5L, -7L),
        )
    }

    @Test
    fun packInitialStartResolvesOffsetPlusResume() {
        val rendition = PlaybackRendition(
            coverage = Coverage(
                typeWire = "season_pack",
                season = 1,
                episodes = listOf(
                    EpisodeCoverage(number = 1, offsetSeconds = 0),
                    EpisodeCoverage(number = 2, offsetSeconds = 1_200),
                ),
            ),
        )
        val target = PlayTarget(workKey = "w1", season = 1, episode = 2)
        val learned = LearnedOffsetStore()
        fun initial(resumeMs: Long?, overrideMs: Long?) =
            EpisodeOffsets.initialStartMs(
                EpisodeOffsets.resolveStart(
                    rendition, target, learned,
                    episodeRelativeResumeMs =
                        if (overrideMs == null) resumeMs else null,
                ),
                resumeMs = if (overrideMs == null) resumeMs else null,
                overrideMs = overrideMs,
            )
        // First play: episode start inside the pack, not zero.
        assertEquals(1_200_000L, initial(null, null))
        // Episode-relative resume composes onto the offset.
        assertEquals(1_500_000L, initial(300_000L, null))
        // A position banked from the pack file is already
        // file-absolute: never double-add the offset.
        assertEquals(1_500_000L, initial(1_500_000L, null))
        // Start-over lands on this episode, not pack zero.
        assertEquals(1_200_000L, initial(null, 0L))
        // A positive override is an absolute scene position.
        assertNull(initial(null, 900_000L))
        // Unknown offset invents nothing.
        val unknown = PlaybackRendition(
            coverage = Coverage(typeWire = "season_pack", season = 1),
        )
        assertNull(
            EpisodeOffsets.initialStartMs(
                EpisodeOffsets.resolveStart(
                    unknown, target, learned, 300_000L,
                ),
                resumeMs = 300_000L,
                overrideMs = null,
            ),
        )
        assertTrue(
            EpisodeOffsets.resolveStart(
                unknown, target, learned, 300_000L,
            ) is StartResolution.NeedsCalibration,
        )
        // A single-episode file keeps the caller's start.
        val single = PlaybackRendition(
            coverage = Coverage(typeWire = "single_episode", season = 1),
        )
        assertNull(
            EpisodeOffsets.initialStartMs(
                EpisodeOffsets.resolveStart(
                    single, target, learned, 300_000L,
                ),
                resumeMs = 300_000L,
                overrideMs = null,
            ),
        )
    }
}
