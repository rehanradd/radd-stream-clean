package com.raddstream.app.ui.layout

/**
 * Responsive breakpoints for phone landscape / foldable / tablet.
 *
 * Phone portrait is the approved mockup and must not move: every
 * helper below returns the shipped phone value below [MEDIUM_DP]
 * (gutter 12, 3 poster columns, 2 live columns, CW card scaled
 * from 166dp at 360dp). Above it, screens gain columns and side
 * air instead of stretching phone cards across a tablet:
 *
 *  - poster grids/rails step 3 -> 5 -> 6 -> 7 -> 8 columns, so a
 *    poster stays roughly 100-140dp wide at any window width;
 *  - readable list screens (Downloads/Profile/Settings, Detail
 *    body) cap their column and centre it with side padding, so
 *    rows/cards/buttons never stretch edge to edge on a tablet;
 *  - grid screens (Search/Live TV) keep full width with a wider
 *    gutter, because their columns already absorb the width.
 *
 * Pure Int math, pinned by ResponsiveLayoutTest without a
 * composition. Window width is the caller's
 * `LocalConfiguration.current.screenWidthDp`, which already
 * follows foldable posture / split-screen / rotation.
 */
object ResponsiveLayout {

    /** Material medium window: foldable open, small tablet portrait. */
    const val MEDIUM_DP: Int = 600

    /** Material expanded window: tablet landscape, large foldable. */
    const val EXPANDED_DP: Int = 840

    /**
     * Cap for wide-window rows that centre instead of stretching:
     * bottom-nav tab row and the hero title block. Phone widths are
     * below it, so phone portrait is unchanged.
     */
    const val WIDE_ROW_MAX_WIDTH_DP: Int = 640

    /** Page gutter for full-width grid screens. Phone: shipped 12. */
    fun gutterDp(screenWidthDp: Int): Int = when {
        screenWidthDp >= EXPANDED_DP -> 32
        screenWidthDp >= MEDIUM_DP -> 24
        else -> 12
    }

    /**
     * Readable column cap for list/detail bodies. Phone: the window
     * itself (no cap). Medium/expanded centre a 680/760dp column —
     * wide enough for two-column-feeling cards, narrow enough that
     * a settings row's label and value stay in one glance.
     */
    fun readableContentMaxWidthDp(screenWidthDp: Int): Int = when {
        screenWidthDp >= EXPANDED_DP -> 760
        screenWidthDp >= MEDIUM_DP -> 680
        else -> screenWidthDp.coerceAtLeast(0)
    }

    /**
     * Side padding that centres [readableContentMaxWidthDp] with at
     * least the phone gutter. Phone: exactly 12, the shipped gutter.
     */
    fun readableSidePaddingDp(screenWidthDp: Int): Int {
        val centred = (screenWidthDp - readableContentMaxWidthDp(screenWidthDp)) / 2
        return maxOf(12, centred)
    }

    /**
     * [readableSidePaddingDp] for a screen whose shipped phone
     * padding is wider than the 12dp gutter (Setup 28, Maintenance /
     * DeadLink 32, their buttons 16): phone keeps its exact padding,
     * a foldable/tablet window centres the same readable column
     * instead of stretching the form/button edge to edge.
     */
    fun readableSidePaddingDp(screenWidthDp: Int, phonePaddingDp: Int): Int =
        maxOf(phonePaddingDp, readableSidePaddingDp(screenWidthDp))

    /** Width left for content inside [readableSidePaddingDp]. */
    fun readableContentWidthDp(screenWidthDp: Int): Int =
        (screenWidthDp - 2 * readableSidePaddingDp(screenWidthDp)).coerceAtLeast(0)

    /**
     * Poster columns at a window/content width. Phone: shipped 3.
     * Each step keeps the cell near the phone's ~106dp instead of
     * letting a 6-up rule paint 200dp posters on a 1280dp tablet.
     */
    fun posterColumns(widthDp: Int): Int = when {
        widthDp >= 1200 -> 8
        widthDp >= 1024 -> 7
        widthDp >= 768 -> 6
        widthDp >= MEDIUM_DP -> 5
        else -> 3
    }

    /**
     * Live TV wide-card columns. Mirrors the adaptive grid rule in
     * CommonUi (140dp minimum cell, 8dp gap, gutter each side):
     * phone keeps the shipped 2 per row, wider windows add columns
     * instead of painting 600dp-wide channel cards.
     */
    fun liveColumns(screenWidthDp: Int): Int {
        val available = screenWidthDp - 2 * gutterDp(screenWidthDp)
        return ((available + 8) / (140 + 8)).coerceAtLeast(1)
    }

    /**
     * Actor filmography posters per row, inside the readable cap.
     * Phone: shipped 3. Wider windows add columns so a poster stays
     * near phone size instead of ~410dp on a 1280dp tablet (the cap
     * alone would still paint ~240dp posters three-across).
     */
    fun actorPosterColumns(screenWidthDp: Int): Int = when {
        screenWidthDp >= EXPANDED_DP -> 6
        screenWidthDp >= MEDIUM_DP -> 5
        else -> 3
    }

    /**
     * Season episode-number tiles per row, inside the readable cap.
     * Phone: shipped 6. Wider windows add columns so a number tile
     * stays a tile (~65-80dp) instead of a ~120dp slab in the cap.
     */
    fun seasonTileColumns(screenWidthDp: Int): Int = when {
        screenWidthDp >= EXPANDED_DP -> 10
        screenWidthDp >= MEDIUM_DP -> 8
        else -> 6
    }

    /** Detail "Starring" people per row. Phone: shipped 3. */
    fun peopleColumns(widthDp: Int): Int = when {
        widthDp >= 768 -> 6
        widthDp >= MEDIUM_DP -> 4
        else -> 3
    }

    /**
     * Home Continue Watching card width: shipped scale (166dp at
     * 360dp) on phones, capped so a tablet card is a card, not a
     * banner (uncapped it reached ~590dp at 1280dp wide).
     */
    fun continueWatchingCardWidthDp(screenWidthDp: Int): Int =
        (screenWidthDp * 166 / 360).coerceIn(140, 220)

    /**
     * Home hero info-card width: shipped 65% of the hero on phones
     * (next card peeks), capped on tablets where 65% is a slab and
     * the peek card lands off-screen.
     */
    fun heroInfoCardMaxWidthDp(): Int = 420

    /**
     * Home rail card limit: the panel's [panelLimit] (a phone-sized
     * count, e.g. 6) is the floor, never the ceiling on a wide
     * window. A 1280dp tablet landscape fits ~9 rail posters, so a
     * 6-card cap painted 6 posters then ~40% empty rail (Limrun
     * tablet, 31 Dec 2026). The limit rises to fill the window plus
     * one peek card so the rail still reads as scrollable; items
     * already fetched are reused, no extra request. Phone widths
     * keep the panel limit exactly (fill count stays below it).
     * Rail geometry: 12dp margin each side, 8dp gap
     * (CardGeometry.HOME_RAIL_MARGIN_DP / HOME_RAIL_GAP_DP).
     */
    fun homeRailLimit(panelLimit: Int, screenWidthDp: Int, cardWidthDp: Int): Int {
        val cell = (cardWidthDp + 8).coerceAtLeast(1)
        val available = (screenWidthDp - 24 + 8).coerceAtLeast(0)
        val fillPlusPeek = (available + cell - 1) / cell + 1
        return maxOf(panelLimit, fillPlusPeek).coerceIn(3, 50)
    }
}
