package com.raddstream.app.ui.components

import android.content.Context
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.size.Scale
import com.raddstream.app.brand.Brand
import com.raddstream.app.images.ArtUrlPolicy
import com.raddstream.app.images.ImageSizingPolicy
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.PostDetail
import com.raddstream.app.viewmodel.HomeSection
import com.raddstream.app.viewmodel.TypeGroup
import kotlinx.coroutines.flow.first

/**
 * Feel-instant S2 (Nov 2026): poster-art prefetch for what's on screen and
 * what's next — the generalisation of [prefetchHeroArt], which was the only
 * prefetch in the app.
 *
 * The rule is the hero's rule, unchanged: the request is built exactly like
 * the tile's own ([CatalogImage]) — the same TMDB sizing + wsrv proxy
 * rewrite, the same host allowlist, the same metered gate — so prefetched
 * bytes are the bytes the tile will show, and a metered connection the
 * viewer never granted image loading to fetches nothing. Coil dedupes an
 * in-flight request for the same URL, so this never double-fetches a tile
 * that is already loading. Never throws: a prefetch is an optimisation,
 * and a failed one must leave the screen exactly as it was.
 */

/**
 * Perf (Scope A): the exact decode a prefetch warms, as a pure spec
 * so the display parity is unit-pinnable without Coil.
 *
 * [CatalogImage] decodes FILL (memory key `…:fill`) unless the tile
 * fits wide art or anchors off-centre, in which case FIT (`…:fit`);
 * it also keys the disk cache with [catalogDiskCacheKey], not the
 * raw URL. The prefetch used to hardcode FIT, default its key to
 * `fit`, and set no disk key at all — so a rail warm (PosterCard:
 * fitWideArt=false, centred, FILL) stored a different bitmap under
 * a different memory AND disk key than the tile then requested:
 * every "warmed" poster still missed. [fitWideArt] here is the
 * tile's EFFECTIVE fit (its fitWideArt, or an off-centre alignment
 * like the hero's TopCenter), and the default is the rail tile's
 * FILL — callers warming a FIT surface pass true explicitly.
 */
internal data class PosterPrefetchRequestSpec(
    val scale: Scale,
    val memoryCacheKey: String,
    val diskCacheKey: String,
)

internal fun posterPrefetchRequestSpec(
    sizedUrl: String,
    widthPx: Int,
    heightPx: Int,
    fitWideArt: Boolean = false,
): PosterPrefetchRequestSpec = PosterPrefetchRequestSpec(
    scale = if (fitWideArt) Scale.FIT else Scale.FILL,
    memoryCacheKey = catalogImageCacheKey(sizedUrl, widthPx, heightPx, fitWideArt),
    diskCacheKey = catalogDiskCacheKey(sizedUrl),
)

/**
 * Home rails: first four posters per visible rail, capped. A rail shows
 * ~3 posters across on a 360dp phone, so the old first-two under-covered
 * the visible row — the third tile still arrived cold. Four covers the
 * visible row plus one scroll-ahead tile.
 */
internal const val HOME_RAIL_PREFETCH_MAX: Int = 32

/** Search: one page's posters per results landing, capped. */
internal const val SEARCH_PREFETCH_MAX: Int = 20

/** Live TV: the most channel logos one grid landing warms. */
internal const val LIVE_TV_LOGO_PREFETCH_MAX: Int = 24

/** Detail: backdrop + similar-rail posters, capped. */
internal const val DETAIL_PREFETCH_MAX: Int = 8

/**
 * Paged grids (Browse, Search): how far past the last visible row the
 * scroll-ahead prefetch reaches — one screen of a two-column grid.
 */
internal const val SCROLL_AHEAD_PREFETCH_LOOKAHEAD: Int = 12

/** Paged grids: the most posters one scroll tick warms — visible + ahead. */
internal const val SCROLL_AHEAD_PREFETCH_MAX: Int = 24

/**
 * Warm up to [max] poster URLs with the hero's guards. Blanks dropped,
 * duplicates warmed once, order kept. The default cap (20) is the Home
 * rails' budget; callers with a smaller budget pass their own.
 * [bypassResizeProxy] is the logo path (video audit issue 10): a bypassed
 * prefetch warms the same sized direct URL the tile itself loads, so the
 * prefetch is a hit and not a second, proxied copy.
 */
