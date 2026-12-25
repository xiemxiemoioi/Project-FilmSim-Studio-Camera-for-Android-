package com.filmsim.studio.app.camera

import com.filmsim.studio.app.data.VideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualityNegotiationTest {

    private val rogPhone5sMainSizes = listOf(
        4000 to 3000,
        3840 to 2160,
        1920 to 1080,
        1280 to 720
    )

    private val rogPhone5sMainFps = listOf(
        15 to 30,
        30 to 30,
        30 to 60,
        60 to 60
    )

    private val rogPhone5sUltraWideSizes = listOf(
        3840 to 2160,
        1920 to 1080,
        1280 to 720
    )

    private val frontCameraSizesFhdOnly = listOf(
        1920 to 1080,
        1280 to 720
    )

    @Test
    fun mainImx686_grantsExact4k60_4k30_andFhd60() {
        val cfg4k60 = CameraLensManager.negotiateVideoConfig(
            requested = VideoQuality.UHD_60,
            supportedSurfaceSizes = rogPhone5sMainSizes,
            fpsRanges = rogPhone5sMainFps,
            minFrameDuration4kNs = 16_666_666L
        )
        assertEquals(VideoQuality.UHD_60, cfg4k60.effectiveQuality)
        assertEquals(3840, cfg4k60.previewWidth)
        assertEquals(2160, cfg4k60.previewHeight)
        assertEquals(60 to 60, cfg4k60.targetFpsRange)
        assertEquals(60, cfg4k60.effectiveFps)
        assertEquals("4K 60", cfg4k60.effectiveBadge)
        assertFalse(cfg4k60.wasDowngraded)

        val cfg4k30 = CameraLensManager.negotiateVideoConfig(
            requested = VideoQuality.UHD_30,
            supportedSurfaceSizes = rogPhone5sMainSizes,
            fpsRanges = rogPhone5sMainFps,
            minFrameDuration4kNs = 16_666_666L
        )
        assertEquals(VideoQuality.UHD_30, cfg4k30.effectiveQuality)
        assertEquals(3840, cfg4k30.previewWidth)
        assertEquals(2160, cfg4k30.previewHeight)
        assertEquals(30 to 30, cfg4k30.targetFpsRange)
        assertEquals(30, cfg4k30.effectiveFps)
        assertEquals("4K 30", cfg4k30.effectiveBadge)
        assertFalse(cfg4k30.wasDowngraded)

        val cfgFhd60 = CameraLensManager.negotiateVideoConfig(
            requested = VideoQuality.FHD_60,
            supportedSurfaceSizes = rogPhone5sMainSizes,
            fpsRanges = rogPhone5sMainFps,
            minFrameDuration4kNs = 16_666_666L
        )
        assertEquals(VideoQuality.FHD_60, cfgFhd60.effectiveQuality)
        assertEquals(1920, cfgFhd60.previewWidth)
        assertEquals(1080, cfgFhd60.previewHeight)
        assertEquals(60 to 60, cfgFhd60.targetFpsRange)
        assertEquals(60, cfgFhd60.effectiveFps)
        assertEquals("FHD 60", cfgFhd60.effectiveBadge)
        assertFalse(cfgFhd60.wasDowngraded)
    }

    @Test
    fun ultraWideWith4k30Cap_softlyDowngrades4k60To4k30() {
        val cfg = CameraLensManager.negotiateVideoConfig(
            requested = VideoQuality.UHD_60,
            supportedSurfaceSizes = rogPhone5sUltraWideSizes,
            fpsRanges = listOf(15 to 30, 30 to 30, 30 to 60),
            minFrameDuration4kNs = 33_333_333L // 4K hardware stream limited to 30fps
        )
        assertEquals(VideoQuality.UHD_30, cfg.effectiveQuality)
        assertEquals(3840, cfg.previewWidth)
        assertEquals(2160, cfg.previewHeight)
        assertEquals(30 to 30, cfg.targetFpsRange)
        assertEquals(30, cfg.effectiveFps)
        assertEquals("4K 30", cfg.effectiveBadge)
        assertTrue(cfg.wasDowngraded)
    }

    @Test
    fun frontCameraFhd30Only_softlyDowngrades4kToFhd30() {
        val cfg = CameraLensManager.negotiateVideoConfig(
            requested = VideoQuality.UHD_60,
            supportedSurfaceSizes = frontCameraSizesFhdOnly,
            fpsRanges = listOf(15 to 30, 30 to 30),
            minFrameDuration4kNs = 0L
        )
        assertEquals(VideoQuality.FHD_60, cfg.effectiveQuality)
        assertEquals(1920, cfg.previewWidth)
        assertEquals(1080, cfg.previewHeight)
        assertEquals(30 to 30, cfg.targetFpsRange)
        assertEquals(30, cfg.effectiveFps)
        assertEquals("FHD 30", cfg.effectiveBadge)
        assertTrue(cfg.wasDowngraded)
    }

    @Test
    fun videoQualityNext_cyclesInOrder() {
        assertEquals(VideoQuality.UHD_30, VideoQuality.FHD_60.next())
        assertEquals(VideoQuality.UHD_60, VideoQuality.UHD_30.next())
        assertEquals(VideoQuality.FHD_60, VideoQuality.UHD_60.next())
    }

    @Test
    fun codecCandidates_preferHevcFor4kAndAvcForFhd60WithTargetBitrates() {
        val uhd60 = FilmVideoRecorder.buildCodecCandidates(VideoQuality.UHD_60, 3840, 2160, 60)
        assertEquals("video/hevc", uhd60.first().mimeType)
        assertEquals(65_000_000, uhd60.first().bitrateBps)
        assertEquals(60, uhd60.first().fps)
        assertTrue("4K 60 chain must include H.264/AVC fallback", uhd60.any { it.mimeType == "video/avc" })

        val uhd30 = FilmVideoRecorder.buildCodecCandidates(VideoQuality.UHD_30, 3840, 2160, 30)
        assertEquals("video/hevc", uhd30.first().mimeType)
        assertEquals(42_000_000, uhd30.first().bitrateBps)
        assertEquals(30, uhd30.first().fps)
        assertTrue("4K 30 chain must include H.264/AVC fallback", uhd30.any { it.mimeType == "video/avc" })

        val fhd60 = FilmVideoRecorder.buildCodecCandidates(VideoQuality.FHD_60, 1920, 1080, 60)
        assertEquals("video/avc", fhd60.first().mimeType)
        assertEquals(20_000_000, fhd60.first().bitrateBps)
        assertEquals(60, fhd60.first().fps)
    }
}
