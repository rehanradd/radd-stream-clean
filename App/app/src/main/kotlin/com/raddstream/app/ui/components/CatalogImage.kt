package com.raddstream.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.compose.SubcomposeAsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Scale
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.images.ArtUrlPolicy
import com.raddstream.app.images.ImageSizing
import com.raddstream.app.images.ImageSizingHolder
import com.raddstream.app.images.ImageSizingPolicy
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.images.PosterUrlPolicy
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.RaddHeroPlaceholderHigh
import com.raddstream.app.ui.theme.RaddHeroPlaceholderLow
import com.raddstream.app.ui.theme.RaddPlaceholderHigh
import com.raddstream.app.ui.theme.RaddPlaceholderLow
import com.raddstream.app.ui.theme.RaddStreamMark
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The ONE place a catalog image turns a stored preference into a Coil request. Home, Browse, Search,
 * My List (all via [PosterCard]) and the detail header render posters through here, so the Settings
 * "Image quality" row and the mobile-data switch cannot be honoured on one screen and quietly ignored
 * on another — the drift this whole file exists to prevent.
 *
 * [onBitmap] is the artwork-accent hook: a caller that wants the poster's own colour (the detail
 * header's border) gets the decoded bitmap on success, and nothing when the load is gated or fails.
 * It is optional and defaults to off, so the grid cells that never need a bitmap pay nothing.
 *
 * It reads [ImageSizingHolder], an Application-owned singleton, through a Hilt [EntryPoint] off the
 * ambient [LocalContext], because a poster lives deep inside a recycled grid cell where no screen
 * composes a ViewModel. Handing Coil an explicit [ImageRequest] size is the whole point: left to
 * itself Coil decodes to the view box, so "Battery saver" would still pull a full poster and the
 * setting would be a decoration. Passing the request as `model` (not a bare URL) is how the width
 * actually reaches the decoder in Coil 3.
 *
 * When the load is gated off — metered connection and no mobile-data permission — `model` is null, so
 * Coil makes no request at all and whatever the surrounding card already paints behind the image (the
 * surfaceVariant placeholder, or the initials tile when there is no URL) is exactly what the viewer
 * sees. What is NOT protected: metered-ness is sampled once per composition, so an image already on
 * screen stays up if the network flips to metered while you scroll; only the next request obeys it.
 * That is the deliberate cost of not parking a live ConnectivityListener on every list.
 *
 * Phase 7 (M4): the URL itself is gated too, by [ArtUrlPolicy]. The server already
 * vets catalog art through `/api/v1/art`, and this is the client-side second lock:
 * a URL that is not our server, a public image CDN, or a neutral upload host never
 * reaches Coil — the fallback card paints instead, so no upstream domain ever
 * learns a viewer opened a title. [allowAnyHost] is the one documented exception:
 * live-TV channel logos come from the operator-curated channel registry, not the
 * catalog, and their hosts are the registry's own — the caller opts out by name.
 *
 * A *failed* load is different from a *gated* one and gets its own art. Nothing about a
 * dead poster URL is the caller's fault — the server sent a link, the CDN did not answer —
 * so instead of leaving a bare surfaceVariant rectangle (which reads as "this title has no
 * artwork", a claim about the content rather than about the network) the tile paints
 * [ImageFallbackCard]: a dark branded panel carrying the source-ripple mark and, when the
 * caller supplied one, the title itself. [fallbackLabel] is optional precisely because
 * not every call site has a title to hand; the mark alone is a complete answer.
 *
 * A failed load is retried, not filed away. Samsung RTL (v1.1.2, Issue 5):
 * Salaar's poster URL is alive (HEAD 200 from the Oracle VM, 0.19 s) yet the
 * phone showed the dark "SA" fallback — one transient fetch failure, and
 * Coil's single attempt left the tile failed for the whole visit, with no
 * way back. A failure now re-requests at once, up to [MAX_IMAGE_AUTO_RETRIES]
 * times ([shouldAutoRetryImage] is the bound). Once those are spent the tile
 * stays on the fallback until the composition is recreated — there is
 * deliberately no tap-to-retry on the error slot (A3 Proof 3: a full-size
 * retry clickable there swallowed the parent card's tap, so a tap on a
 * failed-image tile belongs to the parent card). The retries are immediate
 * on purpose: a delayed retry would park a coroutine on the composition
 * clock, which the frozen-clock Robolectric tests cannot advance past; a
 * bounded immediate re-request settles the same way a single attempt does.
 */
/** FIT and FILL decode different bitmaps at one size; the cache key must name the scale. */
internal fun catalogImageCacheKey(clean: String, widthPx: Int, heightPx: Int, fitWideArt: Boolean): String =
    "$clean@${widthPx}x${heightPx}:${if (fitWideArt) "fit" else "fill"}"

/**
 * Team5 lightness: the ONE effective-fit verdict. Scale, memory key and
 * placeholder key must all read it — the placeholder used raw
 * [fitWideArt] while the memory key used fit-or-off-centre, so every
 * TopCenter tile (cast/actor thumbs) asked the placeholder cache for a
 * `:fill` bitmap that was stored as `:fit`: a guaranteed miss and a
 * skeleton flash on screen return even though the bitmap was in RAM.
 */
internal fun effectiveCatalogFit(fitWideArt: Boolean, alignmentCentered: Boolean): Boolean =
    fitWideArt || !alignmentCentered

/** Power-of-two sample so a bundled decode lands at/above the slot, never full-size for a thumb. Pure. */
internal fun bundledDecodeSampleSize(srcW: Int, srcH: Int, targetW: Int, targetH: Int): Int {
    if (srcW <= 0 || srcH <= 0 || targetW <= 0 || targetH <= 0) return 1
    var sample = 1
    while (srcW / (sample * 2) >= targetW && srcH / (sample * 2) >= targetH) sample *= 2
    return sample
}

/**
 * b3745 shared display/prefetch request builder: ONE place decides the
 * bypass (focal/still/logo art direct, rails proxied), the sized URL and
 * the relative-art resolve. Prefetch previously re-derived bypass without
 * Still and never resolved "/api/v1/art" handles, so it warmed a different
 * (or refused) copy than the tile paints.
 */
internal fun catalogImageCleanUrl(
    url: String?,
    surface: ImageSurface,
    widthPx: Int,
    bypassResizeProxy: Boolean,
    serverUrl: String?,
): String? {
    val bypass = bypassResizeProxy || surface == ImageSurface.Hero ||
        surface == ImageSurface.Thumb || surface == ImageSurface.DetailPoster ||
        surface == ImageSurface.Still
    return url?.takeIf { it.isNotBlank() }
        ?.let { PosterUrlPolicy.displayUrl(it, widthPx, bypassProxy = bypass) }
        ?.let { ArtUrlPolicy.resolveArtUrl(it, serverUrl) }
}

@Composable
fun CatalogImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    /**
     * Speed audit S-7 (Dec 2026): which surface this image paints into. The request size comes
     * from the surface, not from the quality cap alone — a rail asks for 342 px, the detail
     * header poster 500 px, a hero backdrop 780x439 — so rails stop over-fetching ~2x and the
     * hero stops decoding a square it then crops. Defaults to [ImageSurface.Rail]: most call
     * sites are poster tiles, and a tile that never names its surface still gets the rail size
     * instead of the old 640 px square. The quality cap still applies to poster-class surfaces
     * (see [ImageSurface]); only the focal surfaces' targets (hero 780, detail poster 500)
     * stand above it.
     */
    surface: ImageSurface = ImageSurface.Rail,
    fallbackLabel: String? = null,
    onBitmap: ((Bitmap?) -> Unit)? = null,
    /**
     * Phase 7 (M4): true only for operator-curated art whose hosts are the
     * registry's own (live-TV channel logos). Catalog art never passes this.
     */
    allowAnyHost: Boolean = false,
    /**
     * B1 (home review, Nov 2026): the hero's failed backdrop paints the
     * [FallbackTone.Hero] gradient instead of the tile one, so a missing
     * backdrop reads as a designed brand surface, not a black void.
     */
    fallbackTone: FallbackTone = FallbackTone.Tile,
    /**
     * Live TV review (Nov 2026): a channel logo plate is a wide, short
     * surface — the standard 30dp fallback mark reads as an empty box
     * there. A caller on such a plate passes true for a 48dp mark at full
     * strength and a larger wordmark. Defaults off: poster tiles keep the
     * small mark.
     */
    fallbackLarge: Boolean = false,
    /**
     * Hero (Nov 2026): what the loading slot paints instead of the bare
     * shimmer. Only the hero passes one — a full-bleed slide's shimmer reads
     * as a black void on first paint, while a poster's does not. Null keeps
     * the shimmer everywhere else.
     */
    loadingContent: (@Composable () -> Unit)? = null,
    /** 3570: caller-painted error slot (hero: transparent, poster beneath shows). */
    errorContent: (@Composable () -> Unit)? = null,
    /**
     * A4-F1 (Nov 2026): the short monogram ("DP") a wide, short plate
     * paints instead of the full label — a channel name plus a 48dp mark
     * never fit the 60%-of-16:9 logo box, so the Robo capture showed the
     * mark with no text at all. Null keeps the full label (posters); see
     * [channelMonogram] for the derivation. Only the logo plate passes one.
     */
    monogram: String? = null,
    /**
     * S5 (feel-instant): the poster's own accent, sampled by the caller
     * from a bitmap it already holds ([PosterCard], the detail poster
     * header). While this image loads, the slot paints in this colour at
     * low alpha with the shimmer band over it — the artwork arriving in
     * its own palette instead of a grey box. Null keeps the branded
     * fallback card + band (every other caller: hero backdrops, channel
     * logos, and any tile whose poster has never loaded).
     */
    accentTint: Color? = null,
    /**
     * Audit #7 (Nov 2026): bottom clearance for the fallback card, in
     * the caller's units — a ranked [PosterCard] clears its numeral's
     * bottom-left zone, so a centred fallback title never runs into it.
     * Defaults to none: every other caller keeps its centred fallback.
     */
    fallbackBottomClearance: Dp = 0.dp,
    /**
     * Screenshot pass 3 (30 Nov 2026): the loading deadline for THIS
     * slot, in milliseconds. The 30 s default ([IMAGE_LOADING_DEADLINE_MS])
     * is right for a poster tile — but the Detail hero and the episode
     * stills are the screen's focal art, and 30 s of shimmer reads as
     * broken (the pass: the One Piece hero stayed black with a spinner,
     * episode thumbs stayed on spinners). Those callers pass 8 s, so a
     * stalled backdrop falls back to the branded surface while the
     * viewer is still looking. Defaults to the shared deadline, so
     * every other caller is unchanged.
     */
    loadingDeadlineMs: Long = IMAGE_LOADING_DEADLINE_MS,
    /**
     * Video audit issue 10 (Nov 2026): skip the wsrv.nl resize proxy
     * for this load and fetch the sized direct URL instead. Live-TV
     * channel logos pass true — imgur rate-limits wsrv's fetcher (429),
     * so a proxied logo paid a ~10 s dead wait before the fallback
     * interceptor retried it direct. Defaults off: catalog posters keep
     * the proxy (and its WebP saving).
     */
    bypassResizeProxy: Boolean = false,
    /**
     * Video audit issue 27 (Nov 2026): the aspect ratio of the slot
     * this image paints into (2/3 for a poster card), used with
     * [fitWideArt] to spot source art that is not a poster at all.
     * Null keeps the old behaviour — the caller does not want the
     * aspect check.
     */
    slotAspect: Float? = null,
    /**
     * Video audit issue 27 (Nov 2026), reconciled with frame-audit H1
     * (29 Nov 2026): when the decoded bitmap is meaningfully wider (or
     * taller) than [slotAspect], render it [ContentScale.Fit] over a
     * blurred fill of itself — never centre-cropped. A 16:9 backdrop
     * filed as a poster used to crop to a fragment ("HALL RULE WORLD",
     * a giant "a"); H1's plain crop-fill fixed the fitted strip's
     * broken-band read but reintroduced the fragment. The blurred fill
     * keeps both: the slot is fully filled (no band) and the fitted
     * image shows the whole title text (no fragment). The switch
     * happens on the bitmap already in memory, so no second fetch runs.
     * Defaults off: only poster slots pass true.
     */
    fitWideArt: Boolean = false,
    /**
     * Screenshot pass 2, issue 6 (30 Nov 2026): the loader this tile
     * fetches with. Null (the default) keeps the singleton every
     * production caller uses. Only a test passes one — Coil 3 removed
     * the `LocalImageLoader` CompositionLocal, so a test that needs a
     * stalled or fake fetch (the loading deadline) hands its loader
     * here instead of providing it through composition.
     */
    imageLoader: ImageLoader? = null,
    /**
     * Screenshot pass 2, issue 6, round 5 (30 Nov 2026): force the load
     * past the metered-data gate. False (the default) keeps the live
     * decision: on a metered connection without the mobile-data
     * permission the tile shows the fallback and no request is built.
     * Only a test passes true — under Robolectric the holder reads the
     * connection as metered while the seed permission is off, so the
     * deadline test's loader is never consulted (run 46362217384:
     * interceptorCalls=[] factoryCalls=[] with the fallback already
     * painted, which is the null-request early return, not the error
     * slot — the error slot carries the corner retry). The gate itself
     * is pinned by ImageSizingPolicyTest, and the URL policy still
     * applies (allowAnyHost covers it in the test). Production callers
     * never pass this — a forced load on metered data would spend a
     * viewer's mobile data without the permission they did not grant.
     */
    forceLoad: Boolean = false,
    /**
     * Audit Q19 (Dec 2026): invoked exactly once when this tile has
     * definitively failed to load — the immediate retries spent, or the
     * loading deadline fired. Null (the default) keeps the old
     * behaviour: the error slot stays. A caller with a fallback URL
     * (the episode thumb's poster) passes one to try the fallback
     * instead of leaving the error slot: a non-blank still that 403s
     * used to strand the row on the retry icon while the live poster
     * was never tried (One Piece S4 E92: still pool[9], an art-proxy
     * URL to a dead imgbb.fit host; poster a live TMDb URL).
     */
    onLoadFailed: (() -> Unit)? = null,
    /**
     * Launch polish (13 Dec 2026): where the crop anchors. Centre (the
     * default) is right for posters; a cast portrait's face lives in
     * the top half, so the cast row passes [Alignment.TopCenter] and
     * the circle crop stops cutting foreheads.
     */
    alignment: Alignment = Alignment.Center,
    /**
     * Poster-candidate fast advance: immediate retries for THIS url
     * before [onLoadFailed] fires. A caller holding a next candidate
     * passes a small budget (1) so a dead poster swaps in one retry
     * instead of burning the full budget + deadline first; the last
     * candidate keeps the full default. Total worst case per tile is
     * candidates x (1 + budget) fetches, capped by the caller.
     */
    maxAutoRetries: Int = MAX_IMAGE_AUTO_RETRIES,
    /**
     * False when the caller will advance to a next candidate on
     * failure — a delayed retry of a url already swapped away is
     * wasted network. Last candidate / no candidate keeps it.
     */
    delayedRetryEnabled: Boolean = true,
) {
    val context = LocalContext.current
    // P1 goldens (Nov 2026): Paparazzi/Layoutlib (and @Preview) have no
    // Application, so the Hilt entry point throws there and every
    // CatalogImage caller — LiveTvChannelCard's logo plate included —
    // crashes before painting anything. Fall back to the holder's own
    // seed values (the same values a first frame gets before DataStore
    // answers), so the tile still renders its fallback art. On a real
    // device there is always an Application and this branch never runs;
    // on-device behaviour is unchanged.
    val holder = remember(context) { imageSizingHolderOrNull(context) }
    val sizing = if (holder != null) {
        holder.sizing.collectAsState().value
    } else {
        ImageSizing(
            posterMaxWidthPx = ImageSizingPolicy.widthPxFor(
                ServerSettingsRepository.DEFAULT_IMAGE_QUALITY,
                false,
            ),
            imagesAllowedOnMobileData = true,
            // Seed matches the stored defaults (mobile posters ON,
            // Data Saver OFF) so no width rebuild on first emission.
            dataSaver = false,
        )
    }
    val metered = holder?.isMetered() ?: false
    val settingsRepository = remember(context) { serverSettingsRepositoryOrNull(context) }
    val serverUrl = if (settingsRepository != null) {
        settingsRepository.serverUrl.collectAsState(initial = null).value
    } else {
        null
    }
    val serverHost = remember(serverUrl) { ArtUrlPolicy.hostOf(serverUrl) }
    // S5: a loaded poster fades in over its tinted slot instead of
    // popping — 200ms, or a snap for reduced motion (the 30ms crossfade
    // the motion system already uses for everything else).
    val crossfadeMs = if (rememberReduceMotion()) 0 else 200

    // Team5: sizing decision first — bundled art decodes at the same
    // exact surface size as network art (hero 780 / rail 342 / detail 500).
    val decision = ImageSizingPolicy.decideForSurface(
        surface = surface,
        qualityWidthPx = sizing.posterMaxWidthPx,
        imagesAllowedOnMobileData = sizing.imagesAllowedOnMobileData,
        metered = metered,
        dataSaver = sizing.dataSaver,
    )
    // Bundled seed art: decode the asset directly (see BundledCatalogImage).
    val bundledPath = ArtUrlPolicy.bundledAssetPath(url)
    if (bundledPath != null) {
        BundledCatalogImage(
            bundledPath = bundledPath,
            targetWidthPx = decision.widthPx,
            targetHeightPx = decision.heightPx,
            contentDescription = contentDescription,
            modifier = modifier,
            alignment = alignment,
            contentScale = contentScale,
            fallbackLabel = fallbackLabel,
            fallbackTone = fallbackTone,
            fallbackLarge = fallbackLarge,
            fallbackBottomClearance = fallbackBottomClearance,
            monogram = monogram,
            onBitmap = onBitmap,
            onLoadFailed = onLoadFailed,
        )
        return
    }

    // The load attempt this URL is on: 0 is the first request, and each
    // failure below bumps it (bounded) while a tap on the failed tile bumps
    // it without a bound. It is part of the request's key, so a bump
    // re-issues the fetch instead of re-showing the same failure.
    var attempt by remember(url) { mutableIntStateOf(0) }

    // 3669 flicker root: serverUrl starts null then DataStore emits —
    // keying the request on it rebuilt EVERY image (loaded reset,
    // crossfade replay: posters/cast/logos flashed). Only a relative
    // art handle needs the server identity; absolute art is allowed
    // by host policy alone. A refused custom-host URL retries once
    // the host lands (effect below).
    val relativeArt = url?.trim()?.startsWith("/api/v1/art") == true
    val serverKey = if (relativeArt) serverUrl else null
    // Focal/small art goes direct: wsrv at hero width (and cast thumbs)
    // was the ~8s blank — 4s deadline, candidate swap, 4s again —
    // while the CDN original answers in well under a second.
    // b3745: key the request on the sizing DECISION, not the raw sizing
    // inputs — a quality-cap change above this surface's target yields the
    // same decision and must not rebuild (flicker) every tile.
    val (request, artRefused) = remember(url, decision, serverKey, allowAnyHost, attempt, crossfadeMs, surface, fitWideArt, bypassResizeProxy, alignment) {
        // B2 (home review, 2026-11-15): a TMDB /original/ poster is a
        // full-size file Coil downloads whole and downsamples locally —
        // rewrite it to the smallest TMDB width covering this tile before
        // the request is built, so the bytes match the pixels on screen.
        // wsrv (2026-11-20): the same call routes the sized poster
        // through the wsrv.nl resize proxy at that width as WebP
        // ([PosterUrlPolicy.displayUrl]) — 46.8% fewer bytes measured on
        // 100 real catalog posters; if the proxy fails, the loader's
        // fallback interceptor retries the direct URL once.
        val clean = catalogImageCleanUrl(url, surface, decision.widthPx, bypassResizeProxy, serverUrl)
        val allowed = (allowAnyHost && ArtUrlPolicy.isAllowedLogo(clean)) ||
            ArtUrlPolicy.isAllowed(clean, serverHost, Brand.ourServerHosts)
        // Bundled seed art lives in the APK itself: it costs no network
        // bytes, so the metered-data gate — which exists to save the
        // viewer's mobile data — must not block it. A fresh install on
        // mobile data still opens on real posters, not fallback cards.
        val loadable = forceLoad || decision.shouldLoad || ArtUrlPolicy.isBundledAsset(clean)
        val effectiveFit = effectiveCatalogFit(fitWideArt, alignment == Alignment.Center)
        // Cache-only when the metered gate is off: still build the
        // request with the network disabled, so a poster already on
        // disk paints on SIM instead of the fallback card. The old
        // null request hid even cached art on metered data.
        val built = if (clean != null && allowed) {
            ImageRequest.Builder(context)
                .data(clean)
                // Speed audit S-7 (Dec 2026): the decode size is the
                // surface's size, not a square at the quality cap — a
                // rail decodes 342x513, a hero 780x439, so the bytes
                // match the pixels on screen and the hero is never a
                // square cropped to wide.
                .size(decision.widthPx, decision.heightPx)
                .scale(if (effectiveFit) Scale.FIT else Scale.FILL) // b3765 head: Coil FILL center-crops at decode, defeating TopCenter
                // Revyl 3424: scroll-back must paint the cached bitmap
                // at once, not the green loading frame (hero blanked).
                // Cache key must name the size too: rail 342x513
                // and hero 780x439 of one URL collided on the
                // bare URL key, painting the wrong-sized (or
                // blank) bitmap on the other surface (3647).
                .memoryCacheKey(catalogImageCacheKey(clean, decision.widthPx, decision.heightPx, effectiveFit))
                // 3791: stable disk key per URL (any size) so My List /
                // Home re-entry and auto-retry hit disk, not network.
                .diskCacheKey(catalogDiskCacheKey(clean))
                .placeholderMemoryCacheKey(
                    // b3745: DetailPoster placeholder is the rail copy the
                    // viewer just tapped (342, proxied) — keying the
                    // 500 copy missed and flashed the branded tile.
                    // Perf (Scope A): the rail tile (PosterCard) decodes
                    // FILL under a `…:fill` key, so the placeholder must
                    // ask for `fill` — `fit` here never hit the tapped
                    // poster's bitmap.
                    if (surface == ImageSurface.DetailPoster) {
                        val rail = ImageSizingPolicy.decideForSurface(
                            ImageSurface.Rail, sizing.posterMaxWidthPx,
                            sizing.imagesAllowedOnMobileData, metered, sizing.dataSaver,
                        )
                        val railClean = catalogImageCleanUrl(url, ImageSurface.Rail, rail.widthPx, false, serverUrl)
                        if (railClean != null) {
                            catalogImageCacheKey(railClean, rail.widthPx, rail.heightPx, fitWideArt = false)
                        } else {
                            catalogImageCacheKey(clean, decision.widthPx, decision.heightPx, effectiveFit)
                        }
                    } else {
                        // Team5: same effective fit as the memory key
                        // above, or the placeholder always misses.
                        catalogImageCacheKey(clean, decision.widthPx, decision.heightPx, effectiveFit)
                    },
                )
                // Lane4 cache-forever: catalog art is immutable per
                // URL (a changed poster is a changed URL), so a
                // short/no-cache header must not force a
                // re-fetch of bytes already on disk.
                .networkCachePolicy(
                    if (loadable) CachePolicy.ENABLED else CachePolicy.DISABLED,
                )
                .crossfade(crossfadeMs)
                .build()
        } else {
            null
        }
        // 3487: a non-blank URL on a refused host can NEVER load, so it
        // is a definitive failure, not a wait - report it (below) so a
        // caller with a fallback candidate swaps instead of stranding
        // on the placeholder (the Blue Box hero). A metered-data gate
        // is NOT refused: that load may run later, so it stays silent.
        built to (clean != null && !allowed &&
            !ArtUrlPolicy.isRelativeArtWaiting(url, serverUrl))
    }
    LaunchedEffect(artRefused, url) {
        if (artRefused) onLoadFailed?.invoke()
    }
    // Custom-server art refused only because the host had not loaded
    // yet: one rebuild when it lands, never a rebuild for every tile.
    LaunchedEffect(serverHost) {
        if (artRefused && !relativeArt && serverHost != null) attempt++
    }

    // A request that was never made — no URL, a gated load (metered
    // connection with no mobile-data permission), or a disallowed host —
    // must not shimmer forever: the shimmer is a loading state, and nothing
    // is loading. The branded fallback says "no artwork" honestly, with the
    // mark and the initials to look at. Robo run 6: a gated Detail poster
    // showed as a flat dark surfaceVariant rectangle (image contrast 1.33)
    // because the null model left the box blank behind the shimmer.
    if (request == null) {
        ImageFallbackCard(
            label = fallbackLabel,
            monogram = monogram,
            modifier = modifier,
            tone = fallbackTone,
            large = fallbackLarge,
            bottomClearance = fallbackBottomClearance,
        )
        return
    }

    // Robo run 8: until this request has produced a bitmap, the box holds the
    // loading shimmer, not an image — a flat dark rectangle the checker scores
    // as a picture (McLintock! detail poster, 1.63:1 — the sampled colours are
    // the poster's own surfaceVariant box and outlineVariant frame, no artwork
    // at all). The image node stays out of the accessibility tree until there
    // is an image to describe (the run-7 ShimmerBox pattern); on success it
    // appears with its content description, and on error the fallback card
    // speaks instead. Keyed on the request, so a new URL starts hidden again.
    val memoryHit = remember(request) {
        runCatching {
            val loader = imageLoader ?: SingletonImageLoader.get(context)
            val key = request.memoryCacheKey
            key != null && loader.memoryCache?.get(coil3.memory.MemoryCache.Key(key)) != null
        }.getOrDefault(false)
    }
    var loaded by remember(request) { mutableStateOf(memoryHit) }

    // Video audit issue 22 (Nov 2026): the delayed-retry budget. The
    // immediate retries above all fire inside the same bad moment, so a
    // flaky connection spends them and the tile is stuck on the fallback
    // for the whole visit even after the network recovers. Once they are
    // spent the tile is marked failed, and the effect below re-issues a
    // request 20 s later — long enough for the network to recover,
    // bounded to [MAX_DELAYED_IMAGE_RETRIES], so a permanently dead URL
    // never re-requests forever. Keyed on the URL, so a new URL gets a
    // fresh budget. A
    // frozen-clock Robolectric test never advances the 20 s, so it still
    // observes the fallback state — the delay parks the effect, it never
    // fires, and no test hangs on it.
    // Metered gate off = cache-only request: a cache miss is not a
    // failure to retry or report (no network may run), it just paints
    // the fallback until the gate opens or Wi-Fi returns.
    val cacheOnly = !forceLoad && !decision.shouldLoad
    var delayedAttempts by remember(url) { mutableIntStateOf(0) }
    var failed by remember(request) { mutableStateOf(false) }
    LaunchedEffect(failed, url, delayedAttempts) {
        if (!failed || !delayedRetryEnabled || !shouldDelayedRetryImage(delayedAttempts)) return@LaunchedEffect
        delay(delayedRetryDelayMs(delayedAttempts))
        delayedAttempts++
        attempt++
    }

    // Audit Q19 (Dec 2026): report a definitive failure exactly once per
    // URL, so a caller with a fallback can try it. [failed] is set both
    // when the immediate retries are spent (onError below) and when the
    // loading deadline fires — either way the tile is done trying this
    // URL. The guard matters because the delayed retry above re-issues
    // the fetch 20 s later: without it that second failure would report
    // again, and a caller that already switched away would see a stale
    // report for a URL it no longer shows.
    var loadFailedReported by remember(url) { mutableStateOf(false) }
    LaunchedEffect(failed) {
        if (failed && !loadFailedReported) {
            loadFailedReported = true
            onLoadFailed?.invoke()
        }
    }

    // Screenshot pass 2, issue 6 (30 Nov 2026): the loading deadline.
    // A fetch that neither succeeds nor fails — the server trickling
    // bytes while it struggles — never reaches the retries above, so
    // without this the tile shimmers until the fetch settles, however
    // long that takes (1+ min on the Search "For you" grid in the pass).
    // Past [IMAGE_LOADING_DEADLINE_MS] with no bitmap the tile is marked
    // failed — which arms the delayed retry above — and the loading slot
    // below paints the error slot instead of the shimmer. A late success
    // still paints (onSuccess flips loaded and the slot swaps to the
    // image); a late failure takes the ordinary error path. Keyed on the
    // request, so a retry restarts the deadline with the fetch.
    var loadingTimedOut by remember(request) { mutableStateOf(false) }
    LaunchedEffect(request, loadingDeadlineMs, cacheOnly, metered) {
        // Perf: memory-cache hit already loaded; no deadline coroutine.
        // Cache-only never arms the failure path (see cacheOnly above).
        if (loaded || cacheOnly) return@LaunchedEffect
        // Slow-SIM: a 4 s candidate deadline swaps posters before a
        // weak link can deliver the first one, and every swap restarts
        // the fetch. On metered data no tile is declared dead before
        // 15 s; Wi-Fi keeps the caller's deadline exactly.
        delay(if (metered) maxOf(loadingDeadlineMs, 15_000L) else loadingDeadlineMs)
        if (!loaded) {
            loadingTimedOut = true
            failed = true
        }
    }

    // Video audit issue 27, reconciled with frame-audit H1: whether
    // the decoded bitmap is the wrong shape for this slot, and the
    // bitmap itself for the blurred fill. Set on success from the
    // bitmap's own aspect — the image already in memory re-renders
    // fitted over its own blurred fill, no refetch. Keyed on the URL,
    // so a new URL re-checks its own art.
    var wideArt by remember(url, slotAspect) { mutableStateOf(false) }
    var wideBitmap by remember(url, slotAspect) { mutableStateOf<Bitmap?>(null) }
    // The blurred fill: the wide bitmap downscaled to a 32px-wide
    // strip and stretched back to the slot — the bilinear upscale IS
    // the blur, on every API level (no RenderEffect, so the API-30
    // Tecno gets it too), and the downscale costs almost nothing.
    // Remembered, so the wrapper is built once per bitmap, not per draw.
    val blurredFillImage = remember(wideBitmap, slotAspect) {
        val bitmap = wideBitmap ?: return@remember null
        val aspect = slotAspect?.takeIf { it > 0f } ?: CardGeometry.POSTER_ASPECT
        blurredFillBitmap(bitmap, aspect).asImageBitmap()
    }

    // Speed audit P1-10 (Dec 2026): the scope the success bitmap is
    // converted on — Dispatchers.Default, not the main thread (see
    // onSuccess below). Bound to this composition, so a tile that
    // leaves the screen cancels a conversion nobody will see.
    val bitmapScope = rememberCoroutineScope()

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        imageLoader = imageLoader ?: SingletonImageLoader.get(context),
        modifier = modifier
            .then(if (loaded) Modifier else Modifier.clearAndSetSemantics { })
            .then(
                // The blurred fill rides behind the fitted image: the
                // small bitmap stretches to the slot (blurred by the
                // upscale) under a dark scrim, so the letterbox bars
                // read as soft artwork, never as a void or a band.
                // Only when wide art actually loaded — otherwise the
                // loading/error slots paint exactly as before.
                if (wideArt && blurredFillImage != null) {
                    Modifier.drawBehind {
                        drawImage(
                            blurredFillImage,
                            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                            // Revyl 3411 (Dec 2026): the 32px fill is upscaled
                            // ~10x — the default Low filter renders it as
                            // chunky blocks, not a soft blur. The design
                            // comment already assumes "the bilinear upscale
                            // IS the blur", so make it bilinear.
                            filterQuality = FilterQuality.High,
                        )
                        drawRect(Color.Black.copy(alpha = 0.45f))
                    }
                } else Modifier
            ),
        // Frame-audit H1 (29 Nov 2026) reconciled with video audit
        // issue 27: a normally-shaped bitmap centre-crops to FILL the
        // slot (ContentScale.Crop, the default) — the fitted strip read
        // as a broken band. A wrongly-shaped bitmap (a 16:9 backdrop
        // filed as a poster) renders FITTED over its blurred fill
        // instead — centre-cropping it would ship an unreadable
        // fragment ("ons sters").
        contentScale = if (wideArt) ContentScale.Fit else contentScale,
        alignment = alignment,
        // A real request in flight paints the branded fallback tile first and
        // sweeps the band-only shimmer over it — or the caller's branded
        // frame, when it passed one (the hero). Loading, error and null-URL
        // all show the same tile, so a slow or hung /api/v1/art proxy fetch
        // never leaves a naked void: the old bare shimmer read as a flat
        // #20282A plate (Robo: Fan Letter, Kesariya@100) whenever the band
        // was off-frame. A gated or blank URL never reaches this slot, so
        // the surface behind the card stays the truth in that case.
        // S5: when the caller sampled the poster's own accent, the slot
        // paints in that colour at low alpha instead of the fallback
        // card — the title already sits in the text row below the poster,
        // so the slot carries no card here, just the tint and the band.
        loading = {
            // Screenshot pass 2, issue 6 (30 Nov 2026): past the loading
            // deadline the slot stops shimmering and paints the error
            // slot instead — same fallback card, same corner retry — so
            // a stalled fetch reads as a failed tile, not a spinner that
            // never lands. The slot only composes while the request is
            // still loading, so a late success or failure swaps it away
            // on its own; a retry tap restarts the fetch and the
            // deadline with it (attempt is part of the request key).
            if (loadingTimedOut) {
                if (errorContent != null) errorContent.invoke() else CatalogImageErrorSlot(
                    fallbackLabel = fallbackLabel,
                    monogram = monogram,
                    tone = fallbackTone,
                    large = fallbackLarge,
                    bottomClearance = fallbackBottomClearance,
                )
            } else loadingContent?.invoke() ?: Box(Modifier.fillMaxSize()) {
                // Shared placeholder art: loading, error and no-URL all
                // paint the same branded tile (poster/search/episode/
                // hero), so art never flashes blank/spinner then swaps
                // to a different fallback. Shimmer alone says "loading".
                ImageFallbackCard(
                    label = fallbackLabel,
                    monogram = monogram,
                    modifier = Modifier.fillMaxSize(),
                    tone = fallbackTone,
                    large = fallbackLarge,
                    bottomClearance = fallbackBottomClearance,
                )
                if (accentTint != null) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(accentTint.copy(alpha = ACCENT_TINT_ALPHA)),
                    )
                }
                ShimmerBox(Modifier.fillMaxSize(), bandOnly = true)
            }
        },
        // A failed load shows the branded fallback (A3 Proof 3: the slot
        // itself has no full-size tap-to-retry — a full-size retry
        // clickable there swallowed the parent card's tap, so a tap on a
        // failed-image tile belongs to the parent card; see
        // [CatalogImageErrorSlot]). Video audit issue 22: the slot DOES
        // carry a small corner retry button (40dp, TopEnd, in a surface
        // disc like the Live TV star), not a full-size clickable — so a
        // centre tap still reaches the parent. Logo plates are too small
        // for it; those get the delayed retry only.
        error = {
            if (errorContent != null) errorContent.invoke() else CatalogImageErrorSlot(
                fallbackLabel = fallbackLabel,
                monogram = monogram,
                tone = fallbackTone,
                large = fallbackLarge,
                bottomClearance = fallbackBottomClearance,
            )
        },
        // The artwork-accent hook: only a caller that passed onBitmap pays the
        // decode-to-bitmap, and only on a real success — a gated or failed load
        // reports nothing, so the caller keeps its fallback colour.
        // Speed audit P1-10 (Dec 2026): the drawable-to-bitmap copy used to
        // run here, on the success callback's thread — the main thread —
        // and dropped frames when a Detail poster landed. It runs on
        // Dispatchers.Default now; the caller hook and the wide-art fit
        // still land back on the main thread. A conversion failure reports
        // nothing (the caller keeps its fallback colour, as on a gated
        // load), and a caller that passed neither onBitmap nor fitWideArt
        // launches nothing at all.
        onSuccess = { state ->
            loaded = true
            failed = false
            // b3745: aspect verdict synchronously from the decoded image
            // size — the async bitmap conversion flipped Crop->Fit a frame
            // late (visible fragment flash). Fill bitmap still async.
            if (fitWideArt && slotAspect != null) {
                wideArt = isWideArtForSlot(state.result.image.width, state.result.image.height, slotAspect)
            }
            if (onBitmap != null || fitWideArt) {
                bitmapScope.launch(Dispatchers.Default) {
                    val bitmap = runCatching {
                        state.result.image.asDrawable(context.resources).toBitmap()
                    }.getOrNull()
                    if (bitmap != null) {
                        withContext(Dispatchers.Main) {
                            onBitmap?.invoke(bitmap)
                            // Video audit issue 27: the bitmap's own aspect decides the
                            // fit. A poster slot is 2:3; art more than 20% wider or taller
                            // than the slot is a backdrop or a banner filed as a poster,
                            // and centre-cropping it would ship a fragment.
                            if (fitWideArt && slotAspect != null && bitmap.height > 0) {
                                val wide = isWideArtForSlot(bitmap.width, bitmap.height, slotAspect)
                                wideArt = wide
                                wideBitmap = if (wide) bitmap else null
                            }
                        }
                    }
                }
            }
        },
        // A transient failure re-requests at once, bounded by
        // [shouldAutoRetryImage]: one failed fetch must not leave a live
        // poster as a dark initials tile for the whole visit. Once the
        // bound is spent the error slot stays — and the delayed retry
        // (issue 22, above) takes over: the tile is marked failed, and
        // one request goes out 20 s later. The slot has no full-size
        // tap-to-retry (A3 Proof 3), so a tap on the tile belongs to the
        // parent card, and the image is re-requested when the composition
        // is recreated.
        onError = {
            if (cacheOnly) {
                loaded = false
            } else if (shouldAutoRetryImage(attempt, maxAutoRetries)) {
                // Perf lane E: immediate retries used to re-request
                // with zero delay — a grid of dead posters (each also
                // paying the wsrv->direct fallback) stormed both
                // hosts. Short backoff, still silent; the attempt
                // guard stops a deadline/delayed-retry increment in
                // the meantime from double-firing this retry, and
                // bitmapScope cancels it if the tile leaves.
                val failedAttempt = attempt
                bitmapScope.launch {
                    delay(imageAutoRetryDelayMs(failedAttempt))
                    if (attempt == failedAttempt) attempt++
                }
            } else {
                loaded = false
                failed = true
            }
        },
    )
}

