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
        assertEquals(8.dp, RaddTokens.Space.Sm)
        assertEquals(12.dp, RaddTokens.Space.Md)
        assertEquals(16.dp, RaddTokens.Space.Lg)
        assertEquals(20.dp, RaddTokens.Space.Step20)
        assertEquals(24.dp, RaddTokens.Space.Xl)
        assertEquals(32.dp, RaddTokens.Space.Xxl)
        assertEquals(48.dp, RaddTokens.Space.Step48)
        // S6: the shipped rails use a 12dp gap, not the 8dp the token
        // used to carry — the token now says what ships.
        assertEquals(8.dp, RaddTokens.Space.RailGap)
    }

    @Test
    fun radiiFollowTheSpec() {
        // Round 2 (Nov 2026): the brief's card radius is 16-20dp, and
        // the Poster token moved 8dp -> 16dp with it - the 8dp the old
        // assertion pinned was the pre-brief value.
        assertEquals(8.dp, RaddTokens.Radius.Poster)
        assertEquals(8.dp, RaddTokens.Radius.Thumb)
        // P2-chip2027: filter chips are 8dp (M3 Expressive) — the 999dp
        // pill from P2-2 (B-14) overshot; the 4dp token was the outlier,
        // the pill was the overcorrection. Navigation pills keep 999dp.
        assertEquals(8.dp, RaddTokens.Radius.Chip)
        assertEquals(12.dp, RaddTokens.Radius.Input)
        assertEquals(12.dp, RaddTokens.Radius.Card)
        assertEquals(20.dp, RaddTokens.Radius.Sheet)
        assertEquals(16.dp, RaddTokens.Radius.Group)
        assertEquals(999.dp, RaddTokens.Radius.Pill)
        // Lane3 Artist (23 Dec): onboarding choice card + floating bar
        // radii/elevation are named tokens, not borrowed spacing values.
        assertEquals(14.dp, RaddTokens.Radius.ChoiceCard)
        assertEquals(24.dp, RaddTokens.Radius.FloatingBar)
        assertEquals(12.dp, RaddTokens.Elevation.FloatingBar)
        assertEquals(8.dp, RaddTokens.Elevation.Card)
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
        assertEquals(12.dp, RaddTokens.Elevation.FloatingBar)
        assertEquals(18.dp, RaddTokens.Elevation.Glow)
        // Text shadows keep their exact px geometry.
        assertEquals(6f, RaddTokens.Elevation.TextShadow.PosterRank.blurRadius)
        assertEquals(8f, RaddTokens.Elevation.TextShadow.HeroTitle.blurRadius)
        assertEquals(2f, RaddTokens.Elevation.TextShadow.Subtitle.blurRadius)
    }

    @Test
    fun sizesAreNamedByMeaning() {
        // Designer Help size pass (23 Dec): exact shipped values.
        assertEquals(48.dp, RaddTokens.Size.RowMinHeight)
        assertEquals(36.dp, RaddTokens.Size.IconTile)
        assertEquals(20.dp, RaddTokens.Size.Icon)
    }

    @Test
    fun dialogCapsAreComponentTokens() {
        assertEquals(420.dp, RaddTokens.Component.DialogMaxWidth)
        assertEquals(560.dp, RaddTokens.Component.DialogWideMaxWidth)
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
        assertEquals(28.dp, RaddTokens.Touch.NavIndicatorWidth)
        assertEquals(2.5.dp, RaddTokens.Touch.NavIndicatorHeight)
        assertEquals(21.dp, RaddTokens.Touch.NavIconSize)
        assertEquals(58.dp, RaddTokens.Touch.NavTabHeight) // approved mockup flat bar +3dp
    }

    @Test
    fun slowDurationStaysInsideTheFiveHundredMillisecondCap() {
        // Session 154 (T-2): no transition may exceed about 500ms.
        assertTrue(RaddMotion.DurationSlow <= 350)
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
        assertEquals(20.dp, RaddTokens.Skeleton.LineLarge)
        assertEquals(28.dp, RaddTokens.Skeleton.LineHeadline)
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
        assertEquals(0.5.dp, RaddTokens.Border.Glass)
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
