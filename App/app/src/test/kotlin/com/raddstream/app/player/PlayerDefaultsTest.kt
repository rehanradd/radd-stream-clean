package com.raddstream.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Player defaults in Settings (plan §5 step 10, P36): the autoplay-next switch
 * gates the auto-advance, and the default-quality band is a standing decision
 * that outranks Auto's pick but never an explicit tap.
 */
class PlayerDefaultsTest {

    private val nextBundle = NextEpisodeAction.NextBundleRequest(
        workKey = "w1",
        postId = 1,
        season = 1,
        nextEpisode = 2,
        episodeId = null,
    )
    private val inFile = NextEpisodeAction.InFileSeek(
        positionMs = 60_000L,
        nextEpisode = 2,
        fromLearned = false,
    )
    private val rungs = listOf("1080p", "720p", "480p")

    @Test
    fun `autoplay on advances to the next bundle`() {
        assertTrue(shouldAutoAdvance(true, nextBundle))
    }

    @Test
    fun `autoplay off ends on the Next Episode button, no auto-advance`() {
        assertFalse(shouldAutoAdvance(false, nextBundle))
    }

    @Test
    fun `an in-file seek never auto-advances, switch or no switch`() {
        assertFalse(shouldAutoAdvance(true, inFile))
        assertFalse(shouldAutoAdvance(false, inFile))
    }

    @Test
    fun `a movie ending advances nowhere`() {
        assertFalse(shouldAutoAdvance(true, NextEpisodeAction.StopHere))
        assertFalse(shouldAutoAdvance(true, NextEpisodeAction.Unknown))
    }

    @Test
    fun `default band applies when Play was Auto`() {
        assertEquals("720p" to false, resolveStartBand("1080p", true, "720p", rungs))
    }

    @Test
    fun `an explicit tap outranks the default band`() {
        assertEquals("1080p" to false, resolveStartBand("1080p", false, "720p", rungs))
    }

    @Test
    fun `an explicit Auto default keeps Auto's pick`() {
        // Fallback lane: Auto ceiling 720 beside a 720 rung.
        assertEquals("720p" to true, resolveStartBand("1080p", true, "auto", rungs))
    }

    @Test
    fun `a remembered band missing from this ladder falls to the nearest rung`() {
        // Was: dropped back to Auto. The viewer's standing choice is
        // honoured as closely as this title allows — 2160p remembered
        // on a 1080p-topped ladder starts at 1080p, Auto still off.
        assertEquals("1080p" to false, resolveStartBand("1080p", true, "2160p", rungs))
        val decision = resolveStartBandDetailed("720p", true, "2160p", rungs)
        assertEquals(StartBandDecision("1080p", false, StartBandSource.SETTINGS_DEFAULT), decision)
    }

    @Test
    fun `nearest rung is the closest height, tie goes to the lower rung`() {
        assertEquals("1080p", nearestBandOnLadder("2160p", rungs))
        assertEquals("720p", nearestBandOnLadder("720p", rungs))
        // 720 remembered, only 1080/480 offered: 480 is closer.
        assertEquals("480p", nearestBandOnLadder("720p", listOf("1080p", "480p")))
        // 900 is equidistant from 720 and 1080: start light.
        assertEquals("720p", nearestBandOnLadder("900p", listOf("1080p", "720p")))
        // Below every rung: the cheapest offered is nearest.
        assertEquals("480p", nearestBandOnLadder("360p", rungs))
        // Unrecognised target or empty ladder: never guessed at.
        assertEquals(null, nearestBandOnLadder("unknown", rungs))
        assertEquals(null, nearestBandOnLadder("720p", emptyList()))
    }

    @Test
    fun `remembered quality below the ladder still starts nearest, not Auto`() {
        assertEquals(
            "720p" to false,
            resolveStartBand(null, true, "480p", listOf("1080p", "720p")),
        )
        // An unrecognised remembered band is still ignored, not guessed.
        assertEquals("720p" to true, resolveStartBand("1080p", true, "unknown", rungs))
    }

