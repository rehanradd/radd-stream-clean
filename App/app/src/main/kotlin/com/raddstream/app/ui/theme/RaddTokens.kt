package com.raddstream.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * RaddTokens — the one token file is the law (design benchmark §14/§15, rule 1).
 *
 * Colour, type, spacing, radius, shadow, motion — every named value a screen
 * needs lives here, and screens read tokens, never literals. What already had
 * a home stays there and is aliased, not duplicated: [RaddSpacing] owns the
 * 4dp grid, [RaddMotion] owns the shipped durations and easings, [RaddShapes]
 * owns the river-stone radii, [RaddTypography] owns the type scale, and
 * Color.kt owns every paint. This file is the single entry point that gathers
 * them into the benchmark's spec, and the place the two gaps in those systems
 * are filled: the 20dp and 48dp steps the grid was missing, and the benchmark
 * durations (200/320ms) beside the shipped ones (250/600ms).
 *
 * Nothing here invents a paint or a size: every colour is a named Color.kt
 * value, every duration is the benchmark §14 number, every radius is the
 * §14 spec. A new screen that needs a value not listed here adds the token
 * here first — a literal in a screen is a token this file forgot.
 */
object RaddTokens {

    /**
     * Spacing — the 8pt grid (benchmark §14: 4, 8, 12, 16, 20, 24, 32, 48)
     * plus its shipped half-steps (2, 6, 10, 14, 28).
     *
     * Artist spacing lane (23 Dec 2026, stacked on alpha other-6
     * 0ea6c32): audit of spacing/padding literals only — `.padding`,
     * `PaddingValues`, `Arrangement.spacedBy` and `Spacer` size, 0.dp
     * exempt — found 899 in main sources. SearchScreen was the largest
     * coherent non-player screen at 116 (Detail 105, PlayerSheets 98
     * mockup-locked, CommonUi 69); all 116 moved onto this scale at the
     * same pixels, no snap, scale names only so no job token (Gutter,
     * RailGap, SectionGap) is borrowed for a different job. The three
     * values the scale lacked — 10, 14, 28 — are named [Step10],
     * [Step14], [Step28] after the [Step20]/[Step48] precedent.
     * Remainder 783 stays ceiling-pinned in SpacingPaddingRatchetTest.
     *
     * Detail spacing lane (23 Dec 2026, stacked on Search 6707ac4):
     * all 105 DetailScreen spacing/padding literals moved onto this
     * scale at the same pixels, no snap, scale names only. The two
     * values the scale lacked — 56 and 64, both Detail top clearances
     * below the floating top bar — are named [Step56] and [Step64].
     * Remainder 678 stays ceiling-pinned in SpacingPaddingRatchetTest;
     * player chrome (242) stays mockup-locked and untouched.
     *
     * CommonUi spacing lane (23 Dec 2026, stacked on Detail
     * a7607bd): all 69 CommonUi literals moved onto this scale at
     * the same pixels; the scale already held every value.
     * Remainder 609 stays ceiling-pinned in
     * SpacingPaddingRatchetTest.
     *
     * VipUpgrade spacing lane (23 Dec 2026, stacked on CommonUi
     * d85cc85): all 43 VipUpgradeScreen literals moved onto this
     * scale at the same pixels, no snap, scale names only. The
     * two values the scale lacked — 3 (plan badge vertical
     * padding) and 18 (rewarded-pass card padding) — are named
     * [Step3] and [Step18]. Remainder 566 stays ceiling-pinned
     * in SpacingPaddingRatchetTest; player chrome (242) stays
     * mockup-locked and untouched. Designer VIP shapes
     * (c014054) are a separate lane for the integrator merge.
     *
     * Season spacing lane (23 Dec 2026, stacked on VipUpgrade
     * 3853e0d): all 34 SeasonScreen literals moved onto this
     * scale at the same pixels, no snap, scale names only; the
     * scale already held every value, so no Step token was
     * added. Remainder 532 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242) stays
     * mockup-locked and untouched. Designer Season shapes
     * are a separate lane for the integrator merge.
     *
     * Profile spacing lane (23 Dec 2026, stacked on Season
     * 26178ec): all 23 ProfileScreen literals moved onto this
     * scale at the same pixels, no snap, scale names only; the
     * scale already held every value, so no Step token was
     * added. Remainder 509 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242) stays
     * mockup-locked and untouched.
     *
     * Settings spacing lane (23 Dec 2026, stacked on Profile
     * f0c28b0): all 23 SettingsScreen literals moved onto this
     * scale at the same pixels, no snap, scale names only. The
     * one value the scale lacked — 52, the grouped-row divider
     * indent — is named [Step52]. Remainder 486 stays
     * ceiling-pinned in SpacingPaddingRatchetTest; player
     * chrome (242) stays mockup-locked and untouched.
     *
     * LiveTv spacing lane (23 Dec 2026, stacked on Settings
     * 9d53238): all 20 LiveTvScreen literals moved onto this
     * scale at the same pixels, no snap, scale names only; the
     * scale already held every value, so no Step token was
     * added. Remainder 466 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242) stays
     * mockup-locked and untouched.
     *
     * Help spacing lane (23 Dec 2026, stacked on LiveTv
     * 389217d): all 9 HelpScreen literals moved onto this
     * scale at the same pixels, no snap, scale names only; the
     * scale already held every value, so no Step token was
     * added. Remainder 457 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242) stays
     * mockup-locked and untouched.
     *
     * DeadLink spacing lane (23 Dec 2026, stacked on Help
     * 9fa35d9): all 5 DeadLinkScreen literals moved onto
     * this scale at the same pixels, no snap, scale names
     * only; the scale already held every value, so no Step
     * token was added. Remainder 452 stays ceiling-pinned
     * in SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched.
     *
     * Maintenance spacing lane (23 Dec 2026, stacked on
     * DeadLink 76a76ec): all 6 MaintenanceScreen literals
     * moved onto this scale at the same pixels, no snap,
     * scale names only; the scale already held every
     * value, so no Step token was added. Remainder 446
     * stays ceiling-pinned in SpacingPaddingRatchetTest;
     * player chrome (242) stays mockup-locked and
     * untouched.
     *
     * WatchHistory spacing lane (23 Dec 2026, stacked on
     * Maintenance e82a2ed): all 6 WatchHistoryScreen
     * literals moved onto this scale at the same pixels,
     * no snap, scale names only; the scale already held
     * every value, so no Step token was added. Remainder
     * 440 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched.
     *
     * Languages spacing lane (23 Dec 2026, stacked on
     * WatchHistory 1ab9968): all 8 LanguagesScreen
     * literals moved onto this scale at the same pixels,
     * no snap, scale names only; the scale already held
     * every value, so no Step token was added. Remainder
     * 432 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched.
     *
     * Downloads spacing lane (23 Dec 2026, stacked on
     * Languages 62e27ac): all 6 DownloadsScreen literals
     * moved onto this scale at the same pixels, no snap,
     * scale names only. The one value the scale lacked
     * -- 44, the pill-row top clearance below the corner
     * close band -- is named [Step44]. Poster geometry
     * and the 8dp download percent bar are untouched.
     * Remainder 426 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched.
     *
     * Dashboard spacing lane (23 Dec 2026, stacked on
     * Downloads 436e281): all 8 DashboardScreen literals
     * moved onto this scale at the same pixels, no snap,
     * scale names only; the scale already held every
     * value, so no Step token was added. Remainder 418
     * stays ceiling-pinned in SpacingPaddingRatchetTest;
     * player chrome (242) stays mockup-locked and
     * untouched.
     *
     * SearchResultRow spacing lane (23 Dec 2026, stacked
     * on Dashboard 2ce3921): all 4 SearchResultRow
     * literals moved onto this scale at the same pixels,
     * no snap, scale names only; the scale already held
     * every value, so no Step token was added. Remainder
     * 414 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched.
     *
     * Actor spacing lane (23 Dec 2026, stacked on
     * SearchResultRow 66d8696): all 9 ActorScreen
     * literals moved onto this scale at the same pixels,
     * no snap, scale names only; the scale already held
     * every value, so no Step token was added. Remainder
     * 405 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched.
     *
     * EmbedWebView spacing lane (23 Dec 2026, stacked on
     * Actor 2224f32): all 9 EmbedWebViewScreen literals
     * moved onto this scale at the same pixels, no snap,
     * scale names only; the scale already held every
     * value, so no Step token was added. Remainder 396
     * stays ceiling-pinned in SpacingPaddingRatchetTest;
     * player chrome (242) stays mockup-locked and
     * untouched, and WebView security settings are
     * untouched.
     *
     * Disclaimer spacing lane (23 Dec 2026, stacked on
     * EmbedWebView a560274): all 11 DisclaimerDialog
     * literals moved onto this scale at the same pixels,
     * no snap, scale names only; the scale already held
     * every value, so no Step token was added. Remainder
     * 385 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and dialog
     * text, buttons and jade are untouched.
     *
     * Region spacing lane (23 Dec 2026, stacked on
     * Disclaimer ea1f621): all 12 RegionSelectionScreen
     * literals moved onto this scale at the same pixels,
     * no snap, scale names only; the scale already held
     * every value, so no Step token was added. Remainder
     * 373 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and region
     * logic, text and jade are untouched.
     *
     * Browse spacing lane (23 Dec 2026, stacked on
     * Region bf7489e): all 13 BrowseScreen literals
     * moved onto this scale at the same pixels, no
     * snap, scale names only; the scale already held
     * every value, so no Step token was added. Remainder
     * 360 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and browse
     * logic, poster-first grid, text and jade are
     * untouched.
     *
     * Setup spacing lane (23 Dec 2026, stacked on
     * Browse 4502972): all 13 SetupScreen literals
     * moved onto this scale at the same pixels, no
     * snap, scale names only. The one value the scale
     * lacked -- 7, the welcome-chip vertical padding
     * -- is named [Step7]. Remainder 347 stays
     * ceiling-pinned in SpacingPaddingRatchetTest;
     * player chrome (242) stays mockup-locked and
     * untouched, and setup logic, text and jade are
     * untouched.
     *
     * LocalFiles spacing lane (23 Dec 2026, stacked on
     * Setup 7cf2ca4): all 15 LocalFilesScreen literals
     * moved onto this scale at the same pixels, no
     * snap, scale names only; the scale already held
     * every value, so no Step token was added.
     * Remainder 332 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and local
     * files logic, text, poster tile and jade are
     * untouched.
     *
     * MyList spacing lane (23 Dec 2026, stacked on
     * LocalFiles a16ba94): all 19 MyListScreen literals
     * moved onto this scale at the same pixels, no
     * snap, scale names only; the scale already held
     * every value, so no Step token was added.
     * Remainder 313 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and MyList
     * logic, poster-first grid/rails, text and jade
     * are untouched.
     *
     * MediaBadges spacing lane (23 Dec 2026, stacked
     * on MyList 492e13b): all 9 MediaBadges literals
     * moved onto this scale at the same pixels, no
     * snap, scale names only; the scale already held
     * every value, so no Step token was added.
     * Remainder 304 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and badge
     * logic, text, sizes, shapes, height floors and
     * jade are untouched.
     *
     * QualityRungCard spacing lane (23 Dec 2026, stacked
     * on MediaBadges 64bf573): all 9 QualityRungCard
     * literals moved onto this scale at the same pixels,
     * no snap, scale names only; the scale already held
     * every value, so no Step token was added.
     * Remainder 295 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and rung
     * logic, text, sizes, shapes, floors, poster,
     * Downloads percent and jade are untouched.
     *
     * CastRow spacing lane (23 Dec 2026, stacked on
     * QualityRungCard 3f369e8): all 7 CastRow literals
     * moved onto this scale at the same pixels, no
     * snap, scale names only; the scale already held
     * every value, so no Step token was added.
     * Remainder 288 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and cast
     * logic, text, poster-first row, avatar/card
     * sizes, shapes and jade are untouched.
     *
     * AdCard spacing lane (23 Dec 2026, stacked on
     * CastRow 781ec6f): all 6 AdCard literals moved
     * onto this scale at the same pixels, no snap,
     * scale names only; the scale already held
     * every value, so no Step token was added.
     * Remainder 282 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and ad
     * logic, text, card sizes, shapes, jade and
     * ads-off-by-default panel truth are untouched.
     *
     * ContinueWatchingRow spacing lane (23 Dec 2026,
     * stacked on AdCard 181598e): all 6
     * ContinueWatchingRow literals moved onto this
     * scale at the same pixels, no snap, scale names
     * only. The one value the scale lacked -- 5, the
     * Continue card vertical padding -- is named
     * [Step5]. Remainder 276 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and resume/
     * remove logic, poster/thumb sizes, progress bar,
     * title/time text, shapes and jade are untouched.
     *
     * PinPadDialog spacing lane (23 Dec 2026, stacked
     * on ContinueWatchingRow 2590577): all 5
     * PinPadDialog literals moved onto this scale at
     * the same pixels, no snap, scale names only; the
     * scale already held every value (Step5 included),
     * so no Step token was added. Remainder 271 stays
     * ceiling-pinned in SpacingPaddingRatchetTest;
     * player chrome (242) stays mockup-locked and
     * untouched, and PIN dots, keypad targets, dialog
     * shape, text, logic and jade are untouched.
     *
     * CatalogImage spacing lane (23 Dec 2026, stacked
     * on PinPadDialog bb14ca5): all 4 CatalogImage
     * literals moved onto this scale at the same
     * pixels, no snap, scale names only; the scale
     * already held every value, so no Step token was
     * added. Remainder 267 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and poster
     * aspect/crop, mark sizes, shimmer/fallback,
     * text and jade are untouched.
     *
     * TrailerHero spacing lane (23 Dec 2026, stacked
     * on CatalogImage 8971cf4): all 4 TrailerHero
     * literals moved onto this scale at the same
     * pixels, no snap, scale names only; the scale
     * already held every value, so no Step token was
     * added. Remainder 263 stays ceiling-pinned in
     * SpacingPaddingRatchetTest; player chrome (242)
     * stays mockup-locked and untouched, and hero
     * poster/trailer, the 64dp play-disc size (a size,
     * not spacing), text and jade are untouched.
     *
     * KidsForgotPinDialog spacing lane (23 Dec 2026,
     * stacked on TrailerHero 30159c6): both
     * KidsForgotPinDialog literals moved onto this
     * scale at the same pixels, no snap, scale names
     * only; the scale already held every value, so no
     * Step token was added. Remainder 261 stays
     * ceiling-pinned in SpacingPaddingRatchetTest;
     * player chrome (242) stays mockup-locked and
     * untouched, and dialog shape, PIN/recovery logic,
     * text, touch targets and jade are untouched.
     */
    object Space {
        val Xs: Dp = RaddSpacing.xs
        /** Half-step 6dp: the hero-stack gaps (D7) — below the 8dp grid step. */
        val Xxs: Dp = 6.dp
        /** Half-step 2dp: hairline gaps and thin dividers. */
        val Micro: Dp = 2.dp
        /** Half-step 3dp: VIP plan badge vertical padding. */
        val Step3: Dp = 3.dp
        /** Half-step 5dp: Continue card vertical padding. */
        val Step5: Dp = 5.dp
        /** Half-step 7dp: Setup welcome-chip vertical padding. */
        val Step7: Dp = 7.dp
        val Sm: Dp = RaddSpacing.sm
        /** Half-step 10dp: compact row vertical padding (Search live row). */
        val Step10: Dp = 10.dp
        val Md: Dp = RaddSpacing.md
        /** Half-step 14dp: pill-button horizontal content padding. */
        val Step14: Dp = 14.dp
        val Lg: Dp = RaddSpacing.lg
        /** Half-step 18dp: VIP rewarded-pass card padding. */
        val Step18: Dp = 18.dp
        val Xl: Dp = RaddSpacing.xl
        /** Half-step 28dp: empty-state top spacer (Search discovery/no-results). */
        val Step28: Dp = 28.dp
        val Xxl: Dp = RaddSpacing.xxl
        /** The 20dp step the grid skipped: card inner padding, rail insets. */
        val Step20: Dp = 20.dp
        /** The 44dp step: Downloads pill-row top clearance below the corner close band. */
        val Step44: Dp = 44.dp
        /** The 48dp step the grid skipped: section breaks, sheet top gaps. */
        val Step48: Dp = 48.dp
        /** The 52dp step: Settings grouped-row divider indent. */
        val Step52: Dp = 52.dp
        /** The 56dp step: Detail trailer-button top clearance. */
        val Step56: Dp = 56.dp
        /** The 64dp step: Detail poster-header top clearance. */
        val Step64: Dp = 64.dp
        /** Standard page gutter. */
        val Gutter: Dp = RaddSpacing.gutter
        /** The 34dp clearance the brief requires above the bottom bar (L5). */
        val BottomClearance: Dp = 34.dp
        /** Between poster cards in a row or grid. */
        val RailGap: Dp = RaddSpacing.railGap
        /** Between home rails. */
        val SectionGap: Dp = RaddSpacing.sectionGap
    }

