package com.udav2.mobile.engine

import android.graphics.Bitmap
import com.udav2.mobile.model.AutoCleanPreset
import com.udav2.mobile.model.ReliefSettings
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

data class AutoCleanPrecompute(
    val width: Int,
    val height: Int,
    val guideLuma: FloatArray,        // [0..1] crisp photo luminance at depth resolution
    val fineDetail: FloatArray,       // shadow-safe fine carving detail (r=2)
    val medDetail: FloatArray,        // shadow-safe medium relief detail (r=6)
    val textureEnergy: FloatArray     // [0..1] local gradient/texture mask (0 on flat skin/wall, 1 on carvings)
)

/**
 * AI-guided automatic CNC relief detail & cleanup engine:
 *  1. 3x3 median despeckle (removes 1px AI pinholes & spikes that chatter CNC bits)
 *  2. Robust percentile winsorization (prevents 1% outlier spikes from squashing Z-height)
 *  3. O(N) RGB-Guided Filter (He et al.) — snaps blurred AI depth silhouettes razor-sharp
 *     onto exact RGB edges while smoothing noisy flat plains
 *  4. Adaptive dual-scale detail synthesis (injects sharp carving detail ONLY where real
 *     texture exists, keeping smooth cheeks/backgrounds silky & suppressing shadow craters)
 *  5. Automatic Otsu histogram background analyzer for recommended Z-Limit & relief curve
 */
object AutoReliefEnhancer {

    fun precomputeFromPhoto(originalBitmap: Bitmap, w: Int, h: Int): AutoCleanPrecompute {
        val scaled = if (originalBitmap.width == w && originalBitmap.height == h) {
            originalBitmap
        } else {
            Bitmap.createScaledBitmap(originalBitmap, w, h, true)
        }
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== originalBitmap) scaled.recycle()

        val luma = FloatArray(w * h)
        for (i in pixels.indices) {
            val px = pixels[i]
            val r = ((px ushr 16) and 0xFF) / 255f
            val g = ((px ushr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }
        return precomputeFromLuma(luma, w, h)
    }

    fun precomputeFromLuma(luma: FloatArray, w: Int, h: Int): AutoCleanPrecompute {
        val n = w * h
        val blurSmall = boxBlur(luma, w, h, radius = 2)
        val blurMed = boxBlur(luma, w, h, radius = 6)

        val fineDetail = FloatArray(n)
        val medDetail = FloatArray(n)
        for (i in 0 until n) {
            // Asymmetric shadow suppression: dark inks/pupils are attenuated 50% more than bright highlights
            // so eyes & dark shadows don't carve deep craters in wood/stone.
            val hpFine = luma[i] - blurSmall[i]
            val hpMed = blurSmall[i] - blurMed[i]
            val fScaled = if (hpFine < 0f) hpFine * 3.0 else hpFine * 5.2
            val mScaled = if (hpMed < 0f) hpMed * 2.4 else hpMed * 4.2
            fineDetail[i] = tanh(fScaled).toFloat()
            medDetail[i] = tanh(mScaled).toFloat()
        }

        // Sobel gradient magnitude -> smoothed texture energy mask [0..1]
        val grad = FloatArray(n)
        for (y in 0 until h) {
            val ym = max(0, y - 1) * w
            val y0 = y * w
            val yp = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val xm = max(0, x - 1)
                val xp = min(w - 1, x + 1)
                val gx = -luma[ym + xm] + luma[ym + xp] - 2f * luma[y0 + xm] + 2f * luma[y0 + xp] - luma[yp + xm] + luma[yp + xp]
                val gy = -luma[ym + xm] - 2f * luma[ym + x] - luma[ym + xp] + luma[yp + xm] + 2f * luma[yp + x] + luma[yp + xp]
                grad[y0 + x] = (sqrt(gx * gx + gy * gy) * 2.2f).coerceIn(0f, 1f)
            }
        }
        val energy = boxBlur(grad, w, h, radius = 3)
        for (i in 0 until n) {
            energy[i] = smoothstep(0.06f, 0.34f, energy[i])
        }

        return AutoCleanPrecompute(
            width = w,
            height = h,
            guideLuma = luma,
            fineDetail = fineDetail,
            medDetail = medDetail,
            textureEnergy = energy
        )
    }

