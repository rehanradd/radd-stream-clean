package com.raddstream.app.ui.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RaddTokensTest — pins the benchmark §14 spec the token file promises, and
 * the Session 123 player-chrome fold that moved the HUD paints into brand
 * roles. Plain JUnit4 on the JVM: tokens are data, not composition.
 *
 * Deliberately no raw paint literals here: BrandDriftTest fails any file
 * outside Color.kt that writes one, and these assertions compare named values
 * against named values instead.
 */
class RaddTokensTest {

    @Test
    fun spacingIsTheEightPointGrid() {
        assertEquals(4.dp, RaddTokens.Space.Xs)
        // S6 (2027 Home fix): the two half-steps — 6dp hero-stack gaps
        // (D7) and 2dp hairlines — live as tokens too, never as literals.
        assertEquals(6.dp, RaddTokens.Space.Xxs)
        assertEquals(2.dp, RaddTokens.Space.Micro)
        // VipUpgrade spacing lane (stacked on CommonUi d85cc85):
        // the two values the scale lacked, same pixels.
        assertEquals(3.dp, RaddTokens.Space.Step3)
        // ContinueWatchingRow spacing lane (stacked on
        // AdCard 181598e): the Continue card vertical
        // padding the scale lacked, same pixels.
        assertEquals(5.dp, RaddTokens.Space.Step5)
        // Setup spacing lane (stacked on Browse 4502972):
        // the welcome-chip vertical padding the scale
        // lacked, same pixels.
        assertEquals(7.dp, RaddTokens.Space.Step7)
        assertEquals(8.dp, RaddTokens.Space.Sm)
        // Artist spacing lane (stacked on 0ea6c32): the three
        // half-steps SearchScreen shipped unnamed, same pixels.
        assertEquals(10.dp, RaddTokens.Space.Step10)
        assertEquals(12.dp, RaddTokens.Space.Md)
        assertEquals(14.dp, RaddTokens.Space.Step14)
        assertEquals(16.dp, RaddTokens.Space.Lg)
        assertEquals(18.dp, RaddTokens.Space.Step18)
        assertEquals(20.dp, RaddTokens.Space.Step20)
        assertEquals(24.dp, RaddTokens.Space.Xl)
        assertEquals(28.dp, RaddTokens.Space.Step28)
        assertEquals(32.dp, RaddTokens.Space.Xxl)
        // Downloads spacing lane (stacked on Languages
        // 62e27ac): the pill-row top clearance the scale
        // lacked, same pixels.
        assertEquals(44.dp, RaddTokens.Space.Step44)
        assertEquals(48.dp, RaddTokens.Space.Step48)
        // Detail spacing lane (stacked on 6707ac4): the two top
        // clearances Detail shipped unnamed, same pixels.
        assertEquals(56.dp, RaddTokens.Space.Step56)
        assertEquals(64.dp, RaddTokens.Space.Step64)
        // Settings spacing lane (stacked on Profile f0c28b0):
        // the divider indent the scale lacked, same pixels.
        assertEquals(52.dp, RaddTokens.Space.Step52)
        // S6: the shipped rails use a 12dp gap, not the 8dp the token
        // used to carry — the token now says what ships.
        assertEquals(12.dp, RaddTokens.Space.RailGap)
    }

    @Test
    fun radiiFollowTheSpec() {
        // Round 2 (Nov 2026): the brief's card radius is 16-20dp, and
        // the Poster token moved 8dp -> 16dp with it - the 8dp the old
        // assertion pinned was the pre-brief value.
        assertEquals(16.dp, RaddTokens.Radius.Poster)
        assertEquals(8.dp, RaddTokens.Radius.Thumb)
        // P2-chip2027: filter chips are 8dp (M3 Expressive) — the 999dp
        // pill from P2-2 (B-14) overshot; the 4dp token was the outlier,
        // the pill was the overcorrection. Navigation pills keep 999dp.
        assertEquals(8.dp, RaddTokens.Radius.Chip)
        assertEquals(12.dp, RaddTokens.Radius.Input)
        assertEquals(16.dp, RaddTokens.Radius.Card)
        assertEquals(20.dp, RaddTokens.Radius.Sheet)
        assertEquals(24.dp, RaddTokens.Radius.Group)
        assertEquals(999.dp, RaddTokens.Radius.Pill)
    }

