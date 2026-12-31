package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * Mint-storm guard (31 Dec 2026, vidbolt code5366 device proof):
 * one title open fired 7 (Cells E2) and 13 (Kakuda) mint attempts
 * for the same host/recipe inside ~10 s — speculative warm, play
 * race bands, download race and retries each built their own
 * [RecipeRunner] and re-minted with no shared state, self-
 * triggering the host's 429 rate limit, after which the player
 * leg answered 409. Wrong: every door mints alone. Right, here:
 *
 * 1. Single-flight: concurrent mints for the same
 *    host+unit+band+recipe join ONE in-flight mint+probe walk,
 *    whichever door asked (warm / play / download / retry).
 * 2. Reuse: a minted URL is reused inside its validity window
 *    ([REUSE_WINDOW_MS] and the recipe's own refresh point),
 *    never past it. Expiry re-mints pass forceFresh and always
 *    mint a new URL.
 * 3. 429 backoff: a 429 from any leg puts the HOST in cooldown
 *    (exponential, honouring Retry-After when the leg carried
 *    one); new mints for that host fail fast as rate_limited
 *    instead of pressing the host and extending the ban, so a
 *    race can crown another host at once. A success clears it.
 *
 * Process-wide ([shared]) because every door builds its own
 * runner. Generic: host/unit/band come from the backend plan
 * and recipe; no host, domain or Referer is named here.
 *
 * A mint is gated only when the plan/recipe names its unit
 * (plan releaseId or recipe copyId) plus host and recipe id —
 * real catalog plans always do. A legacy/test recipe without
 * unit identity mints exactly as before, ungated.
 */
class MintSingleFlight(
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    data class Key(
        val host: String,
        val unit: Long,
        val band: String,
        val recipeId: String,
    )

    private class HostCooldown(var untilMs: Long, var strikes: Int)

    private val lock = Any()
    private val inFlight =
        HashMap<Key, CompletableDeferred<Pair<MintedRecipe?, RecipeRunner.AttemptFailure?>>>()
    private val cached = HashMap<Key, MintedRecipe>()
    private val cooldowns = HashMap<String, HostCooldown>()

    /** Gate key for this mint, or null when unit identity is
     *  missing and the mint must run ungated as before. */
    fun keyFor(plan: RecipePlan, recipe: WireRecipe, band: String?): Key? {
        val host = recipe.host?.trim()?.lowercase()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val recipeId = recipe.recipeId?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val unit = plan.releaseId ?: recipe.copyId ?: return null
        return Key(
            host = host,
            unit = unit,
            band = band?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                ?: "auto",
            recipeId = recipeId,
        )
    }

    /**
     * Run [block] (one mint+probe walk) under the gate.
     * [forceFresh] = expiry re-mint: never reuse the cached URL
     * (it is the dead one), but still join an in-flight mint and
     * still honour a host 429 cooldown. [downloadGate] reuse
     * additionally refuses a DASH mint the saver cannot save.
     */
    suspend fun run(
        key: Key,
        downloadGate: Boolean = false,
        forceFresh: Boolean = false,
        block: suspend () -> Pair<MintedRecipe?, RecipeRunner.AttemptFailure?>,
    ): Pair<MintedRecipe?, RecipeRunner.AttemptFailure?> {
        var joins = 0
        while (true) {
            val now = clockMs()
            var join: CompletableDeferred<
                Pair<MintedRecipe?, RecipeRunner.AttemptFailure?>>? = null
            var leader: CompletableDeferred<
                Pair<MintedRecipe?, RecipeRunner.AttemptFailure?>>? = null
            synchronized(lock) {
                pruneLocked(now)
                if (!forceFresh) {
                    val hit = cached[key]?.takeIf {
                        reusable(it, now, downloadGate)
                    }
                    if (hit != null) {
                        DetailApiCount.mintCacheHits.incrementAndGet()
                        return hit to null
                    }
                }
                val cooldown = cooldowns[key.host]
                if (cooldown != null && cooldown.untilMs > now) {
                    // Honour the 429 wait: fail fast rate_limited
                    // (the race crowns another host) instead of
                    // minting into the ban and extending it. An
                    // in-flight mint for this exact key is exempt
                    // below only when it started before the 429.
                    if (inFlight[key] == null) {
                        DetailApiCount.mintCooldownSkips.incrementAndGet()
                        val waitMs = cooldown.untilMs - now
                        return null to RecipeRunner.AttemptFailure(
                            key.recipeId,
                            RecipeFailure(
                                RecipeErrorClass.HTTP_STATUS, 0,
                                httpStatus = 429,
                                detail = "host rate-limit cooldown " +
                                    "waitMs=$waitMs",
                                retryAfterMs = waitMs,
                            ),
                        )
                    }
                }
                val existing = inFlight[key]
                if (existing != null) {
                    join = existing
                } else {
                    leader = CompletableDeferred()
                    inFlight[key] = leader
                }
            }
            val joinTarget = join
            if (joinTarget != null) {
                DetailApiCount.mintSingleFlightJoins.incrementAndGet()
                val joined = joinTarget.await()
                val minted = joined.first
                if (minted != null && downloadGate &&
                    !downloadCompatible(minted)
                ) {
                    // Play minted a DASH copy the saver cannot
                    // save: download mints its own gated copy
                    // instead of crowning an unsavable winner.
                    if (++joins > MAX_JOINS) return joined
                    continue
                }
                if (minted == null &&
                    joined.second?.failure?.detail == LEADER_CANCELLED &&
                    ++joins <= MAX_JOINS
                ) {
                    // The leader's race was cancelled (another host
                    // crowned); this door still needs its mint, so
                    // re-enter and lead/join a fresh walk instead
                    // of inheriting someone else's cancellation.
                    continue
                }
                return joined
            }
            val mine = leader ?: error("mint gate: no leader or join")
            try {
                val result = block()
                synchronized(lock) {
                    if (inFlight[key] === mine) inFlight.remove(key)
                    val minted = result.first
                    if (minted != null) {
                        cached[key] = minted
                        cooldowns.remove(key.host)
                    } else {
                        val failure = result.second?.failure
                        if (failure?.httpStatus == 429) {
                            val prior = cooldowns[key.host]
                            val strikes = (prior?.strikes ?: 0) + 1
                            val waitMs = cooldownWaitMs(
                                strikes, failure.retryAfterMs,
                            )
                            cooldowns[key.host] = HostCooldown(
                                untilMs = clockMs() + waitMs,
                                strikes = strikes,
                            )
                        }
                    }
                }
                mine.complete(result)
                return result
            } catch (e: CancellationException) {
                synchronized(lock) {
                    if (inFlight[key] === mine) inFlight.remove(key)
                }
                mine.complete(
                    null to RecipeRunner.AttemptFailure(
                        key.recipeId,
                        RecipeFailure(
                            RecipeErrorClass.NETWORK, 0,
                            detail = LEADER_CANCELLED,
                        ),
                    ),
                )
                throw e
            } catch (e: Exception) {
                synchronized(lock) {
                    if (inFlight[key] === mine) inFlight.remove(key)
                }
                val result = null to RecipeRunner.AttemptFailure(
                    key.recipeId,
                    RecipeFailure(
                        RecipeErrorClass.NETWORK, 0,
                        detail = "mint gate leader threw: " +
                            e.javaClass.simpleName,
                    ),
                )
                mine.complete(result)
                return result
            }
        }
    }

    /** Drop cached mints for [host] (all units/bands). */
    fun invalidateHost(host: String) {
        synchronized(lock) {
            cached.keys.removeAll { it.host == host.lowercase() }
        }
    }

    /** Test seam: forget every cached mint, cooldown and join. */
    fun clear() {
        synchronized(lock) {
            inFlight.clear()
            cached.clear()
            cooldowns.clear()
        }
    }

    private fun reusable(
        minted: MintedRecipe,
        nowMs: Long,
        downloadGate: Boolean,
    ): Boolean {
        val ageMs = nowMs - minted.mintedAtMs
        // A stamp a few ms in the future is clock skew between
        // the gate clock and the engine stamp, not expiry: the
        // mint just happened, so it is the freshest URL there
        // is. A far-future stamp (wall rollback) still refuses.
        if (ageMs < -REUSE_MARGIN_MS || ageMs > REUSE_WINDOW_MS) {
            return false
        }
        // Never reuse at/past the recipe's own refresh point,
        // with a small safety margin for the play/download open.
        val refreshNowMs = maxOf(nowMs, minted.mintedAtMs)
        if (minted.requiresRefresh(refreshNowMs + REUSE_MARGIN_MS)) {
            return false
        }
        if (downloadGate && !downloadCompatible(minted)) return false
        return true
    }

    private fun downloadCompatible(minted: MintedRecipe): Boolean {
        if (WireRecipe.normalizeProtocol(minted.recipe.protocol) == "dash") {
            return false
        }
        val path = minted.fileUrl.substringBefore('?').lowercase()
        return !path.endsWith(".mpd")
    }

    private fun pruneLocked(nowMs: Long) {
        if (cached.size > MAX_ENTRIES) {
            cached.entries.removeAll {
                nowMs - it.value.mintedAtMs > REUSE_WINDOW_MS
            }
        }
        if (cooldowns.size > MAX_ENTRIES) {
            cooldowns.entries.removeAll { it.value.untilMs <= nowMs }
        }
    }

    companion object {
        /** One gate for the whole process: warm, play, download
         *  and retry doors each build their own runner. */
        val shared = MintSingleFlight()

        /** Reuse a minted URL only this long, and only inside
         *  its own validity: covers one title open's warm+play+
         *  download races, never a later session. */
        const val REUSE_WINDOW_MS: Long = 60_000L
        private const val REUSE_MARGIN_MS: Long = 5_000L

        /** First 429 cooldown; doubles per consecutive 429. */
        const val COOLDOWN_BASE_MS: Long = 20_000L
        const val COOLDOWN_MAX_MS: Long = 180_000L

        /** Retry-After is honoured up to this cap. */
        const val RETRY_AFTER_CAP_MS: Long = 300_000L

        private const val MAX_JOINS = 2
        private const val MAX_ENTRIES = 256
        private const val LEADER_CANCELLED = "mint leader cancelled"

        /** Exponential 429 wait, honouring a longer Retry-After. */
        fun cooldownWaitMs(strikes: Int, retryAfterMs: Long?): Long {
            val shift = (strikes - 1).coerceIn(0, 4)
            val exponential = minOf(
                COOLDOWN_BASE_MS shl shift, COOLDOWN_MAX_MS,
            )
            val honoured = retryAfterMs
                ?.coerceIn(0L, RETRY_AFTER_CAP_MS) ?: 0L
            return maxOf(exponential, honoured)
        }
    }
}

/**
 * Parse a Retry-After header value (delta-seconds or HTTP-date)
 * into a wait in millis from [nowMs]; null when unparseable.
 * Pure; negative waits clamp to 0 at the gate.
 */
internal fun parseRetryAfterMs(value: String?, nowMs: Long): Long? {
    val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    raw.toLongOrNull()?.let { seconds ->
        return if (seconds < 0L) null else seconds * 1000L
    }
    // SimpleDateFormat, not java.time: minSdk 24 has no
    // java.time on API 24/25 devices.
    return runCatching {
        val format = SimpleDateFormat(
            "EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US,
        ).apply { timeZone = TimeZone.getTimeZone("GMT") }
        val atMs = format.parse(raw)?.time ?: return null
        (atMs - nowMs).coerceAtLeast(0L)
    }.getOrNull()
}
