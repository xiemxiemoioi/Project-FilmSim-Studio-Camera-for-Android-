package com.filmsim.studio.app.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.filmsim.studio.app.camera.HomographyMatrixBuilder
import com.filmsim.studio.app.camera.Quaternion
import com.filmsim.studio.app.camera.RealTimeGyroStabilizer
import com.filmsim.studio.app.data.FilmPreset
import com.filmsim.studio.app.data.FilmShaderParams
import com.filmsim.studio.app.data.VideoStabilizationMode
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated EGL14 + OpenGL ES 3.00 ES rendering engine backed by a single HandlerThread.
 *
 * Key architecture guarantees:
 * - Zero GLSurfaceView / SurfaceView Z-order hole-punching bugs inside Compose tab layouts.
 * - Single persistent EGLContext + camera SurfaceTexture so switching between X100VI, X Half,
 *   4:3 MF, XPAN, Bộ lọc, and Quick swaps only the lightweight TextureView window EGLSurface
 *   without restarting CameraX or leaking EGL resources.
 * - Exact Rotation + Center-Crop (Cover-Crop) uCorrectionMatrix preventing 180° inversion and
 *   aspect-ratio stretching across all 6 camera viewports.
 */
class FilmGlEngine(
    private val context: Context,
    private val onCameraSurfaceTextureReady: (SurfaceTexture) -> Unit
) {
    private val renderThread = HandlerThread("FilmGlEgl14Thread").apply { start() }
    private val renderHandler = Handler(renderThread.looper)

    // EGL14 objects (accessed strictly on renderThread)
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglConfig: EGLConfig? = null
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var dummyPbufferSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var encoderSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var boundOutputSurfaceTexture: SurfaceTexture? = null
    private val recordingActive = AtomicBoolean(false)
    @Volatile private var videoWidth = 1920
    @Volatile private var videoHeight = 1080
    @Volatile private var videoStartTimeNs = 0L
    @Volatile private var firstCameraFrameTimestampNs = -1L
    private var lastCameraTimestampNs = 0L
    private var lastEncoderPtsNs = 0L

    // OpenGL ES 3.0 programs & textures (accessed strictly on renderThread)
    private var oesProgram: FilmShaderProgram? = null
    private var tex2DProgram: FilmShaderProgram? = null
    private var oesTextureId = 0
    private var fallbackTextureId = 0
    private var customPhotoTextureId = 0
    private var lutTextureId = 0
    private var cameraSurfaceTexture: SurfaceTexture? = null

    private val frameAvailable = AtomicBoolean(false)
    private val dirtyStateRequested = AtomicBoolean(true)
    private val renderScheduled = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    private val stMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val correctionMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val stabMatrix = FloatArray(9).apply { HomographyMatrixBuilder.setIdentity3x3(this) }
    private val identityFlipYMatrix = FloatArray(16).apply {
        Matrix.setIdentityM(this, 0)
        // Standard GL_TEXTURE_2D Bitmap vertical orientation correction
        this[5] = -1f
        this[13] = 1f
    }

    // Viewport & Camera buffer geometry
    @Volatile private var viewWidth = 1280
    @Volatile private var viewHeight = 720
    @Volatile private var cameraBufWidth = 1920
    @Volatile private var cameraBufHeight = 1080
    @Volatile private var cameraSensorToDisplayDegrees = 0
    @Volatile private var cameraDisplayRotationDegrees = 90
    @Volatile private var cameraHasTransform = true
    @Volatile private var isFrontCamera = false

    @Volatile private var fallbackWidth = 1280
    @Volatile private var fallbackHeight = 960
    @Volatile private var customPhotoWidth = 1
    @Volatile private var customPhotoHeight = 1

    // Grading & live camera state
    @Volatile private var useLiveCamera = false
    @Volatile private var pendingCustomPhoto: Bitmap? = null
    @Volatile private var clearCustomPhotoFlag = false
    @Volatile private var hasCustomPhoto = false

    @Volatile private var pendingLutUpload: CubeLutData? = null
    @Volatile private var clearLutFlag = false
    @Volatile private var loadedLutSize = 33f
    @Volatile private var loadedDomainMin = floatArrayOf(0f, 0f, 0f)
    @Volatile private var loadedDomainMax = floatArrayOf(1f, 1f, 1f)
    @Volatile private var hasActiveLutTexture = false

    @Volatile private var currentParams = FilmShaderParams()
    @Volatile private var previousParams = FilmShaderParams()
    @Volatile private var ev = 0f
    @Volatile private var temp = 0f
    @Volatile private var tint = 0f
    @Volatile private var intensity = 0.9f
    @Volatile private var showOriginal = false
    @Volatile private var isOriginalPreset = false
    @Volatile private var nightBoost = 0f
    @Volatile private var quickContrast = 0f
    @Volatile private var quickHighlights = 0f
    @Volatile private var quickShadows = 0f
    @Volatile private var quickSaturation = 0f
    @Volatile private var wbKelvin = 5500f
    @Volatile private var zoomSmoothFactor = 0.18f
    @Volatile private var fast4k60Mode = false
    @Volatile private var wipeStartTimeMs = 0L
    @Volatile private var invertFlashStartMs = 0L
    @Volatile private var lastPresetId = ""

    // Real-time 3D Quaternion + Perspective Homography Gyro-EIS (active ONLY in Video mode when != OFF & resumed)
    private val gyroStabilizer = RealTimeGyroStabilizer(context)
    @Volatile private var videoModeActive = false
    @Volatile private var videoStabilizationMode = VideoStabilizationMode.STANDARD
    @Volatile private var activeZoomRatioForEis = 1.0f
    @Volatile private var activeLensIsUltraWide = false
    private var lastFrameCorrectionQuat = Quaternion.IDENTITY
    private var videoEisBlend = 0f
    private var lastEisStepMs = 0L

    private val startTimeMs = SystemClock.uptimeMillis()

    init {
        renderHandler.post { initEglContextAndResources() }
    }

    fun attachOutputSurface(outputSurfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (released.get()) return
        renderHandler.post {
            if (released.get() || eglContext == EGL14.EGL_NO_CONTEXT) return@post
            val cfg = eglConfig ?: return@post

            // Destroy any prior TextureView window surface before binding the new one
            destroyWindowSurfaceLocked()

            val attribs = intArrayOf(EGL14.EGL_NONE)
            val newSurface = EGL14.eglCreateWindowSurface(
                eglDisplay, cfg, outputSurfaceTexture, attribs, 0
            )
            if (newSurface == EGL14.EGL_NO_SURFACE) {
                Log.e(TAG, "eglCreateWindowSurface failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
                makeDummyCurrentLocked()
                return@post
            }

            windowSurface = newSurface
            boundOutputSurfaceTexture = outputSurfaceTexture
            viewWidth = width.coerceAtLeast(1)
            viewHeight = height.coerceAtLeast(1)

            if (EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)) {
                // Prevent Adreno 660 from stalling on 144Hz display VSync when camera delivers 30/60fps
                EGL14.eglSwapInterval(eglDisplay, 0)
                GLES30.glViewport(0, 0, viewWidth, viewHeight)
                dirtyStateRequested.set(true)
                drawFrameLocked()
            }
        }
    }

    fun updateOutputSize(outputSurfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (released.get()) return
        renderHandler.post {
            if (released.get()) return@post
            if (boundOutputSurfaceTexture === outputSurfaceTexture) {
                viewWidth = width.coerceAtLeast(1)
                viewHeight = height.coerceAtLeast(1)
                if (windowSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)
                    GLES30.glViewport(0, 0, viewWidth, viewHeight)
                    dirtyStateRequested.set(true)
                    drawFrameLocked()
                }
            }
        }
    }

    fun detachOutputSurface(outputSurfaceTexture: SurfaceTexture) {
        if (released.get()) return
        renderHandler.post {
            if (released.get()) return@post
            // Critical guard for Compose tab switching: ignore stale TextureView destruction
            // if the newly selected tab's TextureView has already attached!
            if (boundOutputSurfaceTexture === outputSurfaceTexture) {
                destroyWindowSurfaceLocked()
                makeDummyCurrentLocked()
            }
        }
    }

    fun startRecordingSurface(
        surface: Surface,
        width: Int,
        height: Int,
        startTimeNs: Long,
        onReady: (Boolean) -> Unit
    ) {
        if (released.get()) {
            onReady(false)
            return
        }
        renderHandler.post {
            if (released.get() || eglContext == EGL14.EGL_NO_CONTEXT || eglConfig == null) {
                onReady(false)
                return@post
            }
            destroyEncoderSurfaceLocked()
            val attribs = intArrayOf(EGL14.EGL_NONE)
            val newEncSurface = EGL14.eglCreateWindowSurface(
                eglDisplay, eglConfig, surface, attribs, 0
            )
            if (newEncSurface == EGL14.EGL_NO_SURFACE) {
                Log.e(TAG, "Failed to create encoder EGLSurface: 0x${Integer.toHexString(EGL14.eglGetError())}")
                onReady(false)
                return@post
            }
            encoderSurface = newEncSurface
            videoWidth = width.coerceAtLeast(16)
            videoHeight = height.coerceAtLeast(16)
            videoStartTimeNs = startTimeNs
            firstCameraFrameTimestampNs = -1L
            lastEncoderPtsNs = 0L
            recordingActive.set(true)
            onReady(true)
            drawFrameLocked()
            scheduleRecordingTickerLocked()
        }
    }

    fun stopRecordingSurface(onStopped: () -> Unit) {
        recordingActive.set(false)
        if (released.get()) {
            onStopped()
            return
        }
        renderHandler.post {
            destroyEncoderSurfaceLocked()
            if (windowSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)
            } else {
                makeDummyCurrentLocked()
            }
            onStopped()
        }
    }

    private fun scheduleRecordingTickerLocked() {
        if (!recordingActive.get() || released.get()) return
        renderHandler.postDelayed({
            if (recordingActive.get() && !released.get()) {
                // Keep feeding 60fps frames when camera sensor isn't pushing frames (demo / photo-grade mode)
                if (!useLiveCamera || hasCustomPhoto) {
                    requestRender()
                }
                scheduleRecordingTickerLocked()
            }
        }, 16L)
    }

    fun updateCameraTransform(
        active: Boolean,
        bufferW: Int,
        bufferH: Int,
        sensorToDisplayDegrees: Int,
        displayRotationDegrees: Int,
        hasCameraTransform: Boolean,
        frontCamera: Boolean
    ) {
        useLiveCamera = active
        if (bufferW > 0 && bufferH > 0) {
            cameraBufWidth = bufferW
            cameraBufHeight = bufferH
        }
        cameraSensorToDisplayDegrees = ((sensorToDisplayDegrees % 360) + 360) % 360
        cameraDisplayRotationDegrees = ((displayRotationDegrees % 360) + 360) % 360
        cameraHasTransform = hasCameraTransform
        isFrontCamera = frontCamera
        gyroStabilizer.updateCameraFacing(frontCamera = frontCamera)
        requestRender()
    }

    fun setVideoModeActive(isVideo: Boolean) {
        if (videoModeActive == isVideo) return
        videoModeActive = isVideo
        gyroStabilizer.setVideoModeActive(isVideo)
        if (!isVideo) {
            lastFrameCorrectionQuat = Quaternion.IDENTITY
        }
        requestRender()
    }

    fun setVideoStabilizationMode(mode: VideoStabilizationMode) {
        if (videoStabilizationMode == mode) return
        videoStabilizationMode = mode
        gyroStabilizer.setStabilizationMode(mode)
        if (mode == VideoStabilizationMode.OFF) {
            lastFrameCorrectionQuat = Quaternion.IDENTITY
        }
        requestRender()
    }

    fun setFast4k60Mode(enabled: Boolean) {
        if (fast4k60Mode == enabled) return
        fast4k60Mode = enabled
        requestRender()
    }

    fun setLifecycleResumed(resumed: Boolean) {
        gyroStabilizer.setLifecycleResumed(resumed)
        if (!resumed) {
            lastFrameCorrectionQuat = Quaternion.IDENTITY
        }
    }

    fun syncDisplayRotation(displayRotationDegrees: Int) {
        val normalized = ((displayRotationDegrees % 360) + 360) % 360
        if (cameraDisplayRotationDegrees != normalized) {
            cameraDisplayRotationDegrees = normalized
            requestRender()
        }
    }

    fun setCameraActive(active: Boolean) {
        useLiveCamera = active
        requestRender()
    }

    fun updatePreset(preset: FilmPreset, lutData: CubeLutData?, animateWipe: Boolean = true) {
        if (lastPresetId.isNotEmpty() && lastPresetId != preset.id && animateWipe) {
            previousParams = currentParams
            wipeStartTimeMs = SystemClock.uptimeMillis()
        } else if (!animateWipe) {
            previousParams = preset.shaderParams
            wipeStartTimeMs = 0L
        }
        lastPresetId = preset.id
        isOriginalPreset = preset.isOriginalBypass
        currentParams = preset.shaderParams
        if (lutData != null && !preset.isOriginalBypass) {
            pendingLutUpload = lutData
            clearLutFlag = false
        } else {
            pendingLutUpload = null
            clearLutFlag = true
        }
        requestRender()
    }

    fun triggerNegativeShutterFlash() {
        invertFlashStartMs = SystemClock.uptimeMillis()
        requestRender()
    }

    fun updateControls(
        evOffset: Float,
        toneTemp: Float,
        toneTint: Float,
        filterIntensity: Float,
        originalCompare: Boolean,
        nightMode: Boolean,
        contrastAdjust: Float = 0f,
        highlightsAdjust: Float = 0f,
        shadowsAdjust: Float = 0f,
        wbKelvinTemp: Float = 5500f,
        saturationAdjust: Float = 0f
    ) {
        ev = evOffset
        temp = toneTemp
        tint = toneTint
        intensity = filterIntensity
        showOriginal = originalCompare
        nightBoost = if (nightMode) 0.42f else 0f
        quickContrast = contrastAdjust.coerceIn(-1f, 1f)
        quickHighlights = highlightsAdjust.coerceIn(-1f, 1f)
        quickShadows = shadowsAdjust.coerceIn(-1f, 1f)
        quickSaturation = saturationAdjust.coerceIn(-1f, 1f)
        wbKelvin = wbKelvinTemp.coerceIn(2500f, 10000f)
        requestRender()
    }

    fun updateZoomSmooth(zoomRatio: Float, isUltraWide: Boolean = zoomRatio < 0.85f) {
        activeZoomRatioForEis = zoomRatio.coerceAtLeast(0.5f)
        activeLensIsUltraWide = isUltraWide || zoomRatio < 0.85f
        // Silky edge-preserving bilateral smooth scales cleanly from 0.18 at 1x up to 0.72 at 3x+
        zoomSmoothFactor = (0.18f + (zoomRatio - 1f).coerceAtLeast(0f) * 0.24f).coerceIn(0.18f, 0.74f)
        requestRender()
    }

    fun setCustomGradingPhoto(bitmap: Bitmap?) {
        if (bitmap == null) {
            clearCustomPhotoFlag = true
            pendingCustomPhoto = null
        } else {
            pendingCustomPhoto = bitmap
            clearCustomPhotoFlag = false
        }
        requestRender()
    }

    /**
     * Strict RENDERMODE_WHEN_DIRTY trigger: queues a single GPU draw pass on renderThread
     * ONLY when a new camera frame arrives via SurfaceTexture.setOnFrameAvailableListener or
     * when grading/LUT/animation controls changed — preventing 144Hz idle GPU overheating.
     */
    fun requestRender(markDirty: Boolean = true) {
        if (released.get()) return
        if (markDirty) {
            dirtyStateRequested.set(true)
        }
        if (renderScheduled.compareAndSet(false, true)) {
            renderHandler.post {
                renderScheduled.set(false)
                if (!released.get()) {
                    drawFrameLocked()
                }
            }
        }
    }

    private fun initEglContextAndResources() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
            Log.e(TAG, "Unable to open EGL14 display")
            return
        }
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            Log.e(TAG, "Unable to initialize EGL14")
            return
        }

        val configAttribsRecordable = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT or 0x0040, // ES3
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE
        )
        val configAttribsFallback = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        var chosen = EGL14.eglChooseConfig(eglDisplay, configAttribsRecordable, 0, configs, 0, 1, numConfigs, 0) &&
            numConfigs[0] > 0 && configs[0] != null
        if (!chosen) {
            EGL14.eglGetError() // clear any unsupported attribute flag cleanly
            chosen = EGL14.eglChooseConfig(eglDisplay, configAttribsFallback, 0, configs, 0, 1, numConfigs, 0) &&
                numConfigs[0] > 0 && configs[0] != null
        }
        if (!chosen || configs[0] == null) {
            Log.e(TAG, "Unable to choose EGL14 ES3 config")
            return
        }
        eglConfig = configs[0]

        val ctxAttribsEs3 = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL14.EGL_NONE
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttribsEs3, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) {
            EGL14.eglGetError()
            Log.e(TAG, "Unable to create EGL14 ES3 context")
            return
        }

        val pbufferAttribs = intArrayOf(
            EGL14.EGL_WIDTH, 1,
            EGL14.EGL_HEIGHT, 1,
            EGL14.EGL_NONE
        )
        dummyPbufferSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, pbufferAttribs, 0)
        makeDummyCurrentLocked()

        GLES30.glClearColor(0.02f, 0.02f, 0.027f, 1.0f)
        // Prioritize live camera OES pipeline & SurfaceTexture first so CameraX opens immediately
        // in parallel with the 1.0s Nikon Z launch intro without waiting for fallback bitmap generation!
        oesProgram = FilmShaderProgram(useExternalOes = true).apply { compile() }
        oesTextureId = createExternalOesTexture()

        val st = SurfaceTexture(oesTextureId)
        st.setOnFrameAvailableListener({
            frameAvailable.set(true)
            requestRender(markDirty = false)
        }, renderHandler)
        cameraSurfaceTexture = st
        onCameraSurfaceTextureReady(st)

        // Compile secondary 2D shader after CameraX is already warming up
        tex2DProgram = FilmShaderProgram(useExternalOes = false).apply { compile() }
    }

    private fun makeDummyCurrentLocked() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && dummyPbufferSurface != EGL14.EGL_NO_SURFACE && eglContext != EGL14.EGL_NO_CONTEXT) {
            EGL14.eglMakeCurrent(eglDisplay, dummyPbufferSurface, dummyPbufferSurface, eglContext)
        }
    }

    private fun destroyWindowSurfaceLocked() {
        if (windowSurface != EGL14.EGL_NO_SURFACE) {
            makeDummyCurrentLocked()
            EGL14.eglDestroySurface(eglDisplay, windowSurface)
            windowSurface = EGL14.EGL_NO_SURFACE
        }
        boundOutputSurfaceTexture = null
    }

    private fun destroyEncoderSurfaceLocked() {
        if (encoderSurface != EGL14.EGL_NO_SURFACE) {
            makeDummyCurrentLocked()
            EGL14.eglDestroySurface(eglDisplay, encoderSurface)
            encoderSurface = EGL14.EGL_NO_SURFACE
        }
    }

    private fun drawFrameLocked() {
        if (eglContext == EGL14.EGL_NO_CONTEXT) return

        // Strict RENDERMODE_WHEN_DIRTY gate: skip redundant GPU draws when no new camera frame,
        // no dirty control/LUT update, and no active wipe/flash animation is pending.
        val hasNewCameraFrame = frameAvailable.compareAndSet(true, false)
        val hasDirtyControl = dirtyStateRequested.compareAndSet(true, false)
        val hasPendingUploads = pendingLutUpload != null || clearLutFlag || pendingCustomPhoto != null || clearCustomPhotoFlag
        val activeStabMode = videoStabilizationMode
        val targetEisBlend = if (videoModeActive && activeStabMode != VideoStabilizationMode.OFF) 1f else 0f
        val hasEisTransition = kotlin.math.abs(videoEisBlend - targetEisBlend) > 0.005f
        val hasActiveAnim = wipeStartTimeMs > 0L || invertFlashStartMs > 0L || hasEisTransition
        if (!hasNewCameraFrame && !hasDirtyControl && !hasPendingUploads && !hasActiveAnim) {
            return
        }

        // Always drain latest camera frame even while transitioning between lenses/tabs so producer never stalls
        if (hasNewCameraFrame) {
            runCatching {
                cameraSurfaceTexture?.updateTexImage()
                cameraSurfaceTexture?.getTransformMatrix(stMatrix)
                val ts = cameraSurfaceTexture?.timestamp ?: 0L
                if (ts > 0L) lastCameraTimestampNs = ts
                // Synchronize Gyro Ring Buffer ONCE per camera frame -> identical warp for Preview & MediaCodec!
                lastFrameCorrectionQuat = if (videoModeActive && activeStabMode != VideoStabilizationMode.OFF) {
                    gyroStabilizer.computeCorrectionForCameraFrame(ts)
                } else {
                    Quaternion.IDENTITY
                }
            }
        }

        // Upload pending 3D LUT or custom photo textures on GL context
        pendingLutUpload?.let { lut ->
            upload3DLutTexture(lut)
            pendingLutUpload = null
            hasActiveLutTexture = true
        }
        if (clearLutFlag) {
            hasActiveLutTexture = false
            clearLutFlag = false
        }
        pendingCustomPhoto?.let { bmp ->
            uploadCustomPhotoTexture(bmp)
            pendingCustomPhoto = null
            hasCustomPhoto = true
        }
        if (clearCustomPhotoFlag) {
            hasCustomPhoto = false
            clearCustomPhotoFlag = false
        }

        val hasPreviewTarget = windowSurface != EGL14.EGL_NO_SURFACE
        val hasVideoTarget = encoderSurface != EGL14.EGL_NO_SURFACE && recordingActive.get()
        if (!hasPreviewTarget && !hasVideoTarget) return

        val nowMs = SystemClock.uptimeMillis()
        val wipeProgress = if (wipeStartTimeMs > 0L) {
            val elapsed = (nowMs - wipeStartTimeMs).toFloat() / WIPE_DURATION_MS
            if (elapsed >= 1f) {
                wipeStartTimeMs = 0L
                1f
            } else {
                val inv = 1f - elapsed.coerceIn(0f, 1f)
                1f - inv * inv * inv
            }
        } else {
            1f
        }

        val invertFlash = if (invertFlashStartMs > 0L) {
            val elapsed = (nowMs - invertFlashStartMs).toFloat() / NEGATIVE_FLASH_MS
            if (elapsed >= 1f) {
                invertFlashStartMs = 0L
                0f
            } else {
                if (elapsed < 0.55f) 1f else (1f - (elapsed - 0.55f) / 0.45f).coerceIn(0f, 1f)
            }
        } else {
            0f
        }

        val texW = if (useLiveCamera) cameraBufWidth else if (hasCustomPhoto) customPhotoWidth else fallbackWidth
        val texH = if (useLiveCamera) cameraBufHeight else if (hasCustomPhoto) customPhotoHeight else fallbackHeight

        val state = RenderGradingState(
            currentParams = currentParams,
            previousParams = previousParams,
            useLut = hasActiveLutTexture && !isOriginalPreset,
            lutSize = loadedLutSize,
            domainMin = loadedDomainMin,
            domainMax = loadedDomainMax,
            ev = ev,
            temp = temp,
            tint = tint,
            intensity = intensity,
            wipeProgress = wipeProgress,
            showOriginal = showOriginal || isOriginalPreset,
            timeSeconds = ((nowMs - startTimeMs) % 60000L) / 1000f,
            nightBoost = nightBoost,
            invertFlash = invertFlash,
            quickContrast = quickContrast,
            quickHighlights = quickHighlights,
            quickShadows = quickShadows,
            quickSaturation = quickSaturation,
            wbKelvin = wbKelvin,
            texelSizeX = 1f / texW.coerceAtLeast(1).toFloat(),
            texelSizeY = 1f / texH.coerceAtLeast(1).toFloat(),
            zoomSmoothFactor = zoomSmoothFactor,
            fast4k60Mode = fast4k60Mode
        )

        // Smoothly ramp Gyro-EIS crop/warp blend over ~200ms when toggling Photo <-> Video or Off <-> Standard <-> Super Steady
        val eisDtMs = if (lastEisStepMs == 0L) 16L else (nowMs - lastEisStepMs).coerceIn(1L, 64L)
        lastEisStepMs = nowMs
        val blendStep = eisDtMs / 200f
        videoEisBlend = if (videoEisBlend < targetEisBlend) {
            (videoEisBlend + blendStep).coerceAtMost(targetEisBlend)
        } else {
            (videoEisBlend - blendStep).coerceAtLeast(targetEisBlend)
        }
        val easedEisBlend = if (videoEisBlend > 0.001f && useLiveCamera && !hasCustomPhoto && activeStabMode != VideoStabilizationMode.OFF) {
            videoEisBlend * videoEisBlend * (3f - 2f * videoEisBlend)
        } else {
            0f
        }
        val frameCorrectionQuat = if (easedEisBlend > 0.001f) lastFrameCorrectionQuat else Quaternion.IDENTITY

        // Pass 1: Render live viewfinder to TextureView window surface
        if (hasPreviewTarget && EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)) {
            GLES30.glViewport(0, 0, viewWidth, viewHeight)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            renderActiveSceneLocked(viewWidth, viewHeight, state, frameCorrectionQuat, activeStabMode, easedEisBlend)
            EGL14.eglSwapBuffers(eglDisplay, windowSurface)
        }

        // Pass 2: Render identical graded + Gyro-EIS perspective-stabilized frame to hardware MediaCodec (FHD/4K 30-60fps)
        if (hasVideoTarget && EGL14.eglMakeCurrent(eglDisplay, encoderSurface, encoderSurface, eglContext)) {
            GLES30.glViewport(0, 0, videoWidth, videoHeight)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            renderActiveSceneLocked(videoWidth, videoHeight, state, frameCorrectionQuat, activeStabMode, easedEisBlend)
            val rawPtsNs = if (useLiveCamera && !hasCustomPhoto && lastCameraTimestampNs > 0L) {
                if (firstCameraFrameTimestampNs < 0L) {
                    // Anchor real SurfaceTexture hardware frame cadence tightly to audio startTimeNs for 4K 60fps A/V sync
                    val audioLeadNs = (System.nanoTime() - videoStartTimeNs).coerceIn(0L, 120_000_000L)
                    firstCameraFrameTimestampNs = lastCameraTimestampNs - audioLeadNs
                }
                (lastCameraTimestampNs - firstCameraFrameTimestampNs).coerceAtLeast(0L)
            } else {
                (System.nanoTime() - videoStartTimeNs).coerceAtLeast(0L)
            }
            val safePtsNs = if (rawPtsNs <= lastEncoderPtsNs) lastEncoderPtsNs + 1_000_000L else rawPtsNs
            lastEncoderPtsNs = safePtsNs
            EGLExt.eglPresentationTimeANDROID(eglDisplay, encoderSurface, safePtsNs)
            EGL14.eglSwapBuffers(eglDisplay, encoderSurface)
            if (hasPreviewTarget) {
                EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)
            } else {
                makeDummyCurrentLocked()
            }
        }

        val stillRampingEis = kotlin.math.abs(videoEisBlend - targetEisBlend) > 0.005f
        if (wipeProgress < 1f || invertFlash > 0f || stillRampingEis) {
            renderHandler.postDelayed({ requestRender() }, 16L)
        }
    }

    private fun renderActiveSceneLocked(
        targetW: Int,
        targetH: Int,
        state: RenderGradingState,
        correctionQuat: Quaternion,
        stabMode: VideoStabilizationMode,
        eisBlend: Float
    ) {
        when {
            hasCustomPhoto && customPhotoTextureId != 0 -> {
                buildCorrectionMatrix(
                    outMatrix = correctionMatrix,
                    bufW = customPhotoWidth,
                    bufH = customPhotoHeight,
                    viewW = targetW,
                    viewH = targetH,
                    glRotationDegrees = 0,
                    isBufferSwappedOnScreen = false,
                    mirrorHorizontal = false
                )
                HomographyMatrixBuilder.setIdentity3x3(stabMatrix)
                tex2DProgram?.draw(
                    inputTextureId = customPhotoTextureId,
                    lutTextureId = lutTextureId,
                    stMatrix = identityFlipYMatrix,
                    correctionMatrix = correctionMatrix,
                    state = state,
                    stabMatrix = stabMatrix
                )
            }
            useLiveCamera && oesTextureId != 0 -> {
                val glRotationDegrees = if (cameraHasTransform) {
                    (360 - cameraDisplayRotationDegrees) % 360
                } else {
                    cameraSensorToDisplayDegrees
                }
                val mirrorHorizontal = if (cameraHasTransform) false else isFrontCamera
                val isSwapped = (cameraSensorToDisplayDegrees == 90 || cameraSensorToDisplayDegrees == 270)
                val coverScaleX = buildCorrectionMatrix(
                    outMatrix = correctionMatrix,
                    bufW = cameraBufWidth,
                    bufH = cameraBufHeight,
                    viewW = targetW,
                    viewH = targetH,
                    glRotationDegrees = glRotationDegrees,
                    isBufferSwappedOnScreen = isSwapped,
                    mirrorHorizontal = mirrorHorizontal
                )
                val sensorHfovDeg = HomographyMatrixBuilder.computeEffectiveSensorHfovDeg(
                    isUltraWide = activeLensIsUltraWide,
                    zoomRatio = activeZoomRatioForEis
                )
                HomographyMatrixBuilder.buildPerspectiveHomography3x3(
                    outMat3 = stabMatrix,
                    qCorrection = correctionQuat,
                    mode = stabMode,
                    blendFactor = eisBlend,
                    viewportAspect = targetW.coerceAtLeast(1).toFloat() / targetH.coerceAtLeast(1).toFloat(),
                    sensorCoverScaleX = coverScaleX,
                    sensorHfovDeg = sensorHfovDeg
                )
                oesProgram?.draw(
                    inputTextureId = oesTextureId,
                    lutTextureId = lutTextureId,
                    stMatrix = stMatrix,
                    correctionMatrix = correctionMatrix,
                    state = state,
                    stabMatrix = stabMatrix
                )
            }
            else -> {
                if (fallbackTextureId == 0) {
                    fallbackTextureId = createFallbackSceneTexture()
                }
                buildCorrectionMatrix(
                    outMatrix = correctionMatrix,
                    bufW = fallbackWidth,
                    bufH = fallbackHeight,
                    viewW = targetW,
                    viewH = targetH,
                    glRotationDegrees = 0,
                    isBufferSwappedOnScreen = false,
                    mirrorHorizontal = false
                )
                HomographyMatrixBuilder.setIdentity3x3(stabMatrix)
                tex2DProgram?.draw(
                    inputTextureId = fallbackTextureId,
                    lutTextureId = lutTextureId,
                    stMatrix = identityFlipYMatrix,
                    correctionMatrix = correctionMatrix,
                    state = state,
                    stabMatrix = stabMatrix
                )
            }
        }
    }

    /**
     * Exact Cover-Crop + Rotation + Front-Mirror 4x4 matrix.
     * Returns the horizontal cover-crop fraction `abs(scaleX)` so [HomographyMatrixBuilder]
     * computes exact aspect-matched pinhole intrinsics with zero distortion.
     */
    private fun buildCorrectionMatrix(
        outMatrix: FloatArray,
        bufW: Int,
        bufH: Int,
        viewW: Int,
        viewH: Int,
        glRotationDegrees: Int,
        isBufferSwappedOnScreen: Boolean,
        mirrorHorizontal: Boolean
    ): Float {
        val safeViewW = viewW.coerceAtLeast(1).toFloat()
        val safeViewH = viewH.coerceAtLeast(1).toFloat()
        val safeBufW = bufW.coerceAtLeast(1).toFloat()
        val safeBufH = bufH.coerceAtLeast(1).toFloat()

        val effBufW = if (isBufferSwappedOnScreen) safeBufH else safeBufW
        val effBufH = if (isBufferSwappedOnScreen) safeBufW else safeBufH
        val bufAspect = effBufW / effBufH
        val viewAspect = safeViewW / safeViewH

        var scaleX = 1f
        var scaleY = 1f
        if (viewAspect > bufAspect) {
            scaleY = bufAspect / viewAspect
        } else {
            scaleX = viewAspect / bufAspect
        }
        val absScaleX = kotlin.math.abs(scaleX)
        if (mirrorHorizontal) {
            scaleX = -scaleX
        }

        Matrix.setIdentityM(outMatrix, 0)
        Matrix.translateM(outMatrix, 0, 0.5f, 0.5f, 0f)
        Matrix.rotateM(outMatrix, 0, glRotationDegrees.toFloat(), 0f, 0f, 1f)
        Matrix.scaleM(outMatrix, 0, scaleX, scaleY, 1f)
        Matrix.translateM(outMatrix, 0, -0.5f, -0.5f, 0f)
        return absScaleX
    }

    private fun createExternalOesTexture(): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun createFallbackSceneTexture(): Int {
        val bitmap = FallbackSceneGenerator.loadOrCreate(context)
        fallbackWidth = bitmap.width
        fallbackHeight = bitmap.height
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
        return ids[0]
    }

    private fun uploadCustomPhotoTexture(bitmap: Bitmap) {
        if (customPhotoTextureId == 0) {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            customPhotoTextureId = ids[0]
        }
        customPhotoWidth = bitmap.width
        customPhotoHeight = bitmap.height
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, customPhotoTextureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
    }

    private fun upload3DLutTexture(lut: CubeLutData) {
        if (lutTextureId == 0) {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            lutTextureId = ids[0]
        }
        loadedLutSize = lut.size.toFloat()
        loadedDomainMin = lut.domainMin.copyOf()
        loadedDomainMax = lut.domainMax.copyOf()

        lut.rgbaBuffer.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTextureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8,
            lut.size, lut.size, lut.size, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, lut.rgbaBuffer
        )
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        recordingActive.set(false)
        gyroStabilizer.release()
        renderHandler.post {
            destroyEncoderSurfaceLocked()
            destroyWindowSurfaceLocked()
            makeDummyCurrentLocked()

            val texIds = listOf(oesTextureId, fallbackTextureId, customPhotoTextureId, lutTextureId)
                .filter { it != 0 }.toIntArray()
            if (texIds.isNotEmpty()) {
                GLES30.glDeleteTextures(texIds.size, texIds, 0)
            }
            oesProgram?.release()
            tex2DProgram?.release()
            cameraSurfaceTexture?.setOnFrameAvailableListener(null)
            cameraSurfaceTexture?.release()
            cameraSurfaceTexture = null

            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                )
                if (dummyPbufferSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, dummyPbufferSurface)
                    dummyPbufferSurface = EGL14.EGL_NO_SURFACE
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                    eglContext = EGL14.EGL_NO_CONTEXT
                }
                EGL14.eglTerminate(eglDisplay)
                eglDisplay = EGL14.EGL_NO_DISPLAY
            }
            renderThread.quitSafely()
        }
    }

    companion object {
        private const val TAG = "FilmGlEngine"
        private const val EGL_RECORDABLE_ANDROID = 0x3142
        const val WIPE_DURATION_MS = 380f
        const val NEGATIVE_FLASH_MS = 85f
    }
}

