package com.udav2.mobile.engine

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Pure Kotlin RFC-2083 compliant 16-bit Grayscale PNG encoder.
 * Produces genuine 16-bit depth maps (bitDepth=16, colorType=0) suitable for
 * 3D Bas-Relief sculpting, Blender displacement modifiers, and CNC heightmaps.
 */
object Png16Encoder {

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    fun encode16BitGrayscalePng(
        normalizedDepth: FloatArray,
        srcWidth: Int,
        srcHeight: Int,
        outWidth: Int = srcWidth,
        outHeight: Int = srcHeight,
        invert: Boolean = false,
        output: OutputStream
    ) {
        require(normalizedDepth.size == srcWidth * srcHeight) {
            "Expected ${srcWidth * srcHeight} depth floats, got ${normalizedDepth.size}"
        }
        require(outWidth > 0 && outHeight > 0)

        val dos = DataOutputStream(output)
        dos.write(PNG_SIGNATURE)

        // 1. IHDR chunk: 16-bit grayscale (colorType = 0)
        val ihdr = ByteArrayOutputStream(13)
        val ihdrOut = DataOutputStream(ihdr)
        ihdrOut.writeInt(outWidth)
        ihdrOut.writeInt(outHeight)
        ihdrOut.writeByte(16) // bit depth = 16
        ihdrOut.writeByte(0)  // color type = 0 (Grayscale)
        ihdrOut.writeByte(0)  // compression = deflate
        ihdrOut.writeByte(0)  // filter method = adaptive
        ihdrOut.writeByte(0)  // interlace = none
        writeChunk(dos, "IHDR", ihdr.toByteArray())

        // 2. IDAT chunk: bilinearly interpolated 16-bit big-endian scanlines compressed with zlib
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        val compressedOut = ByteArrayOutputStream(outWidth * outHeight)
        val deflateBuf = ByteArray(16384)
        val rowBytes = ByteArray(1 + outWidth * 2)

        val scaleX = if (outWidth > 1) (srcWidth - 1).toFloat() / (outWidth - 1) else 0f
        val scaleY = if (outHeight > 1) (srcHeight - 1).toFloat() / (outHeight - 1) else 0f

        for (y in 0 until outHeight) {
            val sy = y * scaleY
            val y0 = sy.toInt().coerceIn(0, srcHeight - 1)
            val y1 = (y0 + 1).coerceAtMost(srcHeight - 1)
            val fy = sy - y0
            val row0 = y0 * srcWidth
            val row1 = y1 * srcWidth

            rowBytes[0] = 0 // Filter type 0 (None)
            var offset = 1
            for (x in 0 until outWidth) {
                val sx = x * scaleX
                val x0 = sx.toInt().coerceIn(0, srcWidth - 1)
                val x1 = (x0 + 1).coerceAtMost(srcWidth - 1)
                val fx = sx - x0

                val v00 = normalizedDepth[row0 + x0]
                val v10 = normalizedDepth[row0 + x1]
                val v01 = normalizedDepth[row1 + x0]
                val v11 = normalizedDepth[row1 + x1]

                val top = v00 + (v10 - v00) * fx
                val bot = v01 + (v11 - v01) * fx
                var depthVal = top + (bot - top) * fy
                if (invert) depthVal = 1f - depthVal

                val u16 = (depthVal * 65535f + 0.5f).toInt().coerceIn(0, 65535)
                rowBytes[offset++] = ((u16 ushr 8) and 0xFF).toByte()
                rowBytes[offset++] = (u16 and 0xFF).toByte()
            }

            deflater.setInput(rowBytes)
            while (!deflater.needsInput()) {
                val count = deflater.deflate(deflateBuf)
                if (count > 0) compressedOut.write(deflateBuf, 0, count)
            }
        }

        deflater.finish()
        while (!deflater.finished()) {
            val count = deflater.deflate(deflateBuf)
            if (count > 0) compressedOut.write(deflateBuf, 0, count)
        }
        deflater.end()

        writeChunk(dos, "IDAT", compressedOut.toByteArray())

        // 3. IEND chunk
        writeChunk(dos, "IEND", ByteArray(0))
        dos.flush()
    }

    private fun writeChunk(dos: DataOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        dos.writeInt(data.size)
        dos.write(typeBytes)
        dos.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        dos.writeInt(crc.value.toInt())
    }
}
