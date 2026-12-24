package com.filmsim.studio.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.FilmPreset
import com.filmsim.studio.app.data.FilmPresets
import com.filmsim.studio.app.data.LutCategory
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Unified translucent slide-out Color / LUT Drawer occupying <= 36% of screen width.
 * Features:
 *  - Compact horizontal category chips (Gốc, Tất cả, FUJIFILM, Leica M, Hassel X, Kodak, Của tôi)
 *  - Clean LUT/Film list with auto-shortened display names + "+ Nhập LUT" & Customize actions
 *  - Intensity (0-100%) slider directly beneath the list
 *  - Collapsible WB Shift (Lạnh/Ấm/Xanh lục) tab button — collapsed by default to maximize list space
 */
@Composable
fun LutPaletteRightDrawer(
    activePresetId: String,
    selectedCategory: LutCategory,
    presets: List<FilmPreset>,
    toneTemp: Float,
    toneTint: Float,
    wbKelvinEnabled: Boolean,
    wbKelvin: Int,
    intensity: Float,
    batchImportProgress: Float?,
    onSelectCategory: (LutCategory) -> Unit,
    onSelectPreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onManageColorsClick: () -> Unit,
    onBatchImportClick: () -> Unit,
    onTonePadChange: (Float, Float) -> Unit,
    onTonePadReset: () -> Unit,
    onKelvinChange: (Int) -> Unit,
    onKelvinAuto: () -> Unit,
    onIntensityChange: (Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var wbShiftExpanded by remember { mutableStateOf(false) }
    val isOriginalActive = activePresetId == FilmPresets.originalPreset.id
    val hasWbShift = abs(toneTemp) > 0.02f || abs(toneTint) > 0.02f || wbKelvinEnabled

    val categories = listOf(
        LutCategory.ALL to strings.catAll,
        LutCategory.FUJIFILM to strings.catFujifilm,
        LutCategory.LEICA_M to strings.catLeica,
        LutCategory.HASSEL_X to strings.catHassel,
        LutCategory.KODAK to strings.catKodak,
        LutCategory.MINE to strings.catMine
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp))
            .background(Color(0xE6111016))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("lut_palette_right_drawer"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Row 1: Action Header (+ Nhập LUT, Tuỳ chỉnh màu, Close)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("drawer_batch_import_cube")
                        .clip(RoundedCornerShape(10.dp))
                        .background(FilmColors.Crimson)
                        .clickable(onClick = onBatchImportClick)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = strings.importLutShortLabel,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = strings.importLutShortLabel.removePrefix("+").trim(),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("drawer_manage_colors_button")
                        .clip(RoundedCornerShape(10.dp))
                        .background(NikonZColors.YellowPrimary.copy(alpha = 0.14f))
                        .border(1.dp, NikonZColors.YellowPrimary.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onManageColorsClick)
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = strings.manageColorsTitle,
                        tint = NikonZColors.YellowPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("drawer_close_button")
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable(onClick = onClose),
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

        if (batchImportProgress != null) {
            LinearProgressIndicator(
                progress = { batchImportProgress.coerceIn(0f, 1f) },
                color = NikonZColors.YellowPrimary,
                trackColor = Color.White.copy(alpha = 0.15f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }

        // Row 2: Compact Horizontal Category Chips (Gốc + Tất cả / FUJIFILM / Leica M / Hassel X / Kodak / Của tôi)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Instant "Gốc" (Original No-LUT) chip
            item(key = "chip_original") {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("drawer_chip_original")
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isOriginalActive) Color.White else Color.White.copy(alpha = 0.08f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isOriginalActive) Color.White else Color.White.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectPreset(FilmPresets.originalPreset.id) }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = strings.originalShortLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (isOriginalActive) Color(0xFF111016) else Color.White,
                        maxLines = 1
                    )
                }
            }

            items(categories, key = { it.first.name }) { (category, label) ->
                val selected = selectedCategory == category
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("drawer_cat_${category.name.lowercase()}")
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) FilmColors.Crimson else Color.White.copy(alpha = 0.08f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) FilmColors.CrimsonGlow else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectCategory(category) }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 10.sp,
                        color = if (selected) Color.White else FilmColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        // Row 3: Clean Scrollable LUT / Film List (with auto-shortened names)
        if (presets.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.noCustomLuts,
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 11.sp,
                    color = FilmColors.TextMuted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(presets, key = { it.id }) { preset ->
                val isSelected = preset.id == activePresetId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .testTag("drawer_lut_${preset.id}")
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) FilmColors.Crimson.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.05f)
                        )
                        .border(
                            width = if (isSelected) 1.3.dp else 0.8.dp,
                            color = if (isSelected) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.09f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectPreset(preset.id) }
                        .padding(start = 9.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(preset.accentHex))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.shortDisplayName,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.5.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (preset.cubeFilePath != null || preset.isCustomRecipe) {
                                Text(
                                    text = preset.lutFormatLabel ?: "LUT",
                                    style = OledMonoStyle.copy(fontSize = 7.5.sp),
                                    color = NikonZColors.YellowPrimary.copy(alpha = 0.9f),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = NikonZColors.YellowPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (!preset.isOriginalBypass) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("drawer_delete_${preset.id}")
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .clickable { onDeletePreset(preset.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = strings.deleteColorAction,
                                    tint = FilmColors.TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    }
                }
            }
        }

        // Row 4: Intensity (0-100%) Slider right underneath the list
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.intensity,
                    style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                    color = FilmColors.TextSecondary
                )
                Text(
                    text = "${(intensity * 100f).roundToInt()}%",
                    style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = FilmColors.CrimsonGlow
                )
            }
            Slider(
                value = intensity,
                onValueChange = onIntensityChange,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = FilmColors.Crimson,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .testTag("drawer_intensity_slider")
            )
        }

        // Row 5: Collapsible WB Shift (Lạnh / Ấm / Xanh lục) tab — collapsed by default!
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("drawer_wb_shift_toggle")
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (wbShiftExpanded || hasWbShift) Color.White.copy(alpha = 0.11f)
                        else Color.White.copy(alpha = 0.06f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (hasWbShift) NikonZColors.YellowPrimary.copy(alpha = 0.65f)
                        else Color.White.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { wbShiftExpanded = !wbShiftExpanded }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = strings.wbShiftTabLabel,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = Color.White
                    )
                    if (hasWbShift) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(NikonZColors.YellowPrimary)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasWbShift) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("drawer_wb_reset")
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onTonePadReset()
                                    onKelvinAuto()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = strings.resetToneLabel,
                                tint = NikonZColors.YellowPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = if (wbShiftExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = strings.wbShiftTabLabel,
                        tint = FilmColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = wbShiftExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Kelvin (K) Color Temperature Control (2500K - 10000K + AUTO)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.wbKelvinLabel,
                                style = OledMonoStyle.copy(fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold),
                                color = FilmColors.TextSecondary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = if (wbKelvinEnabled) "${wbKelvin}K" else strings.autoShortLabel,
                                    style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                                    color = if (wbKelvinEnabled) NikonZColors.YellowPrimary else Color.White
                                )
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("drawer_kelvin_auto_chip")
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (!wbKelvinEnabled) NikonZColors.YellowPrimary
                                            else Color.White.copy(alpha = 0.10f)
                                        )
                                        .clickable(onClick = onKelvinAuto)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.autoShortLabel,
                                        style = OledMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                        color = if (!wbKelvinEnabled) Color(0xFF111016) else Color.White
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                Color(0xFF4CA8FF),
                                                Color(0xFFF4F6FA),
                                                Color(0xFFFFB74D),
                                                Color(0xFFFF7A29)
                                            )
                                        )
                                    )
                            )
                            Slider(
                                value = wbKelvin.toFloat().coerceIn(2500f, 10000f),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(2500, 10000)
                                    onKelvinChange(snapped)
                                },
                                valueRange = 2500f..10000f,
                                colors = SliderDefaults.colors(
                                    thumbColor = if (wbKelvinEnabled) NikonZColors.YellowPrimary else Color.White,
                                    activeTrackColor = Color.Transparent,
                                    inactiveTrackColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(24.dp)
                                    .testTag("drawer_kelvin_slider")
                            )
                        }
                    }

                    TonePad2D(
                        temp = toneTemp,
                        tint = toneTint,
                        coolLabel = strings.toneCool,
                        warmLabel = strings.toneWarm,
                        greenLabel = strings.toneGreen,
                        magentaLabel = strings.toneMagenta,
                        onChange = onTonePadChange,
                        onReset = onTonePadReset,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(86.dp)
                    )
                }
            }
        }
    }
}