internal suspend fun prefetchPosterArt(
    context: Context,
    urls: List<String>,
    max: Int = 20,
    bypassResizeProxy: Boolean = false,
    /**
     * Speed audit S-7 (Dec 2026): the surface the warmed URLs will paint
     * into — the prefetch builds the request exactly like the tile's own,
     * so the warmed bytes are the bytes the tile shows. Defaults to the
     * rail: most callers warm poster tiles. The hero passes
     * [ImageSurface.Hero] (see [prefetchHeroArt]); the detail header
     * warms its backdrop at hero size and its similar posters at rail
     * size in two calls.
     */
    surface: ImageSurface = ImageSurface.Rail,
    /**
     * The warmed tile's effective fit — see [posterPrefetchRequestSpec].
     * Defaults to the rail poster's FILL; FIT surfaces (the hero's
     * TopCenter-anchored slide) pass true.
     */
    fitWideArt: Boolean = false,
) {
    val clean = urls.mapNotNull { it.takeIf { url -> url.isNotBlank() } }.distinct().take(max)
    if (clean.isEmpty()) return
    runCatching {
        val holder = imageSizingHolder(context)
        val sizing = holder.sizing.value
        // Data Saver mode (Dec 2026): the prefetch takes the same single
        // decision the tile itself takes — width and load gate together —
        // so a prefetched poster is the size the tile will ask for, never
        // a second, larger copy. On a metered connection with Data Saver
        // on, that width is the LOW 240px.
        val metered = holder.isMetered()
        val decision = ImageSizingPolicy.decideForSurface(
            surface = surface,
            qualityWidthPx = sizing.posterMaxWidthPx,
            imagesAllowedOnMobileData = sizing.imagesAllowedOnMobileData,
            metered = metered,
            dataSaver = sizing.dataSaver,
        )
        if (!decision.shouldLoad) return
        // Slow-SIM: prefetch shares the one weak link with visible
        // tiles and has no priority over them, so on metered data
        // warm only the first screenful instead of 20-32 posters.
        val urlsToWarm = if (metered) clean.take(8) else clean
        val widthPx = decision.widthPx
        val serverUrl = serverSettingsRepository(context).serverUrl.first()
        val serverHost = ArtUrlPolicy.hostOf(serverUrl)
        val loader = context.imageLoader
        urlsToWarm.forEach { url ->
            // Bundled seed art is already on disk: prefetching it warms
            // nothing and only burns a Coil enqueue.
            if (ArtUrlPolicy.isBundledAsset(url)) return@forEach
            // b3745: the shared builder — same bypass (incl. Still/logo),
            // same sized URL, same relative-art resolve as the tile.
            val sized = catalogImageCleanUrl(url, surface, widthPx, bypassResizeProxy, serverUrl)
                ?: return@forEach
            if (!ArtUrlPolicy.isAllowed(sized, serverHost, Brand.ourServerHosts)) return@forEach
            // Same size, scale and memory/disk keys as the tile's
            // own request, or the warm is a second copy, not a hit.
            val spec = posterPrefetchRequestSpec(sized, widthPx, decision.heightPx, fitWideArt)
            if (loader.memoryCache?.get(coil3.memory.MemoryCache.Key(spec.memoryCacheKey)) != null) return@forEach
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(sized)
                    .size(widthPx, decision.heightPx)
                    .scale(spec.scale)
                    .memoryCacheKey(spec.memoryCacheKey)
                    .diskCacheKey(spec.diskCacheKey)
                    .build(),
            )
        }
    }
}

/**
 * Home rails: the first four posters of every visible rail, in rail order —
 * the rows the viewer is about to scroll into, plus the next rail's first
 * row, which is just the next rail's first four. A rail with no rows, or one
 * that failed, contributes nothing. Pure, so the selection is assertable
 * without Coil.
 */
