package com.filmsim.studio.app.camera

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaActionSound
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.roundToInt

data class HardwareSnapshot(
    val batteryPercent: Int,
    val batteryTempC: Float,
    val freeSpaceGb: Float,
    val estimatedShots: Int
)

class DeviceTelemetry(private val context: Context) {

    private var shutterSound: MediaActionSound? = null

    fun readHardwareSnapshot(): HardwareSnapshot {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
        } else {
            100
        }

        val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 310) ?: 310
        val tempC = (rawTemp / 10f).coerceIn(10f, 75f)

        val freeBytes = runCatching {
            val dir = Environment.getExternalStorageDirectory()
            val stat = StatFs(dir.path)
            stat.availableBytes
        }.getOrDefault(8L * 1024L * 1024L * 1024L)

        val freeGb = freeBytes / (1024f * 1024f * 1024f)
        val estShots = (freeBytes / (4L * 1024L * 1024L)).toInt().coerceIn(0, 99999)

        return HardwareSnapshot(
            batteryPercent = percent,
            batteryTempC = tempC,
            freeSpaceGb = freeGb,
            estimatedShots = estShots
        )
    }

    fun performTickHaptic(heavy: Boolean = false) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effectId = if (heavy) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_TICK
                vibrator.vibrate(VibrationEffect.createPredefined(effectId))
            } else {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(
                        if (heavy) 24L else 10L,
                        if (heavy) 160 else 80
                    )
                )
            }
        }
    }

    fun playShutterSound(enabled: Boolean) {
        if (!enabled) return
        runCatching {
            if (shutterSound == null) {
                shutterSound = MediaActionSound().apply {
                    load(MediaActionSound.SHUTTER_CLICK)
                }
            }
            shutterSound?.play(MediaActionSound.SHUTTER_CLICK)
        }
    }

    fun release() {
        runCatching { shutterSound?.release() }
        shutterSound = null
    }
}
