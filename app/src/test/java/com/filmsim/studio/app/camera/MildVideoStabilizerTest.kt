package com.filmsim.studio.app.camera

import android.view.Surface
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.gl.OffscreenFilmProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MildVideoStabilizerTest {

    @Test
    fun extremeSimultaneousShakeNeverProducesBlackCorners() {
        val filter = MildGyroStabilizerFilter()
        var tf = VideoStabilizationTransform()
        // Simulate violent simultaneous yaw + pitch + roll shake
        repeat(60) {
            tf = filter.step(
                yawRateRadSec = 8.0f,
                pitchRateRadSec = 8.0f,
                rollRateRadSec = 8.0f,
                dtSec = 0.01f,
                zoomRatio = 3.0f
            )
        }

        // Verify all 4 screen corners mapped through EIS remain strictly inside [0, 1]
        val invZoom = 1.0 / tf.overscanZoom.toDouble()
        val rollRad = Math.toRadians(tf.rollDegrees.toDouble())
        val c = cos(rollRad)
        val s = sin(rollRad)
        val corners = listOf(
            -0.5 to -0.5,
             0.5 to -0.5,
            -0.5 to  0.5,
             0.5 to  0.5
        )
        for ((dx0, dy0) in corners) {
            val sx = dx0 * invZoom
            val sy = dy0 * invZoom
            val rx = sx * c - sy * s
            val ry = sx * s + sy * c
            val u = 0.5 + rx + tf.uvShiftX
            val v = 0.5 + ry + tf.uvShiftY
            assertTrue("Corner U=$u exceeded [0,1]", u in 0.0..1.0)
            assertTrue("Corner V=$v exceeded [0,1]", v in 0.0..1.0)
        }
    }

    @Test
    fun highPassDecayRelaxesSmoothlyWhenCameraStopsMoving() {
        val filter = MildGyroStabilizerFilter()
        // Initial quick jitter impulse
        val impulse = filter.step(
            yawRateRadSec = 1.5f,
            pitchRateRadSec = -1.2f,
            rollRateRadSec = 0.8f,
            dtSec = 0.02f
        )
        assertTrue(abs(impulse.uvShiftX) > 0.002f)

        // Hold camera still for 1.5 seconds -> should smoothly decay back near 0
        var settled = impulse
        repeat(150) {
            settled = filter.step(0f, 0f, 0f, dtSec = 0.01f)
        }
        assertTrue("Expected yaw shift to relax near zero, got ${settled.uvShiftX}", abs(settled.uvShiftX) < 0.0005f)
        assertTrue("Expected pitch shift to relax near zero, got ${settled.uvShiftY}", abs(settled.uvShiftY) < 0.0005f)
        assertTrue("Expected roll to relax near zero, got ${settled.rollDegrees}", abs(settled.rollDegrees) < 0.02f)
    }

    @Test
    fun displayRotationRemapsOppositeLandscapeSidesCorrectly() {
        val r90 = MildGyroStabilizerFilter.remapGyroToDisplay(1f, 2f, 3f, Surface.ROTATION_90, isFrontCamera = false)
        val r270 = MildGyroStabilizerFilter.remapGyroToDisplay(1f, 2f, 3f, Surface.ROTATION_270, isFrontCamera = false)
        assertEquals(-r90.first, r270.first, 1e-5f)
        assertEquals(-r90.second, r270.second, 1e-5f)
        assertEquals(r90.third, r270.third, 1e-5f)
    }

    @Test
    fun offscreenGeometryHandlesRotationAspectCropAndMaxEdgeCleanly() {
        // 4000x3000 sensor rotated 90 deg -> upright 3000x4000, cropped to 2:3 X Half
        val xHalfGeom = OffscreenFilmProcessor.computeOutputGeometry(
            srcW = 4000,
            srcH = 3000,
            rotationDegrees = 90,
            targetAspect = CameraMode.X_HALF.targetAspect,
            maxEdge = 4096
        )
        assertEquals(90, xHalfGeom.normalizedRotation)
        assertEquals(4000, xHalfGeom.outHeight)
        assertEquals(2666, xHalfGeom.outWidth)
        assertEquals(1.0f, xHalfGeom.cropScaleY, 1e-4f)
        assertTrue(xHalfGeom.cropScaleX in 0.88f..0.90f)

        // 4000x3000 landscape (0 deg) cropped to XPAN 65:24
        val xpanGeom = OffscreenFilmProcessor.computeOutputGeometry(
            srcW = 4000,
            srcH = 3000,
            rotationDegrees = 0,
            targetAspect = CameraMode.XPAN.targetAspect,
            maxEdge = 4096
        )
        assertEquals(4000, xpanGeom.outWidth)
        assertEquals(1476, xpanGeom.outHeight)
        assertEquals(1.0f, xpanGeom.cropScaleX, 1e-4f)
        assertTrue(xpanGeom.cropScaleY in 0.48f..0.50f)

        // Oversized 6000x4500 capped to maxEdge 4096 preserving 4:3 aspect
        val cappedGeom = OffscreenFilmProcessor.computeOutputGeometry(
            srcW = 6000,
            srcH = 4500,
            rotationDegrees = 180,
            targetAspect = CameraMode.MEDIUM_FORMAT.targetAspect,
            maxEdge = 4096
        )
        assertEquals(4096, cappedGeom.outWidth)
        assertEquals(3072, cappedGeom.outHeight)
        assertEquals(180, cappedGeom.normalizedRotation)
    }
}
