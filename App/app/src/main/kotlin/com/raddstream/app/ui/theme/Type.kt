package com.raddstream.app.ui.theme

import android.os.Build
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.raddstream.app.R
import com.raddstream.app.brand.Brand
import kotlin.math.round

// ═════════════════════════════════════════════════════════════════════════════
//  RADD STREAM TYPOGRAPHY — "CURRENT" TYPE SYSTEM                     v2.0
// ═════════════════════════════════════════════════════════════════════════════
//  TYPEFACE DIRECTION
//  One clean sans everywhere (owner Muse-app example, 23 Dec 2026):
//  Inter (SIL OFL 1.1, res/font/inter_variable.ttf) for display, body,
//  buttons and metadata. Hierarchy comes from size/weight/colour, not a
//  second display face shouting over posters.
//  The two vals below point at the bundled files. The brand keys
//  `typography.display_family` / `typography.text_family` no longer select a
//  face (they used to pick a platform family before the fonts were bundled);
//  the scale key still works — see RaddTypeScale below.
//
//  SMALL-PHONE RULES (min ~360×640dp, 1080p LCD, finger-smudged):
//   • Minimum rendered text on any surface: 11sp (labelSmall), used only for
//     badges/pills, never for more than one short line.
//   • Line heights are ≥1.4× font size for every body role — tighter lines
//     collapse on cheap panels when text wraps over poster-pilled metadata.
//   • Positive letter-spacing on anything ≤14sp (0.2–0.5sp), negative only
//     ≥26sp. This is the opposite of print convention and is deliberate:
//     small screens need air between glyphs, big screens need rhythm.
//   • Weights do the hierarchy work, not tiny size deltas: 400 body,
//     500 emphasis, 600 titles, 700 hero — a 200-weight range that survives
//     fallback-to-Roboto and still holds up with the bundled pair later.
// ═════════════════════════════════════════════════════════════════════════════

/**
 * The one bundled face: Inter (variable, SIL OFL 1.1),
 * res/font/inter_variable.ttf.
 *
 * A variable file registered once is only its default Regular instance:
 * Medium/SemiBold/Bold/ExtraBold then collapse or synthesize instead of
 * using Inter's real wght axis, flattening the hierarchy (the dull look).
 * Register every weight the app actually requests (400-800) as its own
 * Font entry pointing at the same file with FontVariation.weight set.
 * Variable axes need API 26+; API 24-25 keep the previous single Regular
 * entry as an honest fallback rather than pretending the axis applied.
 */
@OptIn(ExperimentalTextApi::class)
val RaddTextFamily: FontFamily =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        FontFamily(
            listOf(
                FontWeight.Normal,
                FontWeight.Medium,
                FontWeight.SemiBold,
                FontWeight.Bold,
                FontWeight.ExtraBold,
            ).map { weight ->
                Font(
                    resId = R.font.inter_variable,
                    weight = weight,
                    variationSettings = FontVariation.Settings(
                        FontVariation.weight(weight.weight),
                    ),
                )
            },
        )
    } else {
        FontFamily(Font(R.font.inter_variable))
    }

/** Display uses the same clean sans; weight/size carry hierarchy. */
val RaddDisplayFamily: FontFamily = RaddTextFamily

/**
 * Brand text multiplier from `typography.scale` — one number in brand.properties
 * grows or shrinks the whole type ramp for the target device class.
 */
val RaddTypeScale: Float = Brand.typeScale

/** Brand-scaled font size: the only sanctioned way to write an sp size here. */
fun brandSp(value: Number): TextUnit {
    val scaled = value.toFloat() * RaddTypeScale
    val rounded = if (scaled % 1f == 0f) scaled else round(scaled * 100f) / 100f
    return rounded.sp
}

// ── Numeric / tabular styles ────────────────────────────────────────────────
// File sizes, bitrates, page counts, latency ms — anything a user compares
// row-to-row. tnum pins digit widths so "1.4 GB" and "9.7 GB" share a column;
// letterSpacing 0 and a slightly heavier weight keep table rows scannable.

/** Sizes, bitrates, timestamps in tables and release rows. */
val RaddNumeric = TextStyle(
    fontFamily = RaddTextFamily,
    fontWeight = FontWeight.Medium,
    fontSize = brandSp(13),
    lineHeight = brandSp(18),
    letterSpacing = brandSp(0),
    fontFeatureSettings = "tnum",
)

/** Larger stat readouts (server diagnostics card). */
val RaddStatNumeric = TextStyle(
    fontFamily = RaddTextFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = brandSp(18),
    lineHeight = brandSp(24),
    letterSpacing = brandSp(-0.2),
    fontFeatureSettings = "tnum",
)

