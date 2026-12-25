package com.udav2.mobile.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.udav2.mobile.model.ColormapInfo
import com.udav2.mobile.model.DepthResult
import org.json.JSONObject

class ColormapRegistry(context: Context) {

    val allColormaps: List<ColormapInfo>
    val defaultColormaps: List<ColormapInfo>
    private val luts: Array<IntArray> // [colormapIndex][256] -> ARGB int

    init {
        val indexJson = context.assets.open("colormaps/colormaps_index.json")
            .bufferedReader().use { it.readText() }
        val root = JSONObject(indexJson)
        val count = root.getInt("count")
        val defaultOrderArr = root.getJSONArray("defaultOrder")
        val defaultOrderList = (0 until defaultOrderArr.length()).map { defaultOrderArr.getString(it) }

        val cmapsArr = root.getJSONArray("colormaps")
        val parsed = ArrayList<ColormapInfo>(count)
        for (i in 0 until cmapsArr.length()) {
            val obj = cmapsArr.getJSONObject(i)
            val stopsArr = obj.getJSONArray("stops")
            val stops = (0 until stopsArr.length()).map { stopsArr.getInt(it) }
            parsed.add(
                ColormapInfo(
                    index = obj.getInt("index"),
                    name = obj.getString("name"),
                    isDefault = obj.getBoolean("isDefault"),
                    previewStops = stops
                )
            )
        }
        allColormaps = parsed

        val byName = parsed.associateBy { it.name }
        defaultColormaps = defaultOrderList.mapNotNull { byName[it] }

        val rawBytes = context.assets.open("colormaps/colormaps_147.bin").use { it.readBytes() }
        luts = Array(count) { cmapIdx ->
            val table = IntArray(256)
            val baseOffset = cmapIdx * 256 * 3
            for (v in 0 until 256) {
                val o = baseOffset + v * 3
                val r = rawBytes[o].toInt() and 0xFF
                val g = rawBytes[o + 1].toInt() and 0xFF
                val b = rawBytes[o + 2].toInt() and 0xFF
                table[v] = Color.rgb(r, g, b)
            }
            table
        }
    }

    fun getDefaultColormap(): ColormapInfo =
        defaultColormaps.firstOrNull { it.name == "Spectral" } ?: allColormaps.first()

    fun getLut(colormapIndex: Int): IntArray =
        luts[colormapIndex.coerceIn(0, luts.lastIndex)]

    fun renderDepthBitmap(
        depth: DepthResult,
        colormapIndex: Int,
        invert: Boolean = false,
        grayscaleOnly: Boolean = false,
        outWidth: Int = depth.origWidth,
        outHeight: Int = depth.origHeight
    ): Bitmap {
        val w = depth.depthWidth
        val h = depth.depthHeight
        val pixels = IntArray(w * h)
        val norm = depth.normalizedDepth

        if (grayscaleOnly) {
            for (i in pixels.indices) {
                val f = if (invert) 1f - norm[i] else norm[i]
                val v = (f * 255f + 0.5f).toInt().coerceIn(0, 255)
                pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        } else {
            val lut = getLut(colormapIndex)
            for (i in pixels.indices) {
                val f = if (invert) 1f - norm[i] else norm[i]
                val v = (f * 255f + 0.5f).toInt().coerceIn(0, 255)
                pixels[i] = lut[v]
            }
        }

        val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        small.setPixels(pixels, 0, w, 0, 0, w, h)
        return if (outWidth == w && outHeight == h) {
            small
        } else {
            val scaled = Bitmap.createScaledBitmap(small, outWidth, outHeight, true)
            small.recycle()
            scaled
        }
    }
}
