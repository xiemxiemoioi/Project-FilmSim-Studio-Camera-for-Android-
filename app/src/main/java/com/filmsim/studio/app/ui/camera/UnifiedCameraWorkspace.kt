package com.filmsim.studio.app.ui.camera

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import com.filmsim.studio.app.data.ShutterSoundMode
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
 * Pro Rangefinder / Cinema Deck Landscape Camera Workspace.
 *
 * Ergonomic two-thumb architecture with direct 1-tap outer shortcuts (zero menu hunting):
 * 1. LEFT THUMB RAIL (48dp frosted glass dock): Instant 1-tap Flash, Grid, Timer, 3D Skeleton, Settings.
 * 2. TOP HUD STRIP: Direct 1-tap Aspect/Body selector (`3:2 | 4:3 | X Half | XPAN`),
 *    1-tap Shutter Audio switcher (`Nikon Cơ | Nhẹ | Tắt`), and crisp live exposure readout.
 * 3. BOTTOM CREATIVE DECK (between left rail & right shutter deck):
 *    - Instant `< LUT >` quick film switcher pill (tap arrows to flip looks live, tap title to open Filmstrip)
 *    - Focal length stop pills (`1x • 2x • 3x`)
 *    - Inline 1-tap `EV` quick scrubber pill + direct `WB / Màu` button jumping straight to the 2D WB Shift pad!
 * 4. RIGHT THUMB GRIP COLUMN (108dp): `Ảnh | Video`, 46dp `Màu / LUT` indicator, 70dp Shutter, 44x44dp Gallery + Flip.
 */
