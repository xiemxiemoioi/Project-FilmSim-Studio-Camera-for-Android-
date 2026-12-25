package com.filmsim.studio.app.ui.camera

import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.FlashMode
import com.filmsim.studio.app.data.FocusRingStatus
import com.filmsim.studio.app.data.FocusTapState
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.LensStop
import com.filmsim.studio.app.data.MediaCaptureType
import com.filmsim.studio.app.data.TimerMode
import com.filmsim.studio.app.gl.FilmGlEngine
import com.filmsim.studio.app.gl.LiveCameraViewport
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.CleanProShutterButton
import com.filmsim.studio.app.ui.components.NikonZColors
import com.filmsim.studio.app.ui.components.PhotoVideoSwitchPill
import com.filmsim.studio.app.ui.components.VideoRecordingHudPill
import com.filmsim.studio.app.ui.components.ViewfinderReticleOverlay
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Studio Pro 3-Bay Landscape Camera Workspace:
 *
 * 1. LEFT BAY (3 crisp vertical capsules on pure-black studio frame):
 *    - Outer: Quick Shooting Tools (Flash, Grid, Timer, divider, Settings)
 *    - Middle: Vertical Aspect/Body Switcher (`3:2`, `4:3`, `X Half`, `XPAN` — bright yellow active pill)
 *    - Inner: Vertical LUT Intensity Ruler (`LUT` ... tick meter + white/yellow ring knob ... `75%`)
 *
 * 2. CENTER VIEWFINDER STAGE (edge-to-edge height, unobstructed bottom):
 *    - Fitted live OpenGL preview with 4 crisp corner brackets + direct Tap-to-Focus
 *    - Top center: Single ultra-clean exposure pill (`1/33 • F1.8 • ISO 233` or `1080p • 60fps • EIS`)
 *    - Right inner edge: Vertical Focal Capsule (`3x` -> `2x` -> `1x` -> `0.6x`, solid white active circle)
 *
 * 3. RIGHT BAY (pro thumb ergonomics):
 *    - Top: Wide `ẢNH | VIDEO` segmented switch pill
 *    - Middle: Vertical EV Meter Capsule (`EV` top, yellow `0.0` mark, live `0.0` bottom readout)
 *      + Vertically-centered right stack: `[Tune] WB` pill -> 70dp Shutter -> Gallery + Flip
 *    - Bottom: Compact `< • ARRI LogC3... >` Quick LUT Switcher Pill
 */