    /** Radii — one radius language (benchmark §14). */
    object Radius {
        /**
         * Posters: 16 (brief's 16-20dp card radius, round 2 - was 8dp.
         * The 10dp/12dp the plan called unresolved was the token (8dp)
         * against the Material medium shape (12dp); the brief decides
         * it: 16dp, the same radius as [Card].)
         */
        val Poster: Dp = 16.dp
        /** Thumbnails: 6-8. */
        val Thumb: Dp = 8.dp
        /** Chips: 8dp — M3 Expressive's one deliberate small radius
         * (P2-chip2027, Nov 2026: the 999dp pill from P2-2 overshot — the
         * spec puts filter chips at 4–8dp and reserves corner-full for
         * toggle chips, buttons and avatars; the small radius is the
         * contrast that says "filter chip" rather than "pill button").
         * Navigation pills keep [Pill]; a [Shape] built from this token
         * is a filter chip now. */
        val Chip: Dp = 8.dp
        /** Inputs and buttons: 8-12. */
        val Input: Dp = 12.dp
        /** Cards: 12-16. */
        val Card: Dp = 16.dp
        /** Sheet tops: 20 (M3 large increased). */
        val Sheet: Dp = 20.dp
        /** Grouped inset cards (Settings/Profile/Search rows): 24. */
        val Group: Dp = 24.dp
        /** Pills: fully round. */
        val Pill: Dp = 999.dp
    }