/**
 * A3 Proof 3 (Nov 2026): the content of [CatalogImage]'s error slot,
 * extracted so its tap path is testable without Coil. A failed load shows
 * the branded fallback — and the slot deliberately has NO full-size
 * clickable of its own: a full-size retry clickable there swallowed the
 * parent card's tap (Discover Pakistan's logo 429s, Robo tapped the card
 * centre twice, and nothing navigated), so a tap on a failed-image tile
 * belongs to the parent card. The bounded auto-retry ([shouldAutoRetryImage])
 * is the recovery for a transient failure; once it is spent the tile stays
 * on the fallback until the composition is recreated. [CatalogImageErrorTapTest]
 * pins this: a centre tap on the slot must reach the parent onClick.
 *
 * Owner order (13 Dec 2026): NO reload icon ever. A failed poster
 * auto-retries silently (immediate + backoff); the viewer never sees
 * a retry button on artwork.
 */
@Composable
internal fun CatalogImageErrorSlot(
    fallbackLabel: String?,
    monogram: String?,
    tone: FallbackTone,
    large: Boolean,
    modifier: Modifier = Modifier,
    bottomClearance: Dp = 0.dp,
) {
    Box(modifier.fillMaxSize()) {
        ImageFallbackCard(
            label = fallbackLabel,
            monogram = monogram,
            modifier = Modifier.fillMaxSize(),
            tone = tone,
            large = large,
            bottomClearance = bottomClearance,
        )

    }
}

