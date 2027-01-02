package com.raddstream.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.raddstream.app.player.AdCadenceState
import com.raddstream.app.player.AdSurface

/**
 * One ad surface's cadence facts, as they survive process death.
 *
 * One row per surface, because the alternative — one row per impression — grows with
 * every ad shown and buys a history nothing reads. The rule only ever needs the last impression
 * and, for the feed card, how many posters have gone by since it.
 *
 * `lastShownAtMs` is wall clock, not uptime: an `elapsedRealtime()` value written before a reboot
 * restarts at zero, which would make every viewer eligible again each time their device restarts.
 * Zero means "never shown", so a fresh install needs no special case.
 */
@Entity(tableName = "ad_cadence")
data class AdCadenceEntity(
    @PrimaryKey val surface: String,
    val lastShownAtMs: Long,
    /** Only the feed card uses this; the other two surfaces keep it at zero. */
    val postersScrolled: Int,
)

@Dao
interface AdCadenceDao {

    @Query("SELECT * FROM ad_cadence")
    suspend fun all(): List<AdCadenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: AdCadenceEntity)

    /**
     * Every stamp and counter, dropped. Called when the operator turns the ad surfaces off, so a
     * throttled viewer is not left throttled by a window nobody is enforcing any more.
     */
    @Query("DELETE FROM ad_cadence")
    suspend fun clear()
}

/**
 * The row<->state bridge, kept pure and total so the persistence contract is testable on a JVM.
 *
 * Room itself cannot be opened here — Robolectric has no native runtime on aarch64, so an
 * in-memory database test would be a test that never runs — which makes this mapping the part
 * worth pinning: a state that silently loses its stamps on the way to disk would look identical
 * on screen and only differ after a process death.
 */
object AdCadenceRows {

    fun toState(rows: List<AdCadenceEntity>, enabled: Boolean): AdCadenceState {
        val bySurface = rows.associateBy { it.surface }
        return AdCadenceState(
            enabled = enabled,
            preRollShownAtMs = bySurface[surfaceKey(AdSurface.PRE_ROLL)]?.lastShownAtMs ?: 0L,
            feedCardShownAtMs = bySurface[surfaceKey(AdSurface.FEED_CARD)]?.lastShownAtMs ?: 0L,
            postersSinceFeedCard = bySurface[surfaceKey(AdSurface.FEED_CARD)]?.postersScrolled ?: 0,
            appOpenShownAtMs = bySurface[surfaceKey(AdSurface.APP_OPEN)]?.lastShownAtMs ?: 0L,
            downloadClickShownAtMs = bySurface[surfaceKey(AdSurface.DOWNLOAD_CLICK)]?.lastShownAtMs ?: 0L,
            downloadStartedShownAtMs = bySurface[surfaceKey(AdSurface.DOWNLOAD_STARTED)]?.lastShownAtMs ?: 0L,
            rewardedDownloadShownAtMs = bySurface[surfaceKey(AdSurface.REWARDED_DOWNLOAD)]?.lastShownAtMs ?: 0L,
            nextEpisodeShownAtMs = bySurface[surfaceKey(AdSurface.NEXT_EPISODE)]?.lastShownAtMs ?: 0L,
            playerPauseShownAtMs = bySurface[surfaceKey(AdSurface.PLAYER_PAUSE)]?.lastShownAtMs ?: 0L,
            // Daily/hourly cap stamps; session count is per-process and
            // deliberately not persisted (a new session starts clean).
            shownAtMs = rows
                .filter { it.surface.startsWith(IMPRESSION_PREFIX) }
                .map { it.lastShownAtMs }
                .filter { it > 0L }
                .sorted(),
            sessionShown = 0,
        )
    }

    /**
     * The rows that describe [state]. A surface that has never shown and counted nothing is
     * written anyway — every surface row, always — so a reader never has to guess whether an absent row
     * means "never" or "not migrated yet".
     */
    fun toRows(state: AdCadenceState): List<AdCadenceEntity> {
        val surfaces = listOf(
            AdCadenceEntity(surfaceKey(AdSurface.PRE_ROLL), state.preRollShownAtMs, 0),
            AdCadenceEntity(surfaceKey(AdSurface.FEED_CARD), state.feedCardShownAtMs, state.postersSinceFeedCard),
            AdCadenceEntity(surfaceKey(AdSurface.APP_OPEN), state.appOpenShownAtMs, 0),
            AdCadenceEntity(surfaceKey(AdSurface.DOWNLOAD_CLICK), state.downloadClickShownAtMs, 0),
            AdCadenceEntity(surfaceKey(AdSurface.DOWNLOAD_STARTED), state.downloadStartedShownAtMs, 0),
            AdCadenceEntity(surfaceKey(AdSurface.REWARDED_DOWNLOAD), state.rewardedDownloadShownAtMs, 0),
            AdCadenceEntity(surfaceKey(AdSurface.NEXT_EPISODE), state.nextEpisodeShownAtMs, 0),
            AdCadenceEntity(surfaceKey(AdSurface.PLAYER_PAUSE), state.playerPauseShownAtMs, 0),
        )
        // Fixed impression slots (daily ceiling) in the same table: no
        // schema change, stale slots overwritten with 0, never growing.
        val stamps = state.shownAtMs.sorted().takeLast(MAX_IMPRESSION_ROWS)
        val impressions = (0 until MAX_IMPRESSION_ROWS).map { i ->
            AdCadenceEntity("$IMPRESSION_PREFIX$i", stamps.getOrElse(i) { 0L }, 0)
        }
        return surfaces + impressions
    }

    private const val IMPRESSION_PREFIX = "IMPRESSION_"
    private const val MAX_IMPRESSION_ROWS = 6

    /** The enum's own name, so renaming a surface is a compile error here rather than a silent key drift. */
    private fun surfaceKey(surface: AdSurface): String = surface.name
}