@Composable
fun UnifiedCameraWorkspace(
    state: FilmSimUiState,
    glEngine: FilmGlEngine,
    onSelectBody: (CameraMode) -> Unit,
    onCycleFlash: () -> Unit,
    onCycleGrid: () -> Unit,
    onCycleTimer: () -> Unit,
    onCycleShutterSound: () -> Unit,
    onOpenSettings: () -> Unit,
    onStepPreset: (Int) -> Unit,
    onOpenLutTab: (Int) -> Unit,
    onCloseLutSheet: () -> Unit,
    onEvChange: (Float) -> Unit,
    onSelectMediaType: (MediaCaptureType) -> Unit,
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
    var isQuickEvOpen by remember { mutableStateOf(false) }
    var isDraggingFocusEv by remember { mutableStateOf(false) }

    val latestLutDrawerOpen by rememberUpdatedState(state.isLutDrawerOpen)
    val latestQuickEvOpen by rememberUpdatedState(isQuickEvOpen)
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

    // Automatically close inline EV bar when LUT/Color sheet opens
    LaunchedEffect(state.isLutDrawerOpen) {
        if (state.isLutDrawerOpen) isQuickEvOpen = false
    }

    val activeBody = if (state.settings.activeCameraMode.isShootingBody) {
        state.settings.activeCameraMode
    } else {
        CameraMode.X100VI
    }

    val quartzDateString = remember {
        SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050608))
            .testTag("unified_camera_workspace")
    ) {
        // 1. FULL-BLEED ADAPTIVE LIVE VIEWFINDER STAGE
        val viewportModifier = when (activeBody) {
            CameraMode.X100VI -> Modifier.fillMaxSize()
            CameraMode.X_HALF -> Modifier
                .fillMaxHeight()
                .aspectRatio(2f / 3f, matchHeightConstraintsFirst = true)
            CameraMode.MEDIUM_FORMAT -> Modifier
                .fillMaxHeight()
                .aspectRatio(4f / 3f, matchHeightConstraintsFirst = true)
            CameraMode.XPAN -> Modifier
                .fillMaxWidth()
                .aspectRatio(65f / 24f, matchHeightConstraintsFirst = false)
            else -> Modifier.fillMaxSize()
        }

        // Direct pointerInput(Unit) on LiveCameraViewport (below HUD buttons, zero transparent overlay interception)
        LiveCameraViewport(
            engine = glEngine,
            modifier = viewportModifier
                .align(Alignment.Center)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            if (latestLutDrawerOpen) {
                                latestOnCloseLutSheet()
                            }
                            if (latestQuickEvOpen) {
                                isQuickEvOpen = false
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

            // Crisp Tap-to-Focus Ring (pulsing yellow focusing -> green/white locked / AE spot) + Mini EV Bar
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

        // Subtle left & right feathered scrims for razor-sharp floating icon readability
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(74.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Black.copy(alpha = 0.44f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(138.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f))
                    )
                )
        )

        // 2. SAFE-AREA PRO RANGEFINDER DECK OVERLAY
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // A. LEFT THUMB QUICK-SHORTCUT DOCK (Flash, Grid, Timer, Settings)
            LeftQuickShortcutRail(
                state = state,
                onCycleFlash = onCycleFlash,
                onCycleGrid = onCycleGrid,
                onCycleTimer = onCycleTimer,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.align(Alignment.CenterStart)
            )

            // B. TOP QUICK BAR: 1-Tap Aspect/Body Switcher + 1-Tap Shutter Sound + Compact Exposure Readout
            if (state.isRecordingVideo) {
                VideoRecordingHudPill(
                    durationMs = state.recordingDurationMs,
                    audioEnabled = state.isRecordingAudioActive,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(start = 60.dp, end = 120.dp)
                )
            } else {
                TopCinemaDeckStrip(
                    activeBody = activeBody,
                    state = state,
                    onSelectBody = onSelectBody,
                    onCycleShutterSound = onCycleShutterSound,
                    onOpenReloadRoll = onOpenReloadRoll,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(start = 60.dp, end = 120.dp)
                )
            }

            // C. INLINE QUICK EV SCRUBBER (appears smoothly above bottom deck on 1-tap of EV pill)
            AnimatedVisibility(
                visible = isQuickEvOpen && !state.isLutDrawerOpen,
                enter = fadeIn(tween(150)) + slideInVertically(tween(170)) { it / 2 },
                exit = fadeOut(tween(130)) + slideOutVertically(tween(140)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 62.dp, end = 152.dp, bottom = 54.dp)
            ) {
                QuickInlineEvBar(
                    evOffset = state.settings.evOffset,
                    hardwareEvRange = state.hardwareEvRange,
                    onEvChange = onEvChange,
                    onReset = { onEvChange(0f) }
                )
            }

            // D. BOTTOM CREATIVE DECK: < LUT > Quick Flip + Focal Pills + EV + Direct WB/Color Tab Button
            AnimatedVisibility(
                visible = !state.isLutDrawerOpen,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 62.dp, end = 122.dp)
            ) {
                BottomCreativeShortcutsBar(
                    state = state,
                    isQuickEvOpen = isQuickEvOpen,
                    onStepPreset = onStepPreset,
                    onOpenLutFilmstrip = { onOpenLutTab(0) },
                    onSelectLens = onSelectLens,
                    onToggleQuickEv = { isQuickEvOpen = !isQuickEvOpen },
                    onOpenColorAdjustTab = {
                        isQuickEvOpen = false
                        onOpenLutTab(1)
                    }
                )
            }

            // E. QUICK VERTICAL CAMERA-METER EV SLIDER (~16dp left of centered 70dp shutter, hides smoothly when LUT sheet opens)
            AnimatedVisibility(
                visible = !state.isLutDrawerOpen,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    // Right column is 108dp wide; centered 70dp shutter's left edge sits at 89dp from right edge -> 105dp = exact 16dp gap
                    .padding(end = 105.dp)
            ) {
                ShutterSideVerticalEvSlider(
                    evOffset = state.settings.evOffset,
                    evRange = state.hardwareEvRange,
                    evStep = state.hardwareEvStep,
                    onEvChange = onEvChange
                )
            }

            // F. RIGHT THUMB GRIP COLUMN (108dp): Ảnh|Video, 46dp LUT, 70dp Shutter, 44x44dp Gallery + Flip
            FloatingRightGlassControls(
                state = state,
                onSelectMediaType = onSelectMediaType,
                onToggleLutSheet = { onOpenLutTab(0) },
                onShutter = onShutter,
                onOpenGallery = onOpenGallery,
                onSwitchCamera = onSwitchCamera,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

/**
 * Ergonomic Left-Edge Vertical Frosted Capsule Dock (48dp wide).
 * Gives instant 1-tap access to Flash, Grid, Timer, and Settings under the left thumb.
 */
@Composable
private fun LeftQuickShortcutRail(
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
    val gridBadge = when (state.settings.gridMode) {
        GridMode.OFF -> ""
        GridMode.THIRDS -> "3x3"
        GridMode.GOLDEN -> "φ"
    }
    val timerBadge = when (state.settings.timerMode) {
        TimerMode.OFF -> ""
        TimerMode.SEC_3 -> "3s"
        TimerMode.SEC_10 -> "10s"
    }

    Column(
        modifier = modifier
            .width(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0x880B0D13))
            .border(0.9.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .padding(vertical = 3.dp)
            .testTag("left_quick_shortcut_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        RailShortcutButton(
            icon = flashIcon,
            badge = flashBadge,
            contentDescription = "Flash",
            active = state.settings.flashMode == FlashMode.ON,
            tag = "shortcut_flash_btn",
            onClick = onCycleFlash
        )
        RailShortcutButton(
            icon = gridIcon,
            badge = gridBadge,
            contentDescription = strings.quickGrid,
            active = state.settings.gridMode != GridMode.OFF,
            tag = "shortcut_grid_btn",
            onClick = onCycleGrid
        )
        RailShortcutButton(
            icon = Icons.Filled.Timer,
            badge = timerBadge,
            contentDescription = strings.quickTimer,
            active = state.settings.timerMode != TimerMode.OFF,
            tag = "shortcut_timer_btn",
            onClick = onCycleTimer
        )

        // Subtle divider before Studio Settings gear
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(0.8.dp)
                .background(Color.White.copy(alpha = 0.14f))
        )

        RailShortcutButton(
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
private fun RailShortcutButton(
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
            .size(38.dp)
            .clip(CircleShape)
            .background(
                if (active) NikonZColors.YellowPrimary.copy(alpha = 0.22f)
                else Color.Transparent
            )
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) NikonZColors.YellowPrimary.copy(alpha = 0.78f) else Color.Transparent,
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(18.dp)
        )
        if (badge.isNotEmpty()) {
            Text(
                text = badge,
                style = OledMonoStyle.copy(fontSize = 7.sp, fontWeight = FontWeight.ExtraBold),
                color = if (active) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.90f),
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp)
            )
        }
    }
}

