package com.filmsim.studio.app.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import java.util.Locale
import kotlin.math.abs

@Composable
fun ElectronicLevelOverlay(
    onLevelLockedHaptic: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var rollDegrees by remember { mutableFloatStateOf(0f) }
    var wasLevel by remember { mutableStateOf(true) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        val rotationMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        var filteredRoll = 0f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event == null) return
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientation)
                // In landscape orientation, pitch (orientation[1]) corresponds to horizontal horizon roll
                val rawDeg = Math.toDegrees(orientation[1].toDouble()).toFloat().coerceIn(-45f, 45f)
                filteredRoll = filteredRoll * 0.78f + rawDeg * 0.22f
                rollDegrees = filteredRoll

                val isLevelNow = abs(filteredRoll) <= 0.5f
                if (isLevelNow && !wasLevel) {
                    onLevelLockedHaptic()
                }
                wasLevel = isLevelNow
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (rotationSensor != null) {
            sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose {
            sensorManager?.unregisterListener(listener)
        }
    }

    val isLevel = abs(rollDegrees) <= 0.5f
    val indicatorColor = if (isLevel) FilmColors.FocusGreen else FilmColors.OledAmber

    Column(
        modifier = modifier
            .width(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(FilmColors.Obsidian.copy(alpha = 0.72f))
            .border(
                width = 1.dp,
                color = if (isLevel) FilmColors.FocusGreen.copy(alpha = 0.7f) else FilmColors.GlassBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag("electronic_level_overlay"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .width(26.dp)
                .height(92.dp)
        ) {
            val midY = size.height / 2f
            val centerX = size.width / 2f

            // Reference tick marks (-15° to +15°)
            for (i in -3..3) {
                val y = midY + (i * (size.height * 0.13f))
                val halfLen = if (i == 0) 11f else 6f
                drawLine(
                    color = if (i == 0) indicatorColor.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.30f),
                    start = Offset(centerX - halfLen, y),
                    end = Offset(centerX + halfLen, y),
                    strokeWidth = if (i == 0) 2.2f else 1.2f,
                    cap = StrokeCap.Round
                )
            }

            // Moving bubble / horizon bar proportional to rollDegrees
            val normOffset = (rollDegrees.coerceIn(-25f, 25f) / 25f) * (size.height * 0.42f)
            val barY = midY + normOffset
            drawLine(
                color = indicatorColor,
                start = Offset(2f, barY),
                end = Offset(size.width - 2f, barY),
                strokeWidth = 3.2f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = indicatorColor,
                radius = 3.5f,
                center = Offset(centerX, barY)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = String.format(Locale.US, "%.1f°", abs(rollDegrees)),
            style = OledMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            color = indicatorColor,
            maxLines = 1
        )
    }
}
