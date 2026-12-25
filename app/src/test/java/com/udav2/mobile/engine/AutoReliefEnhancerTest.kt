package com.udav2.mobile.engine

import com.udav2.mobile.model.AutoCleanPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoReliefEnhancerTest {

    @Test
    fun medianDespeckleEliminatesSinglePixelSpike() {
        val w = 9
        val h = 9
        val src = FloatArray(w * h) { 0.3f }
        src[4 * w + 4] = 1.0f // Single 1px CNC spike

        val cleaned = AutoReliefEnhancer.median3x3(src, w, h)
        assertEquals(0.3f, cleaned[4 * w + 4], 1e-5f)
    }

    @Test
    fun guidedFilterSharpensBlurredDepthEdgeToMatchRgbGuide() {
        val w = 40
        val h = 20
        // Crisp step edge in RGB guide at x = 20
        val guide = FloatArray(w * h) { idx ->
            val x = idx % w
            if (x < 20) 0.1f else 0.9f
        }
        // Soft blurred ramp in raw depth around x = 15..25
        val softDepth = FloatArray(w * h) { idx ->
            val x = idx % w
            ((x - 14f) / 12f).coerceIn(0f, 1f)
        }

        val refined = AutoReliefEnhancer.guidedFilter(guide, softDepth, w, h, radius = 5, eps = 0.001f)
        val rawTransition = softDepth[10 * w + 20] - softDepth[10 * w + 19]
        val refinedTransition = refined[10 * w + 20] - refined[10 * w + 19]
        assertTrue(
            "Guided filter should sharpen step transition (raw=$rawTransition, refined=$refinedTransition)",
            refinedTransition > rawTransition * 2.5f
        )
    }

    @Test
    fun otsuAutoZLimitDetectsBimodalBackgroundAndAllPresetsStayBounded() {
        val w = 32
        val h = 32
        val depth = FloatArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            // Foreground circle in center (~0.75..0.95), background around (~0.08..0.15)
            val dx = x - 16f
            val dy = y - 16f
            if (dx * dx + dy * dy < 81f) 0.85f else 0.12f
        }
        val zLim = AutoReliefEnhancer.estimateBackgroundZLimit(depth)
        assertTrue("Expected Z-Limit to cleanly separate background (got $zLim)", zLim in 0.06f..0.44f)

        val pre = AutoReliefEnhancer.precomputeFromLuma(depth, w, h)
        AutoCleanPreset.entries.forEach { preset ->
            val out = AutoReliefEnhancer.enhanceDepth(depth, w, h, pre, preset)
            assertEquals(w * h, out.size)
            for (v in out) {
                assertFalse("NaN found in preset $preset", v.isNaN())
                assertTrue("Value out of [0,1] in preset $preset: $v", v in 0f..1f)
            }
        }
    }
}