    @Test
    fun alphaFamilyIsTheShippedComponentStrengths() {
        // Artist alpha/opacity lane (23 Dec 2026): the shared
        // component layer's 39 raw literals named at the same
        // pixels, poster surfaces first — poster scrim 0.55,
        // hero-pill scrim 0.56 kept separate until a visual
        // lane merges them, tint 0.18, disabled 0.38. No snap.
        assertEquals(0f, RaddTokens.Alpha.Transparent, 0.0001f)
        assertEquals(0.03f, RaddTokens.Alpha.AuroraRingFaint, 0.0001f)
        assertEquals(0.05f, RaddTokens.Alpha.FaintArt, 0.0001f)
        assertEquals(0.09f, RaddTokens.Alpha.AuroraGlowFaint, 0.0001f)
        assertEquals(0.14f, RaddTokens.Alpha.PillStroke, 0.0001f)
        assertEquals(0.16f, RaddTokens.Alpha.Glow, 0.0001f)
        assertEquals(0.18f, RaddTokens.Alpha.Tint, 0.0001f)
        assertEquals(0.20f, RaddTokens.Alpha.AuroraGlow, 0.0001f)
        assertEquals(0.22f, RaddTokens.Alpha.HeroGlow, 0.0001f)
        assertEquals(0.22f, RaddTokens.Alpha.Track, 0.0001f)
        assertEquals(0.28f, RaddTokens.Alpha.Shimmer, 0.0001f)
        assertEquals(0.30f, RaddTokens.Alpha.ShimmerHero, 0.0001f)
        assertEquals(0.35f, RaddTokens.Alpha.Soft, 0.0001f)
        assertEquals(0.38f, RaddTokens.Alpha.Disabled, 0.0001f)
        assertEquals(0.45f, RaddTokens.Alpha.GlassPlate, 0.0001f)
        assertEquals(0.5f, RaddTokens.Alpha.SkeletonBase, 0.0001f)
        assertEquals(0.55f, RaddTokens.Alpha.Scrim, 0.0001f)
        assertEquals(0.55f, RaddTokens.Alpha.FallbackMark, 0.0001f)
        assertEquals(0.56f, RaddTokens.Alpha.HeroPillScrim, 0.0001f)
        assertEquals(0.6f, RaddTokens.Alpha.KeyFill, 0.0001f)
        assertEquals(0.6f, RaddTokens.Alpha.TextShadowPoster, 0.0001f)
        assertEquals(0.65f, RaddTokens.Alpha.TextShadowHero, 0.0001f)
        assertEquals(0.85f, RaddTokens.Alpha.Plate, 0.0001f)
        assertEquals(0.85f, RaddTokens.Alpha.InactiveDot, 0.0001f)
        assertEquals(1f, RaddTokens.Alpha.Opaque, 0.0001f)
        // Bounded non-player screens (Settings/Detail/
        // VipUpgrade, stacked on the component fix): the
        // 0.10-0.16 tint ladder and job strengths named at
        // the same pixels, no snap.
        assertEquals(0.06f, RaddTokens.Alpha.GlassFill, 0.0001f)
        assertEquals(0.10f, RaddTokens.Alpha.TintFaint, 0.0001f)
        assertEquals(0.12f, RaddTokens.Alpha.TintSoft, 0.0001f)
        assertEquals(0.13f, RaddTokens.Alpha.TintTile, 0.0001f)
        assertEquals(0.14f, RaddTokens.Alpha.TintMedium, 0.0001f)
        assertEquals(0.16f, RaddTokens.Alpha.TintStrong, 0.0001f)
        assertEquals(0.4f, RaddTokens.Alpha.NoticeSoft, 0.0001f)
        assertEquals(0.45f, RaddTokens.Alpha.Veil, 0.0001f)
        assertEquals(0.45f, RaddTokens.Alpha.Paused, 0.0001f)
        assertEquals(0.5f, RaddTokens.Alpha.NoticeStrong, 0.0001f)
        assertEquals(0.55f, RaddTokens.Alpha.TileSurface, 0.0001f)
        assertEquals(0.55f, RaddTokens.Alpha.Dimmed, 0.0001f)
        assertEquals(0.6f, RaddTokens.Alpha.DividerSoft, 0.0001f)
        assertEquals(0.6f, RaddTokens.Alpha.AccentBorder, 0.0001f)
        assertEquals(0.65f, RaddTokens.Alpha.DisabledContent, 0.0001f)
        assertEquals(0.82f, RaddTokens.Alpha.GroupSurface, 0.0001f)
        assertEquals(0.92f, RaddTokens.Alpha.HeroFadeEnd, 0.0001f)
        assertEquals(0.92f, RaddTokens.Alpha.MetaText, 0.0001f)
        assertEquals(0.94f, RaddTokens.Alpha.FadeNearSolid, 0.0001f)
        // Small non-player screens (stacked on 2d4c769):
        // LiveTv/Disclaimer/Search/Actor/Profile/Region/
        // Setup/Home/MyList/Season job strengths named at
        // the same pixels, no snap.
        assertEquals(0.07f, RaddTokens.Alpha.HaloFaint, 0.0001f)
        assertEquals(0.20f, RaddTokens.Alpha.LiveGlow, 0.0001f)
        assertEquals(0.28f, RaddTokens.Alpha.DialogRim, 0.0001f)
        assertEquals(0.4f, RaddTokens.Alpha.DragHandle, 0.0001f)
        assertEquals(0.4f, RaddTokens.Alpha.MarkRing, 0.0001f)
        assertEquals(0.5f, RaddTokens.Alpha.HalfDim, 0.0001f)
        assertEquals(0.55f, RaddTokens.Alpha.PortraitRing, 0.0001f)
        assertEquals(0.6f, RaddTokens.Alpha.DeadDim, 0.0001f)
        assertEquals(0.92f, RaddTokens.Alpha.LogoPlate, 0.0001f)
        assertEquals(0.96f, RaddTokens.Alpha.DialogSurface, 0.0001f)
        // Theme paints (stacked on 04c1d9a): Color.kt's 9
        // named paints + RaddMark outer ring, paint-vs-token
        // decided for token at the same pixels, no snap.
        assertEquals(0.35f, RaddTokens.Alpha.OnVideoPillFill, 0.0001f)
        assertEquals(0.4f, RaddTokens.Alpha.KeepChip, 0.0001f)
        assertEquals(0.55f, RaddTokens.Alpha.OnVideoChipFill, 0.0001f)
        assertEquals(0.6f, RaddTokens.Alpha.OnVideoFaintText, 0.0001f)
        assertEquals(0.62f, RaddTokens.Alpha.MarkOuterRing, 0.0001f)
        assertEquals(0.8f, RaddTokens.Alpha.NarrationPlate, 0.0001f)
        assertEquals(0.85f, RaddTokens.Alpha.OnVideoMutedText, 0.0001f)
        assertEquals(0.9f, RaddTokens.Alpha.PlayerSnackbarPlate, 0.0001f)
        // Other 6 (stacked on 0ee1592): PlayerGlass spec
        // and NavGraph rim/indicator at the same pixels,
        // solid glass arms reusing Opaque/Transparent.
        assertEquals(0.10f, RaddTokens.Alpha.NavBarRim, 0.0001f)
        assertEquals(0.16f, RaddTokens.Alpha.NavIndicatorFill, 0.0001f)
        assertEquals(0.18f, RaddTokens.Alpha.PlayerGlassBorder, 0.0001f)
        assertEquals(0.55f, RaddTokens.Alpha.PlayerGlassTint, 0.0001f)
    }

