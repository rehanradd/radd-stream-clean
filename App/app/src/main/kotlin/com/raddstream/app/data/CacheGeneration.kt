package com.raddstream.app.data

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Host-isolation generation holder (27 Dec 2026): the backend
 * remote-config carries an opaque top-level generation string
 * (no host name). Logical invalidation first, physical purge
 * second: [current] flips the instant a changed generation is
 * seen, so every generation-keyed layer (recipe plan, Detail
 * bundle, prewarm shelf, mint winners) orphans its old entries
 * immediately — even if the physical purge then fails or the
 * process is killed. The physical purge (RemoteConfigWatcher
 * two-phase pending/applied) only has to catch the unkeyed
 * layers (Room, detail memory, OkHttp disk, home JSON).
 *
 * Equality compare, never ordering: the value is opaque and a
 * restore returns the original value (A -> B -> A must purge
 * twice). Null = unknown (old server / degraded body): never
 * purge, never overwrite. Present-but-empty is a REAL value:
 * the live backend emits "" when no isolation is set, so
 * isolate ("" -> "x") and restore ("x" -> "") must both purge
 * (verified live 27 Dec 2026; blank-never-purge would miss
 * the restore purge and first sight).
 */
object CacheGeneration {
    /** Current generation for cache keying; null until first config. */
    @Volatile var current: String? = null

    /** True between flip detection and physical purge completion
     *  (and after a failed purge, until a retry succeeds).
     *  While true, unkeyed layers must not serve or store. */
    val purging = AtomicBoolean(false)

    /** True when [next] is present (empty counts) and different. */
    fun changedTo(next: String?): Boolean =
        next != null && next.trim() != current

    /** Durable stamp: generation is per-server, so another
     *  server's generation must never compare equal by accident. */
    fun stamp(server: String, generation: String): String =
        server.trim().trimEnd('/') + "\n" + generation.trim()

    fun serverOfStamp(stamp: String?): String? =
        stamp?.substringBefore('\n')?.takeIf { it.isNotEmpty() }

    fun generationOfStamp(stamp: String?): String? =
        // "" is a real generation (no isolation): a stamp with
        // the separator round-trips it; no separator = malformed.
        stamp?.takeIf { it.contains('\n') }
            ?.substringAfter('\n')?.trim()
}
