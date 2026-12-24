package com.filmsim.studio.app.ui.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.LutCategory
import com.filmsim.studio.app.data.MediaCaptureType
import com.filmsim.studio.app.gl.FilmGlEngine
import com.filmsim.studio.app.gl.LiveCameraViewport
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.GlassCard
import com.filmsim.studio.app.ui.components.PhotoVideoSwitchPill
import com.filmsim.studio.app.ui.components.TonePad2D
import com.filmsim.studio.app.ui.components.VideoRecordingHudPill
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlin.math.roundToInt

@Composable
fun LutStudioModeOverlay(
    state: FilmSimUiState,
    glEngine: FilmGlEngine,
    onSelectMode: (CameraMode) -> Unit,
    onSelectMediaType: (MediaCaptureType) -> Unit,
    onSelectCategory: (LutCategory) -> Unit,
    onSelectPreset: (String) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onTonePadChange: (Float, Float) -> Unit,
    onTonePadReset: () -> Unit,
    onOriginalHoldChange: (Boolean) -> Unit,
    onAddCubeLut: () -> Unit,
    onOpenManageColors: () -> Unit,
    onDeletePreset: (String) -> Unit,
    onPickGalleryPhoto: () -> Unit,
    onReturnToLive: () -> Unit,
    onShutter: () -> Unit
) {
    val strings = LocalAppStrings.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("mode_lut_studio_root")
    ) {
        // Compact header bar with LUT PREVIEW label + Mode switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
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
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.lutPreview,
                    style = OledMonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PhotoVideoSwitchPill(
                    activeType = state.mediaCaptureType,
                    isRecording = state.isRecordingVideo,
                    onSelect = onSelectMediaType
                )

                // Quick capture / record button in studio
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("lut_studio_shutter")
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (state.isRecordingVideo) FilmColors.CrimsonGlow else FilmColors.Crimson)
                        .clickable(onClick = onShutter)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val actionIcon = when {
                        state.isRecordingVideo -> Icons.Filled.Stop
                        state.mediaCaptureType == MediaCaptureType.VIDEO -> Icons.Filled.Videocam
                        else -> Icons.Filled.CameraAlt
                    }
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = if (state.mediaCaptureType == MediaCaptureType.VIDEO) strings.modeVideo else strings.modePhoto,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 3-Column LUT Studio Workspace
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // COLUMN 1 (Left Large): Embedded LiveCameraViewport + Hold for Original + Crimson Intensity Slider
            Column(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight()
            ) {
                LiveCameraViewport(
                    engine = glEngine,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(14.dp))
                        .testTag("lut_live_viewport")
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    onOriginalHoldChange(true)
                                    tryAwaitRelease()
                                    onOriginalHoldChange(false)
                                }
                            )
                        }
                ) {
                    // Top-left preset badge or ORIGINAL indicator
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(FilmColors.Obsidian.copy(alpha = 0.76f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (state.isShowingOriginal) "ORIGINAL" else state.activePreset.name,
                            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = if (state.isShowingOriginal) FilmColors.OledAmber else Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    if (state.isRecordingVideo) {
                        VideoRecordingHudPill(
                            durationMs = state.recordingDurationMs,
                            audioEnabled = state.isRecordingAudioActive,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                        )
                    }

                    // Top-right button to open a Gallery photo for post-capture LUT grading (or return to Live)
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("lut_pick_photo_button")
                            .clip(RoundedCornerShape(14.dp))
                            .background(FilmColors.GlassSurface)
                            .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(14.dp))
                            .clickable {
                                if (state.isGradingImportedPhoto) onReturnToLive() else onPickGalleryPhoto()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (state.isGradingImportedPhoto) Icons.Filled.Videocam else Icons.Filled.ImageSearch,
                            contentDescription = strings.pickPhotoGrade,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (state.isGradingImportedPhoto) strings.returnLive else strings.pickPhotoGrade,
                            style = OledMonoStyle.copy(fontSize = 9.sp),
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    // Bottom hint for press-and-hold Before/After comparison
                    Text(
                        text = strings.beforeAfterHint,
                        style = OledMonoStyle.copy(fontSize = 9.sp),
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(FilmColors.Obsidian.copy(alpha = 0.58f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Crimson Intensity Slider (0% - 100%)
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 12.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.intensity,
                            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = FilmColors.TextSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Slider(
                            value = state.settings.intensity,
                            onValueChange = onIntensityChange,
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = FilmColors.CrimsonGlow,
                                activeTrackColor = FilmColors.Crimson,
                                inactiveTrackColor = Color.White.copy(alpha = 0.20f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                                .testTag("lut_intensity_slider")
                        )
                        Text(
                            text = "${(state.settings.intensity * 100f).roundToInt()}%",
                            style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            color = FilmColors.CrimsonGlow,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // COLUMN 2 (Middle Narrow): Crimson + ADD LUT button (no duplicate +) + Category Filter Stack
            Column(
                modifier = Modifier
                    .width(96.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .testTag("add_lut_cube_button")
                        .clip(RoundedCornerShape(11.dp))
                        .background(FilmColors.Crimson)
                        .border(1.dp, FilmColors.CrimsonGlow, RoundedCornerShape(11.dp))
                        .clickable(onClick = onAddCubeLut)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = strings.addLut,
                        style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .testTag("manage_colors_studio_button")
                        .clip(RoundedCornerShape(11.dp))
                        .background(com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary.copy(alpha = 0.16f))
                        .border(
                            1.dp,
                            com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary,
                            RoundedCornerShape(11.dp)
                        )
                        .clickable(onClick = onOpenManageColors)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = strings.manageColorsTitle,
                            tint = com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = strings.manageColorsShort,
                            style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val categories = listOf(
                    LutCategory.ALL to strings.catAll,
                    LutCategory.FUJIFILM to strings.catFujifilm,
                    LutCategory.LEICA_M to strings.catLeica,
                    LutCategory.HASSEL_X to strings.catHassel,
                    LutCategory.KODAK to strings.catKodak,
                    LutCategory.MINE to strings.catMine
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(categories) { (cat, label) ->
                        val active = cat == state.selectedCategory
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .testTag("lut_cat_${cat.name.lowercase()}")
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (active) FilmColors.Crimson.copy(alpha = 0.25f) else FilmColors.GlassSurface
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (active) FilmColors.Crimson else FilmColors.GlassBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelectCategory(cat) }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp,
                                color = if (active) Color.White else FilmColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // COLUMN 3 (Right): Balanced 55% scrollable preset list + 45% 2D Tone Pad
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val list = state.filteredPresets
                if (list.isEmpty()) {
                    GlassCard(
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxWidth(),
                        cornerRadius = 12.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.noCustomLuts,
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 12.sp,
                                color = FilmColors.TextMuted
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxWidth()
                            .testTag("lut_preset_list"),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        contentPadding = PaddingValues(bottom = 4.dp)
                    ) {
                        items(list, key = { it.id }) { preset ->
                            val selected = preset.id == state.activePreset.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .testTag("lut_card_${preset.id}")
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        if (selected) FilmColors.Crimson.copy(alpha = 0.22f) else FilmColors.GlassSurface
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                                        shape = RoundedCornerShape(11.dp)
                                    )
                                    .clickable { onSelectPreset(preset.id) }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.accentHex))
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = preset.name,
                                            fontFamily = SpaceGroteskFontFamily,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 12.sp,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (preset.cubeFilePath != null || preset.isCustomRecipe) {
                                            Text(
                                                text = preset.lutFormatLabel ?: "3D .CUBE",
                                                style = OledMonoStyle.copy(fontSize = 8.sp),
                                                color = com.filmsim.studio.app.ui.components.NikonZColors.YellowPrimary
                                            )
                                        }
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "Selected",
                                            tint = FilmColors.CrimsonGlow,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    if (!preset.isOriginalBypass) {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("lut_delete_${preset.id}")
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .clickable { onDeletePreset(preset.id) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = strings.deleteColorAction,
                                                tint = FilmColors.TextMuted,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom-Right 2D Tone Pad taking exact 45% height so preset list is always visible & scrollable
                TonePad2D(
                    temp = state.settings.toneTemp,
                    tint = state.settings.toneTint,
                    coolLabel = strings.toneCool,
                    warmLabel = strings.toneWarm,
                    greenLabel = strings.toneGreen,
                    magentaLabel = strings.toneMagenta,
                    onChange = onTonePadChange,
                    onReset = onTonePadReset,
                    modifier = Modifier
                        .weight(0.45f)
                        .fillMaxWidth()
                )
            }
        }
    }
}
