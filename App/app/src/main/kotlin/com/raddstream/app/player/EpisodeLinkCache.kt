package com.raddstream.app.player

/**
 * Bounded cache of already-resolved episode links (handle + rungs +
 * locked start band), keyed by work/season/episode. E1 -> E2 ->
 * Prev E1 reuses the exact cached link with no re-find; the Auto
 * start choice stored in the entry is the locked one, never
 * re-chosen. Expiry is validated in the background only — a hit
 * never waits on the network. LRU eviction keeps it bounded.
 */
class EpisodeLinkCache<T>(
    private val capacity: Int = 6,
    private val ttlMs: Long = 20 * 60_000L,
) {
    data class Entry<T>(val value: T, val cachedAtMs: Long)

    private val map = LinkedHashMap<String, Entry<T>>(16, 0.75f, true)

    @Synchronized
    fun put(key: String, value: T, nowMs: Long) {
        map[key] = Entry(value, nowMs)
        while (map.size > capacity) {
            val eldest = map.keys.firstOrNull() ?: break
            map.remove(eldest)
        }
    }

    @Synchronized
    fun get(key: String): T? = map[key]?.value

    @Synchronized
    fun remove(key: String) { map.remove(key) }

    /** True when a background revalidation is due; never blocks a hit. */
    @Synchronized
    fun needsBackgroundValidation(key: String, nowMs: Long): Boolean {
        val entry = map[key] ?: return false
        return nowMs - entry.cachedAtMs > ttlMs
    }

    @Synchronized
    fun markValidated(key: String, nowMs: Long) {
        map[key]?.let { map[key] = it.copy(cachedAtMs = nowMs) }
    }

    @Synchronized
    fun evict(key: String) {
        map.remove(key)
    }

    @Synchronized
    fun size(): Int = map.size

    companion object {
        fun key(postId: Int, season: Int, episode: Int): String = "$postId:$season:$episode"
    }
}
