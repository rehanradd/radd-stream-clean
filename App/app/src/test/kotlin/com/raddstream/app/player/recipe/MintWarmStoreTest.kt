package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home top-titles mint warm + Detail winner join: the Wi-Fi/unmetered
 * policy, the 90 s winner shelf, and the same-print / compatible-band
 * join decision Play makes.
 */
class MintWarmStoreTest {

    @After
    // Real stop path only; each store test uses its own print id so a
    // finished winner left on the shelf cannot leak into the next test.
    fun tearDown() {
        MintWarmStore.purgeForGeneration("test-teardown")
        com.raddstream.app.data.CacheGeneration.current = null
        com.raddstream.app.data.CacheGeneration.purging.set(false)
    }

    // ── Policy ────────────────────────────────────────────────────────

    @Test
    fun `home mint warm runs unmetered wifi or mobile`() {
        assertTrue(homeMintWarmAllowed(onWifi = true, metered = false, playbackOrDownloadBusy = false))
        // Owner 04:20 PKT: mobile races ahead too, small seed.
        assertTrue(homeMintWarmAllowed(onWifi = false, metered = false, playbackOrDownloadBusy = false))
        assertTrue(homeMintWarmAllowed(onWifi = false, metered = true, playbackOrDownloadBusy = false))
        assertFalse(homeMintWarmAllowed(onWifi = true, metered = false, playbackOrDownloadBusy = true))
    }

    @Test
    fun `home warm busy is pip or playback or download`() {
        assertFalse(homeWarmBusy(false, false, false))
        assertTrue(homeWarmBusy(true, false, false))
        assertTrue(homeWarmBusy(false, true, false))
        assertTrue(homeWarmBusy(false, false, true))
        // Busy blocks the gate even on Wi-Fi unmetered.
        assertFalse(homeMintWarmAllowed(
            onWifi = true, metered = false,
            playbackOrDownloadBusy = homeWarmBusy(false, true, false),
        ))
    }

    @Test
    fun `home mint warm cooldown blocks refresh spam`() {
        assertTrue(homeMintWarmCooldownElapsed(null, 1_000L))
        assertFalse(homeMintWarmCooldownElapsed(1_000L, 1_000L))
        assertFalse(homeMintWarmCooldownElapsed(
            1_000L, 1_000L + HOME_MINT_WARM_COOLDOWN_MS - 1))
        assertTrue(homeMintWarmCooldownElapsed(
            1_000L, 1_000L + HOME_MINT_WARM_COOLDOWN_MS))
        // Backwards clock never earns a pass.
        assertFalse(homeMintWarmCooldownElapsed(2_000L, 1_000L))
        assertFalse(homeMintWarmAllowed(
            onWifi = true, metered = false,
            playbackOrDownloadBusy = false, cooldownElapsed = false,
        ))
    }

    @Test
    fun `warm key caps at best plus two and names band`() {
        assertEquals(
            mintWarmKey(7, "720P", listOf("a", "b", "c")),
            mintWarmKey(7, "720p", listOf("a", "b", "c", "d")),
        )
        assertFalse(mintWarmKey(7, "720p", listOf("a")) == mintWarmKey(7, "480p", listOf("a")))
        assertFalse(mintWarmKey(7, "720p", listOf("a")) == mintWarmKey(8, "720p", listOf("a")))
    }

    // ── Cache expiry ──────────────────────────────────────────────────

    @Test
    fun `winner is fresh for ninety seconds only`() {
        val mintedAt = 1_000_000L
        assertTrue(isMintWarmFresh(mintedAt, mintedAt))
        assertTrue(isMintWarmFresh(mintedAt, mintedAt + MINT_WARM_FRESH_MS))
        assertFalse(isMintWarmFresh(mintedAt, mintedAt + MINT_WARM_FRESH_MS + 1))
        assertFalse(isMintWarmFresh(mintedAt, mintedAt - 1))
        assertFalse(isMintWarmFresh(null, mintedAt))
    }

    // ── Join decision ─────────────────────────────────────────────────

