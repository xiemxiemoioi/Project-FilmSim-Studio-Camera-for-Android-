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
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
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
import com.filmsim.studio.app.data.Pose3DFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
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
 * - Explicit CAF defaults: CONTROL_AF_MODE_CONTINUOUS_PICTURE (Photo) & CONTROL_AF_MODE_CONTINUOUS_VIDEO (Video)
 *   for AF-capable lenses (Sony IMX686 64MP Main PDAF), with clean AE-only tap metering for Fixed Focus lenses
 *   (13MP 0.6x Ultrawide & Front Camera).
 * - Cover-crop exact Tap-to-Focus mapping + DisplayOrientedMeteringPointFactory + 4s priority lock over 3D Subject AF.
 * - True 0.6x Ultrawide unlocking via [CameraLensManager] (both system logical zoom & discrete back Camera ID,
 *   automatically excluding 5MP Macro lenses).
 * - Per-camera safe FPS negotiation + Video EIS (`CONTROL_VIDEO_STABILIZATION_MODE_ON`) compensating for no OIS
 *   on IMX686 + `EDGE_MODE_OFF` & `NOISE_REDUCTION_MODE_HIGH_QUALITY` for silky Quad-Bayer detail.
 */
class CameraXController(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private val lensManager = CameraLensManager(context)
    private val poseTracker = Pose3DTracker()

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var previewUseCase: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null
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
    private var lastPoseSubmitMs = 0L
    private var lastUserTapFocusMs = 0L
    private var lastSubjectAfMs = 0L
    private var lastSubjectAfX = 0.5f
    private var lastSubjectAfY = 0.5f
    private var displayListenerRegistered = false
    private val focusSequence = AtomicLong(0L)
    private val bindGeneration = AtomicLong(0L)

    @Volatile private var poseTrackingActive: Boolean = false
    @Volatile private var videoModeActive: Boolean = false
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

    private val _pose3D = MutableStateFlow(Pose3DFrame())
    val pose3D: StateFlow<Pose3DFrame> = _pose3D.asStateFlow()

    private val _focusTapState = MutableStateFlow(FocusTapState())
    val focusTapState: StateFlow<FocusTapState> = _focusTapState.asStateFlow()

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
                imageAnalysis?.targetRotation = newRot
                pushComputedRotationTransform()
            }
        }
    }

    /**
     * Strictly gates both 3D Pose inference AND 3D Subject-Aware AF on the user's
     * "Khung xương 3D" toggle — preventing unnecessary PDAF/CAF interference when OFF.
     */
    fun setPoseTrackingEnabled(enabled: Boolean) {
        poseTrackingActive = enabled
        if (!enabled) {
            _pose3D.value = Pose3DFrame(detected = false)
        }
    }

    fun setVideoCapturePriority(isVideoMode: Boolean) {
        if (videoModeActive == isVideoMode) return
        videoModeActive = isVideoMode
        applyDynamicCamera2QualityAndFps()
    }

    fun bindToSurfaceTexture(
        lifecycleOwner: LifecycleOwner,
        surfaceTexture: SurfaceTexture
    ) {
        currentLifecycleOwner = lifecycleOwner
        currentSurfaceTexture = surfaceTexture
        registerDisplayListenerIfNeeded()

        // Discover rear lenses (Main IMX686 + Discrete 0.6x Ultrawide, excluding Macro) once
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

    @OptIn(ExperimentalCamera2Interop::class)
    private fun rebindUseCases() {
        val provider = cameraProvider ?: return
        val owner = currentLifecycleOwner ?: return
        val st = currentSurfaceTexture ?: return
        val generation = bindGeneration.incrementAndGet()

        val targetBackId = if (lensFacing == CameraSelector.LENS_FACING_BACK) activeBackCameraId else null
        var selector = lensManager.buildCameraSelector(lensFacing, targetBackId)

        val hasRequestedCamera = runCatching { provider.hasCamera(selector) }.getOrDefault(false)
        if (!hasRequestedCamera) {
            // Safe fallback to generic lensFacing selector if discrete ID isn't exposed by CameraX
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

        // Inspect target camera AF & FPS characteristics BEFORE building Preview/ImageCapture
        // so CAF and safe FPS range are set cleanly right from the very first frame!
        val preChars = lensManager.readCharacteristics(targetBackId)
        val preSupportsAf = if (targetBackId != null) {
            lensManager.supportsAutoFocus(targetBackId)
        } else {
            !isFrontCamera
        }
        val preFpsRanges = preChars?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.map { it.lower to it.upper }
            .orEmpty()
        val preTargetFps = CameraLensManager.chooseSafeFpsRange(
            fpsRanges = preFpsRanges,
            isVideoMode = videoModeActive,
            isUltraWide = isActiveLensUltraWide
        )

        // Full HD 1920x1080 preview surface for 60fps GPU video recording & silky zoom
        val previewResSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(1920, 1080),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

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
        // Anti-oversharpening & high-quality denoise on Preview (silky Quad-Bayer detail)
        previewExtender.setCaptureRequestOption(
            CaptureRequest.EDGE_MODE,
            CaptureRequest.EDGE_MODE_OFF
        )
        previewExtender.setCaptureRequestOption(
            CaptureRequest.NOISE_REDUCTION_MODE,
            CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
        )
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

            // Create a fresh Surface wrapper bound to the SAME persistent GL SurfaceTexture;
            // only release the old Surface wrapper when CameraX finishes with it (zero disconnect flicker!).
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

        // Prioritize AF convergence (`CAPTURE_MODE_MAXIMIZE_QUALITY`) on handheld IMX686 shots
        // unless explicit FAST burst mode is selected — prevents out-of-focus snaps!
        val cxCaptureMode = when (activeCaptureMode) {
            CaptureMode.FAST -> ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            CaptureMode.STANDARD, CaptureMode.HQ, CaptureMode.HQ_RAW, CaptureMode.UP ->
                ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        }

        val captureBuilder = ImageCapture.Builder()
            .setCaptureMode(cxCaptureMode)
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
            CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
        )
        val capture = captureBuilder.build()
        imageCapture = capture

        // Lightweight non-blocking ImageAnalysis (runs Pose 3D only when user turns ON 3D Skeleton)
        val analysisResSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(480, 360),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                )
            )
            .build()
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisResSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetRotation(currentDisplayRotation)
            .build()
        analysis.setAnalyzer(analysisExecutor) { imageProxy ->
            handleAnalysisFrame(imageProxy)
        }
        imageAnalysis = analysis

        runCatching {
            provider.unbindAll()
            val camera = try {
                provider.bindToLifecycle(owner, selector, preview, capture, analysis)
            } catch (e: Exception) {
                // Graceful fallback if auxiliary lens (e.g., 13MP Ultrawide) restricts 3 concurrent streams
                Log.w(TAG, "3-usecase bind restricted on cameraId=$targetBackId, binding Preview + ImageCapture: ${e.message}")
                provider.bindToLifecycle(owner, selector, preview, capture)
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
            Log.e(TAG, "Failed binding CameraX use cases (cameraId=$targetBackId): ${err.message}")
            // Automatic safe recovery: if discrete ultrawide failed to bind, snap back to main 1x
            if (isActiveLensUltraWide && lensFacing == CameraSelector.LENS_FACING_BACK) {
                isActiveLensUltraWide = false
                activeBackCameraId = lensDiscovery.mainCamera?.cameraId
                _activeZoomRatio.value = 1.0f
                scheduleSafeRebind()
            } else {
                _sensorMetadata.value = _sensorMetadata.value.copy(isLiveActive = false)
                _frameTransform.value = _frameTransform.value.copy(isLiveActive = false)
            }
        }
    }

    private fun handleAnalysisFrame(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        var handedOffToPose = false
        try {
            // ONLY run 3D Pose detection when user explicitly enabled 3D Skeleton overlay!
            // Zero wasted Adreno/CPU cycles and zero CAF interference when OFF.
            if (poseTrackingActive && now - lastPoseSubmitMs >= 65L) {
                lastPoseSubmitMs = now
                handedOffToPose = poseTracker.processImageProxyAsync(
                    imageProxy = imageProxy,
                    isFrontCamera = isFrontCamera,
                    onResult = { poseFrame ->
                        _pose3D.value = poseFrame
                        if (poseFrame.detected) {
                            maybeApplySubjectAwareAeAf(poseFrame)
                        }
                    }
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Analysis frame skipped: ${t.message}")
        } finally {
            if (!handedOffToPose) {
                runCatching { imageProxy.close() }
            }
        }
    }

    /**
     * 3D Subject-Aware AF/AE (strictly gated on 3D Skeleton toggle):
     * - Pauses for 4.0 seconds whenever the user taps to focus manually.
     * - Rate-limited to at most once every 1.5s AND only when subject moves > 12% of frame
     *   so PDAF motors never hunt or stall.
     * - Automatically skipped on Fixed Focus lenses (0.6x Ultrawide / Front).
     */
    private fun maybeApplySubjectAwareAeAf(pose: Pose3DFrame) {
        if (!poseTrackingActive || !activeLensSupportsAf) return
        val now = System.currentTimeMillis()
        if (now - lastUserTapFocusMs < USER_TAP_AF_PRIORITY_MS) return

        val elapsed = now - lastSubjectAfMs
        if (elapsed < SUBJECT_AF_MIN_INTERVAL_MS) return
        val movedDist = hypot(pose.focusX - lastSubjectAfX, pose.focusY - lastSubjectAfY)
        if (lastSubjectAfMs > 0L && movedDist < SUBJECT_AF_MOVE_THRESHOLD) return

        lastSubjectAfMs = now
        lastSubjectAfX = pose.focusX
        lastSubjectAfY = pose.focusY
        mainHandler.post {
            runCatching {
                val cam = boundCamera ?: return@post
                if (!activeLensSupportsAf) return@post
                val display = readDisplay()
                val factory = if (display != null) {
                    DisplayOrientedMeteringPointFactory(display, cam.cameraInfo, 1f, 1f)
                } else {
                    SurfaceOrientedMeteringPointFactory(1f, 1f)
                }
                val point = factory.createPoint(pose.focusX.coerceIn(0f, 1f), pose.focusY.coerceIn(0f, 1f))
                val action = FocusMeteringAction.Builder(
                    point,
                    FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                )
                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                    .build()
                cam.cameraControl.startFocusAndMetering(action)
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
            val bestFpsRange = CameraLensManager.chooseSafeFpsRange(
                fpsRanges = supportedFpsPairs,
                isVideoMode = videoModeActive,
                isUltraWide = isActiveLensUltraWide
            )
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

            // Explicit CAF mode for AF-capable lenses (IMX686 main); never force CAF on Fixed Focus 0.6x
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

            // Force hardware EIS in Video mode (compensating for no OIS on ASUS ROG Phone 5s Sony IMX686!)
            // Keep EIS OFF in Photo mode so still captures retain full wide optical FoV.
            val videoStabModes = chars?.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            val supportsEis = videoStabModes?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true
            if (videoModeActive && supportsEis) {
                opts.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
                )
            } else if (videoStabModes != null &&
                videoStabModes.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
            ) {
                opts.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                )
            }

            // Enable OIS on devices that have it (safe no-op on ROG Phone 5s IMX686)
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
                    "video=$videoModeActive eis=${videoModeActive && supportsEis} fps=$bestFpsRange"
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
            // Front camera: crisp 1x (and 2x if digital zoom supported)
            val frontStops = mutableListOf(LensStop("1x", 24, 1.0f))
            if (maxZoom >= 1.9f) {
                frontStops.add(LensStop("2x", 48, 2.0f.coerceAtMost(maxZoom)))
            }
            _availableLenses.value = frontStops
        }
    }

    /**
     * Switches cleanly between `0.6x • 1x • 2x • 3x`.
     * - Uses seamless zoomRatio when on the same camera ID.
     * - Smoothly rebinds CameraX when jumping between discrete 0.6x Ultrawide ID and 1x Main ID
     *   (e.g., ASUS ROG Phone 5s 13MP 0.6x ↔ 64MP IMX686 1x) without breaking OpenGL texture or LUT.
     */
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
        // On a discrete Ultrawide camera ID, optical native view is zoomRatio = 1.0f even though UI pill is 0.6x!
        val desiredHardwareZoom = if (isActiveLensUltraWide) 1.0f else _activeZoomRatio.value
        val safeHardwareZoom = desiredHardwareZoom.coerceIn(minZ, maxZ)
        cam.cameraControl.setZoomRatio(safeHardwareZoom)
    }

    fun setZoomRatio(ratio: Float) {
        if (isActiveLensUltraWide && ratio >= 0.95f && lensFacing == CameraSelector.LENS_FACING_BACK) {
            // Switching back from discrete 0.6x to 1x+ main lens
            isActiveLensUltraWide = false
            activeBackCameraId = lensDiscovery.mainCamera?.cameraId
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
        if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            activeBackCameraId = lensDiscovery.mainCamera?.cameraId
        }
        currentSensorOrientation = if (isFrontCamera) 270 else 90
        _activeZoomRatio.value = 1.0f
        _pose3D.value = Pose3DFrame(detected = false)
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
        evOffset = ev
        applyHardwareEv(ev)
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
     * Exact Cover-Crop + Display-Oriented Tap-to-Focus / Spot-AE metering.
     *
     * - Pauses 3D Subject-Aware AF for 4.0 seconds so user intent always wins.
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

        lastUserTapFocusMs = System.currentTimeMillis()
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
            // Demo / fallback preview visual feedback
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
                val locked = runCatching { future.get().isFocusSuccessful }.getOrDefault(false)
                if (_focusTapState.value.sequenceId == seq) {
                    _focusTapState.value = _focusTapState.value.copy(
                        status = if (!supportsAf) {
                            FocusRingStatus.AE_ONLY
                        } else if (locked) {
                            FocusRingStatus.LOCKED
                        } else {
                            // Even if contrast/low-light returned soft convergence, settle reticle cleanly
                            FocusRingStatus.LOCKED
                        }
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

    fun captureFullResBitmap(
        onCaptured: (Bitmap, Int) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null || !_sensorMetadata.value.isLiveActive) {
            onError(IllegalStateException("Live camera inactive"))
            return
        }

        capture.targetRotation = readDisplayRotation()

        capture.takePicture(
            cameraExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val rotation = image.imageInfo.rotationDegrees
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (decoded != null) {
                            onCaptured(decoded, rotation)
                        } else {
                            onError(IllegalStateException("Failed to decode captured JPEG"))
                        }
                    } catch (t: Throwable) {
                        onError(t)
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception)
                }
            }
        )
    }

    fun release() {
        bindGeneration.incrementAndGet()
        if (displayListenerRegistered) {
            displayManager?.unregisterDisplayListener(displayListener)
            displayListenerRegistered = false
        }
        runCatching { cameraProvider?.unbindAll() }
        poseTracker.release()
        activeSurface?.release()
        activeSurface = null
        boundCamera = null
        previewUseCase = null
        imageCapture = null
        imageAnalysis = null
        analysisExecutor.shutdownNow()
        cameraExecutor.shutdown()
    }

    private fun mapFlashMode(mode: FlashMode): Int = when (mode) {
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
        FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
    }

    companion object {
        private const val TAG = "CameraXController"
        private const val USER_TAP_AF_PRIORITY_MS = 4000L
        private const val SUBJECT_AF_MIN_INTERVAL_MS = 1500L
        private const val SUBJECT_AF_MOVE_THRESHOLD = 0.12f

        fun defaultLensStops(): List<LensStop> = listOf(
            LensStop("1x", 24, 1.0f),
            LensStop("2x", 48, 2.0f),
            LensStop("3x", 72, 3.0f)
        )
    }
}