internal fun homeRailPrefetchUrls(
    sections: List<HomeSection>,
    max: Int = HOME_RAIL_PREFETCH_MAX,
): List<String> =
    sections.filter { it.visible }
        .flatMap { section ->
            section.items.take(4).mapNotNull { it.posterUrl?.takeIf { url -> url.isNotBlank() } }
        }
        .distinct()
        .take(max)

/**
 * Live TV (video audit issue 10, Nov 2026): the first logos of the
 * channel grid, in grid order — the logos the viewer sees on landing,
 * warmed before the grid paints instead of after. Blanks dropped,
 * duplicates warmed once. Pure, so the selection is assertable without
 * Coil. The caller passes `bypassResizeProxy = true` to
 * [prefetchPosterArt]: a logo's tile loads the sized direct URL (the
 * wsrv proxy 429s on imgur), so the prefetch must warm that URL.
 */
internal fun liveTvLogoPrefetchUrls(
    channels: List<LiveTvChannel>,
    max: Int = LIVE_TV_LOGO_PREFETCH_MAX,
): List<String> =
    channels.mapNotNull { liveLogoUrl(it.logoUrl) }
        .distinct()
        .take(max)

/**
 * Search: the next posters in load order that this query has not warmed
 * yet — the first page on the first landing, then one page per landing
 * after that, so the warm keeps pace with the data instead of re-warming
 * the first page on every page. The caller keeps [alreadyPrefetched] (one
 * set per query) and adds what comes back. Pure, so the selection is
 * assertable without Coil.
 */
internal fun searchNextPrefetchUrls(
    groups: List<TypeGroup>,
    alreadyPrefetched: Set<String>,
    max: Int = SEARCH_PREFETCH_MAX,
): List<String> =
    groups.flatMap { group ->
        group.items.mapNotNull { it.posterUrl?.takeIf { url -> url.isNotBlank() } }
    }
        .distinct()
        .filter { it !in alreadyPrefetched }
        .take(max)

/**
 * Paged grids: the posters for the rows from [firstVisibleIndex] through
 * [lookahead] rows past [lastVisibleIndex] — the visible screen plus one
 * screen ahead of it — in list order. Placeholders (`null`) have no art
 * yet, blanks and duplicates drop out, and the window is clamped to the
 * loaded snapshot, so a footer index or a short tail can never overrun
 * it. Pure, so the selection is assertable without Coil.
 */
internal fun scrollAheadPrefetchUrls(
    items: List<Post?>,
    firstVisibleIndex: Int,
    lastVisibleIndex: Int,
    lookahead: Int = SCROLL_AHEAD_PREFETCH_LOOKAHEAD,
    max: Int = SCROLL_AHEAD_PREFETCH_MAX,
): List<String> {
    if (items.isEmpty() || firstVisibleIndex >= items.size) return emptyList()
    val start = firstVisibleIndex.coerceAtLeast(0)
    val end = minOf(lastVisibleIndex + lookahead, items.size - 1)
    if (end < start) return emptyList()
    return items.subList(start, end + 1)
        .mapNotNull { it?.posterUrl?.takeIf { url -> url.isNotBlank() } }
        .distinct()
        .take(max)
}

/**
 * Detail: the title's own art first — widest backdrop, else poster — then
 * the similar rail's posters. Pure, so the selection is assertable
 * without Coil.
 */
internal fun detailPrefetchUrls(
    post: PostDetail?,
    similarTitles: List<Post>,
    max: Int = DETAIL_PREFETCH_MAX,
): List<String> {
    // b3745 candidate-correct: warm the art Detail will actually paint —
    // first usable non-placeholder backdrop (not backdropList[0] raw, which
    // could be blank/logo/poster-itself), else first poster candidate;
    // similar rails warm each tile's first candidate, not a dead posterUrl.
    val hero = post?.let {
        com.raddstream.app.ui.screens.detailBackdropCandidates(it).firstOrNull()
            ?: com.raddstream.app.ui.screens.detailPosterCandidates(it).firstOrNull()
    }
    return (
        listOfNotNull(hero) +
            similarTitles.mapNotNull { posterCandidateUrls(it).firstOrNull() }
        )
        .distinct()
        .take(max)
}
