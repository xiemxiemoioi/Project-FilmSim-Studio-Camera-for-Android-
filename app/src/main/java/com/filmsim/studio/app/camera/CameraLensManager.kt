package com.filmsim.studio.app.camera

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.util.Log
import android.util.Range
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import com.filmsim.studio.app.data.LensStop
import com.filmsim.studio.app.data.VideoQuality

data class CameraVideoCapabilities(
    val surfaceSizes: List<Pair<Int, Int>> = emptyList(),
    val fpsRanges: List<Pair<Int, Int>> = emptyList(),
    val minFrameDuration4kNs: Long = 0L
)

data class NegotiatedVideoConfig(
    val requestedQuality: VideoQuality,
    val effectiveQuality: VideoQuality,
    val previewWidth: Int,
    val previewHeight: Int,
    val targetFpsRange: Pair<Int, Int>,
    val effectiveFps: Int,
    val wasDowngraded: Boolean
) {
    val effectiveBadge: String
        get() = when {
            effectiveQuality.is4k && effectiveFps >= 55 -> VideoQuality.UHD_60.shortBadge
            effectiveQuality.is4k -> VideoQuality.UHD_30.shortBadge
            effectiveFps >= 55 -> VideoQuality.FHD_60.shortBadge
            else -> "FHD 30"
        }

    val resolutionLabel: String
        get() = effectiveQuality.resolutionLabel

    companion object {
        fun defaultFhd60(): NegotiatedVideoConfig = NegotiatedVideoConfig(
            requestedQuality = VideoQuality.FHD_60,
            effectiveQuality = VideoQuality.FHD_60,
            previewWidth = 1920,
            previewHeight = 1080,
            targetFpsRange = 60 to 60,
            effectiveFps = 60,
            wasDowngraded = false
        )

        fun safeFhdFallback(
            requested: VideoQuality,
            fpsRange: Pair<Int, Int>
        ): NegotiatedVideoConfig {
            val effFps = if (fpsRange.second >= 55) 60 else fpsRange.second.coerceIn(24, 30)
            return NegotiatedVideoConfig(
                requestedQuality = requested,
                effectiveQuality = VideoQuality.FHD_60,
                previewWidth = 1920,
                previewHeight = 1080,
                targetFpsRange = fpsRange,
                effectiveFps = effFps,
                wasDowngraded = requested.is4k || (requested.targetFps >= 60 && effFps < 55)
            )
        }
    }
}

/**
 * Hardware optical capabilities snapshot for a single Camera2 rear camera ID.
 * Designed as pure Kotlin data so discovery, macro filtering, and FPS selection
 * are 100% deterministic and unit-testable (including ASUS ROG Phone 5s profiles).
 */
data class BackCameraProfile(
    val cameraId: String,
    val minFocalLengthMm: Float,
    val megapixels: Float,
    val minFocusDistance: Float,
    val supportsContinuousPictureAf: Boolean,
    val supportsContinuousVideoAf: Boolean,
    val supportsVideoStabilization: Boolean,
    val supportsOis: Boolean,
    val fpsRanges: List<Pair<Int, Int>>
) {
    /**
     * LENS_INFO_MINIMUM_FOCUS_DISTANCE > 0f indicates an actuator-equipped AF lens (PDAF/CDAF).
     * Fixed-focus sensors (e.g. ROG Phone 5s 13MP 0.6x Ultrawide or front camera) report 0.0f.
     */
    val supportsAf: Boolean
        get() = minFocusDistance > 0.001f && (supportsContinuousPictureAf || supportsContinuousVideoAf)
}

data class LensDiscoveryResult(
    val mainCamera: BackCameraProfile?,
    val ultraWideCamera: BackCameraProfile?,
    val allBackProfiles: List<BackCameraProfile> = emptyList()
)

/**
 * Smart Hardware Lens Manager engineered for Android Camera2 + ASUS ROG Phone 5s
 * (Snapdragon 888+, Sony IMX686 64MP Main PDAF without OIS, 13MP Fixed-Focus Ultrawide, 5MP Macro).
 *
 * - Scans all LENS_FACING_BACK Camera2 IDs via [CameraManager].
 * - Identifies the Main 1x PDAF sensor and unlocks the true Ultrawide 0.6x camera via either:
 *     (A) System logical zoom when `minZoomRatio < 0.95f`, OR
 *     (B) Discrete shortest-focal-length back Camera ID (e.g. ROG Phone 5s 13MP ~1.8-2.2mm),
 *         strictly excluding dedicated Macro lenses (<= 6.2MP or macro-only close focus).
 * - Computes exact cover-crop inverse tap-to-focus coordinates and per-camera safe FPS ranges.
 */
