package com.filmsim.studio.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.filmsim.studio.app.ui.theme.FilmColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class BokehParticle(
    val baseX: Float,
    val baseY: Float,
    val radiusFraction: Float,
    val speedX: Float,
    val speedY: Float,
    val phase: Float,
    val isCrimson: Boolean,
    val alpha: Float
)

@Composable
fun ObsidianBokehBackdrop(
    modifier: Modifier = Modifier,
    animateParticles: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val particles = remember {
        val rng = Random(20261221)
        List(35) { idx ->
            BokehParticle(
                baseX = rng.nextFloat(),
                baseY = rng.nextFloat(),
                radiusFraction = 0.004f + rng.nextFloat() * 0.015f,
                speedX = (rng.nextFloat() - 0.5f) * 0.06f,
                speedY = -0.02f - rng.nextFloat() * 0.045f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                isCrimson = idx % 3 != 0,
                alpha = 0.09f + rng.nextFloat() * 0.24f
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(FilmColors.Obsidian)
    ) {
        if (animateParticles) {
            val infiniteTransition = rememberInfiniteTransition(label = "bokeh_drift")
            val progress by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 18000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "bokeh_progress"
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val radial = Brush.radialGradient(
                    colors = listOf(
                        FilmColors.BurgundyDeep,
                        FilmColors.BurgundyMid,
                        FilmColors.Obsidian
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.36f),
                    radius = maxOf(size.width, size.height) * 0.82f
                )
                drawRect(brush = radial)

                val minDim = minOf(size.width, size.height)
                particles.forEach { p ->
                    val xNorm = (p.baseX + progress * p.speedX + sin(progress * 2f * PI.toFloat() + p.phase) * 0.02f)
                        .let { ((it % 1f) + 1f) % 1f }
                    val yNorm = (p.baseY + progress * p.speedY)
                        .let { ((it % 1f) + 1f) % 1f }
                    val pulse = 0.72f + 0.28f * cos(progress * 4f * PI.toFloat() + p.phase)
                    val radius = (minDim * p.radiusFraction).coerceIn(2.5f, 22f)
                    val center = Offset(xNorm * size.width, yNorm * size.height)
                    val baseColor = if (p.isCrimson) FilmColors.CrimsonGlow else Color.White
                    val effectiveAlpha = (p.alpha * pulse).coerceIn(0.03f, 0.36f)

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                baseColor.copy(alpha = effectiveAlpha),
                                baseColor.copy(alpha = effectiveAlpha * 0.35f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radius * 1.8f
                        ),
                        radius = radius * 1.8f,
                        center = center
                    )
                }
            }
        } else {
            // GPU-saving static dark radial surface when live camera OpenGL is active
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            FilmColors.BurgundyDeep.copy(alpha = 0.55f),
                            FilmColors.Obsidian
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = maxOf(size.width, size.height) * 0.85f
                    )
                )
            }
        }

        content()
    }
}
