package com.raddstream.app.player.recipe

import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeStep
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 31 Dec 2026 mint-storm flaw (vidbolt code5366 device proof):
 * Cells E2 fired 7 mint attempts and Kakuda 13 for ONE title
 * open — warm, play race, download race and retries each built
 * their own runner and re-minted the same host+unit+band with
 * no shared state, self-triggering the host 429, then player
 * 409. Wrong: every door mints alone. Right: single-flight
 * join, reuse inside validity, host 429 cooldown with backoff
 * honouring Retry-After, expiry re-mint always fresh.
 * Generic host names only; no host is hardcoded anywhere.
 */
class MintSingleFlight20261231Test {

    private fun recipe(
        host: String = "anyhost",
        copyId: Long? = 42L,
        recipeId: String = "r-storm",
    ) = WireRecipe(
        recipeId = recipeId,
        recipeVersion = 1,
        rank = 1,
        host = host,
        protocol = "hls",
        copyId = copyId,
        provenAt = 1_000_000L,
        recipeTtlSeconds = 86_400L,
        mintTtlSeconds = 300L,
        steps = listOf(
            WireRecipeStep(
                type = "get",
                url = "https://example.invalid/bridge",
                out = "page",
            ),
            WireRecipeStep(
                type = "extract", from = "page.body",
                pattern = "https://files\\.example\\.invalid/[^\"<]+",
                out = "file_url",
            ),
        ),
    )

    private fun plan(
        host: String = "anyhost",
        releaseId: Long? = 7L,
        band: String = "720p",
        copyId: Long? = 42L,
        recipeId: String = "r-storm",
    ) = RecipePlan(
        recipes = listOf(recipe(host, copyId, recipeId)),
        releaseId = releaseId,
        serverTimeSeconds = 1_000_100L,
        band = band,
    )

    /** Bridge hit = one real mint walk. File leg can 429. */
    private class StormTransport(
        var fileStatus: Int = 200,
        var retryAfter: String? = null,
        private val bridgeDelayMs: Long = 0L,
    ) : RecipeTransport {
        var bridgeHits = 0
        override suspend fun fetch(
            request: RecipeHttpRequest,
        ): RecipeHttpResponse = when {
            request.url.contains("bridge") -> {
                bridgeHits++
                if (bridgeDelayMs > 0L) delay(bridgeDelayMs)
                RecipeHttpResponse(
                    200, emptyMap(),
                    "<a href=\"https://files.example.invalid/master.m3u8\">",
                )
            }
            request.url.endsWith("master.m3u8") ->
                if (fileStatus == 429) {
                    RecipeHttpResponse(
                        429,
                        retryAfter?.let {
                            mapOf("Retry-After" to listOf(it))
                        } ?: emptyMap(),
                        "slow down",
                    )
                } else {
                    RecipeHttpResponse(
                        200, emptyMap(),
                        "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2800000," +
                            "RESOLUTION=1280x720\nvariant.m3u8\n",
                    )
                }
            request.url.endsWith("variant.m3u8") -> RecipeHttpResponse(
                200, emptyMap(), "#EXTM3U\nseg1.ts\n",
            )
            request.url.endsWith("seg1.ts") ->
                RecipeHttpResponse(206, emptyMap(), "x")
            else -> RecipeHttpResponse(404, emptyMap(), "no")
        }
    }

    @Test
    fun `concurrent play and download doors join one mint`() = runBlocking {
        val gate = MintSingleFlight()
        val transport = StormTransport(bridgeDelayMs = 200L)
        val play = RecipeRunner(transport = transport, mintGate = gate)
        val download = RecipeRunner(transport = transport, mintGate = gate)
        val (playAttempt, downloadAttempt) = coroutineScope {
            val a = async { play.mintForPlay(plan()) }
            val b = async {
                download.mintForDownload(plan(), protocol = "hls")
            }
            a.await() to b.await()
        }
        assertTrue(playAttempt is RecipeRunner.MintAttempt.Minted)
        assertTrue(downloadAttempt is RecipeRunner.MintAttempt.Minted)
        assertEquals(
            (playAttempt as RecipeRunner.MintAttempt.Minted).minted.fileUrl,
            (downloadAttempt as RecipeRunner.MintAttempt.Minted)
                .minted.fileUrl,
        )
        assertEquals(1, transport.bridgeHits)
    }

