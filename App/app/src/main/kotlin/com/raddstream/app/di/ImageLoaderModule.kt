package com.raddstream.app.di

import android.content.Context
import android.os.StatFs
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.raddstream.app.brand.Brand
import com.raddstream.app.images.WsrvFallbackInterceptor
import java.util.concurrent.TimeUnit
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okio.Path.Companion.toPath

/**
 * Feel-instant S9 — Coil tuning: the image loader's caches, made explicit.
 *
 * Until the S9 slice the app ran Coil's defaults, which happened to be
 * close to the spec's numbers — memory 25% of the heap, disk 2% of storage
 * clamped to [10 MB, 250 MB] — but nothing pinned them, so a Coil upgrade
 * or a different device's storage size could quietly move either. The
 * numbers below are the same ones the spec asked for, now deliberate:
 *
 * - memory: a FIXED per-tier cap ([imageMemoryCacheBytes]), never a
 *   percent of heap — 15% of a largeHeap MID phone held 60-90 MB of
 *   posters while Detail sat composed under the player (P0 RAM).
 * - disk: a flat 128 MB cap ([IMAGE_DISK_CACHE_MAX_BYTES]), not 2% of
 *   whatever storage the device happens to have free — a phone with a
 *   nearly-full 128 GB disk and one with a fresh 512 GB disk now keep the
 *   same poster budget.
 * - disk reads/writes are explicitly enabled ([CachePolicy.ENABLED]) — the
 *   default today, pinned so a request-level override somewhere cannot
 *   silently turn the disk cache off for the whole app.
 * - crossfade is request-level, not loader-level, in Coil 3.4.0 (speed
 *   audit S-7/P2-9, Dec 2026): [ImageLoader.Builder] has no `crossfade`
 *   method on this version — the first attempt at `.crossfade(true)` here
 *   failed compilation (run 48081821411). Every displayed image already
 *   crossfades via [com.raddstream.app.ui.components.CatalogImage], which
 *   passes 200 ms (0 for reduced motion) on its request, and it is the
 *   app's only Coil image composable — so no image pops. Do not re-add a
 *   loader-level call without first checking the pinned Coil version.
 *
 * The disk directory is Coil's own default (`image_cache` under the app
 * cache dir), named explicitly so the posters already on disk stay cached
 * across this change — a different directory would have wiped the cache
 * and re-fetched every poster on the next cold start.
 *
 * What this does NOT change, deliberately:
 * - The network client stays Coil's own default. The S1-warmed OkHttp
 *   cache belongs to the API client; the image disk cache is Coil's, and
 *   merging the two is a different slice's decision.
 * - Per-tile sizing stays where it already lives: [com.raddstream.app.images.PosterUrlPolicy]
 *   rewrites TMDB `/original/` to the smallest covering width, and
 *   [com.raddstream.app.ui.components.CatalogImage] + the S2 prefetch pass
 *   an explicit `.size(width, width)` on every request — the spec's
 *   "size() resolvers" already exist, verified, not re-added.
 * - Coil 3 (2026-11-23 library bump): the same tuning on coil3
 *   imports; network images now ride coil-network-okhttp (declared in
 *   the version catalog, auto-registered via service loader).
 *
 * What the wsrv slice adds (2026-11-20): the loader carries
 * [WsrvFallbackInterceptor] — poster loads go to the wsrv.nl resize
 * proxy first, and a failed proxy fetch retries once with the direct
 * URL. The interceptor is the whole fallback; nothing else in this
 * module knows about the proxy.
 */
@Module
@InstallIn(SingletonComponent::class)
object ImageLoaderModule {

    /**
     * Memory cache: fixed cap by RAM tier (LOW 24 / MID 32 / HIGH
     * 48 MB, owned by [com.raddstream.app.player.DeviceTier]).
     * Light-phone budget (28 Dec 2026 Limrun Build 5103: RAM
     * 0.92-1.3 GB, heaviness 82/100) — posters re-decode cheaply
     * from the disk cache, RAM does not come back on a 3-4 GB
     * phone, and a percent-of-heap cap grows exactly when
     * largeHeap makes the heap look bigger than the phone is.
     * The loader is a singleton built before playback, so the cap
     * is fixed for the process; that bound is what keeps posters
     * from competing with the player while it plays.
     */
    fun imageMemoryCacheBytes(tier: com.raddstream.app.player.RamTier): Long =
        com.raddstream.app.player.DeviceTier.defaults(tier).posterMemoryCapBytes

    /**
     * Disk cache: a flat 128 MB cap. Poster, backdrop and cast art
     * is immutable per URL, but the old 512 MB cap measured 373 MB
     * of cache inside a 575 MB total install on Limrun Build 5103
     * (28 Dec 2026) — too heavy for the phones this app serves.
     * 128 MB still holds thousands of posters; Coil evicts
     * least-recently-used past the cap.
     */
    const val IMAGE_DISK_CACHE_MAX_BYTES = 192L * 1024 * 1024

