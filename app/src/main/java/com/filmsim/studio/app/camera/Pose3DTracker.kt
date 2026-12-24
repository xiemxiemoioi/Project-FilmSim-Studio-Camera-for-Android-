package com.filmsim.studio.app.camera

import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.filmsim.studio.app.data.BodyFacing360
import com.filmsim.studio.app.data.Pose3DFrame
import com.filmsim.studio.app.data.Pose3DJoint
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.max

/**
 * Standard One Euro Filter (Casiez et al.) for low-latency, jitter-free 3D landmark smoothing.
 */
class OneEuroFilter1D(
    private val minCutoff: Float = 1.4f,
    private val beta: Float = 0.04f,
    private val dCutoff: Float = 1.0f
) {
    private var prevX: Float = 0f
    private var prevDx: Float = 0f
    private var prevTimeSec: Double = -1.0

    fun filter(value: Float, timestampSec: Double): Float {
        if (prevTimeSec < 0.0 || timestampSec <= prevTimeSec) {
            prevX = value
            prevDx = 0f
            prevTimeSec = timestampSec
            return value
        }
        val dt = (timestampSec - prevTimeSec).toFloat().coerceIn(1f / 240f, 0.25f)
        prevTimeSec = timestampSec

        val dx = (value - prevX) / dt
        val alphaD = smoothingAlpha(dt, dCutoff)
        val edX = prevDx + alphaD * (dx - prevDx)
        prevDx = edX

        val cutoff = minCutoff + beta * abs(edX)
        val alpha = smoothingAlpha(dt, cutoff)
        val filtered = prevX + alpha * (value - prevX)
        prevX = filtered
        return filtered
    }

    fun reset() {
        prevTimeSec = -1.0
        prevX = 0f
        prevDx = 0f
    }

    private fun smoothingAlpha(dt: Float, cutoff: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoff.coerceAtLeast(0.01f))
        return 1f / (1f + tau / dt)
    }
}

class OneEuroFilter3D(
    minCutoff: Float = 1.5f,
    beta: Float = 0.05f
) {
    private val fx = OneEuroFilter1D(minCutoff, beta)
    private val fy = OneEuroFilter1D(minCutoff, beta)
    private val fz = OneEuroFilter1D(minCutoff * 0.8f, beta * 0.6f)

    fun filter(x: Float, y: Float, z: Float, timestampSec: Double): Triple<Float, Float, Float> {
        return Triple(
            fx.filter(x, timestampSec),
            fy.filter(y, timestampSec),
            fz.filter(z, timestampSec)
        )
    }

    fun reset() {
        fx.reset()
        fy.reset()
        fz.reset()
    }
}

/**
 * Bundled offline 3D 360-degree Human Pose Tracker powered by Google ML Kit Pose Detection (33 3D joints).
 * Runs completely asynchronously off the camera preview/60fps recording pipeline and smooths all
 * 33 (x, y, z) coordinates with per-joint One Euro Filters.
 */
class Pose3DTracker {

    private val detector: PoseDetector by lazy {
        val options = PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
            // Adreno 660 GPU delegate acceleration with automatic safe CPU fallback
            .setPreferredHardwareConfigs(PoseDetectorOptions.CPU_GPU)
            .build()
        PoseDetection.getClient(options)
    }

    private val busy = AtomicBoolean(false)
    private val released = AtomicBoolean(false)
    private val jointFilters = HashMap<Int, OneEuroFilter3D>(33)
    private val reusableJointBuffer = ArrayList<Pose3DJoint>(33)
    private val reusableJointMap = HashMap<Int, Pose3DJoint>(33)
    private val yawFilter = OneEuroFilter1D(minCutoff = 1.0f, beta = 0.02f)

