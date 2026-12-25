package com.filmsim.studio.app.ui.camera

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.filmsim.studio.app.data.CapturedPhoto
import com.filmsim.studio.app.data.formatShortLutName
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.NikonZColors
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Clean, concise viewer label for LUT / film style metadata (strips verbose technical suffixes
 * like `-to-HLG`, `-to-Rec709`, `_FILMSIM_FULL_2026...` so the viewer bottom bar stays ultra-clean).
 */
fun formatViewerMediaLabel(rawFilmName: String, isVideo: Boolean): String {
    var cleaned = rawFilmName.trim()
    if (cleaned.isEmpty()) return if (isVideo) "FILM VIDEO" else "FILM SIM"
    // Strip any accidental filename suffix such as _FILMSIM_FULL_2026... or _FILMSIM_VID_...
    cleaned = cleaned.replace(Regex("""[\s_\-]+FILMSIM.*$""", RegexOption.IGNORE_CASE), "")
    // Strip version / LUT / Rec709 technical suffixes first
    cleaned = formatShortLutName(cleaned.ifBlank { rawFilmName })
    // Strip remaining color-space conversion suffixes like -to-HLG, to PQ, -to-LogC
    val strippedConv = cleaned.replace(
        Regex("""([\s_\-]+(to[\s_\-]?(hlg|pq|rec\.?709|rec\.?2020|srgb|log\w*)|hlg|rec\.?2020))+$""", RegexOption.IGNORE_CASE),
        ""
    ).trim(' ', '-', '_')
    if (strippedConv.length >= 3) {
        cleaned = strippedConv
    }
    return formatShortLutName(cleaned).ifBlank { if (isVideo) "FILM VIDEO" else "FILM SIM" }
}

fun formatViewerTimestamp(dateTakenMs: Long): String {
    if (dateTakenMs <= 0L) return ""
    return SimpleDateFormat("dd/MM/yyyy • HH:mm", Locale.getDefault()).format(Date(dateTakenMs))
}

