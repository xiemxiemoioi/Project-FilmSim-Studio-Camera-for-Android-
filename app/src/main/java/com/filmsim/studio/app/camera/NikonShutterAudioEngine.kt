package com.filmsim.studio.app.camera

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.filmsim.studio.app.data.ShutterSoundMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Low-latency Physical Focal-Plane Mechanical Shutter Audio + Custom WAV/MP3 + Tactile Haptic Engine.
 *
 * Uses Android [SoundPool] backed by standard 44-byte RIFF/WAVE 16-bit mono 44.1kHz PCM WAV files
 * synthesized asynchronously on [Dispatchers.IO] into [Context.getCacheDir], plus optional user-imported
 * `.wav` / `.mp3` shutter audio persisted in [Context.getFilesDir].
 *
 * - AudioAttributes: [AudioAttributes.USAGE_MEDIA] + [AudioAttributes.CONTENT_TYPE_SONIFICATION]
 *   so the shutter sound plays clearly over the Media stream even when the phone is in Vibrate mode.
 * - Acoustic model (ZERO sustained pure sine waves — no electronic beep/peep):
 *   4-Phase Physical Mechanical Focal-Plane Shutter (~85ms total):
 *     * Phase 1 (0–5ms — release latch/aperture): ultra-dry narrow bandpass noise (2.2–3.5kHz), damped in 4ms.
 *     * Phase 2 (6–24ms — Curtain 1 open + metal body): dry damped metallic body impulse (160–220Hz, 15ms) +
 *       rapid swept bandpass blade travel (1.8kHz -> 4.5kHz over 7ms) + crisp mechanical stop click (4.2–6.8kHz, 6ms).
 *     * Phase 3 (24–42ms — physical shutter gap): near-silence gap with tiny dying body micro-resonance.
 *     * Phase 4 (42–80ms — Curtain 2 close & brake): punchier closing hit (body ~260Hz damped in 12ms +
 *       closing blade 4.5–7.5kHz damped in 8ms + 1 micro mechanical bounce +9ms later at 18% amplitude).
 *   - 2nd-order 80Hz High-Pass Filter removes sub-bass speaker buzz/mud.
 *   - Soft tanh saturation peak-normalized cleanly to ~0.92 (Mechanical) / ~0.46 (Soft), zero clipping, zero reverb.
 */
class NikonShutterAudioEngine(private val context: Context) {

    private val initialized = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    @Volatile
    private var soundPool: SoundPool? = null

    @Volatile
    private var nikonSoundId: Int = 0

    @Volatile
    private var softSoundId: Int = 0

    @Volatile
    private var customSoundId: Int = 0

    @Volatile
    private var videoPipSoundId: Int = 0

    @Volatile
    private var pendingCustomPath: String? = null

    @Volatile
    private var pendingCustomPreview: Boolean = false

    private val loadedSoundIds = ConcurrentHashMap.newKeySet<Int>()
    private val loadErrorCount = AtomicInteger(0)
    private val pendingPlaySoundId = AtomicInteger(0)

    fun isReady(): Boolean {
        val nId = nikonSoundId
        val sId = softSoundId
        return !released.get() && nId > 0 && sId > 0 &&
            loadedSoundIds.contains(nId) && loadedSoundIds.contains(sId)
    }

    fun hasCustomLoaded(): Boolean {
        val cId = customSoundId
        return cId > 0 && loadedSoundIds.contains(cId)
    }

    fun hasLoadErrors(): Boolean = loadErrorCount.get() > 0

