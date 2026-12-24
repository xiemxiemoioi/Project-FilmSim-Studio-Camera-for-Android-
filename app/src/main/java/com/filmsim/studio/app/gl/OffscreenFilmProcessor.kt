package com.filmsim.studio.app.gl

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.opengl.Matrix as GlMatrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Build
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.FilmPreset
import com.filmsim.studio.app.data.TelemetryState
import com.filmsim.studio.app.data.WatermarkStyle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CapturePostProcessConfig(
    val preset: FilmPreset,
    val lutData: CubeLutData?,
    val evOffset: Float,
    val toneTemp: Float,
    val toneTint: Float,
    val intensity: Float,
    val nightMode: Boolean,
    val cameraMode: CameraMode,
    val quartzDateEnabled: Boolean,
    val watermarkEnabled: Boolean,
    val watermarkStyle: WatermarkStyle = WatermarkStyle.LUNA,
    val customDeviceName: String = "",
    val telemetry: TelemetryState,
    val quickContrast: Float = 0f,
    val quickHighlights: Float = 0f,
    val quickShadows: Float = 0f,
    val quickSaturation: Float = 0f,
    val wbKelvin: Float = 5500f,
    val zoomRatio: Float = 1f
)

data class OffscreenOutputGeometry(
    val outWidth: Int,
    val outHeight: Int,
    val cropScaleX: Float,
    val cropScaleY: Float,
    val normalizedRotation: Int
)

object OffscreenFilmProcessor {

    private const val MAX_RENDER_EDGE = 4096

    // Persistent Offscreen EGL14 + FBO + Pre-compiled Shader + Cached 3D LUT (bound to captureExportExecutor thread)
    private var ownerThreadId: Long = -1L
    private var eglDisplay: EGLDisplay? = null
    private var eglContext: EGLContext? = null
    private var dummyPbufferSurface: EGLSurface? = null
    private var shaderProgram: FilmShaderProgram? = null
    private var fboId: Int = 0
    private var fboColorTexId: Int = 0
    private var fboWidth: Int = 0
    private var fboHeight: Int = 0
    private var srcTexId: Int = 0
    private var lutTexId: Int = 0
    private var cachedLutRef: CubeLutData? = null
    private var reusableReadBuffer: ByteBuffer? = null
    private var reusableReadBufferBytes: Int = 0

    /**
     * Pre-warms the offscreen EGL14 context and compiles the GLSL film shader lazily on the
     * dedicated export thread so even the very first shutter press has ZERO compilation delay.
     */
    fun warmUp() {
        ensureEglInitialized()
    }

    /**
     * Releases persistent offscreen GPU resources cleanly when ViewModel clears.
     */
    fun release() {
        val display = eglDisplay
        val context = eglContext
        val pbuffer = dummyPbufferSurface
        if (display == null || display == EGL14.EGL_NO_DISPLAY) return
        runCatching {
            if (Thread.currentThread().id == ownerThreadId &&
                context != null && context != EGL14.EGL_NO_CONTEXT &&
                pbuffer != null && pbuffer != EGL14.EGL_NO_SURFACE
            ) {
                EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context)
                val texIds = listOf(srcTexId, fboColorTexId, lutTexId).filter { it != 0 }.toIntArray()
                if (texIds.isNotEmpty()) GLES30.glDeleteTextures(texIds.size, texIds, 0)
                if (fboId != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
                shaderProgram?.release()
            }
            EGL14.eglMakeCurrent(
                display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
            )
            if (pbuffer != null && pbuffer != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(display, pbuffer)
            }
            if (context != null && context != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(display, context)
            }
            EGL14.eglTerminate(display)
        }
        eglDisplay = null
        eglContext = null
        dummyPbufferSurface = null
        shaderProgram = null
        fboId = 0
        fboColorTexId = 0
        fboWidth = 0
        fboHeight = 0
        srcTexId = 0
        lutTexId = 0
        cachedLutRef = null
        reusableReadBuffer = null
        reusableReadBufferBytes = 0
        ownerThreadId = -1L
    }

