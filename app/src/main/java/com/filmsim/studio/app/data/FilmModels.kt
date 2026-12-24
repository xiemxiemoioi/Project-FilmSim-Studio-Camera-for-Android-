package com.filmsim.studio.app.data

enum class AppDestination {
    SPLASH,
    LANGUAGE,
    ONBOARDING,
    CAMERA
}

enum class CameraMode(val badge: String, val aspectRatioLabel: String, val targetAspect: Float) {
    X100VI("X100VI", "3:2", 3f / 2f),
    X_HALF("X half", "2:3", 2f / 3f),
    MEDIUM_FORMAT("4:3 MF", "4:3", 4f / 3f),
    XPAN("XPAN", "65:24", 65f / 24f),
    LUT_STUDIO("LUT", "3:2", 3f / 2f),
    QUICK("Quick", "3:2", 3f / 2f);

    val isShootingBody: Boolean
        get() = this == X100VI || this == X_HALF || this == MEDIUM_FORMAT || this == XPAN
}

enum class MediaCaptureType {
    PHOTO,
    VIDEO
}

enum class CaptureMode(val shortLabel: String) {
    FAST("FAST"),
    STANDARD("STD"),
    HQ("HQ"),
    HQ_RAW("HQ RAW"),
    UP("UP")
}

enum class WatermarkStyle {
    CLASSIC,
    LUNA
}

enum class FlashMode {
    AUTO, ON, OFF
}

enum class GridMode {
    OFF, THIRDS, GOLDEN
}

enum class TimerMode(val seconds: Int) {
    OFF(0),
    SEC_3(3),
    SEC_10(10)
}

enum class ShutterSoundMode {
    NIKON_MECHANICAL,
    SOFT,
    OFF
}

enum class ColorAdjustParam {
    KELVIN,
    CONTRAST,
    HIGHLIGHTS,
    SHADOWS,
    SATURATION,
    EV
}

/**
 * Pure Kotlin mirror of the GLSL 2D WB Shift (Cool/Warm X, Green/Magenta Y).
 * Guaranteed exact identity [1f, 1f, 1f] at (0f, 0f).
 * - temp < 0 = Cool (Blue), temp > 0 = Warm (Amber)
 * - tint > 0 = Magenta, tint < 0 = Green
 */
fun computeWbShiftGain(temp: Float, tint: Float): FloatArray {
    if (kotlin.math.abs(temp) < 1e-4f && kotlin.math.abs(tint) < 1e-4f) {
        return floatArrayOf(1f, 1f, 1f)
    }
    val t = temp.coerceIn(-1f, 1f)
    val tn = tint.coerceIn(-1f, 1f)
    val r = (1.0f + t * 0.18f + tn * 0.06f).coerceAtLeast(0.1f)
    val g = (1.0f - tn * 0.14f).coerceAtLeast(0.1f)
    val b = (1.0f - t * 0.18f + tn * 0.06f).coerceAtLeast(0.1f)
    return floatArrayOf(r, g, b)
}

enum class BodyFacing360 {
    FRONT,
    SIDE_LEFT,
    SIDE_RIGHT,
    BACK
}

data class Pose3DJoint(
    val type: Int,
    val x: Float,          // normalized 0..1 screen X
    val y: Float,          // normalized 0..1 screen Y
    val z: Float,          // relative 3D depth (negative = closer to camera)
    val confidence: Float
)

data class Pose3DFrame(
    val detected: Boolean = false,
    val joints: List<Pose3DJoint> = emptyList(),
    val yawDegrees360: Float = 0f,          // 0 = front, 90 = right profile, 180 = back, 270 = left profile
    val facing: BodyFacing360 = BodyFacing360.FRONT,
    val focusX: Float = 0.5f,               // normalized subject focus target X
    val focusY: Float = 0.5f,               // normalized subject focus target Y
    val subjectCenterX: Float = 0.5f,       // normalized subject center X for shader skin/light assist
    val subjectCenterY: Float = 0.5f,       // normalized subject center Y
    val subjectRadiusX: Float = 0f,         // normalized subject half-width (0 when no subject)
    val subjectRadiusY: Float = 0f          // normalized subject half-height
)

/**
 * Pure Kotlin mirror of the GLSL Planckian Kelvin WB gain (5500K neutral, <5500K cools, >5500K warms).
 */