    fun preloadAsync(scope: CoroutineScope) {
        if (!initialized.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            if (released.get()) return@launch
            runCatching {
                val nikonFile = writeWavToCache(
                    fileName = FILE_MECH_SHUTTER,
                    pcm = synthesizeNikonShutterPcm(SAMPLE_RATE, soft = false)
                )
                val softFile = writeWavToCache(
                    fileName = FILE_SOFT_SHUTTER,
                    pcm = synthesizeNikonShutterPcm(SAMPLE_RATE, soft = true)
                )
                val pipFile = writeWavToCache(
                    fileName = FILE_VIDEO_PIP,
                    pcm = synthesizeSubtleVideoPipPcm(SAMPLE_RATE)
                )

                if (released.get()) return@launch

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                val pool = SoundPool.Builder()
                    .setMaxStreams(MAX_STREAMS)
                    .setAudioAttributes(attrs)
                    .build()

                pool.setOnLoadCompleteListener { sp, sampleId, status ->
                    if (released.get()) return@setOnLoadCompleteListener
                    if (status == 0) {
                        loadedSoundIds.add(sampleId)
                        Log.d(TAG, "SoundPool loaded sampleId=$sampleId cleanly")
                        if (pendingPlaySoundId.compareAndSet(sampleId, 0)) {
                            sp.play(sampleId, 1.0f, 1.0f, 1, 0, 1.0f)
                        }
                    } else {
                        loadErrorCount.incrementAndGet()
                        Log.e(TAG, "SoundPool load failed for sampleId=$sampleId status=$status")
                    }
                }

                soundPool = pool
                nikonSoundId = pool.load(nikonFile.absolutePath, 1)
                softSoundId = pool.load(softFile.absolutePath, 1)
                videoPipSoundId = pool.load(pipFile.absolutePath, 1)

                // Load any custom shutter audio requested before SoundPool finished bootstrapping
                val queuedPath = pendingCustomPath
                if (!queuedPath.isNullOrBlank()) {
                    val preview = pendingCustomPreview
                    pendingCustomPath = null
                    pendingCustomPreview = false
                    loadCustomInternal(pool, queuedPath, preview)
                }
            }.onFailure { err ->
                loadErrorCount.incrementAndGet()
                Log.e(TAG, "Shutter WAV/SoundPool preload failed: ${err.message}", err)
            }
        }
    }

    /**
     * Loads a user-imported `.wav` or `.mp3` shutter audio file from app-private storage into [SoundPool].
     * If [playPreviewOnLoad] is true, plays the imported sound immediately once SoundPool decodes it.
     */
    fun loadCustomAudioFile(filePath: String, playPreviewOnLoad: Boolean = false) {
        if (released.get() || filePath.isBlank()) return
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) return

