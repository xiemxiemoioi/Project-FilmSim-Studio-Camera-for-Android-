package com.filmsim.studio.app.gl

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class LutFileFormat(val badge: String, val extensions: Set<String>) {
    NIKON_NP3("NIKON NP3", setOf("np3", "ncp", "ncc")),
    CUBE_3D("3D .CUBE", setOf("cube")),
    CUBE_1D("1D .CUBE", setOf("cube")),
    AUTODESK_3DL("3D .3DL", setOf("3dl")),
    ADOBE_LOOK("ADOBE .LOOK", setOf("look")),
    CINESPACE_CSP("CINE .CSP", setOf("csp")),
    PANASONIC_VLT("LUMIX .VLT", setOf("vlt")),
    GENERIC_LUT("LUT", setOf("lut", "mga")),
    LIGHTROOM_XMP("LR .XMP", setOf("xmp")),
    HALD_IMAGE("HALD PNG", setOf("png", "jpg", "jpeg", "webp", "bmp"))
}

data class ParsedLutBundle(
    val lutData: CubeLutData,
    val format: LutFileFormat
)

/**
 * Universal Multi-Format Color LUT & Recipe Parser -> Unified 3D GL_TEXTURE_3D CubeLutData.
 *
 * Supported formats:
 * - Nikon Flexible Color / Creative Picture Control (.np3, .ncp, .ncc)
 * - Adobe / Iridas 3D & 1D LUT (.cube)
 * - Autodesk Lustre / Flame (.3dl) [10-bit / 12-bit / 16-bit / float, auto B-fastest reorder]
 * - Adobe SpeedGrade / Lumetri (.look) [XML ASCII & Base64 float32]
 * - Rising Sun / CineSpace (.csp) [1D pre-LUT + 3D cube]
 * - Panasonic Varicam / Lumix (.vlt)
 * - Pandora / Iridas / Legacy (.lut, .mga)
 * - Adobe Lightroom / Camera Raw presets (.xmp)
 * - Hald CLUT, 512x512 8x8 GPUImage Grid & Horizontal Strip LUT images (.png, .jpg, .webp, .bmp)
 */
object UniversalLutParser {

    val SUPPORTED_EXTENSIONS: Set<String> = setOf(
        "np3", "ncp", "ncc",
        "cube", "3dl", "look", "csp", "vlt", "lut", "mga", "xmp",
        "png", "jpg", "jpeg", "webp", "bmp"
    )

    fun isSupportedExtension(ext: String): Boolean = ext.lowercase() in SUPPORTED_EXTENSIONS

    fun parseFile(file: File): Result<ParsedLutBundle> = runCatching {
        val bytes = file.readBytes()
        parseBytes(bytes, file.name).getOrThrow()
    }

    fun parseBytes(rawBytes: ByteArray, fileName: String): Result<ParsedLutBundle> = runCatching {
        require(rawBytes.isNotEmpty()) { "Empty LUT file" }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val fallbackTitle = fileName.substringBeforeLast('.').ifBlank { "Custom LUT" }

        // Magic-byte sniffing + extension dispatch
        when {
            ext in setOf("np3", "ncp", "ncc") || isNikonBinaryHeader(rawBytes) ->
                parseNikonNp3(rawBytes, fallbackTitle)

            ext in setOf("png", "jpg", "jpeg", "webp", "bmp") || isImageHeader(rawBytes) ->
                parseImageLut(rawBytes, fallbackTitle)

            ext == "3dl" -> parse3dl(rawBytes, fallbackTitle)
            ext == "look" -> parseAdobeLook(rawBytes, fallbackTitle)
            ext == "csp" -> parseCineSpaceCsp(rawBytes, fallbackTitle)
            ext == "vlt" -> parseCubeOrVlt(rawBytes, fallbackTitle, LutFileFormat.PANASONIC_VLT)
            ext == "xmp" -> parseLightroomXmp(rawBytes, fallbackTitle)
            ext in setOf("lut", "mga") -> parseGenericLut(rawBytes, fallbackTitle)
            ext == "cube" -> parseCubeOrVlt(rawBytes, fallbackTitle, LutFileFormat.CUBE_3D)
            else -> {
                // Auto-detect text formats if extension was stripped by cloud storage providers
                val head = String(rawBytes, 0, min(rawBytes.size, 512), StandardCharsets.UTF_8)
                when {
                    head.contains("CSPLUTV100", ignoreCase = true) -> parseCineSpaceCsp(rawBytes, fallbackTitle)
                    head.contains("<look", ignoreCase = true) || head.contains("<LUT", ignoreCase = true) ->
                        parseAdobeLook(rawBytes, fallbackTitle)
                    head.contains("x:xmpmeta", ignoreCase = true) || head.contains("crs:", ignoreCase = true) ->
                        parseLightroomXmp(rawBytes, fallbackTitle)
                    head.contains("LUT_3D_SIZE", ignoreCase = true) || head.contains("LUT_1D_SIZE", ignoreCase = true) ->
                        parseCubeOrVlt(rawBytes, fallbackTitle, LutFileFormat.CUBE_3D)
                    else -> parse3dl(rawBytes, fallbackTitle)
                }
            }
        }
    }

