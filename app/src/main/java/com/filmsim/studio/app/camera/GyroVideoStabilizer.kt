package com.filmsim.studio.app.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Display
import android.view.Surface
import com.filmsim.studio.app.data.VideoStabilizationMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/**
 * Unit Quaternion `(w, x, y, z)` in right-handed upright display space:
 * - `+X`: screen Right (Pitch axis — tilting camera UP gives positive `wx`)
 * - `+Y`: screen Up (Yaw axis — panning camera LEFT gives positive `wy`, RIGHT gives negative `wy`)
 * - `+Z`: out of screen toward user (Roll axis — rolling phone CCW gives positive `wz`)
 */
data class Quaternion(
    val w: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
) {
    fun normalized(): Quaternion {
        val normSq = w * w + x * x + y * y + z * z
        if (normSq < 1e-12f) return IDENTITY
        val inv = 1f / sqrt(normSq)
        return Quaternion(w * inv, x * inv, y * inv, z * inv)
    }

    fun conjugate(): Quaternion = Quaternion(w, -x, -y, -z)

    operator fun times(other: Quaternion): Quaternion = Quaternion(
        w = w * other.w - x * other.x - y * other.y - z * other.z,
        x = w * other.x + x * other.w + y * other.z - z * other.y,
        y = w * other.y - x * other.z + y * other.w + z * other.x,
        z = w * other.z + x * other.y - y * other.x + z * other.w
    )

    /**
     * Geodesic rotation angle (radians) between `this` and [other] in `[0, PI]`.
     */
    fun angleTo(other: Quaternion): Float {
        val dot = abs(w * other.w + x * other.x + y * other.y + z * other.z).coerceIn(0f, 1f)
        return 2f * acos(dot)
    }

    /**
     * Converts unit quaternion to a 3x3 column-major rotation matrix (9 floats, OpenGL layout):
     * `m[col * 3 + row]`.
     */
    fun toRotationMatrix3x3(out: FloatArray = FloatArray(9)): FloatArray {
        val q = normalized()
        val xx = q.x * q.x
        val yy = q.y * q.y
        val zz = q.z * q.z
        val xy = q.x * q.y
        val xz = q.x * q.z
        val yz = q.y * q.z
        val wx = q.w * q.x
        val wy = q.w * q.y
        val wz = q.w * q.z

        // Column 0
        out[0] = 1f - 2f * (yy + zz)
        out[1] = 2f * (xy + wz)
        out[2] = 2f * (xz - wy)
        // Column 1
        out[3] = 2f * (xy - wz)
        out[4] = 1f - 2f * (xx + zz)
        out[5] = 2f * (yz + wx)
        // Column 2
        out[6] = 2f * (xz + wy)
        out[7] = 2f * (yz - wx)
        out[8] = 1f - 2f * (xx + yy)
        return out
    }

    /**
     * Decomposes small-to-moderate correction quaternion into `(pitchRad, yawRad, rollRad)`
     * around `(X, Y, Z)` axes for independent per-axis soft-clamping and Horizon Roll Lock.
     */
    fun toPitchYawRoll(): Triple<Float, Float, Float> {
        val q = normalized()
        val sinrCosp = 2f * (q.w * q.x + q.y * q.z)
        val cosrCosp = 1f - 2f * (q.x * q.x + q.y * q.y)
        val pitch = atan2(sinrCosp, cosrCosp)

        val sinp = (2f * (q.w * q.y - q.z * q.x)).coerceIn(-1f, 1f)
        val yaw = asin(sinp)

        val sinyCosp = 2f * (q.w * q.z + q.x * q.y)
        val cosyCosp = 1f - 2f * (q.y * q.y + q.z * q.z)
        val roll = atan2(sinyCosp, cosyCosp)
        return Triple(pitch, yaw, roll)
    }

    companion object {
        val IDENTITY = Quaternion(1f, 0f, 0f, 0f)

        /**
         * Exact exponential map `exp(0.5 * w * dt)` integrating body angular velocity `(wx, wy, wz)`
         * over [dtSec] seconds into an incremental rotation quaternion.
         */
        fun fromAngularVelocity(wx: Float, wy: Float, wz: Float, dtSec: Float): Quaternion {
            if (dtSec <= 0f) return IDENTITY
            val speed = sqrt(wx * wx + wy * wy + wz * wz)
            val theta = speed * dtSec
            if (theta < 1e-6f) {
                val halfDt = 0.5f * dtSec
                return Quaternion(1f, wx * halfDt, wy * halfDt, wz * halfDt).normalized()
            }
            val halfTheta = 0.5f * theta
            val s = sin(halfTheta) / speed
            return Quaternion(
                w = cos(halfTheta),
                x = wx * s,
                y = wy * s,
                z = wz * s
            ).normalized()
        }

        /**
         * Rebuilds a unit quaternion from Euler angles `(pitchRad, yawRad, rollRad)` in Z-Y-X order
         * matching [toPitchYawRoll].
         */
        fun fromPitchYawRoll(pitchRad: Float, yawRad: Float, rollRad: Float): Quaternion {
            val cp = cos(pitchRad * 0.5f)
            val sp = sin(pitchRad * 0.5f)
            val cy = cos(yawRad * 0.5f)
            val sy = sin(yawRad * 0.5f)
            val cr = cos(rollRad * 0.5f)
            val sr = sin(rollRad * 0.5f)
            return Quaternion(
                w = cr * cy * cp + sr * sy * sp,
                x = cr * cy * sp - sr * sy * cp,
                y = cr * sy * cp + sr * cy * sp,
                z = sr * cy * cp - cr * sy * sp
            ).normalized()
        }

        /**
         * Shortest-arc Spherical Linear Interpolation (SLERP) between [from] and [to].
         */
        fun slerp(from: Quaternion, to: Quaternion, t: Float): Quaternion {
            val alpha = t.coerceIn(0f, 1f)
            if (alpha <= 0f) return from.normalized()
            if (alpha >= 1f) return to.normalized()

            var dot = from.w * to.w + from.x * to.x + from.y * to.y + from.z * to.z
            var tx = to.x
            var ty = to.y
            var tz = to.z
            var tw = to.w
            if (dot < 0f) {
                dot = -dot
                tw = -tw
                tx = -tx
                ty = -ty
                tz = -tz
            }
            if (dot > 0.9995f) {
                return Quaternion(
                    w = from.w + alpha * (tw - from.w),
                    x = from.x + alpha * (tx - from.x),
                    y = from.y + alpha * (ty - from.y),
                    z = from.z + alpha * (tz - from.z)
                ).normalized()
            }
            val theta0 = acos(dot.coerceIn(-1f, 1f))
            val sinTheta0 = sin(theta0)
            val theta = theta0 * alpha
            val s0 = cos(theta) - dot * sin(theta) / sinTheta0
            val s1 = sin(theta) / sinTheta0
            return Quaternion(
                w = s0 * from.w + s1 * tw,
                x = s0 * from.x + s1 * tx,
                y = s0 * from.y + s1 * ty,
                z = s0 * from.z + s1 * tz
            ).normalized()
        }
    }
}

