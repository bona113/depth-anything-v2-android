package com.udav2.mobile.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.udav2.mobile.model.DepthResult
import com.udav2.mobile.model.ReliefFrameMode
import com.udav2.mobile.model.ReliefMaterial
import com.udav2.mobile.model.ReliefSettings
import com.udav2.mobile.model.SculptBrushMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * VistaSculpt-inspired CNC bas-relief processing pipeline operating in full Float32 precision:
 * 1. Optional invert & Z-Limit background cut/flatten
 * 2. Edge-preserving bilateral smoothing (eliminates CNC chatter/ripples while keeping edges crisp)
 * 3. Shadow-safe high-pass micro-detail injection from original photo luminance
 * 4. Bas-relief gamma & contrast shaping
 * 5. CNC plaque / oval / coin medallion frame & smooth edge feathering
 * 6. Non-destructive finger sculpt delta layer + 2D raking-light shaded preview
 */
object ReliefProcessor {

    /**
     * Precomputes a shadow-safe high-pass micro-detail field from the source photo at (w, h).
     * Cached once per loaded photo+depth so slider updates run in milliseconds.
     */
    fun extractMicroDetail(originalBitmap: Bitmap, w: Int, h: Int): FloatArray {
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

        // Separable box-approximated Gaussian blur (radius = 4) for clean high-pass carving detail
        val blur = separableBoxBlur(luma, w, h, radius = 4)
        val detail = FloatArray(w * h)
        for (i in luma.indices) {
            val hp = luma[i] - blur[i]
            // Soft-clamp with tanh so dark pupils/ink don't carve deep craters in wood/stone
            detail[i] = tanh(hp * 4.5).toFloat()
        }
        return detail
    }

