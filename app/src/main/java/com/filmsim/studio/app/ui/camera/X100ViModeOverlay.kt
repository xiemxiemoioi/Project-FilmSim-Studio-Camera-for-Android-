package com.filmsim.studio.app.ui.camera

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.CaptureMode
import com.filmsim.studio.app.data.FlashMode
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.LensStop
import com.filmsim.studio.app.data.MediaCaptureType
import com.filmsim.studio.app.gl.FilmGlEngine
import com.filmsim.studio.app.gl.LiveCameraViewport
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.DpadJogWheelShutter
import com.filmsim.studio.app.ui.components.OledSubDisplay
import com.filmsim.studio.app.ui.components.PhotoVideoSwitchPill
import com.filmsim.studio.app.ui.components.RotaryEvDial
import com.filmsim.studio.app.ui.components.TactileRoundButton
import com.filmsim.studio.app.ui.components.VideoRecordingHudPill
import com.filmsim.studio.app.ui.components.ViewfinderReticleOverlay
import com.filmsim.studio.app.ui.components.brushedAluminumSurface
import com.filmsim.studio.app.ui.components.matteLeatherSurface
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun X100ViModeOverlay(
    state: FilmSimUiState,
    glEngine: FilmGlEngine,
    onCycleFlash: () -> Unit,
    onSwitchCamera: () -> Unit,
    onStepEv: (Float) -> Unit,
    onStepPreset: (Int) -> Unit,
    onSelectCaptureMode: (CaptureMode) -> Unit,
    onSelectMediaType: (MediaCaptureType) -> Unit,
    onSelectLens: (LensStop) -> Unit,
    onToggleLutDrawer: () -> Unit,
    onTapFocus: (Float, Float) -> Unit,
    onToggleOsd: () -> Unit,
    onCycleGrid: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenQuick: () -> Unit,
    onToggleAeAfLock: () -> Unit,
    onShutter: () -> Unit,
    onSelectMode: (CameraMode) -> Unit
) {
    val strings = LocalAppStrings.current
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1800L)
            focusPoint = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("mode_x100vi_root")
    ) {
        // Brushed silver aluminum top plate
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .brushedAluminumSurface()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val flashIcon = when (state.settings.flashMode) {
                    FlashMode.AUTO -> Icons.Filled.FlashAuto
                    FlashMode.ON -> Icons.Filled.FlashOn
                    FlashMode.OFF -> Icons.Filled.FlashOff
                }
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("x100_flash_button")
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1A1B1E))
                        .clickable(onClick = onCycleFlash)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = flashIcon,
                        contentDescription = strings.flashAuto,
                        tint = if (state.settings.flashMode == FlashMode.ON) FilmColors.OledAmber else Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = state.settings.flashMode.name,
                        style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("x100_lens_switch")
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1A1B1E))
                        .clickable(onClick = onSwitchCamera),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Cameraswitch,
                        contentDescription = "Switch lens",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Center Mode Switcher pills (all 6 modes)
            ModeSwitcherStrip(
                activeMode = state.settings.activeCameraMode,
                onSelectMode = onSelectMode,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 6.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Slide-out Right LUT + Palette Drawer button
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("x100_lut_drawer_toggle")
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (state.isLutDrawerOpen) FilmColors.Crimson else Color(0xFF1A1B1E))
                        .border(1.dp, FilmColors.CrimsonGlow.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onToggleLutDrawer)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "LUT",
                        style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }

                RotaryEvDial(
                    evOffset = state.settings.evOffset,
                    onEvDelta = onStepEv
                )
            }
        }

        // Main camera body: Live Viewfinder + 4-Button column + Right Leatherette Grip
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // Left Live Viewfinder Window embedding LiveCameraViewport (TextureView + EGL14)
            LiveCameraViewport(
                engine = glEngine,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.5.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                            focusPoint = Offset(nx, ny)
                            onTapFocus(nx, ny)
                        }
                    }
            ) {
                ViewfinderReticleOverlay(
                    gridMode = state.settings.gridMode,
                    focusPoint = focusPoint
                )

                // Top-start: Red dot + Active Film Simulation name
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(FilmColors.Obsidian.copy(alpha = 0.72f))
                        .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(FilmColors.CrimsonGlow)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = state.activePreset.name,
                        style = OledMonoStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Top-center: Live REC HUD during video recording, or 5 Photo Capture Modes / Video badge
                if (state.isRecordingVideo) {
                    VideoRecordingHudPill(
                        durationMs = state.recordingDurationMs,
                        audioEnabled = state.isRecordingAudioActive,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                    )
                } else if (state.mediaCaptureType == MediaCaptureType.VIDEO) {
                    Text(
                        text = "VIDEO · 3:2 · 30FPS",
                        style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                        color = FilmColors.CrimsonGlow,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(FilmColors.Obsidian.copy(alpha = 0.78f))
                            .border(1.dp, FilmColors.Crimson.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                } else {
                    CaptureModeStrip(
                        activeCaptureMode = state.settings.captureMode,
                        onSelectCaptureMode = onSelectCaptureMode,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                    )
                }

                // Top-end: Real free storage + Battery
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(FilmColors.Obsidian.copy(alpha = 0.72f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1fGB", state.telemetry.freeSpaceGb),
                        style = OledMonoStyle.copy(fontSize = 9.5.sp),
                        color = FilmColors.OledTextSecondary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.BatteryStd,
                            contentDescription = "Battery",
                            tint = if (state.telemetry.batteryPercent < 20) FilmColors.CrimsonGlow else FilmColors.FocusGreen,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "${state.telemetry.batteryPercent}%",
                            style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }

                // Floating Multi-Lens focal selector above bottom OSD
                MultiLensFocalStrip(
                    lenses = state.availableLenses,
                    activeZoom = state.activeZoomRatio,
                    onSelectLens = onSelectLens,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (state.settings.showOsd) 36.dp else 10.dp)
                )

                // Floating quick filter card at bottom-left when rotating Jog Wheel
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.showQuickFilterToast,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 46.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(FilmColors.GlassSurface)
                            .border(1.dp, FilmColors.Crimson, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(state.activePreset.accentHex))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = strings.modeLut.uppercase(),
                                style = OledMonoStyle.copy(fontSize = 8.sp),
                                color = FilmColors.CrimsonGlow
                            )
                            Text(
                                text = state.activePreset.name,
                                style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }

                // Bottom Monospace OSD reading live Camera2Interop metadata
                if (state.settings.showOsd) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(FilmColors.Obsidian.copy(alpha = 0.72f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.settings.captureMode.shortLabel,
                                style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = FilmColors.OledAmber
                            )
                            Text(
                                text = state.telemetry.shutterFormatted,
                                style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = state.telemetry.apertureFormatted,
                                style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = "ISO ${state.telemetry.iso}",
                                style = OledMonoStyle.copy(fontSize = 11.sp),
                                color = FilmColors.OledTextPrimary
                            )
                        }

                        EvMiniScaleBar(
                            evOffset = state.settings.evOffset,
                            modifier = Modifier
                                .width(100.dp)
                                .height(16.dp)
                        )

                        Text(
                            text = "${state.telemetry.remainingShots}F",
                            style = OledMonoStyle.copy(fontSize = 10.sp),
                            color = FilmColors.OledTextSecondary
                        )
                    }
                }
            }

            // Middle vertical column of 4 round buttons: OSD, Grid, Gallery, Quick
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .fillMaxHeight()
                    .matteLeatherSurface()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                TactileRoundButton(
                    icon = Icons.Filled.Info,
                    contentDescription = "Toggle OSD",
                    active = state.settings.showOsd,
                    testTag = "x100_toggle_osd",
                    onClick = onToggleOsd
                )
                TactileRoundButton(
                    icon = Icons.Filled.GridOn,
                    contentDescription = strings.quickGrid,
                    active = state.settings.gridMode != GridMode.OFF,
                    testTag = "x100_toggle_grid",
                    onClick = onCycleGrid
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("x100_open_gallery")
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF202226))
                        .border(1.5.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable(onClick = onOpenGallery),
                    contentAlignment = Alignment.Center
                ) {
                    val latest = state.recentPhotos.firstOrNull()
                    if (latest != null) {
                        AsyncImage(
                            model = latest.uriString,
                            contentDescription = strings.galleryTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = strings.galleryTitle,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                TactileRoundButton(
                    icon = Icons.Filled.Tune,
                    contentDescription = strings.modeQuick,
                    active = false,
                    testTag = "x100_open_quick",
                    onClick = onOpenQuick
                )
            }

            // Right Matte-Black Leather Grip: Live OLED + Red AE/AF Lock + Jog Wheel Shutter
            Column(
                modifier = Modifier
                    .width(146.dp)
                    .fillMaxHeight()
                    .matteLeatherSurface()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                OledSubDisplay(
                    topLine = "${state.telemetry.apertureFormatted}  ${state.telemetry.shutterFormatted}",
                    bottomLine = String.format(
                        Locale.US,
                        "ISO %d  EV %+.1f",
                        state.telemetry.iso,
                        state.settings.evOffset
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("x100_aeaf_lock")
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (state.telemetry.isAeAfLocked) FilmColors.Crimson else Color(0xFF541420)
                        )
                        .border(1.dp, FilmColors.CrimsonGlow, RoundedCornerShape(20.dp))
                        .clickable(onClick = onToggleAeAfLock)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (state.telemetry.isAeAfLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = "AE/AF Lock",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "AE/AF",
                        style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }

                PhotoVideoSwitchPill(
                    activeType = state.mediaCaptureType,
                    isRecording = state.isRecordingVideo,
                    onSelect = onSelectMediaType
                )

                DpadJogWheelShutter(
                    onStepPreset = onStepPreset,
                    onStepEv = onStepEv,
                    onShutterClick = onShutter,
                    isVideoMode = state.mediaCaptureType == MediaCaptureType.VIDEO,
                    isRecordingVideo = state.isRecordingVideo
                )
            }
        }
    }
}

