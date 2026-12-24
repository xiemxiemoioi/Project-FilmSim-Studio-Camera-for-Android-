package com.filmsim.studio.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Palette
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.ColorAdjustParam
import com.filmsim.studio.app.data.FilmPreset
import com.filmsim.studio.app.data.FilmPresets
import com.filmsim.studio.app.data.LutCategory
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Ultra-Minimalist translucent filmstrip bottom sheet for LUT Colors & Color Adjustments.
 *
 * Sits slimly along the bottom-start edge with a clean 12dp clearance from the right shutter column
 * so >60% of the live viewfinder stays visible for real-time color grading comparison.
 *
 * 2 Clean Tabs:
 * - Tab 0 (`LUT Màu`): Horizontal scrollable filmstrip + category pills + Original + Intensity + `+ Nhập LUT`
 * - Tab 1 (`Chỉnh Màu`): Interactive 2D WB Shift / Tint Pad (Cool/Warm × Green/Magenta) placed cleanly
 *   beside precision sliders (`Nhiệt độ K`, `Tương phản`, `Vùng sáng`, `Vùng tối`, `Độ bão hòa`, `EV`).
 */
@Composable
fun FilmstripLutSheet(
    activeTab: Int,
    activePresetId: String,
    selectedCategory: LutCategory,
    presets: List<FilmPreset>,
    intensity: Float,
    wbKelvinEnabled: Boolean,
    wbKelvin: Int,
    toneTemp: Float,
    toneTint: Float,
    quickContrast: Float,
    quickHighlights: Float,
    quickShadows: Float,
    quickSaturation: Float,
    evOffset: Float,
    hardwareEvRange: ClosedFloatingPointRange<Float> = -3f..3f,
    batchImportProgress: Float?,
    onSelectTab: (Int) -> Unit,
    onSelectCategory: (LutCategory) -> Unit,
    onSelectPreset: (String) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onKelvinChange: (Int) -> Unit,
    onKelvinAuto: () -> Unit,
    onTonePadChange: (Float, Float) -> Unit,
    onTonePadReset: () -> Unit,
    onContrastChange: (Float) -> Unit,
    onHighlightsChange: (Float) -> Unit,
    onShadowsChange: (Float) -> Unit,
    onSaturationChange: (Float) -> Unit,
    onEvChange: (Float) -> Unit,
    onResetAllAdjustments: () -> Unit,
    onManageColorsClick: () -> Unit,
    onBatchImportClick: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var activeAdjustParam by remember { mutableStateOf(ColorAdjustParam.CONTRAST) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xCA101218),
                        Color(0xE20A0B0F)
                    )
                )
            )
            .border(
                width = 0.85.dp,
                color = Color.White.copy(alpha = 0.17f),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("filmstrip_lut_sheet")
    ) {
        // TOP BAR: 2 Tabs (LUT Màu | Chỉnh Màu) + Quick Actions + Close
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Segmented 2-tab pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SheetTabChip(
                    label = strings.tabLutColors,
                    icon = Icons.Filled.Palette,
                    selected = activeTab == 0,
                    tag = "sheet_tab_lut_colors",
                    onClick = { onSelectTab(0) }
                )
                SheetTabChip(
                    label = strings.tabColorAdjust,
                    icon = Icons.Filled.Tune,
                    selected = activeTab == 1,
                    tag = "sheet_tab_color_adjust",
                    onClick = { onSelectTab(1) }
                )
            }

            // Contextual actions per tab
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (activeTab == 0) {
                    // + Import LUT pill
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("filmstrip_import_lut_btn")
                            .clip(RoundedCornerShape(14.dp))
                            .background(NikonZColors.YellowPrimary.copy(alpha = 0.18f))
                            .border(0.8.dp, NikonZColors.YellowPrimary.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .clickable(onClick = onBatchImportClick)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = strings.importLutShortLabel,
                            tint = NikonZColors.YellowPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = strings.importLutShortLabel.removePrefix("+ "),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp,
                            color = NikonZColors.YellowPrimary,
                            maxLines = 1
                        )
                    }

                    // Manage Colors library button
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("filmstrip_manage_colors_btn")
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            .clickable(onClick = onManageColorsClick)
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = strings.manageColorsShort,
                            style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                } else {
                    // Reset all color adjustments pill
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("color_adjust_reset_all_btn")
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            .clickable(onClick = onResetAllAdjustments)
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = strings.resetToneLabel,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = strings.resetToneLabel,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                }

                // Close sheet button
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("filmstrip_close_btn")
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
        }

        if (batchImportProgress != null) {
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { batchImportProgress.coerceIn(0f, 1f) },
                color = NikonZColors.YellowPrimary,
                trackColor = Color.White.copy(alpha = 0.15f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (activeTab == 0) {
            LutFilmstripTabContent(
                activePresetId = activePresetId,
                selectedCategory = selectedCategory,
                presets = presets,
                intensity = intensity,
                onSelectCategory = onSelectCategory,
                onSelectPreset = onSelectPreset,
                onIntensityChange = onIntensityChange
            )
        } else {
            ColorAdjustTabContent(
                activeParam = activeAdjustParam,
                onSelectParam = { activeAdjustParam = it },
                wbKelvinEnabled = wbKelvinEnabled,
                wbKelvin = wbKelvin,
                toneTemp = toneTemp,
                toneTint = toneTint,
                quickContrast = quickContrast,
                quickHighlights = quickHighlights,
                quickShadows = quickShadows,
                quickSaturation = quickSaturation,
                evOffset = evOffset,
                hardwareEvRange = hardwareEvRange,
                onKelvinChange = onKelvinChange,
                onKelvinAuto = onKelvinAuto,
                onTonePadChange = onTonePadChange,
                onTonePadReset = onTonePadReset,
                onContrastChange = onContrastChange,
                onHighlightsChange = onHighlightsChange,
                onShadowsChange = onShadowsChange,
                onSaturationChange = onSaturationChange,
                onEvChange = onEvChange
            )
        }
    }
}

