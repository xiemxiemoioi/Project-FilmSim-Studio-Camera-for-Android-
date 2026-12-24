package com.filmsim.studio.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.FlashMode
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.ShutterSoundMode
import com.filmsim.studio.app.data.TimerMode
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.camera.FilmSimUiState
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily

/**
 * Consolidated glassmorphism Menu overlay opened from the top-left `Menu` pill.
 * Houses secondary controls cleanly with smooth vertical scrolling and safe-area insets
 * so every row — including Shutter Sound (`Nikon Cơ | Nhẹ | Tắt`) and Studio Settings —
 * fits cleanly without clipping on compact landscape displays.
 */
@Composable
fun MinimalMenuOverlay(
    state: FilmSimUiState,
    onSelectBody: (CameraMode) -> Unit,
    onCycleFlash: () -> Unit,
    onCycleGrid: () -> Unit,
    onCycleTimer: () -> Unit,
    onTogglePoseSkeleton: () -> Unit,
    onSelectShutterMode: (ShutterSoundMode) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val strings = LocalAppStrings.current
    val activeBody = if (state.settings.activeCameraMode.isShootingBody) {
        state.settings.activeCameraMode
    } else {
        CameraMode.X100VI
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            )
            .safeDrawingPadding()
            .padding(start = 14.dp, top = 52.dp, end = 14.dp, bottom = 14.dp)
            .testTag("minimal_menu_overlay"),
        contentAlignment = Alignment.TopStart
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 310.dp, max = 384.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xEE111218))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {}
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = strings.menuLabel.uppercase(),
                        style = OledMonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.ExtraBold),
                        color = NikonZColors.YellowPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "1080p • ${state.negotiatedFps}fps",
                        style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
                        color = FilmColors.TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("menu_close_btn")
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.09f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = strings.close,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // 1. Aspect Ratio / Body Switcher (3:2, 4:3, X Half, XPAN)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = strings.aspectBodyLabel,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp,
                    color = FilmColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val bodies = listOf(
                        CameraMode.X100VI to "3:2",
                        CameraMode.MEDIUM_FORMAT to "4:3",
                        CameraMode.X_HALF to "X Half",
                        CameraMode.XPAN to "XPAN"
                    )
                    bodies.forEach { (mode, label) ->
                        val selected = mode == activeBody
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("menu_body_${mode.name.lowercase()}")
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) NikonZColors.YellowPrimary
                                    else Color.White.copy(alpha = 0.07f)
                                )
                                .border(
                                    width = 0.8.dp,
                                    color = if (selected) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectBody(mode) }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = if (selected) Color(0xFF0E0E13) else Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 2. Quick Shooting Controls: Flash, Lưới, Hẹn giờ
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val flashIcon = when (state.settings.flashMode) {
                    FlashMode.AUTO -> Icons.Filled.FlashAuto
                    FlashMode.ON -> Icons.Filled.FlashOn
                    FlashMode.OFF -> Icons.Filled.FlashOff
                }
                val flashValue = when (state.settings.flashMode) {
                    FlashMode.AUTO -> strings.flashAuto
                    FlashMode.ON -> strings.flashOn
                    FlashMode.OFF -> strings.flashOff
                }
                MenuActionTile(
                    icon = flashIcon,
                    label = "Flash",
                    value = flashValue,
                    active = state.settings.flashMode == FlashMode.ON,
                    tag = "menu_flash_tile",
                    onClick = onCycleFlash,
                    modifier = Modifier.weight(1f)
                )

                val gridValue = when (state.settings.gridMode) {
                    GridMode.OFF -> strings.gridOff
                    GridMode.THIRDS -> strings.gridThirds
                    GridMode.GOLDEN -> strings.gridGolden
                }
                MenuActionTile(
                    icon = Icons.Filled.GridOn,
                    label = strings.quickGrid,
                    value = gridValue,
                    active = state.settings.gridMode != GridMode.OFF,
                    tag = "menu_grid_tile",
                    onClick = onCycleGrid,
                    modifier = Modifier.weight(1f)
                )

                val timerValue = when (state.settings.timerMode) {
                    TimerMode.OFF -> strings.gridOff
                    TimerMode.SEC_3 -> "3s"
                    TimerMode.SEC_10 -> "10s"
                }
                MenuActionTile(
                    icon = Icons.Filled.Timer,
                    label = strings.quickTimer,
                    value = timerValue,
                    active = state.settings.timerMode != TimerMode.OFF,
                    tag = "menu_timer_tile",
                    onClick = onCycleTimer,
                    modifier = Modifier.weight(1f)
                )
            }

            // 3. 3D Pose Skeleton Overlay Toggle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            ) {
                MenuSwitchRow(
                    icon = Icons.Filled.AccessibilityNew,
                    label = strings.pose3dSkeletonLabel,
                    checked = state.settings.poseSkeletonOverlayEnabled,
                    tag = "menu_pose_3d_toggle",
                    onToggle = onTogglePoseSkeleton
                )
            }

            // 4. Procedural Mechanical Shutter Sound Mode (Nikon Cơ | Nhẹ | Tắt)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (state.settings.shutterSoundMode == ShutterSoundMode.OFF) {
                            Icons.Filled.VolumeOff
                        } else {
                            Icons.Filled.VolumeUp
                        },
                        contentDescription = null,
                        tint = NikonZColors.YellowPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.shutterSoundModeLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = FilmColors.TextSecondary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val modes = listOf(
                        ShutterSoundMode.NIKON_MECHANICAL to strings.shutterNikonMech,
                        ShutterSoundMode.SOFT to strings.shutterSoft,
                        ShutterSoundMode.OFF to strings.shutterMute
                    )
                    modes.forEach { (mode, label) ->
                        val selected = state.settings.shutterSoundMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("menu_shutter_${mode.name.lowercase()}")
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (selected) Color.White.copy(alpha = 0.18f)
                                    else Color.White.copy(alpha = 0.05f)
                                )
                                .border(
                                    width = if (selected) 1.dp else 0.8.dp,
                                    color = if (selected) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(11.dp)
                                )
                                .clickable { onSelectShutterMode(mode) }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.5.sp,
                                color = if (selected) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.85f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 5. Full Settings (Language, Changelog, Watermark, Quality)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("menu_open_settings_btn")
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .clickable {
                        onDismiss()
                        onOpenSettings()
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = strings.settingsTitle,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.settingsTitle,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun MenuActionTile(
    icon: ImageVector,
    label: String,
    value: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
            .clip(RoundedCornerShape(13.dp))
            .background(
                if (active) NikonZColors.YellowPrimary.copy(alpha = 0.16f)
                else Color.White.copy(alpha = 0.06f)
            )
            .border(
                width = 0.8.dp,
                color = if (active) NikonZColors.YellowPrimary.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(13.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) NikonZColors.YellowPrimary else Color.White,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontSize = 9.5.sp,
            color = FilmColors.TextSecondary,
            maxLines = 1
        )
        Text(
            text = value,
            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = if (active) NikonZColors.YellowPrimary else Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun MenuSwitchRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    tag: String,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag(tag)
            .clickable(onClick = onToggle)
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) NikonZColors.YellowPrimary else FilmColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.5.sp,
                color = Color.White
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF0E0E13),
                checkedTrackColor = NikonZColors.YellowPrimary,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )
    }
}