/**
 * S5: the accent tint's strength in a loading slot — the poster's own
 * colour, lifted to clear 4.5:1 by [rememberArtworkAccent], at a low
 * alpha so the slot reads as a tint, not a solid.
 */
internal const val ACCENT_TINT_ALPHA = 0.18f

/**
 * Auto-retries for a failed catalog image: the first load plus
 * [MAX_IMAGE_AUTO_RETRIES] immediate re-requests, then the error slot
 * stays until the composition is recreated — there is deliberately no
 * tap-to-retry (A3 Proof 3: it swallowed the parent card's tap). The
 * bound is what keeps a permanently dead URL from re-requesting
 * forever. Pure so the bound is testable without Coil.
 */
internal const val MAX_IMAGE_AUTO_RETRIES = 2

internal fun shouldAutoRetryImage(attempt: Int, maxAutoRetries: Int = MAX_IMAGE_AUTO_RETRIES): Boolean =
    attempt < maxAutoRetries

/** Backoff before an auto-retry: 0.8/2 s — fast retries on a weak
 *  SIM link only add competing fetches (each also pays wsrv->direct). */
internal fun imageAutoRetryDelayMs(attempt: Int): Long = when (attempt) {
    0 -> 800L
    1 -> 2_000L
    else -> 4_000L
}

