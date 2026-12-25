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
    const val LIVE_WIDE_ASPECT: Float = 16f / 9f
    const val LIVE_WIDE_CARD_WIDTH_DP: Int = 220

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
    const val RAIL_CARD_WIDTH_DP: Int = 94

    /**
     * Cast tile width (owner, 23 Dec 2026): compact 64dp. The face is
     * the identity; the name is only a tiny hint under it and the full
     * name/bio live on the person page a tap opens. 64dp still keeps a
     * comfortable tap target and shows about five people on a phone.
     */
    const val CAST_CARD_WIDTH_DP: Int = 72

    /**
     * Cast face diameter: 56dp inside the 64dp tile — photo-first, so
     * the face fills the tile instead of floating in dead margin.
     * Photo and initials circle read this one number, never two copies.
     */
    const val CAST_PHOTO_DIAMETER_DP: Int = 64

    /** Lead cast face bonus: first face 60dp, still inside 64dp tile. */
    const val CAST_LEAD_BONUS_DP: Int = 4

    /** More-details Starring grid person photo: 3:4 portrait (MovieBox 24 Dec). */
    const val PERSON_PHOTO_ASPECT: Float = 3f / 4f

    /** Detail cast-tap sheet photo: exact mockup 75dp-wide 0.79 portrait. */
    const val CAST_SHEET_PHOTO_ASPECT: Float = 0.79f

    /** Actor page hero: full-bleed portrait, ~62% frame height (MovieBox 24 Dec). */
    const val ACTOR_HERO_HEIGHT_DP: Int = 460

    /**
     * Home rail card width by window width (mockup 16 Dec 2026).
     * Home is the shop window: 104dp on a 360dp phone (MovieBox frame
     * audit 24 Dec: ~100dp rail card, 3 full + peek), 100dp narrower,
     * 124dp medium, 140dp tablet. Grids and non-home rails keep
     * [RAIL_CARD_WIDTH_DP]; only Home asks this.
     */
    fun homeRailCardWidthDp(screenWidthDp: Int): Int = when {
        // 104dp phone = 3 full + peek at 360; narrower step down, tablets up.
        screenWidthDp >= 840 -> 140
        screenWidthDp >= 600 -> 124
        screenWidthDp >= 360 -> 104
        else -> 100
    }

    /** Home rail side margin: 12dp (MovieBox frame audit 24 Dec measured 12dp). */
    const val HOME_RAIL_MARGIN_DP: Int = 12 // MovieBox benchmark 24 Dec: poster rail breathes at the screen edge

    /** Home rail gap between the big posters. */
    const val HOME_RAIL_GAP_DP: Int = 8

    /** Continue Watching rows: the poster's width in the full-width row (mockup,
     * 2026-11-15). At [POSTER_ASPECT] the thumb is 144 dp tall, so the row is
     * the poster's height plus its padding — the title, remaining label and
     * progress bar sit beside it, vertically centred.
     */
    const val CONTINUE_WATCHING_ROW_THUMB_WIDTH_DP: Int = 72 // 3745 compact Continue

    // Search results + instant answers: 2 big posters per row via
    // searchPosterCardWidthDp — no small row thumb geometry remains.

    /**
     * Downloads row thumb (MovieBox audit, 24 Dec 2026): 64dp wide
     * (96dp tall) — poster first, then a one-line title and the
     * percent · speed · time-left row fit beside it without the
     * row reading as a poster with numbers stuck to it.
     */
    const val DOWNLOADS_ROW_THUMB_WIDTH_DP: Int = 52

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
    const val POST_PLAY_PREVIEW_MAX_WIDTH_DP: Int = 104

    /** The detail header's poster column: the same ratio, a fixed column instead of a rail cell. */
    const val DETAIL_POSTER_WIDTH_DP: Int = 100

    /** The wide art band above a season's episode list: the work's art cropped wide. */
    const val SEASON_ART_ASPECT: Float = 3.2f

    /** Episode stills and backdrops — the 16:9 class, including the hero. */
    const val WIDE_ART_ASPECT: Float = 16f / 9f

    /** Detail player: 16:9 height +10% (Rehan). */
    const val DETAIL_PLAYER_ASPECT: Float = 16f / 9.9f

    /**
     * Season tiles: plain numbered squares — one number per tile, no
     * artwork. A square reads as a number, not a poster, and six of
     * them fit a 360 dp phone at 48 dp each.
     */
    const val SEASON_TILE_ASPECT: Float = 1f
}