data class GyroSample(
    val timestampNs: Long,
    val wx: Float,
    val wy: Float,
    val wz: Float
)

data class GyroFrameIntegration(
    val deltaQuaternion: Quaternion,
    val meanWx: Float,
    val meanWy: Float,
    val meanWz: Float,
    val rmsSpeedRadSec: Float,
    val sampleCount: Int
)

/**
 * Fixed-capacity Ring Buffer (~160 high-rate gyroscope samples) with exact nanosecond
 * timestamp window integration for zero-phase-lag sync against `SurfaceTexture.getTimestamp()`.
 */
class GyroRingBuffer(private val capacity: Int = 160) {
    private val timestamps = LongArray(capacity)
    private val wxBuf = FloatArray(capacity)
    private val wyBuf = FloatArray(capacity)
    private val wzBuf = FloatArray(capacity)
    private var head = 0 // index of next write
    private var count = 0

    fun clear() {
        head = 0
        count = 0
    }

    fun size(): Int = count

    fun latestTimestampNs(): Long {
        if (count == 0) return 0L
        val lastIdx = (head - 1 + capacity) % capacity
        return timestamps[lastIdx]
    }

    fun add(timestampNs: Long, wx: Float, wy: Float, wz: Float) {
        if (count > 0) {
            val prevIdx = (head - 1 + capacity) % capacity
            if (timestampNs <= timestamps[prevIdx]) return
        }
        timestamps[head] = timestampNs
        wxBuf[head] = wx
        wyBuf[head] = wy
        wzBuf[head] = wz
        head = (head + 1) % capacity
        if (count < capacity) count++
    }

    private fun indexAt(logicalIndex: Int): Int {
        val oldest = if (count < capacity) 0 else head
        return (oldest + logicalIndex) % capacity
    }