/**
 * Video audit issue 22 (Nov 2026): the delayed retry — a re-request 20 s
 * after the immediate retries are spent, so a tile that failed in a bad
 * moment gets a second chance once the network has had time to recover.
 * Pure so the bound is testable without Coil.
 *
 * Revyl 3407 (11 Dec 2026): one delayed retry was not enough — a poster
 * on the slow art proxy stalled past the 30 s deadline twice (the
 * deadline arms the delayed retry too), spent its single retry, and sat
 * on the error slot for the rest of the visit ("never loaded in the time
 * observed"). Three delayed retries give a visible tile ~60 s of second
 * chances; a permanently dead URL still stops after six fetches total
 * (1 + 2 immediate + 3 delayed), never forever.
 */
internal const val DELAYED_IMAGE_RETRY_MS: Long = 3_000L

/** Silent backoff: 1s, 2.5s, 5s, 10s — broken poster recovers
 *  while viewer still looking, not 20s later. */
internal fun delayedRetryDelayMs(delayedAttempts: Int): Long = when (delayedAttempts) {
    0 -> 5_000L
    1 -> 15_000L
    else -> 30_000L
}

internal const val MAX_DELAYED_IMAGE_RETRIES = 3

internal fun shouldDelayedRetryImage(delayedAttempts: Int): Boolean =
    delayedAttempts < MAX_DELAYED_IMAGE_RETRIES