    private fun isNikonBinaryHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 16) return false
        val magic3 = String(bytes, 0, 3, StandardCharsets.US_ASCII)
        if (magic3 == "NP3" || magic3 == "NP2" || magic3 == "NCP" || magic3 == "NCC") return true
        // Some Nikon NX Studio / Imaging Cloud NP3 exports place markers within the first 64 bytes
        val head = String(bytes, 0, min(bytes.size, 64), StandardCharsets.ISO_8859_1)
        if (head.contains("NP3") || head.contains("NP2") || head.contains("NCP") || head.contains("NCC")) {
            return true
        }
        return (head.contains("0310") || head.contains("0300")) &&
            (bytes.size in 320..4096) &&
            hasFlexible0310Structure(bytes)
    }

    private fun isImageHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val isPng = b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47
        val isJpg = b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF
        val isWebp = b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46
        val isBmp = b0 == 0x42 && b1 == 0x4D
        return isPng || isJpg || isWebp || isBmp
    }

    // =========================================================================
    // 1. NIKON FLEXIBLE COLOR / PICTURE CONTROL (.NP3 / .NCP / .NCC) PARSER
    // =========================================================================
    // Supports:
    // - Nikon Flexible Color NP3 (v0310): Color Grading -> Global Saturation ->
    //   8-band Color Blender -> Custom Tone Curve (exact Nikon Z6III/Zf/Z8/NX Studio order)
    // - Nikon Standard / Creative NP3 (v0300) & Legacy NCP/NP2 (v0100/v0200):
    //   Base Picture Control character + Contrast/Brightness/Saturation/Hue + 257x uint16 UDC curve
    // - Anti-fog optical tone science:
    //   * Brightness uses zero/white-anchored midtone gamma (NEVER additive black lift)
    //   * Contrast uses zero/white-anchored S-curve (NEVER linear pivot lift that turns black to gray)
    //   * Unset (0xFF) & zero-padded bytes strictly ignored
    private data class NikonBaseProfile(
        val contrast: Float = 0f,
        val saturation: Float = 0f,
        val warmth: Float = 0f,
        val shadowCrush: Float = 0f,
        val highlightRolloff: Float = 0f,
        val isMono: Boolean = false,
        val monoToning: String = ""
    )

    private data class NikonGradingZone(
        val hueDeg: Float,
        val chroma: Float,
        val brightness: Float
    )

    private data class NikonColorGrading(
        val shadows: NikonGradingZone,
        val midtones: NikonGradingZone,
        val highlights: NikonGradingZone,
        val blending: Float, // 0..1 (default 0.5)
        val balance: Float   // -1..1 (default 0.0)
    )

    private fun parseNikonNp3(bytes: ByteArray, fallbackTitle: String): ParsedLutBundle {
        require(bytes.size >= 32) { "Nikon NP3/NCP file too small" }

        val embeddedName = extractNikonProfileName(bytes)
        val title = embeddedName.ifBlank { fallbackTitle }
        val headAscii = String(bytes, 0, min(bytes.size, 96), StandardCharsets.ISO_8859_1)
        val isFlexible0310 = headAscii.contains("0310") ||
            (headAscii.contains("NP3") && bytes.size >= 384 && hasFlexible0310Structure(bytes))
        val isNp3 = headAscii.contains("NP3") || isFlexible0310

        // 1. Detect base Nikon Picture Control character (Standard/Vivid/Neutral/Flat/Monochrome/Creative)
        val baseProfile = detectNikonBaseProfile(bytes, title, headAscii)

        // 2. Parse global adjustments depending on verified binary version
        var contrastAdj = baseProfile.contrast
        var brightnessAdj = 0f
        var saturationAdj = baseProfile.saturation
        var hueAdj = 0f
        var clarityAdj = 0f
        var colorBlender: FloatArray? = null
        var colorGrading: NikonColorGrading? = null
        var toningMode = baseProfile.monoToning
        var isMono = baseProfile.isMono

        if (isFlexible0310) {
            // Flexible Color NP3 (version 0310) verified offsets:
            // 0x0092: Clarity (0x80 neutral, +-100)
            // 0x0142 (322): Global Saturation (128 + value, -100..+100)
            // 0x0150 (336): 8-band Color Blender (R,O,Y,G,C,B,P,M x Hue/Chroma/Brightness)
            // 0x0178..0x0182: 3-Way Color Grading (Highlights/Midtones/Shadows + Blending/Balance)
            val clarityRaw = readOffset128Byte(bytes, 0x0092)
            if (clarityRaw != null) {
                clarityAdj = (clarityRaw / 100f).coerceIn(-0.40f, 0.40f)
            }

            // Optional contrast/brightness in 0310 header (only if non-zero & clearly active)
            val contrastRaw = readOffset128Byte(bytes, 0x005A)
            if (contrastRaw != null && abs(contrastRaw) <= 60) {
                contrastAdj = (contrastAdj + contrastRaw / 100f * 0.45f).coerceIn(-0.50f, 0.65f)
            }
            val brightRaw = readOffset128Byte(bytes, 0x005B)
            if (brightRaw != null && abs(brightRaw) <= 60) {
                brightnessAdj = (brightRaw / 100f * 0.35f).coerceIn(-0.40f, 0.40f)
            }

            val sat0310 = readOffset128Byte(bytes, 0x0142)
            if (sat0310 != null) {
                saturationAdj = (saturationAdj + sat0310 / 100f * 0.85f).coerceIn(-0.95f, 0.95f)
            }

            colorBlender = extractFlexible0310ColorBlender(bytes)
            colorGrading = extractFlexible0310ColorGrading(bytes)
        } else {
            // Standard NP3 (0300) / NP2 (0200) / Legacy NCP (0100)
            val paramOff = detectStandardNikonParamOffset(bytes, isNp3)
            if (paramOff != null) {
                // Standard Nikon Picture Control slider block:
                // [0]=QuickSharp, [1]=Sharpening, [2]=MidRange/Clarity, [3]=Contrast, [4]=Brightness, [5]=Saturation, [6]=Hue
                val cRaw = readOffset128Byte(bytes, paramOff + 3)
                val bRaw = readOffset128Byte(bytes, paramOff + 4)
                val sRaw = readOffset128Byte(bytes, paramOff + 5)
                val hRaw = readOffset128Byte(bytes, paramOff + 6)
                if (cRaw != null && abs(cRaw) <= 36) {
                    contrastAdj = (contrastAdj + cRaw * 0.015f).coerceIn(-0.45f, 0.65f)
                }
                if (bRaw != null && abs(bRaw) <= 36) {
                    brightnessAdj = (bRaw * 0.014f).coerceIn(-0.40f, 0.40f)
                }
                if (sRaw != null && abs(sRaw) <= 36) {
                    saturationAdj = (saturationAdj + sRaw * 0.022f).coerceIn(-0.95f, 0.95f)
                }
                if (hRaw != null && abs(hRaw) <= 36) {
                    hueAdj = (hRaw * 0.004f).coerceIn(-0.12f, 0.12f)
                }
            }
        }

        // 3. Extract Custom Tone Curve with strict anti-false-positive validation
        //    Supports: 257x uint16 UDC LUT (0..32767 / 0..65535 BE & LE),
        //              0310 Flexible curve block (0x0245..0x0343),
        //              and strictly validated spline control points.
        val curveLut = extractValidatedNikonToneCurve(bytes, isFlexible0310)

        // 4. Monochrome / Toning detection
        val lowerTitle = title.lowercase()
        if (!isMono) {
            isMono = lowerTitle.contains("mono") || lowerTitle.contains("b&w") ||
                lowerTitle.contains("b_w") || lowerTitle.contains("bw ") ||
                lowerTitle.endsWith(" bw") || lowerTitle.contains("graphite") ||
                lowerTitle.contains("carbon") || lowerTitle.contains("charcoal") ||
                lowerTitle.contains("noir") || lowerTitle.contains("acros")
        }
        if (toningMode.isEmpty()) {
            toningMode = when {
                lowerTitle.contains("sepia") -> "sepia"
                lowerTitle.contains("cyan") || lowerTitle.contains("blue") -> "cyan"
                lowerTitle.contains("warm") -> "warm"
                else -> ""
            }
        }

        // 5. Bake complete Nikon NP3 recipe into a crisp 33x33x33 3D LUT
        //    Processing stage order mirrors Nikon Z Flexible Color engine:
        //    Color Grading -> Global Saturation -> 8-band Color Blender -> Custom Tone Curve -> Contrast/Gamma
        val lutSize = 33
        val rgba = bake3DLut(lutSize) { r0, g0, b0 ->
            var r = r0
            var g = g0
            var b = b0

            // Stage A: Subtle Nikon base warmth / channel matrix (if base profile implies warm/cool character)
            if (abs(baseProfile.warmth) > 0.001f) {
                r = (r * (1f + baseProfile.warmth * 0.08f)).coerceIn(0f, 1f)
                b = (b * (1f - baseProfile.warmth * 0.08f)).coerceIn(0f, 1f)
            }

            // Stage B: 3-Way Color Grading (Shadows / Midtones / Highlights)
            // Luma-anchored so pure black (0,0,0) and pure white (1,1,1) NEVER fog up!
            if (colorGrading != null) {
                val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
                val pivot = (0.5f + colorGrading.balance * 0.25f).coerceIn(0.22f, 0.78f)
                val blendWidth = 0.22f + colorGrading.blending * 0.35f

                // Anchor fade at exact black & white endpoints to prevent milky shadow veil
                val blackAnchor = smoothstep(0.0f, 0.06f, luma)
                val whiteAnchor = 1f - smoothstep(0.94f, 1.0f, luma)

                val wSh = (1f - smoothstep(pivot - blendWidth, pivot + blendWidth * 0.5f, luma)) * blackAnchor
                val wHi = smoothstep(pivot - blendWidth * 0.5f, pivot + blendWidth, luma) * whiteAnchor
                val wMid = (1f - wSh - wHi).coerceIn(0f, 1f) * blackAnchor * whiteAnchor

                val shTint = gradingZoneRgbDelta(colorGrading.shadows)
                val midTint = gradingZoneRgbDelta(colorGrading.midtones)
                val hiTint = gradingZoneRgbDelta(colorGrading.highlights)

                val shBright = colorGrading.shadows.brightness * 0.14f
                val midBright = colorGrading.midtones.brightness * 0.14f
                val hiBright = colorGrading.highlights.brightness * 0.14f
                val brightFactor = (1f + wSh * shBright + wMid * midBright + wHi * hiBright).coerceIn(0.65f, 1.35f)

                r = ((r + wSh * shTint[0] + wMid * midTint[0] + wHi * hiTint[0]) * brightFactor).coerceIn(0f, 1f)
                g = ((g + wSh * shTint[1] + wMid * midTint[1] + wHi * hiTint[1]) * brightFactor).coerceIn(0f, 1f)
                b = ((b + wSh * shTint[2] + wMid * midTint[2] + wHi * hiTint[2]) * brightFactor).coerceIn(0f, 1f)
            }

            // Stage C: Global Saturation & Hue + 8-band Flexible Color Blender
            if (colorBlender != null || abs(saturationAdj) > 0.002f || abs(hueAdj) > 0.001f) {
                val hsl = rgbToHsl(r, g, b)
                var h = hsl[0]
                var s = hsl[1]
                var l = hsl[2]

                if (colorBlender != null && s > 0.015f) {
                    // 8 Nikon Flexible Color hue centers: R(0), O(30), Y(60), G(120), C(180), B(230), P(275), M(320)
                    val centers = floatArrayOf(0f, 0.083f, 0.167f, 0.333f, 0.50f, 0.639f, 0.764f, 0.889f)
                    val chromaGate = smoothstep(0.02f, 0.16f, s)
                    var dH = 0f
                    var dS = 0f
                    var dL = 0f
                    for (band in 0 until 8) {
                        val w = hueBandWeight(h, centers[band], 0.105f) * chromaGate
                        dH += w * colorBlender[band * 3]
                        dS += w * colorBlender[band * 3 + 1]
                        dL += w * colorBlender[band * 3 + 2]
                    }
                    h = wrap01(h + dH + hueAdj)
                    s = (s * (1f + saturationAdj + dS)).coerceIn(0f, 1f)
                    // Scale lightness shift by l*(1-l) so blacks & whites stay anchored with zero haze
                    val lumaEnv = (4f * l * (1f - l)).coerceIn(0f, 1f)
                    l = (l + dL * 0.22f * lumaEnv).coerceIn(0f, 1f)
                } else {
                    h = wrap01(h + hueAdj)
                    s = (s * (1f + saturationAdj)).coerceIn(0f, 1f)
                }

                val rgb = hslToRgb(h, s, l)
                r = rgb[0]
                g = rgb[1]
                b = rgb[2]
            }

            // Stage D: Validated Nikon Custom Tone Curve
            if (curveLut != null) {
                r = sampleCurve1D(curveLut, r)
                g = sampleCurve1D(curveLut, g)
                b = sampleCurve1D(curveLut, b)
            }

            // Stage E: Zero-Fog Optical Brightness (midtone gamma) & S-Curve Contrast + Clarity
            val totalContrast = (contrastAdj + clarityAdj * 0.35f).coerceIn(-0.50f, 0.75f)
            if (abs(totalContrast) > 0.002f) {
                r = applyZeroAnchoredContrast(r, totalContrast)
                g = applyZeroAnchoredContrast(g, totalContrast)
                b = applyZeroAnchoredContrast(b, totalContrast)
            }
            if (abs(brightnessAdj) > 0.002f) {
                val gammaExp = 2f.pow(-brightnessAdj)
                r = r.coerceIn(0f, 1f).pow(gammaExp)
                g = g.coerceIn(0f, 1f).pow(gammaExp)
                b = b.coerceIn(0f, 1f).pow(gammaExp)
            }
            if (baseProfile.shadowCrush > 0.001f) {
                val crushExp = 1f + baseProfile.shadowCrush * 0.28f
                r = r.pow(crushExp)
                g = g.pow(crushExp)
                b = b.pow(crushExp)
            }
            if (baseProfile.highlightRolloff > 0.001f) {
                val roll = baseProfile.highlightRolloff * 0.12f
                r = r - roll * r * r * (1f - r)
                g = g - roll * g * g * (1f - g)
                b = b - roll * b * b * (1f - b)
            }

            // Stage F: Monochrome & Nikon Toning
            if (isMono) {
                val bw = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
                when (toningMode) {
                    "sepia" -> {
                        val env = smoothstep(0.0f, 0.15f, bw)
                        r = (bw * 1.07f + 0.015f * env).coerceIn(0f, 1f)
                        g = (bw * 0.97f).coerceIn(0f, 1f)
                        b = (bw * 0.82f).coerceIn(0f, 1f)
                    }
                    "cyan" -> {
                        val env = smoothstep(0.0f, 0.15f, bw)
                        r = (bw * 0.86f).coerceIn(0f, 1f)
                        g = (bw * 0.98f).coerceIn(0f, 1f)
                        b = (bw * 1.10f + 0.012f * env).coerceIn(0f, 1f)
                    }
                    "warm" -> {
                        r = (bw * 1.04f).coerceIn(0f, 1f)
                        g = (bw * 0.99f).coerceIn(0f, 1f)
                        b = (bw * 0.90f).coerceIn(0f, 1f)
                    }
                    else -> {
                        r = bw; g = bw; b = bw
                    }
                }
            }

            floatArrayOf(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
        }

        return ParsedLutBundle(
            lutData = CubeLutData(
                title = title,
                size = lutSize,
                domainMin = floatArrayOf(0f, 0f, 0f),
                domainMax = floatArrayOf(1f, 1f, 1f),
                rgbaBuffer = rgba
            ),
            format = LutFileFormat.NIKON_NP3
        )
    }

    /**
     * Zero-anchored optical S-curve contrast:
     * Strictly maps 0.0 -> 0.0, 0.5 -> 0.5, and 1.0 -> 1.0 so blacks NEVER lift into gray fog
     * and whites NEVER drop into muddy gray — even when contrast is negative.
     */
    private fun applyZeroAnchoredContrast(xIn: Float, contrastDelta: Float): Float {
        val x = xIn.coerceIn(0f, 1f)
        val p = 2f.pow(contrastDelta.coerceIn(-0.75f, 1.0f))
        return if (x < 0.5f) {
            0.5f * (2f * x).pow(p)
        } else {
            1f - 0.5f * (2f * (1f - x)).pow(p)
        }
    }

    /**
     * Reads a Nikon offset-128 signed parameter byte (128 = neutral 0).
     * Returns null for unset (0xFF), zero-padding (0x00), or out-of-range bytes.
     */
    private fun readOffset128Byte(bytes: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset >= bytes.size) return null
        val raw = bytes[offset].toInt() and 0xFF
        if (raw == 0xFF || raw == 0x00) return null
        val signed = raw - 128
        if (signed !in -100..100) return null
        return signed
    }

    private fun hasFlexible0310Structure(bytes: ByteArray): Boolean {
        if (bytes.size < 384) return false
        // In Nikon Flexible Color 0310, 0x0142 (global saturation) and 0x0150..0x0167 (24-byte blender)
        // contain 0x80 (neutral) or 0x1C..0xE4 (128 +- 100) values, not ASCII text.
        var validCount = 0
        for (i in 0 until 24) {
            val v = bytes[0x0150 + i].toInt() and 0xFF
            if (v in 28..228 || v == 0xFF) validCount++
        }
        return validCount >= 18
    }

    private fun detectNikonBaseProfile(bytes: ByteArray, title: String, headAscii: String): NikonBaseProfile {
        val combined = (title + " " + headAscii).lowercase()
        return when {
            combined.contains("vivid") || combined.contains("pop") ->
                NikonBaseProfile(contrast = 0.14f, saturation = 0.24f, shadowCrush = 0.08f)
            combined.contains("landscape") ->
                NikonBaseProfile(contrast = 0.12f, saturation = 0.18f)
            combined.contains("rich tone") || combined.contains("portrait") ->
                NikonBaseProfile(contrast = -0.04f, saturation = 0.06f, warmth = 0.18f, highlightRolloff = 0.25f)
            combined.contains("neutral") ->
                NikonBaseProfile(contrast = -0.05f, saturation = -0.06f)
            combined.contains("flat") ->
                NikonBaseProfile(contrast = -0.10f, saturation = -0.08f, highlightRolloff = 0.20f)
            combined.contains("dramatic") || combined.contains("somber") ->
                NikonBaseProfile(contrast = 0.22f, saturation = -0.18f, shadowCrush = 0.18f)
            combined.contains("denim") ->
                NikonBaseProfile(contrast = 0.10f, saturation = -0.10f, warmth = -0.25f)
            combined.contains("morning") || combined.contains("sunday") || combined.contains("dream") ->
                NikonBaseProfile(contrast = -0.05f, saturation = 0.08f, warmth = 0.22f, highlightRolloff = 0.25f)
            combined.contains("sepia") ->
                NikonBaseProfile(contrast = 0.08f, isMono = true, monoToning = "sepia")
            combined.contains("graphite") || combined.contains("charcoal") || combined.contains("carbon") ->
                NikonBaseProfile(contrast = 0.24f, shadowCrush = 0.16f, isMono = true)
            combined.contains("monochrome") || combined.contains("deep tone mono") ->
                NikonBaseProfile(contrast = 0.14f, isMono = true)
            else -> NikonBaseProfile() // Flexible Color / Standard neutral base (preserves crisp black/white)
        }
    }

    private fun extractNikonProfileName(bytes: ByteArray): String {
        // Nikon Picture Control files store the ASCII profile name (up to 19 chars) at known offsets
        val candidates = listOf(0x14, 0x18, 0x1C, 0x20, 0x24, 0x2C, 0x30)
        for (start in candidates) {
            if (start >= bytes.size) continue
            val sb = StringBuilder()
            var i = start
            while (i < min(bytes.size, start + 32)) {
                val c = bytes[i].toInt() and 0xFF
                if (c == 0) break
                if (c in 0x20..0x7E) sb.append(c.toChar()) else {
                    sb.clear()
                    break
                }
                i++
            }
            val candidate = sb.toString().trim()
            if (candidate.length >= 3 &&
                !candidate.startsWith("NP") &&
                !candidate.startsWith("NC") &&
                !candidate.all { it.isDigit() }
            ) {
                return candidate
            }
        }
        return ""
    }

    private fun detectStandardNikonParamOffset(bytes: ByteArray, isNp3: Boolean): Int? {
        // Look for a real Nikon Picture Control slider block anchored by neutral 0x80 bytes
        // Require at least 4 bytes strictly equal to 0x80 OR within +-20 of 0x80 (and zero ASCII text)
        val startSearch = if (isNp3) 0x44 else 0x38
        val endSearch = min(bytes.size - 8, 0x90)
        for (off in startSearch..endSearch) {
            var exactNeutral = 0
            var validSliders = 0
            for (k in 0..6) {
                val v = bytes[off + k].toInt() and 0xFF
                if (v == 0x80) exactNeutral++
                if (v in 0x60..0xA0 || v == 0xFF) validSliders++
            }
            if (validSliders == 7 && exactNeutral >= 2) {
                return off
            }
        }
        return null
    }

    private fun extractFlexible0310ColorBlender(bytes: ByteArray): FloatArray? {
        val base = 0x0150
        if (bytes.size < base + 24) return null

        // Verify the 24-byte block has valid offset-128 Flexible Color values (not random/zero padding)
        var nonZero = false
        var invalidCount = 0
        val result = FloatArray(24)
        for (i in 0 until 24) {
            val raw = bytes[base + i].toInt() and 0xFF
            if (raw == 0xFF || raw == 0x80) continue
            if (raw == 0x00) {
                invalidCount++
                continue
            }
            val signed = raw - 128
            if (signed !in -100..100) {
                invalidCount++
                continue
            }
            val norm = signed / 100f
            val axis = i % 3
            result[i] = when (axis) {
                0 -> norm * 0.11f // Hue shift (up to ~+-40 deg)
                1 -> norm * 0.65f // Chroma / Saturation shift
                else -> norm * 0.45f // Brightness shift
            }
            nonZero = true
        }
        if (invalidCount > 6 || !nonZero) return null
        return result
    }

    private fun extractFlexible0310ColorGrading(bytes: ByteArray): NikonColorGrading? {
        // Flexible Color 0310 Color Grading layout around 0x0170..0x0184:
        // Highlights / Midtones / Shadows each have Hue (uint16 LE degrees 0..360), Chroma (offset-128), Brightness (offset-128)
        // Plus Global Blending (0x0180) and Global Balance (0x0182)
        if (bytes.size < 0x0184) return null

        fun readUint16Le(off: Int): Int {
            if (off + 1 >= bytes.size) return 0xFFFF
            return (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)
        }

        fun parseZone(hueOff: Int, chromaOff: Int, brightOff: Int): NikonGradingZone {
            val hueRaw = readUint16Le(hueOff)
            val hueDeg = if (hueRaw in 0..360) hueRaw.toFloat() else 0f
            val chromaRaw = readOffset128Byte(bytes, chromaOff) ?: 0
            val brightRaw = readOffset128Byte(bytes, brightOff) ?: 0
            val chroma = if (hueRaw in 0..360) (chromaRaw.coerceIn(0, 100) / 100f) else 0f
            val bright = (brightRaw / 100f).coerceIn(-1f, 1f)
            return NikonGradingZone(hueDeg, chroma, bright)
        }

        // Standard 0310 grading triplets (Shadows at 0x016C, Midtones at 0x0172, Highlights at 0x0178)
        val shadows = parseZone(0x016C, 0x016E, 0x016F)
        val midtones = parseZone(0x0172, 0x0174, 0x0175)
        val highlights = parseZone(0x0178, 0x017A, 0x017B)

        val hasAny = shadows.chroma > 0.01f || abs(shadows.brightness) > 0.01f ||
            midtones.chroma > 0.01f || abs(midtones.brightness) > 0.01f ||
            highlights.chroma > 0.01f || abs(highlights.brightness) > 0.01f
        if (!hasAny) return null

        val blendingRaw = bytes[0x0180].toInt() and 0xFF
        val blending = if (blendingRaw in 0..100) blendingRaw / 100f else 0.5f
        val balanceRaw = readOffset128Byte(bytes, 0x0182) ?: 0
        val balance = (balanceRaw / 100f).coerceIn(-1f, 1f)

        return NikonColorGrading(shadows, midtones, highlights, blending, balance)
    }

    private fun gradingZoneRgbDelta(zone: NikonGradingZone): FloatArray {
        if (zone.chroma < 0.01f) return floatArrayOf(0f, 0f, 0f)
        val hue01 = wrap01(zone.hueDeg / 360f)
        val tintRgb = hslToRgb(hue01, 0.90f, 0.5f)
        // Zero-mean RGB offset so adding tint shifts hue/chroma cleanly without washing out luma
        val mean = (tintRgb[0] + tintRgb[1] + tintRgb[2]) / 3f
        val strength = zone.chroma * 0.24f
        return floatArrayOf(
            (tintRgb[0] - mean) * strength,
            (tintRgb[1] - mean) * strength,
            (tintRgb[2] - mean) * strength
        )
    }

    /**
     * Strictly validated Nikon tone curve extractor.
     * Prevents false-positive matches on random header bytes (which previously caused gray fog).
     */
    private fun extractValidatedNikonToneCurve(bytes: ByteArray, isFlexible0310: Boolean): FloatArray? {
        // 1. Check for authentic Nikon 257-entry uint16 UDC LUT (514 bytes, 0..32767 or 0..65535)
        //    Used in Nikon .NCP (638 bytes: 64-byte header + 514-byte LUT + trailer) & full NP3 exports
        extractNikonUdc257Curve(bytes)?.let { return it }

        // 2. Check Flexible Color 0310 Custom Tone Curve block at verified offset 0x0245..0x0343
        if (isFlexible0310 && bytes.size >= 0x0345) {
            extractByteCurve256At(bytes, 0x0245)?.let { return it }
        }

        // 3. Check for a strictly validated 256-byte monotonic curve table (step-aligned, low noise, anchored endpoints)
        if (bytes.size >= 400) {
            var pos = 0x100
            while (pos + 256 <= bytes.size) {
                extractByteCurve256At(bytes, pos)?.let { return it }
                pos += 4
            }
        }

        // 4. Check for Nikon custom spline control points ONLY with >= 3 points & strict monotonic sanity
        //    (Never match 2 random header bytes!)
        val minOff = if (isFlexible0310) 0x0184 else 0x0064
        var off = minOff
        while (off + 8 < bytes.size) {
            val count = bytes[off].toInt() and 0xFF
            if (count in 3..20 && off + 1 + count * 2 <= bytes.size) {
                val xs = FloatArray(count)
                val ys = FloatArray(count)
                var valid = true
                for (i in 0 until count) {
                    val x = (bytes[off + 1 + i * 2].toInt() and 0xFF) / 255f
                    val y = (bytes[off + 2 + i * 2].toInt() and 0xFF) / 255f
                    if (i > 0 && (x <= xs[i - 1] + 0.02f || y < ys[i - 1] - 0.03f)) {
                        valid = false
                        break
                    }
                    xs[i] = x
                    ys[i] = y
                }
                // Strict endpoint & curve realism checks to block false-positive foggy lines
                if (valid &&
                    xs.first() <= 0.02f &&
                    xs.last() >= 0.98f &&
                    ys.first() <= 0.14f &&
                    ys.last() >= 0.86f &&
                    (ys.last() - ys.first()) >= 0.72f
                ) {
                    val curve = buildMonotoneCurve256(xs, ys)
                    if (!isIdentityCurve(curve)) return curve
                }
            }
            off++
        }

        return null
    }

    private fun extractNikonUdc257Curve(bytes: ByteArray): FloatArray? {
        if (bytes.size < 514 + 32) return null
        val candidateOffsets = buildList {
            // Known Nikon .NCP / .NP3 UDC table offsets first
            if (bytes.size == 638) add(0x40)
            if (bytes.size >= 0x40 + 514) add(0x40)
            if (bytes.size >= 0x48 + 514) add(0x48)
            if (bytes.size >= 0x80 + 514) add(0x80)
            if (bytes.size >= 0x100 + 514) add(0x100)
            if (bytes.size >= 0x245 + 514) add(0x245)
            // Tail-aligned 257*2 UDC block
            val tailStart = bytes.size - 514
            if (tailStart >= 0x40 && tailStart !in this) add(tailStart)
            if (tailStart - 4 >= 0x40 && (tailStart - 4) !in this) add(tailStart - 4)
        }

        for (bigEndian in listOf(true, false)) {
            for (off in candidateOffsets) {
                if (off < 0 || off + 514 > bytes.size) continue
                val vals = IntArray(257)
                var maxVal = 0
                var nonDec = true
                for (i in 0 until 257) {
                    val b0 = bytes[off + i * 2].toInt() and 0xFF
                    val b1 = bytes[off + i * 2 + 1].toInt() and 0xFF
                    val v = if (bigEndian) (b0 shl 8) or b1 else (b1 shl 8) or b0
                    vals[i] = v
                    if (v > maxVal) maxVal = v
                    if (i > 0 && v + 64 < vals[i - 1]) {
                        nonDec = false
                        break
                    }
                }
                if (!nonDec) continue
                // Nikon UDC scale is 15-bit (0..32767) or 16-bit (0..65535)
                val denom = when {
                    maxVal in 28000..32768 -> 32767f
                    maxVal in 56000..65535 -> 65535f
                    else -> continue
                }
                val first = vals[0] / denom
                val mid = vals[128] / denom
                val last = vals[256] / denom
                if (first <= 0.14f && last >= 0.86f && mid in 0.20f..0.85f && last > mid && mid > first) {
                    val out = FloatArray(256) { i -> (vals[i] / denom).coerceIn(0f, 1f) }
                    out[255] = last.coerceIn(0f, 1f)
                    if (!isIdentityCurve(out)) return out
                }
            }
        }
        return null
    }

    private fun extractByteCurve256At(bytes: ByteArray, pos: Int): FloatArray? {
        if (pos < 0 || pos + 256 > bytes.size) return null
        val first = bytes[pos].toInt() and 0xFF
        val q1 = bytes[pos + 64].toInt() and 0xFF
        val mid = bytes[pos + 128].toInt() and 0xFF
        val q3 = bytes[pos + 192].toInt() and 0xFF
        val last = bytes[pos + 255].toInt() and 0xFF

        // Strict anti-fog endpoint validation (black <= 32/255, white >= 220/255, smoothly increasing quartiles)
        if (first > 32 || last < 220 || !(first < q1 && q1 < mid && mid < q3 && q3 < last)) {
            return null
        }
        var maxStep = 0
        for (i in 1 until 256) {
            val prev = bytes[pos + i - 1].toInt() and 0xFF
            val curr = bytes[pos + i].toInt() and 0xFF
            if (curr + 2 < prev) return null
            val step = abs(curr - prev)
            if (step > maxStep) maxStep = step
        }
        if (maxStep > 16) return null

        val curve = FloatArray(256) { (bytes[pos + it].toInt() and 0xFF) / 255f }
        return if (isIdentityCurve(curve)) null else curve
    }

    private fun isIdentityCurve(curve: FloatArray): Boolean {
        var maxDiff = 0f
        for (i in curve.indices) {
            val expected = i.toFloat() / (curve.size - 1).toFloat()
            val d = abs(curve[i] - expected)
            if (d > maxDiff) maxDiff = d
        }
        return maxDiff < 0.008f
    }

    // =========================================================================
    // 2. ADOBE / IRIDAS .CUBE (3D & 1D) + PANASONIC .VLT PARSER
    // =========================================================================
    private fun parseCubeOrVlt(
        bytes: ByteArray,
        fallbackTitle: String,
        preferredFormat: LutFileFormat
    ): ParsedLutBundle {
        var title = fallbackTitle
        var size3D = -1
        var size1D = -1
        val domainMin = floatArrayOf(0f, 0f, 0f)
        val domainMax = floatArrayOf(1f, 1f, 1f)
        var buffer3D: ByteBuffer? = null
        var tripletCount = 0
        var expected3D = 0
        val table1D = ArrayList<FloatArray>()

        BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), StandardCharsets.UTF_8)).use { reader ->
            var rawLine = reader.readLine()
            while (rawLine != null) {
                val line = rawLine.removePrefix("\uFEFF").substringBefore('#').trim()
                if (line.isEmpty()) {
                    rawLine = reader.readLine()
                    continue
                }
                when {
                    line.startsWith("TITLE", ignoreCase = true) -> {
                        val parsedTitle = line.substringAfter("TITLE", "").trim().trim('"')
                        if (parsedTitle.isNotEmpty()) title = parsedTitle
                    }
                    line.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                        val parsedSize = line.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull()
                            ?: error("Invalid LUT_3D_SIZE")
                        require(parsedSize in 2..65) { "Unsupported LUT_3D_SIZE: $parsedSize" }
                        size3D = parsedSize
                        expected3D = size3D * size3D * size3D
                        buffer3D = ByteBuffer.allocateDirect(expected3D * 4).order(ByteOrder.nativeOrder())
                    }
                    line.startsWith("LUT_1D_SIZE", ignoreCase = true) -> {
                        val parsedSize = line.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull()
                            ?: error("Invalid LUT_1D_SIZE")
                        require(parsedSize in 2..65536) { "Unsupported LUT_1D_SIZE: $parsedSize" }
                        size1D = parsedSize
                    }
                    line.startsWith("DOMAIN_MIN", ignoreCase = true) -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMin[0] = parts[1].toFloatOrNull() ?: 0f
                            domainMin[1] = parts[2].toFloatOrNull() ?: 0f
                            domainMin[2] = parts[3].toFloatOrNull() ?: 0f
                        }
                    }
                    line.startsWith("DOMAIN_MAX", ignoreCase = true) -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMax[0] = parts[1].toFloatOrNull() ?: 1f
                            domainMax[1] = parts[2].toFloatOrNull() ?: 1f
                            domainMax[2] = parts[3].toFloatOrNull() ?: 1f
                        }
                    }
                    line.startsWith("LUT_3D_INPUT_RANGE", ignoreCase = true) ||
                        line.startsWith("LUT_1D_INPUT_RANGE", ignoreCase = true) -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            val mn = parts[1].toFloatOrNull() ?: 0f
                            val mx = parts[2].toFloatOrNull() ?: 1f
                            domainMin.fill(mn)
                            domainMax.fill(mx)
                        }
                    }
                    else -> {
                        val parts = line.split(Regex("[\\s,]+"))
                        if (parts.size >= 3) {
                            val r = parts[0].toFloatOrNull()
                            val g = parts[1].toFloatOrNull()
                            val b = parts[2].toFloatOrNull()
                            if (r != null && g != null && b != null) {
                                if (size3D > 0) {
                                    val target = buffer3D!!
                                    if (tripletCount < expected3D) {
                                        target.put((r.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                                        target.put((g.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                                        target.put((b.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                                        target.put(255.toByte())
                                        tripletCount++
                                    }
                                } else if (size1D > 0) {
                                    table1D.add(floatArrayOf(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f)))
                                }
                            }
                        }
                    }
                }
                rawLine = reader.readLine()
            }
        }

        if (size3D > 0 && buffer3D != null && tripletCount == expected3D) {
            buffer3D!!.position(0)
            return ParsedLutBundle(
                lutData = CubeLutData(title, size3D, domainMin, domainMax, buffer3D!!),
                format = preferredFormat
            )
        }

        if (size1D > 0 && table1D.size >= 2) {
            val lutSize = 33
            val baked = bake3DLut(lutSize) { r, g, b ->
                floatArrayOf(
                    sample1DChannel(table1D, 0, r),
                    sample1DChannel(table1D, 1, g),
                    sample1DChannel(table1D, 2, b)
                )
            }
            return ParsedLutBundle(
                lutData = CubeLutData(title, lutSize, domainMin, domainMax, baked),
                format = LutFileFormat.CUBE_1D
            )
        }

        error("Incomplete .cube/.vlt LUT data")
    }

    // =========================================================================
    // 3. AUTODESK / LUSTRE .3DL PARSER (Reorders B-fastest -> OpenGL R-fastest)
    // =========================================================================
    private fun parse3dl(bytes: ByteArray, fallbackTitle: String): ParsedLutBundle {
        val triplets = ArrayList<FloatArray>()
        var maxVal = 1.0f

        BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), StandardCharsets.UTF_8)).use { reader ->
            var rawLine = reader.readLine()
            while (rawLine != null) {
                val line = rawLine.removePrefix("\uFEFF").substringBefore('#').trim()
                if (line.isEmpty() || line.startsWith("3DMESH", ignoreCase = true) ||
                    line.startsWith("Mesh", ignoreCase = true)
                ) {
                    rawLine = reader.readLine()
                    continue
                }
                val parts = line.split(Regex("\\s+"))
                // Skip shaper header line (usually 9..65 integers like "0 64 128 ... 1023")
                if (parts.size == 3) {
                    val r = parts[0].toFloatOrNull()
                    val g = parts[1].toFloatOrNull()
                    val b = parts[2].toFloatOrNull()
                    if (r != null && g != null && b != null) {
                        maxVal = max(maxVal, max(r, max(g, b)))
                        triplets.add(floatArrayOf(r, g, b))
                    }
                }
                rawLine = reader.readLine()
            }
        }

        require(triplets.size >= 8) { "Not enough RGB entries in .3dl file" }
        val n = cbrt(triplets.size.toDouble()).roundToInt()
        require(n in 2..65 && n * n * n == triplets.size) {
            "Invalid .3dl cube dimensions: ${triplets.size} entries"
        }

        // Determine bit-depth scale: 1.0 (float), 1023 (10-bit), 4095 (12-bit), 65535 (16-bit)
        val scale = when {
            maxVal <= 1.05f -> 1f
            maxVal <= 255.5f -> 255f
            maxVal <= 1023.5f -> 1023f
            maxVal <= 4095.5f -> 4095f
            else -> 65535f
        }

        // .3dl stores R outermost, G middle, B innermost -> reorder to OpenGL B outermost, G middle, R innermost
        val buf = ByteBuffer.allocateDirect(triplets.size * 4).order(ByteOrder.nativeOrder())
        for (b in 0 until n) {
            for (g in 0 until n) {
                for (r in 0 until n) {
                    val srcIdx = (r * n * n) + (g * n) + b
                    val t = triplets[srcIdx]
                    buf.put(((t[0] / scale).coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put(((t[1] / scale).coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put(((t[2] / scale).coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put(255.toByte())
                }
            }
        }
        buf.position(0)
        return ParsedLutBundle(
            lutData = CubeLutData(
                title = fallbackTitle,
                size = n,
                domainMin = floatArrayOf(0f, 0f, 0f),
                domainMax = floatArrayOf(1f, 1f, 1f),
                rgbaBuffer = buf
            ),
            format = LutFileFormat.AUTODESK_3DL
        )
    }

    // =========================================================================
    // 4. ADOBE SPEEDGRADE / LUMETRI .LOOK XML PARSER (ASCII + Base64 float32)
    // =========================================================================
    private fun parseAdobeLook(bytes: ByteArray, fallbackTitle: String): ParsedLutBundle {
        val text = String(bytes, StandardCharsets.UTF_8)
        val sizeMatch = Regex("<size>(\\d+)</size>", RegexOption.IGNORE_CASE).find(text)
            ?: Regex("size=\"(\\d+)\"", RegexOption.IGNORE_CASE).find(text)
        val dataMatch = Regex("<data[^>]*>([\\s\\S]*?)</data>", RegexOption.IGNORE_CASE).find(text)
            ?: error("Missing <data> payload inside .look file")

        val payload = dataMatch.groupValues[1].trim()
        val parsedSize = sizeMatch?.groupValues?.get(1)?.toIntOrNull()

        // Try ASCII numeric triplets first; otherwise decode Base64 little-endian float32 (Premiere/Lumetri)
        val floatList = ArrayList<Float>()
        val asciiTokens = payload.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val looksAscii = asciiTokens.size >= 24 && asciiTokens.take(6).all { it.toFloatOrNull() != null }
        if (looksAscii) {
            asciiTokens.forEach { tok -> tok.toFloatOrNull()?.let { floatList.add(it) } }
        } else {
            val cleanB64 = payload.replace(Regex("\\s+"), "")
            val decoded = Base64.decode(cleanB64, Base64.DEFAULT)
            val fb = ByteBuffer.wrap(decoded).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            while (fb.hasRemaining()) floatList.add(fb.get())
        }

        val tripletsCount = floatList.size / 3
        val n = parsedSize ?: cbrt(tripletsCount.toDouble()).roundToInt()
        require(n in 2..65 && tripletsCount >= n * n * n) {
            "Invalid .look 3D LUT size=$n floats=${floatList.size}"
        }

        val total = n * n * n
        val buf = ByteBuffer.allocateDirect(total * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until total) {
            val r = floatList[i * 3].coerceIn(0f, 1f)
            val g = floatList[i * 3 + 1].coerceIn(0f, 1f)
            val b = floatList[i * 3 + 2].coerceIn(0f, 1f)
            buf.put((r * 255f).roundToInt().toByte())
            buf.put((g * 255f).roundToInt().toByte())
            buf.put((b * 255f).roundToInt().toByte())
            buf.put(255.toByte())
        }
        buf.position(0)
        return ParsedLutBundle(
            lutData = CubeLutData(
                title = fallbackTitle,
                size = n,
                domainMin = floatArrayOf(0f, 0f, 0f),
                domainMax = floatArrayOf(1f, 1f, 1f),
                rgbaBuffer = buf
            ),
            format = LutFileFormat.ADOBE_LOOK
        )
    }

    // =========================================================================
    // 5. RISING SUN / CINESPACE .CSP PARSER
    // =========================================================================
    private fun parseCineSpaceCsp(bytes: ByteArray, fallbackTitle: String): ParsedLutBundle {
        val lines = BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), StandardCharsets.UTF_8))
            .readLines()
            .map { it.removePrefix("\uFEFF").substringBefore('#').trim() }
            .filter { it.isNotEmpty() }

        // Find the cube dimensions line "N N N" after pre-LUT header
        var dimIdx = -1
        var n = 0
        for (i in lines.indices) {
            val parts = lines[i].split(Regex("\\s+"))
            if (parts.size == 3) {
                val a = parts[0].toIntOrNull()
                val b = parts[1].toIntOrNull()
                val c = parts[2].toIntOrNull()
                if (a != null && a == b && b == c && a in 2..65 && i + a * a * a < lines.size + 4) {
                    dimIdx = i
                    n = a
                    break
                }
            }
        }
        require(dimIdx >= 0 && n in 2..65) { "Missing 3D dimensions in .csp file" }

        val total = n * n * n
        val buf = ByteBuffer.allocateDirect(total * 4).order(ByteOrder.nativeOrder())
        var written = 0
        for (i in (dimIdx + 1) until lines.size) {
            if (written >= total) break
            val parts = lines[i].split(Regex("\\s+"))
            if (parts.size >= 3) {
                val r = parts[0].toFloatOrNull()
                val g = parts[1].toFloatOrNull()
                val b = parts[2].toFloatOrNull()
                if (r != null && g != null && b != null) {
                    buf.put((r.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put((g.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put((b.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put(255.toByte())
                    written++
                }
            }
        }
        require(written == total) { "Incomplete .csp 3D LUT ($written / $total)" }
        buf.position(0)
        return ParsedLutBundle(
            lutData = CubeLutData(fallbackTitle, n, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), buf),
            format = LutFileFormat.CINESPACE_CSP
        )
    }

    // =========================================================================
    // 6. GENERIC .LUT / .MGA (PANDORA / IRIDAS / LEGACY) PARSER
    // =========================================================================
    private fun parseGenericLut(bytes: ByteArray, fallbackTitle: String): ParsedLutBundle {
        val text = String(bytes, StandardCharsets.UTF_8)
        if (text.contains("LUT_3D_SIZE", ignoreCase = true) || text.contains("LUT_1D_SIZE", ignoreCase = true)) {
            return parseCubeOrVlt(bytes, fallbackTitle, LutFileFormat.GENERIC_LUT)
        }
        // Fallback: collect all numeric RGB triplets (supports both 3D cube and 1D curve tables)
        val triplets = ArrayList<FloatArray>()
        var maxV = 1f
        text.lineSequence().forEach { raw ->
            val line = raw.substringBefore('#').trim()
            val parts = line.split(Regex("[\\s,]+"))
            if (parts.size == 3) {
                val r = parts[0].toFloatOrNull()
                val g = parts[1].toFloatOrNull()
                val b = parts[2].toFloatOrNull()
                if (r != null && g != null && b != null) {
                    maxV = max(maxV, max(r, max(g, b)))
                    triplets.add(floatArrayOf(r, g, b))
                }
            }
        }
        val scale = when {
            maxV <= 1.05f -> 1f
            maxV <= 255.5f -> 255f
            maxV <= 1023.5f -> 1023f
            maxV <= 4095.5f -> 4095f
            else -> 65535f
        }
        val cubeN = cbrt(triplets.size.toDouble()).roundToInt()
        if (cubeN in 2..65 && cubeN * cubeN * cubeN == triplets.size) {
            val buf = ByteBuffer.allocateDirect(triplets.size * 4).order(ByteOrder.nativeOrder())
            triplets.forEach { t ->
                buf.put(((t[0] / scale).coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                buf.put(((t[1] / scale).coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                buf.put(((t[2] / scale).coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                buf.put(255.toByte())
            }
            buf.position(0)
            return ParsedLutBundle(
                CubeLutData(fallbackTitle, cubeN, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), buf),
                LutFileFormat.GENERIC_LUT
            )
        }
        require(triplets.size >= 16) { "Unrecognized .lut/.mga format" }
        val norm1D = triplets.map { floatArrayOf(it[0] / scale, it[1] / scale, it[2] / scale) }
        val baked = bake3DLut(33) { r, g, b ->
            floatArrayOf(
                sample1DChannel(norm1D, 0, r),
                sample1DChannel(norm1D, 1, g),
                sample1DChannel(norm1D, 2, b)
            )
        }
        return ParsedLutBundle(
            CubeLutData(fallbackTitle, 33, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), baked),
            LutFileFormat.GENERIC_LUT
        )
    }

    // =========================================================================
    // 7. LIGHTROOM / CAMERA RAW .XMP COLOR PRESET -> 3D LUT BAKER
    // =========================================================================
    private fun parseLightroomXmp(bytes: ByteArray, fallbackTitle: String): ParsedLutBundle {
        val xml = String(bytes, StandardCharsets.UTF_8)
        require(xml.contains("crs:", ignoreCase = true) || xml.contains("xmp", ignoreCase = true)) {
            "Not a valid Lightroom .xmp preset"
        }

        fun attr(name: String, default: Float = 0f): Float {
            val regex = Regex("""crs:$name="([+-]?\d+(?:\.\d+)?)"""")
            return regex.find(xml)?.groupValues?.get(1)?.toFloatOrNull() ?: default
        }

        val nameMatch = Regex("""<crs:Name>[\s\S]*?<rdf:li[^>]*>([^<]+)</rdf:li>""").find(xml)
        val title = nameMatch?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackTitle

        val exposure = attr("Exposure2012", 0f).coerceIn(-3f, 3f)
        val contrast = attr("Contrast2012", 0f) / 100f
        val highlights = attr("Highlights2012", 0f) / 100f
        val shadows = attr("Shadows2012", 0f) / 100f
        val saturation = attr("Saturation", 0f) / 100f
        val vibrance = attr("Vibrance", 0f) / 100f
        val tempShift = attr("IncrementalTemperature", 0f) / 100f
        val tintShift = attr("IncrementalTint", 0f) / 100f
        val grayscale = xml.contains("""crs:ConvertToGrayscale="True"""", ignoreCase = true)

        val splitShHue = attr("SplitToningShadowHue", 0f) / 360f
        val splitShSat = attr("SplitToningShadowSaturation", 0f) / 100f
        val splitHiHue = attr("SplitToningHighlightHue", 0f) / 360f
        val splitHiSat = attr("SplitToningHighlightSaturation", 0f) / 100f

        val hslBands = arrayOf("Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "Magenta")
        val hAdj = FloatArray(8) { attr("HueAdjustment${hslBands[it]}", 0f) / 360f * 0.25f }
        val sAdj = FloatArray(8) { attr("SaturationAdjustment${hslBands[it]}", 0f) / 100f * 0.5f }
        val lAdj = FloatArray(8) { attr("LuminanceAdjustment${hslBands[it]}", 0f) / 100f * 0.22f }
        val bandCenters = floatArrayOf(0f, 0.083f, 0.167f, 0.333f, 0.50f, 0.64f, 0.76f, 0.89f)

        val shTintRgb = hslToRgb(splitShHue, 0.8f, 0.5f)
        val hiTintRgb = hslToRgb(splitHiHue, 0.8f, 0.5f)

        val lutSize = 33
        val rgba = bake3DLut(lutSize) { r0, g0, b0 ->
            val expMul = 2.0f.pow(exposure * 0.55f)
            var r = (r0 * expMul * (1f + tempShift * 0.15f + tintShift * 0.05f)).coerceIn(0f, 1f)
            var g = (g0 * expMul * (1f - tintShift * 0.12f)).coerceIn(0f, 1f)
            var b = (b0 * expMul * (1f - tempShift * 0.15f + tintShift * 0.05f)).coerceIn(0f, 1f)

            // Contrast + Shadow/Highlight recovery
            val cMul = 1f + contrast * 0.55f
            r = ((r - 0.5f) * cMul + 0.5f).coerceIn(0f, 1f)
            g = ((g - 0.5f) * cMul + 0.5f).coerceIn(0f, 1f)
            b = ((b - 0.5f) * cMul + 0.5f).coerceIn(0f, 1f)

            val luma0 = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val shWeight = (1f - smoothstep(0f, 0.5f, luma0)) * shadows * 0.24f
            val hiWeight = smoothstep(0.5f, 1f, luma0) * highlights * 0.24f
            r = (r + shWeight + hiWeight).coerceIn(0f, 1f)
            g = (g + shWeight + hiWeight).coerceIn(0f, 1f)
            b = (b + shWeight + hiWeight).coerceIn(0f, 1f)

            // 8-Band HSL + Vibrance + Saturation
            val hsl = rgbToHsl(r, g, b)
            var h = hsl[0]
            var s = hsl[1]
            var l = hsl[2]
            var dH = 0f
            var dS = 0f
            var dL = 0f
            for (k in 0 until 8) {
                val w = hueBandWeight(h, bandCenters[k], 0.11f)
                dH += w * hAdj[k]
                dS += w * sAdj[k]
                dL += w * lAdj[k]
            }
            h = wrap01(h + dH)
            val vibBoost = vibrance * (1f - s) * 0.45f
            s = (s * (1f + saturation + dS) + vibBoost).coerceIn(0f, 1f)
            l = (l + dL).coerceIn(0f, 1f)
            val rgb = hslToRgb(h, s, l)
            r = rgb[0]
            g = rgb[1]
            b = rgb[2]

            // Split Toning
            val luma1 = 0.2126f * r + 0.7152f * g + 0.0722f * b
            if (splitShSat > 0.01f) {
                val w = (1f - smoothstep(0f, 0.55f, luma1)) * splitShSat * 0.26f
                r = (r + (shTintRgb[0] - 0.5f) * w).coerceIn(0f, 1f)
                g = (g + (shTintRgb[1] - 0.5f) * w).coerceIn(0f, 1f)
                b = (b + (shTintRgb[2] - 0.5f) * w).coerceIn(0f, 1f)
            }
            if (splitHiSat > 0.01f) {
                val w = smoothstep(0.45f, 1f, luma1) * splitHiSat * 0.26f
                r = (r + (hiTintRgb[0] - 0.5f) * w).coerceIn(0f, 1f)
                g = (g + (hiTintRgb[1] - 0.5f) * w).coerceIn(0f, 1f)
                b = (b + (hiTintRgb[2] - 0.5f) * w).coerceIn(0f, 1f)
            }

            if (grayscale) {
                val bw = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
                r = bw; g = bw; b = bw
            }
            floatArrayOf(r, g, b)
        }

        return ParsedLutBundle(
            lutData = CubeLutData(title, lutSize, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), rgba),
            format = LutFileFormat.LIGHTROOM_XMP
        )
    }

    // =========================================================================
    // 8. IMAGE LUT PARSER (GPUImage 512x512 8x8 Grid, Hald CLUT, Horizontal Strip)
    // =========================================================================
    private fun parseImageLut(bytes: ByteArray, fallbackTitle: String): ParsedLutBundle {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: error("Unable to decode LUT image")
        try {
            val w = bmp.width
            val h = bmp.height

            // Layout A: Horizontal Strip LUT (W == H * H, e.g. 256x16, 1024x32, 4096x64)
            if (w == h * h && h in 8..65) {
                val targetN = min(h, 33)
                val rgba = bake3DLut(targetN) { r, g, b ->
                    val bIdx = (b * (h - 1)).roundToInt().coerceIn(0, h - 1)
                    val x = (bIdx * h + (r * (h - 1)).roundToInt().coerceIn(0, h - 1)).coerceIn(0, w - 1)
                    val y = (g * (h - 1)).roundToInt().coerceIn(0, h - 1)
                    pixelToRgb(bmp.getPixel(x, y))
                }
                return ParsedLutBundle(
                    CubeLutData(fallbackTitle, targetN, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), rgba),
                    LutFileFormat.HALD_IMAGE
                )
            }

            // Layout B: Square Image (512x512 GPUImage 8x8 Grid OR Hald CLUT Level 4/8/12)
            require(w == h && w >= 64) { "Image LUT must be square (512x512, Hald CLUT) or horizontal strip" }

            val isGpuImage512 = if (w == 512) {
                // Distinguish 512x512 GPUImage 8x8 grid vs Hald Level 8 via pixel (0, 63) green signature
                val p063 = bmp.getPixel(0, 63)
                val g063 = (p063 shr 8) and 0xFF
                val r063 = (p063 shr 16) and 0xFF
                val b063 = p063 and 0xFF
                g063 > 150 && r063 < 120 && b063 < 120
            } else {
                false
            }

            val targetN = 33
            if (isGpuImage512) {
                val rgba = bake3DLut(targetN) { r, g, b ->
                    val blueIdx = (b * 63f).roundToInt().coerceIn(0, 63)
                    val tileCol = blueIdx % 8
                    val tileRow = blueIdx / 8
                    val x = (tileCol * 64 + (r * 63f).roundToInt().coerceIn(0, 63)).coerceIn(0, 511)
                    val y = (tileRow * 64 + (g * 63f).roundToInt().coerceIn(0, 63)).coerceIn(0, 511)
                    pixelToRgb(bmp.getPixel(x, y))
                }
                return ParsedLutBundle(
                    CubeLutData(fallbackTitle, targetN, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), rgba),
                    LutFileFormat.HALD_IMAGE
                )
            }

            // Hald CLUT: level L where width == L^3 (e.g. L=4 -> 64x64, L=8 -> 512x512, L=12 -> 1728x1728)
            val cubeSize = cbrt((w.toDouble() * h.toDouble())).roundToInt()
            require(cubeSize in 4..144 && cubeSize * cubeSize * cubeSize == w * h) {
                "Unsupported square image LUT size ${w}x${h}"
            }
            val rgba = bake3DLut(targetN) { r, g, b ->
                val ri = (r * (cubeSize - 1)).roundToInt().coerceIn(0, cubeSize - 1)
                val gi = (g * (cubeSize - 1)).roundToInt().coerceIn(0, cubeSize - 1)
                val bi = (b * (cubeSize - 1)).roundToInt().coerceIn(0, cubeSize - 1)
                val linearIdx = ri + gi * cubeSize + bi * cubeSize * cubeSize
                val x = (linearIdx % w).coerceIn(0, w - 1)
                val y = (linearIdx / w).coerceIn(0, h - 1)
                pixelToRgb(bmp.getPixel(x, y))
            }
            return ParsedLutBundle(
                CubeLutData(fallbackTitle, targetN, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), rgba),
                LutFileFormat.HALD_IMAGE
            )
        } finally {
            bmp.recycle()
        }
    }

    // =========================================================================
    // SHARED COLOR MATH & 3D LUT BAKING HELPERS
    // =========================================================================
    private inline fun bake3DLut(
        size: Int,
        transform: (r: Float, g: Float, b: Float) -> FloatArray
    ): ByteBuffer {
        val total = size * size * size
        val buf = ByteBuffer.allocateDirect(total * 4).order(ByteOrder.nativeOrder())
        val inv = 1f / (size - 1).toFloat()
        for (bi in 0 until size) {
            val b = bi * inv
            for (gi in 0 until size) {
                val g = gi * inv
                for (ri in 0 until size) {
                    val r = ri * inv
                    val out = transform(r, g, b)
                    buf.put((out[0].coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put((out[1].coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put((out[2].coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put(255.toByte())
                }
            }
        }
        buf.position(0)
        return buf
    }

    private fun pixelToRgb(pixel: Int): FloatArray = floatArrayOf(
        ((pixel shr 16) and 0xFF) / 255f,
        ((pixel shr 8) and 0xFF) / 255f,
        (pixel and 0xFF) / 255f
    )

    private fun sampleCurve1D(curve: FloatArray, x: Float): Float {
        val pos = x.coerceIn(0f, 1f) * (curve.size - 1)
        val lo = pos.toInt().coerceIn(0, curve.size - 1)
        val hi = (lo + 1).coerceIn(0, curve.size - 1)
        val frac = pos - lo
        return curve[lo] * (1f - frac) + curve[hi] * frac
    }

    private fun sample1DChannel(table: List<FloatArray>, channel: Int, x: Float): Float {
        val pos = x.coerceIn(0f, 1f) * (table.size - 1)
        val lo = pos.toInt().coerceIn(0, table.size - 1)
        val hi = (lo + 1).coerceIn(0, table.size - 1)
        val frac = pos - lo
        return table[lo][channel] * (1f - frac) + table[hi][channel] * frac
    }

    private fun buildMonotoneCurve256(xs: FloatArray, ys: FloatArray): FloatArray {
        val out = FloatArray(256)
        for (i in 0 until 256) {
            val x = i / 255f
            if (x <= xs.first()) {
                out[i] = ys.first()
                continue
            }
            if (x >= xs.last()) {
                out[i] = ys.last()
                continue
            }
            var seg = 0
            while (seg < xs.size - 2 && x > xs[seg + 1]) seg++
            val t = ((x - xs[seg]) / (xs[seg + 1] - xs[seg]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
            // Smooth Hermite interpolation for natural optical curve rolloff
            val s = t * t * (3f - 2f * t)
            out[i] = (ys[seg] * (1f - s) + ys[seg + 1] * s).coerceIn(0f, 1f)
        }
        return out
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun hueBandWeight(h: Float, center: Float, width: Float): Float {
        var diff = abs(h - center)
        diff = min(diff, 1f - diff)
        return 1f - smoothstep(0f, width, diff)
    }

    private fun wrap01(v: Float): Float {
        val r = v % 1f
        return if (r < 0f) r + 1f else r
    }

    private fun rgbToHsl(r: Float, g: Float, b: Float): FloatArray {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val l = (maxC + minC) * 0.5f
        val d = maxC - minC
        var h = 0f
        var s = 0f
        if (d > 1e-5f) {
            s = (d / (1f - abs(2f * l - 1f) + 1e-5f)).coerceIn(0f, 1f)
            h = when (maxC) {
                r -> ((g - b) / d + if (g < b) 6f else 0f) / 6f
                g -> ((b - r) / d + 2f) / 6f
                else -> ((r - g) / d + 4f) / 6f
            }
        }
        return floatArrayOf(h, s, l)
    }

    private fun hslToRgb(h: Float, s: Float, l: Float): FloatArray {
        if (s < 1e-5f) return floatArrayOf(l, l, l)
        val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
        val p = 2f * l - q
        return floatArrayOf(
            hue2rgb(p, q, h + 1f / 3f),
            hue2rgb(p, q, h),
            hue2rgb(p, q, h - 1f / 3f)
        )
    }

    private fun hue2rgb(p: Float, q: Float, tIn: Float): Float {
        val t = wrap01(tIn)
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 0.5f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }
}
