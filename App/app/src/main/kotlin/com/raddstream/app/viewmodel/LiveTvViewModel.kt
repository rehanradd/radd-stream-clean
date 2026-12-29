package com.raddstream.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MimeTypes
import com.raddstream.app.network.models.LiveTvChannel
import com.raddstream.app.network.models.LiveTvChannelsResponse
import com.raddstream.app.player.FlowNeverStopPolicy
import com.raddstream.app.player.PlayerSessionStore
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.repository.LiveTvDeadChannelsRepository
import com.raddstream.app.repository.LiveTvFavouritesRepository
import com.raddstream.app.ui.screens.categoryLabel
import com.raddstream.app.ui.screens.countryLabel
import com.raddstream.app.ui.screens.languageLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import retrofit2.HttpException

/**
 * The Live TV tab's state: one server fetch, then client-side filtering.
 *
 * The served list is 759 channels (measured 2026-11-16 — the "17
 * channels" the old comment claimed is years stale), a 167 KB body, so
 * the category chips and the name search filter the rows already on the
 * device instead of a network round-trip per tap. The endpoint's own
 * `?category=` filter stays available for a day the list grows large
 * enough to page.
 *
 * A channel is played by its signed `stream_id` handle through the existing
 * player — this ViewModel never holds, shows or routes an upstream URL.
 *
 * App-design audit #13: the last good list is cached on this device, so a
 * down server shows yesterday's channels (labelled as cached) instead of
 * a dead tab. The tab itself is never hidden — the backend fix for the
 * 503 is a server job; the app's job is to fail gracefully.
 */