    @Test
    fun `still-valid minted url is reused, expired reuse re-mints`() =
        runBlocking {
            var now = System.currentTimeMillis()
            val gate = MintSingleFlight(clockMs = { now })
            val transport = StormTransport()
            val runner = RecipeRunner(transport = transport, mintGate = gate)
            assertTrue(
                runner.mintForPlay(plan())
                    is RecipeRunner.MintAttempt.Minted,
            )
            assertTrue(
                runner.mintForDownload(plan(), protocol = "hls")
                    is RecipeRunner.MintAttempt.Minted,
            )
            assertEquals(1, transport.bridgeHits)
            // Past the reuse window the same door mints fresh.
            now += MintSingleFlight.REUSE_WINDOW_MS + 1_000L
            assertTrue(
                runner.mintForPlay(plan())
                    is RecipeRunner.MintAttempt.Minted,
            )
            assertEquals(2, transport.bridgeHits)
        }

    @Test
    fun `different band is a different mint, never a false join`() =
        runBlocking {
            val gate = MintSingleFlight()
            val transport = StormTransport()
            val runner = RecipeRunner(transport = transport, mintGate = gate)
            assertTrue(
                runner.mintForPlay(plan(band = "720p"))
                    is RecipeRunner.MintAttempt.Minted,
            )
            assertTrue(
                runner.mintForPlay(plan(band = "1080p"))
                    is RecipeRunner.MintAttempt.Minted,
            )
            assertEquals(2, transport.bridgeHits)
        }

    @Test
    fun `429 puts host in cooldown, other unit fails fast, then heals`() =
        runBlocking {
            var now = System.currentTimeMillis()
            val gate = MintSingleFlight(clockMs = { now })
            val transport = StormTransport(fileStatus = 429)
            val runner = RecipeRunner(transport = transport, mintGate = gate)
            val first = runner.mintForPlay(plan())
            assertTrue(first is RecipeRunner.MintAttempt.AllFailed)
            assertEquals(1, transport.bridgeHits)
            // Same host, different title, inside the cooldown:
            // no new mint presses the rate-limited host.
            val second = runner.mintForPlay(
                plan(releaseId = 8L, copyId = 43L, recipeId = "r-other"),
            )
            assertTrue(second is RecipeRunner.MintAttempt.AllFailed)
            val failure = (second as RecipeRunner.MintAttempt.AllFailed)
                .failures.single().failure
            assertEquals(429, failure.httpStatus)
            assertEquals(1, transport.bridgeHits)
            // Cooldown over + host healthy again: minting resumes.
            now += MintSingleFlight.COOLDOWN_BASE_MS + 1_000L
            transport.fileStatus = 200
            assertTrue(
                runner.mintForPlay(
                    plan(releaseId = 8L, copyId = 43L, recipeId = "r-other"),
                ) is RecipeRunner.MintAttempt.Minted,
            )
            assertEquals(2, transport.bridgeHits)
        }

    @Test
    fun `retry-after wait is honoured over the exponential guess`() =
        runBlocking {
            var now = System.currentTimeMillis()
            val gate = MintSingleFlight(clockMs = { now })
            val transport = StormTransport(
                fileStatus = 429, retryAfter = "120",
            )
            val runner = RecipeRunner(transport = transport, mintGate = gate)
            assertTrue(
                runner.mintForPlay(plan())
                    is RecipeRunner.MintAttempt.AllFailed,
            )
            // 30 s later the 20 s guess would be over, but the
            // host said 120 s: still cooling down, ~90 s left.
            now += 30_000L
            val second = runner.mintForPlay(
                plan(releaseId = 8L, copyId = 43L, recipeId = "r-other"),
            )
            assertTrue(second is RecipeRunner.MintAttempt.AllFailed)
            val failure = (second as RecipeRunner.MintAttempt.AllFailed)
                .failures.single().failure
            assertEquals(429, failure.httpStatus)
            assertNotNull(failure.retryAfterMs)
            assertTrue(failure.retryAfterMs!! in 80_000L..95_000L)
            assertEquals(1, transport.bridgeHits)
        }