    /** Shapes built from the radius tokens, for the call sites that take one. */
    object Shape {
        val Poster: RoundedCornerShape = RoundedCornerShape(Radius.Poster)
        val Thumb: RoundedCornerShape = RoundedCornerShape(Radius.Thumb)
        val Chip: RoundedCornerShape = RoundedCornerShape(Radius.Chip)
        val Input: RoundedCornerShape = RoundedCornerShape(Radius.Input)
        val Card: RoundedCornerShape = RoundedCornerShape(Radius.Card)
        val Sheet: RoundedCornerShape = RoundedCornerShape(Radius.Sheet)
        val Group: RoundedCornerShape = RoundedCornerShape(Radius.Group)
        val Pill: RoundedCornerShape = RoundedCornerShape(Radius.Pill)
    }

    /**
     * Motion — press feedback only (benchmark §14). Session 154 (T-1): the
     * duration/easing/spring duplicates lived here unused and their values
     * did not match the skill — the live system is [RaddMotion] (Theme.kt).
     * Only [PressScale] is used, by [pressScale].
     */
    object Motion {
        /** Press scale: 0.97-0.98, under 100ms, with haptic confirmation. */
        const val PressScale: Float = 0.97f
    }

    /** Touch — 48x48dp minimum target, 8pt minimum gap (benchmark §14/§15). */
    object Touch {
        val MinTarget: Dp = 48.dp
        val MinGap: Dp = 8.dp

