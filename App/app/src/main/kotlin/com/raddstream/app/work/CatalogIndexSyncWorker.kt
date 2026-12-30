package com.raddstream.app.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import com.raddstream.app.data.cache.ConnectivityProbe
import com.raddstream.app.data.local.CatalogCardDao
import com.raddstream.app.data.local.CatalogFtsDao
import com.raddstream.app.data.local.CatalogFtsEntity
import com.raddstream.app.data.local.CatalogIndexMetaEntity
import com.raddstream.app.network.ApiProvider
import com.raddstream.app.network.models.Post
import com.raddstream.app.ui.components.prefetchPosterArt
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import javax.inject.Provider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Feel-instant S8: the S3c Phase 2 delta sync — the "search offline" half
 * of preload. Once a day, in the overnight window, it pages the v2
 * trending list (popularity order — the same ranking the FTS index orders
 * by) and lets each page upsert itself into the index through the
 * repository's own `cachePosts`, until the per-run cap, a short page, or a
 * page the server cannot serve. The first 100 titles' posters are warmed
 * through the S2 helper as well, so a title found offline in the morning
 * already has its art on disk (Nov 2026: the index knew the titles, but
 * their posters still downloaded on demand).
 *
 * The verified catalog-index door syncs Room v20 cards first
 * (checksum + atomic swap, old index kept on failure); the legacy loop
 * runs only when that door could not serve, capped on metered data —
 * see [legacySyncBudget]. When the door swapped or confirmed the index
 * current, FTS is rebuilt/confirmed from the local cards with no paging.
 *
 * A failure never retries: the next day covers it — the same rule
 * [com.raddstream.app.data.cache.CacheSweepWorker] follows, because a
 * sync that arrives a day late is still true, and a retry storm on a
 * flaky evening helps nobody. Partial progress is banked, never lost: a
 * run that stops halfway leaves its pages in the index.
 */
@HiltWorker
class CatalogIndexSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val catalog: CatalogPreloadCatalog,
    private val apiProvider: Provider<ApiProvider>,
    private val cardDaoProvider: Provider<CatalogCardDao>,
    private val ftsDaoProvider: Provider<CatalogFtsDao>,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordBackground("catalog-index-sync", "start", detail = "attempt=$runAttemptCount")
        try {
            // Verified catalog-index door first; legacy FTS loop stays until
            // Search reads catalog_cards, so offline search never regresses.
            val outcome = syncCatalogIndexDoor(apiProvider.get().current(), cardDaoProvider.get())
            android.util.Log.i("CatalogIndexSync", "outcome=$outcome")
            val metered = ConnectivityProbe.isMetered(applicationContext)
            // Search reads FTS: rebuild it from the verified cards
            // whenever the cards' generation is not the one FTS was
            // last rebuilt from — a fresh swap, or an earlier rebuild
            // that failed after the swap committed (the next run then
            // answers NoOp and would otherwise leave FTS stale/empty
            // forever). Local Room work only, no network.
            runCatching {
                val cardDao = cardDaoProvider.get()
                val generation = cardDao.meta("generation")
                if (!generation.isNullOrBlank() &&
                    cardDao.meta("fts_generation") != generation
                ) {
                    val cards = cardDao.allOrdered()
                    if (cards.isNotEmpty()) {
                        ftsDaoProvider.get().replaceAll(
                            cards.map {
                                CatalogFtsEntity(it.title, it.year, it.type, it.posterUrl, it.popularity)
                            },
                        )
                        cardDao.putMeta(CatalogIndexMetaEntity("fts_generation", generation))
                        android.util.Log.i("CatalogIndexSync", "ftsRebuilt=${cards.size}")
                    }
                }
            }
            if (outcome is CatalogIndexSyncOutcome.Swapped && !metered) {
                // 100 posters ≈ 3–6 MB: never on metered data.
                runCatching { prefetchPosterArt(applicationContext, cardDaoProvider.get().topPosterUrls(100)) }
                    .onFailure {
                        com.raddstream.app.diagnostics.DiagnosticsBus
                            .recordBackground("catalog-index-posters", "error", it)
                    }
            }
            val budget = legacySyncBudget(outcome, metered)
            if (budget.maxTitles > 0) {
                syncCatalogIndex(
                    catalog,
                    maxTitles = budget.maxTitles,
                    posterWarmMax = budget.posterWarmMax,
                    prefetchPosters = { urls -> prefetchPosterArt(applicationContext, urls) },
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // No retry storm: tomorrow's run covers it.
            com.raddstream.app.diagnostics.DiagnosticsBus
                .recordBackground("catalog-index-sync", "error", e)
        }
        com.raddstream.app.diagnostics.DiagnosticsBus.recordBackground("catalog-index-sync", "finish")
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "catalog-index-sync"

        /** Daily, in the overnight window — see [catalogPreloadConstraints]. */
        fun request() = PeriodicWorkRequestBuilder<CatalogIndexSyncWorker>(1, TimeUnit.DAYS)
            .setConstraints(catalogPreloadConstraints())
            .build()

        const val LAUNCH_UNIQUE_NAME = "catalog-index-sync-launch"

        /**
         * Launch sync: any network (Wi-Fi or mobile data), battery and
         * storage not low. First install must not wait for overnight
         * charging — local search is a core fast feature. Manifest
         * check is tiny; snapshot only when generation changed. The
         * legacy paging fallback is skipped when the door served and
         * capped on metered data ([legacySyncBudget]), so a cold
         * start on mobile data never walks 250 catalog pages.
         */
        fun launchRequest() = OneTimeWorkRequestBuilder<CatalogIndexSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .build()
    }
}