/**
 * Floating Top Cinema Deck Strip:
 * - Direct 1-tap Aspect/Body Segmented Pill (`3:2 | 4:3 | X Half | XPAN`)
 * - 1-tap Shutter Audio Toggle Pill (`Z-MECH | NHẸ | TẮT`)
 * - Clean, ultra-compact Exposure Readout (`1/250 • F1.8 • ISO 200` or `1080p 60`)
 */
@Composable
private fun TopCinemaDeckStrip(
    activeBody: CameraMode,
    state: FilmSimUiState,
    onSelectBody: (CameraMode) -> Unit,
    onCycleShutterSound: () -> Unit,
    onOpenReloadRoll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val bodies = listOf(
        CameraMode.X100VI to "3:2",
        CameraMode.MEDIUM_FORMAT to "4:3",
        CameraMode.X_HALF to "X Half",
        CameraMode.XPAN to "XPAN"
    )

    val (soundIcon, soundLabel, soundActive) = when (state.settings.shutterSoundMode) {
        ShutterSoundMode.NIKON_MECHANICAL -> Triple(Icons.Filled.VolumeUp, strings.shutterNikonMech, true)
        ShutterSoundMode.SOFT -> Triple(Icons.Filled.VolumeDown, strings.shutterSoft, true)
        ShutterSoundMode.CUSTOM -> Triple(
            Icons.Filled.VolumeUp,
            state.settings.customShutterAudioName.ifBlank { strings.shutterCustomLabel }.take(12),
            true
        )
        ShutterSoundMode.OFF -> Triple(Icons.Filled.VolumeOff, strings.shutterMute, false)
    }

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .testTag("top_cinema_deck_strip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Direct 1-tap Aspect Ratio / Body Switcher
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0x880B0D13))
                .border(0.85.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                .padding(2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            bodies.forEach { (mode, label) ->
                val selected = mode == activeBody
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("top_body_${mode.name.lowercase()}")
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) NikonZColors.YellowPrimary else Color.Transparent)
                        .clickable { onSelectBody(mode) }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (selected) Color(0xFF0E0F14) else Color.White.copy(alpha = 0.84f),
                        maxLines = 1
                    )
                }
            }
        }

        // 2. Direct 1-tap Mechanical Shutter Sound Toggle Pill
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("top_shutter_sound_pill")
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0x840B0D13))
                .border(
                    width = 0.85.dp,
                    color = if (soundActive) NikonZColors.YellowPrimary.copy(alpha = 0.48f)
                    else Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onCycleShutterSound)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = soundIcon,
                contentDescription = strings.shutterSoundModeLabel,
                tint = if (soundActive) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.56f),
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = soundLabel,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 9.5.sp,
                color = if (soundActive) Color.White else Color.White.copy(alpha = 0.62f),
                maxLines = 1
            )
        }

        // 3. Compact Exposure / Video FPS Telemetry Pill
        val telemetryText = if (state.mediaCaptureType == MediaCaptureType.VIDEO) {
            "1080p • ${state.negotiatedFps}fps"
        } else {
            "${state.telemetry.shutterFormatted} • ${state.telemetry.apertureFormatted} • ISO ${state.telemetry.iso}"
        }
        Text(
            text = telemetryText,
            style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x660B0D13))
                .border(0.7.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .padding(horizontal = 9.dp, vertical = 5.dp)
        )

        // X Half Roll Counter only in X Half mode
        if (activeBody == CameraMode.X_HALF) {
            Text(
                text = String.format(
                    Locale.US,
                    "%02d/%d",
                    state.settings.rollShotCount,
                    state.settings.rollCapacity
                ),
                style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                color = FilmColors.OledAmber,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("xhalf_roll_counter")
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x840B0D13))
                    .border(0.8.dp, FilmColors.OledAmber.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenReloadRoll)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }
    }
}