    @Test
    fun elevationScaleIsTheShippedLiftFamily() {
        // Artist lane (23 Dec 2026): the scale the screens
        // actually shipped, named. The old aspirational
        // Card 8 / Sheet 16 / Dialog 24 was read by no screen;
        // dialogs lift 6dp, the bottom bar shadowed at the
        // borrowed Space.Md 12dp, the Live TV glow at 18dp.
        assertEquals(0.dp, RaddTokens.Elevation.None)
        assertEquals(2.dp, RaddTokens.Elevation.Selected)
        assertEquals(4.dp, RaddTokens.Elevation.Raised)
        assertEquals(6.dp, RaddTokens.Elevation.Dialog)
        assertEquals(8.dp, RaddTokens.Elevation.Card)
        assertEquals(12.dp, RaddTokens.Elevation.BottomBar)
        assertEquals(18.dp, RaddTokens.Elevation.Glow)
        // Text shadows keep their exact px geometry.
        assertEquals(6f, RaddTokens.Elevation.TextShadow.PosterRank.blurRadius)
        assertEquals(8f, RaddTokens.Elevation.TextShadow.HeroTitle.blurRadius)
        assertEquals(2f, RaddTokens.Elevation.TextShadow.Subtitle.blurRadius)
    }

    @Test
    fun motionKeepsOnlyThePressScale() {
        // Session 154 (T-1): the duration/easing/spring duplicates were
        // deleted — they were unused and their values did not match the
        // skill. The live motion system is RaddMotion (Theme.kt); only
        // PressScale survives here.
        assertEquals(0.97f, RaddTokens.Motion.PressScale, 0.001f)
    }

