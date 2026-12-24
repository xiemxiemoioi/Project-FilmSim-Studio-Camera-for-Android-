package com.filmsim.studio.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.MediaCaptureType
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

fun Modifier.brushedAluminumSurface(): Modifier = this.drawBehind {
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                FilmColors.AluminumLight,
                FilmColors.AluminumMid,
                FilmColors.AluminumDark
            )
        )
    )
    // Micro brushed hairline strokes
    val step = 3.5f
    var y = 1f
    var idx = 0
    while (y < size.height) {
        val alpha = if (idx % 3 == 0) 0.08f else 0.035f
        val color = if (idx % 2 == 0) Color.White.copy(alpha = alpha) else Color.Black.copy(alpha = alpha)
        drawLine(color = color, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 1f)
        y += step
        idx++
    }
    // Crisp metallic bevel lines
    drawLine(
        color = Color.White.copy(alpha = 0.55f),
        start = Offset(0f, 0.5f),
        end = Offset(size.width, 0.5f),
        strokeWidth = 1.2f
    )
    drawLine(
        color = Color.Black.copy(alpha = 0.45f),
        start = Offset(0f, size.height - 0.5f),
        end = Offset(size.width, size.height - 0.5f),
        strokeWidth = 1.5f
    )
}

fun Modifier.matteLeatherSurface(): Modifier = this.drawBehind {
    drawRect(color = FilmColors.LeatherBase)
    // Fine stippled leatherette grain pattern
    val cell = 10f
    var y = 0f
    var row = 0
    while (y < size.height) {
        var x = if (row % 2 == 0) 0f else cell * 0.5f
        var col = 0
        while (x < size.width) {
            val hash = ((row * 31 + col * 17) and 7)
            val c = if (hash > 4) {
                FilmColors.LeatherGrainLight.copy(alpha = 0.45f)
            } else {
                FilmColors.LeatherGrainDark.copy(alpha = 0.65f)
            }
            drawCircle(color = c, radius = 2.4f, center = Offset(x, y))
            x += cell
            col++
        }
        y += cell * 0.85f
        row++
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    borderColor: Color = FilmColors.GlassBorder,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(FilmColors.GlassSurface)
            .border(1.dp, borderColor, RoundedCornerShape(cornerRadius))
    ) {
        content()
    }
}

@Composable
fun OledSubDisplay(
    topLine: String,
    bottomLine: String,
    accentBadge: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(FilmColors.OledBlack)
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (accentBadge != null) {
            Text(
                text = accentBadge,
                style = OledMonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                color = FilmColors.OledAmber,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
        Text(
            text = topLine,
            style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
            color = FilmColors.OledTextPrimary,
            maxLines = 1
        )
        Text(
            text = bottomLine,
            style = OledMonoStyle.copy(fontSize = 10.sp),
            color = FilmColors.OledTextSecondary,
            maxLines = 1
        )
    }
}

@Composable
fun TactileRoundButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .size(38.dp)
            .clip(CircleShape)
            .background(
                if (active) FilmColors.Crimson else Color(0xFF202226)
            )
            .border(
                width = 1.dp,
                color = if (active) FilmColors.CrimsonGlow else Color.White.copy(alpha = 0.18f),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun RotaryEvDial(
    evOffset: Float,
    onEvDelta: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dialAngle by remember { mutableFloatStateOf(evOffset * 35f) }
    val animatedAngle by animateFloatAsState(
        targetValue = dialAngle,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "ev_dial_angle"
    )

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("top_ev_dial")
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF1A1B1E))
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                var accum = 0f
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    accum += dragAmount.x
                    dialAngle += dragAmount.x * 1.1f
                    if (accum > 24f) {
                        accum = 0f
                        onEvDelta(0.3f)
                    } else if (accum < -24f) {
                        accum = 0f
                        onEvDelta(-0.3f)
                    }
                }
            }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val r = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF45484E), Color(0xFF18191C))
                ),
                radius = r
            )
            for (i in 0 until 12) {
                val rad = Math.toRadians((i * 30f + animatedAngle).toDouble())
                val start = Offset(
                    center.x + (r * 0.65f) * cos(rad).toFloat(),
                    center.y + (r * 0.65f) * sin(rad).toFloat()
                )
                val end = Offset(
                    center.x + (r * 0.96f) * cos(rad).toFloat(),
                    center.y + (r * 0.96f) * sin(rad).toFloat()
                )
                drawLine(
                    color = if (i == 0) FilmColors.Crimson else Color.White.copy(alpha = 0.55f),
                    start = start,
                    end = end,
                    strokeWidth = if (i == 0) 2.2f else 1.2f
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = String.format(Locale.US, "EV %+.1f", evOffset),
            style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
            color = if (evOffset != 0f) FilmColors.CrimsonGlow else FilmColors.OledTextPrimary
        )
    }
}

