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
import kotlin.math.exp
import kotlin.math.sin

/**
 * Low-latency Procedural Nikon Mechanical Shutter Audio + Tactile Haptic Engine.
 *
 * Uses Android [SoundPool] backed by standard 44-byte RIFF/WAVE 16-bit mono 44.1kHz PCM WAV files
 * synthesized asynchronously on [Dispatchers.IO] into [Context.getCacheDir].
 *
 * - AudioAttributes: [AudioAttributes.USAGE_MEDIA] + [AudioAttributes.CONTENT_TYPE_SONIFICATION]
 *   so the shutter sound plays clearly over the Media stream even when the phone is in Vibrate mode.
 * - Acoustic model: Authentic Nikon Z / DSLR dual-curtain mechanical focal-plane shutter (~95ms total):
 *     * Curtain 1 (0ms): crisp metallic blade burst (2.5kHz–5.0kHz) + damped magnesium body (~260Hz).
 *     * Curtain 2 (+24ms): crisp closing blade snap (2.5kHz–5.0kHz) + damped body stop (~285Hz).
 * - Peak-normalized to ~0.92 (zero clipping/distortion) for crisp, unmistakable hardware presence.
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
    private var videoPipSoundId: Int = 0

    private val loadedSoundIds = ConcurrentHashMap.newKeySet<Int>()
    private val loadErrorCount = AtomicInteger(0)
    private val pendingPlaySoundId = AtomicInteger(0)

    fun isReady(): Boolean {
        val nId = nikonSoundId
        val sId = softSoundId
        return !released.get() && nId > 0 && sId > 0 &&
            loadedSoundIds.contains(nId) && loadedSoundIds.contains(sId)
    }

    fun hasLoadErrors(): Boolean = loadErrorCount.get() > 0

    fun preloadAsync(scope: CoroutineScope) {
        if (!initialized.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            if (released.get()) return@launch
            runCatching {
                val nikonFile = writeWavToCache(
                    fileName = FILE_NIKON_MECH,
                    pcm = synthesizeNikonShutterPcm(SAMPLE_RATE, soft = false)
                )
                val softFile = writeWavToCache(
                    fileName = FILE_NIKON_SOFT,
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
                        // Fire immediately if a shutter tap arrived during the first few ms of load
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
            }.onFailure { err ->
                loadErrorCount.incrementAndGet()
                Log.e(TAG, "Shutter WAV/SoundPool preload failed: ${err.message}", err)
            }
        }
    }

    /**
     * Triggers the procedural Nikon mechanical shutter sound via [SoundPool] + crisp haptic click.
     * Used both for STILL PHOTO capture (immediate in shutter onClick) and instant preview in Menu/Settings.
     */
    fun triggerPhotoShutter(mode: ShutterSoundMode) {
        triggerCrispShutterHaptic(strong = mode == ShutterSoundMode.NIKON_MECHANICAL)
        if (released.get() || mode == ShutterSoundMode.OFF) return

        val targetId = when (mode) {
            ShutterSoundMode.NIKON_MECHANICAL -> nikonSoundId
            ShutterSoundMode.SOFT -> softSoundId
            ShutterSoundMode.OFF -> 0
        }
        playLoadedOrQueue(targetId, volume = 1.0f)
    }

    /**
     * Plays ONLY an ultra-subtle quiet pip (or stays silent if OFF) when starting/stopping Video —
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
            // Queue so OnLoadCompleteListener plays it immediately once decoding finishes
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
        videoPipSoundId = 0
    }

    companion object {
        private const val TAG = "NikonShutterAudio"
        const val SAMPLE_RATE = 44100
        const val WAV_HEADER_BYTES = 44
        private const val MAX_STREAMS = 4
        private const val FILE_NIKON_MECH = "nikon_z_shutter_mech_v2.wav"
        private const val FILE_NIKON_SOFT = "nikon_z_shutter_soft_v2.wav"
        private const val FILE_VIDEO_PIP = "nikon_z_video_pip_v2.wav"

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
         * Pure-Kotlin procedural Nikon Z / DSLR dual-curtain mechanical shutter PCM synthesizer
         * (16-bit signed mono @ 44.1kHz, 95ms duration, 2 crisp curtains separated by 24ms,
         * ~260Hz damped magnesium body + 2.5–5.0kHz metallic blade shimmer, peak normalized to 0.92).
         */
        fun synthesizeNikonShutterPcm(sampleRate: Int = SAMPLE_RATE, soft: Boolean = false): ShortArray {
            val durationMs = if (soft) 86 else 95
            val totalSamples = (sampleRate * durationMs) / 1000
            val raw = DoubleArray(totalSamples)
            val rng = Random(20260725L) // deterministic crisp mechanical signature

            val curtain2OffsetSec = 0.024 // 24ms between Curtain 1 open & Curtain 2 close
            val targetPeak = if (soft) 0.48 else 0.92

            // Two-pole bandpass filter state (2.5kHz - 5.0kHz metallic blade shimmer)
            var prevNoise = 0.0
            var hpState = 0.0
            var lpState = 0.0

            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sampleRate.toDouble()

                // Raw white noise -> bandpass (~2.5kHz to 5.0kHz) for crisp metallic shutter blades
                val white = rng.nextDouble() * 2.0 - 1.0
                hpState = 0.68 * (hpState + white - prevNoise) // high-pass ~2.5kHz
                prevNoise = white
                lpState += 0.44 * (hpState - lpState)          // low-pass ~5.0kHz
                val bladeNoise = lpState

                // Curtain 1 (t >= 0ms): crisp front-curtain release + damped magnesium body thump (~260Hz)
                var sample = 0.0
                val attack1 = (t / 0.0010).coerceIn(0.0, 1.0)
                val bladeEnv1 = attack1 * exp(-t / 0.0058)
                val bodyEnv1 = attack1 * exp(-t / 0.0125)
                val metallic1 = sin(2.0 * PI * 3200.0 * t) * 0.30 + sin(2.0 * PI * 4650.0 * t) * 0.22
                val bodyThump1 = sin(2.0 * PI * (260.0 - 30.0 * (t / 0.018).coerceAtMost(1.0)) * t)

                sample += bladeEnv1 * (bladeNoise * 1.35 + metallic1) * 0.78
                sample += bodyEnv1 * bodyThump1 * (if (soft) 0.34 else 0.60)

                // Curtain 2 (t >= 24ms): sharp second-curtain mechanical stop + spring settle (~285Hz)
                val t2 = t - curtain2OffsetSec
                if (t2 >= 0.0) {
                    val attack2 = (t2 / 0.0009).coerceIn(0.0, 1.0)
                    val bladeEnv2 = attack2 * exp(-t2 / 0.0068)
                    val bodyEnv2 = attack2 * exp(-t2 / 0.0150)
                    val metallic2 = sin(2.0 * PI * 2750.0 * t2) * 0.32 + sin(2.0 * PI * 4200.0 * t2) * 0.24
                    val bodyThump2 = sin(2.0 * PI * (285.0 - 40.0 * (t2 / 0.022).coerceAtMost(1.0)) * t2)
                    val springTail = exp(-t2 / 0.020) * sin(2.0 * PI * 1850.0 * t2) * 0.08

                    sample += bladeEnv2 * (bladeNoise * 1.45 + metallic2) * 0.90
                    sample += bodyEnv2 * bodyThump2 * (if (soft) 0.38 else 0.66)
                    sample += springTail
                }

                // Subtle soft-saturation for analog punch, then clean 6ms tail fadeout
                val fadeOutStart = (totalSamples - (sampleRate * 6) / 1000).coerceAtLeast(0)
                val tailFade = if (i >= fadeOutStart) {
                    ((totalSamples - i).toDouble() / (totalSamples - fadeOutStart).coerceAtLeast(1)).coerceIn(0.0, 1.0)
                } else {
                    1.0
                }
                raw[i] = kotlin.math.tanh(sample * 1.25) * tailFade
            }

            // Peak-normalize cleanly to targetPeak (~0.92 for Nikon Mech, 0.48 for Soft) without clipping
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
            val totalSamples = (sampleRate * 28) / 1000 // ultra-short 28ms gentle cue
            val out = ShortArray(totalSamples)
            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sampleRate.toDouble()
                val env = (t / 0.0025).coerceIn(0.0, 1.0) * exp(-t / 0.009)
                val sig = sin(2.0 * PI * 1380.0 * t) * env * 0.38
                out[i] = (sig * Short.MAX_VALUE)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            return out
        }
    }
}
