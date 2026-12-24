package com.filmsim.studio.app.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlin.math.exp
import kotlin.math.tanh

/**
 * Immutable stabilization snapshot consumed lock-free by the OpenGL render thread
 * at 60 FPS for both live viewfinder preview and MediaCodec MP4 video encoding.
 *
 * - [uvShiftX], [uvShiftY]: Subtle normalized UV compensation offsets (capped strictly inside overscan margin).
 * - [rollDegrees]: Subtle rotational counter-roll in degrees (capped to ±1.35°).
 * - [overscanZoom]: Mild zoom scale (1.0f in Photo mode -> ~1.065f in Video mode) guaranteeing zero black borders.
 */
data class VideoStabilizationTransform(
    val uvShiftX: Float = 0f,
    val uvShiftY: Float = 0f,
    val rollDegrees: Float = 0f,
    val overscanZoom: Float = 1f
)

/**
 * Pure-Kotlin high-pass gyroscope micro-shake filter engineered for gentle/mild ("mức nhẹ")
 * electronic video stabilization.
 *
 * Design goals:
 * - Absorbs high-frequency hand micro-tremors (2–15 Hz) seamlessly on devices without OIS
 *   (e.g., ASUS ROG Phone 5s Sony IMX686).
 * - Follows intentional pans/tilts smoothly via exponential high-pass decay without rubber-banding.
 * - Uses smooth `tanh` soft-saturation strictly inside a minimal ~6.5% overscan margin so edges
 *   NEVER show black corners and footage stays natural without aggressive warping or heavy crop.
 */
class MildGyroStabilizerFilter {

    private var filteredYawRad = 0f
    private var filteredPitchRad = 0f
    private var filteredRollRad = 0f

    fun reset() {
        filteredYawRad = 0f
        filteredPitchRad = 0f
        filteredRollRad = 0f
    }

    /**
     * Integrates a single gyroscope sample in upright landscape display space:
     * - [yawRateRadSec]: angular velocity around vertical screen axis (horizontal pan)
     * - [pitchRateRadSec]: angular velocity around horizontal screen axis (vertical tilt)
     * - [rollRateRadSec]: angular velocity around optical Z axis (horizon tilt)
     * - [dtSec]: sample delta time in seconds
     * - [zoomRatio]: active camera zoom ratio (gently scales compensation sensitivity)
     */
    fun step(
        yawRateRadSec: Float,
        pitchRateRadSec: Float,
        rollRateRadSec: Float,
        dtSec: Float,
        zoomRatio: Float = 1.0f
    ): VideoStabilizationTransform {
        val dt = dtSec.coerceIn(0.0005f, 0.05f)

        // Exponential high-pass decay: keeps fast micro-shakes compensated while intentional pans relax naturally
        val decayPanTilt = exp(-dt / TAU_PAN_TILT_SEC)
        val decayRoll = exp(-dt / TAU_ROLL_SEC)

        filteredYawRad = (filteredYawRad + yawRateRadSec * dt) * decayPanTilt
        filteredPitchRad = (filteredPitchRad + pitchRateRadSec * dt) * decayPanTilt
        filteredRollRad = (filteredRollRad + rollRateRadSec * dt) * decayRoll

        // Gentle zoom-aware gain (capped softly so 2x/3x doesn't over-correct or jitter)
        val zoomGain = (1.0f + (zoomRatio - 1.0f).coerceAtLeast(0f) * 0.25f).coerceIn(0.75f, 1.45f)

        // Convert compensated radians to normalized UV shift (assuming ~65 deg HFOV, ~40 deg VFOV)
        val rawShiftX = (-filteredYawRad * PAN_GAIN * zoomGain)
        val rawShiftY = (filteredPitchRad * TILT_GAIN * zoomGain)
        val rawRollDeg = Math.toDegrees((-filteredRollRad * ROLL_GAIN).toDouble()).toFloat()

        // Smooth tanh soft-clamp inside the 6.5% overscan budget -> ZERO hard stops, ZERO black borders
        val safeShiftX = MAX_UV_SHIFT * tanh((rawShiftX / MAX_UV_SHIFT).toDouble()).toFloat()
        val safeShiftY = MAX_UV_SHIFT * tanh((rawShiftY / MAX_UV_SHIFT).toDouble()).toFloat()
        val safeRollDeg = MAX_ROLL_DEG * tanh((rawRollDeg / MAX_ROLL_DEG).toDouble()).toFloat()

        return VideoStabilizationTransform(
            uvShiftX = safeShiftX,
            uvShiftY = safeShiftY,
            rollDegrees = safeRollDeg,
            overscanZoom = MILD_OVERSCAN_ZOOM
        )
    }