    /**
     * Fast path for raw camera JPEG bytes:
     * 1. Decodes with smart power-of-2 `inSampleSize` if larger than [MAX_RENDER_EDGE].
     * 2. Performs Rotation + Exact Aspect Ratio Crop + Downscale + Bilateral Smooth + 3D LUT
     *    in ONE single persistent GPU FBO pass (zero CPU rotate/crop bitmap copies!).
     * 3. Composites optional Quartz Date / Luna / Classic Watermark overlays.
     */
    fun processRawJpegBytes(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        config: CapturePostProcessConfig
    ): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
        val rawLargest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (rawLargest / (sample * 2) >= MAX_RENDER_EDGE) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, decodeOpts)
            ?: error("Failed to decode captured JPEG")

        return try {
            processFullResBitmap(decoded, rotationDegrees, config)
        } finally {
            decoded.recycle()
        }
    }

    fun processFullResBitmap(
        sourceBitmap: Bitmap,
        rotationDegrees: Int,
        config: CapturePostProcessConfig
    ): Bitmap {
        val geom = computeOutputGeometry(
            srcW = sourceBitmap.width,
            srcH = sourceBitmap.height,
            rotationDegrees = rotationDegrees,
            targetAspect = config.cameraMode.targetAspect,
            maxEdge = MAX_RENDER_EDGE
        )

        // Single-pass GPU rotate + aspect crop + scale + bilateral smooth + 3D LUT + WB/Tone
        val graded = renderWithPersistentGpuFbo(sourceBitmap, geom, config)
            ?: cpuFallbackRotateAndCrop(sourceBitmap, rotationDegrees, config.cameraMode)

        // Composite 2D Overlays (Quartz Date Stamp + Classic or Luna Gallery Watermark)
        val finalBitmap = applyOverlays(graded, config)
        if (finalBitmap !== graded) graded.recycle()
        return finalBitmap
    }

    /**
     * Pure-Kotlin geometry calculation for single-pass GPU rotation + center cover-crop + max-edge cap.
     */
    fun computeOutputGeometry(
        srcW: Int,
        srcH: Int,
        rotationDegrees: Int,
        targetAspect: Float,
        maxEdge: Int = MAX_RENDER_EDGE
    ): OffscreenOutputGeometry {
        val safeSrcW = srcW.coerceAtLeast(1)
        val safeSrcH = srcH.coerceAtLeast(1)
        val normRot = ((rotationDegrees % 360) + 360) % 360
        val swapped = (normRot == 90 || normRot == 270)
        val rotW = if (swapped) safeSrcH else safeSrcW
        val rotH = if (swapped) safeSrcW else safeSrcH

        val curAspect = rotW.toFloat() / rotH.toFloat()
        val cropW: Int
        val cropH: Int
        val scaleX: Float
        val scaleY: Float
        if (kotlin.math.abs(curAspect - targetAspect) < 0.015f) {
            cropW = rotW
            cropH = rotH
            scaleX = 1f
            scaleY = 1f
        } else if (curAspect > targetAspect) {
            cropH = rotH
            cropW = (cropH * targetAspect).toInt().coerceIn(1, rotW)
            scaleX = cropW.toFloat() / rotW.toFloat()
            scaleY = 1f
        } else {
            cropW = rotW
            cropH = (cropW / targetAspect).toInt().coerceIn(1, rotH)
            scaleX = 1f
            scaleY = cropH.toFloat() / rotH.toFloat()
        }

        val largest = maxOf(cropW, cropH)
        val outW: Int
        val outH: Int
        if (largest > maxEdge) {
            val ratio = maxEdge.toFloat() / largest.toFloat()
            outW = (cropW * ratio).toInt().coerceAtLeast(1)
            outH = (cropH * ratio).toInt().coerceAtLeast(1)
        } else {
            outW = cropW
            outH = cropH
        }

        return OffscreenOutputGeometry(
            outWidth = outW,
            outHeight = outH,
            cropScaleX = scaleX,
            cropScaleY = scaleY,
            normalizedRotation = normRot
        )
    }

    /**
     * Exact UV correction matrix in GL Bitmap Y-down orientation (`v=0` top, `v=1` bottom):
     * `T(+0.5, +0.5) * R(-normalizedRotation) * S(cropScaleX, cropScaleY) * T(-0.5, -0.5)`
     */
    fun buildOffscreenCorrectionMatrix(
        outMatrix: FloatArray,
        geom: OffscreenOutputGeometry
    ) {
        GlMatrix.setIdentityM(outMatrix, 0)
        GlMatrix.translateM(outMatrix, 0, 0.5f, 0.5f, 0f)
        if (geom.normalizedRotation != 0) {
            GlMatrix.rotateM(outMatrix, 0, -geom.normalizedRotation.toFloat(), 0f, 0f, 1f)
        }
        GlMatrix.scaleM(outMatrix, 0, geom.cropScaleX, geom.cropScaleY, 1f)
        GlMatrix.translateM(outMatrix, 0, -0.5f, -0.5f, 0f)
    }

    private fun ensureEglInitialized(): Boolean {
        val tid = Thread.currentThread().id
        val curDisplay = eglDisplay
        val curContext = eglContext
        val curSurface = dummyPbufferSurface
        if (curDisplay != null && curDisplay != EGL14.EGL_NO_DISPLAY &&
            curContext != null && curContext != EGL14.EGL_NO_CONTEXT &&
            curSurface != null && curSurface != EGL14.EGL_NO_SURFACE &&
            ownerThreadId == tid && shaderProgram != null
        ) {
            if (EGL14.eglMakeCurrent(curDisplay, curSurface, curSurface, curContext)) {
                return true
            }
        }
        if (curDisplay != null && curDisplay != EGL14.EGL_NO_DISPLAY) {
            release()
        }

        return try {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return false
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return false

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT or 0x0040,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attribList, 0, configs, 0, 1, numConfigs, 0) ||
                configs[0] == null
            ) {
                EGL14.eglTerminate(display)
                return false
            }

            val ctxAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                EGL14.EGL_NONE
            )
            val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (context == EGL14.EGL_NO_CONTEXT) {
                EGL14.eglTerminate(display)
                return false
            }

            val surfaceAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE
            )
            val pbuffer = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttribs, 0)
            if (pbuffer == EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
                return false
            }

            if (!EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context)) {
                EGL14.eglDestroySurface(display, pbuffer)
                EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
                return false
            }

            val prog = FilmShaderProgram(useExternalOes = false)
            if (!prog.compile()) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, pbuffer)
                EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
                return false
            }

            eglDisplay = display
            eglContext = context
            dummyPbufferSurface = pbuffer
            shaderProgram = prog
            ownerThreadId = tid
            true
        } catch (_: Throwable) {
            release()
            false
        }
    }

    private fun ensureFboSize(width: Int, height: Int): Boolean {
        if (fboId != 0 && fboColorTexId != 0 && fboWidth == width && fboHeight == height) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
            return true
        }
        if (fboColorTexId == 0) {
            val tex = IntArray(1)
            GLES30.glGenTextures(1, tex, 0)
            fboColorTexId = tex[0]
        }
        if (fboId == 0) {
            val fb = IntArray(1)
            GLES30.glGenFramebuffers(1, fb, 0)
            fboId = fb[0]
        }

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboColorTexId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D,
            fboColorTexId,
            0
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            fboWidth = 0
            fboHeight = 0
            return false
        }
        fboWidth = width
        fboHeight = height
        return true
    }

    private fun renderWithPersistentGpuFbo(
        input: Bitmap,
        geom: OffscreenOutputGeometry,
        config: CapturePostProcessConfig
    ): Bitmap? {
        if (!ensureEglInitialized()) return null
        val program = shaderProgram ?: return null

        return try {
            val outW = geom.outWidth
            val outH = geom.outHeight
            if (!ensureFboSize(outW, outH)) return null

            // Upload source bitmap directly to persistent GL_TEXTURE_2D (zero CPU rotate/crop copy!)
            if (srcTexId == 0) {
                val arr = IntArray(1)
                GLES30.glGenTextures(1, arr, 0)
                srcTexId = arr[0]
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcTexId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, input, 0)

            // Upload 3D LUT ONLY when the active LUT actually changed (zero upload cost on rapid burst shots!)
            val activeLut = if (!config.preset.isOriginalBypass) config.lutData else null
            var activeLutTex = 0
            if (activeLut != null) {
                if (lutTexId == 0) {
                    val lutArr = IntArray(1)
                    GLES30.glGenTextures(1, lutArr, 0)
                    lutTexId = lutArr[0]
                    cachedLutRef = null
                }
                if (cachedLutRef !== activeLut) {
                    activeLut.rgbaBuffer.position(0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexId)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
                    GLES30.glTexImage3D(
                        GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8,
                        activeLut.size, activeLut.size, activeLut.size, 0,
                        GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, activeLut.rgbaBuffer
                    )
                    cachedLutRef = activeLut
                }
                activeLutTex = lutTexId
            }

            val identity = FloatArray(16).apply { GlMatrix.setIdentityM(this, 0) }
            val correction = FloatArray(16)
            buildOffscreenCorrectionMatrix(correction, geom)

            val state = RenderGradingState(
                currentParams = config.preset.shaderParams,
                previousParams = config.preset.shaderParams,
                useLut = activeLutTex != 0 && !config.preset.isOriginalBypass,
                lutSize = activeLut?.size?.toFloat() ?: 33f,
                domainMin = activeLut?.domainMin ?: floatArrayOf(0f, 0f, 0f),
                domainMax = activeLut?.domainMax ?: floatArrayOf(1f, 1f, 1f),
                ev = config.evOffset,
                temp = config.toneTemp,
                tint = config.toneTint,
                intensity = config.intensity,
                wipeProgress = 1.0f,
                showOriginal = config.preset.isOriginalBypass,
                timeSeconds = (System.currentTimeMillis() % 10000L) / 1000f,
                nightBoost = if (config.nightMode) 0.42f else 0f,
                invertFlash = 0f,
                quickContrast = config.quickContrast,
                quickHighlights = config.quickHighlights,
                quickShadows = config.quickShadows,
                quickSaturation = config.quickSaturation,
                wbKelvin = config.wbKelvin,
                texelSizeX = 1f / input.width.coerceAtLeast(1).toFloat(),
                texelSizeY = 1f / input.height.coerceAtLeast(1).toFloat(),
                zoomSmoothFactor = (0.18f + (config.zoomRatio - 1f).coerceAtLeast(0f) * 0.24f).coerceIn(0.18f, 0.74f)
            )

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
            GLES30.glViewport(0, 0, outW, outH)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            program.draw(
                inputTextureId = srcTexId,
                lutTextureId = activeLutTex,
                stMatrix = identity,
                correctionMatrix = correction,
                state = state
            )

            val requiredBytes = outW * outH * 4
            val pixelBuffer = if (reusableReadBuffer != null && reusableReadBufferBytes >= requiredBytes) {
                reusableReadBuffer!!.also {
                    it.clear()
                    it.limit(requiredBytes)
                }
            } else {
                ByteBuffer.allocateDirect(requiredBytes)
                    .order(ByteOrder.nativeOrder())
                    .also {
                        reusableReadBuffer = it
                        reusableReadBufferBytes = requiredBytes
                    }
            }

            GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 4)
            GLES30.glReadPixels(
                0, 0, outW, outH,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixelBuffer
            )
            pixelBuffer.position(0)

            val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            output.copyPixelsFromBuffer(pixelBuffer)
            output
        } catch (_: Throwable) {
            null
        }
    }

    private fun cpuFallbackRotateAndCrop(
        source: Bitmap,
        rotationDegrees: Int,
        cameraMode: CameraMode
    ): Bitmap {
        val matrix = Matrix()
        if (rotationDegrees != 0) {
            matrix.postRotate(rotationDegrees.toFloat())
        }
        val rotated = if (rotationDegrees != 0) {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val targetAspect = cameraMode.targetAspect
        val curAspect = rotated.width.toFloat() / rotated.height.toFloat()
        if (kotlin.math.abs(curAspect - targetAspect) < 0.02f) return rotated

        val cropW: Int
        val cropH: Int
        if (curAspect > targetAspect) {
            cropH = rotated.height
            cropW = (cropH * targetAspect).toInt().coerceIn(1, rotated.width)
        } else {
            cropW = rotated.width
            cropH = (cropW / targetAspect).toInt().coerceIn(1, rotated.height)
        }
        val x = ((rotated.width - cropW) / 2).coerceAtLeast(0)
        val y = ((rotated.height - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(rotated, x, y, cropW, cropH)
        rotated.recycle()
        return cropped
    }

    private fun applyOverlays(graded: Bitmap, config: CapturePostProcessConfig): Bitmap {
        val drawQuartz = config.quartzDateEnabled
        val drawWatermark = config.watermarkEnabled
        if (!drawQuartz && !drawWatermark) return graded

        val imgW = graded.width
        val imgH = graded.height

        // First stamp Quartz Date directly onto the graded photo if enabled
        val stampedPhoto = if (drawQuartz) {
            val copy = graded.copy(Bitmap.Config.ARGB_8888, true)
            val c = Canvas(copy)
            val dateText = SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
            val textSize = (minOf(imgW, imgH) * 0.042f).coerceIn(24f, 82f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FF9824")
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                this.textSize = textSize
                letterSpacing = 0.14f
                setShadowLayer(textSize * 0.25f, 0f, 0f, Color.parseColor("#CCFF4D00"))
                textAlign = Paint.Align.RIGHT
            }
            c.drawText(dateText, imgW - imgW * 0.042f, imgH - imgH * 0.045f, paint)
            copy
        } else {
            graded
        }

        if (!drawWatermark) return stampedPhoto

        val result = if (config.watermarkStyle == WatermarkStyle.LUNA) {
            renderLunaGalleryFrame(stampedPhoto, config)
        } else {
            renderClassicWatermarkBar(stampedPhoto, config)
        }

        if (stampedPhoto !== graded) stampedPhoto.recycle()
        return result
    }

    /**
     * LUNA STYLE GALLERY FRAME:
     * - Top white border: Centered Film Simulation name with generous refined letterSpacing
     * - Center: Graded photo in exact aspect ratio (65:24, 4:3, 3:2, 2:3)
     * - Bottom white border:
     *   Line 1: Real device name (or user custom device name)
     *   Line 2: Focal (mm) · Aperture (f/...) · [Square color thumbnail cropped from the photo] · Shutter (1/...s) · ISO ...
     */
    private fun renderLunaGalleryFrame(photo: Bitmap, config: CapturePostProcessConfig): Bitmap {
        val imgW = photo.width
        val imgH = photo.height
        val refUnit = minOf(imgW, imgH)

        val sideBorder = (refUnit * 0.042f).toInt().coerceAtLeast(32)
        val topBorder = (refUnit * 0.115f).toInt().coerceAtLeast(96)
        val bottomBorder = (refUnit * 0.165f).toInt().coerceAtLeast(148)

        val outW = imgW + sideBorder * 2
        val outH = topBorder + imgH + bottomBorder

        val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)

        // Gallery matte paper white background
        canvas.drawColor(Color.parseColor("#FAFAF8"))

        // Subtle inner shadow frame around the photo
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E3E2DD")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRect(
            sideBorder - 1f,
            topBorder - 1f,
            sideBorder + imgW + 1f,
            topBorder + imgH + 1f,
            framePaint
        )

        // Draw center photo
        canvas.drawBitmap(photo, sideBorder.toFloat(), topBorder.toFloat(), null)

        // TOP BORDER: Centered Film Simulation name with generous letterSpacing
        val topTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#18161C")
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = (topBorder * 0.30f).coerceIn(22f, 52f)
            letterSpacing = 0.28f
            textAlign = Paint.Align.CENTER
        }
        val filmLabel = config.preset.name.uppercase(Locale.US)
        val topBaseline = topBorder * 0.54f - (topTitlePaint.descent() + topTitlePaint.ascent()) * 0.5f
        canvas.drawText(filmLabel, outW * 0.5f, topBaseline, topTitlePaint)

        // BOTTOM BORDER Line 1: Real or custom device name
        val deviceName = config.customDeviceName.ifBlank {
            "${Build.MANUFACTURER.uppercase(Locale.US)} ${Build.MODEL}"
        }
        val devicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#151319")
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = (bottomBorder * 0.21f).coerceIn(22f, 46f)
            letterSpacing = 0.08f
            textAlign = Paint.Align.CENTER
        }
        val line1Y = topBorder + imgH + bottomBorder * 0.38f
        canvas.drawText(deviceName, outW * 0.5f, line1Y, devicePaint)

        // BOTTOM BORDER Line 2: Focal · Aperture · [Mini Square Thumbnail] · Shutter · ISO
        val exifPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5C5863")
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textSize = (bottomBorder * 0.145f).coerceIn(16f, 34f)
            letterSpacing = 0.05f
        }
        val leftText = "${config.telemetry.focalLengthMm}mm · ${config.telemetry.apertureLowerFormatted} · "
        val rightText = " · ${config.telemetry.shutterFormatted}s · ISO ${config.telemetry.iso}"

        val thumbSize = (bottomBorder * 0.21f).coerceIn(22f, 48f)
        val leftW = exifPaint.measureText(leftText)
        val rightW = exifPaint.measureText(rightText)
        val totalLine2W = leftW + thumbSize + rightW
        val startX = (outW - totalLine2W) * 0.5f
        val line2CenterY = topBorder + imgH + bottomBorder * 0.72f
        val line2Baseline = line2CenterY - (exifPaint.descent() + exifPaint.ascent()) * 0.5f

        exifPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(leftText, startX, line2Baseline, exifPaint)

        // Crop a crisp square color thumbnail directly from the center of the captured photo
        val thumbLeft = startX + leftW
        val thumbTop = line2CenterY - thumbSize * 0.5f
        val srcSquare = minOf(imgW, imgH)
        val srcX = (imgW - srcSquare) / 2
        val srcY = (imgH - srcSquare) / 2
        val srcRect = Rect(srcX, srcY, srcX + srcSquare, srcY + srcSquare)
        val dstRect = RectF(thumbLeft, thumbTop, thumbLeft + thumbSize, thumbTop + thumbSize)
        canvas.drawBitmap(photo, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))

        val thumbBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C8C5BE")
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
        }
        canvas.drawRect(dstRect, thumbBorderPaint)

        canvas.drawText(rightText, thumbLeft + thumbSize, line2Baseline, exifPaint)
        return outBmp
    }

    private fun renderClassicWatermarkBar(photo: Bitmap, config: CapturePostProcessConfig): Bitmap {
        val imgW = photo.width
        val imgH = photo.height
        val barHeight = (imgH * 0.105f).toInt().coerceAtLeast(110)
        val outBmp = Bitmap.createBitmap(imgW, imgH + barHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        canvas.drawBitmap(photo, 0f, 0f, null)

        val bgPaint = Paint().apply { color = Color.parseColor("#F8F7F4") }
        canvas.drawRect(0f, imgH.toFloat(), imgW.toFloat(), (imgH + barHeight).toFloat(), bgPaint)

        val padX = imgW * 0.04f
        val centerY = imgH + barHeight * 0.5f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#141218")
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = (barHeight * 0.28f).coerceIn(22f, 52f)
            letterSpacing = 0.08f
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6A6572")
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textSize = (barHeight * 0.20f).coerceIn(16f, 36f)
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E61938")
        }

        val modeLabel = "FILMSIM ${config.cameraMode.badge.uppercase(Locale.US)}"
        val dotRadius = barHeight * 0.085f
        canvas.drawCircle(padX + dotRadius, centerY - barHeight * 0.10f, dotRadius, accentPaint)
        canvas.drawText("SHOT ON $modeLabel", padX + dotRadius * 3.2f, centerY - barHeight * 0.01f, titlePaint)
        canvas.drawText(
            "FILM SIM · ${config.preset.name.uppercase(Locale.US)}",
            padX + dotRadius * 3.2f,
            centerY + barHeight * 0.28f,
            subtitlePaint
        )

        val rightPaint = Paint(subtitlePaint).apply {
            color = Color.parseColor("#2A2730")
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val exifLine = "${config.telemetry.apertureFormatted}  ${config.telemetry.shutterFormatted}  ISO ${config.telemetry.iso}"
        canvas.drawText(exifLine, imgW - padX, centerY + barHeight * 0.08f, rightPaint)
        return outBmp
    }
}
