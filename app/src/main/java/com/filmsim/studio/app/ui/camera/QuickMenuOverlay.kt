package com.filmsim.studio.app.ui.camera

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.RawOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.CaptureMode
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.TimerMode
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.NikonZColors
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compact translucent Quick Menu ('Q') overlay popup:
 * - 2-row grid of essential toggles: Lưới 3x3, Hẹn giờ, Chụp đêm, Lấy nét M/AF, RAW/JPG, Watermark
 * - 3 live quick-tune sliders: Tương phản (Contrast), Vùng sáng (Highlights), Bóng tối (Shadows)
 */
@Composable
fun QuickMenuOverlay(
    state: FilmSimUiState,
    onCycleGrid: () -> Unit,
    onCycleTimer: () -> Unit,
    onToggleNightMode: () -> Unit,
    onToggleFocusLock: () -> Unit,
    onToggleRawJpg: () -> Unit,
    onToggleWatermark: () -> Unit,
    onContrastChange: (Float) -> Unit,
    onHighlightsChange: (Float) -> Unit,
    onShadowsChange: (Float) -> Unit,
    onResetTone: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    BackHandler(onBack = onDismiss)

    val gridSubtitle = when (state.settings.gridMode) {
        GridMode.OFF -> strings.gridOff
        GridMode.THIRDS -> strings.gridThirds
        GridMode.GOLDEN -> strings.gridGolden
    }
    val timerSubtitle = when (state.settings.timerMode) {
        TimerMode.OFF -> strings.gridOff
        TimerMode.SEC_3 -> "3s"
        TimerMode.SEC_10 -> "10s"
    }
    val focusSubtitle = if (state.telemetry.isAeAfLocked) strings.focusLockedLabel else strings.focusAutoLabel
    val isRawActive = state.settings.captureMode == CaptureMode.HQ_RAW
    val formatSubtitle = if (isRawActive) "RAW+JPG" else "JPG"
    val hasToneAdjust = abs(state.settings.quickContrast) > 0.01f ||
        abs(state.settings.quickHighlights) > 0.01f ||
        abs(state.settings.quickShadows) > 0.01f

    // Tap-outside backdrop
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(top = 52.dp, end = 16.dp, start = 16.dp, bottom = 16.dp),
        contentAlignment = Alignment.TopEnd
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 380.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xEB121118))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {} // absorb clicks inside popup
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("quick_menu_overlay"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(FilmColors.Crimson),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Q",
                            style = OledMonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.quickMenuTitle,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = Color.White
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (hasToneAdjust) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("quick_reset_tone_button")
                                .clip(RoundedCornerShape(12.dp))
                                .background(NikonZColors.YellowPrimary.copy(alpha = 0.14f))
                                .border(1.dp, NikonZColors.YellowPrimary.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                .clickable(onClick = onResetTone)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = strings.resetToneLabel,
                                tint = NikonZColors.YellowPrimary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = strings.resetToneLabel,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = NikonZColors.YellowPrimary
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_menu_close_button")
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = strings.close,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // 2-Row x 3-Col Essential Toggle Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickMenuTile(
                    icon = Icons.Filled.GridOn,
                    label = strings.quickGrid3x3,
                    status = gridSubtitle,
                    active = state.settings.gridMode != GridMode.OFF,
                    testTag = "quick_tile_grid",
                    onClick = onCycleGrid,
                    modifier = Modifier.weight(1f)
                )
                QuickMenuTile(
                    icon = Icons.Filled.Timer,
                    label = strings.quickTimer,
                    status = timerSubtitle,
                    active = state.settings.timerMode != TimerMode.OFF,
                    testTag = "quick_tile_timer",
                    onClick = onCycleTimer,
                    modifier = Modifier.weight(1f)
                )
                QuickMenuTile(
                    icon = Icons.Filled.NightsStay,
                    label = strings.quickNightMode,
                    status = if (state.settings.nightModeEnabled) strings.flashOn else strings.gridOff,
                    active = state.settings.nightModeEnabled,
                    testTag = "quick_tile_night",
                    onClick = onToggleNightMode,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickMenuTile(
                    icon = Icons.Filled.CenterFocusStrong,
                    label = strings.quickFocusMode,
                    status = focusSubtitle,
                    active = state.telemetry.isAeAfLocked,
                    testTag = "quick_tile_focus",
                    onClick = onToggleFocusLock,
                    modifier = Modifier.weight(1f)
                )
                QuickMenuTile(
                    icon = Icons.Filled.RawOn,
                    label = strings.quickFormatRawJpg,
                    status = formatSubtitle,
                    active = isRawActive,
                    testTag = "quick_tile_raw",
                    onClick = onToggleRawJpg,
                    modifier = Modifier.weight(1f)
                )
                QuickMenuTile(
                    icon = Icons.Filled.BrandingWatermark,
                    label = strings.quickWatermark,
                    status = if (state.settings.watermarkEnabled) strings.flashOn else strings.gridOff,
                    active = state.settings.watermarkEnabled,
                    testTag = "quick_tile_watermark",
                    onClick = onToggleWatermark,
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

            // 3 Quick Tone Tuning Sliders: Contrast, Highlights, Shadows
            QuickToneSliderRow(
                label = strings.quickContrastLabel,
                value = state.settings.quickContrast,
                onValueChange = onContrastChange,
                testTag = "quick_slider_contrast"
            )
            QuickToneSliderRow(
                label = strings.quickHighlightsLabel,
                value = state.settings.quickHighlights,
                onValueChange = onHighlightsChange,
                testTag = "quick_slider_highlights"
            )
            QuickToneSliderRow(
                label = strings.quickShadowsLabel,
                value = state.settings.quickShadows,
                onValueChange = onShadowsChange,
                testTag = "quick_slider_shadows"
            )
        }
    }
}

@Composable
private fun QuickMenuTile(
    icon: ImageVector,
    label: String,
    status: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(54.dp)
            .testTag(testTag)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (active) FilmColors.Crimson.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f)
            )
            .border(
                width = 1.dp,
                color = if (active) FilmColors.CrimsonGlow else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) Color.White else FilmColors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.5.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = status,
            style = OledMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
            color = if (active) NikonZColors.YellowPrimary else FilmColors.TextMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun QuickToneSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    val displayInt = (value * 100f).roundToInt()
    val formatted = if (displayInt > 0) "+$displayInt" else "$displayInt"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.90f),
            modifier = Modifier.width(82.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = -1f..1f,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = FilmColors.Crimson,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .testTag(testTag)
        )
        Text(
            text = formatted,
            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = if (displayInt != 0) NikonZColors.YellowPrimary else FilmColors.TextSecondary,
            modifier = Modifier.width(34.dp),
            maxLines = 1
        )
    }
}
