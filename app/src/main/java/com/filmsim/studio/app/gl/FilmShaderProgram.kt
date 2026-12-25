package com.filmsim.studio.app.gl

import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.util.Log
import com.filmsim.studio.app.data.FilmShaderParams
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

data class RenderGradingState(
    val currentParams: FilmShaderParams = FilmShaderParams(),
    val previousParams: FilmShaderParams = FilmShaderParams(),
    val useLut: Boolean = false,
    val prevUseLut: Boolean = false,
    val lutSize: Float = 33f,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f),
    val ev: Float = 0f,
    val temp: Float = 0f,
    val tint: Float = 0f,
    val intensity: Float = 0.9f,
    val wipeProgress: Float = 1.0f,
    val showOriginal: Boolean = false,
    val timeSeconds: Float = 0f,
    val nightBoost: Float = 0f,
    val invertFlash: Float = 0f,
    val quickContrast: Float = 0f,
    val quickHighlights: Float = 0f,
    val quickShadows: Float = 0f,
    val quickSaturation: Float = 0f,
    val wbKelvin: Float = 5500f,
    val texelSizeX: Float = 1f / 1920f,
    val texelSizeY: Float = 1f / 1080f,
    val zoomSmoothFactor: Float = 0.20f,
    val fast4k60Mode: Boolean = false
)

class FilmShaderProgram(private val useExternalOes: Boolean) {

