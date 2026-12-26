package com.raddstream.app.player

import com.raddstream.app.data.CacheGeneration

/**
 * Bounded cache of already-resolved episode links (handle + rungs +
 * locked start band), keyed by work/season/episode. E1 -> E2 ->
 * Prev E1 reuses the exact cached link with no re-find; the Auto
 * start choice stored in the entry is the locked one, never
 * re-chosen. Expiry is validated in the background only — a hit
 * never waits on the network. LRU eviction keeps it bounded.
 *
 * Generation P0 (27 Dec 2026): every entry carries the
 * host-isolation generation captured at fetch start. A hit from
 * before a flip is a pre-flip play identity (handle, backups,
 * rungs, recipe plan), so a generation mismatch evicts on read,
 * a stale-stamped or during-purge write drops, and background
 * validation never resurrects a mismatched entry. Logical
 * invalidation by stamp; no repository purge reaches this
 * VM-private cache.
 */
class EpisodeLinkCache<T>(
    private val capacity: Int = 6,
    private val ttlMs: Long = 20 * 60_000L,
) {
    data class Entry<T>(
        val value: T,
        val cachedAtMs: Long,
        val generation: String? = CacheGeneration.current,
    )

    private val map = LinkedHashMap<String, Entry<T>>(16, 0.75f, true)

    @Synchronized
    fun put(
        key: String,
        value: T,
        nowMs: Long,
        generation: String? = CacheGeneration.current,
    ) {
        // Fetch-start stamp: a lookup that started pre-flip and
        // lands post-purge drops instead of re-poisoning under
        // the new generation. Same guard as DetailMemoryCache.
        if (generation != CacheGeneration.current ||
            CacheGeneration.purging.get()
        ) return
        map[key] = Entry(value, nowMs, generation)
        while (map.size > capacity) {
            val eldest = map.keys.firstOrNull() ?: break
            map.remove(eldest)
        }
    }

    @Synchronized
    fun get(key: String): T? {
        val entry = map[key] ?: return null
        if (entry.generation != CacheGeneration.current) {
            map.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun remove(key: String) { map.remove(key) }

    /** True when a background revalidation is due; never blocks a hit.
     *  A mismatched entry is dead, not due: validation must not
     *  extend a pre-flip identity. */
    @Synchronized
    fun needsBackgroundValidation(key: String, nowMs: Long): Boolean {
        val entry = map[key] ?: return false
        if (entry.generation != CacheGeneration.current) return false
        return nowMs - entry.cachedAtMs > ttlMs
    }

    @Synchronized
    fun markValidated(key: String, nowMs: Long) {
        val entry = map[key] ?: return
        if (entry.generation != CacheGeneration.current) return
        map[key] = entry.copy(cachedAtMs = nowMs)
    }

    @Synchronized
    fun evict(key: String) {
        map.remove(key)
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size

    companion object {
        fun key(postId: Int, season: Int, episode: Int): String = "$postId:$season:$episode"
    }
}