    private fun sampleRateAt(targetTsNs: Long): Triple<Float, Float, Float> {
        if (count == 0) return Triple(0f, 0f, 0f)
        val firstIdx = indexAt(0)
        if (targetTsNs <= timestamps[firstIdx]) {
            return Triple(wxBuf[firstIdx], wyBuf[firstIdx], wzBuf[firstIdx])
        }
        val lastIdx = indexAt(count - 1)
        if (targetTsNs >= timestamps[lastIdx]) {
            return Triple(wxBuf[lastIdx], wyBuf[lastIdx], wzBuf[lastIdx])
        }
        // Binary search for bracketing samples
        var lo = 0
        var hi = count - 1
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (timestamps[indexAt(mid)] <= targetTsNs) lo = mid else hi = mid
        }
        val i0 = indexAt(lo)
        val i1 = indexAt(hi)
        val t0 = timestamps[i0]
        val t1 = timestamps[i1]
        val frac = if (t1 > t0) ((targetTsNs - t0).toDouble() / (t1 - t0).toDouble()).toFloat().coerceIn(0f, 1f) else 0f
        return Triple(
            wxBuf[i0] + (wxBuf[i1] - wxBuf[i0]) * frac,
            wyBuf[i0] + (wyBuf[i1] - wyBuf[i0]) * frac,
            wzBuf[i0] + (wzBuf[i1] - wzBuf[i0]) * frac
        )
    }

    /**
     * Integrates gyroscope angular velocity strictly across `[fromTsNs, toTsNs]` using
     * piecewise midpoint trapezoidal integration over all interior ring-buffer samples
     * plus interpolated boundary endpoints.
     */
    fun integrateInterval(fromTsNs: Long, toTsNs: Long): GyroFrameIntegration {
        if (count == 0 || toTsNs <= fromTsNs) {
            return GyroFrameIntegration(Quaternion.IDENTITY, 0f, 0f, 0f, 0f, 0)
        }
        val clampedSpanNs = (toTsNs - fromTsNs).coerceAtMost(120_000_000L) // cap 120ms for paused spikes
        val startNs = toTsNs - clampedSpanNs
        val latestTs = latestTimestampNs()
        // Cap forward extrapolation when gyroOffsetNs shifts slightly ahead of latest buffered sample
        val effectiveEndNs = minOf(toTsNs, latestTs + MAX_EXTRAPOLATION_NS)
        if (effectiveEndNs <= startNs) {
            return GyroFrameIntegration(Quaternion.IDENTITY, 0f, 0f, 0f, 0f, 0)
        }

        var qDelta = Quaternion.IDENTITY
        var curT = startNs
        var (curWx, curWy, curWz) = sampleRateAt(startNs)

        var sumWxDt = 0f
        var sumWyDt = 0f
        var sumWzDt = 0f
        var sumSqSpeedDt = 0f
        var totalDt = 0f
        var steps = 0

        for (i in 0 until count) {
            val idx = indexAt(i)
            val ts = timestamps[idx]
            if (ts <= startNs) continue
            if (ts >= effectiveEndNs) break

            val dt = (ts - curT) * 1e-9f
            if (dt > 0f) {
                val midWx = 0.5f * (curWx + wxBuf[idx])
                val midWy = 0.5f * (curWy + wyBuf[idx])
                val midWz = 0.5f * (curWz + wzBuf[idx])
                qDelta = (qDelta * Quaternion.fromAngularVelocity(midWx, midWy, midWz, dt)).normalized()
                sumWxDt += midWx * dt
                sumWyDt += midWy * dt
                sumWzDt += midWz * dt
                sumSqSpeedDt += (midWx * midWx + midWy * midWy + midWz * midWz) * dt
                totalDt += dt
                steps++
            }
            curT = ts
            curWx = wxBuf[idx]
            curWy = wyBuf[idx]
            curWz = wzBuf[idx]
        }

        // Final segment to effectiveEndNs
        if (effectiveEndNs > curT) {
            val (endWx, endWy, endWz) = sampleRateAt(effectiveEndNs)
            val dt = (effectiveEndNs - curT) * 1e-9f
            if (dt > 0f) {
                val midWx = 0.5f * (curWx + endWx)
                val midWy = 0.5f * (curWy + endWy)
                val midWz = 0.5f * (curWz + endWz)
                qDelta = (qDelta * Quaternion.fromAngularVelocity(midWx, midWy, midWz, dt)).normalized()
                sumWxDt += midWx * dt
                sumWyDt += midWy * dt
                sumWzDt += midWz * dt
                sumSqSpeedDt += (midWx * midWx + midWy * midWy + midWz * midWz) * dt
                totalDt += dt
                steps++
            }
        }

        if (totalDt <= 1e-6f) {
            return GyroFrameIntegration(Quaternion.IDENTITY, 0f, 0f, 0f, 0f, 0)
        }
        return GyroFrameIntegration(
            deltaQuaternion = qDelta,
            meanWx = sumWxDt / totalDt,
            meanWy = sumWyDt / totalDt,
            meanWz = sumWzDt / totalDt,
            rmsSpeedRadSec = sqrt((sumSqSpeedDt / totalDt).coerceAtLeast(0f)),
            sampleCount = steps
        )
    }

    companion object {
        private const val MAX_EXTRAPOLATION_NS = 14_000_000L // 14ms max hold
    }
}

/**
 * Pure-Kotlin Adaptive Quaternion Trajectory Filter separating high-frequency hand tremor
 * from intentional panning & tilting.
 *
 * How it works:
 * - Tracks instantaneous physical orientation `qRaw` integrated from synced Gyro samples.
 * - Tracks smoothed virtual camera orientation `qSmooth` via **Adaptive SLERP**:
 *   1. Maintains an exponentially-averaged directional velocity vector `(avgWx, avgWy, avgWz)`.
 *      During oscillatory hand tremor, positive and negative spikes cancel out so `||avgW||`
 *      remains small -> `alpha` stays tight (`0.04` in Standard, `0.02` in Super Steady),
 *      locking the frame rock-steady!
 *   2. During an intentional sustained pan/tilt, `||avgW||` rises smoothly -> `alpha` ramps up
 *      smoothly so `qSmooth` glides behind the user's pan with zero snapping or boundary hitting.
 *   3. Soft boundary elasticity: as residual angle `angle(qRaw, qSmooth)` approaches the active
 *      crop margin, `alpha` gently increases so the virtual camera never slams into a hard stop.
 * - Computes `qCorrection = qRaw.conjugate() * qSmooth` so rays in the smooth virtual camera
 *   map directly back into the raw sensor frame (moving strictly OPPOSITE to hand shake!).
 * - In `SUPER_STEADY`, adds stronger Horizon Roll Lock to keep the horizon visually flat.
 */
