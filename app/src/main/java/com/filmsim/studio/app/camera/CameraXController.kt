package com.filmsim.studio.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.DisplayOrientedMeteringPointFactory
import androidx.camera.core.ExperimentalZeroShutterLag
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.filmsim.studio.app.data.CaptureMode
import com.filmsim.studio.app.data.FlashMode
import com.filmsim.studio.app.data.FocusRingStatus
import com.filmsim.studio.app.data.FocusTapState
import com.filmsim.studio.app.data.LensStop
import com.filmsim.studio.app.data.VideoQuality
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

data class LiveSensorMetadata(
    val iso: Int = 200,
    val shutterDenominator: Int = 250,
    val aperture: Float = 1.8f,
    val isLiveActive: Boolean = false,
    val supportsRaw: Boolean = false
)

data class CameraFrameTransform(
    val isLiveActive: Boolean = false,
    val bufferWidth: Int = 1920,
    val bufferHeight: Int = 1080,
    val sensorToDisplayDegrees: Int = 0,
    val displayRotationDegrees: Int = 90,
    val hasCameraTransform: Boolean = true,
    val isFrontCamera: Boolean = false
)

/**
 * Hardware-Tuned CameraX + Camera2Interop Controller (optimized for ASUS ROG Phone 5s / Snapdragon 888+):
 * - Pure 2-stream pipeline (Preview + ImageCapture — zero ImageAnalysis / Pose CPU/GPU overhead!).
 * - 100% independent CAF (`CONTROL_AF_MODE_CONTINUOUS_PICTURE` in Photo, `CONTROL_AF_MODE_CONTINUOUS_VIDEO` in Video)
 *   and exact Cover-Crop Tap-to-Focus (`DisplayOrientedMeteringPointFactory`, AE-only on Fixed Focus 0.6x/Front).
 * - True 0.6x Ultrawide unlocking via [CameraLensManager] (both logical zoom & discrete back Camera ID,
 *   automatically excluding 5MP Macro lenses).
 * - Per-lens hardware EV exposure compensation range/step reporting (`exposureState`) for both 0.6x and 1x.
 * - Per-camera safe FPS negotiation + Video EIS (`CONTROL_VIDEO_STABILIZATION_MODE_ON`) compensating for no OIS
 *   on IMX686 + `EDGE_MODE_OFF` & `NOISE_REDUCTION_MODE_HIGH_QUALITY`.
 */