    /**
     * Runs the full AI Auto Detail & Clean enhancement on a normalized depth buffer [0..1].
     */
    fun enhanceDepth(
        srcDepth: FloatArray,
        w: Int,
        h: Int,
        pre: AutoCleanPrecompute?,
        preset: AutoCleanPreset
    ): FloatArray {
        val n = w * h
        require(srcDepth.size == n)

        // 1. 3x3 median despeckle to remove 1px AI pinholes & chatter spikes
        var buf = median3x3(srcDepth, w, h)

        // 2. Robust percentile winsorization (trim bottom 1.5% and top 0.8% outliers)
        buf = percentileNormalize(buf, lowFrac = 0.015f, highFrac = 0.992f)

        // 3. O(N) RGB-Guided Filter: snaps blurred depth silhouettes cleanly to RGB edges
        if (pre != null && pre.width == w && pre.height == h) {
            val (radius, eps) = when (preset) {
                AutoCleanPreset.BALANCED -> 6 to 0.0025f
                AutoCleanPreset.PORTRAIT -> 9 to 0.0045f
                AutoCleanPreset.CARVING -> 4 to 0.0012f
            }
            val guided = guidedFilter(guide = pre.guideLuma, input = buf, w = w, h = h, radius = radius, eps = eps)
            val guidedBlend = when (preset) {
                AutoCleanPreset.BALANCED -> 0.82f
                AutoCleanPreset.PORTRAIT -> 0.90f
                AutoCleanPreset.CARVING -> 0.78f
            }
            for (i in 0 until n) {
                buf[i] = (buf[i] * (1f - guidedBlend) + guided[i] * guidedBlend).coerceIn(0f, 1f)
            }

            // 4. Adaptive Dual-Scale Detail Injection (focused on textured foreground, zero background grain)
            val (fineAmp, medAmp) = when (preset) {
                AutoCleanPreset.BALANCED -> 0.065f to 0.045f
                AutoCleanPreset.PORTRAIT -> 0.040f to 0.030f
                AutoCleanPreset.CARVING -> 0.095f to 0.065f
            }
            for (i in 0 until n) {
                val fgMask = smoothstep(0.04f, 0.20f, buf[i])
                val texMask = pre.textureEnergy[i]
                // Portraits keep smooth areas clean (rely strictly on textureEnergy);
                // Intricate carvings also get subtle relief lift across mid-tones.
                val weight = if (preset == AutoCleanPreset.CARVING) {
                    fgMask * (0.30f + 0.70f * texMask)
                } else {
                    fgMask * texMask
                }
                val delta = (pre.fineDetail[i] * fineAmp + pre.medDetail[i] * medAmp) * weight
                buf[i] = (buf[i] + delta).coerceIn(0f, 1f)
            }
        }

        // Final clean range normalization so relief uses 100% of available CNC Z-height
        return percentileNormalize(buf, lowFrac = 0.005f, highFrac = 0.997f)
    }

    /**
     * Analyzes the depth histogram (Otsu variance maximization) to recommend an automatic
     * CNC Z-Limit background cut and preset-tailored ReliefSettings.
     */
    fun computeRecommendedSettings(
        rawDepth: FloatArray,
        current: ReliefSettings,
        preset: AutoCleanPreset
    ): ReliefSettings {
        val autoZLimit = estimateBackgroundZLimit(rawDepth)
        return when (preset) {
            AutoCleanPreset.BALANCED -> current.copy(
                autoCleanEnabled = true,
                autoCleanPreset = preset,
                zLimit = autoZLimit,
                smoothStrength = 0.22f,
                fineDetail = 0.42f,
                gamma = 0.92f,
                contrast = 1.12f
            )
            AutoCleanPreset.PORTRAIT -> current.copy(
                autoCleanEnabled = true,
                autoCleanPreset = preset,
                zLimit = (autoZLimit * 1.15f).coerceIn(0.08f, 0.50f),
                smoothStrength = 0.38f,
                fineDetail = 0.26f,
                gamma = 0.85f,
                contrast = 1.08f
            )
            AutoCleanPreset.CARVING -> current.copy(
                autoCleanEnabled = true,
                autoCleanPreset = preset,
                zLimit = (autoZLimit * 0.85f).coerceIn(0.0f, 0.42f),
                smoothStrength = 0.12f,
                fineDetail = 0.68f,
                gamma = 0.96f,
                contrast = 1.24f
            )
        }
    }

    /**
     * Uses Otsu's between-class variance on a 256-bin depth histogram to detect whether
     * the image has a separable background floor, returning a safe Z-Limit in [0.0, 0.45].
     */
    fun estimateBackgroundZLimit(depth: FloatArray): Float {
        if (depth.isEmpty()) return 0.12f
        val hist = IntArray(256)
        for (v in depth) {
            val b = (v * 255f).toInt().coerceIn(0, 255)
            hist[b]++
        }
        val total = depth.size.toDouble()
        var sumAll = 0.0
        for (i in 0 until 256) sumAll += i * hist[i]

        var sumB = 0.0
        var wB = 0.0
        var bestVar = -1.0
        var bestThresh = 0

        for (t in 0 until 256) {
            wB += hist[t]
            if (wB <= 0.0) continue
            val wF = total - wB
            if (wF <= 0.0) break
            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val diff = mB - mF
            val betweenVar = wB * wF * diff * diff
            if (betweenVar > bestVar) {
                bestVar = betweenVar
                bestThresh = t
            }
        }

        // Only cut up to a safe fraction below the Otsu split so foreground edges are never clipped
        val otsuNorm = bestThresh / 255f
        val bgShare = hist.take(bestThresh + 1).sum().toFloat() / depth.size.toFloat()
        return if (bgShare in 0.10f..0.78f && otsuNorm > 0.10f) {
            (otsuNorm * 0.62f).coerceIn(0.06f, 0.44f)
        } else {
            0.08f
        }
    }

