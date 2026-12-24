package com.filmsim.studio.app.ui.camera

import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.filmsim.studio.app.data.CapturedPhoto
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun GalleryAndDiptychSheet(
    photos: List<CapturedPhoto>,
    onStitchDiptych: (CapturedPhoto, CapturedPhoto) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var diptychActive by remember { mutableStateOf(false) }
    val selectedForDiptych = remember { mutableStateListOf<CapturedPhoto>() }
    var inspectedPhoto by remember { mutableStateOf<CapturedPhoto?>(null) }

    BackHandler {
        when {
            inspectedPhoto != null -> inspectedPhoto = null
            diptychActive -> {
                diptychActive = false
                selectedForDiptych.clear()
            }
            else -> onDismiss()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmColors.Obsidian.copy(alpha = 0.96f))
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("gallery_overlay")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        tint = FilmColors.CrimsonGlow,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.galleryTitle,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = Color.White
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Toggle Diptych Stitch mode
                    Button(
                        onClick = {
                            diptychActive = !diptychActive
                            selectedForDiptych.clear()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (diptychActive) FilmColors.Crimson else FilmColors.GlassSurfaceElevated,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.testTag("gallery_toggle_diptych")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ViewColumn,
                            contentDescription = strings.diptychMode,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.diptychMode,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("gallery_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = strings.close,
                            tint = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (photos.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "DCIM/FilmSimStudio",
                        style = OledMonoStyle.copy(fontSize = 13.sp),
                        color = FilmColors.TextMuted
                    )
                }
            } else {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Photo grid
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .fillMaxHeight(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(photos, key = { it.uriString }) { photo ->
                            val selectionIdx = selectedForDiptych.indexOf(photo)
                            val isSelected = selectionIdx >= 0
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) FilmColors.CrimsonGlow else FilmColors.GlassBorder,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        if (diptychActive) {
                                            if (!photo.isVideo) {
                                                if (isSelected) {
                                                    selectedForDiptych.remove(photo)
                                                } else if (selectedForDiptych.size < 2) {
                                                    selectedForDiptych.add(photo)
                                                }
                                            }
                                        } else {
                                            inspectedPhoto = photo
                                        }
                                    }
                            ) {
                                if (photo.isVideo) {
                                    VideoFrameThumbnail(
                                        uriString = photo.uriString,
                                        contentDescription = photo.filmName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    // Top-left video indicator + duration badge
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(5.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(FilmColors.Obsidian.copy(alpha = 0.78f))
                                            .border(0.75.dp, FilmColors.CrimsonGlow.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Videocam,
                                            contentDescription = strings.modeVideo,
                                            tint = FilmColors.CrimsonGlow,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = formatDurationMs(photo.durationMs),
                                            style = OledMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                            color = Color.White
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(FilmColors.Obsidian.copy(alpha = 0.65f))
                                            .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = strings.playVideo,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else {
                                    AsyncImage(
                                        model = photo.uriString,
                                        contentDescription = photo.filmName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Text(
                                    text = photo.filmName,
                                    style = OledMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .background(FilmColors.Obsidian.copy(alpha = 0.68f))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(5.dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(FilmColors.Crimson),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${selectionIdx + 1}",
                                            style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Right Preview Panel: Diptych Live Composer OR Selected Photo Inspector
                    if (diptychActive) {
                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(FilmColors.GlassSurface)
                                .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.diptychPickTwo,
                                fontFamily = SpaceGroteskFontFamily,
                                fontSize = 12.sp,
                                color = FilmColors.TextSecondary
                            )

                            // Live black-bordered 35mm Diptych preview
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 8.dp)
                                    .aspectRatio(4f / 3f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF0D0C10))
                                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DiptychSlot(
                                    photo = selectedForDiptych.getOrNull(0),
                                    slotIndex = 1,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                                DiptychSlot(
                                    photo = selectedForDiptych.getOrNull(1),
                                    slotIndex = 2,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }

                            Button(
                                onClick = {
                                    if (selectedForDiptych.size == 2) {
                                        onStitchDiptych(selectedForDiptych[0], selectedForDiptych[1])
                                        selectedForDiptych.clear()
                                        diptychActive = false
                                    }
                                },
                                enabled = selectedForDiptych.size == 2,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FilmColors.Crimson,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("gallery_save_diptych_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.diptychCreate,
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else if (inspectedPhoto != null) {
                        val photo = inspectedPhoto!!
                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(FilmColors.GlassSurface)
                                .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(14.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (photo.isVideo) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF0E0D12)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    VideoFrameThumbnail(
                                        uriString = photo.uriString,
                                        contentDescription = photo.filmName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Button(
                                        onClick = {
                                            runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(Uri.parse(photo.uriString), "video/mp4")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(intent)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = FilmColors.Crimson,
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("gallery_play_video_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = strings.playVideo,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${strings.playVideo} (${formatDurationMs(photo.durationMs)})",
                                            fontFamily = SpaceGroteskFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            } else {
                                AsyncImage(
                                    model = photo.uriString,
                                    contentDescription = photo.filmName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (photo.isVideo) "${photo.filmName} · MP4" else photo.filmName,
                                    style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                    color = FilmColors.CrimsonGlow
                                )
                                Text(
                                    text = photo.displayName,
                                    style = OledMonoStyle.copy(fontSize = 9.sp),
                                    color = FilmColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiptychSlot(
    photo: CapturedPhoto?,
    slotIndex: Int,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color(0xFF1A1B20))
            .border(1.dp, Color.White.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) {
            AsyncImage(
                model = photo.uriString,
                contentDescription = "Diptych frame $slotIndex",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = "0$slotIndex",
                style = OledMonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                color = FilmColors.TextMuted
            )
        }
    }
}

@Composable
private fun VideoFrameThumbnail(
    uriString: String,
    contentDescription: String,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var frameBitmap by remember(uriString) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uriString) {
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, Uri.parse(uriString))
                    retriever.getFrameAtTime(200_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        }
        frameBitmap = extracted
    }

    val bmp = frameBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(Color(0xFF15131B)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Videocam,
                contentDescription = contentDescription,
                tint = FilmColors.TextMuted,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

private fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
