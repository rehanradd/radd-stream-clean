package com.raddstream.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Trailer-fallback title (23 Dec 2026): when the trailer embed fails,
 * the hero fallback is PosterHeader — poster + title + jade meta,
 * spoken complete once. The trailer's gradient + DetailTitleBlock
 * overlay must hide in that state; left up, it painted and spoke the
 * same title, meta and pill a second time over the poster header.
 *
 * Source pins, same style as the brand tests: the overlay call in
 * the trailer branch sits behind the fallback guard, the surface
 * reports the swap, and the poster header keeps its jade spoken
 * meta. Runs on the JVM with no Android runtime.
 */
class DetailTrailerFallbackTitleTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private fun source(relativePath: String): String {
        val file = File(repoRoot, relativePath)
        assertTrue("$relativePath must exist", file.isFile)
        return file.readText()
    }

    private val detailScreen by lazy {
        source("App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt")
    }

    private val trailerHero by lazy {
        source("App/app/src/main/kotlin/com/raddstream/app/ui/components/TrailerHero.kt")
    }

    /** The trailer branch of DetailHeroSection, up to the backdrop plan. */
    private fun trailerBranch(): String {
        val start = detailScreen.indexOf("    if (trailerHero) {")
        assertTrue("trailer branch must exist", start >= 0)
        val end = detailScreen.indexOf("    // Banner fit", start)
        assertTrue("backdrop plan must follow the trailer branch", end > start)
        return detailScreen.substring(start, end)
    }

    @Test
    fun fallbackIsPosterHeaderAndOverlayHidesBehindTheGuard() {
        val branch = trailerBranch()
        // The fallback carries poster + title + meta itself.
        assertTrue(branch.contains("fallback = {"))
        assertTrue(branch.contains("PosterHeader("))
        // The surface reports the swap into the branch's own state.
        assertTrue(branch.contains("onFallbackChanged = { trailerFallbackShown = it }"))
        // Exactly one direct DetailTitleBlock call in the branch —
        // the overlay — and it sits behind the hide guard, after
        // the fallback, with the gradient inside the same guard.
        assertEquals(1, Regex("""DetailTitleBlock\(""").findAll(branch).count())
        val guard = branch.indexOf("if (!trailerFallbackShown) {")
        val gradient = branch.indexOf(".height(160.dp)")
        val overlay = branch.indexOf("DetailTitleBlock(")
        assertTrue("overlay guard must exist", guard >= 0)
        assertTrue("gradient must hide with the overlay", gradient > guard)
        assertTrue("overlay title must hide behind the guard", overlay > guard)
        // The fallback drops the trailer's 272dp ink stage, so the
        // poster header sits as in the other placements.
        assertTrue(branch.contains("if (trailerFallbackShown) {"))
    }

    @Test
    fun surfaceReportsTheFallbackSwapAtOnce() {
        assertTrue(trailerHero.contains("onFallbackChanged: (Boolean) -> Unit"))
        // No-embed entry / trailer change.
        assertTrue(
            trailerHero.contains(
                "LaunchedEffect(fallbackShown) { onFallbackChanged(fallbackShown) }",
            ),
        )
        // Load failure reports in the same change that swaps the
        // fallback in, so no frame paints both title blocks.
        val failed = trailerHero.indexOf("failed = true")
        val reported = trailerHero.indexOf("onFallbackChanged(true)")
        assertTrue("failure must set the fallback state", failed >= 0)
        assertTrue("failure must report at once", reported > failed)
    }

    @Test
    fun posterHeaderKeepsJadeMetaSpokenCompleteOnce() {
        // PosterHeader's title block is the poster-header placement:
        // jade painted meta, complete spoken line replacing it.
        assertTrue(detailScreen.contains("posterHeader = true,"))
        assertTrue(
            detailScreen.contains("color = MaterialTheme.colorScheme.primary,"),
        )
        assertTrue(
            detailScreen.contains(
                "Modifier.clearAndSetSemantics { contentDescription = spoken }",
            ),
        )
        // The poster itself stays unnamed — the title beside it
        // already speaks, so the title is heard once.
        val posterHeader = detailScreen.substring(
            detailScreen.indexOf("private fun PosterHeader("),
        )
        assertTrue(posterHeader.contains("contentDescription = null,"))
    }
}
