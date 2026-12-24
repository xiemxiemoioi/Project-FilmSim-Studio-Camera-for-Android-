package com.filmsim.studio.app.ui.camera

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ShutterSpeed
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily
import com.filmsim.studio.app.widget.FilmStripWidget
import com.filmsim.studio.app.widget.QuickLaunchWidget
import com.filmsim.studio.app.widget.QuickShutterWidget

@Composable
fun ChangelogDialog(
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    BackHandler(onBack = onDismiss)

    val highlights = listOf(
        "01 · Hold-to-Launch & 12-Language Ribbon" to
            "600ms crimson tactile splash with haptic pulse, horizontal floating language ribbon, and Default Body launcher (X100VI 3:2, X Half 2:3, 4:3 Medium Format, XPAN 65:24).",
        "02 · 5 Capture Modes & Multi-Lens Camera2Interop" to
            "FAST, STANDARD, HQ, HQ RAW (auto-sensor capability check & safe fallback), and UP (98% max-res), plus automatic multi-lens zoom mapping (0.6x / 1x / 2x / 3x / 5x).",
        "03 · Electronic Level & Negative Shutter Flash" to
            "Real-time Rotation Vector electronic level (±0.5° green lock + tick haptic), optional Virtual Camera Power button (⏻), live battery temp readout, and 85ms GLSL negative flash.",
        "04 · Slide-Out LUT + Palette Drawer & Batch .cube" to
            "Non-restarting right drawer with Original bypass, 2D Tone Pad, 0–100 intensity slider, simultaneous multi-.cube SAF import, and dedicated SingleThreadExecutor burst queue.",
        "05 · Luna Gallery Watermark & 3 Native Widgets" to
            "Museum-grade white gallery frame with embedded mini color crop + real/custom device EXIF, plus 3 zero-bloat Android Home Screen Widgets (4×1 Launch, 4×2 Film Strip, 2×2 Shutter)."
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmColors.Obsidian.copy(alpha = 0.92f))
            .safeDrawingPadding()
            .padding(16.dp)
            .testTag("changelog_dialog"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(FilmColors.GlassSurfaceSolid)
                .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = FilmColors.OledAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.changelogTitle,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = Color.White
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("changelog_close_button")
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                highlights.forEach { (title, body) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1A1821))
                            .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = title,
                            style = OledMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            color = FilmColors.CrimsonGlow
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = body,
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = FilmColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WidgetsGuideDialog(
    onPinRequested: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    BackHandler(onBack = onDismiss)

    fun requestPin(widgetClass: Class<*>, label: String) {
        val manager = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, widgetClass)
        if (manager.isRequestPinAppWidgetSupported) {
            val accepted = manager.requestPinAppWidget(provider, null, null)
            onPinRequested(
                if (accepted) "${strings.widgetPinnedNotice}: $label"
                else "Long-press Home Screen → Widgets → FilmSim Studio"
            )
        } else {
            onPinRequested("Long-press Home Screen → Widgets → FilmSim Studio")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmColors.Obsidian.copy(alpha = 0.92f))
            .safeDrawingPadding()
            .padding(16.dp)
            .testTag("widgets_guide_dialog"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(FilmColors.GlassSurfaceSolid)
                .border(1.dp, FilmColors.GlassBorderStrong, RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Widgets,
                        contentDescription = null,
                        tint = FilmColors.CrimsonGlow,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.widgetsTitle,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = Color.White
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("widgets_close_button")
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WidgetPinCard(
                    icon = Icons.Filled.CameraAlt,
                    badge = "4 × 1",
                    title = "Quick Launch Bar",
                    description = "4 instant hardware shortcuts: XPAN (65:24), X100VI (3:2), X HALF (2:3), and FAST Burst.",
                    actionLabel = strings.addWidgetAction,
                    testTag = "pin_widget_quick_launch",
                    onPinClick = { requestPin(QuickLaunchWidget::class.java, "Quick Launch (4×1)") }
                )

                WidgetPinCard(
                    icon = Icons.Filled.PhotoLibrary,
                    badge = "4 × 2",
                    title = "Film Strip Recent Frame",
                    description = "Auto-updates after every shot with your latest graded film photo, simulation name, and EXIF footer.",
                    actionLabel = strings.addWidgetAction,
                    testTag = "pin_widget_film_strip",
                    onPinClick = { requestPin(FilmStripWidget::class.java, "Film Strip (4×2)") }
                )

                WidgetPinCard(
                    icon = Icons.Filled.ShutterSpeed,
                    badge = "2 × 2",
                    title = "Quick Shutter Trigger",
                    description = "Large tactile crimson shutter button on your home screen that launches straight into Live View.",
                    actionLabel = strings.addWidgetAction,
                    testTag = "pin_widget_quick_shutter",
                    onPinClick = { requestPin(QuickShutterWidget::class.java, "Quick Shutter (2×2)") }
                )
            }
        }
    }
}

@Composable
private fun WidgetPinCard(
    icon: ImageVector,
    badge: String,
    title: String,
    description: String,
    actionLabel: String,
    testTag: String,
    onPinClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1A1822))
            .border(1.dp, FilmColors.GlassBorder, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(FilmColors.BurgundyDeep)
                .border(1.dp, FilmColors.Crimson, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = badge,
                    style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = FilmColors.OledAmber,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF2B241A))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                fontFamily = SpaceGroteskFontFamily,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = FilmColors.TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            onClick = onPinClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = FilmColors.Crimson,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.Filled.AddToHomeScreen,
                contentDescription = actionLabel,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = actionLabel,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
    }
}