@HiltViewModel
class LiveTvViewModel @Inject constructor(
    private val repository: CatalogRepository,
    private val favouritesRepository: LiveTvFavouritesRepository,
    private val deadChannelsRepository: LiveTvDeadChannelsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    data class UiState(
        val isLoading: Boolean = true,
        val channels: List<LiveTvChannel> = emptyList(),
        val categories: List<String> = emptyList(),
        val selectedCategory: String? = null,
        val query: String = "",
        val error: String? = null,
        /** True when [channels] are the saved list, not a fresh fetch. */
        val showingCached: Boolean = false,
        /** When the saved list in [channels] was stored (epoch millis), or null when fresh or unknown. */
        val cachedAtMillis: Long? = null,
        /** The starred channel ids, from Room — the star survives a tab change and a fresh fetch. */
        val favoriteChannelIds: Set<Int> = emptySet(),
        /** True while the Favourites chip owns the grid: only starred channels show. */
        val showFavoritesOnly: Boolean = false,
        /**
         * NV-3 (Dec 2026): the channel ids this device has learned are
         * dead — see [LiveTvDeadChannelsRepository]. The grid marks them
         * instead of letting the viewer pay a player round-trip to find out.
         */
        val deadChannelIds: Set<Int> = emptySet(),
        /**
         * NV-3: the one-shot notice from a dead channel's re-check — shown
         * once by the screen, then cleared. Null when there is nothing to say.
         */
        val deadNotice: String? = null,
    ) {
        /** What the grid shows: favourites first, then the chosen category, then the search across name + language + country + category. */
        val visibleChannels: List<LiveTvChannel>
            get() {
                val byFavourites = if (showFavoritesOnly) {
                    channels.filter { it.id in favoriteChannelIds }
                } else {
                    channels
                }
                val byCategory = if (selectedCategory == null) {
                    byFavourites
                } else {
                    byFavourites.filter { it.category.trim().equals(selectedCategory.trim(), ignoreCase = true) }
                }
                val needle = query.trim().lowercase()
                val searched = if (needle.isEmpty()) {
                    byCategory
                } else {
                    byCategory.filter { liveTvChannelMatches(it, needle) }
                }
                // Favourites first, dead last (the comment above always
                // promised favourites first; the code never sorted).
                return liveTvVisibleOrder(searched, favoriteChannelIds, deadChannelIds)
            }
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState = _uiState.asStateFlow()

    /**
     * Perf (Scope A): nothing loads in init any more. This
     * ViewModel is obtained by Home (for its Live TV rail) and by
     * Search (for channel matches) as well as by the Live TV tab,
     * so init used to pay a synchronous SharedPreferences + Gson
     * decode of ~759 channels on Main AND a full channel fetch on
     * every Home entry, before the rail was even scrolled to.
     * [ensureLoaded] is the visible-surface trigger instead: the
     * Live TV screen on entry, the Home rail item when it composes
     * near the viewport, Search when a query can match a channel.
     * Idempotent per instance, so a surface re-entering (or the
     * rail recomposing) never refetches.
     */
    private var loadStarted = false

    /** True once a fresh fetch has landed; a late cache paint must never overwrite it. */
    @Volatile private var freshLoaded = false

    fun ensureLoaded() {
        if (loadStarted) return
        loadStarted = true
        // E2 slice 1: the starred ids are a Room flow, so a star tapped on
        // the grid lands in the state on its own — the ViewModel never
        // re-reads the table, and a star survives leaving the tab because
        // the row outlives the screen that wrote it.
        viewModelScope.launch {
            favouritesRepository.observeFavoriteIds().collect { ids ->
                _uiState.update { it.copy(favoriteChannelIds = ids) }
            }
        }
        // NV-3 (Dec 2026): the learned-dead ids ride the same flow shape
        // as the stars, so the grid repaints its marks on its own.
        viewModelScope.launch {
            deadChannelsRepository.observeDeadIds().collect { ids ->
                _uiState.update { it.copy(deadChannelIds = ids) }
            }
        }
        // Live TV review D1: stale-while-revalidate — paint the saved list
        // at once, then refresh behind it. The skeleton only runs when
        // there is nothing at all to show; the 45 s budget and the one
        // silent retry stay untouched.
        // Perf (Scope A): "at once" is now an IO decode published
        // back to Main, racing the refresh below — whichever lands
        // first paints, and [freshLoaded] keeps a slow cache decode
        // from overwriting fresh channels.
        viewModelScope.launch { publishCachedIfStillEmpty() }
        refresh()
    }

    /**
     * Paint the saved list if nothing fresher is on screen yet.
     * Decode + usable/dedupe transforms (759 rows) run off Main;
     * only the immutable snapshot publishes, on Main.
     * Video-audit #9 (Nov 2026): the cached list is de-duplicated
     * too, so a stale cache cannot resurrect a duplicate the fresh
     * fetch removed.
     */
    private suspend fun publishCachedIfStillEmpty() {
        val cached = loadCache() ?: return
        val prepared = withContext(Dispatchers.Default) {
            val usableCached = liveTvUsableChannels(cached.channels)
            Triple(
                deduplicateLiveTvChannels(usableCached),
                liveTvUsableCategories(cached.categories, usableCached),
                cached.savedAtMillis,
            )
        }
        if (freshLoaded) return
        _uiState.update { state ->
            if (freshLoaded || state.channels.isNotEmpty()) {
                state
            } else {
                state.copy(
                    channels = prepared.first,
                    categories = prepared.second,
                    showingCached = true,
                    cachedAtMillis = prepared.third,
                )
            }
        }
    }

    private var refreshJob: Job? = null

    fun refresh() {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("livetv", "refresh")
        // A refresh before any surface asked to load is still a
        // load: start the collectors + cache paint with it, once.
        if (!loadStarted) {
            ensureLoaded()
            return
        }
        // Live TV review D9: one fetch at a time — a double-tap Retry must
        // not spawn a second fetch whose late failure could overwrite
        // fresh channels with the cached list + error.
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val response = fetchChannelsWithRetry()
                // Lane 9 wire guard: a 200 with success:false, a null
                // channel list, or rows none of which can play is a
                // broken answer, not an empty registry — it must land
                // in the cache+error path below, never overwrite the
                // last good list (in memory or on disk) with nothing.
                // Perf (Scope A): usable/dedupe transforms over
                // ~759 rows and the cache Gson encode all run off
                // Main; only the snapshot publishes here.
                val usable = withContext(Dispatchers.Default) {
                    liveTvUsableResponse(response)
                } ?: throw IOException("live tv channels response not usable")
                val channels = withContext(Dispatchers.Default) {
                    deduplicateLiveTvChannels(usable.channels)
                }
                freshLoaded = true
                saveCache(usable.channels, usable.categories)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        channels = channels,
                        categories = usable.categories.toList(),
                        error = null,
                        showingCached = false,
                        cachedAtMillis = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Audit #13/#14: plain words, never a raw code — and the
                // last good list stays on screen when there is one.
                // A fresh list already on screen is that last good
                // list: a failed re-refresh must not replace it with
                // the older disk copy.
                if (freshLoaded && _uiState.value.channels.isNotEmpty()) {
                    _uiState.update {
                        it.copy(isLoading = false, error = LIVE_TV_TROUBLE)
                    }
                    return@launch
                }
                val cached = loadCache()
                if (cached != null) {
                    val prepared = withContext(Dispatchers.Default) {
                        val usableCached = liveTvUsableChannels(cached.channels)
                        Triple(
                            deduplicateLiveTvChannels(usableCached),
                            liveTvUsableCategories(cached.categories, usableCached),
                            cached.savedAtMillis,
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            channels = prepared.first,
                            categories = prepared.second,
                            error = LIVE_TV_TROUBLE,
                            showingCached = true,
                            cachedAtMillis = prepared.third,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(isLoading = false, error = LIVE_TV_TROUBLE)
                    }
                }
            }
        }
    }

    /**
     * Screenshot-fix (2026-11-16): the channel list is a 167 KB body and
     * the phone that photographed an empty Live TV tab was on a 2-25 KB/s
     * connection — one stalled read must not be the whole story. One
     * silent retry for a transport failure (a read timeout is an
     * [IOException]) before the error/cache path in [refresh] below; a
     * second failure is the error, not a third attempt. Cancellation
     * aborts at once, never retries.
     */
    private suspend fun fetchChannelsWithRetry(): LiveTvChannelsResponse {
        var attempt = 0
        while (true) {
            attempt++
            try {
                return repository.getLiveTvChannels()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                if (attempt >= LIVE_TV_FETCH_MAX_ATTEMPTS) throw error
                delay(LIVE_TV_FETCH_RETRY_DELAY_MS)
            } catch (error: HttpException) {
                // Lane 7: 429/5xx is the server busy, not the list gone —
                // same one silent retry as a transport failure. A 4xx
                // refusal is final and surfaces at once.
                if (!liveTvHttpFailureIsTransient(error.code()) ||
                    attempt >= LIVE_TV_FETCH_MAX_ATTEMPTS
                ) throw error
                delay(LIVE_TV_FETCH_RETRY_DELAY_MS)
            }
        }
    }

    /** Gson encode + prefs write on IO, never Main (Scope A). */
    private suspend fun saveCache(channels: List<LiveTvChannel>, categories: List<String>) {
        try {
            val json = LiveTvCache.encodeOffMain(channels, categories)
            withContext(Dispatchers.IO) {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CACHED_LIST, json)
                    .apply()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A failed cache write is silent: the fresh list is
            // already on screen.
        }
    }

    /** Prefs read + Gson decode on IO, never Main (Scope A). */
    private suspend fun loadCache(): LiveTvCache.DecodedCache? = try {
        val json = withContext(Dispatchers.IO) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CACHED_LIST, null)
        }
        LiveTvCache.decodeOffMain(json)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    companion object {
        const val LIVE_TV_TROUBLE =
            "Live TV is having trouble right now. Check your connection or try again."
        private const val PREFS_NAME = "live_tv_cache"
        private const val KEY_CACHED_LIST = "cached_list"
        /** One silent retry of a failed channel fetch — see [fetchChannelsWithRetry]. */
        private const val LIVE_TV_FETCH_MAX_ATTEMPTS = 2
        private const val LIVE_TV_FETCH_RETRY_DELAY_MS = 1_000L
    }

    fun onCategorySelected(category: String?) {
        // A category is a different view from Favourites, not a refinement
        // of it — picking one leaves the starred-only grid behind.
        _uiState.update { it.copy(selectedCategory = category, showFavoritesOnly = false) }
    }

    fun onQueryChanged(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    /**
     * E2 slice 1: the Favourites chip owns the grid while it is selected.
     * It is its own view, not a category — turning it on clears the
     * category, and turning it off returns to All. The search still
     * narrows inside it: a query plus Favourites finds the starred channel
     * whose name matches, not the whole starred list.
     */
    fun onFavouritesSelected(show: Boolean) {
        _uiState.update {
            it.copy(showFavoritesOnly = show, selectedCategory = if (show) null else it.selectedCategory)
        }
    }

    /** Stars or unstars the channel; the Room flow above repaints the grid. */
    fun toggleFavorite(channelId: Int) {
        com.raddstream.app.diagnostics.DiagnosticsBus.recordScreenAction("livetv", "favorite-toggle")
        viewModelScope.launch {
            favouritesRepository.toggleFavorite(channelId)
        }
    }

    private var warmJob: Job? = null
    private var lastWarmedHandle: String? = null

    /**
     * Batch C — warm one channel's link in the background, on tap.
     *
     * The tap navigates straight to the player with a cold handle, so the
     * player pays the server's live resolve (~1.6 s for a live channel,
     * measured 2026-11-14) inside "Finding your video". This ask is
     * metadata only (`GET /api/v1/stream?redirect=0`): on a cache miss the
     * server live-resolves the link and banks the answer, so the player's
     * redirector 302s from cache instead. It runs in parallel with the
     * navigation — it never gates it — and a warm that fails is silent:
     * Play still works, it just waits on the first bytes again. Same shape
     * as DetailViewModel.warmScopeLink, and the same guard
     * ([shouldWarmHandle]). No byte seed here — HLS is a live playlist,
     * not a file — and no warm store: the player never calls
     * `resolveStream` at start (it follows the redirector's 302), so the
     * banked server answer is the whole mechanism.
     *
     * NV-3 (Dec 2026): the warm is also the learning signal. A server
     * refusal ([HttpException] — the handle is dead) marks the channel
     * dead, so the grid shows it next time instead of sending another
     * viewer into the player to find out. A transport failure never
     * marks: a dead network is not a dead channel. A warm that succeeds
     * clears the mark, so a recovered channel un-marks itself.
     */
    fun warmChannel(channel: LiveTvChannel) {
        val streamId = channel.streamId
        if (!shouldWarmHandle(streamId, lastWarmedHandle)) return
        warmJob?.cancel()
        warmJob = viewModelScope.launch {
            val warmed = runCatching {
                withTimeout(30_000) { repository.resolveStream(streamId) }
            }
            if (warmed.isSuccess) {
                lastWarmedHandle = streamId
                deadChannelsRepository.clearDead(channel.id)
            } else {
                val error = warmed.exceptionOrNull()
                // Lane 7 flaw fix: ANY HttpException used to mark dead —
                // a 429 rate-limit or a 502/503 server hiccup buried a
                // live channel dead-last in prefs forever. Only the
                // server saying the handle is gone (404/410) is dead;
                // 429/5xx/403 is transient and never marks.
                if (error is HttpException && liveTvHttpFailureIsDead(error.code())) {
                    deadChannelsRepository.markDead(channel.id)
                }
            }
        }
    }

    /**
     * NV-3 (Dec 2026): the tap on a channel the grid already marks dead.
     * It must NOT open the player — that round-trip is what the mark
     * exists to save. Instead it re-presses the same cheap metadata call
     * the warm makes: if the server answers now, the mark clears and the
     * channel plays; if the server still refuses, the mark stays and the
     * screen says so once ([deadNotice]). A transport failure says
     * so too, without marking — the channel may be fine, the network is not.
     */
    private var recheckJob: Job? = null

    fun recheckDeadChannel(channel: LiveTvChannel, onPlay: (streamId: String, title: String) -> Unit) {
        if (recheckJob?.isActive == true) return
        recheckJob = viewModelScope.launch {
            val result = runCatching {
                withTimeout(30_000) { repository.resolveStream(channel.streamId) }
            }
            if (result.isSuccess) {
                deadChannelsRepository.clearDead(channel.id)
                onPlay(channel.streamId, channel.name)
            } else {
                val error = result.exceptionOrNull()
                // Lane 7: only 404/410 keeps the dead mark. A transient
                // 429/5xx (or any other refusal) proves nothing about
                // the channel, so the stale mark clears and the next
                // tap can try the player for real.
                val stillDead = error is HttpException &&
                    liveTvHttpFailureIsDead(error.code())
                if (!stillDead) deadChannelsRepository.clearDead(channel.id)
                // Flow-never-stop: dead channel plays next alive
                // same category/language channel with small notice.
                val fallback = if (stillDead) {
                    val state = _uiState.value
                    FlowNeverStopPolicy.liveFallback(
                        current = channel,
                        candidates = (state.visibleChannels + state.channels).distinctBy { it.id },
                        isAlive = { it.id !in state.deadChannelIds && it.streamId.isNotBlank() },
                        sameGroup = { a, b ->
                            (a.category.isNotBlank() && a.category == b.category) ||
                                (a.language.isNotBlank() && a.language == b.language)
                        },
                    )
                } else null
                _uiState.update {
                    it.copy(
                        deadNotice = when {
                            fallback != null ->
                                FlowNeverStopPolicy.liveNotice(channel.name, fallback.name)
                            stillDead -> "${channel.name} is unavailable right now."
                            else ->
                                "Couldn't check ${channel.name} — check your connection and try again."
                        },
                    )
                }
                if (fallback != null) {
                    stageLiveChannel(fallback.streamId, fallback.httpHeaders.orEmpty())
                    onPlay(fallback.streamId, fallback.name)
                }
            }
        }
    }

    /**
     * Inline Live TV (owner, 24 Dec 2026): a channel tap plays in the
     * horizontal inline player above the grid instead of leaving the
     * screen; the fullscreen button then opens the existing landscape
     * player. Resolves our own redirector address for the handle —
     * never an upstream URL.
     */
    fun inlinePlayUrl(channel: LiveTvChannel, onUrl: (String?) -> Unit) {
        viewModelScope.launch {
            onUrl(runCatching { repository.streamRedirectUrlFor(channel.streamId) }.getOrNull())
        }
    }

    /** NV-3: the screen consumed [UiState.deadNotice]; it must not show twice. */
    fun clearDeadNotice() {
        _uiState.update { it.copy(deadNotice = null) }
    }

    /**
     * Live TV is HLS, always: every channel in the registry serves an
     * `.m3u8` playlist (759/759), and the player opens the bare handle
     * through our extensionless redirector — which carries no `.m3u8` for
     * the reader to infer from. Staging the manifest MIME here is what lets
     * the player declare HLS before the first frame instead of opening the
     * playlist with the progressive reader (`UnrecognizedInputFormatException`,
     * Robo #4). Same in-memory-only discipline as the warm: a playback
     * launched any other way simply has no entry and builds as before.
     */
    fun stageLiveChannel(
        streamId: String,
        httpHeaders: Map<String, String> = emptyMap(),
    ) {
        // Referrer-gated channel (ARY/Geo): stage the server-sent
        // headers next to the MIME/live flag so PlayerViewModel's
        // withStagedHeaders stamps them onto the bare-handle bundle
        // and the data source sends them after our 302. Empty (the
        // normal channel) stages nothing, exactly as before.
        if (httpHeaders.isNotEmpty()) {
            PlayerSessionStore.Instance.stageHeaders(streamId, httpHeaders)
        }
        PlayerSessionStore.Instance.stageManifestMime(streamId, MimeTypes.APPLICATION_M3U8)
        // The player must not trust Media3 alone for live-ness: a channel
        // whose HLS playlist carries an end tag reads as VOD with the DVR
        // window as its duration (Discover Pakistan: 2:00:12 + seek bar).
        // The tap stages the live flag next to the MIME; the ticker ORs
        // it with `isCurrentMediaItemLive`.
        PlayerSessionStore.Instance.stageLiveChannel(streamId)
    }
}