class AdaptiveQuaternionStabilizer {
    private var qRaw = Quaternion.IDENTITY
    private var qSmooth = Quaternion.IDENTITY
    private var sustainedWx = 0f
    private var sustainedWy = 0f
    private var sustainedWz = 0f
    private var rollSmoothAccumulator = 0f

    fun reset() {
        qRaw = Quaternion.IDENTITY
        qSmooth = Quaternion.IDENTITY
        sustainedWx = 0f
        sustainedWy = 0f
        sustainedWz = 0f
        rollSmoothAccumulator = 0f
    }

    fun step(
        integration: GyroFrameIntegration,
        dtSec: Float,
        mode: VideoStabilizationMode
    ): Quaternion {
        if (mode == VideoStabilizationMode.OFF) {
            reset()
            return Quaternion.IDENTITY
        }
        val dt = dtSec.coerceIn(0.002f, 0.08f)

        // 1. Update instantaneous physical device orientation
        qRaw = (qRaw * integration.deltaQuaternion).normalized()

        // 2. Track sustained directional angular velocity (oscillatory shake cancels out, steady pan builds up!)
        val velTau = if (mode == VideoStabilizationMode.SUPER_STEADY) 0.24f else 0.16f
        val velAlpha = 1f - exp(-dt / velTau)
        sustainedWx += (integration.meanWx - sustainedWx) * velAlpha
        sustainedWy += (integration.meanWy - sustainedWy) * velAlpha
        sustainedWz += (integration.meanWz - sustainedWz) * velAlpha

        val sustainedPanSpeed = sqrt(sustainedWx * sustainedWx + sustainedWy * sustainedWy)

        // 3. Adaptive SLERP follow factor normalized to frame dt (60fps baseline = 1/60s)
        val dtScale = (dt / (1f / 60f)).coerceIn(0.25f, 3.0f)
        val baseRatePer60Hz = if (mode == VideoStabilizationMode.SUPER_STEADY) 0.022f else 0.048f
        val maxRatePer60Hz = if (mode == VideoStabilizationMode.SUPER_STEADY) 0.24f else 0.36f
        val panThreshold = if (mode == VideoStabilizationMode.SUPER_STEADY) 0.26f else 0.20f
        val panFullSpeed = if (mode == VideoStabilizationMode.SUPER_STEADY) 1.35f else 1.05f

        val panFactor = ((sustainedPanSpeed - panThreshold) / (panFullSpeed - panThreshold)).coerceIn(0f, 1f)
        val smoothPanFactor = panFactor * panFactor * (3f - 2f * panFactor)

        // Boundary elasticity: gently accelerate follow when correction approaches crop envelope
        val residualRad = qRaw.angleTo(qSmooth)
        val softLimitRad = if (mode == VideoStabilizationMode.SUPER_STEADY) 0.16f else 0.105f
        val marginPressure = ((residualRad - softLimitRad * 0.65f) / (softLimitRad * 0.75f)).coerceIn(0f, 1f)
        val marginBoost = marginPressure * marginPressure * 0.22f

        val per60HzAlpha = (baseRatePer60Hz + (maxRatePer60Hz - baseRatePer60Hz) * smoothPanFactor + marginBoost)
            .coerceIn(0.01f, 0.55f)
        val frameAlpha = (1f - Math.pow((1.0 - per60HzAlpha).coerceIn(0.01, 0.999), dtScale.toDouble()).toFloat())
            .coerceIn(0.005f, 0.75f)

        qSmooth = Quaternion.slerp(qSmooth, qRaw, frameAlpha)

        // 4. Relative correction mapping virtual smooth ray -> raw camera ray:
        //    v_raw = (qRaw^-1 * qSmooth) * v_smooth * (qRaw^-1 * qSmooth)^-1
        val qCorrection = (qRaw.conjugate() * qSmooth).normalized()

        if (mode == VideoStabilizationMode.SUPER_STEADY) {
            // Horizon Roll Lock: apply extra low-frequency horizon holding on the Z roll axis
            val (pitch, yaw, roll) = qCorrection.toPitchYawRoll()
            val rollDecay = exp(-dt / 1.45f)
            rollSmoothAccumulator = (rollSmoothAccumulator - integration.meanWz * dt) * rollDecay
            // Blend horizon roll lock cleanly with SLERP roll (capped softly later in Homography builder)
            val lockedRoll = (roll * 0.45f + rollSmoothAccumulator * 0.55f)
            return Quaternion.fromPitchYawRoll(pitch, yaw, lockedRoll)
        } else {
            rollSmoothAccumulator = 0f
            return qCorrection
        }
    }
}

