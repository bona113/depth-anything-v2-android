package com.udav2.mobile.engine

import com.udav2.mobile.model.DepthResult
import com.udav2.mobile.model.ReliefFrameMode
import com.udav2.mobile.model.ReliefSettings
import com.udav2.mobile.model.SculptBrushMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReliefProcessorTest {

    @Test
    fun zLimitFlattensBackgroundAndSculptRaiseElevatesCenter() {
        val w = 20
        val h = 20
        // Linear ramp from 0.0 (left) to 1.0 (right)
        val norm = FloatArray(w * h) { idx -> (idx % w).toFloat() / (w - 1) }
        val depth = DepthResult(
            normalizedDepth = norm,
            depthWidth = w,
            depthHeight = h,
            origWidth = w,
            origHeight = h,
            rawMin = 0f,
            rawMax = 1f,
            inferenceTimeMs = 10L
        )

        val settings = ReliefSettings(
            autoCleanEnabled = false,
            vqPolish = 0f,
            zLimit = 0.40f,
            smoothStrength = 0f,
            fineDetail = 0f,
            gamma = 1.0f,
            contrast = 1.0f,
            frameMode = ReliefFrameMode.NONE
        )

        val out = ReliefProcessor.processRelief(depth, null, null, settings)
        // Everything at x <= 7 has norm <= 0.368 < 0.40 -> strictly flattened to 0.0
        assertEquals(0f, out[0], 1e-5f)
        assertEquals(0f, out[7], 1e-5f)
        // Far right stays at 1.0
        assertEquals(1f, out[w - 1], 1e-4f)

        // Finger sculpt RAISE in center elevates delta cleanly
        val delta = FloatArray(w * h)
        ReliefProcessor.applySculptBrush(
            sculptDelta = delta,
            workingHeight = out,
            w = w,
            h = h,
            normX = 0.5f,
            normY = 0.5f,
            radiusNorm = 0.25f,
            strength = 1.0f,
            mode = SculptBrushMode.RAISE,
            flattenTargetHeight = 0f
        )
        val centerIdx = (h / 2) * w + (w / 2)
        assertTrue("Center sculpt delta should be positive", delta[centerIdx] > 0.02f)
        assertEquals("Corner outside brush should remain 0", 0f, delta[0], 1e-6f)
    }
}
