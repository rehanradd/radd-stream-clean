package com.raddstream.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.images.ImageSurface
import com.raddstream.app.network.models.isUsableArtUrl
import com.raddstream.app.ui.components.isHeroPlaceholderArtUrl
import com.raddstream.app.ui.components.posterCandidateUrls
import com.raddstream.app.ui.components.prefetchPosterArt
import dagger.hilt.android.qualifiers.ApplicationContext
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.UserRegion
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.openAudioEffective
import com.raddstream.app.repository.CatalogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

/** Team A: focus/hover/long-press prewarm dedupe window per title. */
internal const val PREWARM_DEDUPE_MS: Long = 20_000L

internal fun shouldPrewarmDetail(lastPrewarmMs: Long?, nowMs: Long): Boolean =
    lastPrewarmMs == null || (nowMs >= lastPrewarmMs && nowMs - lastPrewarmMs >= PREWARM_DEDUPE_MS)

/**
 * Audit 2026-12-13 — poster-press detail prefetch.
 *
 * A poster tap used to start the detail fetch cold at navigation time.
 * The press now fires [prefetch] on finger-down (PosterCard's
 * interaction source, provided by NavGraph), and the click fires it
 * again as a backstop for non-poster entries: the detail request
 * starts while the finger is still down / the navigation animation
 * runs, and the detail screen's own load joins the in-flight call
 * through the repository's detail coalescing instead of firing a
 * second identical request. Silent throughout — a failed prefetch
 * leaves the tap exactly as it was, and
 * [CatalogRepository.prefetchDetailFor] never throws.
 *
 * Instant gaps: the prefetch must ask for exactly what the detail
 * load will ask for, or coalescing cannot join them. Detail loads
 * with `audio = detailWarmAudio(userRegion)` (and `warm = true` on
 * the v1 route), so this mirrors both: the same region flow Detail
 * collects, the same audio word, and the warm flag — a press is
 * committed intent, unlike the similar-rail speculation, which stays
 * non-warm. Prefetching with no audio used to key the call under a
 * different coalesce/cache entry than Detail's Hindi/English call,
 * so Detail fired a duplicate request anyway.
 */

@HiltViewModel
class PosterPrefetchViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    settingsRepository: ServerSettingsRepository,
    @ApplicationContext private val appContext: Context,
    /** Predictive prewarm mint starter; null in hand-built tests. */
    private val mintWarmStarter: MintWarmStarter? = null,
) : ViewModel() {

    // Mirrored exactly as DetailViewModel mirrors it: the default
    // until DataStore answers, then the viewer's stored region. No
    // await on the press path — reading the store first would spend
    // the finger-down head start this exists to win.
    private var userRegion: String = UserRegion.DEFAULT

    init {
        viewModelScope.launch {
            settingsRepository.userRegion.collect { region -> userRegion = region }
        }
    }

    // Team A: focus/hover can sweep many tiles; one detail+recipe warm
    // per title per window is enough (repository coalescing is the
    // second guard, art prefetch repeat was the waste).
    private val lastPrewarmMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun prefetch(post: Post) {
        // Language posters share one id: the card language is
        // part of the warm identity, or a Tamil press inside the
        // Hindi window would skip its own detail warm.
        val baseKey = post.workId?.takeIf { it > 0 }?.let { "w$it" } ?: "p${post.id}"
        val key = baseKey + ":" + (post.openAudioEffective ?: "")
        val nowMs = System.currentTimeMillis()
        // Team C (APK4480 Detail blank ~6s): seed the optimistic
        // header BEFORE the prewarm dedupe return — a title warmed
        // on focus/hover, then tapped after the post cache cleared,
        // hit the dedupe and Detail first frame was skeleton-only
        // with no title/Play. Remembering is cheap and idempotent;
        // only the network/art warm dedupes.
        catalogRepository.rememberPost(post)
        if (!shouldPrewarmDetail(lastPrewarmMs[key], nowMs)) return
        if (lastPrewarmMs.size > 128) lastPrewarmMs.clear()
        lastPrewarmMs[key] = nowMs
        // b3745: warm Detail ART, not just JSON — backdrop at Hero
        // parity, else poster at DetailPoster. Both Detail surfaces
        // decode FILL (centred backdrop, fitWideArt=false poster),
        // which is prefetchPosterArt's default effective fit.
        val audio = detailWarmAudio(userRegion, post.openAudioEffective)
        // Warm the recipe shelf while detail JSON flies: gate, ETag
        // and caps live inside prefetchBatch, so this is one cheap
        // ask (304 when the Home queue already asked), never a
        // second mint race. Mint itself still waits for detail,
        // because print choice needs it.
        viewModelScope.launch {
            runCatching { mintWarmStarter?.prefetchBatch(listOf(post)) }
        }
        viewModelScope.launch {
            val detail = catalogRepository.prefetchDetailFor(
                post, audio = audio, warm = true,
            )
            // Predictive prewarm (24 Dec): press/focus/hover/
            // long-press is committed intent — start the best+2
            // mint race now, not only the detail JSON, so Play
            // on Detail joins a running/won race. Gate inside
            // the starter: busy/Data Saver/Battery Saver keep
            // this detail-only, never stealing bandwidth.
            if (detail != null) {
                mintWarmStarter?.warmPost(
                    post, detail,
                    com.raddstream.app.player.recipe.MintWarmSource.PRESS,
                    intent = true,
                )
            }
        }
        val backdrop = post.backdropList.map { it.trim() }.firstOrNull {
            it.isNotEmpty() && it != post.posterUrl?.trim() &&
                isUsableArtUrl(it) && !isHeroPlaceholderArtUrl(it)
        }
        viewModelScope.launch {
            if (backdrop != null) {
                prefetchPosterArt(appContext, listOf(backdrop), surface = ImageSurface.Hero)
            } else {
                posterCandidateUrls(post).firstOrNull()?.let {
                    prefetchPosterArt(appContext, listOf(it), surface = ImageSurface.DetailPoster)
                }
            }
        }
    }
}