    /**
     * Exact O(N) Guided Image Filter (He, Sun, Tang — ECCV 2010 / TPAMI 2013).
     * Linearly fits output q = a * I + b in each local window of radius [radius], transferring
     * crisp edges from [guide] (photo luminance) onto [input] (AI depth map).
     */
    fun guidedFilter(
        guide: FloatArray,
        input: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        eps: Float
    ): FloatArray {
        val n = w * h
        val meanI = boxBlur(guide, w, h, radius)
        val meanP = boxBlur(input, w, h, radius)

        val ii = FloatArray(n) { i -> guide[i] * guide[i] }
        val ip = FloatArray(n) { i -> guide[i] * input[i] }
        val corrI = boxBlur(ii, w, h, radius)
        val corrIP = boxBlur(ip, w, h, radius)

        val a = FloatArray(n)
        val b = FloatArray(n)
        for (i in 0 until n) {
            val varI = (corrI[i] - meanI[i] * meanI[i]).coerceAtLeast(0f)
            val covIP = corrIP[i] - meanI[i] * meanP[i]
            val ai = covIP / (varI + eps)
            a[i] = ai
            b[i] = meanP[i] - ai * meanI[i]
        }

        val meanA = boxBlur(a, w, h, radius)
        val meanB = boxBlur(b, w, h, radius)
        return FloatArray(n) { i -> (meanA[i] * guide[i] + meanB[i]).coerceIn(0f, 1f) }
    }

    fun median3x3(src: FloatArray, w: Int, h: Int): FloatArray {
        val dst = FloatArray(src.size)
        val win = FloatArray(9)
        for (y in 0 until h) {
            val ym = max(0, y - 1) * w
            val y0 = y * w
            val yp = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val xm = max(0, x - 1)
                val xp = min(w - 1, x + 1)
                win[0] = src[ym + xm]; win[1] = src[ym + x]; win[2] = src[ym + xp]
                win[3] = src[y0 + xm]; win[4] = src[y0 + x]; win[5] = src[y0 + xp]
                win[6] = src[yp + xm]; win[7] = src[yp + x]; win[8] = src[yp + xp]
                // Fast insertion sort on 9 elements
                for (i in 1 until 9) {
                    val key = win[i]
                    var j = i - 1
                    while (j >= 0 && win[j] > key) {
                        win[j + 1] = win[j]
                        j--
                    }
                    win[j + 1] = key
                }
                dst[y0 + x] = win[4]
            }
        }
        return dst
    }

    fun percentileNormalize(src: FloatArray, lowFrac: Float, highFrac: Float): FloatArray {
        if (src.isEmpty()) return src
        val bins = 1024
        val hist = IntArray(bins)
        for (v in src) {
            val b = (v * (bins - 1)).toInt().coerceIn(0, bins - 1)
            hist[b]++
        }
        val lowTarget = (src.size * lowFrac).toInt()
        val highTarget = (src.size * highFrac).toInt().coerceAtLeast(lowTarget + 1)

        var acc = 0
        var lowBin = 0
        var highBin = bins - 1
        var foundLow = false
        for (i in 0 until bins) {
            acc += hist[i]
            if (!foundLow && acc >= lowTarget) {
                lowBin = i
                foundLow = true
            }
            if (acc >= highTarget) {
                highBin = i
                break
            }
        }

        val minV = lowBin.toFloat() / (bins - 1)
        val maxV = highBin.toFloat() / (bins - 1)
        val span = (maxV - minV).takeIf { abs(it) > 1e-4f } ?: return src.copyOf()
        return FloatArray(src.size) { i -> ((src[i] - minV) / span).coerceIn(0f, 1f) }
    }

    private fun boxBlur(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val temp = FloatArray(src.size)
        val dst = FloatArray(src.size)
        val invWin = 1f / (2 * radius + 1)

        for (y in 0 until h) {
            val row = y * w
            var acc = 0f
            for (k in -radius..radius) {
                acc += src[row + k.coerceIn(0, w - 1)]
            }
            temp[row] = acc * invWin
            for (x in 1 until w) {
                val addIdx = (x + radius).coerceAtMost(w - 1)
                val subIdx = (x - radius - 1).coerceAtLeast(0)
                acc += src[row + addIdx] - src[row + subIdx]
                temp[row + x] = acc * invWin
            }
        }

        for (x in 0 until w) {
            var acc = 0f
            for (k in -radius..radius) {
                acc += temp[k.coerceIn(0, h - 1) * w + x]
            }
            dst[x] = acc * invWin
            for (y in 1 until h) {
                val addRow = (y + radius).coerceAtMost(h - 1) * w
                val subRow = (y - radius - 1).coerceAtLeast(0) * w
                acc += temp[addRow + x] - temp[subRow + x]
                dst[y * w + x] = acc * invWin
            }
        }
        return dst
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