/**
 * Screenshot pass 2, issue 6 (30 Nov 2026): the loading deadline — a
 * tile that cannot load in this long is a failed tile, not a loading
 * tile. A fetch that neither succeeds nor fails (the server trickling
 * bytes — the read timeout resets on every byte) shimmered for 1+ min
 * on the Search "For you" grid in the same pass that 503'd
 * /api/v1/facets and timed out a search, because the retries above only
 * run on failure and a stalled fetch never reaches them. Past the
 * deadline the loading slot paints the error slot instead, and the tile
 * is marked failed so the delayed retry gives the fetch a second chance
 * 20 s later. 30 s is generous for a healthy poster on the pass
 * device's connection (the same screenshots show other posters landing
 * in seconds) and cuts the stuck state by two thirds.
 */
internal const val IMAGE_LOADING_DEADLINE_MS: Long = 20_000L

/**
 * Video audit issue 27 (Nov 2026): how far a decoded bitmap's aspect may
 * stray from its slot before the slot fits it instead of cropping it —
 * 20% either way. A 2:3 slot crops art from 0.56 to 0.80; outside that
 * band the art is a different class (a 16:9 backdrop, a tall banner)
 * and cropping it ships a fragment. Pure, so the #27 regression test
 * pins the boundary without Coil.
 */