    private fun reusable(
        entryReleaseId: Int = 7,
        entryBand: String? = "480p",
        printReleaseId: Int = 7,
        planBand: String? = "480p",
        winnerRecipeId: String? = "a",
        planRecipeIds: Collection<String?> = listOf("a", "b", "c"),
        mintedAtMs: Long? = 1_000_000L,
        mintTtlSeconds: Long? = 300L,
        nowMs: Long = 1_030_000L,
        winnerBand: String? = null,
        autoMaxHeight: Int? = null,
        inlineTransfer: Boolean = false,
        exactRecipeId: String? = null,
        refreshAfterSeconds: Long? = null,
        refreshBeforeExpirySeconds: Long? = null,
        explicitBand: String? = null,
    ): Boolean = mintWarmJoinReusable(
        entryReleaseId, entryBand, printReleaseId, planBand,
        winnerRecipeId, planRecipeIds, mintedAtMs, mintTtlSeconds, nowMs,
        winnerBand = winnerBand, autoMaxHeight = autoMaxHeight,
        inlineTransfer = inlineTransfer, exactRecipeId = exactRecipeId,
        refreshAfterSeconds = refreshAfterSeconds,
        refreshBeforeExpirySeconds = refreshBeforeExpirySeconds,
        explicitBand = explicitBand,
    )

    @Test
    fun `exact inline transfer joins only the same recipe`() {
        // Same recipe joins even past the warm-fresh window, at a
        // different plan band and above the Auto ceiling: the
        // viewer is already watching this exact copy inline.
        assertTrue(reusable(
            entryBand = "720p", planBand = "480p",
            winnerBand = "720p", autoMaxHeight = 480,
            nowMs = 1_000_000L + MINT_WARM_FRESH_MS + 1,
            inlineTransfer = true, exactRecipeId = "a",
        ))
        // A different winner never joins an exact transfer.
        assertFalse(reusable(
            winnerRecipeId = "b",
            inlineTransfer = true, exactRecipeId = "a",
        ))
        // Mint TTL still bounds exact reuse.
        assertFalse(reusable(
            nowMs = 1_000_000L + 301_000L,
            inlineTransfer = true, exactRecipeId = "a",
        ))
    }

    @Test
    fun `join reuses same print compatible band fresh winner in plan`() {
        assertTrue(reusable())
        // Band words for one category join; an unnamed side joins too.
        assertTrue(reusable(entryBand = "SD", planBand = "480p"))
        assertTrue(reusable(entryBand = null))
        assertTrue(reusable(planBand = null))
    }

    @Test
    fun `join refuses other print other band or winner outside plan`() {
        assertFalse(reusable(printReleaseId = 8))
        assertFalse(reusable(entryBand = "720p"))
        assertFalse(reusable(winnerRecipeId = "zzz"))
        assertFalse(reusable(winnerRecipeId = null))
        assertFalse(reusable(winnerRecipeId = ""))
    }