fun computeKelvinWbGain(kelvin: Float): FloatArray {
    if (kotlin.math.abs(kelvin - 5500f) < 15f) return floatArrayOf(1f, 1f, 1f)
    fun blackbodySrgb(k: Float): FloatArray {
        val t = k.coerceIn(2000f, 12000f) / 100.0
        val r = if (t <= 66.0) 1.0 else (1.292936186 * Math.pow(t - 60.0, -0.1332047592)).coerceIn(0.0, 1.0)
        val g = if (t <= 66.0) {
            (0.390081579 * kotlin.math.ln(t.coerceAtLeast(1.0)) - 0.631841444).coerceIn(0.0, 1.0)
        } else {
            (1.129890861 * Math.pow(t - 60.0, -0.0755148492)).coerceIn(0.0, 1.0)
        }
        val b = when {
            t >= 66.0 -> 1.0
            t <= 19.0 -> 0.0
            else -> (0.543206789 * kotlin.math.ln((t - 10.0).coerceAtLeast(1.0)) - 1.196254089).coerceIn(0.0, 1.0)
        }
        return floatArrayOf(
            r.toFloat().coerceAtLeast(0.05f),
            g.toFloat().coerceAtLeast(0.05f),
            b.toFloat().coerceAtLeast(0.05f)
        )
    }
    fun srgbToLin(c: FloatArray) = floatArrayOf(
        Math.pow(c[0].toDouble(), 2.2).toFloat(),
        Math.pow(c[1].toDouble(), 2.2).toFloat(),
        Math.pow(c[2].toDouble(), 2.2).toFloat()
    )
    val ref = srgbToLin(blackbodySrgb(5500f))
    val cur = srgbToLin(blackbodySrgb(kelvin))
    val gain = FloatArray(3) { i -> 1f + ((ref[i] / cur[i]) - 1f) * 0.65f }
    val luma = (gain[0] * 0.2126f + gain[1] * 0.7152f + gain[2] * 0.0722f).coerceAtLeast(0.1f)
    return floatArrayOf(gain[0] / luma, gain[1] / luma, gain[2] / luma)
}

enum class LutCategory {
    ALL, FUJIFILM, LEICA_M, HASSEL_X, KODAK, MINE
}

enum class FocusRingStatus {
    IDLE,
    FOCUSING,
    LOCKED,
    AE_ONLY
}

data class FocusTapState(
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val status: FocusRingStatus = FocusRingStatus.IDLE,
    val sequenceId: Long = 0L
)

data class LensStop(
    val zoomLabel: String,
    val focalMm: Int,
    val zoomRatio: Float,
    val physicalCameraId: String? = null,
    val isUltraWide: Boolean = false
)

data class FilmShaderParams(
    val contrast: Float = 1.0f,
    val saturation: Float = 1.0f,
    val shadowLift: Float = 0.0f,
    val highlightRolloff: Float = 0.12f,
    val colorChrome: Float = 0.0f,
    val grain: Float = 0.03f,
    val halation: Float = 0.0f,
    val vignette: Float = 0.06f,
    val monochrome: Float = 0.0f,
    val sepiaAmount: Float = 0.0f,
    val shadowTintR: Float = 0.0f,
    val shadowTintG: Float = 0.0f,
    val shadowTintB: Float = 0.0f,
    val shadowTintMix: Float = 0.0f,
    val highlightTintR: Float = 1.0f,
    val highlightTintG: Float = 1.0f,
    val highlightTintB: Float = 1.0f,
    val highlightTintMix: Float = 0.0f,
    val redHueShift: Float = 0.0f,
    val redSatBoost: Float = 0.0f,
    val orangeSatBoost: Float = 0.0f,
    val greenHueShift: Float = 0.0f,
    val greenSatBoost: Float = 0.0f,
    val blueHueShift: Float = 0.0f,
    val blueSatBoost: Float = 0.0f,
    val blueLumShift: Float = 0.0f,
    val matrixR: Float = 1.0f,
    val matrixG: Float = 1.0f,
    val matrixB: Float = 1.0f
)

data class FilmPreset(
    val id: String,
    val name: String,
    val shortLabel: String,
    val category: LutCategory,
    val taglineKey: String,
    val accentHex: Long,
    val shaderParams: FilmShaderParams,
    val cubeFilePath: String? = null,
    val lutFormatLabel: String? = null,
    val isCoreNine: Boolean = false,
    val isOriginalBypass: Boolean = false,
    val isCustomRecipe: Boolean = false
) {
    val shortDisplayName: String
        get() = formatShortLutName(name)
}

/**
 * Cleans verbose technical suffixes from LUT / Nikon NP3 filenames for crisp viewfinder & drawer labels.
 * Example:
 *  - "ARRI_LogC3_to_REC709_v2_65.cube" -> "ARRI LogC3"
 *  - "RED_FilmBias_N-Log_1.np3" -> "RED FilmBias"
 *  - "Kodak_2383_D65_Rec709.cube" -> "Kodak 2383"
 */
