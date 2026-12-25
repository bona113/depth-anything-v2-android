package com.udav2.mobile.engine

import android.content.Context
import com.udav2.mobile.model.DepthModelVariant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class ModelManager(private val context: Context) {

    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    fun getModelFile(variant: DepthModelVariant): File = File(modelsDir, variant.fileName)

    fun isInstalled(variant: DepthModelVariant): Boolean {
        if (variant.isBundled) return true
        val file = getModelFile(variant)
        val minExpectedBytes = (variant.sizeMb * 1024L * 1024L * 0.75).toLong()
        return file.exists() && file.length() >= minExpectedBytes
    }

    fun deleteModel(variant: DepthModelVariant): Boolean {
        if (variant.isBundled) return false
        return getModelFile(variant).delete()
    }

    fun ensureBundledExtracted(): File {
        val target = getModelFile(DepthModelVariant.VITS_Q8)
        val assetPath = "models/${DepthModelVariant.VITS_Q8.fileName}"
        val assetSize = try {
            context.assets.openFd(assetPath).use { it.length }
        } catch (_: Exception) {
            -1L
        }
        if (target.exists() && target.length() > 1_000_000L && (assetSize <= 0L || target.length() == assetSize)) {
            return target
        }
        val tmp = File(modelsDir, "${DepthModelVariant.VITS_Q8.fileName}.tmp")
        context.assets.open(assetPath).use { input ->
            tmp.outputStream().use { output ->
                input.copyTo(output, bufferSize = 65536)
            }
        }
        if (target.exists()) target.delete()
        tmp.renameTo(target)
        return target
    }

    suspend fun downloadModel(
        variant: DepthModelVariant,
        onProgress: (fraction: Float, downloadedMb: Float, totalMb: Float) -> Unit
    ): File {
        val urlStr = variant.downloadUrl
            ?: throw IllegalArgumentException("${variant.displayName} is already bundled")
        val target = getModelFile(variant)
        val tmp = File(modelsDir, "${variant.fileName}.download")

        var connection: HttpURLConnection? = null
        try {
            // Follow redirects cleanly (Hugging Face redirects to CDN)
            var currentUrl = urlStr
            var redirects = 0
            while (redirects < 6) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "DepthAnythingV2Mobile/2.0")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                } else {
                    connection = conn
                    break
                }
            }

            val conn = connection ?: throw IllegalStateException("Failed to connect to Hugging Face")
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode} downloading ${variant.displayName}")
            }

            val contentLength = conn.contentLengthLong.takeIf { it > 0 }
                ?: (variant.sizeMb * 1024L * 1024L)
            val totalMb = contentLength / (1024f * 1024f)

            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var totalRead = 0L
                    var lastReport = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        totalRead += read
                        if (totalRead - lastReport >= 262_144L || totalRead >= contentLength) {
                            lastReport = totalRead
                            val frac = (totalRead.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                            onProgress(frac, totalRead / (1024f * 1024f), totalMb)
                        }
                    }
                }
            }

            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            onProgress(1f, target.length() / (1024f * 1024f), totalMb)
            return target
        } catch (e: Exception) {
            if (tmp.exists()) tmp.delete()
            throw e
        } finally {
            connection?.disconnect()
        }
    }
}