        /**
         * Bottom-nav active-indicator pill, 64×32dp (S6/H3, Nov 2026 —
         * the brief's 64×32 spring pill; was 56dp). M3 Expressive's spec
         * pill on a 64dp bar. The pill is VISUAL only: the tab itself is
         * the touch target at 64dp, still above the 48dp floor, so the
         * pill no longer needs to clear the floor on its own. Robo runs
         * 4–6 measured the 32dp pill under the floor, but run 6 proved
         * the measured node is the tab, not the pill — and the pill
         * carries no click action. A Robo re-run on a 3-button-nav device
         * is still the verification owed for this change (see
         * BottomNavTouchTargetTest).
         */
        val NavIndicatorWidth: Dp = 64.dp
        val NavIndicatorHeight: Dp = 32.dp

        /**
         * Bottom-nav tab height, 64dp (density, Nov 2026 — M3 Expressive
         * ContainerHeight; was 80dp). The bar sizes to this content
         * height PLUS the system nav-bars inset — RaddBottomBar applies
         * the inset inside its Row exactly as NavigationBar did — so the
         * tabs keep their full 64dp even on a 3-button-nav device (Robo
         * run 6 lesson: never force the bar to an exact total height).
         */
        val NavTabHeight: Dp = 64.dp
    }

    /**
     * Icon glyph sizes — one scale for the house 24dp-viewport glyphs
     * (artist lane, 23 Dec 2026). Before this, Home/Search/Detail/Downloads
     * each wrote raw `.size(N.dp)` literals and the family had drifted:
     * Detail's Play and episode-download glyphs sat at an orphan 22dp, and
     * Search's fuzzy empty-state glyph was 40dp against Downloads' 32dp.
     * Exact-value sites moved onto these names (same pixels); the drifted
     * three snapped to the family value (22 -> [Standard], 40 -> [Empty]).
     * Deliberate art stays literal and token-exempt at its site: Search's
     * 64dp glyph inside the 120dp no-matches ring, Downloads' 40dp pause
     * glyph in its 48dp target. Touch boxes are not glyphs: they read
     * [Touch.MinTarget].
     */
    object Icon {
        /** Badge glyph inside a small disc (Detail watched check). */
        val Micro: Dp = 14.dp
        /** Inline glyph beside label text (chip shuffle/check, row lock). */
        val Sm: Dp = 16.dp
        /** Chip and morph-state glyph (close, sliders, download states). */
        val Md: Dp = 18.dp
        /** Row glyph (history, chevron, audio/subtitle, folder). */
        val Lg: Dp = 20.dp
        /** The house glyph's native size: toolbar and primary actions. */
        val Standard: Dp = 24.dp
        /** EmptyState glyph. */
        val Empty: Dp = 32.dp
        /** Full-screen gate glyph (Detail Kids lock). */
        val Hero: Dp = 48.dp
    }

