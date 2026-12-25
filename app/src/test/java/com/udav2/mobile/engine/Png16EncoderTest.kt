package com.udav2.mobile.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.ByteArrayInputStream
import java.util.zip.Inflater

class Png16EncoderTest {

    @Test
    fun encodesValid16BitGrayscalePngWithExactValues() {
        val w = 4
        val h = 2
        val depth = floatArrayOf(
            0.0f, 0.25f, 0.5f, 1.0f,
            1.0f, 0.75f, 0.25f, 0.0f
        )

        val baos = ByteArrayOutputStream()
        Png16Encoder.encode16BitGrayscalePng(
            normalizedDepth = depth,
            srcWidth = w,
            srcHeight = h,
            outWidth = w,
            outHeight = h,
            invert = false,
            output = baos
        )

        val bytes = baos.toByteArray()
        assertTrue("PNG must be non-empty", bytes.size > 40)

        val dis = DataInputStream(ByteArrayInputStream(bytes))
        val sig = ByteArray(8)
        dis.readFully(sig)
        assertArrayEquals(
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
            sig
        )

        // IHDR
        val ihdrLen = dis.readInt()
        assertEquals(13, ihdrLen)
        val ihdrType = ByteArray(4).also { dis.readFully(it) }.toString(Charsets.US_ASCII)
        assertEquals("IHDR", ihdrType)
        assertEquals(w, dis.readInt())
        assertEquals(h, dis.readInt())
        assertEquals(16, dis.readUnsignedByte()) // 16-bit
        assertEquals(0, dis.readUnsignedByte())  // Grayscale
        assertEquals(0, dis.readUnsignedByte())
        assertEquals(0, dis.readUnsignedByte())
        assertEquals(0, dis.readUnsignedByte())
        dis.readInt() // CRC

        // IDAT
        val idatLen = dis.readInt()
        val idatType = ByteArray(4).also { dis.readFully(it) }.toString(Charsets.US_ASCII)
        assertEquals("IDAT", idatType)
        val compressed = ByteArray(idatLen).also { dis.readFully(it) }
        dis.readInt() // CRC

        // Decompress IDAT and verify first & last 16-bit samples
        val inflater = Inflater()
        inflater.setInput(compressed)
        val raw = ByteArray(h * (1 + w * 2))
        val inflatedLen = inflater.inflate(raw)
        inflater.end()
        assertEquals(raw.size, inflatedLen)

        // Row 0: filter=0, px0=0, px3=65535
        assertEquals(0, raw[0].toInt())
        val px0 = ((raw[1].toInt() and 0xFF) shl 8) or (raw[2].toInt() and 0xFF)
        val px3 = ((raw[7].toInt() and 0xFF) shl 8) or (raw[8].toInt() and 0xFF)
        assertEquals(0, px0)
        assertEquals(65535, px3)

        // IEND
        assertEquals(0, dis.readInt())
        val iendType = ByteArray(4).also { dis.readFully(it) }.toString(Charsets.US_ASCII)
        assertEquals("IEND", iendType)
    }
}
