package com.raddstream.app.repository

import com.raddstream.app.data.AdViewerFacts
import com.raddstream.app.data.CrashRecorder
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.viewmodel.PremiumLockPolicy

import com.raddstream.app.data.local.FavoriteDao
import com.raddstream.app.data.local.FavoritePost
import com.raddstream.app.data.local.UnavailableWorkDao
import com.raddstream.app.data.local.UnavailableWorkEntity
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.sync.SyncAccountRepository
import com.raddstream.app.sync.SyncAck
import com.raddstream.app.viewmodel.AdultPolicy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The saved list. Local Room is the source of truth — for what My List shows, for what the
 * detail heart reflects, and for what survives a flight mode — exactly as it was before an
 * account existed.
 *
 * The one thing the sync account adds: after a local write that already succeeded, this
 * class also *tries* to tell the server about it, on its own scope, and drops the attempt on
 * the floor if it fails. That ordering is the whole design:
 *
 *  - the local row is inserted or deleted BEFORE any network is touched, so a saved title
 *    cannot be lost to a dead server, and a slow one cannot hold the screen's state hostage;
 *  - the report runs in [scope] rather than in the caller's suspend chain, so a tap answers
 *    in the same number of frames whether or not an account is configured;
 *  - when no key is stored, [SyncAccountRepository] short-circuits every call before it
 *    builds a request, so a signed-out install does the same Room writes it always did and
 *    talks to nobody.
 *
 * Provenance: a report names a work with the server's own minted handle, or not at all
 * ([com.raddstream.app.sync.SyncContract.canNameOnServer]). A title or a row id is never a
 * legal way to point at a work on that surface, and a favorite saved from today's v1 catalog
 * has no handle, so it stays on this device — which is the honest outcome, not a bug to
 * paper over by inventing an identifier.
 */
