package com.raddstream.app.ui.screens

import com.raddstream.app.network.models.PostDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Backdrop overlay spoken meta (23 Dec 2026): the poster header and
 * the error header already speak the hero meta complete in plain
 * words, but the backdrop (and trailer) overlay spoke its painted
 * line raw — "97% Match · ★8.6 · 2024 · 2 h 49 m" — with no type
 * word and no genres, and a bare type/genre-only title over a
 * backdrop lost those facts entirely because nothing painted.
 *
 * The fix is spoken-only: the overlay painting (text, style,
 * shadow, colour, two-line cap) is unchanged, and the same complete
 * plain-words line the poster header speaks now replaces the
 * painted text for a screen reader in every placement.
 *
 * Source pins, same style as the trailer-fallback test, plus the
 * pure spoken line itself. Runs on the JVM with no Android runtime.
 */
class DetailBackdropSpokenMetaTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    private val detailScreen by lazy {
        val file = File(
            repoRoot,
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/DetailScreen.kt",
        )
        assertTrue("DetailScreen.kt must exist", file.isFile)
        file.readText()
    }

    /** DetailTitleBlock's body, up to the PosterHeader below it. */
    private fun titleBlock(): String {
        val start = detailScreen.indexOf("private fun DetailTitleBlock(")
        assertTrue("DetailTitleBlock must exist", start >= 0)
        val end = detailScreen.indexOf("private fun PosterHeader(", start)
        assertTrue("PosterHeader must follow DetailTitleBlock", end > start)
        return detailScreen.substring(start, end)
    }

    @Test
    fun spokenMetaIsBuiltForEveryPlacementNotPosterHeaderOnly() {
        val block = titleBlock()
        // Built once, unconditionally — never gated on posterHeader.
        assertTrue(block.contains("val spokenMeta ="))
        assertTrue(
            block.contains(
                "detailPosterHeaderMetaSpokenLine(post, seasonCount, matchPercent, seasonLabel)",
            ),
        )
        assertFalse(block.contains("posterSpokenMeta"))
        assertFalse(block.contains("if (posterHeader) {\n            detailPosterHeaderMetaSpokenLine"))
    }

    @Test
    fun backdropOverlayPaintingUnchangedSpokenLinePlain() {
        val block = titleBlock()
        // The on-artwork (backdrop/trailer) meta branch: same painted
        // text, style, shadow, colour and cap as before the fix.
        val overlay = block.indexOf("style = MaterialTheme.typography.labelLarge.copy(shadow = textShadow)")
        assertTrue("overlay meta painting must stay", overlay >= 0)
        val overlayBranch = block.substring(overlay)
        assertTrue(
            overlayBranch.contains(
                "color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f)",
            ),
        )
        assertTrue(overlayBranch.contains("maxLines = 2"))
        // …and its spoken line is now the complete plain words,
        // replacing the painted text for a screen reader.
        assertTrue(
            overlayBranch.contains(
                "Modifier.clearAndSetSemantics { contentDescription = spoken }",
            ),
        )
        // Both meta branches speak it: poster header (jade) + overlay.
        assertEquals(
            2,
            Regex("""clearAndSetSemantics \{ contentDescription = spoken \}""")
                .findAll(block).count(),
        )
        assertTrue(block.contains("color = MaterialTheme.colorScheme.primary,"))
    }

    @Test
    fun bareTitleOverBackdropKeepsTypeAndGenresSpoken() {
        val block = titleBlock()
        // Nothing painted: the spoken line rides the title, in every
        // placement — a backdrop title no longer loses type/genres.
        assertTrue(block.contains("if (meta.isEmpty() && spokenMeta != null)"))
        assertTrue(block.contains("\"Title: \$titleText, \$spokenMeta\""))
        // The pure line behind it: type + genres, plain words.
        val post = PostDetail(
            id = 6020, title = "Example", contentType = "movie",
            genres = "Action, Drama",
        )
        assertEquals(emptyList<String>(), detailMetaParts(post, seasonCount = 0))
        assertEquals(
            "Movie, Action, Drama",
            detailPosterHeaderMetaSpokenLine(post, seasonCount = 0),
        )
    }

    @Test
    fun overlaySpokenLineIsPlainWordsNotPaintedSymbols() {
        // Painted cap unchanged; spoken expands percent, star and
        // short runtime, and adds the type word and two genres.
        val post = PostDetail(
            id = 6021, title = "Example", contentType = "movie",
            year = 2024, runtimeMinutes = 169, imdbRating = "8.6",
            genres = "Action, Drama, Thriller",
        )
        assertEquals(
            listOf("97% Match", "★8.6", "2024", "2 h 49 m"),
            detailMetaParts(post, seasonCount = 0, matchPercent = 97),
        )
        assertEquals(
            "97 percent match, rating 8.6 out of 10, 2024, Movie, " +
                "2 hours 49 minutes, Action, Drama",
            detailPosterHeaderMetaSpokenLine(post, seasonCount = 0, matchPercent = 97),
        )
    }

    @Test
    fun backdropArtStaysUnnamedTitleSpokenOnce() {
        // The backdrop image itself carries no spoken name; the
        // overlay title block is the one spoken title over it.
        val hero = detailScreen.substring(
            detailScreen.indexOf("    // Banner fit"),
            detailScreen.indexOf("private fun DetailTitleBlock("),
        )
        assertTrue(hero.contains("url = backdropUrl,"))
        assertTrue(hero.contains("contentDescription = null,"))
        assertTrue(hero.contains("onArtwork = true,"))
    }
}