@Composable
fun FullScreenMediaViewer(
    photos: List<CapturedPhoto>,
    initialIndex: Int,
    onClose: () -> Unit,
    onOpenGrid: () -> Unit,
    onRequestDelete: (CapturedPhoto, Int) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current

    // If list empties (e.g., last photo was deleted), automatically close viewer back to Camera
    LaunchedEffect(photos.isEmpty()) {
        if (photos.isEmpty()) {
            onClose()
        }
    }

    if (photos.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        )
        return
    }

    val safeInitial = initialIndex.coerceIn(0, photos.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = safeInitial,
        pageCount = { photos.size }
    )

    var chromeVisible by remember { mutableStateOf(true) }
    var isCurrentPhotoZoomed by remember { mutableStateOf(false) }
    var pendingConfirmDelete by remember { mutableStateOf<Pair<CapturedPhoto, Int>?>(null) }

    // Track newly prepended just-captured photo so if the user opened the viewer right after tapping
    // the shutter, the newly finished photo snaps smoothly to page 0!
    var lastFirstUri by remember { mutableStateOf(photos.firstOrNull()?.uriString) }
    var lastListSize by remember { mutableIntStateOf(photos.size) }

    LaunchedEffect(photos.size, photos.firstOrNull()?.uriString) {
        val firstUri = photos.firstOrNull()?.uriString
        if (photos.size > lastListSize && firstUri != null && firstUri != lastFirstUri && pagerState.currentPage == 0) {
            pagerState.scrollToPage(0)
        } else if (pagerState.currentPage > photos.lastIndex) {
            pagerState.scrollToPage(photos.lastIndex.coerceAtLeast(0))
        }
        lastFirstUri = firstUri
        lastListSize = photos.size
    }

    // Sync explicit initialIndex updates (e.g., opening a specific tile from Grid view)
    LaunchedEffect(initialIndex) {
        val target = initialIndex.coerceIn(0, photos.lastIndex)
        if (target != pagerState.currentPage) {
            pagerState.scrollToPage(target)
        }
    }

    // Reset zoom lock whenever page changes
    LaunchedEffect(pagerState.currentPage) {
        isCurrentPhotoZoomed = false
    }

    BackHandler {
        if (pendingConfirmDelete != null) {
            pendingConfirmDelete = null
        } else {
            onClose()
        }
    }

    val safeIndex = pagerState.currentPage.coerceIn(0, photos.lastIndex)
    val currentPhoto = photos[safeIndex]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("fullscreen_media_viewer")
    ) {
        // 1. Edge-to-Edge Horizontal Pager (Photos with Pinch/Double-Tap Zoom + Videos with Inline Player)
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPhotoZoomed,
            key = { index -> photos.getOrNull(index)?.uriString ?: "page_$index" },
            modifier = Modifier
                .fillMaxSize()
                .testTag("fullscreen_media_pager")
        ) { pageIndex ->
            val media = photos.getOrNull(pageIndex) ?: return@HorizontalPager
            val isCurrentPage = pageIndex == pagerState.currentPage
            if (media.isVideo) {
                InlineVideoPlayerPage(
                    photo = media,
                    isCurrentPage = isCurrentPage,
                    chromeVisible = chromeVisible,
                    onToggleChrome = { chromeVisible = !chromeVisible }
                )
            } else {
                ZoomablePhotoPage(
                    photo = media,
                    isCurrentPage = isCurrentPage,
                    onToggleChrome = { chromeVisible = !chromeVisible },
                    onZoomStateChanged = { zoomed ->
                        if (isCurrentPage) {
                            isCurrentPhotoZoomed = zoomed
                        }
                    }
                )
            }
        }

        // 2. Top Translucent Chrome Bar (Close/Back | Counter | Grid View Icon)
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(170)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xDD000000), Color(0x66000000), Color.Transparent)
                        )
                    )
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("viewer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.backToCameraLabel,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Center Page Counter + Video Indicator
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x990D0E14))
                        .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("viewer_page_counter"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (currentPhoto.isVideo) {
                        Icon(
                            imageVector = Icons.Filled.Videocam,
                            contentDescription = strings.modeVideo,
                            tint = FilmColors.CrimsonGlow,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = "${safeIndex + 1} / ${photos.size}",
                        style = OledMonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }

                // Grid / Diptych Library Button (4-square icon)
                IconButton(
                    onClick = onOpenGrid,
                    modifier = Modifier.testTag("viewer_open_grid_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.GridView,
                        contentDescription = strings.openGridViewLabel,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // 3. Bottom Translucent Action Bar (Clean Metadata on Left | Share + Delete on Right)
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(170)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x88000000), Color(0xE6000000))
                        )
                    )
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Concise, clean metadata: Short LUT name + clean Date/Time (zero raw filenames!)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                        .testTag("viewer_metadata_label")
                ) {
                    val shortLut = remember(currentPhoto.filmName, currentPhoto.isVideo) {
                        formatViewerMediaLabel(currentPhoto.filmName, currentPhoto.isVideo)
                    }
                    val dateLabel = remember(currentPhoto.dateTakenMs) {
                        formatViewerTimestamp(currentPhoto.dateTakenMs)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (currentPhoto.isVideo) FilmColors.CrimsonGlow
                                    else NikonZColors.YellowPrimary
                                )
                        )
                        Text(
                            text = shortLut,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (dateLabel.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        val subtitle = if (currentPhoto.isVideo && currentPhoto.durationMs > 0L) {
                            "$dateLabel • ${formatMediaDurationMs(currentPhoto.durationMs)}"
                        } else {
                            dateLabel
                        }
                        Text(
                            text = subtitle,
                            style = OledMonoStyle.copy(fontSize = 10.5.sp),
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Right Actions: Share + Delete
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { shareMediaItem(context, currentPhoto, strings.shareAction) },
                        modifier = Modifier.testTag("viewer_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = strings.shareAction,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = { pendingConfirmDelete = currentPhoto to safeIndex },
                        modifier = Modifier.testTag("viewer_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = strings.deleteMediaConfirm,
                            tint = Color(0xFFFF6B7A),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        // 4. Delete Confirmation Dialog
        pendingConfirmDelete?.let { (targetPhoto, targetIdx) ->
            val label = formatViewerMediaLabel(targetPhoto.filmName, targetPhoto.isVideo)
            val timestamp = formatViewerTimestamp(targetPhoto.dateTakenMs)
            AlertDialog(
                onDismissRequest = { pendingConfirmDelete = null },
                containerColor = FilmColors.GlassSurfaceSolid,
                titleContentColor = Color.White,
                textContentColor = FilmColors.TextSecondary,
                title = {
                    Text(
                        text = strings.deleteMediaTitle,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = Color.White
                    )
                },
                text = {
                    Text(
                        text = if (timestamp.isNotEmpty()) "$label • $timestamp" else label,
                        style = OledMonoStyle.copy(fontSize = 12.sp),
                        color = FilmColors.TextSecondary
                    )
                },
                dismissButton = {
                    TextButton(
                        onClick = { pendingConfirmDelete = null },
                        modifier = Modifier.testTag("viewer_cancel_delete_button")
                    ) {
                        Text(
                            text = strings.cancelAction,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingConfirmDelete = null
                            onRequestDelete(targetPhoto, targetIdx)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FilmColors.Crimson,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("viewer_confirm_delete_button")
                    ) {
                        Text(
                            text = strings.deleteMediaConfirm,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            )
        }
    }
}

/**
 * Full-screen zoomable photo page:
 * - Pinch-to-zoom (1.0x – 4.5x) + bounded panning when zoomed
 * - Double-tap smoothly toggles between 1.0x and 2.5x centered at the tap location
 * - Single-tap toggles top/bottom overlay bars
 * - At 1.0x, single-finger horizontal drags pass straight through to HorizontalPager!
 */
@Composable
private fun ZoomablePhotoPage(
    photo: CapturedPhoto,
    isCurrentPage: Boolean,
    onToggleChrome: () -> Unit,
    onZoomStateChanged: (Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val scaleAnim = remember(photo.uriString) { Animatable(1f) }
    var offsetX by remember(photo.uriString) { mutableFloatStateOf(0f) }
    var offsetY by remember(photo.uriString) { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(x: Float, y: Float, scale: Float): Offset {
        if (scale <= 1.01f || containerSize.width <= 0 || containerSize.height <= 0) {
            return Offset.Zero
        }
        val maxX = ((containerSize.width * (scale - 1f)) * 0.5f).coerceAtLeast(0f)
        val maxY = ((containerSize.height * (scale - 1f)) * 0.5f).coerceAtLeast(0f)
        return Offset(x.coerceIn(-maxX, maxX), y.coerceIn(-maxY, maxY))
    }

    // Reset zoom cleanly whenever swiped away
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && scaleAnim.value > 1.01f) {
            scaleAnim.snapTo(1f)
            offsetX = 0f
            offsetY = 0f
            onZoomStateChanged(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
            .pointerInput(photo.uriString) {
                detectTapGestures(
                    onTap = { onToggleChrome() },
                    onDoubleTap = { tapOffset ->
                        scope.launch {
                            if (scaleAnim.value > 1.15f) {
                                offsetX = 0f
                                offsetY = 0f
                                onZoomStateChanged(false)
                                scaleAnim.animateTo(1f, animationSpec = tween(220))
                            } else {
                                val targetScale = 2.5f
                                val cx = containerSize.width * 0.5f
                                val cy = containerSize.height * 0.5f
                                val desiredX = (cx - tapOffset.x) * (targetScale - 1f)
                                val desiredY = (cy - tapOffset.y) * (targetScale - 1f)
                                val clamped = clampOffset(desiredX, desiredY, targetScale)
                                offsetX = clamped.x
                                offsetY = clamped.y
                                onZoomStateChanged(true)
                                scaleAnim.animateTo(targetScale, animationSpec = tween(220))
                            }
                        }
                    }
                )
            }
            .pointerInput(photo.uriString) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pastTouchSlop = false
                    val touchSlop = viewConfiguration.touchSlop
                    var zoom = 1f
                    var pan = Offset.Zero

                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.any { it.isConsumed }
                        if (canceled) break

                        val pointerCount = event.changes.count { it.pressed }
                        val currentScale = scaleAnim.value
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        // Only intercept gestures if pinching (2+ fingers) OR already zoomed in
                        val shouldHandle = pointerCount >= 2 || currentScale > 1.02f
                        if (shouldHandle) {
                            if (!pastTouchSlop) {
                                zoom *= zoomChange
                                pan += panChange
                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                val zoomMotion = abs(1f - zoom) * centroidSize
                                val panMotion = pan.getDistance()
                                if (zoomMotion > touchSlop || panMotion > touchSlop || pointerCount >= 2) {
                                    pastTouchSlop = true
                                }
                            }
                            if (pastTouchSlop) {
                                val nextScale = (currentScale * zoomChange).coerceIn(1f, 4.5f)
                                val nextOffset = clampOffset(
                                    offsetX + panChange.x,
                                    offsetY + panChange.y,
                                    nextScale
                                )
                                scope.launch { scaleAnim.snapTo(nextScale) }
                                offsetX = nextOffset.x
                                offsetY = nextOffset.y
                                onZoomStateChanged(nextScale > 1.02f)

                                event.changes.forEach { change ->
                                    if (change.positionChanged()) {
                                        change.consume()
                                    }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    // Snap cleanly back to 1.0f if nearly unzoomed
                    if (scaleAnim.value <= 1.04f) {
                        offsetX = 0f
                        offsetY = 0f
                        onZoomStateChanged(false)
                        if (scaleAnim.value != 1f) {
                            scope.launch { scaleAnim.animateTo(1f, tween(140)) }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val currentScale = scaleAnim.value
        AsyncImage(
            model = Uri.parse(photo.uriString),
            contentDescription = formatViewerMediaLabel(photo.filmName, isVideo = false),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = currentScale
                    scaleY = currentScale
                    translationX = offsetX
                    translationY = offsetY
                }
        )
    }
}

/**
 * Full-screen inline video player with hardware VideoView + Play/Pause button + compact seek bar.
 * Auto-pauses immediately when swiping to another page and releases cleanly on dispose.
 */
@Composable
private fun InlineVideoPlayerPage(
    photo: CapturedPhoto,
    isCurrentPage: Boolean,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit
) {
    val strings = LocalAppStrings.current
    var videoViewRef by remember(photo.uriString) { mutableStateOf<VideoView?>(null) }
    var isPrepared by remember(photo.uriString) { mutableStateOf(false) }
    var hasRenderedFrame by remember(photo.uriString) { mutableStateOf(false) }
    var isPlaying by remember(photo.uriString) { mutableStateOf(false) }
    var isScrubbing by remember(photo.uriString) { mutableStateOf(false) }
    var positionMs by remember(photo.uriString) { mutableLongStateOf(0L) }
    var durationMs by remember(photo.uriString) { mutableLongStateOf(photo.durationMs.coerceAtLeast(0L)) }

    // Auto-pause immediately when swiping away
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            runCatching {
                videoViewRef?.let { vv ->
                    if (vv.isPlaying) vv.pause()
                }
            }
            isPlaying = false
        }
    }

    // Smooth playback progress ticker
    LaunchedEffect(isPlaying, isCurrentPage, isScrubbing) {
        while (isPlaying && isCurrentPage) {
            if (!isScrubbing) {
                val vv = videoViewRef
                if (vv != null) {
                    val pos = runCatching { vv.currentPosition.toLong() }.getOrDefault(positionMs)
                    val dur = runCatching { vv.duration.toLong() }.getOrDefault(durationMs)
                    positionMs = pos.coerceAtLeast(0L)
                    if (dur > 0L) durationMs = dur
                }
            }
            delay(150L)
        }
    }

    DisposableEffect(photo.uriString) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            videoViewRef = null
        }
    }

    fun togglePlayPause() {
        val vv = videoViewRef ?: return
        runCatching {
            if (isPlaying) {
                vv.pause()
                isPlaying = false
            } else {
                if (durationMs > 0L && positionMs >= durationMs - 120L) {
                    vv.seekTo(0)
                    positionMs = 0L
                }
                vv.start()
                isPlaying = true
                hasRenderedFrame = true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(photo.uriString) {
                detectTapGestures(onTap = { onToggleChrome() })
            },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setOnPreparedListener { mp ->
                        mp.isLooping = false
                        mp.setOnInfoListener { _, what, _ ->
                            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                                hasRenderedFrame = true
                            }
                            false
                        }
                        isPrepared = true
                        val dur = mp.duration.toLong()
                        if (dur > 0L) durationMs = dur
                        // Render first frame smoothly without auto-playing uninvited
                        runCatching { seekTo(1) }
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        positionMs = durationMs
                    }
                    setOnErrorListener { _, _, _ ->
                        isPlaying = false
                        true
                    }
                    runCatching { setVideoURI(Uri.parse(photo.uriString)) }
                    videoViewRef = this
                }
            },
            update = { vv ->
                videoViewRef = vv
            },
            modifier = Modifier.fillMaxSize()
        )

        // Show crisp VideoFrameThumbnail poster until VideoView renders its first hardware frame
        if (!hasRenderedFrame) {
            VideoFrameThumbnail(
                uriString = photo.uriString,
                contentDescription = formatViewerMediaLabel(photo.filmName, isVideo = true),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Center Play / Pause Button (visible when paused OR when chrome bars are visible)
        AnimatedVisibility(
            visible = !isPlaying || chromeVisible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            IconButton(
                onClick = { togglePlayPause() },
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color(0xAA0A0B0F))
                    .border(1.2.dp, Color.White.copy(alpha = 0.72f), CircleShape)
                    .testTag("viewer_video_play_pause_button")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = strings.playVideo,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        // Compact Seek Bar positioned cleanly above the bottom metadata/action bar
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(170)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                )
                .padding(start = 16.dp, end = 16.dp, bottom = 64.dp)
        ) {
            val safeDuration = durationMs.coerceAtLeast(1000L)
            val fraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xB80B0C12))
                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { togglePlayPause() },
                    modifier = Modifier.testTag("viewer_video_bar_toggle")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = strings.playVideo,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Text(
                    text = formatMediaDurationMs(positionMs),
                    style = OledMonoStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )

                Slider(
                    value = fraction,
                    onValueChange = { newFrac ->
                        isScrubbing = true
                        val targetMs = (newFrac * safeDuration).toLong().coerceIn(0L, safeDuration)
                        positionMs = targetMs
                        if (isPrepared) {
                            runCatching { videoViewRef?.seekTo(targetMs.toInt()) }
                        }
                    },
                    onValueChangeFinished = {
                        isScrubbing = false
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = NikonZColors.YellowPrimary,
                        activeTrackColor = NikonZColors.YellowPrimary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("viewer_video_seek_slider")
                )

                Text(
                    text = formatMediaDurationMs(durationMs),
                    style = OledMonoStyle.copy(fontSize = 10.5.sp),
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }
    }
}

private fun shareMediaItem(context: Context, photo: CapturedPhoto, chooserTitle: String) {
    runCatching {
        val uri = Uri.parse(photo.uriString)
        val mime = if (photo.isVideo) "video/mp4" else "image/jpeg"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }
}

internal fun formatMediaDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
