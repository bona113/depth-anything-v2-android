package com.udav2.mobile.engine

import java.io.BufferedOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class StlExportStats(
    val gridWidth: Int,
    val gridHeight: Int,
    val triangleCount: Int,
    val widthMm: Float,
    val heightMm: Float,
    val maxZMm: Float
)

/**
 * Generates 100% watertight, strictly manifold binary .STL 3D bas-relief models
 * ready for Vectric VCarve Pro, Aspire, ArtCAM, Carveco, Fusion 360, and 3D printing.
 *
 * Coordinate convention (right-handed CNC):
 *  - X in [0, widthMm] (left -> right)
 *  - Y in [0, heightMm] (bottom -> top, image row 0 at Y = heightMm so never mirrored)
 *  - Z in [0, baseThicknessMm + reliefDepthMm] (Z=0 flat bottom plate)
 *
 * Bottom cap uses a center fan connected to every perimeter edge vertex so there are
 * ZERO T-junctions and zero open edges.
 */
object StlExporter {

    fun writeWatertightBinaryStl(
        heightMap: FloatArray,
        srcWidth: Int,
        srcHeight: Int,
        widthMm: Float,
        reliefDepthMm: Float,
        baseThicknessMm: Float,
        maxGridDim: Int,
        output: OutputStream
    ): StlExportStats {
        require(heightMap.size == srcWidth * srcHeight) { "Invalid heightmap size" }
        require(widthMm > 0f && reliefDepthMm > 0f && baseThicknessMm >= 0f)

        val aspect = srcWidth.toFloat() / srcHeight.coerceAtLeast(1).toFloat()
        val heightMm = widthMm / aspect
        val safeBase = baseThicknessMm.coerceAtLeast(0.5f) // Guarantee solid printable/millable floor

        val gx: Int
        val gy: Int
        if (aspect >= 1f) {
            gx = min(srcWidth, maxGridDim).coerceAtLeast(8)
            gy = (gx / aspect).roundToInt().coerceIn(8, maxGridDim)
        } else {
            gy = min(srcHeight, maxGridDim).coerceAtLeast(8)
            gx = (gy * aspect).roundToInt().coerceIn(8, maxGridDim)
        }

        // Bilinearly sample heightmap onto exact STL mesh grid
        val zGrid = FloatArray(gx * gy)
        val sxScale = if (gx > 1) (srcWidth - 1).toFloat() / (gx - 1) else 0f
        val syScale = if (gy > 1) (srcHeight - 1).toFloat() / (gy - 1) else 0f
        for (y in 0 until gy) {
            val sy = y * syScale
            val y0 = sy.toInt().coerceIn(0, srcHeight - 1)
            val y1 = (y0 + 1).coerceAtMost(srcHeight - 1)
            val fy = sy - y0
            val r0 = y0 * srcWidth
            val r1 = y1 * srcWidth
            val dstRow = y * gx
            for (x in 0 until gx) {
                val sx = x * sxScale
                val x0 = sx.toInt().coerceIn(0, srcWidth - 1)
                val x1 = (x0 + 1).coerceAtMost(srcWidth - 1)
                val fx = sx - x0
                val top = heightMap[r0 + x0] + (heightMap[r0 + x1] - heightMap[r0 + x0]) * fx
                val bot = heightMap[r1 + x0] + (heightMap[r1 + x1] - heightMap[r1 + x0]) * fx
                val hVal = (top + (bot - top) * fy).coerceIn(0f, 1f)
                zGrid[dstRow + x] = safeBase + hVal * reliefDepthMm
            }
        }

        val topTris = (gx - 1) * (gy - 1) * 2
        val sideTris = ((gx - 1) * 2 + (gy - 1) * 2) * 2
        val bottomTris = (gx - 1) * 2 + (gy - 1) * 2
        val totalTris = topTris + sideTris + bottomTris

        val bos = BufferedOutputStream(output, 65536)

        // 80-byte header
        val header = ByteArray(80)
        val tag = "DepthAnythingV2 Mobile CNC Relief STL (${widthMm.roundToInt()}x${heightMm.roundToInt()}mm)".toByteArray(Charsets.US_ASCII)
        System.arraycopy(tag, 0, header, 0, min(tag.size, 80))
        bos.write(header)

        // 4-byte little-endian triangle count
        val countBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        countBuf.putInt(totalTris)
        bos.write(countBuf.array())

        val triBuf = ByteBuffer.allocate(50).order(ByteOrder.LITTLE_ENDIAN)
        val triBytes = triBuf.array()

        fun writeTri(
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float
        ) {
            val ux = x2 - x1; val uy = y2 - y1; val uz = z2 - z1
            val vx = x3 - x1; val vy = y3 - y1; val vz = z3 - z1
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-8f) {
                nx /= len; ny /= len; nz /= len
            } else {
                nx = 0f; ny = 0f; nz = 1f
            }
            triBuf.clear()
            triBuf.putFloat(nx).putFloat(ny).putFloat(nz)
            triBuf.putFloat(x1).putFloat(y1).putFloat(z1)
            triBuf.putFloat(x2).putFloat(y2).putFloat(z2)
            triBuf.putFloat(x3).putFloat(y3).putFloat(z3)
            triBuf.putShort(0)
            bos.write(triBytes)
        }