/**
 * Bottom Creative Shortcuts Bar (between Left Rail and Right Shutter Deck):
 * 1. Instant `< LUT Name >` Quick-Flip Pill (tap arrows to cycle presets live, tap label to open Filmstrip)
 * 2. Focal Length Stop Pill (`1x • 2x • 3x`)
 * 3. Direct `EV` Quick Toggle Pill + Direct `WB / Màu` Shortcut (jumps straight to 2D WB Shift & Color Adjust tab)
 */
@Composable
private fun BottomCreativeShortcutsBar(
    state: FilmSimUiState,
    isQuickEvOpen: Boolean,
    onStepPreset: (Int) -> Unit,
    onOpenLutFilmstrip: () -> Unit,
    onSelectLens: (LensStop) -> Unit,
    onToggleQuickEv: () -> Unit,
    onOpenColorAdjustTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val hasEvShift = abs(state.settings.evOffset) > 0.05f
    val hasWbOrToneShift = abs(state.settings.toneTemp) > 0.02f ||
        abs(state.settings.toneTint) > 0.02f ||
        state.settings.wbKelvinEnabled ||
        abs(state.settings.quickContrast) > 0.02f ||
        abs(state.settings.quickHighlights) > 0.02f ||
        abs(state.settings.quickShadows) > 0.02f ||
        abs(state.settings.quickSaturation) > 0.02f

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .testTag("bottom_creative_shortcuts_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Instant < LUT > Quick Switcher Pill
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0x8E0B0D13))
                .border(0.9.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("quick_lut_prev_btn")
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onStepPreset(-1) },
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
                    .minimumInteractiveComponentSize()
                    .testTag("viewfinder_lut_badge")
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenLutFilmstrip)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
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
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 108.dp)
                )
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("quick_lut_next_btn")
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onStepPreset(1) },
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

        // 2. Focal Length Stop Pill (1x • 2x • 3x)
        UltraMinimalFocalPill(
            lenses = state.availableLenses,
            activeZoomRatio = state.activeZoomRatio,
            onSelectLens = onSelectLens
        )

        // 3. Direct 1-Tap Quick EV Pill
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("shortcut_ev_pill")
                .clip(RoundedCornerShape(18.dp))
                .background(
                    when {
                        isQuickEvOpen -> NikonZColors.YellowPrimary.copy(alpha = 0.24f)
                        hasEvShift -> Color(0x9812141C)
                        else -> Color(0x880B0D13)
                    }
                )
                .border(
                    width = if (isQuickEvOpen || hasEvShift) 1.dp else 0.85.dp,
                    color = when {
                        isQuickEvOpen -> NikonZColors.YellowPrimary
                        hasEvShift -> NikonZColors.YellowPrimary.copy(alpha = 0.65f)
                        else -> Color.White.copy(alpha = 0.16f)
                    },
                    shape = RoundedCornerShape(18.dp)
                )
                .clickable(onClick = onToggleQuickEv)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Exposure,
                contentDescription = "EV",
                tint = if (isQuickEvOpen || hasEvShift) NikonZColors.YellowPrimary else Color.White,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (hasEvShift) String.format(Locale.US, "%+.1f", state.settings.evOffset) else "EV",
                style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = if (isQuickEvOpen || hasEvShift) NikonZColors.YellowPrimary else Color.White,
                maxLines = 1
            )
        }

        // 4. Direct 1-Tap WB / Color Adjust Shortcut (opens straight to 2D WB Shift & Sliders tab!)
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("shortcut_wb_color_pill")
                .clip(RoundedCornerShape(18.dp))
                .background(
                    if (hasWbOrToneShift) NikonZColors.YellowPrimary.copy(alpha = 0.20f)
                    else Color(0x880B0D13)
                )
                .border(
                    width = if (hasWbOrToneShift) 1.dp else 0.85.dp,
                    color = if (hasWbOrToneShift) NikonZColors.YellowPrimary.copy(alpha = 0.78f)
                    else Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(18.dp)
                )
                .clickable(onClick = onOpenColorAdjustTab)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = strings.tabColorAdjust,
                tint = if (hasWbOrToneShift) NikonZColors.YellowPrimary else Color.White,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (state.settings.wbKelvinEnabled) "${state.settings.wbKelvin}K" else "WB",
                style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = if (hasWbOrToneShift) NikonZColors.YellowPrimary else Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickInlineEvBar(
    evOffset: Float,
    hardwareEvRange: ClosedFloatingPointRange<Float>,
    onEvChange: (Float) -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier
            .widthIn(min = 240.dp, max = 330.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xD80D0F16))
            .border(0.9.dp, NikonZColors.YellowPrimary.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag("quick_inline_ev_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "EV",
            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.ExtraBold),
            color = NikonZColors.YellowPrimary
        )
        Slider(
            value = evOffset.coerceIn(hardwareEvRange.start, hardwareEvRange.endInclusive),
            onValueChange = onEvChange,
            valueRange = hardwareEvRange,
            colors = SliderDefaults.colors(
                thumbColor = NikonZColors.YellowPrimary,
                activeTrackColor = NikonZColors.YellowPrimary,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .testTag("quick_inline_ev_slider")
        )
        Text(
            text = String.format(Locale.US, "%+.1f", evOffset),
            style = OledMonoStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
            color = Color.White,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onReset)
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )
    }
}