    private var programId: Int = 0
    private val quadVertices: FloatBuffer = ByteBuffer.allocateDirect(QUAD_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_COORDS)
            position(0)
        }

    // Uniform locations
    private var uStMatrixLoc = -1
    private var uCorrectionMatrixLoc = -1
    private var uStabMatrixLoc = -1
    private var uInputTexLoc = -1
    private var uLutTexLoc = -1
    private var uEvLoc = -1
    private var uTempLoc = -1
    private var uTintLoc = -1
    private var uIntensityLoc = -1
    private var uWipeProgressLoc = -1
    private var uShowOriginalLoc = -1
    private var uTimeLoc = -1
    private var uUseLutLoc = -1
    private var uLutSizeLoc = -1
    private var uDomainMinLoc = -1
    private var uDomainMaxLoc = -1
    private var uInvertFlashLoc = -1
    private var uToneAdjustLoc = -1
    private var uKelvinLoc = -1
    private var uTexelSizeLoc = -1
    private var uZoomSmoothLoc = -1
    private var uFast4k60Loc = -1

    // Current & previous preset packed uniforms (7 vec4s each)
    private var uCurrVec0Loc = -1
    private var uCurrVec1Loc = -1
    private var uCurrVec2Loc = -1
    private var uCurrVec3Loc = -1
    private var uCurrVec4Loc = -1
    private var uCurrVec5Loc = -1
    private var uCurrVec6Loc = -1

    private var uPrevVec0Loc = -1
    private var uPrevVec1Loc = -1
    private var uPrevVec2Loc = -1
    private var uPrevVec3Loc = -1
    private var uPrevVec4Loc = -1
    private var uPrevVec5Loc = -1
    private var uPrevVec6Loc = -1

    fun compile(): Boolean {
        val vertexShader = compileShader(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER_SRC)
        val fragSrc = if (useExternalOes) {
            FRAGMENT_HEADER_OES + FRAGMENT_BODY_SRC
        } else {
            FRAGMENT_HEADER_2D + FRAGMENT_BODY_SRC
        }
        val fragmentShader = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        if (vertexShader == 0 || fragmentShader == 0) return false

        programId = GLES30.glCreateProgram()
        GLES30.glAttachShader(programId, vertexShader)
        GLES30.glAttachShader(programId, fragmentShader)
        GLES30.glLinkProgram(programId)

        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, linkStatus, 0)
        GLES30.glDeleteShader(vertexShader)
        GLES30.glDeleteShader(fragmentShader)

        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES30.glGetProgramInfoLog(programId)}")
            GLES30.glDeleteProgram(programId)
            programId = 0
            return false
        }

        queryLocations()
        return true
    }

    private fun queryLocations() {
        uStMatrixLoc = GLES30.glGetUniformLocation(programId, "uStMatrix")
        uCorrectionMatrixLoc = GLES30.glGetUniformLocation(programId, "uCorrectionMatrix")
        uStabMatrixLoc = GLES30.glGetUniformLocation(programId, "uStabMatrix")
        uInputTexLoc = GLES30.glGetUniformLocation(programId, "uInputTex")
        uLutTexLoc = GLES30.glGetUniformLocation(programId, "uLutTex")
        uEvLoc = GLES30.glGetUniformLocation(programId, "uEv")
        uTempLoc = GLES30.glGetUniformLocation(programId, "uTemp")
        uTintLoc = GLES30.glGetUniformLocation(programId, "uTint")
        uIntensityLoc = GLES30.glGetUniformLocation(programId, "uIntensity")
        uWipeProgressLoc = GLES30.glGetUniformLocation(programId, "uWipeProgress")
        uShowOriginalLoc = GLES30.glGetUniformLocation(programId, "uShowOriginal")
        uTimeLoc = GLES30.glGetUniformLocation(programId, "uTime")
        uUseLutLoc = GLES30.glGetUniformLocation(programId, "uUseLut")
        uLutSizeLoc = GLES30.glGetUniformLocation(programId, "uLutSize")
        uDomainMinLoc = GLES30.glGetUniformLocation(programId, "uDomainMin")
        uDomainMaxLoc = GLES30.glGetUniformLocation(programId, "uDomainMax")
        uInvertFlashLoc = GLES30.glGetUniformLocation(programId, "uInvertFlash")
        uToneAdjustLoc = GLES30.glGetUniformLocation(programId, "uToneAdjust")
        uKelvinLoc = GLES30.glGetUniformLocation(programId, "uKelvin")
        uTexelSizeLoc = GLES30.glGetUniformLocation(programId, "uTexelSize")
        uZoomSmoothLoc = GLES30.glGetUniformLocation(programId, "uZoomSmooth")
        uFast4k60Loc = GLES30.glGetUniformLocation(programId, "uFast4k60")

        uCurrVec0Loc = GLES30.glGetUniformLocation(programId, "uCurr0")
        uCurrVec1Loc = GLES30.glGetUniformLocation(programId, "uCurr1")
        uCurrVec2Loc = GLES30.glGetUniformLocation(programId, "uCurr2")
        uCurrVec3Loc = GLES30.glGetUniformLocation(programId, "uCurr3")
        uCurrVec4Loc = GLES30.glGetUniformLocation(programId, "uCurr4")
        uCurrVec5Loc = GLES30.glGetUniformLocation(programId, "uCurr5")
        uCurrVec6Loc = GLES30.glGetUniformLocation(programId, "uCurr6")

        uPrevVec0Loc = GLES30.glGetUniformLocation(programId, "uPrev0")
        uPrevVec1Loc = GLES30.glGetUniformLocation(programId, "uPrev1")
        uPrevVec2Loc = GLES30.glGetUniformLocation(programId, "uPrev2")
        uPrevVec3Loc = GLES30.glGetUniformLocation(programId, "uPrev3")
        uPrevVec4Loc = GLES30.glGetUniformLocation(programId, "uPrev4")
        uPrevVec5Loc = GLES30.glGetUniformLocation(programId, "uPrev5")
        uPrevVec6Loc = GLES30.glGetUniformLocation(programId, "uPrev6")
    }

    fun draw(
        inputTextureId: Int,
        lutTextureId: Int,
        stMatrix: FloatArray,
        correctionMatrix: FloatArray,
        state: RenderGradingState,
        stabMatrix: FloatArray = IDENTITY_MAT3
    ) {
        if (programId == 0) return

        GLES30.glUseProgram(programId)
        GLES30.glUniformMatrix4fv(uStMatrixLoc, 1, false, stMatrix, 0)
        GLES30.glUniformMatrix4fv(uCorrectionMatrixLoc, 1, false, correctionMatrix, 0)
        GLES30.glUniformMatrix3fv(uStabMatrixLoc, 1, false, stabMatrix, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        val target = if (useExternalOes) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GLES30.GL_TEXTURE_2D
        GLES30.glBindTexture(target, inputTextureId)
        GLES30.glUniform1i(uInputTexLoc, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTextureId)
        GLES30.glUniform1i(uLutTexLoc, 1)

        GLES30.glUniform1f(uEvLoc, state.ev + state.nightBoost)
        GLES30.glUniform1f(uTempLoc, state.temp)
        GLES30.glUniform1f(uTintLoc, state.tint)
        GLES30.glUniform1f(uIntensityLoc, state.intensity)
        GLES30.glUniform1f(uWipeProgressLoc, state.wipeProgress)
        GLES30.glUniform1i(uShowOriginalLoc, if (state.showOriginal) 1 else 0)
        GLES30.glUniform1f(uTimeLoc, state.timeSeconds)
        GLES30.glUniform1i(uUseLutLoc, if (state.useLut && lutTextureId != 0) 1 else 0)
        GLES30.glUniform1f(uLutSizeLoc, state.lutSize)
        GLES30.glUniform3fv(uDomainMinLoc, 1, state.domainMin, 0)
        GLES30.glUniform3fv(uDomainMaxLoc, 1, state.domainMax, 0)
        GLES30.glUniform1f(uInvertFlashLoc, state.invertFlash)
        GLES30.glUniform4f(
            uToneAdjustLoc,
            state.quickContrast,
            state.quickHighlights,
            state.quickShadows,
            state.quickSaturation
        )
        GLES30.glUniform1f(uKelvinLoc, state.wbKelvin)
        GLES30.glUniform2f(uTexelSizeLoc, state.texelSizeX, state.texelSizeY)
        GLES30.glUniform1f(uZoomSmoothLoc, state.zoomSmoothFactor.coerceIn(0f, 1f))
        GLES30.glUniform1i(uFast4k60Loc, if (state.fast4k60Mode) 1 else 0)

        uploadPresetParams(
            state.currentParams,
            uCurrVec0Loc, uCurrVec1Loc, uCurrVec2Loc, uCurrVec3Loc,
            uCurrVec4Loc, uCurrVec5Loc, uCurrVec6Loc
        )
        uploadPresetParams(
            state.previousParams,
            uPrevVec0Loc, uPrevVec1Loc, uPrevVec2Loc, uPrevVec3Loc,
            uPrevVec4Loc, uPrevVec5Loc, uPrevVec6Loc
        )

        quadVertices.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quadVertices)

        quadVertices.position(2)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quadVertices)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun uploadPresetParams(
        p: FilmShaderParams,
        l0: Int, l1: Int, l2: Int, l3: Int, l4: Int, l5: Int, l6: Int
    ) {
        GLES30.glUniform4f(l0, p.contrast, p.saturation, p.shadowLift, p.highlightRolloff)
        GLES30.glUniform4f(l1, p.colorChrome, p.grain, p.halation, p.vignette)
        GLES30.glUniform4f(l2, p.monochrome, p.sepiaAmount, p.matrixR, p.matrixG)
        GLES30.glUniform4f(l3, p.shadowTintR, p.shadowTintG, p.shadowTintB, p.shadowTintMix)
        GLES30.glUniform4f(l4, p.highlightTintR, p.highlightTintG, p.highlightTintB, p.highlightTintMix)
        GLES30.glUniform4f(l5, p.redHueShift, p.redSatBoost, p.orangeSatBoost, p.greenHueShift)
        GLES30.glUniform4f(l6, p.greenSatBoost, p.blueHueShift, p.blueSatBoost, p.blueLumShift + (p.matrixB - 1.0f))
    }

    fun release() {
        if (programId != 0) {
            GLES30.glDeleteProgram(programId)
            programId = 0
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile failed: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val TAG = "FilmShaderProgram"

        private val IDENTITY_MAT3 = floatArrayOf(
            1f, 0f, 0f,
            0f, 1f, 0f,
            0f, 0f, 1f
        )

        private val QUAD_COORDS = floatArrayOf(
            // x, y, u, v
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
        )

        private const val VERTEX_SHADER_SRC = """#version 300 es
precision highp float;

layout(location = 0) in vec2 aPosition;
layout(location = 1) in vec2 aTexCoord;

out vec2 vScreenUv;

void main() {
    vScreenUv = aTexCoord;
    gl_Position = vec4(aPosition, 0.0, 1.0);
}
"""

        private const val FRAGMENT_HEADER_OES = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
precision highp sampler3D;
uniform samplerExternalOES uInputTex;
"""

        private const val FRAGMENT_HEADER_2D = """#version 300 es
precision highp float;
precision highp sampler3D;
uniform sampler2D uInputTex;
"""

        private const val FRAGMENT_BODY_SRC = """
uniform mat4 uStMatrix;
uniform mat4 uCorrectionMatrix;
uniform mat3 uStabMatrix;    // Real-time 3D perspective Homography (Identity in Photo / EIS Off)
uniform sampler3D uLutTex;
uniform float uEv;
uniform float uTemp;
uniform float uTint;
uniform float uIntensity;
uniform float uWipeProgress;
uniform int uShowOriginal;
uniform float uTime;
uniform int uUseLut;
uniform float uLutSize;
uniform vec3 uDomainMin;
uniform vec3 uDomainMax;
uniform float uInvertFlash;
uniform vec4 uToneAdjust;    // x = contrast, y = highlights, z = shadows, w = saturation (-1..+1)
uniform float uKelvin;       // Color temperature in Kelvin (2500..10000, 5500 = neutral)
uniform vec2 uTexelSize;     // 1.0 / width, 1.0 / height
uniform float uZoomSmooth;   // Edge-preserving bilateral smooth strength (scales softly with zoom)
uniform int uFast4k60;       // 1 = Adreno 660 4K 60fps fast path (1-tap OES + full LUT/WB/Gyro-EIS)

uniform vec4 uCurr0; // contrast, sat, shadowLift, highlightRolloff
uniform vec4 uCurr1; // colorChrome, grain, halation, vignette
uniform vec4 uCurr2; // monochrome, sepia, matrixR, matrixG
uniform vec4 uCurr3; // shadowTint.rgb, mix
uniform vec4 uCurr4; // highlightTint.rgb, mix
uniform vec4 uCurr5; // redHue, redSat, orangeSat, greenHue
uniform vec4 uCurr6; // greenSat, blueHue, blueSat, blueLum

uniform vec4 uPrev0;
uniform vec4 uPrev1;
uniform vec4 uPrev2;
uniform vec4 uPrev3;
uniform vec4 uPrev4;
uniform vec4 uPrev5;
uniform vec4 uPrev6;

in vec2 vScreenUv;

out vec4 fragColor;

vec3 srgbToLinear(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 linearToSrgb(vec3 c) {
    return pow(clamp(c, 0.0, 1.0), vec3(1.0 / 2.2));
}

float lumaRec709(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

/**
 * Lightweight 5-tap edge-preserving cinematic bilateral smooth filter.
 * Eliminates digital oversharpening / zoom grain while keeping real structural edges crisp at 60 FPS.
 * Zero sharpening or unsharp mask anywhere in the pipeline.
 */
vec3 sampleCinematicBilateralSmooth(vec2 uv, vec2 texelSize, float strength) {
    vec2 cUv = clamp(uv, 0.0, 1.0);
    vec3 center = texture(uInputTex, cUv).rgb;
    if (strength <= 0.01) return center;

    float stepScale = mix(0.85, 1.55, strength);
    vec2 dx = vec2(texelSize.x * stepScale, 0.0);
    vec2 dy = vec2(0.0, texelSize.y * stepScale);

    vec3 n1 = texture(uInputTex, clamp(cUv + dx + dy, 0.0, 1.0)).rgb;
    vec3 n2 = texture(uInputTex, clamp(cUv - dx + dy, 0.0, 1.0)).rgb;
    vec3 n3 = texture(uInputTex, clamp(cUv + dx - dy, 0.0, 1.0)).rgb;
    vec3 n4 = texture(uInputTex, clamp(cUv - dx - dy, 0.0, 1.0)).rgb;

    float cLuma = lumaRec709(center);
    float invTwoSigmaSq = 1.0 / (2.0 * 0.055 * 0.055);

    float d1 = lumaRec709(n1) - cLuma;
    float d2 = lumaRec709(n2) - cLuma;
    float d3 = lumaRec709(n3) - cLuma;
    float d4 = lumaRec709(n4) - cLuma;

    float w1 = exp(-d1 * d1 * invTwoSigmaSq);
    float w2 = exp(-d2 * d2 * invTwoSigmaSq);
    float w3 = exp(-d3 * d3 * invTwoSigmaSq);
    float w4 = exp(-d4 * d4 * invTwoSigmaSq);

    float wSum = 1.0 + w1 + w2 + w3 + w4;
    vec3 smoothed = (center + n1 * w1 + n2 * w2 + n3 * w3 + n4 * w4) / wSum;
    return mix(center, smoothed, clamp(strength * 0.72, 0.0, 0.68));
}

vec3 rgb2hsl(vec3 c) {
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float l = (maxC + minC) * 0.5;
    float d = maxC - minC;
    float s = 0.0;
    float h = 0.0;
    if (d > 1e-5) {
        s = d / (1.0 - abs(2.0 * l - 1.0) + 1e-5);
        if (maxC == c.r) {
            h = (c.g - c.b) / d + (c.g < c.b ? 6.0 : 0.0);
        } else if (maxC == c.g) {
            h = (c.b - c.r) / d + 2.0;
        } else {
            h = (c.r - c.g) / d + 4.0;
        }
        h /= 6.0;
    }
    return vec3(h, clamp(s, 0.0, 1.0), clamp(l, 0.0, 1.0));
}

float hue2rgb(float p, float q, float t) {
    float tt = fract(t);
    if (tt < 1.0 / 6.0) return p + (q - p) * 6.0 * tt;
    if (tt < 0.5) return q;
    if (tt < 2.0 / 3.0) return p + (q - p) * (2.0 / 3.0 - tt) * 6.0;
    return p;
}

vec3 hsl2rgb(vec3 hsl) {
    float h = hsl.x;
    float s = hsl.y;
    float l = hsl.z;
    if (s < 1e-5) return vec3(l);
    float q = l < 0.5 ? l * (1.0 + s) : l + s - l * s;
    float p = 2.0 * l - q;
    return vec3(
        hue2rgb(p, q, h + 1.0 / 3.0),
        hue2rgb(p, q, h),
        hue2rgb(p, q, h - 1.0 / 3.0)
    );
}

float hashGrain(vec2 p, float t) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031 + t * 0.071);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z) * 2.0 - 1.0;
}

float bandWeight(float h, float center, float width) {
    float diff = abs(h - center);
    diff = min(diff, 1.0 - diff);
    return smoothstep(width, 0.0, diff);
}

vec3 kelvinToBlackbodyRgb(float k) {
    float t = clamp(k, 2000.0, 12000.0) / 100.0;
    float r = t <= 66.0 ? 1.0 : clamp(1.292936186 * pow(t - 60.0, -0.1332047592), 0.0, 1.0);
    float g = t <= 66.0
        ? clamp(0.390081579 * log(max(t, 1.0)) - 0.631841444, 0.0, 1.0)
        : clamp(1.129890861 * pow(t - 60.0, -0.0755148492), 0.0, 1.0);
    float b = t >= 66.0 ? 1.0 : (t <= 19.0 ? 0.0 : clamp(0.543206789 * log(max(t - 10.0, 1.0)) - 1.196254089, 0.0, 1.0));
    return max(vec3(r, g, b), vec3(0.05));
}

vec3 applyKelvinWhiteBalance(vec3 lin, float kelvin) {
    if (abs(kelvin - 5500.0) < 15.0) return lin;
    vec3 refRgb = srgbToLinear(kelvinToBlackbodyRgb(5500.0));
    vec3 curRgb = srgbToLinear(kelvinToBlackbodyRgb(kelvin));
    vec3 rawGain = refRgb / curRgb;
    vec3 gain = mix(vec3(1.0), rawGain, 0.65);
    float lumaNorm = max(dot(gain, vec3(0.2126, 0.7152, 0.0722)), 0.1);
    return max(lin * (gain / lumaNorm), vec3(0.0));
}

vec3 applyWhiteBalance(vec3 lin, float temp, float tint) {
    if (abs(temp) < 0.0001 && abs(tint) < 0.0001) return lin;
    vec3 wb = vec3(
        1.0 + temp * 0.18 + tint * 0.06,
        1.0 - tint * 0.14,
        1.0 - temp * 0.18 + tint * 0.06
    );
    return max(lin * wb, vec3(0.0));
}

vec3 applyFilmicTone(vec3 lin, float contrast, float shadowLift, float highlightRolloff) {
    vec3 lifted = lin * (1.0 - shadowLift) + vec3(shadowLift * 0.22);
    float knee = 0.55;
    vec3 over = max(lifted - knee, vec3(0.0));
    vec3 rolled = min(lifted, vec3(knee)) + over / (1.0 + over * (1.2 + highlightRolloff * 4.5));
    vec3 pivot = vec3(0.18);
    vec3 curved = pivot * pow(max(rolled / pivot, vec3(1e-4)), vec3(contrast));
    return clamp(curved, 0.0, 1.0);
}

vec3 applyProceduralFilm(
    vec3 linBase,
    vec4 p0, vec4 p1, vec4 p2, vec4 p3, vec4 p4, vec4 p5, vec4 p6
) {
    float contrast = p0.x;
    float saturation = p0.y;
    float shadowLift = p0.z;
    float highlightRolloff = p0.w;
    float colorChrome = p1.x;
    float grainAmt = p1.y;
    float halationAmt = p1.z;
    float vignetteAmt = p1.w;
    float mono = p2.x;
    float sepia = p2.y;
    float mR = p2.z;
    float mG = p2.w;

    vec3 col = vec3(
        linBase.r * mR + linBase.g * 0.015 - linBase.b * 0.015,
        linBase.g * mG + linBase.r * 0.010,
        linBase.b * (2.0 - mR * 0.5 - mG * 0.5)
    );
    col = max(col, vec3(0.0));

    vec3 srgbTemp = linearToSrgb(col);
    vec3 hsl = rgb2hsl(srgbTemp);
    float wRed = bandWeight(hsl.x, 0.0, 0.09);
    float wOrange = bandWeight(hsl.x, 0.085, 0.09);
    float wGreen = bandWeight(hsl.x, 0.33, 0.14);
    float wBlue = bandWeight(hsl.x, 0.62, 0.16);

    float skinProtect = 1.0 - wOrange * 0.68;
    hsl.x = fract(hsl.x + (wRed * p5.x * skinProtect) + (wGreen * p5.w) + (wBlue * p6.y));
    hsl.y = clamp(
        hsl.y * saturation
            + wRed * p5.y * 0.35
            + wOrange * p5.z * 0.22
            + wGreen * p6.x * 0.35
            + wBlue * p6.z * 0.35,
        0.0, 1.0
    );
    hsl.z = clamp(hsl.z + wBlue * p6.w * 0.22, 0.0, 1.0);
    col = srgbToLinear(hsl2rgb(hsl));

    col = applyFilmicTone(col, contrast, shadowLift, highlightRolloff);

    if (colorChrome > 0.001) {
        float maxC = max(col.r, max(col.g, col.b));
        float minC = min(col.r, min(col.g, col.b));
        float chroma = clamp((maxC - minC) / (maxC + 1e-4), 0.0, 1.0);
        float chromeDarken = 1.0 - chroma * chroma * colorChrome * 0.35;
        col *= chromeDarken;
    }

    float luma = dot(col, vec3(0.28, 0.62, 0.10));
    if (p3.w > 0.001) {
        float shMask = pow(clamp(1.0 - luma * 1.4, 0.0, 1.0), 1.6);
        col = mix(col, max(col, srgbToLinear(p3.rgb)), shMask * p3.w * 0.85);
    }
    if (p4.w > 0.001) {
        float hiMask = pow(clamp((luma - 0.30) * 1.45, 0.0, 1.0), 1.4);
        col = mix(col, col * srgbToLinear(p4.rgb) * 1.15, hiMask * p4.w);
    }

    if (mono > 0.5) {
        float bw = dot(col, vec3(0.28, 0.62, 0.10));
        vec3 bwCol = vec3(bw);
        if (sepia > 0.5) {
            vec3 sh = srgbToLinear(vec3(0.110, 0.075, 0.047));
            vec3 mid = srgbToLinear(vec3(0.478, 0.361, 0.263));
            vec3 hi = srgbToLinear(vec3(0.957, 0.902, 0.808));
            bwCol = bw < 0.5
                ? mix(sh, mid, bw * 2.0)
                : mix(mid, hi, (bw - 0.5) * 2.0);
        }
        col = bwCol;
    }

    if (halationAmt > 0.001) {
        float hot = smoothstep(0.68, 1.0, luma);
        col += vec3(0.95, 0.26, 0.08) * hot * halationAmt * 0.28;
    }

    if (uFast4k60 == 0 && grainAmt > 0.001) {
        float gNoise = hashGrain(gl_FragCoord.xy * 0.75, uTime);
        float weight = smoothstep(0.02, 0.28, luma) * (1.0 - smoothstep(0.58, 0.96, luma) * 0.72);
        col += vec3(gNoise * grainAmt * 0.24 * (0.45 + weight));
    }

    if (vignetteAmt > 0.001) {
        vec2 centered = vScreenUv - 0.5;
        float dist = dot(centered, centered) * 2.2;
        col *= clamp(1.0 - dist * vignetteAmt, 0.55, 1.0);
    }

    return clamp(col, 0.0, 1.0);
}

vec3 apply3DLut(vec3 linBase) {
    vec3 srgb = linearToSrgb(linBase);
    vec3 normalized = (srgb - uDomainMin) / max(uDomainMax - uDomainMin, vec3(1e-4));
    vec3 clamped = clamp(normalized, 0.0, 1.0);
    vec3 coord = (clamped * (uLutSize - 1.0) + 0.5) / uLutSize;
    vec3 lutSrgb = texture(uLutTex, coord).rgb;
    return srgbToLinear(lutSrgb);
}

vec3 applyQuickToneAdjust(vec3 lin, vec4 adj) {
    if (abs(adj.x) < 0.001 && abs(adj.y) < 0.001 && abs(adj.z) < 0.001 && abs(adj.w) < 0.001) {
        return lin;
    }
    vec3 c = clamp(lin, 0.0, 1.0);
    float luma = lumaRec709(c);
    if (abs(adj.z) >= 0.001) {
        float shMask = pow(clamp(1.0 - luma * 1.8, 0.0, 1.0), 1.5) * smoothstep(0.0, 0.03, luma);
        c *= exp2(adj.z * 0.95 * shMask);
    }
    if (abs(adj.y) >= 0.001) {
        float hiMask = smoothstep(0.35, 0.95, luma);
        c *= exp2(adj.y * 0.85 * hiMask);
    }
    if (abs(adj.x) >= 0.001) {
        float expC = 1.0 + adj.x * 0.45;
        vec3 pivot = vec3(0.18);
        c = pivot * pow(max(c / pivot, vec3(1e-4)), vec3(expC));
    }
    if (abs(adj.w) >= 0.001) {
        float postLuma = lumaRec709(c);
        float satFactor = clamp(1.0 + adj.w * 0.65, 0.0, 1.85);
        c = mix(vec3(postLuma), c, satFactor);
    }
    return clamp(c, 0.0, 1.0);
}

void main() {
    // 0. True per-pixel 3D Perspective Homography Gyro-EIS warp (Identity in Photo / OFF)
    vec3 stabH = uStabMatrix * vec3(vScreenUv, 1.0);
    vec2 warpedScreenUv = clamp(stabH.xy / max(stabH.z, 1e-4), 0.0, 1.0);
    vec2 sampledTexCoord = (uStMatrix * uCorrectionMatrix * vec4(warpedScreenUv, 0.0, 1.0)).xy;

    // 1. Input sampling: at 4K 60fps, bypass heavy 5-tap bilateral filter (5x less OES bandwidth on Adreno 660)
    //    while keeping 100% of 3D LUT, 2D WB/color grading, and real-time Gyro-EIS homography.
    vec3 rawSrgb = (uFast4k60 == 1)
        ? texture(uInputTex, clamp(sampledTexCoord, 0.0, 1.0)).rgb
        : sampleCinematicBilateralSmooth(sampledTexCoord, uTexelSize, uZoomSmooth);

    // 2. sRGB -> Linear (clean untouched sensor color)
    vec3 lin = srgbToLinear(rawSrgb);

    // 3. Exposure EV
    lin *= exp2(uEv);

    // 4. Precision Kelvin K + 2D WB Shift (exact identity at 5500K & 0.0, 0.0)
    lin = applyKelvinWhiteBalance(lin, uKelvin);
    lin = applyWhiteBalance(lin, uTemp, uTint);

    if (uShowOriginal == 1) {
        vec3 origAdj = applyQuickToneAdjust(lin, uToneAdjust);
        vec3 origSrgb = linearToSrgb(origAdj);
        origSrgb = mix(origSrgb, vec3(1.0) - origSrgb, clamp(uInvertFlash, 0.0, 1.0));
        fragColor = vec4(origSrgb, 1.0);
        return;
    }

    // 5. Dual mode grading (3D .cube/.np3 LUT or Procedural Film Science)
    vec3 currGraded;
    if (uUseLut == 1) {
        currGraded = apply3DLut(lin);
        if (uFast4k60 == 0 && uCurr1.y > 0.001) {
            float gNoise = hashGrain(gl_FragCoord.xy * 0.75, uTime);
            currGraded = clamp(currGraded + vec3(gNoise * uCurr1.y * 0.16), 0.0, 1.0);
        }
    } else {
        currGraded = applyProceduralFilm(
            lin, uCurr0, uCurr1, uCurr2, uCurr3, uCurr4, uCurr5, uCurr6
        );
    }

    // 6. Diagonal Wipe transition (380ms)
    vec3 finalGraded = currGraded;
    if (uWipeProgress < 0.999) {
        vec3 prevGraded = applyProceduralFilm(
            lin, uPrev0, uPrev1, uPrev2, uPrev3, uPrev4, uPrev5, uPrev6
        );
        float diag = vScreenUv.x * 0.72 + (1.0 - vScreenUv.y) * 0.28;
        float edge = uWipeProgress * 1.12 - 0.06;
        float mask = smoothstep(edge - 0.035, edge + 0.035, diag);
        finalGraded = mix(currGraded, prevGraded, mask);
        float seam = exp(-pow((diag - edge) * 32.0, 2.0)) * (1.0 - uWipeProgress);
        finalGraded += vec3(0.90, 0.10, 0.22) * seam * 0.22;
    }

    // 7. Intensity blend + Color Adjust (Contrast, Highlights, Shadows, Saturation)
    vec3 mixed = mix(lin, finalGraded, clamp(uIntensity, 0.0, 1.0));
    mixed = applyQuickToneAdjust(mixed, uToneAdjust);

    // 8. Linear -> sRGB + Mechanical Negative Shutter Flash
    vec3 outSrgb = linearToSrgb(mixed);
    outSrgb = mix(outSrgb, vec3(1.0) - outSrgb, clamp(uInvertFlash, 0.0, 1.0));
    fragColor = vec4(outSrgb, 1.0);
}
"""
    }
}