    /**
     * Spinner sizes and strokes — one family for every circular wait
     * (artist lane, 23 Dec 2026). Before this, the 19
     * CircularProgressIndicator sites each wrote raw literals or no size
     * at all: the same Detail download pill spun 16dp while preparing
     * and 18dp while downloading, Setup sized its ring by height only,
     * four page waits took the implicit Material default, and the
     * player's finding ring borrowed [Touch.MinTarget] as a diameter.
     * Exact-value sites moved onto these names (same pixels); the
     * drifted ones snapped to the family value (16 -> [Inline],
     * height-only -> [Inline] square, implicit default -> [Page] with
     * [StrokeLarge], matching the player ring). Linear progress bars
     * are the [ProgressBar] family below (thickness, not a ring).
     */
    object Spinner {
        /** In-button / beside-label ring (Save, Sending, download morph). */
        val Inline: Dp = 18.dp
        /** Primary-CTA and toolbar-action replacement ring. */
        val Primary: Dp = 20.dp
        /** Standalone row ring beside a loading label. */
        val Standard: Dp = 24.dp
        /** Pull-to-refresh ring inside its 40dp disc. */
        val Pull: Dp = 28.dp
        /** List-tail append ring. */
        val Append: Dp = 32.dp
        /** Full-page and player finding ring. */
        val Page: Dp = 48.dp
        /** Stroke for [Inline]/[Primary]/[Standard] rings. */
        val StrokeInline: Dp = 2.dp
        /** Heavier stroke on the Detail primary/download morphs. */
        val StrokeEmphasis: Dp = 2.5.dp
        /** Stroke for [Pull]/[Append]/[Page] rings. */
        val StrokeLarge: Dp = 3.dp
    }

    /**
     * Linear progress-bar thickness — one family for every bar
     * (artist lane, 23 Dec 2026, stacked on the spinner family).
     * Before this, the 8 LinearProgressIndicator sites plus the
     * poster-edge custom bar and the Downloads skeleton bar each
     * wrote a raw literal or nothing: the same download read 6dp
     * on Downloads and 4dp on the Detail rung beside its percent,
     * resume read 6 / 4 / 3dp by screen, and the embed page-load
     * bar took the implicit Material default. Thickness now follows
     * the surface: exact-value sites moved onto these names (same
     * pixels), the download line snapped UP to one clear thick
     * value on both screens so the percent line reads at a glance,
     * and the skeleton bar matches the real row it stands in for.
     * The player seek bar is mockup-locked chrome, not this family.
     */
    object ProgressBar {
        /** Flush poster-edge bar and poster-width history bar. */
        val Poster: Dp = 3.dp
        /** Resume tile/card bar and embed page-load bar. */
        val Standard: Dp = 4.dp
        /** Wide Continue Watching row bar. */
        val Card: Dp = 6.dp
        /** Download percent line, Downloads + Detail rung + skeleton. */
        val Download: Dp = 8.dp
    }

    /**
     * Divider thickness — one hairline for every rule line
     * (artist lane, 23 Dec 2026, stacked on the linear-bar family).
     * Before this, the 10 HorizontalDivider sites split two ways:
     * Settings wrote thickness = 1.dp twice, the other eight
     * (Search filters x5, Help, Languages, Downloads) took the
     * implicit Material default — the same 1dp by luck, not by
     * name, so a Material default change would have thinned eight
     * rules and not the other two. Every site now reads this one
     * value explicitly (same pixels). Colour stays per surface
     * (outlineVariant, Settings' softer 0.6 alpha inside grouped
     * cards, Downloads' surfaceVariant inside its card) and the
     * inset stays per layout (Settings' 52dp icon inset, the
     * gutter insets elsewhere): thickness is the family, the rest
     * is the surface. The player chrome's 1dp vertical rule is
     * mockup-locked, not this family.
     */
    object Divider {
        /** The one rule line: grouped rows, filter sections, lists. */
        val Hairline: Dp = 1.dp
    }

    /**
     * Skeleton text bars — one family for every loading stand-in
     * (artist lane, 23 Dec 2026, stacked on the linear-bar
     * family). A skeleton bar mirrors the text it stands in for,
     * so the line heights are the type scale's own line heights:
     * 16 = bodySmall/label, 20 = bodyMedium/titleSmall,
     * 24 = titleMedium, 36 = headlineMedium. Before this, every
     * skeleton wrote those heights and the 8dp bar corner as raw
     * literals (34 bar corners in CommonUi alone), and the Live
     * TV channel skeleton had drifted off the type scale entirely
     * (18/14dp bars for a titleSmall/bodySmall pair, snapped to
     * [LineMedium]/[LineSmall] — its row height is fixed, so
     * nothing reflows). Exact-value bars moved onto these names
     * (same pixels); the bigger skeleton shapes read the existing
     * [Shape] family (poster, input, group). Mirror geometry
     * stays literal at its site: rung/hero/avatar blocks, chip
     * widths, the 4dp utility-icon and search-field corners, and
     * the hero skeleton's exact-copy bars.
     */
    object Skeleton {
        /** bodySmall / label line (meta, caption, audio line). */
        val LineSmall: Dp = 16.dp
        /** bodyMedium / titleSmall line (synopsis, row title). */
        val LineMedium: Dp = 20.dp
        /** titleMedium line (section head, cast/print title). */
        val LineLarge: Dp = 24.dp
        /** headlineMedium line (detail hero title). */
        val LineHeadline: Dp = 36.dp
        /** The text bar's corner: soft line, not a card. */
        val BarShape: RoundedCornerShape = RoundedCornerShape(8.dp)
    }

