package com.raddstream.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import com.raddstream.app.ui.theme.RaddTokens

/**
 * Gemini 2027 exact-design layer (15 Dec 2026 SVGs): near-black charcoal
 * base, jade aurora glows top-left and bottom-right, a faint centre halo
 * and two hairline rings behind the hero badge. Colours are mapped to the
 * brand tokens (jade primary on charcoal) — Gemini's #2EE5A8/#2DD4BF are
 * the same jade family, so no new palette enters the app.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val jade = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(base)
            .background(
                Brush.radialGradient(
                    colors = listOf(jade.copy(alpha = RaddTokens.Alpha.AuroraGlow), jade.copy(alpha = RaddTokens.Alpha.Transparent)),
                    center = Offset(90f, 150f),
                    radius = 620f,
                ),
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(jade.copy(alpha = RaddTokens.Alpha.Glow), jade.copy(alpha = RaddTokens.Alpha.Transparent)),
                    center = Offset(950f, 1650f),
                    radius = 620f,
                ),
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(jade.copy(alpha = RaddTokens.Alpha.AuroraGlowFaint), jade.copy(alpha = RaddTokens.Alpha.Transparent)),
                    center = Offset(540f, 900f),
                    radius = 760f,
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centre = Offset(size.width / 2f, size.height * 0.18f)
            drawCircle(
                color = jade.copy(alpha = RaddTokens.Alpha.FaintArt),
                radius = size.width * 0.48f,
                center = centre,
                style = Stroke(width = 1.5f),
            )
            drawCircle(
                color = jade.copy(alpha = RaddTokens.Alpha.AuroraRingFaint),
                radius = size.width * 0.64f,
                center = centre,
                style = Stroke(width = 1.5f),
            )
        }
    }
}
