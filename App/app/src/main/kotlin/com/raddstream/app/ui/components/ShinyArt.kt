package com.raddstream.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp

/**
 * Owner order 24 Dec 2026: use our own AI-generated shiny game-like
 * assets wherever they fit — onboarding, Live, empty states.
 *
 * The AI asset sheet (glowing jade play orb, glass poster cards, live
 * broadcast orb, sparkles on charcoal) is the reference; the app ships
 * this Canvas redraw of it instead of the bitmap. Zero APK weight, any
 * size crisp, brand jade from the theme, no gold/chest, no text baked
 * into art. One component, three kinds, reused — never a second copy.
 */
enum class ShinyArtKind { Onboarding, Live, Empty }

@Composable
fun ShinyArt(kind: ShinyArtKind, modifier: Modifier = Modifier) {
    val jade = MaterialTheme.colorScheme.primary
    val deep = MaterialTheme.colorScheme.background
    // Premium breathing shine: glow + sparkles pulse gently; reduced-motion stays still.
    val reduceMotion = rememberReduceMotion()
    val pulse = if (reduceMotion) 0.5f else {
        val transition = rememberInfiniteTransition(label = "shinyArtPulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
            label = "shinyArtPulseValue",
        )
        value
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val centre = Offset(w / 2f, h / 2f)
        val r = minOf(w, h) / 2f

        // Aurora glow behind everything.
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(jade.copy(alpha = 0.20f + 0.16f * pulse), jade.copy(alpha = 0f)),
                center = centre,
                radius = r * (1.08f + 0.12f * pulse),
            ),
        )

        if (kind == ShinyArtKind.Onboarding) {
            // Three glass poster cards fanned behind the orb.
            listOf(-0.30f to -8f, 0f to 0f, 0.30f to 8f).forEach { (dx, deg) ->
                rotate(deg, centre) {
                    val cardW = r * 0.62f
                    val cardH = r * 1.05f
                    val left = centre.x + dx * w - cardW / 2f
                    val top = centre.y - cardH / 2f
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(lerp(jade, Color.White, 0.25f).copy(alpha = 0.55f), deep.copy(alpha = 0.9f)),
                            startY = top,
                            endY = top + cardH,
                        ),
                        topLeft = Offset(left, top),
                        size = Size(cardW, cardH),
                        cornerRadius = CornerRadius(r * 0.09f),
                    )
                    drawRoundRect(
                        color = jade.copy(alpha = 0.65f),
                        topLeft = Offset(left, top),
                        size = Size(cardW, cardH),
                        cornerRadius = CornerRadius(r * 0.09f),
                        style = Stroke(width = r * 0.022f),
                    )
                    // Aurora ribbon + moon inside the card.
                    drawCircle(
                        color = Color.White.copy(alpha = 0.75f),
                        radius = r * 0.07f,
                        center = Offset(left + cardW * 0.68f, top + cardH * 0.30f),
                    )
                    val hill = Path().apply {
                        moveTo(left, top + cardH * 0.82f)
                        quadraticTo(
                            left + cardW * 0.35f, top + cardH * 0.52f,
                            left + cardW * 0.62f, top + cardH * 0.76f,
                        )
                        quadraticTo(
                            left + cardW * 0.85f, top + cardH * 0.60f,
                            left + cardW, top + cardH * 0.80f,
                        )
                        lineTo(left + cardW, top + cardH)
                        lineTo(left, top + cardH)
                        close()
                    }
                    drawPath(hill, deep.copy(alpha = 0.75f))
                }
            }
        }

        // Glass orb: top-lit jade gradient, hairline rim, gloss crescent.
        val orbR = r * if (kind == ShinyArtKind.Onboarding) 0.52f else 0.62f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    lerp(jade, Color.White, 0.55f),
                    jade,
                    lerp(jade, Color.Black, 0.45f),
                ),
                center = Offset(centre.x - orbR * 0.35f, centre.y - orbR * 0.45f),
                radius = orbR * 1.35f,
            ),
            radius = orbR,
            center = centre,
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.55f),
            radius = orbR,
            center = centre,
            style = Stroke(width = r * 0.025f),
        )
        drawOval(
            color = Color.White.copy(alpha = 0.35f),
            topLeft = Offset(centre.x - orbR * 0.62f, centre.y - orbR * 0.88f),
            size = Size(orbR * 1.05f, orbR * 0.52f),
        )

        when (kind) {
            ShinyArtKind.Live -> {
                // Broadcast arcs above the orb + play triangle inside.
                listOf(0.95f, 1.30f).forEach { scale ->
                    drawArc(
                        color = jade,
                        startAngle = -140f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(centre.x - orbR * scale, centre.y - orbR * scale),
                        size = Size(orbR * scale * 2f, orbR * scale * 2f),
                        style = Stroke(width = r * 0.055f),
                    )
                }
                drawPlayTriangle(centre, orbR)
            }
            ShinyArtKind.Onboarding -> drawPlayTriangle(centre, orbR)
            ShinyArtKind.Empty -> {
                // Film-reel dots: a quiet promise, not a dead void.
                drawCircle(
                    color = Color.White.copy(alpha = 0.9f),
                    radius = orbR * 0.16f,
                    center = centre,
                )
                repeat(5) { i ->
                    val angle = Math.toRadians((i * 72 - 90).toDouble())
                    drawCircle(
                        color = deep.copy(alpha = 0.85f),
                        radius = orbR * 0.17f,
                        center = Offset(
                            centre.x + (orbR * 0.52f * kotlin.math.cos(angle)).toFloat(),
                            centre.y + (orbR * 0.52f * kotlin.math.sin(angle)).toFloat(),
                        ),
                    )
                }
            }
        }

        // Four-point sparkles, game-asset shine.
        listOf(
            Offset(w * 0.16f, h * 0.20f) to r * 0.16f,
            Offset(w * 0.86f, h * 0.16f) to r * 0.22f,
            Offset(w * 0.90f, h * 0.78f) to r * 0.13f,
            Offset(w * 0.10f, h * 0.84f) to r * 0.11f,
        ).forEach { (at, s) -> drawSparkle(at, s * (0.85f + 0.30f * pulse), Color.White) }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPlayTriangle(
    centre: Offset,
    orbR: Float,
) {
    val play = Path().apply {
        moveTo(centre.x - orbR * 0.30f, centre.y - orbR * 0.42f)
        lineTo(centre.x - orbR * 0.30f, centre.y + orbR * 0.42f)
        lineTo(centre.x + orbR * 0.46f, centre.y)
        close()
    }
    drawPath(play, Color.White.copy(alpha = 0.96f))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSparkle(
    at: Offset,
    s: Float,
    color: Color,
) {
    val star = Path().apply {
        moveTo(at.x, at.y - s)
        quadraticTo(at.x, at.y, at.x + s, at.y)
        quadraticTo(at.x, at.y, at.x, at.y + s)
        quadraticTo(at.x, at.y, at.x - s, at.y)
        quadraticTo(at.x, at.y, at.x, at.y - s)
        close()
    }
    drawPath(star, color.copy(alpha = 0.95f))
}