    @Test
    fun `expiry re-mint never reuses the cached url`() = runBlocking {
        val gate = MintSingleFlight()
        val transport = StormTransport()
        val runner = RecipeRunner(transport = transport, mintGate = gate)
        assertTrue(
            runner.mintForPlay(plan()) is RecipeRunner.MintAttempt.Minted,
        )
        assertEquals(1, transport.bridgeHits)
        val reminted = runner.reMint(plan(), recipe())
        assertNotNull(reminted)
        assertEquals(2, transport.bridgeHits)
    }

    @Test
    fun `recipe without unit identity mints ungated as before`() =
        runBlocking {
            val gate = MintSingleFlight()
            val transport = StormTransport()
            val runner = RecipeRunner(transport = transport, mintGate = gate)
            val legacy = plan(releaseId = null, copyId = null)
            assertTrue(
                runner.mintForPlay(legacy)
                    is RecipeRunner.MintAttempt.Minted,
            )
            assertTrue(
                runner.mintForPlay(legacy)
                    is RecipeRunner.MintAttempt.Minted,
            )
            assertEquals(2, transport.bridgeHits)
        }

    @Test
    fun `joiner survives leader cancellation and mints its own`() =
        runBlocking {
            val gate = MintSingleFlight()
            val key = MintSingleFlight.Key("anyhost", 7L, "720p", "r-storm")
            val minted = MintedRecipe(
                recipe = recipe(),
                fileUrl = "https://files.example.invalid/master.m3u8",
                headers = emptyMap(),
                mintedAtMs = System.currentTimeMillis(),
            )
            var joinerBlockRuns = 0
            coroutineScope {
                val leader = launch {
                    gate.run(key) {
                        delay(5_000L)
                        minted to null
                    }
                }
                delay(100L)
                val joiner = async {
                    gate.run(key) {
                        joinerBlockRuns++
                        minted to null
                    }
                }
                delay(100L)
                leader.cancel()
                val result = joiner.await()
                assertNotNull(result.first)
                assertEquals(1, joinerBlockRuns)
            }
        }

    @Test
    fun `download never reuses a dash mint`() = runBlocking {
        val gate = MintSingleFlight()
        val key = MintSingleFlight.Key("anyhost", 7L, "720p", "r-storm")
        val dash = MintedRecipe(
            recipe = recipe().copy(protocol = "dash"),
            fileUrl = "https://files.example.invalid/manifest.mpd",
            headers = emptyMap(),
            mintedAtMs = System.currentTimeMillis(),
        )
        var runs = 0
        gate.run(key) { runs++; dash to null }
        val second = gate.run(key, downloadGate = true) {
            runs++
            dash to null
        }
        assertNotNull(second.first)
        assertEquals(2, runs)
    }

    @Test
    fun `cooldown wait doubles and caps, retry-after parse is honest`() {
        assertEquals(
            MintSingleFlight.COOLDOWN_BASE_MS,
            MintSingleFlight.cooldownWaitMs(1, null),
        )
        assertEquals(
            MintSingleFlight.COOLDOWN_BASE_MS * 2,
            MintSingleFlight.cooldownWaitMs(2, null),
        )
        assertEquals(
            MintSingleFlight.COOLDOWN_MAX_MS,
            MintSingleFlight.cooldownWaitMs(9, null),
        )
        assertEquals(
            MintSingleFlight.RETRY_AFTER_CAP_MS,
            MintSingleFlight.cooldownWaitMs(1, 9_999_999L),
        )
        assertEquals(45_000L, parseRetryAfterMs("45", 1_000L))
        assertNull(parseRetryAfterMs("soon", 1_000L))
        assertNull(parseRetryAfterMs(null, 1_000L))
        assertNull(parseRetryAfterMs("-5", 1_000L))
        // HTTP-date form: Wed, 21 Oct 2015 07:28:00 GMT.
        val dateMs = parseRetryAfterMs(
            "Wed, 21 Oct 2015 07:28:00 GMT", 1_445_412_400_000L,
        )
        assertEquals(80_000L, dateMs)
    }
}
