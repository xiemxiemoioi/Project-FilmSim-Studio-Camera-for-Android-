package com.filmsim.studio.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.util.Log
import android.view.Surface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class RecordedVideoOutput(
    val tempFile: File,
    val durationMs: Long,
    val audioRecorded: Boolean,
    val width: Int,
    val height: Int
)

/**
 * Hardware-accelerated MP4 (H.264/AVC + optional AAC-LC) recorder fed directly
 * from FilmGlEngine's EGL14 Surface so every video frame carries the exact live
 * Fujifilm simulation, Nikon .NP3 / .cube / .3dl 3D LUT, EV, and Tone Pad look.
 *
 * Zero third-party dependencies — 100% Android MediaCodec + MediaMuxer + AudioRecord,
 * fully compliant with Google Play 16KB page size and Creator Program policies.
 */
class FilmVideoRecorder(
    private val context: Context,
    val width: Int = 1920,
    val height: Int = 1080,
    private val withAudio: Boolean,
    private val fps: Int = 60
) {
    private val alignedWidth = (width / 16).coerceAtLeast(16) * 16
    private val alignedHeight = (height / 16).coerceAtLeast(16) * 16

    private val outputFile: File = run {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        File(context.cacheDir, "FILMSIM_REC_$ts.mp4")
    }

    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var muxer: MediaMuxer? = null

    private var encoderInputSurface: Surface? = null

    private val muxerLock = Object()
    @Volatile private var videoTrackIndex = -1
    @Volatile private var audioTrackIndex = -1
    @Volatile private var muxerStarted = false
    @Volatile private var audioActive = false
    @Volatile private var audioFailed = false
    @Volatile private var wroteAnyVideoSample = false

    private val running = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)

    private var videoDrainThread: Thread? = null
    private var audioCaptureThread: Thread? = null
    private var audioDrainThread: Thread? = null

    var startTimeNs: Long = 0L
        private set
    private var startWallMs: Long = 0L

    val isAudioEnabled: Boolean
        get() = audioActive && !audioFailed

    fun start(): Result<Surface> = runCatching {
        val targetFps = fps.coerceIn(24, 60)
        val bitrate = computeVideoBitrate(alignedWidth, alignedHeight, targetFps)
        val vCodec = configureVideoEncoderWithFallback(alignedWidth, alignedHeight, targetFps, bitrate)
        val surface = vCodec.createInputSurface()
        vCodec.start()
        videoEncoder = vCodec
        encoderInputSurface = surface

        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        if (withAudio) {
            audioActive = setupAudioPipeline()
        }

        startTimeNs = System.nanoTime()
        startWallMs = System.currentTimeMillis()
        running.set(true)
        stopRequested.set(false)

        videoDrainThread = Thread({ drainVideoLoop() }, "FilmVideoDrainThread").apply { start() }
        if (audioActive) {
            audioCaptureThread = Thread({ captureAudioLoop() }, "FilmAudioCaptureThread").apply { start() }
            audioDrainThread = Thread({ drainAudioLoop() }, "FilmAudioDrainThread").apply { start() }
        }

        surface
    }.onFailure { err ->
        Log.e(TAG, "Failed to start FilmVideoRecorder", err)
        releaseResources()
        runCatching { outputFile.delete() }
    }

    @SuppressLint("MissingPermission")
    private fun setupAudioPipeline(): Boolean {
        return runCatching {
            val minBuf = AudioRecord.getMinBufferSize(
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return false
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                (minBuf * 2).coerceAtLeast(4096)
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return false
            }

            val aFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                AUDIO_SAMPLE_RATE,
                1
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            aCodec.configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            aCodec.start()
            recorder.startRecording()

            audioRecord = recorder
            audioEncoder = aCodec
            true
        }.getOrElse { err ->
            Log.w(TAG, "Audio init unavailable, recording silent film video: ${err.message}")
            audioFailed = true
            false
        }
    }

    /**
     * Stops recording cleanly. Caller MUST detach/destroy EGLSurface referencing [inputSurface]
     * BEFORE calling [stopAndFinalize] so MediaCodec receives a clean EOS.
     */
    fun stopAndFinalize(): Result<RecordedVideoOutput> = runCatching {
        if (!running.compareAndSet(true, false)) {
            error("Recorder is not active")
        }
        stopRequested.set(true)

        // Signal end of stream to video encoder
        runCatching { videoEncoder?.signalEndOfInputStream() }

        // Wait for audio capture & drain threads to flush EOS
        runCatching { audioCaptureThread?.join(1500L) }
        runCatching { audioDrainThread?.join(1500L) }
        runCatching { videoDrainThread?.join(2500L) }

        val durationMs = (System.currentTimeMillis() - startWallMs).coerceAtLeast(100L)
        val hadAudio = audioActive && !audioFailed && audioTrackIndex >= 0
        val hasValidVideo = muxerStarted && wroteAnyVideoSample

        releaseResources()

        if (!hasValidVideo || !outputFile.exists() || outputFile.length() < 1024L) {
            runCatching { outputFile.delete() }
            error("Recorded video was empty or too short")
        }

        RecordedVideoOutput(
            tempFile = outputFile,
            durationMs = durationMs,
            audioRecorded = hadAudio,
            width = alignedWidth,
            height = alignedHeight
        )
    }

    private fun drainVideoLoop() {
        val codec = videoEncoder ?: return
        val bufferInfo = MediaCodec.BufferInfo()
        var lastVideoPtsUs = -1L

        while (true) {
            val idx = try {
                codec.dequeueOutputBuffer(bufferInfo, 10_000L)
            } catch (e: Exception) {
                Log.w(TAG, "Video dequeue error: ${e.message}")
                break
            }

            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (stopRequested.get()) {
                        // Wait a few cycles for EOS, but check if encoder still has work
                        continue
                    }
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (videoTrackIndex < 0) {
                            videoTrackIndex = muxer?.addTrack(codec.outputFormat) ?: -1
                            maybeStartMuxerLocked()
                        }
                    }
                }
                idx >= 0 -> {
                    val encodedData = codec.getOutputBuffer(idx)
                    if (encodedData != null) {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0) {
                            val ready = waitForMuxerStartIfNeeded(timeoutMs = 600L)
                            if (ready) {
                                synchronized(muxerLock) {
                                    if (muxerStarted && videoTrackIndex >= 0) {
                                        if (bufferInfo.presentationTimeUs <= lastVideoPtsUs) {
                                            bufferInfo.presentationTimeUs = lastVideoPtsUs + 1_000L
                                        }
                                        lastVideoPtsUs = bufferInfo.presentationTimeUs
                                        encodedData.position(bufferInfo.offset)
                                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                        runCatching {
                                            muxer?.writeSampleData(videoTrackIndex, encodedData, bufferInfo)
                                            wroteAnyVideoSample = true
                                        }
                                    }
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun captureAudioLoop() {
        val recorder = audioRecord ?: return
        val codec = audioEncoder ?: return
        val pcmBuffer = ByteArray(2048)

        try {
            while (!stopRequested.get()) {
                val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                if (read > 0) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        inBuf?.clear()
                        inBuf?.put(pcmBuffer, 0, read)
                        val ptsUs = ((System.nanoTime() - startTimeNs) / 1000L).coerceAtLeast(0L)
                        codec.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                    }
                }
            }
            // Queue audio EOS
            val eosIdx = codec.dequeueInputBuffer(20_000L)
            if (eosIdx >= 0) {
                val ptsUs = ((System.nanoTime() - startTimeNs) / 1000L).coerceAtLeast(0L)
                codec.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio capture ended: ${e.message}")
            audioFailed = true
            synchronized(muxerLock) { maybeStartMuxerLocked() }
        } finally {
            runCatching { recorder.stop() }
        }
    }

    private fun drainAudioLoop() {
        val codec = audioEncoder ?: return
        val bufferInfo = MediaCodec.BufferInfo()
        var lastAudioPtsUs = -1L

        while (true) {
            val idx = try {
                codec.dequeueOutputBuffer(bufferInfo, 10_000L)
            } catch (e: Exception) {
                Log.w(TAG, "Audio drain ended: ${e.message}")
                audioFailed = true
                synchronized(muxerLock) { maybeStartMuxerLocked() }
                break
            }

            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (stopRequested.get()) continue
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (audioTrackIndex < 0 && !muxerStarted) {
                            audioTrackIndex = muxer?.addTrack(codec.outputFormat) ?: -1
                            maybeStartMuxerLocked()
                        }
                    }
                }
                idx >= 0 -> {
                    val encodedData = codec.getOutputBuffer(idx)
                    if (encodedData != null) {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0) {
                            synchronized(muxerLock) {
                                if (muxerStarted && audioTrackIndex >= 0) {
                                    if (bufferInfo.presentationTimeUs <= lastAudioPtsUs) {
                                        bufferInfo.presentationTimeUs = lastAudioPtsUs + 1_000L
                                    }
                                    lastAudioPtsUs = bufferInfo.presentationTimeUs
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    runCatching {
                                        muxer?.writeSampleData(audioTrackIndex, encodedData, bufferInfo)
                                    }
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun maybeStartMuxerLocked() {
        if (muxerStarted) return
        val videoReady = videoTrackIndex >= 0
        val audioReady = !audioActive || audioFailed || audioTrackIndex >= 0
        if (videoReady && audioReady) {
            runCatching {
                muxer?.start()
                muxerStarted = true
            }
            muxerLock.notifyAll()
        }
    }

    private fun waitForMuxerStartIfNeeded(timeoutMs: Long): Boolean {
        synchronized(muxerLock) {
            if (muxerStarted) return true
            val deadline = System.currentTimeMillis() + timeoutMs
            while (!muxerStarted) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) {
                    // Fallback: if audio track never arrived in time, start video-only muxer
                    if (videoTrackIndex >= 0) {
                        audioFailed = true
                        maybeStartMuxerLocked()
                    }
                    break
                }
                runCatching { muxerLock.wait(remaining) }
            }
            return muxerStarted
        }
    }

    private fun releaseResources() {
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }
        audioEncoder = null

        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }
        videoEncoder = null

        runCatching { encoderInputSurface?.release() }
        encoderInputSurface = null

        synchronized(muxerLock) {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
        }
    }

    private fun configureVideoEncoderWithFallback(
        w: Int,
        h: Int,
        targetFps: Int,
        bitrate: Int
    ): MediaCodec {
        val candidates = listOf(
            Triple(targetFps, bitrate, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh),
            Triple(targetFps, (bitrate * 0.85f).toInt(), -1),
            Triple(30, 14_000_000, -1)
        )
        var lastError: Throwable? = null
        for ((candFps, candBitrate, profile) in candidates) {
            val codec = runCatching { MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull()
                ?: continue
            val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, candBitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, candFps)
                setInteger(MediaFormat.KEY_CAPTURE_RATE, candFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_PRIORITY, 0) // real-time encoding priority
                if (profile > 0) {
                    setInteger(MediaFormat.KEY_PROFILE, profile)
                    setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel42)
                }
            }
            val ok = runCatching {
                codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            if (ok.isSuccess) {
                Log.d(TAG, "Configured H.264 encoder ${w}x${h} @ ${candFps}fps, ${candBitrate / 1_000_000}Mbps")
                return codec
            } else {
                lastError = ok.exceptionOrNull()
                runCatching { codec.release() }
            }
        }
        throw IllegalStateException("Unable to configure H.264 encoder: ${lastError?.message}", lastError)
    }

    private fun computeVideoBitrate(w: Int, h: Int, targetFps: Int): Int {
        val pixels = w.toLong() * h.toLong()
        val is60 = targetFps >= 50
        return when {
            pixels >= 1920L * 1080L -> if (is60) 20_000_000 else 16_000_000
            pixels >= 1280L * 960L -> if (is60) 18_000_000 else 13_000_000
            else -> if (is60) 14_000_000 else 10_000_000
        }
    }

    companion object {
        private const val TAG = "FilmVideoRecorder"
        private const val AUDIO_SAMPLE_RATE = 44100
        private const val AUDIO_BITRATE = 160_000
    }
}
