package com.raddstream.app.data.cache

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.offline.DownloadManager
import com.raddstream.app.brand.Brand
import com.raddstream.app.http.HeaderAwareHttpDataSourceFactory
import com.raddstream.app.http.MediaHttpDataSource
import com.raddstream.app.http.UrlHeaderRegistry
import com.raddstream.app.player.PlaybackCache
import java.io.File
import java.util.concurrent.Executors

/**
 * The ONE Media3 cache in the app (R5 — the shared streaming cache).
 *
 * One [SimpleCache] instance serves both halves of the offline story:
 *  - the [DownloadManager] writes HLS keeps into it (R3), and
 *  - the player reads through [playbackFactory], so a completed keep plays
 *    offline from the same bytes — no second download of the same segments.
 *
 * Eviction is deliberately [NoOpCacheEvictor]: the cache never evicts on its
 * own, because an LRU evictor cannot tell a user's keep from an opportunistic
 * preview — and a user's downloaded keep must NEVER be evicted. Deletion is
 * owned by the existing sweeper/TTL logic ([CacheCoordinator.cancelTask] and
 * friends remove the Media3 download when the task row goes), and the
 * [StorageGate] ceiling bounds the store at enqueue time. A plain object
 * (not a Hilt binding) because [com.raddstream.app.player.PlaybackService]
 * is a plain MediaSessionService Hilt cannot reach — it reads the same
 * instance through [get], which is exactly the Media3-endorsed pattern.
 *
 * The download cache lives in app-private `filesDir/media_downloads`, never
 * in the public Movies directory: keeps play inside this app only, and the
 * [SimpleCache] folder lock means exactly one owner — this object — ever
 * opens the directory.
 */
@OptIn(UnstableApi::class)
object MediaDownloadCache {

    private const val CACHE_DIR_NAME = "media_downloads"

    /** One HLS keep at a time — the coordinator's own cap (3856 FIFO). */
    private const val MAX_PARALLEL_DOWNLOADS = 1

    /**
     * APK4673 lane E: executor threads are NOT the parallel cap (that is
     * setMaxParallelDownloads above). A 1-thread pool meant one hung
     * segment fetch occupied the only thread and every queued keep
     * starved behind it at 99%/queued forever. Three threads (Media3's
     * own default parallel count) let the manager run its queue and
     * restart machinery while the 1-keep cap still holds.
     */
    private const val DOWNLOAD_EXECUTOR_THREADS = 3

    @Volatile
    private var holder: Holder? = null

    data class Holder(
        val cache: SimpleCache,
        val downloadManager: DownloadManager,
    )

    /** The single holder for this process, created once from the application context. */
    fun get(context: Context): Holder {
        holder?.let { return it }
        return synchronized(this) {
            holder ?: create(context.applicationContext).also { holder = it }
        }
    }

    /**
     * A read-only [CacheDataSource.Factory] over the shared cache, for the
     * player: cache hits serve offline, misses pass through to [upstream],
     * and playback NEVER writes — streaming must not silently populate the
     * download store (R5 rule). Only bytes the [DownloadManager] wrote are
     * ever served from the cache.
     */
    fun playbackFactory(context: Context, upstream: DataSource.Factory): CacheDataSource.Factory {
        val cache = get(context).cache
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheWriteDataSinkFactory(null)
            // Lane B (24 Dec 2026): the inner playback cache already
            // ignores cache errors; this outer read-only layer did not,
            // so one poisoned/corrupt download-store span could fail
            // every stream load of that handle while Live (never in
            // this store) played. A cache must never be the reason a
            // title does not play: fall through to the network.
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    private fun create(appContext: Context): Holder {
        val cacheDir = File(appContext.filesDir, CACHE_DIR_NAME)
        val databaseProvider = StandaloneDatabaseProvider(appContext)
        val cache = SimpleCache(cacheDir, NoOpCacheEvictor(), databaseProvider)
        // Lane B (24 Dec 2026): same OkHttp transport as player/mint/
        // download — see MediaHttpDataSource (15 s / 60 s budgets there).
        val httpFactory = MediaHttpDataSource.factory(Brand.userAgent)
        // G1 (9 Dec 2026): the keep manager's HTTP factory carries the
        // per-URL headers registered for each keep's manifest URL (see
        // HlsKeepDownloader.enqueue) onto the manifest and — via the
        // wrapper's sticky headers — onto its segments. Headers are
        // bound to the keep id at enqueue; when two keeps bound the
        // same URL with different headers the resolver refuses to
        // guess rather than lend one copy's identity to another.
        // A URL with nothing registered fetches exactly as before.
        val headerAwareHttpFactory = HeaderAwareHttpDataSourceFactory(
            delegate = httpFactory,
            resolver = { uri -> UrlHeaderRegistry.shared.resolve(uri.toString()) },
        )
        // Smart reuse: watched segments already in the playback cache
        // are copied into the keep without network (watched 40% ->
        // download only remaining 60%). Read-only sink: misses never
        // write back into playback cache; segment URL identity means
        // a different quality variant never falsely reuses.
        val reuseFactory = CacheDataSource.Factory()
            .setCache(PlaybackCache.get(appContext))
            .setUpstreamDataSourceFactory(headerAwareHttpFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val downloadManager = DownloadManager(
            appContext,
            databaseProvider,
            cache,
            reuseFactory,
            Executors.newFixedThreadPool(DOWNLOAD_EXECUTOR_THREADS),
        )
        // 1.3.1 has no max-parallel constructor argument — the cap is a
        // setter (the default is 3). One keep at a time (3856): the
        // queue is FIFO and its position labels must tell the truth.
        downloadManager.setMaxParallelDownloads(MAX_PARALLEL_DOWNLOADS)
        return Holder(cache, downloadManager)
    }

    // Screenshot pass 3 (30 Nov 2026): 60 s read budget, not 30 s — a
    // cold resolve took 47.16 s live. The budget now lives in
    // MediaHttpDataSource, shared with the player.
}
