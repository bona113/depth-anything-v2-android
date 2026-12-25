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
    val inferenceTimeMs: Long,
    val modelLabel: String = "ViT-S Q8",
    val usedHdFusion: Boolean = false
)

enum class DepthModelVariant(
    val id: String,
    val displayName: String,
    val badge: String,
    val sizeMb: Int,
    val fileName: String,
    val downloadUrl: String?,
    val isBundled: Boolean,
    val description: String
) {
    VITS_Q8(
        id = "vits_q8",
        displayName = "Small (INT8)",
        badge = "Bundled • 26 MB",
        sizeMb = 26,
        fileName = "depth_anything_v2_vits_q8.onnx",
        downloadUrl = null,
        isBundled = true,
        description = "Fastest offline model, great for previews & video"
    ),
    VITS_FP16(
        id = "vits_fp16",
        displayName = "Small (FP16)",
        badge = "47 MB",
        sizeMb = 47,
        fileName = "depth_anything_v2_vits_fp16.onnx",
        downloadUrl = "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/main/onnx/model_fp16.onnx",
        isBundled = false,
        description = "Full FP16 precision — smoother wood & facial gradients"
    ),
    VITB_Q8(
        id = "vitb_q8",
        displayName = "Base (INT8)",
        badge = "98 MB • CNC Recommended",
        sizeMb = 98,
        fileName = "depth_anything_v2_vitb_q8.onnx",
        downloadUrl = "https://huggingface.co/onnx-community/depth-anything-v2-base/resolve/main/onnx/model_quantized.onnx",
        isBundled = false,
        description = "4× larger backbone — dramatically sharper faces & carvings"
    ),
    VITL_Q8(
        id = "vitl_q8",
        displayName = "Large (INT8)",
        badge = "331 MB • Studio Max",
        sizeMb = 331,
        fileName = "depth_anything_v2_vitl_q8.onnx",
        downloadUrl = "https://huggingface.co/onnx-community/depth-anything-v2-large/resolve/main/onnx/model_quantized.onnx",
        isBundled = false,
        description = "Desktop UDAV2 ViT-Large quality (needs 6GB+ RAM)"
    )
}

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

enum class ReliefFrameMode(val label: String) {
    NONE("Full"),
    VIGNETTE("Soft Edge"),
    RECT_FRAME("Plaque"),
    OVAL("Oval"),
    CIRCLE("Coin")
}

enum class ReliefMaterial(
    val label: String,
    val baseR: Float,
    val baseG: Float,
    val baseB: Float,
    val specStrength: Float,
    val shininess: Float
) {
    GOLD_RELIEF("CNC Gold", 0.80f, 0.63f, 0.34f, 0.45f, 32f),
    CLAY("Sculpt Clay", 0.78f, 0.72f, 0.66f, 0.22f, 22f),
    MARBLE("Ivory Stone", 0.90f, 0.89f, 0.86f, 0.32f, 30f),
    WALNUT("Walnut", 0.50f, 0.32f, 0.20f, 0.26f, 24f),
    BRONZE("Bronze", 0.68f, 0.50f, 0.28f, 0.62f, 44f),
    SILVER("Silver", 0.80f, 0.82f, 0.85f, 0.72f, 56f)
}

enum class SculptBrushMode(val label: String) {
    NONE("Orbit 3D"),
    RAISE("Raise +"),
    LOWER("Lower -"),
    SMOOTH("Smooth"),
    FLATTEN("Flatten")
}

enum class StlMeshDensity(val maxGrid: Int, val label: String) {
    MEDIUM(280, "Medium (~150k tris)"),
    HIGH(420, "High (~350k tris)"),
    ULTRA(560, "Ultra (~620k tris)")
}

enum class AutoCleanPreset(val label: String, val subtitle: String) {
    BALANCED("VQ Smooth", "Silky CNC polish + detail"),
    PORTRAIT("Portrait Pro", "Creamy face, zero pitting"),
    CARVING("Intricate", "Crisp filigree & scrolls")
}

data class ReliefSettings(
    val autoCleanEnabled: Boolean = true,
    val autoCleanPreset: AutoCleanPreset = AutoCleanPreset.BALANCED,
    val vqPolish: Float = 0.55f,        // 0f..1f — Domain Transform VQ Smooth + Ball-Nose CNC polish
    val zLimit: Float = 0.0f,           // 0f..0.75f — VistaSculpt background cut & flatten
    val gamma: Float = 1.0f,            // 0.35f..2.5f — bas-relief height curve
    val contrast: Float = 1.0f,         // 0.5f..2.0f — relief punch
    val smoothStrength: Float = 0.25f,  // 0f..1f — final ball-nose surface polish
    val fineDetail: Float = 0.20f,      // 0f..1f — subtle curvature-safe micro-detail
    val frameMode: ReliefFrameMode = ReliefFrameMode.NONE,
    val frameMargin: Float = 0.08f,     // 0.03f..0.22f
    val invertDepth: Boolean = false,
    // Physical CNC dimensions (mm)
    val widthMm: Float = 150f,
    val reliefDepthMm: Float = 12f,
    val baseThicknessMm: Float = 4f,
    val stlDensity: StlMeshDensity = StlMeshDensity.HIGH
)

data class ModelDownloadState(
    val downloadingVariant: DepthModelVariant? = null,
    val progress: Float = 0f,
    val downloadedMb: Float = 0f,
    val totalMb: Float = 0f,
    val error: String? = null
)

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