@Composable
fun UnifiedCameraWorkspace(
    state: FilmSimUiState,
    glEngine: FilmGlEngine,
    onSelectBody: (CameraMode) -> Unit,
    onCycleFlash: () -> Unit,
    onCycleGrid: () -> Unit,
    onCycleTimer: () -> Unit,
    onOpenSettings: () -> Unit,
    onStepPreset: (Int) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onOpenLutTab: (Int) -> Unit,
    onCloseLutSheet: () -> Unit,
    onEvChange: (Float) -> Unit,
    onSelectMediaType: (MediaCaptureType) -> Unit,
    onCycleVideoQuality: () -> Unit,
    onSelectLens: (LensStop) -> Unit,
    onTapFocus: (tapX: Float, tapY: Float, viewW: Float, viewH: Float) -> Unit,
    onClearFocusRing: () -> Unit,
    onOriginalHoldChange: (Boolean) -> Unit,
    onOpenReloadRoll: () -> Unit,
    onOpenGallery: () -> Unit,
    onSwitchCamera: () -> Unit,
    onShutter: () -> Unit
) {
    val strings = LocalAppStrings.current
    var isDraggingFocusEv by remember { mutableStateOf(false) }

    val latestLutDrawerOpen by rememberUpdatedState(state.isLutDrawerOpen)
    val latestOnCloseLutSheet by rememberUpdatedState(onCloseLutSheet)
    val latestOnTapFocus by rememberUpdatedState(onTapFocus)
    val latestOnOriginalHoldChange by rememberUpdatedState(onOriginalHoldChange)

    // Auto-fade focus ring + mini EV slider after 3.0s of inactivity (pauses while dragging EV)
    LaunchedEffect(state.focusTapState.sequenceId, state.focusTapState.status, isDraggingFocusEv) {
        if (state.focusTapState.status != FocusRingStatus.IDLE && !isDraggingFocusEv) {
            delay(3000L)
            onClearFocusRing()
        }
    }

    val activeBody = if (state.settings.activeCameraMode.isShootingBody) {
        state.settings.activeCameraMode
    } else {
        CameraMode.X100VI
    }

    val quartzDateString = remember {
        SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
    }

    // Smooth fade for inner sliders & bottom LUT pill when bottom FilmstripLutSheet opens (zero layout shift!)
    val auxiliaryControlsAlpha by animateFloatAsState(
        targetValue = if (state.isLutDrawerOpen) 0f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "aux_controls_alpha"
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("unified_camera_workspace"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // =========================================================================
        // 1. LEFT CONTROL BAY (Tools | Aspect Ratio | LUT Intensity Ruler)
        // =========================================================================
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
                )
                .padding(start = 10.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Capsule 1: Flash, Grid, Timer, Settings
            LeftQuickToolsCapsule(
                state = state,
                onCycleFlash = onCycleFlash,
                onCycleGrid = onCycleGrid,
                onCycleTimer = onCycleTimer,
                onOpenSettings = onOpenSettings
            )

            // Capsule 2: Vertical Aspect Ratio / Body Switcher (3:2 | 4:3 | X Half | XPAN)
            LeftAspectBodyCapsule(
                activeBody = activeBody,
                onSelectBody = onSelectBody
            )

            // Capsule 3: Vertical LUT Intensity Ruler (LUT ... 75%)
            LeftLutIntensityCapsule(
                intensity = state.settings.intensity,
                interactive = !state.isLutDrawerOpen,
                onIntensityChange = onIntensityChange,
                modifier = Modifier.alpha(auxiliaryControlsAlpha)
            )
        }

        // =========================================================================
        // 2. CENTER VIEWFINDER STAGE (Full-Height Fitted Aspect Frame + Top/Bottom HUD)
        // =========================================================================
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            val targetRatio = when (activeBody) {
                CameraMode.X100VI -> 3f / 2f
                CameraMode.MEDIUM_FORMAT -> 4f / 3f
                CameraMode.X_HALF -> 2f / 3f
                CameraMode.XPAN -> 65f / 24f
                else -> 3f / 2f
            }
            val stageRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1.5f
            val fittedViewportModifier = if (stageRatio >= targetRatio) {
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(targetRatio, matchHeightConstraintsFirst = true)
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(targetRatio, matchHeightConstraintsFirst = false)
            }

            // Live OpenGL Camera Viewport (direct Tap-to-Focus with zero overlay interception)
            LiveCameraViewport(
                engine = glEngine,
                modifier = fittedViewportModifier
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { offset ->
                                if (latestLutDrawerOpen) {
                                    latestOnCloseLutSheet()
                                }
                                latestOnTapFocus(
                                    offset.x,
                                    offset.y,
                                    size.width.toFloat().coerceAtLeast(1f),
                                    size.height.toFloat().coerceAtLeast(1f)
                                )
                            },
                            onLongPress = {
                                latestOnOriginalHoldChange(true)
                            },
                            onPress = {
                                tryAwaitRelease()
                                latestOnOriginalHoldChange(false)
                            }
                        )
                    }
            ) {
                ViewfinderReticleOverlay(
                    gridMode = state.settings.gridMode,
                    focusPoint = null
                )

                // Crisp Tap-to-Focus Ring + Mini Inline EV Bar
                TapFocusReticleWithEvOverlay(
                    focusState = state.focusTapState,
                    evOffset = state.settings.evOffset,
                    hardwareEvRange = state.hardwareEvRange,
                    onEvChange = onEvChange,
                    onDragStateChange = { dragging -> isDraggingFocusEv = dragging }
                )

                if (state.timerCountdownSec > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(82.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f))
                            .border(2.dp, NikonZColors.YellowPrimary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${state.timerCountdownSec}",
                            style = OledMonoStyle.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }

                if (activeBody == CameraMode.X_HALF && state.settings.quartzDateEnabled) {
                    Text(
                        text = quartzDateString,
                        style = OledMonoStyle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        ),
                        color = Color(0xFFFF9A2E),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                    )
                }
            }

            // TOP CENTER: Single Clean Exposure / Recording Telemetry Pill
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(top = 12.dp)
            ) {
                if (state.isRecordingVideo) {
                    VideoRecordingHudPill(
                        durationMs = state.recordingDurationMs,
                        audioEnabled = state.isRecordingAudioActive
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val isVideo = state.mediaCaptureType == MediaCaptureType.VIDEO
                        val telemetryText = if (isVideo) {
                            val cfg = state.effectiveVideoConfig
                            val eisBadge = state.settings.videoStabilizationMode.hudBadge
                            if (eisBadge.isNotEmpty()) {
                                "${cfg.resolutionLabel} • ${cfg.effectiveFps}fps • $eisBadge"
                            } else {
                                "${cfg.resolutionLabel} • ${cfg.effectiveFps}fps"
                            }
                        } else {
                            "${state.telemetry.shutterFormatted} • ${state.telemetry.apertureFormatted} • ISO ${state.telemetry.iso}"
                        }
                        Text(
                            text = telemetryText,
                            style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            color = Color.White.copy(alpha = 0.90f),
                            maxLines = 1,
                            modifier = Modifier
                                .testTag("top_exposure_telemetry_pill")
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x960B0D12))
                                .border(0.75.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )

                        if (isVideo) {
                            val effCfg = state.effectiveVideoConfig
                            val is4kActive = effCfg.effectiveQuality.is4k
                            Text(
                                text = effCfg.effectiveBadge,
                                style = OledMonoStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                                color = if (is4kActive) NikonZColors.YellowPrimary else Color.White,
                                maxLines = 1,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("quick_video_quality_pill")
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xB80B0D12))
                                    .border(
                                        width = 0.9.dp,
                                        color = if (is4kActive) {
                                            NikonZColors.YellowPrimary.copy(alpha = 0.85f)
                                        } else {
                                            Color.White.copy(alpha = 0.30f)
                                        },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable(onClick = onCycleVideoQuality)
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }

                        if (activeBody == CameraMode.X_HALF) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%02d/%d",
                                    state.settings.rollShotCount,
                                    state.settings.rollCapacity
                                ),
                                style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = FilmColors.OledAmber,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("xhalf_roll_counter")
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x960B0D12))
                                    .border(0.8.dp, FilmColors.OledAmber.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenReloadRoll)
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // RIGHT INNER EDGE OF VIEWFINDER: Vertical Focal Capsule (3x -> 2x -> 1x -> 0.6x)
            // Bottom edge of viewfinder stays 100% open & unobstructed.
            androidx.compose.animation.AnimatedVisibility(
                visible = !state.isLutDrawerOpen,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp)
            ) {
                VerticalFocalCapsule(
                    lenses = state.availableLenses,
                    activeZoomRatio = state.activeZoomRatio,
                    onSelectLens = onSelectLens
                )
            }
        }

        // =========================================================================
        // 3. RIGHT CONTROL BAY (Ảnh|Video | EV + WB/Shutter/Gallery+Flip | < • LUT >)
        // =========================================================================
        RightStudioControlBay(
            state = state,
            auxiliaryAlpha = auxiliaryControlsAlpha,
            onSelectMediaType = onSelectMediaType,
            onEvChange = onEvChange,
            onOpenColorAdjustTab = { onOpenLutTab(1) },
            onToggleLutSheet = { onOpenLutTab(0) },
            onShutter = onShutter,
            onOpenGallery = onOpenGallery,
            onSwitchCamera = onSwitchCamera,
            onStepPreset = onStepPreset
        )
    }
}