/**
 * Pure-Kotlin 3D Perspective Homography Builder (`mat3` column-major for OpenGL ES 3.0 `uStabMatrix`).
 *
 * Guarantees:
 * 1. Exact pinhole camera projection `H = K_in * R(qCorrection) * K_out_inv` using the active
 *    lens's true horizontal FOV (`68°` for 1x IMX686, `115°` for 0.6x Ultrawide, scaled by `zoomRatio`)
 *    and exact `fy = fx * viewportAspect` -> **ZERO aspect-ratio stretching** on 16:9, 3:2, 4:3, 2:3, 65:24!
 * 2. Smooth `tanh` soft-saturation + 4-corner `[0.002, 0.998]` binary-search safety guard ->
 *    **ZERO black borders** even under violent shaking!
 * 3. Exact Identity `mat3` when `mode == OFF` or `blendFactor <= 0f` (Photo mode).
 */
object HomographyMatrixBuilder {

    const val MAIN_LENS_BASE_HFOV_DEG = 68f
    const val ULTRAWIDE_LENS_HFOV_DEG = 115f
    private const val UV_SAFE_MIN = 0.002f
    private const val UV_SAFE_MAX = 0.998f

    fun setIdentity3x3(out: FloatArray) {
        out[0] = 1f; out[1] = 0f; out[2] = 0f
        out[3] = 0f; out[4] = 1f; out[5] = 0f
        out[6] = 0f; out[7] = 0f; out[8] = 1f
    }

    /**
     * Computes effective horizontal FOV (degrees) for the active lens & zoom stop:
     * - `0.6x` Ultrawide (`isUltraWide` or `zoomRatio < 0.85f`): `115°`
     * - `1x` / `2x` / `3x` Main lens: `2 * atan(tan(68° / 2) / zoomRatio)`
     */
    fun computeEffectiveSensorHfovDeg(isUltraWide: Boolean, zoomRatio: Float): Float {
        if (isUltraWide || zoomRatio < 0.85f) {
            return ULTRAWIDE_LENS_HFOV_DEG
        }
        val safeZoom = zoomRatio.coerceIn(1.0f, 8.0f)
        val halfBaseRad = Math.toRadians((MAIN_LENS_BASE_HFOV_DEG * 0.5f).toDouble())
        val effHalfRad = atan(tan(halfBaseRad) / safeZoom.toDouble())
        return (Math.toDegrees(effHalfRad) * 2.0).toFloat().coerceIn(12f, 120f)
    }

    /**
     * Builds the 3x3 column-major perspective Homography matrix `uStabMatrix` operating on
     * upright screen UV coordinates `vScreenUv in [0, 1] x [0, 1]`.
     *
     * @param outMat3 9-float column-major output buffer for `GLES30.glUniformMatrix3fv`
     * @param qCorrection stabilization quaternion from [AdaptiveQuaternionStabilizer]
     * @param mode active [VideoStabilizationMode]
     * @param blendFactor smooth `0f..1f` transition ramp (0f = Photo/OFF -> exact Identity)
     * @param viewportAspect `targetWidth / targetHeight` (e.g., `16f/9f` for 1080p video, `3f/2f` or `4f/3f` for preview)
     * @param sensorCoverScaleX horizontal cover-crop fraction applied by `buildCorrectionMatrix` (`abs(scaleX)` in `(0, 1]`)
     * @param sensorHfovDeg active sensor horizontal FOV in degrees (`68°` for 1x, `115°` for 0.6x, zoomed at 2x/3x)
     */
    fun buildPerspectiveHomography3x3(
        outMat3: FloatArray,
        qCorrection: Quaternion,
        mode: VideoStabilizationMode,
        blendFactor: Float,
        viewportAspect: Float,
        sensorCoverScaleX: Float = 1f,
        sensorHfovDeg: Float = MAIN_LENS_BASE_HFOV_DEG
    ) {
        val blend = blendFactor.coerceIn(0f, 1f)
        if (mode == VideoStabilizationMode.OFF || blend <= 0.0005f) {
            setIdentity3x3(outMat3)
            return
        }

        val safeAspect = viewportAspect.coerceIn(0.4f, 3.5f)
        val safeCoverX = abs(sensorCoverScaleX).coerceIn(0.25f, 1.0f)
        val halfSensorHfovRad = (sensorHfovDeg.coerceIn(12f, 125f) * PI / 360.0).toFloat()
        val tanHalfViewHfov = (tan(halfSensorHfovRad.toDouble()).toFloat() * safeCoverX).coerceIn(0.08f, 3.0f)

        // Exact aspect-preserving pinhole intrinsics in normalized [0, 1] viewport UV units
        val fx = 1f / (2f * tanHalfViewHfov)
        val fy = fx * safeAspect

        // Smoothly blended crop scale (1.0 -> 1.16 in STANDARD, 1.0 -> 1.28 in SUPER_STEADY)
        val cropScale = 1f + (mode.cropScale - 1f) * blend

        // 1. Apply blend & smooth tanh soft-clamp on Pitch, Yaw, Roll inside theoretical crop envelope
        val qBlended = Quaternion.slerp(Quaternion.IDENTITY, qCorrection, blend)
        val (rawPitch, rawYaw, rawRoll) = qBlended.toPitchYawRoll()

        val marginFrac = (1f - 1f / cropScale).coerceAtLeast(0.001f)
        val maxYawRad = (atan((0.48f * marginFrac / fx).toDouble()).toFloat() * 1.18f).coerceIn(0.01f, 0.35f)
        val maxPitchRad = (atan((0.48f * marginFrac / fy).toDouble()).toFloat() * 1.18f).coerceIn(0.01f, 0.35f)
        val maxRollRad = if (mode == VideoStabilizationMode.SUPER_STEADY) {
            Math.toRadians(9.5).toFloat() * blend
        } else {
            Math.toRadians(5.0).toFloat() * blend
        }.coerceAtLeast(0.005f)

        val softPitch = maxPitchRad * tanh((rawPitch / maxPitchRad).toDouble()).toFloat()
        val softYaw = maxYawRad * tanh((rawYaw / maxYawRad).toDouble()).toFloat()
        val softRoll = maxRollRad * tanh((rawRoll / maxRollRad).toDouble()).toFloat()
        val qSoft = Quaternion.fromPitchYawRoll(softPitch, softYaw, softRoll)

        // 2. Assemble H = K_in * R(qSoft) * K_out_inv and guarantee ALL 4 corners stay strictly in [0.002, 0.998]
        composeHomography(outMat3, qSoft, fx, fy, cropScale)
        if (areAllFourCornersInsideSafeBounds(outMat3)) {
            return
        }

        // Binary-search exact maximum safe scale `t in [0, 1]` toward Identity -> 100% ZERO black borders!
        var lo = 0f
        var hi = 1f
        val scratch = FloatArray(9)
        for (iter in 0 until 7) {
            val mid = 0.5f * (lo + hi)
            val qTry = Quaternion.slerp(Quaternion.IDENTITY, qSoft, mid)
            composeHomography(scratch, qTry, fx, fy, cropScale)
            if (areAllFourCornersInsideSafeBounds(scratch)) {
                lo = mid
            } else {
                hi = mid
            }
        }
        val qFinal = Quaternion.slerp(Quaternion.IDENTITY, qSoft, lo)
        composeHomography(outMat3, qFinal, fx, fy, cropScale)
    }

