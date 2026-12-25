package com.udav2.mobile.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.udav2.mobile.engine.ColormapRegistry
import com.udav2.mobile.engine.DepthEngine
import com.udav2.mobile.engine.MediaExporter
import com.udav2.mobile.engine.Png16Encoder
import com.udav2.mobile.engine.VideoDepthProcessor
import com.udav2.mobile.model.BatchProgress
import com.udav2.mobile.model.ColormapInfo
import com.udav2.mobile.model.DepthResult
import com.udav2.mobile.model.DepthViewMode
import com.udav2.mobile.model.InferenceResolution
import com.udav2.mobile.model.VideoLayoutMode
import com.udav2.mobile.model.VideoProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PhotoUiState(
    val sourceUri: Uri? = null,
    val sourceName: String = "photo",
    val originalBitmap: Bitmap? = null,
    val depthResult: DepthResult? = null,
    val colorizedBitmap: Bitmap? = null,
    val grayscaleBitmap: Bitmap? = null,
    val viewMode: DepthViewMode = DepthViewMode.SLIDER,
    val resolution: InferenceResolution = InferenceResolution.BALANCED,
    val invertDepth: Boolean = false,
    val isProcessing: Boolean = false,
    val isExporting: Boolean = false,
    val statusMessage: String? = null
)

class DepthViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val colormapRegistry = ColormapRegistry(appContext)
    private val depthEngine = DepthEngine(appContext)
    private val videoProcessor = VideoDepthProcessor(appContext, depthEngine, colormapRegistry)

    private val _modelReady = MutableStateFlow(false)
    val modelReady: StateFlow<Boolean> = _modelReady.asStateFlow()

    private val _modelError = MutableStateFlow<String?>(null)
    val modelError: StateFlow<String?> = _modelError.asStateFlow()

    private val _selectedColormap = MutableStateFlow(colormapRegistry.getDefaultColormap())
    val selectedColormap: StateFlow<ColormapInfo> = _selectedColormap.asStateFlow()

    private val _photoState = MutableStateFlow(PhotoUiState())
    val photoState: StateFlow<PhotoUiState> = _photoState.asStateFlow()

    private val _batchUris = MutableStateFlow<List<Uri>>(emptyList())
    val batchUris: StateFlow<List<Uri>> = _batchUris.asStateFlow()

    private val _batchProgress = MutableStateFlow(BatchProgress())
    val batchProgress: StateFlow<BatchProgress> = _batchProgress.asStateFlow()

    private val _selectedVideoUri = MutableStateFlow<Uri?>(null)
    val selectedVideoUri: StateFlow<Uri?> = _selectedVideoUri.asStateFlow()

    private val _selectedVideoName = MutableStateFlow<String?>(null)
    val selectedVideoName: StateFlow<String?> = _selectedVideoName.asStateFlow()

    private val _videoProgress = MutableStateFlow(VideoProgress())
    val videoProgress: StateFlow<VideoProgress> = _videoProgress.asStateFlow()

    private var photoJob: Job? = null
    private var batchJob: Job? = null
    private var videoJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                depthEngine.ensureLoaded()
                _modelReady.value = true
            } catch (e: Exception) {
                _modelError.value = e.message ?: "Failed to load ONNX model"
            }
        }
    }

    fun selectColormap(cmap: ColormapInfo) {
        _selectedColormap.value = cmap
        rerenderCurrentPhoto()
    }

    fun setViewMode(mode: DepthViewMode) {
        _photoState.update { it.copy(viewMode = mode) }
    }

    fun toggleInvertDepth() {
        _photoState.update { it.copy(invertDepth = !it.invertDepth) }
        rerenderCurrentPhoto()
    }

    fun setPhotoResolution(res: InferenceResolution) {
        val current = _photoState.value
        if (current.resolution == res) return
        _photoState.update { it.copy(resolution = res) }
        current.originalBitmap?.let { runPhotoInference(it, res) }
    }

    fun clearPhotoStatus() {
        _photoState.update { it.copy(statusMessage = null) }
    }

    fun loadPhotoUri(uri: Uri) {
        photoJob?.cancel()
        photoJob = viewModelScope.launch {
            _photoState.update {
                it.copy(
                    sourceUri = uri,
                    isProcessing = true,
                    statusMessage = null
                )
            }
            val loaded = withContext(Dispatchers.IO) {
                val name = MediaExporter.getDisplayName(appContext, uri)
                val bmp = MediaExporter.loadOrientedBitmap(appContext, uri, maxDimension = 2048)
                name to bmp
            }
            val (name, bmp) = loaded
            if (bmp == null) {
                _photoState.update {
                    it.copy(isProcessing = false, statusMessage = "Could not decode image")
                }
                return@launch
            }
            _photoState.update {
                it.copy(
                    sourceName = name,
                    originalBitmap = bmp,
                    depthResult = null,
                    colorizedBitmap = null,
                    grayscaleBitmap = null
                )
            }
            runPhotoInference(bmp, _photoState.value.resolution)
        }
    }

    private fun runPhotoInference(bitmap: Bitmap, resolution: InferenceResolution) {
        photoJob?.cancel()
        photoJob = viewModelScope.launch {
            _photoState.update { it.copy(isProcessing = true, statusMessage = null) }
            try {
                val cmap = _selectedColormap.value
                val invert = _photoState.value.invertDepth
                val (depth, colored, gray) = withContext(Dispatchers.Default) {
                    val result = depthEngine.estimateDepth(bitmap, targetSize = resolution.size)
                    // Render preview at reasonable display dimensions for silky UI
                    val previewScale = minOf(1f, 1280f / maxOf(bitmap.width, bitmap.height).toFloat())
                    val pw = (bitmap.width * previewScale).toInt().coerceAtLeast(1)
                    val ph = (bitmap.height * previewScale).toInt().coerceAtLeast(1)
                    val cBmp = colormapRegistry.renderDepthBitmap(result, cmap.index, invert, false, pw, ph)
                    val gBmp = colormapRegistry.renderDepthBitmap(result, cmap.index, invert, true, pw, ph)
                    Triple(result, cBmp, gBmp)
                }
                _modelReady.value = true
                _photoState.update {
                    it.copy(
                        depthResult = depth,
                        colorizedBitmap = colored,
                        grayscaleBitmap = gray,
                        isProcessing = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _photoState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Inference error: ${e.message}"
                    )
                }
            }
        }
    }

    private fun rerenderCurrentPhoto() {
        val state = _photoState.value
        val depth = state.depthResult ?: return
        val cmap = _selectedColormap.value
        val invert = state.invertDepth
        viewModelScope.launch {
            val (colored, gray) = withContext(Dispatchers.Default) {
                val previewScale = minOf(1f, 1280f / maxOf(depth.origWidth, depth.origHeight).toFloat())
                val pw = (depth.origWidth * previewScale).toInt().coerceAtLeast(1)
                val ph = (depth.origHeight * previewScale).toInt().coerceAtLeast(1)
                val cBmp = colormapRegistry.renderDepthBitmap(depth, cmap.index, invert, false, pw, ph)
                val gBmp = colormapRegistry.renderDepthBitmap(depth, cmap.index, invert, true, pw, ph)
                cBmp to gBmp
            }
            _photoState.update { it.copy(colorizedBitmap = colored, grayscaleBitmap = gray) }
        }
    }

    fun exportPhoto8BitColor() {
        val state = _photoState.value
        val depth = state.depthResult ?: return
        val cmap = _selectedColormap.value
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val fullBmp = colormapRegistry.renderDepthBitmap(
                        depth = depth,
                        colormapIndex = cmap.index,
                        invert = state.invertDepth,
                        grayscaleOnly = false,
                        outWidth = depth.origWidth,
                        outHeight = depth.origHeight
                    )
                    MediaExporter.saveBitmapPngToGallery(
                        appContext, fullBmp, state.sourceName, "depth_${cmap.name}"
                    )
                    fullBmp.recycle()
                    "Saved 8-bit ${cmap.name} PNG to Pictures/DepthAnythingV2"
                } catch (e: Exception) {
                    "Export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun exportPhoto8BitGrayscale() {
        val state = _photoState.value
        val depth = state.depthResult ?: return
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val fullBmp = colormapRegistry.renderDepthBitmap(
                        depth = depth,
                        colormapIndex = 0,
                        invert = state.invertDepth,
                        grayscaleOnly = true,
                        outWidth = depth.origWidth,
                        outHeight = depth.origHeight
                    )
                    MediaExporter.saveBitmapPngToGallery(
                        appContext, fullBmp, state.sourceName, "depth_gray8"
                    )
                    fullBmp.recycle()
                    "Saved 8-bit Grayscale PNG to Pictures/DepthAnythingV2"
                } catch (e: Exception) {
                    "Export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun exportPhoto16BitBasRelief() {
        val state = _photoState.value
        val depth = state.depthResult ?: return
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val fileName = "${state.sourceName}_depth_16bit_basrelief_$stamp.png"
                    MediaExporter.savePngToGallery(appContext, fileName) { out ->
                        Png16Encoder.encode16BitGrayscalePng(
                            normalizedDepth = depth.normalizedDepth,
                            srcWidth = depth.depthWidth,
                            srcHeight = depth.depthHeight,
                            outWidth = depth.origWidth,
                            outHeight = depth.origHeight,
                            invert = state.invertDepth,
                            output = out
                        )
                    }
                    "Saved true 16-bit PNG (${depth.origWidth}×${depth.origHeight}) to Pictures/DepthAnythingV2"
                } catch (e: Exception) {
                    "16-bit export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun exportAllDefaultColormaps() {
        val state = _photoState.value
        val depth = state.depthResult ?: return
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val folder = "DepthAnythingV2/AllPalettes_$stamp"
                    val defaults = colormapRegistry.defaultColormaps
                    for (cmap in defaults) {
                        val fullBmp = colormapRegistry.renderDepthBitmap(
                            depth = depth,
                            colormapIndex = cmap.index,
                            invert = state.invertDepth,
                            grayscaleOnly = false,
                            outWidth = depth.origWidth,
                            outHeight = depth.origHeight
                        )
                        MediaExporter.saveBitmapPngToGallery(
                            appContext, fullBmp, state.sourceName, "depth_${cmap.name}", folder
                        )
                        fullBmp.recycle()
                    }
                    "Exported all ${defaults.size} default palettes to Pictures/$folder"
                } catch (e: Exception) {
                    "Palette export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun shareCurrentPhotoDepth(as16Bit: Boolean = false) {
        val state = _photoState.value
        val depth = state.depthResult ?: return
        val cmap = _selectedColormap.value
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            withContext(Dispatchers.IO) {
                try {
                    if (as16Bit) {
                        MediaExporter.sharePng(appContext, "${state.sourceName}_16bit_depth.png") { out ->
                            Png16Encoder.encode16BitGrayscalePng(
                                normalizedDepth = depth.normalizedDepth,
                                srcWidth = depth.depthWidth,
                                srcHeight = depth.depthHeight,
                                outWidth = depth.origWidth,
                                outHeight = depth.origHeight,
                                invert = state.invertDepth,
                                output = out
                            )
                        }
                    } else {
                        val isGray = state.viewMode == DepthViewMode.GRAYSCALE
                        val fullBmp = colormapRegistry.renderDepthBitmap(
                            depth = depth,
                            colormapIndex = cmap.index,
                            invert = state.invertDepth,
                            grayscaleOnly = isGray,
                            outWidth = depth.origWidth,
                            outHeight = depth.origHeight
                        )
                        val name = if (isGray) "${state.sourceName}_gray8.png" else "${state.sourceName}_${cmap.name}.png"
                        MediaExporter.sharePng(appContext, name) { out ->
                            fullBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                        fullBmp.recycle()
                    }
                } catch (e: Exception) {
                    _photoState.update { it.copy(statusMessage = "Share failed: ${e.message}") }
                }
            }
            _photoState.update { it.copy(isExporting = false) }
        }
    }

    // --- Batch Processing ---

    fun setBatchUris(uris: List<Uri>) {
        _batchUris.value = uris
        _batchProgress.value = BatchProgress(totalCount = uris.size)
    }

    fun startBatchProcessing(
        resolution: InferenceResolution,
        saveColor: Boolean,
        saveGray8: Boolean,
        saveGray16: Boolean,
        invertDepth: Boolean
    ) {
        val uris = _batchUris.value
        if (uris.isEmpty()) return
        val cmap = _selectedColormap.value

        batchJob?.cancel()
        batchJob = viewModelScope.launch(Dispatchers.IO) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val subFolder = "DepthAnythingV2/Batch_$stamp"
            val logs = mutableListOf<String>()
            var savedFiles = 0

            _batchProgress.value = BatchProgress(
                isRunning = true,
                currentIndex = 0,
                totalCount = uris.size,
                logs = listOf("Starting batch of ${uris.size} images (${cmap.name}, ${resolution.label})...")
            )

            try {
                depthEngine.ensureLoaded()
                _modelReady.value = true

                for ((idx, uri) in uris.withIndex()) {
                    val displayName = MediaExporter.getDisplayName(appContext, uri)
                    _batchProgress.update {
                        it.copy(currentIndex = idx + 1, currentFileName = displayName)
                    }

                    val bmp = MediaExporter.loadOrientedBitmap(appContext, uri, maxDimension = 2048)
                    if (bmp == null) {
                        logs.add("⚠ Skipped $displayName (unreadable)")
                        _batchProgress.update { it.copy(logs = logs.toList()) }
                        continue
                    }

                    val depth = depthEngine.estimateDepth(bmp, targetSize = resolution.size)
                    val preview = colormapRegistry.renderDepthBitmap(
                        depth, cmap.index, invertDepth, false,
                        outWidth = minOf(512, depth.origWidth),
                        outHeight = minOf(512, depth.origHeight)
                    )
                    _batchProgress.update { it.copy(previewBitmap = preview) }

                    val createdTags = mutableListOf<String>()
                    if (saveColor) {
                        val colorBmp = colormapRegistry.renderDepthBitmap(
                            depth, cmap.index, invertDepth, false, depth.origWidth, depth.origHeight
                        )
                        MediaExporter.saveBitmapPngToGallery(appContext, colorBmp, displayName, "depth_${cmap.name}", subFolder)
                        colorBmp.recycle()
                        savedFiles++
                        createdTags.add(cmap.name)
                    }
                    if (saveGray8) {
                        val grayBmp = colormapRegistry.renderDepthBitmap(
                            depth, cmap.index, invertDepth, true, depth.origWidth, depth.origHeight
                        )
                        MediaExporter.saveBitmapPngToGallery(appContext, grayBmp, displayName, "depth_gray8", subFolder)
                        grayBmp.recycle()
                        savedFiles++
                        createdTags.add("8-bit")
                    }
                    if (saveGray16) {
                        val name16 = "${displayName}_depth_16bit.png"
                        MediaExporter.savePngToGallery(appContext, name16, subFolder) { out ->
                            Png16Encoder.encode16BitGrayscalePng(
                                depth.normalizedDepth, depth.depthWidth, depth.depthHeight,
                                depth.origWidth, depth.origHeight, invertDepth, out
                            )
                        }
                        savedFiles++
                        createdTags.add("16-bit")
                    }
                    bmp.recycle()

                    logs.add("✓ [${idx + 1}/${uris.size}] $displayName (${depth.inferenceTimeMs}ms) → ${createdTags.joinToString(", ")}")
                    _batchProgress.update {
                        it.copy(logs = logs.toList(), savedCount = savedFiles)
                    }
                }

                logs.add("Done! Saved $savedFiles files to Pictures/$subFolder")
                _batchProgress.update {
                    it.copy(isRunning = false, isDone = true, logs = logs.toList(), savedCount = savedFiles)
                }
            } catch (e: CancellationException) {
                logs.add("Cancelled by user after $savedFiles saved files.")
                _batchProgress.update { it.copy(isRunning = false, logs = logs.toList()) }
            } catch (e: Exception) {
                logs.add("Error: ${e.message}")
                _batchProgress.update { it.copy(isRunning = false, logs = logs.toList()) }
            }
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
    }

    // --- Video Processing ---

    fun selectVideoUri(uri: Uri) {
        _selectedVideoUri.value = uri
        _selectedVideoName.value = MediaExporter.getDisplayName(appContext, uri)
        _videoProgress.value = VideoProgress()
    }

    fun startVideoProcessing(
        layoutMode: VideoLayoutMode,
        targetFps: Int,
        resolution: InferenceResolution,
        invertDepth: Boolean,
        temporalSmoothing: Boolean
    ) {
        val uri = _selectedVideoUri.value ?: return
        val cmap = _selectedColormap.value

        videoJob?.cancel()
        videoJob = viewModelScope.launch(Dispatchers.Default) {
            _videoProgress.value = VideoProgress(isRunning = true)
            try {
                val result = videoProcessor.processVideo(
                    videoUri = uri,
                    colormapIndex = cmap.index,
                    colormapName = cmap.name,
                    layoutMode = layoutMode,
                    targetFps = targetFps,
                    inferenceSize = resolution.size,
                    invertDepth = invertDepth,
                    temporalSmoothing = temporalSmoothing
                ) { frameIdx, totalFrames, fps, preview, firstOrig, firstDepth ->
                    _videoProgress.update {
                        it.copy(
                            isRunning = true,
                            currentFrame = frameIdx,
                            totalFrames = totalFrames,
                            fpsEstimate = fps,
                            previewBitmap = preview,
                            firstOriginalFrame = firstOrig,
                            firstDepthFrame = firstDepth
                        )
                    }
                }
                _modelReady.value = true
                _videoProgress.update {
                    it.copy(
                        isRunning = false,
                        isDone = true,
                        outputUri = result.galleryUri,
                        outputDisplayName = result.displayName,
                        firstOriginalFrame = result.firstOriginal,
                        firstDepthFrame = result.firstDepth
                    )
                }
            } catch (e: CancellationException) {
                _videoProgress.update {
                    it.copy(isRunning = false, errorMessage = "Video processing cancelled")
                }
            } catch (e: Exception) {
                _videoProgress.update {
                    it.copy(isRunning = false, errorMessage = "Video error: ${e.message}")
                }
            }
        }
    }

    fun cancelVideo() {
        videoJob?.cancel()
    }

    fun openVideo(share: Boolean) {
        val uri = _videoProgress.value.outputUri ?: return
        MediaExporter.shareOrOpenVideo(appContext, uri, share)
    }

    override fun onCleared() {
        super.onCleared()
        depthEngine.close()
    }
}