@Composable
fun DpadJogWheelShutter(
    onStepPreset: (Int) -> Unit,
    onStepEv: (Float) -> Unit,
    onShutterClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVideoMode: Boolean = false,
    isRecordingVideo: Boolean = false
) {
    var ringAngle by remember { mutableFloatStateOf(0f) }
    var isShutterPressed by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(116.dp)
            .testTag("dpad_jog_wheel")
            .pointerInput(Unit) {
                var lastAngleDeg: Float? = null
                var accumDeg = 0f
                detectDragGestures(
                    onDragStart = { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        lastAngleDeg = (atan2(offset.y - cy, offset.x - cx) * 180.0 / PI).toFloat()
                        accumDeg = 0f
                    },
                    onDragEnd = { lastAngleDeg = null },
                    onDragCancel = { lastAngleDeg = null },
                    onDrag = { change, _ ->
                        change.consume()
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val curDeg = (atan2(change.position.y - cy, change.position.x - cx) * 180.0 / PI).toFloat()
                        val prev = lastAngleDeg
                        if (prev != null) {
                            var delta = curDeg - prev
                            if (delta > 180f) delta -= 360f
                            if (delta < -180f) delta += 360f
                            ringAngle += delta
                            accumDeg += delta
                            if (accumDeg >= 28f) {
                                accumDeg = 0f
                                onStepPreset(1)
                            } else if (accumDeg <= -28f) {
                                accumDeg = 0f
                                onStepPreset(-1)
                            }
                        }
                        lastAngleDeg = curDeg
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Metallic knurled outer jog ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF2D3035), Color(0xFF141518))
                ),
                radius = r
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.22f),
                radius = r - 1.5f,
                style = Stroke(width = 2f)
            )
            // Knurled tick marks rotating with finger gesture
            for (i in 0 until 24) {
                val rad = Math.toRadians((i * 15f + ringAngle).toDouble())
                val p1 = Offset(
                    center.x + (r * 0.78f) * cos(rad).toFloat(),
                    center.y + (r * 0.78f) * sin(rad).toFloat()
                )
                val p2 = Offset(
                    center.x + (r * 0.94f) * cos(rad).toFloat(),
                    center.y + (r * 0.94f) * sin(rad).toFloat()
                )
                drawLine(
                    color = if (i % 6 == 0) FilmColors.Crimson else Color.White.copy(alpha = 0.32f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (i % 6 == 0) 2.6f else 1.3f,
                    cap = StrokeCap.Round
                )
            }
        }

        // Top/Bottom subtle EV tap nudges & Left/Right Film tap nudges
        Text(
            text = "EV+",
            style = OledMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
            color = Color.White.copy(alpha = 0.65f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
                .clickable { onStepEv(0.3f) }
        )
        Text(
            text = "EV-",
            style = OledMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
            color = Color.White.copy(alpha = 0.65f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .clickable { onStepEv(-0.3f) }
        )

        // Center tactile mechanical Shutter / Video Record Button (>= 58dp touch target!)
        val shutterScale by animateFloatAsState(
            targetValue = if (isShutterPressed) 0.90f else 1f,
            animationSpec = spring(stiffness = 600f),
            label = "shutter_scale"
        )
        val innerShapeCorner by animateDpAsState(
            targetValue = if (isRecordingVideo) 5.dp else 18.dp,
            animationSpec = spring(stiffness = 450f),
            label = "shutter_record_corner"
        )
        val innerSize by animateDpAsState(
            targetValue = when {
                isRecordingVideo -> 20.dp
                isVideoMode -> 24.dp
                else -> 14.dp
            },
            animationSpec = spring(stiffness = 450f),
            label = "shutter_record_size"
        )
        Surface(
            modifier = Modifier
                .size((58 * shutterScale).dp)
                .testTag("shutter_button")
                .clip(CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isShutterPressed = true
                            tryAwaitRelease()
                            isShutterPressed = false
                        },
                        onTap = { onShutterClick() }
                    )
                },
            shape = CircleShape,
            color = Color.Transparent
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = if (isVideoMode) {
                                listOf(Color(0xFF2B2226), Color(0xFF171316), Color(0xFF0E0B0E))
                            } else {
                                listOf(
                                    FilmColors.AluminumLight,
                                    FilmColors.AluminumMid,
                                    FilmColors.AluminumShadow
                                )
                            }
                        )
                    )
                    .border(
                        width = 2.5.dp,
                        color = if (isRecordingVideo) FilmColors.CrimsonGlow else FilmColors.Obsidian,
                        shape = CircleShape
                    )
                    .padding(6.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        color = if (isVideoMode) FilmColors.CrimsonGlow else FilmColors.Crimson.copy(alpha = 0.85f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(innerSize)
                        .clip(RoundedCornerShape(innerShapeCorner))
                        .background(if (isRecordingVideo) FilmColors.CrimsonGlow else FilmColors.Crimson)
                )
            }
        }
    }
}