    companion object {
        // Gentle time constants: smooths hand jitter while letting intentional pans feel organic
        const val TAU_PAN_TILT_SEC = 0.24f
        const val TAU_ROLL_SEC = 0.20f

        // Mild compensation gains (calibrated for "mức nhẹ" natural cinema look)
        const val PAN_GAIN = 0.52f
        const val TILT_GAIN = 0.62f
        const val ROLL_GAIN = 0.45f

        // Gentle 8% overscan (vs typical 15-20% aggressive EIS): invZoom=0.9259, max corner 0.4722 + 0.024 = 0.4962 < 0.50 -> ZERO black corners
        const val MILD_OVERSCAN_ZOOM = 1.08f
        const val MAX_UV_SHIFT = 0.024f
        const val MAX_ROLL_DEG = 1.15f

        /**
         * Remaps raw Android device-frame gyroscope `(gx, gy, gz)` to upright display axes
         * `(yawRate, pitchRate, rollRate)` based strictly on `DisplayManager` rotation.
         */
        fun remapGyroToDisplay(
            gx: Float,
            gy: Float,
            gz: Float,
            displayRotation: Int,
            isFrontCamera: Boolean
        ): Triple<Float, Float, Float> {
            val (yaw, pitch, roll) = when (displayRotation) {
                Surface.ROTATION_90 -> Triple(gx, -gy, gz)
                Surface.ROTATION_270 -> Triple(-gx, gy, gz)
                Surface.ROTATION_180 -> Triple(-gy, -gx, gz)
                else -> Triple(gy, gx, gz)
            }
            return if (isFrontCamera) {
                Triple(-yaw, pitch, -roll)
            } else {
                Triple(yaw, pitch, roll)
            }
        }
    }
}

/**
 * Zero-permission Hardware Gyroscope Controller for Mild Video EIS.
 *
 * Registers `Sensor.TYPE_GYROSCOPE` ONLY while Video mode is active and automatically unregisters
 * in Photo mode or on [release] so standby/photo battery impact is zero.
 */
class MildVideoStabilizer(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private val filter = MildGyroStabilizerFilter()
    private val lock = Any()

    @Volatile private var active = false
    @Volatile private var isFrontCamera = false
    @Volatile private var activeZoomRatio = 1.0f
    private var lastTimestampNs = 0L

    @Volatile
    private var latestTransform = VideoStabilizationTransform()

    val isHardwareGyroAvailable: Boolean
        get() = gyroSensor != null

    fun setVideoStabilizationActive(enabled: Boolean) {
        if (active == enabled) return
        active = enabled
        synchronized(lock) {
            filter.reset()
            lastTimestampNs = 0L
        }
        if (enabled && gyroSensor != null) {
            latestTransform = VideoStabilizationTransform(
                uvShiftX = 0f,
                uvShiftY = 0f,
                rollDegrees = 0f,
                overscanZoom = MildGyroStabilizerFilter.MILD_OVERSCAN_ZOOM
            )
            runCatching {
                sensorManager?.registerListener(
                    this,
                    gyroSensor,
                    SensorManager.SENSOR_DELAY_GAME
                )
            }
        } else {
            runCatching { sensorManager?.unregisterListener(this) }
            latestTransform = VideoStabilizationTransform()
        }
    }

    fun updateCameraContext(frontCamera: Boolean, zoomRatio: Float) {
        if (isFrontCamera != frontCamera) {
            synchronized(lock) {
                filter.reset()
                lastTimestampNs = 0L
            }
        }
        isFrontCamera = frontCamera
        activeZoomRatio = zoomRatio.coerceAtLeast(0.5f)
    }

    fun currentTransform(): VideoStabilizationTransform {
        return if (active) latestTransform else VideoStabilizationTransform()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!active || event.sensor.type != Sensor.TYPE_GYROSCOPE) return
        val ts = event.timestamp
        val prevTs = lastTimestampNs
        lastTimestampNs = ts
        if (prevTs == 0L) return

        val dtSec = (ts - prevTs) * 1e-9f
        if (dtSec <= 0f || dtSec > 0.25f) {
            synchronized(lock) { filter.reset() }
            return
        }

        val displayRot = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_90
        val (yaw, pitch, roll) = MildGyroStabilizerFilter.remapGyroToDisplay(
            gx = event.values[0],
            gy = event.values[1],
            gz = event.values[2],
            displayRotation = displayRot,
            isFrontCamera = isFrontCamera
        )

        val next = synchronized(lock) {
            filter.step(
                yawRateRadSec = yaw,
                pitchRateRadSec = pitch,
                rollRateRadSec = roll,
                dtSec = dtSec,
                zoomRatio = activeZoomRatio
            )
        }
        latestTransform = next
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    fun release() {
        setVideoStabilizationActive(false)
    }
}
