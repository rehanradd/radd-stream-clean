package com.raddstream.app.ui.layout

/**
 * The one place catalog geometry is decided.
 *
 * A row scans cleanly only when every tile in it — and the placeholder that stood there a
 * second earlier — is the same shape. Before this object existed the poster ratio was written
 * out three times (a card, a detail header, a skeleton), the rail tile width twice, and
 * the design spec asked for `2f/3f` while the code drew `0.68f`. Nothing reported the drift,
 * because each copy was individually correct-looking.
 *
 * [CardGeometryTest] keeps it that way: it walks the UI sources and refuses an `aspectRatio`
 * literal that is not one of the values defined here.
 *
 * Shapes are named by ARTWORK CLASS, not by screen: a poster, a season art band and an episode
 * still are three different crops of three different assets, and forcing them to share one
 * ratio would crop faces out of episode thumbs. The rule this file enforces is that each class
 * has exactly one ratio for every screen that draws it.
 */
object CardGeometry {

    /**
     * Poster tiles: home rails, the browse and my-list grids, search results, the detail
     * header and every skeleton that stands in for one.
     *
     * The design spec (`design/DESIGN_SYSTEM.md` §8) asks for 2:3 (0.667), and
     * Batch B adopts it: 0.68f cropped a sliver off the top and bottom of
     * every 2:3 source poster (the round-2 "cropped/poorly framed" complaint).
     * The value is still one line here — the answer to the old owner question
     * is the spec, and a future change is a one-line edit, not three.
     */
    const val POSTER_ASPECT: Float = 2f / 3f

    /**
     * Home Recently posters: 136dp wide, settled poster aspect 2:3.
     * Same ratio as [POSTER_ASPECT] so 2:3 source posters show uncropped
     * on Home too; the old 0.68f cropped a sliver off top and bottom.
     */
    const val HOME_POSTER_ASPECT: Float = 2f / 3f

    /**
     * Rail tile width. A rail cell and its placeholder both draw from this one number.
     * Density (video audit, Nov 2026): ONE fixed poster-card size in every
     * row and screen — no card bigger or smaller. The 100 dp baseline shows
     * ~3 tiles per row on a 360 dp phone (Netflix/Prime run ~105–120 dp) and
     * matches the 3-up grids' ~101 dp cells, so rails and grids finally
     * agree; the old 120 dp rail and the 150 dp spotlight tier are both
     * gone. Smaller text (12sp titles, see [PosterCard]) rides the same
     * change, so more content fits per screen. Continue Watching stays its
     * own width — it is full-width rows now, not rail tiles.
     */
    const val RAIL_CARD_WIDTH_DP: Int = 100

    /** Cast tile width: names clipped at rail width on Limrun 20 Dec. */
    const val CAST_CARD_WIDTH_DP: Int = 112

    /**
     * Cast face diameter (Lane9 artist, 23 Dec 2026): 88dp inside the
     * 112dp tile leaves a 12dp margin each side. The old 72dp face left
     * 20dp of dead tile each side and faces read as small coins.
     * Photo and initials circle read this one number, never two copies.
     */
    const val CAST_PHOTO_DIAMETER_DP: Int = 88

    /** Lead cast face bonus (R0130): first face 98dp, still inside 112dp tile. */
    const val CAST_LEAD_BONUS_DP: Int = 10

    /**
     * Home rail card width by window width (mockup 16 Dec 2026).
     * Home is the shop window: 148dp on a 360dp phone (two full cards
     * plus a clear peek of the third), 132dp on narrower phones, 160dp
     * medium, 176dp tablet. Grids and non-home rails keep
     * [RAIL_CARD_WIDTH_DP]; only Home asks this.
     */
    fun homeRailCardWidthDp(screenWidthDp: Int): Int = when {
        // Mockup 16 Dec: bigger Recently posters — 136dp phone (2 full
        // + peek at 360), narrower phones step down, tablets step up.
        screenWidthDp >= 840 -> 176
        screenWidthDp >= 600 -> 160
        screenWidthDp >= 360 -> 148
        else -> 132
    }

    /** Home rail side margin: unified 16dp grid (Gemini Home review 13 Dec 2026). */
    const val HOME_RAIL_MARGIN_DP: Int = 10 // b3753 exact-copy margin

    /** Home rail gap between the big posters. */
    const val HOME_RAIL_GAP_DP: Int = 12

    /** Continue Watching rows: the poster's width in the full-width row (mockup,
     * 2026-11-15). At [POSTER_ASPECT] the thumb is 144 dp tall, so the row is
     * the poster's height plus its padding — the title, remaining label and
     * progress bar sit beside it, vertically centred.
     */
    const val CONTINUE_WATCHING_ROW_THUMB_WIDTH_DP: Int = 72 // 3745 compact Continue

    /**
     * Search result rows (poster-first, 23 Dec 2026): the rich row's thumb
     * width — the poster IS the row, one small title beside it. At
     * [POSTER_ASPECT] the thumb is 204dp tall, so the row is the poster's
     * height plus its padding.
     */
    const val SEARCH_RESULT_ROW_THUMB_WIDTH_DP: Int = 136

    /**
     * Search instant rows (Lane9, 23 Dec 2026): 48dp wide (72dp tall).
     * The old 44dp thumb in a 64dp-min row with no vertical padding
     * stacked posters edge-to-edge, 0dp apart.
     */
    const val SEARCH_INSTANT_THUMB_WIDTH_DP: Int = 48

    /**
     * Downloads row thumb (Lane9, 23 Dec 2026): 64dp wide (96dp tall).
     * The old 48x72dp thumb was the smallest poster in the app on the
     * screen whose whole job is recognising your own files.
     */
    const val DOWNLOADS_ROW_THUMB_WIDTH_DP: Int = 64

    /**
     * Player up-next poster (Lane9, 23 Dec 2026): the asset is the
     * work's 2:3 poster, so the slot is a whole 44x66dp poster. The old
     * 56x32dp wide slot centre-cropped it to a ~38% middle slice.
     */
    const val PLAYER_UP_NEXT_POSTER_WIDTH_DP: Int = 44

    /** Player queue now-playing poster: same whole-poster rule, 36x54dp. */
    const val PLAYER_QUEUE_POSTER_WIDTH_DP: Int = 36

    /**
     * Episode still width (Lane9): 80dp. 96dp was measured and rejected:
     * at 360dp it leaves ~66dp for "Episode 92" beside the quality chip
     * and download button, and the episode number itself ellipsises.
     */
    const val EPISODE_STILL_WIDTH_DP: Int = 80

    /** Post-play "More to watch" preview cap: weight(1f) uncapped grew
     *  huge posters in landscape; 120dp is the rail-card family size. */
    const val POST_PLAY_PREVIEW_MAX_WIDTH_DP: Int = 120

    /** The detail header's poster column: the same ratio, a fixed column instead of a rail cell. */
    const val DETAIL_POSTER_WIDTH_DP: Int = 140

    /** The wide art band above a season's episode list: the work's art cropped wide. */
    const val SEASON_ART_ASPECT: Float = 3.2f

    /** Episode stills and backdrops — the 16:9 class, including the hero. */
    const val WIDE_ART_ASPECT: Float = 16f / 9f

    /**
     * Season tiles: plain numbered squares — one number per tile, no
     * artwork. A square reads as a number, not a poster, and six of
     * them fit a 360 dp phone at 48 dp each.
     */
    const val SEASON_TILE_ASPECT: Float = 1f
}