// 3864: 1.2 let a 16:9 backdrop crop ~11% of its sides in the
// ~1.58-aspect hero slot — Poison read OISON. Fit art that is more
// than a few percent off-slot; only near-exact art crop-fills.
internal const val WIDE_ART_FIT_THRESHOLD = 1.04f

/** Whether a bitmap of this size is the wrong shape for a slot of this aspect — fit it, never crop it. */
internal fun isWideArtForSlot(bitmapWidth: Int, bitmapHeight: Int, slotAspect: Float): Boolean {
    if (bitmapWidth <= 0 || bitmapHeight <= 0 || slotAspect <= 0f) return false
    val aspect = bitmapWidth.toFloat() / bitmapHeight.toFloat()
    return aspect > slotAspect * WIDE_ART_FIT_THRESHOLD ||
        aspect < slotAspect / WIDE_ART_FIT_THRESHOLD
}

/**
 * The blurred fill for [isWideArtForSlot] art: the bitmap downscaled to
 * a 32px-wide strip at the slot's aspect. Stretched back to the slot it
 * reads as a soft blur — no RenderEffect, so it works on every API level.
 * Pure, so the test pins the size without Coil.
 */
internal fun blurredFillBitmap(bitmap: Bitmap, slotAspect: Float): Bitmap {
    // Revyl 3411 (Dec 2026): the hardware guard below used to return the
    // input bitmap unchanged — "the fill is unblurred but still paints".
    // That was written when the fill was a nicety, but on a real device
    // Coil decodes hardware bitmaps by default, so the guard fired on
    // EVERY wide-art tile: the "blurred fill" was the full sharp image
    // stretched to the slot, and with the fitted image in the middle the
    // card rendered as three horizontal bands (The Runner, Insidious,
    // Predator: Badlands, The Love... — Revyl 3411 f1). A hardware
    // bitmap cannot be downscaled directly (createScaledBitmap throws), so copy
    // it to a software bitmap first — the copy is a GPU readback of a
    // small (<=360px) tile bitmap, cheap — then downscale as before.
    // A failure falls back to the input (the old unblurred behaviour),
    // never a crash. The SDK check comes first: HARDWARE exists only
    // from API 26 (minSdk 24), and the field reference itself would
    // throw below 26 — short-circuit && keeps it unread there, and the
    // check also satisfies lint's NewApi rule.
    val software = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        bitmap.config == Bitmap.Config.HARDWARE
    ) {
        runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return bitmap
    } else {
        bitmap
    }
    return try {
        val width = 32
        val height = (width / slotAspect.coerceAtLeast(0.1f)).toInt().coerceAtLeast(16)
        val scaled = Bitmap.createScaledBitmap(software, width, height, true)
        // Lane E: free the full-size hardware-readback copy now
        // instead of leaving its native memory to GC finalisation.
        if (software !== bitmap && software !== scaled) software.recycle()
        scaled
    } catch (_: Exception) {
        if (software !== bitmap) software.recycle()
        bitmap
    }
}

/**
 * Frame-audit H2 (29 Nov 2026): white-background logo art must never
 * render as a poster — a studio logo on a white field reads as a broken
 * blank tile, not artwork. Samples the decoded bitmap on an 8×8 grid:
 * true when at least 70% of the samples are near-white (all channels
 * ≥ 242). A real poster — even a bright one — keeps texture and shading
 * below that share; a logo on a pure white field clears it. Pure, so
 * the bound is testable without Coil.
 */
internal fun isWhiteLogoArt(bitmap: Bitmap): Boolean {
    if (bitmap.width <= 0 || bitmap.height <= 0) return false
    // Chunk-0 launch crash (29 Nov 2026): Coil 3 decodes hardware bitmaps
    // by default, and getPixel on one throws IllegalStateException
    // ("Software rendering doesn't support hardware bitmaps") on the main
    // thread — the process died the moment the first rail poster decoded
    // in a PosterCard. A hardware bitmap is never sampled: it cannot be
    // classified as white-logo art from here, and the try/catch below is
    // the second lock (a recycled bitmap throws the same way). Same guard
    // as ArtworkAccent.kt's rememberArtworkAccent. The SDK check comes
    // first: HARDWARE exists only from API 26 (minSdk 24), and the field
    // reference itself would throw below 26 — short-circuit && keeps it
    // unread there, and the check also satisfies lint's NewApi rule.
    // 3539 white cropped poster: Coil hardware bitmaps skipped this
    // gate entirely. Copy small software bitmap and sample it.
    val sampled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        bitmap.config == Bitmap.Config.HARDWARE
    ) {
        // Lane E: recycle the full-size readback copy once scaled.
        val copy = runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }
            .getOrNull() ?: return false
        val scaled = runCatching {
            Bitmap.createScaledBitmap(copy, 32, 48, true)
        }.getOrNull()
        if (scaled == null) {
            copy.recycle()
            return false
        }
        if (copy !== scaled) copy.recycle()
        scaled
    } else bitmap
    return try {
        var white = 0
        var total = 0
        for (gy in 0 until 8) {
            for (gx in 0 until 8) {
                val x = ((gx + 0.5f) * sampled.width / 8f).toInt().coerceIn(0, sampled.width - 1)
                val y = ((gy + 0.5f) * sampled.height / 8f).toInt().coerceIn(0, sampled.height - 1)
                val pixel = sampled.getPixel(x, y)
                total++
                if (android.graphics.Color.red(pixel) >= 242 &&
                    android.graphics.Color.green(pixel) >= 242 &&
                    android.graphics.Color.blue(pixel) >= 242
                ) {
                    white++
                }
            }
        }
        total > 0 && white * 100 / total >= 40
    } catch (_: Exception) {
        // Hardware-bitmap or recycled-buffer guard: never let sampling
        // crash composition — false means "render the poster", always safe.
        false
    }
}

/**
 * A4-F1: the short monogram a wide, short logo plate paints instead of the
 * full channel name — "Discover Pakistan" -> "DP", "Aaj Tak HD" -> "AT".
 * Two or more words give the first letter of each of the first two; one
 * word gives its first two letters; a name with no letter or digit in it
 * gives null, so the plate falls back to the mark alone. Pure so the
 * derivation is testable without Compose.
 */
fun channelMonogram(name: String?): String? {
    if (name.isNullOrBlank()) return null
    val words = name.trim().split(Regex("\\s+"))
        .map { word -> word.filter { it.isLetterOrDigit() } }
        .filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    return if (words.size == 1) {
        words[0].take(2).uppercase()
    } else {
        words.take(2).joinToString("") { it.first().toString() }.uppercase()
    }
}