    /**
     * Border and stroke widths — one family for every outline
     * (artist lane, 23 Dec 2026, stacked on the skeleton/divider
     * family). Before this, the 32 `.border(...)` / `BorderStroke`
     * sites and the 2 filter-chip borders each wrote a raw literal
     * (1 / 1.5 / 2dp), five of them hiding behind token-exempt
     * comments ("hairline border", "focus-border width"), and the
     * two dp canvas strokes (hero indicator, welcome arcs) wrote
     * their own 0.75 / 2dp. Width now follows the state, not the
     * screen: exact-value sites moved onto these names (same
     * pixels, no snap needed — the family had not drifted, it was
     * just unnamed). Colour, alpha and shape stay per surface.
     * Px canvas art stays literal at its site: the aurora rings
     * (1.5f px), the subtitle text outline (3f px) and the brand
     * mark's proportional strokes are drawing, not borders.
     * Spinner strokes are the [Spinner] family; divider thickness
     * is [Divider.Hairline] (same 1dp, different job).
     */
    object Border {
        /** Fine canvas stroke: hero indicator outline. */
        val Fine: Dp = 0.75.dp
        /** Default outline: cards, chips, dialogs, rings, pills. */
        val Hairline: Dp = 1.dp
        /** Selected outline: Search selected pill/ring, Settings chip. */
        val Selected: Dp = 1.5.dp
        /** Emphasis outline: focus, avatar, selected plan/region, radio. */
        val Emphasis: Dp = 2.dp
    }