@Composable
private fun EvMiniScaleBar(
    evOffset: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val midY = size.height / 2f
        val ticks = 13
        val spacing = size.width / (ticks - 1)
        for (i in 0 until ticks) {
            val x = i * spacing
            val isZero = i == 6
            val isMajor = i % 2 == 0
            val h = if (isZero) 11f else if (isMajor) 7f else 4f
            drawLine(
                color = if (isZero) FilmColors.OledAmber else Color.White.copy(alpha = 0.45f),
                start = Offset(x, midY - h / 2f),
                end = Offset(x, midY + h / 2f),
                strokeWidth = if (isZero) 2f else 1.2f
            )
        }
        val norm = ((evOffset.coerceIn(-3f, 3f) + 3f) / 6f)
        drawCircle(
            color = FilmColors.CrimsonGlow,
            radius = 4f,
            center = Offset(norm * size.width, midY)
        )
    }
}

@Composable
fun ModeSwitcherStrip(
    activeMode: CameraMode,
    onSelectMode: (CameraMode) -> Unit,
    modifier: Modifier = Modifier,
    darkSurface: Boolean = true
) {
    val strings = LocalAppStrings.current
    val items = listOf(
        CameraMode.X100VI to strings.modeX100Vi,
        CameraMode.X_HALF to strings.modeXHalf,
        CameraMode.MEDIUM_FORMAT to strings.modeMediumFormat,
        CameraMode.XPAN to strings.modeXpan,
        CameraMode.LUT_STUDIO to strings.modeLut,
        CameraMode.QUICK to strings.modeQuick
    )
    androidx.compose.foundation.lazy.LazyRow(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (darkSurface) Color(0xFF141518) else FilmColors.GlassSurface)
            .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(20.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(items.size) { index ->
            val (mode, label) = items[index]
            val selected = mode == activeMode
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("switch_mode_${mode.name.lowercase()}")
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (selected) FilmColors.Crimson else Color.Transparent)
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 10.5.sp,
                    color = if (selected) Color.White else FilmColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