    /**
     * Submits a camera frame for non-blocking 3D Pose detection.
     * Caller MUST pass ownership of [imageProxy] ONLY when this method returns `true`
     * (in which case this tracker closes [imageProxy] after inference finishes).
     */
    @OptIn(ExperimentalGetImage::class)
    fun processImageProxyAsync(
        imageProxy: ImageProxy,
        isFrontCamera: Boolean,
        onResult: (Pose3DFrame) -> Unit
    ): Boolean {
        if (released.get()) return false
        val mediaImage = imageProxy.image ?: return false
        if (!busy.compareAndSet(false, true)) return false

        val rotationDeg = imageProxy.imageInfo.rotationDegrees
        val rotatedW = if (rotationDeg == 90 || rotationDeg == 270) imageProxy.height else imageProxy.width
        val rotatedH = if (rotationDeg == 90 || rotationDeg == 270) imageProxy.width else imageProxy.height
        val timestampSec = System.nanoTime() / 1_000_000_000.0

        val inputImage = try {
            InputImage.fromMediaImage(mediaImage, rotationDeg)
        } catch (e: Exception) {
            busy.set(false)
            return false
        }

        detector.process(inputImage)
            .addOnSuccessListener { pose ->
                val frame = buildFilteredPose3DFrame(
                    pose = pose,
                    frameW = rotatedW.coerceAtLeast(1),
                    frameH = rotatedH.coerceAtLeast(1),
                    isFrontCamera = isFrontCamera,
                    timestampSec = timestampSec
                )
                onResult(frame)
            }
            .addOnFailureListener { err ->
                Log.w(TAG, "Pose3D inference skipped: ${err.message}")
            }
            .addOnCompleteListener {
                runCatching { imageProxy.close() }
                busy.set(false)
            }
        return true
    }

    private fun buildFilteredPose3DFrame(
        pose: Pose,
        frameW: Int,
        frameH: Int,
        isFrontCamera: Boolean,
        timestampSec: Double
    ): Pose3DFrame {
        val rawLandmarks = pose.allPoseLandmarks
        if (rawLandmarks.isEmpty()) {
            return Pose3DFrame(detected = false)
        }

        reusableJointBuffer.clear()
        reusableJointMap.clear()
        var minX = 1f
        var maxX = 0f
        var minY = 1f
        var maxY = 0f
        var confidentCount = 0

        for (lm in rawLandmarks) {
            val conf = lm.inFrameLikelihood
            if (conf < 0.35f) continue

            val pos3d = lm.position3D
            var nx = (pos3d.x / frameW.toFloat()).coerceIn(0f, 1f)
            val ny = (pos3d.y / frameH.toFloat()).coerceIn(0f, 1f)
            val nz = (pos3d.z / frameW.toFloat()).coerceIn(-1.5f, 1.5f)
            if (isFrontCamera) {
                nx = 1f - nx
            }

            val filter = jointFilters.getOrPut(lm.landmarkType) { OneEuroFilter3D() }
            val (fx, fy, fz) = filter.filter(nx, ny, nz, timestampSec)

            val joint = Pose3DJoint(
                type = lm.landmarkType,
                x = fx.coerceIn(0f, 1f),
                y = fy.coerceIn(0f, 1f),
                z = fz,
                confidence = conf
            )
            reusableJointBuffer.add(joint)
            reusableJointMap[lm.landmarkType] = joint
            minX = min(minX, fx)
            maxX = max(maxX, fx)
            minY = min(minY, fy)
            maxY = max(maxY, fy)
            confidentCount++
        }

        if (confidentCount < 4) {
            return Pose3DFrame(detected = false)
        }

        val leftShoulder = reusableJointMap[PoseLandmark.LEFT_SHOULDER]
        val rightShoulder = reusableJointMap[PoseLandmark.RIGHT_SHOULDER]
        val nose = reusableJointMap[PoseLandmark.NOSE]
        val leftEar = reusableJointMap[PoseLandmark.LEFT_EAR]
        val rightEar = reusableJointMap[PoseLandmark.RIGHT_EAR]

        val rawYaw = computeBodyYaw360(
            leftShoulder = leftShoulder,
            rightShoulder = rightShoulder,
            nose = nose,
            leftEar = leftEar,
            rightEar = rightEar
        )
        val smoothYaw = ((yawFilter.filter(rawYaw, timestampSec) % 360f) + 360f) % 360f
        val facing = classifyBodyFacing(smoothYaw)

        // Subject-aware 3D AF/AE target:
        // Front/Side -> prioritize face/nose/upper head; Back -> upper shoulders/head center!
        val focusPoint = when {
            facing != BodyFacing360.BACK && nose != null && nose.confidence > 0.5f -> nose.x to nose.y
            leftShoulder != null && rightShoulder != null -> {
                ((leftShoulder.x + rightShoulder.x) * 0.5f) to
                    (((leftShoulder.y + rightShoulder.y) * 0.5f) - 0.08f).coerceIn(0.1f, 0.9f)
            }
            else -> ((minX + maxX) * 0.5f) to (minY + (maxY - minY) * 0.28f)
        }

        val centerX = ((minX + maxX) * 0.5f).coerceIn(0.05f, 0.95f)
        val centerY = ((minY + maxY) * 0.5f).coerceIn(0.05f, 0.95f)
        val radiusX = ((maxX - minX) * 0.55f).coerceIn(0.08f, 0.48f)
        val radiusY = ((maxY - minY) * 0.55f).coerceIn(0.10f, 0.48f)

        return Pose3DFrame(
            detected = true,
            joints = ArrayList(reusableJointBuffer),
            yawDegrees360 = smoothYaw,
            facing = facing,
            focusX = focusPoint.first.coerceIn(0.08f, 0.92f),
            focusY = focusPoint.second.coerceIn(0.08f, 0.92f),
            subjectCenterX = centerX,
            subjectCenterY = centerY,
            subjectRadiusX = radiusX,
            subjectRadiusY = radiusY
        )
    }