/**
 * Native Android TextureView bound cleanly to FilmGlEngine's EGL14 render thread.
 * Fully compositable inside Jetpack Compose (respects rounded clips, tab switching, Z-order).
 */
@Composable
fun CameraGlTextureView(
    engine: FilmGlEngine,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = true
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        display?.rotation?.let { engine.syncDisplayRotation(surfaceRotationToDegrees(it)) }
                        engine.attachOutputSurface(surface, width, height)
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        display?.rotation?.let { engine.syncDisplayRotation(surfaceRotationToDegrees(it)) }
                        engine.updateOutputSize(surface, width, height)
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        engine.detachOutputSurface(surface)
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                        // Frame updates are driven directly by FilmGlEngine's EGL14 swapBuffers
                    }
                }
            }
        },
        modifier = modifier
    )
}

private fun surfaceRotationToDegrees(rotation: Int): Int = when (rotation) {
    Surface.ROTATION_0 -> 0
    Surface.ROTATION_90 -> 90
    Surface.ROTATION_180 -> 180
    Surface.ROTATION_270 -> 270
    else -> 0
}

/**
 * Shared LiveCameraViewport embedded as the bottom layer inside ALL 6 camera modes
 * (X100VI, X Half, 4:3 MF, XPAN, Bộ lọc, Quick).
 * All HUD / reticle / date-stamp overlays passed in [overlayContent] sit transparently above it.
 */
@Composable
fun LiveCameraViewport(
    engine: FilmGlEngine,
    modifier: Modifier = Modifier,
    overlayContent: @Composable BoxScope.() -> Unit = {}
) {
    Box(modifier = modifier) {
        CameraGlTextureView(
            engine = engine,
            modifier = Modifier.fillMaxSize()
        )
        overlayContent()
    }
}
