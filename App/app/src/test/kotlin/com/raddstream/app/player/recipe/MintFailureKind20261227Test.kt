package com.raddstream.app.player.recipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** 27 Dec 2026: download prepare must not blanket-label every
 *  mint failure host_refused; kind follows the failure class. */
class MintFailureKind20261227Test {
    private fun f(c: RecipeErrorClass, http: Int = 0) =
        RecipeFailure(c, failedStep = 2, httpStatus = http, detail = "https://secret.invalid/x")

    @Test fun refusedHttpIsHostRefused() {
        assertEquals("host_refused", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.HTTP_STATUS, 403))))
        assertEquals("host_refused", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.HTTP_STATUS, 401))))
        assertEquals("host_refused", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.HTTP_STATUS, 429), f(RecipeErrorClass.HTTP_STATUS, 403))))
    }
    @Test fun timeoutExtractInvalidArePrepareFailed() {
        assertEquals("prepare_failed", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.TIMEOUT), f(RecipeErrorClass.NETWORK))))
        assertEquals("prepare_failed", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.EXTRACT_FAILED))))
        assertEquals("prepare_failed", downloadErrorKindForMintFailures(emptyList()))
        // Non-http class carrying a stray 5xx number is not a refusal.
        assertEquals("prepare_failed", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.TIMEOUT, 503))))
    }
    @Test fun all429IsRateLimited() {
        assertEquals("rate_limited", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.HTTP_STATUS, 429), f(RecipeErrorClass.HTTP_STATUS, 429))))
        // Mixed throttle + timeout keeps the wait-a-minute truth.
        assertEquals("rate_limited", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.HTTP_STATUS, 429), f(RecipeErrorClass.TIMEOUT))))
    }
    @Test fun allExpiredIsLinkExpired() {
        assertEquals("link_expired", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.EXPIRED), f(RecipeErrorClass.EXPIRED))))
        // Expired mixed with a transient class is not a gone copy.
        assertEquals("prepare_failed", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.EXPIRED), f(RecipeErrorClass.TIMEOUT))))
    }
    @Test fun gateway5xxIsPrepareFailedNotRefusal() {
        assertEquals("prepare_failed", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.HTTP_STATUS, 503))))
        assertEquals("prepare_failed", downloadErrorKindForMintFailures(
            listOf(f(RecipeErrorClass.TIMEOUT), f(RecipeErrorClass.HTTP_STATUS, 503))))
    }
    @Test fun allFailedLineCarriesCountAndClassesOnly() {
        val s = mintFailureDiagnosticLine(listOf(
            f(RecipeErrorClass.HTTP_STATUS, 403), f(RecipeErrorClass.TIMEOUT)))
        assertEquals(
            "failures=2 class=http_status step=2 http=403 mintedOk=false;" +
                "class=timeout step=2 http=0 mintedOk=false", s)
        assertFalse(s.contains("secret"))
        assertEquals("failures=0", mintFailureDiagnosticLine(emptyList()))
    }
    @Test fun probeFailureMarksMintedOkOnly() {
        val probe = f(RecipeErrorClass.HTTP_STATUS, 404).asMintedProbeFailure()
        assertEquals(
            "class=http_status step=2 http=404 mintedOk=true",
            probe.diagnosticSummary())
        assertFalse(probe.diagnosticSummary().contains("secret"))
        // Idempotent: an already-true failure is unchanged.
        assertEquals(probe, probe.asMintedProbeFailure())
    }
    @Test fun summaryNeverCarriesDetail() {
        val s = f(RecipeErrorClass.HTTP_STATUS, 403).diagnosticSummary()
        assertEquals("class=http_status step=2 http=403 mintedOk=false", s)
        assertFalse(s.contains("secret"))
    }

    @Test fun probeLegTokenRidesSummaryDetailNeverDoes() {
        val s = RecipeFailure(RecipeErrorClass.HTTP_STATUS, 0, 403,
            mintedOk = true,
            detail = "probe variant segment HTTP 403 https://secret.invalid/x")
            .diagnosticSummary()
        assertEquals(
            "class=http_status step=0 http=403 mintedOk=true leg=variant", s)
        assertFalse(s.contains("secret"))
        // Unknown/free-text detail earns no leg token.
        org.junit.Assert.assertNull(probeLegToken("probe https://secret.invalid"))
        org.junit.Assert.assertNull(probeLegToken(null))
        assertEquals("file", probeLegToken("probe file HTTP 403"))
    }
    @Test fun strippedProbeHeadersKeepUaOnly() {
        val h = strippedProbeHeaders(mapOf(
            "User-Agent" to "UA", "Referer" to "https://x.invalid/",
            "Origin" to "https://x.invalid", "Sec-Fetch-Dest" to "video"))
        assertEquals(mapOf("User-Agent" to "UA"), h)
        assertEquals(emptyMap<String, String>(),
            strippedProbeHeaders(mapOf("Referer" to "https://x.invalid/")))
    }
}