// ── The scale ───────────────────────────────────────────────────────────────
// Mobile app scale (owner, 23 Dec 2026): Netflix/Muse phone size, not
// website/computer size. Poster/photo carries the screen; text is small
// support. Display only for hero art, headline for screen/section,
// title for cards, body 13-15, metadata 11-12. Emphasized variants (same size, heavier
// weight) live in [RaddEmphasized] for hero titles, section heads and
// card-title spotlights.

val RaddTypography = Typography(
    // Display — hero/detail titles only, always on a scrim or solid ink.
    displayLarge = TextStyle(
        fontFamily = RaddDisplayFamily, fontWeight = FontWeight.Bold,
        fontSize = brandSp(40), lineHeight = brandSp(46), letterSpacing = brandSp(-0.5),
    ),
    displayMedium = TextStyle(
        fontFamily = RaddDisplayFamily, fontWeight = FontWeight.Bold,
        fontSize = brandSp(32), lineHeight = brandSp(38), letterSpacing = brandSp(-0.4),
    ),
    displaySmall = TextStyle(
        fontFamily = RaddDisplayFamily, fontWeight = FontWeight.SemiBold,
        fontSize = brandSp(28), lineHeight = brandSp(34), letterSpacing = brandSp(-0.2),
    ),

    // Headline — screen titles, section heads.
    headlineLarge = TextStyle(
        fontFamily = RaddDisplayFamily, fontWeight = FontWeight.SemiBold,
        fontSize = brandSp(24), lineHeight = brandSp(30), letterSpacing = brandSp(0),
    ),
    headlineMedium = TextStyle(
        fontFamily = RaddDisplayFamily, fontWeight = FontWeight.SemiBold,
        fontSize = brandSp(22), lineHeight = brandSp(28), letterSpacing = brandSp(0.1),
    ),
    headlineSmall = TextStyle(
        fontFamily = RaddDisplayFamily, fontWeight = FontWeight.Medium,
        fontSize = brandSp(20), lineHeight = brandSp(26), letterSpacing = brandSp(0.1),
    ),

    // Title — card titles, nav labels, list primaries.
    titleLarge = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Medium,
        fontSize = brandSp(17), lineHeight = brandSp(22), letterSpacing = brandSp(0.1),
    ),
    titleMedium = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Medium,
        fontSize = brandSp(15), lineHeight = brandSp(20), letterSpacing = brandSp(0.1),
    ),
    titleSmall = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Medium,
        fontSize = brandSp(13), lineHeight = brandSp(18), letterSpacing = brandSp(0.1),
    ),

    // Body — synopsis, messages, list secundaries.
    bodyLarge = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Normal,
        fontSize = brandSp(15), lineHeight = brandSp(21), letterSpacing = brandSp(0.2),
    ),
    bodyMedium = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Normal,
        fontSize = brandSp(13), lineHeight = brandSp(18), letterSpacing = brandSp(0.2),
    ),
    bodySmall = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Normal,
        fontSize = brandSp(12), lineHeight = brandSp(16), letterSpacing = brandSp(0.3),
    ),

    // Label — chips, badges, buttons, metadata. All ≥4.5:1 by role pairing.
    labelLarge = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Medium,
        fontSize = brandSp(13), lineHeight = brandSp(18), letterSpacing = brandSp(0.1),
    ),
    labelMedium = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Medium,
        fontSize = brandSp(11), lineHeight = brandSp(15), letterSpacing = brandSp(0.3),
    ),
    labelSmall = TextStyle(
        fontFamily = RaddTextFamily, fontWeight = FontWeight.Medium,
        fontSize = brandSp(11), lineHeight = brandSp(14), letterSpacing = brandSp(0.3),
    ),
)

/**
 * Emphasized styles — the M3 Expressive spotlight set: same size and line
 * height as the baseline role, one weight heavier (500 becomes 700). Use
 * these where the eye should land first and nowhere else: the hero title,
 * a section head, a card title, a hero number. Never as a replacement for
 * the baseline role in body copy.
 */
object RaddEmphasized {
    /** Hero titles (HeroCarousel, detail hero). */
    val displaySmall: TextStyle = RaddTypography.displaySmall.copy(fontWeight = FontWeight.Bold)

    /** Screen titles that need to shout (Setup wordmark is headlineSmall). */
    val headlineMedium: TextStyle = RaddTypography.headlineMedium.copy(fontWeight = FontWeight.Bold)

    /** Section heads (SectionHeader) and season banners. */
    val titleLarge: TextStyle = RaddTypography.titleLarge.copy(fontWeight = FontWeight.Bold)

    /** Card titles and rail-tile spotlights. */
    val titleMedium: TextStyle = RaddTypography.titleMedium.copy(fontWeight = FontWeight.Bold)
}
