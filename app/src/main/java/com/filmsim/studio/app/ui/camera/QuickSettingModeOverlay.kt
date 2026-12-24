package com.filmsim.studio.app.ui.camera

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.WatermarkStyle
import com.filmsim.studio.app.gl.FilmGlEngine
import com.filmsim.studio.app.gl.LiveCameraViewport
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.GlassCard
import com.filmsim.studio.app.ui.components.ViewfinderReticleOverlay
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun QuickSettingModeOverlay(
    state: FilmSimUiState,
    glEngine: FilmGlEngine,
    onSelectMode: (CameraMode) -> Unit,
    onToggleQuickCapture: () -> Unit,
    onToggleWatermark: () -> Unit,
    onOpenSettingsDialog: () -> Unit,
    onToggleNightMode: () -> Unit,
    onResetSettings: () -> Unit,
    onToggleFillLight: () -> Unit,
    onCycleGrid: () -> Unit,
    onAddLut: () -> Unit,
    onIntensityChange: (Float) -> Unit,
    onOpenLutStudio: () -> Unit
) {
    val strings = LocalAppStrings.current
    val addLutCleanText = if (strings.addLutShort.trimStart().startsWith("+")) {
        strings.addLutShort
    } else {
        "+ ${strings.addLutShort}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("mode_quick_root")
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(FilmColors.CrimsonGlow)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "● LIVE · QUICK DECK",
                    style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }

            ModeSwitcherStrip(
                activeMode = state.settings.activeCameraMode,
                onSelectMode = onSelectMode,
                darkSurface = false,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 6.dp)
            )

            Text(
                text = "ISO ${state.telemetry.iso} · ${state.telemetry.shutterFormatted}",
                style = OledMonoStyle.copy(fontSize = 10.sp),
                color = FilmColors.OledTextSecondary,
                maxLines = 1,
                softWrap = false
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 3-Column Quick Settings Deck
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // COLUMN 1 (Left ● LIVE Mini Preview embedding LiveCameraViewport + Grid & Watermark)
            GlassCard(
                modifier = Modifier
                    .weight(0.88f)
                    .fillMaxHeight(),
                cornerRadius = 14.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Header row: guaranteed full preset name (e.g., ETERNA) without single-letter clipping
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(FilmColors.CrimsonGlow)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "LIVE",
                                style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = state.activePreset.shortLabel,
                            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = FilmColors.OledAmber,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("quick_live_preset_label")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Mini LiveCameraViewport + live Classic or Luna Gallery Watermark preview
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(10.dp))
                    ) {
                        val isLuna = state.settings.watermarkEnabled &&
                            state.settings.watermarkStyle == WatermarkStyle.LUNA
                        if (isLuna) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFFAF9F6))
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = state.activePreset.name.uppercase(),
                                    style = OledMonoStyle.copy(
                                        fontSize = 7.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 2.2.sp
                                    ),
                                    color = Color(0xFF18171C),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        LiveCameraViewport(
                            engine = glEngine,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("quick_live_viewport")
                        ) {
                            ViewfinderReticleOverlay(
                                gridMode = state.settings.gridMode,
                                showCrosshair = false
                            )
                        }

                        if (state.settings.watermarkEnabled) {
                            if (isLuna) {
                                val deviceLabel = state.settings.customDeviceName.ifBlank {
                                    "${Build.MANUFACTURER.uppercase()} ${Build.MODEL}"
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFFFAF9F6))
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = deviceLabel,
                                        fontFamily = SpaceGroteskFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 7.5.sp,
                                        color = Color(0xFF141218),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${state.telemetry.focalLengthMm}mm · ${state.telemetry.apertureLowerFormatted} · ▪ · ${state.telemetry.shutterFormatted}s · ISO ${state.telemetry.iso}",
                                        style = OledMonoStyle.copy(fontSize = 6.5.sp),
                                        color = Color(0xFF55505C),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFFF8F7F4))
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(FilmColors.Crimson)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "SHOT ON FILMSIM ${state.activeBodyMode.badge}",
                                            style = OledMonoStyle.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
                                            color = Color(0xFF141218),
                                            maxLines = 1
                                        )
                                    }
                                    Text(
                                        text = state.telemetry.apertureFormatted,
                                        style = OledMonoStyle.copy(fontSize = 7.5.sp),
                                        color = Color(0xFF55505C)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // COLUMN 2 (Center): 8 1-Tap Toggle Buttons (4x2) + Real Hardware Telemetry Card
            Column(
                modifier = Modifier
                    .weight(1.42f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val gridLabel = when (state.settings.gridMode) {
                    GridMode.OFF -> "${strings.quickGrid}: ${strings.gridOff}"
                    GridMode.THIRDS -> "${strings.quickGrid}: ${strings.gridThirds}"
                    GridMode.GOLDEN -> "${strings.quickGrid}: ${strings.gridGolden}"
                }

                // Row 1 of 4 buttons
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickToggleTile(
                        icon = Icons.Filled.PhotoCamera,
                        label = strings.quickX100Mode,
                        active = state.activeBodyMode == CameraMode.X100VI,
                        testTag = "quick_btn_x100vi",
                        onClick = { onSelectMode(CameraMode.X100VI) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        icon = Icons.Filled.Bolt,
                        label = strings.quickFastCapture,
                        active = state.settings.quickCaptureEnabled,
                        testTag = "quick_btn_fast",
                        onClick = onToggleQuickCapture,
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        icon = Icons.Filled.AutoAwesome,
                        label = strings.quickWatermark,
                        active = state.settings.watermarkEnabled,
                        testTag = "quick_btn_watermark",
                        onClick = onToggleWatermark,
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        icon = Icons.Filled.Settings,
                        label = strings.quickSettings,
                        active = false,
                        testTag = "quick_btn_settings",
                        onClick = onOpenSettingsDialog,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Row 2 of 4 buttons
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickToggleTile(
                        icon = Icons.Filled.Bedtime,
                        label = strings.quickNightMode,
                        active = state.settings.nightModeEnabled,
                        testTag = "quick_btn_night",
                        onClick = onToggleNightMode,
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        icon = Icons.Filled.RestartAlt,
                        label = strings.quickReset,
                        active = false,
                        testTag = "quick_btn_reset",
                        onClick = onResetSettings,
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        icon = Icons.Filled.FlashOn,
                        label = strings.quickFillLight,
                        active = state.settings.fillLightEnabled,
                        testTag = "quick_btn_fill_light",
                        onClick = onToggleFillLight,
                        modifier = Modifier.weight(1f)
                    )
                    QuickToggleTile(
                        icon = Icons.Filled.GridOn,
                        label = gridLabel,
                        active = state.settings.gridMode != GridMode.OFF,
                        testTag = "quick_btn_grid",
                        onClick = onCycleGrid,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Real Hardware Telemetry Card — Model máy synced directly with state.activeBodyMode!
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 12.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TelemetryStatItem(
                            label = strings.statTemp,
                            value = String.format(Locale.US, "%.1f°C", state.telemetry.batteryTempC)
                        )
                        TelemetryStatItem(
                            label = strings.statModel,
                            value = state.activeBodyMode.badge,
                            valueColor = FilmColors.OledAmber
                        )
                        TelemetryStatItem(
                            label = strings.statSensor,
                            value = if (state.telemetry.isLiveCamera) strings.sensorActive else strings.sensorDemo,
                            valueColor = if (state.telemetry.isLiveCamera) FilmColors.FocusGreen else FilmColors.OledAmber
                        )
                        TelemetryStatItem(
                            label = strings.statShotsLeft,
                            value = "${state.telemetry.remainingShots}"
                        )
                    }
                }
            }

            // COLUMN 3 (Right): Active LUT Card + "+ Thêm LUT" (no duplicate +) + Preset Recipe Preview + Intensity Slider
            GlassCard(
                modifier = Modifier
                    .weight(0.88f)
                    .fillMaxHeight(),
                cornerRadius = 14.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "ACTIVE LUT",
                            style = OledMonoStyle.copy(fontSize = 9.sp),
                            color = FilmColors.CrimsonGlow,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(1.dp, FilmColors.Crimson, RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenLutStudio)
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(state.activePreset.accentHex)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = state.activePreset.name,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Clean "+ Thêm LUT" CTA (zero duplicate '+' prefix!)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("quick_add_lut_button")
                            .clip(RoundedCornerShape(10.dp))
                            .background(FilmColors.Crimson)
                            .clickable(onClick = onAddLut),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = addLutCleanText,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    // Active Preset Color Palette & Optical Recipe Card (fills space cleanly)
                    val params = state.activePreset.shaderParams
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF16141D))
                            .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // Color mood bar derived from preset shadow/accent/highlight palette
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color(
                                                red = params.shadowTintR.coerceIn(0f, 1f),
                                                green = params.shadowTintG.coerceIn(0f, 1f),
                                                blue = params.shadowTintB.coerceIn(0f, 1f)
                                            ),
                                            Color(state.activePreset.accentHex),
                                            Color(
                                                red = params.highlightTintR.coerceIn(0f, 1f),
                                                green = params.highlightTintG.coerceIn(0f, 1f),
                                                blue = params.highlightTintB.coerceIn(0f, 1f)
                                            )
                                        )
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = String.format(Locale.US, "CTR %.2f", params.contrast),
                                style = OledMonoStyle.copy(fontSize = 8.5.sp),
                                color = FilmColors.OledTextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = String.format(Locale.US, "SAT %.2f", params.saturation),
                                style = OledMonoStyle.copy(fontSize = 8.5.sp),
                                color = FilmColors.OledTextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = String.format(Locale.US, "GRN %d%%", (params.grain * 100f).roundToInt()),
                                style = OledMonoStyle.copy(fontSize = 8.5.sp),
                                color = FilmColors.OledAmber,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "MODE ${state.settings.captureMode.shortLabel}",
                                style = OledMonoStyle.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = if (state.settings.watermarkStyle == WatermarkStyle.LUNA) "LUNA FRAME" else "CLASSIC BAR",
                                style = OledMonoStyle.copy(fontSize = 8.5.sp),
                                color = FilmColors.CrimsonGlow,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Intensity slider
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.intensity,
                                style = OledMonoStyle.copy(fontSize = 9.sp),
                                color = FilmColors.TextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = "${(state.settings.intensity * 100f).roundToInt()}%",
                                style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = FilmColors.CrimsonGlow,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Slider(
                            value = state.settings.intensity,
                            onValueChange = onIntensityChange,
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = FilmColors.CrimsonGlow,
                                activeTrackColor = FilmColors.Crimson,
                                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier.testTag("quick_intensity_slider")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickToggleTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .testTag(testTag)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) FilmColors.Crimson else FilmColors.GlassSurface)
            .border(
                width = 1.dp,
                color = if (active) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            fontSize = 10.sp,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 12.sp
        )
    }
}

@Composable
private fun TelemetryStatItem(
    label: String,
    value: String,
    valueColor: Color = Color.White
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = OledMonoStyle.copy(fontSize = 8.sp),
            color = FilmColors.TextMuted,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = value,
            style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1,
            softWrap = false
        )
    }
}