    @Test
    fun `RAM tier caps the auto default band, never raises it`() {
        // Low-RAM phone on a fast link: 720p base capped to 480p.
        assertEquals("480p", ramTierAutoDefaultBand("720p", RamTier.LOW))
        assertEquals("480p", ramTierAutoDefaultBand("1080p", RamTier.LOW))
        // Slow link already at 480p stays; MID/HIGH keep the base.
        assertEquals("480p", ramTierAutoDefaultBand("480p", RamTier.LOW))
        assertEquals("720p", ramTierAutoDefaultBand("720p", RamTier.MID))
        assertEquals("720p", ramTierAutoDefaultBand("720p", RamTier.HIGH))
        // A base below the ceiling is never raised to it.
        assertEquals("480p", ramTierAutoDefaultBand("480p", RamTier.HIGH))
        // Unknown base passes through unchanged.
        assertEquals("unknown", ramTierAutoDefaultBand("unknown", RamTier.LOW))
    }

    @Test
    fun `no staged band falls back to the default, then the cheapest rung`() {
        assertEquals("720p" to false, resolveStartBand(null, true, "720p", rungs))
        // G5 (9 Dec 2026): the last resort is the cheapest rung, not the
        // server's best-first order — a phone must not start at 1080p just
        // because the server listed it first.
        assertEquals("480p" to true, resolveStartBand(null, true, "auto", rungs))
    }

    // ── 480p default start (owner order 07:01 PKT 16 Nov) ───────────────────

    @Test
    fun `no saved default starts at 480p with Auto on`() {
        assertEquals("480p" to true, resolveStartBand(null, true, "auto", rungs, defaultBandSet = false))
        assertEquals("480p" to true, resolveStartBand(null, true, "", rungs, defaultBandSet = false))
    }

    @Test
    fun `480p start keeps Auto on on a taller ladder`() {
        assertEquals(
            "480p" to true,
            resolveStartBand(
                null, true, "auto",
                listOf("2160p", "1080p", "720p", "480p"), defaultBandSet = false,
            ),
        )
    }

    @Test
    fun `a start band missing from this ladder falls back to 480p with Auto on`() {
        // The production case is a tapped rung the quality gate filtered out of
        // the ladder before this ran: Auto climbs only within the allowed rungs,
        // since the director is armed on the filtered list.
        assertEquals(
            "480p" to true,
            resolveStartBand("1080p", false, "auto", listOf("720p", "480p"), defaultBandSet = false),
        )
    }

    @Test
    fun `no saved default and no 480p rung falls back to the cheapest rung`() {
        // G5 (9 Dec 2026): was "1080p" — the server's best-first order.
        // The last resort starts light and lets Auto climb on evidence.
        assertEquals(
            "720p" to true,
            resolveStartBand(null, true, "auto", listOf("1080p", "720p"), defaultBandSet = false),
        )
    }

    @Test
    fun `no saved default never overrides an explicit tap`() {
        assertEquals("720p" to false, resolveStartBand("720p", false, "auto", rungs, defaultBandSet = false))
    }

    @Test
    fun `a saved default still wins over the 480p start`() {
        assertEquals("720p" to false, resolveStartBand(null, true, "720p", rungs, defaultBandSet = false))
    }

    // ── Auto default (8 Dec 2026): phone 720p, tablet 1080p, slow 480p ──

    @Test
    fun `the auto default outranks the server's best rung when no viewer default is set`() {
        // The staged band on an Auto play is the server's best rung, not a
        // viewer choice — the auto default replaces it as the start.
        assertEquals(
            "720p" to true,
            resolveStartBand("1080p", true, "auto", rungs, defaultBandSet = false, autoDefaultBand = "720p"),
        )
        // Fallback lane: supplied auto default caps at 720 too.
        assertEquals(
            "720p" to true,
            resolveStartBand("1080p", true, "auto", rungs, defaultBandSet = false, autoDefaultBand = "1080p"),
        )
    }

