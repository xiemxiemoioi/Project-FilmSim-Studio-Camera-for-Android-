package com.filmsim.studio.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.FilmPresets
import com.filmsim.studio.app.gl.CameraGlTextureView
import com.filmsim.studio.app.gl.FilmGlEngine
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.GlassCard
import com.filmsim.studio.app.ui.components.ObsidianBokehBackdrop
import com.filmsim.studio.app.ui.components.ViewfinderReticleOverlay
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import com.filmsim.studio.app.data.GridMode
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    onFinishOnboarding: (selectedPresetId: String) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val corePresets = FilmPresets.coreNinePresets
    val pagerState = rememberPagerState(pageCount = { 3 })
    var selectedIndex by remember { mutableIntStateOf(0) }

    val glEngine = remember {
        FilmGlEngine(context = context, onCameraSurfaceTextureReady = {})
    }

    DisposableEffect(Unit) {
        onDispose {
            glEngine.release()
        }
    }

    // Sync pager swipes to the first preset of each group
    LaunchedEffect(pagerState.currentPage) {
        val groupStart = pagerState.currentPage * 3
        if (selectedIndex / 3 != pagerState.currentPage) {
            selectedIndex = groupStart
        }
    }

    val activePreset = corePresets[selectedIndex.coerceIn(0, corePresets.lastIndex)]

    // Trigger real OpenGL 380ms Diagonal Wipe whenever active preset changes!
    LaunchedEffect(activePreset.id) {
        glEngine.updatePreset(activePreset, lutData = null, animateWipe = true)
    }

    val groupTitles = listOf(
        strings.group01Title,
        strings.group02Title,
        strings.group03Title
    )

    ObsidianBokehBackdrop(animateParticles = true) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .widthIn(max = 720.dp)
                .align(Alignment.Center)
        ) {
            // Top bar with group indicators & Skip button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { idx ->
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .height(5.dp)
                                .width(if (active) 28.dp else 10.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    if (active) FilmColors.Crimson else Color.White.copy(alpha = 0.24f)
                                )
                        )
                    }
                }
                TextButton(
                    onClick = { onFinishOnboarding(activePreset.id) },
                    modifier = Modifier.testTag("onboarding_skip_button")
                ) {
                    Text(
                        text = strings.skip,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Medium,
                        color = FilmColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }

            // Live OpenGL ES 3.0 Preview Frame with Diagonal Wipe & Viewfinder Brackets
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(18.dp))
            ) {
                CameraGlTextureView(
                    engine = glEngine,
                    modifier = Modifier.fillMaxSize()
                )

                ViewfinderReticleOverlay(
                    gridMode = GridMode.OFF,
                    showCrosshair = true,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-start pulsing red dot + FILM SIM <NAME>
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(FilmColors.Obsidian.copy(alpha = 0.72f))
                        .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(20.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(FilmColors.CrimsonGlow)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "FILM SIM ${activePreset.name}",
                        style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3-Group HorizontalPager narrative cards
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth()
            ) { page ->
                val pagePresets = corePresets.subList(page * 3, page * 3 + 3)
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Text(
                            text = groupTitles[page],
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = FilmColors.CrimsonGlow
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.filmDescriptions[activePreset.taglineKey]
                                ?: pagePresets.joinToString(" · ") { it.name },
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 13.sp,
                            color = FilmColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Strip of all 9 Film Simulation thumbnails below
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("onboarding_film_strip")
            ) {
                itemsIndexed(corePresets) { idx, preset ->
                    val isSelected = idx == selectedIndex
                    Column(
                        modifier = Modifier
                            .width(78.dp)
                            .height(54.dp)
                            .testTag("onboarding_film_${preset.id}")
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) FilmColors.Crimson.copy(alpha = 0.25f) else FilmColors.GlassSurface
                            )
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                selectedIndex = idx
                                val targetPage = idx / 3
                                if (pagerState.currentPage != targetPage) {
                                    scope.launch { pagerState.animateScrollToPage(targetPage) }
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(preset.accentHex))
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = preset.name,
                            style = OledMonoStyle.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                            color = if (isSelected) Color.White else FilmColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Bottom Continue / Open Camera CTA
            Button(
                onClick = {
                    if (pagerState.currentPage < 2) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        onFinishOnboarding(activePreset.id)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = FilmColors.Crimson,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("onboarding_continue_button")
            ) {
                Text(
                    text = if (pagerState.currentPage < 2) strings.continueText else strings.startCamera,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