class CameraLensManager(private val context: Context) {

    @Volatile
    private var cachedDiscovery: LensDiscoveryResult? = null

    fun discoverBackCameras(forceRefresh: Boolean = false): LensDiscoveryResult {
        val existing = cachedDiscovery
        if (existing != null && !forceRefresh) return existing

        val camManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return LensDiscoveryResult(null, null)

        val profiles = mutableListOf<BackCameraProfile>()
        runCatching {
            for (id in camManager.cameraIdList) {
                val chars = runCatching { camManager.getCameraCharacteristics(id) }.getOrNull() ?: continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
                if (facing != CameraCharacteristics.LENS_FACING_BACK) continue

                val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val minFocal = focals?.filter { it > 0.1f }?.minOrNull() ?: 4.5f

                val pixelArray = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                var mp = if (pixelArray != null) {
                    (pixelArray.width.toLong() * pixelArray.height.toLong()) / 1_000_000f
                } else {
                    12.0f
                }
                // Cross-check max JPEG stream output size (some Quad-Bayer/HAL configs report binned array)
                val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val maxJpegSize = streamMap?.getOutputSizes(ImageFormat.JPEG)
                    ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
                if (maxJpegSize != null) {
                    val jpegMp = (maxJpegSize.width.toLong() * maxJpegSize.height.toLong()) / 1_000_000f
                    if (jpegMp > mp) mp = jpegMp
                }

                val minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
                val stabModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: IntArray(0)
                val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
                val ranges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                    ?.map { it.lower to it.upper }
                    .orEmpty()

                profiles.add(
                    BackCameraProfile(
                        cameraId = id,
                        minFocalLengthMm = minFocal,
                        megapixels = mp,
                        minFocusDistance = minFocusDist,
                        supportsContinuousPictureAf = afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE),
                        supportsContinuousVideoAf = afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO),
                        supportsVideoStabilization = stabModes.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON),
                        supportsOis = oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON),
                        fpsRanges = ranges
                    )
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "Camera2 back lens scan partial failure: ${err.message}")
        }

        val result = selectMainAndUltraWide(profiles)
        cachedDiscovery = result
        Log.d(
            TAG,
            "Back lenses discovered: total=${profiles.size} main=${result.mainCamera?.cameraId}(${result.mainCamera?.minFocalLengthMm}mm, ${result.mainCamera?.megapixels}MP, AF=${result.mainCamera?.supportsAf}) " +
                "uw=${result.ultraWideCamera?.cameraId}(${result.ultraWideCamera?.minFocalLengthMm}mm, ${result.ultraWideCamera?.megapixels}MP, AF=${result.ultraWideCamera?.supportsAf})"
        )
        return result
    }

    fun readCharacteristics(cameraId: String?): CameraCharacteristics? {
        if (cameraId.isNullOrBlank()) return null
        val camManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return runCatching { camManager.getCameraCharacteristics(cameraId) }.getOrNull()
    }

    fun findFrontCameraId(): String? {
        val camManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return runCatching {
            camManager.cameraIdList.firstOrNull { id ->
                val chars = runCatching { camManager.getCameraCharacteristics(id) }.getOrNull()
                chars?.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            }
        }.getOrNull()
    }

    /**
     * Reads real hardware SurfaceTexture output sizes, 4K min frame duration, and AE FPS ranges
     * from Camera2 characteristics for the active camera ID (1x Main, 0.6x Ultrawide, or Front).
     */
    fun readVideoCapabilities(cameraId: String?): CameraVideoCapabilities {
        val chars = readCharacteristics(cameraId) ?: return CameraVideoCapabilities()
        val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val outputSizes = streamMap?.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        val surfacePairs = outputSizes.map { it.width to it.height }
        val uhdSize = outputSizes.firstOrNull { size ->
            (size.width >= 3840 && size.height >= 2160) || (size.width >= 2160 && size.height >= 3840)
        }
        val minDur4k = if (streamMap != null && uhdSize != null) {
            runCatching {
                streamMap.getOutputMinFrameDuration(SurfaceTexture::class.java, uhdSize)
            }.getOrDefault(0L)
        } else {
            0L
        }
        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.map { it.lower to it.upper }
            .orEmpty()
        return CameraVideoCapabilities(
            surfaceSizes = surfacePairs,
            fpsRanges = fpsRanges,
            minFrameDuration4kNs = minDur4k
        )
    }

    fun supportsAutoFocus(cameraId: String?): Boolean {
        val chars = readCharacteristics(cameraId) ?: return true
        val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
        val hasContinuousOrAuto = afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE) ||
            afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO) ||
            afModes.contains(CameraMetadata.CONTROL_AF_MODE_AUTO)
        return minFocus > 0.001f && hasContinuousOrAuto
    }

    /**
     * Builds a safe [CameraSelector] targeting a specific rear [cameraId] (for discrete Ultrawide 0.6x)
     * or standard lens facing. Falls back safely if the ID isn't exposed to CameraX.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun buildCameraSelector(lensFacing: Int, targetBackCameraId: String?): CameraSelector {
        val builder = CameraSelector.Builder().requireLensFacing(lensFacing)
        if (lensFacing == CameraSelector.LENS_FACING_BACK && !targetBackCameraId.isNullOrBlank()) {
            builder.addCameraFilter { cameraInfos ->
                val exact = cameraInfos.filter { info ->
                    runCatching { Camera2CameraInfo.from(info).cameraId == targetBackCameraId }
                        .getOrDefault(false)
                }
                exact.ifEmpty { cameraInfos.take(1) }
            }
        }
        return builder.build()
    }

    /**
     * Builds the ordered focal-length stop pills (`0.6x • 1x • 2x • 3x`).
     * Shows `0.6x` ONLY when either:
     *  - the main camera supports system optical ultrawide zoom (`mainMinZoom < 0.95f`), OR
     *  - a verified non-macro discrete ultrawide back camera ID was discovered (e.g. ROG Phone 5s 13MP).
     */
    fun buildBackLensStops(
        mainMinZoom: Float,
        mainMaxZoom: Float,
        discovery: LensDiscoveryResult
    ): List<LensStop> {
        val stops = mutableListOf<LensStop>()
        val mainId = discovery.mainCamera?.cameraId
        val uwCam = discovery.ultraWideCamera

        if (mainMinZoom < 0.95f) {
            // System logical multi-cam handles 0.6x seamlessly via zoomRatio
            stops.add(
                LensStop(
                    zoomLabel = "0.6x",
                    focalMm = 14,
                    zoomRatio = mainMinZoom.coerceIn(0.5f, 0.72f),
                    physicalCameraId = mainId,
                    isUltraWide = true
                )
            )
        } else if (uwCam != null && uwCam.cameraId != mainId) {
            // Discrete Ultrawide Camera2 ID (ASUS ROG Phone 5s 13MP Fixed Focus!)
            stops.add(
                LensStop(
                    zoomLabel = "0.6x",
                    focalMm = 14,
                    zoomRatio = 0.6f,
                    physicalCameraId = uwCam.cameraId,
                    isUltraWide = true
                )
            )
        }

        stops.add(
            LensStop(
                zoomLabel = "1x",
                focalMm = 24,
                zoomRatio = 1.0f,
                physicalCameraId = mainId,
                isUltraWide = false
            )
        )
        if (mainMaxZoom >= 1.9f) {
            stops.add(
                LensStop(
                    zoomLabel = "2x",
                    focalMm = 48,
                    zoomRatio = 2.0f.coerceAtMost(mainMaxZoom),
                    physicalCameraId = mainId,
                    isUltraWide = false
                )
            )
        }
        if (mainMaxZoom >= 2.9f) {
            stops.add(
                LensStop(
                    zoomLabel = "3x",
                    focalMm = 72,
                    zoomRatio = 3.0f.coerceAtMost(mainMaxZoom),
                    physicalCameraId = mainId,
                    isUltraWide = false
                )
            )
        }
        return stops
    }

    companion object {
        private const val TAG = "CameraLensManager"

        /**
         * Identifies dedicated Macro lenses to exclude from Main/Ultrawide selection:
         * - Resolution <= 6.2 MP (e.g., ASUS ROG Phone 5s 5MP macro sensor), OR
         * - Extreme macro-only close focus (>= 14 diopters / ~7cm) with resolution < 10 MP.
         */
        fun isMacroLens(profile: BackCameraProfile, totalBackCameras: Int): Boolean {
            if (totalBackCameras <= 1) return false
            if (profile.megapixels <= 6.2f) return true
            if (profile.minFocusDistance >= 14.0f && profile.megapixels < 10.0f) return true
            return false
        }

        /**
         * Pure-Kotlin selector for Main (1x) and discrete Ultrawide (0.6x) rear lenses.
         * Excludes macro lenses (<= 6.2MP) and picks the shortest-focal-length true wide sensor.
         */
        fun selectMainAndUltraWide(profiles: List<BackCameraProfile>): LensDiscoveryResult {
            if (profiles.isEmpty()) return LensDiscoveryResult(null, null, emptyList())

            val nonMacro = profiles.filterNot { isMacroLens(it, profiles.size) }
            val candidates = nonMacro.ifEmpty { profiles }

            // 1. Main (1x): prefer logical back ID "0" if non-macro, else PDAF standard lens (~3.5-7.5mm) with highest MP
            val main = candidates.firstOrNull { it.cameraId == "0" }
                ?: candidates
                    .filter { it.supportsAf && it.minFocalLengthMm in 3.5f..8.0f }
                    .maxByOrNull { it.megapixels }
                ?: candidates
                    .filter { it.supportsAf }
                    .maxByOrNull { it.megapixels }
                ?: candidates.maxByOrNull { it.megapixels }

            // 2. Discrete Ultrawide (0.6x): non-macro back sensor with strictly shorter focal length than main
            //    (typically ~1.3mm–3.2mm; e.g., ROG Phone 5s 13MP ~1.8-2.2mm vs IMX686 main ~5.4mm)
            val ultraWide = if (main != null) {
                candidates
                    .filter {
                        it.cameraId != main.cameraId &&
                            it.minFocalLengthMm > 0.5f &&
                            it.minFocalLengthMm < main.minFocalLengthMm * 0.78f &&
                            it.megapixels > 6.2f
                    }
                    .minByOrNull { it.minFocalLengthMm }
            } else {
                null
            }

            return LensDiscoveryResult(
                mainCamera = main,
                ultraWideCamera = ultraWide,
                allBackProfiles = profiles
            )
        }

        /**
         * Chooses a hardware-verified FPS range strictly from the active camera ID's
         * `CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES` so auxiliary lenses (like 13MP 0.6x)
         * NEVER receive an unsupported 60fps range that causes black-screen HAL stalls.
         */
        fun chooseSafeFpsRange(
            fpsRanges: List<Pair<Int, Int>>,
            isVideoMode: Boolean,
            isUltraWide: Boolean
        ): Range<Int> {
            val pair = chooseSafeFpsPair(fpsRanges, isVideoMode, isUltraWide)
            return Range(pair.first, pair.second)
        }

        fun chooseSafeFpsPair(
            fpsRanges: List<Pair<Int, Int>>,
            isVideoMode: Boolean,
            isUltraWide: Boolean
        ): Pair<Int, Int> {
            if (fpsRanges.isEmpty()) return 30 to 30
            val valid = fpsRanges.filter { it.first > 0 && it.second >= it.first && it.second <= 60 }
                .ifEmpty { fpsRanges }

            // For 1x Main (Sony IMX686) or Video Mode on 60fps-capable UW: prefer exact [60, 60] or [30, 60]
            if (!isUltraWide || isVideoMode) {
                valid.firstOrNull { it.first == 60 && it.second == 60 }?.let { return it }
                valid.filter { it.second == 60 }
                    .maxByOrNull { it.first }
                    ?.let { return it }
            }

            // Ultrawide Photo mode or 30fps-capped 13MP Ultrawide sensor: pick rock-solid [30, 30] or [15/24, 30]
            if (isUltraWide) {
                valid.firstOrNull { it.first == 30 && it.second == 30 }?.let { return it }
                valid.filter { it.second == 30 }
                    .maxByOrNull { it.first }
                    ?.let { return it }
            }

            // General safe fallback: highest advertised upper FPS with highest lower bound
            val maxUpper = valid.maxOf { it.second }
            return valid.filter { it.second == maxUpper }
                .maxByOrNull { it.first }
                ?: (30 to 30)
        }

        /**
         * Chooses the closest hardware-supported FPS range matching [targetFps] (e.g., exact [60, 60]
         * for 60fps video or exact [30, 30] for 4K 30fps video).
         */
        fun chooseFpsRangeForTarget(
            fpsRanges: List<Pair<Int, Int>>,
            targetFps: Int
        ): Pair<Int, Int> {
            if (fpsRanges.isEmpty()) {
                return if (targetFps >= 55) 60 to 60 else 30 to 30
            }
            val valid = fpsRanges.filter { it.first > 0 && it.second >= it.first && it.second <= 60 }
                .ifEmpty { fpsRanges }

            if (targetFps >= 55) {
                valid.firstOrNull { it.first == 60 && it.second == 60 }?.let { return it }
                valid.filter { it.second >= 58 }
                    .maxByOrNull { it.first }
                    ?.let { return it }
            } else {
                valid.firstOrNull { it.first == 30 && it.second == 30 }?.let { return it }
                valid.filter { it.second == 30 }
                    .maxByOrNull { it.first }
                    ?.let { return it }
            }

            val maxUpper = valid.maxOf { it.second }
            return valid.filter { it.second == maxUpper }
                .maxByOrNull { it.first }
                ?: (30 to 30)
        }

        /**
         * Pure-Kotlin video pipeline negotiator across Main (1x IMX686), Ultrawide (0.6x 13MP),
         * and Front cameras. Checks real SurfaceTexture output sizes, 4K minimum frame duration,
         * and AE FPS ranges, smoothly downgrading `4K 60 -> 4K 30 -> FHD 60 -> FHD 30` when
         * an auxiliary sensor does not support the requested tier (zero crashes or black screens).
         */
        fun negotiateVideoConfig(
            requested: VideoQuality,
            supportedSurfaceSizes: List<Pair<Int, Int>>,
            fpsRanges: List<Pair<Int, Int>>,
            minFrameDuration4kNs: Long = 0L
        ): NegotiatedVideoConfig {
            val supports4k = supportedSurfaceSizes.any { (w, h) ->
                (w >= 3840 && h >= 2160) || (w >= 2160 && h >= 3840)
            }
            val supports60FpsRange = fpsRanges.any { it.second >= 58 }
            // 60fps = 16.67ms/frame; allow up to 20ms margin for sensor readout rounding, while 30fps sensors report ~33.3ms
            val supports4k60Duration = minFrameDuration4kNs <= 0L || minFrameDuration4kNs <= 20_000_000L
            val supports4k60 = supports4k && supports60FpsRange && supports4k60Duration

            return when (requested) {
                VideoQuality.UHD_60 -> when {
                    supports4k60 -> {
                        val fpsRange = chooseFpsRangeForTarget(fpsRanges, 60)
                        NegotiatedVideoConfig(
                            requestedQuality = requested,
                            effectiveQuality = VideoQuality.UHD_60,
                            previewWidth = 3840,
                            previewHeight = 2160,
                            targetFpsRange = fpsRange,
                            effectiveFps = if (fpsRange.second >= 55) 60 else fpsRange.second.coerceIn(24, 60),
                            wasDowngraded = false
                        )
                    }
                    supports4k -> {
                        val fpsRange = chooseFpsRangeForTarget(fpsRanges, 30)
                        NegotiatedVideoConfig(
                            requestedQuality = requested,
                            effectiveQuality = VideoQuality.UHD_30,
                            previewWidth = 3840,
                            previewHeight = 2160,
                            targetFpsRange = fpsRange,
                            effectiveFps = fpsRange.second.coerceIn(24, 30),
                            wasDowngraded = true
                        )
                    }
                    supports60FpsRange -> {
                        val fpsRange = chooseFpsRangeForTarget(fpsRanges, 60)
                        NegotiatedVideoConfig(
                            requestedQuality = requested,
                            effectiveQuality = VideoQuality.FHD_60,
                            previewWidth = 1920,
                            previewHeight = 1080,
                            targetFpsRange = fpsRange,
                            effectiveFps = 60,
                            wasDowngraded = true
                        )
                    }
                    else -> {
                        val fpsRange = chooseFpsRangeForTarget(fpsRanges, 30)
                        NegotiatedVideoConfig(
                            requestedQuality = requested,
                            effectiveQuality = VideoQuality.FHD_60,
                            previewWidth = 1920,
                            previewHeight = 1080,
                            targetFpsRange = fpsRange,
                            effectiveFps = fpsRange.second.coerceIn(24, 30),
                            wasDowngraded = true
                        )
                    }
                }

                VideoQuality.UHD_30 -> when {
                    supports4k -> {
                        val fpsRange = chooseFpsRangeForTarget(fpsRanges, 30)
                        NegotiatedVideoConfig(
                            requestedQuality = requested,
                            effectiveQuality = VideoQuality.UHD_30,
                            previewWidth = 3840,
                            previewHeight = 2160,
                            targetFpsRange = fpsRange,
                            effectiveFps = fpsRange.second.coerceIn(24, 30),
                            wasDowngraded = false
                        )
                    }
                    supports60FpsRange -> {
                        val fpsRange = chooseFpsRangeForTarget(fpsRanges, 60)
                        NegotiatedVideoConfig(
                            requestedQuality = requested,
                            effectiveQuality = VideoQuality.FHD_60,
                            previewWidth = 1920,
                            previewHeight = 1080,
                            targetFpsRange = fpsRange,
                            effectiveFps = 60,
                            wasDowngraded = true
                        )
                    }
                    else -> {
                        val fpsRange = chooseFpsRangeForTarget(fpsRanges, 30)
                        NegotiatedVideoConfig(
                            requestedQuality = requested,
                            effectiveQuality = VideoQuality.FHD_60,
                            previewWidth = 1920,
                            previewHeight = 1080,
                            targetFpsRange = fpsRange,
                            effectiveFps = fpsRange.second.coerceIn(24, 30),
                            wasDowngraded = true
                        )
                    }
                }

                VideoQuality.FHD_60 -> {
                    val fpsRange = if (supports60FpsRange) {
                        chooseFpsRangeForTarget(fpsRanges, 60)
                    } else {
                        chooseFpsRangeForTarget(fpsRanges, 30)
                    }
                    val effFps = if (fpsRange.second >= 55) 60 else fpsRange.second.coerceIn(24, 30)
                    NegotiatedVideoConfig(
                        requestedQuality = requested,
                        effectiveQuality = VideoQuality.FHD_60,
                        previewWidth = 1920,
                        previewHeight = 1080,
                        targetFpsRange = fpsRange,
                        effectiveFps = effFps,
                        wasDowngraded = effFps < 55
                    )
                }
            }
        }

        /**
         * Exact inverse Cover-Crop coordinate mapping from viewfinder touch `(tapX, tapY)`
         * to normalized `[0f, 1f]` coordinates on the full upright camera sensor frame.
         *
         * Matches `FilmGlEngine.buildCorrectionMatrix(...)` identically across all aspect bodies
         * (`X100VI 3:2`, `X Half 2:3`, `4:3 MF`, `XPAN 65:24`) and landscape rotations.
         */
        fun mapViewTapToSensorNormalized(
            tapX: Float,
            tapY: Float,
            viewW: Float,
            viewH: Float,
            bufW: Int,
            bufH: Int,
            sensorToDisplayDegrees: Int
        ): Pair<Float, Float> {
            val safeViewW = viewW.coerceAtLeast(1f)
            val safeViewH = viewH.coerceAtLeast(1f)
            val safeBufW = bufW.coerceAtLeast(1).toFloat()
            val safeBufH = bufH.coerceAtLeast(1).toFloat()

            val uView = (tapX / safeViewW).coerceIn(0f, 1f)
            val vView = (tapY / safeViewH).coerceIn(0f, 1f)

            val normRot = ((sensorToDisplayDegrees % 360) + 360) % 360
            val isSwapped = (normRot == 90 || normRot == 270)
            val effBufW = if (isSwapped) safeBufH else safeBufW
            val effBufH = if (isSwapped) safeBufW else safeBufH

            val bufAspect = effBufW / effBufH
            val viewAspect = safeViewW / safeViewH

            var scaleX = 1f
            var scaleY = 1f
            if (viewAspect > bufAspect) {
                // Viewfinder wider than sensor (e.g. XPAN 65:24) -> top & bottom cropped
                scaleY = bufAspect / viewAspect
            } else {
                // Viewfinder narrower than sensor (e.g. X Half 2:3, 4:3 MF) -> left & right cropped
                scaleX = viewAspect / bufAspect
            }

            val sensorU = (0.5f + (uView - 0.5f) * scaleX).coerceIn(0f, 1f)
            val sensorV = (0.5f + (vView - 0.5f) * scaleY).coerceIn(0f, 1f)
            return sensorU to sensorV
        }
    }
}