    /**
     * Computes `H = K_in * R * K_out_inv` in column-major OpenGL `mat3` layout:
     *
     * ```
     * K_out_inv = [ invFxS,    0,    -0.5*invFxS ]
     *             [   0,    invFyS,  -0.5*invFyS ]
     *             [   0,       0,        -1      ]
     *
     * K_in      = [  fx,   0,  -0.5 ]
     *             [   0,  fy,  -0.5 ]
     *             [   0,   0,  -1   ]
     * ```
     * Notice that at `R = I, S = 1`, `K_in * I * K_out_inv = I_3` identically!
     */
    internal fun composeHomography(
        out: FloatArray,
        q: Quaternion,
        fx: Float,
        fy: Float,
        cropScale: Float
    ) {
        val r = q.toRotationMatrix3x3()
        val r00 = r[0]; val r10 = r[1]; val r20 = r[2]
        val r01 = r[3]; val r11 = r[4]; val r21 = r[5]
        val r02 = r[6]; val r12 = r[7]; val r22 = r[8]

        val invFxS = 1f / (fx * cropScale)
        val invFyS = 1f / (fy * cropScale)
        val cX = -0.5f * invFxS
        val cY = -0.5f * invFyS

        // M = R * K_out_inv
        val m00 = r00 * invFxS
        val m10 = r10 * invFxS
        val m20 = r20 * invFxS

        val m01 = r01 * invFyS
        val m11 = r11 * invFyS
        val m21 = r21 * invFyS

        val m02 = r00 * cX + r01 * cY - r02
        val m12 = r10 * cX + r11 * cY - r12
        val m22 = r20 * cX + r21 * cY - r22

        // H = K_in * M  (column-major: out[col*3 + row])
        // Column 0
        out[0] = fx * m00 - 0.5f * m20
        out[1] = fy * m10 - 0.5f * m20
        out[2] = -m20
        // Column 1
        out[3] = fx * m01 - 0.5f * m21
        out[4] = fy * m11 - 0.5f * m21
        out[5] = -m21
        // Column 2
        out[6] = fx * m02 - 0.5f * m22
        out[7] = fy * m12 - 0.5f * m22
        out[8] = -m22
    }

    /**
     * Evaluates `H * vec3(u, v, 1.0)` with projective divide `(hx/hw, hy/hw)`.
     */
    fun projectUv(mat3: FloatArray, u: Float, v: Float): Pair<Float, Float> {
        val hx = mat3[0] * u + mat3[3] * v + mat3[6]
        val hy = mat3[1] * u + mat3[4] * v + mat3[7]
        val hw = mat3[2] * u + mat3[5] * v + mat3[8]
        if (hw <= 1e-4f) return Float.NaN to Float.NaN
        return (hx / hw) to (hy / hw)
    }

    fun areAllFourCornersInsideSafeBounds(mat3: FloatArray): Boolean {
        return isPointSafe(mat3, 0f, 0f) &&
            isPointSafe(mat3, 1f, 0f) &&
            isPointSafe(mat3, 0f, 1f) &&
            isPointSafe(mat3, 1f, 1f)
    }

