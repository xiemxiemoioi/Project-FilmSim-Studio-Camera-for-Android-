package com.filmsim.studio.app.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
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

object OffscreenFilmProcessor {

    private const val MAX_RENDER_EDGE = 4096

    fun processFullResBitmap(
        sourceBitmap: Bitmap,
        rotationDegrees: Int,
        config: CapturePostProcessConfig
    ): Bitmap {
        // 1. Apply sensor rotation & exact aspect ratio crop (65:24 XPAN, 4:3 MF, 3:2 X100VI, 2:3 X Half)
        val oriented = rotateAndCropToMode(
            source = sourceBitmap,
            rotationDegrees = rotationDegrees,
            cameraMode = config.cameraMode
        )

        // 2. Cap to GPU texture safe bounds to prevent OOM / GL_INVALID_VALUE
        val bounded = scaleDownIfNeeded(oriented, MAX_RENDER_EDGE)
        if (bounded !== oriented) oriented.recycle()

        // 3. Render through Offscreen EGL14 Pbuffer + FilmShaderProgram
        val graded = renderWithEglPbuffer(bounded, config)
        bounded.recycle()

        // 4. Composite 2D Overlays (Quartz Date Stamp + Classic or Luna Gallery Watermark)
        val finalBitmap = applyOverlays(graded, config)
        if (finalBitmap !== graded) graded.recycle()
        return finalBitmap
    }

    private fun rotateAndCropToMode(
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

    private fun scaleDownIfNeeded(src: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= maxEdge) return src
        val ratio = maxEdge.toFloat() / largest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun renderWithEglPbuffer(input: Bitmap, config: CapturePostProcessConfig): Bitmap {
        val width = input.width
        val height = input.height
        var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        var shaderProgram: FilmShaderProgram? = null
        val texturesToDelete = mutableListOf<Int>()

        try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            EGL14.eglInitialize(eglDisplay, version, 0, version, 1)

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
            EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)
            val eglConfig = configs[0] ?: return input.copy(Bitmap.Config.ARGB_8888, true)

            val ctxAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(
                eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0
            )
            if (eglContext == EGL14.EGL_NO_CONTEXT) {
                return input.copy(Bitmap.Config.ARGB_8888, true)
            }

            val surfaceAttribs = intArrayOf(
                EGL14.EGL_WIDTH, width,
                EGL14.EGL_HEIGHT, height,
                EGL14.EGL_NONE
            )
            eglSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, surfaceAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) {
                return input.copy(Bitmap.Config.ARGB_8888, true)
            }

            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            GLES30.glViewport(0, 0, width, height)

            shaderProgram = FilmShaderProgram(useExternalOes = false)
            if (!shaderProgram.compile()) {
                return input.copy(Bitmap.Config.ARGB_8888, true)
            }

            val srcTex = IntArray(1)
            GLES30.glGenTextures(1, srcTex, 0)
            texturesToDelete.add(srcTex[0])
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcTex[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, input, 0)

            var lutTexId = 0
            if (!config.preset.isOriginalBypass) {
                config.lutData?.let { lut ->
                    val lutArr = IntArray(1)
                    GLES30.glGenTextures(1, lutArr, 0)
                    lutTexId = lutArr[0]
                    texturesToDelete.add(lutTexId)
                    lut.rgbaBuffer.position(0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexId)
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
            }

            val identity = FloatArray(16).apply { android.opengl.Matrix.setIdentityM(this, 0) }
            val state = RenderGradingState(
                currentParams = config.preset.shaderParams,
                previousParams = config.preset.shaderParams,
                useLut = lutTexId != 0 && !config.preset.isOriginalBypass,
                lutSize = config.lutData?.size?.toFloat() ?: 33f,
                domainMin = config.lutData?.domainMin ?: floatArrayOf(0f, 0f, 0f),
                domainMax = config.lutData?.domainMax ?: floatArrayOf(1f, 1f, 1f),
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
                texelSizeX = 1f / width.coerceAtLeast(1).toFloat(),
                texelSizeY = 1f / height.coerceAtLeast(1).toFloat(),
                zoomSmoothFactor = (0.18f + (config.zoomRatio - 1f).coerceAtLeast(0f) * 0.24f).coerceIn(0.18f, 0.74f)
            )

            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            shaderProgram.draw(
                inputTextureId = srcTex[0],
                lutTextureId = lutTexId,
                stMatrix = identity,
                correctionMatrix = identity,
                state = state
            )
            GLES30.glFinish()

            val pixelBuffer = ByteBuffer.allocateDirect(width * height * 4)
                .order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(
                0, 0, width, height,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixelBuffer
            )
            pixelBuffer.position(0)

            val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            output.copyPixelsFromBuffer(pixelBuffer)
            return output
        } catch (_: Throwable) {
            return input.copy(Bitmap.Config.ARGB_8888, true)
        } finally {
            if (texturesToDelete.isNotEmpty()) {
                val arr = texturesToDelete.toIntArray()
                GLES30.glDeleteTextures(arr.size, arr, 0)
            }
            shaderProgram?.release()
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                )
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
        }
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
