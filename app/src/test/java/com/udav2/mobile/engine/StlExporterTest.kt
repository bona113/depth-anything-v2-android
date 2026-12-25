package com.udav2.mobile.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class StlExporterTest {

    @Test
    fun writesValidWatertightBinaryStlWithExpectedBoundsAndSize() {
        val w = 16
        val h = 12
        val heightMap = FloatArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            ((x.toFloat() / (w - 1)) * (y.toFloat() / (h - 1))).coerceIn(0f, 1f)
        }

        val baos = ByteArrayOutputStream()
        val stats = StlExporter.writeWatertightBinaryStl(
            heightMap = heightMap,
            srcWidth = w,
            srcHeight = h,
            widthMm = 120f,
            reliefDepthMm = 10f,
            baseThicknessMm = 4f,
            maxGridDim = 16,
            output = baos
        )

        val bytes = baos.toByteArray()
        val expectedByteSize = 84 + stats.triangleCount * 50
        assertEquals(expectedByteSize, bytes.size)

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(80)
        val triCountHeader = bb.int
        assertEquals(stats.triangleCount, triCountHeader)
        assertTrue(stats.triangleCount > 200)

        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        for (t in 0 until triCountHeader) {
            // skip normal (12 bytes)
            bb.float; bb.float; bb.float
            for (v in 0 until 3) {
                val x = bb.float
                val y = bb.float
                val z = bb.float
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (z < minZ) minZ = z
                if (z > maxZ) maxZ = z
            }
            bb.short // attribute
        }

        assertEquals(0f, minZ, 1e-4f)
        assertEquals(14f, maxZ, 1e-3f)
        assertEquals(120f, maxX, 1e-3f)
        assertEquals(0f, minY, 1e-3f)
    }
}