    /**
     * Alpha and opacity — one family for every translucency
     * (artist lane, 23 Dec 2026, stacked on the elevation
     * family). Before this, the shared component layer alone
     * wrote 39 raw alpha literals (0 to 1 across 21 values)
     * plus three private *_ALPHA constants, and the same job
     * read differently by file: poster scrim 0.55 against
     * hero-pill scrim 0.56, tint 0.18 named in CatalogImage
     * and raw in HeroCarousel/AudioBadgeChips. This bounded
     * first step moves the whole component layer — poster
     * surfaces first (PosterCard, HeroCarousel,
     * CatalogImage, TrailerHero, WelcomePoster,
     * ContinueWatchingRow), then the shared primitives —
     * onto these names at the same pixels, no snap: the
     * 0.56 hero pill keeps its own name until a visual lane
     * proves it should merge into [Scrim]. Values are
     * `const val` so the existing *_ALPHA aliases and
     * default parameters keep compiling unchanged.
     * Colour stays per surface; this family is strength
     * only. Screens (129 literals, PlayerSheets 35 of them)
     * and Color.kt's named paints (9) are inventoried and
     * ceiling-pinned in AlphaOpacityRatchetTest for the
     * next lanes; player chrome is mockup-locked and moves
     * only with its mockup proof.
     *
     * Second step (same lane, stacked on the component
     * fix): the three bounded non-player screens Settings
     * (14), Detail (13) and VipUpgrade (8) — 35 literal
     * sites — moved onto these names at the same pixels,
     * no snap. Their accent/gold tint fills had drifted
     * across a 0.10-0.16 ladder beside the component
     * [Tint] 0.18, so the ladder is named by strength
     * ([TintFaint] to [TintStrong]) until a visual lane
     * proves a snap; job strengths that share a value
     * keep separate names ([Veil]/[Paused] 0.45,
     * [TileSurface]/[Dimmed] 0.55, [DividerSoft]/
     * [AccentBorder] 0.6, [HeroFadeEnd]/[MetaText] 0.92)
     * so one surface can move without dragging another.
     * Remainder 110 stays ceiling-pinned in the ratchet.
     *
     * Fourth step (stacked on 04c1d9a, the small-screens
     * step that left remainder 87): the theme layer's own
     * 10 literals — Color.kt's 9 named paints and RaddMark's
     * outer ring — decided paint-vs-token in favour of
     * token. The paints stay named in Color.kt (it still
     * owns every paint); only their alpha strength reads
     * this family, at the same pixels, no snap, each job
     * its own name ([OnVideoMutedText] 0.85 is not [Plate],
     * [KeepChip] 0.4 is not [NoticeSoft]) so a paint can
     * move without dragging a surface. These are `const
     * val`, so Color.kt reading them inlines the float and
     * adds no runtime dependency back into this object.
     * Theme now stays at zero like the component layer;
     * remainder 77 (player 71, other 6) stays pinned.
     *
     * Fifth step (stacked on 0ee1592, the theme step):
     * the inventoried other 6 — PlayerGlass's tint/border
     * spec (glass 0.55/0.18, solid arms reusing [Opaque]/
     * [Transparent]) and NavGraph's floating-bar rim 0.10
     * and active-indicator fill 0.16 — moved onto these
     * names at the same pixels, no snap, no wrong-job
     * reuse (glass tint is not [Scrim], nav rim is not
     * [TintFaint], nav indicator is not [Glow]). Both
     * files now stay at zero; remainder 71 is the
     * mockup-locked player screens alone, still pinned.
     */
    object Alpha {
        /** Gradient end: glow fading to nothing. */
        const val Transparent: Float = 0f
        /** Aurora outer ring, barely there. */
        const val AuroraRingFaint: Float = 0.03f
        /** Faint canvas art: aurora inner ring, welcome arcs. */
        const val FaintArt: Float = 0.05f
        /** White glass disc fill over artwork (Detail top bar). */
        const val GlassFill: Float = 0.06f
        /** Setup halo outer ring, faintest tint step. */
        const val HaloFaint: Float = 0.07f
        /** Tint ladder, faintest: rewarded-VIP gold fill. */
        const val TintFaint: Float = 0.10f
        /** Floating bottom-bar hairline rim, 10% white. */
        const val NavBarRim: Float = 0.10f
        /** Tint ladder: contact/hero fills, glass disc border, pressed/ring/heart fills. */
        const val TintSoft: Float = 0.12f
        /** Tint ladder: Settings icon-tile fill. */
        const val TintTile: Float = 0.13f
        /** Tint ladder: group-header/icon discs, VIP entitlement, selected region fill. */
        const val TintMedium: Float = 0.14f
        /** Aurora centre glow, faintest step. */
        const val AuroraGlowFaint: Float = 0.09f
        /** Hero page-pill outline over the scrim. */
        const val PillStroke: Float = 0.14f
        /** Secondary artwork glow (hero, aurora). */
        const val Glow: Float = 0.16f
        /** Tint ladder, strongest: selected chip/method/plan, avatar disc, group border. */
        const val TintStrong: Float = 0.16f
        /** Bottom-nav active-indicator pill fill, 16% primary. */
        const val NavIndicatorFill: Float = 0.16f
        /** Accent tint fill/border: badge, poster accent, glass edge. */
        const val Tint: Float = 0.18f
        /** Player frosted-glass bar border, 18% edge. */
        const val PlayerGlassBorder: Float = 0.18f
        /** Aurora primary glow. */
        const val AuroraGlow: Float = 0.20f
        /** Live TV home-rail logo glow (owner: 20%). */
        const val LiveGlow: Float = 0.20f
        /** Hero primary glow behind the artwork. */
        const val HeroGlow: Float = 0.22f
        /** Progress track under the jade fill. */
        const val Track: Float = 0.22f
        /** Skeleton shimmer band, shared default. */
        const val Shimmer: Float = 0.28f
        /** Disclaimer glass-card jade rim. */
        const val DialogRim: Float = 0.28f
        /** Skeleton shimmer band, hero first-load strength. */
        const val ShimmerHero: Float = 0.30f
        /** Soft accent/muted fill: selection, rings, empty PIN dot, outline border, unplayable tile dim. */
        const val Soft: Float = 0.35f
        /** On-video text-pill fill, 35% black (PlayerOnVideo.pillFill). */
        const val OnVideoPillFill: Float = 0.35f
        /** Disabled/locked glyph (Material disabled strength). */
        const val Disabled: Float = 0.38f
        /** Error notice fill (VIP post-cancel badge). */
        const val NoticeSoft: Float = 0.4f
        /** Search sheet drag handle. */
        const val DragHandle: Float = 0.4f
        /** Home brand-mark ring border. */
        const val MarkRing: Float = 0.4f
        /** Keep-chip state paints over video, frame shows through. */
        const val KeepChip: Float = 0.4f
        /** Glass plate / artwork dim / strong soft border. */
        const val GlassPlate: Float = 0.45f
        /** Modal veil and hero top gradient over artwork. */
        const val Veil: Float = 0.45f
        /** Paused download progress bar dim. */
        const val Paused: Float = 0.45f
        /** Reduced-motion skeleton base. */
        const val SkeletonBase: Float = 0.5f
        /** Pending notice fill (VIP cancellation badge). */
        const val NoticeStrong: Float = 0.5f
        /** Half-dimmed chip while search owns the filter (Live TV). */
        const val HalfDim: Float = 0.5f
        /** Poster/trailer scrim under text and chips. */
        const val Scrim: Float = 0.55f
        /** Fallback poster mark, small size. */
        const val FallbackMark: Float = 0.55f
        /** Account tile surface fill (Settings). */
        const val TileSurface: Float = 0.55f
        /** Unplayable episode row dim (Detail). */
        const val Dimmed: Float = 0.55f
        /** Actor portrait ring border. */
        const val PortraitRing: Float = 0.55f
        /** On-video transport disc fill, 55% black (PlayerOnVideo.chipFill). */
        const val OnVideoChipFill: Float = 0.55f
        /** Player frosted-glass bar tint, 55% over video. */
        const val PlayerGlassTint: Float = 0.55f
        /** Hero page-pill scrim (0.56 shipped; see family note). */
        const val HeroPillScrim: Float = 0.56f
        /** PIN key fill. */
        const val KeyFill: Float = 0.6f
        /** Poster rank numeral text shadow. */
        const val TextShadowPoster: Float = 0.6f
        /** Settings grouped-row divider, softer than outlineVariant. */
        const val DividerSoft: Float = 0.6f
        /** Poster accent border over the extracted accent. */
        const val AccentBorder: Float = 0.6f
        /** Dead Live TV channel card dim. */
        const val DeadDim: Float = 0.6f
        /** Quietest on-video chrome text, 60% white (PlayerOnVideo.faintText). */
        const val OnVideoFaintText: Float = 0.6f
        /** Brand-mark outer ripple ring, faded against the core. */
        const val MarkOuterRing: Float = 0.62f
        /** Detail hero title text shadow. */
        const val TextShadowHero: Float = 0.65f
        /** Disabled button content, brightened to clear 4.5:1. */
        const val DisabledContent: Float = 0.65f
        /** Narration banner plate, 80% ink. */
        const val NarrationPlate: Float = 0.8f
        /** Settings grouped-card surface over the aurora. */
        const val GroupSurface: Float = 0.82f
        /** Near-solid plate disc on a poster. */
        const val Plate: Float = 0.85f
        /** Hero inactive page dot. */
        const val InactiveDot: Float = 0.85f
        /** Secondary on-video chrome text, 85% white (PlayerOnVideo.mutedText). */
        const val OnVideoMutedText: Float = 0.85f
        /** Player snackbar plate, 90% ink, deliberately colourless. */
        const val PlayerSnackbarPlate: Float = 0.9f
        /** Detail hero fade gradient end stop. */
        const val HeroFadeEnd: Float = 0.92f
        /** Detail hero meta text over the backdrop. */
        const val MetaText: Float = 0.92f
        /** White plate under a dark channel logo (Live TV). */
        const val LogoPlate: Float = 0.92f
        /** Detail hero fade near-solid stop (scaled by scrim). */
        const val FadeNearSolid: Float = 0.94f
        /** Near-solid disclaimer glass-card surface. */
        const val DialogSurface: Float = 0.96f
        /** Fully opaque arm of a conditional alpha. */
        const val Opaque: Float = 1f
    }