    @Test
    fun `the viewer default wins over the auto default in every case`() {
        assertEquals(
            "720p" to false,
            resolveStartBand("1080p", true, "720p", rungs, defaultBandSet = false, autoDefaultBand = "1080p"),
        )
        assertEquals(
            "720p" to false,
            resolveStartBand(null, true, "720p", rungs, defaultBandSet = true, autoDefaultBand = "1080p"),
        )
        // A viewer who picked "Auto" in Settings chose Auto, not a band:
        // the auto default is what Auto means now.
        assertEquals(
            "720p" to true,
            resolveStartBand("1080p", true, "auto", rungs, defaultBandSet = true, autoDefaultBand = "720p"),
        )
    }

    @Test
    fun `an explicit tap still outranks the auto default`() {
        assertEquals(
            "1080p" to false,
            resolveStartBand("1080p", false, "auto", rungs, defaultBandSet = false, autoDefaultBand = "720p"),
        )
        assertEquals(
            "720p" to false,
            resolveStartBand("720p", false, "auto", rungs, defaultBandSet = false, autoDefaultBand = "1080p"),
        )
    }

    @Test
    fun `an auto default missing from this ladder is ignored, not guessed at`() {
        assertEquals(
            "720p" to true,
            resolveStartBand("720p", true, "auto", listOf("720p", "480p"), defaultBandSet = false, autoDefaultBand = "1080p"),
        )
        assertEquals(
            "480p" to true,
            resolveStartBand(null, true, "auto", rungs, defaultBandSet = false, autoDefaultBand = "2160p"),
        )
    }

    @Test
    fun `a slow link auto default of 480p is the start, with Auto on`() {
        assertEquals(
            "480p" to true,
            resolveStartBand("1080p", true, "auto", rungs, defaultBandSet = false, autoDefaultBand = "480p"),
        )
    }

    // ── A1 (9 Dec 2026): a manual rung pick pins the in-manifest variant ──

    @Test
    fun `a manual pick pins the variant at the band height`() {
        // The ladder's own vocabulary maps to its height; the width stays
        // unconstrained — the "p" names the height, and a wider variant at
        // that height is still that band.
        assertEquals(Int.MAX_VALUE to 1080, maxVideoSizeForBand("1080p"))
        assertEquals(Int.MAX_VALUE to 720, maxVideoSizeForBand("720p"))
        assertEquals(Int.MAX_VALUE to 480, maxVideoSizeForBand("480p"))
        assertEquals(Int.MAX_VALUE to 2160, maxVideoSizeForBand("2160p"))
        assertEquals(Int.MAX_VALUE to 480, maxVideoSizeForBand("sd"))
    }

    @Test
    fun `an unrecognised band pins nothing rather than guessing a size`() {
        assertEquals(null, maxVideoSizeForBand("unknown"))
        assertEquals(null, maxVideoSizeForBand(""))
        assertEquals(null, maxVideoSizeForBand(null))
    }

    @Test
    fun `a manual pick writes the cap and re-selecting Auto clears it`() {
        // The decision the ViewModel applies in selectQualityBand: a hand
        // pick installs the cap, Auto installs none — even when a band is
        // still named, so the re-select cannot leave a stale pin behind.
        assertEquals(Int.MAX_VALUE to 1080, manualVideoConstraint(auto = false, band = "1080p"))
        assertEquals(null, manualVideoConstraint(auto = true, band = "1080p"))
        assertEquals(null, manualVideoConstraint(auto = true, band = null))
        assertEquals(null, manualVideoConstraint(auto = false, band = "unknown"))
    }

    @Test
    fun `locked Auto re-arm keeps the category cap, never clears it`() {
        // Quality lock proof: armQualityChoices re-fires on settings /
        // entitlement collects mid-video. Auto there must keep the
        // category-ceiling cap — clearing it (the old
        // manualVideoConstraint(auto=true)=null) freed Media3 ABR
        // inside the manifest until another tracks report.
        assertEquals(Int.MAX_VALUE to 600, lockedVideoConstraint(auto = true, band = "480p"))
        assertEquals(Int.MAX_VALUE to 900, lockedVideoConstraint(auto = true, band = "720p"))
        assertEquals(Int.MAX_VALUE to 1260, lockedVideoConstraint(auto = true, band = "1080p"))
        // Top category: no ceiling above it; the exact variant
        // override pins 2160p when tracks are known.
        assertEquals(null, lockedVideoConstraint(auto = true, band = "2160p"))
        assertEquals(null, lockedVideoConstraint(auto = true, band = "unknown"))
        // A manual band still caps at its exact height.
        assertEquals(Int.MAX_VALUE to 1080, lockedVideoConstraint(auto = false, band = "1080p"))
        assertEquals(Int.MAX_VALUE to 480, lockedVideoConstraint(auto = false, band = "480p"))
    }