/**
 * Slim Vertical Camera-Meter EV Slider positioned ~16dp directly left of the centered 70dp shutter button.
 *
 * - Ruler height: 152dp, ergonomic touch zone: 38dp wide, centered strictly on the shutter's horizontal axis.
 * - Draws precision 1/3 EV minor ticks, 1.0 EV major ticks, and a prominent `0.0` center reference mark.
 * - Displays compact value readout (`+0.7`, `-1.0`, `0.0`) when dragging or whenever EV != 0.
 * - Snaps smoothly to 1/3 EV notches (using active lens `evRange` & `evStep`), gently attracts to `0.0`
 *   within ±0.14 EV, fires `CLOCK_TICK` haptic on every crossed 1/3 EV notch, and resets immediately to `0.0`
 *   on double-tap.
 */
@Composable
private fun ShutterSideVerticalEvSlider(
    evOffset: Float,
    evRange: ClosedFloatingPointRange<Float>,
    evStep: Float,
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
    val latestOnEvChange by rememberUpdatedState(onEvChange)

    var lastNotchIndex by remember { mutableStateOf((evOffset / notchStep).roundToInt()) }
    LaunchedEffect(evOffset, notchStep) {
        if (!isDragging) {
            lastNotchIndex = (evOffset / notchStep).roundToInt()
        }
    }

    val isNonZero = abs(evOffset) > 0.05f
    val showReadout = isDragging || isNonZero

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

    Box(
        modifier = modifier
            .width(38.dp)
            .height(152.dp)
            .testTag("shutter_side_vertical_ev_slider"),
        contentAlignment = Alignment.Center
    ) {
        // Floating compact EV readout above the ruler (offset keeps 0.0 mark locked to shutter centerline)
        if (showReadout) {
            val labelText = if (abs(evOffset) <= 0.05f) {
                "0.0"
            } else {
                String.format(Locale.US, "%+.1f", evOffset)
            }
            Text(
                text = labelText,
                style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold),
                color = if (isNonZero) NikonZColors.YellowPrimary else Color.White,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-20).dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xC80B0D13))
                    .border(
                        width = 0.75.dp,
                        color = if (isNonZero) NikonZColors.YellowPrimary.copy(alpha = 0.65f)
                        else Color.White.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 5.dp, vertical = 1.5.dp)
                    .testTag("shutter_side_ev_readout")
            )
        }

        // Interactive 38dp x 152dp touch zone with vertical drag, tap-to-jump, and double-tap 0.0 reset
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(19.dp))
                .background(
                    if (isDragging) Color(0x6E0B0D13)
                    else Color(0x2E0B0D13)
                )
                .border(
                    width = if (isDragging) 0.9.dp else 0.55.dp,
                    color = if (isDragging) NikonZColors.YellowPrimary.copy(alpha = 0.50f)
                    else Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(19.dp)
                )
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { pos ->
                            val padPx = 12.dp.toPx()
                            val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                            val fracFromBottom = (1f - ((pos.y - padPx) / usableH)).coerceIn(0f, 1f)
                            val targetEv = latestMin + fracFromBottom * latestSpan
                            applyRawEv(targetEv)
                        },
                        onDoubleTap = {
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
                            isDragging = true
                            dragStartEv = latestEv
                            cumulativeDy = 0f
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            cumulativeDy += dragAmount
                            val padPx = 12.dp.toPx()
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
                    .padding(vertical = 12.dp)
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
                    color = Color.White.copy(alpha = 0.20f),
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
                        isZero -> 8.5.dp.toPx()
                        isMajor -> 5.5.dp.toPx()
                        else -> 3.0.dp.toPx()
                    }
                    val strokeW = when {
                        isZero -> 1.8.dp.toPx()
                        isMajor -> 1.15.dp.toPx()
                        else -> 0.85.dp.toPx()
                    }
                    val tickColor = when {
                        isZero -> if (!isNonZero) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.92f)
                        isMajor -> Color.White.copy(alpha = 0.72f)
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

                // Precision camera-meter indicator dot/thumb
                drawCircle(
                    color = Color.Black.copy(alpha = 0.60f),
                    radius = if (isDragging) 6.5.dp.toPx() else 5.2.dp.toPx(),
                    center = Offset(cx, currentY)
                )
                drawCircle(
                    color = if (isNonZero || isDragging) NikonZColors.YellowPrimary else Color.White,
                    radius = if (isDragging) 4.8.dp.toPx() else 3.6.dp.toPx(),
                    center = Offset(cx, currentY)
                )
            }
        }
    }
}