@Singleton
class FavoritesRepository @Inject constructor(
    private val favoriteDao: FavoriteDao,
    private val unavailableDao: UnavailableWorkDao,
    private val catalogRepository: CatalogRepository,
    private val syncAccountRepository: SyncAccountRepository,
    private val settingsRepository: ServerSettingsRepository,
) {
    /** Bumped when a save is refused by the free My List limit; UI prompts Premium. */
    private val _premiumLimitNotice = MutableStateFlow(0L)
    val premiumLimitNotice: StateFlow<Long> = _premiumLimitNotice.asStateFlow()

    private suspend fun myListLimitReached(newId: Int): Boolean {
        if (favoriteDao.isFavorite(newId).first()) return false
        val design = runCatching {
            settingsRepository.panelControl.first().design
        }.getOrNull() ?: com.raddstream.app.data.AppDesignTokens()
        val ent = syncAccountRepository.entitlement.value
            ?: runCatching {
                settingsRepository.storedEntitlement.first()
            }.getOrNull()
        // One entitlement truth (AdViewerFacts): the trial value in
        // the store is the seconds left WHEN IT WAS READ, so it must
        // count down from its anchor — reading it raw kept an expired
        // trial entitled here forever. vip_until expiry rides the
        // same resolve, so a lapsed membership stops unlocking too.
        val viewer = AdViewerFacts(
            serverVip = ent?.vip == true,
            vipUntilSeconds = ent?.vipUntil ?: 0.0,
            trialStoredSeconds = runCatching {
                settingsRepository.trialSecondsRemaining.first()
            }.getOrDefault(0.0),
            trialRecordedAtMs = runCatching {
                settingsRepository.trialRecordedAtMs.first()
            }.getOrDefault(0L),
            rewardedExpiresAtMs = 0L,
        ).stateAt(System.currentTimeMillis())
        val isVip = viewer.isPremium || viewer.isTrial
        val count = favoriteDao.getAllFavorites().first().size
        val reached = PremiumLockPolicy.myListLimitReached(
            design.premiumEnabled, isVip, design.premiumForAll,
            count, design.premiumFreeMyListLimit)
        if (reached) _premiumLimitNotice.value = System.currentTimeMillis()
        return reached
    }

    /**
     * App-lifetime by design: a favorite report outlives the screen that
     * made the tap. Single-parallelism so reports land in tap order: a
     * remove followed at once by its Undo must reach the server in that
     * order, or the server ends up holding the opposite of the device.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1) + CrashRecorder.coroutineExceptionHandler("favorites"))

    /** Serializes local writes so remove/undo/toggle can never overtake each other. */
    private val writeMutex = Mutex()

    /** Serializes revalidation passes so My List + History opening together never double-probe. */
    private val revalidationMutex = Mutex()

    /**
     * Lane 8 (23 Dec 2026): last answered probe per history-only id, in
     * memory for this process. Saved rows persist their stamp in Room
     * ([FavoritePost.checkedAt]); a watched-but-unsaved title has no row
     * to stamp, so without this every History visit would re-probe it
     * and burn the server token bucket. Process death forgets it — the
     * next visit probes once, bounded, which is the safe direction.
     */
    private val historyCheckedAtMs = mutableMapOf<Int, Long>()

    fun getAllFavorites(): Flow<List<FavoritePost>> = favoriteDao.getAllFavorites()

    fun isFavorite(postId: Int): Flow<Boolean> = favoriteDao.isFavorite(postId)

    /**
     * The ids this device has been refused, as a Flow so a cached surface re-filters itself the
     * moment an answer arrives rather than on the next navigation.
     */
    fun observeRefusedIds(): Flow<Set<Int>> =
        unavailableDao.observeRefusedIds().map { it.toSet() }

    suspend fun addFavorite(post: Post) = writeMutex.withLock {
        if (!myListLimitReached(post.id)) addFavoriteLocked(post)
    }

    private suspend fun addFavoriteLocked(post: Post) {
        favoriteDao.insert(FavoritePost.fromPost(post))
        // The row arrived on a live catalog page, so the server listed it in this very response.
        // Recording that answer is what lets a previously-refused id come back on its own.
        // `flag = null` is measured, not lazy: the public projection sends no `is_18_plus` key at
        // all (see [FavoritePost.is18Plus]), so a saved row's only possible flag answer is "not
        // told". The parameter stays because a caller that ever reads a payload carrying the flag
        // must be able to say so, and because coalescing a null is what protects a stored true.
        recordAnswer(post.id, flag = null, AdultPolicy.ServerAnswer.LISTED)
        report(post.id, post.workRef, removal = false)
    }

    suspend fun addFavorite(detail: PostDetail) = writeMutex.withLock {
        if (!myListLimitReached(detail.id)) addFavoriteLocked(detail)
    }

    private suspend fun addFavoriteLocked(detail: PostDetail) {
        favoriteDao.insert(FavoritePost.fromPostDetail(detail))
        recordAnswer(detail.id, flag = null, AdultPolicy.ServerAnswer.LISTED)
        report(detail.id, detail.workRef, removal = false)
    }

    suspend fun removeFavorite(postId: Int) = writeMutex.withLock { removeFavoriteLocked(postId) }

    private suspend fun removeFavoriteLocked(postId: Int) {
        val row = favoriteDao.findById(postId)
        favoriteDao.deleteById(postId)
        // The handle is read before the row goes away: afterwards there is nothing to name.
        report(postId, row?.workRef, removal = true)
    }

    /**
     * Put a removed row back exactly as it was — same `addedAt`, same
     * fields — so Undo restores the title to the place it was taken from
     * instead of re-inserting it as "just added" at the top of the
     * recently-added order. The insert is REPLACE, so restoring a row
     * that is somehow already there rewrites it with its own values
     * rather than duplicating it. The sync report runs the same as an
     * ordinary save: the row is back on the device, so the server
     * should hear about it again.
     */
    suspend fun restoreFavorite(row: FavoritePost) = writeMutex.withLock {
        // Undo is an add like any other: remove -> save another title
        // up to the free limit -> Undo must not grow the list past it.
        // A row still present (REPLACE of itself) never counts, and a
        // refusal bumps the same premium notice a refused save does.
        if (!myListLimitReached(row.id)) restoreFavoriteLocked(row)
    }

    private suspend fun restoreFavoriteLocked(row: FavoritePost) {
        favoriteDao.insert(row)
        recordAnswer(row.id, flag = null, AdultPolicy.ServerAnswer.LISTED)
        report(row.id, row.workRef, removal = false)
    }

    suspend fun toggleFavorite(detail: PostDetail): Boolean = writeMutex.withLock {
        // Check-and-write atomically: two fast taps toggle twice instead
        // of both reading the same starting state.
        val currentlyFavorite = favoriteDao.isFavorite(detail.id).first()
        if (currentlyFavorite) {
            removeFavoriteLocked(detail.id)
            false
        } else if (myListLimitReached(detail.id)) {
            false
        } else {
            addFavoriteLocked(detail)
            true
        }
    }

    // ── The server's answer about a row this device kept ──────────────────────

    /**
     * Write down what one round-trip established. `LISTED` clears the refusal (a served id may not
     * stay hidden by an older answer), `GONE` records it, and `UNANSWERED` writes nothing at all —
     * not even the stamp, so a row probed during an outage stays due for the next pass instead of
     * going quiet for a TTL on the strength of a request that never reached anybody.
     */
    suspend fun recordAnswer(postId: Int, flag: Boolean?, answer: AdultPolicy.ServerAnswer) {
        when (answer) {
            AdultPolicy.ServerAnswer.LISTED -> {
                unavailableDao.clear(postId)
                favoriteDao.recordAnswer(postId, flag, System.currentTimeMillis())
            }

            AdultPolicy.ServerAnswer.GONE -> {
                favoriteDao.recordAnswer(postId, flag, System.currentTimeMillis())
                unavailableDao.record(
                    UnavailableWorkEntity(
                        postId = postId,
                        refusedAt = System.currentTimeMillis(),
                        reason = UnavailableWorkEntity.REASON_CATALOG,
                    ),
                )
            }

            AdultPolicy.ServerAnswer.UNANSWERED -> Unit
        }
    }

    /** A `/api/v1/stream` refusal about a handle a saved row points at. Same ledger, other door. */
    suspend fun recordStreamRefusal(postId: Int) {
        favoriteDao.findById(postId)?.let { row ->
            favoriteDao.recordAnswer(row.id, row.is18Plus, System.currentTimeMillis())
        }
        unavailableDao.record(
            UnavailableWorkEntity(
                postId = postId,
                refusedAt = System.currentTimeMillis(),
                reason = UnavailableWorkEntity.REASON_STREAM,
            ),
        )
    }

    /**
     * Re-ask the server about the saved rows whose last answer has aged out, and write down what it
     * says. Returns how many rows were actually asked, so a caller can tell a pass that did nothing
     * from one that hid something.
     *
     * The bound is the point: [AdultPolicy.MAX_REVALIDATION_CHECKS_PER_PASS] stalest rows per pass,
     * because this same server puts every request in a token bucket and a screen that walked a
     * hundred-row library on each visit would be throttled by its own compliance check. Rows with
     * no answer yet sort first, so an install upgrading into this build gets checked before one
     * that has been checked for weeks.
     */
    suspend fun revalidateSavedRows(): Int = revalidationMutex.withLock {
        val rows = favoriteDao.favoritesOnce()
        val stale = AdultPolicy.selectForRevalidation(
            rows = rows,
            checkedAtOf = FavoritePost::checkedAt,
            nowMs = System.currentTimeMillis(),
        )
        val missingMeta = rows.filter { it.language.isNullOrBlank() || it.qualityMaxTruth.isNullOrBlank() || it.ratingImdbVotes == null }
        val due = (missingMeta + stale).distinctBy { it.id }.take(AdultPolicy.MAX_REVALIDATION_CHECKS_PER_PASS)
        for (row in due) {
            if (row.language.isNullOrBlank() || row.qualityMaxTruth.isNullOrBlank() || row.ratingImdbVotes == null) {
                runCatching { catalogRepository.getPostDetail(row.id) }.getOrNull()?.let { detail ->
                    val fresh = FavoritePost.fromPostDetail(detail)
                    favoriteDao.insert(fresh.copy(addedAt = row.addedAt, syncedAt = row.syncedAt, is18Plus = row.is18Plus, checkedAt = row.checkedAt, workRef = fresh.workRef ?: row.workRef))
                }
            }
            val probe = catalogRepository.probePost(row.id)
            recordAnswer(
                postId = row.id,
                flag = null,
                answer = AdultPolicy.serverAnswerFor(
                    httpStatus = probe.httpStatus,
                    bodyClaimsSuccess = probe.bodyClaimsSuccess,
                    noAnswer = probe.noAnswer,
                ),
            )
        }
        due.size
    }

    /**
     * Lane 8 (23 Dec 2026): re-ask the server about watched titles, not
     * only saved ones. History filtered by the refusal ledger but
     * nothing ever probed a history-only title, so a title the server
     * stopped serving (proven-only catalog: unproven answers 404)
     * stayed listed in History forever with a dead Detail tap — the
     * proven leak. Same bound/TTL as saved rows; a LISTED answer also
     * clears an old refusal, so a title that becomes proven returns.
     * Negative ids are the v2 work sentinel, not v1 post ids, and
     * [CatalogRepository.probePost] cannot ask about them — skipped,
     * never guessed. UNANSWERED stamps nothing, so an outage retries
     * on the next visit instead of going quiet for a day.
     */
    suspend fun revalidatePostIds(postIds: Collection<Int>): Int =
        revalidationMutex.withLock {
            val nowMs = System.currentTimeMillis()
            val savedCheckedAt = favoriteDao.favoritesOnce()
                .associate { it.id to it.checkedAt }
            val due = historyIdsDueForRevalidation(
                postIds = postIds,
                checkedAtOf = { id ->
                    listOfNotNull(historyCheckedAtMs[id], savedCheckedAt[id])
                        .maxOrNull()
                },
                nowMs = nowMs,
            )
            for (postId in due) {
                val probe = catalogRepository.probePost(postId)
                val answer = AdultPolicy.serverAnswerFor(
                    httpStatus = probe.httpStatus,
                    bodyClaimsSuccess = probe.bodyClaimsSuccess,
                    noAnswer = probe.noAnswer,
                )
                if (answer != AdultPolicy.ServerAnswer.UNANSWERED) {
                    historyCheckedAtMs[postId] = System.currentTimeMillis()
                }
                recordAnswer(postId = postId, flag = null, answer = answer)
            }
            due.size
        }

    /** Best effort, off the caller's thread, after the local write is already durable. */
    private fun report(postId: Int, workRef: String?, removal: Boolean) {
        val ref = workRef?.takeIf { it.isNotBlank() } ?: return
        scope.launch {
            val ack = if (removal) {
                syncAccountRepository.removeRemoteFavorite(ref)
            } else {
                syncAccountRepository.pushFavorite(ref)
            }
            if (ack == SyncAck.WRITTEN && !removal) {
                favoriteDao.markSynced(postId, System.currentTimeMillis())
            }
        }
    }
}

/**
 * Which history ids one pass should probe: distinct positive v1 ids
 * whose last answer has aged out, stalest first, capped by
 * [AdultPolicy.MAX_REVALIDATION_CHECKS_PER_PASS]. Pure, so the
 * bound/TTL/sentinel rules are unit-pinned without a server.
 */
internal fun historyIdsDueForRevalidation(
    postIds: Collection<Int>,
    checkedAtOf: (Int) -> Long?,
    nowMs: Long,
): List<Int> = AdultPolicy.selectForRevalidation(
    rows = postIds.filter { it > 0 }.distinct(),
    checkedAtOf = checkedAtOf,
    nowMs = nowMs,
)
