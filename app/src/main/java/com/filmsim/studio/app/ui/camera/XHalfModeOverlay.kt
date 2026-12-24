package com.filmsim.studio.app.ui.camera

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.MediaCaptureType
import com.filmsim.studio.app.gl.FilmGlEngine
import com.filmsim.studio.app.gl.LiveCameraViewport
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.DpadJogWheelShutter
import com.filmsim.studio.app.ui.components.OledSubDisplay
import com.filmsim.studio.app.ui.components.PhotoVideoSwitchPill
import com.filmsim.studio.app.ui.components.TactileRoundButton
import com.filmsim.studio.app.ui.components.VerticalEvSlider
import com.filmsim.studio.app.ui.components.VideoRecordingHudPill
import com.filmsim.studio.app.ui.components.ViewfinderReticleOverlay
import com.filmsim.studio.app.ui.components.brushedAluminumSurface
import com.filmsim.studio.app.ui.components.matteLeatherSurface
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun XHalfModeOverlay(
    state: FilmSimUiState,
    glEngine: FilmGlEngine,
    onSelectMode: (CameraMode) -> Unit,
    onSelectMediaType: (MediaCaptureType) -> Unit,
    onEvChanged: (Float) -> Unit,
    onStepPreset: (Int) -> Unit,
    onOpenReloadRoll: () -> Unit,
    onSwitchCamera: () -> Unit,
    onCycleGrid: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenQuick: () -> Unit,
    onShutter: () -> Unit
) {
    val strings = LocalAppStrings.current
    val quartzDateText = remember {
        SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
    }
    val rollCounterFormatted = remember(state.settings.rollShotCount, state.settings.rollCapacity) {
        String.format(Locale.US, "%02d / %d", state.settings.rollShotCount, state.settings.rollCapacity)
    }
    val winderOffset by animateFloatAsState(
        targetValue = state.winderRotationCount * 16f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f),
        label = "film_winder_advance"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("mode_xhalf_root")
    ) {
        // Brushed aluminum top deck with animated film-advance winder roller on top-right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .brushedAluminumSurface()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "FILMSIM X HALF",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 1.4.sp,
                    color = Color(0xFF232529),
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "2:3",
                    style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = FilmColors.Crimson
                )
            }

            ModeSwitcherStrip(
                activeMode = state.settings.activeCameraMode,
                onSelectMode = onSelectMode,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 6.dp)
            )

            // Animated top-right Film Advance Winder Roller
            FilmAdvanceWinderRoller(
                phase = winderOffset,
                modifier = Modifier
                    .width(70.dp)
                    .height(26.dp)
                    .testTag("xhalf_film_winder")
            )
        }

        // Main X Half Body: Left Vertical EV Slider | Center 2:3 Half-Frame LiveCameraViewport | 4 Buttons + Right Grip
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .matteLeatherSurface()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Vertical EV Slider (Sun top / Moon bottom)
            VerticalEvSlider(
                evValue = state.settings.evOffset.coerceIn(-2f, 2f),
                onEvChanged = onEvChanged,
                modifier = Modifier.padding(end = 10.dp)
            )

            // Center 2:3 Vertical Half-Frame Live Viewfinder (TextureView sits directly on top of body, never covered!)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                LiveCameraViewport(
                    engine = glEngine,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(2f / 3f, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(10.dp))
                        .border(2.dp, FilmColors.AluminumDark.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                        .testTag("xhalf_live_viewport")
                ) {
                    // Transparent reticle & analog badges above TextureView
                    ViewfinderReticleOverlay(
                        gridMode = state.settings.gridMode,
                        showCrosshair = false
                    )

                    // Top-left HALF-FRAME badge
                    Text(
                        text = "HALF-FRAME",
                        style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(FilmColors.Obsidian.copy(alpha = 0.72f))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )

                    // Top-right tappable Roll Counter (01 / 72 -> reload roll dialog)
                    Text(
                        text = rollCounterFormatted,
                        style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = FilmColors.OledAmber,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("xhalf_roll_counter")
                            .clip(RoundedCornerShape(8.dp))
                            .background(FilmColors.Obsidian.copy(alpha = 0.78f))
                            .border(1.dp, FilmColors.OledAmber.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenReloadRoll)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )

                    // Live Video Recording HUD inside half-frame viewfinder
                    if (state.isRecordingVideo) {
                        VideoRecordingHudPill(
                            durationMs = state.recordingDurationMs,
                            audioEnabled = state.isRecordingAudioActive,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 34.dp)
                        )
                    }

                    // Bottom-left active film name
                    Text(
                        text = state.activePreset.name,
                        style = OledMonoStyle.copy(fontSize = 9.sp),
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(FilmColors.Obsidian.copy(alpha = 0.62f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )

                    // Bottom-right glowing amber Quartz Date Stamp ('26 12 22)
                    if (state.settings.quartzDateEnabled) {
                        Text(
                            text = quartzDateText,
                            style = OledMonoStyle.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.6.sp
                            ),
                            color = FilmColors.QuartzAmber,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                        )
                    }
                }
            }

            // 4-button vertical utility strip
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                TactileRoundButton(
                    icon = Icons.Filled.Cameraswitch,
                    contentDescription = "Switch lens",
                    testTag = "xhalf_switch_lens",
                    onClick = onSwitchCamera
                )
                TactileRoundButton(
                    icon = Icons.Filled.GridOn,
                    contentDescription = strings.quickGrid,
                    active = state.settings.gridMode != GridMode.OFF,
                    testTag = "xhalf_grid",
                    onClick = onCycleGrid
                )
                TactileRoundButton(
                    icon = Icons.Filled.ViewColumn,
                    contentDescription = strings.diptychMode,
                    active = false,
                    testTag = "xhalf_open_diptych",
                    onClick = onOpenGallery
                )
                TactileRoundButton(
                    icon = Icons.Filled.Tune,
                    contentDescription = strings.modeQuick,
                    testTag = "xhalf_quick",
                    onClick = onOpenQuick
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Right Grip: OLED sub-screen showing 14/72 + ISO xxx · 1/xxx + D-pad shutter
            Column(
                modifier = Modifier
                    .width(150.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                OledSubDisplay(
                    accentBadge = "${state.settings.rollShotCount}/${state.settings.rollCapacity}",
                    topLine = "ISO ${state.telemetry.iso} · ${state.telemetry.shutterFormatted}",
                    bottomLine = state.activePreset.shortLabel + " · HALF",
                    modifier = Modifier.fillMaxWidth()
                )

                // Latest thumbnail pill for quick gallery access
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("xhalf_gallery_pill")
                        .fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E2024))
                        .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenGallery)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    val latest = state.recentPhotos.firstOrNull()
                    if (latest != null) {
                        AsyncImage(
                            model = latest.uriString,
                            contentDescription = strings.diptychMode,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = strings.diptychMode,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.diptychMode,
                        style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1
                    )
                }

                PhotoVideoSwitchPill(
                    activeType = state.mediaCaptureType,
                    isRecording = state.isRecordingVideo,
                    onSelect = onSelectMediaType
                )

                DpadJogWheelShutter(
                    onStepPreset = onStepPreset,
                    onStepEv = { delta -> onEvChanged((state.settings.evOffset + delta).coerceIn(-2f, 2f)) },
                    onShutterClick = onShutter,
                    isVideoMode = state.mediaCaptureType == MediaCaptureType.VIDEO,
                    isRecordingVideo = state.isRecordingVideo
                )
            }
        }
    }
}

@Composable
private fun FilmAdvanceWinderRoller(
    phase: Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
    ) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF3E4248), Color(0xFF1A1C20), Color(0xFF2B2E34))
            )
        )
        val grooveSpacing = 9f
        val offset = ((phase % grooveSpacing) + grooveSpacing) % grooveSpacing
        var x = offset
        while (x < size.width) {
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(x, 2f),
                end = Offset(x, size.height - 2f),
                strokeWidth = 2f
            )
            drawLine(
                color = Color.Black.copy(alpha = 0.65f),
                start = Offset(x + 2.2f, 2f),
                end = Offset(x + 2.2f, size.height - 2f),
                strokeWidth = 2f
            )
            x += grooveSpacing
        }
    }
}