/**
 * Limrun APK4761 live-logo flaw: registry logos arrive as `http://` or
 * protocol-relative URLs, and the logo host policy is https-only, so a
 * real logo was refused before Coil ever tried it and the plate sat on
 * the monogram. Upgrade the scheme (the same normalisation cast photos
 * already get); a host with no TLS still fails honestly to the
 * monogram, exactly as a refused URL did. Pure, and shared by the
 * plate and the prefetch so both warm/paint the identical URL (one
 * cache key, no second fetch). Blank stays null: no logo, monogram.
 */
internal fun liveLogoUrl(raw: String?): String? {
    val clean = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return when {
        clean.startsWith("//") -> "https:$clean"
        clean.startsWith("http://", ignoreCase = true) ->
            "https://" + clean.substring("http://".length)
        else -> clean
    }
}

/** Which plate a loaded channel logo sits on so the logo itself reads. */
internal enum class LogoPlateTone { Dark, Light }

/**
 * Limrun APK4761: every loaded logo used to flip its plate white, so a
 * white-on-transparent logo vanished into a blank white box while the
 * next channel showed a dark monogram — inconsistent boxes, real logos
 * invisible. The plate now follows the artwork: an opaque logo keeps
 * a plate matching its own background (no foreign box around it), a
 * transparent logo's ink decides (light ink on the dark plate, dark
 * or coloured ink on the light plate). No bitmap (missing, broken,
 * still loading) is [LogoPlateTone.Dark], the monogram plate, so the
 * plate never flashes white before the logo lands. Pure.
 */
internal fun logoPlateTone(visibleLuminance: Float?, opaqueShare: Float): LogoPlateTone {
    val luminance = visibleLuminance ?: return LogoPlateTone.Dark
    return if (opaqueShare >= 0.85f) {
        if (luminance >= 0.5f) LogoPlateTone.Light else LogoPlateTone.Dark
    } else {
        if (luminance >= 0.62f) LogoPlateTone.Dark else LogoPlateTone.Light
    }
}

/** Sampled [logoPlateTone] for a decoded logo; sampling failure keeps
 *  the light plate dark logos have always sat on. */
internal fun logoPlateTone(bitmap: Bitmap): LogoPlateTone {
    if (bitmap.width <= 0 || bitmap.height <= 0) return LogoPlateTone.Dark
    val sampled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        bitmap.config == Bitmap.Config.HARDWARE
    ) {
        // Lane E: recycle the full-size readback copy once scaled.
        val copy = runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }
            .getOrNull() ?: return LogoPlateTone.Light
        val scaled = runCatching {
            Bitmap.createScaledBitmap(copy, 32, 32, true)
        }.getOrNull()
        if (scaled == null) {
            copy.recycle()
            return LogoPlateTone.Light
        }
        if (copy !== scaled) copy.recycle()
        scaled
    } else bitmap
    return try {
        var visible = 0
        var opaque = 0
        var total = 0
        var luminanceSum = 0.0
        for (gy in 0 until 16) {
            for (gx in 0 until 16) {
                val x = ((gx + 0.5f) * sampled.width / 16f).toInt()
                    .coerceIn(0, sampled.width - 1)
                val y = ((gy + 0.5f) * sampled.height / 16f).toInt()
                    .coerceIn(0, sampled.height - 1)
                val pixel = sampled.getPixel(x, y)
                total++
                val alpha = android.graphics.Color.alpha(pixel)
                if (alpha > 200) opaque++
                if (alpha > 32) {
                    visible++
                    luminanceSum += (
                        0.2126 * android.graphics.Color.red(pixel) +
                            0.7152 * android.graphics.Color.green(pixel) +
                            0.0722 * android.graphics.Color.blue(pixel)
                        ) / 255.0
                }
            }
        }
        if (visible == 0 || total == 0) {
            LogoPlateTone.Dark
        } else {
            logoPlateTone(
                visibleLuminance = (luminanceSum / visible).toFloat(),
                opaqueShare = opaque.toFloat() / total,
            )
        }
    } catch (_: Exception) {
        LogoPlateTone.Light
    }
}

/**
 * Which surface the fallback paints for. A poster tile is small, so the
 * near-black tile gradient reads as a designed tile; the full-bleed hero
 * is the one surface big enough that the same gradient reads as an empty
 * black void (B1, home review Nov 2026), so the hero gets a jade-tinted
 * gradient and a full-strength mark instead.
 */
enum class FallbackTone { Tile, Hero }

/**
 * The dark placeholder every failed catalog image falls back to. Colours come only from
 * the theme, never a literal, so a re-brand from `brand.properties` restyles this with the
 * rest of the app.
 */