/**
 * Clean, modern, one-handed pro Shutter / Video Record button without any dotted outer jog ring.
 */
@Composable
fun CleanProShutterButton(
    onShutterClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVideoMode: Boolean = false,
    isRecordingVideo: Boolean = false,
    timerCountdownSec: Int = 0
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestOnShutterClick by androidx.compose.runtime.rememberUpdatedState(onShutterClick)
    val coreScale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 560f),
        label = "pro_shutter_scale"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecordingVideo) 7.dp else 28.dp,
        animationSpec = spring(stiffness = 460f),
        label = "pro_shutter_corner"
    )
    val innerSize by animateDpAsState(
        targetValue = when {
            isRecordingVideo -> 25.dp
            isVideoMode -> 52.dp
            else -> 54.dp
        },
        animationSpec = spring(stiffness = 460f),
        label = "pro_shutter_inner_size"
    )

    Box(
        modifier = modifier
            .size(70.dp)
            .testTag("shutter_button")
            .clip(CircleShape)
            .border(
                width = 3.dp,
                color = when {
                    isRecordingVideo -> FilmColors.CrimsonGlow
                    timerCountdownSec > 0 -> FilmColors.OledAmber
                    else -> Color.White.copy(alpha = 0.94f)
                },
                shape = CircleShape
            )
            .background(Color.Black.copy(alpha = 0.34f))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = { latestOnShutterClick() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (timerCountdownSec > 0) {
            Text(
                text = "${timerCountdownSec}s",
                style = OledMonoStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                color = FilmColors.OledAmber
            )
        } else {
            Box(
                modifier = Modifier
                    .size(innerSize * coreScale)
                    .clip(RoundedCornerShape(innerCorner))
                    .background(
                        when {
                            isRecordingVideo -> FilmColors.CrimsonGlow
                            isVideoMode -> FilmColors.Crimson
                            else -> Color.White
                        }
                    )
            )
        }
    }
}

@Composable
fun PhotoVideoSwitchPill(
    activeType: MediaCaptureType,
    isRecording: Boolean,
    onSelect: (MediaCaptureType) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xAA08090D))
            .border(0.9.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(22.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val options = listOf(
            Triple(MediaCaptureType.PHOTO, Icons.Filled.CameraAlt, strings.modePhoto.uppercase(Locale.getDefault())),
            Triple(MediaCaptureType.VIDEO, Icons.Filled.Videocam, strings.modeVideo.uppercase(Locale.getDefault()))
        )
        options.forEach { (type, icon, label) ->
            val selected = type == activeType
            Row(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("capture_type_${type.name.lowercase()}")
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        when {
                            selected && type == MediaCaptureType.VIDEO -> FilmColors.Crimson
                            selected -> Color.White
                            else -> Color.Transparent
                        }
                    )
                    .clickable(enabled = !isRecording) { onSelect(type) }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = when {
                        selected && type == MediaCaptureType.VIDEO -> Color.White
                        selected -> Color(0xFF0B0C10)
                        else -> Color.White.copy(alpha = 0.72f)
                    },
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.ExtraBold),
                    color = when {
                        selected && type == MediaCaptureType.VIDEO -> Color.White
                        selected -> Color(0xFF0B0C10)
                        else -> Color.White.copy(alpha = 0.76f)
                    },
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun VideoRecordingHudPill(
    durationMs: Long,
    audioEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "rec_pulse")
    val dotAlpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_dot_alpha"
    )
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val formatted = String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)

    Row(
        modifier = modifier
            .testTag("video_recording_hud")
            .clip(RoundedCornerShape(16.dp))
            .background(FilmColors.Obsidian.copy(alpha = 0.86f))
            .border(1.2.dp, FilmColors.CrimsonGlow, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(dotAlpha)
                .clip(CircleShape)
                .background(FilmColors.CrimsonGlow)
        )
        Text(
            text = "REC $formatted",
            style = OledMonoStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 1,
            softWrap = false
        )
        Icon(
            imageVector = if (audioEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
            contentDescription = if (audioEnabled) "Microphone On" else "Microphone Muted",
            tint = if (audioEnabled) FilmColors.FocusGreen else FilmColors.OledAmber,
            modifier = Modifier.size(12.dp)
        )
    }
}