/**
 * Video-audit #9 (Nov 2026): the registry can file one channel twice, and
 * the grid then shows it twice. A repeat row is the same channel id, or —
 * when the id itself is missing — the same name in the same language:
 * "Al Jazeera English" and "Al Jazeera Arabic" are two channels that share
 * a prefix and a logo, so the name is never a dedup key on its own (the
 * pair must survive; see [LiveTvChannelCard]'s two-line name). The first
 * row wins, so the order the server sent is kept. Pure, so the fixture
 * pins it in a unit test.
 */
internal fun deduplicateLiveTvChannels(channels: List<LiveTvChannel>): List<LiveTvChannel> {
    val seenIds = mutableSetOf<Int>()
    val seenNameless = mutableSetOf<String>()
    return channels.filter { channel ->
        if (channel.id != 0) {
            seenIds.add(channel.id)
        } else {
            seenNameless.add("${channel.name.trim().lowercase()}|${channel.language.trim().lowercase()}")
        }
    }
}

/**
 * Live TV review D2: the search matches the name, the language (code and
 * label — "ur" and "Urdu" both answer "urdu"), the country (code and
 * label — "PK" and "Pakistan" both answer "pakistan"), and the category
 * ("sports" answers the Sports chip's channels). Pure, so the 759-row
 * fixture pins it in a unit test.
 */