    private fun isPointSafe(mat3: FloatArray, u: Float, v: Float): Boolean {
        val hx = mat3[0] * u + mat3[3] * v + mat3[6]
        val hy = mat3[1] * u + mat3[4] * v + mat3[7]
        val hw = mat3[2] * u + mat3[5] * v + mat3[8]
        if (hw <= 0.1f) return false
        val pu = hx / hw
        val pv = hy / hw
        return pu in UV_SAFE_MIN..UV_SAFE_MAX && pv in UV_SAFE_MIN..UV_SAFE_MAX
    }
}

/**
 * Pure-Kotlin coordinate axis remapper converting Android natural-portrait gyroscope
 * angular velocity `(gx, gy, gz)` (rad/s) to upright display right-handed space `(wx, wy, wz)`:
 * - `wx`: Pitch around horizontal screen RIGHT axis (tilt camera UP -> `wx > 0`)
 * - `wy`: Yaw around vertical screen UP axis (pan camera RIGHT -> `wy < 0`)
 * - `wz`: Roll around out-of-screen Z axis (roll phone CCW -> `wz > 0`)
 */
object GyroAxisRemapper {
    fun remapToDisplaySpace(
        gx: Float,
        gy: Float,
        gz: Float,
        displayRotation: Int,
        isFrontCamera: Boolean
    ): Triple<Float, Float, Float> {
        val (wx, wy, wz) = when (displayRotation) {
            // Standard landscape (top of phone on left): X_disp = -Y_sensor, Y_disp = +X_sensor, Z_disp = +Z_sensor
            Surface.ROTATION_90 -> Triple(-gy, gx, gz)
            // Reverse landscape (top of phone on right): X_disp = +Y_sensor, Y_disp = -X_sensor, Z_disp = +Z_sensor
            Surface.ROTATION_270 -> Triple(gy, -gx, gz)
            // Upside-down portrait
            Surface.ROTATION_180 -> Triple(-gx, -gy, gz)
            // Natural portrait
            else -> Triple(gx, gy, gz)
        }
        return if (isFrontCamera) {
            // Mirrored selfie camera looks along +Z_disp -> Pitch and Roll invert relative to back camera
            Triple(-wx, wy, -wz)
        } else {
            Triple(wx, wy, wz)
        }
    }
}

/**
 * Real-Time Hardware Gyroscope Controller for OpenGL ES 3.0 Video EIS:
 * - Prefers `Sensor.TYPE_GYROSCOPE_UNCALIBRATED` (subtracting static drift bias `values[3..5]`),
 *   falling back seamlessly to `Sensor.TYPE_GYROSCOPE`.
 * - Samples at `SensorManager.SENSOR_DELAY_FASTEST` on a dedicated high-priority HandlerThread
 *   (never blocks Main or GL threads; gracefully falls back to 200Hz if OEM restricts fastest).
 * - Buffers ~160 samples in [GyroRingBuffer] and synchronizes precisely to `SurfaceTexture.getTimestamp()`
 *   with user-tunable [gyroTimestampOffsetMs] (default `+18ms`).
 * - Strictly lifecycle-safe: automatically unregisters `SensorEventListener` on `ON_PAUSE`/`ON_STOP`,
 *   when switching to Photo mode, or when stabilization mode is `OFF` to guarantee zero standby battery draw.
 */