        val pool = soundPool
        if (pool == null) {
            pendingCustomPath = filePath
            pendingCustomPreview = playPreviewOnLoad
            return
        }
        loadCustomInternal(pool, filePath, playPreviewOnLoad)
    }

    private fun loadCustomInternal(pool: SoundPool, filePath: String, playPreviewOnLoad: Boolean) {
        runCatching {
            val prevId = customSoundId
            if (prevId > 0) {
                loadedSoundIds.remove(prevId)
                pool.unload(prevId)
            }
            val newId = pool.load(filePath, 1)
            customSoundId = newId
            if (playPreviewOnLoad && newId > 0) {
                pendingPlaySoundId.set(newId)
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to load custom shutter audio ($filePath): ${err.message}")
        }
    }

    /**
     * Triggers the physical mechanical shutter sound (or user custom audio) via [SoundPool] + crisp haptic click.
     * Used both for STILL PHOTO capture (immediate in shutter onClick) and instant preview in Settings/Menu.
     */
    fun triggerPhotoShutter(mode: ShutterSoundMode) {
        triggerCrispShutterHaptic(
            strong = mode == ShutterSoundMode.NIKON_MECHANICAL || mode == ShutterSoundMode.CUSTOM
        )
        if (released.get() || mode == ShutterSoundMode.OFF) return

        val targetId = when (mode) {
            ShutterSoundMode.NIKON_MECHANICAL -> nikonSoundId
            ShutterSoundMode.SOFT -> softSoundId
            ShutterSoundMode.CUSTOM -> if (customSoundId > 0) customSoundId else nikonSoundId
            ShutterSoundMode.OFF -> 0
        }
        playLoadedOrQueue(targetId, volume = 1.0f)
    }

    /**
     * Plays ONLY an ultra-subtle quiet tactile click (or stays silent if OFF) when starting/stopping Video —
     * never fires the mechanical photo shutter in Video mode.
     */
    fun triggerVideoCue(mode: ShutterSoundMode) {
        triggerCrispShutterHaptic(strong = false)
        if (released.get() || mode == ShutterSoundMode.OFF) return
        playLoadedOrQueue(videoPipSoundId, volume = 0.72f)
    }

    private fun playLoadedOrQueue(soundId: Int, volume: Float) {
        val pool = soundPool ?: return
        if (soundId <= 0) return
        if (loadedSoundIds.contains(soundId)) {
            runCatching {
                pool.play(soundId, volume, volume, 1, 0, 1.0f)
            }.onFailure { err ->
                Log.w(TAG, "SoundPool play failed: ${err.message}")
            }
        } else {
            pendingPlaySoundId.set(soundId)
        }
    }

    private fun writeWavToCache(fileName: String, pcm: ShortArray): File {
        val outFile = File(context.cacheDir, fileName)
        val wavBytes = encodePcm16MonoToWav(pcm, SAMPLE_RATE)
        FileOutputStream(outFile).use { fos ->
            fos.write(wavBytes)
            fos.flush()
        }
        return outFile
    }

    private fun triggerCrispShutterHaptic(strong: Boolean) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(
                        VibrationEffect.Composition.PRIMITIVE_CLICK,
                        if (strong) 0.92f else 0.45f
                    )
                    .compose()
                vibrator.vibrate(comp)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effectId = if (strong) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
                vibrator.vibrate(VibrationEffect.createPredefined(effectId))
            } else {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(
                        if (strong) 18L else 10L,
                        if (strong) 220 else 110
                    )
                )
            }
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        pendingPlaySoundId.set(0)
        loadedSoundIds.clear()
        runCatching { soundPool?.release() }
        soundPool = null
        nikonSoundId = 0
        softSoundId = 0
        customSoundId = 0
        videoPipSoundId = 0
    }

    /**
     * Stateful 2nd-order Biquad IIR filter (supports Bandpass & High-Pass).
     */
    private class BiquadFilter {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        fun setBandpass(sampleRate: Double, centerHz: Double, q: Double) {
            val f = centerHz.coerceIn(40.0, sampleRate * 0.45)
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.35))
            val a0 = 1.0 + alpha
            b0 = alpha / a0
            b1 = 0.0
            b2 = -alpha / a0
            a1 = (-2.0 * cosW) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun setHighpass(sampleRate: Double, cutoffHz: Double, q: Double = 0.7071) {
            val f = cutoffHz.coerceIn(20.0, sampleRate * 0.45)
            val w0 = 2.0 * PI * f / sampleRate
            val cosW = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.35))
            val a0 = 1.0 + alpha
            b0 = ((1.0 + cosW) * 0.5) / a0
            b1 = -(1.0 + cosW) / a0
            b2 = ((1.0 + cosW) * 0.5) / a0
            a1 = (-2.0 * cosW) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }
    }

    companion object {
        private const val TAG = "NikonShutterAudio"
        const val SAMPLE_RATE = 44100
        const val WAV_HEADER_BYTES = 44
        private const val MAX_STREAMS = 4
        private const val FILE_MECH_SHUTTER = "mech_focal_shutter_v3.wav"
        private const val FILE_SOFT_SHUTTER = "soft_focal_shutter_v3.wav"
        private const val FILE_VIDEO_PIP = "mech_video_cue_v3.wav"

        /**
         * Encodes 16-bit signed mono PCM samples into a canonical 44-byte RIFF/WAVE WAV byte array.
         */
        fun encodePcm16MonoToWav(pcm: ShortArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
            val numChannels = 1
            val bitsPerSample = 16
            val byteRate = sampleRate * numChannels * (bitsPerSample / 8)
            val blockAlign = numChannels * (bitsPerSample / 8)
            val dataSize = pcm.size * 2
            val chunkSize = 36 + dataSize

            val buffer = ByteBuffer.allocate(WAV_HEADER_BYTES + dataSize)
                .order(ByteOrder.LITTLE_ENDIAN)

            // RIFF chunk descriptor (12 bytes)
            buffer.put('R'.code.toByte())
            buffer.put('I'.code.toByte())
            buffer.put('F'.code.toByte())
            buffer.put('F'.code.toByte())
            buffer.putInt(chunkSize)
            buffer.put('W'.code.toByte())
            buffer.put('A'.code.toByte())
            buffer.put('V'.code.toByte())
            buffer.put('E'.code.toByte())

            // fmt sub-chunk (24 bytes)
            buffer.put('f'.code.toByte())
            buffer.put('m'.code.toByte())
            buffer.put('t'.code.toByte())
            buffer.put(' '.code.toByte())
            buffer.putInt(16) // PCM fmt chunk size
            buffer.putShort(1.toShort()) // AudioFormat = 1 (PCM)
            buffer.putShort(numChannels.toShort())
            buffer.putInt(sampleRate)
            buffer.putInt(byteRate)
            buffer.putShort(blockAlign.toShort())
            buffer.putShort(bitsPerSample.toShort())

            // data sub-chunk header (8 bytes)
            buffer.put('d'.code.toByte())
            buffer.put('a'.code.toByte())
            buffer.put('t'.code.toByte())
            buffer.put('a'.code.toByte())
            buffer.putInt(dataSize)

            // 16-bit signed little-endian PCM payload
            for (sample in pcm) {
                buffer.putShort(sample)
            }
            return buffer.array()
        }

        /**
         * Pure-Kotlin 4-Phase Physical Mechanical Focal-Plane Shutter Synthesizer (~85ms @ 44.1kHz).
         *
         * Strictly uses filtered broadband noise transients and impulse-excited damped modal resonators
         * (ZERO sustained pure sine oscillators) so the output sounds dry, metallic, and mechanical
         * with no electronic beep or synthetic chime.
         */
        fun synthesizeNikonShutterPcm(sampleRate: Int = SAMPLE_RATE, soft: Boolean = false): ShortArray {
            val durationMs = 85
            val totalSamples = (sampleRate * durationMs) / 1000
            val sr = sampleRate.toDouble()
            val raw = DoubleArray(totalSamples)
            val rng = Random(20261224L) // deterministic crisp mechanical blade texture

            val targetPeak = if (soft) 0.46 else 0.92
            val bodyWeight = if (soft) 0.65 else 1.0

            // Dedicated physical biquad resonators (noise- & impulse-excited only)
            val latchBp = BiquadFilter().apply { setBandpass(sr, 2850.0, q = 2.4) }       // Phase 1: 2.2–3.5kHz
            val c1BodyBp = BiquadFilter().apply { setBandpass(sr, 190.0, q = 3.2) }       // Phase 2: 160–220Hz chassis thump
            val c1TravelBp = BiquadFilter().apply { setBandpass(sr, 1800.0, q = 2.1) }    // Phase 2: swept 1.8 -> 4.5kHz
            val c1StopBp = BiquadFilter().apply { setBandpass(sr, 5400.0, q = 2.2) }      // Phase 2: 4.2–6.8kHz mechanical stop
            val c2BodyBp = BiquadFilter().apply { setBandpass(sr, 260.0, q = 3.6) }       // Phase 4: ~260Hz closing thump
            val c2BladeBp = BiquadFilter().apply { setBandpass(sr, 5900.0, q = 2.0) }     // Phase 4: 4.5–7.5kHz brake hit
            val bounceBp = BiquadFilter().apply { setBandpass(sr, 5600.0, q = 2.5) }      // Phase 4: +9ms micro bounce
            val masterHpf80 = BiquadFilter().apply { setHighpass(sr, 80.0, q = 0.7071) }  // 80Hz High-Pass cleanup

            for (i in 0 until totalSamples) {
                val tMs = (i.toDouble() / sr) * 1000.0
                val white1 = rng.nextDouble() * 2.0 - 1.0
                val white2 = rng.nextDouble() * 2.0 - 1.0

                var sample = 0.0

                // --- PHASE 1 (0..5ms): Release latch & aperture actuation ---
                // Ultra-dry narrow bandpass noise burst (2.2–3.5kHz), damped completely within ~4ms
                if (tMs <= 6.5) {
                    val envLatch = (tMs / 0.35).coerceIn(0.0, 1.0) * exp(-tMs / 1.45)
                    val latchExc = white1 * envLatch
                    sample += latchBp.process(latchExc) * 0.62
                } else {
                    latchBp.process(0.0)
                }

                // --- PHASE 2 (6..24ms): Curtain 1 open + metal body thump + stop ---
                val t2Ms = tMs - 6.0
                if (t2Ms >= 0.0) {
                    // 2a. Dry damped metallic body impact (160–220Hz), short impulse burst decaying in ~15ms
                    val bodyImpExc = if (t2Ms < 1.8) {
                        val pulse = (1.0 - t2Ms / 1.8)
                        (pulse * 1.1 + white2 * 0.45 * pulse)
                    } else {
                        0.0
                    }
                    val c1BodyEnv = exp(-t2Ms / 5.2) // < 4% by 15ms, ultra-quiet in Phase 3 gap
                    val c1Body = c1BodyBp.process(bodyImpExc) * c1BodyEnv * 2.35 * bodyWeight

                    // 2b. Rapid swept bandpass curtain travel (1.8kHz -> 4.5kHz over 7ms: 6ms..13ms)
                    val travelSample = if (t2Ms <= 9.5) {
                        val sweepFrac = (t2Ms / 7.0).coerceIn(0.0, 1.0)
                        val sweepHz = 1800.0 + (4500.0 - 1800.0) * sweepFrac
                        if (i % 4 == 0) {
                            c1TravelBp.setBandpass(sr, sweepHz, q = 2.0)
                        }
                        val envTravel = (t2Ms / 0.6).coerceIn(0.0, 1.0) * exp(-((t2Ms - 3.2) / 3.0).let { it * it })
                        c1TravelBp.process(white1 * envTravel) * 1.35
                    } else {
                        c1TravelBp.process(0.0) * 0.0
                    }

                    // 2c. Crisp mechanical stop hit at t2 = 7ms (13ms absolute), 4.2–6.8kHz damped in 6ms
                    val tStopMs = t2Ms - 7.0
                    val stopSample = if (tStopMs >= 0.0 && tStopMs <= 10.0) {
                        val envStop = (tStopMs / 0.25).coerceIn(0.0, 1.0) * exp(-tStopMs / 1.9)
                        c1StopBp.process(white2 * envStop) * 1.65
                    } else {
                        c1StopBp.process(0.0) * 0.0
                    }

                    // In Phase 3 (24..42ms), only tiny dying body micro-resonance remains naturally
                    sample += c1Body + travelSample + stopSample
                }

                // --- PHASE 3 (24..42ms): Physical shutter gap ---
                // Intentionally near-silent — no new excitation; only the decaying tail of c1Body (< -26dB)

                // --- PHASE 4 (42..80ms): Curtain 2 close, metallic brake & micro bounce ---
                val t4Ms = tMs - 42.0
                if (t4Ms >= 0.0) {
                    // 4a. Sharper, punchier closing body hit (~260Hz), damped within 12ms
                    val c2BodyImp = if (t4Ms < 1.5) {
                        val p = 1.0 - t4Ms / 1.5
                        (p * 1.25 + white1 * 0.55 * p)
                    } else {
                        0.0
                    }
                    val c2BodyEnv = exp(-t4Ms / 4.2) // damped tightly in ~12ms
                    val c2Body = c2BodyBp.process(c2BodyImp) * c2BodyEnv * 2.75 * bodyWeight

                    // 4b. Bright crisp closing blade stop (4.5–7.5kHz), damped in 8ms
                    val c2BladeEnv = (t4Ms / 0.22).coerceIn(0.0, 1.0) * exp(-t4Ms / 2.55)
                    val c2Blade = c2BladeBp.process(white2 * c2BladeEnv) * 2.05

                    // 4c. 1 Micro mechanical bounce +9ms later (51ms absolute) at ~18% amplitude
                    val tBounceMs = t4Ms - 9.0
                    val bounceSample = if (tBounceMs >= 0.0 && tBounceMs <= 12.0) {
                        val envBounce = (tBounceMs / 0.25).coerceIn(0.0, 1.0) * exp(-tBounceMs / 2.1)
                        bounceBp.process(white1 * envBounce) * 0.38
                    } else {
                        bounceBp.process(0.0) * 0.0
                    }

                    sample += c2Body + c2Blade + bounceSample
                }

                // Master 80Hz High-Pass Filter (prevents phone speaker mud/buzz)
                val cleaned = masterHpf80.process(sample)

                // Clean 4ms tail fadeout at end (81..85ms) so buffer ends at exact zero with zero click
                val fadeOutStart = (totalSamples - (sampleRate * 4) / 1000).coerceAtLeast(0)
                val tailFade = if (i >= fadeOutStart) {
                    ((totalSamples - i).toDouble() / (totalSamples - fadeOutStart).coerceAtLeast(1)).coerceIn(0.0, 1.0)
                } else {
                    1.0
                }

                // Soft analog saturation (zero harsh digital clipping)
                raw[i] = tanh(cleaned * 1.18) * tailFade
            }

            // Peak-normalize cleanly to targetPeak (~0.92 for Mechanical, ~0.46 for Soft)
            var maxAbs = 0.0
            for (v in raw) {
                val a = abs(v)
                if (a > maxAbs) maxAbs = a
            }
            val normScale = if (maxAbs > 1e-6) (targetPeak / maxAbs) else 1.0

            val out = ShortArray(totalSamples)
            for (i in 0 until totalSamples) {
                val scaled = (raw[i] * normScale * Short.MAX_VALUE)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out[i] = scaled.toShort()
            }
            return out
        }

        private fun synthesizeSubtleVideoPipPcm(sampleRate: Int = SAMPLE_RATE): ShortArray {
            val totalSamples = (sampleRate * 22) / 1000 // ultra-short 22ms dry tactile video cue
            val sr = sampleRate.toDouble()
            val rng = Random(20261225L)
            val bp = BiquadFilter().apply { setBandpass(sr, 2400.0, q = 3.2) }
            val out = ShortArray(totalSamples)
            for (i in 0 until totalSamples) {
                val tMs = (i.toDouble() / sr) * 1000.0
                val env = (tMs / 0.5).coerceIn(0.0, 1.0) * exp(-tMs / 4.2)
                val white = rng.nextDouble() * 2.0 - 1.0
                val sig = bp.process(white * env) * 0.45
                out[i] = (sig * Short.MAX_VALUE)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            return out
        }
    }
}
