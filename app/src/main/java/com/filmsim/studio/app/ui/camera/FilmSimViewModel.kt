package com.filmsim.studio.app.ui.camera

import android.Manifest
import android.app.Application
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.filmsim.studio.app.camera.CameraXController
import com.filmsim.studio.app.camera.DeviceTelemetry
import com.filmsim.studio.app.camera.FilmVideoRecorder
import com.filmsim.studio.app.camera.GalleryMediaListUtils
import com.filmsim.studio.app.camera.MediaDeleteResult
import com.filmsim.studio.app.camera.MediaStoreSaver
import com.filmsim.studio.app.camera.NegotiatedVideoConfig
import com.filmsim.studio.app.camera.NikonShutterAudioEngine
import com.filmsim.studio.app.data.AppDestination
import com.filmsim.studio.app.data.AppPreferences
import com.filmsim.studio.app.data.AppSettings
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.CaptureMode
import com.filmsim.studio.app.data.CapturedPhoto
import com.filmsim.studio.app.data.FilmPreset
import com.filmsim.studio.app.data.FilmPresets
import com.filmsim.studio.app.data.FlashMode
import com.filmsim.studio.app.data.FocusTapState
import com.filmsim.studio.app.data.GridMode
import com.filmsim.studio.app.data.LensStop
import com.filmsim.studio.app.data.LutCategory
import com.filmsim.studio.app.data.LutRepository
import com.filmsim.studio.app.data.MediaCaptureType
import com.filmsim.studio.app.data.ShutterSoundMode
import com.filmsim.studio.app.data.TelemetryState
import com.filmsim.studio.app.data.TimerMode
import com.filmsim.studio.app.data.VideoQuality
import com.filmsim.studio.app.data.VideoStabilizationMode
import com.filmsim.studio.app.data.WatermarkStyle
import com.filmsim.studio.app.gl.CapturePostProcessConfig
import com.filmsim.studio.app.gl.FallbackSceneGenerator
import com.filmsim.studio.app.gl.FilmGlEngine
import com.filmsim.studio.app.gl.OffscreenFilmProcessor
import com.filmsim.studio.app.i18n.AppLanguage
import com.filmsim.studio.app.i18n.LocalizationManager
import com.filmsim.studio.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.roundToInt

enum class GalleryViewMode {
    CLOSED,
    FULLSCREEN,
    GRID
}

data class PendingDeleteConsent(
    val photo: CapturedPhoto,
    val pageIndex: Int,
    val intentSender: IntentSender
)

data class FilmSimUiState(
    val destination: AppDestination = AppDestination.CAMERA,
    val showLaunchZIntro: Boolean = true,
    val splashProgress: Float = 1f,
    val settings: AppSettings = AppSettings(),
    val activeBodyMode: CameraMode = CameraMode.X100VI,
    val customPresets: List<FilmPreset> = emptyList(),
    val selectedCategory: LutCategory = LutCategory.ALL,
    val telemetry: TelemetryState = TelemetryState(),
    val availableLenses: List<LensStop> = CameraXController.defaultLensStops(),
    val activeZoomRatio: Float = 1.0f,
    val negotiatedFps: Int = 60,
    val effectiveVideoConfig: NegotiatedVideoConfig = NegotiatedVideoConfig.defaultFhd60(),
    val hardwareEvRange: ClosedFloatingPointRange<Float> = -3.0f..3.0f,
    val hardwareEvStep: Float = 1f / 3f,
    val focusTapState: FocusTapState = FocusTapState(),
    val recentPhotos: List<CapturedPhoto> = emptyList(),
    val isFrontCamera: Boolean = false,
    val pendingCaptureCount: Int = 0,
    val isShowingOriginal: Boolean = false,
    val isGradingImportedPhoto: Boolean = false,
    val showQuickFilterToast: Boolean = false,
    val isLutDrawerOpen: Boolean = false,
    val activeLutSheetTab: Int = 0, // 0 = LUT Màu, 1 = Chỉnh Màu
    val isMenuOpen: Boolean = false,
    val timerCountdownSec: Int = 0,
    val batchImportProgress: Float? = null,
    val isCameraPoweredOn: Boolean = true,
    val isCameraBooting: Boolean = false,
    val winderRotationCount: Int = 0,
    val galleryViewMode: GalleryViewMode = GalleryViewMode.CLOSED,
    val galleryInitialIndex: Int = 0,
    val pendingDeleteConsent: PendingDeleteConsent? = null,
    val showSettingsDialog: Boolean = false,
    val showManageColorsDialog: Boolean = false,
    val showChangelogDialog: Boolean = false,
    val showWidgetsDialog: Boolean = false,
    val showReloadRollDialog: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val mediaCaptureType: MediaCaptureType = MediaCaptureType.PHOTO,
    val isRecordingVideo: Boolean = false,
    val recordingDurationMs: Long = 0L,
    val isRecordingAudioActive: Boolean = false,
    val statusBannerMessage: String? = null
) {
    val showGallerySheet: Boolean
        get() = galleryViewMode != GalleryViewMode.CLOSED
    val visibleBuiltInPresets: List<FilmPreset>
        get() = FilmPresets.builtInPresets.filterNot { it.id in settings.hiddenDefaultPresetIds }

    val allPresets: List<FilmPreset>
        get() = visibleBuiltInPresets + customPresets

    val activePreset: FilmPreset
        get() {
            if (settings.activePresetId == FilmPresets.originalPreset.id) return FilmPresets.originalPreset
            return allPresets.firstOrNull { it.id == settings.activePresetId }
                ?: allPresets.firstOrNull()
                ?: FilmPresets.originalPreset
        }

    val filteredPresets: List<FilmPreset>
        get() = when (selectedCategory) {
            LutCategory.ALL -> allPresets
            LutCategory.MINE -> customPresets
            else -> allPresets.filter { it.category == selectedCategory }
        }
}

class FilmSimViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = AppPreferences(appContext)
    private val lutRepository = LutRepository(appContext)
    private val mediaStoreSaver = MediaStoreSaver(appContext)
    private val deviceTelemetry = DeviceTelemetry(appContext)
    private val nikonShutterAudio = NikonShutterAudioEngine(appContext)
    val cameraController = CameraXController(appContext)

    // Dedicated SingleThreadExecutor for non-blocking offscreen EGL + MediaStore capture queue
    private val captureExportExecutor = Executors.newSingleThreadExecutor()
    private val captureExportDispatcher = captureExportExecutor.asCoroutineDispatcher()
    private val pendingCounter = AtomicInteger(0)

    private var gradingSourceBitmap: Bitmap? = null
    @Volatile private var attachedSurfaceTexture: SurfaceTexture? = null
    @Volatile private var attachedLifecycleOwner: LifecycleOwner? = null
    @Volatile private var activeVideoRecorder: FilmVideoRecorder? = null
    private var recordingTimerJob: Job? = null
    private var shutterCountdownJob: Job? = null
    private var presetLoadJob: Job? = null
    private val recordingTransitioning = AtomicBoolean(false)
    private val backgroundLutPreloadStarted = AtomicBoolean(false)
    private val recentlyDeletedUris: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

    // Dedicated EGL14 + TextureView render engine (replaces GLSurfaceView completely)
    val glEngine: FilmGlEngine = FilmGlEngine(appContext) { surfaceTexture ->
        attachedSurfaceTexture = surfaceTexture
        viewModelScope.launch(Dispatchers.Main) {
            val owner = attachedLifecycleOwner
            if (owner != null && _uiState.value.hasCameraPermission) {
                bindCameraToRenderer(owner, surfaceTexture)
            }
        }
    }

    private val _uiState = MutableStateFlow(FilmSimUiState())
    val uiState: StateFlow<FilmSimUiState> = _uiState.asStateFlow()

    init {
        nikonShutterAudio.preloadAsync(viewModelScope)
        bootstrapEngine()
        observeSettingsAndTelemetry()
    }

    private fun isShootingBody(mode: CameraMode): Boolean = when (mode) {
        CameraMode.X100VI, CameraMode.X_HALF, CameraMode.MEDIUM_FORMAT, CameraMode.XPAN -> true
        CameraMode.LUT_STUDIO, CameraMode.QUICK -> false
    }

    private fun bootstrapEngine() {
        // Run ALL startup I/O, preferences, LUT lazy-loading, and hardware snapshots strictly off Main Thread
        viewModelScope.launch(Dispatchers.IO) {
            val initialSettings = preferences.settingsFlow.first()
            val initialBody = if (isShootingBody(initialSettings.activeCameraMode)) {
                initialSettings.activeCameraMode
            } else {
                initialSettings.defaultLaunchMode
            }
            _uiState.update {
                it.copy(
                    settings = initialSettings,
                    activeBodyMode = initialBody,
                    isCameraPoweredOn = !initialSettings.virtualPowerButtonEnabled,
                    splashProgress = 0.50f
                )
            }

            // Apply lightweight controls immediately so first camera frame uses right EV / WB Kelvin
            glEngine.updateControls(
                evOffset = initialSettings.evOffset,
                toneTemp = initialSettings.toneTemp,
                toneTint = initialSettings.toneTint,
                filterIntensity = initialSettings.intensity,
                originalCompare = false,
                nightMode = initialSettings.nightModeEnabled,
                contrastAdjust = initialSettings.quickContrast,
                highlightsAdjust = initialSettings.quickHighlights,
                shadowsAdjust = initialSettings.quickShadows,
                wbKelvinTemp = if (initialSettings.wbKelvinEnabled) initialSettings.wbKelvin.toFloat() else 5500f,
                saturationAdjust = initialSettings.quickSaturation
            )
            glEngine.setVideoStabilizationMode(initialSettings.videoStabilizationMode)
            cameraController.setVideoQuality(initialSettings.videoQuality)
            // Pre-synthesize procedural 4-phase mechanical shutter PCM off Main Thread (<2ms)
            nikonShutterAudio.preloadAsync(viewModelScope)
            if (initialSettings.customShutterAudioPath.isNotBlank()) {
                nikonShutterAudio.loadCustomAudioFile(
                    filePath = initialSettings.customShutterAudioPath,
                    playPreviewOnLoad = false
                )
            }

            // Read custom LUT metadata list on IO, then LAZY-LOAD ONLY the 1 active LUT first
            val savedLuts = lutRepository.loadSavedLuts()
            val activePreset = FilmPresets.findById(initialSettings.activePresetId, savedLuts)
            _uiState.update { it.copy(customPresets = savedLuts, splashProgress = 0.78f) }

            val activeLutData = lutRepository.getParsedLutAsync(activePreset.cubeFilePath)
            glEngine.updatePreset(activePreset, activeLutData, animateWipe = false)
            _uiState.update { it.copy(splashProgress = 1.0f) }

            delay(350L)
            val photos = mediaStoreSaver.loadRecentStudioPhotos()
            val hw = deviceTelemetry.readHardwareSnapshot()
            _uiState.update { state ->
                val merged = GalleryMediaListUtils.mergeNewestFirst(
                    inMemory = state.recentPhotos,
                    fromMediaStore = photos,
                    deletedUris = recentlyDeletedUris.toSet()
                )
                state.copy(
                    recentPhotos = merged,
                    telemetry = state.telemetry.copy(
                        batteryPercent = hw.batteryPercent,
                        batteryTempC = hw.batteryTempC,
                        freeSpaceGb = hw.freeSpaceGb,
                        remainingShots = hw.estimatedShots
                    )
                )
            }
        }
    }

    private fun startBackgroundLutPreload() {
        if (!backgroundLutPreloadStarted.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            // Brief breather after intro fade-out so first live frames stay locked at 60 FPS
            delay(250L)
            val activePath = _uiState.value.activePreset.cubeFilePath
            lutRepository.preloadRemainingLuts(excludePath = activePath)
        }
        // Pre-warm persistent Offscreen EGL14 + GLSL shader on captureExportDispatcher so
        // even the very first shutter tap has zero GPU compilation lag!
        viewModelScope.launch(captureExportDispatcher) {
            delay(400L)
            OffscreenFilmProcessor.warmUp()
        }
    }

    private fun observeSettingsAndTelemetry() {
        viewModelScope.launch {
            preferences.settingsFlow.collect { prefs ->
                _uiState.update { current ->
                    val nextBody = if (isShootingBody(prefs.activeCameraMode)) {
                        prefs.activeCameraMode
                    } else {
                        current.activeBodyMode
                    }
                    current.copy(settings = prefs, activeBodyMode = nextBody)
                }
                syncRendererWithState()
            }
        }
        viewModelScope.launch {
            lutRepository.customPresets.collect { list ->
                _uiState.update { it.copy(customPresets = list) }
            }
        }
        viewModelScope.launch {
            cameraController.sensorMetadata.collect { meta ->
                _uiState.update { state ->
                    state.copy(
                        telemetry = state.telemetry.copy(
                            iso = meta.iso,
                            shutterDenominator = meta.shutterDenominator,
                            aperture = meta.aperture,
                            isLiveCamera = meta.isLiveActive,
                            supportsRaw = meta.supportsRaw
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            cameraController.frameTransform.collect { tf ->
                glEngine.updateCameraTransform(
                    active = tf.isLiveActive,
                    bufferW = tf.bufferWidth,
                    bufferH = tf.bufferHeight,
                    sensorToDisplayDegrees = tf.sensorToDisplayDegrees,
                    displayRotationDegrees = tf.displayRotationDegrees,
                    hasCameraTransform = tf.hasCameraTransform,
                    frontCamera = tf.isFrontCamera
                )
            }
        }
        viewModelScope.launch {
            cameraController.availableLenses.collect { stops ->
                _uiState.update { it.copy(availableLenses = stops) }
            }
        }
        viewModelScope.launch {
            cameraController.negotiatedFps.collect { fps ->
                _uiState.update { it.copy(negotiatedFps = fps) }
            }
        }
        viewModelScope.launch {
            cameraController.effectiveVideoConfig.collect { cfg ->
                val prev = _uiState.value.effectiveVideoConfig
                _uiState.update { it.copy(effectiveVideoConfig = cfg) }
                val isVideo = _uiState.value.mediaCaptureType == MediaCaptureType.VIDEO
                glEngine.setFast4k60Mode(isVideo && cfg.effectiveQuality == VideoQuality.UHD_60 && cfg.effectiveFps >= 55)
                if (isVideo && cfg.wasDowngraded &&
                    (prev.effectiveBadge != cfg.effectiveBadge || prev.requestedQuality != cfg.requestedQuality || !prev.wasDowngraded)
                ) {
                    val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
                    showBanner(String.format(Locale.US, strings.videoQualityFallbackNotice, cfg.effectiveBadge))
                }
            }
        }
        viewModelScope.launch {
            cameraController.hardwareEvRange.collect { range ->
                _uiState.update { it.copy(hardwareEvRange = range) }
            }
        }
        viewModelScope.launch {
            cameraController.hardwareEvStep.collect { step ->
                _uiState.update { it.copy(hardwareEvStep = step) }
            }
        }
        viewModelScope.launch {
            cameraController.focusTapState.collect { focus ->
                _uiState.update { it.copy(focusTapState = focus) }
            }
        }
        viewModelScope.launch {
            cameraController.activeZoomRatio.collect { z ->
                val matchedLens = _uiState.value.availableLenses
                    .minByOrNull { kotlin.math.abs(it.zoomRatio - z) }
                val matchedMm = matchedLens?.focalMm ?: 24
                val isUw = matchedLens?.isUltraWide == true || z < 0.85f
                _uiState.update { state ->
                    state.copy(
                        activeZoomRatio = z,
                        telemetry = state.telemetry.copy(focalLengthMm = matchedMm)
                    )
                }
                glEngine.updateZoomSmooth(z, isUltraWide = isUw)
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(5000L)
                val hw = withContext(Dispatchers.IO) { deviceTelemetry.readHardwareSnapshot() }
                _uiState.update { state ->
                    state.copy(
                        telemetry = state.telemetry.copy(
                            batteryPercent = hw.batteryPercent,
                            batteryTempC = hw.batteryTempC,
                            freeSpaceGb = hw.freeSpaceGb,
                            remainingShots = hw.estimatedShots
                        )
                    )
                }
            }
        }
    }

    fun applyWidgetLaunchIntent(modeName: String?, captureModeName: String?, directToCamera: Boolean) {
        if (!directToCamera && modeName == null && captureModeName == null) return
        modeName?.let { name ->
            runCatching { CameraMode.valueOf(name) }.getOrNull()?.let { mode ->
                setCameraMode(mode)
            }
        }
        captureModeName?.let { capName ->
            runCatching { CaptureMode.valueOf(capName) }.getOrNull()?.let { mode ->
                setCaptureMode(mode)
            }
        }
        if (directToCamera) {
            _uiState.update {
                it.copy(
                    destination = AppDestination.CAMERA,
                    isCameraPoweredOn = true
                )
            }
        }
    }

    fun performHeavyHaptic() {
        deviceTelemetry.performTickHaptic(heavy = true)
    }

    fun performTickHaptic() {
        deviceTelemetry.performTickHaptic(heavy = false)
    }

    fun onSplashCompleted() {
        val s = _uiState.value.settings
        val next = if (s.onboardingCompleted) {
            setCameraMode(s.defaultLaunchMode)
            AppDestination.CAMERA
        } else {
            AppDestination.ONBOARDING
        }
        _uiState.update { it.copy(destination = next) }
    }

    fun selectLanguage(lang: AppLanguage) {
        deviceTelemetry.performTickHaptic()
        _uiState.update { it.copy(settings = it.settings.copy(languageCode = lang.code)) }
        viewModelScope.launch { preferences.setLanguage(lang.code) }
    }

    fun setDefaultLaunchMode(mode: CameraMode) {
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    defaultLaunchMode = mode,
                    activeCameraMode = mode
                ),
                activeBodyMode = if (isShootingBody(mode)) mode else it.activeBodyMode
            )
        }
        viewModelScope.launch {
            preferences.setDefaultLaunchMode(mode)
            preferences.setCameraMode(mode)
        }
    }

    fun confirmLanguageSelection() {
        deviceTelemetry.performTickHaptic(heavy = true)
        _uiState.update { it.copy(destination = AppDestination.ONBOARDING) }
    }

    fun completeOnboarding(selectedPresetId: String) {
        deviceTelemetry.performTickHaptic(heavy = true)
        val launchBody = _uiState.value.settings.defaultLaunchMode
        viewModelScope.launch {
            preferences.setActivePreset(selectedPresetId)
            preferences.setCameraMode(launchBody)
            preferences.setOnboardingCompleted(true)
        }
        selectPreset(selectedPresetId, showToastCard = false)
        _uiState.update {
            it.copy(
                destination = AppDestination.CAMERA,
                activeBodyMode = launchBody,
                isCameraPoweredOn = !it.settings.virtualPowerButtonEnabled
            )
        }
    }

    fun wakeCameraWithPowerButton() {
        if (_uiState.value.isCameraBooting) return
        deviceTelemetry.performTickHaptic(heavy = true)
        _uiState.update { it.copy(isCameraBooting = true) }
        viewModelScope.launch {
            delay(1150L)
            _uiState.update { it.copy(isCameraBooting = false, isCameraPoweredOn = true) }
        }
    }

    fun setVirtualPowerButtonEnabled(enabled: Boolean) {
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(virtualPowerButtonEnabled = enabled),
                isCameraPoweredOn = if (!enabled) true else it.isCameraPoweredOn
            )
        }
        viewModelScope.launch { preferences.setVirtualPowerButtonEnabled(enabled) }
    }

    fun onCameraPermissionResult(granted: Boolean, lifecycleOwner: LifecycleOwner) {
        attachedLifecycleOwner = lifecycleOwner
        _uiState.update { it.copy(hasCameraPermission = granted) }
        val st = attachedSurfaceTexture
        if (granted && st != null) {
            bindCameraToRenderer(lifecycleOwner, st)
        } else {
            glEngine.setCameraActive(false)
        }
    }

    fun attachCameraLifecycle(lifecycleOwner: LifecycleOwner) {
        attachedLifecycleOwner = lifecycleOwner
        val st = attachedSurfaceTexture
        if (_uiState.value.hasCameraPermission && st != null && !_uiState.value.telemetry.isLiveCamera) {
            bindCameraToRenderer(lifecycleOwner, st)
        }
    }

    private fun bindCameraToRenderer(lifecycleOwner: LifecycleOwner, surfaceTexture: SurfaceTexture) {
        cameraController.bindToSurfaceTexture(lifecycleOwner, surfaceTexture)
        val s = _uiState.value.settings
        cameraController.setFlashMode(s.flashMode)
        cameraController.setExposureCompensation(s.evOffset)
        cameraController.setTorch(s.fillLightEnabled)
    }

    fun onAudioPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(hasAudioPermission = granted) }
    }

    fun setMediaCaptureType(type: MediaCaptureType) {
        if (_uiState.value.mediaCaptureType == type) return
        if (_uiState.value.isRecordingVideo) {
            stopVideoRecording()
        }
        deviceTelemetry.performTickHaptic()
        val isVideo = type == MediaCaptureType.VIDEO
        cameraController.setVideoQuality(_uiState.value.settings.videoQuality)
        cameraController.setVideoCapturePriority(isVideo)
        glEngine.setVideoModeActive(isVideo)
        val cfg = _uiState.value.effectiveVideoConfig
        glEngine.setFast4k60Mode(isVideo && cfg.effectiveQuality == VideoQuality.UHD_60 && cfg.effectiveFps >= 55)
        _uiState.update { it.copy(mediaCaptureType = type) }
    }

    fun setVideoStabilizationMode(mode: VideoStabilizationMode) {
        deviceTelemetry.performTickHaptic()
        glEngine.setVideoStabilizationMode(mode)
        _uiState.update {
            it.copy(settings = it.settings.copy(videoStabilizationMode = mode))
        }
        viewModelScope.launch { preferences.setVideoStabilizationMode(mode) }
    }

    fun setVideoQuality(quality: VideoQuality) {
        if (_uiState.value.isRecordingVideo) return
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            it.copy(settings = it.settings.copy(videoQuality = quality))
        }
        cameraController.setVideoQuality(quality)
        val isVideo = _uiState.value.mediaCaptureType == MediaCaptureType.VIDEO
        glEngine.setFast4k60Mode(isVideo && quality == VideoQuality.UHD_60)
        viewModelScope.launch { preferences.setVideoQuality(quality) }
    }

    fun cycleVideoQuality() {
        if (_uiState.value.isRecordingVideo) return
        val next = _uiState.value.settings.videoQuality.next()
        setVideoQuality(next)
    }

    fun setCameraLifecycleResumed(resumed: Boolean) {
        glEngine.setLifecycleResumed(resumed)
    }

    fun onPrimaryShutterAction() {
        val state = _uiState.value
        if (state.mediaCaptureType == MediaCaptureType.VIDEO) {
            if (state.isRecordingVideo) {
                stopVideoRecording()
            } else {
                startVideoRecording()
            }
        } else {
            if (state.timerCountdownSec > 0) {
                cancelShutterCountdown()
                return
            }
            val delaySec = state.settings.timerMode.seconds
            if (delaySec > 0) {
                startShutterCountdown(delaySec)
            } else {
                capturePhoto()
            }
        }
    }

    private fun startShutterCountdown(seconds: Int) {
        shutterCountdownJob?.cancel()
        shutterCountdownJob = viewModelScope.launch {
            for (rem in seconds downTo 1) {
                _uiState.update { it.copy(timerCountdownSec = rem) }
                deviceTelemetry.performTickHaptic(heavy = false)
                delay(1000L)
            }
            _uiState.update { it.copy(timerCountdownSec = 0) }
            capturePhoto()
        }
    }

    fun cancelShutterCountdown() {
        shutterCountdownJob?.cancel()
        shutterCountdownJob = null
        _uiState.update { it.copy(timerCountdownSec = 0) }
    }

    fun stopRecordingIfActive() {
        cancelShutterCountdown()
        if (_uiState.value.isRecordingVideo) {
            stopVideoRecording()
        }
    }

    fun setCameraMode(mode: CameraMode) {
        val safeMode = if (isShootingBody(mode)) mode else CameraMode.X100VI
        if (_uiState.value.settings.activeCameraMode == safeMode && _uiState.value.activeBodyMode == safeMode) return
        if (_uiState.value.isRecordingVideo) {
            stopVideoRecording()
        }
        cancelShutterCountdown()
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    activeCameraMode = safeMode,
                    defaultLaunchMode = safeMode
                ),
                activeBodyMode = safeMode
            )
        }
        viewModelScope.launch {
            preferences.setCameraMode(safeMode)
            preferences.setDefaultLaunchMode(safeMode)
        }
    }

    fun setCaptureMode(mode: CaptureMode) {
        deviceTelemetry.performTickHaptic()
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
        var effectiveMode = mode
        if (mode == CaptureMode.HQ_RAW && !_uiState.value.telemetry.supportsRaw) {
            effectiveMode = CaptureMode.HQ
            showBanner(strings.rawUnsupportedFallback)
        }
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    captureMode = effectiveMode,
                    quickCaptureEnabled = effectiveMode == CaptureMode.FAST
                )
            )
        }
        cameraController.updateCaptureMode(effectiveMode)
        viewModelScope.launch { preferences.setCaptureMode(effectiveMode) }
    }

    fun selectLens(lens: LensStop) {
        deviceTelemetry.performTickHaptic()
        cameraController.selectLensStop(lens)
        _uiState.update {
            it.copy(
                activeZoomRatio = lens.zoomRatio,
                telemetry = it.telemetry.copy(focalLengthMm = lens.focalMm)
            )
        }
    }

    fun toggleLutDrawer() {
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            val next = !it.isLutDrawerOpen
            it.copy(
                isLutDrawerOpen = next,
                isMenuOpen = if (next) false else it.isMenuOpen
            )
        }
    }

    fun closeLutDrawer() {
        _uiState.update { it.copy(isLutDrawerOpen = false) }
    }

    fun setLutSheetTab(tab: Int) {
        deviceTelemetry.performTickHaptic()
        _uiState.update { it.copy(activeLutSheetTab = tab.coerceIn(0, 1)) }
    }

    fun openOrToggleLutSheetTab(tab: Int) {
        val clamped = tab.coerceIn(0, 1)
        deviceTelemetry.performTickHaptic()
        _uiState.update { cur ->
            val shouldClose = cur.isLutDrawerOpen && cur.activeLutSheetTab == clamped
            cur.copy(
                isLutDrawerOpen = !shouldClose,
                activeLutSheetTab = clamped,
                isMenuOpen = false
            )
        }
    }

    fun toggleMenu() {
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            val next = !it.isMenuOpen
            it.copy(
                isMenuOpen = next,
                isLutDrawerOpen = if (next) false else it.isLutDrawerOpen
            )
        }
    }

    fun closeMenu() {
        _uiState.update { it.copy(isMenuOpen = false) }
    }

    fun cycleTimerMode() {
        deviceTelemetry.performTickHaptic()
        val next = when (_uiState.value.settings.timerMode) {
            TimerMode.OFF -> TimerMode.SEC_3
            TimerMode.SEC_3 -> TimerMode.SEC_10
            TimerMode.SEC_10 -> TimerMode.OFF
        }
        _uiState.update { it.copy(settings = it.settings.copy(timerMode = next)) }
        viewModelScope.launch { preferences.setTimerMode(next) }
    }

    fun toggleRawJpgFormat() {
        val current = _uiState.value.settings.captureMode
        if (current == CaptureMode.HQ_RAW) {
            setCaptureMode(CaptureMode.HQ)
        } else {
            setCaptureMode(CaptureMode.HQ_RAW)
        }
    }

    fun setQuickContrast(value: Float) {
        val clamped = value.coerceIn(-1f, 1f)
        val s = _uiState.value.settings
        _uiState.update { it.copy(settings = it.settings.copy(quickContrast = clamped)) }
        syncRendererWithState()
        viewModelScope.launch { preferences.setQuickTone(clamped, s.quickHighlights, s.quickShadows, s.quickSaturation) }
    }

    fun setQuickHighlights(value: Float) {
        val clamped = value.coerceIn(-1f, 1f)
        val s = _uiState.value.settings
        _uiState.update { it.copy(settings = it.settings.copy(quickHighlights = clamped)) }
        syncRendererWithState()
        viewModelScope.launch { preferences.setQuickTone(s.quickContrast, clamped, s.quickShadows, s.quickSaturation) }
    }

    fun setQuickShadows(value: Float) {
        val clamped = value.coerceIn(-1f, 1f)
        val s = _uiState.value.settings
        _uiState.update { it.copy(settings = it.settings.copy(quickShadows = clamped)) }
        syncRendererWithState()
        viewModelScope.launch { preferences.setQuickTone(s.quickContrast, s.quickHighlights, clamped, s.quickSaturation) }
    }

    fun setQuickSaturation(value: Float) {
        val clamped = value.coerceIn(-1f, 1f)
        val s = _uiState.value.settings
        _uiState.update { it.copy(settings = it.settings.copy(quickSaturation = clamped)) }
        syncRendererWithState()
        viewModelScope.launch { preferences.setQuickTone(s.quickContrast, s.quickHighlights, s.quickShadows, clamped) }
    }

    fun resetAllColorAdjustments() {
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    quickContrast = 0f,
                    quickHighlights = 0f,
                    quickShadows = 0f,
                    quickSaturation = 0f,
                    toneTemp = 0f,
                    toneTint = 0f,
                    evOffset = 0f,
                    wbKelvinEnabled = false,
                    wbKelvin = 5500
                )
            )
        }
        cameraController.setExposureCompensation(0f)
        syncRendererWithState()
        viewModelScope.launch {
            preferences.setQuickTone(0f, 0f, 0f, 0f)
            preferences.setTonePad(0f, 0f)
            preferences.setEvOffset(0f)
            preferences.setWbKelvin(false, 5500)
        }
    }

    fun setShutterSoundMode(mode: ShutterSoundMode) {
        val resolvedMode = if (mode == ShutterSoundMode.CUSTOM && _uiState.value.settings.customShutterAudioPath.isBlank()) {
            ShutterSoundMode.NIKON_MECHANICAL
        } else {
            mode
        }
        if (resolvedMode != ShutterSoundMode.OFF) {
            // Instant audible preview click + tactile feedback whenever user selects Mechanical, Soft, or Custom
            nikonShutterAudio.triggerPhotoShutter(resolvedMode)
        } else {
            deviceTelemetry.performTickHaptic()
        }
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    shutterSoundMode = resolvedMode,
                    shutterSoundEnabled = resolvedMode != ShutterSoundMode.OFF
                )
            )
        }
        viewModelScope.launch { preferences.setShutterSoundMode(resolvedMode) }
    }

    fun cycleShutterSoundMode() {
        val hasCustom = _uiState.value.settings.customShutterAudioPath.isNotBlank()
        val next = when (_uiState.value.settings.shutterSoundMode) {
            ShutterSoundMode.NIKON_MECHANICAL -> ShutterSoundMode.SOFT
            ShutterSoundMode.SOFT -> if (hasCustom) ShutterSoundMode.CUSTOM else ShutterSoundMode.OFF
            ShutterSoundMode.CUSTOM -> ShutterSoundMode.OFF
            ShutterSoundMode.OFF -> ShutterSoundMode.NIKON_MECHANICAL
        }
        setShutterSoundMode(next)
    }

    /**
     * Imports a user-selected `.wav` or `.mp3` shutter sound file via zero-permission SAF,
     * copies it permanently into app-private `filesDir`, loads it into SoundPool, switches
     * active mode to [ShutterSoundMode.CUSTOM], and plays a 1-shot preview immediately.
     */
    fun importCustomShutterAudio(uri: Uri) {
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
        viewModelScope.launch(Dispatchers.IO) {
            val imported = runCatching {
                val resolver = appContext.contentResolver
                val rawName = queryDisplayName(uri) ?: "custom_shutter.wav"
                val lower = rawName.lowercase(Locale.US)
                val ext = when {
                    lower.endsWith(".mp3") -> "mp3"
                    lower.endsWith(".wav") -> "wav"
                    else -> {
                        val mime = resolver.getType(uri).orEmpty().lowercase(Locale.US)
                        if (mime.contains("mpeg") || mime.contains("mp3")) "mp3" else "wav"
                    }
                }
                val destDir = File(appContext.filesDir, "shutter_audio").apply { mkdirs() }
                // Clean up previous custom file with a different extension
                destDir.listFiles()?.forEach { old -> old.delete() }
                val destFile = File(destDir, "custom_shutter_${System.currentTimeMillis()}.$ext")
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val copied = input.copyTo(output)
                        if (copied <= 0L) error("Empty audio file")
                        output.flush()
                    }
                } ?: error("Unable to read selected audio file")

                val cleanName = rawName.substringBeforeLast('.').ifBlank { rawName }.take(24)
                destFile.absolutePath to cleanName
            }

            imported.onSuccess { (path, displayName) ->
                preferences.setCustomShutterAudio(path, displayName)
                nikonShutterAudio.loadCustomAudioFile(path, playPreviewOnLoad = true)
                _uiState.update {
                    it.copy(
                        settings = it.settings.copy(
                            customShutterAudioPath = path,
                            customShutterAudioName = displayName,
                            shutterSoundMode = ShutterSoundMode.CUSTOM,
                            shutterSoundEnabled = true
                        )
                    )
                }
                showBanner("${strings.shutterAudioImportedNotice}: $displayName")
            }.onFailure {
                showBanner(strings.shutterAudioImportFailedNotice)
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    fun finishLaunchZIntro() {
        _uiState.update { it.copy(showLaunchZIntro = false) }
        startBackgroundLutPreload()
    }

    fun setWbKelvin(kelvin: Int) {
        val stepped = ((kelvin + 50) / 100 * 100).coerceIn(2500, 10000)
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    wbKelvinEnabled = true,
                    wbKelvin = stepped
                )
            )
        }
        syncRendererWithState()
        viewModelScope.launch { preferences.setWbKelvin(true, stepped) }
    }

    fun setWbKelvinAuto() {
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    wbKelvinEnabled = false,
                    wbKelvin = 5500
                )
            )
        }
        syncRendererWithState()
        viewModelScope.launch { preferences.setWbKelvin(false, 5500) }
    }

    fun selectPreset(presetId: String, showToastCard: Boolean = true) {
        val state = _uiState.value
        val preset = FilmPresets.findById(presetId, state.customPresets)
        deviceTelemetry.performTickHaptic()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(activePresetId = preset.id),
                showQuickFilterToast = showToastCard
            )
        }

        val path = preset.cubeFilePath
        if (path.isNullOrBlank()) {
            presetLoadJob?.cancel()
            glEngine.updatePreset(preset, null, animateWipe = true)
        } else {
            val cached = lutRepository.getCachedLutFast(path)
            if (cached != null) {
                presetLoadJob?.cancel()
                glEngine.updatePreset(preset, cached, animateWipe = true)
            } else {
                // Parse uncached .cube/.np3 asynchronously on Default/IO so UI never stutters
                presetLoadJob?.cancel()
                presetLoadJob = viewModelScope.launch {
                    val parsed = lutRepository.getParsedLutAsync(path)
                    if (_uiState.value.settings.activePresetId == preset.id) {
                        glEngine.updatePreset(preset, parsed, animateWipe = true)
                    }
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) { preferences.setActivePreset(preset.id) }
        if (showToastCard) {
            viewModelScope.launch {
                delay(1800L)
                _uiState.update { it.copy(showQuickFilterToast = false) }
            }
        }
    }

    fun stepPreset(delta: Int) {
        val list = _uiState.value.allPresets
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == _uiState.value.settings.activePresetId }.coerceAtLeast(0)
        val nextIdx = ((idx + delta) % list.size + list.size) % list.size
        selectPreset(list[nextIdx].id, showToastCard = true)
    }

    fun setCategory(category: LutCategory) {
        deviceTelemetry.performTickHaptic()
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun setIntensity(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _uiState.update { it.copy(settings = it.settings.copy(intensity = clamped)) }
        syncRendererWithState()
        viewModelScope.launch { preferences.setIntensity(clamped) }
    }

    fun setTonePad(temp: Float, tint: Float) {
        val t = temp.coerceIn(-1f, 1f)
        val tn = tint.coerceIn(-1f, 1f)
        _uiState.update { it.copy(settings = it.settings.copy(toneTemp = t, toneTint = tn)) }
        syncRendererWithState()
        viewModelScope.launch { preferences.setTonePad(t, tn) }
    }

    fun resetTonePad() {
        deviceTelemetry.performTickHaptic()
        setTonePad(0f, 0f)
    }

    fun setEvOffset(ev: Float, triggerHaptic: Boolean = true) {
        val hwRange = _uiState.value.hardwareEvRange
        val clamped = ((ev * 100f).roundToInt() / 100f).coerceIn(hwRange.start, hwRange.endInclusive)
        val snappedZero = if (kotlin.math.abs(clamped) < 0.04f) 0f else clamped
        if (triggerHaptic && kotlin.math.abs(snappedZero - _uiState.value.settings.evOffset) >= 0.08f) {
            deviceTelemetry.performTickHaptic()
        }
        _uiState.update { it.copy(settings = it.settings.copy(evOffset = snappedZero)) }
        cameraController.setExposureCompensation(snappedZero)
        syncRendererWithState()
        viewModelScope.launch { preferences.setEvOffset(snappedZero) }
    }

    fun stepEv(delta: Float) {
        setEvOffset(_uiState.value.settings.evOffset + delta)
    }

    fun setOriginalCompare(showOriginal: Boolean) {
        _uiState.update { it.copy(isShowingOriginal = showOriginal) }
        syncRendererWithState()
    }

    fun cycleFlashMode() {
        deviceTelemetry.performTickHaptic()
        val next = when (_uiState.value.settings.flashMode) {
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.OFF
            FlashMode.OFF -> FlashMode.AUTO
        }
        cameraController.setFlashMode(next)
        _uiState.update { it.copy(settings = it.settings.copy(flashMode = next)) }
        viewModelScope.launch { preferences.setFlashMode(next) }
    }

    fun switchCameraLens() {
        deviceTelemetry.performTickHaptic(heavy = true)
        cameraController.switchCamera()
        _uiState.update { it.copy(isFrontCamera = cameraController.isFrontCamera) }
    }

    fun tapToFocusInView(tapX: Float, tapY: Float, viewW: Float, viewH: Float) {
        deviceTelemetry.performTickHaptic()
        cameraController.focusAtViewTap(
            tapX = tapX,
            tapY = tapY,
            viewW = viewW,
            viewH = viewH,
            lockAeAf = _uiState.value.telemetry.isAeAfLocked
        )
    }

    fun clearFocusRing() {
        cameraController.clearFocusRing()
    }

    fun tapToFocus(nx: Float, ny: Float) {
        deviceTelemetry.performTickHaptic()
        cameraController.focusAtNormalized(nx, ny, lockAeAf = _uiState.value.telemetry.isAeAfLocked)
    }

    fun toggleAeAfLock() {
        deviceTelemetry.performTickHaptic()
        val nextLock = !_uiState.value.telemetry.isAeAfLocked
        _uiState.update { it.copy(telemetry = it.telemetry.copy(isAeAfLocked = nextLock)) }
        cameraController.focusAtNormalized(0.5f, 0.5f, lockAeAf = nextLock)
    }

    fun toggleOsd() {
        deviceTelemetry.performTickHaptic()
        val next = !_uiState.value.settings.showOsd
        _uiState.update { it.copy(settings = it.settings.copy(showOsd = next)) }
        viewModelScope.launch { preferences.setShowOsd(next) }
    }

    fun cycleGridMode() {
        deviceTelemetry.performTickHaptic()
        val next = when (_uiState.value.settings.gridMode) {
            GridMode.OFF -> GridMode.THIRDS
            GridMode.THIRDS -> GridMode.GOLDEN
            GridMode.GOLDEN -> GridMode.OFF
        }
        _uiState.update { it.copy(settings = it.settings.copy(gridMode = next)) }
        viewModelScope.launch { preferences.setGridMode(next) }
    }

    fun toggleWatermark() {
        deviceTelemetry.performTickHaptic()
        val next = !_uiState.value.settings.watermarkEnabled
        _uiState.update { it.copy(settings = it.settings.copy(watermarkEnabled = next)) }
        viewModelScope.launch { preferences.setWatermarkEnabled(next) }
    }

    fun setWatermarkStyle(style: WatermarkStyle) {
        deviceTelemetry.performTickHaptic()
        _uiState.update { it.copy(settings = it.settings.copy(watermarkStyle = style)) }
        viewModelScope.launch { preferences.setWatermarkStyle(style) }
    }

    fun setCustomDeviceName(name: String) {
        _uiState.update { it.copy(settings = it.settings.copy(customDeviceName = name)) }
        viewModelScope.launch { preferences.setCustomDeviceName(name) }
    }

    fun toggleQuartzDate() {
        deviceTelemetry.performTickHaptic()
        val next = !_uiState.value.settings.quartzDateEnabled
        _uiState.update { it.copy(settings = it.settings.copy(quartzDateEnabled = next)) }
        viewModelScope.launch { preferences.setQuartzDateEnabled(next) }
    }

    fun toggleShutterSound() {
        val nextMode = if (_uiState.value.settings.shutterSoundMode == ShutterSoundMode.OFF) {
            ShutterSoundMode.NIKON_MECHANICAL
        } else {
            ShutterSoundMode.OFF
        }
        setShutterSoundMode(nextMode)
    }

    fun toggleQuickCapture() {
        val next = !_uiState.value.settings.quickCaptureEnabled
        setCaptureMode(if (next) CaptureMode.FAST else CaptureMode.STANDARD)
    }

    fun toggleNightMode() {
        deviceTelemetry.performTickHaptic()
        val next = !_uiState.value.settings.nightModeEnabled
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    nightModeEnabled = next,
                    quickCaptureEnabled = if (next) false else it.settings.quickCaptureEnabled
                )
            )
        }
        syncRendererWithState()
        viewModelScope.launch { preferences.setNightModeEnabled(next) }
    }

    fun toggleFillLight() {
        deviceTelemetry.performTickHaptic()
        val next = !_uiState.value.settings.fillLightEnabled
        cameraController.setTorch(next)
        _uiState.update { it.copy(settings = it.settings.copy(fillLightEnabled = next)) }
        viewModelScope.launch { preferences.setFillLightEnabled(next) }
    }

    fun setJpegQuality(quality: Int) {
        deviceTelemetry.performTickHaptic()
        _uiState.update { it.copy(settings = it.settings.copy(jpegQuality = quality)) }
        viewModelScope.launch { preferences.setJpegQuality(quality) }
    }

    fun resetAllSettings() {
        deviceTelemetry.performTickHaptic(heavy = true)
        viewModelScope.launch {
            preferences.resetCameraDefaults()
            cameraController.setExposureCompensation(0f)
            cameraController.setTorch(false)
            cameraController.setFlashMode(FlashMode.AUTO)
            cameraController.setZoomRatio(1.0f)
            selectPreset("provia", showToastCard = false)
        }
    }

    fun reloadFilmRoll(capacity: Int) {
        deviceTelemetry.performTickHaptic(heavy = true)
        _uiState.update { it.copy(showReloadRollDialog = false) }
        viewModelScope.launch { preferences.reloadRoll(capacity) }
    }

    /**
     * Opens the edge-to-edge Full-Screen Media Viewer directly on the most recent photo/video (index 0).
     * If no photos are loaded yet, refreshes MediaStore first and opens Full-Screen (or Grid if empty).
     */
    fun openRecentMediaFullscreen() {
        deviceTelemetry.performTickHaptic()
        val hasItems = _uiState.value.recentPhotos.isNotEmpty()
        _uiState.update {
            it.copy(
                galleryViewMode = if (hasItems) GalleryViewMode.FULLSCREEN else GalleryViewMode.GRID,
                galleryInitialIndex = 0,
                isLutDrawerOpen = false,
                isMenuOpen = false
            )
        }
        viewModelScope.launch {
            val refreshed = mediaStoreSaver.loadRecentStudioPhotos()
            _uiState.update { state ->
                val merged = GalleryMediaListUtils.mergeNewestFirst(
                    inMemory = state.recentPhotos,
                    fromMediaStore = refreshed,
                    deletedUris = recentlyDeletedUris.toSet()
                )
                val nextMode = when {
                    state.galleryViewMode == GalleryViewMode.CLOSED -> GalleryViewMode.CLOSED
                    !hasItems && merged.isNotEmpty() && state.galleryViewMode == GalleryViewMode.GRID ->
                        GalleryViewMode.FULLSCREEN
                    else -> state.galleryViewMode
                }
                state.copy(
                    recentPhotos = merged,
                    galleryViewMode = nextMode,
                    galleryInitialIndex = if (!hasItems && nextMode == GalleryViewMode.FULLSCREEN) 0 else state.galleryInitialIndex
                )
            }
        }
    }

    fun openGalleryGrid() {
        deviceTelemetry.performTickHaptic()
        _uiState.update { it.copy(galleryViewMode = GalleryViewMode.GRID) }
        viewModelScope.launch {
            val refreshed = mediaStoreSaver.loadRecentStudioPhotos()
            _uiState.update { state ->
                state.copy(
                    recentPhotos = GalleryMediaListUtils.mergeNewestFirst(
                        inMemory = state.recentPhotos,
                        fromMediaStore = refreshed,
                        deletedUris = recentlyDeletedUris.toSet()
                    )
                )
            }
        }
    }

    fun openFullscreenAtIndex(index: Int) {
        deviceTelemetry.performTickHaptic()
        _uiState.update { state ->
            val safeIdx = index.coerceIn(0, (state.recentPhotos.size - 1).coerceAtLeast(0))
            state.copy(
                galleryViewMode = if (state.recentPhotos.isNotEmpty()) GalleryViewMode.FULLSCREEN else GalleryViewMode.GRID,
                galleryInitialIndex = safeIdx
            )
        }
    }

    fun closeGallery() {
        _uiState.update {
            it.copy(
                galleryViewMode = GalleryViewMode.CLOSED,
                pendingDeleteConsent = null
            )
        }
    }

    fun setGallerySheetVisible(visible: Boolean) {
        if (visible) openRecentMediaFullscreen() else closeGallery()
    }

    fun requestDeleteMedia(photo: CapturedPhoto, currentIndex: Int) {
        deviceTelemetry.performTickHaptic(heavy = true)
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
        viewModelScope.launch {
            when (val res = mediaStoreSaver.deleteMediaItem(photo.uriString)) {
                is MediaDeleteResult.Deleted -> {
                    finalizeMediaDeleted(photo, currentIndex)
                }
                is MediaDeleteResult.RequiresUserConsent -> {
                    _uiState.update {
                        it.copy(
                            pendingDeleteConsent = PendingDeleteConsent(
                                photo = photo,
                                pageIndex = currentIndex,
                                intentSender = res.intentSender
                            )
                        )
                    }
                }
                is MediaDeleteResult.Failed -> {
                    showBanner(strings.mediaDeleteFailedNotice)
                }
            }
        }
    }

    fun onSystemDeleteApproved() {
        val pending = _uiState.value.pendingDeleteConsent ?: return
        _uiState.update { it.copy(pendingDeleteConsent = null) }
        viewModelScope.launch {
            finalizeMediaDeleted(pending.photo, pending.pageIndex)
        }
    }

    fun onSystemDeleteCancelled() {
        _uiState.update { it.copy(pendingDeleteConsent = null) }
    }

    private suspend fun finalizeMediaDeleted(photo: CapturedPhoto, currentIndex: Int) {
        recentlyDeletedUris.add(photo.uriString)
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)

        var newLatest: CapturedPhoto? = null
        _uiState.update { state ->
            val (remaining, nextIdx) = GalleryMediaListUtils.removeAndComputeNextIndex(
                current = state.recentPhotos,
                deletedUri = photo.uriString,
                currentIndex = currentIndex
            )
            newLatest = remaining.firstOrNull()
            state.copy(
                recentPhotos = remaining,
                galleryInitialIndex = nextIdx ?: 0,
                galleryViewMode = if (nextIdx == null) GalleryViewMode.CLOSED else state.galleryViewMode,
                pendingDeleteConsent = null
            )
        }

        // Sync camera thumbnail / widget data immediately so deleted media is never left behind
        val latest = newLatest
        preferences.setLastCapturedWidgetData(
            uri = latest?.uriString.orEmpty(),
            filmName = latest?.filmName.orEmpty(),
            exifSummary = if (latest != null) _uiState.value.settings.lastCapturedExif else ""
        )
        WidgetUpdater.refreshAllWidgets(appContext)
        showBanner(strings.mediaDeletedNotice)
    }

    fun setSettingsDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = visible) }
    }

    fun setManageColorsDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showManageColorsDialog = visible) }
    }

    fun setChangelogDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showChangelogDialog = visible) }
    }

    fun setWidgetsDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showWidgetsDialog = visible) }
    }

    fun setReloadRollDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showReloadRollDialog = visible) }
    }

    fun importMultipleCubeLuts(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
        viewModelScope.launch {
            _uiState.update { it.copy(batchImportProgress = 0.05f) }
            val result = lutRepository.importMultipleCubeLuts(uris) { done, total ->
                val frac = (done.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                _uiState.update { it.copy(batchImportProgress = frac) }
            }
            delay(220L)
            _uiState.update { it.copy(batchImportProgress = null) }
            if (result.imported.isNotEmpty()) {
                setCategory(LutCategory.MINE)
                selectPreset(result.imported.first().id, showToastCard = true)
                val msg = if (result.imported.size == 1) {
                    "${strings.lutImported}: ${result.imported.first().name}"
                } else {
                    String.format(Locale.US, strings.batchImportedSummary, result.imported.size)
                }
                showBanner(msg)
            } else {
                showBanner(strings.lutInvalid)
            }
        }
    }

    fun deleteCustomLut(presetId: String) {
        deleteOrHidePreset(presetId)
    }

    fun deleteOrHidePreset(presetId: String) {
        if (presetId == FilmPresets.originalPreset.id) return
        deviceTelemetry.performTickHaptic()
        val isBuiltIn = FilmPresets.builtInPresets.any { it.id == presetId }
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
        viewModelScope.launch {
            if (isBuiltIn) {
                preferences.hideDefaultPreset(presetId)
                _uiState.update {
                    it.copy(
                        settings = it.settings.copy(
                            hiddenDefaultPresetIds = it.settings.hiddenDefaultPresetIds + presetId
                        )
                    )
                }
            } else {
                lutRepository.deleteCustomLut(presetId)
            }
            val remaining = _uiState.value.allPresets
            if (_uiState.value.settings.activePresetId == presetId) {
                val fallbackId = remaining.firstOrNull()?.id ?: FilmPresets.originalPreset.id
                selectPreset(fallbackId, showToastCard = false)
            }
            showBanner(strings.colorRemovedNotice)
        }
    }

    fun restoreDefaultPreset(presetId: String) {
        deviceTelemetry.performTickHaptic()
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
        viewModelScope.launch {
            preferences.restoreDefaultPreset(presetId)
            _uiState.update {
                it.copy(
                    settings = it.settings.copy(
                        hiddenDefaultPresetIds = it.settings.hiddenDefaultPresetIds - presetId
                    )
                )
            }
            val preset = FilmPresets.builtInPresets.firstOrNull { it.id == presetId }
            if (preset != null) {
                showBanner("${strings.colorAddedNotice}: ${preset.name}")
            }
        }
    }

    fun restoreAllDefaultPresets() {
        deviceTelemetry.performTickHaptic(heavy = true)
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
        viewModelScope.launch {
            preferences.restoreAllDefaultPresets()
            _uiState.update {
                it.copy(settings = it.settings.copy(hiddenDefaultPresetIds = emptySet()))
            }
            showBanner(strings.allColorsRestoredNotice)
        }
    }

    fun createCustomFilmRecipe(
        name: String,
        shortLabel: String,
        category: LutCategory,
        accentHex: Long,
        shaderParams: com.filmsim.studio.app.data.FilmShaderParams
    ) {
        deviceTelemetry.performTickHaptic(heavy = true)
        val strings = LocalizationManager.getStrings(_uiState.value.settings.languageCode)
        viewModelScope.launch {
            val created = lutRepository.createCustomRecipe(
                name = name,
                shortLabel = shortLabel,
                category = category,
                accentHex = accentHex,
                shaderParams = shaderParams
            )
            selectPreset(created.id, showToastCard = true)
            showBanner("${strings.colorAddedNotice}: ${created.name}")
        }
    }

    fun loadGalleryPhotoForGrading(uri: Uri) {
        viewModelScope.launch {
            val bmp = mediaStoreSaver.decodeUriForGrading(uri)
            if (bmp != null) {
                gradingSourceBitmap?.recycle()
                gradingSourceBitmap = bmp
                glEngine.setCustomGradingPhoto(bmp)
                _uiState.update { it.copy(isGradingImportedPhoto = true) }
            }
        }
    }

    fun exitPhotoGradingToLive() {
        glEngine.setCustomGradingPhoto(null)
        gradingSourceBitmap?.recycle()
        gradingSourceBitmap = null
        _uiState.update { it.copy(isGradingImportedPhoto = false) }
    }

    fun startVideoRecording() {
        if (_uiState.value.isRecordingVideo || !recordingTransitioning.compareAndSet(false, true)) return
        val state = _uiState.value
        val strings = LocalizationManager.getStrings(state.settings.languageCode)
        val bodyMode = if (isShootingBody(state.settings.activeCameraMode)) {
            state.settings.activeCameraMode
        } else {
            state.activeBodyMode
        }
        val effectiveCfg = state.effectiveVideoConfig
        val effectiveQuality = effectiveCfg.effectiveQuality
        val (videoW, videoH) = videoDimensionsForMode(bodyMode, effectiveQuality)
        val audioGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        _uiState.update { it.copy(hasAudioPermission = audioGranted) }

        // Video mode NEVER plays mechanical shutter sound; gentle pip only
        nikonShutterAudio.triggerVideoCue(state.settings.shutterSoundMode)
        val targetFps = effectiveCfg.effectiveFps.coerceIn(24, 60)
        glEngine.setFast4k60Mode(effectiveQuality == VideoQuality.UHD_60 && targetFps >= 55)

        viewModelScope.launch {
            try {
                val recorder = FilmVideoRecorder(
                    context = appContext,
                    width = videoW,
                    height = videoH,
                    withAudio = audioGranted,
                    fps = targetFps,
                    videoQuality = effectiveQuality
                )
                val inputSurface = withContext(Dispatchers.IO) { recorder.start() }.getOrElse {
                    showBanner(strings.videoFailed)
                    return@launch
                }

                val eglAttached = suspendCancellableCoroutine<Boolean> { cont ->
                    glEngine.startRecordingSurface(
                        surface = inputSurface,
                        width = recorder.width,
                        height = recorder.height,
                        startTimeNs = recorder.startTimeNs
                    ) { ok ->
                        if (cont.isActive) cont.resume(ok)
                    }
                }

                if (!eglAttached) {
                    withContext(Dispatchers.IO) { recorder.stopAndFinalize() }
                    showBanner(strings.videoFailed)
                    return@launch
                }

                activeVideoRecorder = recorder
                val audioActive = recorder.isAudioEnabled
                val startedAtMs = System.currentTimeMillis()
                _uiState.update {
                    it.copy(
                        isRecordingVideo = true,
                        recordingDurationMs = 0L,
                        isRecordingAudioActive = audioActive
                    )
                }
                showBanner(if (audioActive) strings.videoRecordingStarted else strings.videoMicMuted)

                recordingTimerJob?.cancel()
                recordingTimerJob = viewModelScope.launch {
                    while (_uiState.value.isRecordingVideo) {
                        val elapsed = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                        _uiState.update { it.copy(recordingDurationMs = elapsed) }
                        delay(250L)
                    }
                }
            } finally {
                recordingTransitioning.set(false)
            }
        }
    }

    fun stopVideoRecording() {
        val recorder = activeVideoRecorder ?: return
        if (!recordingTransitioning.compareAndSet(false, true)) return
        val state = _uiState.value
        val strings = LocalizationManager.getStrings(state.settings.languageCode)
        val presetName = state.activePreset.name
        val isHalf = state.settings.activeCameraMode == CameraMode.X_HALF

        activeVideoRecorder = null
        recordingTimerJob?.cancel()
        recordingTimerJob = null
        nikonShutterAudio.triggerVideoCue(state.settings.shutterSoundMode)

        _uiState.update {
            it.copy(
                isRecordingVideo = false,
                recordingDurationMs = 0L,
                isRecordingAudioActive = false
            )
        }

        val queued = pendingCounter.incrementAndGet()
        _uiState.update { it.copy(pendingCaptureCount = queued) }

        viewModelScope.launch {
            try {
                // Detach EGLSurface first so MediaCodec receives a clean EOS without dangling producer
                suspendCancellableCoroutine<Unit> { cont ->
                    glEngine.stopRecordingSurface {
                        if (cont.isActive) cont.resume(Unit)
                    }
                }

                val recorded = withContext(Dispatchers.IO) {
                    recorder.stopAndFinalize()
                }.getOrElse {
                    showBanner(strings.videoFailed)
                    return@launch
                }

                val saved = mediaStoreSaver.saveVideoFileToGallery(
                    tempVideoFile = recorded.tempFile,
                    presetName = presetName,
                    durationMs = recorded.durationMs,
                    isHalfFrame = isHalf
                )
                saved.onSuccess { videoEntry ->
                    _uiState.update { s ->
                        s.copy(
                            recentPhotos = GalleryMediaListUtils.mergeNewestFirst(
                                inMemory = listOf(videoEntry) + s.recentPhotos,
                                fromMediaStore = emptyList(),
                                deletedUris = recentlyDeletedUris.toSet()
                            )
                        )
                    }
                    showBanner(strings.videoSaved)
                }.onFailure {
                    showBanner(strings.videoFailed)
                }
            } finally {
                val left = pendingCounter.decrementAndGet().coerceAtLeast(0)
                _uiState.update { it.copy(pendingCaptureCount = left) }
                recordingTransitioning.set(false)
            }
        }
    }

    private fun videoDimensionsForMode(mode: CameraMode, quality: VideoQuality): Pair<Int, Int> {
        if (quality.is4k) {
            return when (mode) {
                CameraMode.X100VI -> 3840 to 2160
                CameraMode.X_HALF -> 1440 to 2160
                CameraMode.MEDIUM_FORMAT -> 2880 to 2160
                CameraMode.XPAN -> 3840 to 1408
                CameraMode.LUT_STUDIO, CameraMode.QUICK -> 3840 to 2160
            }
        }
        return when (mode) {
            CameraMode.X100VI -> 1920 to 1080
            CameraMode.X_HALF -> 1088 to 1632
            CameraMode.MEDIUM_FORMAT -> 1440 to 1080
            CameraMode.XPAN -> 1920 to 704
            CameraMode.LUT_STUDIO, CameraMode.QUICK -> 1920 to 1080
        }
    }

    fun capturePhoto() {
        val state = _uiState.value
        val strings = LocalizationManager.getStrings(state.settings.languageCode)

        // Authentic procedural Nikon dual-curtain mechanical shutter sound + synchronized tactile haptic
        nikonShutterAudio.triggerPhotoShutter(state.settings.shutterSoundMode)

        // Authentic 85ms mechanical Negative Film Shutter Flash directly in GLSL
        glEngine.triggerNegativeShutterFlash()

        val captureBody = if (isShootingBody(state.settings.activeCameraMode)) {
            state.settings.activeCameraMode
        } else {
            state.activeBodyMode
        }

        if (captureBody == CameraMode.X_HALF) {
            _uiState.update { it.copy(winderRotationCount = it.winderRotationCount + 1) }
        }

        val effectiveQuality = when (state.settings.captureMode) {
            CaptureMode.UP -> 98
            CaptureMode.HQ, CaptureMode.HQ_RAW -> state.settings.jpegQuality.coerceAtLeast(95)
            else -> state.settings.jpegQuality
        }

        val config = CapturePostProcessConfig(
            preset = state.activePreset,
            lutData = lutRepository.getCachedLutFast(state.activePreset.cubeFilePath),
            evOffset = state.settings.evOffset,
            toneTemp = state.settings.toneTemp,
            toneTint = state.settings.toneTint,
            intensity = state.settings.intensity,
            nightMode = state.settings.nightModeEnabled,
            cameraMode = captureBody,
            quartzDateEnabled = state.settings.quartzDateEnabled,
            watermarkEnabled = state.settings.watermarkEnabled,
            watermarkStyle = state.settings.watermarkStyle,
            customDeviceName = state.settings.customDeviceName,
            telemetry = state.telemetry,
            quickContrast = state.settings.quickContrast,
            quickHighlights = state.settings.quickHighlights,
            quickShadows = state.settings.quickShadows,
            quickSaturation = state.settings.quickSaturation,
            wbKelvin = if (state.settings.wbKelvinEnabled) state.settings.wbKelvin.toFloat() else 5500f,
            zoomRatio = state.activeZoomRatio
        )

        val savedBanner = if (state.settings.captureMode == CaptureMode.HQ_RAW && state.telemetry.supportsRaw) {
            strings.rawSavedNotice
        } else {
            strings.photoSaved
        }

        val importedBmp = gradingSourceBitmap
        if (state.isGradingImportedPhoto && importedBmp != null) {
            enqueueBackgroundProcessAndSave(
                source = importedBmp.copy(Bitmap.Config.ARGB_8888, false),
                rotationDegrees = 0,
                config = config,
                jpegQuality = effectiveQuality,
                savedMsg = savedBanner
            )
            return
        }

        if (state.telemetry.isLiveCamera) {
            cameraController.captureRawJpegBytes(
                onCaptured = { jpegBytes, rotation ->
                    enqueueBackgroundJpegProcessAndSave(jpegBytes, rotation, config, effectiveQuality, savedBanner)
                },
                onError = {
                    val fallback = FallbackSceneGenerator.loadOrCreate(appContext)
                    enqueueBackgroundProcessAndSave(fallback, 0, config, effectiveQuality, savedBanner)
                }
            )
        } else {
            val fallback = FallbackSceneGenerator.loadOrCreate(appContext)
            enqueueBackgroundProcessAndSave(fallback, 0, config, effectiveQuality, savedBanner)
        }
    }

    private fun enqueueBackgroundJpegProcessAndSave(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        config: CapturePostProcessConfig,
        jpegQuality: Int,
        savedMsg: String
    ) {
        val queued = pendingCounter.incrementAndGet()
        _uiState.update { it.copy(pendingCaptureCount = queued) }

        viewModelScope.launch(captureExportDispatcher) {
            try {
                val resolvedConfig = if (config.lutData == null && !config.preset.cubeFilePath.isNullOrBlank()) {
                    config.copy(lutData = lutRepository.getParsedLutAsync(config.preset.cubeFilePath))
                } else {
                    config
                }
                val processed = OffscreenFilmProcessor.processRawJpegBytes(
                    jpegBytes = jpegBytes,
                    rotationDegrees = rotationDegrees,
                    config = resolvedConfig
                )
                saveProcessedBitmapAndNotify(processed, config, jpegQuality, savedMsg)
            } catch (t: Throwable) {
                showBanner(t.message ?: "Save failed")
            } finally {
                val left = pendingCounter.decrementAndGet().coerceAtLeast(0)
                _uiState.update { it.copy(pendingCaptureCount = left) }
            }
        }
    }

    private fun enqueueBackgroundProcessAndSave(
        source: Bitmap,
        rotationDegrees: Int,
        config: CapturePostProcessConfig,
        jpegQuality: Int,
        savedMsg: String
    ) {
        val queued = pendingCounter.incrementAndGet()
        _uiState.update { it.copy(pendingCaptureCount = queued) }

        viewModelScope.launch(captureExportDispatcher) {
            try {
                val resolvedConfig = if (config.lutData == null && !config.preset.cubeFilePath.isNullOrBlank()) {
                    config.copy(lutData = lutRepository.getParsedLutAsync(config.preset.cubeFilePath))
                } else {
                    config
                }
                val processed = try {
                    OffscreenFilmProcessor.processFullResBitmap(source, rotationDegrees, resolvedConfig)
                } finally {
                    source.recycle()
                }
                saveProcessedBitmapAndNotify(processed, config, jpegQuality, savedMsg)
            } catch (t: Throwable) {
                showBanner(t.message ?: "Save failed")
            } finally {
                val left = pendingCounter.decrementAndGet().coerceAtLeast(0)
                _uiState.update { it.copy(pendingCaptureCount = left) }
            }
        }
    }

    private suspend fun saveProcessedBitmapAndNotify(
        processed: Bitmap,
        config: CapturePostProcessConfig,
        jpegQuality: Int,
        savedMsg: String
    ) {
        val result = try {
            mediaStoreSaver.saveBitmapToGallery(
                bitmap = processed,
                presetName = config.preset.name,
                jpegQuality = jpegQuality,
                telemetry = config.telemetry,
                isHalfFrame = config.cameraMode == CameraMode.X_HALF
            )
        } finally {
            processed.recycle()
        }

        result.onSuccess { photo ->
            if (config.cameraMode == CameraMode.X_HALF) {
                preferences.incrementRollShot()
            }
            val exifSummary = "${config.telemetry.focalLengthMm}mm · ${config.telemetry.apertureLowerFormatted} · ${config.telemetry.shutterFormatted}s · ISO ${config.telemetry.iso}"
            preferences.setLastCapturedWidgetData(
                uri = photo.uriString,
                filmName = config.preset.name,
                exifSummary = exifSummary
            )
            WidgetUpdater.refreshAllWidgets(appContext)
            _uiState.update { state ->
                state.copy(
                    recentPhotos = GalleryMediaListUtils.mergeNewestFirst(
                        inMemory = listOf(photo) + state.recentPhotos,
                        fromMediaStore = emptyList(),
                        deletedUris = recentlyDeletedUris.toSet()
                    )
                )
            }
            showBanner(savedMsg)
        }.onFailure { err ->
            showBanner(err.message ?: "Save failed")
        }
    }

    fun stitchAndSaveDiptych(leftPhoto: CapturedPhoto, rightPhoto: CapturedPhoto) {
        val state = _uiState.value
        val strings = LocalizationManager.getStrings(state.settings.languageCode)
        viewModelScope.launch(captureExportDispatcher) {
            val res = mediaStoreSaver.createAndSaveDiptych(
                leftUriString = leftPhoto.uriString,
                rightUriString = rightPhoto.uriString,
                jpegQuality = state.settings.jpegQuality,
                telemetry = state.telemetry
            )
            res.onSuccess { stitched ->
                deviceTelemetry.performTickHaptic(heavy = true)
                _uiState.update { state ->
                    state.copy(
                        recentPhotos = GalleryMediaListUtils.mergeNewestFirst(
                            inMemory = listOf(stitched) + state.recentPhotos,
                            fromMediaStore = emptyList(),
                            deletedUris = recentlyDeletedUris.toSet()
                        )
                    )
                }
                showBanner(strings.diptychSaved)
            }.onFailure { err ->
                showBanner(err.message ?: "Diptych failed")
            }
        }
    }

    fun notifyBanner(message: String) {
        showBanner(message)
    }

    private fun syncRendererWithState() {
        val st = _uiState.value
        glEngine.updateControls(
            evOffset = st.settings.evOffset,
            toneTemp = st.settings.toneTemp,
            toneTint = st.settings.toneTint,
            filterIntensity = st.settings.intensity,
            originalCompare = st.isShowingOriginal,
            nightMode = st.settings.nightModeEnabled,
            contrastAdjust = st.settings.quickContrast,
            highlightsAdjust = st.settings.quickHighlights,
            shadowsAdjust = st.settings.quickShadows,
            wbKelvinTemp = if (st.settings.wbKelvinEnabled) st.settings.wbKelvin.toFloat() else 5500f,
            saturationAdjust = st.settings.quickSaturation
        )
        val matchedLens = st.availableLenses.minByOrNull { kotlin.math.abs(it.zoomRatio - st.activeZoomRatio) }
        glEngine.updateZoomSmooth(st.activeZoomRatio, isUltraWide = matchedLens?.isUltraWide == true || st.activeZoomRatio < 0.85f)
        glEngine.setVideoStabilizationMode(st.settings.videoStabilizationMode)
    }

    private fun showBanner(message: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusBannerMessage = message) }
            delay(2400L)
            _uiState.update { current ->
                if (current.statusBannerMessage == message) {
                    current.copy(statusBannerMessage = null)
                } else {
                    current
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        shutterCountdownJob?.cancel()
        recordingTimerJob?.cancel()
        activeVideoRecorder?.let { rec ->
            activeVideoRecorder = null
            glEngine.stopRecordingSurface {
                runCatching { rec.stopAndFinalize() }
            }
        }
        gradingSourceBitmap?.recycle()
        gradingSourceBitmap = null
        cameraController.release()
        nikonShutterAudio.release()
        deviceTelemetry.release()
        glEngine.release()
        captureExportExecutor.execute { OffscreenFilmProcessor.release() }
        captureExportExecutor.shutdown()
    }
}