    @Test
    fun `auto join refuses above ceiling warm winner`() {
        // Warm poisoning: auto-race entry joins any plan band, so
        // an 1080p/800p Home winner must not hand Auto Play a
        // black above-ceiling copy. Unknown band still joins.
        assertFalse(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            winnerBand = "1080p", autoMaxHeight = 720,
        ))
        assertFalse(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            winnerBand = "800p", autoMaxHeight = 720,
        ))
        assertTrue(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            winnerBand = "720p", autoMaxHeight = 720,
        ))
        assertTrue(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            winnerBand = null, autoMaxHeight = 720,
        ))
        // Manual join (no ceiling passed) is unchanged.
        assertTrue(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            winnerBand = "1080p", autoMaxHeight = null,
        ))
    }

    @Test
    fun `explicit pick joins only same category warm winner`() {
        // Explicit 720p joining the Detail-open Auto warm: the
        // auto entry is band-exempt and no Auto ceiling is
        // passed, so the winner's own band must gate the join.
        assertFalse(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            planBand = "720p", winnerBand = "1080p",
            autoMaxHeight = null, explicitBand = "720p",
        ))
        // Same category (692p is the 720p category) joins, as
        // does an unknown winner band; a named entry at another
        // band never joins even if its winner would match.
        assertTrue(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            planBand = "720p", winnerBand = "692p",
            explicitBand = "720p",
        ))
        assertTrue(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            planBand = "720p", winnerBand = null,
            explicitBand = "720p",
        ))
        assertFalse(reusable(
            entryBand = "1080p", planBand = "720p",
            winnerBand = "720p", explicitBand = "720p",
        ))
        // No explicit pick: Auto/manual join is unchanged.
        assertTrue(reusable(
            entryBand = MintWarmStore.AUTO_RACE_BAND,
            planBand = "720p", winnerBand = "1080p",
            explicitBand = null,
        ))
    }

    @Test
    fun `join refuses stale winner past cap or recipe ttl`() {
        assertFalse(reusable(nowMs = 1_000_000L + MINT_WARM_FRESH_MS + 1))
        assertFalse(reusable(mintTtlSeconds = 10L, nowMs = 1_020_000L))
        assertFalse(reusable(mintedAtMs = null))
        // No recipe TTL named: the 90 s cap alone decides.
        assertTrue(reusable(mintTtlSeconds = null, nowMs = 1_089_000L))
    }

    @Test
    fun `join refuses mint inside refresh window or reuse margin`() {
        // Refresh point at 60s: at 50s age (inside 90s cap, well
        // before 300s TTL) reuse must miss.
        assertFalse(reusable(
            nowMs = 1_050_000L, refreshAfterSeconds = 60L,
        ))
        assertTrue(reusable(
            nowMs = 1_030_000L, refreshAfterSeconds = 60L,
        ))
        // Refresh-before-expiry: TTL 300 - 240 = refresh at 60s.
        assertFalse(reusable(
            nowMs = 1_050_000L, refreshBeforeExpirySeconds = 240L,
        ))
        // Margin: 10s before TTL end is too close to start Play.
        assertFalse(reusable(
            nowMs = 1_000_000L + 290_000L, inlineTransfer = true,
            exactRecipeId = "a",
        ))
    }

    // ── Store behaviour ───────────────────────────────────────────────

    private fun recipe(id: String, rank: Int): WireRecipe {
        val bridge = "https://example.invalid/bridge-$id"
        return WireRecipe(
            recipeId = id,
            recipeVersion = 1,
            rank = rank,
            provenAt = 1_000_000L,
            recipeTtlSeconds = 86_400L,
            mintTtlSeconds = 300L,
            steps = listOf(
                WireRecipeStep(type = "get", url = bridge, out = "page"),
                WireRecipeStep(
                    type = "extract", from = "page.body",
                    pattern = "https://files\\.example\\.invalid/[^\"<]+", out = "file_url",
                ),
            ),
        )
    }

    private class FakeTransport(
        private val bodies: Map<String, String>,
        private val delayMs: Long = 0L,
    ) : RecipeTransport {
        override suspend fun fetch(request: RecipeHttpRequest): RecipeHttpResponse {
            if (delayMs > 0L) delay(delayMs)
            if (request.url.startsWith("https://files.example.invalid/")) {
                return RecipeHttpResponse(206, emptyMap(), "x")
            }
            val body = bodies[request.url]
                ?: return RecipeHttpResponse(403, emptyMap(), "forbidden")
            return RecipeHttpResponse(200, emptyMap(), body)
        }
    }

    private fun plan(band: String = "480p", releaseId: Long = 7L) = RecipePlan(
        recipes = listOf(recipe("a", 1), recipe("b", 2), recipe("c", 3), recipe("d", 4)),
        releaseId = releaseId,
        band = band,
        serverTimeSeconds = 1_000_100L,
    )

    private fun runner() = RecipeRunner(
        transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-a" to
                    """<a href="https://files.example.invalid/one.mp4">""",
            ),
        ),
    )

    @Test
    fun `detail adopts the home race instead of starting a second mint`() = runBlocking {
        val home = MintWarmStore.startOrJoin(7101, plan(releaseId = 7101L), MintWarmSource.HOME, runner())!!
        // Best+2 only: the fourth recipe never enters the warm race.
        assertEquals(listOf("a", "b", "c"), home.recipeIds)
        val detail = MintWarmStore.startOrJoin(7101, plan(releaseId = 7101L), MintWarmSource.DETAIL, runner())!!
        assertSame(home, detail)
        assertEquals(MintWarmSource.HOME, detail.source)
        val attempt = detail.deferred.await()
        val minted = (attempt as RecipeRunner.MintAttempt.Minted).minted
        assertEquals("a", minted.recipe.recipeId)
        assertSame(home, MintWarmStore.peek(7101))
    }

    @Test
    fun `a different band replaces the warm for that print`() = runBlocking {
        val home = MintWarmStore.startOrJoin(7102, plan("480p", 7102L), MintWarmSource.HOME, runner())!!
        home.deferred.await()
        val other = MintWarmStore.startOrJoin(7102, plan("720p", 7102L), MintWarmSource.DETAIL, runner())!!
        assertFalse(home === other)
        assertEquals("720p", other.band)
        other.deferred.await()
        Unit
    }

    @Test
    fun `cancel in flight keeps the excepted print and drops the rest`() = runBlocking {
        val keep = MintWarmStore.startOrJoin(7103, plan(releaseId = 7103L), MintWarmSource.HOME, runner())!!
        val dropPlan = plan(releaseId = 7104L)
        // Slow transport: the drop race is deterministically
        // still in flight at cancel time. A fast fake race could
        // finish first, and finished winners stay by design —
        // that timing flake failed CI370.
        val slowRunner = RecipeRunner(
            transport = FakeTransport(
                mapOf(
                    "https://example.invalid/bridge-a" to
                        """<a href="https://files.example.invalid/one.mp4">""",
                ),
                delayMs = 5_000L,
            ),
        )
        MintWarmStore.startOrJoin(7104, dropPlan, MintWarmSource.HOME, slowRunner)
        MintWarmStore.cancelInFlight(exceptReleaseId = 7103, reason = "playback")
        assertNull(MintWarmStore.peek(7104))
        assertSame(keep, MintWarmStore.peek(7103))
        keep.deferred.await()
        Unit
    }

    @Test
    fun `concurrent home and detail start join one race only`() {
        val pool = Executors.newFixedThreadPool(8)
        val gate = CountDownLatch(1)
        try {
            val futures = (1..16).map { i ->
                pool.submit<MintWarmStore.Entry?> {
                    gate.await()
                    MintWarmStore.startOrJoin(
                        7106, plan(releaseId = 7106L),
                        if (i % 2 == 0) MintWarmSource.HOME
                        else MintWarmSource.DETAIL,
                        runner(),
                    )
                }
            }
            gate.countDown()
            val entries = futures.map { it.get() }
            assertTrue(entries.all { it === entries.first() })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `cancelled warm is cancelled, never all failed`() = runBlocking {
        val hanging = RecipeRunner(
            transport = object : RecipeTransport {
                override suspend fun fetch(
                    request: RecipeHttpRequest,
                ): RecipeHttpResponse {
                    delay(10_000)
                    return RecipeHttpResponse(403, emptyMap(), "late")
                }
            },
        )
        val entry = MintWarmStore.startOrJoin(
            7107, plan(releaseId = 7107L), MintWarmSource.HOME, hanging,
        )!!
        MintWarmStore.cancelInFlight(reason = "playback")
        val cancelled = try {
            entry.deferred.await(); false
        } catch (_: CancellationException) {
            true
        }
        assertTrue(cancelled)
        assertNull(MintWarmStore.peek(7107))
    }

    @Test
    fun `huge mint ttl does not overflow into expired`() {
        assertTrue(reusable(mintTtlSeconds = Long.MAX_VALUE))
    }

    @Test
    fun `an all failed warm is not joinable afterwards`() = runBlocking {
        val dead = RecipeRunner(transport = FakeTransport(emptyMap()))
        val entry = MintWarmStore.startOrJoin(7105, plan(releaseId = 7105L), MintWarmSource.HOME, dead)!!
        val attempt = entry.deferred.await()
        assertTrue(attempt is RecipeRunner.MintAttempt.AllFailed)
        // Finished with no mint: peek evicts it, Play races fresh.
        assertNull(MintWarmStore.peek(7105))
    }

    @Test
    fun `generation purge drops finished winner and cancels adopted in flight`() = runBlocking {
        val finished = MintWarmStore.startOrJoin(
            7108, plan(releaseId = 7108L), MintWarmSource.HOME, runner())!!
        finished.deferred.await()
        assertSame(finished, MintWarmStore.peek(7108))
        val slowRunner = RecipeRunner(
            transport = FakeTransport(
                mapOf(
                    "https://example.invalid/bridge-a" to
                        """<a href="https://files.example.invalid/one.mp4">""",
                ),
                delayMs = 5_000L,
            ),
        )
        val inFlight = MintWarmStore.startOrJoin(
            7109, plan(releaseId = 7109L), MintWarmSource.DETAIL, slowRunner)!!
        inFlight.adopted = true
        val purged = MintWarmStore.purgeForGeneration("generation")
        assertTrue(purged >= 2)
        assertNull(MintWarmStore.peek(7108))
        assertNull(MintWarmStore.peek(7109))
        val cancelled = try {
            inFlight.deferred.await(); false
        } catch (_: CancellationException) {
            true
        }
        assertTrue(cancelled)
        // Join after purge starts a fresh race.
        val fresh = MintWarmStore.startOrJoin(
            7108, plan(releaseId = 7108L), MintWarmSource.DETAIL, runner())!!
        assertFalse(fresh === finished)
        fresh.deferred.await()
        Unit
    }

    private fun slowRunner() = RecipeRunner(
        transport = FakeTransport(
            mapOf(
                "https://example.invalid/bridge-a" to
                    """<a href="https://files.example.invalid/one.mp4">""",
            ),
            delayMs = 5_000L,
        ),
    )

    @Test
    fun `detail race is adopted from birth and peek adopt marks it`() {
        val detail = MintWarmStore.startOrJoin(
            7201, plan(releaseId = 7201L), MintWarmSource.DETAIL, slowRunner(),
        )!!
        assertTrue(detail.adopted)
        val home = MintWarmStore.startOrJoin(
            7202, plan(releaseId = 7202L), MintWarmSource.HOME, slowRunner(),
        )!!
        assertFalse(home.adopted)
        // Plain peek never adopts; adopt peek (Detail join) does.
        assertSame(home, MintWarmStore.peek(7202))
        assertFalse(home.adopted)
        assertSame(home, MintWarmStore.peek(7202, adopt = true))
        assertTrue(home.adopted)
    }

    @Test
    fun `adopted race survives offscreen and source cancels`() {
        val adopted = MintWarmStore.startOrJoin(
            7203, plan(releaseId = 7203L), MintWarmSource.DETAIL, slowRunner(),
        )!!
        val plain = MintWarmStore.startOrJoin(
            7204, plan(releaseId = 7204L), MintWarmSource.SEARCH, slowRunner(),
        )!!
        MintWarmStore.cancelSource(
            MintWarmSource.DETAIL, reason = "query-change",
        )
        MintWarmStore.cancelExcept(emptyList(), reason = "offscreen")
        assertSame(adopted, MintWarmStore.peek(7203))
        assertFalse(adopted.deferred.isCancelled)
        assertNull(MintWarmStore.peek(7204))
        assertTrue(plain.deferred.isCancelled)
    }

    @Test
    fun `queue surface cannot replace an adopted race with another band`() {
        val adopted = MintWarmStore.startOrJoin(
            7205, plan("480p", 7205L), MintWarmSource.DETAIL, slowRunner(),
        )!!
        val joined = MintWarmStore.startOrJoin(
            7205, plan("720p", 7205L), MintWarmSource.HOME, slowRunner(),
        )!!
        assertSame(adopted, joined)
        assertFalse(adopted.deferred.isCancelled)
    }

    @Test
    fun `prune never cancels an adopted race for shelf room`() {
        val adopted = MintWarmStore.startOrJoin(
            7206, plan(releaseId = 7206L), MintWarmSource.DETAIL, slowRunner(),
        )!!
        // Fill the shelf past the cap with plain in-flight races;
        // pruning must evict plain races, never the adopted one.
        for (id in 7210 until 7210 + MINT_WARM_MAX_ENTRIES + 2) {
            MintWarmStore.startOrJoin(
                id, plan(releaseId = id.toLong()), MintWarmSource.HOME,
                slowRunner(),
            )
        }
        assertSame(adopted, MintWarmStore.peek(7206))
        assertFalse(adopted.deferred.isCancelled)
    }

    @Test
    fun `pre flip winner never peeks after generation flip`() = runBlocking {
        com.raddstream.app.data.CacheGeneration.current = "gen-a"
        val entry = MintWarmStore.startOrJoin(
            7110, plan(releaseId = 7110L), MintWarmSource.HOME, runner())!!
        entry.deferred.await()
        com.raddstream.app.data.CacheGeneration.current = "gen-b"
        assertNull(MintWarmStore.peek(7110))
        com.raddstream.app.data.CacheGeneration.current = null
        Unit
    }
}
