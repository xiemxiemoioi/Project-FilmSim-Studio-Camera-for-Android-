package com.filmsim.studio.app.ui.camera

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.ShutterSoundMode
import com.filmsim.studio.app.data.VideoQuality
import com.filmsim.studio.app.data.VideoStabilizationMode
import com.filmsim.studio.app.data.WatermarkStyle
import com.filmsim.studio.app.i18n.AppLanguage
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.NikonZColors
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsModalOverlay(
    state: FilmSimUiState,
    onSetJpegQuality: (Int) -> Unit,
    onSelectVideoStabilizationMode: (VideoStabilizationMode) -> Unit,
    onSelectVideoQuality: (VideoQuality) -> Unit,
    onSelectShutterSoundMode: (ShutterSoundMode) -> Unit,
    onImportCustomShutterAudio: () -> Unit,
    onToggleQuartzDate: () -> Unit,
    onToggleVirtualPower: (Boolean) -> Unit,
    onSelectDefaultLaunchMode: (CameraMode) -> Unit,
    onSelectWatermarkStyle: (WatermarkStyle) -> Unit,
    onCustomDeviceNameChange: (String) -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenWidgetsGuide: () -> Unit,
    onOpenManageColors: () -> Unit,
    onDeleteCustomLut: (String) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val defaultDeviceLabel = "${Build.MANUFACTURER.uppercase()} ${Build.MODEL}"

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmColors.Obsidian.copy(alpha = 0.90f))
            .safeDrawingPadding()
            .padding(16.dp)
            .testTag("settings_modal"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(FilmColors.GlassSurfaceSolid)
                .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.settingsTitle,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = Color.White
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("settings_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = strings.close,
                        tint = Color.White
                    )
                }
            }

            HorizontalDivider(color = FilmColors.GlassBorder)

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Quick V2 Action Cards: Changelog & Home Screen Widgets Guide
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("settings_open_widgets_button")
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF221B28))
                            .border(1.dp, FilmColors.Crimson.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenWidgetsGuide)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Widgets,
                            contentDescription = strings.widgetsTitle,
                            tint = FilmColors.CrimsonGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.widgetsTitle,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = Color.White
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("settings_open_changelog_button")
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1F1D26))
                            .border(1.dp, FilmColors.OledAmber.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenChangelog)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = strings.changelogTitle,
                            tint = FilmColors.OledAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.changelogTitle,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = Color.White
                        )
                    }
                }

                // Manage Default Colors & Create Custom Film Color shortcut
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("settings_open_manage_colors_button")
                        .clip(RoundedCornerShape(12.dp))
                        .background(com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary.copy(alpha = 0.14f))
                        .border(
                            1.dp,
                            com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary.copy(alpha = 0.75f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable(onClick = onOpenManageColors)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = strings.manageColorsTitle,
                        tint = com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.manageColorsTitle,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = Color.White
                    )
                }

                // 1. Default Launch Body Selector (X100VI 3:2 / X Half 2:3 / Medium Format 4:3 / XPAN 65:24)
                Column {
                    Text(
                        text = strings.defaultLaunchBody,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = FilmColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val bodies = listOf(
                            CameraMode.X100VI to "X100VI (3:2)",
                            CameraMode.X_HALF to "X Half (2:3)",
                            CameraMode.MEDIUM_FORMAT to "4:3 Medium",
                            CameraMode.XPAN to "XPAN (65:24)"
                        )
                        bodies.forEach { (mode, label) ->
                            val selected = state.settings.defaultLaunchMode == mode
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_default_body_${mode.name.lowercase()}")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) FilmColors.Crimson else Color(0xFF1F1D26))
                                    .border(
                                        1.dp,
                                        if (selected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectDefaultLaunchMode(mode) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // 2. Watermark Style (Classic vs Luna Gallery) + Custom Device Name
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.watermarkStyleLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = FilmColors.TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            WatermarkStyle.LUNA to strings.watermarkLuna,
                            WatermarkStyle.CLASSIC to strings.watermarkClassic
                        ).forEach { (style, label) ->
                            val selected = state.settings.watermarkStyle == style
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_watermark_${style.name.lowercase()}")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) FilmColors.Crimson else Color(0xFF1F1D26))
                                    .border(
                                        1.dp,
                                        if (selected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectWatermarkStyle(style) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = state.settings.customDeviceName,
                        onValueChange = onCustomDeviceNameChange,
                        singleLine = true,
                        label = {
                            Text(
                                text = strings.customDeviceNameLabel,
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 11.sp
                            )
                        },
                        placeholder = {
                            Text(
                                text = defaultDeviceLabel,
                                style = OledMonoStyle.copy(fontSize = 12.sp),
                                color = FilmColors.TextMuted
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FilmColors.CrimsonGlow,
                            unfocusedBorderColor = FilmColors.GlassBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedLabelColor = FilmColors.OledAmber,
                            unfocusedLabelColor = FilmColors.TextSecondary,
                            cursorColor = FilmColors.CrimsonGlow
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_custom_device_name_input")
                    )
                }

                HorizontalDivider(color = FilmColors.GlassBorder)

                // 3. JPEG Quality selector (90 / 95 / 100%)
                Column {
                    Text(
                        text = strings.jpegQuality,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = FilmColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(90, 95, 100).forEach { q ->
                            val selected = state.settings.jpegQuality == q ||
                                (q == 95 && state.settings.jpegQuality == 94)
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_jpeg_$q")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) FilmColors.Crimson else Color(0xFF1F1D26))
                                    .border(
                                        1.dp,
                                        if (selected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSetJpegQuality(q) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$q%",
                                    style = OledMonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = FilmColors.GlassBorder)

                // 3b. Real-Time Gyro-EIS Video Stabilization (Tắt / Chuẩn / Siêu chống rung; locked +15ms gyro sync)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = strings.videoStabilizationLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = FilmColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val stabOptions = listOf(
                        VideoStabilizationMode.OFF to strings.videoStabOff,
                        VideoStabilizationMode.STANDARD to strings.videoStabStandard,
                        VideoStabilizationMode.SUPER_STEADY to strings.videoStabSuperSteady
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        stabOptions.forEach { (mode, label) ->
                            val selected = state.settings.videoStabilizationMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_video_stab_${mode.name.lowercase()}")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) NikonZColors.YellowPrimary else Color(0xFF1F1D26))
                                    .border(
                                        1.dp,
                                        if (selected) NikonZColors.YellowPrimary else FilmColors.GlassBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectVideoStabilizationMode(mode) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color(0xFF0E0F14) else Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // 3c. Video Quality selector (FHD 60 / 4K 30 / 4K 60 — True 4K OpenGL ES 3.0 + HEVC)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = strings.videoQualityLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = FilmColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoQuality.entries.forEach { quality ->
                            val selected = state.settings.videoQuality == quality
                            val subSpec = if (quality.is4k) {
                                "2160p • ${quality.targetFps}fps"
                            } else {
                                "1080p • ${quality.targetFps}fps"
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_video_quality_${quality.name.lowercase()}")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) NikonZColors.YellowPrimary else Color(0xFF1F1D26))
                                    .border(
                                        1.dp,
                                        if (selected) NikonZColors.YellowPrimary else FilmColors.GlassBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectVideoQuality(quality) }
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = quality.shortBadge,
                                    style = OledMonoStyle.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (selected) Color(0xFF0E0F14) else Color.White,
                                    maxLines = 1
                                )
                                Text(
                                    text = subSpec,
                                    style = OledMonoStyle.copy(
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = if (selected) {
                                        Color(0xFF0E0F14).copy(alpha = 0.78f)
                                    } else {
                                        FilmColors.TextSecondary
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // 4. Hardware & Analog switches (Virtual Power Button, Shutter Sound, Quartz Date)
                SettingSwitchRow(
                    label = strings.virtualPowerToggle,
                    checked = state.settings.virtualPowerButtonEnabled,
                    testTag = "settings_virtual_power",
                    onCheckedChange = onToggleVirtualPower
                )
                // 4b. Mechanical Shutter Sound Mode selector (Màn trập cơ | Nhẹ | Tùy chỉnh | Tắt) + WAV/MP3 import
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = strings.shutterSoundModeLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = FilmColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val hasCustomAudio = state.settings.customShutterAudioPath.isNotBlank()
                    val soundOptions = buildList {
                        add(ShutterSoundMode.NIKON_MECHANICAL to strings.shutterNikonMech)
                        add(ShutterSoundMode.SOFT to strings.shutterSoft)
                        if (hasCustomAudio) {
                            add(
                                ShutterSoundMode.CUSTOM to state.settings.customShutterAudioName
                                    .ifBlank { strings.shutterCustomLabel }
                                    .take(14)
                            )
                        }
                        add(ShutterSoundMode.OFF to strings.shutterMute)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        soundOptions.forEach { (mode, label) ->
                            val selected = state.settings.shutterSoundMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_shutter_${mode.name.lowercase()}")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) NikonZColors.YellowPrimary else Color(0xFF1F1D26))
                                    .border(
                                        1.dp,
                                        if (selected) NikonZColors.YellowPrimary else FilmColors.GlassBorder,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectShutterSoundMode(mode) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color(0xFF0E0F14) else Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Import custom .wav / .mp3 shutter sound via zero-permission SAF picker
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("settings_import_shutter_audio_btn")
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1A1C24))
                            .border(
                                width = 0.9.dp,
                                color = NikonZColors.YellowPrimary.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable(onClick = onImportCustomShutterAudio)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AudioFile,
                            contentDescription = strings.importShutterAudioLabel,
                            tint = NikonZColors.YellowPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.importShutterAudioLabel,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = NikonZColors.YellowPrimary,
                            maxLines = 1
                        )
                    }
                }
                SettingSwitchRow(
                    label = strings.quartzDate,
                    checked = state.settings.quartzDateEnabled,
                    testTag = "settings_quartz_date",
                    onCheckedChange = { onToggleQuartzDate() }
                )

                HorizontalDivider(color = FilmColors.GlassBorder)

                // 5. Custom Multi-Format LUT manager (.NP3, .cube, .3dl, .look, .csp, .vlt, .lut, .xmp, Hald PNG)
                Column {
                    Text(
                        text = strings.customLuts,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = FilmColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = strings.supportedLutFormatsHint,
                        fontFamily = SpaceGroteskFontFamily,
                        fontSize = 10.5.sp,
                        color = FilmColors.TextMuted
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (state.customPresets.isEmpty()) {
                        Text(
                            text = strings.noCustomLuts,
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 12.sp,
                            color = FilmColors.TextMuted
                        )
                    } else {
                        state.customPresets.forEach { lut ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1C1A22))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = lut.name,
                                        style = OledMonoStyle.copy(fontSize = 12.sp),
                                        color = Color.White
                                    )
                                    Text(
                                        text = lut.lutFormatLabel ?: "3D .CUBE",
                                        style = OledMonoStyle.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                                        color = FilmColors.OledAmber
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteCustomLut(lut.id) },
                                    modifier = Modifier.testTag("delete_lut_${lut.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete LUT",
                                        tint = FilmColors.CrimsonGlow,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = FilmColors.GlassBorder)

                // 6. 12-Language Instant Switcher
                Column {
                    Text(
                        text = strings.languageLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = FilmColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = lang.code == state.settings.languageCode
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_lang_${lang.code}")
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (selected) FilmColors.Crimson else Color(0xFF1F1D26))
                                    .border(
                                        1.dp,
                                        if (selected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable { onSelectLanguage(lang) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = lang.nativeName,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = FilmColors.GlassBorder)

                // 7. Trademark Disclaimer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A1820))
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = FilmColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = strings.disclaimerTitle,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = FilmColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = strings.disclaimerBody,
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = FilmColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontSize = 13.sp,
            color = FilmColors.TextPrimary,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = FilmColors.Crimson,
                uncheckedThumbColor = FilmColors.TextSecondary,
                uncheckedTrackColor = Color(0xFF282630)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
fun ReloadFilmRollDialog(
    onSelectCapacity: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FilmColors.GlassSurfaceSolid,
        title = {
            Text(
                text = strings.reloadRollTitle,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onSelectCapacity(36) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26242E)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reload_roll_36")
                ) {
                    Text(text = strings.roll36, color = Color.White)
                }
                Button(
                    onClick = { onSelectCapacity(72) },
                    colors = ButtonDefaults.buttonColors(containerColor = FilmColors.Crimson),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reload_roll_72")
                ) {
                    Text(text = strings.roll72, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = strings.close, color = FilmColors.TextSecondary)
            }
        }
    )
}
