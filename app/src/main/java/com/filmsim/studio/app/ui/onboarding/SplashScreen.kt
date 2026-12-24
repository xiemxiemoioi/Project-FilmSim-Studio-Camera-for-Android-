package com.filmsim.studio.app.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.i18n.AppLanguage
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.NikonZColors
import com.filmsim.studio.app.ui.components.NikonZFullBootSplash
import com.filmsim.studio.app.ui.components.NikonZStartupEmblem
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(
    initProgress: Float,
    selectedLanguageCode: String,
    defaultLaunchMode: CameraMode,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectDefaultBody: (CameraMode) -> Unit,
    onHeavyLaunchHaptic: () -> Unit,
    onOpenChangelog: () -> Unit,
    onSplashFinished: () -> Unit
) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var showZBootIntro by remember { mutableStateOf(true) }
    var isHolding by remember { mutableStateOf(false) }
    var launchedToLangRibbon by remember { mutableStateOf(false) }
    val holdProgress = remember { Animatable(0f) }
    val glowBurst = remember { Animatable(0f) }

    // Smooth Ken Burns warm motion for the floating language ribbon backdrop
    val motionTransition = rememberInfiniteTransition(label = "warm_backdrop_pan")
    val panScale by motionTransition.animateFloat(
        initialValue = 1.04f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(16000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pan_scale"
    )
    val panShiftX by motionTransition.animateFloat(
        initialValue = -18f,
        targetValue = 18f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pan_shift_x"
    )

    // Hold-to-launch 600ms ring animation
    LaunchedEffect(isHolding) {
        if (isHolding && !launchedToLangRibbon) {
            holdProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing)
            )
            if (holdProgress.value >= 0.99f && !launchedToLangRibbon) {
                onHeavyLaunchHaptic()
                glowBurst.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
                launchedToLangRibbon = true
            }
        } else if (!launchedToLangRibbon) {
            holdProgress.animateTo(0f, tween(220))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("splash_screen")
    ) {
        // Stage 0: Iconic Nikon Z-style glowing yellow 'Z' startup animation
        AnimatedVisibility(
            visible = showZBootIntro,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(340))
        ) {
            NikonZFullBootSplash(
                subtitle = strings.nikonZBootSubtitle,
                durationMs = 1350L,
                onFinished = { showZBootIntro = false }
            )
        }

        // Stage 1: Minimal Obsidian Hold-to-Launch Screen with Nikon Z emblem accent
        AnimatedVisibility(
            visible = !showZBootIntro && !launchedToLangRibbon,
            enter = fadeIn(tween(340)),
            exit = fadeOut(tween(320))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                NikonZColors.YellowGold.copy(alpha = 0.14f + holdProgress.value * 0.30f),
                                FilmColors.BurgundyDeep.copy(alpha = 0.22f + holdProgress.value * 0.35f),
                                Color(0xFF070609),
                                Color.Black
                            )
                        )
                    )
                    .safeDrawingPadding()
            ) {
                // Minimalist Title Top + Compact Nikon Z Emblem
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    NikonZStartupEmblem(
                        animate = false,
                        size = 54.dp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "FILMSIM STUDIO",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        letterSpacing = 5.sp,
                        color = Color.White.copy(alpha = 0.94f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Z-ENGINE · NP3 COLOR STUDIO · ${(initProgress * 100).toInt()}%",
                        style = OledMonoStyle.copy(fontSize = 10.sp, letterSpacing = 1.6.sp),
                        color = NikonZColors.YellowPrimary.copy(alpha = 0.85f)
                    )
                }

                // Center Crimson Circular Hold-to-Launch Button (600ms)
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(164.dp)
                            .testTag("hold_to_launch_button")
                            .pointerInput(Unit) {
                                coroutineScope {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        isHolding = true
                                        waitForUpOrCancellation()
                                        isHolding = false
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Expanding crimson halo & 600ms progress arc
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val baseRadius = size.minDimension * 0.34f
                            val haloRadius = baseRadius + holdProgress.value * (size.minDimension * 0.16f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        FilmColors.CrimsonGlow.copy(alpha = 0.25f + holdProgress.value * 0.50f),
                                        FilmColors.Crimson.copy(alpha = 0.10f + holdProgress.value * 0.25f),
                                        Color.Transparent
                                    ),
                                    radius = haloRadius * 1.45f
                                ),
                                radius = haloRadius * 1.45f
                            )
                            // Progress sweep ring
                            drawArc(
                                color = Color.White.copy(alpha = 0.14f),
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = 3.5f)
                            )
                            if (holdProgress.value > 0.01f) {
                                drawArc(
                                    color = NikonZColors.YellowPrimary,
                                    startAngle = -90f,
                                    sweepAngle = 360f * holdProgress.value,
                                    useCenter = false,
                                    style = Stroke(width = 6f, cap = StrokeCap.Round)
                                )
                            }
                        }

                        // Inner tactile crimson shutter core
                        Box(
                            modifier = Modifier
                                .size((86 + holdProgress.value * 8).dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(FilmColors.CrimsonGlow, FilmColors.Crimson, FilmColors.CrimsonDark)
                                    )
                                )
                                .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = strings.holdToLaunch,
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Text(
                        text = if (isHolding) strings.holdingLaunch else strings.holdToLaunch,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        letterSpacing = 0.8.sp,
                        color = if (isHolding) FilmColors.CrimsonGlow else FilmColors.TextPrimary
                    )
                }

                // Bottom quick Changelog pill
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 24.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("splash_changelog_button")
                        .clip(RoundedCornerShape(20.dp))
                        .background(FilmColors.GlassSurface)
                        .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenChangelog)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = strings.changelogTitle,
                        tint = FilmColors.OledAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.changelogTitle,
                        style = OledMonoStyle.copy(fontSize = 10.sp),
                        color = FilmColors.TextSecondary
                    )
                }
            }
        }

        // Stage 2: Floating Horizontal Language Pill Ribbon + Default Body Picker over Warm Moving Photo
        AnimatedVisibility(
            visible = launchedToLangRibbon,
            enter = fadeIn(tween(380)),
            exit = fadeOut()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Warm slowly panning photograph background
                Image(
                    painter = painterResource(id = R.drawable.img_sample_film_scene_1797883708106),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = panScale
                            scaleY = panScale
                            translationX = panShiftX
                        }
                )
                // Warm amber-burgundy atmospheric scrim
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xB818080D),
                                    Color(0x88381611),
                                    Color(0xE80A080C)
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .safeDrawingPadding()
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = strings.languageGreeting,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        lineHeight = 32.sp,
                        color = Color.White,
                        modifier = Modifier.testTag("splash_greeting_live")
                    )

                    // Horizontal floating pill 12-Language selector
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("splash_language_ribbon")
                    ) {
                        items(AppLanguage.entries) { lang ->
                            val selected = lang.code == selectedLanguageCode
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ribbon_lang_${lang.code}")
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(
                                        if (selected) FilmColors.Crimson else FilmColors.GlassSurface
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) FilmColors.CrimsonGlow else FilmColors.GlassBorderStrong,
                                        shape = RoundedCornerShape(24.dp)
                                    )
                                    .clickable { onSelectLanguage(lang) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lang.nativeName,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // Default Launch Body Selector (X100VI 3:2 / X Half 2:3 / Medium Format 4:3 / XPAN 65:24)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = strings.defaultLaunchBody,
                            style = OledMonoStyle.copy(fontSize = 10.sp, letterSpacing = 1.sp),
                            color = FilmColors.OledAmber
                        )
                        val bodies = listOf(
                            CameraMode.X100VI to "X100VI (3:2)",
                            CameraMode.X_HALF to "X Half (2:3)",
                            CameraMode.MEDIUM_FORMAT to "4:3 Medium",
                            CameraMode.XPAN to "XPAN (65:24)"
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(bodies) { (mode, label) ->
                                val selected = mode == defaultLaunchMode
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("launch_body_${mode.name.lowercase()}")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) Color(0xCC3C0C15) else FilmColors.GlassSurface
                                        )
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) FilmColors.OledAmber else FilmColors.GlassBorder,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { onSelectDefaultBody(mode) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                        color = if (selected) FilmColors.OledAmber else Color.White
                                    )
                                }
                            }
                        }
                    }

                    // Launch Action Button
                    Button(
                        onClick = { scope.launch { onSplashFinished() } },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FilmColors.Crimson,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("splash_enter_studio_button")
                    ) {
                        Text(
                            text = strings.continueText,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = strings.continueText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