@Composable
private fun SheetTabChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color(0xFF0E0E13) else Color.White.copy(alpha = 0.80f),
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp,
            color = if (selected) Color(0xFF0E0E13) else Color.White.copy(alpha = 0.85f),
            maxLines = 1
        )
    }
}

@Composable
private fun LutFilmstripTabContent(
    activePresetId: String,
    selectedCategory: LutCategory,
    presets: List<FilmPreset>,
    intensity: Float,
    onSelectCategory: (LutCategory) -> Unit,
    onSelectPreset: (String) -> Unit,
    onIntensityChange: (Float) -> Unit
) {
    val strings = LocalAppStrings.current
    val categories = listOf(
        LutCategory.ALL to strings.catAll,
        LutCategory.FUJIFILM to strings.catFujifilm,
        LutCategory.LEICA_M to strings.catLeica,
        LutCategory.HASSEL_X to strings.catHassel,
        LutCategory.KODAK to strings.catKodak,
        LutCategory.MINE to strings.catMine
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            categories.forEach { (cat, label) ->
                val active = cat == selectedCategory
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("filmstrip_cat_${cat.name.lowercase()}")
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) Color.White.copy(alpha = 0.20f) else Color.Transparent)
                        .border(
                            width = 0.8.dp,
                            color = if (active) Color.White.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectCategory(cat) }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 10.sp,
                        color = if (active) Color.White else FilmColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        // Inline Intensity slider
        Row(
            modifier = Modifier.width(190.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.intensity,
                style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                color = FilmColors.TextSecondary,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(6.dp))
            Slider(
                value = intensity,
                onValueChange = onIntensityChange,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = NikonZColors.YellowPrimary,
                    activeTrackColor = NikonZColors.YellowPrimary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
                    .testTag("filmstrip_intensity_slider")
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "${(intensity * 100).roundToInt()}%",
                style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                color = NikonZColors.YellowPrimary,
                maxLines = 1
            )
        }
    }

    Spacer(modifier = Modifier.height(6.dp))

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("filmstrip_presets_row"),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        contentPadding = PaddingValues(end = 6.dp)
    ) {
        item(key = FilmPresets.originalPreset.id) {
            val isOrig = activePresetId == FilmPresets.originalPreset.id
            FilmstripPresetTile(
                title = strings.originalShortLabel,
                badge = "RAW",
                accentColor = Color(0xFF9EA2AE),
                selected = isOrig,
                tag = "filmstrip_preset_original",
                onClick = { onSelectPreset(FilmPresets.originalPreset.id) }
            )
        }

        items(presets, key = { it.id }) { preset ->
            val selected = preset.id == activePresetId
            val badge = when {
                preset.cubeFilePath?.endsWith(".np3", ignoreCase = true) == true ||
                    preset.cubeFilePath?.endsWith(".ncp", ignoreCase = true) == true -> "NP3"
                !preset.cubeFilePath.isNullOrBlank() -> "LUT"
                else -> preset.shortLabel.take(4).uppercase(Locale.US)
            }
            FilmstripPresetTile(
                title = preset.shortDisplayName,
                badge = badge,
                accentColor = Color(preset.accentHex),
                selected = selected,
                tag = "filmstrip_preset_${preset.id}",
                onClick = { onSelectPreset(preset.id) }
            )
        }
    }
}

