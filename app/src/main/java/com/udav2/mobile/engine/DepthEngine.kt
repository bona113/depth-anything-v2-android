package com.udav2.mobile.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.udav2.mobile.model.DepthResult
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.roundToInt

class DepthEngine(private val context: Context) {

    companion object {
        private const val MODEL_ASSET_PATH = "models/depth_anything_v2_vits_q8.onnx"
        private const val MODEL_FILE_NAME = "depth_anything_v2_vits_q8.onnx"
        private const val PATCH_MULTIPLE = 14

        private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)
    }

    private val lock = Any()
    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var inputName: String = "pixel_values"

    fun ensureLoaded() {
        if (ortSession != null) return
        synchronized(lock) {
            if (ortSession != null) return
            val modelFile = extractModelIfNeeded()
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
                setIntraOpNumThreads(cores.coerceAtMost(4))
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val session = env.createSession(modelFile.absolutePath, opts)
            inputName = session.inputNames.firstOrNull() ?: "pixel_values"
            ortEnv = env
            ortSession = session
        }
    }

    private fun extractModelIfNeeded(): File {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val target = File(dir, MODEL_FILE_NAME)
        val assetSize = try {
            context.assets.openFd(MODEL_ASSET_PATH).use { it.length }
        } catch (_: Exception) {
            -1L
        }
        if (target.exists() && target.length() > 1_000_000L && (assetSize <= 0L || target.length() == assetSize)) {
            return target
        }
        val tmp = File(dir, "$MODEL_FILE_NAME.tmp")
        context.assets.open(MODEL_ASSET_PATH).use { input ->
            tmp.outputStream().use { output ->
                input.copyTo(output, bufferSize = 65536)
            }
        }
        if (target.exists()) target.delete()
        tmp.renameTo(target)
        return target
    }

    fun estimateDepth(
        bitmap: Bitmap,
        targetSize: Int = 518,
        overrideMin: Float? = null,
        overrideMax: Float? = null
    ): DepthResult {
        ensureLoaded()
        val env = ortEnv!!
        val session = ortSession!!

        val t0 = SystemClock.elapsedRealtime()
        val origW = bitmap.width
        val origH = bitmap.height

        // Preserve aspect ratio, cap longest edge at targetSize, round both edges to multiples of 14
        val scale = targetSize.toFloat() / max(origW, origH).toFloat()
        val inW = max(PATCH_MULTIPLE, ((origW * scale) / PATCH_MULTIPLE).roundToInt() * PATCH_MULTIPLE)
        val inH = max(PATCH_MULTIPLE, ((origH * scale) / PATCH_MULTIPLE).roundToInt() * PATCH_MULTIPLE)

        val resized = if (origW == inW && origH == inH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, inW, inH, true)
        }

        val pixelCount = inW * inH
        val pixels = IntArray(pixelCount)
        resized.getPixels(pixels, 0, inW, 0, 0, inW, inH)
        if (resized !== bitmap) resized.recycle()

        val floatArray = FloatArray(3 * pixelCount)
        val inv255 = 1f / 255f
        val meanR = MEAN[0]; val meanG = MEAN[1]; val meanB = MEAN[2]
        val invStdR = 1f / STD[0]; val invStdG = 1f / STD[1]; val invStdB = 1f / STD[2]
        val gOffset = pixelCount
        val bOffset = pixelCount * 2

        for (i in 0 until pixelCount) {
            val px = pixels[i]
            val r = ((px ushr 16) and 0xFF) * inv255
            val g = ((px ushr 8) and 0xFF) * inv255
            val b = (px and 0xFF) * inv255
            floatArray[i] = (r - meanR) * invStdR
            floatArray[gOffset + i] = (g - meanG) * invStdG
            floatArray[bOffset + i] = (b - meanB) * invStdB
        }

        val shape = longArrayOf(1L, 3L, inH.toLong(), inW.toLong())
        val rawOutput: FloatArray
        val outH: Int
        val outW: Int

        OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArray), shape).use { inputTensor ->
            synchronized(lock) {
                session.run(mapOf(inputName to inputTensor)).use { results ->
                    val outTensor = results[0] as OnnxTensor
                    val outShape = outTensor.info.shape
                    outH = outShape[outShape.size - 2].toInt()
                    outW = outShape[outShape.size - 1].toInt()
                    val buf = outTensor.floatBuffer
                    rawOutput = FloatArray(outW * outH)
                    buf.get(rawOutput)
                }
            }
        }

        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in rawOutput) {
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }

        val normMin = overrideMin ?: minVal
        val normMax = overrideMax ?: maxVal
        val range = (normMax - normMin).takeIf { it > 1e-6f } ?: 1f

        val normalized = FloatArray(rawOutput.size)
        for (i in rawOutput.indices) {
            normalized[i] = ((rawOutput[i] - normMin) / range).coerceIn(0f, 1f)
        }

        val elapsed = SystemClock.elapsedRealtime() - t0
        return DepthResult(
            normalizedDepth = normalized,
            depthWidth = outW,
            depthHeight = outH,
            origWidth = origW,
            origHeight = origH,
            rawMin = minVal,
            rawMax = maxVal,
            inferenceTimeMs = elapsed
        )
    }

    fun close() {
        synchronized(lock) {
            ortSession?.close()
            ortSession = null
        }
    }
}