    /**
     * Applies the complete CNC relief pipeline in Float32 precision.
     * Output values are in [0f, 1f], length = depth.depthWidth * depth.depthHeight.
     */
    fun processRelief(
        depth: DepthResult,
        microDetail: FloatArray?,
        sculptDelta: FloatArray?,
        settings: ReliefSettings,
        autoCleanPre: AutoCleanPrecompute? = null
    ): FloatArray {
        val w = depth.depthWidth
        val h = depth.depthHeight
        val n = w * h
        var buf = FloatArray(n) { i ->
            val v = depth.normalizedDepth[i]
            if (settings.invertDepth) 1f - v else v
        }

        // 0. VQ Smooth Pro / AI Auto Clean (median despeckle + Domain Transform large-radius edge-preserving polish)
        if (settings.autoCleanEnabled) {
            buf = AutoReliefEnhancer.enhanceDepth(
                srcDepth = buf,
                w = w,
                h = h,
                pre = autoCleanPre,
                preset = settings.autoCleanPreset,
                vqPolishStrength = settings.vqPolish
            )
        } else if (settings.vqPolish > 0.02f) {
            val sizeScale = (max(w, h) / 518f).coerceIn(0.6f, 2.2f)
            buf = AutoReliefEnhancer.domainTransformSmooth(
                src = buf,
                w = w,
                h = h,
                sigmaS = (8f + settings.vqPolish * 28f) * sizeScale,
                sigmaR = 0.14f + settings.vqPolish * 0.12f,
                iterations = 3
            )
        }

        // 1. Z-Limit (VistaSculpt background floor cut with anti-aliased bevel ramp)
        val zLim = settings.zLimit.coerceIn(0f, 0.80f)
        if (zLim > 0.001f) {
            val invSpan = 1f / (1f - zLim).coerceAtLeast(0.05f)
            val mask = FloatArray(n)
            for (i in 0 until n) {
                val v = buf[i]
                if (v <= zLim) {
                    buf[i] = 0f
                    mask[i] = 0f
                } else {
                    val t = ((v - zLim) * invSpan).coerceIn(0f, 1f)
                    buf[i] = t
                    mask[i] = smoothstep(0f, 0.09f, t)
                }
            }
            // Anti-alias the silhouette mask so diagonal edges (hat brim, jaw, shoulders) form
            // a clean beveled CNC ramp with zero sawtooth zippering!
            val bevelRadius = (max(w, h) / 360f).toInt().coerceIn(1, 3)
            val smoothMask = AutoReliefEnhancer.gaussianBlurSeparable(mask, w, h, radius = bevelRadius)
            for (i in 0 until n) {
                buf[i] *= smoothMask[i]
            }
        }

        // 2. Relief Gamma & S-Curve Contrast
        val gamma = settings.gamma.coerceIn(0.30f, 2.50f)
        val contrast = settings.contrast.coerceIn(0.50f, 2.00f)
        for (i in 0 until n) {
            var v = buf[i]
            if (v > 0f) {
                v = v.toDouble().pow(gamma.toDouble()).toFloat()
                if (kotlin.math.abs(contrast - 1f) > 0.01f) {
                    v = ((v - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                }
                buf[i] = v.coerceIn(0f, 1f)
            }
        }

        // 3. Single, controlled micro-detail fusion (ZERO double-embossing; uses softDetail & textureEnergy to avoid pitting)
        if (settings.fineDetail > 0.01f) {
            val detailSrc = autoCleanPre?.softDetail ?: microDetail
            val energyMask = autoCleanPre?.textureEnergy
            if (detailSrc != null && detailSrc.size == n) {
                val strength = settings.fineDetail * 0.052f
                for (i in 0 until n) {
                    val fgMask = smoothstep(0.04f, 0.20f, buf[i])
                    val texWeight = if (energyMask != null) (0.20f + 0.80f * energyMask[i]) else 1f
                    buf[i] = (buf[i] + detailSrc[i] * strength * fgMask * texWeight).coerceIn(0f, 1f)
                }
            }
        }

        // 4. Final CNC Ball-Nose Surface Polish (resolution-aware Gaussian + bilateral polish removes all pixel chatter)
        if (settings.smoothStrength > 0.01f) {
            val sizeScale = (max(w, h) / 518f).coerceIn(0.6f, 2.0f)
            val gRadius = ((1f + settings.smoothStrength * 3.5f) * sizeScale).toInt().coerceIn(1, 6)
            val polished = AutoReliefEnhancer.gaussianBlurSeparable(buf, w, h, radius = gRadius)
            val blend = (settings.smoothStrength * 0.85f).coerceIn(0f, 0.88f)
            for (i in 0 until n) {
                buf[i] = (buf[i] * (1f - blend) + polished[i] * blend).coerceIn(0f, 1f)
            }
        }

        // 5. Apply non-destructive finger sculpt edits
        if (sculptDelta != null && sculptDelta.size == n) {
            for (i in 0 until n) {
                if (sculptDelta[i] != 0f) {
                    buf[i] = (buf[i] + sculptDelta[i]).coerceIn(0f, 1f)
                }
            }
        }

        // 6. CNC Frame / Medallion Border Shaping
        if (settings.frameMode != ReliefFrameMode.NONE) {
            applyFrameMask(buf, w, h, settings.frameMode, settings.frameMargin)
        }

        return buf
    }

    /**
     * Applies a single finger-sculpt brush stamp to [sculptDelta] using the current [workingHeight]
     * as reference for SMOOTH and FLATTEN brushes.
     */
    fun applySculptBrush(
        sculptDelta: FloatArray,
        workingHeight: FloatArray,
        w: Int,
        h: Int,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        strength: Float,
        mode: SculptBrushMode,
        flattenTargetHeight: Float
    ) {
        if (mode == SculptBrushMode.NONE) return
        val cx = normX * (w - 1)
        val cy = normY * (h - 1)
        val rPx = (radiusNorm * min(w, h)).coerceAtLeast(3f)
        val rInt = rPx.toInt() + 1

        val x0 = (cx.toInt() - rInt).coerceAtLeast(0)
        val x1 = (cx.toInt() + rInt).coerceAtMost(w - 1)
        val y0 = (cy.toInt() - rInt).coerceAtLeast(0)
        val y1 = (cy.toInt() + rInt).coerceAtMost(h - 1)

        when (mode) {
            SculptBrushMode.RAISE, SculptBrushMode.LOWER -> {
                val sign = if (mode == SculptBrushMode.RAISE) 1f else -1f
                val step = sign * strength * 0.045f
                for (y in y0..y1) {
                    val dy = y - cy
                    val row = y * w
                    for (x in x0..x1) {
                        val dx = x - cx
                        val dist = hypot(dx, dy)
                        if (dist < rPx) {
                            val falloff = 0.5f * (1f + cos(PI * dist / rPx)).toFloat()
                            sculptDelta[row + x] = (sculptDelta[row + x] + step * falloff).coerceIn(-1f, 1f)
                        }
                    }
                }
            }

            SculptBrushMode.SMOOTH -> {
                // Local average smoothing inside brush radius
                val blendBase = (strength * 0.35f).coerceIn(0.05f, 0.55f)
                val patch = FloatArray((x1 - x0 + 1) * (y1 - y0 + 1))
                val pw = x1 - x0 + 1
                for (y in y0..y1) {
                    for (x in x0..x1) {
                        var sum = 0f
                        var cnt = 0
                        for (ky in -2..2) {
                            val sy = (y + ky).coerceIn(0, h - 1) * w
                            for (kx in -2..2) {
                                val sx = (x + kx).coerceIn(0, w - 1)
                                sum += workingHeight[sy + sx]
                                cnt++
                            }
                        }
                        patch[(y - y0) * pw + (x - x0)] = sum / cnt
                    }
                }
                for (y in y0..y1) {
                    val dy = y - cy
                    val row = y * w
                    for (x in x0..x1) {
                        val dx = x - cx
                        val dist = hypot(dx, dy)
                        if (dist < rPx) {
                            val falloff = 0.5f * (1f + cos(PI * dist / rPx)).toFloat()
                            val avg = patch[(y - y0) * pw + (x - x0)]
                            val diff = avg - workingHeight[row + x]
                            sculptDelta[row + x] = (sculptDelta[row + x] + diff * blendBase * falloff).coerceIn(-1f, 1f)
                        }
                    }
                }
            }

            SculptBrushMode.FLATTEN -> {
                val blendBase = (strength * 0.40f).coerceIn(0.05f, 0.65f)
                for (y in y0..y1) {
                    val dy = y - cy
                    val row = y * w
                    for (x in x0..x1) {
                        val dx = x - cx
                        val dist = hypot(dx, dy)
                        if (dist < rPx) {
                            val falloff = 0.5f * (1f + cos(PI * dist / rPx)).toFloat()
                            val diff = flattenTargetHeight - workingHeight[row + x]
                            sculptDelta[row + x] = (sculptDelta[row + x] + diff * blendBase * falloff).coerceIn(-1f, 1f)
                        }
                    }
                }
            }

            SculptBrushMode.NONE -> Unit
        }
    }

    /**
     * Renders a crisp top-down normal-mapped shaded relief bitmap (Clay, Walnut, Bronze, etc.)
     * for ultra-fast interactive Finger Sculpting and 2D Relief Inspection.
     */
    fun renderShadedReliefBitmap(
        heightMap: FloatArray,
        w: Int,
        h: Int,
        material: ReliefMaterial,
        lightAngleDeg: Float = 38f,
        zScale: Float = 24f
    ): Bitmap {
        val pixels = IntArray(w * h)
        val rad = lightAngleDeg * (PI / 180.0)
        // Raking directional light (highlights CNC relief details)
        var lx = (cos(rad) * 0.78).toFloat()
        var ly = (sin(rad) * 0.78).toFloat()
        var lz = 0.62f
        val lLen = sqrt(lx * lx + ly * ly + lz * lz)
        lx /= lLen; ly /= lLen; lz /= lLen

        // Halfway vector for Blinn-Phong specular (view vector = (0, 0, 1))
        var hx = lx; var hy = ly; var hz = lz + 1f
        val hLen = sqrt(hx * hx + hy * hy + hz * hz)
        hx /= hLen; hy /= hLen; hz /= hLen

        val br = material.baseR
        val bg = material.baseG
        val bb = material.baseB
        val specStr = material.specStrength
        val shininess = material.shininess

        for (y in 0 until h) {
            val ym = max(0, y - 1) * w
            val y0 = y * w
            val yp = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val xm = max(0, x - 1)
                val xp = min(w - 1, x + 1)

                val dzdx = (heightMap[y0 + xp] - heightMap[y0 + xm]) * zScale
                val dzdy = (heightMap[yp + x] - heightMap[ym + x]) * zScale

                var nx = -dzdx
                var ny = -dzdy
                var nz = 1f
                val invN = 1f / sqrt(nx * nx + ny * ny + nz * nz)
                nx *= invN; ny *= invN; nz *= invN

                val ndotl = max(0f, nx * lx + ny * ly + nz * lz)
                val ndoth = max(0f, nx * hx + ny * hy + nz * hz)
                val spec = if (ndotl > 0f) ndoth.pow(shininess) * specStr else 0f

                // Subtle height-based ambient occlusion (deeper recesses slightly darker)
                val ao = 0.62f + 0.38f * heightMap[y0 + x]
                val ambient = 0.22f * ao
                val diffuse = 0.82f * ndotl * ao

                val r = ((br * (ambient + diffuse) + spec) * 255f).toInt().coerceIn(0, 255)
                val g = ((bg * (ambient + diffuse) + spec) * 255f).toInt().coerceIn(0, 255)
                val b = ((bb * (ambient + diffuse) + spec) * 255f).toInt().coerceIn(0, 255)
                pixels[y0 + x] = Color.rgb(r, g, b)
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    private fun applyFrameMask(
        buf: FloatArray,
        w: Int,
        h: Int,
        mode: ReliefFrameMode,
        margin: Float
    ) {
        val m = margin.coerceIn(0.03f, 0.24f)
        val cx = (w - 1) * 0.5f
        val cy = (h - 1) * 0.5f
        val rx = cx.coerceAtLeast(1f)
        val ry = cy.coerceAtLeast(1f)

        for (y in 0 until h) {
            val ny = (y - cy) / ry // -1..1
            val edgeY = 1f - kotlin.math.abs(ny)
            val row = y * w
            for (x in 0 until w) {
                val nx = (x - cx) / rx // -1..1
                val edgeX = 1f - kotlin.math.abs(nx)
                val v = buf[row + x]

                buf[row + x] = when (mode) {
                    ReliefFrameMode.NONE -> v
                    ReliefFrameMode.VIGNETTE -> {
                        val fade = smoothstep(0f, m * 1.4f, min(edgeX, edgeY))
                        v * fade
                    }
                    ReliefFrameMode.RECT_FRAME -> {
                        val d = min(edgeX, edgeY)
                        val innerFade = smoothstep(m * 0.55f, m * 1.15f, d)
                        // Subtle classic CNC beveled plaque rim around border
                        val rim = bell(d, center = m * 0.45f, halfWidth = m * 0.35f) * 0.45f
                        max(v * innerFade, rim).coerceIn(0f, 1f)
                    }
                    ReliefFrameMode.OVAL -> {
                        val r = hypot(nx, ny)
                        val innerFade = 1f - smoothstep(1f - m * 1.3f, 1f - m * 0.35f, r)
                        val rim = bell(r, center = 1f - m * 0.45f, halfWidth = m * 0.32f) * 0.42f
                        max(v * innerFade, rim).coerceIn(0f, 1f)
                    }
                    ReliefFrameMode.CIRCLE -> {
                        val minHalf = min(cx, cy).coerceAtLeast(1f)
                        val r = hypot((x - cx) / minHalf, (y - cy) / minHalf)
                        val innerFade = 1f - smoothstep(1f - m * 1.15f, 1f - m * 0.35f, r)
                        val rim = bell(r, center = 1f - m * 0.35f, halfWidth = m * 0.25f) * 0.50f
                        max(v * innerFade, rim).coerceIn(0f, 1f)
                    }
                }
            }
        }
    }

    private fun bilateralFilter5x5(src: FloatArray, w: Int, h: Int, sigmaRange: Float): FloatArray {
        val dst = FloatArray(src.size)
        val invTwoSigmaR2 = 1f / (2f * sigmaRange * sigmaRange)
        // Precomputed 5x5 spatial Gaussian weights (sigmaSpace = 1.8)
        val spatial = floatArrayOf(
            0.29f, 0.46f, 0.54f, 0.46f, 0.29f,
            0.46f, 0.73f, 0.86f, 0.73f, 0.46f,
            0.54f, 0.86f, 1.00f, 0.86f, 0.54f,
            0.46f, 0.73f, 0.86f, 0.73f, 0.46f,
            0.29f, 0.46f, 0.54f, 0.46f, 0.29f
        )

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val center = src[row + x]
                var sum = 0f
                var wSum = 0f
                var kIdx = 0
                for (ky in -2..2) {
                    val sy = (y + ky).coerceIn(0, h - 1) * w
                    for (kx in -2..2) {
                        val sx = (x + kx).coerceIn(0, w - 1)
                        val sample = src[sy + sx]
                        val diff = sample - center
                        val wRange = exp(-(diff * diff * invTwoSigmaR2))
                        val weight = spatial[kIdx++] * wRange
                        sum += sample * weight
                        wSum += weight
                    }
                }
                dst[row + x] = sum / wSum
            }
        }
        return dst
    }

    private fun separableBoxBlur(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val temp = FloatArray(src.size)
        val dst = FloatArray(src.size)
        val invWin = 1f / (2 * radius + 1)

        // Horizontal pass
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

        // Vertical pass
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

    private fun bell(x: Float, center: Float, halfWidth: Float): Float {
        val d = kotlin.math.abs(x - center) / halfWidth.coerceAtLeast(1e-4f)
        if (d >= 1f) return 0f
        return 0.5f * (1f + cos(PI * d)).toFloat()
    }
}