@Composable
private fun UltraMinimalFocalPill(
    lenses: List<LensStop>,
    activeZoomRatio: Float,
    onSelectLens: (LensStop) -> Unit,
    modifier: Modifier = Modifier
) {
    val displayStops = if (lenses.isNotEmpty()) lenses.take(4) else listOf(
        LensStop("1x", 24, 1.0f),
        LensStop("2x", 50, 2.0f),
        LensStop("3x", 75, 3.0f)
    )
    Row(
        modifier = modifier
            .testTag("compact_focal_pill")
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x880B0D13))
            .border(0.85.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
            .padding(horizontal = 3.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        displayStops.forEach { stop ->
            val selected = abs(activeZoomRatio - stop.zoomRatio) < 0.18f
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("focal_stop_${stop.zoomLabel}")
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.Transparent)
                    .clickable { onSelectLens(stop) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stop.zoomLabel,
                    style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = if (selected) Color(0xFF0E0E13) else Color.White.copy(alpha = 0.86f),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Interactive Tap-to-Focus Reticle + Mini Inline EV Exposure Slider.
 * - FOCUSING: pulsing Nikon Yellow corner square reticle.
 * - LOCKED: crisp Green/White locked focus frame.
 * - AE_ONLY (Fixed Focus 0.6x Ultrawide / Front): crisp White/Amber spot-AE circle.
 * - Accompanying mini vertical EV scrubber appears cleanly right beside the focus ring
 *   (flipping to the left side when tapped near the right edge of the viewfinder).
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

        val reticleSizeDp = 64.dp
        val reticleHalfPx = with(androidx.compose.ui.platform.LocalDensity.current) { (reticleSizeDp / 2).roundToPx() }
        val evBarOffsetPx = with(androidx.compose.ui.platform.LocalDensity.current) { 46.dp.roundToPx() }
        val evBarHalfHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.roundToPx() }
        val evBarHalfWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) { 18.dp.roundToPx() }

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
                    // Circular spot-AE ring for Fixed Focus lenses (0.6x / Front)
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
                    // Crisp pro rangefinder focus square with inner ticks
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

                    // Subtle dark shadow + bright vertical rail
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
                    // Center zero tick
                    val midY = (topY + bottomY) / 2f
                    drawLine(
                        color = NikonZColors.YellowPrimary,
                        start = Offset(trackX - 4.dp.toPx(), midY),
                        end = Offset(trackX + 4.dp.toPx(), midY),
                        strokeWidth = 1.5.dp.toPx()
                    )
                    // Glowing sun thumb circle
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

@Composable
private fun FloatingRightGlassControls(
    state: FilmSimUiState,
    onSelectMediaType: (MediaCaptureType) -> Unit,
    onToggleLutSheet: () -> Unit,
    onShutter: () -> Unit,
    onOpenGallery: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val hasActiveColorLook = !state.activePreset.isOriginalBypass ||
        abs(state.settings.toneTemp) > 0.02f ||
        abs(state.settings.toneTint) > 0.02f ||
        state.settings.wbKelvinEnabled ||
        abs(state.settings.quickContrast) > 0.02f ||
        abs(state.settings.quickHighlights) > 0.02f ||
        abs(state.settings.quickShadows) > 0.02f ||
        abs(state.settings.quickSaturation) > 0.02f ||
        abs(state.settings.evOffset) > 0.05f

    Column(
        modifier = modifier
            .width(108.dp)
            .fillMaxHeight()
            .testTag("right_control_column"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. TOP HALF (weight 1f): Photo|Video switch at top + 46dp Màu/LUT anchored 14dp above center shutter
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            PhotoVideoSwitchPill(
                activeType = state.mediaCaptureType,
                isRecording = state.isRecordingVideo,
                onSelect = onSelectMediaType,
                modifier = Modifier.align(Alignment.TopCenter)
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 13.dp) // 13dp + 1dp minInteractive bottom = exact 14dp gap above shutter
                    .minimumInteractiveComponentSize()
                    .testTag("right_lut_drawer_button")
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            state.isLutDrawerOpen -> NikonZColors.YellowPrimary.copy(alpha = 0.26f)
                            hasActiveColorLook -> Color(0x9412141C)
                            else -> Color(0x780E1016)
                        }
                    )
                    .border(
                        width = if (state.isLutDrawerOpen || hasActiveColorLook) 1.4.dp else 0.9.dp,
                        color = when {
                            state.isLutDrawerOpen -> NikonZColors.YellowPrimary
                            hasActiveColorLook -> NikonZColors.YellowPrimary.copy(alpha = 0.72f)
                            else -> Color.White.copy(alpha = 0.24f)
                        },
                        shape = CircleShape
                    )
                    .clickable(onClick = onToggleLutSheet),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Palette,
                    contentDescription = strings.colorLutButton,
                    tint = if (state.isLutDrawerOpen) NikonZColors.YellowPrimary
                    else if (hasActiveColorLook) Color(state.activePreset.accentHex)
                    else Color.White,
                    modifier = Modifier.size(21.dp)
                )
                if (hasActiveColorLook) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 7.dp, end = 7.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(NikonZColors.YellowPrimary)
                    )
                }
            }
        }

        // 2. EXACT VERTICAL CENTER (50% HEIGHT): Locked 70dp Pro Shutter Button — never shifts
        CleanProShutterButton(
            onShutterClick = onShutter,
            isVideoMode = state.mediaCaptureType == MediaCaptureType.VIDEO,
            isRecordingVideo = state.isRecordingVideo,
            timerCountdownSec = state.timerCountdownSec
        )

        // 3. BOTTOM HALF (weight 1f): 44dp Gallery + 44dp Switch Camera anchored 14dp below center shutter
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp, bottom = 12.dp), // 12dp + 2dp minInteractive top = exact 14dp gap below shutter
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val latestThumb = state.recentPhotos.firstOrNull()?.uriString
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("right_gallery_button")
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0x840E1016))
                        .border(1.1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(13.dp))
                        .clickable(onClick = onOpenGallery),
                    contentAlignment = Alignment.Center
                ) {
                    if (!latestThumb.isNullOrBlank()) {
                        AsyncImage(
                            model = Uri.parse(latestThumb),
                            contentDescription = strings.galleryTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = strings.galleryTitle,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("right_switch_camera_button")
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0x840E1016))
                        .border(1.1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                        .clickable(onClick = onSwitchCamera),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Cameraswitch,
                        contentDescription = "Switch Camera",
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}