    @Test
    fun `locked Auto band pins inside the manifest, unlocked Auto pins nothing`() {
        // Auto chooses once, then locks: the chosen band must pin inside
        // one HLS manifest too, or Media3 ABR ramps under the Auto label.
        assertEquals("480p", lockedAutoPinBand(null, null, true, true, true, "480p"))
        assertEquals(null, lockedAutoPinBand(null, null, true, true, false, "480p"))
        assertEquals(null, lockedAutoPinBand(null, null, false, true, true, "480p"))
        assertEquals(null, lockedAutoPinBand(null, null, true, false, true, "480p"))
        // A hand pick and a refused-band step-down both outrank Auto.
        assertEquals("1080p", lockedAutoPinBand("1080p", "720p", true, true, true, "480p"))
        assertEquals("720p", lockedAutoPinBand(null, "720p", true, true, true, "480p"))
    }

    @Test
    fun `category ceiling caps at the top of the band category`() {
        assertEquals(600, categoryCeilingHeightForBand("480p"))
        assertEquals(600, categoryCeilingHeightForBand("540p"))
        assertEquals(900, categoryCeilingHeightForBand("720p"))
        assertEquals(1260, categoryCeilingHeightForBand("1080p"))
        assertEquals(null, categoryCeilingHeightForBand("2160p"))
        assertEquals(null, categoryCeilingHeightForBand("unknown"))
        assertEquals(null, categoryCeilingHeightForBand(null))
    }

    @Test
    fun `the live variant label names height and bitrate`() {
        assertEquals("1080p · 5.8 Mbps", playingVideoVariantLabel(1080, 5_800_000))
        assertEquals("720p", playingVideoVariantLabel(720, null))
        assertEquals("3.0 Mbps", playingVideoVariantLabel(null, 3_000_000))
        assertEquals(null, playingVideoVariantLabel(null, null))
        assertEquals(null, playingVideoVariantLabel(-1, 0))
    }

    // ── G5 (9 Dec 2026): resolveStartBand is authoritative ────────────
    // The auto default wins over the staged band when Auto is on; the
    // staged band wins only when the staging says it was an explicit tap.

    @Test
    fun `auto on plus phone plus staged 1080p starts at 720p`() {
        // The Play-button path: the winner's print is 1080p, the staging
        // is not Auto and not an explicit tap — the auto default wins.
        val decision = resolveStartBandDetailed(
            stagedStartBand = "1080p",
            stagedAuto = false,
            defaultBand = "auto",
            rungBands = rungs,
            defaultBandSet = false,
            autoDefaultBand = "720p",
            stagedExplicit = false,
        )
        assertEquals(StartBandDecision("720p", true, StartBandSource.AUTO_DEFAULT), decision)
    }

    @Test
    fun `auto on plus a single rung ladder starts at the auto default`() {
        // One rung only: the auto default clamped to it is that rung, and
        // Auto stays on — the server-best rung is not a second opinion.
        val decision = resolveStartBandDetailed(
            stagedStartBand = "1080p",
            stagedAuto = true,
            defaultBand = "auto",
            rungBands = listOf("1080p"),
            defaultBandSet = false,
            autoDefaultBand = "1080p",
            stagedExplicit = false,
        )
        assertEquals(StartBandDecision("1080p", true, StartBandSource.AUTO_DEFAULT), decision)
    }

    @Test
    fun `a viewer tap still wins over the auto default`() {
        // Same staged band and auto default as the Play-button case above
        // — the ONLY difference is the tap, and the tap decides.
        val decision = resolveStartBandDetailed(
            stagedStartBand = "1080p",
            stagedAuto = false,
            defaultBand = "auto",
            rungBands = rungs,
            defaultBandSet = false,
            autoDefaultBand = "720p",
            stagedExplicit = true,
        )
        assertEquals(StartBandDecision("1080p", false, StartBandSource.TAPPED_RUNG), decision)
    }