/**
 * The sync itself, free of the worker so a test can run it against a fake
 * catalog: page the trending list until [maxTitles] titles are banked, a
 * short page, or a page the server cannot serve. Returns the titles banked
 * this run.
 *
 * The first [posterWarmMax] banked titles' posters are handed to
 * [prefetchPosters] once, at the end, in popularity order — the run's
 * hottest titles, so their art is on disk before the morning. A run that
 * stops halfway still warms what it banked; a run that banks nothing
 * warms nothing.
 *
 * A v2 that answers null on the first page means an old server: the run
 * falls back to the v1 trending list, page-numbered, for the whole run. A
 * v2 that dies mid-run stops the run instead of switching mid-stream — a
 * switch would re-seed from the top and duplicate the pages already
 * banked, and tomorrow's run covers the rest. A short page is the last one
 * on both paths: v2 says so through `hasMore`/cursor, v1 through the page
 * coming back short.
 */
suspend fun syncCatalogIndex(
    catalog: CatalogPreloadCatalog,
    maxTitles: Int = SYNC_MAX_TITLES_PER_RUN,
    prefetchPosters: suspend (List<String>) -> Unit = {},
    posterWarmMax: Int = SYNC_POSTER_WARM_MAX,
): Int {
    var banked = 0
    var cursor: String? = null
    var v1Page = 1
    var useV1 = false
    val posterUrls = linkedSetOf<String>()
    while (banked < maxTitles) {
        currentCoroutineContext().ensureActive()
        val posts: List<Post> = runCatching {
            if (useV1) {
                catalog.trendingPostsPage(v1Page, SYNC_PAGE_LIMIT).also { v1Page++ }
            } else {
                val page = catalog.trendingPage(cursor)
                when {
                    page == null && banked == 0 -> {
                        // Old server: the whole run goes v1, page-numbered.
                        useV1 = true
                        catalog.trendingPostsPage(v1Page, SYNC_PAGE_LIMIT).also { v1Page++ }
                    }
                    page == null -> emptyList()
                    else -> {
                        // A null cursor with hasMore true means the server
                        // withheld the cursor: stop after this page.
                        cursor = if (page.hasMore) page.nextCursor else null
                        page.posts
                    }
                }
            }
        }.getOrNull() ?: break
        if (posts.isEmpty()) break
        banked += posts.size
        if (posterUrls.size < posterWarmMax) {
            for (post in posts) {
                if (posterUrls.size >= posterWarmMax) break
                post.posterUrl?.takeIf { it.isNotBlank() }?.let { posterUrls += it }
            }
        }
        val lastPage = if (useV1) posts.size < SYNC_PAGE_LIMIT else cursor == null
        if (lastPage) break
    }
    if (banked > 0) runCatching { catalog.pruneSearchIndex() }
    if (posterUrls.isNotEmpty()) prefetchPosters(posterUrls.toList())
    return banked
}
