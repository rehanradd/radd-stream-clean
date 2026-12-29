package com.raddstream.app.viewmodel

import com.google.gson.Gson
import com.raddstream.app.network.models.Post
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Gap A5 — cache-first Home: the last good Home, kept on disk as one JSON
 * string, so the page opens on real rows instantly and refreshes behind
 * them instead of opening on skeletons.
 *
 * The payload is the app's own cache file, not a wire format: plain Gson
 * field names plus one version gate ([HOME_CACHE_VERSION]) — a payload
 * that fails to decode, or was written before the proven-only Home
 * (23 Dec 2026: Home shows only proven titles, unproven hidden), is
 * dropped and the network load proceeds, so a corrupt or pre-proven
 * cache can never blank Home or resurrect an unproven title. The same
 * gate covers the bundled seed, which shares this payload shape: the
 * Nov 2026 seed carries no version, so it stays gated off until it is
 * regenerated from proven titles and stamped with the current version.
 * Panel-managed sections are never cached ([cachedSectionsOf] drops them):
 * their rows come with the remote config, and a restored copy would be
 * loaded through the posts route as if it were a built-in rail. The
 * A restored rail is dropped for the same reason again: its rows
 * are the previous session's answer, and re-caching them after a
 * partial refresh would stamp them fresh proven without the server
 * re-answering that rail. The "For you" row is dropped for the
 * same reason: its rows are computed
 * from this device's history, and a restored copy would be loaded
 * through the posts route as if it were a built-in rail. A bundled-seed
 * rail is dropped for the same reason again: its rows were authored at
 * build time, and caching them would stamp the seed as the last good
 * Home and serve it as if the server had answered.
 */
internal data class CachedHomeSection(
    val key: String,
    val title: String,
    val type: String?,
    val sort: String?,
    val relatedWorkId: Int? = null,
    val items: List<Post> = emptyList(),
    val industry: String? = null,
)

/**
 * 2 = proven-only Home (23 Dec 2026). Payloads with no version (every
 * cache and the bundled seed written before that order) decode as 0
 * through Gson and are rejected: their rows were curated before Home
 * was proven-only, so showing them would put unproven titles back on
 * Home until the live load replaced them — and forever, offline.
 *
 * 3 = generation-stamped Home (27 Dec 2026, Generation P1): the
 * payload carries the host-isolation generation + server it was
 * loaded under. Every pre-stamp payload rejects on version alone,
 * so rails saved before a flip (or on another server) can never
 * paint after the purge log — restore additionally checks the
 * stamp ([homeCachePaintable]), and a load that started pre-flip
 * drops its save instead of resurrecting what the purge deleted.
 * The bundled seed shares this shape and stays gated until it is
 * regenerated stamped with the current version.
 */
internal const val HOME_CACHE_VERSION = 3

internal data class CachedHomePayload(
    val updatedAtMs: Long,
    val sections: List<CachedHomeSection> = emptyList(),
    val version: Int = HOME_CACHE_VERSION,
    /** Host-isolation generation at load start; null = unknown. */
    val generation: String? = null,
    /** Server the rails were loaded from; null = unknown. */
    val server: String? = null,
)

/**
 * Generation P1 restore gate: paint only when no purge is running
 * and the payload's generation + server still match the live ones.
 * A mismatch is a paint cost, never a correctness loss — the
 * network load proceeds exactly as with no cache. Server compare
 * trims a trailing slash, the same normalisation the generation
 * stamp itself uses.
 */
internal fun homeCachePaintable(
    payload: CachedHomePayload,
    generation: String?,
    server: String?,
    purging: Boolean,
): Boolean =
    !purging &&
        payload.generation == generation &&
        payload.server?.trim()?.trimEnd('/') == server?.trim()?.trimEnd('/')

private val homeCacheGson = Gson()

internal fun cachedSectionsOf(sections: List<HomeSection>): List<CachedHomeSection> =
    sections.filterNot { it.panelManaged || it.forYou || it.seeded || it.restored || it.genre != null }
        .map { section ->
            CachedHomeSection(
                key = section.key,
                title = section.title,
                type = section.type,
                sort = section.sort,
                relatedWorkId = section.relatedWorkId,
                // Snapshot copy: the encode runs off Main while the
                // live state keeps publishing; Gson must never read a
                // list another publish could still be holding.
                items = section.items.toList(),
                industry = section.industry,
            )
        }