internal fun liveTvChannelMatches(channel: LiveTvChannel, needle: String): Boolean {
    // 3797 token law: exact whole-token match, every query token must
    // match. Substring buried ARY News (id 778) under Haryana/Aaryaa
    // for "ary", and "geo"/"ary digital" must answer honestly empty
    // when no such channel exists — never substring neighbours.
    // Backend q= uses the same token law (5b45bad7e).
    val queryTokens = liveTvTokens(needle)
    if (queryTokens.isEmpty()) return true
    val haystackTokens = listOfNotNull(
        channel.name,
        channel.language,
        languageLabel(channel.language),
        channel.country,
        countryLabel(channel.country),
        channel.category,
        categoryLabel(channel.category),
    ).flatMap { liveTvTokens(it) }.toSet()
    return queryTokens.all { it in haystackTokens }
}

private fun liveTvTokens(text: String): List<String> =
    text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

/**
 * Live TV review D5: the cached list's age in viewer words — "just now",
 * "5 minutes ago", "3 hours ago", "2 days ago". A future timestamp (clock
 * skew) reads as "just now"; anything older than a week reads as "more
 * than a week ago". Pure, so the boundaries are pinned in a unit test.
 */
internal fun formatCacheAge(savedAtMillis: Long, nowMillis: Long): String {
    val diff = nowMillis - savedAtMillis
    if (diff < 60_000L) return "just now"
    val minutes = diff / 60_000L
    if (minutes < 60) return if (minutes == 1L) "1 minute ago" else "$minutes minutes ago"
    val hours = minutes / 60
    if (hours < 24) return if (hours == 1L) "1 hour ago" else "$hours hours ago"
    val days = hours / 24
    if (days < 7) return if (days == 1L) "1 day ago" else "$days days ago"
    return "more than a week ago"
}

