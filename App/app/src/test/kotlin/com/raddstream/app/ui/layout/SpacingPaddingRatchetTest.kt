package com.raddstream.app.ui.layout

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SpacingPaddingRatchetTest — artist lane (23 Dec 2026)
 * spacing/padding family ratchet, stacked on the alpha
 * other-6 fix (0ea6c32, itself on theme 0ee1592).
 *
 * Audit on 0ea6c32, spacing literals only — a `.dp`
 * literal inside `.padding(...)`, `PaddingValues(...)`,
 * `Arrangement.spacedBy(...)` or a `Spacer(...)` size,
 * 0.dp exempt, comments/strings stripped, nested calls
 * counted once: 899 in main sources. SearchScreen was
 * the largest coherent non-player screen at 116
 * (padding 39, Spacer 36, spacedBy 23, PaddingValues
 * 18; 8dp x39, 12dp x20, 16dp x19, 4dp x19, 6dp x7,
 * 24dp x5, 20/28dp x2, 2/10/14dp x1), ahead of Detail
 * 105, mockup-locked PlayerSheets 98 and CommonUi 69.
 * Sizes/geometry (`.size`, `.height` outside a Spacer,
 * widths, offsets) are not spacing and are not counted
 * here; TokenDriftRatchetTest still pins those.
 *
 * Bounded fix: all 116 Search literals moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only — Gutter/RailGap/SectionGap job tokens are
 * never borrowed for a different job. The scale gained
 * the three half-steps Search shipped unnamed: Step10,
 * Step14, Step28 (Step20/Step48 precedent).
 *
 * Detail spacing lane (23 Dec 2026, stacked on Search
 * 6707ac4): all 105 DetailScreen literals (padding 50,
 * spacedBy 27, Spacer 23, PaddingValues 5; 8dp x26,
 * 6dp x21, 12dp x18, 16dp x14, 4dp x8, 14dp x4,
 * 24/64dp x3, 2/10/20dp x2, 28/56dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only. The scale gained Step56 and Step64, the
 * two Detail top clearances it lacked. Poster-first
 * Detail (140dp poster) and grouped-row shapes are
 * untouched by this lane.
 *
 * CommonUi spacing lane (23 Dec 2026, stacked on Detail
 * a7607bd): all 69 CommonUi literals (spacedBy 28,
 * padding 21, PaddingValues 11, Spacer 9; 16dp x19,
 * 8dp x18, 12dp x10, 4dp x7, 24dp x6, 6dp x5,
 * 2/14dp x2) moved onto RaddTokens.Space at the same
 * pixels, no snap, scale names only — the scale already
 * held every value, so no Step token was added, and no
 * Gutter/RailGap/SectionGap job token was borrowed.
 * Shapes and sizes in CommonUi are untouched.
 *
 * VipUpgrade spacing lane (23 Dec 2026, stacked on
 * CommonUi d85cc85): all 43 VipUpgradeScreen literals
 * (padding 19, spacedBy 15, Spacer 9; 8dp x14, 16dp x8,
 * 10dp x7, 12/14dp x3, 4/6dp x2, 3/18/20/32dp x1)
 * moved onto RaddTokens.Space at the same pixels, no
 * snap, scale names only — no Gutter/RailGap/SectionGap
 * job token was borrowed. The scale gained Step3 and
 * Step18, the two values it lacked, pinned in
 * RaddTokensTest. Shapes and sizes in VipUpgradeScreen
 * are untouched; designer VIP shapes (c014054) are a
 * separate lane for the integrator merge, and
 * TokenDriftRatchetTest does not count VipUpgradeScreen
 * on this stack, so it is untouched here.
 *
 * Season spacing lane (23 Dec 2026, stacked on
 * VipUpgrade 3853e0d): all 34 SeasonScreen literals
 * (spacedBy 11, Spacer 10, padding 9, PaddingValues 4;
 * 8dp x16, 16dp x10, 4dp x4, 10dp x2, 12/24dp x1)
 * moved onto RaddTokens.Space at the same pixels, no
 * snap, scale names only — no Gutter/RailGap/SectionGap
 * job token was borrowed, and the scale already held
 * every value, so no Step token was added. Shapes,
 * sizes and poster geometry in SeasonScreen are
 * untouched; designer Season shapes are a separate
 * lane for the integrator merge, and
 * TokenDriftRatchetTest does not count SeasonScreen
 * on this stack, so it is untouched here.
 *
 * Profile spacing lane (23 Dec 2026, stacked on
 * Season 26178ec): all 23 ProfileScreen literals
 * (padding 14, spacedBy 5, Spacer 4; 16dp x9, 8dp x5,
 * 12dp x4, 24dp x2, 2/4/20dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only — no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Shapes and sizes
 * in ProfileScreen are untouched. Unlike Season,
 * TokenDriftRatchetTest does count ProfileScreen, so
 * its baseline drops 36 to 13 in the same commit; the
 * 13 left are sizes, shapes and height floors outside
 * the spacing-call scope.
 *
 * Settings spacing lane (23 Dec 2026, stacked on
 * Profile f0c28b0): all 23 SettingsScreen literals
 * (spacedBy 12, padding 10, Spacer 1; 8dp x6, 12dp x5,
 * 10dp x3, 16/24/52dp x2, 4/14/20dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only — no Gutter/RailGap/SectionGap job token
 * was borrowed. The scale lacked 52 (grouped-row
 * divider indent), named Step52 and pinned in
 * RaddTokensTest. Shapes, sizes and height floors in
 * SettingsScreen are untouched. TokenDriftRatchetTest
 * does not count SettingsScreen on this stack, so it
 * is untouched here.
 *
 * LiveTv spacing lane (23 Dec 2026, stacked on
 * Settings 9d53238): all 20 LiveTvScreen literals
 * (padding 10, spacedBy 6, PaddingValues 4;
 * 16/4dp x6, 8dp x4, 24/10/6/3dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only — no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * LiveTv shapes, sizes, poster and channel geometry
 * are untouched. TokenDriftRatchetTest does not count
 * LiveTvScreen on this stack, so it is untouched here.
 *
 * Help spacing lane (23 Dec 2026, stacked on LiveTv
 * 389217d): all 9 HelpScreen literals (padding 5,
 * spacedBy 4; 16/12dp x3, 8/20/6dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only — no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * Help shapes, sizes and height floors are untouched.
 * TokenDriftRatchetTest does not count HelpScreen on
 * this stack, so it is untouched here.
 *
 * DeadLink spacing lane (23 Dec 2026, stacked on Help
 * 9fa35d9): all 5 DeadLinkScreen literals (padding 3,
 * Spacer 2; 16dp x2, 32/20/10dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only — no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * DeadLink shapes, sizes and height floors are
 * untouched. TokenDriftRatchetTest does not count
 * DeadLinkScreen on this stack, so it is untouched
 * here.
 *
 * Maintenance spacing lane (23 Dec 2026, stacked on
 * DeadLink 76a76ec): all 6 MaintenanceScreen literals
 * (Spacer 4, padding 2; 16dp x2, 32/20/10/8dp x1)
 * moved onto RaddTokens.Space at the same pixels, no
 * snap, scale names only — no Gutter/RailGap/SectionGap
 * job token was borrowed, and the scale already held
 * every value, so no Step token was added. Player
 * files and Maintenance shapes, sizes and height
 * floors are untouched. TokenDriftRatchetTest does
 * not count MaintenanceScreen on this stack, so it is
 * untouched here.
 *
 * WatchHistory spacing lane (23 Dec 2026, stacked on
 * Maintenance e82a2ed): all 6 WatchHistoryScreen
 * literals (spacedBy 4, PaddingValues 1, padding 1;
 * 12/4dp x2, 16/8dp x1) moved onto RaddTokens.Space
 * at the same pixels, no snap, scale names only — no
 * Gutter/RailGap/SectionGap job token was borrowed,
 * and the scale already held every value, so no Step
 * token was added. Player files and WatchHistory
 * shapes, poster sizes and height floors are
 * untouched. TokenDriftRatchetTest does not count
 * WatchHistoryScreen on this stack, so it is
 * untouched here.
 *
 * Languages spacing lane (23 Dec 2026, stacked on
 * WatchHistory 1ab9968): all 8 LanguagesScreen
 * literals (padding 5, spacedBy 3; 16dp x3, 12dp x2,
 * 20/4/8dp x1) moved onto RaddTokens.Space at the
 * same pixels, no snap, scale names only — no
 * Gutter/RailGap/SectionGap job token was borrowed,
 * and the scale already held every value, so no Step
 * token was added. Player files and Languages shapes
 * and height floors are untouched.
 * TokenDriftRatchetTest does not count
 * LanguagesScreen on this stack, so it is untouched
 * here.
 *
 * Downloads spacing lane (23 Dec 2026, stacked on
 * Languages 62e27ac): all 6 DownloadsScreen literals
 * (padding 4, Spacer 2; 44/48/4dp x2) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only -- no Gutter/RailGap/SectionGap job token
 * was borrowed. The scale lacked 44 (pill-row top
 * clearance below the corner close band), named
 * Step44 and pinned in RaddTokensTest. Player files
 * and Downloads poster geometry, the 8dp percent bar,
 * shapes, sizes and height floors are untouched.
 * TokenDriftRatchetTest does count DownloadsScreen, so
 * its baseline drops 6 to 2 in the same commit; the 2
 * left are the 40dp pull-refresh disc and the 72dp
 * poster height, outside the spacing-call scope.
 *
 * Dashboard spacing lane (23 Dec 2026, stacked on
 * Downloads 436e281): all 8 DashboardScreen literals
 * (padding 3, Spacer 3, spacedBy 2; 16dp x4, 8dp x2,
 * 12/4dp x1) moved onto RaddTokens.Space at the same
 * pixels, no snap, scale names only -- no
 * Gutter/RailGap/SectionGap job token was borrowed,
 * and the scale already held every value, so no Step
 * token was added. Player files and Dashboard shapes,
 * sizes and height floors are untouched.
 * TokenDriftRatchetTest does not count DashboardScreen
 * on this stack, so it is untouched here.
 *
 * SearchResultRow spacing lane (23 Dec 2026, stacked on
 * Dashboard 2ce3921): all 4 SearchResultRow literals
 * (padding 2, spacedBy 2; 12/16/4/6dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only -- no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * SearchResultRow shapes, poster geometry and sizes
 * are untouched. TokenDriftRatchetTest does not count
 * SearchResultRow on this stack, so it is untouched
 * here.
 *
 * Actor spacing lane (23 Dec 2026, stacked on
 * SearchResultRow 66d8696): all 9 ActorScreen literals
 * (spacedBy 5, padding 2, PaddingValues 2; 16dp x3,
 * 8dp x3, 12dp x2, 4dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only -- no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * Actor shapes, poster geometry, photo size and height
 * floors are untouched. TokenDriftRatchetTest does not
 * count ActorScreen on this stack, so it is untouched
 * here.
 *
 * EmbedWebView spacing lane (23 Dec 2026, stacked on
 * Actor 2224f32): all 9 EmbedWebViewScreen literals
 * (padding 5, Spacer 3, spacedBy 1; 16dp x3, 6dp x2,
 * 32/8/20/12dp x1) moved onto RaddTokens.Space at the
 * same pixels, no snap, scale names only -- no
 * Gutter/RailGap/SectionGap job token was borrowed,
 * and the scale already held every value, so no Step
 * token was added. Player files and EmbedWebView
 * shapes, sizes and WebView security settings are
 * untouched. TokenDriftRatchetTest does not count
 * EmbedWebViewScreen on this stack, so it is
 * untouched here.
 *
 * Disclaimer spacing lane (23 Dec 2026, stacked on
 * EmbedWebView a560274): all 11 DisclaimerDialog
 * literals (Spacer 6, padding 3, spacedBy 2; 8dp x4,
 * 12dp x3, 20/14/10/16dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only -- no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * DisclaimerDialog text, buttons, shapes, sizes and
 * jade are untouched. TokenDriftRatchetTest does not
 * count DisclaimerDialog on this stack, so it is
 * untouched here.
 *
 * Region spacing lane (23 Dec 2026, stacked on
 * Disclaimer ea1f621): all 12 RegionSelectionScreen
 * literals (padding 6, spacedBy 4, Spacer 2; 16dp x5,
 * 10dp x3, 6/2/14/4dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only -- no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * RegionSelectionScreen logic, text, shapes, sizes
 * and jade are untouched. TokenDriftRatchetTest does
 * not count RegionSelectionScreen on this stack, so
 * it is untouched here.
 *
 * Browse spacing lane (23 Dec 2026, stacked on
 * Region bf7489e): all 13 BrowseScreen literals
 * (PaddingValues 8, spacedBy 3, padding 2; 16dp x5,
 * 8dp x4, 32dp x2, 12/14dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only -- no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * BrowseScreen logic, poster-first grid, text, shapes,
 * sizes and jade are untouched. TokenDriftRatchetTest
 * does not count BrowseScreen on this stack, so it is
 * untouched here.
 *
 * Setup spacing lane (23 Dec 2026, stacked on
 * Browse 4502972): all 13 SetupScreen literals
 * (Spacer 8, padding 3, spacedBy 2; 10/8/12dp x3,
 * 28/7/6/14dp x1) moved onto RaddTokens.Space at
 * the same pixels, no snap, scale names only -- no
 * Gutter/RailGap/SectionGap job token was borrowed.
 * The scale lacked 7 (welcome-chip vertical
 * padding), named Step7 and pinned in
 * RaddTokensTest. Player files and SetupScreen
 * logic, text, shapes, sizes and jade are
 * untouched. TokenDriftRatchetTest does not count
 * SetupScreen on this stack, so it is untouched
 * here.
 *
 * LocalFiles spacing lane (23 Dec 2026, stacked on
 * Setup 7cf2ca4): all 15 LocalFilesScreen literals
 * (spacedBy 6, padding 4, Spacer 3, PaddingValues 2;
 * 16/12dp x4, 8dp x3, 32/4dp x2) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only -- no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * LocalFilesScreen logic, text, shapes, sizes, poster
 * tile and jade are untouched. TokenDriftRatchetTest
 * does not count LocalFilesScreen on this stack, so
 * it is untouched here.
 *
 * MyList spacing lane (23 Dec 2026, stacked on
 * LocalFiles a16ba94): all 19 MyListScreen literals
 * (padding 14, spacedBy 3, PaddingValues 1, Spacer 1;
 * 16dp x10, 8/12/4/2dp x2, 6dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap, scale
 * names only -- no Gutter/RailGap/SectionGap job token
 * was borrowed, and the scale already held every
 * value, so no Step token was added. Player files and
 * MyListScreen logic, poster-first grid/rails, text,
 * shapes, sizes, height floors and jade are untouched.
 * TokenDriftRatchetTest does not count MyListScreen
 * on this stack, so it is untouched here.
 *
 * MediaBadges spacing lane (23 Dec 2026, stacked on
 * MyList 492e13b): all 9 MediaBadges literals
 * (padding 7, spacedBy 2; 8dp x3, 6/3dp x2,
 * 4/2dp x1) moved onto RaddTokens.Space at the same
 * pixels, no snap, scale names only -- no
 * Gutter/RailGap/SectionGap job token was borrowed,
 * and the scale already held every value, so no Step
 * token was added. Player files and badge logic,
 * text, shapes, sizes, height floors and jade are
 * untouched. TokenDriftRatchetTest does not count
 * MediaBadges on this stack, so it is untouched
 * here.
 *
 * QualityRungCard spacing lane (23 Dec 2026, stacked on
 * MediaBadges 64bf573): all 9 QualityRungCard literals
 * (padding 5, spacedBy 2, Spacer 2; 8/6dp x3,
 * 4/12/2dp x1) moved onto RaddTokens.Space at the same
 * pixels, no snap, scale names only -- no
 * Gutter/RailGap/SectionGap job token was borrowed,
 * and the scale already held every value, so no Step
 * token was added. Player files and rung logic, text,
 * shapes, sizes, floors, poster, Downloads percent
 * and jade are untouched. TokenDriftRatchetTest does
 * not count QualityRungCard on this stack, so it is
 * untouched here.
 *
 * CastRow spacing lane (23 Dec 2026, stacked on
 * QualityRungCard 3f369e8): all 7 CastRow literals
 * (padding 4 incl. PaddingValues 2, spacedBy 3;
 * 16/4dp x2, 12/8/2dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap,
 * scale names only -- no Gutter/RailGap/SectionGap
 * job token was borrowed, and the scale already
 * held every value, so no Step token was added.
 * Player files and cast logic, text, poster-first
 * row, avatar/card sizes, shapes and jade are
 * untouched. TokenDriftRatchetTest does not count
 * CastRow on this stack, so it is untouched here.
 *
 * AdCard spacing lane (23 Dec 2026, stacked on
 * CastRow 781ec6f): all 6 AdCard literals
 * (padding 4, spacedBy 2; 16/14/12/8/4/2dp x1)
 * moved onto RaddTokens.Space at the same pixels,
 * no snap, scale names only -- no
 * Gutter/RailGap/SectionGap job token was borrowed,
 * and the scale already held every value, so no Step
 * token was added. Player files and ad logic, text,
 * card sizes, shapes, jade and ads-off-by-default
 * panel truth are untouched. TokenDriftRatchetTest
 * does not count AdCard on this stack, so it is
 * untouched here.
 *
 * ContinueWatchingRow spacing lane (23 Dec 2026,
 * stacked on AdCard 181598e): all 6
 * ContinueWatchingRow literals (padding 5,
 * spacedBy 1; 5dp x2, 6/24/8/2dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap,
 * scale names only -- no Gutter/RailGap/SectionGap
 * job token was borrowed (24dp end padding is Xl,
 * not SectionGap). The scale lacked 5 (Continue
 * card vertical padding), named Step5 and pinned
 * in RaddTokensTest. Player files and resume/remove
 * logic, poster/thumb sizes, progress bar,
 * title/time text, shapes and jade are untouched.
 * TokenDriftRatchetTest does not count
 * ContinueWatchingRow on this stack, so it is
 * untouched here.
 *
 * PinPadDialog spacing lane (23 Dec 2026, stacked
 * on ContinueWatchingRow 2590577): all 5
 * PinPadDialog literals (spacedBy 3, padding 1,
 * Spacer 1; 12dp x2, 24/16/4dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap,
 * scale names only -- no Gutter/RailGap/SectionGap
 * job token was borrowed (24dp dialog padding is
 * Xl, not SectionGap; 12dp dot/keypad gaps are Md,
 * not RailGap). The scale already held every value,
 * so no Step token was added. PIN dots, keypad
 * targets, dialog shape, text, logic and jade are
 * untouched. TokenDriftRatchetTest does not count
 * PinPadDialog on this stack, so it is untouched
 * here.
 *
 * CatalogImage spacing lane (23 Dec 2026, stacked
 * on PinPadDialog bb14ca5): all 4 CatalogImage
 * literals (padding 3, spacedBy 1; 8dp x3, 6dp x1)
 * moved onto RaddTokens.Space at the same pixels,
 * no snap, scale names only -- no Gutter/RailGap/
 * SectionGap job token was borrowed (8dp fallback
 * padding/gap is Sm; 6dp label top padding is Xxs).
 * The scale already held every value, so no Step
 * token was added. Poster aspect/crop, mark sizes,
 * shimmer/fallback, text and jade are untouched.
 * TokenDriftRatchetTest does not count CatalogImage
 * on this stack, so it is untouched here.
 *
 * TrailerHero spacing lane (23 Dec 2026, stacked
 * on CatalogImage 8971cf4): all 4 TrailerHero
 * literals (padding 4; 64/16/12/6dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap,
 * scale names only -- no Gutter/RailGap/SectionGap
 * job token was borrowed (64dp badge top clearance
 * is Step64; 16dp badge end padding is Lg, not
 * Gutter; 12dp badge horizontal padding is Md, not
 * RailGap; 6dp badge vertical padding is Xxs).
 * The scale already held every value, so no Step
 * token was added. The 64dp play-disc .size is a
 * size, not spacing, so it stays literal and is
 * not borrowed onto a Space token. Hero
 * poster/trailer, play button, text and jade are
 * untouched. TokenDriftRatchetTest does not count
 * TrailerHero on this stack, so it is untouched
 * here.
 *
 * KidsForgotPinDialog spacing lane (23 Dec 2026,
 * stacked on TrailerHero 30159c6): both
 * KidsForgotPinDialog literals (padding 1,
 * spacedBy 1; 24/16dp x1) moved onto
 * RaddTokens.Space at the same pixels, no snap,
 * scale names only -- no Gutter/RailGap/SectionGap
 * job token was borrowed (24dp dialog padding is
 * Xl, not SectionGap; 16dp column gap is Lg, not
 * Gutter). The scale already held every value, so
 * no Step token was added. The 28dp dialog shape
 * radius is geometry, not spacing, so it stays
 * literal. Dialog, PIN/recovery logic, text, touch
 * targets and jade are untouched.
 * TokenDriftRatchetTest does not count
 * KidsForgotPinDialog on this stack, so it is
 * untouched here.
 *
 * This ratchet scans every main source: SearchScreen,
 * DetailScreen, CommonUi, VipUpgradeScreen, SeasonScreen,
 * ProfileScreen, SettingsScreen, LiveTvScreen,
 * HelpScreen, DeadLinkScreen, MaintenanceScreen,
 * WatchHistoryScreen, LanguagesScreen, DownloadsScreen,
 * DashboardScreen, SearchResultRow, ActorScreen,
 * EmbedWebViewScreen, DisclaimerDialog,
 * RegionSelectionScreen, BrowseScreen, SetupScreen,
 * LocalFilesScreen, MyListScreen, MediaBadges,
 * QualityRungCard, CastRow, AdCard,
 * ContinueWatchingRow, PinPadDialog, CatalogImage,
 * TrailerHero and KidsForgotPinDialog must stay at
 * zero raw spacing literals; everywhere else the
 * remaining count is pinned exactly at the
 * inventoried ceiling
 * (261 = other screens 0,
 * player 242 incl.
 * SubtitleOffsetSheet 16, components 1, other 17,
 * theme 1 — RaddMark's 9dp brand-row gap) so it can
 * only move down — a lane that fixes another screen
 * lowers the pin in the same commit, and any new
 * spacing literal anywhere fails. Player chrome is
 * mockup-locked and moves only with its mockup proof.
 * Search, Detail, CommonUi, VipUpgrade, Season, Profile,
 * Settings, LiveTv, Help, DeadLink, Maintenance,
 * WatchHistory, Languages, Downloads, Dashboard,
 * SearchResultRow, Actor, EmbedWebView, Disclaimer,
 * Region, Browse, Setup, LocalFiles, MyList,
 * MediaBadges, QualityRungCard, CastRow, AdCard,
 * ContinueWatchingRow, PinPadDialog, CatalogImage,
 * TrailerHero and KidsForgotPinDialog token-ref
 * floors only go up.
 *
 * Plain JUnit4, no Robolectric: reads sources from disk
 * like AlphaOpacityRatchetTest, runs anywhere a JDK +
 * junit4 exist.
 */
class SpacingPaddingRatchetTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "App/app/src/main").isDirectory) return@lazy dir
            dir = dir.parentFile
        }
        error("App/app/src/main not found above ${File("").absolutePath}")
    }

    private val spacingCall = Regex(
        """(\.padding|PaddingValues|Arrangement\.spacedBy|Spacer)\s*\("""
    )
    private val dpLiteral = Regex("""\b[0-9]+(?:\.[0-9]+)?\.dp\b""")

    /** Blank comments and strings, keeping offsets and newlines. */
    private fun stripped(text: String): String {
        val out = text.toCharArray()
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("//", i) -> {
                    while (i < text.length && text[i] != '\n') {
                        out[i] = ' '
                        i++
                    }
                }
                text.startsWith("/*", i) -> {
                    out[i] = ' '
                    out[i + 1] = ' '
                    i += 2
                    while (i < text.length && !text.startsWith("*/", i)) {
                        if (text[i] != '\n') out[i] = ' '
                        i++
                    }
                    if (i < text.length) {
                        out[i] = ' '
                        out[i + 1] = ' '
                        i += 2
                    }
                }
                text.startsWith("\"\"\"", i) -> {
                    i += 3
                    while (i < text.length && !text.startsWith("\"\"\"", i)) {
                        if (text[i] != '\n') out[i] = ' '
                        i++
                    }
                    i = minOf(i + 3, text.length)
                }
                text[i] == '"' -> {
                    i++
                    while (i < text.length && text[i] != '"' && text[i] != '\n') {
                        if (text[i] == '\\') {
                            out[i] = ' '
                            i++
                        }
                        if (i < text.length && text[i] != '\n') out[i] = ' '
                        i++
                    }
                    i++
                }
                text[i] == '\'' -> {
                    // Char literal: skip to its closing quote so a
                    // '"' inside it cannot open a string state.
                    var j = i + 1
                    if (j < text.length && text[j] == '\\') j++
                    j++
                    if (j < text.length && text[j] == '\'') {
                        for (k in i..j) out[k] = ' '
                        i = j + 1
                    } else {
                        i++
                    }
                }
                else -> i++
            }
        }
        return String(out)
    }

    /** Offsets of raw spacing literals in one source file. */
    private fun spacingLiteralOffsets(text: String): Set<Int> {
        val clean = stripped(text)
        val offsets = mutableSetOf<Int>()
        for (call in spacingCall.findAll(clean)) {
            val open = clean.indexOf('(', call.range.first)
            var depth = 0
            var i = open
            while (i < clean.length) {
                when (clean[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) break
                    }
                }
                i++
            }
            val args = clean.substring(open + 1, minOf(i, clean.length))
            for (literal in dpLiteral.findAll(args)) {
                if (literal.value == "0.dp") continue
                val offset = open + 1 + literal.range.first
                val lineStart = text.lastIndexOf('\n', offset) + 1
                val lineEnd = text.indexOf('\n', offset)
                    .let { if (it == -1) text.length else it }
                if (text.substring(lineStart, lineEnd)
                        .contains("token-exempt:")
                ) {
                    continue
                }
                offsets += offset
            }
        }
        return offsets
    }

    @Test
    fun searchDetailCommonUiVipUpgradeSeasonProfileSettingsLiveTvHelpDeadLinkMaintenanceWatchHistoryLanguagesDownloadsDashboardSearchResultRowActorEmbedWebViewDisclaimerRegionBrowseSetupLocalFilesMyListMediaBadgesQualityRungCardCastRowAdCardContinueWatchingRowPinPadDialogCatalogImageTrailerHeroAndKidsForgotPinDialogSpacingStayOnTokensAndRestOnlyShrinks() {
        val mainRoot = File(repoRoot, "App/app/src/main")
        val problems = mutableListOf<String>()
        var remaining = 0
        var searchText = ""
        var detailText = ""
        var commonUiText = ""
        var vipUpgradeText = ""
        var seasonText = ""
        var profileText = ""
        var settingsText = ""
        var liveTvText = ""
        var helpText = ""
        var deadLinkText = ""
        var maintenanceText = ""
        var watchHistoryText = ""
        var languagesText = ""
        var downloadsText = ""
        var dashboardText = ""
        var searchResultRowText = ""
        var actorText = ""
        var embedWebViewText = ""
        var disclaimerText = ""
        var regionText = ""
        var browseText = ""
        var setupText = ""
        var localFilesText = ""
        var myListText = ""
        var mediaBadgesText = ""
        var qualityRungCardText = ""
        var castRowText = ""
        var adCardText = ""
        var continueWatchingRowText = ""
        var pinPadDialogText = ""
        var catalogImageText = ""
        var trailerHeroText = ""
        var kidsForgotPinDialogText = ""
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { file ->
                val rel = file.relativeTo(repoRoot).path
                // The token file itself holds the literals by design.
                if (rel.endsWith("ui/theme/RaddTokens.kt")) return@forEach
                val text = file.readText()
                val hits = spacingLiteralOffsets(text).size
                if (rel.endsWith("/ui/screens/SearchScreen.kt") ||
                    rel.endsWith("/ui/screens/DetailScreen.kt") ||
                    rel.endsWith("/ui/components/CommonUi.kt") ||
                    rel.endsWith("/ui/screens/VipUpgradeScreen.kt") ||
                    rel.endsWith("/ui/screens/SeasonScreen.kt") ||
                    rel.endsWith("/ui/screens/ProfileScreen.kt") ||
                    rel.endsWith("/ui/screens/SettingsScreen.kt") ||
                    rel.endsWith("/ui/screens/LiveTvScreen.kt") ||
                    rel.endsWith("/ui/screens/HelpScreen.kt") ||
                    rel.endsWith("/ui/screens/DeadLinkScreen.kt") ||
                    rel.endsWith("/ui/screens/MaintenanceScreen.kt") ||
                    rel.endsWith("/ui/screens/WatchHistoryScreen.kt") ||
                    rel.endsWith("/ui/screens/LanguagesScreen.kt") ||
                    rel.endsWith("/ui/screens/DownloadsScreen.kt") ||
                    rel.endsWith("/ui/screens/DashboardScreen.kt") ||
                    rel.endsWith("/ui/screens/SearchResultRow.kt") ||
                    rel.endsWith("/ui/screens/ActorScreen.kt") ||
                    rel.endsWith("/ui/screens/EmbedWebViewScreen.kt") ||
                    rel.endsWith("/ui/screens/DisclaimerDialog.kt") ||
                    rel.endsWith("/ui/screens/RegionSelectionScreen.kt") ||
                    rel.endsWith("/ui/screens/BrowseScreen.kt") ||
                    rel.endsWith("/ui/screens/SetupScreen.kt") ||
                    rel.endsWith("/ui/screens/LocalFilesScreen.kt") ||
                    rel.endsWith("/ui/screens/MyListScreen.kt") ||
                    rel.endsWith("/ui/components/MediaBadges.kt") ||
                    rel.endsWith("/ui/components/QualityRungCard.kt") ||
                    rel.endsWith("/ui/components/CastRow.kt") ||
                    rel.endsWith("/ui/components/AdCard.kt") ||
                    rel.endsWith("/ui/components/ContinueWatchingRow.kt") ||
                    rel.endsWith("/ui/components/PinPadDialog.kt") ||
                    rel.endsWith("/ui/components/CatalogImage.kt") ||
                    rel.endsWith("/ui/components/TrailerHero.kt") ||
                    rel.endsWith("/ui/components/KidsForgotPinDialog.kt")
                ) {
                    when {
                        rel.endsWith("/ui/screens/SearchScreen.kt") ->
                            searchText = text
                        rel.endsWith("/ui/screens/DetailScreen.kt") ->
                            detailText = text
                        rel.endsWith("/ui/components/CommonUi.kt") ->
                            commonUiText = text
                        rel.endsWith("/ui/screens/VipUpgradeScreen.kt") ->
                            vipUpgradeText = text
                        rel.endsWith("/ui/screens/SeasonScreen.kt") ->
                            seasonText = text
                        rel.endsWith("/ui/screens/ProfileScreen.kt") ->
                            profileText = text
                        rel.endsWith("/ui/screens/SettingsScreen.kt") ->
                            settingsText = text
                        rel.endsWith("/ui/screens/LiveTvScreen.kt") ->
                            liveTvText = text
                        rel.endsWith("/ui/screens/HelpScreen.kt") ->
                            helpText = text
                        rel.endsWith("/ui/screens/DeadLinkScreen.kt") ->
                            deadLinkText = text
                        rel.endsWith("/ui/screens/MaintenanceScreen.kt") ->
                            maintenanceText = text
                        rel.endsWith("/ui/screens/WatchHistoryScreen.kt") ->
                            watchHistoryText = text
                        rel.endsWith("/ui/screens/LanguagesScreen.kt") ->
                            languagesText = text
                        rel.endsWith("/ui/screens/DownloadsScreen.kt") ->
                            downloadsText = text
                        rel.endsWith("/ui/screens/DashboardScreen.kt") ->
                            dashboardText = text
                        rel.endsWith("/ui/screens/SearchResultRow.kt") ->
                            searchResultRowText = text
                        rel.endsWith("/ui/screens/ActorScreen.kt") ->
                            actorText = text
                        rel.endsWith("/ui/screens/EmbedWebViewScreen.kt") ->
                            embedWebViewText = text
                        rel.endsWith("/ui/screens/DisclaimerDialog.kt") ->
                            disclaimerText = text
                        rel.endsWith("/ui/screens/RegionSelectionScreen.kt") ->
                            regionText = text
                        rel.endsWith("/ui/screens/BrowseScreen.kt") ->
                            browseText = text
                        rel.endsWith("/ui/screens/SetupScreen.kt") ->
                            setupText = text
                        rel.endsWith("/ui/screens/LocalFilesScreen.kt") ->
                            localFilesText = text
                        rel.endsWith("/ui/screens/MyListScreen.kt") ->
                            myListText = text
                        rel.endsWith("/ui/components/MediaBadges.kt") ->
                            mediaBadgesText = text
                        rel.endsWith("/ui/components/QualityRungCard.kt") ->
                            qualityRungCardText = text
                        rel.endsWith("/ui/components/CastRow.kt") ->
                            castRowText = text
                        rel.endsWith("/ui/components/AdCard.kt") ->
                            adCardText = text
                        rel.endsWith("/ui/components/ContinueWatchingRow.kt") ->
                            continueWatchingRowText = text
                        rel.endsWith("/ui/components/PinPadDialog.kt") ->
                            pinPadDialogText = text
                        rel.endsWith("/ui/components/CatalogImage.kt") ->
                            catalogImageText = text
                        rel.endsWith("/ui/components/TrailerHero.kt") ->
                            trailerHeroText = text
                        else -> kidsForgotPinDialogText = text
                    }
                    if (hits != 0) {
                        problems += "$rel: $hits raw spacing " +
                            "literals in a tokenised file — " +
                            "use RaddTokens.Space"
                    }
                } else {
                    remaining += hits
                }
            }
        // Inventoried remainder after the Search, Detail,
        // CommonUi, VipUpgrade, Season, Profile, Settings,
        // LiveTv, Help, DeadLink, Maintenance,
        // WatchHistory, Languages, Downloads, Dashboard,
        // SearchResultRow, Actor, EmbedWebView,
        // Disclaimer, Region, Browse, Setup,
        // LocalFiles, MyList, MediaBadges,
        // QualityRungCard, CastRow, AdCard,
        // ContinueWatchingRow, PinPadDialog,
        // CatalogImage, TrailerHero and
        // KidsForgotPinDialog fixes (all zero, locked
        // above): other screens 0, player 242,
        // components 1, other 17, theme 1.
        // Exact pin: new literal fails; a fixing lane lowers
        // this number in the same commit to lock the gain in.
        if (remaining != 261) {
            problems += "raw spacing literals outside " +
                "Search/Detail/CommonUi/VipUpgrade/Season/Profile/Settings/LiveTv/Help/DeadLink/Maintenance/WatchHistory/Languages/Downloads/Dashboard/SearchResultRow/Actor/EmbedWebView/Disclaimer/Region/Browse/Setup/LocalFiles/MyList/MediaBadges/QualityRungCard/CastRow/AdCard/ContinueWatchingRow/PinPadDialog/CatalogImage/TrailerHero/KidsForgotPinDialog " +
                "moved to $remaining (pinned 261) — " +
                "new literals use RaddTokens.Space; fixed " +
                "literals lower the pin"
        }
        // Floors measured at the fix: the 116 moved sites plus
        // the Space refs Search already carried (Xs 5, Sm 1,
        // Md 4, Xl 2, Gutter 3).
        val searchFloors = mapOf(
            "Micro" to 1,
            "Xs" to 24,
            "Xxs" to 7,
            "Sm" to 40,
            "Step10" to 1,
            "Md" to 24,
            "Step14" to 1,
            "Lg" to 19,
            "Step20" to 2,
            "Xl" to 7,
            "Step28" to 2,
            "Gutter" to 3,
        )
        for ((token, floor) in searchFloors) {
            val refs = searchText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "SearchScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Detail fix: the 105 moved
        // sites; Detail carried no Space refs before it.
        val detailFloors = mapOf(
            "Micro" to 2,
            "Xs" to 8,
            "Xxs" to 21,
            "Sm" to 26,
            "Step10" to 2,
            "Md" to 18,
            "Step14" to 4,
            "Lg" to 14,
            "Step20" to 2,
            "Xl" to 3,
            "Step28" to 1,
            "Step56" to 1,
            "Step64" to 3,
        )
        for ((token, floor) in detailFloors) {
            val refs = detailText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "DetailScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the CommonUi fix: the 69 moved
        // sites plus the Space refs CommonUi already carried
        // (Sm 6, Md 2, Gutter 2, Xxs 1).
        val commonUiFloors = mapOf(
            "Micro" to 2,
            "Xs" to 7,
            "Xxs" to 6,
            "Sm" to 24,
            "Md" to 12,
            "Step14" to 2,
            "Lg" to 19,
            "Xl" to 6,
            "Gutter" to 2,
        )
        for ((token, floor) in commonUiFloors) {
            val refs = commonUiText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "CommonUi dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the VipUpgrade fix: the 43 moved
        // sites; VipUpgrade carried no Space refs before it.
        val vipUpgradeFloors = mapOf(
            "Step3" to 1,
            "Xs" to 2,
            "Xxs" to 2,
            "Sm" to 14,
            "Step10" to 7,
            "Md" to 3,
            "Step14" to 3,
            "Lg" to 8,
            "Step18" to 1,
            "Step20" to 1,
            "Xxl" to 1,
        )
        for ((token, floor) in vipUpgradeFloors) {
            val refs = vipUpgradeText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "VipUpgradeScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Season fix: the 34 moved
        // sites; Season carried no Space refs before it.
        val seasonFloors = mapOf(
            "Xs" to 4,
            "Sm" to 16,
            "Step10" to 2,
            "Md" to 1,
            "Lg" to 10,
            "Xl" to 1,
        )
        for ((token, floor) in seasonFloors) {
            val refs = seasonText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "SeasonScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Profile fix: the 23 moved
        // sites; Profile carried no Space refs before it.
        val profileFloors = mapOf(
            "Micro" to 1,
            "Xs" to 1,
            "Sm" to 5,
            "Md" to 4,
            "Lg" to 9,
            "Step20" to 1,
            "Xl" to 2,
        )
        for ((token, floor) in profileFloors) {
            val refs = profileText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "ProfileScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Settings fix: the 23 moved
        // sites plus the Space refs Settings already carried
        // (Sm 30, Md 9, Xs 3, Gutter 2, Lg 2, Xl 1,
        // BottomClearance 1).
        val settingsFloors = mapOf(
            "Xs" to 4,
            "Sm" to 36,
            "Step10" to 3,
            "Md" to 14,
            "Step14" to 1,
            "Lg" to 4,
            "Step20" to 1,
            "Xl" to 3,
            "Step52" to 2,
            "Gutter" to 2,
            "BottomClearance" to 1,
        )
        for ((token, floor) in settingsFloors) {
            val refs = settingsText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "SettingsScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the LiveTv fix: the 20 moved
        // sites plus the Space refs LiveTv already carried
        // (Xs 2, Sm 2, Micro 1).
        val liveTvFloors = mapOf(
            "Micro" to 1,
            "Step3" to 1,
            "Xs" to 8,
            "Xxs" to 1,
            "Sm" to 6,
            "Step10" to 1,
            "Lg" to 6,
            "Xl" to 1,
        )
        for ((token, floor) in liveTvFloors) {
            val refs = liveTvText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "LiveTvScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Help fix: the 9 moved
        // sites plus the Space ref Help already carried
        // (Lg 1).
        val helpFloors = mapOf(
            "Xxs" to 1,
            "Sm" to 1,
            "Md" to 3,
            "Lg" to 4,
            "Step20" to 1,
        )
        for ((token, floor) in helpFloors) {
            val refs = helpText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "HelpScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the DeadLink fix: the 5 moved
        // sites; DeadLink carried no Space refs before it.
        val deadLinkFloors = mapOf(
            "Step10" to 1,
            "Lg" to 2,
            "Step20" to 1,
            "Xxl" to 1,
        )
        for ((token, floor) in deadLinkFloors) {
            val refs = deadLinkText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "DeadLinkScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Maintenance fix: the 6
        // moved sites; Maintenance carried no Space refs
        // before it.
        val maintenanceFloors = mapOf(
            "Sm" to 1,
            "Step10" to 1,
            "Lg" to 2,
            "Step20" to 1,
            "Xxl" to 1,
        )
        for ((token, floor) in maintenanceFloors) {
            val refs = maintenanceText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "MaintenanceScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the WatchHistory fix: the 6
        // moved sites; WatchHistory carried no Space refs
        // before it.
        val watchHistoryFloors = mapOf(
            "Xs" to 2,
            "Sm" to 1,
            "Md" to 2,
            "Lg" to 1,
        )
        for ((token, floor) in watchHistoryFloors) {
            val refs = watchHistoryText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "WatchHistoryScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Languages fix: the 8
        // moved sites plus the Space ref Languages already
        // carried (Lg 1, the divider inset).
        val languagesFloors = mapOf(
            "Xs" to 1,
            "Sm" to 1,
            "Md" to 2,
            "Lg" to 4,
            "Step20" to 1,
        )
        for ((token, floor) in languagesFloors) {
            val refs = languagesText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "LanguagesScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Downloads fix: the 6
        // moved sites plus the Space refs Downloads
        // already carried (Sm 9, Md 7, Micro 6, Xs 6,
        // Gutter 1, Lg 1, Xxs 1).
        val downloadsFloors = mapOf(
            "Micro" to 6,
            "Xs" to 8,
            "Xxs" to 1,
            "Sm" to 9,
            "Md" to 7,
            "Lg" to 1,
            "Step44" to 2,
            "Step48" to 2,
            "Gutter" to 1,
        )
        for ((token, floor) in downloadsFloors) {
            val refs = downloadsText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "DownloadsScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Dashboard fix: the 8
        // moved sites; Dashboard carried no Space refs
        // before it.
        val dashboardFloors = mapOf(
            "Xs" to 1,
            "Sm" to 2,
            "Md" to 1,
            "Lg" to 4,
        )
        for ((token, floor) in dashboardFloors) {
            val refs = dashboardText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "DashboardScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the SearchResultRow fix: the
        // 4 moved sites; SearchResultRow carried no Space
        // refs before it.
        val searchResultRowFloors = mapOf(
            "Xs" to 1,
            "Xxs" to 1,
            "Md" to 1,
            "Lg" to 1,
        )
        for ((token, floor) in searchResultRowFloors) {
            val refs = searchResultRowText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "SearchResultRow dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Actor fix: the 9 moved
        // sites; ActorScreen carried no Space refs before
        // it.
        val actorFloors = mapOf(
            "Xs" to 1,
            "Sm" to 3,
            "Md" to 2,
            "Lg" to 3,
        )
        for ((token, floor) in actorFloors) {
            val refs = actorText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "ActorScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the EmbedWebView fix: the 9
        // moved sites; EmbedWebViewScreen carried no Space
        // refs before it.
        val embedWebViewFloors = mapOf(
            "Xxs" to 2,
            "Sm" to 1,
            "Md" to 1,
            "Lg" to 3,
            "Step20" to 1,
            "Xxl" to 1,
        )
        for ((token, floor) in embedWebViewFloors) {
            val refs = embedWebViewText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "EmbedWebViewScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Disclaimer fix: the 11
        // moved sites; DisclaimerDialog carried no Space
        // refs before it.
        val disclaimerFloors = mapOf(
            "Sm" to 4,
            "Step10" to 1,
            "Md" to 3,
            "Step14" to 1,
            "Lg" to 1,
            "Step20" to 1,
        )
        for ((token, floor) in disclaimerFloors) {
            val refs = disclaimerText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "DisclaimerDialog dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Region fix: the 12
        // moved sites; RegionSelectionScreen carried no
        // Space refs before it.
        val regionFloors = mapOf(
            "Micro" to 1,
            "Xs" to 1,
            "Xxs" to 1,
            "Step10" to 3,
            "Step14" to 1,
            "Lg" to 5,
        )
        for ((token, floor) in regionFloors) {
            val refs = regionText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "RegionSelectionScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Browse fix: the 13
        // moved sites; BrowseScreen carried no Space
        // refs before it.
        val browseFloors = mapOf(
            "Sm" to 4,
            "Md" to 1,
            "Step14" to 1,
            "Lg" to 5,
            "Xxl" to 2,
        )
        for ((token, floor) in browseFloors) {
            val refs = browseText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "BrowseScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the Setup fix: the 13
        // moved sites; SetupScreen carried no Space
        // refs before it.
        val setupFloors = mapOf(
            "Xxs" to 1,
            "Step7" to 1,
            "Sm" to 3,
            "Step10" to 3,
            "Md" to 3,
            "Step14" to 1,
            "Step28" to 1,
        )
        for ((token, floor) in setupFloors) {
            val refs = setupText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "SetupScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the LocalFiles fix: the 15
        // moved sites; LocalFilesScreen carried no Space
        // refs before it.
        val localFilesFloors = mapOf(
            "Xs" to 2,
            "Sm" to 3,
            "Md" to 4,
            "Lg" to 4,
            "Xxl" to 2,
        )
        for ((token, floor) in localFilesFloors) {
            val refs = localFilesText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "LocalFilesScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the MyList fix: the 19
        // moved sites plus the Space refs MyListScreen
        // already carried (Sm 5, Gutter 3, Lg 2,
        // BottomClearance/RailGap/Step48 1 each).
        val myListFloors = mapOf(
            "Micro" to 2,
            "Xs" to 2,
            "Xxs" to 1,
            "Sm" to 7,
            "Md" to 2,
            "Lg" to 12,
            "Step48" to 1,
            "Gutter" to 3,
            "BottomClearance" to 1,
            "RailGap" to 1,
        )
        for ((token, floor) in myListFloors) {
            val refs = myListText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "MyListScreen dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the MediaBadges fix: the 9
        // moved sites; MediaBadges carried no Space refs
        // before it.
        val mediaBadgesFloors = mapOf(
            "Micro" to 1,
            "Step3" to 2,
            "Xs" to 1,
            "Xxs" to 2,
            "Sm" to 3,
        )
        for ((token, floor) in mediaBadgesFloors) {
            val refs = mediaBadgesText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "MediaBadges dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the QualityRungCard fix: the
        // 9 moved sites; QualityRungCard carried no Space
        // refs before it.
        val qualityRungCardFloors = mapOf(
            "Micro" to 1,
            "Xs" to 1,
            "Xxs" to 3,
            "Sm" to 3,
            "Md" to 1,
        )
        for ((token, floor) in qualityRungCardFloors) {
            val refs = qualityRungCardText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "QualityRungCard dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the CastRow fix: the 7
        // moved sites; CastRow carried no Space refs
        // before it.
        val castRowFloors = mapOf(
            "Micro" to 1,
            "Xs" to 2,
            "Sm" to 1,
            "Md" to 1,
            "Lg" to 2,
        )
        for ((token, floor) in castRowFloors) {
            val refs = castRowText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "CastRow dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the AdCard fix: the 6
        // moved sites; AdCard carried no Space refs
        // before it.
        val adCardFloors = mapOf(
            "Micro" to 1,
            "Xs" to 1,
            "Sm" to 1,
            "Md" to 1,
            "Step14" to 1,
            "Lg" to 1,
        )
        for ((token, floor) in adCardFloors) {
            val refs = adCardText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "AdCard dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the ContinueWatchingRow
        // fix: the 6 moved sites plus the Space refs
        // ContinueWatchingRow already carried (Xs 2,
        // Sm/Md/Gutter 1 each; Sm gains the moved 8dp).
        val continueWatchingRowFloors = mapOf(
            "Micro" to 1,
            "Xs" to 2,
            "Step5" to 2,
            "Xxs" to 1,
            "Sm" to 2,
            "Md" to 1,
            "Xl" to 1,
            "Gutter" to 1,
        )
        for ((token, floor) in continueWatchingRowFloors) {
            val refs = continueWatchingRowText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "ContinueWatchingRow dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the PinPadDialog fix: the
        // 5 moved sites; PinPadDialog carried no Space
        // refs before it.
        val pinPadDialogFloors = mapOf(
            "Xs" to 1,
            "Md" to 2,
            "Lg" to 1,
            "Xl" to 1,
        )
        for ((token, floor) in pinPadDialogFloors) {
            val refs = pinPadDialogText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "PinPadDialog dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the CatalogImage fix: the
        // 4 moved sites; CatalogImage carried no Space
        // refs before it.
        val catalogImageFloors = mapOf(
            "Xxs" to 1,
            "Sm" to 3,
        )
        for ((token, floor) in catalogImageFloors) {
            val refs = catalogImageText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "CatalogImage dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the TrailerHero fix: the
        // 4 moved sites; TrailerHero carried no Space
        // refs before it.
        val trailerHeroFloors = mapOf(
            "Xxs" to 1,
            "Md" to 1,
            "Lg" to 1,
            "Step64" to 1,
        )
        for ((token, floor) in trailerHeroFloors) {
            val refs = trailerHeroText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "TrailerHero dropped to $refs (floor $floor)"
            }
        }
        // Floors measured at the KidsForgotPinDialog
        // fix: the 2 moved sites; KidsForgotPinDialog
        // carried no Space refs before it.
        val kidsForgotPinDialogFloors = mapOf(
            "Lg" to 1,
            "Xl" to 1,
        )
        for ((token, floor) in kidsForgotPinDialogFloors) {
            val refs = kidsForgotPinDialogText.split("RaddTokens.Space.$token").size - 1
            if (refs < floor) {
                problems += "RaddTokens.Space.$token refs in " +
                    "KidsForgotPinDialog dropped to $refs (floor $floor)"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
