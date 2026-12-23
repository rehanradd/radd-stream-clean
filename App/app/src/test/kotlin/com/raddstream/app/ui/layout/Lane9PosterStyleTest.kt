package com.raddstream.app.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lane9PosterStyleTest — designer/artist pass (23 Dec 2026).
 *
 * One poster style across Home, Search, Detail, Player, Downloads,
 * Profile and Settings: a poster asset always gets a whole 2:3 slot
 * (never a wide middle slice, never a 0.8 crop), one corner-radius tier
 * by width (under 56dp Thumb 8, 56-71dp Input 12, 72dp+ Poster 16),
 * and grouped cards share the Group 24 family with concentric rows.
 *
 * Plain JUnit4 source scan, like [CardGeometryTest]: the drift this
 * guards is invisible to layout tests — each old slot looked fine alone.
 */
class Lane9PosterStyleTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private fun uiSource(relative: String): String =
        File(repoRoot, "App/app/src/main/kotlin/com/raddstream/app/ui/$relative")
            .readText()
            .replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")

    @Test
    fun posterSurfacesHaveOneOwnerAndSaneSizes() {
        assertEquals(48, CardGeometry.SEARCH_INSTANT_THUMB_WIDTH_DP)
        assertEquals(64, CardGeometry.DOWNLOADS_ROW_THUMB_WIDTH_DP)
        assertEquals(44, CardGeometry.PLAYER_UP_NEXT_POSTER_WIDTH_DP)
        assertEquals(36, CardGeometry.PLAYER_QUEUE_POSTER_WIDTH_DP)
        assertEquals(80, CardGeometry.EPISODE_STILL_WIDTH_DP)
        assertEquals(88, CardGeometry.CAST_PHOTO_DIAMETER_DP)
        assertTrue(
            "cast face keeps a margin inside its tile",
            CardGeometry.CAST_PHOTO_DIAMETER_DP < CardGeometry.CAST_CARD_WIDTH_DP,
        )
        assertTrue(
            "post-play previews are capped, landscape cannot grow them huge",
            CardGeometry.POST_PLAY_PREVIEW_MAX_WIDTH_DP in 100..140,
        )
    }

    @Test
    fun noPosterIsSlicedIntoAWideOrCroppedSlot() {
        val playerCards = uiSource("screens/PlayerCards.kt")
        val playerSheets = uiSource("screens/PlayerSheets.kt")
        val continueRow = uiSource("components/ContinueWatchingRow.kt")
        // The old slots: 56x32dp wide slice of a 2:3 poster (Player
        // up-next + queue) and 40x50dp 0.8 crop (Home Continue card).
        assertFalse("up-next poster sliced wide again", "size(56.dp, 32.dp)" in playerCards)
        assertFalse("queue poster sliced wide again", "width(56.dp).height(32.dp)" in playerSheets)
        assertFalse("continue poster cropped 0.8 again", "width(40.dp).height(50.dp)" in continueRow)
        assertTrue("up-next reads its geometry owner", "PLAYER_UP_NEXT_POSTER_WIDTH_DP" in playerCards)
        assertTrue("queue reads its geometry owner", "PLAYER_QUEUE_POSTER_WIDTH_DP" in playerSheets)
        assertTrue(
            "downloads thumb reads its geometry owner",
            "DOWNLOADS_ROW_THUMB_WIDTH_DP" in uiSource("screens/DownloadsScreen.kt"),
        )
        assertTrue(
            "search instant thumb reads its geometry owner",
            "SEARCH_INSTANT_THUMB_WIDTH_DP" in uiSource("screens/SearchScreen.kt"),
        )
    }

    @Test
    fun groupedCardsShareOneFamily() {
        val profile = uiSource("screens/ProfileScreen.kt")
        val settings = uiSource("screens/SettingsScreen.kt")
        assertFalse("profile group radius literal is back", "RoundedCornerShape(24.dp)" in profile)
        assertFalse("settings 28dp group literal is back", "RoundedCornerShape(28.dp)" in settings)
        assertFalse("settings 14dp row literal is back", "RoundedCornerShape(14.dp)" in settings)
        assertTrue("profile rows are concentric Card corners", "RaddTokens.Shape.Card" in profile)
        assertTrue("settings groups use the Group family", "RaddTokens.Shape.Group" in settings)
    }

    @Test
    fun liveTvShapesShareOneFamilyAndKeepChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        // LiveTv had 5 numeric shape literals and no zero guard. Site
        // map, every radius exact so nothing moves on screen: the
        // channel card 12 (home rail) to Input and 16 to Card, and
        // the three logo-plate 12s (home-rail shadow + clip, compact
        // plate clip) to Input. Pills already read Shape.Pill.
        val numericShape = Regex("""RoundedCornerShape\(\s*\d""")
        assertFalse("liveTv numeric shape literal is back", numericShape.containsMatchIn(liveTv))
        assertFalse("liveTv shape import is back", "RoundedCornerShape" in liveTv)
        assertTrue("liveTv logo plates are Input corners", "RaddTokens.Shape.Input" in liveTv)
        assertTrue("liveTv channel cards keep the Card family", "RaddTokens.Shape.Card" in liveTv)
        assertTrue("liveTv chips keep the Pill family", "RaddTokens.Shape.Pill" in liveTv)
        // Channel art geometry preserved: 88dp home-rail logo plate
        // height and the compact 72x56dp logo plate, unchanged.
        assertTrue("liveTv home-rail plate height kept", "height(88.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "size(width = 72.dp, height = 56.dp)" in liveTv,
        )
    }

    @Test
    fun liveTvGridSpacingReadsSpaceTokensAndKeepsChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        // Grid insets/gap were 5 raw literals (top 8, bottom 24,
        // start/end 16, row gap 8). Every token holds the exact
        // shipped value (Sm 8, Xl 24, Lg 16), so nothing moves.
        assertFalse(
            "liveTv grid raw insets are back",
            "PaddingValues(top = 8.dp, bottom = 24.dp, start = 16.dp, end = 16.dp)" in liveTv,
        )
        assertTrue(
            "liveTv grid insets read Space tokens",
            "PaddingValues(top = RaddTokens.Space.Sm, bottom = RaddTokens.Space.Xl, " +
                "start = RaddTokens.Space.Lg, end = RaddTokens.Space.Lg)" in liveTv,
        )
        assertTrue(
            "liveTv grid row gap reads Space.Sm",
            "verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)" in liveTv,
        )
        // Channel art geometry preserved, same as the shapes guard:
        // 88dp home-rail plate height, compact 72x56dp plate.
        assertTrue("liveTv home-rail plate height kept", "height(88.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "size(width = 72.dp, height = 56.dp)" in liveTv,
        )
    }

    @Test
    fun liveTvGutterRowsReadSpaceTokensAndKeepChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        // Header/search/count gutter rows were 3 raw 16/4 pairs
        // (cached notice, search field, channel count heading).
        // Every token holds the exact shipped value (Lg 16, Xs 4),
        // so nothing moves on screen.
        assertFalse(
            "liveTv gutter raw 16/4 rows are back",
            "padding(horizontal = 16.dp, vertical = 4.dp)" in liveTv,
        )
        assertEquals(
            "liveTv header/search/count gutter rows read Space.Lg/Xs",
            3,
            Regex(
                Regex.escape(
                    "padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Xs)",
                ),
            ).findAll(liveTv).count(),
        )
        // Channel art geometry preserved, same as the shapes guard:
        // 88dp home-rail plate height, compact 72x56dp plate.
        assertTrue("liveTv home-rail plate height kept", "height(88.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "size(width = 72.dp, height = 56.dp)" in liveTv,
        )
    }

    @Test
    fun liveTvXsGapsReadSpaceTokenAndKeepChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        // Category row, query chip and LIVE/star column gaps were
        // 3 raw 4dp literals. Space.Xs holds the exact shipped
        // value (4), so nothing moves on screen.
        assertFalse(
            "liveTv category raw 4dp padding is back",
            "padding(vertical = 4.dp)" in liveTv,
        )
        assertFalse(
            "liveTv query/star raw 4dp gap is back",
            "spacedBy(4.dp)" in liveTv,
        )
        assertTrue(
            "liveTv category row reads Space.Xs",
            "padding(vertical = RaddTokens.Space.Xs)" in liveTv,
        )
        assertEquals(
            "liveTv query chip and LIVE/star column gaps read Space.Xs",
            2,
            Regex(
                Regex.escape("spacedBy(RaddTokens.Space.Xs)"),
            ).findAll(liveTv).count(),
        )
        // Channel art geometry preserved, same as the shapes guard:
        // 88dp home-rail plate height, compact 72x56dp plate.
        assertTrue("liveTv home-rail plate height kept", "height(88.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "size(width = 72.dp, height = 56.dp)" in liveTv,
        )
    }

    @Test
    fun liveTvSmPairReadsSpaceTokenAndKeepsChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        // Cached-notice gap and channel-card meta top padding were
        // 2 raw 8dp literals. Space.Sm holds the exact shipped
        // value (8), so nothing moves on screen.
        assertFalse(
            "liveTv cached-notice raw 8dp gap is back",
            "spacedBy(8.dp)" in liveTv,
        )
        assertFalse(
            "liveTv channel-card meta raw 8dp top padding is back",
            "padding(top = 8.dp)" in liveTv,
        )
        assertEquals(
            "liveTv grid, cached-notice and compact-card gaps read Space.Sm",
            3,
            Regex(
                Regex.escape("spacedBy(RaddTokens.Space.Sm)"),
            ).findAll(liveTv).count(),
        )
        assertTrue(
            "liveTv channel-card meta top padding reads Space.Sm",
            "padding(top = RaddTokens.Space.Sm)" in liveTv,
        )
        // Channel art geometry preserved, same as the shapes guard:
        // 88dp home-rail plate height, compact 72x56dp plate.
        assertTrue("liveTv home-rail plate height kept", "height(88.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "size(width = 72.dp, height = 56.dp)" in liveTv,
        )
    }

    @Test
    fun liveTv16PairReadsTrueOwnersAndKeepsChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        // The two raw 16dp literals had different owners. Back-to-top
        // inset is spacing: Space.Lg holds the exact shipped 16.
        // Query-pill close glyph is icon geometry, not spacing, so it
        // reads the new Icon.Xs (exact 16) instead of borrowing
        // Space.Lg for a same-number different job. Nothing moves.
        assertFalse(
            "liveTv back-to-top raw 16dp padding is back",
            "padding(16.dp)" in liveTv,
        )
        assertFalse(
            "liveTv query-pill raw 16dp icon size is back",
            "size(16.dp)" in liveTv,
        )
        assertEquals(
            "liveTv back-to-top inset reads Space.Lg once",
            1,
            Regex(Regex.escape("padding(RaddTokens.Space.Lg)"))
                .findAll(liveTv).count(),
        )
        assertEquals(
            "liveTv query-pill close glyph reads Icon.Xs once",
            1,
            Regex(Regex.escape("size(RaddTokens.Icon.Xs)"))
                .findAll(liveTv).count(),
        )
        assertTrue(
            "Icon.Xs keeps the exact shipped 16dp glyph size",
            "val Xs: Dp = 16.dp" in uiSource("theme/RaddTokens.kt"),
        )
        // Channel art geometry preserved and counted, same as the
        // shapes guard: one 88dp home-rail plate height, one compact
        // 72x56dp plate. Jade/poster surfaces untouched by this pair.
        assertEquals(
            "liveTv home-rail plate height kept once",
            1,
            Regex(Regex.escape("height(88.dp)")).findAll(liveTv).count(),
        )
        assertEquals(
            "liveTv compact logo plate geometry kept once",
            1,
            Regex(Regex.escape("size(width = 72.dp, height = 56.dp)"))
                .findAll(liveTv).count(),
        )
    }

    @Test
    fun liveTvRemaining8ReadTrueOwnersAndKeepChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        val tokens = uiSource("theme/RaddTokens.kt")
        // Last 8 raw literals, each onto its true owner at the exact
        // shipped value, no same-number borrowing: refresh ring and
        // its stroke are Spinner geometry (not Icon/Space/Border),
        // query-chip cap, home-rail card padding and LIVE dot are
        // Component geometry (dot is not Space.Xxs), the two card
        // gaps are Space. Nothing moves on screen.
        for (raw in listOf(
            "size(20.dp)", "strokeWidth = 2.dp", "widthIn(max = 180.dp)",
            "padding(10.dp)", "spacedBy(6.dp)", "spacedBy(3.dp)", "size(6.dp)",
        )) {
            assertFalse("liveTv raw $raw is back", raw in liveTv)
        }
        for (read in listOf(
            "size(RaddTokens.Spinner.Primary)",
            "strokeWidth = RaddTokens.Spinner.StrokeInline",
            "widthIn(max = RaddTokens.Component.LiveTvQueryChipMaxWidth)",
            "padding(RaddTokens.Component.LiveTvHomeRailCardPadding)",
            "spacedBy(RaddTokens.Space.Xxs)",
            "spacedBy(RaddTokens.Space.Step3)",
            "size(RaddTokens.Component.LiveTvLiveDotSize)",
        )) {
            assertEquals(
                "liveTv reads $read once",
                1,
                Regex(Regex.escape(read)).findAll(liveTv).count(),
            )
        }
        for (value in listOf(
            "val Primary: Dp = 20.dp", "val StrokeInline: Dp = 2.dp",
            "val LiveTvQueryChipMaxWidth: Dp = 180.dp",
            "val LiveTvHomeRailCardPadding: Dp = 10.dp",
            "val LiveTvLiveDotSize: Dp = 6.dp",
            "val Xxs: Dp = 6.dp", "val Step3: Dp = 3.dp",
        )) {
            assertTrue("token keeps exact shipped value: $value", value in tokens)
        }
        // Only art stays literal, documented token-exempt: one 88dp
        // home-rail plate height, one compact 72x56dp plate.
        // Jade/poster surfaces untouched by this slice.
        assertEquals(
            "liveTv home-rail plate height kept once",
            1,
            Regex(Regex.escape("height(88.dp)")).findAll(liveTv).count(),
        )
        assertEquals(
            "liveTv compact logo plate geometry kept once",
            1,
            Regex(Regex.escape("size(width = 72.dp, height = 56.dp)"))
                .findAll(liveTv).count(),
        )
        val rawLiveTv = File(
            repoRoot,
            "App/app/src/main/kotlin/com/raddstream/app/ui/screens/LiveTvScreen.kt",
        ).readText()
        assertTrue(
            "liveTv 88dp plate height carries its token-exempt reason",
            "token-exempt: home-rail logo plate height" in rawLiveTv,
        )
    }
}
