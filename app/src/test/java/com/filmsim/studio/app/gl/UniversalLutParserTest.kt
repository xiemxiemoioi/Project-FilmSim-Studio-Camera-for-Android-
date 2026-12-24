package com.filmsim.studio.app.gl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class UniversalLutParserTest {

    private fun sampleLutRgb(lut: CubeLutData, ri: Int, gi: Int, bi: Int): FloatArray {
        val n = lut.size
        val idx = (bi * n * n + gi * n + ri) * 4
        val buf = lut.rgbaBuffer
        val r = (buf.get(idx).toInt() and 0xFF) / 255f
        val g = (buf.get(idx + 1).toInt() and 0xFF) / 255f
        val b = (buf.get(idx + 2).toInt() and 0xFF) / 255f
        return floatArrayOf(r, g, b)
    }

    @Test
    fun nikonNp3FlexibleColor_preservesDeepBlackAndCrispWhite_withoutFog() {
        // Synthetic Nikon Flexible Color NP3 v0310 binary with:
        // - Profile name "Z Cinematic" at 0x18
        // - Global Saturation +25 at 0x0142 (128 + 25)
        // - Red Hue/Chroma tweak in Color Blender at 0x0150
        // - Shadows teal tint + Highlights warm tint in Color Grading at 0x016C..0x0182
        // - Random header bytes in 0x40..0x90 that previously tricked old parser into gray fog!
        val bytes = ByteArray(900) { 0x00 }
        "NP3".toByteArray(StandardCharsets.US_ASCII).copyInto(bytes, 0)
        "0310".toByteArray(StandardCharsets.US_ASCII).copyInto(bytes, 4)
        "Z Cinematic".toByteArray(StandardCharsets.US_ASCII).copyInto(bytes, 0x18)

        // Inject previously problematic bytes in 0x40..0x80 (e.g., 0x62, 0x65, 0x95...)
        for (i in 0x40..0x58) bytes[i] = 0x64.toByte()
        bytes[0x005A] = 0x80.toByte() // neutral contrast
        bytes[0x005B] = 0x80.toByte() // neutral brightness
        bytes[0x0092] = 0x88.toByte() // clarity +8

        // Global Saturation +25 at 0x0142
        bytes[0x0142] = (128 + 25).toByte()

        // Fill Color Blender block 0x0150..0x0167 with neutral 0x80 + vivid Orange/Red warmth
        for (i in 0 until 24) bytes[0x0150 + i] = 0x80.toByte()
        bytes[0x0150 + 1] = (128 + 30).toByte() // Red chroma +30

        // Color Grading: Shadows hue 200 deg (teal), chroma +25; Highlights hue 40 deg (gold), chroma +20
        bytes[0x016C] = (200 and 0xFF).toByte()
        bytes[0x016D] = ((200 shr 8) and 0xFF).toByte()
        bytes[0x016E] = (128 + 25).toByte()
        bytes[0x016F] = 0x80.toByte()

        bytes[0x0178] = (40 and 0xFF).toByte()
        bytes[0x0179] = ((40 shr 8) and 0xFF).toByte()
        bytes[0x017A] = (128 + 20).toByte()
        bytes[0x017B] = 0x80.toByte()

        bytes[0x0180] = 50.toByte() // blending 50
        bytes[0x0182] = 128.toByte() // balance 0

        val parsed = UniversalLutParser.parseBytes(bytes, "Z_Cinematic.NP3").getOrThrow()
        assertEquals(LutFileFormat.NIKON_NP3, parsed.format)
        assertEquals("Z Cinematic", parsed.lutData.title)

        val n = parsed.lutData.size
        val black = sampleLutRgb(parsed.lutData, 0, 0, 0)
        val white = sampleLutRgb(parsed.lutData, n - 1, n - 1, n - 1)
        val midRed = sampleLutRgb(parsed.lutData, n - 1, n / 4, n / 4)

        // CRITICAL ANTI-FOG CHECK: Pure black stays pure black (<= 0.02), pure white stays crisp white (>= 0.98)
        assertTrue("Black lifted into fog! RGB=${black.contentToString()}", black[0] <= 0.02f && black[1] <= 0.02f && black[2] <= 0.02f)
        assertTrue("White dulled into gray! RGB=${white.contentToString()}", white[0] >= 0.98f && white[1] >= 0.98f && white[2] >= 0.98f)
        // Red saturation boost preserved cleanly
        assertTrue("Red chroma should remain vivid", midRed[0] > 0.85f && midRed[0] > midRed[1] + 0.50f)
    }

    @Test
    fun nikonNcp_257Uint16UdcCurve_parsesAccuratelyWithoutFog() {
        // Synthetic 638-byte Nikon .NCP file with 64-byte header + 257x uint16 BE S-curve (0..32767)
        val bytes = ByteArray(638) { 0x00 }
        "NCP".toByteArray(StandardCharsets.US_ASCII).copyInto(bytes, 0)
        "0100".toByteArray(StandardCharsets.US_ASCII).copyInto(bytes, 4)
        "Nikon Rich".toByteArray(StandardCharsets.US_ASCII).copyInto(bytes, 0x18)

        // Write 257x uint16 BE punchy S-curve at offset 0x40 (0..32767)
        for (i in 0 until 257) {
            val x = i / 256.0
            val y = if (x < 0.5) 0.5 * Math.pow(2.0 * x, 1.35) else 1.0 - 0.5 * Math.pow(2.0 * (1.0 - x), 1.35)
            val v = (y * 32767.0).toInt().coerceIn(0, 32767)
            bytes[0x40 + i * 2] = ((v shr 8) and 0xFF).toByte()
            bytes[0x40 + i * 2 + 1] = (v and 0xFF).toByte()
        }

        val parsed = UniversalLutParser.parseBytes(bytes, "Nikon_Rich.ncp").getOrThrow()
        assertEquals(LutFileFormat.NIKON_NP3, parsed.format)
        val n = parsed.lutData.size
        val black = sampleLutRgb(parsed.lutData, 0, 0, 0)
        val quarter = sampleLutRgb(parsed.lutData, n / 4, n / 4, n / 4)
        val white = sampleLutRgb(parsed.lutData, n - 1, n - 1, n - 1)

        assertTrue("NCP black should remain pure black", black[0] <= 0.02f)
        assertTrue("NCP white should remain pure white", white[0] >= 0.98f)
        // S-curve darkens quarter-tones below 0.25
        assertTrue("S-curve should deepen shadows (< 0.23), got ${quarter[0]}", quarter[0] < 0.23f)
    }

    @Test
    fun formatShortLutName_stripsTechnicalSuffixesAndExtensions() {
        assertEquals("ARRI LogC3", com.filmsim.studio.app.data.formatShortLutName("ARRI_LogC3_to_REC709_v2_65.cube"))
        assertEquals("RED FilmBias", com.filmsim.studio.app.data.formatShortLutName("RED_FilmBias_N-Log_1.np3"))
        assertEquals("Kodak 2383", com.filmsim.studio.app.data.formatShortLutName("Kodak_2383_D65_Rec709.cube"))
        assertEquals("PROVIA / Standard", com.filmsim.studio.app.data.formatShortLutName("PROVIA / Standard"))
    }

    @Test
    fun computeKelvinWbGain_coolsBelow5500AndWarmsAbove5500() {
        val neutral = com.filmsim.studio.app.data.computeKelvinWbGain(5500f)
        assertEquals(1.0f, neutral[0], 0.01f)
        assertEquals(1.0f, neutral[1], 0.01f)
        assertEquals(1.0f, neutral[2], 0.01f)

        val cool = com.filmsim.studio.app.data.computeKelvinWbGain(3200f)
        assertTrue("3200K should boost blue over red: ${cool.contentToString()}", cool[2] > cool[0] + 0.12f)

        val warm = com.filmsim.studio.app.data.computeKelvinWbGain(8000f)
        assertTrue("8000K should boost red over blue: ${warm.contentToString()}", warm[0] > warm[2] + 0.10f)
    }

    @Test
    fun nikonMechanicalShutterPcm_hasDualCurtainSignatureAndSoftAttenuation() {
        val mech = com.filmsim.studio.app.camera.NikonShutterAudioEngine.synthesizeNikonShutterPcm(soft = false)
        val soft = com.filmsim.studio.app.camera.NikonShutterAudioEngine.synthesizeNikonShutterPcm(soft = true)

        // ~98ms at 44100Hz (~4321 samples) for mechanical, ~86ms for soft
        assertTrue("Expected ~98ms PCM buffer, got ${mech.size}", mech.size in 4000..4600)
        assertTrue("Expected ~86ms soft PCM buffer, got ${soft.size}", soft.size in 3400..4200)

        // Curtain 1 window (0..12ms -> samples 0..529) & Curtain 2 window (23..38ms -> samples 1014..1675)
        val peakCurtain1 = (0..529).maxOf { kotlin.math.abs(mech[it].toInt()) }
        val peakCurtain2 = (1014..1675).maxOf { kotlin.math.abs(mech[it].toInt()) }
        val peakTail = (3800 until mech.size).maxOf { kotlin.math.abs(mech[it].toInt()) }

        assertTrue("First curtain transient must be crisp ($peakCurtain1)", peakCurtain1 > 8000)
        assertTrue("Second curtain transient at ~25ms must be crisp ($peakCurtain2)", peakCurtain2 > 7000)
        assertTrue("Tail should damp smoothly below curtain peaks ($peakTail)", peakTail < peakCurtain1 / 3)

        val softPeak = soft.maxOf { kotlin.math.abs(it.toInt()) }
        val mechPeak = mech.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Soft shutter ($softPeak) must be noticeably quieter than mechanical ($mechPeak)", softPeak < mechPeak * 0.72)
    }

    @Test
    fun wbShift2D_identityAtOriginAndFourQuadrantDirections() {
        // Exact identity at (0.0, 0.0) so Original color is completely untouched
        val neutral = com.filmsim.studio.app.data.computeWbShiftGain(0f, 0f)
        assertEquals(1f, neutral[0], 0.0001f)
        assertEquals(1f, neutral[1], 0.0001f)
        assertEquals(1f, neutral[2], 0.0001f)

        // Left (-1, 0): Cool / Blue -> B > R
        val cool = com.filmsim.studio.app.data.computeWbShiftGain(-1f, 0f)
        assertTrue("Cool WB shift should boost Blue over Red", cool[2] > cool[0] + 0.25f)

        // Right (+1, 0): Warm / Amber -> R > B
        val warm = com.filmsim.studio.app.data.computeWbShiftGain(1f, 0f)
        assertTrue("Warm WB shift should boost Red over Blue", warm[0] > warm[2] + 0.25f)

        // Top (0, +1): Magenta -> R & B > G
        val magenta = com.filmsim.studio.app.data.computeWbShiftGain(0f, 1f)
        assertTrue("Magenta WB shift should reduce Green relative to R & B", magenta[0] > magenta[1] && magenta[2] > magenta[1])

        // Bottom (0, -1): Green -> G > R & B
        val green = com.filmsim.studio.app.data.computeWbShiftGain(0f, -1f)
        assertTrue("Green WB shift should boost Green over R & B", green[1] > green[0] && green[1] > green[2])
    }

    @Test
    fun pose3DTracker_oneEuroFilterAnd360BodyFacingClassification() {
        val filter = com.filmsim.studio.app.camera.OneEuroFilter3D(minCutoff = 1.6f, beta = 0.02f)
        val p0 = filter.filter(0.5f, 0.5f, 0.0f, 0.0)
        assertEquals(0.5f, p0.first, 0.001f)
        // Small jitter impulse should be damped smoothly
        val p1 = filter.filter(0.54f, 0.50f, -0.02f, 0.033)
        assertTrue("One Euro filter should damp jitter: ${p1.first}", p1.first in 0.501f..0.535f)

        // 360° Yaw & Facing checks
        val frontYaw = com.filmsim.studio.app.camera.Pose3DTracker.computeBodyYaw360(
            leftShoulder = com.filmsim.studio.app.data.Pose3DJoint(11, 0.62f, 0.4f, 0.0f, 0.95f),
            rightShoulder = com.filmsim.studio.app.data.Pose3DJoint(12, 0.38f, 0.4f, 0.0f, 0.95f),
            nose = com.filmsim.studio.app.data.Pose3DJoint(0, 0.50f, 0.25f, -0.15f, 0.95f),
            leftEar = null,
            rightEar = null
        )
        assertEquals(
            com.filmsim.studio.app.data.BodyFacing360.FRONT,
            com.filmsim.studio.app.camera.Pose3DTracker.classifyBodyFacing(frontYaw)
        )

        val backYaw = com.filmsim.studio.app.camera.Pose3DTracker.computeBodyYaw360(
            leftShoulder = com.filmsim.studio.app.data.Pose3DJoint(11, 0.38f, 0.4f, 0.0f, 0.95f),
            rightShoulder = com.filmsim.studio.app.data.Pose3DJoint(12, 0.62f, 0.4f, 0.0f, 0.95f),
            nose = com.filmsim.studio.app.data.Pose3DJoint(0, 0.50f, 0.25f, 0.12f, 0.60f),
            leftEar = null,
            rightEar = null
        )
        assertEquals(
            com.filmsim.studio.app.data.BodyFacing360.BACK,
            com.filmsim.studio.app.camera.Pose3DTracker.classifyBodyFacing(backYaw)
        )

        val sideYaw = com.filmsim.studio.app.camera.Pose3DTracker.computeBodyYaw360(
            leftShoulder = com.filmsim.studio.app.data.Pose3DJoint(11, 0.50f, 0.4f, 0.25f, 0.90f),
            rightShoulder = com.filmsim.studio.app.data.Pose3DJoint(12, 0.50f, 0.4f, -0.25f, 0.90f),
            nose = null,
            leftEar = null,
            rightEar = null
        )
        val sideFacing = com.filmsim.studio.app.camera.Pose3DTracker.classifyBodyFacing(sideYaw)
        assertTrue(
            "Expected SIDE_LEFT or SIDE_RIGHT for 90 deg yaw ($sideYaw), got $sideFacing",
            sideFacing == com.filmsim.studio.app.data.BodyFacing360.SIDE_LEFT ||
                sideFacing == com.filmsim.studio.app.data.BodyFacing360.SIDE_RIGHT
        )
    }

    @Test
    fun nikonShutterAudio_wavHeaderAndPeakNormalizedDualCurtain() {
        val mechPcm = com.filmsim.studio.app.camera.NikonShutterAudioEngine.synthesizeNikonShutterPcm(soft = false)
        val softPcm = com.filmsim.studio.app.camera.NikonShutterAudioEngine.synthesizeNikonShutterPcm(soft = true)

        // ~95ms @ 44.1kHz -> 4189 samples
        assertEquals(4189, mechPcm.size)
        assertTrue(softPcm.size > 3500)

        // Peak normalized to ~0.92 for Nikon Mech and ~0.48 for Soft (zero clipping)
        val mechPeak = mechPcm.maxOf { kotlin.math.abs(it.toInt()) }.toFloat() / Short.MAX_VALUE.toFloat()
        val softPeak = softPcm.maxOf { kotlin.math.abs(it.toInt()) }.toFloat() / Short.MAX_VALUE.toFloat()
        assertEquals(0.92f, mechPeak, 0.02f)
        assertEquals(0.48f, softPeak, 0.02f)

        // Two distinct curtain bursts: Curtain 1 (0..12ms) and Curtain 2 (24..36ms)
        val c1Samples = (44100 * 12) / 1000
        val c2Start = (44100 * 24) / 1000
        val c2End = (44100 * 36) / 1000
        val c1Peak = (0 until c1Samples).maxOf { kotlin.math.abs(mechPcm[it].toInt()) }
        val c2Peak = (c2Start until c2End).maxOf { kotlin.math.abs(mechPcm[it].toInt()) }
        assertTrue("Curtain 1 should have strong crisp transient ($c1Peak)", c1Peak > 18000)
        assertTrue("Curtain 2 (+24ms) should have strong crisp transient ($c2Peak)", c2Peak > 20000)

        // Verify exact 44-byte RIFF/WAVE header + payload
        val wav = com.filmsim.studio.app.camera.NikonShutterAudioEngine.encodePcm16MonoToWav(mechPcm, 44100)
        assertEquals(44 + mechPcm.size * 2, wav.size)
        val bb = java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(36 + mechPcm.size * 2, bb.getInt(4))
        assertEquals("WAVE", String(wav, 8, 4))
        assertEquals("fmt ", String(wav, 12, 4))
        assertEquals(16, bb.getInt(16))
        assertEquals(1.toShort(), bb.getShort(20)) // PCM
        assertEquals(1.toShort(), bb.getShort(22)) // Mono
        assertEquals(44100, bb.getInt(24))         // 44.1kHz
        assertEquals(88200, bb.getInt(28))         // ByteRate
        assertEquals(2.toShort(), bb.getShort(32)) // BlockAlign
        assertEquals(16.toShort(), bb.getShort(34)) // 16-bit
        assertEquals("data", String(wav, 36, 4))
        assertEquals(mechPcm.size * 2, bb.getInt(40))
    }

    @Test
    fun cameraLensManager_rogPhone5sDiscoversUltrawideAndExcludesMacro() {
        val imx686Main = com.filmsim.studio.app.camera.BackCameraProfile(
            cameraId = "0",
            minFocalLengthMm = 5.43f,
            megapixels = 16.0f,
            minFocusDistance = 10.0f, // PDAF
            supportsContinuousPictureAf = true,
            supportsContinuousVideoAf = true,
            supportsVideoStabilization = true,
            supportsOis = false,
            fpsRanges = listOf(15 to 30, 30 to 30, 30 to 60, 60 to 60)
        )
        val uw13Mp = com.filmsim.studio.app.camera.BackCameraProfile(
            cameraId = "2",
            minFocalLengthMm = 1.92f,
            megapixels = 13.0f,
            minFocusDistance = 0.0f, // Fixed Focus!
            supportsContinuousPictureAf = false,
            supportsContinuousVideoAf = false,
            supportsVideoStabilization = true,
            supportsOis = false,
            fpsRanges = listOf(15 to 30, 30 to 30)
        )
        val macro5Mp = com.filmsim.studio.app.camera.BackCameraProfile(
            cameraId = "3",
            minFocalLengthMm = 1.65f, // Even shorter focal length, MUST be excluded as Macro!
            megapixels = 5.0f,
            minFocusDistance = 20.0f,
            supportsContinuousPictureAf = false,
            supportsContinuousVideoAf = false,
            supportsVideoStabilization = false,
            supportsOis = false,
            fpsRanges = listOf(15 to 30, 30 to 30)
        )

        val discovery = com.filmsim.studio.app.camera.CameraLensManager.selectMainAndUltraWide(
            listOf(imx686Main, uw13Mp, macro5Mp)
        )
        assertEquals("0", discovery.mainCamera?.cameraId)
        assertTrue("Main IMX686 must support AF", discovery.mainCamera?.supportsAf == true)
        assertEquals("2", discovery.ultraWideCamera?.cameraId)
        assertTrue("13MP Ultrawide must be detected as Fixed Focus", discovery.ultraWideCamera?.supportsAf == false)
        assertTrue(
            "5MP Macro must be classified as macro and excluded",
            com.filmsim.studio.app.camera.CameraLensManager.isMacroLens(macro5Mp, 3)
        )

        // Safe FPS selection per camera ID
        val mainVideoFps = com.filmsim.studio.app.camera.CameraLensManager.chooseSafeFpsPair(
            imx686Main.fpsRanges, isVideoMode = true, isUltraWide = false
        )
        assertEquals(60 to 60, mainVideoFps)

        val uwVideoFps = com.filmsim.studio.app.camera.CameraLensManager.chooseSafeFpsPair(
            uw13Mp.fpsRanges, isVideoMode = true, isUltraWide = true
        )
        assertEquals(30 to 30, uwVideoFps)
    }

    @Test
    fun cameraLensManager_coverCropTapMappingMatchesViewports() {
        // Center tap always maps to exact (0.5, 0.5)
        val (cx, cy) = com.filmsim.studio.app.camera.CameraLensManager.mapViewTapToSensorNormalized(
            tapX = 500f, tapY = 200f, viewW = 1000f, viewH = 400f,
            bufW = 1920, bufH = 1080, sensorToDisplayDegrees = 0
        )
        assertEquals(0.5f, cx, 0.001f)
        assertEquals(0.5f, cy, 0.001f)

        // XPAN (65:24 = 2.708) wider than 16:9 (1.778) -> top edge (y=0) maps inside cropped sensor vertical band
        val (xpanU, xpanV) = com.filmsim.studio.app.camera.CameraLensManager.mapViewTapToSensorNormalized(
            tapX = 1000f, tapY = 0f, viewW = 1000f, viewH = 369.23f,
            bufW = 1920, bufH = 1080, sensorToDisplayDegrees = 0
        )
        assertEquals(1.0f, xpanU, 0.01f)
        assertTrue("XPAN top edge should map inside sensor Y band (~0.17): $xpanV", xpanV in 0.14f..0.22f)

        // X Half (2:3 = 0.667) narrower than 16:9 (1.778) -> left edge (x=0) maps inside cropped sensor X band
        val (xhalfU, xhalfV) = com.filmsim.studio.app.camera.CameraLensManager.mapViewTapToSensorNormalized(
            tapX = 0f, tapY = 600f, viewW = 400f, viewH = 600f,
            bufW = 1920, bufH = 1080, sensorToDisplayDegrees = 0
        )
        assertEquals(1.0f, xhalfV, 0.01f)
        assertTrue("X Half left edge should map inside sensor X band (~0.31): $xhalfU", xhalfU in 0.28f..0.35f)
    }
}


