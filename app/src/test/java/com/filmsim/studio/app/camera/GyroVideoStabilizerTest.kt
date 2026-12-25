package com.filmsim.studio.app.camera

import android.view.Surface
import com.filmsim.studio.app.data.VideoStabilizationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class GyroVideoStabilizerTest {

    @Test
    fun ringBuffer_integratesExactIntervalAndWrapsCleanly() {
        val ring = GyroRingBuffer(capacity = 120)
        // Push 200 samples at 400Hz (2.5ms spacing) with constant yaw rate = 1.0 rad/s
        val stepNs = 2_500_000L
        for (i in 0 until 200) {
            ring.add(timestampNs = i * stepNs, wx = 0f, wy = 1.0f, wz = 0f)
        }
        assertEquals(120, ring.size())

        // Integrate across a 50ms window inside the buffered tail (frames 150..170)
        val t0 = 150 * stepNs + 1_000_000L // mid-sample start to test linear endpoint interpolation
        val t1 = t0 + 50_000_000L          // exact 50ms -> expected delta yaw = 0.05 rad
        val res = ring.integrateInterval(t0, t1)
        val (_, yaw, _) = res.deltaQuaternion.toPitchYawRoll()
        assertEquals(0.05f, yaw, 0.002f)
        assertEquals(1.0f, res.meanWy, 0.01f)
        assertTrue(res.sampleCount >= 18)
    }

    @Test
    fun axisRemapper_handlesLandscape90And270Oppositely() {
        val (wx90, wy90, wz90) = GyroAxisRemapper.remapToDisplaySpace(
            gx = 0.8f, gy = -0.5f, gz = 0.3f,
            displayRotation = Surface.ROTATION_90,
            isFrontCamera = false
        )
        val (wx270, wy270, wz270) = GyroAxisRemapper.remapToDisplaySpace(
            gx = 0.8f, gy = -0.5f, gz = 0.3f,
            displayRotation = Surface.ROTATION_270,
            isFrontCamera = false
        )
        // Pitch and Yaw invert cleanly between ROTATION_90 and ROTATION_270, while Z roll stays consistent
        assertEquals(-wx90, wx270, 1e-5f)
        assertEquals(-wy90, wy270, 1e-5f)
        assertEquals(wz90, wz270, 1e-5f)
    }

    @Test
    fun homography_compensatesOppositeToHandShakeOnAllThreeAxes() {
        val mat = FloatArray(9)

        // 1. Hand jerks camera RIGHT -> wy < 0 -> qRaw = RotY(-4°), qSmooth = I -> qCorr = RotY(+4°)
        val qRawYawRight = Quaternion.fromAngularVelocity(0f, -1.0f, 0f, 0.07f)
        val qCorrYaw = (qRawYawRight.conjugate() * Quaternion.IDENTITY).normalized()
        HomographyMatrixBuilder.buildPerspectiveHomography3x3(
            outMat3 = mat,
            qCorrection = qCorrYaw,
            mode = VideoStabilizationMode.STANDARD,
            blendFactor = 1f,
            viewportAspect = 16f / 9f,
            sensorHfovDeg = 68f
        )
        val (uYaw, vYaw) = HomographyMatrixBuilder.projectUv(mat, 0.5f, 0.5f)
        // Stationary center object moved LEFT in raw frame -> output center must sample LEFT (u < 0.5)
        assertTrue("Expected u < 0.49 when compensating rightward pan, got $uYaw", uYaw < 0.49f)
        assertEquals(0.5f, vYaw, 0.005f)

        // 2. Hand tilts camera UP -> wx > 0 -> qRaw = RotX(+4°), qSmooth = I -> qCorr = RotX(-4°)
        val qRawPitchUp = Quaternion.fromAngularVelocity(1.0f, 0f, 0f, 0.07f)
        val qCorrPitch = (qRawPitchUp.conjugate() * Quaternion.IDENTITY).normalized()
        HomographyMatrixBuilder.buildPerspectiveHomography3x3(
            outMat3 = mat,
            qCorrection = qCorrPitch,
            mode = VideoStabilizationMode.STANDARD,
            blendFactor = 1f,
            viewportAspect = 16f / 9f,
            sensorHfovDeg = 68f
        )
        val (uPitch, vPitch) = HomographyMatrixBuilder.projectUv(mat, 0.5f, 0.5f)
        // Stationary center object moved DOWN in raw frame -> output center must sample LOWER (v < 0.5)
        assertEquals(0.5f, uPitch, 0.005f)
        assertTrue("Expected v < 0.49 when compensating upward tilt, got $vPitch", vPitch < 0.49f)

        // 3. Hand rolls CCW -> wz > 0 -> qRaw = RotZ(+4°), qSmooth = I -> qCorr = RotZ(-4°)
        val qRawRollCcw = Quaternion.fromAngularVelocity(0f, 0f, 1.0f, 0.07f)
        val qCorrRoll = (qRawRollCcw.conjugate() * Quaternion.IDENTITY).normalized()
        HomographyMatrixBuilder.buildPerspectiveHomography3x3(
            outMat3 = mat,
            qCorrection = qCorrRoll,
            mode = VideoStabilizationMode.STANDARD,
            blendFactor = 1f,
            viewportAspect = 16f / 9f,
            sensorHfovDeg = 68f
        )
        // Right-center point (0.8, 0.5) must sample LOWER (v < 0.5) to cancel CCW roll
        val (_, vRollRight) = HomographyMatrixBuilder.projectUv(mat, 0.8f, 0.5f)
        val (_, vRollLeft) = HomographyMatrixBuilder.projectUv(mat, 0.2f, 0.5f)
        assertTrue("Expected right side v < 0.5 to counter CCW roll, got $vRollRight", vRollRight < 0.495f)
        assertTrue("Expected left side v > 0.5 to counter CCW roll, got $vRollLeft", vRollLeft > 0.505f)
    }

    @Test
    fun adaptiveSlerp_absorbsHighFrequencyJitterAndFollowsIntentionalPan() {
        val filter = AdaptiveQuaternionStabilizer()
        val dt = 1f / 60f

        // Phase A: Oscillatory 5Hz hand tremor (sinusoidal yaw)
        var maxCorrectionUnderShake = 0f
        for (i in 0 until 60) {
            val t = i * dt
            val wy = (0.85f * sin(2.0 * PI * 5.0 * t)).toFloat()
            val dq = Quaternion.fromAngularVelocity(0f, wy, 0f, dt)
            val corr = filter.step(
                GyroFrameIntegration(dq, 0f, wy, 0f, abs(wy), 4),
                dtSec = dt,
                mode = VideoStabilizationMode.STANDARD
            )
            val (_, yawCorr, _) = corr.toPitchYawRoll()
            maxCorrectionUnderShake = maxOf(maxCorrectionUnderShake, abs(yawCorr))
        }
        assertTrue(
            "Filter should actively counter oscillatory hand jitter, got maxCorr=$maxCorrectionUnderShake",
            maxCorrectionUnderShake > 0.015f
        )

        // Phase B: Sustained intentional pan at 1.2 rad/s for 1.5s -> adaptive alpha ramps up so lag stays bounded
        filter.reset()
        var lastLagRad = 0f
        for (i in 0 until 90) {
            val wy = 1.2f
            val dq = Quaternion.fromAngularVelocity(0f, wy, 0f, dt)
            val corr = filter.step(
                GyroFrameIntegration(dq, 0f, wy, 0f, wy, 4),
                dtSec = dt,
                mode = VideoStabilizationMode.STANDARD
            )
            lastLagRad = corr.angleTo(Quaternion.IDENTITY)
        }
        // Total physical rotation was 1.8 rad (~103°), yet adaptive SLERP keeps trailing lag tightly bounded (< 8°)
        assertTrue(
            "Adaptive SLERP must smoothly follow intentional pan without runaway lag, got ${Math.toDegrees(lastLagRad.toDouble())}°",
            lastLagRad < 0.16f
        )
    }

    @Test
    fun homography_preservesExactAspectRatioAndZeroBlackBordersAcrossAllLensesAndModes() {
        val mat = FloatArray(9)
        val aspectRatios = listOf(16f / 9f, 3f / 2f, 4f / 3f, 2f / 3f, 65f / 24f)
        val lenses = listOf(
            HomographyMatrixBuilder.computeEffectiveSensorHfovDeg(isUltraWide = true, zoomRatio = 0.6f),
            HomographyMatrixBuilder.computeEffectiveSensorHfovDeg(isUltraWide = false, zoomRatio = 1.0f),
            HomographyMatrixBuilder.computeEffectiveSensorHfovDeg(isUltraWide = false, zoomRatio = 2.0f),
            HomographyMatrixBuilder.computeEffectiveSensorHfovDeg(isUltraWide = false, zoomRatio = 3.0f)
        )
        val modes = listOf(VideoStabilizationMode.STANDARD, VideoStabilizationMode.SUPER_STEADY)

        // 1. Exact aspect preservation at Identity rotation (pure crop)
        for (mode in modes) {
            for (aspect in aspectRatios) {
                HomographyMatrixBuilder.buildPerspectiveHomography3x3(
                    outMat3 = mat,
                    qCorrection = Quaternion.IDENTITY,
                    mode = mode,
                    blendFactor = 1f,
                    viewportAspect = aspect,
                    sensorHfovDeg = 68f
                )
                val (u0, v0) = HomographyMatrixBuilder.projectUv(mat, 0f, 0f)
                val (u1, v1) = HomographyMatrixBuilder.projectUv(mat, 1f, 1f)
                val spanU = u1 - u0
                val spanV = v1 - v0
                assertEquals("Crop must preserve aspect ratio identically", spanU, spanV, 1e-4f)
                assertEquals(1f / mode.cropScale, spanU, 1e-4f)
            }
        }

        // 2. Pure Roll on 16:9 (1920x1080) preserves right angles in pixel space (zero shear/stretch!)
        val roll5Deg = Quaternion.fromPitchYawRoll(0f, 0f, Math.toRadians(5.0).toFloat())
        val aspect16x9 = 1920f / 1080f
        HomographyMatrixBuilder.buildPerspectiveHomography3x3(
            outMat3 = mat,
            qCorrection = roll5Deg,
            mode = VideoStabilizationMode.SUPER_STEADY,
            blendFactor = 1f,
            viewportAspect = aspect16x9,
            sensorHfovDeg = 68f
        )
        val (cu, cv) = HomographyMatrixBuilder.projectUv(mat, 0.5f, 0.5f)
        val (ru, rv) = HomographyMatrixBuilder.projectUv(mat, 0.6f, 0.5f)
        val (tu, tv) = HomographyMatrixBuilder.projectUv(mat, 0.5f, 0.5f + 0.1f * aspect16x9)
        // Convert UV vectors into isotropic pixel space (x_px = u * 1920, y_px = v * 1080)
        val vx1 = (ru - cu) * 1920f
        val vy1 = (rv - cv) * 1080f
        val vx2 = (tu - cu) * 1920f
        val vy2 = (tv - cv) * 1080f
        val dotPx = vx1 * vx2 + vy1 * vy2
        val len1 = kotlin.math.sqrt(vx1 * vx1 + vy1 * vy1)
        val len2 = kotlin.math.sqrt(vx2 * vx2 + vy2 * vy2)
        assertEquals("Orthogonal pixel axes must stay orthogonal under 3D roll (zero aspect distortion)", 0f, dotPx / (len1 * len2), 0.005f)
        assertEquals("Equal pixel lengths must stay equal under 3D roll", len1, len2, 1.5f)

        // 3. Extreme violent shake stress test: ALL 4 corners MUST stay strictly inside [0.002, 0.998] -> ZERO black borders!
        val violentShakeQuats = listOf(
            Quaternion.fromPitchYawRoll(0.45f, 0.45f, 0.35f),
            Quaternion.fromPitchYawRoll(-0.45f, 0.45f, -0.35f),
            Quaternion.fromPitchYawRoll(0.45f, -0.45f, 0.35f),
            Quaternion.fromPitchYawRoll(-0.45f, -0.45f, -0.35f),
            Quaternion.fromPitchYawRoll(0.0f, 0.60f, 0.0f),
            Quaternion.fromPitchYawRoll(0.60f, 0.0f, 0.40f)
        )
        for (mode in modes) {
            for (aspect in aspectRatios) {
                for (hfov in lenses) {
                    for (q in violentShakeQuats) {
                        HomographyMatrixBuilder.buildPerspectiveHomography3x3(
                            outMat3 = mat,
                            qCorrection = q,
                            mode = mode,
                            blendFactor = 1f,
                            viewportAspect = aspect,
                            sensorHfovDeg = hfov
                        )
                        assertTrue(
                            "Black border violation detected! mode=$mode aspect=$aspect hfov=$hfov",
                            HomographyMatrixBuilder.areAllFourCornersInsideSafeBounds(mat)
                        )
                    }
                }
            }
        }
    }

    @Test
    fun homography_isExactIdentityWhenOffOrPhotoMode() {
        val mat = FloatArray(9)
        val shake = Quaternion.fromPitchYawRoll(0.2f, -0.2f, 0.15f)

        // OFF mode
        HomographyMatrixBuilder.buildPerspectiveHomography3x3(
            outMat3 = mat,
            qCorrection = shake,
            mode = VideoStabilizationMode.OFF,
            blendFactor = 1f,
            viewportAspect = 16f / 9f
        )
        assertIdentity3x3(mat)

        // Photo mode (blendFactor = 0f)
        HomographyMatrixBuilder.buildPerspectiveHomography3x3(
            outMat3 = mat,
            qCorrection = shake,
            mode = VideoStabilizationMode.SUPER_STEADY,
            blendFactor = 0f,
            viewportAspect = 3f / 2f
        )
        assertIdentity3x3(mat)
    }

    @Test
    fun gyroTimestampOffset_isLockedTo15Milliseconds() {
        assertEquals(15_000_000L, RealTimeGyroStabilizer.GYRO_TIMESTAMP_OFFSET_NS)
    }

    private fun assertIdentity3x3(mat: FloatArray) {
        val expected = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        for (i in 0 until 9) {
            assertEquals("Element $i mismatch", expected[i], mat[i], 1e-6f)
        }
    }
}
