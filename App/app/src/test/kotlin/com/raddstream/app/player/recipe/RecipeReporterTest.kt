package com.raddstream.app.player.recipe

import com.raddstream.app.network.RaddStreamApi
import com.raddstream.app.network.models.WireRecipe
import com.raddstream.app.network.models.WireRecipeReport
import java.lang.reflect.Proxy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Hybrid recipe engine — failure/play reports (spec §3). Ids and error classes only: a report
 * can never leak a raw URL, header, or token. Fire-and-forget: a dead report call never
 * becomes a viewer-facing error, and a missing device id skips reporting instead of
 * inventing one.
 *
 * `runTest` + `advanceUntilIdle`: the reporter launches on the test scope, so the test waits
 * for the fire-and-forget launch to land before asserting — a plain `runBlocking` would
 * assert before the launch runs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecipeReporterTest {

    private fun recipe() = WireRecipe(recipeId = "r-1", recipeVersion = 1, band = "1080p")

    private fun plan() = RecipePlan(
        recipes = listOf(recipe()),
        releaseId = 555L,
        band = "1080p",
        reportEndpoint = "/api/v2/recipe/report",
    )

    /** A proxy API that records reportRecipe calls and answers 200 — the pattern the download
     * ledger tests use for the same interface. */
    private class CapturingApi(
        val captured: MutableList<Pair<String, WireRecipeReport>>,
        var fail: Boolean = false,
        val tokens: MutableList<String?> = ArrayList(),
    ) {
        val api: RaddStreamApi = Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(RaddStreamApi::class.java),
        ) { _, method, args ->
            val continuation = args!!.last() as Continuation<Any?>
            when (method.name) {
                "reportRecipe" -> {
                    tokens += args[1] as String?
                    captured += (args[0] as String) to (args[2] as WireRecipeReport)
                    if (fail) continuation.resumeWithException(RuntimeException("boom"))
                    else continuation.resume(Response.success(Unit))
                }
                else -> continuation.resumeWithException(
                    UnsupportedOperationException("unused in this test: ${method.name}"),
                )
            }
            COROUTINE_SUSPENDED
        } as RaddStreamApi
    }

    @Test
    fun `a failed report posts the endpoint, the ids and the error class`() = runTest {
        val capturing = CapturingApi(ArrayList())
        val reporter = RecipeReporter(capturing.api, this, "d_0123456789abcdef", "3381")
        reporter.reportFailed(
            plan(), recipe(),
            RecipeFailure(RecipeErrorClass.HTTP_STATUS, failedStep = 1, httpStatus = 403),
            elapsedMs = 812L,
        )
        advanceUntilIdle()
        assertEquals(1, capturing.captured.size)
        val (url, body) = capturing.captured[0]
        assertEquals("/api/v2/recipe/report", url)
        // Privacy: hardware-derived body id no longer sent.
        assertEquals(null, body.deviceId)
        assertTrue(!body.attemptId.isNullOrBlank())
        assertEquals("1080p", body.qualityCategory)
        assertEquals("3381", body.appVersion)
        assertEquals("r-1", body.recipeId)
        assertEquals(555L, body.releaseId)
        assertEquals("1080p", body.band)
        assertEquals("failed", body.outcome)
        assertEquals("http_status", body.errorClass)
        assertEquals(1, body.failedStep)
        assertEquals(403, body.httpStatus)
        assertEquals(812L, body.elapsedMs)
        assertTrue(body.attemptedAt > 0)
    }

    @Test
    fun `a probe failure report carries minted ok`() = runTest {
        val capturing = CapturingApi(ArrayList())
        val reporter = RecipeReporter(capturing.api, this, "d_abc", "3381")
        reporter.reportFailed(
            plan(), recipe(),
            RecipeFailure(
                RecipeErrorClass.HTTP_STATUS, failedStep = 0,
                httpStatus = 403,
            ).asMintedProbeFailure(),
            elapsedMs = 25L,
        )
        advanceUntilIdle()
        assertEquals(1, capturing.captured.size)
        assertTrue(capturing.captured[0].second.mintedOk)
        assertEquals(403, capturing.captured[0].second.httpStatus)
    }

    @Test
    fun `a played report marks minted ok and a stale report marks it not`() = runTest {
        val capturing = CapturingApi(ArrayList())
        val reporter = RecipeReporter(capturing.api, this, "d_abc", "3381")
        reporter.reportPlayed(plan(), recipe())
        reporter.reportStale(plan(), recipe())
        advanceUntilIdle()
        // Mint is not played: first frame truth is the beacon.
        assertEquals(listOf("minted", "stale"), capturing.captured.map { it.second.outcome })
        // Each attempt gets its own dedupe id.
        assertTrue(capturing.captured[0].second.attemptId !=
            capturing.captured[1].second.attemptId)
        assertTrue(capturing.captured[0].second.mintedOk)
        assertTrue(!capturing.captured[1].second.mintedOk)
    }

    @Test
    fun `report carries the device token header, legacy null still sends`() = runTest {
        val capturing = CapturingApi(ArrayList())
        val bound = RecipeReporter(
            capturing.api, this, "d_abc", "3381",
            deviceToken = { "123e4567-e89b-12d3-a456-426614174000" },
        )
        bound.reportPlayed(plan(), recipe())
        // No token provider (old wiring): still sends, server caps it.
        RecipeReporter(capturing.api, this, "d_abc", "3381")
            .reportPlayed(plan(), recipe())
        // Token fetch failure must not drop or crash the report.
        RecipeReporter(
            capturing.api, this, "d_abc", "3381",
            deviceToken = { error("store unavailable") },
        ).reportPlayed(plan(), recipe())
        advanceUntilIdle()
        assertEquals(
            listOf("123e4567-e89b-12d3-a456-426614174000", null, null),
            capturing.tokens,
        )
        assertEquals(3, capturing.captured.size)
    }

    @Test
    fun `no device id still sends anonymously`() = runTest {
        val capturing = CapturingApi(ArrayList())
        val reporter = RecipeReporter(capturing.api, this, null, "3381")
        reporter.reportFailed(
            plan(), recipe(),
            RecipeFailure(RecipeErrorClass.NETWORK),
            elapsedMs = 10L,
        )
        advanceUntilIdle()
        // Token header / legacy bucket is the identity now.
        assertEquals(1, capturing.captured.size)
        assertEquals(null, capturing.captured[0].second.deviceId)
    }

    @Test
    fun `a failing report call never throws`() = runTest {
        val capturing = CapturingApi(ArrayList(), fail = true)
        val reporter = RecipeReporter(capturing.api, this, "d_abc", "3381")
        // Must return normally: the server's demotion is best-effort, and a dead report
        // must never become a viewer-facing error.
        reporter.reportFailed(
            plan(), recipe(),
            RecipeFailure(RecipeErrorClass.TIMEOUT),
            elapsedMs = 10L,
        )
        advanceUntilIdle()
        assertEquals(1, capturing.captured.size)
    }
}