/**
 * Left Bay Capsule 1: Flash, Grid, Timer, subtle divider, Settings.
 */
@Composable
private fun LeftQuickToolsCapsule(
    state: FilmSimUiState,
    onCycleFlash: () -> Unit,
    onCycleGrid: () -> Unit,
    onCycleTimer: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val flashIcon = when (state.settings.flashMode) {
        FlashMode.AUTO -> Icons.Filled.FlashAuto
        FlashMode.ON -> Icons.Filled.FlashOn
        FlashMode.OFF -> Icons.Filled.FlashOff
    }
    val flashBadge = when (state.settings.flashMode) {
        FlashMode.AUTO -> "A"
        FlashMode.ON -> "ON"
        FlashMode.OFF -> ""
    }
    val gridIcon = if (state.settings.gridMode == GridMode.OFF) Icons.Filled.GridOff else Icons.Filled.GridOn
    val timerBadge = when (state.settings.timerMode) {
        TimerMode.OFF -> ""
        TimerMode.SEC_3 -> "3s"
        TimerMode.SEC_10 -> "10s"
    }

    Column(
        modifier = modifier
            .width(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF07080C))
            .border(0.85.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(22.dp))
            .padding(vertical = 4.dp)
            .testTag("left_quick_shortcut_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        RailToolButton(
            icon = flashIcon,
            badge = flashBadge,
            contentDescription = "Flash",
            active = state.settings.flashMode == FlashMode.ON,
            tag = "shortcut_flash_btn",
            onClick = onCycleFlash
        )
        RailToolButton(
            icon = gridIcon,
            badge = "",
            contentDescription = strings.quickGrid,
            active = state.settings.gridMode != GridMode.OFF,
            tag = "shortcut_grid_btn",
            onClick = onCycleGrid
        )
        RailToolButton(
            icon = Icons.Filled.Timer,
            badge = timerBadge,
            contentDescription = strings.quickTimer,
            active = state.settings.timerMode != TimerMode.OFF,
            tag = "shortcut_timer_btn",
            onClick = onCycleTimer
        )

        Box(
            modifier = Modifier
                .padding(vertical = 3.dp)
                .width(22.dp)
                .height(0.8.dp)
                .background(Color.White.copy(alpha = 0.16f))
        )

        RailToolButton(
            icon = Icons.Filled.Settings,
            badge = "",
            contentDescription = strings.settingsTitle,
            active = false,
            tag = "shortcut_settings_btn",
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun RailToolButton(
    icon: ImageVector,
    badge: String,
    contentDescription: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
            .size(36.dp)
            .clip(CircleShape)
            .background(
                if (active) NikonZColors.YellowPrimary.copy(alpha = 0.20f)
                else Color.Transparent
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(19.dp)
        )
        if (badge.isNotEmpty()) {
            Text(
                text = badge,
                style = OledMonoStyle.copy(fontSize = 7.sp, fontWeight = FontWeight.ExtraBold),
                color = if (active) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp)
            )
        }
    }
}

/**
 * Left Bay Capsule 2: Vertical Aspect Ratio / Body Switcher (`3:2`, `4:3`, `X Half`, `XPAN`)
 * with bright Nikon Yellow highlighted pill for the active mode.
 */