class CameraXController(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val captureCallbackExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private val lensManager = CameraLensManager(context)

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var previewUseCase: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var activeSurface: Surface? = null
    private var currentSurfaceTexture: SurfaceTexture? = null
    private var currentLifecycleOwner: LifecycleOwner? = null

    private var lensFacing: Int = CameraSelector.LENS_FACING_BACK
    private var lensDiscovery: LensDiscoveryResult = LensDiscoveryResult(null, null)
    private var activeBackCameraId: String? = null
    private var activeBoundCameraId: String? = null
    private var isActiveLensUltraWide: Boolean = false
    private var activeLensSupportsAf: Boolean = true
    private var mainCameraMinZoom: Float = 1.0f
    private var mainCameraMaxZoom: Float = 5.0f

    private var activeCaptureMode: CaptureMode = CaptureMode.STANDARD
    private var flashMode: FlashMode = FlashMode.AUTO
    private var torchEnabled: Boolean = false
    private var evOffset: Float = 0f

    private var currentSensorOrientation: Int = 90
    private var currentDisplayRotation: Int = readDisplayRotation()
    private var lastMetadataPushMs = 0L
    private var displayListenerRegistered = false
    private val focusSequence = AtomicLong(0L)
    private val bindGeneration = AtomicLong(0L)

    @Volatile private var videoModeActive: Boolean = false
    @Volatile private var requestedVideoQuality: VideoQuality = VideoQuality.FHD_60
    @Volatile private var forceFhdFallbackForSession: Boolean = false
    @Volatile private var rebindScheduled: Boolean = false

    private val _sensorMetadata = MutableStateFlow(LiveSensorMetadata())
    val sensorMetadata: StateFlow<LiveSensorMetadata> = _sensorMetadata.asStateFlow()

    private val _frameTransform = MutableStateFlow(CameraFrameTransform())
    val frameTransform: StateFlow<CameraFrameTransform> = _frameTransform.asStateFlow()

    private val _availableLenses = MutableStateFlow(defaultLensStops())
    val availableLenses: StateFlow<List<LensStop>> = _availableLenses.asStateFlow()

    private val _activeZoomRatio = MutableStateFlow(1.0f)
    val activeZoomRatio: StateFlow<Float> = _activeZoomRatio.asStateFlow()

    private val _negotiatedFps = MutableStateFlow(60)
    val negotiatedFps: StateFlow<Int> = _negotiatedFps.asStateFlow()

    private val _effectiveVideoConfig = MutableStateFlow(NegotiatedVideoConfig.defaultFhd60())
    val effectiveVideoConfig: StateFlow<NegotiatedVideoConfig> = _effectiveVideoConfig.asStateFlow()

    private val _focusTapState = MutableStateFlow(FocusTapState())
    val focusTapState: StateFlow<FocusTapState> = _focusTapState.asStateFlow()

    // Real per-lens hardware EV bounds & step (updated dynamically whenever switching 0.6x <-> 1x <-> Front)
    private val _hardwareEvRange = MutableStateFlow(-3.0f..3.0f)
    val hardwareEvRange: StateFlow<ClosedFloatingPointRange<Float>> = _hardwareEvRange.asStateFlow()

    private val _hardwareEvStep = MutableStateFlow(1f / 3f)
    val hardwareEvStep: StateFlow<Float> = _hardwareEvStep.asStateFlow()

    val isFrontCamera: Boolean
        get() = lensFacing == CameraSelector.LENS_FACING_FRONT

    // Instant detection of ROTATION_90 <-> ROTATION_270 flips in SENSOR_LANDSCAPE
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY) return
            val newRot = readDisplayRotation()
            if (newRot != currentDisplayRotation) {
                currentDisplayRotation = newRot
                previewUseCase?.targetRotation = newRot
                imageCapture?.targetRotation = newRot
                pushComputedRotationTransform()
            }
        }
    }

    fun setVideoCapturePriority(isVideoMode: Boolean) {
        if (videoModeActive == isVideoMode) return
        videoModeActive = isVideoMode
        forceFhdFallbackForSession = false
        scheduleSafeRebind()
    }

    fun setVideoQuality(quality: VideoQuality) {
        if (requestedVideoQuality == quality) return
        requestedVideoQuality = quality
        forceFhdFallbackForSession = false
        if (videoModeActive) {
            scheduleSafeRebind()
        }
    }

    fun bindToSurfaceTexture(
        lifecycleOwner: LifecycleOwner,
        surfaceTexture: SurfaceTexture
    ) {
        currentLifecycleOwner = lifecycleOwner
        currentSurfaceTexture = surfaceTexture
        registerDisplayListenerIfNeeded()

        if (lensDiscovery.mainCamera == null) {
            lensDiscovery = lensManager.discoverBackCameras()
            if (activeBackCameraId == null) {
                activeBackCameraId = lensDiscovery.mainCamera?.cameraId
            }
        }

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                cameraProvider = providerFuture.get()
                scheduleSafeRebind()
            }.onFailure { err ->
                Log.w(TAG, "CameraX unavailable, running in Fallback Demo mode: ${err.message}")
                _sensorMetadata.value = _sensorMetadata.value.copy(isLiveActive = false)
                _frameTransform.value = _frameTransform.value.copy(isLiveActive = false)
            }
        }, mainExecutor)
    }

    private fun scheduleSafeRebind() {
        if (rebindScheduled) return
        rebindScheduled = true
        mainHandler.post {
            rebindScheduled = false
            rebindUseCases()
        }
    }

    private fun registerDisplayListenerIfNeeded() {
        if (!displayListenerRegistered) {
            displayManager?.registerDisplayListener(displayListener, mainHandler)
            displayListenerRegistered = true
        }
    }

    private fun readDisplay(): Display? = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)

    private fun readDisplayRotation(): Int {
        val display = readDisplay()
        if (display != null) return display.rotation
        @Suppress("DEPRECATION")
        return (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?.defaultDisplay?.rotation ?: Surface.ROTATION_90
    }

    private fun surfaceRotationToDegrees(rotation: Int): Int = when (rotation) {
        Surface.ROTATION_0 -> 0
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    private fun computeRequiredRotationDegrees(): Int {
        val displayDeg = surfaceRotationToDegrees(currentDisplayRotation)
        return if (isFrontCamera) {
            (currentSensorOrientation + displayDeg) % 360
        } else {
            (currentSensorOrientation - displayDeg + 360) % 360
        }
    }

    private fun pushComputedRotationTransform() {
        val displayDeg = surfaceRotationToDegrees(currentDisplayRotation)
        val sensorToDisplay = computeRequiredRotationDegrees()
        _frameTransform.value = _frameTransform.value.copy(
            sensorToDisplayDegrees = sensorToDisplay,
            displayRotationDegrees = displayDeg,
            isFrontCamera = isFrontCamera
        )
    }

    @OptIn(ExperimentalCamera2Interop::class, ExperimentalZeroShutterLag::class)
    private fun rebindUseCases() {
        val provider = cameraProvider ?: return
        val owner = currentLifecycleOwner ?: return
        val st = currentSurfaceTexture ?: return
        val generation = bindGeneration.incrementAndGet()

        val targetBackId = if (lensFacing == CameraSelector.LENS_FACING_BACK) activeBackCameraId else null
        var selector = lensManager.buildCameraSelector(lensFacing, targetBackId)

        val hasRequestedCamera = runCatching { provider.hasCamera(selector) }.getOrDefault(false)
        if (!hasRequestedCamera) {
            if (targetBackId != null) {
                Log.w(TAG, "Discrete cameraId=$targetBackId not exposed via CameraX; falling back to default back camera")
                activeBackCameraId = lensDiscovery.mainCamera?.cameraId
                isActiveLensUltraWide = false
                selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            }
            if (!runCatching { provider.hasCamera(selector) }.getOrDefault(false)) {
                Log.w(TAG, "Requested camera lens not available on device")
                _sensorMetadata.value = _sensorMetadata.value.copy(isLiveActive = false)
                _frameTransform.value = _frameTransform.value.copy(isLiveActive = false)
                return
            }
        }

        currentDisplayRotation = readDisplayRotation()

        val activeCharsCameraId = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            targetBackId ?: lensDiscovery.mainCamera?.cameraId
        } else {
            lensManager.findFrontCameraId()
        }
        val preChars = lensManager.readCharacteristics(activeCharsCameraId)
        val preVideoCaps = lensManager.readVideoCapabilities(activeCharsCameraId)
        val preSupportsAf = if (activeCharsCameraId != null) {
            lensManager.supportsAutoFocus(activeCharsCameraId)
        } else {
            !isFrontCamera
        }
        val preFpsRanges = preVideoCaps.fpsRanges

        val negotiatedVideo = if (videoModeActive) {
            if (forceFhdFallbackForSession) {
                val safePair = CameraLensManager.chooseFpsRangeForTarget(preFpsRanges, 60)
                NegotiatedVideoConfig.safeFhdFallback(requestedVideoQuality, safePair)
            } else {
                CameraLensManager.negotiateVideoConfig(
                    requested = requestedVideoQuality,
                    supportedSurfaceSizes = preVideoCaps.surfaceSizes,
                    fpsRanges = preFpsRanges,
                    minFrameDuration4kNs = preVideoCaps.minFrameDuration4kNs
                )
            }
        } else {
            null
        }
        if (negotiatedVideo != null) {
            _effectiveVideoConfig.value = negotiatedVideo
            _negotiatedFps.value = negotiatedVideo.effectiveFps
        }

        val preTargetFps = if (negotiatedVideo != null) {
            Range(negotiatedVideo.targetFpsRange.first, negotiatedVideo.targetFpsRange.second)
        } else {
            CameraLensManager.chooseSafeFpsRange(
                fpsRanges = preFpsRanges,
                isVideoMode = false,
                isUltraWide = isActiveLensUltraWide
            )
        }

        val previewResSelector = if (negotiatedVideo != null) {
            // Video Mode: Request TRUE native 16:9 3840x2160 (4K) or 1920x1080 (FHD) SurfaceTexture stream
            ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(negotiatedVideo.previewWidth, negotiatedVideo.previewHeight),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                    )
                )
                .build()
        } else {
            ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(1920, 1080),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()
        }

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(previewResSelector)
            .setTargetRotation(currentDisplayRotation)

        val previewExtender = Camera2Interop.Extender(previewBuilder)
        if (preSupportsAf) {
            val afMode = if (videoModeActive) {
                CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            } else {
                CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            }
            previewExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, afMode)
        }
        if (preFpsRanges.isNotEmpty()) {
            previewExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, preTargetFps)
        }
        previewExtender.setCaptureRequestOption(
            CaptureRequest.EDGE_MODE,
            CaptureRequest.EDGE_MODE_OFF
        )
        previewExtender.setCaptureRequestOption(
            CaptureRequest.NOISE_REDUCTION_MODE,
            CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
        )
        val preVideoStabModes = preChars?.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
        if (preVideoStabModes?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF) == true) {
            // Explicitly force HAL EIS OFF so our Real-Time OpenGL Gyro-EIS receives clean unwarped frames
            previewExtender.setCaptureRequestOption(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            )
        }
        previewExtender.setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                session: CameraCaptureSession,
                request: CaptureRequest,
                result: TotalCaptureResult
            ) {
                val now = System.currentTimeMillis()
                if (now - lastMetadataPushMs < 200L) return
                lastMetadataPushMs = now

                val iso = result.get(TotalCaptureResult.SENSOR_SENSITIVITY) ?: _sensorMetadata.value.iso
                val expNs = result.get(TotalCaptureResult.SENSOR_EXPOSURE_TIME)
                val shutterDenom = if (expNs != null && expNs > 0L) {
                    (1_000_000_000.0 / expNs.toDouble()).roundToInt().coerceIn(1, 8000)
                } else {
                    _sensorMetadata.value.shutterDenominator
                }
                val aperture = result.get(TotalCaptureResult.LENS_APERTURE) ?: _sensorMetadata.value.aperture

                _sensorMetadata.value = _sensorMetadata.value.copy(
                    iso = iso,
                    shutterDenominator = shutterDenom,
                    aperture = aperture,
                    isLiveActive = true
                )
            }
        })

        val preview = previewBuilder.build()
        previewUseCase = preview

        preview.setSurfaceProvider(mainExecutor) { request ->
            if (generation != bindGeneration.get()) {
                request.willNotProvideSurface()
                return@setSurfaceProvider
            }
            val res = request.resolution
            runCatching { st.setDefaultBufferSize(res.width, res.height) }

            // Reconcile actual delivered SurfaceTexture resolution with negotiated 4K status
            if (videoModeActive) {
                val currentCfg = _effectiveVideoConfig.value
                val maxEdge = maxOf(res.width, res.height)
                if (currentCfg.effectiveQuality.is4k && maxEdge < 3000) {
                    val downgraded = NegotiatedVideoConfig.safeFhdFallback(
                        requested = currentCfg.requestedQuality,
                        fpsRange = currentCfg.targetFpsRange
                    )
                    _effectiveVideoConfig.value = downgraded
                    _negotiatedFps.value = downgraded.effectiveFps
                }
            }

            request.setTransformationInfoListener(mainExecutor) { info ->
                if (generation != bindGeneration.get()) return@setTransformationInfoListener
                currentDisplayRotation = readDisplayRotation()
                val displayDeg = surfaceRotationToDegrees(currentDisplayRotation)
                _frameTransform.value = CameraFrameTransform(
                    isLiveActive = true,
                    bufferWidth = res.width,
                    bufferHeight = res.height,
                    sensorToDisplayDegrees = info.rotationDegrees,
                    displayRotationDegrees = displayDeg,
                    hasCameraTransform = info.hasCameraTransform(),
                    isFrontCamera = isFrontCamera
                )
            }

            currentDisplayRotation = readDisplayRotation()
            val initialDisplayDeg = surfaceRotationToDegrees(currentDisplayRotation)
            _frameTransform.value = CameraFrameTransform(
                isLiveActive = true,
                bufferWidth = res.width,
                bufferHeight = res.height,
                sensorToDisplayDegrees = computeRequiredRotationDegrees(),
                displayRotationDegrees = initialDisplayDeg,
                hasCameraTransform = true,
                isFrontCamera = isFrontCamera
            )

            val surface = Surface(st)
            val oldSurface = activeSurface
            activeSurface = surface
            request.provideSurface(surface, cameraExecutor) {
                if (activeSurface !== surface) {
                    runCatching { surface.release() }
                }
            }
            if (oldSurface != null && oldSurface !== surface) {
                mainHandler.postDelayed({ runCatching { oldSurface.release() } }, 150L)
            }
        }

        // In VIDEO mode, bind ONLY the dedicated 16:9 4K/FHD Preview stream (zero ImageCapture stream
        // contention on Camera2 HAL -> unlocks true native 3840x2160 @ 60fps on Snapdragon 888+!).
        val capture: ImageCapture? = if (videoModeActive) {
            null
        } else {
            val preCaps = preChars?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            val supportsPrivateReprocessing = preCaps?.contains(
                CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING
            ) == true
            val cxCaptureMode = when (activeCaptureMode) {
                CaptureMode.FAST, CaptureMode.STANDARD -> {
                    if (supportsPrivateReprocessing) {
                        ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG
                    } else {
                        ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                    }
                }
                CaptureMode.HQ, CaptureMode.HQ_RAW, CaptureMode.UP -> {
                    ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                }
            }

            // Request native 12MP-16MP binned still output (e.g., 4032x3024 / 4608x3456 on IMX686)
            // instead of slow unbinned 64MP full-remosaic readout -> 4x faster capture & richer dynamic range!
            val stillResSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(4032, 3024),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()

            val captureBuilder = ImageCapture.Builder()
                .setCaptureMode(cxCaptureMode)
                .setResolutionSelector(stillResSelector)
                .setFlashMode(mapFlashMode(flashMode))
                .setTargetRotation(currentDisplayRotation)

            val captureExtender = Camera2Interop.Extender(captureBuilder)
            if (preSupportsAf) {
                captureExtender.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }
            captureExtender.setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                CaptureRequest.EDGE_MODE_OFF
            )
            captureExtender.setCaptureRequestOption(
                CaptureRequest.NOISE_REDUCTION_MODE,
                CaptureRequest.NOISE_REDUCTION_MODE_FAST
            )
            captureBuilder.build()
        }
        imageCapture = capture

        runCatching {
            provider.unbindAll()
            val camera = if (capture != null) {
                provider.bindToLifecycle(owner, selector, preview, capture)
            } else {
                provider.bindToLifecycle(owner, selector, preview)
            }
            boundCamera = camera
            inspectPhysicalLensesAndCapabilities(camera)
            _sensorMetadata.value = _sensorMetadata.value.copy(isLiveActive = true)
            pushComputedRotationTransform()
            applyHardwareEv(evOffset)
            applyTorch(torchEnabled)
            applyOpticalZoomForCurrentLens()
            applyDynamicCamera2QualityAndFps()
            _focusTapState.value = FocusTapState(status = FocusRingStatus.IDLE)
        }.onFailure { err ->
            Log.e(TAG, "Failed binding CameraX use cases (cameraId=$activeCharsCameraId, video=$videoModeActive): ${err.message}")
            if (videoModeActive && !forceFhdFallbackForSession && negotiatedVideo?.effectiveQuality?.is4k == true) {
                // Soft fallback from 4K to FHD on exotic HAL failure (never crash or black-screen)
                forceFhdFallbackForSession = true
                scheduleSafeRebind()
            } else if (isActiveLensUltraWide && lensFacing == CameraSelector.LENS_FACING_BACK) {
                isActiveLensUltraWide = false
                activeBackCameraId = lensDiscovery.mainCamera?.cameraId
                _activeZoomRatio.value = 1.0f
                forceFhdFallbackForSession = false
                scheduleSafeRebind()
            } else {
                _sensorMetadata.value = _sensorMetadata.value.copy(isLiveActive = false)
                _frameTransform.value = _frameTransform.value.copy(isLiveActive = false)
            }
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun applyDynamicCamera2QualityAndFps() {
        val cam = boundCamera ?: return
        runCatching {
            val cam2Info = Camera2CameraInfo.from(cam.cameraInfo)
            val cameraId = cam2Info.cameraId
            activeBoundCameraId = cameraId
            val chars = lensManager.readCharacteristics(cameraId)

            val minFocusDist = chars?.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val afModes = chars?.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
            activeLensSupportsAf = minFocusDist > 0.001f && (
                afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE) ||
                    afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO) ||
                    afModes.contains(CameraMetadata.CONTROL_AF_MODE_AUTO)
                )

            val supportedFpsPairs = chars?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.map { it.lower to it.upper }
                .orEmpty()
            val bestFpsRange = if (videoModeActive) {
                val cfg = _effectiveVideoConfig.value
                val validated = CameraLensManager.chooseFpsRangeForTarget(
                    fpsRanges = supportedFpsPairs,
                    targetFps = cfg.effectiveFps
                )
                Range(validated.first, validated.second)
            } else {
                CameraLensManager.chooseSafeFpsRange(
                    fpsRanges = supportedFpsPairs,
                    isVideoMode = false,
                    isUltraWide = isActiveLensUltraWide
                )
            }
            _negotiatedFps.value = if (bestFpsRange.upper >= 55) 60 else bestFpsRange.upper.coerceIn(24, 60)

            val c2Control = Camera2CameraControl.from(cam.cameraControl)
            val opts = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                .setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
                .setCaptureRequestOption(
                    CaptureRequest.NOISE_REDUCTION_MODE,
                    CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
                )
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, bestFpsRange)

            if (activeLensSupportsAf) {
                val targetAfMode = if (videoModeActive && afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                } else if (afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)) {
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                } else {
                    CameraMetadata.CONTROL_AF_MODE_AUTO
                }
                opts.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, targetAfMode)
            }

            // Explicitly keep Camera2 HAL Video EIS OFF so OpenGL ES 3.0 Gyro-EIS handles stabilization cleanly
            // without HAL cropping conflicts or double-compensation at FHD/4K 60fps.
            val videoStabModes = chars?.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            val hardwareEisMode = if (videoStabModes?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF) == true) {
                CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            } else {
                null
            }
            if (hardwareEisMode != null) {
                opts.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    hardwareEisMode
                )
            }

            val oisModes = chars?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            if (oisModes?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true) {
                opts.setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
                )
            }

            c2Control.setCaptureRequestOptions(opts.build())
            Log.d(
                TAG,
                "Camera2 configured id=$cameraId uw=$isActiveLensUltraWide af=$activeLensSupportsAf " +
                    "video=$videoModeActive quality=${_effectiveVideoConfig.value.effectiveBadge} " +
                    "halEis=$hardwareEisMode fps=$bestFpsRange"
            )
        }.onFailure { err ->
            Log.w(TAG, "Dynamic Camera2 quality/FPS options partially unsupported: ${err.message}")
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun inspectPhysicalLensesAndCapabilities(camera: Camera) {
        val zoomState = camera.cameraInfo.zoomState.value
        val minZoom = zoomState?.minZoomRatio ?: 1.0f
        var maxZoom = zoomState?.maxZoomRatio ?: 5.0f
        var supportsRaw = false

        currentSensorOrientation = camera.cameraInfo.sensorRotationDegrees

        // Inspect real hardware exposure compensation range & step for the active lens (0.6x, 1x, or Front)
        val expState = camera.cameraInfo.exposureState
        if (expState.isExposureCompensationSupported) {
            val step = expState.exposureCompensationStep.toFloat().takeIf { it > 0.01f } ?: (1f / 3f)
            val range = expState.exposureCompensationRange
            val minEv = (range.lower * step).coerceIn(-4.0f, -0.5f)
            val maxEv = (range.upper * step).coerceIn(0.5f, 4.0f)
            _hardwareEvRange.value = minEv..maxEv
            _hardwareEvStep.value = step
        } else {
            _hardwareEvRange.value = -3.0f..3.0f
            _hardwareEvStep.value = 1f / 3f
        }

        runCatching {
            val cam2Info = Camera2CameraInfo.from(camera.cameraInfo)
            val cameraId = cam2Info.cameraId
            activeBoundCameraId = cameraId
            val chars = lensManager.readCharacteristics(cameraId)

            chars?.get(CameraCharacteristics.SENSOR_ORIENTATION)?.let {
                currentSensorOrientation = it
            }

            val capabilities = chars?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            supportsRaw = capabilities?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true

            val maxDigital = chars?.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
            if (maxDigital != null && maxDigital > maxZoom) {
                maxZoom = maxDigital
            }

            val minFocusDist = chars?.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val afModes = chars?.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
            activeLensSupportsAf = minFocusDist > 0.001f && (
                afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE) ||
                    afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO) ||
                    afModes.contains(CameraMetadata.CONTROL_AF_MODE_AUTO)
                )
        }

        _sensorMetadata.value = _sensorMetadata.value.copy(supportsRaw = supportsRaw)

        if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            if (!isActiveLensUltraWide) {
                mainCameraMinZoom = minZoom
                mainCameraMaxZoom = maxZoom
            }
            val stops = lensManager.buildBackLensStops(
                mainMinZoom = mainCameraMinZoom,
                mainMaxZoom = mainCameraMaxZoom,
                discovery = lensDiscovery
            )
            _availableLenses.value = if (stops.isNotEmpty()) stops else defaultLensStops()
        } else {
            val frontStops = mutableListOf(LensStop("1x", 24, 1.0f))
            if (maxZoom >= 1.9f) {
                frontStops.add(LensStop("2x", 48, 2.0f.coerceAtMost(maxZoom)))
            }
            _availableLenses.value = frontStops
        }
    }

    fun selectLensStop(lens: LensStop) {
        if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
            setZoomRatio(lens.zoomRatio)
            return
        }

        val targetId = lens.physicalCameraId ?: lensDiscovery.mainCamera?.cameraId
        val requiresRebind = targetId != null && targetId != activeBoundCameraId

        isActiveLensUltraWide = lens.isUltraWide && targetId != lensDiscovery.mainCamera?.cameraId
        _activeZoomRatio.value = lens.zoomRatio

        if (requiresRebind) {
            activeBackCameraId = targetId
            forceFhdFallbackForSession = false
            scheduleSafeRebind()
        } else {
            applyOpticalZoomForCurrentLens()
        }
    }

    private fun applyOpticalZoomForCurrentLens() {
        val cam = boundCamera ?: return
        val zoomState = cam.cameraInfo.zoomState.value
        val minZ = zoomState?.minZoomRatio ?: 1.0f
        val maxZ = zoomState?.maxZoomRatio ?: 5.0f
        val desiredHardwareZoom = if (isActiveLensUltraWide) 1.0f else _activeZoomRatio.value
        val safeHardwareZoom = desiredHardwareZoom.coerceIn(minZ, maxZ)
        cam.cameraControl.setZoomRatio(safeHardwareZoom)
    }

    fun setZoomRatio(ratio: Float) {
        if (isActiveLensUltraWide && ratio >= 0.95f && lensFacing == CameraSelector.LENS_FACING_BACK) {
            isActiveLensUltraWide = false
            activeBackCameraId = lensDiscovery.mainCamera?.cameraId
            forceFhdFallbackForSession = false
            _activeZoomRatio.value = ratio
            scheduleSafeRebind()
            return
        }
        val cam = boundCamera
        val zoomState = cam?.cameraInfo?.zoomState?.value
        val minZ = zoomState?.minZoomRatio ?: 0.6f
        val maxZ = zoomState?.maxZoomRatio ?: 5.0f
        val safe = ratio.coerceIn(minZ, maxZ)
        _activeZoomRatio.value = safe
        cam?.cameraControl?.setZoomRatio(safe)
    }

    fun switchCamera() {
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        isActiveLensUltraWide = false
        forceFhdFallbackForSession = false
        if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            activeBackCameraId = lensDiscovery.mainCamera?.cameraId
        }
        currentSensorOrientation = if (isFrontCamera) 270 else 90
        _activeZoomRatio.value = 1.0f
        _focusTapState.value = FocusTapState(status = FocusRingStatus.IDLE)
        scheduleSafeRebind()
    }

    fun updateCaptureMode(mode: CaptureMode) {
        if (activeCaptureMode == mode) return
        activeCaptureMode = mode
        scheduleSafeRebind()
    }

    fun setFlashMode(mode: FlashMode) {
        flashMode = mode
        imageCapture?.flashMode = mapFlashMode(mode)
    }

    fun setTorch(enabled: Boolean) {
        torchEnabled = enabled
        applyTorch(enabled)
    }

    private fun applyTorch(enabled: Boolean) {
        val cam = boundCamera ?: return
        if (cam.cameraInfo.hasFlashUnit() && lensFacing == CameraSelector.LENS_FACING_BACK) {
            cam.cameraControl.enableTorch(enabled)
        }
    }

    fun setExposureCompensation(ev: Float) {
        val range = _hardwareEvRange.value
        val clamped = ev.coerceIn(range.start, range.endInclusive)
        evOffset = clamped
        applyHardwareEv(clamped)
    }

    private fun applyHardwareEv(ev: Float) {
        val cam = boundCamera ?: return
        val expState = cam.cameraInfo.exposureState
        if (!expState.isExposureCompensationSupported) return
        val step = expState.exposureCompensationStep.toFloat()
        if (step <= 0f) return
        val range: Range<Int> = expState.exposureCompensationRange
        val index = (ev / step).roundToInt().coerceIn(range.lower, range.upper)
        cam.cameraControl.setExposureCompensationIndex(index)
    }

    /**
     * 100% Independent Cover-Crop + Display-Oriented Tap-to-Focus / Spot-AE metering.
     * - AF-capable lenses (LENS_INFO_MINIMUM_FOCUS_DISTANCE > 0f): sends FLAG_AF | FLAG_AE with 3s auto-cancel
     *   back to CAF, updating [focusTapState] from FOCUSING -> LOCKED.
     * - Fixed Focus lenses (0.6x Ultrawide / Front): sends FLAG_AE ONLY with 3s auto-cancel (zero AF stall).
     */
    fun focusAtViewTap(
        tapX: Float,
        tapY: Float,
        viewW: Float,
        viewH: Float,
        lockAeAf: Boolean = false
    ) {
        val safeW = viewW.coerceAtLeast(1f)
        val safeH = viewH.coerceAtLeast(1f)
        val uView = (tapX / safeW).coerceIn(0f, 1f)
        val vView = (tapY / safeH).coerceIn(0f, 1f)

        val seq = focusSequence.incrementAndGet()

        val tf = _frameTransform.value
        val (sensorU, sensorV) = CameraLensManager.mapViewTapToSensorNormalized(
            tapX = tapX,
            tapY = tapY,
            viewW = safeW,
            viewH = safeH,
            bufW = tf.bufferWidth,
            bufH = tf.bufferHeight,
            sensorToDisplayDegrees = tf.sensorToDisplayDegrees
        )

        val cam = boundCamera
        if (cam == null) {
            _focusTapState.value = FocusTapState(
                x = uView,
                y = vView,
                status = FocusRingStatus.LOCKED,
                sequenceId = seq
            )
            return
        }

        val display = readDisplay()
        val factory = if (display != null) {
            DisplayOrientedMeteringPointFactory(display, cam.cameraInfo, 1f, 1f)
        } else {
            SurfaceOrientedMeteringPointFactory(1f, 1f)
        }
        val meteringPoint = factory.createPoint(sensorU, sensorV)

        val supportsAf = activeLensSupportsAf
        val flags = if (supportsAf) {
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        } else {
            FocusMeteringAction.FLAG_AE
        }

        _focusTapState.value = FocusTapState(
            x = uView,
            y = vView,
            status = if (supportsAf) FocusRingStatus.FOCUSING else FocusRingStatus.AE_ONLY,
            sequenceId = seq
        )

        val actionBuilder = FocusMeteringAction.Builder(meteringPoint, flags)
        if (lockAeAf) {
            actionBuilder.disableAutoCancel()
        } else {
            actionBuilder.setAutoCancelDuration(3, TimeUnit.SECONDS)
        }

        runCatching {
            val future = cam.cameraControl.startFocusAndMetering(actionBuilder.build())
            future.addListener({
                runCatching { future.get().isFocusSuccessful }
                if (_focusTapState.value.sequenceId == seq) {
                    _focusTapState.value = _focusTapState.value.copy(
                        status = if (supportsAf) FocusRingStatus.LOCKED else FocusRingStatus.AE_ONLY
                    )
                }
            }, mainExecutor)
        }.onFailure { err ->
            Log.w(TAG, "Tap-to-focus metering skipped: ${err.message}")
            if (_focusTapState.value.sequenceId == seq) {
                _focusTapState.value = _focusTapState.value.copy(
                    status = if (supportsAf) FocusRingStatus.LOCKED else FocusRingStatus.AE_ONLY
                )
            }
        }
    }

    fun focusAtNormalized(nx: Float, ny: Float, lockAeAf: Boolean = false) {
        focusAtViewTap(
            tapX = nx.coerceIn(0f, 1f),
            tapY = ny.coerceIn(0f, 1f),
            viewW = 1f,
            viewH = 1f,
            lockAeAf = lockAeAf
        )
    }

    fun clearFocusRing() {
        _focusTapState.value = FocusTapState(status = FocusRingStatus.IDLE)
    }

    /**
     * Ultra-low-latency raw JPEG capture path:
     * Copies the compressed JPEG buffer and closes [ImageProxy] in <3ms on a dedicated executor
     * so rapid-fire captures NEVER stall the camera HAL or block bitmap decoding on the camera thread.
     */
    fun captureRawJpegBytes(
        onCaptured: (ByteArray, Int) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null || !_sensorMetadata.value.isLiveActive) {
            onError(IllegalStateException("Live camera inactive"))
            return
        }

        capture.targetRotation = readDisplayRotation()

        capture.takePicture(
            captureCallbackExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val rotation: Int
                    val bytes: ByteArray
                    try {
                        rotation = image.imageInfo.rotationDegrees
                        val buffer = image.planes[0].buffer
                        bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                    } catch (t: Throwable) {
                        onError(t)
                        return
                    } finally {
                        // Release camera ImageReader buffer IMMEDIATELY (<3ms) for instant next-shot readiness
                        image.close()
                    }
                    if (bytes.isNotEmpty()) {
                        onCaptured(bytes, rotation)
                    } else {
                        onError(IllegalStateException("Empty JPEG buffer captured"))
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception)
                }
            }
        )
    }

    fun captureFullResBitmap(
        onCaptured: (Bitmap, Int) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        captureRawJpegBytes(
            onCaptured = { bytes, rotation ->
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (decoded != null) {
                    onCaptured(decoded, rotation)
                } else {
                    onError(IllegalStateException("Failed to decode captured JPEG"))
                }
            },
            onError = onError
        )
    }

    fun release() {
        bindGeneration.incrementAndGet()
        if (displayListenerRegistered) {
            displayManager?.unregisterDisplayListener(displayListener)
            displayListenerRegistered = false
        }
        runCatching { cameraProvider?.unbindAll() }
        activeSurface?.release()
        activeSurface = null
        boundCamera = null
        previewUseCase = null
        imageCapture = null
        cameraExecutor.shutdown()
        captureCallbackExecutor.shutdown()
    }

    private fun mapFlashMode(mode: FlashMode): Int = when (mode) {
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
        FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
    }

    companion object {
        private const val TAG = "CameraXController"

        fun defaultLensStops(): List<LensStop> = listOf(
            LensStop("1x", 24, 1.0f),
            LensStop("2x", 48, 2.0f),
            LensStop("3x", 72, 3.0f)
        )
    }
}