    @Test
    fun navIndicatorKeepsTheExpressivePillSizes() {
        // Density-nav (2026-11-15): the 56x32dp pill and 64dp tab are the
        // M3 Expressive sizes. The Session 154 (N-2) pin (64x48 pill, 80dp
        // tab) is superseded: it treated the pill as the touch target, but
        // the pill is visual only — the TAB is the touch target (64dp,
        // above the 48dp floor, pinned by BottomNavTouchTargetTest). Visual
        // size is not touch size; a 32dp-tall pill inside a 64dp tab is a
        // 64dp target.
        // H3 (2027 Home fix): the pill is 64x32dp now — the brief's 64x32
        // spring pill (was 56dp). The tab stays 64dp.
        assertEquals(64.dp, RaddTokens.Touch.NavIndicatorWidth)
        assertEquals(32.dp, RaddTokens.Touch.NavIndicatorHeight)
        assertEquals(64.dp, RaddTokens.Touch.NavTabHeight)
    }

    @Test
    fun slowDurationStaysInsideTheFiveHundredMillisecondCap() {
        // Session 154 (T-2): no transition may exceed about 500ms.
        assertTrue(RaddMotion.DurationSlow <= 500)
    }

    @Test
    fun iconScaleIsTheOneGlyphFamily() {
        // Artist lane (23 Dec 2026): the scale the four main screens
        // actually shipped, named. 22dp was the orphan (Detail Play +
        // episode download) and snapped to Standard; Search's 40dp
        // empty glyph snapped to Empty beside Downloads' 32dp.
        assertEquals(14.dp, RaddTokens.Icon.Micro)
        assertEquals(16.dp, RaddTokens.Icon.Sm)
        assertEquals(18.dp, RaddTokens.Icon.Md)
        assertEquals(20.dp, RaddTokens.Icon.Lg)
        assertEquals(24.dp, RaddTokens.Icon.Standard)
        assertEquals(32.dp, RaddTokens.Icon.Empty)
        assertEquals(48.dp, RaddTokens.Icon.Hero)
    }

    @Test
    fun spinnerScaleIsTheOneRingFamily() {
        // Artist lane (23 Dec 2026): the ring sizes the app actually
        // shipped, named. Detail's 16dp preparing ring snapped to
        // Inline beside its own 18dp downloading ring; the four bare
        // Material-default page waits and the player's Touch.MinTarget
        // ring both read Page now.
        assertEquals(18.dp, RaddTokens.Spinner.Inline)
        assertEquals(20.dp, RaddTokens.Spinner.Primary)
        assertEquals(24.dp, RaddTokens.Spinner.Standard)
        assertEquals(28.dp, RaddTokens.Spinner.Pull)
        assertEquals(32.dp, RaddTokens.Spinner.Append)
        assertEquals(48.dp, RaddTokens.Spinner.Page)
        assertEquals(2.dp, RaddTokens.Spinner.StrokeInline)
        assertEquals(2.5.dp, RaddTokens.Spinner.StrokeEmphasis)
        assertEquals(3.dp, RaddTokens.Spinner.StrokeLarge)
    }