@Composable
fun ImageFallbackCard(
    modifier: Modifier = Modifier,
    label: String? = null,
    tone: FallbackTone = FallbackTone.Tile,
    large: Boolean = false,
    /**
     * A4-F1 (Nov 2026): the short monogram ("DP") a wide, short plate
     * paints beside the mark instead of the full label — a channel name
     * plus a 48dp mark never fit the 60%-of-16:9 logo box, so the Robo
     * capture showed the mark with no text at all. Null keeps the mark +
     * full label column (posters); see [channelMonogram] for the
     * derivation. Only the logo plate passes one.
     */
    monogram: String? = null,
    /**
     * Audit #7 (Nov 2026): bottom clearance for the centred mark + label
     * column — a ranked [PosterCard] passes its numeral's height, so the
     * column's centre shifts up by half the clearance and a two- or
     * three-line title never reaches the numeral's bottom-left zone.
     * Defaults to none: every other caller keeps its centred fallback.
     */
    bottomClearance: Dp = 0.dp,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                // F6 (Batch A): the placeholder is a branded gradient, not a flat
                // surface — a failed or missing poster still reads as a designed
                // tile, and the title under the mark says which title it is.
                Brush.verticalGradient(
                    if (tone == FallbackTone.Hero) {
                        listOf(RaddHeroPlaceholderHigh, RaddHeroPlaceholderLow)
                    } else {
                        listOf(RaddPlaceholderHigh, RaddPlaceholderLow)
                    },
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        // A4-F1: on a wide, short plate the monogram sits beside the mark
        // in a Row — the full name under a 48dp mark overflowed the
        // ~64dp-tall plate, so the label never painted at all. The card
        // below already prints the channel name; the Row only needs the
        // two letters. Everywhere else the mark + label column stands.
        if (large && monogram != null) {
            // APK4740 logo placeholder flaw: a fixed 48dp mark + text +
            // 8dp padding clipped/overlapped inside the 56x40dp Live
            // row plate. Size the mark to the plate it actually gets.
            androidx.compose.foundation.layout.BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val markSize = minOf(maxHeight * 0.55f, maxWidth * 0.34f, 48.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    RaddStreamMark(
                        diameter = markSize,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = monogram,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            return@Box
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            // Audit #7: the bottom clearance lifts the whole centred
            // column — the Box centres what is left, so the mark + title
            // sit half a clearance above centre, clear of a rank numeral.
            modifier = Modifier.padding(8.dp).padding(bottom = bottomClearance),
        ) {
            // Screenshot-fix D4 (2026-11-16): the tile fallback read as a
            // broken dark box — a 30dp mark and a two-line titleSmall that
            // truncated mid-word ("The Gentlemen (Season 1 - 2) Du...").
            // The mark is bigger and the full title gets three lines, so a
            // failed poster still names its title instead of looking empty.
            RaddStreamMark(
                diameter = if (tone == FallbackTone.Hero || large) 48.dp else 40.dp,
                color = MaterialTheme.colorScheme.primary.copy(
                    alpha = if (tone == FallbackTone.Hero || large) 1f else 0.55f,
                ),
            )
            // Session 121 (P-15): the label is the title itself, never punctuation.
            // A label with no letter or digit in it — a "?" from a mistyped title, or
            // a stray symbol — renders as the mark alone instead of a stray glyph.
            // F6: the full title, up to three lines — the initials ("AL") told a
            // viewer nothing about which title failed to load.
            val safeLabel = label?.takeIf { it.any { ch -> ch.isLetterOrDigit() } }
            if (!safeLabel.isNullOrBlank()) {
                Text(
                    text = safeLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = if (large) MaterialTheme.typography.titleMedium
                    else MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** Reaches the Application-owned sizing singleton from any composable — the [com.raddstream.app.brand.Brand]
 *  "read it anywhere" convenience, but for a DI object that must observe DataStore rather than BuildConfig. */
internal fun imageSizingHolder(context: Context): ImageSizingHolder =
    EntryPointAccessors.fromApplication(
        context.applicationContext,
        ImageSizingEntryPoint::class.java,
    ).imageSizingHolder()

/**
 * P1 goldens (Nov 2026): the nullable form of [imageSizingHolder].
 * [EntryPointAccessors.fromApplication] throws IllegalStateException
 * when there is no Application in the context — Paparazzi/Layoutlib
 * and @Preview — so a caller that can render without the live holder
 * (CatalogImage, whose seed values are the same as a first frame's)
 * takes null here instead of crashing. Callers that cannot work
 * without the holder (PosterPrefetch) keep the throwing form.
 */
internal fun imageSizingHolderOrNull(context: Context): ImageSizingHolder? =
    try {
        imageSizingHolder(context)
    } catch (_: IllegalStateException) {
        null
    }

/** Phase 7 (M4): the server settings, read the same way — the art policy needs the configured host. */
internal fun serverSettingsRepository(context: Context): ServerSettingsRepository =
    EntryPointAccessors.fromApplication(
        context.applicationContext,
        ImageSizingEntryPoint::class.java,
    ).serverSettingsRepository()

/** P1 goldens (Nov 2026): the nullable form of [serverSettingsRepository], same reason as [imageSizingHolderOrNull]. */
internal fun serverSettingsRepositoryOrNull(context: Context): ServerSettingsRepository? =
    try {
        serverSettingsRepository(context)
    } catch (_: IllegalStateException) {
        null
    }

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ImageSizingEntryPoint {
    fun imageSizingHolder(): ImageSizingHolder
    fun serverSettingsRepository(): ServerSettingsRepository
}

/**
 * Bundled seed art (`file:///android_asset/bundled_posters/…`): decode the
 * asset directly. Coil's file fetcher treats that address as a filesystem
 * path on some versions and the first-open hero/rails painted blank teal
 * placeholders while network posters loaded (3472). The bytes are in the
 * APK; AssetManager is the one reader that always works. Its own
 * composable so its remember slots never alias the network path's.
 */
@Composable
private fun BundledCatalogImage(
    bundledPath: String,
    targetWidthPx: Int,
    targetHeightPx: Int,
    contentDescription: String?,
    modifier: Modifier,
    alignment: Alignment,
    contentScale: ContentScale,
    fallbackLabel: String?,
    fallbackTone: FallbackTone,
    fallbackLarge: Boolean,
    fallbackBottomClearance: Dp,
    monogram: String?,
    onBitmap: ((Bitmap?) -> Unit)?,
    onLoadFailed: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    // Paparazzi determinism (3487): the async decode below races the
    // snapshot capture — the record run caught 1 of 4 identical
    // bundled-art tiles decoded (and the hero painted), the verify
    // run caught a different subset, so homeLoaded/searchDiscovery
    // diffed on every re-record. Inspection mode (Paparazzi goldens,
    // @Preview — the same seam the entrance animations already use)
    // decodes synchronously in remember, so the first frame is the
    // settled frame: every tile paints its art, every run. The
    // shipped app never sets inspection mode, so its async path is
    // unchanged.
    val inInspectionMode = LocalInspectionMode.current
    // Team5 lightness: process-wide bundled cache — before this every
    // screen return re-decoded the asset and flashed the fallback card
    // (no-reload violation), and duplicate tiles each held their own
    // full-size bitmap. A cache hit paints on the first frame.
    val cacheKey = "$bundledPath@${targetWidthPx}x$targetHeightPx"
    var bundledBitmap by remember(cacheKey, inInspectionMode) {
        mutableStateOf(
            bundledArtCache.get(cacheKey)
                ?: if (inInspectionMode) decodeBundledAsset(context, bundledPath, targetWidthPx, targetHeightPx)
                    ?.also { bundledArtCache.put(cacheKey, it) } else null,
        )
    }
    var bundledFailed by remember(bundledPath, inInspectionMode) {
        mutableStateOf(inInspectionMode && bundledBitmap == null)
    }
    if (inInspectionMode) {
        // Report the already-known result as the composition applies,
        // not from a launched effect whose timing against the capture
        // is the race being removed: the caller's onBitmap/onLoadFailed
        // state (white-logo swap, hero last-art, slide drop) must be
        // settled in the same frame the bitmap paints.
        val settledBitmap = bundledBitmap
        SideEffect {
            if (settledBitmap != null) {
                onBitmap?.invoke(settledBitmap)
            } else {
                onLoadFailed?.invoke()
            }
        }
    } else {
        LaunchedEffect(cacheKey) {
            if (bundledBitmap != null) { onBitmap?.invoke(bundledBitmap); return@LaunchedEffect }
            val decoded = withContext(Dispatchers.IO) {
                decodeBundledAsset(context, bundledPath, targetWidthPx, targetHeightPx)
                    ?.also { bundledArtCache.put(cacheKey, it) }
            }
            if (decoded != null) {
                bundledBitmap = decoded
                onBitmap?.invoke(decoded)
            } else {
                bundledFailed = true
                // 3487: a missing/corrupt bundled asset is definitive -
                // report it so the caller can swap art / drop the slide.
                onLoadFailed?.invoke()
            }
        }
    }
    val bitmap = bundledBitmap
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = modifier,
            alignment = alignment,
            contentScale = contentScale,
        )
    } else {
        ImageFallbackCard(
            label = fallbackLabel,
            monogram = monogram,
            modifier = modifier,
            tone = fallbackTone,
            large = fallbackLarge,
            bottomClearance = fallbackBottomClearance,
        )
    }
}

/** The one bundled-asset decode, shared by the async shipped path and
 *  the synchronous inspection-mode path in [BundledCatalogImage]. */
/** Bundled art cache: 6 MB LRU by decoded bytes — a handful of heroes/rails, never a RAM tier rival. */
private val bundledArtCache = object : android.util.LruCache<String, Bitmap>(6 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
}

private fun decodeBundledAsset(
    context: Context,
    bundledPath: String,
    targetWidthPx: Int,
    targetHeightPx: Int,
): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.assets.open(bundledPath).use { BitmapFactory.decodeStream(it, null, bounds) }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = bundledDecodeSampleSize(bounds.outWidth, bounds.outHeight, targetWidthPx, targetHeightPx)
    }
    context.assets.open(bundledPath).use { BitmapFactory.decodeStream(it, null, opts) }
}.getOrNull()

private val TMDB_DISK_KEY_REGEX = Regex("/t/p/(?:w(\\d+)|original)/")

/**
 * Stable disk-cache key for catalog art, normalized across size and
 * proxy variants of the SAME artwork. Before this, the key was the
 * raw display URL (only utm_* stripped), so one poster was stored
 * and re-downloaded once per variant: wsrv w185/w342 for rails,
 * direct w342 for thumbs, direct w500 for detail, direct w780 for
 * hero — every surface and every metered/Wi-Fi flip missed the disk
 * cache on a slow SIM link.
 *
 * Normalization: unwrap wsrv to its direct URL, collapse the TMDB
 * size segment to a coarse bucket (s = w342 and below, l = above,
 * so focal art never upscales a rail-sized copy), strip utm_*.
 * Every other param (signature, art id) still names a different
 * image, so signed /api/v1/art handles stay distinct. Pure.
 */
internal fun catalogDiskCacheKey(url: String): String {
    val wsrvWidth = if (PosterUrlPolicy.isWsrvUrl(url)) {
        url.substringAfter('?', "").split('&')
            .firstOrNull { it.startsWith("w=") }
            ?.substringAfter('=')?.toIntOrNull()
    } else {
        null
    }
    val direct = PosterUrlPolicy.directUrlOfWsrv(url) ?: url
    val tmdb = TMDB_DISK_KEY_REGEX.find(direct)
    val normalized = if (tmdb != null) {
        val width = wsrvWidth ?: tmdb.groupValues[1].toIntOrNull() ?: Int.MAX_VALUE
        val bucket = if (width <= 342) "s" else "l"
        direct.replace(tmdb.value, "/t/p/_$bucket/")
    } else {
        direct
    }
    val q = normalized.indexOf('?')
    if (q < 0) return normalized
    val kept = normalized.substring(q + 1).split('&').filter { part ->
        part.isNotEmpty() && !part.substringBefore('=').startsWith("utm_")
    }
    val base = normalized.substring(0, q)
    return if (kept.isEmpty()) base else base + "?" + kept.joinToString("&")
}