@Composable
private fun FilmstripPresetTile(
    title: String,
    badge: String,
    accentColor: Color,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
            .width(78.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f)
            )
            .border(
                width = if (selected) 1.5.dp else 0.8.dp,
                color = if (selected) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            accentColor.copy(alpha = 0.92f),
                            accentColor.copy(alpha = 0.45f)
                        )
                    )
                ),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = badge,
                style = OledMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.ExtraBold),
                color = Color.White,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = title,
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 9.5.sp,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.84f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Horizontal Pro Color Adjust Workspace:
 * - Left (~44%): Interactive 2D WB Shift / Tint Pad (Cool/Warm × Magenta/Green) with A/B & G/M coords,
 *   double-tap reset, and instant Reset chip.
 * - Right (~56%): Tone & Exposure Controls (`Nhiệt độ K`, `Tương phản`, `Vùng sáng`, `Vùng tối`,
 *   `Độ bão hòa`, `EV`) with clean scrollable chips + precision slider.
 */
@Composable
private fun ColorAdjustTabContent(
    activeParam: ColorAdjustParam,
    onSelectParam: (ColorAdjustParam) -> Unit,
    wbKelvinEnabled: Boolean,
    wbKelvin: Int,
    toneTemp: Float,
    toneTint: Float,
    quickContrast: Float,
    quickHighlights: Float,
    quickShadows: Float,
    quickSaturation: Float,
    evOffset: Float,
    hardwareEvRange: ClosedFloatingPointRange<Float> = -3f..3f,
    onKelvinChange: (Int) -> Unit,
    onKelvinAuto: () -> Unit,
    onTonePadChange: (Float, Float) -> Unit,
    onTonePadReset: () -> Unit,
    onContrastChange: (Float) -> Unit,
    onHighlightsChange: (Float) -> Unit,
    onShadowsChange: (Float) -> Unit,
    onSaturationChange: (Float) -> Unit,
    onEvChange: (Float) -> Unit
) {
    val strings = LocalAppStrings.current

    fun labelFor(p: ColorAdjustParam): String = when (p) {
        ColorAdjustParam.KELVIN -> strings.wbKelvinLabel
        ColorAdjustParam.CONTRAST -> strings.quickContrastLabel
        ColorAdjustParam.HIGHLIGHTS -> strings.quickHighlightsLabel
        ColorAdjustParam.SHADOWS -> strings.quickShadowsLabel
        ColorAdjustParam.SATURATION -> strings.quickSaturationLabel
        ColorAdjustParam.EV -> "EV"
    }

    fun valueTextFor(p: ColorAdjustParam): String = when (p) {
        ColorAdjustParam.KELVIN -> if (wbKelvinEnabled) "${wbKelvin}K" else strings.autoShortLabel
        ColorAdjustParam.CONTRAST -> String.format(Locale.US, "%+d", (quickContrast * 100f).roundToInt())
        ColorAdjustParam.HIGHLIGHTS -> String.format(Locale.US, "%+d", (quickHighlights * 100f).roundToInt())
        ColorAdjustParam.SHADOWS -> String.format(Locale.US, "%+d", (quickShadows * 100f).roundToInt())
        ColorAdjustParam.SATURATION -> String.format(Locale.US, "%+d", (quickSaturation * 100f).roundToInt())
        ColorAdjustParam.EV -> String.format(Locale.US, "%+.1f", evOffset)
    }

    fun isModified(p: ColorAdjustParam): Boolean = when (p) {
        ColorAdjustParam.KELVIN -> wbKelvinEnabled
        ColorAdjustParam.CONTRAST -> abs(quickContrast) > 0.02f
        ColorAdjustParam.HIGHLIGHTS -> abs(quickHighlights) > 0.02f
        ColorAdjustParam.SHADOWS -> abs(quickShadows) > 0.02f
        ColorAdjustParam.SATURATION -> abs(quickSaturation) > 0.02f
        ColorAdjustParam.EV -> abs(evOffset) > 0.05f
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // LEFT: Interactive 2D WB Shift / Tint Pad (Cool/Warm × Magenta/Green)
        WbShift2DPadCard(
            temp = toneTemp,
            tint = toneTint,
            coolLabel = strings.toneCool,
            warmLabel = strings.toneWarm,
            magentaLabel = strings.toneMagenta,
            greenLabel = strings.toneGreen,
            resetLabel = strings.resetToneLabel,
            onChange = onTonePadChange,
            onReset = onTonePadReset,
            modifier = Modifier.weight(0.45f)
        )

        // RIGHT: Tone & Exposure Sliders Panel
        Column(
            modifier = Modifier.weight(0.55f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Parameter chips row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ColorAdjustParam.entries.forEach { param ->
                    val selected = param == activeParam
                    val modified = isModified(param)
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("color_param_${param.name.lowercase()}")
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                when {
                                    selected -> NikonZColors.YellowPrimary.copy(alpha = 0.22f)
                                    modified -> Color.White.copy(alpha = 0.12f)
                                    else -> Color.White.copy(alpha = 0.05f)
                                }
                            )
                            .border(
                                width = if (selected) 1.2.dp else 0.8.dp,
                                color = when {
                                    selected -> NikonZColors.YellowPrimary
                                    modified -> Color.White.copy(alpha = 0.34f)
                                    else -> Color.White.copy(alpha = 0.12f)
                                },
                                shape = RoundedCornerShape(11.dp)
                            )
                            .clickable { onSelectParam(param) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = labelFor(param),
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 10.sp,
                            color = if (selected) Color.White else Color.White.copy(alpha = 0.80f),
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = valueTextFor(param),
                            style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = if (selected || modified) NikonZColors.YellowPrimary else FilmColors.TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            // Active Slider Row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(13.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = labelFor(activeParam),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (activeParam == ColorAdjustParam.KELVIN) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("kelvin_auto_btn")
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (!wbKelvinEnabled) NikonZColors.YellowPrimary
                                        else Color.White.copy(alpha = 0.10f)
                                    )
                                    .clickable(onClick = onKelvinAuto)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.autoShortLabel,
                                    style = OledMonoStyle.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
                                    color = if (!wbKelvinEnabled) Color(0xFF0E0E13) else Color.White
                                )
                            }
                        }
                        Text(
                            text = valueTextFor(activeParam),
                            style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            color = NikonZColors.YellowPrimary,
                            maxLines = 1
                        )
                    }
                }

                when (activeParam) {
                    ColorAdjustParam.KELVIN -> {
                        Slider(
                            value = wbKelvin.toFloat().coerceIn(2500f, 10000f),
                            onValueChange = { onKelvinChange(it.roundToInt()) },
                            valueRange = 2500f..10000f,
                            colors = SliderDefaults.colors(
                                thumbColor = NikonZColors.YellowPrimary,
                                activeTrackColor = Color(0xFFFFB74D),
                                inactiveTrackColor = Color(0xFF64B5F6).copy(alpha = 0.38f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .testTag("color_adjust_active_slider")
                        )
                    }
                    ColorAdjustParam.EV -> {
                        Slider(
                            value = evOffset.coerceIn(hardwareEvRange.start, hardwareEvRange.endInclusive),
                            onValueChange = onEvChange,
                            valueRange = hardwareEvRange,
                            colors = SliderDefaults.colors(
                                thumbColor = NikonZColors.YellowPrimary,
                                activeTrackColor = NikonZColors.YellowPrimary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.20f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .testTag("color_adjust_active_slider")
                        )
                    }
                    else -> {
                        val (currentVal, onValChange) = when (activeParam) {
                            ColorAdjustParam.CONTRAST -> quickContrast to onContrastChange
                            ColorAdjustParam.HIGHLIGHTS -> quickHighlights to onHighlightsChange
                            ColorAdjustParam.SHADOWS -> quickShadows to onShadowsChange
                            ColorAdjustParam.SATURATION -> quickSaturation to onSaturationChange
                            else -> 0f to onContrastChange
                        }
                        Slider(
                            value = currentVal.coerceIn(-1f, 1f),
                            onValueChange = onValChange,
                            valueRange = -1f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = NikonZColors.YellowPrimary,
                                activeTrackColor = NikonZColors.YellowPrimary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.20f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .testTag("color_adjust_active_slider")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tactile 2D White Balance Shift / Tint Pad (Cool/Warm on X-axis, Magenta/Green on Y-axis).
 * - Smooth 4-directional gradient + 4-quadrant crosshair + draggable center dot `O`.
 * - Single-finger tap or drag updates GLSL Preview, Photo, and 60fps Video in real time.
 * - Double-tap anywhere on the pad OR tap the top-right `Đặt lại` chip to snap back to `(0, 0)`.
 * - Displays compact pro `A/B` & `G/M` coordinates (Nikon/Fujifilm convention).
 */
@Composable
private fun WbShift2DPadCard(
    temp: Float,
    tint: Float,
    coolLabel: String,
    warmLabel: String,
    magentaLabel: String,
    greenLabel: String,
    resetLabel: String,
    onChange: (Float, Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isShifted = abs(temp) > 0.02f || abs(tint) > 0.02f
    val abSteps = (temp * 9f).roundToInt()
    val gmSteps = (tint * 9f).roundToInt()
    val abText = when {
        abSteps > 0 -> "A$abSteps"
        abSteps < 0 -> "B${abs(abSteps)}"
        else -> "A/B 0"
    }
    val gmText = when {
        gmSteps > 0 -> "M$gmSteps"
        gmSteps < 0 -> "G${abs(gmSteps)}"
        else -> "G/M 0"
    }

    fun emitNormalizedPosition(posX: Float, posY: Float, widthPx: Float, heightPx: Float) {
        if (widthPx <= 1f || heightPx <= 1f) return
        val rawX = ((posX / widthPx) * 2f - 1f).coerceIn(-1f, 1f)
        val rawY = (1f - (posY / heightPx) * 2f).coerceIn(-1f, 1f)
        // Subtle magnetic center snap within 3% so returning to neutral feels crisp
        val nx = if (abs(rawX) < 0.03f) 0f else rawX
        val ny = if (abs(rawY) < 0.03f) 0f else rawY
        onChange(nx, ny)
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Header row: WB Shift coordinates (A/B • G/M) + Compact Reset chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "WB",
                    style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold),
                    color = Color.White.copy(alpha = 0.85f)
                )
                Text(
                    text = "$abText • $gmText",
                    style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                    color = if (isShifted) NikonZColors.YellowPrimary else FilmColors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.testTag("wb_shift_2d_coords")
                )
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("wb_shift_2d_reset_btn")
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isShifted) NikonZColors.YellowPrimary.copy(alpha = 0.20f)
                        else Color.White.copy(alpha = 0.07f)
                    )
                    .border(
                        width = 0.7.dp,
                        color = if (isShifted) NikonZColors.YellowPrimary.copy(alpha = 0.75f)
                        else Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable(onClick = onReset)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = resetLabel,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.sp,
                    color = if (isShifted) NikonZColors.YellowPrimary else Color.White.copy(alpha = 0.75f),
                    maxLines = 1
                )
            }
        }

        // Interactive 2D Chromatic Pad
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(98.dp)
                .testTag("wb_shift_2d_pad")
                .clip(RoundedCornerShape(13.dp))
                .border(
                    width = if (isShifted) 1.1.dp else 0.9.dp,
                    color = if (isShifted) NikonZColors.YellowPrimary.copy(alpha = 0.75f)
                    else Color.White.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(13.dp)
                )
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { pos ->
                            emitNormalizedPosition(pos.x, pos.y, size.width.toFloat(), size.height.toFloat())
                        },
                        onDoubleTap = { onReset() }
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            emitNormalizedPosition(pos.x, pos.y, size.width.toFloat(), size.height.toFloat())
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            emitNormalizedPosition(
                                change.position.x,
                                change.position.y,
                                size.width.toFloat(),
                                size.height.toFloat()
                            )
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val cy = h * 0.5f

                // 1. Horizontal Cool (Blue) <-> Neutral <-> Warm (Amber-Orange) gradient
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF195C9E),
                            Color(0xFF23262E),
                            Color(0xFFC86C22)
                        )
                    )
                )
                // 2. Vertical Magenta (Top) <-> Transparent <-> Green (Bottom) translucent gradient
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0x88BA297D),
                            Color(0x00000000),
                            Color(0x881A8A50)
                        )
                    )
                )

                // 3. Subtle 4x4 studio reference grid lines
                val gridColor = Color.White.copy(alpha = 0.10f)
                for (i in 1..3) {
                    if (i == 2) continue
                    val gx = w * (i / 4f)
                    val gy = h * (i / 4f)
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 0.8f)
                    drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 0.8f)
                }

                // 4. Crisp 4-quadrant crosshair lines
                val axisColor = Color.White.copy(alpha = 0.34f)
                drawLine(axisColor, Offset(0f, cy), Offset(w, cy), strokeWidth = 1.2f)
                drawLine(axisColor, Offset(cx, 0f), Offset(cx, h), strokeWidth = 1.2f)

                // Center origin reference circle
                drawCircle(
                    color = Color.White.copy(alpha = 0.36f),
                    radius = 4.5f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.1f)
                )

                // 5. Draggable puck position `O`
                val px = ((temp.coerceIn(-1f, 1f) + 1f) * 0.5f) * w
                val py = ((1f - tint.coerceIn(-1f, 1f)) * 0.5f) * h

                if (isShifted) {
                    drawLine(
                        color = NikonZColors.YellowPrimary.copy(alpha = 0.55f),
                        start = Offset(cx, cy),
                        end = Offset(px, py),
                        strokeWidth = 1.5f
                    )
                }

                // Outer shadow halo
                drawCircle(
                    color = Color.Black.copy(alpha = 0.52f),
                    radius = 12.5f,
                    center = Offset(px, py)
                )
                // Crisp ring `O`
                drawCircle(
                    color = if (isShifted) NikonZColors.YellowPrimary else Color.White,
                    radius = 9.5f,
                    center = Offset(px, py),
                    style = Stroke(width = 2.6f)
                )
                // Inner core dot
                drawCircle(
                    color = Color.White,
                    radius = 3.2f,
                    center = Offset(px, py)
                )
            }

            // 4 Axis labels inside pad edges
            Text(
                text = magentaLabel,
                style = OledMonoStyle.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
                color = Color.White.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 3.dp)
            )
            Text(
                text = greenLabel,
                style = OledMonoStyle.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
                color = Color.White.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
            )
            Text(
                text = coolLabel,
                style = OledMonoStyle.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
                color = Color.White.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 5.dp)
            )
            Text(
                text = warmLabel,
                style = OledMonoStyle.copy(fontSize = 7.5.sp, fontWeight = FontWeight.Bold),
                color = Color.White.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 5.dp)
            )
        }
    }
}
