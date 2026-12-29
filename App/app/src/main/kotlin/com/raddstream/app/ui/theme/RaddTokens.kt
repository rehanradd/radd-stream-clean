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

    /** Spacing — the 8pt grid (benchmark §14: 4, 8, 12, 16, 20, 24, 32, 48). */
    object Space {
        val Xs: Dp = RaddSpacing.xs
        /** Half-step 6dp: the hero-stack gaps (D7) — below the 8dp grid step. */
        val Xxs: Dp = 6.dp
        /** Half-step 2dp: hairline gaps and thin dividers. */
        val Micro: Dp = 2.dp
        /** Hairline 1dp inset: exact mockup label padding (Live channel name). */
        val Hairline: Dp = 1.dp
        val Sm: Dp = RaddSpacing.sm
        val Md: Dp = RaddSpacing.md
        val Lg: Dp = RaddSpacing.lg
        val Xl: Dp = RaddSpacing.xl
        val Xxl: Dp = RaddSpacing.xxl
        /** The 20dp step the grid skipped: card inner padding, rail insets. */
        val Step20: Dp = 20.dp
        /** The 48dp step the grid skipped: section breaks, sheet top gaps. */
        val Step48: Dp = 48.dp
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
        /** Fine 2dp tier (exact Search value, 23 Dec; main drag/thin sites snapped to Pill). */
        val Micro: Dp = 2.dp
        /** Small 4dp tier (exact Search/Detail value, 23 Dec; Detail next-episode badge, main skeleton/All sites snapped to Thumb/Chip). */
        val Xs: Dp = 4.dp
        /** Logo 10dp tier (exact Search value, 23 Dec; main Search logo tile snapped to Thumb). */
        val Logo: Dp = 10.dp
        /** Posters: 8dp shipped value (MovieBox frame audit 24 Dec: their poster radius ~5dp; 8dp keeps Radd soft premium edge, comment now matches value). */
        val Poster: Dp = 8.dp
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
        /** Exact glass search bar: 7dp, 38dp tall, 12dp margin. */
        val SearchGlass: Dp = 7.dp
        /** Cards: 12-16. */
        val Card: Dp = 12.dp
        /** Sheet tops: 20 (M3 large increased). */
        val Sheet: Dp = 20.dp
        /** Grouped inset cards (Settings/Profile/Search rows): 24. */
        val Group: Dp = 16.dp
        /** Onboarding/setup choice cards + brand tile: 20 (Lane3 Artist, 23 Dec). */
        val ChoiceCard: Dp = 14.dp
        /** Floating bottom bar: 32 (was Space.Xxl borrowed as a radius). */
        val FloatingBar: Dp = 24.dp
        /** Pills: fully round. */
        val Pill: Dp = 999.dp
    }

    /** Shapes built from the radius tokens, for the call sites that take one. */
    object Shape {
        val Micro: RoundedCornerShape = RoundedCornerShape(Radius.Micro)
        val Xs: RoundedCornerShape = RoundedCornerShape(Radius.Xs)
        val Logo: RoundedCornerShape = RoundedCornerShape(Radius.Logo)
        val Poster: RoundedCornerShape = RoundedCornerShape(Radius.Poster)
        val Thumb: RoundedCornerShape = RoundedCornerShape(Radius.Thumb)
        val Chip: RoundedCornerShape = RoundedCornerShape(Radius.Chip)
        val Input: RoundedCornerShape = RoundedCornerShape(Radius.Input)
        val SearchGlass: RoundedCornerShape = RoundedCornerShape(Radius.SearchGlass)
        val Card: RoundedCornerShape = RoundedCornerShape(Radius.Card)
        val Sheet: RoundedCornerShape = RoundedCornerShape(Radius.Sheet)
        val Group: RoundedCornerShape = RoundedCornerShape(Radius.Group)
        val ChoiceCard: RoundedCornerShape = RoundedCornerShape(Radius.ChoiceCard)
        val FloatingBar: RoundedCornerShape = RoundedCornerShape(Radius.FloatingBar)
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
        /** Home v4 selected top indicator: 28x2.5dp, no pill. */
        val NavIndicatorWidth: Dp = 28.dp
        val NavIndicatorHeight: Dp = 2.5.dp
        /** Home v4 bottom-nav icon: 17dp exact. */
        val NavIconSize: Dp = 21.dp

        /**
         * Bottom-nav tab height, 64dp (density, Nov 2026 — M3 Expressive
         * ContainerHeight; was 80dp). The bar sizes to this content
         * height PLUS the system nav-bars inset — RaddBottomBar applies
         * the inset inside its Row exactly as NavigationBar did — so the
         * tabs keep their full 64dp even on a 3-button-nav device (Robo
         * run 6 lesson: never force the bar to an exact total height).
         */
        val NavTabHeight: Dp = 56.dp // best-target flat bottom nav
    }

    /**
     * Size - component sizes, named by what they size, never borrowed
     * spacing steps (designer Help size pass, 23 Dec 2026: the Help
     * row's three raw literals had no semantic owner). Exact shipped
     * values, zero visual change.
     */
    object Size {
        /** List row minimum height: 56 (Help rows). */
        val RowMinHeight: Dp = 48.dp
        /** Icon tile square behind a row icon: 40 (Help rows). */
        val IconTile: Dp = 36.dp
        /** Standard row icon: 24 (Help rows). */
        val Icon: Dp = 20.dp
    }

    /**
     * Component sizes — geometry that belongs to one named component,
     * not to the spacing/radius/icon scales (designer Downloads +
     * Profile drift slices, 23 Dec 2026; integrator token union:
     * one Component object, members added per screen, never a
     * second Component). Each token carries its role so a same-number
     * token from another scale is never borrowed for a different job.
     * Values are the exact shipped dp; naming them changes no pixel.
     * Downloads poster geometry is deliberately not here: the 64x96dp
     * row poster stays owned by CardGeometry at its site, and the
     * percent line stays [ProgressBar.Download] (8dp exact).
     */
    object Component {
        /** Home floating chrome clearance: header 60 + tabs 48 + 4 gap. */
        val HomeChromeSpacerHeight: Dp = 112.dp
        /** Downloads pull-to-refresh disc holding the [Spinner.Pull] ring: 40dp. */
        val DownloadsPullRefreshDiscSize: Dp = 40.dp
        /** Downloads simple-row icon action (play/pause/delete) target: 52dp. */
        val DownloadsSimpleIconActionSize: Dp = 48.dp
        /** Profile avatar disc (guest + signed-in): 72dp. Art unchanged. */
        val ProfileAvatarSize: Dp = 48.dp
        /** Person glyph centred in the profile avatar disc: 36dp. */
        val ProfileAvatarGlyphSize: Dp = 22.dp
        /** Profile hub-row leading icon tile (circle): 44dp. */
        val ProfileHubTileSize: Dp = 34.dp
        /** Icon centred in the profile hub tile: 22dp. */
        val ProfileHubIconSize: Dp = 21.dp
        /** Profile hub-row trailing chevron: 24dp. */
        val ProfileHubChevronSize: Dp = 20.dp
        /** Profile top-bar height floor (large font scales): 64dp. */
        val ProfileTopBarMinHeight: Dp = 52.dp
        /** Profile guest "Open Settings" button height floor: 52dp. */
        val ProfileGuestActionMinHeight: Dp = 44.dp
        /** Profile hub-row height floor (label wraps, never clips): 56dp. */
        val ProfileHubRowMinHeight: Dp = 52.dp
        // Search component geometry (designer Search slice, 23 Dec;
        // token-union: same one Component object). ContinueProgress-
        // Height / AppendSpinnerSize call sites read the main
        // ProgressBar.Standard / Spinner.Append families instead.
        val SearchFieldHeight: Dp = 38.dp // exact token: 38dp glass search, 12dp margin, 7dp radius
        val QuickChipMinHeight: Dp = 36.dp // visual chip; touch wrapper is 48
        val ChipMinHeight: Dp = 36.dp // visual chip; touch wrapper is 48
        val LocalResultRowMinHeight: Dp = 60.dp
        val ContinueProgressHeight: Dp = 4.dp
        val DragHandleWidth: Dp = 32.dp
        val DragHandleHeight: Dp = 4.dp
        val EmptyRingOuter: Dp = 120.dp
        val EmptyRingInner: Dp = 118.dp
        val EmptyStateTopGap: Dp = 28.dp
        val FilterSheetMaxHeight: Dp = 1200.dp
        val AppendSpinnerSize: Dp = 32.dp
        val LiveLogoSize: Dp = 38.dp
        /** AI shiny asset art sizes (24 Dec): onboarding hero / empty orb / live orb. */
        val ShinyArtOnboardingSize: Dp = 168.dp
        val ShinyArtEmptySize: Dp = 96.dp
        val ShinyArtLiveSize: Dp = 88.dp
        val LiveDotSize: Dp = 10.dp
        // Live TV shiny-card geometry (24 Dec): exact shipped values,
        // named so TokenDrift stays a hard zero gate on LiveTvScreen.
        /** LIVE pill vertical padding (header + inline player). */
        val LivePillPaddingVertical: Dp = 3.dp
        /** Long search query pill cap on Live TV. */
        val LiveQueryPillMaxWidth: Dp = 180.dp
        /** Channel card inner padding. */
        val LiveCardPadding: Dp = 10.dp
        /** Channel logo plate height inside the card. */
        val LiveLogoPlateHeight: Dp = 52.dp // Home v4 mockup Live card plate
        /** Gap between live dot and meta text. */
        val LiveMetaGap: Dp = 3.dp
        /** LIVE/OFF badge on logo plate: horizontal padding. */
        val LiveBadgePaddingHorizontal: Dp = 7.dp
        /** LIVE/OFF badge on logo plate: vertical padding. */
        val LiveBadgePaddingVertical: Dp = 2.dp
        /** Inline player Fullscreen pill horizontal padding. */
        val LiveFullscreenPillPaddingHorizontal: Dp = 14.dp
        /** Inline player Fullscreen pill vertical padding. */
        val LiveFullscreenPillPaddingVertical: Dp = 9.dp
        val SurprisePaddingHorizontal: Dp = 14.dp
        val LiveRowPaddingVertical: Dp = 10.dp
        /** Search hot-row poster thumb width: 44dp (MovieBox ranked row). */
        val HotThumbWidth: Dp = 44.dp
        /** Search hot-tab selected underline: 28x2dp (MovieBox short underline). */
        val HotTabUnderlineWidth: Dp = 28.dp
        val HotTabUnderlineHeight: Dp = 2.dp
        // Detail component geometry (designer Detail slices, 23 Dec;
        // token-union: same one Component object, 42 members total).
        /** Trailer hero box minimum height. */
        val DetailTrailerHeroMinHeight: Dp = 272.dp
        /** Bottom fade over the trailer hero, behind the title block. */
        val DetailTrailerHeroBottomScrimHeight: Dp = 160.dp
        /** Backdrop hero box minimum height (APK4634: 196 let the
         * two-line series title + wrapped meta chips rise under the
         * floating like/share cluster; 272 is the D1-proven floor). */
        val DetailBackdropHeroMinHeight: Dp = 272.dp
        /** APK4634: title block top clearance inside the hero, so the
         * title can never enter the floating top-bar zone (status bar
         * + 64dp bar + margin) however tall the block grows. */
        val DetailHeroTitleTopClearance: Dp = 96.dp
        /** Anchored bottom scrim over the backdrop hero, behind the title. */
        val DetailBackdropHeroBottomScrimHeight: Dp = 220.dp
        /** Top scrim over the backdrop hero, behind the floating bar. */
        val DetailHeroTopScrimHeight: Dp = 88.dp
        /** Glass disc inside the Detail top-bar 48dp touch target. */
        val DetailTopBarGlassDiscSize: Dp = 36.dp
        /** Poster thumb width in the Detail error-header row. */
        val DetailErrorRowPosterWidth: Dp = 72.dp
        /** Play / Download primary-action button minimum height. */
        val DetailPrimaryActionMinHeight: Dp = 48.dp
        /** Top clearance above the poster header, below the floating top bar. */
        val DetailPosterHeaderTopClearance: Dp = 64.dp
        /** Detail title block minimum height (two-line reserve). */
        val DetailTitleMinHeight: Dp = 64.dp
        /** Detail hero tap-play disc (MovieBox/YouTube tap thumbnail). */
        val DetailHeroPlayDisc: Dp = 52.dp
        /** Player-look Play disc on the Detail poster (owner
         *  25 Dec: smaller than the old big disc, 48-54dp):
         *  52dp, and the disc is its own touch target. */
        val DetailInlinePlayDiscSize: Dp = 52.dp
        /** One-seat play/loader morph box on Detail poster/inline (play glyph crossfades to spinner in same seat). */
        val DetailPlayLoaderSeat: Dp = 64.dp
        /** Stuck sticky Play/Download bar top padding, below the floating bar. */
        val DetailStickyActionsStuckTopPadding: Dp = 56.dp
        /** Trailer button top offset over the backdrop hero. */
        val DetailTrailerButtonTopOffset: Dp = 56.dp
        /** Play button horizontal content padding. */
        val DetailPlayButtonPaddingHorizontal: Dp = 20.dp
        /** Quality-sheet row horizontal padding (quality/series/batch rows). */
        val DetailQualityRowPaddingHorizontal: Dp = 14.dp
        /** Match-score row horizontal padding. */
        val DetailMatchRowPaddingHorizontal: Dp = 14.dp
        /** Season selector row vertical padding. */
        val DetailSeasonSelectorPaddingVertical: Dp = 10.dp
        /** Audio/language row vertical padding. */
        val DetailAudioLanguageRowPaddingVertical: Dp = 10.dp
        // Quality/season card geometry (owner-approved cards, 24 Dec 2026).
        /** Gap between quality/season cards in the sheet. */
        val DetailQualityCardGap: Dp = 10.dp
        /** Quality/season card minimum height. */
        val DetailQualityCardMinHeight: Dp = 62.dp
        /** Quality/season card vertical padding. */
        val DetailQualityCardPaddingVertical: Dp = 10.dp
        /** Quality card badge vertical padding. */
        val DetailQualityBadgePaddingVertical: Dp = 3.dp
        /** Quality card radio ring size. */
        val DetailQualityRadioSize: Dp = 20.dp
        /** Quality card radio dot size. */
        val DetailQualityRadioDotSize: Dp = 10.dp
        /** MovieBox download-sheet episode row (frame-measured ~52dp). */
        val DetailEpisodeSelectRowMinHeight: Dp = 52.dp
        /** MovieBox download-sheet select circle (frame-measured ~18dp). */
        val DownloadSheetSelectCircleSize: Dp = 18.dp
        /** Selected dot inside the download-sheet select circle. */
        val DownloadSheetSelectDotSize: Dp = 10.dp
        /** Sticky download footer reserve so rows never hide under the CTA. */
        val DownloadSheetFooterReserve: Dp = 76.dp
        /** Season choice card icon disc size. */
        val DetailSeasonCardDiscSize: Dp = 38.dp
        /** Season choice card disc glyph size. */
        val DetailSeasonCardIconSize: Dp = 19.dp
        /** Raw dialog cap on tablet (R0044): phone fills, tablet stops. */
        val DialogMaxWidth: Dp = 420.dp
        /** Long-text dialog cap (R0044), matching Material3 AlertDialog. */
        val DialogWideMaxWidth: Dp = 560.dp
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
        val LineLarge: Dp = 20.dp
        /** headlineMedium line (detail hero title). */
        val LineHeadline: Dp = 28.dp
        /** The text bar's corner: soft line, not a card. */
        val BarShape: RoundedCornerShape = RoundedCornerShape(8.dp)
        // Search discovery skeleton geometry (designer Search slice,
        // 23 Dec; token-union: heading/title heights remapped to
        // LineLarge/LineSmall above, widths/poster/meta/thin here).
        val HeadingWidth: Dp = 160.dp
        val HeadingWidthShort: Dp = 120.dp
        val HeadingWidthLong: Dp = 170.dp
        val PosterWidth: Dp = 96.dp
        val PosterHeight: Dp = 144.dp
        val MetaLineHeight: Dp = 12.dp
        val ThinLineHeight: Dp = 4.dp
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
        /** Glass hairline: poster/category glass edge on dark art. */
        val Glass: Dp = 0.5.dp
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
        /** Floating bottom bar shadow: 12 (was Space.Md borrowed as elevation). */
        val FloatingBar: Dp = 12.dp
        /** Live TV home-rail logo-colour glow shadow. */
        val Glow: Dp = 18.dp

        /** Text drop shadows over artwork — px geometry, one home. */
        object TextShadow {
            /** Poster Top-10 rank numeral over the bottom scrim. */
            val PosterRank: Shadow = Shadow(
                color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f),
                offset = Offset(2f, 2f),
                blurRadius = 6f,
            )
            /** Detail hero title/meta over bright backdrops. */
            val HeroTitle: Shadow = Shadow(
                color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f),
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