fun formatShortLutName(rawName: String): String {
    var cleaned = rawName.trim()
    if (cleaned.isEmpty()) return "LUT"

    // 1. Strip known LUT / image extensions
    cleaned = cleaned.replace(
        Regex("""\.(cube|np3|ncp|3dl|look|csp|vlt|lut|xmp|png|jpg|jpeg)$""", RegexOption.IGNORE_CASE),
        ""
    )

    // 2. Strip trailing technical conversion / color-space / bit-depth / version / index suffixes
    val technicalSuffixRegex = Regex(
        """([\s_\-]+(to[\s_\-]?rec\.?709|rec\.?709|rec709|srgb|n[\s_\-]?log\d*|v[\s_\-]?log\d*|s[\s_\-]?log\d*|f[\s_\-]?log\d*|c[\s_\-]?log\d*|d[\s_\-]?log\d*|d65|d60|d55|hdr|sdr|10bit|8bit|12bit|65x65x65|33x33x33|17x17x17|65|33|17|lut|final|v\d+(\.\d+)?|\d{1,2}))+$""",
        RegexOption.IGNORE_CASE
    )
    val stripped = cleaned.replace(technicalSuffixRegex, "").trim()
    if (stripped.length >= 3) {
        cleaned = stripped
    }

    // 3. Replace underscores & repeated whitespace with single spaces
    cleaned = cleaned.replace('_', ' ')
        .replace(Regex("""\s+"""), " ")
        .trim(' ', '-', '_')

    if (cleaned.isEmpty()) return rawName.trim().take(20)
    return if (cleaned.length > 22) cleaned.take(21).trimEnd() + "…" else cleaned
}

data class TelemetryState(
    val iso: Int = 200,
    val shutterDenominator: Int = 250,
    val aperture: Float = 1.8f,
    val focalLengthMm: Int = 24,
    val batteryPercent: Int = 100,
    val batteryTempC: Float = 32.4f,
    val freeSpaceGb: Float = 12.4f,
    val remainingShots: Int = 3100,
    val isLiveCamera: Boolean = false,
    val isAeAfLocked: Boolean = false,
    val supportsRaw: Boolean = false
) {
    val shutterFormatted: String
        get() = if (shutterDenominator >= 1) "1/$shutterDenominator" else "1\""

    val apertureFormatted: String
        get() = String.format(java.util.Locale.US, "F%.1f", aperture)

    val apertureLowerFormatted: String
        get() = String.format(java.util.Locale.US, "f/%.1f", aperture)
}

data class CapturedPhoto(
    val uriString: String,
    val displayName: String,
    val dateTakenMs: Long,
    val filmName: String,
    val isHalfFrame: Boolean,
    val isVideo: Boolean = false,
    val durationMs: Long = 0L
)

data class AppSettings(
    val languageCode: String = "vi",
    val onboardingCompleted: Boolean = false,
    val activePresetId: String = "provia",
    val activeCameraMode: CameraMode = CameraMode.X100VI,
    val defaultLaunchMode: CameraMode = CameraMode.X100VI,
    val captureMode: CaptureMode = CaptureMode.STANDARD,
    val intensity: Float = 0.90f,
    val toneTemp: Float = 0.0f,
    val toneTint: Float = 0.0f,
    val evOffset: Float = 0.0f,
    val flashMode: FlashMode = FlashMode.AUTO,
    val gridMode: GridMode = GridMode.THIRDS,
    val watermarkEnabled: Boolean = false,
    val watermarkStyle: WatermarkStyle = WatermarkStyle.LUNA,
    val customDeviceName: String = "",
    val virtualPowerButtonEnabled: Boolean = false,
    val quartzDateEnabled: Boolean = true,
    val shutterSoundEnabled: Boolean = true,
    val quickCaptureEnabled: Boolean = false,
    val nightModeEnabled: Boolean = false,
    val fillLightEnabled: Boolean = false,
    val showOsd: Boolean = true,
    val jpegQuality: Int = 94,
    val rollShotCount: Int = 1,
    val rollCapacity: Int = 72,
    val lastCapturedUri: String = "",
    val lastCapturedFilmName: String = "PROVIA",
    val lastCapturedExif: String = "24mm · f/1.8 · 1/250s · ISO 200",
    val hiddenDefaultPresetIds: Set<String> = emptySet(),
    val timerMode: TimerMode = TimerMode.OFF,
    val quickContrast: Float = 0f,
    val quickHighlights: Float = 0f,
    val quickShadows: Float = 0f,
    val quickSaturation: Float = 0f,
    val wbKelvinEnabled: Boolean = false,
    val wbKelvin: Int = 5500,
    val poseSkeletonOverlayEnabled: Boolean = false,
    val shutterSoundMode: ShutterSoundMode = ShutterSoundMode.NIKON_MECHANICAL
)