    @Test
    fun `a settings default wins over a non explicit staged band`() {
        // The staged band is the winner's print, not a viewer choice; the
        // standing default in Settings is one, so it outranks the stage.
        val decision = resolveStartBandDetailed(
            stagedStartBand = "1080p",
            stagedAuto = false,
            defaultBand = "720p",
            rungBands = rungs,
            defaultBandSet = true,
            autoDefaultBand = "720p",
            stagedExplicit = false,
        )
        assertEquals(StartBandDecision("720p", false, StartBandSource.SETTINGS_DEFAULT), decision)
    }

    @Test
    fun `the source names the path that chose the start rung`() {
        assertEquals(
            StartBandSource.SETTINGS_DEFAULT,
            resolveStartBandDetailed("1080p", true, "720p", rungs).source,
        )
        assertEquals(
            StartBandSource.STAGED_BAND,
            resolveStartBandDetailed("720p", true, "auto", rungs).source,
        )
        assertEquals(
            StartBandSource.FALLBACK_480P,
            resolveStartBandDetailed(null, true, "auto", rungs, defaultBandSet = false).source,
        )
        assertEquals(
            StartBandSource.CHEAPEST_RUNG,
            resolveStartBandDetailed(null, true, "auto", listOf("1080p", "720p")).source,
        )
    }

    // ── Session 153: the player waits out the slow resolve ───────────────

    @Test
    fun `the read timeout clears the measured resolve ceiling`() {
        // The redirector's live resolve is 6-12 s measured; a 10 s read
        // timeout fired while the 302 was still being minted, before Media3
        // ever touched the file.
        assertTrue(MEDIA_READ_TIMEOUT_MS > 12_000)
        assertTrue(MEDIA_CONNECT_TIMEOUT_MS < MEDIA_READ_TIMEOUT_MS)
    }

    // ── Native track switch: save only on confirm, revert on failure ──

    @Test
    fun `track switch confirms only when the requested track actually plays`() {
        // Requested row selected: confirmed (this is when it may save).
        assertTrue(
            trackSwitchConfirmed(
                requestedId = "audio-hi", requestedLanguage = "hi",
                actualId = "audio-hi", actualLanguage = "hi",
                requestedStillListed = true, customOverlayLoaded = false,
            ),
        )
        // Previous track still playing while the requested row is
        // listed: NOT confirmed — the switch failed, save nothing.
        assertFalse(
            trackSwitchConfirmed(
                requestedId = "audio-hi", requestedLanguage = "hi",
                actualId = "audio-en", actualLanguage = "en",
                requestedStillListed = true, customOverlayLoaded = false,
            ),
        )
        // Same language on a different row while the requested row is
        // still listed is still the failed switch, not a confirm.
        assertFalse(
            trackSwitchConfirmed(
                requestedId = "audio-hi-51", requestedLanguage = "hi",
                actualId = "audio-hi-stereo", actualLanguage = "hi",
                requestedStillListed = true, customOverlayLoaded = false,
            ),
        )
    }

    @Test
    fun `track switch confirms by language only after the file changed`() {
        // Requested row gone (next episode) and the chosen language
        // is playing there: confirmed, the choice carried over.
        assertTrue(
            trackSwitchConfirmed(
                requestedId = "audio-hi", requestedLanguage = "hin",
                actualId = "ep2-audio-hi", actualLanguage = "hi",
                requestedStillListed = false, customOverlayLoaded = false,
            ),
        )
        assertFalse(
            trackSwitchConfirmed(
                requestedId = "audio-hi", requestedLanguage = "hi",
                actualId = "ep2-audio-ja", actualLanguage = "ja",
                requestedStillListed = false, customOverlayLoaded = false,
            ),
        )
    }

