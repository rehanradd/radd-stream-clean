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

/**
 * Gemini 2027 exact-design layer (15 Dec 2026 SVGs): near-black charcoal
 * base, jade aurora glows top-left and bottom-right, a faint centre halo
 * and two hairline rings behind the hero badge. Colours are mapped to the
 * brand tokens (jade primary on charcoal) — Gemini's #2EE5A8/#2DD4BF are
 * the same jade family, so no new palette enters the app.
 *
 * Lane3 Artist (23 Dec 2026): glow centres/radii are fractions of the
 * actual canvas size, like HeroCarousel's aurora. The old fixed pixel
 * offsets put the bottom-right glow off-canvas on small or low-density
 * screens, so onboarding/setup/settings lost half the family look
 * depending on the phone.
 */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val jade = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(base),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val glows = listOf(
                Triple(Offset(size.width * 0.08f, size.height * 0.08f), 0.20f, 0.62f),
                Triple(Offset(size.width * 0.88f, size.height * 0.92f), 0.16f, 0.62f),
                Triple(Offset(size.width * 0.50f, size.height * 0.50f), 0.09f, 0.76f),
            )
            glows.forEach { (centre, alpha, radiusFraction) ->
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(jade.copy(alpha = alpha), jade.copy(alpha = 0f)),
                        center = centre,
                        radius = size.maxDimension * radiusFraction,
                    ),
                )
            }
            val centre = Offset(size.width / 2f, size.height * 0.18f)
            drawCircle(
                color = jade.copy(alpha = 0.05f),
                radius = size.width * 0.48f,
                center = centre,
                style = Stroke(width = 1.5f),
            )
            drawCircle(
                color = jade.copy(alpha = 0.03f),
                radius = size.width * 0.64f,
                center = centre,
                style = Stroke(width = 1.5f),
            )
        }
    }
}
