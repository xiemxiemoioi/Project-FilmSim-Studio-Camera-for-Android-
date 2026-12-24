package com.filmsim.studio.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Iconic Nikon Z-inspired vibrant yellow "Z" startup emblem & optical lens-mount ring animation.
 */
object NikonZColors {
    val YellowBright = Color(0xFFFFEE00)
    val YellowPrimary = Color(0xFFFFD600)
    val YellowGold = Color(0xFFF2B705)
    val YellowGlow = Color(0xFFFFEA3B)
    val ObsidianMatte = Color(0xFF050507)
}

@Composable
fun NikonZStartupEmblem(
    animate: Boolean,
    size: Dp = 156.dp,
    modifier: Modifier = Modifier
) {
    val ringProgress = remember { Animatable(if (animate) 0f else 1f) }
    val traceProgress = remember { Animatable(if (animate) 0f else 1f) }
    val fillAlpha = remember { Animatable(if (animate) 0f else 1f) }
    val sheenProgress = remember { Animatable(if (animate) -0.4f else 1.4f) }

    LaunchedEffect(animate) {
        if (animate) {
            ringProgress.snapTo(0f)
            traceProgress.snapTo(0f)
            fillAlpha.snapTo(0f)
            sheenProgress.snapTo(-0.35f)

            // Phase 1 (0..380ms): Optical Z-mount bayonet ring sweep + laser trace Z path
            launch {
                ringProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            }
            traceProgress.animateTo(1f, tween(360, easing = FastOutSlowInEasing))

            // Phase 2 (360..720ms): Solid Nikon Yellow fill + diagonal metallic specular sweep
            launch {
                fillAlpha.animateTo(1f, tween(200, easing = LinearOutSlowInEasing))
            }
            sheenProgress.animateTo(1.45f, tween(360, easing = FastOutSlowInEasing))
        } else {
            ringProgress.snapTo(1f)
            traceProgress.snapTo(1f)
            fillAlpha.snapTo(1f)
            sheenProgress.snapTo(1.45f)
        }
    }

    val zFillPath = remember { Path() }
    val zTracePath = remember { Path() }
    val zSegmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(
        modifier = modifier
            .size(size)
            .testTag("nikon_z_yellow_emblem")
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val minDim = this.size.minDimension

        // 1. Warm golden radial bloom behind the Z
        val bloomAlpha = (0.14f + fillAlpha.value * 0.34f).coerceIn(0f, 0.55f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    NikonZColors.YellowGlow.copy(alpha = bloomAlpha),
                    NikonZColors.YellowGold.copy(alpha = bloomAlpha * 0.35f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = minDim * 0.58f
            ),
            radius = minDim * 0.58f,
            center = Offset(cx, cy)
        )

        // 2. Nikon Z-mount wide circular optical ring with precision ticks
        val ringR = minDim * (0.40f + 0.06f * ringProgress.value)
        if (ringProgress.value > 0.01f) {
            drawCircle(
                color = NikonZColors.YellowPrimary.copy(alpha = 0.22f * ringProgress.value),
                radius = ringR,
                center = Offset(cx, cy),
                style = Stroke(width = minDim * 0.012f)
            )
            // Sweeping golden aperture highlight arcs (top-right and bottom-left)
            drawArc(
                color = NikonZColors.YellowBright.copy(alpha = 0.85f * ringProgress.value),
                startAngle = -52f,
                sweepAngle = 78f * ringProgress.value,
                useCenter = false,
                topLeft = Offset(cx - ringR, cy - ringR),
                size = androidx.compose.ui.geometry.Size(ringR * 2f, ringR * 2f),
                style = Stroke(width = minDim * 0.020f, cap = StrokeCap.Round)
            )
            drawArc(
                color = NikonZColors.YellowGold.copy(alpha = 0.70f * ringProgress.value),
                startAngle = 128f,
                sweepAngle = 78f * ringProgress.value,
                useCenter = false,
                topLeft = Offset(cx - ringR, cy - ringR),
                size = androidx.compose.ui.geometry.Size(ringR * 2f, ringR * 2f),
                style = Stroke(width = minDim * 0.020f, cap = StrokeCap.Round)
            )
        }

        // 3. Geometric slanted Nikon Z-series silhouette polygon (reused Path for zero-GC 60 FPS)
        zFillPath.reset()
        zFillPath.apply {
            moveTo(w * 0.27f, h * 0.24f)
            lineTo(w * 0.77f, h * 0.24f)
            lineTo(w * 0.73f, h * 0.355f)
            lineTo(w * 0.435f, h * 0.655f)
            lineTo(w * 0.72f, h * 0.655f)
            lineTo(w * 0.68f, h * 0.77f)
            lineTo(w * 0.21f, h * 0.77f)
            lineTo(w * 0.25f, h * 0.655f)
            lineTo(w * 0.545f, h * 0.355f)
            lineTo(w * 0.23f, h * 0.355f)
            close()
        }

        // Centerline trace path for laser-draw animation
        zTracePath.reset()
        zTracePath.apply {
            moveTo(w * 0.25f, h * 0.295f)
            lineTo(w * 0.68f, h * 0.295f)
            lineTo(w * 0.30f, h * 0.71f)
            lineTo(w * 0.71f, h * 0.71f)
        }

        // Draw animated laser trace during Phase 1
        if (traceProgress.value > 0.01f) {
            pathMeasure.setPath(zTracePath, false)
            zSegmentPath.reset()
            pathMeasure.getSegment(0f, pathMeasure.length * traceProgress.value, zSegmentPath, true)
            val segment = zSegmentPath

            // Outer yellow glow stroke
            drawPath(
                path = segment,
                color = NikonZColors.YellowGlow.copy(alpha = 0.45f * (1f - fillAlpha.value * 0.65f)),
                style = Stroke(
                    width = minDim * 0.135f,
                    cap = StrokeCap.Square,
                    join = StrokeJoin.Miter
                )
            )
            // Crisp bright yellow core stroke
            drawPath(
                path = segment,
                color = NikonZColors.YellowBright.copy(alpha = 0.96f * (1f - fillAlpha.value * 0.5f)),
                style = Stroke(
                    width = minDim * 0.072f,
                    cap = StrokeCap.Square,
                    join = StrokeJoin.Miter
                )
            )
        }

        // Draw solid metallic Nikon Yellow Z silhouette in Phase 2
        if (fillAlpha.value > 0.01f) {
            drawPath(
                path = zFillPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        NikonZColors.YellowBright.copy(alpha = fillAlpha.value),
                        NikonZColors.YellowPrimary.copy(alpha = fillAlpha.value),
                        NikonZColors.YellowGold.copy(alpha = fillAlpha.value)
                    ),
                    start = Offset(w * 0.2f, h * 0.2f),
                    end = Offset(w * 0.8f, h * 0.82f)
                )
            )

            // Diagonal white-gold specular sweep clipped strictly inside the Z silhouette
            val sweepPos = sheenProgress.value
            if (sweepPos in -0.35f..1.45f) {
                clipPath(zFillPath) {
                    val xCenter = w * sweepPos
                    val bandW = w * 0.26f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.78f * fillAlpha.value),
                                NikonZColors.YellowBright.copy(alpha = 0.40f * fillAlpha.value),
                                Color.Transparent
                            ),
                            start = Offset(xCenter - bandW, h * 0.15f),
                            end = Offset(xCenter + bandW, h * 0.85f)
                        )
                    )
                }
            }

            // Razor thin golden rim edge
            drawPath(
                path = zFillPath,
                color = Color.White.copy(alpha = 0.35f * fillAlpha.value),
                style = Stroke(width = 1.6f, join = StrokeJoin.Miter)
            )
        }
    }
}