    /**
     * Elevation and shadow — one family for every lift and drop
     * shadow (artist lane, 23 Dec 2026, stacked on the
     * border/stroke family). Before this, the 12 explicit
     * tonal/shadow/default elevation sites each wrote a raw
     * literal (0 / 2 / 4 / 6 / 8 / 18dp), the floating bottom
     * bar borrowed [Space.Md] as its shadow, the Live TV logo
     * glow hid behind a token-exempt comment, and the three
     * text shadows (poster rank, detail hero, subtitle pill)
     * each built their own [Shadow]. This object already
     * existed but named an aspirational benchmark scale
     * (Card 8 / Sheet 16 / Dialog 24) that no screen read and
     * no screen shipped — dialogs actually lift 6dp — so the
     * family now names the shipped scale, same pixels, no
     * snap: the family had not drifted, it was just unnamed
     * at its sites and wrong in its file. Poster tiles stay
     * flat ([None] by absence — no shadow on the art); the
     * rank numeral's [TextShadow.PosterRank] is the one
     * shadow a poster carries. Implicit Material defaults
     * (AlertDialog, ModalBottomSheet, DropdownMenu, Card,
     * Snackbar) are inventory in ElevationRatchetTest, not
     * literals, and stay Material's until a lane verifies
     * the shipped defaults on device.
     */
    object Elevation {
        /** Flat: unselected rung/region, plain row, Live TV card. */
        val None: Dp = 0.dp
        /** Selected tonal lift: quality rung, region choice. */
        val Selected: Dp = 2.dp
        /** Raised disc: Downloads pull-to-refresh, tonal + shadow. */
        val Raised: Dp = 4.dp
        /** Dialog surface tonal lift (PIN, disclaimer, contact). */
        val Dialog: Dp = 6.dp
        /** Emphasis shadow: Detail recommended quality row. */
        val Card: Dp = 8.dp
        /** Floating bottom bar shadow (was borrowed Space.Md). */
        val BottomBar: Dp = 12.dp
        /** Live TV home-rail logo-colour glow shadow. */
        val Glow: Dp = 18.dp

        /** Text drop shadows over artwork — px geometry, one home. */
        object TextShadow {
            /** Poster Top-10 rank numeral over the bottom scrim. */
            val PosterRank: Shadow = Shadow(
                color = androidx.compose.ui.graphics.Color.Black.copy(alpha = Alpha.TextShadowPoster),
                offset = Offset(2f, 2f),
                blurRadius = 6f,
            )
            /** Detail hero title/meta over bright backdrops. */
            val HeroTitle: Shadow = Shadow(
                color = androidx.compose.ui.graphics.Color.Black.copy(alpha = Alpha.TextShadowHero),
                offset = Offset(0f, 2f),
                blurRadius = 8f,
            )
            /** Subtitle slim-pill text over the low plate. */
            val Subtitle: Shadow = Shadow(
                color = androidx.compose.ui.graphics.Color.Black,
                offset = Offset(2f, 2f),
                blurRadius = 2f,
            )
        }
    }

    /**
     * Semantic colours — one colour, one meaning (benchmark §15 rule 4).
     * Every alias is a named Color.kt value; nothing here holds a hex.
     */
    object Color {
        /** The single action colour: primary actions, active states, progress. */
        val Action = RaddCurrent500
        /** My List. */
        val Favourite = RaddCoral400
        /** Download and offline. */
        val Download = RaddTideIndigo
        /** Ratings and print badges. */
        val Signal = RaddSignalGold
        /** Healthy, playable, "that worked". */
        val Success = RaddSuccess
        /** Dead, failed, refused. */
        val Danger = RaddDanger
        /** Slow, expiring, "check this". */
        val Warning = RaddWarning
        /** Canvas and raised ink, darkest first. */
        val InkVoid = RaddInkVoid
        val Ink950 = RaddInk950
        val Ink900 = RaddInk900
        val Ink850 = RaddInk850
        val Ink800 = RaddInk800
        val Ink750 = RaddInk750
        /** Primary text on ink. */
        val TextPrimary = RaddPaperOnInk
        /** Secondary text on ink. */
        val TextSecondary = RaddMistOnInk
        /** Muted text on ink. */
        val TextMuted = RaddWhisperOnInk
    }

    /**
     * Type — the benchmark §14 scale, read off the shipped typography so the
     * scale stays single-sourced in Type.kt. Display for heroes, headline for
     * screen titles and section heads, title for card titles, body for prose.
     */
    object Type {
        val Display: TextStyle = RaddTypography.displayLarge
        val Headline: TextStyle = RaddTypography.headlineMedium
        val Title: TextStyle = RaddTypography.titleMedium
        val Body: TextStyle = RaddTypography.bodyMedium
        val BodySmall: TextStyle = RaddTypography.bodySmall
        val Caption: TextStyle = RaddTypography.labelSmall
    }
}
