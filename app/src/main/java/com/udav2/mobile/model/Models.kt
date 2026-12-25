package com.udav2.mobile.model

import android.graphics.Bitmap
import android.net.Uri

data class ColormapInfo(
    val index: Int,
    val name: String,
    val isDefault: Boolean,
    val previewStops: List<Int>
)

data class DepthResult(
    val normalizedDepth: FloatArray, // values in [0f, 1f], length = depthWidth * depthHeight
    val depthWidth: Int,
    val depthHeight: Int,
    val origWidth: Int,
    val origHeight: Int,
    val rawMin: Float,
    val rawMax: Float,
    val inferenceTimeMs: Long
)

enum class InferenceResolution(val size: Int, val label: String, val subtitle: String) {
    FAST(252, "252px", "Fastest"),
    STANDARD(336, "336px", "Fast"),
    BALANCED(518, "518px", "Default"),
    HIGH(672, "672px", "Detailed")
}

enum class DepthViewMode(val label: String) {
    SLIDER("Slider"),
    DEPTH("Depth"),
    GRAYSCALE("Grayscale"),
    ORIGINAL("Original")
}

enum class VideoLayoutMode(val label: String, val subtitle: String) {
    COMBINED("Side-by-Side", "Original | Depth"),
    COLORIZED("Depth Color", "Colormapped MP4"),
    GRAYSCALE("Depth Gray", "Grayscale MP4")
}

data class BatchProgress(
    val isRunning: Boolean = false,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val currentFileName: String = "",
    val previewBitmap: Bitmap? = null,
    val logs: List<String> = emptyList(),
    val savedCount: Int = 0,
    val isDone: Boolean = false
)

data class VideoProgress(
    val isRunning: Boolean = false,
    val currentFrame: Int = 0,
    val totalFrames: Int = 0,
    val fpsEstimate: Float = 0f,
    val previewBitmap: Bitmap? = null,
    val firstOriginalFrame: Bitmap? = null,
    val firstDepthFrame: Bitmap? = null,
    val outputUri: Uri? = null,
    val outputDisplayName: String? = null,
    val errorMessage: String? = null,
    val isDone: Boolean = false
)