    /**
     * Poster disk budget by free space: a nearly-full phone keeps a
     * smaller art cache instead of fighting downloads for storage.
     * Never above the flat 128 MB cap; unknown free space gets 96 MB.
     */
    fun imageDiskCacheBytes(availableBytes: Long): Long = when {
        availableBytes < 0L -> 128L * 1024 * 1024
        availableBytes < 2L * 1024 * 1024 * 1024 -> 64L * 1024 * 1024
        availableBytes < 8L * 1024 * 1024 * 1024 -> 128L * 1024 * 1024
        else -> IMAGE_DISK_CACHE_MAX_BYTES
    }

    /** Coil's default disk-cache directory, named so it survives this change. */
    const val IMAGE_DISK_CACHE_DIR_NAME = "image_cache"

    @Provides
    @Singleton
    fun provideImageLoader(@ApplicationContext context: Context): ImageLoader =
        buildImageLoader(context)

    /**
     * The loader itself, as a plain function so a test can build one
     * without Hilt — the numbers it pins are the module's, and the test
     * should assert on them, not on the DI wiring alone.
     */
    fun buildImageLoader(context: Context): ImageLoader {
        migrateLegacyImageCache(context)
        return ImageLoader.Builder(context)
            .memoryCache {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                val total = am?.let { android.app.ActivityManager.MemoryInfo().also(it::getMemoryInfo).totalMem } ?: 0L
                val tier = com.raddstream.app.player.DeviceTier.tier(
                    total, am?.isLowRamDevice == true, android.os.Build.VERSION.SDK_INT,
                    // Same 32-bit process cap as playback (DeviceTier):
                    // posters must not take the HIGH 48 MB cap in a
                    // 32-bit process just because total RAM is high.
                    is64BitProcess = android.os.Process.is64Bit(),
                )
                MemoryCache.Builder()
                    .maxSizeBytes(imageMemoryCacheBytes(tier))
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    // Lane4: filesDir, not cacheDir — Android may purge
                    // cacheDir under storage pressure, which silently
                    // re-fetched every poster/backdrop/cast photo.
                    // filesDir survives until the user clears app data.
                    .directory(context.filesDir.resolve(IMAGE_DISK_CACHE_DIR_NAME).absolutePath.toPath())
                    .maxSizeBytes(
                        imageDiskCacheBytes(
                            runCatching {
                                StatFs(context.filesDir.absolutePath).availableBytes
                            }.getOrDefault(-1L),
                        ),
                    )
                    .build()
            }
            .diskCachePolicy(CachePolicy.ENABLED)
            .components {
                // Cast photos: Wikimedia 403s Coil's default OkHttp
                // user-agent, so every Wikipedia face fell back to
                // initials (APK4397 Stranger/Dhurandhar). Send the
                // app's own UA on image fetches.
                add(OkHttpNetworkFetcherFactory(callFactory = {
                    OkHttpClient.Builder()
                        // Perf lane E: nearly every poster rides ONE
                        // host (wsrv.nl proxy, else image.tmdb.org), so
                        // OkHttp's default per-host cap (5) serialised
                        // a home screen of tiles + 32 prefetches into
                        // batches. Same fix the media/download clients
                        // already carry: raise the per-host cap.
                        // Explicit timeouts: default read (10 s) killed
                        // slow-proxy posters into the retry loop.
                        // Slow-SIM: 12 parallel fetches on one weak
                        // link means none finishes; 8 per host lets
                        // visible tiles land first. Shorter read
                        // timeout so a dead wsrv proxy falls back to
                        // the direct URL in ~12 s, not ~20 s.
                        .dispatcher(Dispatcher().apply {
                            maxRequests = 6
                            maxRequestsPerHost = 4
                        })
                        .connectTimeout(8, TimeUnit.SECONDS)
                        .readTimeout(12, TimeUnit.SECONDS)
                        .writeTimeout(8, TimeUnit.SECONDS)
                        .apply {
                            com.raddstream.app.network.diagnosticsTimingInterceptor("image")
                                ?.let { addInterceptor(it) }
                        }
                        .addInterceptor { chain ->
                            chain.proceed(
                                chain.request().newBuilder()
                                    .header("User-Agent", Brand.userAgent)
                                    .build(),
                            )
                        }
                        .build()
                }))
                add(WsrvFallbackInterceptor())
                // Lane4 cache-forever: 512MB filesDir disk cache above;
                // Coil 3.4 fetcher has no respectCacheHeaders knob, so
                // no header override is claimed here.
            }
            .build()
    }

    /**
     * One-time move of the pre-Lane4 cacheDir image cache into
     * filesDir, so the forever cache starts warm instead of
     * re-fetching every poster once. Best-effort: any failure just
     * means a cold (but still forever) cache. Runs only while the
     * new directory does not exist yet.
     */
    private fun migrateLegacyImageCache(context: Context) {
        runCatching {
            val legacy = context.cacheDir.resolve(IMAGE_DISK_CACHE_DIR_NAME)
            val target = context.filesDir.resolve(IMAGE_DISK_CACHE_DIR_NAME)
            if (!target.exists() && legacy.isDirectory) {
                // Startup: never copy a 512MB cache on main thread.
                // Rename is instant; if it fails, start cold.
                legacy.renameTo(target)
            }
        }
    }
}