@Composable
fun TonePad2D(
    temp: Float,
    tint: Float,
    coolLabel: String,
    warmLabel: String,
    greenLabel: String,
    magentaLabel: String,
    onChange: (Float, Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .testTag("tone_pad_2d")
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onReset() }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val nx = ((change.position.x / size.width.toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
                    val ny = (1f - (change.position.y / size.height.toFloat()) * 2f).coerceIn(-1f, 1f)
                    onChange(nx, ny)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Horizontal Cool (blue) <-> Warm (amber) gradient
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF1C4E80),
                        Color(0xFF23252C),
                        Color(0xFF9C5221)
                    )
                )
            )
            // Vertical Green (bottom) <-> Magenta (top) translucent overlay
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0x70A82470),
                        Color(0x00000000),
                        Color(0x701B7A46)
                    )
                )
            )
            // Precision center axes
            drawLine(
                color = Color.White.copy(alpha = 0.22f),
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 1f
            )
            drawLine(
                color = Color.White.copy(alpha = 0.22f),
                start = Offset(size.width / 2f, 0f),
                end = Offset(size.width / 2f, size.height),
                strokeWidth = 1f
            )

            // Reticle puck position
            val px = ((temp + 1f) * 0.5f) * size.width
            val py = ((1f - tint) * 0.5f) * size.height
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = 12f,
                center = Offset(px, py)
            )
            drawCircle(
                color = Color.White,
                radius = 9f,
                center = Offset(px, py),
                style = Stroke(width = 2.4f)
            )
            drawLine(
                color = FilmColors.Crimson,
                start = Offset(px - 5f, py),
                end = Offset(px + 5f, py),
                strokeWidth = 1.8f
            )
            drawLine(
                color = FilmColors.Crimson,
                start = Offset(px, py - 5f),
                end = Offset(px, py + 5f),
                strokeWidth = 1.8f
            )
        }

        // Axis labels
        Text(
            text = magentaLabel,
            style = OledMonoStyle.copy(fontSize = 8.sp),
            color = Color.White.copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 3.dp)
        )
        Text(
            text = greenLabel,
            style = OledMonoStyle.copy(fontSize = 8.sp),
            color = Color.White.copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 3.dp)
        )
        Text(
            text = coolLabel,
            style = OledMonoStyle.copy(fontSize = 8.sp),
            color = Color.White.copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 5.dp)
        )
        Text(
            text = warmLabel,
            style = OledMonoStyle.copy(fontSize = 8.sp),
            color = Color.White.copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 5.dp)
        )
    }
}

