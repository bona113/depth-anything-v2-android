package com.udav2.mobile.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.udav2.mobile.model.DepthModelVariant
import com.udav2.mobile.model.DepthResult
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

class DepthEngine(private val context: Context) {

    companion object {
        private const val PATCH_MULTIPLE = 14
        private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)
    }

    val modelManager = ModelManager(context)

    private val lock = Any()
    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var inputName: String = "pixel_values"
    private var loadedVariant: DepthModelVariant? = null

    fun currentVariant(): DepthModelVariant = loadedVariant ?: DepthModelVariant.VITS_Q8

    fun ensureLoaded(variant: DepthModelVariant = loadedVariant ?: DepthModelVariant.VITS_Q8) {
        if (ortSession != null && loadedVariant == variant) return
        synchronized(lock) {
            if (ortSession != null && loadedVariant == variant) return
            val modelFile = if (variant.isBundled) {
                modelManager.ensureBundledExtracted()
            } else {
                val f = modelManager.getModelFile(variant)
                if (!modelManager.isInstalled(variant)) {
                    throw IllegalStateException("${variant.displayName} is not downloaded yet")
                }
                f
            }

            ortSession?.close()
            ortSession = null

            val env = ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }
            val opts = OrtSession.SessionOptions().apply {
                val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
                setIntraOpNumThreads(cores.coerceAtMost(4))
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val session = env.createSession(modelFile.absolutePath, opts)
            inputName = session.inputNames.firstOrNull() ?: "pixel_values"
            ortSession = session
            loadedVariant = variant
        }
    }

    fun estimateDepth(
        bitmap: Bitmap,
        targetSize: Int = 518,
        overrideMin: Float? = null,
        overrideMax: Float? = null,
        hdTiledFusion: Boolean = false,
        onStageProgress: ((String) -> Unit)? = null
    ): DepthResult {
        ensureLoaded()
        val t0 = SystemClock.elapsedRealtime()
        val origW = bitmap.width
        val origH = bitmap.height

        onStageProgress?.invoke("Running global depth pass...")
        val global = runSinglePass(bitmap, targetSize)

        if (!hdTiledFusion) {
            val (norm, minVal, maxVal) = normalizeDepth(global.raw, overrideMin, overrideMax)
            return DepthResult(
                normalizedDepth = norm,
                depthWidth = global.width,
                depthHeight = global.height,
                origWidth = origW,
                origHeight = origH,
                rawMin = minVal,
                rawMax = maxVal,
                inferenceTimeMs = SystemClock.elapsedRealtime() - t0,
                modelLabel = currentVariant().displayName,
                usedHdFusion = false
            )
        }

        // --- Multi-Scale 2x2 Overlapping Tiled HD Fusion (VistaSculpt-level detail) ---
        // Output canvas is ~1.8x the global pass (capped at 960px on longest edge for crisp CNC detail)
        val hdScale = minOf(960f / max(origW, origH).toFloat(), 1f)
        val hdW = (origW * hdScale).roundToInt().coerceAtLeast(global.width)
        val hdH = (origH * hdScale).roundToInt().coerceAtLeast(global.height)

        // Upsample global pass to HD canvas as the macro structural reference
        val globalHd = bilinearResize(global.raw, global.width, global.height, hdW, hdH)
        val accum = FloatArray(hdW * hdH)
        val weightSum = FloatArray(hdW * hdH)

        // Add subtle base weight from global pass so structure stays rock-solid
        for (i in accum.indices) {
            accum[i] = globalHd[i] * 0.20f
            weightSum[i] = 0.20f
        }

        // 2x2 overlapping tiles covering 60% of width & height each (20% overlap seam)
        val tileFrac = 0.60f
        val xStarts = floatArrayOf(0f, 1f - tileFrac)
        val yStarts = floatArrayOf(0f, 1f - tileFrac)
        val tileInferSize = minOf(targetSize, 420)

        var tileIdx = 0
        for (ty in 0..1) {
            for (tx in 0..1) {
                tileIdx++
                onStageProgress?.invoke("HD Fusion detail tile $tileIdx / 4...")

                val sx = (xStarts[tx] * origW).roundToInt().coerceIn(0, origW - 1)
                val sy = (yStarts[ty] * origH).roundToInt().coerceIn(0, origH - 1)
                val sw = (tileFrac * origW).roundToInt().coerceAtMost(origW - sx).coerceAtLeast(16)
                val sh = (tileFrac * origH).roundToInt().coerceAtMost(origH - sy).coerceAtLeast(16)

                val crop = Bitmap.createBitmap(bitmap, sx, sy, sw, sh)
                val tilePass = runSinglePass(crop, tileInferSize)
                crop.recycle()

                // Destination rectangle on HD canvas
                val dx0 = (sx.toFloat() / origW * hdW).roundToInt().coerceIn(0, hdW - 1)
                val dy0 = (sy.toFloat() / origH * hdH).roundToInt().coerceIn(0, hdH - 1)
                val dw = (sw.toFloat() / origW * hdW).roundToInt().coerceAtMost(hdW - dx0).coerceAtLeast(1)
                val dh = (sh.toFloat() / origH * hdH).roundToInt().coerceAtMost(hdH - dy0).coerceAtLeast(1)

                val tileHd = bilinearResize(tilePass.raw, tilePass.width, tilePass.height, dw, dh)

                // Least-squares affine alignment: a * tile + b ~= globalHd over this tile region
                var sumT = 0.0; var sumG = 0.0; var sumTT = 0.0; var sumTG = 0.0
                val n = (dw * dh).toDouble()
                for (y in 0 until dh) {
                    val gRow = (dy0 + y) * hdW + dx0
                    val tRow = y * dw
                    for (x in 0 until dw) {
                        val tv = tileHd[tRow + x].toDouble()
                        val gv = globalHd[gRow + x].toDouble()
                        sumT += tv
                        sumG += gv
                        sumTT += tv * tv
                        sumTG += tv * gv
                    }
                }
                val denom = (n * sumTT - sumT * sumT)
                val a = if (kotlin.math.abs(denom) > 1e-6) {
                    ((n * sumTG - sumT * sumG) / denom).toFloat().coerceIn(0.25f, 4.0f)
                } else 1f
                val b = ((sumG - a * sumT) / n).toFloat()

                // Raised-cosine feather window so seams are 100% invisible
                for (y in 0 until dh) {
                    val wy = featherWeight(y, dh, isStartEdge = (ty == 0), isEndEdge = (ty == 1))
                    val gRow = (dy0 + y) * hdW + dx0
                    val tRow = y * dw
                    for (x in 0 until dw) {
                        val wx = featherWeight(x, dw, isStartEdge = (tx == 0), isEndEdge = (tx == 1))
                        val w = wx * wy
                        val aligned = a * tileHd[tRow + x] + b
                        accum[gRow + x] += aligned * w
                        weightSum[gRow + x] += w
                    }
                }
            }
        }

        val fused = FloatArray(hdW * hdH) { i -> accum[i] / weightSum[i].coerceAtLeast(1e-6f) }
        val (norm, minVal, maxVal) = normalizeDepth(fused, overrideMin, overrideMax)

        return DepthResult(
            normalizedDepth = norm,
            depthWidth = hdW,
            depthHeight = hdH,
            origWidth = origW,
            origHeight = origH,
            rawMin = minVal,
            rawMax = maxVal,
            inferenceTimeMs = SystemClock.elapsedRealtime() - t0,
            modelLabel = "${currentVariant().displayName} HD",
            usedHdFusion = true
        )
    }

    private fun featherWeight(pos: Int, len: Int, isStartEdge: Boolean, isEndEdge: Boolean): Float {
        val margin = (len * 0.22f).coerceAtLeast(1f)
        var w = 1f
        if (!isStartEdge && pos < margin) {
            val t = pos / margin
            w *= (0.5f - 0.5f * cos(t * PI)).toFloat()
        }
        val distEnd = (len - 1) - pos
        if (!isEndEdge && distEnd < margin) {
            val t = distEnd / margin
            w *= (0.5f - 0.5f * cos(t * PI)).toFloat()
        }
        return w.coerceIn(0.01f, 1f)
    }

    private data class RawPass(val raw: FloatArray, val width: Int, val height: Int)

    private fun runSinglePass(bitmap: Bitmap, targetSize: Int): RawPass {
        val env = ortEnv!!
        val session = ortSession!!
        val origW = bitmap.width
        val origH = bitmap.height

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
        return RawPass(rawOutput, outW, outH)
    }

    private fun normalizeDepth(
        raw: FloatArray,
        overrideMin: Float?,
        overrideMax: Float?
    ): Triple<FloatArray, Float, Float> {
        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in raw) {
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }
        val normMin = overrideMin ?: minVal
        val normMax = overrideMax ?: maxVal
        val range = (normMax - normMin).takeIf { it > 1e-6f } ?: 1f
        val normalized = FloatArray(raw.size) { i ->
            ((raw[i] - normMin) / range).coerceIn(0f, 1f)
        }
        return Triple(normalized, minVal, maxVal)
    }

    private fun bilinearResize(
        src: FloatArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int
    ): FloatArray {
        if (srcW == dstW && srcH == dstH) return src.copyOf()
        val dst = FloatArray(dstW * dstH)
        val scaleX = if (dstW > 1) (srcW - 1).toFloat() / (dstW - 1) else 0f
        val scaleY = if (dstH > 1) (srcH - 1).toFloat() / (dstH - 1) else 0f
        for (y in 0 until dstH) {
            val sy = y * scaleY
            val y0 = sy.toInt().coerceIn(0, srcH - 1)
            val y1 = (y0 + 1).coerceAtMost(srcH - 1)
            val fy = sy - y0
            val r0 = y0 * srcW
            val r1 = y1 * srcW
            val dstRow = y * dstW
            for (x in 0 until dstW) {
                val sx = x * scaleX
                val x0 = sx.toInt().coerceIn(0, srcW - 1)
                val x1 = (x0 + 1).coerceAtMost(srcW - 1)
                val fx = sx - x0
                val top = src[r0 + x0] + (src[r0 + x1] - src[r0 + x0]) * fx
                val bot = src[r1 + x0] + (src[r1 + x1] - src[r1 + x0]) * fx
                dst[dstRow + x] = top + (bot - top) * fy
            }
        }
        return dst
    }

    fun close() {
        synchronized(lock) {
            ortSession?.close()
            ortSession = null
            loadedVariant = null
        }
    }
}