        val dx = widthMm / (gx - 1)
        val dy = heightMm / (gy - 1)
        fun px(x: Int) = x * dx
        fun py(y: Int) = heightMm - y * dy // Row 0 is top (Y = heightMm), Row gy-1 is bottom (Y = 0)

        // 1. Top relief surface (+Z outward, CCW)
        for (y in 0 until gy - 1) {
            val yTop = py(y)
            val yBot = py(y + 1)
            val r0 = y * gx
            val r1 = (y + 1) * gx
            for (x in 0 until gx - 1) {
                val xL = px(x)
                val xR = px(x + 1)
                val zTL = zGrid[r0 + x]
                val zTR = zGrid[r0 + x + 1]
                val zBL = zGrid[r1 + x]
                val zBR = zGrid[r1 + x + 1]

                writeTri(xL, yTop, zTL, xL, yBot, zBL, xR, yTop, zTR)
                writeTri(xR, yTop, zTR, xL, yBot, zBL, xR, yBot, zBR)
            }
        }

        // 2. Side walls (strictly outward normals)
        // North edge (y = 0, Y = heightMm, normal +Y)
        val yNorth = py(0)
        for (x in 0 until gx - 1) {
            val xL = px(x); val xR = px(x + 1)
            val zL = zGrid[x]; val zR = zGrid[x + 1]
            writeTri(xL, yNorth, zL, xR, yNorth, zR, xL, yNorth, 0f)
            writeTri(xR, yNorth, zR, xR, yNorth, 0f, xL, yNorth, 0f)
        }

        // South edge (y = gy - 1, Y = 0, normal -Y)
        val ySouth = py(gy - 1)
        val southRow = (gy - 1) * gx
        for (x in 0 until gx - 1) {
            val xL = px(x); val xR = px(x + 1)
            val zL = zGrid[southRow + x]; val zR = zGrid[southRow + x + 1]
            writeTri(xL, ySouth, zL, xL, ySouth, 0f, xR, ySouth, zR)
            writeTri(xR, ySouth, zR, xL, ySouth, 0f, xR, ySouth, 0f)
        }

        // West edge (x = 0, X = 0, normal -X)
        for (y in 0 until gy - 1) {
            val yT = py(y); val yB = py(y + 1)
            val zT = zGrid[y * gx]; val zB = zGrid[(y + 1) * gx]
            writeTri(0f, yT, zT, 0f, yT, 0f, 0f, yB, zB)
            writeTri(0f, yB, zB, 0f, yT, 0f, 0f, yB, 0f)
        }

        // East edge (x = gx - 1, X = widthMm, normal +X)
        val xEast = px(gx - 1)
        for (y in 0 until gy - 1) {
            val yT = py(y); val yB = py(y + 1)
            val zT = zGrid[y * gx + (gx - 1)]; val zB = zGrid[(y + 1) * gx + (gx - 1)]
            writeTri(xEast, yT, zT, xEast, yB, zB, xEast, yT, 0f)
            writeTri(xEast, yB, zB, xEast, yB, 0f, xEast, yT, 0f)
        }

        // 3. Watertight Bottom Plate (Z = 0, normal -Z) via center fan matching every perimeter segment
        val cx = widthMm * 0.5f
        val cy = heightMm * 0.5f
        // North perimeter (left -> right at Y = heightMm): normal -Z requires (center, xL, xR)
        for (x in 0 until gx - 1) {
            writeTri(cx, cy, 0f, px(x), yNorth, 0f, px(x + 1), yNorth, 0f)
        }
        // East perimeter (top -> bottom at X = widthMm)
        for (y in 0 until gy - 1) {
            writeTri(cx, cy, 0f, xEast, py(y), 0f, xEast, py(y + 1), 0f)
        }
        // South perimeter (right -> left at Y = 0)
        for (x in gx - 1 downTo 1) {
            writeTri(cx, cy, 0f, px(x), ySouth, 0f, px(x - 1), ySouth, 0f)
        }
        // West perimeter (bottom -> top at X = 0)
        for (y in gy - 1 downTo 1) {
            writeTri(cx, cy, 0f, 0f, py(y), 0f, 0f, py(y - 1), 0f)
        }

        bos.flush()
        return StlExportStats(
            gridWidth = gx,
            gridHeight = gy,
            triangleCount = totalTris,
            widthMm = widthMm,
            heightMm = heightMm,
            maxZMm = safeBase + reliefDepthMm
        )
    }
}