internal fun encodeHomeCache(
    sections: List<HomeSection>,
    updatedAtMs: Long,
    generation: String? = null,
    server: String? = null,
): String =
    homeCacheGson.toJson(
        CachedHomePayload(
            updatedAtMs = updatedAtMs,
            sections = cachedSectionsOf(sections),
            generation = generation,
            server = server,
        ),
    )

internal fun decodeHomeCache(json: String): CachedHomePayload? =
    runCatching {
        homeCacheGson.fromJson(json, CachedHomePayload::class.java)
    }.getOrNull()?.takeIf { payload ->
        // Gson writes nulls straight past Kotlin non-null types: a
        // payload with null sections / section / key / title / items /
        // post / post-title decoded "fine" and NPE'd on restore,
        // blanking Home instead of degrading to the network load.
        // Any null shape rejects the whole payload.
        if (payload.version != HOME_CACHE_VERSION) return@takeIf false
        val sections = payload.sections as List<CachedHomeSection?>?
            ?: return@takeIf false
        sections.isNotEmpty() && sections.all { section ->
            section != null &&
                (section.key as String?)?.isNotBlank() == true &&
                (section.title as String?)?.isNotBlank() == true &&
                (section.items as List<Post?>?)?.all { post ->
                    post != null && (post.title as String?) != null
                } == true
        }
    }

internal fun restoreHomeSections(payload: CachedHomePayload): List<HomeSection> =
    payload.sections.map { cached ->
        HomeSection(
            key = cached.key,
            title = cached.title,
            type = cached.type,
            // Copy out of Gson's mutable list: what Home publishes
            // is an immutable snapshot, never the decoder's buffer.
            items = cached.items.toList(),
            sort = cached.sort,
            relatedWorkId = cached.relatedWorkId,
            loading = false,
            industry = cached.industry,
            // Proven-only Home (23 Dec 2026): restored rows are first
            // paint only until the server re-answers this rail — the
            // flag keeps [cachedSectionsOf] from re-stamping them.
            restored = true,
            // Sweep (7 Dec 2026): a cached "Because you watch" was
            // written before the merge — it restores hidden, like the
            // live one, or it would render as a second personalised
            // rail until the Continue Watching observer re-syncs it.
            hidden = cached.key == BECAUSE_YOU_WATCH_KEY,
        )
    }

/**
 * Bundled seed (Nov 2026): the same payload shape, restored as seeded
 * rails. A seeded rail renders like a live one but carries the flag that
 * keeps it out of the disk cache ([cachedSectionsOf] drops it) until the
 * server's rows replace it. The payload decodes through the same
 * [decodeHomeCache] path, so a malformed bundled file degrades to
 * nothing exactly like a corrupt disk cache — it can never blank Home.
 */
internal fun restoreSeedSections(payload: CachedHomePayload): List<HomeSection> =
    payload.sections.map { cached ->
        HomeSection(
            key = cached.key,
            title = cached.title,
            type = cached.type,
            items = cached.items.toList(),
            sort = cached.sort,
            relatedWorkId = cached.relatedWorkId,
            loading = false,
            industry = cached.industry,
            seeded = true,
        )
    }

/**
 * Perf (Scope A): the cache payload is every rail's rows as one JSON
 * string — Gson over it is CPU work that used to run on Main inside
 * `viewModelScope` at Home entry (decode) and after every load
 * (encode), janking first paint and the refresh landing. The pure
 * codec above stays synchronous for tests; production callers go
 * through these wrappers so the work lands on [Dispatchers.Default]
 * and only the finished, immutable result is published on Main.
 * The dispatcher is a parameter so a test can prove the work is
 * queued there instead of running on the caller's thread.
 */
internal suspend fun decodeHomeCacheOffMain(
    json: String,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): CachedHomePayload? = withContext(dispatcher) { decodeHomeCache(json) }

internal suspend fun encodeHomeCacheOffMain(
    sections: List<HomeSection>,
    updatedAtMs: Long,
    generation: String? = null,
    server: String? = null,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): String = withContext(dispatcher) {
    encodeHomeCache(sections, updatedAtMs, generation, server)
}