@Composable
private fun LeftAspectBodyCapsule(
    activeBody: CameraMode,
    onSelectBody: (CameraMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val bodies = listOf(
        CameraMode.X100VI to "3:2",
        CameraMode.MEDIUM_FORMAT to "4:3",
        CameraMode.X_HALF to "X Half",
        CameraMode.XPAN to "XPAN"
    )

    Column(
        modifier = modifier
            .width(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF07080C))
            .border(0.85.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag("left_aspect_body_capsule"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        bodies.forEach { (mode, label) ->
            val selected = mode == activeBody
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("top_body_${mode.name.lowercase()}")
                    .height(36.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) NikonZColors.YellowPrimary else Color.Transparent)
                    .clickable { onSelectBody(mode) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                    fontSize = 10.5.sp,
                    color = if (selected) Color(0xFF0A0B0F) else Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Left Bay Capsule 3: Vertical LUT Intensity Ruler (`LUT` at top, precision tick scale +
 * white circle knob with bright Nikon Yellow ring, live `%` readout at bottom).
 * Drag or tap to adjust LUT intensity from 0% to 100%, double-tap to reset to 100%.
 */
@Composable
private fun LeftLutIntensityCapsule(
    intensity: Float,
    interactive: Boolean,
    onIntensityChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    var isDragging by remember { mutableStateOf(false) }

    val latestIntensity by rememberUpdatedState(intensity.coerceIn(0f, 1f))
    val latestOnChange by rememberUpdatedState(onIntensityChange)
    val latestInteractive by rememberUpdatedState(interactive)

    var lastStepIdx by remember { mutableStateOf((intensity.coerceIn(0f, 1f) * 20f).roundToInt()) }
    LaunchedEffect(intensity) {
        if (!isDragging) {
            lastStepIdx = (intensity.coerceIn(0f, 1f) * 20f).roundToInt()
        }
    }

    fun emitIntensity(raw: Float) {
        val clamped = raw.coerceIn(0f, 1f)
        val pctInt = (clamped * 100f).roundToInt()
        val notchIdx = (pctInt / 5)
        if (notchIdx != lastStepIdx) {
            lastStepIdx = notchIdx
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        latestOnChange(pctInt / 100f)
    }

    Column(
        modifier = modifier
            .width(38.dp)
            .height(226.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(Color(0xFF07080C))
            .border(
                width = if (isDragging) 1.dp else 0.85.dp,
                color = if (isDragging) NikonZColors.YellowPrimary.copy(alpha = 0.65f)
                else Color.White.copy(alpha = 0.22f),
                shape = RoundedCornerShape(19.dp)
            )
            .padding(vertical = 8.dp)
            .testTag("left_lut_intensity_slider"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "LUT",
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.5.sp,
            color = Color.White.copy(alpha = 0.90f),
            maxLines = 1
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { pos ->
                            if (!latestInteractive) return@detectTapGestures
                            val padPx = 10.dp.toPx()
                            val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                            val fracFromBottom = (1f - ((pos.y - padPx) / usableH)).coerceIn(0f, 1f)
                            emitIntensity(fracFromBottom)
                        },
                        onDoubleTap = {
                            if (!latestInteractive) return@detectTapGestures
                            lastStepIdx = 20
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            latestOnChange(1.0f)
                        }
                    )
                }
                .pointerInput(Unit) {
                    var startVal = 1f
                    var cumDy = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            if (!latestInteractive) return@detectVerticalDragGestures
                            isDragging = true
                            startVal = latestIntensity
                            cumDy = 0f
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, dragAmount ->
                            if (!latestInteractive) return@detectVerticalDragGestures
                            change.consume()
                            cumDy += dragAmount
                            val padPx = 10.dp.toPx()
                            val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                            val delta = -cumDy / usableH
                            emitIntensity(startVal + delta)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .width(26.dp)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp)
            ) {
                val cx = size.width * 0.5f
                val h = size.height
                val clamped = intensity.coerceIn(0f, 1f)
                val knobY = h * (1f - clamped)

                // Subtle center hairline track
                drawLine(
                    color = Color.White.copy(alpha = 0.24f),
                    start = Offset(cx, 0f),
                    end = Offset(cx, h),
                    strokeWidth = 1.dp.toPx()
                )

                // Horizontal scale ticks (16 divisions, major ticks at 0%, 25%, 50%, 75%, 100%)
                val steps = 16
                for (i in 0..steps) {
                    val y = h * (i.toFloat() / steps.toFloat())
                    val isMajor = (i % 4 == 0)
                    val halfW = if (isMajor) 5.8.dp.toPx() else 2.8.dp.toPx()
                    val strokeW = if (isMajor) 1.25.dp.toPx() else 0.85.dp.toPx()
                    val alpha = if (isMajor) 0.78f else 0.36f
                    drawLine(
                        color = Color.White.copy(alpha = alpha),
                        start = Offset(cx - halfW, y),
                        end = Offset(cx + halfW, y),
                        strokeWidth = strokeW
                    )
                }

                // Knob matching mockup: dark outer halo + bright Nikon Yellow ring + solid white center
                drawCircle(
                    color = Color.Black.copy(alpha = 0.78f),
                    radius = 8.2.dp.toPx(),
                    center = Offset(cx, knobY)
                )
                drawCircle(
                    color = NikonZColors.YellowPrimary,
                    radius = 7.4.dp.toPx(),
                    center = Offset(cx, knobY),
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawCircle(
                    color = Color.White,
                    radius = 4.6.dp.toPx(),
                    center = Offset(cx, knobY)
                )
            }
        }

        Text(
            text = "${(intensity.coerceIn(0f, 1f) * 100f).roundToInt()}%",
            style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.90f),
            maxLines = 1,
            modifier = Modifier.testTag("left_lut_intensity_pct")
        )
    }
}

/**
 * Vertical Focal Length Capsule (`3x` -> `2x` -> `1x` -> `0.6x`) positioned cleanly along
 * the right inner edge of the center viewfinder, aligned vertically with the EV meter and Shutter.
 */
@Composable
private fun VerticalFocalCapsule(
    lenses: List<LensStop>,
    activeZoomRatio: Float,
    onSelectLens: (LensStop) -> Unit,
    modifier: Modifier = Modifier
) {
    val baseStops = if (lenses.isNotEmpty()) lenses.take(4) else listOf(
        LensStop("1x", 24, 1.0f),
        LensStop("2x", 50, 2.0f),
        LensStop("3x", 75, 3.0f)
    )
    // Display descending top-to-bottom (`3x`, `2x`, `1x`, `0.6x`) matching studio mockup
    val verticalStops = baseStops.reversed()

    Column(
        modifier = modifier
            .testTag("compact_focal_pill")
            .width(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(Color(0x9C0B0D12))
            .border(0.85.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(21.dp))
            .padding(vertical = 6.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        verticalStops.forEach { stop ->
            val selected = abs(activeZoomRatio - stop.zoomRatio) < 0.18f
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("focal_stop_${stop.zoomLabel}")
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.Transparent)
                    .clickable { onSelectLens(stop) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stop.zoomLabel,
                    style = OledMonoStyle.copy(
                        fontSize = if (stop.zoomLabel.length >= 4) 9.5.sp else 10.5.sp,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
                    ),
                    color = if (selected) Color(0xFF0A0B0F) else Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Right Pro Control Bay (exact mockup architecture):
 * - Top: Wide `ẢNH | VIDEO` segmented pill
 * - Middle: Tall Vertical EV Meter Capsule (`EV` top, yellow `0.0` bar, live `0.0` bottom readout) +
 *   Right thumb column (`[Tune] WB` pill -> 70dp Shutter -> Gallery + Flip)
 * - Bottom: Compact `< • ARRI LogC3... >` Quick LUT Switcher Pill
 */
@Composable
private fun RightStudioControlBay(
    state: FilmSimUiState,
    auxiliaryAlpha: Float,
    onSelectMediaType: (MediaCaptureType) -> Unit,
    onEvChange: (Float) -> Unit,
    onOpenColorAdjustTab: () -> Unit,
    onToggleLutSheet: () -> Unit,
    onShutter: () -> Unit,
    onOpenGallery: () -> Unit,
    onSwitchCamera: () -> Unit,
    onStepPreset: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val hasWbOrToneShift = abs(state.settings.toneTemp) > 0.02f ||
        abs(state.settings.toneTint) > 0.02f ||
        state.settings.wbKelvinEnabled ||
        abs(state.settings.quickContrast) > 0.02f ||
        abs(state.settings.quickHighlights) > 0.02f ||
        abs(state.settings.quickShadows) > 0.02f ||
        abs(state.settings.quickSaturation) > 0.02f
    val wbHighlighted = hasWbOrToneShift || (state.isLutDrawerOpen && state.activeLutSheetTab == 1)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
            )
            .padding(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
            .width(152.dp)
            .testTag("right_control_column"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. TOP: Wide ẢNH | VIDEO Switch Pill
        PhotoVideoSwitchPill(
            activeType = state.mediaCaptureType,
            isRecording = state.isRecordingVideo,
            onSelect = onSelectMediaType,
            modifier = Modifier.fillMaxWidth()
        )

        // 2. MIDDLE (weight 1f): Vertical EV Meter Capsule (left) + Centered Shutter Stack (right)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Tall Vertical Camera-Meter EV Capsule (`EV` top, `0.0` center yellow bar, live readout bottom)
            ShutterSideVerticalEvSlider(
                evOffset = state.settings.evOffset,
                evRange = state.hardwareEvRange,
                evStep = state.hardwareEvStep,
                interactive = !state.isLutDrawerOpen,
                onEvChange = onEvChange,
                modifier = Modifier.alpha(auxiliaryAlpha)
            )

            // Right: Centered Shutter Column (`[Tune] WB` pill -> 70dp Shutter dead-center -> Gallery + Flip)
            Column(
                modifier = Modifier.width(98.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Sleek Horizontal `[Tune] WB` Pill right above the Shutter button
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("shortcut_wb_color_pill")
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(
                            if (wbHighlighted) NikonZColors.YellowPrimary.copy(alpha = 0.22f)
                            else Color(0xFF0A0B0F)
                        )
                        .border(
                            width = if (wbHighlighted) 1.dp else 0.85.dp,
                            color = if (wbHighlighted) NikonZColors.YellowPrimary.copy(alpha = 0.85f)
                            else Color.White.copy(alpha = 0.24f),
                            shape = RoundedCornerShape(17.dp)
                        )
                        .clickable(onClick = onOpenColorAdjustTab)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = strings.tabColorAdjust,
                        tint = if (wbHighlighted) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (state.settings.wbKelvinEnabled) "${state.settings.wbKelvin}K" else "WB",
                        style = OledMonoStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        color = if (wbHighlighted) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.92f),
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Exact Vertical Center: Locked 70dp Clean Pro Shutter Button
                CleanProShutterButton(
                    onShutterClick = onShutter,
                    isVideoMode = state.mediaCaptureType == MediaCaptureType.VIDEO,
                    isRecordingVideo = state.isRecordingVideo,
                    timerCountdownSec = state.timerCountdownSec
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Gallery + Switch Camera Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val latestPhoto = state.recentPhotos.firstOrNull()
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("right_gallery_button")
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(Color(0xFF0A0B0F))
                            .border(1.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(13.dp))
                            .clickable(onClick = onOpenGallery),
                        contentAlignment = Alignment.Center
                    ) {
                        if (latestPhoto != null) {
                            if (latestPhoto.isVideo) {
                                VideoFrameThumbnail(
                                    uriString = latestPhoto.uriString,
                                    contentDescription = strings.galleryTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = strings.modeVideo,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            } else {
                                AsyncImage(
                                    model = Uri.parse(latestPhoto.uriString),
                                    contentDescription = strings.galleryTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Filled.PhotoLibrary,
                                contentDescription = strings.galleryTitle,
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("right_switch_camera_button")
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0A0B0F))
                            .border(1.dp, Color.White.copy(alpha = 0.32f), CircleShape)
                            .clickable(onClick = onSwitchCamera),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cameraswitch,
                            contentDescription = "Switch Camera",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // 3. BOTTOM: Compact `< • ARRI LogC3... >` Quick LUT Switcher Pill
        BottomRightLutQuickPill(
            state = state,
            interactive = !state.isLutDrawerOpen,
            onStepPreset = onStepPreset,
            onOpenLutFilmstrip = onToggleLutSheet,
            modifier = Modifier
                .fillMaxWidth()
                .alpha(auxiliaryAlpha)
        )
    }
}

/**
 * Bottom-Right Quick LUT Flip Pill (`<  • ARRI LogC3...  >`).
 * Tap `<` / `>` to step through presets live; tap the name to open the Filmstrip LUT sheet.
 */
@Composable
private fun BottomRightLutQuickPill(
    state: FilmSimUiState,
    interactive: Boolean,
    onStepPreset: (Int) -> Unit,
    onOpenLutFilmstrip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(Color(0xFF07080C))
            .border(0.85.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(19.dp))
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("quick_lut_prev_btn")
                .size(26.dp)
                .clip(CircleShape)
                .clickable(enabled = interactive) { onStepPreset(-1) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Previous LUT",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp)
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("viewfinder_lut_badge")
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = interactive, onClick = onOpenLutFilmstrip)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Color(state.activePreset.accentHex))
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (state.isShowingOriginal) strings.originalShortLabel
                else state.activePreset.shortDisplayName,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.5.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("quick_lut_next_btn")
                .size(26.dp)
                .clip(CircleShape)
                .clickable(enabled = interactive) { onStepPreset(1) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Next LUT",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Tall Symmetric Vertical Camera-Meter EV Capsule positioned directly left of the centered 70dp shutter button,
 * visually matching the left `LUT` intensity capsule (`EV` label at top, precision 1/3 EV ticks + yellow `0.0`
 * bar + crisp white dot in the center, and live numeric readout `0.0` / `+0.7` / `-1.0` at bottom).
 *
 * - Snaps smoothly to 1/3 EV notches (using active lens `evRange` & `evStep`), gently attracts to `0.0`
 *   within ±0.14 EV, fires `CLOCK_TICK` haptic on every crossed 1/3 EV notch, and resets immediately to `0.0`
 *   on double-tap.
 */
@Composable
private fun ShutterSideVerticalEvSlider(
    evOffset: Float,
    evRange: ClosedFloatingPointRange<Float>,
    evStep: Float,
    interactive: Boolean,
    onEvChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    var isDragging by remember { mutableStateOf(false) }

    val minEv = evRange.start.coerceAtMost(-1.0f)
    val maxEv = evRange.endInclusive.coerceAtLeast(1.0f)
    val span = (maxEv - minEv).coerceAtLeast(0.5f)
    val notchStep = if (evStep in 0.1f..0.55f) evStep else (1f / 3f)

    val latestEv by rememberUpdatedState(evOffset)
    val latestMin by rememberUpdatedState(minEv)
    val latestMax by rememberUpdatedState(maxEv)
    val latestSpan by rememberUpdatedState(span)
    val latestStep by rememberUpdatedState(notchStep)
    val latestInteractive by rememberUpdatedState(interactive)
    val latestOnEvChange by rememberUpdatedState(onEvChange)

    var lastNotchIndex by remember { mutableStateOf((evOffset / notchStep).roundToInt()) }
    LaunchedEffect(evOffset, notchStep) {
        if (!isDragging) {
            lastNotchIndex = (evOffset / notchStep).roundToInt()
        }
    }

    val isNonZero = abs(evOffset) > 0.05f
    val bottomLabelText = if (!isNonZero) {
        "0.0"
    } else {
        String.format(Locale.US, "%+.1f", evOffset)
    }

    fun applyRawEv(rawEv: Float) {
        val clamped = rawEv.coerceIn(latestMin, latestMax)
        // Gentle magnetic snap toward exact 0.0 within ±0.14 EV
        val snapped = if (abs(clamped) <= 0.14f) {
            0f
        } else {
            val idx = (clamped / latestStep).roundToInt()
            (idx * latestStep).coerceIn(latestMin, latestMax)
        }
        val notchIdx = (snapped / latestStep).roundToInt()
        if (notchIdx != lastNotchIndex) {
            lastNotchIndex = notchIdx
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        latestOnEvChange(snapped)
    }

    Column(
        modifier = modifier
            .width(38.dp)
            .height(216.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(Color(0xFF07080C))
            .border(
                width = if (isDragging) 1.dp else 0.85.dp,
                color = if (isDragging) NikonZColors.YellowPrimary.copy(alpha = 0.65f)
                else Color.White.copy(alpha = 0.22f),
                shape = RoundedCornerShape(19.dp)
            )
            .padding(vertical = 8.dp)
            .testTag("shutter_side_vertical_ev_slider"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "EV",
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.5.sp,
            color = if (isNonZero || isDragging) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.90f),
            maxLines = 1
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { pos ->
                            if (!latestInteractive) return@detectTapGestures
                            val padPx = 10.dp.toPx()
                            val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                            val fracFromBottom = (1f - ((pos.y - padPx) / usableH)).coerceIn(0f, 1f)
                            val targetEv = latestMin + fracFromBottom * latestSpan
                            applyRawEv(targetEv)
                        },
                        onDoubleTap = {
                            if (!latestInteractive) return@detectTapGestures
                            lastNotchIndex = 0
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            latestOnEvChange(0f)
                        }
                    )
                }
                .pointerInput(Unit) {
                    var dragStartEv = 0f
                    var cumulativeDy = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            if (!latestInteractive) return@detectVerticalDragGestures
                            isDragging = true
                            dragStartEv = latestEv
                            cumulativeDy = 0f
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, dragAmount ->
                            if (!latestInteractive) return@detectVerticalDragGestures
                            change.consume()
                            cumulativeDy += dragAmount
                            val padPx = 10.dp.toPx()
                            val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                            val deltaEv = (-cumulativeDy / usableH) * latestSpan
                            applyRawEv(dragStartEv + deltaEv)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .width(26.dp)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp)
            ) {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f

                fun evToY(v: Float): Float {
                    val norm = ((v - minEv) / span).coerceIn(0f, 1f)
                    return h * (1f - norm)
                }

                val zeroY = evToY(0f)
                val currentY = evToY(evOffset)

                // Subtle center hairline rail
                drawLine(
                    color = Color.White.copy(alpha = 0.24f),
                    start = Offset(cx, 0f),
                    end = Offset(cx, h),
                    strokeWidth = 1.dp.toPx()
                )

                // Camera-meter 1/3 EV ticks across active hardware range
                val minThirds = (minEv * 3f).roundToInt()
                val maxThirds = (maxEv * 3f).roundToInt()
                for (tIdx in minThirds..maxThirds) {
                    val tickEv = tIdx / 3f
                    val y = evToY(tickEv)
                    val isZero = tIdx == 0
                    val isMajor = (tIdx % 3) == 0

                    val halfLen = when {
                        isZero -> 8.2.dp.toPx()
                        isMajor -> 5.5.dp.toPx()
                        else -> 2.8.dp.toPx()
                    }
                    val strokeW = when {
                        isZero -> 1.8.dp.toPx()
                        isMajor -> 1.15.dp.toPx()
                        else -> 0.85.dp.toPx()
                    }
                    val tickColor = when {
                        isZero -> NikonZColors.YellowPrimary
                        isMajor -> Color.White.copy(alpha = 0.78f)
                        else -> Color.White.copy(alpha = 0.36f)
                    }

                    drawLine(
                        color = tickColor,
                        start = Offset(cx - halfLen, y),
                        end = Offset(cx + halfLen, y),
                        strokeWidth = strokeW
                    )
                }

                // Active exposure offset bar between 0.0 and current EV
                if (isNonZero) {
                    drawLine(
                        color = NikonZColors.YellowPrimary,
                        start = Offset(cx, zeroY),
                        end = Offset(cx, currentY),
                        strokeWidth = 2.4.dp.toPx()
                    )
                }

                // Precision camera-meter indicator dot (crisp white at 0.0, Nikon Yellow when adjusted)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.70f),
                    radius = if (isDragging) 6.2.dp.toPx() else 5.0.dp.toPx(),
                    center = Offset(cx, currentY)
                )
                drawCircle(
                    color = if (isNonZero || isDragging) NikonZColors.YellowPrimary else Color.White,
                    radius = if (isDragging) 4.6.dp.toPx() else 3.8.dp.toPx(),
                    center = Offset(cx, currentY)
                )
            }
        }

        Text(
            text = bottomLabelText,
            style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
            color = if (isNonZero) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.90f),
            maxLines = 1,
            modifier = Modifier.testTag("shutter_side_ev_readout")
        )
    }
}

/**
 * Interactive Tap-to-Focus Reticle + Mini Inline EV Exposure Slider.
 * - FOCUSING: pulsing Nikon Yellow corner square reticle.
 * - LOCKED: crisp Green/White locked focus frame.
 * - AE_ONLY (Fixed Focus 0.6x Ultrawide / Front): crisp White/Amber spot-AE circle.
 */
@Composable
private fun TapFocusReticleWithEvOverlay(
    focusState: FocusTapState,
    evOffset: Float,
    hardwareEvRange: ClosedFloatingPointRange<Float>,
    onEvChange: (Float) -> Unit,
    onDragStateChange: (Boolean) -> Unit
) {
    if (focusState.status == FocusRingStatus.IDLE) return

    val infiniteTransition = rememberInfiniteTransition(label = "focus_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360),
            repeatMode = RepeatMode.Reverse
        ),
        label = "focus_pulse_alpha"
    )

    val latestEv by rememberUpdatedState(evOffset)
    val latestOnEvChange by rememberUpdatedState(onEvChange)
    val latestOnDragStateChange by rememberUpdatedState(onDragStateChange)

    val ringColor = when (focusState.status) {
        FocusRingStatus.FOCUSING -> NikonZColors.YellowPrimary
        FocusRingStatus.LOCKED -> FilmColors.FocusGreen
        FocusRingStatus.AE_ONLY -> Color.White
        FocusRingStatus.IDLE -> Color.Transparent
    }
    val ringAlpha = if (focusState.status == FocusRingStatus.FOCUSING) pulseAlpha else 0.95f

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val pxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val pxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val centerX = (focusState.x * pxW).toInt()
        val centerY = (focusState.y * pxH).toInt()
        val placeEvOnLeft = focusState.x > 0.72f

        val density = LocalDensity.current
        val reticleSizeDp = 64.dp
        val reticleHalfPx = with(density) { (reticleSizeDp / 2).roundToPx() }
        val evBarOffsetPx = with(density) { 46.dp.roundToPx() }
        val evBarHalfHeightPx = with(density) { 56.dp.roundToPx() }
        val evBarHalfWidthPx = with(density) { 18.dp.roundToPx() }

        // 1. Focus / AE Reticle centered on exact tap point
        Box(
            modifier = Modifier
                .offset { IntOffset(centerX - reticleHalfPx, centerY - reticleHalfPx) }
                .size(reticleSizeDp)
                .alpha(ringAlpha)
                .testTag("tap_focus_reticle"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 2.4.dp.toPx()
                val pad = 3.dp.toPx()
                if (focusState.status == FocusRingStatus.AE_ONLY) {
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.40f),
                        radius = size.minDimension * 0.44f,
                        style = Stroke(width = strokeW + 2f)
                    )
                    drawCircle(
                        color = ringColor,
                        radius = size.minDimension * 0.44f,
                        style = Stroke(width = strokeW)
                    )
                } else {
                    val boxSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.40f),
                        topLeft = Offset(pad, pad),
                        size = boxSize,
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        style = Stroke(width = strokeW + 2f)
                    )
                    drawRoundRect(
                        color = ringColor,
                        topLeft = Offset(pad, pad),
                        size = boxSize,
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        style = Stroke(width = strokeW)
                    )
                    val tick = 7.dp.toPx()
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val tickColor = if (focusState.status == FocusRingStatus.LOCKED) Color.White else ringColor
                    drawLine(tickColor, Offset(cx, pad), Offset(cx, pad + tick), strokeW * 0.85f)
                    drawLine(tickColor, Offset(cx, size.height - pad), Offset(cx, size.height - pad - tick), strokeW * 0.85f)
                    drawLine(tickColor, Offset(pad, cy), Offset(pad + tick, cy), strokeW * 0.85f)
                    drawLine(tickColor, Offset(size.width - pad, cy), Offset(size.width - pad - tick, cy), strokeW * 0.85f)
                }
            }
            if (focusState.status == FocusRingStatus.AE_ONLY) {
                Text(
                    text = "AE",
                    style = OledMonoStyle.copy(fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold),
                    color = NikonZColors.YellowPrimary
                )
            }
        }

        // 2. Mini Vertical EV Scrubber right beside the focus ring
        val evX = if (placeEvOnLeft) {
            (centerX - evBarOffsetPx - evBarHalfWidthPx).coerceAtLeast(8)
        } else {
            (centerX + evBarOffsetPx - evBarHalfWidthPx).coerceAtMost((pxW - evBarHalfWidthPx * 2 - 8).toInt().coerceAtLeast(8))
        }
        val evY = (centerY - evBarHalfHeightPx).coerceIn(
            12,
            (pxH - evBarHalfHeightPx * 2 - 12).toInt().coerceAtLeast(12)
        )

        Column(
            modifier = Modifier
                .offset { IntOffset(evX, evY) }
                .width(36.dp)
                .height(112.dp)
                .testTag("tap_focus_mini_ev_slider")
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { latestOnDragStateChange(true) },
                        onDragEnd = { latestOnDragStateChange(false) },
                        onDragCancel = { latestOnDragStateChange(false) }
                    ) { change, dragAmount ->
                        change.consume()
                        val spanEv = (hardwareEvRange.endInclusive - hardwareEvRange.start).coerceAtLeast(1f)
                        val deltaEv = (-dragAmount.y / 110f) * (spanEv * 0.5f)
                        val next = (latestEv + deltaEv).coerceIn(hardwareEvRange.start, hardwareEvRange.endInclusive)
                        latestOnEvChange(next)
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val trackX = size.width / 2f
                    val topY = 8.dp.toPx()
                    val bottomY = size.height - 8.dp.toPx()
                    val spanEv = (hardwareEvRange.endInclusive - hardwareEvRange.start).coerceAtLeast(0.5f)
                    val norm = ((evOffset.coerceIn(hardwareEvRange.start, hardwareEvRange.endInclusive) - hardwareEvRange.start) / spanEv).coerceIn(0f, 1f)
                    val thumbY = bottomY - norm * (bottomY - topY)

                    drawLine(
                        color = Color.Black.copy(alpha = 0.48f),
                        start = Offset(trackX, topY),
                        end = Offset(trackX, bottomY),
                        strokeWidth = 3.5.dp.toPx()
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.65f),
                        start = Offset(trackX, topY),
                        end = Offset(trackX, bottomY),
                        strokeWidth = 1.6.dp.toPx()
                    )
                    val midY = (topY + bottomY) / 2f
                    drawLine(
                        color = NikonZColors.YellowPrimary,
                        start = Offset(trackX - 4.dp.toPx(), midY),
                        end = Offset(trackX + 4.dp.toPx(), midY),
                        strokeWidth = 1.5.dp.toPx()
                    )
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.55f),
                        radius = 7.5.dp.toPx(),
                        center = Offset(trackX, thumbY)
                    )
                    drawCircle(
                        color = NikonZColors.YellowPrimary,
                        radius = 5.5.dp.toPx(),
                        center = Offset(trackX, thumbY)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.WbSunny,
                    contentDescription = "EV",
                    tint = NikonZColors.YellowPrimary,
                    modifier = Modifier.size(10.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = String.format(Locale.US, "%+.1f", evOffset),
                    style = OledMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}
