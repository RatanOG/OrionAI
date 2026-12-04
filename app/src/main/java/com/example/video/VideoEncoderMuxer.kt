package com.example.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.VideoScene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.sin

data class RenderSpec(
    val aspectRatio: String,
    val resolution: String,
    val subtitlesEnabled: Boolean,
    val fastPreset: Boolean,
    val musicMood: String = "CINEMATIC",
    val musicVolume: Float = 0.35f,
    val lowRamMode: Boolean = false,
    val allow1080p: Boolean = true
)

object VideoEncoderMuxer {

    fun resolveDimensions(
        aspectRatio: String,
        resolution: String,
        fastPreset: Boolean,
        allow1080p: Boolean = true,
        lowRamMode: Boolean = false
    ): Pair<Int, Int> {
        val effectiveRes = when {
            lowRamMode && resolution == "1080p" -> "720p"
            !allow1080p && resolution == "1080p" -> "720p"
            fastPreset -> "480p"
            else -> resolution
        }
        // Keep all dimensions multiples of 16 for universal Android 10 H.264 encoder compatibility
        return when (aspectRatio) {
            "9:16" -> when (effectiveRes) {
                "480p" -> 480 to 848
                "1080p" -> 1088 to 1920
                else -> 720 to 1280
            }
            "1:1" -> when (effectiveRes) {
                "480p" -> 480 to 480
                "1080p" -> 1088 to 1088
                else -> 720 to 720
            }
            else -> when (effectiveRes) { // 16:9
                "480p" -> 848 to 480
                "1080p" -> 1920 to 1088
                else -> 1280 to 720
            }
        }
    }

    suspend fun compileScenesToMp4(
        scenes: List<VideoScene>,
        outputFile: File,
        spec: RenderSpec,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.Default) {
        val orderedReady = scenes
            .sortedBy { it.sceneNumber }
            .filter { it.localFramePath.isNotBlank() && File(it.localFramePath).exists() }

        if (orderedReady.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("No scene images available to export. Generate or add at least one scene first.")
            )
        }

        val includeMusic = spec.musicMood != "NONE" && spec.musicVolume > 0.01f
        val (width, height) = resolveDimensions(
            aspectRatio = spec.aspectRatio,
            resolution = spec.resolution,
            fastPreset = spec.fastPreset,
            allow1080p = spec.allow1080p,
            lowRamMode = spec.lowRamMode
        )

        val attemptWithAudio = runCompileInternal(
            orderedReady = orderedReady,
            outputFile = outputFile,
            width = width,
            height = height,
            spec = spec,
            withAudio = includeMusic,
            onProgress = onProgress
        )

        if (attemptWithAudio.isSuccess || !includeMusic) {
            return@withContext attemptWithAudio
        }

