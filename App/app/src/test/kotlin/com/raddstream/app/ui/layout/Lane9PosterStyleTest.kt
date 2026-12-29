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
        assertEquals(52, CardGeometry.DOWNLOADS_ROW_THUMB_WIDTH_DP)
        assertEquals(44, CardGeometry.PLAYER_UP_NEXT_POSTER_WIDTH_DP)
        assertEquals(36, CardGeometry.PLAYER_QUEUE_POSTER_WIDTH_DP)
        assertEquals(80, CardGeometry.EPISODE_STILL_WIDTH_DP)
        assertEquals(72, CardGeometry.CAST_CARD_WIDTH_DP)
        assertEquals(64, CardGeometry.CAST_PHOTO_DIAMETER_DP)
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
            "search instant answers are 3 posters per row",
            "searchPosterCardWidthDp" in uiSource("screens/SearchScreen.kt"),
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
        assertTrue("settings rows are concentric Card corners", "RaddTokens.Shape.Card" in settings)
        // Compact Me/Settings (25 Dec): groups joined the one Card
        // family (radius 12) — the old 16/24 Group tier is gone from
        // both grouped screens, so groups and rows share one radius.
        assertFalse("profile Group tier is back", "RaddTokens.Shape.Group" in profile)
        assertFalse("settings Group tier is back", "RaddTokens.Shape.Group" in settings)
        // One family means no numeric shape literal at all in either
        // grouped screen (the 28dp ContactDialog literal is what broke
        // main at 700d292; dialogs take MaterialTheme.shapes.extraLarge).
        val numericShape = Regex("""RoundedCornerShape\(\s*\d""")
        assertFalse("profile numeric shape literal is back", numericShape.containsMatchIn(profile))
        assertFalse("settings numeric shape literal is back", numericShape.containsMatchIn(settings))
    }

    @Test
    fun searchAndDownloadsGroupedRowsShareOneFamily() {
        val search = uiSource("screens/SearchScreen.kt")
        val downloads = uiSource("screens/DownloadsScreen.kt")
        // One family means no numeric shape literal at all in either
        // screen, same guard Profile/Settings carry: grouped rows,
        // chips, skeletons and percent lines all read RaddTokens.Shape.
        val numericShape = Regex("""RoundedCornerShape\(\s*\d""")
        assertFalse("search numeric shape literal is back", numericShape.containsMatchIn(search))
        assertFalse("downloads numeric shape literal is back", numericShape.containsMatchIn(downloads))
        assertTrue("saved-filter grouped row is the Group family", "RaddTokens.Shape.Group" in search)
        assertTrue("search grouped rows are Card corners", "RaddTokens.Shape.Card" in search)
        assertTrue("downloads grouped rows are Card corners", "RaddTokens.Shape.Card" in downloads)
        assertTrue("downloads poster thumb is the Input tier", "RaddTokens.Shape.Input" in downloads)
        // Mobile-scale sizes: Search is three posters per row, the
        // Downloads poster is 56 wide (84 tall at the poster
        // aspect, screens sprint), and the percent line stays one
        // clear thick line beside the row text.
        // Phone keeps three posters per row: posterColumns is 3 below
        // the medium breakpoint (pinned in ResponsiveLayoutTest with
        // the exact 360dp card width); wider windows add columns
        // instead of stretching the poster.
        assertTrue(
            "search keeps three posters per row on phone via shared columns",
            "(screenWidthDp - 40) / ResponsiveLayout.posterColumns(screenWidthDp)" in search,
        )
        assertEquals(52, CardGeometry.DOWNLOADS_ROW_THUMB_WIDTH_DP)
        assertTrue(
            "downloads thumb reads its geometry owner",
            "DOWNLOADS_ROW_THUMB_WIDTH_DP" in downloads,
        )
        // Percent line stays one clear thick 8dp line, now by token
        // name (ProgressBar.Download = 8dp exact, designer Downloads
        // drift slice 23 Dec) instead of the pinned literal.
        assertEquals(
            2,
            Regex("""height\(RaddTokens\.ProgressBar\.Download\)""")
                .findAll(downloads).count(),
        )
        assertFalse("downloads percent line thinned back", "height(6.dp)" in downloads)
    }

    @Test
    fun profileSpacingUsesTokensAndAvatarGeometryStaysExact() {
        val profile = uiSource("screens/ProfileScreen.kt")
        // Spacing migrated to existing exact-value Space tokens (31 -> 10
        // drift), then avatar/icon/floor geometry to Component tokens
        // (10 -> 0, hard gate in TokenDriftRatchetTest).
        assertTrue("profile page gutter reads its token", "RaddTokens.Space.Gutter" in profile)
        // Compact profile (25 Dec): card inner padding is Space.Md
        // (12), the old Step20 (20) inset is gone.
        assertTrue("profile card inner padding reads Md", "RaddTokens.Space.Md" in profile)
        assertFalse("profile Step20 inset is back", "RaddTokens.Space.Step20" in profile)
        assertTrue("profile hairline gap reads Micro", "RaddTokens.Space.Micro" in profile)
        for (raw in listOf(
            "padding(start = 16.dp",
            ".padding(24.dp)",
            ".padding(20.dp)",
            ".padding(horizontal = 12.dp)",
            "spacedBy(16.dp)",
            "spacedBy(12.dp)",
            "spacedBy(2.dp)",
            "Spacer(Modifier.width(16.dp))",
            "Spacer(Modifier.width(8.dp))",
        )) {
            assertFalse("profile raw spacing literal is back: $raw", raw in profile)
        }
        // Avatar/profile art geometry is exact-copy and now reads its
        // semantic Component tokens (drift 10 -> 0): guest + signed-in
        // avatar discs with glyphs, hub tile / icon / chevron, and the
        // top-bar / guest-action / hub-row height floors. Counts pin
        // every call site; the token values below pin the exact dp, so
        // a token swap can never resize the art.
        assertEquals(2, Regex("""RaddTokens\.Component\.ProfileAvatarSize""").findAll(profile).count())
        assertEquals(2, Regex("""RaddTokens\.Component\.ProfileAvatarGlyphSize""").findAll(profile).count())
        assertEquals(1, Regex("""RaddTokens\.Component\.ProfileHubTileSize""").findAll(profile).count())
        assertEquals(1, Regex("""RaddTokens\.Component\.ProfileHubIconSize""").findAll(profile).count())
        assertEquals(1, Regex("""RaddTokens\.Component\.ProfileHubChevronSize""").findAll(profile).count())
        assertEquals(1, Regex("""RaddTokens\.Component\.ProfileTopBarMinHeight""").findAll(profile).count())
        assertEquals(1, Regex("""RaddTokens\.Component\.ProfileGuestActionMinHeight""").findAll(profile).count())
        assertEquals(1, Regex("""RaddTokens\.Component\.ProfileHubRowMinHeight""").findAll(profile).count())
        for (raw in listOf(
            ".size(72.dp)", ".size(36.dp)", ".size(44.dp)",
            ".size(22.dp)", ".size(24.dp)",
            "heightIn(min = 64.dp)", "heightIn(min = 52.dp)",
            "heightIn(min = 56.dp)",
        )) {
            assertFalse("profile raw geometry literal is back: $raw", raw in profile)
        }
        val tokens = uiSource("theme/RaddTokens.kt")
        for (exact in listOf(
            "ProfileAvatarSize: Dp = 48.dp",
            "ProfileAvatarGlyphSize: Dp = 22.dp",
            "ProfileHubTileSize: Dp = 34.dp",
            "ProfileHubIconSize: Dp = 21.dp",
            "ProfileHubChevronSize: Dp = 20.dp",
            "ProfileTopBarMinHeight: Dp = 52.dp",
            "ProfileGuestActionMinHeight: Dp = 44.dp",
            "ProfileHubRowMinHeight: Dp = 52.dp",
        )) {
            assertTrue("component token lost its exact dp: $exact", exact in tokens)
        }
    }

    @Test
    fun helpRowsUseCardAndInputFamiliesWithZeroNumericShapes() {
        val help = uiSource("screens/HelpScreen.kt")
        // Designer Help (23 Dec 2026): the three numeric shapes were the
        // row Surface (16), its ripple clip (16) and the icon tile (12).
        // Exact radii preserved, family owners: Card, Card, Input.
        assertEquals(
            "help numeric RoundedCornerShape literals are back",
            0,
            Regex("""RoundedCornerShape\(\s*[0-9]""").findAll(help).count(),
        )
        assertFalse("help builds its own shape again", "RoundedCornerShape" in help)
        assertEquals(
            "help row + topic tile surface/clip share the Card family",
            4,
            Regex("""RaddTokens\.Shape\.Card""").findAll(help).count(),
        )
        assertEquals(
            "help row + topic tile icons use the Input family",
            2,
            Regex("""RaddTokens\.Shape\.Input""").findAll(help).count(),
        )
    }

    @Test
    fun helpSpacingAndSizesUseTokensWithOnlyDialogTargetLeft() {
        val help = uiSource("screens/HelpScreen.kt")
        // Designer Help drift remainder (23 Dec 2026): the ten exact
        // spacing literals moved onto Space tokens, same values.
        // Sm x1 (About gap), Gutter x1 (page padding), Md x3 (row
        // gap, row vertical padding, label start), Lg x3 (row
        // horizontal padding, divider inset, expanded padding),
        // Step20 x1 (expanded gap), Xxs x1 (section gap).
        val expected = mapOf(
            "Sm" to 5,
            "Gutter" to 1,
            "Md" to 4,
            "Lg" to 2,
            "Step20" to 1,
            "Xxs" to 1,
        )
        for ((token, count) in expected) {
            assertEquals(
                "help Space.$token count drifted",
                count,
                Regex("""RaddTokens\.Space\.$token\b""").findAll(help).count(),
            )
        }
        // Designer Help size pass (23 Dec 2026): row min height,
        // icon tile and icon moved onto true Size tokens, exact
        // 56/40/24dp — not borrowed spacing steps.
        // Family row 52 / tile 34 / icon 21 via ProfileHub tokens:
        // row once, tile+icon twice (FAQ row + topic tile).
        for ((token, count) in mapOf(
            "ProfileHubRowMinHeight" to 1,
            "ProfileHubTileSize" to 2,
            "ProfileHubIconSize" to 2,
        )) {
            assertEquals(
                "help Component.$token count drifted",
                count,
                Regex("""RaddTokens\.Component\.$token\b""").findAll(help).count(),
            )
        }
        // Only raw literal left: the sanctioned 48dp About-dialog
        // Close touch target (TokenDrift exempts 48.dp by value).
        // Any spacing/size literal coming back breaks this list.
        assertEquals(
            "help raw .dp literals are not only the dialog target",
            listOf("48.dp", "88.dp"), // dialog target + topic tile min
            Regex("""[0-9]+(?:\.[0-9]+)?\.dp""").findAll(help).map { it.value }.toList(),
        )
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
        // Channel art geometry preserved: exact 82x52 home-rail card
        // (Home v4 mockup) and the shiny compact 64dp logo plate.
        assertTrue("liveTv home-rail exact 82x52 card kept", "size(width = 82.dp, height = 52.dp)" in liveTv)
        assertTrue(
            "LiveLogoPlateHeight keeps the Home v4 mockup 52dp plate height",
            "val LiveLogoPlateHeight: Dp = 52.dp" in uiSource("theme/RaddTokens.kt"),
        )
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "aspectRatio(CardGeometry.LIVE_WIDE_ASPECT)" in liveTv,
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
        // Top/bottom stay Space tokens; start/end keep the shipped
        // Space.Md (12) phone margin as a floor and widen only via
        // the shared ResponsiveLayout gutter on foldable/tablet.
        assertTrue(
            "liveTv grid insets read Space tokens",
            "top = RaddTokens.Space.Sm" in liveTv &&
                "bottom = RaddTokens.Space.Xl" in liveTv &&
                Regex(
                    Regex.escape("maxOf(") + "\\s*RaddTokens\\.Space\\.Md,\\s*" +
                        "ResponsiveLayout\\.gutterDp",
                ).findAll(liveTv).count() == 2,
        )
        assertTrue(
            "liveTv grid row gap reads Space.Sm",
            "verticalArrangement = Arrangement.spacedBy(RaddTokens.Space.Sm)" in liveTv, // wide-card grid
        )
        // Channel art geometry preserved, same as the shapes guard:
        // exact 82x52 home-rail card, shiny compact 64dp plate.
        assertTrue("liveTv home-rail exact 82x52 card kept", "size(width = 82.dp, height = 52.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "aspectRatio(CardGeometry.LIVE_WIDE_ASPECT)" in liveTv,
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
            4,
            Regex(
                Regex.escape(
                    "padding(horizontal = RaddTokens.Space.Lg, vertical = RaddTokens.Space.Xs)",
                ),
            ).findAll(liveTv).count(),
        )
        // Channel art geometry preserved, same as the shapes guard:
        // exact 82x52 home-rail card, shiny compact 64dp plate.
        assertTrue("liveTv home-rail exact 82x52 card kept", "size(width = 82.dp, height = 52.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "aspectRatio(CardGeometry.LIVE_WIDE_ASPECT)" in liveTv,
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
        // exact 82x52 home-rail card, shiny compact 64dp plate.
        assertTrue("liveTv home-rail exact 82x52 card kept", "size(width = 82.dp, height = 52.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "aspectRatio(CardGeometry.LIVE_WIDE_ASPECT)" in liveTv,
        )
    }

    @Test
    fun liveTvSmPairReadsSpaceTokenAndKeepsChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        // Cached-notice gap was a raw 8dp literal (Space.Sm exact).
        // Channel-card name sits inside the exact 82x52 plate
        // (mockup flow) — no padded name row below the plate.
        assertFalse(
            "liveTv cached-notice raw 8dp gap is back",
            "spacedBy(8.dp)" in liveTv,
        )
        assertFalse(
            "liveTv channel-card meta raw top padding is back",
            "padding(top = 8.dp)" in liveTv || "padding(top = 4.dp)" in liveTv,
        )
        // Shiny/inline pass added two true Space.Sm gaps: title row
        // and inline-player meta row, beside cached-notice + grid
        // vertical/horizontal. All five read the token, none raw.
        assertEquals(
            "liveTv title, cached-notice, grid and inline-meta gaps read Space.Sm",
            5,
            Regex(
                Regex.escape("spacedBy(RaddTokens.Space.Sm)"),
            ).findAll(liveTv).count(),
        )
        // Mockup flow (557a73a8): name centred inside the exact
        // 82x52 plate, no name row below it — the old Space.Xs
        // top-padding row is gone, not re-tokenised.
        // Pin the real code tag, not the comment: uiSource strips
        // comments, so a comment-only pin can never pass.
        assertTrue(
            "liveTv channel-card name inside 82x52 plate, no row below",
            "liveChannelNameInsidePlate" in liveTv,
        )
        assertFalse(
            "liveTv channel-card name row below plate is back",
            "padding(top = RaddTokens.Space.Xs)" in liveTv,
        )
        // Channel art geometry preserved, same as the shapes guard:
        // exact 82x52 home-rail card, shiny compact 64dp plate.
        assertTrue("liveTv home-rail exact 82x52 card kept", "size(width = 82.dp, height = 52.dp)" in liveTv)
        assertTrue(
            "liveTv compact logo plate geometry kept",
            "aspectRatio(CardGeometry.LIVE_WIDE_ASPECT)" in liveTv,
        )
    }

    @Test
    fun liveTv16PairReadsTrueOwnersAndKeepsChannelArtGeometry() {
        val liveTv = uiSource("screens/LiveTvScreen.kt")
        // The two raw 16dp literals had different owners. Back-to-top
        // inset is spacing: Space.Lg holds the exact shipped 16.
        // Query-pill close glyph is icon geometry, not spacing, so it
        // reads main Icon.Sm (exact 16, token-union remap of the
        // branch Icon.Xs) instead of borrowing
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
            "liveTv back-to-top FAB seat reads Space.Lg end inset once",
            1,
            Regex(Regex.escape("padding(end = RaddTokens.Space.Lg, bottom = 24.dp)"))
                .findAll(liveTv).count(),
        )
        assertEquals(
            // 25 Dec: the redundant LIVE pills were removed, taking
            // one Icon.Sm glyph with them (4 -> 3).
            "liveTv query-pill + star glyphs read Icon.Sm",
            3,
            Regex(Regex.escape("size(RaddTokens.Icon.Sm)"))
                .findAll(liveTv).count(),
        )
        assertTrue(
            "Icon.Sm keeps the exact shipped 16dp glyph size",
            "val Sm: Dp = 16.dp" in uiSource("theme/RaddTokens.kt"),
        )
        // Channel art geometry preserved and counted, same as the
        // shapes guard: one exact 82x52 home-rail card, one shiny
        // compact 64dp plate. Jade/poster surfaces untouched by this pair.
        assertEquals(
            "liveTv home-rail exact 82x52 card kept once",
            1,
            Regex(Regex.escape("size(width = 82.dp, height = 52.dp)")).findAll(liveTv).count(),
        )
        assertEquals(
            "liveTv compact logo plate geometry kept once",
            2,
            Regex(Regex.escape("aspectRatio(CardGeometry.LIVE_WIDE_ASPECT)"))
                .findAll(liveTv).count(),
        )
    }
}