/**
 * Grid order: alive favourites, alive rest, dead favourites, dead
 * rest — stable inside each group, so the server's order survives
 * where nothing else speaks. Pure.
 */
internal fun liveTvVisibleOrder(
    channels: List<LiveTvChannel>,
    favoriteChannelIds: Set<Int>,
    deadChannelIds: Set<Int>,
): List<LiveTvChannel> = channels.sortedWith(
    compareBy<LiveTvChannel> { it.id in deadChannelIds }
        .thenByDescending { it.id in favoriteChannelIds },
)

/**
 * Lane 7 (23 Dec 2026): which HTTP failures may mark a channel dead.
 * Only 404/410 — the server saying this handle is gone. 429 (rate
 * limit), 5xx (server busy/broken) and 403 (account) say nothing
 * about the channel and must never bury it in the dead set.
 */
internal fun liveTvHttpFailureIsDead(code: Int): Boolean = code == 404 || code == 410

/** 429/5xx: worth one silent retry, never a dead mark. */
internal fun liveTvHttpFailureIsTransient(code: Int): Boolean =
    code == 429 || code in 500..599

/**
 * Lane 9 (23 Dec 2026) wire guard: Gson can hand back nulls the Kotlin
 * types say cannot exist — a null list, a null row, a null name or
 * stream_id, a category filed as "News" while the chip says "news"
 * (the exact-match category filter then shows an empty grid). Rows
 * that cannot play (blank name or blank stream handle) drop out, text
 * fields normalise to trimmed non-null, and the category lowercases
 * so chip and row always agree. Pure, so the shapes pin in a test.
 */