        // Graceful fallback to video-only if a specific device's AAC encoder rejects config
        runCompileInternal(
            orderedReady = orderedReady,
            outputFile = outputFile,
            width = width,
            height = height,
            spec = spec,
            withAudio = false,
            onProgress = onProgress
        )
    }

    private suspend fun runCompileInternal(
        orderedReady: List<VideoScene>,
        outputFile: File,
        width: Int,
        height: Int,
        spec: RenderSpec,
        withAudio: Boolean,
        onProgress: (Float) -> Unit
    ): Result<File> {
        val fps = when {
            spec.lowRamMode || spec.fastPreset -> 12
            width >= 1920 || height >= 1920 -> 20
            else -> 18
        }
        val bitRate = when {
            spec.lowRamMode || spec.fastPreset -> 2_200_000
            width >= 1920 || height >= 1920 -> 6_500_000
            else -> 4_000_000
        }

        var videoCodec: MediaCodec? = null
        var audioCodec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        var activeBitmap: Bitmap? = null
        var prevBitmap: Bitmap? = null

        try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            videoCodec.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = videoCodec.createInputSurface()
            videoCodec.start()

            val sampleRate = 44100
            val channelCount = 1
            if (withAudio) {
                val audioFormat = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_AAC,
                    sampleRate,
                    channelCount
                ).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                audioCodec.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                audioCodec.start()
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            val vBufferInfo = MediaCodec.BufferInfo()
            val aBufferInfo = MediaCodec.BufferInfo()

            // Buffer pending encoded samples until both tracks have reported output format (if audio enabled)
            data class PendingSample(val isVideo: Boolean, val data: ByteArray, val size: Int, val ptsUs: Long, val flags: Int)
            val pendingSamples = mutableListOf<PendingSample>()

            fun tryStartMuxer() {
                if (muxerStarted) return
                val videoReady = videoTrackIndex >= 0
                val audioReady = !withAudio || audioTrackIndex >= 0
                if (videoReady && audioReady) {
                    muxer.start()
                    muxerStarted = true
                    for (sample in pendingSamples) {
                        val track = if (sample.isVideo) videoTrackIndex else audioTrackIndex
                        val info = MediaCodec.BufferInfo().apply {
                            set(0, sample.size, sample.ptsUs, sample.flags)
                        }
                        muxer.writeSampleData(track, ByteBuffer.wrap(sample.data), info)
                    }
                    pendingSamples.clear()
                }
            }

            fun drainVideo(endOfStream: Boolean) {
                if (endOfStream) videoCodec.signalEndOfInputStream()
                while (true) {
                    val outIdx = videoCodec.dequeueOutputBuffer(vBufferInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            videoTrackIndex = muxer.addTrack(videoCodec.outputFormat)
                            tryStartMuxer()
                        }
                        outIdx >= 0 -> {
                            val encoded = videoCodec.getOutputBuffer(outIdx)
                            if (encoded != null) {
                                if (vBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                    vBufferInfo.size = 0
                                }
                                if (vBufferInfo.size > 0) {
                                    encoded.position(vBufferInfo.offset)
                                    encoded.limit(vBufferInfo.offset + vBufferInfo.size)
                                    if (muxerStarted) {
                                        muxer.writeSampleData(videoTrackIndex, encoded, vBufferInfo)
                                    } else {
                                        val copy = ByteArray(vBufferInfo.size)
                                        encoded.get(copy)
                                        pendingSamples.add(
                                            PendingSample(true, copy, vBufferInfo.size, vBufferInfo.presentationTimeUs, vBufferInfo.flags)
                                        )
                                    }
                                }
                            }
                            videoCodec.releaseOutputBuffer(outIdx, false)
                            if (vBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        }
                    }
                }
            }

            fun drainAudio(endOfStream: Boolean) {
                val aCodec = audioCodec ?: return
                while (true) {
                    val outIdx = aCodec.dequeueOutputBuffer(aBufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            audioTrackIndex = muxer.addTrack(aCodec.outputFormat)
                            tryStartMuxer()
                        }
                        outIdx >= 0 -> {
                            val encoded = aCodec.getOutputBuffer(outIdx)
                            if (encoded != null) {
                                if (aBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                    aBufferInfo.size = 0
                                }
                                if (aBufferInfo.size > 0) {
                                    encoded.position(aBufferInfo.offset)
                                    encoded.limit(aBufferInfo.offset + aBufferInfo.size)
                                    if (muxerStarted) {
                                        muxer.writeSampleData(audioTrackIndex, encoded, aBufferInfo)
                                    } else {
                                        val copy = ByteArray(aBufferInfo.size)
                                        encoded.get(copy)
                                        pendingSamples.add(
                                            PendingSample(false, copy, aBufferInfo.size, aBufferInfo.presentationTimeUs, aBufferInfo.flags)
                                        )
                                    }
                                }
                            }
                            aCodec.releaseOutputBuffer(outIdx, false)
                            if (aBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        }
                    }
                }
            }

            val totalDurationSec = orderedReady.sumOf { it.effectiveDurationSeconds() }.coerceAtLeast(1L)
            val totalVideoFrames = (totalDurationSec * fps).toInt().coerceAtLeast(1)

            // Prime audio encoder with synthesized ambient background music track if enabled
            var audioSamplesWritten = 0L
            val totalAudioSamples = totalDurationSec * sampleRate
            val pcmChunkSamples = 1024

            fun pumpAudioUpTo(targetTimeSec: Double) {
                val aCodec = audioCodec ?: return
                val targetSamples = (targetTimeSec * sampleRate).toLong().coerceAtMost(totalAudioSamples)
                while (audioSamplesWritten < targetSamples) {
                    val inIdx = aCodec.dequeueInputBuffer(5_000L)
                    if (inIdx < 0) {
                        drainAudio(false)
                        break
                    }
                    val inputBuf = aCodec.getInputBuffer(inIdx) ?: break
                    inputBuf.clear()
                    val count = minOf(pcmChunkSamples.toLong(), totalAudioSamples - audioSamplesWritten).toInt()
                    val pcm = synthesizeMusicChunk(
                        mood = spec.musicMood,
                        startSample = audioSamplesWritten,
                        sampleCount = count,
                        sampleRate = sampleRate,
                        volume = spec.musicVolume,
                        totalSamples = totalAudioSamples
                    )
                    inputBuf.put(pcm)
                    val ptsUs = (audioSamplesWritten * 1_000_000L) / sampleRate
                    aCodec.queueInputBuffer(inIdx, 0, pcm.size, ptsUs, 0)
                    audioSamplesWritten += count
                    drainAudio(false)
                }
            }

            val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(175, 5, 10, 22)
                style = Paint.Style.FILL
            }
            val overlayBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(190, 12, 34, 84)
                style = Paint.Style.FILL
            }
            val overlayStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(200, 46, 124, 255)
                style = Paint.Style.STROKE
                strokeWidth = (width * 0.003f).coerceAtLeast(2f)
            }
            val subtitleTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = (height * 0.036f).coerceIn(18f, 44f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val overlayTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = (height * 0.044f).coerceIn(22f, 54f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val fadePaint = Paint()

            var globalFrame = 0

            for (sceneIndex in orderedReady.indices) {
                coroutineContext.ensureActive()
                val scene = orderedReady[sceneIndex]
                val sceneBitmap = DeviceVideoCapabilities.decodeSampledBitmapFromFile(
                    path = scene.localFramePath,
                    reqWidth = width,
                    reqHeight = height,
                    preferRgb565 = spec.lowRamMode
                ) ?: continue

                // Recycle older bitmap immediately to keep RAM low on Android 10 / 2GB devices
                prevBitmap?.recycle()
                prevBitmap = activeBitmap
                activeBitmap = sceneBitmap

                val sceneDurationSec = scene.effectiveDurationSeconds()
                val sceneFrames = (sceneDurationSec * fps).toInt().coerceAtLeast(fps)
                val transitionFrames = if (scene.transitionType == "NONE") 0 else (fps * 0.6f).toInt().coerceAtLeast(4)

                for (localFrame in 0 until sceneFrames) {
                    coroutineContext.ensureActive()
                    val t = localFrame.toFloat() / sceneFrames.toFloat().coerceAtLeast(1f)
                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        canvas.drawColor(Color.rgb(5, 9, 20))

                        val zoom = when (scene.transitionType) {
                            "ZOOM_IN" -> 1.0f + 0.14f * t
                            else -> 1.0f + 0.05f * t
                        }
                        val panX = when (scene.transitionType) {
                            "PAN_RIGHT" -> (t - 0.5f) * width * 0.08f
                            else -> 0f
                        }

                        if (prevBitmap != null && localFrame < transitionFrames && sceneIndex > 0) {
                            val blend = localFrame.toFloat() / transitionFrames.toFloat()
                            when (scene.transitionType) {
                                "SLIDE_LEFT" -> {
                                    val shift = blend * width
                                    drawBitmapCover(canvas, prevBitmap, width, height, 1.04f, -shift, 255, imagePaint)
                                    drawBitmapCover(canvas, activeBitmap, width, height, zoom, width - shift, 255, imagePaint)
                                }
                                "FADE_BLACK" -> {
                                    if (blend < 0.5f) {
                                        drawBitmapCover(canvas, prevBitmap, width, height, 1.04f, 0f, 255, imagePaint)
                                        fadePaint.color = Color.argb(((blend * 2f) * 255).toInt().coerceIn(0, 255), 5, 9, 20)
                                        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fadePaint)
                                    } else {
                                        drawBitmapCover(canvas, activeBitmap, width, height, zoom, panX, 255, imagePaint)
                                        fadePaint.color = Color.argb((((1f - blend) * 2f) * 255).toInt().coerceIn(0, 255), 5, 9, 20)
                                        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fadePaint)
                                    }
                                }
                                else -> { // CROSSFADE / ZOOM_IN / PAN_RIGHT
                                    drawBitmapCover(canvas, prevBitmap, width, height, 1.04f, 0f, 255, imagePaint)
                                    drawBitmapCover(canvas, activeBitmap, width, height, zoom, panX, (blend * 255).toInt().coerceIn(0, 255), imagePaint)
                                }
                            }
                        } else {
                            drawBitmapCover(canvas, activeBitmap, width, height, zoom, panX, 255, imagePaint)
                        }

                        // Custom Text Overlay (TOP / CENTER / BOTTOM)
                        val overlay = scene.overlayText.trim()
                        if (overlay.isNotEmpty()) {
                            drawTextOverlay(
                                canvas = canvas,
                                text = overlay,
                                position = scene.overlayPosition,
                                width = width,
                                height = height,
                                bgPaint = overlayBgPaint,
                                strokePaint = overlayStrokePaint,
                                textPaint = overlayTextPaint
                            )
                        }

                        // Burned-in Subtitles
                        if (spec.subtitlesEnabled) {
                            val caption = scene.subtitleText.ifBlank { scene.narrationText }.trim()
                            if (caption.isNotEmpty()) {
                                drawSubtitleBanner(canvas, caption, width, height, scrimPaint, subtitleTextPaint)
                            }
                        }
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }

                    drainVideo(false)
                    globalFrame++
                    val currentTimeSec = globalFrame.toDouble() / fps.toDouble()
                    if (withAudio) {
                        pumpAudioUpTo(currentTimeSec + 0.5)
                    }

                    if (globalFrame % 6 == 0 || globalFrame == totalVideoFrames) {
                        onProgress((globalFrame.toFloat() / totalVideoFrames.toFloat()).coerceIn(0f, 0.96f))
                    }
                }
            }

            // Finish audio stream cleanly
            if (withAudio && audioCodec != null) {
                pumpAudioUpTo(totalDurationSec.toDouble() + 1.0)
                val endIdx = audioCodec.dequeueInputBuffer(10_000L)
                if (endIdx >= 0) {
                    val ptsUs = (audioSamplesWritten * 1_000_000L) / sampleRate
                    audioCodec.queueInputBuffer(endIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
                drainAudio(true)
            }

            drainVideo(true)
            onProgress(1f)
            return Result.success(outputFile)
        } catch (e: Exception) {
            return Result.failure(e)
        } finally {
            prevBitmap?.recycle()
            activeBitmap?.recycle()
            runCatching { videoCodec?.stop(); videoCodec?.release() }
            runCatching { audioCodec?.stop(); audioCodec?.release() }
            runCatching {
                if (muxerStarted) muxer?.stop()
                muxer?.release()
            }
        }
    }

    /**
     * Synthesizes warm, musical 16-bit PCM chord progressions for the chosen mood so every
     * exported MP4 includes real embedded background audio with zero external asset bloat.
     */
    private fun synthesizeMusicChunk(
        mood: String,
        startSample: Long,
        sampleCount: Int,
        sampleRate: Int,
        volume: Float,
        totalSamples: Long
    ): ByteArray {
        val chords: Array<DoubleArray> = when (mood) {
            "LOFI" -> arrayOf(
                doubleArrayOf(261.63, 329.63, 392.00, 493.88), // Cmaj7
                doubleArrayOf(220.00, 261.63, 329.63, 392.00), // Am7
                doubleArrayOf(174.61, 220.00, 261.63, 329.63), // Fmaj7
                doubleArrayOf(196.00, 246.94, 293.66, 349.23)  // G7
            )
            "ELECTRONIC" -> arrayOf(
                doubleArrayOf(130.81, 261.63, 311.13, 392.00), // Cm
                doubleArrayOf(155.56, 233.08, 311.13, 392.00), // Eb
                doubleArrayOf(174.61, 261.63, 349.23, 415.30), // Fm
                doubleArrayOf(196.00, 246.94, 293.66, 392.00)  // G
            )
            "UPLIFTING" -> arrayOf(
                doubleArrayOf(261.63, 329.63, 392.00, 523.25), // C
                doubleArrayOf(196.00, 246.94, 293.66, 392.00), // G
                doubleArrayOf(220.00, 261.63, 329.63, 440.00), // Am
                doubleArrayOf(174.61, 220.00, 261.63, 349.23)  // F
            )
            else -> arrayOf( // CINEMATIC
                doubleArrayOf(146.83, 220.00, 293.66, 349.23), // Dm
                doubleArrayOf(116.54, 174.61, 233.08, 293.66), // Bb
                doubleArrayOf(130.81, 196.00, 261.63, 329.63), // C
                doubleArrayOf(110.00, 164.81, 220.00, 277.18)  // A
            )
        }

        val buf = ByteBuffer.allocate(sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        val chordDurationSec = if (mood == "ELECTRONIC") 2.0 else 3.5
        val gain = (volume.coerceIn(0f, 1f) * 0.24f)

        for (i in 0 until sampleCount) {
            val sampleIdx = startSample + i
            val t = sampleIdx.toDouble() / sampleRate.toDouble()
            val chordIdx = ((t / chordDurationSec).toInt()) % chords.size
            val chord = chords[chordIdx]
            val localPhase = (t % chordDurationSec) / chordDurationSec

            // Smooth fade-in/out per chord and overall track edges
            val chordEnv = when {
                localPhase < 0.08 -> localPhase / 0.08
                localPhase > 0.92 -> (1.0 - localPhase) / 0.08
                else -> 1.0
            }
            val edgeFade = when {
                sampleIdx < sampleRate -> sampleIdx.toDouble() / sampleRate.toDouble()
                totalSamples - sampleIdx < sampleRate -> ((totalSamples - sampleIdx).coerceAtLeast(0L)).toDouble() / sampleRate.toDouble()
                else -> 1.0
            }

            var mix = 0.0
            for (freq in chord) {
                mix += sin(2.0 * PI * freq * t)
            }
            mix /= chord.size.toDouble()

            if (mood == "ELECTRONIC") {
                val pulse = 0.65 + 0.35 * sin(2.0 * PI * 2.0 * t)
                mix *= pulse
            } else if (mood == "CINEMATIC") {
                mix = mix * 0.75 + 0.25 * sin(2.0 * PI * (chord[0] * 0.5) * t)
            }

            val sampleShort = (mix * chordEnv * edgeFade * gain * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            buf.putShort(sampleShort)
        }
        return buf.array()
    }

    fun writeSrtSubtitles(scenes: List<VideoScene>, srtFile: File) {
        val sb = StringBuilder()
        var currentSec = 0L
        scenes.sortedBy { it.sceneNumber }.forEachIndexed { idx, scene ->
            val start = formatSrtTime(currentSec)
            val dur = scene.effectiveDurationSeconds()
            val end = formatSrtTime(currentSec + dur)
            currentSec += dur
            sb.appendLine(idx + 1)
            sb.appendLine("$start --> $end")
            sb.appendLine(scene.subtitleText.ifBlank { scene.narrationText })
            sb.appendLine()
        }
        srtFile.writeText(sb.toString())
    }

    private fun formatSrtTime(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return String.format("%02d:%02d:%02d,000", h, m, s)
    }

    private fun drawBitmapCover(
        canvas: Canvas,
        bitmap: Bitmap,
        targetW: Int,
        targetH: Int,
        zoom: Float,
        panX: Float,
        alpha: Int,
        paint: Paint
    ) {
        paint.alpha = alpha
        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
        val baseScale = maxOf(targetW / bw, targetH / bh) * zoom
        val dx = (targetW - bw * baseScale) / 2f + panX
        val dy = (targetH - bh * baseScale) / 2f
        val matrix = Matrix().apply {
            postScale(baseScale, baseScale)
            postTranslate(dx, dy)
        }
        canvas.drawBitmap(bitmap, matrix, paint)
    }

    private fun drawTextOverlay(
        canvas: Canvas,
        text: String,
        position: String,
        width: Int,
        height: Int,
        bgPaint: Paint,
        strokePaint: Paint,
        textPaint: TextPaint
    ) {
        val horizontalMargin = (width * 0.12f).toInt()
        val maxTextWidth = (width - horizontalMargin * 2).coerceAtLeast(120)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .build()

        val padV = 16f
        val padH = 26f
        val boxHeight = layout.height + padV * 2
        val boxTop = when (position) {
            "CENTER" -> (height - boxHeight) / 2f
            "BOTTOM" -> height * 0.72f - boxHeight
            else -> height * 0.08f
        }.coerceIn(24f, (height - boxHeight - 24f).coerceAtLeast(24f))

        val rect = RectF(
            horizontalMargin - padH,
            boxTop,
            width - horizontalMargin + padH,
            boxTop + boxHeight
        )
        canvas.drawRoundRect(rect, 22f, 22f, bgPaint)
        canvas.drawRoundRect(rect, 22f, 22f, strokePaint)

        canvas.save()
        canvas.translate(horizontalMargin.toFloat(), boxTop + padV)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawSubtitleBanner(
        canvas: Canvas,
        text: String,
        width: Int,
        height: Int,
        boxPaint: Paint,
        textPaint: TextPaint
    ) {
        val horizontalMargin = (width * 0.08f).toInt()
        val maxTextWidth = (width - horizontalMargin * 2).coerceAtLeast(120)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(3)
            .build()

        val paddingV = 14f
        val paddingH = 20f
        val boxBottom = height * 0.94f
        val boxTop = (boxBottom - layout.height - paddingV * 2).coerceAtLeast(height * 0.66f)
        val rect = RectF(
            horizontalMargin - paddingH,
            boxTop,
            width - horizontalMargin + paddingH,
            boxBottom
        )
        canvas.drawRoundRect(rect, 18f, 18f, boxPaint)

        canvas.save()
        canvas.translate(horizontalMargin.toFloat(), boxTop + paddingV)
        layout.draw(canvas)
        canvas.restore()
    }
}