/**
 * Full-screen Nikon Z Yellow startup intro overlay (plays on launch, tap anywhere to skip).
 */
@Composable
fun NikonZFullBootSplash(
    subtitle: String = "Z-MOUNT COLOR ENGINE · NP3 READY",
    durationMs: Long = 1350L,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentAlpha = remember { Animatable(1f) }
    val textAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            delay(360L)
            textAlpha.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        }
        delay((durationMs - 260L).coerceAtLeast(600L))
        contentAlpha.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NikonZColors.ObsidianMatte)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            )
            .testTag("nikon_z_boot_splash"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            NikonZStartupEmblem(
                animate = true,
                size = 172.dp
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "FILMSIM STUDIO",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                letterSpacing = 6.sp,
                color = Color.White.copy(alpha = 0.92f * textAlpha.value * contentAlpha.value)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = OledMonoStyle.copy(fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold),
                color = NikonZColors.YellowPrimary.copy(alpha = 0.92f * textAlpha.value * contentAlpha.value)
            )
        }
    }
}

/**
 * Instant 60 FPS Landscape Nikon Z Launch Intro (~1.0s total):
 * - Runs immediately in sensorLandscape right over the parallel-initializing live camera viewfinder.
 * - 0..750ms: Sweeping Z-mount optical ring + crisp horizontal yellow Z emblem +
 *   "FILMSIM STUDIO • Z-MOUNT COLOR ENGINE".
 * - 750..1000ms: Subtle scale reveal (1.0 -> 1.06) + smooth 250ms cross-fade straight into live camera.
 * - Tap anywhere to skip instantly.
 */
@Composable
fun NikonZLandscapeLaunchSplash(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val overlayAlpha = remember { Animatable(1f) }
    val logoScale = remember { Animatable(0.94f) }
    val textAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // 0..750ms: Crisp landscape Z reveal + optical ring sweep + title fade-in
        launch {
            logoScale.animateTo(1.0f, tween(480, easing = FastOutSlowInEasing))
        }
        launch {
            delay(180L)
            textAlpha.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
        }
        delay(750L)

        // 750..1000ms: Subtle zoom-in + 250ms cross-fade straight into live CameraX viewfinder
        launch {
            logoScale.animateTo(1.06f, tween(250, easing = FastOutSlowInEasing))
        }
        overlayAlpha.animateTo(0f, tween(250, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer(alpha = overlayAlpha.value)
            .background(NikonZColors.ObsidianMatte)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            )
            .testTag("nikon_z_landscape_launch_splash"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer(
                scaleX = logoScale.value,
                scaleY = logoScale.value
            )
        ) {
            NikonZStartupEmblem(
                animate = true,
                size = 164.dp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "FILMSIM STUDIO • Z-MOUNT COLOR ENGINE",
                style = OledMonoStyle.copy(
                    fontSize = 11.sp,
                    letterSpacing = 2.4.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = NikonZColors.YellowPrimary.copy(alpha = 0.94f * textAlpha.value)
            )
        }
    }
}
