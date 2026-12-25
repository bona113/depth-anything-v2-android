package com.udav2.mobile.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.SystemClock
import com.udav2.mobile.model.VideoLayoutMode
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VideoOutputResult(
    val galleryUri: Uri,
    val displayName: String,
    val firstOriginal: Bitmap?,
    val firstDepth: Bitmap?,
    val processedFrames: Int
)

class VideoDepthProcessor(
    private val context: Context,
    private val depthEngine: DepthEngine,
    private val colormapRegistry: ColormapRegistry
) {

    suspend fun processVideo(
        videoUri: Uri,
        colormapIndex: Int,
        colormapName: String,
        layoutMode: VideoLayoutMode,
        targetFps: Int,
        inferenceSize: Int,
        invertDepth: Boolean,
        temporalSmoothing: Boolean,
        onProgress: (frameIndex: Int, totalFrames: Int, fps: Float, preview: Bitmap?, firstOrig: Bitmap?, firstDepth: Bitmap?) -> Unit
    ): VideoOutputResult {
        depthEngine.ensureLoaded()

        val retriever = MediaMetadataRetriever()
        val tempMp4 = File(context.cacheDir, "exports/udav2_video_${System.currentTimeMillis()}.mp4").apply {
            parentFile?.mkdirs()
        }

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        var firstOrigCopy: Bitmap? = null
        var firstDepthCopy: Bitmap? = null

        try {
            retriever.setDataSource(context, videoUri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: throw IllegalArgumentException("Could not read video duration")
            val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 640
            val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 360
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0

            val srcW = if (rotation == 90 || rotation == 270) rawHeight else rawWidth
            val srcH = if (rotation == 90 || rotation == 270) rawWidth else rawHeight

            // Keep single-panel height <= 720p and ensure even dimensions for H.264 compatibility
            val maxSingleEdge = if (layoutMode == VideoLayoutMode.COMBINED) 540 else 720
            val scale = minOf(1f, maxSingleEdge.toFloat() / maxOf(srcW, srcH).toFloat())
            val panelW = makeEven((srcW * scale).toInt().coerceAtLeast(128))
            val panelH = makeEven((srcH * scale).toInt().coerceAtLeast(128))
            val marginW = if (layoutMode == VideoLayoutMode.COMBINED) 12 else 0
            val outW = makeEven(if (layoutMode == VideoLayoutMode.COMBINED) panelW * 2 + marginW else panelW)
            val outH = panelH

            val clampedFps = targetFps.coerceIn(5, 30)
            val frameDurationUs = 1_000_000L / clampedFps
            val totalFrames = ((durationMs / 1000.0) * clampedFps).toInt().coerceAtLeast(1)

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                val bitRate = (outW * outH * clampedFps * 0.14).toInt().coerceIn(1_200_000, 12_000_000)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, clampedFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                }
            }

            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder = codec
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = codec.createInputSurface()
            codec.start()

            val mp4Muxer = MediaMuxer(tempMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mp4Muxer

            val bufferInfo = MediaCodec.BufferInfo()
            var encodedFrameCount = 0

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    codec.signalEndOfInputStream()
                }
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 2_000L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                trackIndex = mp4Muxer.addTrack(codec.outputFormat)
                                mp4Muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                if (!isConfig && muxerStarted) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    // Assign deterministic FPS-locked timestamps independent of AI latency
                                    bufferInfo.presentationTimeUs = encodedFrameCount * frameDurationUs
                                    mp4Muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                                    encodedFrameCount++
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val dividerPaint = Paint().apply { color = Color.WHITE }
            val startWallMs = SystemClock.elapsedRealtime()

            var emaMin: Float? = null
            var emaMax: Float? = null
            val emaAlpha = 0.25f

            for (frameIdx in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()

                val timeUs = (frameIdx * frameDurationUs).coerceAtMost((durationMs * 1000L - 1000L).coerceAtLeast(0L))
                val rawFrame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: continue

                val depth = depthEngine.estimateDepth(
                    bitmap = rawFrame,
                    targetSize = inferenceSize,
                    overrideMin = if (temporalSmoothing) emaMin else null,
                    overrideMax = if (temporalSmoothing) emaMax else null
                )

                if (temporalSmoothing) {
                    emaMin = if (emaMin == null) depth.rawMin else emaMin!! * (1f - emaAlpha) + depth.rawMin * emaAlpha
                    emaMax = if (emaMax == null) depth.rawMax else emaMax!! * (1f - emaAlpha) + depth.rawMax * emaAlpha
                }

                val isGray = layoutMode == VideoLayoutMode.GRAYSCALE
                val depthBmp = colormapRegistry.renderDepthBitmap(
                    depth = depth,
                    colormapIndex = colormapIndex,
                    invert = invertDepth,
                    grayscaleOnly = isGray,
                    outWidth = panelW,
                    outHeight = panelH
                )

                if (frameIdx == 0) {
                    firstOrigCopy = Bitmap.createScaledBitmap(rawFrame, panelW, panelH, true)
                    firstDepthCopy = depthBmp.copy(Bitmap.Config.ARGB_8888, false)
                }

                // Draw frame onto encoder input Surface
                val canvas: Canvas = inputSurface.lockCanvas(null)
                try {
                    canvas.drawColor(Color.BLACK)
                    when (layoutMode) {
                        VideoLayoutMode.COMBINED -> {
                            canvas.drawBitmap(rawFrame, null, Rect(0, 0, panelW, panelH), paint)
                            canvas.drawRect(panelW.toFloat(), 0f, (panelW + marginW).toFloat(), panelH.toFloat(), dividerPaint)
                            canvas.drawBitmap(depthBmp, null, Rect(panelW + marginW, 0, panelW * 2 + marginW, panelH), paint)
                        }
                        VideoLayoutMode.COLORIZED, VideoLayoutMode.GRAYSCALE -> {
                            canvas.drawBitmap(depthBmp, null, Rect(0, 0, outW, outH), paint)
                        }
                    }
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                drainEncoder(false)

                val elapsedSec = ((SystemClock.elapsedRealtime() - startWallMs) / 1000f).coerceAtLeast(0.01f)
                val procFps = (frameIdx + 1) / elapsedSec

                // Emit lightweight preview every frame (copy so UI can display safely while we recycle)
                val previewCopy = depthBmp.copy(Bitmap.Config.ARGB_8888, false)
                onProgress(frameIdx + 1, totalFrames, procFps, previewCopy, firstOrigCopy, firstDepthCopy)

                rawFrame.recycle()
                depthBmp.recycle()
            }

            drainEncoder(true)
            inputSurface.release()
            codec.stop()
            codec.release()
            encoder = null
            if (muxerStarted) {
                mp4Muxer.stop()
            }
            mp4Muxer.release()
            muxer = null

            val baseName = MediaExporter.getDisplayName(context, videoUri)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val modeTag = when (layoutMode) {
                VideoLayoutMode.COMBINED -> "combined_$colormapName"
                VideoLayoutMode.COLORIZED -> "depth_$colormapName"
                VideoLayoutMode.GRAYSCALE -> "depth_grayscale"
            }
            val displayName = "${baseName}_${modeTag}_${stamp}.mp4"
            val galleryUri = MediaExporter.saveMp4ToGallery(context, tempMp4, displayName)

            return VideoOutputResult(
                galleryUri = galleryUri,
                displayName = displayName,
                firstOriginal = firstOrigCopy,
                firstDepth = firstDepthCopy,
                processedFrames = encodedFrameCount
            )
        } finally {
            try { retriever.release() } catch (_: Exception) {}
            try { encoder?.stop() } catch (_: Exception) {}
            try { encoder?.release() } catch (_: Exception) {}
            try { if (muxerStarted) muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            if (tempMp4.exists()) tempMp4.delete()
        }
    }

    private fun makeEven(v: Int): Int = if (v % 2 == 0) v else v + 1
}