    @Test
    fun `subtitles off confirms only when nothing native or overlay plays`() {
        assertTrue(
            trackSwitchConfirmed(
                requestedId = null, requestedLanguage = "Off",
                actualId = null, actualLanguage = null,
                requestedStillListed = false, customOverlayLoaded = false,
            ),
        )
        assertFalse(
            trackSwitchConfirmed(
                requestedId = null, requestedLanguage = "Off",
                actualId = "sub-en", actualLanguage = "en",
                requestedStillListed = false, customOverlayLoaded = false,
            ),
        )
        assertFalse(
            trackSwitchConfirmed(
                requestedId = null, requestedLanguage = "Off",
                actualId = null, actualLanguage = null,
                requestedStillListed = false, customOverlayLoaded = true,
            ),
        )
    }

    @Test
    fun `failed switch reverts only while it is still the pick in force`() {
        // Failed Hindi pick still the manual language: revert it.
        assertTrue(
            trackSwitchStillCurrent(
                currentSelectedId = "audio-en", currentManualLanguage = "hi",
                requestedId = "audio-hi", requestedLanguage = "hi",
            ),
        )
        // A newer pick superseded it: reverting would clobber that.
        assertFalse(
            trackSwitchStillCurrent(
                currentSelectedId = "audio-ja", currentManualLanguage = "ja",
                requestedId = "audio-hi", requestedLanguage = "hi",
            ),
        )
        // Untagged pick set no language: the checked row decides.
        assertTrue(
            trackSwitchStillCurrent(
                currentSelectedId = "audio-x", currentManualLanguage = "en",
                requestedId = "audio-x", requestedLanguage = null,
            ),
        )
        assertFalse(
            trackSwitchStillCurrent(
                currentSelectedId = "audio-en", currentManualLanguage = "en",
                requestedId = "audio-x", requestedLanguage = null,
            ),
        )
        // Off pick still in force.
        assertTrue(
            trackSwitchStillCurrent(
                currentSelectedId = "sub-en", currentManualLanguage = "Off",
                requestedId = null, requestedLanguage = "Off",
            ),
        )
    }

    @Test
    fun `episode change under confirm window confirms by language not seat`() {
        // Row ids are positional seats (g<group>-t<index>): the Hindi
        // seat picked in E1 exists in E2 holding Japanese, while Hindi
        // plays from another seat. The listed seat must not block the
        // language confirm, and the seat alone must not fake one.
        assertTrue(
            trackSwitchConfirmed(
                requestedId = "g1-t0", requestedLanguage = "hi",
                actualId = "g2-t0", actualLanguage = "hin",
                requestedStillListed = true, customOverlayLoaded = false,
                samePlaybackIdentity = false,
            ),
        )
        assertFalse(
            trackSwitchConfirmed(
                requestedId = "g1-t0", requestedLanguage = "hi",
                actualId = "g1-t0", actualLanguage = "ja",
                requestedStillListed = true, customOverlayLoaded = false,
                samePlaybackIdentity = false,
            ),
        )
        // Untagged pick across an episode change can never confirm by
        // seat: nothing may save from a seat collision.
        assertFalse(
            trackSwitchConfirmed(
                requestedId = "g1-t0", requestedLanguage = null,
                actualId = "g1-t0", actualLanguage = null,
                requestedStillListed = true, customOverlayLoaded = false,
                samePlaybackIdentity = false,
            ),
        )
    }

    @Test
    fun `failed switch never reverts across an episode or file change`() {
        // The pick is still the manual language, but playback moved to
        // the next episode (which may not carry Hindi): reverting
        // would select the old seat in the new file and erase the
        // viewer's choice. Same identity still reverts as before.
        assertFalse(
            trackSwitchStillCurrent(
                currentSelectedId = "g1-t0", currentManualLanguage = "hi",
                requestedId = "g1-t0", requestedLanguage = "hi",
                samePlaybackIdentity = false,
            ),
        )
        assertFalse(
            trackSwitchStillCurrent(
                currentSelectedId = null, currentManualLanguage = "Off",
                requestedId = null, requestedLanguage = "Off",
                samePlaybackIdentity = false,
            ),
        )
        assertTrue(
            trackSwitchStillCurrent(
                currentSelectedId = "g0-t0", currentManualLanguage = "hi",
                requestedId = "g1-t0", requestedLanguage = "hi",
                samePlaybackIdentity = true,
            ),
        )
    }
}
