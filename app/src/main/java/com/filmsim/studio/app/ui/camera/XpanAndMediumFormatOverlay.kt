package com.filmsim.studio.app.ui.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Thermostat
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.CaptureMode
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.LensStop
import com.filmsim.studio.app.data.MediaCaptureType
import com.filmsim.studio.app.gl.FilmGlEngine
import com.filmsim.studio.app.gl.LiveCameraViewport
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.DpadJogWheelShutter
import com.filmsim.studio.app.ui.components.ElectronicLevelOverlay
import com.filmsim.studio.app.ui.components.OledSubDisplay
import com.filmsim.studio.app.ui.components.PhotoVideoSwitchPill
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
import kotlin.math.abs

@Composable
fun XpanAndMediumFormatOverlay(
    isXpan: Boolean,
    state: FilmSimUiState,
    glEngine: FilmGlEngine,
    onSelectMode: (CameraMode) -> Unit,
    onSelectCaptureMode: (CaptureMode) -> Unit,
    onSelectMediaType: (MediaCaptureType) -> Unit,
    onSelectLens: (LensStop) -> Unit,
    onTapFocus: (Float, Float) -> Unit,
    onStepPreset: (Int) -> Unit,
    onStepEv: (Float) -> Unit,
    onSwitchCamera: () -> Unit,
    onCycleGrid: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenQuick: () -> Unit,
    onToggleLutDrawer: () -> Unit,
    onLevelTickHaptic: () -> Unit,
    onShutter: () -> Unit
) {
    val strings = LocalAppStrings.current
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1800L)
            focusPoint = null
        }
    }

    val targetAspect = if (isXpan) 65f / 24f else 4f / 3f
    val modelBadge = if (isXpan) "XPAN · 65:24" else "MEDIUM 4:3"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag(if (isXpan) "mode_xpan_root" else "mode_mf43_root")
    ) {
        // Top brushed aluminum bar: Body badge + Mode switcher + LUT drawer button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .brushedAluminumSurface()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = modelBadge,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.1.sp,
                color = Color(0xFF1F2126),
                maxLines = 1,
                softWrap = false
            )

            ModeSwitcherStrip(
                activeMode = state.settings.activeCameraMode,
                onSelectMode = onSelectMode,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 6.dp)
            )

            // LUT Slide-Out Drawer Trigger Button
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_lut_drawer_button")
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (state.isLutDrawerOpen) FilmColors.Crimson else Color(0xFF1A1B1E))
                    .border(1.dp, FilmColors.CrimsonGlow.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onToggleLutDrawer)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Palette,
                    contentDescription = "LUT + Palette",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "LUT",
                    style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Main Studio Deck
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .matteLeatherSurface()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Electronic Level Overlay (Sensor.TYPE_ROTATION_VECTOR)
            ElectronicLevelOverlay(
                onLevelLockedHaptic = onLevelTickHaptic,
                modifier = Modifier.padding(end = 8.dp)
            )

            // Center Column:
            // 1) Top control strip (FAST / STD / HQ / HQ RAW / UP) cleanly OUTSIDE viewfinder border
            // 2) Exact-aspect LiveCameraViewport (65:24 XPAN or 4:3 MF)
            // 3) Bottom zoom + battery temp strip cleanly BELOW viewfinder border
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Dedicated top control strip — live REC HUD, Video format badge, or 5 Photo Capture Modes
                if (state.isRecordingVideo) {
                    VideoRecordingHudPill(
                        durationMs = state.recordingDurationMs,
                        audioEnabled = state.isRecordingAudioActive
                    )
                } else if (state.mediaCaptureType == MediaCaptureType.VIDEO) {
                    Text(
                        text = "CINEMA VIDEO · ${if (isXpan) "65:24" else "4:3"} · 30FPS",
                        style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                        color = FilmColors.CrimsonGlow,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(FilmColors.Obsidian.copy(alpha = 0.82f))
                            .border(1.dp, FilmColors.Crimson.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                } else {
                    CaptureModeStrip(
                        activeCaptureMode = state.settings.captureMode,
                        onSelectCaptureMode = onSelectCaptureMode
                    )
                }

                // Exact-aspect LiveCameraViewport (TextureView + EGL14)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val aspectModifier = if (isXpan) {
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(targetAspect, matchHeightConstraintsFirst = false)
                    } else {
                        Modifier
                            .fillMaxHeight()
                            .aspectRatio(targetAspect, matchHeightConstraintsFirst = true)
                    }

                    LiveCameraViewport(
                        engine = glEngine,
                        modifier = aspectModifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.5.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                            .testTag(if (isXpan) "xpan_live_viewport" else "mf43_live_viewport")
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                    focusPoint = Offset(nx, ny)
                                    onTapFocus(nx, ny)
                                }
                            }
                    ) {
                        // Transparent reticle & subtle film badge over live TextureView
                        ViewfinderReticleOverlay(
                            gridMode = state.settings.gridMode,
                            focusPoint = focusPoint
                        )
                        Text(
                            text = "${state.activePreset.name} · ${if (isXpan) "65:24" else "4:3"}",
                            style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(FilmColors.Obsidian.copy(alpha = 0.70f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                // Dedicated bottom Multi-Lens Zoom + Battery Temperature bar cleanly BELOW frame border
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MultiLensFocalStrip(
                        lenses = state.availableLenses,
                        activeZoom = state.activeZoomRatio,
                        onSelectLens = onSelectLens
                    )

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(FilmColors.OledBlack)
                            .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Thermostat,
                            contentDescription = strings.statTemp,
                            tint = if (state.telemetry.batteryTempC >= 40f) FilmColors.CrimsonGlow else FilmColors.OledAmber,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = String.format(Locale.US, "%.1f°C", state.telemetry.batteryTempC),
                            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = FilmColors.OledTextPrimary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag("xpan_temp_readout")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Utility Strip (Lens switch, Grid, Gallery, Quick)
            Column(
                modifier = Modifier
                    .width(44.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                TactileRoundButton(
                    icon = Icons.Filled.Cameraswitch,
                    contentDescription = "Switch lens",
                    testTag = "xpan_switch_lens",
                    onClick = onSwitchCamera
                )
                TactileRoundButton(
                    icon = Icons.Filled.GridOn,
                    contentDescription = strings.quickGrid,
                    active = state.settings.gridMode != GridMode.OFF,
                    testTag = "xpan_grid",
                    onClick = onCycleGrid
                )
                TactileRoundButton(
                    icon = Icons.Filled.PhotoLibrary,
                    contentDescription = strings.galleryTitle,
                    testTag = "xpan_gallery",
                    onClick = onOpenGallery
                )
                TactileRoundButton(
                    icon = Icons.Filled.Tune,
                    contentDescription = strings.modeQuick,
                    testTag = "xpan_quick",
                    onClick = onOpenQuick
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Right Grip: OLED + Shutter Jog Wheel
            Column(
                modifier = Modifier
                    .width(136.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                OledSubDisplay(
                    topLine = "${state.telemetry.focalLengthMm}mm · ${state.telemetry.apertureFormatted}",
                    bottomLine = "ISO ${state.telemetry.iso} · ${state.telemetry.shutterFormatted}",
                    modifier = Modifier.fillMaxWidth()
                )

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
fun CaptureModeStrip(
    activeCaptureMode: CaptureMode,
    onSelectCaptureMode: (CaptureMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(FilmColors.Obsidian.copy(alpha = 0.82f))
            .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(16.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CaptureMode.entries.forEach { mode ->
            val selected = mode == activeCaptureMode
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("capture_mode_${mode.name.lowercase()}")
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) FilmColors.Crimson else Color.Transparent)
                    .clickable { onSelectCaptureMode(mode) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.shortLabel,
                    style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = if (selected) Color.White else FilmColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun MultiLensFocalStrip(
    lenses: List<LensStop>,
    activeZoom: Float,
    onSelectLens: (LensStop) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(FilmColors.Obsidian.copy(alpha = 0.82f))
            .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        lenses.forEach { lens ->
            val selected = abs(activeZoom - lens.zoomRatio) < 0.28f
            Column(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("lens_stop_${lens.focalMm}mm")
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) FilmColors.Crimson else Color.Transparent)
                    .clickable { onSelectLens(lens) }
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = lens.zoomLabel,
                    style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = if (selected) Color.White else FilmColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "${lens.focalMm}mm",
                    style = OledMonoStyle.copy(fontSize = 7.5.sp),
                    color = if (selected) Color.White.copy(alpha = 0.85f) else FilmColors.TextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun VirtualCameraPowerStandbyOverlay(
    isBooting: Boolean,
    bodyLabel: String,
    hintText: String,
    onPowerButtonClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.filmsim.studio.app.ui.components.NikonZColors.ObsidianMatte)
            .padding(24.dp)
            .testTag("virtual_power_standby")
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isBooting) {
                com.filmsim.studio.app.ui.components.NikonZStartupEmblem(
                    animate = true,
                    size = 152.dp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Z-MOUNT OPTICAL ENGINE · $bodyLabel",
                    style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp),
                    color = com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary
                )
            } else {
                com.filmsim.studio.app.ui.components.NikonZStartupEmblem(
                    animate = false,
                    size = 84.dp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    text = "FILMSIM STUDIO",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    letterSpacing = 5.sp,
                    color = Color.White.copy(alpha = 0.28f)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = hintText,
                    style = OledMonoStyle.copy(fontSize = 11.sp),
                    color = FilmColors.TextMuted
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(64.dp)
                .testTag("virtual_power_button")
                .clip(CircleShape)
                .background(
                    if (isBooting) com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary else Color(0xFF1E2025)
                )
                .border(
                    width = 2.dp,
                    color = if (isBooting) Color.White else com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary.copy(alpha = 0.55f),
                    shape = CircleShape
                )
                .clickable(enabled = !isBooting, onClick = onPowerButtonClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.PowerSettingsNew,
                contentDescription = "Power On Camera",
                tint = if (isBooting) Color.Black else com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}