    @Test
    fun progressBarThicknessFamilyIsPinned() {
        // Artist linear-bar lane: thickness follows the surface, and
        // the download percent line is the one clear thick bar —
        // Downloads, the Detail rung and the skeleton all read it.
        assertEquals(3.dp, RaddTokens.ProgressBar.Poster)
        assertEquals(4.dp, RaddTokens.ProgressBar.Standard)
        assertEquals(6.dp, RaddTokens.ProgressBar.Card)
        assertEquals(8.dp, RaddTokens.ProgressBar.Download)
    }

    @Test
    fun dividerAndSkeletonFamiliesArePinned() {
        // Artist skeleton/divider lane: one hairline rule line
        // (Settings' explicit 1dp, the other eight dividers'
        // implicit Material default made explicit), and skeleton
        // text bars on the type scale's own line heights.
        assertEquals(1.dp, RaddTokens.Divider.Hairline)
        assertEquals(16.dp, RaddTokens.Skeleton.LineSmall)
        assertEquals(20.dp, RaddTokens.Skeleton.LineMedium)
        assertEquals(24.dp, RaddTokens.Skeleton.LineLarge)
        assertEquals(36.dp, RaddTokens.Skeleton.LineHeadline)
        assertEquals(
            androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
            RaddTokens.Skeleton.BarShape,
        )
    }

    @Test
    fun borderStrokeFamilyIsPinned() {
        // Artist border/stroke lane: width follows the state —
        // hairline default, selected step, emphasis for focus /
        // selected plan, fine for the hero canvas stroke. Same
        // pixels as the literals they replaced; no snap.
        assertEquals(0.75.dp, RaddTokens.Border.Fine)
        assertEquals(1.dp, RaddTokens.Border.Hairline)
        assertEquals(1.5.dp, RaddTokens.Border.Selected)
        assertEquals(2.dp, RaddTokens.Border.Emphasis)
    }

    @Test
    fun touchTargetIsFortyEight() {
        assertEquals(48.dp, RaddTokens.Touch.MinTarget)
        assertEquals(8.dp, RaddTokens.Touch.MinGap)
    }

    @Test
    fun semanticColoursAreTheBrandRoles() {
        assertEquals(RaddCurrent500, RaddTokens.Color.Action)
        assertEquals(RaddCoral400, RaddTokens.Color.Favourite)
        assertEquals(RaddTideIndigo, RaddTokens.Color.Download)
        assertEquals(RaddSignalGold, RaddTokens.Color.Signal)
        assertEquals(RaddSuccess, RaddTokens.Color.Success)
        assertEquals(RaddDanger, RaddTokens.Color.Danger)
        assertEquals(RaddWarning, RaddTokens.Color.Warning)
    }

    @Test
    fun playerChromeFoldKeepsThePlatesOnTheInkRamp() {
        assertEquals(RaddInk900, RaddPlayerStage)
        assertEquals(RaddInk850, RaddPlayerSheet)
        assertEquals(RaddInk800, RaddPlayerDialog)
        assertEquals(RaddSuccess, RaddNarrationCheck)
        assertEquals(RaddInk800.copy(alpha = 0.8f), RaddNarrationPlate)
        assertEquals(RaddInk800.copy(alpha = 0.9f), RaddPlayerSnackbarPlate)
    }

    @Test
    fun keepChipStatesAreMeaningColoursAtFortyPercent() {
        assertEquals(RaddSuccess.copy(alpha = 0.4f), RaddKeepStored)
        assertEquals(RaddDanger.copy(alpha = 0.4f), RaddKeepBlocked)
        assertEquals(RaddTideIndigo.copy(alpha = 0.4f), RaddKeepKeeping)
    }

    @Test
    fun typeAliasesAreTheShippedScale() {
        assertEquals(RaddTypography.displayLarge, RaddTokens.Type.Display)
        assertEquals(RaddTypography.headlineMedium, RaddTokens.Type.Headline)
        assertEquals(RaddTypography.titleMedium, RaddTokens.Type.Title)
        assertEquals(RaddTypography.bodyMedium, RaddTokens.Type.Body)
        assertEquals(RaddTypography.bodySmall, RaddTokens.Type.BodySmall)
        assertEquals(RaddTypography.labelSmall, RaddTokens.Type.Caption)
    }
}
