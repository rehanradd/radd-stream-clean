package com.raddstream.app.diagnostics

import com.raddstream.app.http.HttpHeaders
import com.raddstream.app.player.recipe.RecipeErrorClass
import com.raddstream.app.player.recipe.RecipeFailure
import com.raddstream.app.player.recipe.diagnosticSummary
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane B mega timeout/headers pins (28 Dec 2026).
 * Synthetic/owned fixtures only: no catalog mint, no network.
 */
class MintTimeoutHeaders20261228Test {

    private fun event(
        id: Long,
        severity: DiagnosticsSeverity,
        summary: String,
        detail: String,
        host: String = "insertunit",
    ) = DiagnosticsEvent(
        id, id * 1000, DiagnosticsType.RESOLVER, severity,
        summary, detail, null, "Owned Fixture", null, host,
        "TIMEOUT", null,
    )

    @Test fun mintTimeoutWarningRowReasonNextFallbackHeaderNames() {
        // Pre-fix shape: WARNING resolver timeout was invisible
        // to reasonOf (reason=none, nextFallback=none).
        val events = listOf(
            event(
                1, DiagnosticsSeverity.WARNING, "Recipe failed: insertunit",
                "class=timeout step=2 http=0 mintedOk=false" +
                    " reqHeaders=origin,referer,user-agent" +
                    " reason=mint_timeout timeoutMs=9500" +
                    " nextFallback=next-copy/host",
            ),
        )
        val row = HostDebugTesting.build(events, "insertunit").single()
        assertEquals("failed", row.mintState)
        assertTrue(row.reason, row.reason.contains("mint timeout step=2"))
        assertTrue(row.reason, row.reason.contains("timeoutMs=9500"))
        assertTrue(
            row.reason,
            row.reason.contains("reqHeaders=origin,referer,user-agent"),
        )
        assertEquals("next copy/host", row.nextFallback)
        assertEquals("origin,referer,user-agent", row.requestHeaderNames)
        val report = HostDebugTesting.report(listOf(row), events)
        assertTrue(report.contains("reqHeaders=origin,referer,user-agent"))
        assertTrue(report.contains("nextFallback=next copy/host"))
        // No cookie was sent, so none is claimed anywhere.
        assertFalse(report.contains("cookie"))
    }

    @Test fun mintTimeoutErrorRowBeatsStaleHttpFact() {
        val events = listOf(
            event(
                1, DiagnosticsSeverity.ERROR, "Recipe failed: insertunit",
                "class=timeout step=3 http=403 mintedOk=true" +
                    " reqHeaders=referer,user-agent timeoutMs=12000",
            ),
        )
        val (reason, next) = HostDebugTesting.reasonOf(events)
        assertTrue(reason, reason.startsWith("mint timeout step=3"))
        assertEquals("next copy/host", next)
    }

    @Test fun diagnosticSummaryCarriesHeaderNamesOnly() {
        val failure = RecipeFailure(
            RecipeErrorClass.TIMEOUT, failedStep = 2,
            detail = "secret detail never shown",
            headerNames = listOf("User-Agent", "Referer", "referer", "Origin"),
        )
        val summary = failure.diagnosticSummary()
        assertEquals(
            "class=timeout step=2 http=0 mintedOk=false" +
                " reqHeaders=origin,referer,user-agent",
            summary,
        )
        assertFalse(summary.contains("secret"))
        assertFalse(summary.contains("cookie"))
    }

    @Test fun correctedRefererOriginBeforeMediaNeverInventsCookie() {
        // Referrer spelling renamed; missing Origin filled from
        // the Referer page origin a browser sends.
        val corrected = HttpHeaders.correctedMediaHeaders(
            mapOf(
                "Referrer" to "https://host.example.com/watch/1",
                "User-Agent" to "UA",
            ),
            "https://cdn.example.com/v/movie.mp4",
        )
        assertEquals("https://host.example.com/watch/1", corrected["Referer"])
        assertFalse(corrected.keys.any { it.equals("Referrer", true) })
        assertEquals("https://host.example.com", corrected["Origin"])
        assertFalse(corrected.keys.any { it.equals("Cookie", true) })

        // An explicit Origin is mint-bound identity: it wins
        // even when it differs from the Referer host.
        val explicit = HttpHeaders.correctedMediaHeaders(
            mapOf(
                "Referer" to "https://files.example.com/",
                "Origin" to "https://mint.example.com",
            ),
            "https://cdn.example.com/v/movie.mp4",
        )
        assertEquals("https://mint.example.com", explicit["Origin"])

        // Missing identity fills from media origin; still no cookie.
        val filled = HttpHeaders.correctedMediaHeaders(
            emptyMap(), "https://cdn.example.com/v/movie.mp4",
        )
        assertEquals("https://cdn.example.com/", filled["Referer"])
        assertEquals("https://cdn.example.com", filled["Origin"])
        assertFalse(filled.keys.any { it.equals("Cookie", true) })

        // A real session cookie already present is preserved,
        // never replaced or duplicated by the correction.
        val withCookie = HttpHeaders.correctedMediaHeaders(
            mapOf("Cookie" to "session=owned-fixture"),
            "https://cdn.example.com/v/movie.mp4",
        )
        assertEquals("session=owned-fixture", withCookie["Cookie"])
        assertEquals(
            1, withCookie.keys.count { it.equals("Cookie", true) },
        )
    }

    @Test fun correctionRunsBeforeFirstProbeAndMedia() {
        val runner = File(
            "src/main/kotlin/com/raddstream/app/player/recipe/RecipeRunner.kt",
        ).readText()
        // Both mint paths correct before their first probe.
        assertTrue(
            runner.indexOf("correctedMediaHeaders") in
                0 until runner.indexOf("probeMinted(corrected"),
        )
        assertEquals(
            2, Regex("probeMinted\\(corrected").findAll(runner).count(),
        )
        assertFalse(runner.contains("retryProbe"))
        // Deadline timeout is its own reported failure with
        // reason/nextFallback/header names, not masked by an
        // earlier attempt.
        assertTrue(runner.contains("finishedBeforeDeadline"))
        assertTrue(runner.contains("reason=mint_timeout"))
        assertTrue(runner.contains("nextFallback=next-copy/host"))

        val engine = File(
            "src/main/kotlin/com/raddstream/app/player/recipe/RecipeEngine.kt",
        ).readText()
        // Transport timeout carries the actual wire header names.
        assertTrue(engine.contains("sentHeaderNames"))
        assertTrue(engine.contains("RecipeTimeoutException(e, sentHeaderNames)"))
    }

    @Test fun cancelledMintRowKeepsHeaderNames() {
        val interceptor = File(
            "src/main/kotlin/com/raddstream/app/network/" +
                "DiagnosticsTimingInterceptor.kt",
        ).readText()
        assertTrue(interceptor.contains("reason=cancelled-or-timeout"))
        assertTrue(interceptor.contains("reqHeaders="))
        assertTrue(interceptor.contains("cookie="))
    }
}
