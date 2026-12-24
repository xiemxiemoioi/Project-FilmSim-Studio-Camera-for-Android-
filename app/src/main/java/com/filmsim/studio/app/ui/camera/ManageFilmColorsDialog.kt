package com.filmsim.studio.app.ui.camera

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.FilmPreset
import com.filmsim.studio.app.data.FilmPresets
import com.filmsim.studio.app.data.FilmShaderParams
import com.filmsim.studio.app.data.LutCategory
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.NikonZColors
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlin.math.roundToInt

/**
 * Manage Default Film Colors (delete/hide or restore built-in colors)
 * + Create Custom Film Color Recipes + Quick Import Nikon .NP3 / .CUBE LUTs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManageFilmColorsDialog(
    hiddenDefaultIds: Set<String>,
    customPresets: List<FilmPreset>,
    onHideDefault: (String) -> Unit,
    onRestoreDefault: (String) -> Unit,
    onRestoreAllDefaults: () -> Unit,
    onDeleteCustom: (String) -> Unit,
    onCreateCustomRecipe: (
        name: String,
        shortLabel: String,
        category: LutCategory,
        accentHex: Long,
        shaderParams: FilmShaderParams
    ) -> Unit,
    onImportLutFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Manage Defaults & Mine, 1 = Create New Color

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmColors.Obsidian.copy(alpha = 0.92f))
            .safeDrawingPadding()
            .padding(14.dp)
            .testTag("manage_film_colors_dialog"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(FilmColors.GlassSurfaceSolid)
                .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = null,
                        tint = NikonZColors.YellowPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.manageColorsTitle,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("manage_colors_import_np3")
                            .clip(RoundedCornerShape(10.dp))
                            .background(NikonZColors.YellowPrimary)
                            .clickable(onClick = onImportLutFiles)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.FileUpload,
                                contentDescription = strings.addLut,
                                tint = Color.Black,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = ".NP3 / LUT",
                                style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = Color.Black
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("manage_colors_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = strings.close,
                            tint = Color.White
                        )
                    }
                }
            }

            // Tab Switcher: Default Library vs Create Custom Film Color
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tabs = listOf(
                    0 to strings.tabDefaultColors,
                    1 to strings.tabCreateColor
                )
                tabs.forEach { (idx, label) ->
                    val selected = activeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("manage_colors_tab_$idx")
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (selected) FilmColors.Crimson else Color(0xFF1D1B24))
                            .border(
                                1.dp,
                                if (selected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                                RoundedCornerShape(11.dp)
                            )
                            .clickable { activeTab = idx }
                            .padding(vertical = 9.dp),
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

            HorizontalDivider(color = FilmColors.GlassBorder)

            if (activeTab == 0) {
                // TAB 0: Toggle/Delete/Restore Built-in Default Colors & Delete Custom Presets
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val activeBuiltIns = FilmPresets.builtInPresets.size - hiddenDefaultIds.size
                        Text(
                            text = "${strings.defaultColorsSummary} ($activeBuiltIns/${FilmPresets.builtInPresets.size})",
                            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = FilmColors.OledAmber
                        )
                        if (hiddenDefaultIds.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("restore_all_default_colors")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF252230))
                                    .border(1.dp, FilmColors.OledAmber.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                    .clickable(onClick = onRestoreAllDefaults)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Restore,
                                    contentDescription = strings.restoreAllDefaults,
                                    tint = FilmColors.OledAmber,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = strings.restoreAllDefaults,
                                    style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                                    color = FilmColors.OledAmber
                                )
                            }
                        }
                    }

                    // Built-in default presets list (toggle add / delete)
                    FilmPresets.builtInPresets.forEach { preset ->
                        val isHidden = preset.id in hiddenDefaultIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (isHidden) Color(0xFF141319) else Color(0xFF1E1C26))
                                .border(
                                    1.dp,
                                    if (isHidden) FilmColors.GlassBorder else Color(preset.accentHex).copy(alpha = 0.45f),
                                    RoundedCornerShape(11.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Color(preset.accentHex).copy(alpha = if (isHidden) 0.35f else 1f)
                                        )
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.name,
                                        fontFamily = SpaceGroteskFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = if (isHidden) FilmColors.TextMuted else Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${preset.category.name} · ${preset.shortLabel}",
                                        style = OledMonoStyle.copy(fontSize = 8.5.sp),
                                        color = FilmColors.TextSecondary
                                    )
                                }
                            }

                            if (isHidden) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("restore_default_${preset.id}")
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(NikonZColors.YellowPrimary.copy(alpha = 0.18f))
                                        .border(1.dp, NikonZColors.YellowPrimary, RoundedCornerShape(9.dp))
                                        .clickable { onRestoreDefault(preset.id) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = strings.addBackColor,
                                            tint = NikonZColors.YellowPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = strings.addBackColor,
                                            style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                                            color = NikonZColors.YellowPrimary
                                        )
                                    }
                                }
                            } else {
                                IconButton(
                                    onClick = { onHideDefault(preset.id) },
                                    modifier = Modifier.testTag("delete_default_${preset.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = strings.deleteColorAction,
                                        tint = FilmColors.CrimsonGlow,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // User custom recipes & imported LUTs section
                    if (customPresets.isNotEmpty()) {
                        HorizontalDivider(color = FilmColors.GlassBorder)
                        Text(
                            text = "${strings.catMine} (${customPresets.size})",
                            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = NikonZColors.YellowPrimary
                        )
                        customPresets.forEach { preset ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color(0xFF1F1D26))
                                    .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(11.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.accentHex))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = preset.name,
                                            fontFamily = SpaceGroteskFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = preset.lutFormatLabel ?: "CUSTOM",
                                            style = OledMonoStyle.copy(fontSize = 8.5.sp),
                                            color = NikonZColors.YellowPrimary
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteCustom(preset.id) },
                                    modifier = Modifier.testTag("manage_delete_custom_${preset.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = strings.deleteColorAction,
                                        tint = FilmColors.CrimsonGlow,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // TAB 1: Create New Custom Film Color Recipe
                CreateCustomColorTab(
                    onSave = { name, badge, cat, accent, params ->
                        onCreateCustomRecipe(name, badge, cat, accent, params)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateCustomColorTab(
    onSave: (
        name: String,
        shortLabel: String,
        category: LutCategory,
        accentHex: Long,
        shaderParams: FilmShaderParams
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf("") }
    var shortCode by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(LutCategory.MINE) }
    var accentHex by remember { mutableLongStateOf(0xFFFFD600L) }

    var contrast by remember { mutableFloatStateOf(1.10f) }
    var saturation by remember { mutableFloatStateOf(1.08f) }
    var warmth by remember { mutableFloatStateOf(0.05f) } // -0.25..+0.25
    var shadowLift by remember { mutableFloatStateOf(0.01f) }
    var grain by remember { mutableFloatStateOf(0.04f) }
    var vignette by remember { mutableFloatStateOf(0.08f) }
    var halation by remember { mutableFloatStateOf(0.04f) }
    var isMonochrome by remember { mutableStateOf(false) }

    val swatches = listOf(
        0xFFFFD600L, // Nikon Z Yellow
        0xFFE61938L, // Studio Crimson
        0xFF3E8EF7L, // Provia Blue
        0xFF2A9D8FL, // Classic Neg Teal
        0xFFF4A261L, // Warm Amber
        0xFFA855F7L, // Cine Violet
        0xFF34D399L, // Emerald
        0xFFB5BAC4L  // Monochrome Silver
    )

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Name + Short Code inputs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(26) },
                singleLine = true,
                label = { Text(strings.customColorNameLabel, fontSize = 11.sp) },
                placeholder = { Text("Nikon Z Gold 200", fontSize = 12.sp, color = FilmColors.TextMuted) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NikonZColors.YellowPrimary,
                    unfocusedBorderColor = FilmColors.GlassBorder,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedLabelColor = NikonZColors.YellowPrimary,
                    unfocusedLabelColor = FilmColors.TextSecondary,
                    cursorColor = NikonZColors.YellowPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("create_color_name_input")
            )
            OutlinedTextField(
                value = shortCode,
                onValueChange = { shortCode = it.take(4).uppercase() },
                singleLine = true,
                label = { Text("TAG", fontSize = 11.sp) },
                placeholder = { Text("ZGD", fontSize = 12.sp, color = FilmColors.TextMuted) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NikonZColors.YellowPrimary,
                    unfocusedBorderColor = FilmColors.GlassBorder,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedLabelColor = NikonZColors.YellowPrimary,
                    unfocusedLabelColor = FilmColors.TextSecondary,
                    cursorColor = NikonZColors.YellowPrimary
                ),
                modifier = Modifier
                    .width(90.dp)
                    .testTag("create_color_tag_input")
            )
        }

        // Accent Swatch Row
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            swatches.forEach { hex ->
                val picked = accentHex == hex
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(hex))
                        .border(
                            width = if (picked) 2.5.dp else 1.dp,
                            color = if (picked) Color.White else Color.Black.copy(alpha = 0.4f),
                            shape = CircleShape
                        )
                        .clickable { accentHex = hex },
                    contentAlignment = Alignment.Center
                ) {
                    if (picked) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Category pills
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                LutCategory.MINE to strings.catMine,
                LutCategory.FUJIFILM to strings.catFujifilm,
                LutCategory.LEICA_M to strings.catLeica,
                LutCategory.HASSEL_X to strings.catHassel,
                LutCategory.KODAK to strings.catKodak
            ).forEach { (cat, label) ->
                val selected = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) FilmColors.Crimson else Color(0xFF1F1D26))
                        .border(
                            1.dp,
                            if (selected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { selectedCategory = cat }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = label,
                        style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }
        }

        // Film Chemistry Sliders
        RecipeSliderRow(
            label = strings.sliderContrast,
            valueText = String.format(java.util.Locale.US, "%.2fx", contrast),
            value = contrast,
            range = 0.75f..1.45f,
            onValueChange = { contrast = it }
        )
        RecipeSliderRow(
            label = strings.sliderSaturation,
            valueText = "${(saturation * 100f).roundToInt()}%",
            value = saturation,
            range = 0.0f..1.60f,
            onValueChange = { saturation = it }
        )
        RecipeSliderRow(
            label = strings.sliderWarmth,
            valueText = "${if (warmth >= 0f) "+" else ""}${(warmth * 100f).roundToInt()}",
            value = warmth,
            range = -0.25f..0.25f,
            onValueChange = { warmth = it }
        )
        RecipeSliderRow(
            label = strings.sliderGrain,
            valueText = "${(grain * 100f).roundToInt()}%",
            value = grain,
            range = 0.0f..0.18f,
            onValueChange = { grain = it }
        )
        RecipeSliderRow(
            label = strings.sliderVignette,
            valueText = "${(vignette * 100f).roundToInt()}%",
            value = vignette,
            range = 0.0f..0.25f,
            onValueChange = { vignette = it }
        )
        RecipeSliderRow(
            label = strings.sliderHalation,
            valueText = "${(halation * 100f).roundToInt()}%",
            value = halation,
            range = 0.0f..0.25f,
            onValueChange = { halation = it }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.sliderMonochrome,
                fontFamily = SpaceGroteskFontFamily,
                fontSize = 12.5.sp,
                color = FilmColors.TextPrimary
            )
            Switch(
                checked = isMonochrome,
                onCheckedChange = { isMonochrome = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = NikonZColors.YellowPrimary
                )
            )
        }

        Button(
            onClick = {
                val params = FilmShaderParams(
                    contrast = contrast,
                    saturation = if (isMonochrome) 0f else saturation,
                    shadowLift = shadowLift,
                    highlightRolloff = 0.16f,
                    colorChrome = ((saturation - 1.0f).coerceAtLeast(0f) * 0.4f).coerceIn(0f, 0.35f),
                    grain = grain,
                    halation = halation,
                    vignette = vignette,
                    monochrome = if (isMonochrome) 1.0f else 0.0f,
                    matrixR = (1.0f + warmth * 0.42f).coerceIn(0.85f, 1.18f),
                    matrixG = 1.0f,
                    matrixB = (1.0f - warmth * 0.42f).coerceIn(0.85f, 1.18f)
                )
                onSave(
                    name.ifBlank { "Nikon Z Custom" },
                    shortCode,
                    selectedCategory,
                    accentHex,
                    params
                )
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = NikonZColors.YellowPrimary,
                contentColor = Color.Black
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("save_custom_color_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = strings.saveCustomColorAction,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp
            )
        }
    }
}

@Composable
private fun RecipeSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = OledMonoStyle.copy(fontSize = 10.sp),
                color = FilmColors.TextSecondary
            )
            Text(
                text = valueText,
                style = OledMonoStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                color = NikonZColors.YellowPrimary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = NikonZColors.YellowPrimary,
                activeTrackColor = NikonZColors.YellowGold,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
        )
    }
}