@Composable
fun VerticalEvSlider(
    evValue: Float,
    onEvChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(56.dp)
            .fillMaxHeight()
            .testTag("vertical_ev_slider"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(
            imageVector = Icons.Filled.WbSunny,
            contentDescription = "Brighter EV",
            tint = FilmColors.OledAmber,
            modifier = Modifier.size(16.dp)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val fraction = 1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val mapped = (fraction * 4f - 2f)
                        val stepped = (mapped * 10f).roundToInt() / 10f
                        onEvChanged(stepped.coerceIn(-2.0f, 2.0f))
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val fraction = 1f - (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val mapped = (fraction * 4f - 2f)
                        val stepped = (mapped * 10f).roundToInt() / 10f
                        onEvChanged(stepped.coerceIn(-2.0f, 2.0f))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackX = size.width / 2f
                val trackTop = 10f
                val trackBottom = size.height - 10f
                val trackH = (trackBottom - trackTop).coerceAtLeast(1f)
                val normalized = ((evValue + 2f) / 4f).coerceIn(0f, 1f)
                val thumbY = trackBottom - normalized * trackH

                // Background rail
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.16f),
                    topLeft = Offset(trackX - 3f, trackTop),
                    size = Size(6f, trackH),
                    cornerRadius = CornerRadius(4f, 4f)
                )
                // Active glowing crimson bar from bottom up to thumb
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(FilmColors.CrimsonGlow, FilmColors.Crimson)
                    ),
                    topLeft = Offset(trackX - 3.5f, thumbY),
                    size = Size(7f, (trackBottom - thumbY).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(4f, 4f)
                )
                // Scale notches
                for (i in 0..8) {
                    val ny = trackTop + (trackH / 8f) * i
                    drawLine(
                        color = if (i == 4) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.28f),
                        start = Offset(trackX + 8f, ny),
                        end = Offset(trackX + if (i == 4) 16f else 13f, ny),
                        strokeWidth = 1.5f
                    )
                }
                // Glowing thumb circle
                drawCircle(
                    color = FilmColors.Crimson.copy(alpha = 0.35f),
                    radius = 18f,
                    center = Offset(trackX, thumbY)
                )
                drawCircle(
                    color = FilmColors.GlassSurfaceSolid,
                    radius = 13f,
                    center = Offset(trackX, thumbY)
                )
                drawCircle(
                    color = FilmColors.CrimsonGlow,
                    radius = 13f,
                    center = Offset(trackX, thumbY),
                    style = Stroke(width = 2.2f)
                )
            }
        }

        Text(
            text = String.format(Locale.US, "%+.1f", evValue),
            style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = FilmColors.OledTextPrimary
        )

        Spacer(modifier = Modifier.height(4.dp))

        Icon(
            imageVector = Icons.Filled.NightsStay,
            contentDescription = "Darker EV",
            tint = FilmColors.OledTextSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
fun ViewfinderReticleOverlay(
    gridMode: GridMode,
    showCrosshair: Boolean = false,
    focusPoint: Offset? = null,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        // 4 subtle viewfinder corner brackets
        val pad = 12f
        val arm = 20f
        val bracketColor = Color.White.copy(alpha = 0.55f)
        val strokeW = 2f

        // Top-left
        drawLine(bracketColor, Offset(pad, pad), Offset(pad + arm, pad), strokeW)
        drawLine(bracketColor, Offset(pad, pad), Offset(pad, pad + arm), strokeW)
        // Top-right
        drawLine(bracketColor, Offset(size.width - pad, pad), Offset(size.width - pad - arm, pad), strokeW)
        drawLine(bracketColor, Offset(size.width - pad, pad), Offset(size.width - pad, pad + arm), strokeW)
        // Bottom-left
        drawLine(bracketColor, Offset(pad, size.height - pad), Offset(pad + arm, size.height - pad), strokeW)
        drawLine(bracketColor, Offset(pad, size.height - pad), Offset(pad, size.height - pad - arm), strokeW)
        // Bottom-right
        drawLine(bracketColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - arm, size.height - pad), strokeW)
        drawLine(bracketColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - arm), strokeW)

        // Composition grid (1/3 or Golden Ratio)
        if (gridMode != GridMode.OFF) {
            val ratios = if (gridMode == GridMode.THIRDS) {
                listOf(1f / 3f, 2f / 3f)
            } else {
                listOf(0.382f, 0.618f)
            }
            val gridColor = Color.White.copy(alpha = 0.28f)
            ratios.forEach { r ->
                drawLine(gridColor, Offset(size.width * r, 0f), Offset(size.width * r, size.height), 1f)
                drawLine(gridColor, Offset(0f, size.height * r), Offset(size.width, size.height * r), 1f)
            }
        }

        // Center optical crosshair '+'
        if (showCrosshair) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val len = 14f
            drawLine(Color.White.copy(alpha = 0.7f), Offset(cx - len, cy), Offset(cx + len, cy), 1.6f)
            drawLine(Color.White.copy(alpha = 0.7f), Offset(cx, cy - len), Offset(cx, cy + len), 1.6f)
        }

        // Green Tap-to-Focus square reticle
        focusPoint?.let { pt ->
            val fx = pt.x * size.width
            val fy = pt.y * size.height
            val half = 30f
            drawRect(
                color = FilmColors.FocusGreen,
                topLeft = Offset(fx - half, fy - half),
                size = Size(half * 2f, half * 2f),
                style = Stroke(width = 2.6f)
            )
            drawCircle(
                color = FilmColors.FocusGreen,
                radius = 3.5f,
                center = Offset(fx, fy)
            )
        }
    }
}