    fun release() {
        if (released.compareAndSet(false, true)) {
            runCatching { detector.close() }
            jointFilters.clear()
        }
    }

    companion object {
        private const val TAG = "Pose3DTracker"

        /**
         * Pure Kotlin 360-degree body yaw estimator from 3D shoulder + head landmarks.
         * 0° = Front facing camera, 90° = Right profile, 180° = Back turned, 270° = Left profile.
         */
        fun computeBodyYaw360(
            leftShoulder: Pose3DJoint?,
            rightShoulder: Pose3DJoint?,
            nose: Pose3DJoint?,
            leftEar: Pose3DJoint?,
            rightEar: Pose3DJoint?
        ): Float {
            if (leftShoulder == null || rightShoulder == null) return 0f
            // In camera screen coordinates when facing front: rightShoulder is on viewer's LEFT (smaller X),
            // leftShoulder is on viewer's RIGHT (larger X) => dx > 0.
            // When turned 180° (back facing camera): leftShoulder is on viewer's LEFT => dx < 0!
            val dx = leftShoulder.x - rightShoulder.x
            val dz = leftShoulder.z - rightShoulder.z
            var yawDeg = Math.toDegrees(atan2(dz.toDouble(), dx.toDouble())).toFloat()

            // Cross-check face visibility when shoulders are nearly edge-on
            if (nose != null && (leftEar != null || rightEar != null)) {
                val earZ = when {
                    leftEar != null && rightEar != null -> (leftEar.z + rightEar.z) * 0.5f
                    leftEar != null -> leftEar.z
                    else -> rightEar!!.z
                }
                // If nose is clearly behind ears (larger z) and angle is near front, flip toward back
                if (nose.z > earZ + 0.08f && abs(yawDeg) < 55f) {
                    yawDeg = 180f - yawDeg
                }
            }
            return ((yawDeg % 360f) + 360f) % 360f
        }

        fun classifyBodyFacing(yawDeg360: Float): BodyFacing360 {
            val y = ((yawDeg360 % 360f) + 360f) % 360f
            return when {
                y < 45f || y >= 315f -> BodyFacing360.FRONT
                y in 45f..135f -> BodyFacing360.SIDE_RIGHT
                y in 135f..225f -> BodyFacing360.BACK
                else -> BodyFacing360.SIDE_LEFT
            }
        }
    }
}