class RealTimeGyroStabilizer(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private val uncalibratedGyro: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE_UNCALIBRATED)
    private val calibratedGyro: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val activeGyroSensor: Sensor? = uncalibratedGyro ?: calibratedGyro
    private val usingUncalibrated: Boolean = (uncalibratedGyro != null)

    private var sensorThread: HandlerThread? = null
    private var sensorHandler: Handler? = null

    private val ringBuffer = GyroRingBuffer(capacity = 160)
    private val filter = AdaptiveQuaternionStabilizer()
    private val lock = Any()

    @Volatile private var videoModeActive = false
    @Volatile private var appLifecycleResumed = true
    @Volatile private var stabilizationMode = VideoStabilizationMode.STANDARD
    @Volatile private var gyroTimestampOffsetNs = DEFAULT_GYRO_OFFSET_MS * 1_000_000L
    @Volatile private var isFrontCamera = false
    @Volatile private var isRegistered = false

    private var lastFrameSyncedTimestampNs = 0L

    val isHardwareGyroAvailable: Boolean
        get() = activeGyroSensor != null

    val isStabilizationActive: Boolean
        get() = videoModeActive && appLifecycleResumed &&
            stabilizationMode != VideoStabilizationMode.OFF &&
            activeGyroSensor != null

    fun setVideoModeActive(isVideo: Boolean) {
        if (videoModeActive == isVideo) return
        videoModeActive = isVideo
        updateSensorRegistration()
    }

    fun setLifecycleResumed(resumed: Boolean) {
        if (appLifecycleResumed == resumed) return
        appLifecycleResumed = resumed
        updateSensorRegistration()
    }

    fun setStabilizationMode(mode: VideoStabilizationMode) {
        if (stabilizationMode == mode) return
        stabilizationMode = mode
        synchronized(lock) {
            filter.reset()
            lastFrameSyncedTimestampNs = 0L
        }
        updateSensorRegistration()
    }

    fun setGyroTimestampOffsetMs(offsetMs: Int) {
        gyroTimestampOffsetNs = offsetMs.coerceIn(-40, 40) * 1_000_000L
    }

    fun updateCameraFacing(frontCamera: Boolean) {
        if (isFrontCamera != frontCamera) {
            isFrontCamera = frontCamera
            synchronized(lock) {
                ringBuffer.clear()
                filter.reset()
                lastFrameSyncedTimestampNs = 0L
            }
        }
    }

    private fun updateSensorRegistration() {
        val shouldRegister = isStabilizationActive
        if (shouldRegister == isRegistered) return

        synchronized(lock) {
            ringBuffer.clear()
            filter.reset()
            lastFrameSyncedTimestampNs = 0L
        }

        if (shouldRegister) {
            val sensor = activeGyroSensor ?: return
            val handler = ensureSensorHandler()
            val registered = try {
                sensorManager?.registerListener(
                    this,
                    sensor,
                    SensorManager.SENSOR_DELAY_FASTEST,
                    0,
                    handler
                ) == true
            } catch (sec: SecurityException) {
                // Graceful fallback to 200Hz (5000us) on devices enforcing strict sampling caps
                Log.w(TAG, "SENSOR_DELAY_FASTEST restricted, falling back to 200Hz: ${sec.message}")
                runCatching {
                    sensorManager?.registerListener(this, sensor, 5_000, 0, handler) == true
                }.getOrDefault(false)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed registering gyro listener: ${t.message}")
                false
            }
            isRegistered = registered
            Log.d(TAG, "Gyro-EIS sensor registered=$registered uncalibrated=$usingUncalibrated mode=$stabilizationMode")
        } else {
            runCatching { sensorManager?.unregisterListener(this) }
            isRegistered = false
            Log.d(TAG, "Gyro-EIS sensor unregistered (video=$videoModeActive resumed=$appLifecycleResumed mode=$stabilizationMode)")
        }
    }

    private fun ensureSensorHandler(): Handler? {
        if (sensorThread == null || sensorThread?.isAlive == false) {
            sensorThread = HandlerThread("GyroEisSensorThread", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).apply {
                start()
            }
            sensorHandler = Handler(sensorThread!!.looper)
        }
        return sensorHandler
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!isRegistered) return
        val type = event.sensor.type
        if (type != Sensor.TYPE_GYROSCOPE_UNCALIBRATED && type != Sensor.TYPE_GYROSCOPE) return

        // Subtract reported hardware static drift bias when using TYPE_GYROSCOPE_UNCALIBRATED
        val rawGx: Float
        val rawGy: Float
        val rawGz: Float
        if (type == Sensor.TYPE_GYROSCOPE_UNCALIBRATED && event.values.size >= 6) {
            rawGx = event.values[0] - event.values[3]
            rawGy = event.values[1] - event.values[4]
            rawGz = event.values[2] - event.values[5]
        } else {
            rawGx = event.values[0]
            rawGy = event.values[1]
            rawGz = event.values[2]
        }

        val displayRot = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_90
        val (wx, wy, wz) = GyroAxisRemapper.remapToDisplaySpace(
            gx = rawGx,
            gy = rawGy,
            gz = rawGz,
            displayRotation = displayRot,
            isFrontCamera = isFrontCamera
        )

        synchronized(lock) {
            ringBuffer.add(event.timestamp, wx, wy, wz)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /**
     * Synchronizes gyroscope integration to the exact camera frame timestamp
     * (`SurfaceTexture.getTimestamp() + gyroTimestampOffsetNs`) and returns the single
     * shared stabilization quaternion `qCorrection` for BOTH Preview and MediaCodec 1080p 60fps.
     */
    fun computeCorrectionForCameraFrame(cameraFrameTimestampNs: Long): Quaternion {
        val mode = stabilizationMode
        if (!isStabilizationActive || mode == VideoStabilizationMode.OFF) {
            return Quaternion.IDENTITY
        }

        synchronized(lock) {
            val syncedTs = if (cameraFrameTimestampNs > 0L) {
                cameraFrameTimestampNs + gyroTimestampOffsetNs
            } else {
                ringBuffer.latestTimestampNs()
            }
            if (syncedTs <= 0L) return Quaternion.IDENTITY

            val prevTs = lastFrameSyncedTimestampNs
            if (prevTs == 0L || syncedTs <= prevTs || (syncedTs - prevTs) > 250_000_000L) {
                // First frame after activation/resume or large stall -> anchor cleanly without jump
                lastFrameSyncedTimestampNs = syncedTs
                if ((syncedTs - prevTs) > 250_000_000L) {
                    filter.reset()
                }
                return Quaternion.IDENTITY
            }

            val dtSec = (syncedTs - prevTs) * 1e-9f
            val integration = ringBuffer.integrateInterval(prevTs, syncedTs)
            lastFrameSyncedTimestampNs = syncedTs
            return filter.step(integration = integration, dtSec = dtSec, mode = mode)
        }
    }

    fun release() {
        videoModeActive = false
        appLifecycleResumed = false
        updateSensorRegistration()
        runCatching { sensorThread?.quitSafely() }
        sensorThread = null
        sensorHandler = null
    }

    companion object {
        private const val TAG = "RealTimeGyroStabilizer"
        const val DEFAULT_GYRO_OFFSET_MS = 18
    }
}