internal fun liveTvUsableChannels(channels: List<LiveTvChannel?>?): List<LiveTvChannel> =
    channels.orEmpty().filterNotNull().mapNotNull { channel ->
        runCatching {
            val name = channel.name.trim()
            val streamId = channel.streamId.trim()
            if (name.isEmpty() || streamId.isEmpty()) {
                null
            } else {
                channel.copy(
                    name = name,
                    category = channel.category.trim().lowercase(),
                    country = channel.country.trim(),
                    language = channel.language.trim(),
                    logoUrl = channel.logoUrl.trim(),
                    streamId = streamId,
                    httpHeaders = channel.httpHeaders
                        ?.filterKeys { it.isNotBlank() }
                        ?.filterValues { !it.isNullOrBlank() }
                        .orEmpty(),
                )
            }
        }.getOrNull()
    }

/**
 * Lane 9: chip categories from the wire, trimmed and case-deduped; when
 * the wire sends none, derive them from the channels themselves so the
 * category row never vanishes while categorised channels are on screen.
 */
internal fun liveTvUsableCategories(
    categories: List<String?>?,
    channels: List<LiveTvChannel>,
): List<String> {
    val fromWire = categories.orEmpty().filterNotNull()
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .distinct()
    if (fromWire.isNotEmpty()) return fromWire
    return channels.map { it.category.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .distinct()
}

/**
 * Lane 9: the response the grid may trust, or null when the answer is
 * broken — success:false, a null channel list, or rows sent but none
 * usable. A genuinely empty registry (success, zero rows) stays usable
 * and shows the honest empty state.
 */
internal fun liveTvUsableResponse(
    response: LiveTvChannelsResponse?,
): LiveTvChannelsResponse? {
    if (response == null || !response.success) return null
    if ((response.channels as List<*>?) == null) return null
    val channels = liveTvUsableChannels(response.channels)
    if (channels.isEmpty() && response.channels.isNotEmpty()) return null
    return response.copy(
        channels = channels,
        categories = liveTvUsableCategories(response.categories, channels),
    )
}
